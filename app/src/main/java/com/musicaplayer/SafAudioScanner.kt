package com.musicaplayer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.util.Locale

/**
 * Recursively indexes audio files granted by ACTION_OPEN_DOCUMENT_TREE.
 * No MediaStore query and no broad storage permission are used.
 */
class SafAudioScanner(private val context: Context, private val dao: LibraryDao) {
    private val supported = setOf("flac", "mp3", "m4a", "alac", "wav", "ogg", "opus")

    suspend fun scan(treeUri: Uri): List<TrackEntity> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val found = mutableListOf<TrackEntity>()
        walk(root, treeUri.toString(), found)
        dao.upsertFolder(
            MusicFolderEntity(
                treeUri = treeUri.toString(),
                displayName = root.name ?: "Carpeta de música",
                addedAt = System.currentTimeMillis()
            )
        )
        if (found.isNotEmpty()) dao.upsertTracks(found)
        return found
    }

    private fun walk(directory: DocumentFile, folderUri: String, output: MutableList<TrackEntity>) {
        directory.listFiles().forEach { child ->
            if (child.isDirectory) {
                walk(child, folderUri, output)
            } else if (child.isFile && extension(child.name).lowercase(Locale.ROOT) in supported) {
                readTrack(child, folderUri)?.let(output::add)
            }
        }
    }

    private fun readTrack(file: DocumentFile, folderUri: String): TrackEntity? {
        val uri = file.uri
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            fun tag(key: Int) = retriever.extractMetadata(key).orEmpty()
            val bytes = retriever.embeddedPicture?.takeIf { it.size <= 12 * 1024 * 1024 }
            val name = file.name ?: displayName(uri) ?: "Audio"
            TrackEntity(
                uri = uri.toString(),
                displayName = name,
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank { name.substringBeforeLast('.') },
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                durationMs = tag(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0L,
                mimeType = file.type ?: mimeFor(name),
                sampleRate = if (android.os.Build.VERSION.SDK_INT >= 31) tag(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE).toIntOrNull() else null,
                bitsPerSample = if (android.os.Build.VERSION.SDK_INT >= 31) tag(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE).toIntOrNull() else null,
                artwork = bytes,
                folderUri = folderUri,
                indexedAt = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private fun extension(name: String?): String =
        name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()

    private fun mimeFor(name: String): String = when (extension(name)) {
        "flac" -> "audio/flac"
        "mp3" -> "audio/mpeg"
        "m4a", "alac" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        else -> "application/octet-stream"
    }
}
