package com.musicaplayer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.util.ArrayDeque
import java.util.Locale

/**
 * Recursively indexes SAF audio trees without retaining cover images for the
 * whole library in memory. Database writes are deliberately kept small.
 */
class SafAudioScanner(private val context: Context, private val dao: LibraryDao) {

    suspend fun scan(treeUri: Uri): List<TrackEntity> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val scanStartedAt = System.currentTimeMillis() + 1L
        val indexed = ArrayList<TrackEntity>()
        val pending = ArrayDeque<DocumentFile>()
        pending.add(root)
        val batch = ArrayList<TrackEntity>(BATCH_SIZE)
        val albumsWithArtwork = HashSet<String>()

        while (pending.isNotEmpty()) {
            val directory = pending.removeLast()
            // Do not silently treat an unreadable directory as empty: a failed traversal
            // must not erase valid tracks already indexed from that folder.
            val children = directory.listFiles()
            for (child in children) {
                if (child.isDirectory) {
                    pending.add(child)
                } else if (child.isFile && AudioFileTypes.isSupportedName(child.name)) {
                    val track = readTrack(child, treeUri.toString()) ?: continue
                    val albumKey = if (track.album.isBlank()) track.uri
                        else "${track.albumArtist.ifBlank { track.artist }}|${track.album}".lowercase(Locale.ROOT)
                    val keepArtwork = track.artwork != null && albumsWithArtwork.add(albumKey)
                    val storedTrack = (if (keepArtwork) track else track.copy(artwork = null))
                        .copy(indexedAt = scanStartedAt)
                    batch.add(storedTrack)
                    // Do not keep embedded artwork bytes in the in-memory scan result.
                    indexed.add(storedTrack.copy(artwork = null))
                    if (batch.size >= BATCH_SIZE) {
                        dao.upsertTracks(batch.toList())
                        batch.clear()
                    }
                }
            }
        }

        if (batch.isNotEmpty()) dao.upsertTracks(batch)
        // Reconcile only after the complete SAF tree has been traversed successfully.
        // This removes deleted files while preserving the previous library on access errors.
        val folderUri = treeUri.toString()
        if (indexed.isEmpty()) dao.deleteFolderTracks(folderUri)
        else dao.deleteStaleFolderTracks(folderUri, scanStartedAt)
        dao.deleteMp3Tracks()
        dao.deleteOrphanedPlaylistTracks()
        dao.upsertFolder(
            MusicFolderEntity(
                treeUri = treeUri.toString(),
                displayName = root.name ?: "Carpeta de música",
                addedAt = System.currentTimeMillis()
            )
        )
        return indexed
    }

    private fun readTrack(file: DocumentFile, folderUri: String): TrackEntity? {
        val uri = file.uri
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            fun tag(key: Int) = retriever.extractMetadata(key).orEmpty()
            // Huge embedded images are a common source of memory pressure on large libraries.
            val bytes = retriever.embeddedPicture?.takeIf { it.size <= MAX_ARTWORK_BYTES }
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
                discNumber = TrackIndexParser.parse(tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                trackNumber = TrackIndexParser.parse(tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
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
        "m4a", "alac" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        else -> "application/octet-stream"
    }

    private companion object {
        const val BATCH_SIZE = 40
        const val MAX_ARTWORK_BYTES = 256 * 1024
    }
}
