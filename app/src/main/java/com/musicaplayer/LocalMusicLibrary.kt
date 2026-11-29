package com.musicaplayer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.Room
import androidx.room.withTransaction
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalMusicTrack(
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkBytes: ByteArray?,
    val mediaItem: MediaItem,
    val lyrics: String? = null,
    val genre: String? = null
)

/** Scans only user-granted SAF folders. No MediaStore, network or downloads. */
class LocalMusicLibrary(private val context: Context) {
    private val database by lazy {
        Room.databaseBuilder(
            context.applicationContext,
            LocalLibraryDatabase::class.java,
            "mornye-local-library.db"
        )
            .addMigrations(LocalLibraryDatabase.MIGRATION_1_2, LocalLibraryDatabase.MIGRATION_2_3, LocalLibraryDatabase.MIGRATION_3_4)
            .build()
    }

    val collections by lazy { LibraryCollectionsRepository(database) }

    suspend fun cachedTracks(): List<LocalMusicTrack> = withContext(Dispatchers.IO) {
        database.localTrackDao().getAll().map(::toLocalTrack)
    }

    private fun toLocalTrack(row: LocalTrackEntity): LocalMusicTrack {
        val metadata = MediaMetadata.Builder()
            .setTitle(row.title)
            .setArtist(row.artist)
            .setAlbumTitle(row.album)
            .setGenre(row.genre)
            .apply {
                row.artworkBytes?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
            }
            .build()
        val item = MediaItem.Builder()
            .setMediaId(row.uri)
            .setUri(Uri.parse(row.uri))
            .setMediaMetadata(metadata)
            .build()
        return LocalMusicTrack(
            Uri.parse(row.uri), row.title, row.artist, row.album,
            row.durationMs, row.artworkBytes, item, row.lyrics, row.genre
        )
    }

    companion object {
        private const val PREFS = "mornye_local_library"
        private const val TREE_URI = "selected_tree_uri"
    }

    fun savedTreeUri(): Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(TREE_URI, null)?.let(Uri::parse)

    fun rememberTree(uri: Uri) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(TREE_URI, uri.toString()).apply()
    }

    suspend fun scan(treeUri: Uri): List<LocalMusicTrack> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val files = mutableListOf<DocumentFile>()
        collectAudioFiles(root, files)
        val found = files.mapNotNull(::readTrack).sortedBy { it.title.lowercase() }
        database.withTransaction {
            database.localTrackDao().deleteAll()
            database.localTrackDao().insertAll(found.map {
                LocalTrackEntity(
                    it.uri.toString(), it.title, it.artist, it.album,
                    it.durationMs, it.artworkBytes, it.lyrics, it.genre
                )
            })
        }
        found
    }

    private fun collectAudioFiles(folder: DocumentFile, output: MutableList<DocumentFile>) {
        val children = runCatching { folder.listFiles().toList() }.getOrDefault(emptyList())
        for (child in children) {
            if (child.isDirectory) collectAudioFiles(child, output)
            else if (LocalAudioFormatPolicy.isSupportedFileName(child.name)) output += child
        }
    }

    /** Reads only adjacent user-owned lyric files; never performs an online lookup. */
    private fun readSidecarLyrics(audioFile: DocumentFile): String? {
        val parent = audioFile.parentFile ?: return null
        val baseName = audioFile.name
            ?.substringBeforeLast('.', "")
            ?.takeIf { it.isNotBlank() } ?: return null
        val candidate = runCatching {
            parent.listFiles().firstOrNull { sibling ->
                val name = sibling.name ?: return@firstOrNull false
                val extension = name.substringAfterLast('.', "").lowercase()
                val stem = name.substringBeforeLast('.', "")
                stem.equals(baseName, ignoreCase = true) &&
                    extension in setOf("lrc", "mlrc", "txt") &&
                    sibling.isFile
            }
        }.getOrNull() ?: return null
        return runCatching {
            context.contentResolver.openInputStream(candidate.uri)?.bufferedReader()?.use { reader ->
                reader.readText().take(200_000).takeIf(String::isNotBlank)
            }
        }.getOrNull()
    }

    private fun readTrack(file: DocumentFile): LocalMusicTrack? {
        val uri = file.uri
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf(String::isNotBlank) ?: file.name?.substringBeforeLast('.') ?: "Pista sin título"
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf(String::isNotBlank) ?: "Artista desconocido"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf(String::isNotBlank) ?: "Álbum desconocido"
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                ?.trim()?.takeIf { it.isNotEmpty() }
            val artwork = retriever.embeddedPicture
            val lyrics = readSidecarLyrics(file)
            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setGenre(genre)
                .apply {
                    if (artwork != null) setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
                .build()
            val item = MediaItem.Builder()
                .setMediaId(uri.toString())
                .setUri(uri)
                .setMediaMetadata(metadata)
                .build()
            LocalMusicTrack(uri, title, artist, album, duration, artwork, item, lyrics, genre)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
