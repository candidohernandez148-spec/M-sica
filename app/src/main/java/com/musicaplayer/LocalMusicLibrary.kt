package com.musicaplayer

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.AudioFormat
import android.os.Build
import android.provider.MediaStore
import android.provider.DocumentsContract
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.Room
import androidx.room.withTransaction
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.ArrayDeque

/**
 * An unavailable or temporarily unreadable SAF root can produce an empty scan.
 * Never let that transient result hide a previously restored local library.
 */
internal fun <T> preserveCachedTracksOnEmptyScan(
    scanned: List<T>,
    cached: List<T>
): List<T> = if (scanned.isEmpty() && cached.isNotEmpty()) cached else scanned

internal fun shouldIndexLibraryTrack(uri: String, indexedUris: Set<String>, excludedUris: Set<String>): Boolean =
    uri !in indexedUris && uri !in excludedUris

internal fun normalizeLibraryFolderPath(path: String): String =
    path.trim().trim('/').replace(Regex("/+"), "/")

/** Matches a folder itself or any descendant; an empty path matches root files only. */
internal fun isLibraryFolderExcluded(path: String, excludedPaths: Set<String>): Boolean {
    val normalized = normalizeLibraryFolderPath(path)
    return excludedPaths.any { excluded ->
        val parent = normalizeLibraryFolderPath(excluded)
        normalized == parent || (parent.isNotBlank() && normalized.startsWith("$parent/"))
    }
}

data class LocalMusicTrack(
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkBytes: ByteArray?,
    val mediaItem: MediaItem,
    val lyrics: String? = null,
    val genre: String? = null,
    val folderPath: String = "",
    val albumArtist: String? = null,
    val year: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val composer: String? = null,
    val lyricist: String? = null,
    val comment: String? = null,
    val publisher: String? = null,
    val copyright: String? = null,
    val rawTagsJson: String? = null,
    val lyricsSource: String? = null,
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val bitDepth: Int? = null,
    val isLossless: Boolean? = null
)


/** SAF directory entry built from one DocumentsProvider cursor row. */
private data class SafLibraryChild(
    val document: DocumentFile,
    val name: String,
    val isDirectory: Boolean
)

/**
 * Lists children through DocumentsContract instead of DocumentFile.listFiles().
 * Some SD-card and remote providers return a null cursor, partial rows, or
 * EXTRA_LOADING while mounting. Those are failures to retry, never empty scans.
 */
private fun listSafLibraryChildren(context: Context, folder: DocumentFile): List<SafLibraryChild> {
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
        folder.uri,
        DocumentsContract.getDocumentId(folder.uri)
    )
    var lastError: Exception? = null
    repeat(3) { attempt ->
        try {
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            val cursor = try {
                context.contentResolver.query(childrenUri, projection, null, null, null)
            } catch (_: Exception) {
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                    null,
                    null,
                    null
                )
            } ?: throw java.io.IOException("El proveedor SAF no devolvió el contenido de ${folder.uri}")

            val children = cursor.use { rows ->
                if (rows.extras.getBoolean(DocumentsContract.EXTRA_LOADING, false)) {
                    throw java.io.IOException("La carpeta todavía se está cargando")
                }
                val idColumn = rows.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = rows.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                buildList {
                    while (rows.moveToNext()) {
                        val documentId = rows.getString(idColumn)
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(folder.uri, documentId)
                        val document = DocumentFile.fromTreeUri(context, childUri)
                            ?: throw java.io.IOException("Documento SAF no válido: ${childUri}")
                        val name = if (nameColumn >= 0 && !rows.isNull(nameColumn)) {
                            rows.getString(nameColumn)
                        } else {
                            runCatching { document.name }.getOrNull()
                        }?.trim().orEmpty()
                        val mime = if (mimeColumn >= 0 && !rows.isNull(mimeColumn)) rows.getString(mimeColumn) else null
                        val directory = if (mime != null) {
                            mime == DocumentsContract.Document.MIME_TYPE_DIR
                        } else {
                            runCatching { document.isDirectory }.getOrDefault(false)
                        }
                        add(SafLibraryChild(document, name, directory))
                    }
                }
            }
            return children
        } catch (error: Exception) {
            lastError = error
            if (attempt < 2) Thread.sleep(300L * (attempt + 1))
        }
    }
    throw java.io.IOException("No se pudo leer la carpeta de música; el proveedor SAF no está listo", lastError)
}

