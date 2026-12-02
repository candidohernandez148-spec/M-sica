package com.musicaplayer.services.cache_manager

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * App-private copies of local audio. No network access or remote downloads.
 */
class LocalAudioCacheManager(context: Context) {
    private val app = context.applicationContext
    private val directory = File(app.cacheDir, "local_audio_cache").apply { mkdirs() }
    private val prefs = app.getSharedPreferences("local_audio_cache_index", Context.MODE_PRIVATE)
    private val lock = Any()

    data class Rules(
        val maxBytes: Long = DEFAULT_LIMIT,
        val recentDays: Int = 0,
        val playlistIds: Set<String> = emptySet()
    ) {
        init {
            require(maxBytes >= 0)
            require(recentDays in 0..3650)
        }
    }

    data class Candidate(
        val uri: Uri,
        val playlistIds: Set<String> = emptySet(),
        val lastPlayedAtMillis: Long? = null
    )

    data class Stats(val itemCount: Int, val usedBytes: Long, val limitBytes: Long) {
        val availableBytes: Long get() = (limitBytes - usedBytes).coerceAtLeast(0L)
    }

    private data class Entry(val uri: String, val file: String, val size: Long, val accessed: Long)

    fun rules(): Rules = synchronized(lock) {
        Rules(
            maxBytes = prefs.getLong("limit", DEFAULT_LIMIT),
            recentDays = prefs.getInt("recent_days", 0),
            playlistIds = prefs.getStringSet("playlist_ids", emptySet()).orEmpty().toSet()
        )
    }

    fun updateRules(value: Rules) {
        synchronized(lock) {
            prefs.edit().putLong("limit", value.maxBytes)
                .putInt("recent_days", value.recentDays)
                .putStringSet("playlist_ids", value.playlistIds).commit()
        }
        enforceLimit(value.maxBytes)
    }

    suspend fun cacheTrack(uri: Uri): Uri = withContext(Dispatchers.IO) {
        require(uri.scheme == "content" || uri.scheme == "file") {
            "Only local content:// and file:// URIs are supported"
        }
        val original = uri.toString()
        synchronized(lock) {
            entries().firstOrNull { it.uri == original }?.let { entry ->
                val file = File(directory, entry.file)
                if (file.isFile) {
                    saveEntries(entries().map {
                        if (it.uri == original) it.copy(accessed = System.currentTimeMillis()) else it
                    })
                    return@withContext Uri.fromFile(file)
                }
            }
        }

        val suffix = uri.lastPathSegment?.substringAfterLast('.', "")
            ?.takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) }?.let { ".$it" }.orEmpty()
        val name = sha256(original) + suffix
        val destination = File(directory, name)
        val temporary = File(directory, name + ".part")
        try {
            val source = app.contentResolver.openInputStream(uri)
                ?: throw IOException("Cannot open selected local audio")
            source.use { input -> temporary.outputStream().buffered().use { output -> input.copyTo(output) } }
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
            val bytes = destination.length()
            val limit = rules().maxBytes
            if (bytes > limit) {
                destination.delete()
                throw IOException("Track exceeds configured cache limit")
            }
            synchronized(lock) {
                saveEntries(entries().filterNot { it.uri == original || it.file == name } +
                    Entry(original, name, bytes, System.currentTimeMillis()))
            }
            enforceLimit(limit, name)
            Uri.fromFile(destination)
        } catch (error: Throwable) {
            temporary.delete()
            if (error is IOException) throw error
            throw IOException("Unable to cache local audio", error)
        }
    }

    suspend fun cacheTracks(uris: Iterable<Uri>): List<Uri> = withContext(Dispatchers.IO) {
        uris.map { cacheTrack(it) }
    }

    suspend fun applyAutomaticRules(
        candidates: Iterable<Candidate>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<Uri> = withContext(Dispatchers.IO) {
        val configured = rules()
        candidates.filter { candidate ->
            val playlistMatch = configured.playlistIds.any(candidate.playlistIds::contains)
            val recentMatch = configured.recentDays > 0 &&
                candidate.lastPlayedAtMillis?.let { played ->
                    played <= nowMillis && played >= nowMillis - configured.recentDays * DAY_MILLIS
                } == true
            playlistMatch || recentMatch
        }.map { cacheTrack(it.uri) }
    }

    suspend fun playableUri(original: Uri): Uri = withContext(Dispatchers.IO) {
        val entry = synchronized(lock) { entries().firstOrNull { it.uri == original.toString() } }
            ?: return@withContext original
        val file = File(directory, entry.file)
        if (!file.isFile) {
            synchronized(lock) { saveEntries(entries().filterNot { it.uri == entry.uri }) }
            original
        } else {
            synchronized(lock) {
                saveEntries(entries().map {
                    if (it.uri == entry.uri) it.copy(accessed = System.currentTimeMillis()) else it
                })
            }
            Uri.fromFile(file)
        }
    }

    fun stats(): Stats = synchronized(lock) {
        val valid = entries().filter { File(directory, it.file).isFile }
        Stats(valid.size, valid.sumOf { File(directory, it.file).length() }, rules().maxBytes)
    }

    suspend fun remove(original: Uri): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val current = entries()
            val found = current.firstOrNull { it.uri == original.toString() }
                ?: return@withContext false
            File(directory, found.file).delete()
            saveEntries(current.filterNot { it.uri == found.uri })
            true
        }
    }

    suspend fun clear(): Long = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val bytes = entries().sumOf { File(directory, it.file).length() }
            directory.listFiles()?.forEach { it.delete() }
            saveEntries(emptyList())
            bytes
        }
    }

    private fun enforceLimit(limit: Long, protected: String? = null) {
        synchronized(lock) {
            val ordered = entries().filter { File(directory, it.file).isFile }.sortedBy { it.accessed }
            var total = ordered.sumOf { File(directory, it.file).length() }
            val retained = ordered.toMutableList()
            for (entry in ordered) {
                if (total <= limit) break
                if (entry.file == protected && ordered.size > 1) continue
                val file = File(directory, entry.file)
                total -= file.length()
                file.delete()
                retained.remove(entry)
            }
            saveEntries(retained)
        }
    }

    private fun entries(): List<Entry> = prefs.getStringSet("entries", emptySet()).orEmpty().mapNotNull { raw ->
        val fields = raw.split('|')
        if (fields.size != 4) return@mapNotNull null
        runCatching {
            Entry(
                String(Base64.decode(fields[0], Base64.NO_WRAP), Charsets.UTF_8),
                fields[1],
                fields[2].toLong(),
                fields[3].toLong()
            )
        }.getOrNull()
    }

    private fun saveEntries(values: List<Entry>) {
        val serialized = values.map { entry ->
            val encoded = Base64.encodeToString(entry.uri.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            encoded + "|" + entry.file + "|" + entry.size + "|" + entry.accessed
        }.toSet()
        prefs.edit().putStringSet("entries", serialized).commit()
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val DEFAULT_LIMIT = 512L * 1024L * 1024L
        private const val DAY_MILLIS = 86_400_000L
    }
}
