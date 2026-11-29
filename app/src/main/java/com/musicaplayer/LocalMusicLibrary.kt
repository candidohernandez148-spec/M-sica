package com.musicaplayer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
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
    val mediaItem: MediaItem
)

/** Scans only user-granted SAF folders. No MediaStore, network or downloads. */
class LocalMusicLibrary(private val context: Context) {
    companion object {
        private val supportedExtensions = setOf("flac", "m4a", "alac", "wav", "ogg", "opus")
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
        files.mapNotNull(::readTrack).sortedBy { it.title.lowercase() }
    }

    private fun collectAudioFiles(folder: DocumentFile, output: MutableList<DocumentFile>) {
        for (child in folder.listFiles()) {
            if (child.isDirectory) collectAudioFiles(child, output)
            else {
                val extension = child.name?.substringAfterLast('.', "")?.lowercase().orEmpty()
                if (extension in supportedExtensions) output += child
            }
        }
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
            val artwork = retriever.embeddedPicture
            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .apply {
                    if (artwork != null) setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
                .build()
            val item = MediaItem.Builder()
                .setMediaId(uri.toString())
                .setUri(uri)
                .setMediaMetadata(metadata)
                .build()
            LocalMusicTrack(uri, title, artist, album, duration, artwork, item)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
