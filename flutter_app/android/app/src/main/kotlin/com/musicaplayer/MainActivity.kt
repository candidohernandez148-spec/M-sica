package com.musicaplayer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.media.MediaMetadataRetriever
import androidx.documentfile.provider.DocumentFile
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    private val requestFolder = 4107
    private var pending: MethodChannel.Result? = null
    private val scanExecutor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("musica_local_library", MODE_PRIVATE) }

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        MethodChannel(engine.dartExecutor.binaryMessenger, "com.musicaplayer/native").setMethodCallHandler { call, result ->
            when (call.method) {
                "chooseFolder" -> chooseFolder(result)
                "hasFolder" -> result.success(prefs.getString("tree_uri", null) != null)
                "cachedLibrary" -> result.success(readCachedLibrary())
                "scanLibrary" -> scanExecutor.execute {
                    try {
                        val rows = scanFolder()
                        runOnUiThread { result.success(rows) }
                    } catch (error: Exception) {
                        runOnUiThread { result.error("scan_failed", error.message, null) }
                    }
                }
                "playQueue" -> {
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
            prefs.edit().putString("tree_uri", uri.toString()).apply()
            callback?.success(true)
        } catch (error: Exception) {
            callback?.error("permission_failed", error.message, null)
        }
    }

    override fun onDestroy() {
        scanExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun readCachedLibrary(): List<Map<String, Any>> {
        val array = JSONArray(prefs.getString("tracks_cache", "[]"))
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val row = mutableMapOf<String, Any>()
            listOf("uri", "title", "artist", "album", "format").forEach { key ->
                val value = item.optString(key, "")
                if (value.isNotEmpty()) row[key] = value
            }
            row["durationMs"] = item.optInt("durationMs", 0)
            row
        }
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
        val persisted = JSONArray()
        val extensions = setOf("flac", "mp3", "wav", "ogg", "opus", "m4a", "aac", "aiff")

        fun walk(directory: DocumentFile) {
            directory.listFiles().forEach { file ->
                if (file.isDirectory) {
                    walk(file)
                    return@forEach
                }
                val extension = file.name?.substringAfterLast('.', "")?.lowercase() ?: ""
                if (!file.isFile || extension !in extensions) return@forEach

                val uri = file.uri.toString()
                val modified = file.lastModified()
                val size = file.length()
                val old = cache[uri]
                val metadata = if (old != null &&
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
                        "format" to extension
                    )
                }
            }
        }

        walk(root)
        prefs.edit().putString("tracks_cache", persisted.toString()).apply()
        return found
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
                put("modified", modified)
                put("size", size)
            }
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }
}
