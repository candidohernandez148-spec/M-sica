package com.musicaplayer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.media.MediaMetadataRetriever
import androidx.documentfile.provider.DocumentFile
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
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
                "scanLibrary" -> scanExecutor.execute {
                    val rows = scanFolder()
                    runOnUiThread { result.success(rows) }
                }
                "play" -> {
                    val raw = call.argument<String>("uri")
                    if (raw.isNullOrBlank()) result.error("invalid_uri", "URI vacía", null)
                    else {
                        val i = Intent(this, MusicaPlaybackService::class.java).apply {
                            action = MusicaPlaybackService.PLAY; data = Uri.parse(raw)
                            putExtra("title", call.argument<String>("title")); putExtra("artist", call.argument<String>("artist"))
                        }
                        startForegroundService(i); result.success(null)
                    }
                }
                "pause", "resume" -> {
                    val action = if (call.method == "pause") MusicaPlaybackService.PAUSE else MusicaPlaybackService.RESUME
                    startService(Intent(this, MusicaPlaybackService::class.java).setAction(action)); result.success(null)
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun chooseFolder(result: MethodChannel.Result) {
        if (pending != null) { result.error("picker_busy", "Selector ocupado", null); return }
        pending = result
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        startActivityForResult(i, requestFolder)
    }

    @Deprecated("SAF compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != requestFolder) return
        val callback = pending; pending = null; val uri = data?.data
        if (resultCode != Activity.RESULT_OK || uri == null) { callback?.success(false); return }
        try {
            contentResolver.takePersistableUriPermission(uri, data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
            prefs.edit().putString("tree_uri", uri.toString()).apply(); callback?.success(true)
        } catch (e: Exception) { callback?.error("permission_failed", e.message, null) }
    }

    override fun onDestroy() {\n        scanExecutor.shutdownNow()\n        super.onDestroy()\n    }\n\n    private fun scanFolder(): List<Map<String, Any>> {
        val raw = prefs.getString("tree_uri", null) ?: return emptyList()
        val root = DocumentFile.fromTreeUri(this, Uri.parse(raw)) ?: return emptyList()
        val found = mutableListOf<Map<String, Any>>()
        val extensions = setOf("flac", "mp3", "wav", "ogg", "opus", "m4a", "aac", "aiff")
        fun walk(dir: DocumentFile) {
            dir.listFiles().forEach { f ->
                if (f.isDirectory) walk(f) else {
                    val ext = f.name?.substringAfterLast('.', "")?.lowercase() ?: ""
                    if (f.isFile && ext in extensions) {
                        val m = MediaMetadataRetriever()
                        try {
                            m.setDataSource(this, f.uri)
                            found += mapOf(
                                "uri" to f.uri.toString(),
                                "title" to (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: f.name?.substringBeforeLast('.') ?: "Sin título"),
                                "artist" to (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "Artista desconocido"),
                                "album" to (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "Álbum desconocido"),
                                "durationMs" to (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0),
                                "format" to ext
                            )
                        } catch (_: Exception) { } finally { try { m.release() } catch (_: Exception) { } }
                    }
                }
            }
        }
        walk(root)
        return found
    }
}
