package com.musicaplayer

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.media.MediaMetadataRetriever
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.security.MessageDigest
import androidx.documentfile.provider.DocumentFile
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    private val requestFolder = 4107
    private val requestNotifications = 4108
    private var pending: MethodChannel.Result? = null
    private val scanExecutor = Executors.newSingleThreadExecutor()
    // Artwork decoding is isolated so a library scan never waits behind image work.
    private val artworkExecutor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("musica_local_library", MODE_PRIVATE) }

    /**
     * Android 13+ requires a runtime notification permission. Playback may still
     * start when permission is denied, but the user is asked before the first
     * foreground playback session so media controls can appear in the shade.
     */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                requestNotifications
            )
        }
    }

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        MethodChannel(engine.dartExecutor.binaryMessenger, "com.musicaplayer/native").setMethodCallHandler { call, result ->
            when (call.method) {
                "chooseFolder" -> chooseFolder(result)
                "hasFolder" -> result.success(prefs.getString("tree_uri", null) != null)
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
                    else artworkExecutor.execute {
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
                            putStringArrayListExtra("albums", call.argument<ArrayList<String>>("albums") ?: arrayListOf())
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
        artworkExecutor.shutdownNow()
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
                    "artist" to item.optString("artist", "Artista desconocido"),
                    "album" to item.optString("album", "Álbum desconocido")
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
            listOf("uri", "title", "artist", "album", "format", "year", "genre", "albumArtist", "isrc", "composer", "lyricist", "lyrics", "comment", "publisher", "copyright", "trackTotal", "discNumber", "discTotal", "bpm", "label", "catalogNumber", "barcode").forEach { key ->
                val value = item.optString(key, "")
                if (value.isNotEmpty()) row[key] = value
            }
            row["durationMs"] = item.optInt("durationMs", 0)
            row["trackNumber"] = item.optInt("trackNumber", 0)
            item.optJSONObject("tags")?.let { tags ->
                row["tags"] = (tags.keys().asSequence().mapNotNull { key ->
                    key to tags.optString(key).takeIf(String::isNotBlank)
                }.toMap())
            }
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
        val source = Uri.parse(rawUri)
        val document = DocumentFile.fromSingleUri(this, source)
        val revision = "${document?.lastModified() ?: 0L}:${document?.length() ?: 0L}"
        val cacheKey = MessageDigest.getInstance("SHA-256")
            .digest("$rawUri|$revision".toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
        val target = File(directory, "$cacheKey.jpg")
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

    private fun deduplicateTracks(tracks: List<Map<String, Any>>): List<Map<String, Any>> {
        // A physical file is identified by its SAF URI, not by its tags.
        // Two different files may intentionally contain the same recording,
        // so title/artist/duration fingerprints must never collapse them.
        val indexByUri = HashMap<String, Int>()
        val unique = mutableListOf<MutableMap<String, Any>>()
        val placeholders = setOf(
            "", "0", "sin título", "artista desconocido", "álbum desconocido"
        )

        tracks.forEach { track ->
            val uri = track["uri"]?.toString().orEmpty()
            if (uri.isBlank()) return@forEach
            val normalizedUri = Uri.parse(uri).normalizeScheme().toString()
            val existingIndex = indexByUri[normalizedUri]
            if (existingIndex != null) {
                val target = unique[existingIndex]
                track.forEach { (key, value) ->
                    if (key != "uri") {
                        val current = target[key]?.toString()?.trim().orEmpty()
                        val next = value.toString().trim()
                        if (current.isEmpty() ||
                            (current.lowercase() in placeholders && next.isNotEmpty() &&
                                next.lowercase() !in placeholders)
                        ) {
                            target[key] = value
                        }
                    }
                }
            } else {
                indexByUri[normalizedUri] = unique.size
                unique += track.toMutableMap()
            }
        }
        return unique
    }

    // La biblioteca se limita estrictamente al árbol SAF autorizado por el usuario.
    private fun scanLibrarySources(): List<Map<String, Any>> = scanFolder()

    private fun scanFolder(): List<Map<String, Any>> {
        val raw = prefs.getString("tree_uri", null)
            ?: throw IllegalStateException("No hay una carpeta de música seleccionada")
        val root = DocumentFile.fromTreeUri(this, Uri.parse(raw))
            ?: throw IllegalStateException("No se pudo abrir la carpeta SAF guardada")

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
        val pendingDirectories = java.util.ArrayDeque<DocumentFile>()
        val extensions = setOf("flac", "mp3", "alac", "wav", "ogg", "opus", "m4a", "aac", "aif", "aiff")
        pendingDirectories.addLast(root)

        // Iterative breadth-first traversal avoids stack overflows on deeply nested
        // SD-card folders. A failed directory listing aborts the snapshot so that
        // an incomplete SAF traversal can never erase valid cached library entries.
        while (pendingDirectories.isNotEmpty()) {
            val directory = pendingDirectories.removeFirst()
            val directoryKey = directory.uri.normalizeScheme().toString()
            if (!visitedDirectories.add(directoryKey)) continue

            val children = try {
                directory.listFiles()
            } catch (error: Exception) {
                recordNativeDiagnostic("listSafDirectory", error)
                throw IllegalStateException(
                    "No se pudo leer una carpeta de la biblioteca; se conservó la biblioteca anterior",
                    error
                )
            }

            for (file in children) {
                if (file.isDirectory) {
                    pendingDirectories.addLast(file)
                    continue
                }

                val extension = file.name?.substringAfterLast('.', "")?.lowercase() ?: ""
                if (!file.isFile || extension !in extensions) continue

                val uri = file.uri.toString()
                if (!visitedFiles.add(file.uri.normalizeScheme().toString())) continue
                val modified = file.lastModified()
                val size = file.length()
                val old = cache[uri]
                // Some SAF providers report 0 for size/lastModified. Those values
                // cannot validate a cache entry, so metadata is read again.
                val metadata = if (old != null && modified > 0L && size > 0L &&
                    old.optLong("modified") == modified && old.optLong("size") == size
                ) {
                    old
                } else {
                    // Keep the previous usable catalog entry if Android's
                    // metadata retriever cannot parse a damaged or uncommon file.
                    // The file remains visible and can still be tried by Media3.
                    readMetadata(file, extension, modified, size) ?: old?.let { cached ->
                        JSONObject(cached.toString()).apply {
                            put("modified", modified)
                            put("size", size)
                        }
                    }
                }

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
                        "isrc" to metadata.optString("isrc", ""),
                        "composer" to metadata.optString("composer", ""),
                        "lyricist" to metadata.optString("lyricist", ""),
                        "lyrics" to metadata.optString("lyrics", ""),
                        "comment" to metadata.optString("comment", ""),
                        "publisher" to metadata.optString("publisher", ""),
                        "copyright" to metadata.optString("copyright", ""),
                        "trackTotal" to metadata.optString("trackTotal", ""),
                        "discNumber" to metadata.optString("discNumber", ""),
                        "discTotal" to metadata.optString("discTotal", ""),
                        "bpm" to metadata.optString("bpm", ""),
                        "label" to metadata.optString("label", ""),
                        "catalogNumber" to metadata.optString("catalogNumber", ""),
                        "barcode" to metadata.optString("barcode", ""),
                        "tags" to metadata.optJSONObject("tags")?.let { tags ->
                            tags.keys().asSequence().mapNotNull { key -> key to tags.optString(key) }.toMap()
                        }.orEmpty(),
                        "size" to size
                    )
                }
            }
        }

        val uniqueTracks = deduplicateTracks(found)
        val uniqueUris = uniqueTracks.mapNotNull { it["uri"]?.toString() }.toSet()
        val uniqueCache = JSONArray()
        for (index in 0 until persisted.length()) {
            val item = persisted.optJSONObject(index) ?: continue
            if (item.optString("uri") in uniqueUris) uniqueCache.put(item)
        }
        // Commit only after every directory was listed successfully.
        prefs.edit().putString("tracks_cache", uniqueCache.toString()).apply()
        return uniqueTracks
    }

    private fun parseFlacVorbisComments(metadata: ByteArray): Map<String, String> {
        if (metadata.size < 12 ||
            !metadata.copyOfRange(0, 4).contentEquals(byteArrayOf(0x66, 0x4c, 0x61, 0x43))
        ) return emptyMap()

        return try {
            val buffer = java.nio.ByteBuffer.wrap(metadata, 8, metadata.size - 8)
                .slice().order(java.nio.ByteOrder.LITTLE_ENDIAN)
            if (buffer.remaining() < 4) return emptyMap()
            val vendorLength = buffer.int.toLong()
            if (vendorLength < 0L || vendorLength > buffer.remaining() - 4L) return emptyMap()
            buffer.position(buffer.position() + vendorLength.toInt())
            val count = buffer.int
            if (count < 0 || count > 100_000) return emptyMap()

            val comments = linkedMapOf<String, String>()
            var index = 0
            while (index < count && buffer.remaining() >= 4) {
                val valueLength = buffer.int.toLong()
                if (valueLength < 0L || valueLength > buffer.remaining().toLong()) break
                val bytes = ByteArray(valueLength.toInt())
                buffer.get(bytes)
                val separator = bytes.indexOf('='.code.toByte())
                if (separator > 0 && separator < bytes.lastIndex) {
                    val key = bytes.copyOfRange(0, separator)
                        .toString(Charsets.UTF_8).trim().uppercase()
                    val value = bytes.copyOfRange(separator + 1, bytes.size)
                        .toString(Charsets.UTF_8).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) comments.putIfAbsent(key, value)
                }
                index++
            }
            comments
        } catch (error: Exception) {
            recordNativeDiagnostic("parseFlacVorbisComments", error)
            emptyMap()
        }
    }

    private fun embeddedMetadataFallback(
        file: DocumentFile, extension: String, comments: Map<String, String>,
        modified: Long, size: Long
    ): JSONObject? {
        if (comments.isEmpty()) return null
        fun tag(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { key -> comments[key]?.takeIf { it.isNotBlank() } }
        return JSONObject().apply {
            put("uri", file.uri.toString())
            put("title", tag("TITLE") ?: file.name?.substringBeforeLast('.') ?: "Sin título")
            put("artist", tag("ARTIST") ?: "Artista desconocido")
            put("album", tag("ALBUM") ?: "Álbum desconocido")
            put("durationMs", 0)
            put("format", extension)
            put("year", tag("DATE", "YEAR", "ORIGINALDATE") ?: "")
            put("genre", tag("GENRE") ?: "")
            put("albumArtist", tag("ALBUMARTIST", "ALBUM_ARTIST", "ENSEMBLE") ?: "")
            put("trackNumber", tag("TRACKNUMBER", "TRACK")?.substringBefore('/')?.toIntOrNull() ?: 0)
            put("isrc", tag("ISRC") ?: "")
            put("composer", tag("COMPOSER") ?: "")
            put("lyricist", tag("LYRICIST", "TEXT") ?: "")
            put("lyrics", tag("SYNCEDLYRICS", "SYNCED LYRICS", "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS") ?: "")
            put("comment", tag("COMMENT", "DESCRIPTION") ?: "")
            put("publisher", tag("PUBLISHER", "LABEL") ?: "")
            put("copyright", tag("COPYRIGHT") ?: "")
            put("trackTotal", tag("TRACKTOTAL", "TOTALTRACKS") ?: "")
            put("discNumber", tag("DISCNUMBER", "DISC", "DISKNUMBER") ?: "")
            put("discTotal", tag("DISCTOTAL", "TOTALDISCS") ?: "")
            put("bpm", tag("BPM", "TEMPO") ?: "")
            put("label", tag("LABEL", "PUBLISHER") ?: "")
            put("catalogNumber", tag("CATALOGNUMBER", "CATALOG") ?: "")
            put("barcode", tag("BARCODE", "UPC", "EAN") ?: "")
            put("tags", JSONObject(comments))
            put("modified", modified)
            put("size", size)
        }
    }


    /**
     * Reads embedded ID3v2 metadata directly from the selected SAF document.
     * The parser is deliberately bounded: it reads only the ID3 tag at the
     * beginning of an MP3 and never buffers the audio payload.
     */
    private fun readMp3Id3Tags(file: DocumentFile): Map<String, String> {
        return try {
            contentResolver.openInputStream(file.uri)?.use { input ->
                val header = ByteArray(10)
                if (!readFullyOrFalse(input, header) ||
                    header[0] != 0x49.toByte() || header[1] != 0x44.toByte() ||
                    header[2] != 0x33.toByte()
                ) return emptyMap()

                val major = header[3].toInt() and 0xff
                if (major !in 2..4) return emptyMap()
                val flags = header[5].toInt() and 0xff
                fun synchsafe(bytes: ByteArray, offset: Int): Int {
                    if (offset + 4 > bytes.size) return -1
                    val a = bytes[offset].toInt() and 0xff
                    val b = bytes[offset + 1].toInt() and 0xff
                    val c = bytes[offset + 2].toInt() and 0xff
                    val d = bytes[offset + 3].toInt() and 0xff
                    if ((a or b or c or d) and 0x80 != 0) return -1
                    return (a shl 21) or (b shl 14) or (c shl 7) or d
                }
                val tagSize = synchsafe(header, 6)
                if (tagSize < 0 || tagSize > MAX_ID3_TAG_BYTES) return emptyMap()
                val tag = ByteArray(tagSize)
                if (!readFullyOrFalse(input, tag)) return emptyMap()

                var body = if (flags and 0x80 != 0) removeId3Unsynchronization(tag) else tag
                var offset = 0
                if (flags and 0x40 != 0 && body.size >= 4) {
                    val extendedSize = if (major == 4) synchsafe(body, 0)
                        else java.nio.ByteBuffer.wrap(body, 0, 4).order(java.nio.ByteOrder.BIG_ENDIAN).int
                    if (extendedSize > 0) {
                        offset = if (major == 4) extendedSize else 4 + extendedSize
                    }
                }

                val result = linkedMapOf<String, String>()
                while (offset < body.size) {
                    val headerLength = if (major == 2) 6 else 10
                    if (offset + headerLength > body.size) break
                    val idLength = if (major == 2) 3 else 4
                    val frameId = String(body, offset, idLength, Charsets.ISO_8859_1)
                    if (frameId.all { it == '\u0000' }) break
                    if (frameId.any { it.code !in 0x20..0x5a }) break

                    val frameSize = when {
                        major == 2 -> {
                            ((body[offset + 3].toInt() and 0xff) shl 16) or
                                ((body[offset + 4].toInt() and 0xff) shl 8) or
                                (body[offset + 5].toInt() and 0xff)
                        }
                        major == 4 -> synchsafe(body, offset + 4)
                        else -> java.nio.ByteBuffer.wrap(body, offset + 4, 4)
                            .order(java.nio.ByteOrder.BIG_ENDIAN).int
                    }
                    if (frameSize <= 0 || frameSize > body.size - offset - headerLength) break
                    val frameStart = offset + headerLength
                    val frame = body.copyOfRange(frameStart, frameStart + frameSize)
                    offset = frameStart + frameSize

                    // Skip compressed/encrypted frames; they cannot be safely
                    // interpreted without additional transforms.
                    if (major >= 3 && frame.size > 0) {
                        val formatFlags = body[frameStart - 1].toInt() and 0xff
                        if ((major == 3 && formatFlags and 0x00c0 != 0) ||
                            (major == 4 && formatFlags and 0x0c != 0)
                        ) continue
                    }

                    when (frameId) {
                        "TIT2", "TT2" -> decodeId3Text(frame)?.let { result["TITLE"] = it }
                        "TPE1", "TP1" -> decodeId3Text(frame)?.let { result["ARTIST"] = it }
                        "TALB", "TAL" -> decodeId3Text(frame)?.let { result["ALBUM"] = it }
                        "TPE2", "TP2" -> decodeId3Text(frame)?.let { result["ALBUMARTIST"] = it }
                        "TDRC", "TYER", "TYE" -> decodeId3Text(frame)?.let { result["DATE"] = it }
                        "TCON", "TCO" -> decodeId3Text(frame)?.let { result["GENRE"] = it }
                        "TRCK", "TRK" -> decodeId3Text(frame)?.let {
                            result["TRACKNUMBER"] = it.substringBefore('/')
                            it.substringAfter('/', "").takeIf(String::isNotBlank)?.let { total ->
                                result["TRACKTOTAL"] = total
                            }
                        }
                        "TPOS", "TPA" -> decodeId3Text(frame)?.let {
                            result["DISCNUMBER"] = it.substringBefore('/')
                            it.substringAfter('/', "").takeIf(String::isNotBlank)?.let { total ->
                                result["DISCTOTAL"] = total
                            }
                        }
                        "TSRC", "TRC" -> decodeId3Text(frame)?.let { result["ISRC"] = it }
                        "TCOM", "TCM" -> decodeId3Text(frame)?.let { result["COMPOSER"] = it }
                        "TEXT", "TXT" -> decodeId3Text(frame)?.let { result["LYRICIST"] = it }
                        "TPUB", "TPB" -> decodeId3Text(frame)?.let { result["PUBLISHER"] = it }
                        "TCOP", "TCR" -> decodeId3Text(frame)?.let { result["COPYRIGHT"] = it }
                        "TBPM", "TBP" -> decodeId3Text(frame)?.let { result["BPM"] = it }
                        "TXXX", "TXX" -> parseId3UserText(frame)?.let { (key, value) ->
                            result[key.uppercase()] = value
                        }
                        "USLT", "ULT" -> parseId3UnsynchronizedLyrics(frame)?.let {
                            result["UNSYNCEDLYRICS"] = it
                            if (result["LYRICS"].isNullOrBlank()) result["LYRICS"] = it
                        }
                        "SYLT", "SLT" -> parseId3SynchronizedLyrics(frame)?.let {
                            result["SYNCEDLYRICS"] = it
                            result["LYRICS"] = it
                        }
                        "COMM", "COM" -> parseId3Comment(frame)?.let { result["COMMENT"] = it }
                    }
                    if (frameId == "USLT" || frameId == "ULT") {
                        result[frameId] = result["UNSYNCEDLYRICS"].orEmpty()
                    } else if (frameId == "SYLT" || frameId == "SLT") {
                        result[frameId] = result["SYNCEDLYRICS"].orEmpty()
                    } else if (frameId.startsWith("T") && frameId != "TXXX" && frameId != "TXX") {
                        result[frameId] = decodeId3Text(frame).orEmpty()
                    }
                }
                result
            } ?: emptyMap()
        } catch (error: Exception) {
            recordNativeDiagnostic("readMp3Id3Tags", error)
            emptyMap()
        }
    }

    private fun removeId3Unsynchronization(source: ByteArray): ByteArray {
        val output = ByteArrayOutputStream(source.size)
        var index = 0
        while (index < source.size) {
            val current = source[index]
            output.write(current.toInt())
            if (current == 0xff.toByte() && index + 1 < source.size &&
                source[index + 1] == 0.toByte()
            ) index++
            index++
        }
        return output.toByteArray()
    }

    private fun decodeId3Text(frame: ByteArray): String? {
        if (frame.isEmpty()) return null
        val encoding = frame[0].toInt() and 0xff
        val value = decodeId3String(frame, 1, frame.size, encoding).trim('\u0000', ' ', '\r', '\n')
        return value.takeIf(String::isNotBlank)
    }

    private fun decodeId3String(
        bytes: ByteArray, start: Int, end: Int, encoding: Int
    ): String {
        if (start >= end) return ""
        val charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(bytes, start, end - start, charset)
    }

    private fun id3TerminatorEnd(bytes: ByteArray, start: Int, end: Int, encoding: Int): Int {
        val wide = encoding == 1 || encoding == 2
        var index = start
        while (index < end) {
            if (bytes[index] == 0.toByte()) {
                if (!wide || index + 1 >= end || bytes[index + 1] == 0.toByte()) {
                    return if (wide) index + 2 else index + 1
                }
            }
            index += if (wide) 2 else 1
        }
        return end
    }

    private fun parseId3UserText(frame: ByteArray): Pair<String, String>? {
        if (frame.isEmpty()) return null
        val encoding = frame[0].toInt() and 0xff
        val end = id3TerminatorEnd(frame, 1, frame.size, encoding)
        val keyEnd = if (encoding == 1 || encoding == 2) (end - 2).coerceAtLeast(1) else (end - 1).coerceAtLeast(1)
        val key = decodeId3String(frame, 1, keyEnd, encoding).trim()
        val value = decodeId3String(frame, end.coerceAtMost(frame.size), frame.size, encoding).trim()
        return if (key.isNotBlank() && value.isNotBlank()) key to value else null
    }

    private fun parseId3UnsynchronizedLyrics(frame: ByteArray): String? {
        if (frame.size < 5) return null
        val encoding = frame[0].toInt() and 0xff
        val descriptorEnd = id3TerminatorEnd(frame, 4, frame.size, encoding)
        val value = decodeId3String(frame, descriptorEnd.coerceAtMost(frame.size), frame.size, encoding)
            .trim('\u0000', '\r', '\n', ' ')
        return value.takeIf(String::isNotBlank)
    }

    private fun parseId3Comment(frame: ByteArray): String? {
        if (frame.size < 5) return null
        val encoding = frame[0].toInt() and 0xff
        val descriptorEnd = id3TerminatorEnd(frame, 4, frame.size, encoding)
        val value = decodeId3String(frame, descriptorEnd.coerceAtMost(frame.size), frame.size, encoding)
            .trim('\u0000', '\r', '\n', ' ')
        return value.takeIf(String::isNotBlank)
    }

    private fun parseId3SynchronizedLyrics(frame: ByteArray): String? {
        if (frame.size < 10) return null
        val encoding = frame[0].toInt() and 0xff
        val timestampFormat = frame[4].toInt() and 0xff
        val descriptorEnd = id3TerminatorEnd(frame, 6, frame.size, encoding)
        var cursor = descriptorEnd.coerceAtMost(frame.size)
        val lines = mutableListOf<String>()
        while (cursor < frame.size) {
            val textEnd = id3TerminatorEnd(frame, cursor, frame.size, encoding)
            val textEndExclusive = if (encoding == 1 || encoding == 2) (textEnd - 2).coerceAtLeast(cursor) else (textEnd - 1).coerceAtLeast(cursor)
            val lyric = decodeId3String(frame, cursor, textEndExclusive, encoding)
                .replace('\u0000', ' ').trim()
            cursor = textEnd
            if (cursor + 4 > frame.size) break
            val timestamp = ((frame[cursor].toLong() and 0xff) shl 24) or
                ((frame[cursor + 1].toLong() and 0xff) shl 16) or
                ((frame[cursor + 2].toLong() and 0xff) shl 8) or
                (frame[cursor + 3].toLong() and 0xff)
            cursor += 4
            if (lyric.isNotEmpty() && timestamp >= 0L) {
                val millis = if (timestampFormat == 2) timestamp * 1000L / 75L else timestamp
                val minutes = millis / 60_000L
                val seconds = (millis % 60_000L) / 1000.0
                lines += String.format(java.util.Locale.ROOT, "[%02d:%05.2f]%s", minutes, seconds, lyric)
            }
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun readMetadata(
        file: DocumentFile, extension: String, modified: Long, size: Long
    ): JSONObject? {
        val retriever = MediaMetadataRetriever()
        val embeddedTags = when (extension) {
            "flac" -> readFlacMetadata(file.uri.toString())?.let(::parseFlacVorbisComments).orEmpty()
            "mp3" -> readMp3Id3Tags(file)
            else -> emptyMap()
        }
        return try {
            retriever.setDataSource(this, file.uri)
            fun tag(vararg keys: String): String? =
                keys.firstNotNullOfOrNull { key -> embeddedTags[key]?.takeIf { it.isNotBlank() } }
            val retrieverTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val retrieverArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val retrieverAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val retrieverYear = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
            val retrieverGenre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            val retrieverAlbumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            val retrieverTrack = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
            JSONObject().apply {
                put("uri", file.uri.toString())
                put("title", tag("TITLE") ?: retrieverTitle
                    ?: file.name?.substringBeforeLast('.') ?: "Sin título")
                put("artist", tag("ARTIST") ?: retrieverArtist ?: "Artista desconocido")
                put("album", tag("ALBUM") ?: retrieverAlbum ?: "Álbum desconocido")
                put("durationMs", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0)
                put("format", extension)
                put("year", tag("DATE", "YEAR", "ORIGINALDATE") ?: retrieverYear ?: "")
                put("genre", tag("GENRE") ?: retrieverGenre ?: "")
                put("albumArtist", tag("ALBUMARTIST", "ALBUM_ARTIST", "ENSEMBLE") ?: retrieverAlbumArtist ?: "")
                put("trackNumber", (tag("TRACKNUMBER", "TRACK") ?: retrieverTrack)
                    ?.substringBefore('/')?.toIntOrNull() ?: 0)
                put("isrc", tag("ISRC") ?: "")
                put("composer", tag("COMPOSER") ?: "")
                put("lyricist", tag("LYRICIST", "TEXT") ?: "")
                put("lyrics", tag("SYNCEDLYRICS", "SYNCED LYRICS", "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS") ?: "")
                put("comment", tag("COMMENT", "DESCRIPTION") ?: "")
                put("publisher", tag("PUBLISHER", "LABEL") ?: "")
                put("copyright", tag("COPYRIGHT") ?: "")
                put("trackTotal", tag("TRACKTOTAL", "TOTALTRACKS") ?: "")
                put("discNumber", tag("DISCNUMBER", "DISC", "DISKNUMBER") ?: "")
                put("discTotal", tag("DISCTOTAL", "TOTALDISCS") ?: "")
                put("bpm", tag("BPM", "TEMPO") ?: "")
                put("label", tag("LABEL", "PUBLISHER") ?: "")
                put("catalogNumber", tag("CATALOGNUMBER", "CATALOG") ?: "")
                put("barcode", tag("BARCODE", "UPC", "EAN") ?: "")
                put("tags", JSONObject(embeddedTags))
                put("modified", modified)
                put("size", size)
            }
        } catch (error: Exception) {
            val fallback = embeddedMetadataFallback(file, extension, embeddedTags, modified, size)
            if (fallback == null) recordNativeDiagnostic("readTrackMetadata", error)
            fallback
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }
}