/** A selected tree is usable only with a read grant and a confirmed root. */
private fun resolveReadableSafLibraryRoot(
    context: Context,
    treeUri: Uri
): Pair<DocumentFile, List<SafLibraryChild>> {
    require(treeUri.toString().isNotBlank()) { "La URI de la carpeta está vacía" }
    val root = DocumentFile.fromTreeUri(context, treeUri)
        ?: throw java.io.IOException("No se pudo abrir la carpeta seleccionada")
    val persistedGrant = context.contentResolver.persistedUriPermissions.any {
        it.uri == treeUri && it.isReadPermission
    }
    val transientGrant = context.checkUriPermission(
        root.uri,
        android.os.Process.myPid(),
        android.os.Process.myUid(),
        Intent.FLAG_GRANT_READ_URI_PERMISSION
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (!persistedGrant && !transientGrant) {
        throw SecurityException("Se perdió el permiso de lectura de la carpeta seleccionada")
    }

    var lastError: Exception? = null
    repeat(3) { attempt ->
        try {
            val children = listSafLibraryChildren(context, root)
            if (children.isNotEmpty() || runCatching { root.exists() }.getOrDefault(false)) {
                return root to children
            }
            lastError = java.io.IOException("Android todavía no confirma que la carpeta esté disponible")
        } catch (error: Exception) {
            lastError = error
        }
        if (attempt < 2) Thread.sleep(300L * (attempt + 1))
    }
    throw java.io.IOException("No se pudo confirmar el acceso a la carpeta de música", lastError)
}

/** Scans only user-granted SAF folders. No MediaStore, network or downloads. */
class LocalMusicLibrary(private val context: Context) {
    private val database by lazy {
        Room.databaseBuilder(
            context.applicationContext,
            LocalLibraryDatabase::class.java,
            "mornye-local-library.db"
        )
            .addMigrations(LocalLibraryDatabase.MIGRATION_1_2, LocalLibraryDatabase.MIGRATION_2_3, LocalLibraryDatabase.MIGRATION_3_4, LocalLibraryDatabase.MIGRATION_4_5, LocalLibraryDatabase.MIGRATION_5_6, LocalLibraryDatabase.MIGRATION_6_7, LocalLibraryDatabase.MIGRATION_7_8)
            .build()
    }

    val collections by lazy { LibraryCollectionsRepository(database) }

    suspend fun cachedTracks(): List<LocalMusicTrack> = withContext(Dispatchers.IO) {
        val dao = database.localTrackDao()
        val rows = dao.getAllMetadata()

        // Read only one already-normalized cover per album in a single query.
        // Opening the app must be a read-only cache restore: no rescanning,
        // artwork rewriting, or database cleanup on the startup path.
        val artworkByUri = dao.getAlbumArtworks().associate { it.uri to it.artworkBytes }
        val artworkByAlbum = HashMap<String, ByteArray>()
        rows.forEach { row ->
            artworkByUri[row.uri]?.let { artwork ->
                artworkByAlbum.putIfAbsent(albumArtworkKey(row.artist, row.album, row.uri), artwork)
            }
        }

        val overrides = database.metadataOverrideDao().getAll().associateBy { it.trackUri }
        rows.map { row ->
            val override = overrides[row.uri]
            val title = override?.title ?: row.title
            val artist = override?.artist ?: row.artist
            val album = override?.album ?: row.album
            val genre = if (override != null) override.genre else row.genre
            val artwork = artworkByAlbum[albumArtworkKey(row.artist, row.album, row.uri)]
            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setGenre(genre)
                .build()
            val item = MediaItem.Builder()
                .setMediaId(row.uri)
                .setUri(Uri.parse(row.uri))
                .setMediaMetadata(metadata)
                .build()
            LocalMusicTrack(
                Uri.parse(row.uri), title, artist, album, row.durationMs,
                artwork, item, row.lyrics, genre, row.folderPath.orEmpty(),
                row.albumArtist, row.year, row.trackNumber, row.discNumber, row.composer,
                row.lyricist, row.comment, row.publisher, row.copyright, row.rawTagsJson,
                row.lyricsSource, row.codec, row.bitrateKbps, row.sampleRateHz, row.channels,
                row.bitDepth, row.isLossless
            )
        }
    }

    /**
     * Enriches rows created by older app versions once after the Room migration.
     * The cached library is already visible before this IO-only pass starts.
     * Each batch is committed so an interrupted pass resumes on the next launch.
     */
    suspend fun enrichCachedMetadata(onBatch: suspend () -> Unit = {}): Int = withContext(Dispatchers.IO) {
        val dao = database.localTrackDao()
        val artworkByUri = dao.getAlbumArtworks().associate { it.uri to it.artworkBytes }
        val processedArtworkAlbums = HashSet<String>()
        dao.getAllMetadata().forEach { row ->
            if (row.uri in artworkByUri) {
                processedArtworkAlbums.add(albumArtworkKey(row.artist, row.album, row.uri))
            }
        }

        var enriched = 0
        while (true) {
            val pending = dao.getTracksNeedingTagScan(24)
            if (pending.isEmpty()) break
            val updated = pending.map { row ->
                runCatching {
                    val uri = Uri.parse(row.uri)
                    val fileName = resolveAudioFileName(uri) ?: "audio.bin"
                    val extension = fileName.substringAfterLast('.', "").lowercase()
                    val tags = LocalAudioTagReader.read(context, uri, extension)
                    val technical = readAudioTechnicalInfo(uri)
                    val document = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
                    val sidecarLyrics = document?.let { readSidecarLyrics(it) }
                    val title = tags.title ?: row.title
                    val artist = tags.artist ?: row.artist
                    val album = tags.album ?: row.album
                    val genre = tags.genre ?: row.genre
                    val lyrics = sidecarLyrics ?: row.lyrics ?: tags.lyrics
                    val lyricsSource = when {
                        sidecarLyrics != null -> "sidecar"
                        row.lyrics != null -> row.lyricsSource ?: "local"
                        tags.lyrics != null -> "embedded"
                        else -> row.lyricsSource
                    }
                    val artworkKey = albumArtworkKey(artist, album, row.uri)
                    val parsedArtwork = tags.artwork?.let(::preserveEmbeddedArtwork)
                    val artwork = row.artworkBytes ?: parsedArtwork?.takeIf {
                        processedArtworkAlbums.add(artworkKey)
                    }
                    row.copy(
                        title = title,
                        artist = artist,
                        album = album,
                        genre = genre,
                        lyrics = lyrics,
                        artworkBytes = artwork,
                        albumArtist = tags.albumArtist ?: row.albumArtist,
                        year = tags.year ?: row.year,
                        trackNumber = tags.trackNumber.toTagNumber() ?: row.trackNumber,
                        discNumber = tags.discNumber.toTagNumber() ?: row.discNumber,
                        composer = tags.composer ?: row.composer,
                        lyricist = tags.lyricist ?: row.lyricist,
                        comment = tags.comment ?: row.comment,
                        publisher = tags.publisher ?: row.publisher,
                        copyright = tags.copyright ?: row.copyright,
                        rawTagsJson = tags.toRawJson() ?: row.rawTagsJson,
                        lyricsSource = lyricsSource,
                        codec = technical?.mimeType ?: row.codec ?: extension.uppercase(),
                        bitrateKbps = technical?.bitrateKbps ?: row.bitrateKbps,
                        sampleRateHz = technical?.sampleRateHz ?: row.sampleRateHz,
                        channels = technical?.channels ?: row.channels,
                        bitDepth = technical?.bitDepth ?: row.bitDepth,
                        isLossless = technical?.isLossless ?: row.isLossless
                            ?: (extension in setOf("flac", "alac")),
                        tagReadVersion = 1
                    )
                }.getOrElse { row.copy(tagReadVersion = 1) }
            }
            dao.insertAll(updated)
            enriched += updated.size
            withContext(Dispatchers.Main) { onBatch() }
        }
        enriched
    }

    private fun resolveAudioFileName(uri: Uri): String? {
        val documentName = runCatching { DocumentFile.fromSingleUri(context, uri)?.name }
            .getOrNull()?.takeIf { it.contains('.') }
        if (documentName != null) return documentName
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.contains('.') }
    }

    suspend fun saveMetadata(
        track: LocalMusicTrack,
        title: String,
        artist: String,
        album: String,
        genre: String?
    ): LocalMusicTrack = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { track.title }
        val cleanArtist = artist.trim().ifBlank { track.artist }
        val cleanAlbum = album.trim().ifBlank { track.album }
        val cleanGenre = genre?.trim()?.takeIf { it.isNotEmpty() }
        val override = TrackMetadataOverrideEntity(
            track.uri.toString(), cleanTitle, cleanArtist, cleanAlbum, cleanGenre
        )
        database.metadataOverrideDao().upsert(override)
        track.withOverride(override)
    }

    private fun LocalMusicTrack.withOverride(override: TrackMetadataOverrideEntity?): LocalMusicTrack {
        if (override == null) return this
        val metadata = MediaMetadata.Builder()
            .setTitle(override.title)
            .setArtist(override.artist)
            .setAlbumTitle(override.album)
            .setGenre(override.genre)
            .build()
        val updatedItem = mediaItem.buildUpon().setMediaMetadata(metadata).build()
        return copy(
            title = override.title,
            artist = override.artist,
            album = override.album,
            genre = override.genre,
            mediaItem = updatedItem
        )
    }

    private fun toLocalTrack(row: LocalTrackEntity): LocalMusicTrack {
        val metadata = MediaMetadata.Builder()
            .setTitle(row.title)
            .setArtist(row.artist)
            .setAlbumTitle(row.album)
            .setGenre(row.genre)
            .build()
        val item = MediaItem.Builder()
            .setMediaId(row.uri)
            .setUri(Uri.parse(row.uri))
            .setMediaMetadata(metadata)
            .build()
        return LocalMusicTrack(
            Uri.parse(row.uri), row.title, row.artist, row.album,
            row.durationMs, row.artworkBytes, item, row.lyrics, row.genre, row.folderPath.orEmpty(),
            row.albumArtist, row.year, row.trackNumber, row.discNumber, row.composer,
            row.lyricist, row.comment, row.publisher, row.copyright, row.rawTagsJson,
            row.lyricsSource, row.codec, row.bitrateKbps, row.sampleRateHz, row.channels,
            row.bitDepth, row.isLossless
        )
    }

    companion object {
        private const val MAX_LYRICS_CHARS = 200_000
        private const val MAX_EMBEDDED_ARTWORK_BYTES = 16 * 1024 * 1024
        private const val PREFS = "mornye_local_library"
        private const val TREE_URI = "selected_tree_uri"
        private const val EXCLUDED_FOLDERS = "excluded_folder_paths"
        private const val EXCLUDED_TRACK_URIS = "excluded_track_uris"
    }

    fun savedTreeUri(): Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(TREE_URI, null)?.let(Uri::parse)

    fun rememberTree(uri: Uri) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(TREE_URI, uri.toString()).apply()
    }

    /** Removes a folder from the app's index only; original audio files are never deleted. */
    suspend fun removeFolderFromLibrary(folderPath: String): Set<String> = withContext(Dispatchers.IO) {
        val normalizedPath = normalizeLibraryFolderPath(folderPath)
        val descendantPrefix = if (normalizedPath.isBlank()) "" else "$normalizedPath/"
        val trackDao = database.localTrackDao()
        val removedUris = trackDao.getUrisInFolder(normalizedPath, descendantPrefix).toSet()

        database.withTransaction {
            trackDao.deleteFolderTracks(normalizedPath, descendantPrefix)
            database.metadataOverrideDao().deleteOrphanOverrides()
            database.collectionsDao().deleteOrphanFavorites()
            database.collectionsDao().deleteOrphanPlaylistTracks()
        }

        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val excluded = preferences.getStringSet(EXCLUDED_FOLDERS, emptySet()).orEmpty().toMutableSet()
        excluded.add(normalizedPath)
        val excludedUris = preferences.getStringSet(EXCLUDED_TRACK_URIS, emptySet()).orEmpty().toMutableSet()
        excludedUris.addAll(removedUris)
        preferences.edit()
            .putStringSet(EXCLUDED_FOLDERS, excluded)
            .putStringSet(EXCLUDED_TRACK_URIS, excludedUris)
            .apply()
        removedUris
    }

    private fun excludedFolderPaths(): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(EXCLUDED_FOLDERS, emptySet())
            .orEmpty()
            .map(::normalizeLibraryFolderPath)
            .toSet()

    private fun excludedTrackUris(): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(EXCLUDED_TRACK_URIS, emptySet())
            .orEmpty()

    suspend fun scan(treeUri: Uri): List<LocalMusicTrack> = withContext(Dispatchers.IO) {
        // Verify the persisted SAF grant before touching the tree. A provider
        // that is still mounting/loading must fail, not look like an empty folder.
        val (root, rootChildren) = resolveReadableSafLibraryRoot(context, treeUri)
        val scanned = mutableListOf<LocalMusicTrack>()
        val artworkByAlbum = HashMap<String, ByteArray>()
        val excludedPaths = excludedFolderPaths()
        val excludedUris = excludedTrackUris()
        // Existing URIs are loaded once; metadata/artwork/codec extraction is reserved for new files.
        val indexedUris = database.localTrackDao().getIndexedTrackUris().toHashSet()
        val pending = ArrayDeque<Pair<DocumentFile, String>>()
        pending.addLast(root to "")
        while (pending.isNotEmpty()) {
            val (folder, relativePath) = pending.removeLast()
            val children = if (folder.uri == root.uri) rootChildren else listSafLibraryChildren(context, folder)
            for (child in children) {
                val childName = child.name.ifBlank { "Sin nombre" }
                if (child.isDirectory) {
                    val nextPath = if (relativePath.isBlank()) childName else "$relativePath/$childName"
                    if (!isLibraryFolderExcluded(nextPath, excludedPaths)) {
                        pending.addLast(child.document to nextPath)
                    }
                } else if (LocalAudioFormatPolicy.isSupportedFileName(childName) &&
                    !isLibraryFolderExcluded(relativePath, excludedPaths) &&
                    shouldIndexLibraryTrack(child.document.uri.toString(), indexedUris, excludedUris)
                ) {
                    runCatching { readTrack(child.document, relativePath) }.getOrNull()
                        ?.let { track ->
                            indexedUris.add(track.uri.toString())
                            scanned.add(shareArtwork(track, artworkByAlbum))
                        }
                }
            }
        }
        persistScannedTracks(scanned)
    }

    /**
     * Scans Android's indexed audio library across shared external volumes,
     * which includes removable SD-card storage when it has been indexed by MediaStore.
     */
    suspend fun scanMediaStore(): List<LocalMusicTrack> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.RELATIVE_PATH
            )
        } else {
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME
            )
        }
        val scanned = mutableListOf<LocalMusicTrack>()
        val artworkByAlbum = HashMap<String, ByteArray>()
        val excludedPaths = excludedFolderPaths()
        val excludedUris = excludedTrackUris()
        val indexedUris = database.localTrackDao().getIndexedTrackUris().toHashSet()
        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.Audio.Media.DISPLAY_NAME} COLLATE NOCASE ASC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameColumn) ?: continue
                if (!LocalAudioFormatPolicy.isSupportedFileName(name)) continue
                val id = cursor.getLong(idColumn)
                val uri = Uri.withAppendedPath(collection, id.toString())
                val folderPath = if (pathColumn >= 0) {
                    cursor.getString(pathColumn).orEmpty().trimEnd('/')
                } else {
                    "Almacenamiento compartido"
                }
                if (isLibraryFolderExcluded(folderPath, excludedPaths) ||
                    !shouldIndexLibraryTrack(uri.toString(), indexedUris, excludedUris)
                ) continue
                runCatching { readTrackFromUri(uri, name, folderPath) }
                    .getOrNull()?.let { track ->
                        indexedUris.add(track.uri.toString())
                        scanned.add(shareArtwork(track, artworkByAlbum))
                    }
            }
        }
        persistScannedTracks(scanned)
    }

    private fun readTrackFromUri(uri: Uri, fileName: String, folderPath: String): LocalMusicTrack? {
        val retriever = MediaMetadataRetriever()
        return try {
            val tags = LocalAudioTagReader.read(context, uri, fileName.substringAfterLast('.', ""))
            val technical = readAudioTechnicalInfo(uri)
            val retrieverReady = runCatching { retriever.setDataSource(context, uri); true }.getOrDefault(false)
            val mediaTitle = if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) else null
            val mediaArtist = if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) else null
            val mediaAlbum = if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) else null
            val title = tags.title ?: mediaTitle?.takeIf(String::isNotBlank) ?: fileName.substringBeforeLast('.')
            val artist = tags.artist ?: mediaArtist?.takeIf(String::isNotBlank) ?: "Artista desconocido"
            val album = tags.album ?: mediaAlbum?.takeIf(String::isNotBlank) ?: "Álbum desconocido"
            val duration = if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L else 0L
            val genre = tags.genre ?: if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                ?.trim()?.takeIf { it.isNotEmpty() } else null
            val artwork = (tags.artwork ?: if (retrieverReady) retriever.embeddedPicture else null)?.let(::preserveEmbeddedArtwork)
            val metadata = MediaMetadata.Builder()
                .setTitle(title).setArtist(artist).setAlbumTitle(album).setGenre(genre).build()
            val item = MediaItem.Builder().setMediaId(uri.toString()).setUri(uri).setMediaMetadata(metadata).build()
            LocalMusicTrack(
                uri, title, artist, album, duration, artwork, item, tags.lyrics, genre, folderPath,
                tags.albumArtist, tags.year, tags.trackNumber.toTagNumber(), tags.discNumber.toTagNumber(),
                tags.composer, tags.lyricist, tags.comment, tags.publisher, tags.copyright,
                tags.toRawJson(), if (tags.lyrics != null) "embedded" else null,
                technical?.mimeType ?: fileName.substringAfterLast('.', "").uppercase(),
                technical?.bitrateKbps, technical?.sampleRateHz, technical?.channels, technical?.bitDepth,
                technical?.isLossless ?: (fileName.substringAfterLast('.', "").lowercase() in setOf("flac", "alac"))
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun persistScannedTracks(scanned: List<LocalMusicTrack>): List<LocalMusicTrack> {
        val artworkSharedTracks = deduplicateArtwork(scanned)
        database.withTransaction {
            // Upsert discovered files without clearing the existing library.
            // Previously indexed tracks remain available when the user adds music.
            val persistedArtworkAlbums = HashSet<String>()
            database.localTrackDao().insertAll(artworkSharedTracks.map { track ->
                val artwork = track.artworkBytes?.takeIf {
                    persistedArtworkAlbums.add(albumArtworkKey(track))
                }
                LocalTrackEntity(
                    track.uri.toString(), track.title, track.artist, track.album,
                    track.durationMs, artwork, track.lyrics, track.genre, track.folderPath,
                    track.albumArtist, track.year, track.trackNumber, track.discNumber, track.composer,
                    track.lyricist, track.comment, track.publisher, track.copyright, track.rawTagsJson,
                    track.lyricsSource, track.codec, track.bitrateKbps, track.sampleRateHz, track.channels,
                    track.bitDepth, track.isLossless
                )
            })
        }
        // Return the complete persisted library, not only the folder just scanned.
        // This keeps Inicio, Biblioteca, Buscar, queue and mini-player in sync
        // after adding music from a second folder or removable SD card.
        return cachedTracks()
    }

    /**
     * Reuses one in-memory cover per artist/album instead of retaining a separate
     * byte array for every track. Media3 metadata is rebuilt to reference that
     * same array, so the queue does not keep duplicate cover payloads either.
     */
    private fun albumArtworkKey(track: LocalMusicTrack): String =
        albumArtworkKey(track.artist, track.album, track.uri.toString())

    private fun albumArtworkKey(artist: String, album: String, uri: String): String {
        val normalizedArtist = artist.trim().lowercase()
        val normalizedAlbum = album.trim().lowercase()
        return if (normalizedArtist == "artista desconocido" ||
            normalizedAlbum == "álbum desconocido"
        ) "track:$uri" else "$normalizedArtist|$normalizedAlbum"
    }

    private fun shareArtwork(
        track: LocalMusicTrack,
        artworkByAlbum: MutableMap<String, ByteArray>
    ): LocalMusicTrack {
        val artwork = track.artworkBytes ?: return track
        val sharedArtwork = artworkByAlbum.getOrPut(albumArtworkKey(track)) { artwork }
        if (sharedArtwork === artwork) return track
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setGenre(track.genre)
            .build()
        return track.copy(
            artworkBytes = sharedArtwork,
            mediaItem = track.mediaItem.buildUpon().setMediaMetadata(metadata).build()
        )
    }

    private fun deduplicateArtwork(tracks: List<LocalMusicTrack>): List<LocalMusicTrack> {
        val artworkByAlbum = HashMap<String, ByteArray>()
        tracks.forEach { track ->
            track.artworkBytes?.let { artworkByAlbum.putIfAbsent(albumArtworkKey(track), it) }
        }
        return tracks.map { track ->
            val sharedArtwork = artworkByAlbum[albumArtworkKey(track)]
            if (sharedArtwork == null || sharedArtwork === track.artworkBytes) track
            else {
                val metadata = MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setGenre(track.genre)
                    .build()
                track.copy(
                    artworkBytes = sharedArtwork,
                    mediaItem = track.mediaItem.buildUpon().setMediaMetadata(metadata).build()
                )
            }
        }
    }

    /**
     * Keep the exact image bytes embedded in the audio file. Decoding is deferred
     * to the UI, where the bitmap is sized for the actual surface; never re-encode
     * the source as a low-resolution JPEG or alter its color profile.
     */
    private fun preserveEmbeddedArtwork(source: ByteArray): ByteArray? = runCatching {
        if (source.isEmpty() || source.size > MAX_EMBEDDED_ARTWORK_BYTES) return@runCatching null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else source
    }.getOrNull()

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
                val buffer = CharArray(8_192)
                val content = StringBuilder()
                while (content.length < MAX_LYRICS_CHARS) {
                    val remaining = (MAX_LYRICS_CHARS - content.length).coerceAtMost(buffer.size)
                    val count = reader.read(buffer, 0, remaining)
                    if (count <= 0) break
                    content.append(buffer, 0, count)
                }
                content.toString().takeIf(String::isNotBlank)
            }
        }.getOrNull()
    }

    private data class AudioTechnicalInfo(
        val mimeType: String?,
        val bitrateKbps: Int?,
        val sampleRateHz: Int?,
        val channels: Int?,
        val bitDepth: Int?,
        val isLossless: Boolean
    )

    private fun readAudioTechnicalInfo(uri: Uri): AudioTechnicalInfo? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("audio/")) continue
                val bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                    format.getInteger(MediaFormat.KEY_BIT_RATE).takeIf { it > 0 }?.div(1000)
                } else null
                val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it > 0 }
                } else null
                val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).takeIf { it > 0 }
                } else null
                val pcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else 0
                val bitDepth = when (pcmEncoding) {
                    AudioFormat.ENCODING_PCM_8BIT -> 8
                    AudioFormat.ENCODING_PCM_16BIT -> 16
                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                    AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
                    else -> if (format.containsKey("bits-per-sample")) {
                        format.getInteger("bits-per-sample").takeIf { it > 0 }
                    } else null
                }
                val lossless = mime in setOf("audio/flac", "audio/alac", "audio/raw", "audio/wav", "audio/x-wav")
                return AudioTechnicalInfo(mime, bitrate, sampleRate, channels, bitDepth, lossless)
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun String?.toTagNumber(): Int? = this?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }

    private fun AudioTagData.toRawJson(): String? = runCatching {
        val json = org.json.JSONObject()
        values.forEach { (key, entries) ->
            val array = org.json.JSONArray()
            entries.forEach { value -> array.put(value) }
            json.put(key, array)
        }
        json.toString()
    }.getOrNull()

    private fun readTrack(file: DocumentFile, folderPath: String): LocalMusicTrack? {
        val uri = file.uri
        val fileName = file.name ?: "Pista sin título"
        val retriever = MediaMetadataRetriever()
        return try {
            val tags = LocalAudioTagReader.read(context, uri, fileName.substringAfterLast('.', ""))
            val technical = readAudioTechnicalInfo(uri)
            val retrieverReady = runCatching { retriever.setDataSource(context, uri); true }.getOrDefault(false)
            val mediaTitle = if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) else null
            val mediaArtist = if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) else null
            val mediaAlbum = if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) else null
            val title = tags.title ?: mediaTitle?.takeIf(String::isNotBlank) ?: fileName.substringBeforeLast('.')
            val artist = tags.artist ?: mediaArtist?.takeIf(String::isNotBlank) ?: "Artista desconocido"
            val album = tags.album ?: mediaAlbum?.takeIf(String::isNotBlank) ?: "Álbum desconocido"
            val duration = if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L else 0L
            val genre = tags.genre ?: if (retrieverReady) retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                ?.trim()?.takeIf { it.isNotEmpty() } else null
            val artwork = (tags.artwork ?: if (retrieverReady) retriever.embeddedPicture else null)?.let(::preserveEmbeddedArtwork)
            val sidecarLyrics = readSidecarLyrics(file)
            val lyrics = sidecarLyrics ?: tags.lyrics
            val lyricsSource = if (sidecarLyrics != null) "sidecar" else if (tags.lyrics != null) "embedded" else null
            val metadata = MediaMetadata.Builder()
                .setTitle(title).setArtist(artist).setAlbumTitle(album).setGenre(genre).build()
            val item = MediaItem.Builder().setMediaId(uri.toString()).setUri(uri).setMediaMetadata(metadata).build()
            LocalMusicTrack(
                uri, title, artist, album, duration, artwork, item, lyrics, genre, folderPath,
                tags.albumArtist, tags.year, tags.trackNumber.toTagNumber(), tags.discNumber.toTagNumber(),
                tags.composer, tags.lyricist, tags.comment, tags.publisher, tags.copyright,
                tags.toRawJson(), lyricsSource, technical?.mimeType ?: fileName.substringAfterLast('.', "").uppercase(),
                technical?.bitrateKbps, technical?.sampleRateHz, technical?.channels, technical?.bitDepth,
                technical?.isLossless ?: (fileName.substringAfterLast('.', "").lowercase() in setOf("flac", "alac"))
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
