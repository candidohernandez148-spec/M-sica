package com.musicaplayer

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import android.content.ContentUris
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import androidx.documentfile.provider.DocumentFile
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    private val requestFolder = 4107
    private val requestMediaPermissionCode = 4109
    private var pending: MethodChannel.Result? = null
    private var pendingMediaPermission: MethodChannel.Result? = null
    private val scanExecutor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("musica_local_library", MODE_PRIVATE) }

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        MethodChannel(engine.dartExecutor.binaryMessenger, "com.musicaplayer/native").setMethodCallHandler { call, result ->
            when (call.method) {
                "chooseFolder" -> chooseFolder(result)
                "hasFolder" -> result.success(
                    prefs.getString("tree_uri", null) != null || hasMediaAudioPermission()
                )
                "requestMediaPermission" -> requestMediaPermission(result)
                "cachedLibrary" -> result.success(readCachedLibrary())
                "playbackSnapshot" -> result.success(readPlaybackSnapshot())
                "diagnosticsSnapshot" -> result.success(readNativeDiagnostics())
                "clearDiagnostics" -> {
                    getSharedPreferences("musica_diagnostics", MODE_PRIVATE).edit()
                        .remove("native_events").apply()
                    result.success(true)
                }
                "readFlacMetadata" -> {
                    val uri = call.argument<String>("uri")
                    if (uri.isNullOrBlank()) result.success(null)
                    else scanExecutor.execute {
                        val metadata = readFlacMetadata(uri)
                        runOnUiThread { result.success(metadata) }
                    }
                }
                "loadArtwork" -> {
                    val uri = call.argument<String>("uri")
                    if (uri.isNullOrBlank()) result.success(null)
                    else scanExecutor.execute {
                        val path = loadArtwork(uri)
                        runOnUiThread { result.success(path) }
                    }
                }
                "scanLibrary" -> scanExecutor.execute {
                    try {
                        val rows = scanLibrarySources()
                        runOnUiThread { result.success(rows) }
                    } catch (error: Exception) {
                        recordNativeDiagnostic("scanLibrary", error)
                        runOnUiThread { result.error("scan_failed", error.message, null) }
                    }
                }
                "playQueue" -> {
                    requestNotificationPermissionIfNeeded()
                    val uris = call.argument<ArrayList<String>>("uris") ?: arrayListOf()
                    if (uris.isEmpty()) { result.error("empty_queue", "La cola está vacía", null) }
                    else {
                        val intent = Intent(this, MusicaPlaybackService::class.java).apply {
                            action = MusicaPlaybackService.PLAY
                            putStringArrayListExtra("uris", uris)
                            putStringArrayListExtra("titles", call.argument<ArrayList<String>>("titles") ?: arrayListOf())
                            putStringArrayListExtra("artists", call.argument<ArrayList<String>>("artists") ?: arrayListOf())
                            putExtra("index", call.argument<Int>("index") ?: 0)
                        }
                        startForegroundService(intent)
                        result.success(null)
                    }
                }
                "play" -> {
                    val raw = call.argument<String>("uri")
                    if (raw.isNullOrBlank()) result.error("invalid_uri", "URI vacía", null)
                    else {
                        val i = Intent(this, MusicaPlaybackService::class.java).apply {
                            action = MusicaPlaybackService.PLAY
                            data = Uri.parse(raw)
                            putExtra("title", call.argument<String>("title"))
                            putExtra("artist", call.argument<String>("artist"))
                        }
                        startForegroundService(i)
                        result.success(null)
                    }
                }
                "seekTo" -> {
                    val position = call.argument<Number>("positionMs")?.toLong()?.coerceAtLeast(0L) ?: 0L
                    startService(Intent(this, MusicaPlaybackService::class.java).apply {
                        action = MusicaPlaybackService.SEEK
                        putExtra("positionMs", position)
                    })
                    result.success(null)
                }
                "setShuffle" -> {
                    startService(Intent(this, MusicaPlaybackService::class.java).apply {
                        action = MusicaPlaybackService.SHUFFLE
                        putExtra("enabled", call.argument<Boolean>("enabled") ?: false)
                    })
                    result.success(null)
                }
                "setRepeatMode" -> {
                    val mode = (call.argument<Int>("mode") ?: 0).coerceIn(0, 2)
                    startService(Intent(this, MusicaPlaybackService::class.java).apply {
                        action = MusicaPlaybackService.REPEAT
                        putExtra("mode", mode)
                    })
                    result.success(null)
                }
                "pause", "resume" -> {
                    val action = if (call.method == "pause") MusicaPlaybackService.PAUSE else MusicaPlaybackService.RESUME
                    startService(Intent(this, MusicaPlaybackService::class.java).setAction(action))
                    result.success(null)
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun requestMediaPermission(result: MethodChannel.Result) {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (Build.VERSION.SDK_INT < 23 ||
            checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        ) {
            result.success(true)
            return
        }
        if (pendingMediaPermission != null) {
            result.error("permission_request_pending", "Ya hay una solicitud de permiso en curso", null)
            return
        }
        pendingMediaPermission = result
        requestPermissions(arrayOf(permission), requestMediaPermissionCode)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestMediaPermissionCode) {
            val callback = pendingMediaPermission
            pendingMediaPermission = null
            callback?.success(
                grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            )
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4108)
        }
    }

    private fun chooseFolder(result: MethodChannel.Result) {
        if (pending != null) {
            result.error("picker_busy", "Selector ocupado", null)
            return
        }
        pending = result
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        )
        startActivityForResult(intent, requestFolder)
    }

    @Deprecated("SAF compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != requestFolder) return
        val callback = pending
        pending = null
        val uri = data?.data
        if (resultCode != Activity.RESULT_OK || uri == null) {
            callback?.success(false)
            return
        }
        try {
            contentResolver.takePersistableUriPermission(
                uri, data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            val previousTree = prefs.getString("tree_uri", null)
            prefs.edit().apply {
                if (previousTree != uri.toString()) remove("tracks_cache")
                putString("tree_uri", uri.toString())
            }.apply()
            callback?.success(true)
        } catch (error: Exception) {
            callback?.error("permission_failed", error.message, null)
        }
    }

    override fun onDestroy() {
        scanExecutor.shutdownNow()
        super.onDestroy()
    }


    private fun recordNativeDiagnostic(component: String, error: Throwable) {
        try {
            val diagnosticPrefs = getSharedPreferences("musica_diagnostics", MODE_PRIVATE)
            val events = JSONArray(diagnosticPrefs.getString("native_events", "[]"))
            events.put(JSONObject().apply {
                put("time", System.currentTimeMillis())
                put("component", component)
                put("error", error.toString())
                put("stack", error.stackTraceToString())
            })
            while (events.length() > 100) events.remove(0)
            diagnosticPrefs.edit().putString("native_events", events.toString()).apply()
        } catch (_: Exception) { }
    }

    private fun readNativeDiagnostics(): Map<String, Any> {
        val diagnosticPrefs = getSharedPreferences("musica_diagnostics", MODE_PRIVATE)
        val events = JSONArray(diagnosticPrefs.getString("native_events", "[]"))
        val rows = (0 until events.length()).mapNotNull { index ->
            events.optJSONObject(index)?.let { event ->
                mapOf(
                    "time" to event.optLong("time"),
                    "component" to event.optString("component"),
                    "error" to event.optString("error"),
                    "stack" to event.optString("stack")
                )
            }
        }
        return mapOf(
            "events" to rows,
            "appVersion" to (packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"),
            "manufacturer" to Build.MANUFACTURER,
            "model" to Build.MODEL,
            "androidVersion" to Build.VERSION.RELEASE,
            "sdkInt" to Build.VERSION.SDK_INT
        )
    }

    private fun readPlaybackSnapshot(): Map<String, Any>? {
        val raw = getSharedPreferences("musica_playback_session", MODE_PRIVATE)
            .getString("snapshot", null) ?: return null
        return try {
            val snapshot = JSONObject(raw)
            val queueJson = snapshot.optJSONArray("queue") ?: JSONArray()
            val queue = (0 until queueJson.length()).mapNotNull { index ->
                val item = queueJson.optJSONObject(index) ?: return@mapNotNull null
                val uri = item.optString("uri")
                if (uri.isBlank()) return@mapNotNull null
                mapOf(
                    "uri" to uri,
                    "title" to item.optString("title", "Música"),
                    "artist" to item.optString("artist", "Artista desconocido")
                )
            }
            if (queue.isEmpty()) null else mapOf(
                "queue" to queue,
                "index" to snapshot.optInt("index", 0).coerceIn(0, queue.lastIndex),
                "positionMs" to snapshot.optLong("positionMs", 0L).coerceAtLeast(0L),
                "playWhenReady" to snapshot.optBoolean("playWhenReady", false),
                "shuffleEnabled" to snapshot.optBoolean("shuffleEnabled", false),
                "repeatMode" to snapshot.optInt("repeatMode", 0)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun readCachedLibrary(): List<Map<String, Any>> {
        val array = JSONArray(prefs.getString("tracks_cache", "[]"))
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val row = mutableMapOf<String, Any>()
            listOf("uri", "title", "artist", "album", "format", "year", "genre", "albumArtist").forEach { key ->
                val value = item.optString(key, "")
                if (value.isNotEmpty()) row[key] = value
            }
            row["durationMs"] = item.optInt("durationMs", 0)
            row["trackNumber"] = item.optInt("trackNumber", 0)
            val size = item.optLong("size", 0L)
            if (size > 0L) row["size"] = size
            row
        }.let(::deduplicateTracks)
    }

    private fun readFlacMetadata(rawUri: String): ByteArray? {
        return try {
            contentResolver.openInputStream(Uri.parse(rawUri))?.use { stream ->
                val signature = ByteArray(4)
                if (!readFullyOrFalse(stream, signature) ||
                    !signature.contentEquals(byteArrayOf(0x66, 0x4c, 0x61, 0x43))
                ) return null

                // Only the Vorbis Comment block is needed for lyrics. Skip large
                // PICTURE blocks instead of buffering them (album art can exceed 2 MB).
                while (true) {
                    val header = ByteArray(4)
                    if (!readFullyOrFalse(stream, header)) return null
                    val blockType = header[0].toInt() and 0x7f
                    val isLast = (header[0].toInt() and 0x80) != 0
                    val blockSize = ((header[1].toInt() and 0xff) shl 16) or
                        ((header[2].toInt() and 0xff) shl 8) or
                        (header[3].toInt() and 0xff)

                    if (blockType == 4) {
                        // Vorbis Comment blocks are bounded to protect memory on malformed files.
                        if (blockSize < 8 || blockSize > 8 * 1024 * 1024) return null
                        val commentBlock = ByteArray(blockSize)
                        if (!readFullyOrFalse(stream, commentBlock)) return null
                        val output = ByteArrayOutputStream(8 + blockSize)
                        output.write(signature)
                        // Make this the only/last metadata block in the synthetic FLAC header.
                        output.write(byteArrayOf(
                            0x84.toByte(),
                            ((blockSize shr 16) and 0xff).toByte(),
                            ((blockSize shr 8) and 0xff).toByte(),
                            (blockSize and 0xff).toByte()
                        ))
                        output.write(commentBlock)
                        return output.toByteArray()
                    }

                    skipFully(stream, blockSize.toLong())
                    if (isLast) return null
                }
                null
            }
        } catch (error: Exception) {
            recordNativeDiagnostic("readFlacMetadata", error)
            null
        }
    }

    private fun readFullyOrFalse(stream: java.io.InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val count = stream.read(target, offset, target.size - offset)
            if (count <= 0) return false
            offset += count
        }
        return true
    }

    private fun skipFully(stream: java.io.InputStream, byteCount: Long) {
        var remaining = byteCount
        val buffer = ByteArray(16 * 1024)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = stream.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read < 0) throw java.io.EOFException("FLAC metadata incompleto")
                remaining -= read.toLong()
            }
        }
    }

    private fun loadArtwork(rawUri: String): String? {
        val directory = File(cacheDir, "embedded_artwork")
        if (!directory.exists()) directory.mkdirs()
        val target = File(directory, rawUri.hashCode().toUInt().toString() + ".jpg")
        if (target.isFile && target.length() > 0) return target.absolutePath
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, Uri.parse(rawUri))
            val bytes = retriever.embeddedPicture ?: return null
            if (bytes.size > 8 * 1024 * 1024) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            try {
                FileOutputStream(target).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            } finally { bitmap.recycle() }
            if (target.isFile && target.length() > 0) target.absolutePath else null
        } catch (error: Exception) {
            recordNativeDiagnostic("loadArtwork", error)
            null
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    private fun hasMediaAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return Build.VERSION.SDK_INT < 23 ||
            checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun deduplicateTracks(tracks: List<Map<String, Any>>): List<Map<String, Any>> {
        val indexByUri = HashMap<String, Int>()
        val indexByFingerprint = HashMap<String, Int>()
        val unique = mutableListOf<MutableMap<String, Any>>()
        val placeholders = setOf(
            "", "0", "sin título", "artista desconocido", "álbum desconocido"
        )

        fun mergeMetadata(target: MutableMap<String, Any>, incoming: Map<String, Any>) {
            incoming.forEach { (key, value) ->
                if (key == "uri") return@forEach
                val current = target[key]?.toString()?.trim().orEmpty()
                val next = value.toString().trim()
                val currentIsPlaceholder = current.lowercase() in placeholders
                val nextIsUseful = next.isNotEmpty() && next.lowercase() !in placeholders
                if (current.isEmpty() || (currentIsPlaceholder && nextIsUseful)) {
                    target[key] = value
                }
            }
        }

        tracks.forEach { track ->
            val uri = track["uri"]?.toString().orEmpty()
            if (uri.isBlank()) return@forEach

            val title = track["title"]?.toString().orEmpty().trim().lowercase()
            val artist = track["artist"]?.toString().orEmpty().trim().lowercase()
            val album = track["album"]?.toString().orEmpty().trim().lowercase()
            val format = track["format"]?.toString().orEmpty().trim().lowercase()
            val duration = (track["durationMs"] as? Number)?.toLong() ?: 0L
            // Do not include file size: SAF providers may report 0 even when
            // MediaStore reports the real size for the same physical audio file.
            val fingerprint = if (duration > 0L && title.isNotBlank()) {
                listOf(title, artist, album, format, duration.toString()).joinToString("|")
            } else {
                uri
            }

            val existingIndex = indexByUri[uri] ?: indexByFingerprint[fingerprint]
            if (existingIndex != null) {
                mergeMetadata(unique[existingIndex], track)
                indexByUri[uri] = existingIndex
                indexByFingerprint[fingerprint] = existingIndex
            } else {
                val newIndex = unique.size
                unique += track.toMutableMap()
                indexByUri[uri] = newIndex
                indexByFingerprint[fingerprint] = newIndex
            }
        }
        return unique
    }

    private fun scanLibrarySources(): List<Map<String, Any>> {
        val selectedFolderTracks = scanFolder()
        val deviceTracks = if (hasMediaAudioPermission()) scanMediaStoreAudio() else emptyList()
        val combined = deduplicateTracks(deviceTracks + selectedFolderTracks)

        if (hasMediaAudioPermission()) {
            val persisted = JSONArray()
            combined.forEach { track ->
                persisted.put(JSONObject().apply {
                    listOf("uri", "title", "artist", "album", "format", "year", "genre", "albumArtist").forEach { key ->
                        put(key, track[key]?.toString() ?: "")
                    }
                    put("durationMs", (track["durationMs"] as? Number)?.toInt() ?: 0)
                    put("trackNumber", (track["trackNumber"] as? Number)?.toInt() ?: 0)
                    // MediaStore metadata is refreshed on each explicit scan.
                    put("modified", 0)
                    put("size", (track["size"] as? Number)?.toLong() ?: 0L)
                })
            }
            prefs.edit().putString("tracks_cache", persisted.toString()).apply()
        }
        return combined
    }

    private fun scanMediaStoreAudio(): List<Map<String, Any>> {
        val supportedExtensions = setOf("flac", "mp3", "wav", "ogg", "opus", "m4a", "aac", "aiff")
        val volumes = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.getExternalVolumeNames(this)
        } else {
            setOf("external")
        }
        val tracks = mutableListOf<Map<String, Any>>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.SIZE
        )

        volumes.forEach { volume ->
            val collection = if (Build.VERSION.SDK_INT >= 29) {
                MediaStore.Audio.Media.getContentUri(volume)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            try {
                contentResolver.query(
                    collection,
                    projection,
                    null,
                    null,
                    "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val yearColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                    val trackColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                    val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    while (cursor.moveToNext()) {
                        val displayName = cursor.getString(nameColumn) ?: continue
                        val extension = displayName.substringAfterLast('.', "").lowercase()
                        if (extension !in supportedExtensions) continue
                        val id = cursor.getLong(idColumn)
                        val uri = ContentUris.withAppendedId(collection, id).toString()
                        val rawTrack = cursor.getString(trackColumn).orEmpty()
                        tracks += mapOf(
                            "uri" to uri,
                            "title" to cursor.getString(titleColumn).orEmpty().ifBlank {
                                displayName.substringBeforeLast('.')
                            },
                            "artist" to cursor.getString(artistColumn).orEmpty().ifBlank { "Artista desconocido" },
                            "album" to cursor.getString(albumColumn).orEmpty().ifBlank { "Álbum desconocido" },
                            "durationMs" to cursor.getLong(durationColumn).coerceAtLeast(0L).toInt(),
                            "format" to extension,
                            "year" to cursor.getString(yearColumn).orEmpty(),
                            "genre" to "",
                            "albumArtist" to "",
                            ("trackNumber" to (rawTrack.substringBefore('/').toIntOrNull() ?: 0)),
                            "size" to cursor.getLong(sizeColumn).coerceAtLeast(0L)
                        )
                    }
                }
            } catch (_: SecurityException) {
                // A removable volume can be unavailable or not granted by Android.
            } catch (_: Exception) {
                // Ignore one unavailable volume and continue scanning the others.
            }
        }
        return tracks
    }

    private fun scanFolder(): List<Map<String, Any>> {
        val raw = prefs.getString("tree_uri", null) ?: return emptyList()
        val root = DocumentFile.fromTreeUri(this, Uri.parse(raw)) ?: return emptyList()
        val previous = JSONArray(prefs.getString("tracks_cache", "[]"))
        val cache = HashMap<String, JSONObject>()
        for (index in 0 until previous.length()) {
            val item = previous.optJSONObject(index) ?: continue
            val uri = item.optString("uri")
            if (uri.isNotBlank()) cache[uri] = item
        }
        val found = mutableListOf<Map<String, Any>>()
        val visitedDirectories = mutableSetOf<String>()
        val visitedFiles = mutableSetOf<String>()
        val persisted = JSONArray()
        val extensions = setOf("flac", "mp3", "wav", "ogg", "opus", "m4a", "aac", "aiff")

        fun walk(directory: DocumentFile) {
            // SAF providers can expose the same directory through repeated document entries.
            if (!visitedDirectories.add(directory.uri.normalizeScheme().toString())) return
            directory.listFiles().forEach { file ->
                if (file.isDirectory) {
                    walk(file)
                    return@forEach
                }
                val extension = file.name?.substringAfterLast('.', "")?.lowercase() ?: ""
                if (!file.isFile || extension !in extensions) return@forEach

                val uri = file.uri.toString()
                if (!visitedFiles.add(file.uri.normalizeScheme().toString())) return@forEach
                val modified = file.lastModified()
                val size = file.length()
                val old = cache[uri]
                // Some SAF document providers report 0 for size/lastModified.
                // Those values cannot safely validate a cached entry, so re-read metadata.
                val metadata = if (old != null && modified > 0L && size > 0L &&
                    old.optLong("modified") == modified && old.optLong("size") == size
                ) old else readMetadata(file, extension, modified, size)

                if (metadata != null) {
                    persisted.put(metadata)
                    found += mapOf(
                        "uri" to uri,
                        "title" to metadata.optString("title", "Sin título"),
                        "artist" to metadata.optString("artist", "Artista desconocido"),
                        "album" to metadata.optString("album", "Álbum desconocido"),
                        "durationMs" to metadata.optInt("durationMs", 0),
                        "format" to extension,
                        "year" to metadata.optString("year", ""),
                        "genre" to metadata.optString("genre", ""),
                        "albumArtist" to metadata.optString("albumArtist", ""),
                        "trackNumber" to metadata.optInt("trackNumber", 0),
                        "size" to size
                    )
                }
            }
        }

        walk(root)
        val uniqueTracks = deduplicateTracks(found)
        val uniqueUris = uniqueTracks.mapNotNull { it["uri"]?.toString() }.toSet()
        val uniqueCache = JSONArray()
        for (index in 0 until persisted.length()) {
            val item = persisted.optJSONObject(index) ?: continue
            if (item.optString("uri") in uniqueUris) uniqueCache.put(item)
        }
        prefs.edit().putString("tracks_cache", uniqueCache.toString()).apply()
        return uniqueTracks
    }

    private fun readMetadata(
        file: DocumentFile, extension: String, modified: Long, size: Long
    ): JSONObject? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, file.uri)
            JSONObject().apply {
                put("uri", file.uri.toString())
                put("title", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?: file.name?.substringBeforeLast('.') ?: "Sin título")
                put("artist", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: "Artista desconocido")
                put("album", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?: "Álbum desconocido")
                put("durationMs", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0)
                put("format", extension)
                put("year", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR) ?: "")
                put("genre", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE) ?: "")
                put("albumArtist", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: "")
                put("trackNumber", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.toIntOrNull() ?: 0)
                put("modified", modified)
                put("size", size)
            }
        } catch (error: Exception) {
            recordNativeDiagnostic("readTrackMetadata", error)
            null
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }
}
