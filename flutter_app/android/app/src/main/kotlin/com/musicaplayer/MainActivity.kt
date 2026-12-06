package com.musicaplayer

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID
import java.util.Locale
import java.util.ArrayDeque
import android.media.MediaMetadataRetriever
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.security.MessageDigest
import androidx.documentfile.provider.DocumentFile
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.EventChannel
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    private val notificationPermissionRequest = 5201

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) return

        val permissionPrefs = getSharedPreferences("musica_permissions", MODE_PRIVATE)
        if (permissionPrefs.getBoolean("notification_prompt_shown", false)) return
        permissionPrefs.edit().putBoolean("notification_prompt_shown", true).apply()
        requestPermissions(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            notificationPermissionRequest
        )
    }
    private data class SafChildEntry(
        val uri: Uri,
        val name: String,
        val mimeType: String,
        val modified: Long,
        val size: Long
    ) {
        val isDirectory: Boolean
            get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    }

    private data class ScanCandidate(
        val file: DocumentFile,
        val extension: String,
        val uri: String,
        val modified: Long,
        val size: Long,
        val cached: JSONObject?
    )

    private data class ScanCandidateResult(
        val metadata: JSONObject?,
        val size: Long,
        val metadataNeedsRefresh: Boolean,
        val cacheHit: Boolean,
        val fileStatMs: Long,
        val metadataReadMs: Long,
        val metadataFailed: Boolean
    )

    private val AUDIO_EXT = setOf("flac", "mp3", "wav", "ogg", "opus", "m4a", "aac", "aif", "aiff")
    private val requestFolder = 4107
    private var pending: MethodChannel.Result? = null
    private val scanExecutor = Executors.newSingleThreadExecutor()
    // SAF document providers can be slow. Process a small bounded batch of
    // file stats/metadata reads in parallel, without competing with artwork.
    private val metadataExecutor = Executors.newFixedThreadPool(4)
    // Keep artwork work isolated from SAF scanning, with two bounded workers
    // so a burst of visible covers does not serialize every decode behind one
    // slow document provider. Each decode is downsampled before it is written.
    private val artworkExecutor = Executors.newFixedThreadPool(2)
    private val prefs by lazy { getSharedPreferences("musica_local_library", MODE_PRIVATE) }

    /** Persiste el request activo antes de iniciar el servicio Media3. */
    private fun beginPlaybackRequest(requestId: String) {
        getSharedPreferences("musica_playback_status", MODE_PRIVATE).edit()
            .putString("request_id", requestId)
            .putString("state", "buffering")
            .remove("error")
            .remove("details")
            .putLong("updated_at", System.currentTimeMillis())
            .commit()
    }

    /** Envía las colas por memoria compartida y evita el límite Binder de 1 MB. */
    private fun buildQueueIntent(call: MethodCall, serviceAction: String): Intent {
        val payload = MusicaPlaybackService.QueuePayload(
            call.argument<ArrayList<String>>("uris") ?: arrayListOf(),
            call.argument<ArrayList<String>>("titles") ?: arrayListOf(),
            call.argument<ArrayList<String>>("artists") ?: arrayListOf(),
            call.argument<ArrayList<String>>("albums") ?: arrayListOf()
        )
        return Intent(this, MusicaPlaybackService::class.java).apply {
            action = serviceAction
            putExtra(
                MusicaPlaybackService.EXTRA_HANDOFF,
                MusicaPlaybackService.putHandoff(payload)
            )
            putExtra("index", call.argument<Int>("index") ?: 0)
        }
    }

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        EventChannel(
            engine.dartExecutor.binaryMessenger,
            "com.musicaplayer/playback_events"
        ).setStreamHandler(object : EventChannel.StreamHandler {
            private var activeSink: EventChannel.EventSink? = null

            override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                activeSink = events
                PlaybackEvents.attach(
                    events,
                    readPlaybackSnapshot()?.plus("type" to "snapshot")
                )
            }

            override fun onCancel(arguments: Any?) {
                activeSink?.let(PlaybackEvents::detach)
                activeSink = null
            }
        })

        MethodChannel(engine.dartExecutor.binaryMessenger, "com.musicaplayer/native").setMethodCallHandler { call, result ->
            when (call.method) {
                "chooseFolder" -> chooseFolder(result)
                "hasFolder" -> result.success(prefs.getString("tree_uri", null) != null)
                "folderInfo" -> result.success(readFolderInfo())
                "cachedLibrary" -> result.success(readCachedLibrary())
                "listAudioFiles" -> scanExecutor.execute {
                    try {
                        val snapshot = listAudioFilesSaf()
                        runOnUiThread { result.success(snapshot) }
                    } catch (error: Exception) {
                        recordNativeDiagnostic("listAudioFiles", error)
                        runOnUiThread {
                            result.error("list_failed", error.message ?: error.toString(), null)
                        }
                    }
                }
                "readMetadataBatch" -> {
                    val uris = call.argument<List<String>>("uris").orEmpty().take(50)
                    scanExecutor.execute {
                        try {
                            val tasks = uris.map { rawUri ->
                                java.util.concurrent.Callable { readOneMetadata(rawUri) }
                            }
                            val rows = metadataExecutor.invokeAll(tasks).mapIndexed { index, future ->
                                try { future.get() } catch (error: Exception) {
                                    mapOf(
                                        "uri" to uris[index],
                                        "metadataError" to (error.message ?: "metadata_failed"),
                                        "needsRust" to (Uri.parse(uris[index]).lastPathSegment
                                            ?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)
                                            ?.let { it in setOf("flac", "ogg", "opus", "wav") } == true)
                                    )
                                }
                            }
                            runOnUiThread { result.success(rows) }
                        } catch (error: Exception) {
                            recordNativeDiagnostic("readMetadataBatch", error)
                            runOnUiThread {
                                result.error("metadata_batch_failed", error.message ?: error.toString(), null)
                            }
                        }
                    }
                }
                "updateCachedMetadata" -> {
                    val uri = call.argument<String>("uri")
                    val tags = call.argument<Map<String, String>>("tags")
                    if (uri.isNullOrBlank() || tags == null) {
                        result.error("invalid_metadata", "URI o etiquetas inválidas", null)
                    } else {
                        result.success(updateCachedMetadata(uri, tags))
                    }
                }
                "playbackSnapshot" -> result.success(readPlaybackSnapshot())
                "diagnosticsSnapshot" -> result.success(readNativeDiagnostics())
                "clearDiagnostics" -> {
                    getSharedPreferences("musica_diagnostics", MODE_PRIVATE).edit()
                        .remove("native_events").apply()
                    result.success(true)
                }
                "readRustMetadata" -> {
                    val uri = call.argument<String>("uri")
                    val format = call.argument<String>("format")?.lowercase()
                    if (uri.isNullOrBlank() || format !in setOf("flac", "ogg", "opus", "wav")) {
                        result.success(null)
                    } else metadataExecutor.execute {
                        try {
                            val parsedUri = Uri.parse(uri)
                            if (!isSupportedAudioDocument(parsedUri, format)) {
                                throw java.io.FileNotFoundException(
                                    "El documento SAF ya no está accesible o cambió de formato: $uri"
                                )
                            }
                            val metadata = when (format) {
                                "flac" -> readFlacMetadata(uri)
                                "ogg", "opus" -> contentResolver.openInputStream(parsedUri)
                                    ?.use(ContainerCommentParser::readOggComments)
                                "wav" -> contentResolver.openInputStream(parsedUri)
                                    ?.use(ContainerCommentParser::readWavInfo)
                                else -> null
                            }
                            runOnUiThread { result.success(metadata) }
                        } catch (error: Exception) {
                            recordNativeDiagnostic("readRustMetadata", error)
                            runOnUiThread {
                                result.error("metadata_read_failed", error.message ?: error.toString(), null)
                            }
                        }
                    }
                }
                "readFlacMetadata" -> {
                    val uri = call.argument<String>("uri")
                    if (uri.isNullOrBlank()) result.success(null)
                    else metadataExecutor.execute {
                        try {
                            val metadata = readFlacMetadata(uri)
                            runOnUiThread { result.success(metadata) }
                        } catch (error: Exception) {
                            recordNativeDiagnostic("readFlacMetadata", error)
                            runOnUiThread { result.error("flac_metadata_failed", error.message, null) }
                        }
                    }
                }
                "loadArtwork" -> {
                    val uri = call.argument<String>("uri")
                    if (uri.isNullOrBlank()) result.success(null)
                    else artworkExecutor.execute {
                        try {
                            val path = loadArtwork(uri)
                            runOnUiThread { result.success(path) }
                        } catch (error: Exception) {
                            recordNativeDiagnostic("loadArtwork", error)
                            runOnUiThread { result.success(null) }
                        }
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
                "addToQueue" -> {
                    val intent = Intent(this, MusicaPlaybackService::class.java).apply {
                        action = MusicaPlaybackService.ADD_TO_QUEUE
                        putExtra("uri", call.argument<String>("uri"))
                        putExtra("title", call.argument<String>("title"))
                        putExtra("artist", call.argument<String>("artist"))
                        putExtra("album", call.argument<String>("album"))
                    }
                    startService(intent)
                    result.success(null)
                }
                "updateQueue" -> {
                    val intent = buildQueueIntent(call, MusicaPlaybackService.UPDATE_QUEUE).apply {
                        putExtra("positionMs", call.argument<Number>("positionMs")?.toLong() ?: 0L)
                        putExtra("playWhenReady", call.argument<Boolean>("playWhenReady") ?: false)
                        putExtra("shuffleEnabled", call.argument<Boolean>("shuffleEnabled") ?: false)
                        putExtra("repeatMode", call.argument<Int>("repeatMode") ?: 0)
                    }
                    try {
                        startService(intent)
                        result.success(null)
                    } catch (error: Exception) {
                        result.error("queue_update_failed", error.message ?: error.toString(), null)
                    }
                }
                "playQueue" -> {
                    val uris = call.argument<ArrayList<String>>("uris") ?: arrayListOf()
                    if (uris.isEmpty()) {
                        result.error("empty_queue", "La cola está vacía", null)
                    } else {
                        val requestId = UUID.randomUUID().toString()
                        val intent = buildQueueIntent(call, MusicaPlaybackService.PLAY).apply {
                            putExtra(MusicaPlaybackService.EXTRA_REQUEST_ID, requestId)
                        }
                        try {
                            beginPlaybackRequest(requestId)
                            // The Activity is foreground when this user-initiated command
                            // arrives. Start normally so a slow decoder/SAF source cannot
                            // miss Android's startForegroundService() deadline while buffering.
                            // MediaSessionService promotes itself when playback actually starts.
                            startService(intent)
                            awaitPlaybackStart(requestId, result, 0)
                        } catch (error: Exception) {
                            result.error("playback_start_failed", error.message ?: error.toString(), null)
                        }
                    }
                }
                "play" -> {
                    val raw = call.argument<String>("uri")
                    if (raw.isNullOrBlank()) result.error("invalid_uri", "URI vacía", null)
                    else {
                        val requestId = UUID.randomUUID().toString()
                        val i = Intent(this, MusicaPlaybackService::class.java).apply {
                            action = MusicaPlaybackService.PLAY
                            data = Uri.parse(raw)
                            putExtra("title", call.argument<String>("title"))
                            putExtra("artist", call.argument<String>("artist"))
                            putExtra(MusicaPlaybackService.EXTRA_REQUEST_ID, requestId)
                        }
                        try {
                            beginPlaybackRequest(requestId)
                            // Avoid the foreground-start deadline while Media3 is still
                            // preparing a potentially slow SD-card document. The MediaSessionService
                            // manages its foreground notification once playback becomes active.
                            startService(i)
                            awaitPlaybackStart(requestId, result, 0)
                        } catch (error: Exception) {
                            result.error("playback_start_failed", error.message ?: error.toString(), null)
                        }
                    }
                }
                "skipNext" -> {
                    startService(Intent(this, MusicaPlaybackService::class.java).apply {
                        action = MusicaPlaybackService.NEXT
                    })
                    result.success(null)
                }
                "skipPrevious" -> {
                    startService(Intent(this, MusicaPlaybackService::class.java).apply {
                        action = MusicaPlaybackService.PREVIOUS
                    })
                    result.success(null)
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

    /**
     * Do not report a successful play request until Media3 confirms that the
     * selected source is actually rendering. This prevents Flutter's optimistic
     * mini-player state from masking SAF/provider and decoder failures.
     */
    private fun awaitPlaybackStart(
        requestId: String,
        result: MethodChannel.Result,
        attempt: Int
    ) {
        val status = getSharedPreferences("musica_playback_status", MODE_PRIVATE)
        val activeRequest = status.getString("request_id", null)
        if (activeRequest != null && activeRequest != requestId) {
            result.error("playback_superseded", "La solicitud fue reemplazada por otra reproducción", null)
            return
        }
        if (activeRequest == requestId) {
            when (status.getString("state", "buffering")) {
                "playing" -> {
                    result.success(null)
                    return
                }
                "error" -> {
                    result.error(
                        "playback_failed",
                        status.getString("error", "Media3 no pudo reproducir este archivo"),
                        status.getString("details", null)
                    )
                    return
                }
            }
        }
        val state = status.getString("state", "buffering")
        val maxAttempts = if (state == "fallback") 600 else 200
        if (attempt >= maxAttempts) {
            result.error(
                "playback_timeout",
                "Media3 no confirmó la reproducción a tiempo",
                mapOf("requestId" to requestId, "lastState" to (state ?: "unknown"))
            )
            return
        }
        Handler(Looper.getMainLooper()).postDelayed({
            awaitPlaybackStart(requestId, result, attempt + 1)
        }, 100L)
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
            if (!previousTree.isNullOrBlank() && previousTree != uri.toString()) {
                // The app's read scope is exactly the currently selected tree.
                // Release the previous SAF grant after the new grant is secured.
                try {
                    contentResolver.releasePersistableUriPermission(
                        Uri.parse(previousTree), Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (error: Exception) {
                    recordNativeDiagnostic("releasePreviousSafGrant", error)
                }
            }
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
        metadataExecutor.shutdownNow()
        artworkExecutor.shutdownNow()
        super.onDestroy()
    }



    /** Lista documentos SAF sin abrir ni analizar el contenido de audio. */
    private fun listAudioFilesSaf(): Map<String, Any?> {
        val saved = prefs.getString("tree_uri", null)
            ?: throw IllegalStateException("No hay carpeta seleccionada")
        val treeUri = Uri.parse(saved)
        val permission = contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission
        }
        if (!permission) throw SecurityException("El permiso de la carpeta fue revocado")

        val stack = ArrayDeque<String>()
        val visited = HashSet<String>()
        val files = ArrayList<Map<String, Any?>>()
        stack.addLast(DocumentsContract.getTreeDocumentId(treeUri))
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED
        )

        while (stack.isNotEmpty()) {
            val parentId = stack.removeLast()
            if (!visited.add(parentId)) continue
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val cursor = try {
                contentResolver.query(childrenUri, projection, null, null, null)
            } catch (_: Exception) {
                null
            } ?: contentResolver.query(
                childrenUri,
                arrayOf(
                    Document.COLUMN_DOCUMENT_ID,
                    Document.COLUMN_DISPLAY_NAME,
                    Document.COLUMN_MIME_TYPE
                ),
                null, null, null
            ) ?: throw java.io.IOException("El proveedor SAF no pudo listar $parentId")
            cursor.use { rows ->
                val idColumn = rows.getColumnIndex(Document.COLUMN_DOCUMENT_ID)
                val nameColumn = rows.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = rows.getColumnIndex(Document.COLUMN_MIME_TYPE)
                val sizeColumn = rows.getColumnIndex(Document.COLUMN_SIZE)
                val modifiedColumn = rows.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
                if (idColumn < 0 || nameColumn < 0 || mimeColumn < 0) {
                    throw java.io.IOException("El proveedor SAF devolvió columnas incompletas")
                }
                while (rows.moveToNext()) {
                    val documentId = rows.getString(idColumn) ?: continue
                    val name = rows.getString(nameColumn) ?: continue
                    val mime = rows.getString(mimeColumn)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        stack.addLast(documentId)
                        continue
                    }
                    val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (extension !in AUDIO_EXT) continue
                    val size = if (sizeColumn >= 0 && !rows.isNull(sizeColumn)) rows.getLong(sizeColumn) else -1L
                    val modified = if (modifiedColumn >= 0 && !rows.isNull(modifiedColumn)) rows.getLong(modifiedColumn) else 0L
                    val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
                    files.add(mapOf(
                        "uri" to documentUri.toString(),
                        "name" to name,
                        "size" to size,
                        "lastModified" to modified,
                        "format" to extension
                    ))
                }
            }
        }
        return mapOf("complete" to true, "files" to files)
    }

    /** Cada URI tiene su propio retriever y se libera incluso si falla SAF/Media3. */
    private fun readOneMetadata(rawUri: String): Map<String, Any?> {
        val uri = Uri.parse(rawUri)
        val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(applicationContext, uri)
            mapOf(
                "uri" to rawUri,
                "title" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                "artist" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                "album" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                "albumArtist" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                "durationMs" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                "trackNo" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                    ?.substringBefore('/')?.toIntOrNull(),
                "year" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR),
                "format" to extension,
                "needsRust" to (extension in setOf("flac", "ogg", "opus", "wav"))
            )
        } catch (error: Exception) {
            recordNativeDiagnostic("readOneMetadata", error)
            mapOf(
                "uri" to rawUri,
                "format" to extension,
                "needsRust" to (extension in setOf("flac", "ogg", "opus", "wav")),
                "metadataError" to (error.message ?: error.toString())
            )
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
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
        val lastScan = try {
            JSONObject(prefs.getString("last_scan_stats", "{}") ?: "{}")
                .let { stats ->
                    if (stats.length() == 0) null
                    else stats.keys().asSequence().associateWith { key -> stats.opt(key) }
                }
        } catch (_: Exception) {
            null
        }
        return mapOf(
            "events" to rows,
            "lastScan" to (lastScan ?: emptyMap<String, Any>()),
            "appVersion" to (packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"),
            "manufacturer" to Build.MANUFACTURER,
            "model" to Build.MODEL,
            "androidVersion" to Build.VERSION.RELEASE,
            "sdkInt" to Build.VERSION.SDK_INT
        )
    }

    private fun readPlaybackSnapshot(): Map<String, Any>? {
        val sessionPrefs = getSharedPreferences("musica_playback_session", MODE_PRIVATE)
        val raw = sessionPrefs.getString("snapshot", null) ?: return null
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
            val safeIndex = if (queue.isEmpty()) 0
                else sessionPrefs.getInt("index", snapshot.optInt("index", 0))
                    .coerceIn(0, queue.lastIndex)
            mapOf(
                "queue" to queue,
                "index" to safeIndex,
                "positionMs" to sessionPrefs.getLong(
                    "position_ms", snapshot.optLong("positionMs", 0L)
                ).coerceAtLeast(0L),
                "playWhenReady" to sessionPrefs.getBoolean(
                    "play_when_ready", snapshot.optBoolean("playWhenReady", false)
                ),
                "shuffleEnabled" to sessionPrefs.getBoolean(
                    "shuffle_enabled", snapshot.optBoolean("shuffleEnabled", false)
                ),
                "repeatMode" to sessionPrefs.getInt("repeat_mode", snapshot.optInt("repeatMode", 0))
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun readFolderInfo(): Map<String, Any>? {
        val raw = prefs.getString("tree_uri", null) ?: return null
        val folder = DocumentFile.fromTreeUri(this, Uri.parse(raw)) ?: return null
        return mapOf(
            "name" to (folder.name?.takeIf { it.isNotBlank() } ?: "Carpeta seleccionada"),
            "isDirectory" to folder.isDirectory
        )
    }

    /**
     * Persist Dart/Rust-enriched metadata into the SAF cache too. Without this,
     * the first scan would show Rust tags but the next launch would restore the
     * older Android-only cache entry.
     */
    private fun updateCachedMetadata(uri: String, tags: Map<String, String>): Boolean {
        return try {
            val array = JSONArray(prefs.getString("tracks_cache", "[]"))
            var updated = false
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                if (item.optString("uri") != uri) continue
                val merged = item.optJSONObject("tags") ?: JSONObject()
                tags.forEach { (key, value) ->
                    if (value.isNotBlank()) {
                        merged.put(key, value)
                        when (key) {
                            "trackNumber" -> value.substringBefore('/').trim().toIntOrNull()
                                ?.let { item.put(key, it) }
                            else -> item.put(key, value)
                        }
                    }
                }
                item.put("tags", merged)
                updated = true
                break
            }
            if (updated) prefs.edit().putString("tracks_cache", array.toString()).apply()
            updated
        } catch (error: Exception) {
            recordNativeDiagnostic("updateCachedMetadata", error)
            false
        }
    }

    private fun readCachedLibrary(): List<Map<String, Any>> {
        val array = JSONArray(prefs.getString("tracks_cache", "[]"))
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            // Older cache snapshots may predate the audio-only scan policy.
            // Require a recognized audio format before restoring any cached row.
            val format = item.optString("format").lowercase(java.util.Locale.ROOT)
            if (!AudioFilePolicy.isSupportedExtension(format)) return@mapNotNull null
            if (item.optString("uri").isBlank()) return@mapNotNull null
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
        val source = Uri.parse(rawUri)
        if (!isSupportedAudioDocument(source, "flac")) return null
        return try {
            contentResolver.openInputStream(source)?.use { stream ->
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

    private fun isSupportedAudioDocument(uri: Uri, expectedExtension: String? = null): Boolean {
        val document = DocumentFile.fromSingleUri(this, uri) ?: return false
        if (!document.isFile) return false
        val extension = AudioFilePolicy.extensionOf(document.name) ?: return false
        return AudioFilePolicy.isSupportedExtension(extension) &&
            (expectedExtension == null || extension == expectedExtension)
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
        val source = Uri.parse(rawUri)
        val document = DocumentFile.fromSingleUri(this, source)
        // Album artwork must come from a supported audio container; standalone
        // image files are never scanned or opened by this path.
        if (document?.isFile != true ||
            !AudioFilePolicy.isSupportedAudioName(document.name)
        ) return null
        val directory = File(cacheDir, "embedded_artwork")
        if (!directory.exists()) directory.mkdirs()
        val revision = "${document.lastModified()}:${document.length()}"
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
            if (target.isFile && target.length() > 0) {
                pruneArtworkCache(directory, target)
                target.absolutePath
            } else null
        } catch (error: Exception) {
            recordNativeDiagnostic("loadArtwork", error)
            null
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    /**
     * Keep the on-disk thumbnail cache bounded. A user may have thousands of
     * songs and embedded covers; retaining every decoded cover forever can
     * quietly consume substantial app-private storage.
     */
    private fun pruneArtworkCache(directory: File, newest: File) {
        val files = directory.listFiles { file ->
            file.isFile && file.extension.equals("jpg", ignoreCase = true)
        } ?: return
        val maxEntries = 384
        val maxBytes = 64L * 1024L * 1024L
        var totalBytes = files.sumOf { it.length() }
        var remaining = files.size
        if (remaining <= maxEntries && totalBytes <= maxBytes) return

        files.asSequence()
            .filter { it != newest }
            .sortedBy { it.lastModified() }
            .forEach { candidate ->
                if (remaining > maxEntries || totalBytes > maxBytes) {
                    val size = candidate.length()
                    if (candidate.delete()) {
                        remaining--
                        totalBytes -= size
                    }
                }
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

    // Query all child attributes in one provider round-trip per directory.
    // Some removable-storage providers do not implement the full projection;
    // in that case, fall back to DocumentFile for that directory only.
    private fun listSafChildren(
        treeUri: Uri,
        directoryUri: Uri
    ): Pair<List<SafChildEntry>, Boolean> {
        val documentId = if (directoryUri == treeUri) {
            DocumentsContract.getTreeDocumentId(treeUri)
        } else {
            DocumentsContract.getDocumentId(directoryUri)
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val requiredColumns = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE
        )
        val fullProjection = requiredColumns + arrayOf(
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_SIZE
        )

        fun queryChildren(projection: Array<String>): List<SafChildEntry> {
            return contentResolver.query(
                childrenUri, projection, null, null, null
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndex(Document.COLUMN_DOCUMENT_ID)
                val nameColumn = cursor.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = cursor.getColumnIndex(Document.COLUMN_MIME_TYPE)
                val modifiedColumn = cursor.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
                val sizeColumn = cursor.getColumnIndex(Document.COLUMN_SIZE)
                if (idColumn < 0 || nameColumn < 0 || mimeColumn < 0) {
                    throw IllegalStateException("El proveedor SAF omitió columnas obligatorias")
                }
                buildList {
                    while (cursor.moveToNext()) {
                        val childId = cursor.getString(idColumn)?.takeIf { it.isNotBlank() } ?: continue
                        val name = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() } ?: continue
                        val mimeType = cursor.getString(mimeColumn)?.takeIf { it.isNotBlank() } ?: continue
                        val modified = if (modifiedColumn >= 0 && !cursor.isNull(modifiedColumn)) {
                            cursor.getLong(modifiedColumn)
                        } else 0L
                        val size = if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) {
                            cursor.getLong(sizeColumn)
                        } else 0L
                        add(
                            SafChildEntry(
                                DocumentsContract.buildDocumentUriUsingTree(treeUri, childId),
                                name,
                                mimeType,
                                modified,
                                size
                            )
                        )
                    }
                }
            } ?: throw IllegalStateException("El proveedor SAF no devolvió el listado")
        }

        return try {
            queryChildren(fullProjection) to false
        } catch (fullQueryError: Exception) {
            // Retry without optional stat columns before using the legacy fallback.
            // Entries from this reduced projection are safe but cannot validate cache revisions.
            try {
                queryChildren(requiredColumns) to true
            } catch (reducedQueryError: Exception) {
                if (directoryUri != treeUri) {
                    reducedQueryError.addSuppressed(fullQueryError)
                    throw IllegalStateException(
                        "El proveedor SAF no pudo listar una carpeta anidada",
                        reducedQueryError
                    )
                }

                // DocumentFile can safely list the selected tree root. Do not use
                // fromTreeUri for nested document URIs: it resolves back to the root.
                val root = DocumentFile.fromTreeUri(this, treeUri)
                    ?: throw IllegalStateException("No se pudo abrir la carpeta SAF", reducedQueryError)
                try {
                    root.listFiles().mapNotNull { file ->
                        val name = file.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val mimeType = if (file.isDirectory) {
                            DocumentsContract.Document.MIME_TYPE_DIR
                        } else {
                            file.type ?: return@mapNotNull null
                        }
                        SafChildEntry(
                            file.uri,
                            name,
                            mimeType,
                            if (file.isDirectory) 0L else file.lastModified(),
                            if (file.isDirectory) 0L else file.length()
                        )
                    }.let { it to true }
                } catch (fallbackError: Exception) {
                    fallbackError.addSuppressed(fullQueryError)
                    fallbackError.addSuppressed(reducedQueryError)
                    throw IllegalStateException("No se pudo listar la carpeta SAF", fallbackError)
                }
            }
        }
    }

    private fun scanFolder(): List<Map<String, Any>> {
        val raw = prefs.getString("tree_uri", null)
            ?: throw IllegalStateException("No hay una carpeta de música seleccionada")
        val treeUri = Uri.parse(raw)
        val root = DocumentFile.fromTreeUri(this, treeUri)
            ?: throw IllegalStateException("No se pudo abrir la carpeta SAF guardada")
        // SAF providers may return an empty listing when a persisted grant has
        // been revoked or removable storage is unavailable. Never interpret
        // that condition as a genuinely empty library and overwrite its cache.
        if (!root.exists() || !root.isDirectory || !root.canRead()) {
            val error = SecurityException("La carpeta SAF seleccionada ya no está disponible o no se puede leer")
            recordNativeDiagnostic("validateSafRoot", error)
            throw IllegalStateException(
                "No se puede acceder a la carpeta seleccionada; se conservó la biblioteca anterior",
                error
            )
        }

        val previous = JSONArray(prefs.getString("tracks_cache", "[]"))
        val cache = HashMap<String, JSONObject>()
        for (index in 0 until previous.length()) {
            val item = previous.optJSONObject(index) ?: continue
            val uri = item.optString("uri")
            if (uri.isNotBlank()) cache[uri] = item
        }

        val scanStartedAt = android.os.SystemClock.elapsedRealtime()
        var directoriesVisited = 0
        var audioFilesVisited = 0
        var cacheHits = 0
        var metadataReads = 0
        var metadataFailures = 0
        var directoryListingMs = 0L
        var fileStatMs = 0L
        var safBatchQueries = 0
        var safFallbackDirectories = 0
        var metadataReadMs = 0L
        var metadataBatchWallMs = 0L
        val found = mutableListOf<Map<String, Any>>()
        val visitedDirectories = mutableSetOf<String>()
        val visitedFiles = mutableSetOf<String>()
        val persisted = JSONArray()
        val candidates = mutableListOf<ScanCandidate>()
        val pendingDirectories = java.util.ArrayDeque<Uri>()
        pendingDirectories.addLast(treeUri)

        // Iterative breadth-first traversal avoids stack overflows on deeply nested
        // SD-card folders. A failed directory listing aborts the snapshot so that
        // an incomplete SAF traversal can never erase valid cached library entries.
        while (pendingDirectories.isNotEmpty()) {
            val directoryUri = pendingDirectories.removeFirst()
            val directoryKey = directoryUri.normalizeScheme().toString()
            if (!visitedDirectories.add(directoryKey)) continue
            directoriesVisited++

            val listingStartedAt = android.os.SystemClock.elapsedRealtime()
            val (children, usedFallback) = try {
                listSafChildren(treeUri, directoryUri)
            } catch (error: Exception) {
                recordNativeDiagnostic("listSafDirectory", error)
                throw IllegalStateException(
                    "No se pudo leer una carpeta de la biblioteca; se conservó la biblioteca anterior",
                    error
                )
            }
            directoryListingMs += android.os.SystemClock.elapsedRealtime() - listingStartedAt
            safBatchQueries++
            if (usedFallback) safFallbackDirectories++

            for (child in children) {
                if (child.isDirectory) {
                    pendingDirectories.addLast(child.uri)
                    continue
                }
                val extension = AudioFilePolicy.extensionOf(child.name) ?: continue
                if (!AudioFilePolicy.isSupportedExtension(extension)) continue
                val uri = child.uri.toString()
                if (!visitedFiles.add(child.uri.normalizeScheme().toString())) continue
                audioFilesVisited++
                val file = DocumentFile.fromSingleUri(this, child.uri)
                    ?: throw IllegalStateException("No se pudo abrir el archivo SAF: $uri")
                candidates += ScanCandidate(
                    file, extension, uri, child.modified, child.size, cache[uri]
                )
            }
        }

        // Directory queries already provide cached file revisions in one round-trip.
        // Keep metadata reads bounded to 12-item batches and four workers so a
        // cold scan cannot overwhelm slower removable-storage providers.
        for (batch in candidates.chunked(12)) {
            val batchStartedAt = android.os.SystemClock.elapsedRealtime()
            val tasks = batch.map { candidate ->
                java.util.concurrent.Callable {
                    // Modification time and size were already returned by the
                    // directory's grouped DocumentsContract query.
                    val modified = candidate.modified
                    val size = candidate.size
                    val statDuration = 0L
                    val old = candidate.cached
                    // Some SAF providers report 0 for size/lastModified. Those values
                    // cannot validate a cache entry, so metadata is read again.
                    val needsRefresh = !(old != null && modified > 0L && size > 0L &&
                        old.optLong("modified") == modified && old.optLong("size") == size)
                    if (!needsRefresh) {
                        ScanCandidateResult(old, size, false, true, statDuration, 0L, false)
                    } else {
                        // Keep the previous usable catalog entry if Android's
                        // metadata retriever cannot parse a damaged or uncommon file.
                        val metadataStartedAt = android.os.SystemClock.elapsedRealtime()
                        val parsed = readMetadata(candidate.file, candidate.extension, modified, size)
                        val readDuration = android.os.SystemClock.elapsedRealtime() - metadataStartedAt
                        val metadata = parsed ?: old?.let { cached ->
                            JSONObject(cached.toString()).apply {
                                put("modified", modified)
                                put("size", size)
                            }
                        }
                        ScanCandidateResult(
                            metadata, size, true, false, statDuration, readDuration,
                            parsed == null && old == null
                        )
                    }
                }
            }
            val results = metadataExecutor.invokeAll(tasks)
            metadataBatchWallMs += android.os.SystemClock.elapsedRealtime() - batchStartedAt
            for (resultIndex in results.indices) {
                val candidate = batch[resultIndex]
                val outcome = try {
                    results[resultIndex].get()
                } catch (error: Exception) {
                    recordNativeDiagnostic("scanCandidate", error)
                    throw IllegalStateException(
                        "No se pudo inspeccionar un archivo de la biblioteca; se conservó la biblioteca anterior",
                        error
                    )
                }
                fileStatMs += outcome.fileStatMs
                metadataReadMs += outcome.metadataReadMs
                if (outcome.cacheHit) cacheHits++
                if (outcome.metadataNeedsRefresh) metadataReads++
                if (outcome.metadataFailed) metadataFailures++

                val metadata = outcome.metadata ?: continue
                persisted.put(metadata)
                found += mapOf(
                    "uri" to candidate.uri,
                    "title" to metadata.optString("title", "Sin título"),
                    "artist" to metadata.optString("artist", "Artista desconocido"),
                    "album" to metadata.optString("album", "Álbum desconocido"),
                    "durationMs" to metadata.optInt("durationMs", 0),
                    "format" to candidate.extension,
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
                    "size" to outcome.size,
                    "lastModified" to candidate.modified,
                    // Rust reparses only new/changed supported comment containers.
                    "metadataNeedsRust" to (
                        candidate.extension in setOf("flac", "ogg", "opus", "wav") &&
                            outcome.metadataNeedsRefresh
                    )
                )
            }
        }

        val uniqueTracks = deduplicateTracks(found)
        val uniqueUris = uniqueTracks.mapNotNull { it["uri"]?.toString() }.toSet()
        val uniqueCache = JSONArray()
        for (index in 0 until persisted.length()) {
            val item = persisted.optJSONObject(index) ?: continue
            if (item.optString("uri") in uniqueUris) uniqueCache.put(item)
        }
        // Commit only after every directory and bounded metadata batch completed.
        prefs.edit().putString("tracks_cache", uniqueCache.toString()).apply()
        val scanStats = JSONObject().apply {
            put("completedAt", System.currentTimeMillis())
            put("durationMs", android.os.SystemClock.elapsedRealtime() - scanStartedAt)
            put("directoriesVisited", directoriesVisited)
            put("audioFilesVisited", audioFilesVisited)
            put("cacheHits", cacheHits)
            put("metadataReads", metadataReads)
            put("metadataFailures", metadataFailures)
            put("metadataWorkers", 4)
            put("metadataBatchSize", 12)
            put("directoryListingMs", directoryListingMs)
            put("fileStatMs", fileStatMs)
            put("safBatchQueries", safBatchQueries)
            put("safFallbackDirectories", safFallbackDirectories)
            put("metadataReadMs", metadataReadMs)
            put("metadataBatchWallMs", metadataBatchWallMs)
            put("returnedTracks", uniqueTracks.size)
        }
        prefs.edit().putString("last_scan_stats", scanStats.toString()).apply()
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
            put("durationMs", tag("DURATIONMS")?.toIntOrNull() ?: 0)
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


    private fun readMp3Id3Tags(file: DocumentFile): Map<String, String> {
        return try {
            contentResolver.openInputStream(file.uri)?.use { input ->
                val header = ByteArray(10)
                if (!readFullyOrFalse(input, header) ||
                    header[0] != 0x49.toByte() || header[1] != 0x44.toByte() ||
                    header[2] != 0x33.toByte()
                ) return emptyMap()
                val tagSize = ((header[6].toInt() and 0x7f) shl 21) or
                    ((header[7].toInt() and 0x7f) shl 14) or
                    ((header[8].toInt() and 0x7f) shl 7) or
                    (header[9].toInt() and 0x7f)
                if (tagSize > Id3MetadataParser.MAX_TAG_BYTES) return emptyMap()
                val payload = ByteArray(tagSize)
                if (!readFullyOrFalse(input, payload)) return emptyMap()
                val tag = ByteArray(10 + tagSize)
                header.copyInto(tag)
                payload.copyInto(tag, 10)
                Id3MetadataParser.parse(tag)
            } ?: emptyMap()
        } catch (error: Exception) {
            recordNativeDiagnostic("readMp3Id3Tags", error)
            emptyMap()
        }
    }

    /**
     * Reads lightweight AIFF/AIFC chunk metadata without buffering the SSND audio data.
     * ID3 chunks are delegated to the same bounded parser used for MP3 files.
     */
    private fun readAiffTags(file: DocumentFile): Map<String, String> {
        return try {
            contentResolver.openInputStream(file.uri)?.use { input ->
                val form = ByteArray(12)
                if (!readFullyOrFalse(input, form) ||
                    !form.copyOfRange(0, 4).contentEquals("FORM".toByteArray()) ||
                    (String(form, 8, 4, Charsets.US_ASCII) !in setOf("AIFF", "AIFC"))
                ) return emptyMap()

                val tags = linkedMapOf<String, String>()
                while (true) {
                    val header = ByteArray(8)
                    if (!readFullyOrFalse(input, header)) break
                    val chunk = String(header, 0, 4, Charsets.US_ASCII)
                    val length = ((header[4].toLong() and 0xff) shl 24) or
                        ((header[5].toLong() and 0xff) shl 16) or
                        ((header[6].toLong() and 0xff) shl 8) or
                        (header[7].toLong() and 0xff)
                    if (length > 16L * 1024 * 1024) {
                        skipFully(input, length + (length and 1L))
                        continue
                    }
                    when (chunk) {
                        "COMM" -> {
                            if (length < 18L) {
                                skipFully(input, length + (length and 1L))
                                continue
                            }
                            val commonSize = minOf(length, 64L).toInt()
                            val data = ByteArray(commonSize)
                            if (!readFullyOrFalse(input, data)) break
                            if (length > commonSize) skipFully(input, length - commonSize)
                            val frames = ((data[2].toLong() and 0xff) shl 24) or
                                ((data[3].toLong() and 0xff) shl 16) or
                                ((data[4].toLong() and 0xff) shl 8) or
                                (data[5].toLong() and 0xff)
                            val exponent = (((data[8].toInt() and 0x7f) shl 8) or
                                (data[9].toInt() and 0xff))
                            val mantissa = java.math.BigInteger(1, data.copyOfRange(10, 18)).toDouble() /
                                9.223372036854776E18
                            val rate = if (exponent == 0) 0 else
                                Math.scalb(mantissa, exponent - 16383).toInt()
                            if (rate > 0) tags["DURATIONMS"] = (frames * 1000L / rate).toString()
                        }
                        "NAME", "AUTH", "ANNO", "(c) " -> {
                            if (length > 1024L * 1024L) {
                                skipFully(input, length + (length and 1L))
                                continue
                            }
                            val data = ByteArray(length.toInt())
                            if (!readFullyOrFalse(input, data)) break
                            val value = data.toString(Charsets.ISO_8859_1)
                                .trim('\u0000', ' ', '\r', '\n')
                            if (value.isNotBlank()) tags[when (chunk) {
                                "NAME" -> "TITLE"
                                "AUTH" -> "ARTIST"
                                "ANNO" -> "COMMENT"
                                else -> "COPYRIGHT"
                            }] = value
                        }
                        "ID3 " -> {
                            val data = ByteArray(length.toInt())
                            if (!readFullyOrFalse(input, data)) break
                            tags.putAll(Id3MetadataParser.parse(data))
                        }
                        "SSND" -> break
                        else -> skipFully(input, length)
                    }
                    if (chunk != "SSND" && (length and 1L) != 0L) skipFully(input, 1L)
                }
                tags
            } ?: emptyMap()
        } catch (error: Exception) {
            recordNativeDiagnostic("readAiffTags", error)
            emptyMap()
        }
    }

    private fun readMp4Tags(file: DocumentFile): Map<String, String> = try {
        contentResolver.openInputStream(file.uri)?.use(Mp4MetadataParser::parse) ?: emptyMap()
    } catch (error: Exception) {
        recordNativeDiagnostic("readMp4Tags", error)
        emptyMap()
    }

    private fun readMetadata(
        file: DocumentFile, extension: String, modified: Long, size: Long
    ): JSONObject? {
        // Defense in depth: metadata readers are never invoked for non-audio files,
        // even if a future caller bypasses the SAF scanner's extension filter.
        if (!file.isFile || !AudioFilePolicy.isSupportedExtension(extension) ||
            !AudioFilePolicy.isSupportedAudioName(file.name)
        ) return null
        val retriever = MediaMetadataRetriever()
        val embeddedTags = when (extension) {
            "flac" -> readFlacMetadata(file.uri.toString())?.let(::parseFlacVorbisComments).orEmpty()
            "mp3", "aac" -> readMp3Id3Tags(file)
            "m4a" -> readMp4Tags(file)
            "aif", "aiff" -> readAiffTags(file)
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
            val retrieverDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0
            JSONObject().apply {
                put("uri", file.uri.toString())
                put("title", tag("TITLE") ?: retrieverTitle
                    ?: file.name?.substringBeforeLast('.') ?: "Sin título")
                put("artist", tag("ARTIST") ?: retrieverArtist ?: "Artista desconocido")
                put("album", tag("ALBUM") ?: retrieverAlbum ?: "Álbum desconocido")
                put("durationMs", tag("DURATIONMS")?.toIntOrNull() ?: retrieverDuration)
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
