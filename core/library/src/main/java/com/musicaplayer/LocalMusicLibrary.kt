package com.musicaplayer

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.AudioFormat
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.content.ContentUris
import android.provider.OpenableColumns
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.Room
import androidx.room.withTransaction
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.ArrayDeque

fun <T> preserveCachedTracksOnEmptyScan(
    scanned: List<T>,
    cached: List<T>
): List<T> = if (scanned.isEmpty() && cached.isNotEmpty()) cached else scanned

fun shouldPreserveIndexedLibraryAfterEmptyScan(
    scannedTrackCount: Int,
    indexedTrackCount: Int
): Boolean = scannedTrackCount == 0 && indexedTrackCount > 0

fun shouldIndexLibraryTrack(uri: String, indexedUris: Set<String>, excludedUris: Set<String>): Boolean =
    uri !in indexedUris && uri !in excludedUris

fun isTrackSourceChanged(
    previousModifiedAt: Long,
    previousSizeBytes: Long,
    currentModifiedAt: Long,
    currentSizeBytes: Long
): Boolean =
    (currentModifiedAt > 0L && currentModifiedAt != previousModifiedAt) ||
        (currentSizeBytes > 0L && currentSizeBytes != previousSizeBytes)

fun normalizeLibraryFolderPath(path: String): String =
    path.trim().trim('/').replace(Regex("/+"), "/")

fun isLibraryFolderExcluded(path: String, excludedPaths: Set<String>): Boolean {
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
    val isLossless: Boolean? = null,
    val sourceModifiedAt: Long = 0L,
    val sourceSizeBytes: Long = 0L
)

private data class SafLibraryChild(
    val document: DocumentFile,
    val name: String,
    val isDirectory: Boolean
)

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
                        val document = DocumentFile.fromSingleUri(context, childUri)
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

class LocalMusicLibrary(private val context: Context) {
    private val database by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        sharedDatabase(context.applicationContext)
    }

    val collections by lazy { LibraryCollectionsRepository(database) }

    suspend fun cachedTracks(): List<LocalMusicTrack> = withContext(Dispatchers.IO) {
        val dao = database.localTrackDao()
        val rows = dao.getAllMetadata()

        val overrides = database.metadataOverrideDao().getAll().associateBy { it.trackUri }
        rows.map { row ->
            val override = overrides[row.uri]
            val title = override?.title ?: row.title
            val artist = override?.artist ?: row.artist
            val album = override?.album ?: row.album
            val genre = if (override != null) override.genre else row.genre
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
                null, item, row.lyrics, genre, row.folderPath.orEmpty(),
                row.albumArtist, row.year, row.trackNumber, row.discNumber, row.composer,
                row.lyricist, row.comment, row.publisher, row.copyright, null,
                row.lyricsSource, row.codec, row.bitrateKbps, row.sampleRateHz, row.channels,
                row.bitDepth, row.isLossless,
                sourceSizeBytes = row.sourceSizeBytes
            )
        }.distinctBy { track ->
            listOf(track.title.trim().lowercase(), track.artist.trim().lowercase(), track.album.trim().lowercase(), track.durationMs.toString(), track.sourceSizeBytes.toString()).joinToString("|")
        }
    }

    
    suspend fun artworkFor(uri: String): ByteArray? = withContext(Dispatchers.IO) {
        database.localTrackDao().getArtwork(uri)
    }

    

    suspend fun enrichCachedMetadata(onBatch: suspend () -> Unit = {}): Int = withContext(Dispatchers.IO) {
        val dao = database.localTrackDao()
        val processedArtworkAlbums = HashSet<String>()
        var enriched = 0
        var lastNotifyAt = android.os.SystemClock.elapsedRealtime()
        var hasUnnotifiedChanges = false
        while (true) {
            val pending = dao.getTracksNeedingTagScan(8)
            if (pending.isEmpty()) break
            val updated = pending.map { row ->
                runCatching {
                    val uri = Uri.parse(row.uri)
                    val fileName = resolveAudioFileName(uri) ?: "audio.bin"
                    val extension = fileName.substringAfterLast('.', "").lowercase()
                    val tags = LocalAudioTagReader.read(context, uri, extension)
                    val technical = readAudioTechnicalInfo(uri)
                    val title = tags.title ?: row.title
                    val artist = tags.artist ?: row.artist
                    val album = tags.album ?: row.album
                    val genre = tags.genre ?: row.genre
                    val lyrics = tags.lyrics ?: row.lyrics?.takeIf { row.lyricsSource != "sidecar" }
                    val lyricsSource = when {
                        tags.lyrics != null -> "embedded"
                        row.lyrics != null && row.lyricsSource != "sidecar" -> row.lyricsSource ?: "embedded"
                        else -> null
                    }
                    val artworkKey = albumArtworkKey(artist, album, row.uri)
                    val parsedArtwork = tags.artwork?.let(::preserveEmbeddedArtwork)
                    val artwork = row.artworkBytes ?: parsedArtwork?.takeIf { processedArtworkAlbums.add(artworkKey) }
                    row.copy(
                        title = title, artist = artist, album = album, genre = genre, lyrics = lyrics,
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
                        isLossless = technical?.isLossless ?: row.isLossless ?: (extension == "flac"),
                        tagReadVersion = 2
                    )
                }.getOrElse { row.copy(tagReadVersion = 2) }
            }
            dao.insertAll(updated)
            enriched += updated.size
            hasUnnotifiedChanges = true
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastNotifyAt >= 3_000L) {
                withContext(Dispatchers.Main) { onBatch() }
                lastNotifyAt = now
                hasUnnotifiedChanges = false
            }
        }
        if (hasUnnotifiedChanges) withContext(Dispatchers.Main) { onBatch() }
        enriched
    }

    private fun resolveAudioFileName(uri: Uri): String? {
        val documentName = runCatching { DocumentFile.fromSingleUri(context, uri)?.name }
            .getOrNull()?.takeIf { it.contains('.') }
        if (documentName != null) return documentName
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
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
        @Volatile private var databaseInstance: LocalLibraryDatabase? = null

        private fun sharedDatabase(context: Context): LocalLibraryDatabase =
            databaseInstance ?: synchronized(LocalMusicLibrary::class.java) {
                databaseInstance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LocalLibraryDatabase::class.java,
                    "mornye-local-library.db"
                )
                    .addMigrations(
                        LocalLibraryDatabase.MIGRATION_1_2,
                        LocalLibraryDatabase.MIGRATION_2_3,
                        LocalLibraryDatabase.MIGRATION_3_4,
                        LocalLibraryDatabase.MIGRATION_4_5,
                        LocalLibraryDatabase.MIGRATION_5_6,
                        LocalLibraryDatabase.MIGRATION_6_7,
                        LocalLibraryDatabase.MIGRATION_7_8,
                        LocalLibraryDatabase.MIGRATION_8_9,
                        LocalLibraryDatabase.MIGRATION_9_10,
                        LocalLibraryDatabase.MIGRATION_10_11,
                        LocalLibraryDatabase.MIGRATION_11_12,
                        LocalLibraryDatabase.MIGRATION_12_13
                    )
                    .build()
                    .also { databaseInstance = it }
            }

        private const val SCAN_BATCH_SIZE = 4
        private val scanMutex = Mutex()
        private const val MAX_EMBEDDED_ARTWORK_BYTES = 8 * 1024 * 1024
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

    
    suspend fun removeFolderFromLibrary(folderPath: String): Set<String> = withContext(Dispatchers.IO) {
        val normalizedPath = normalizeLibraryFolderPath(folderPath)
        val descendantPrefix = if (normalizedPath.isBlank()) "" else "$normalizedPath/"
        val trackDao = database.localTrackDao()
        val removedUris = trackDao.getUrisInFolder(normalizedPath, descendantPrefix).toSet()

        database.withTransaction {
            trackDao.deleteFolderTracks(normalizedPath, descendantPrefix)
            database.metadataOverrideDao().deleteOrphanOverrides()
            database.collectionsDao().deleteOrphanFavorites()
            database.collectionsDao().deleteOrphanRatings()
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


    suspend fun scanMediaStore(): List<LocalMusicTrack> {
        val selectedTree = savedTreeUri()
            ?: throw IllegalStateException("Selecciona una única carpeta para buscar tu música")
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return scan(selectedTree)
        val documentId = runCatching { DocumentsContract.getTreeDocumentId(selectedTree) }.getOrNull()
            ?: return scan(selectedTree)
        val folderScope = selectedFolderScope(documentId) ?: return scan(selectedTree)
        return scanMutex.withLock {
        withContext(Dispatchers.IO) {
            val sourceKey = "selected-folder"
            val sourceDao = database.librarySourceDao()
            val previousSource = sourceDao.get(sourceKey)
            val scanId = maxOf(System.currentTimeMillis(), (previousSource?.scanId ?: 0L) + 1L)
            sourceDao.upsert(LibrarySourceEntity(sourceKey, "Música del dispositivo", scanId, "running", previousSource?.lastSuccessfulScanAt ?: 0L))
            try {
                val dao = database.localTrackDao()
                val sourceStates = dao.getTrackSourceStates().associateBy { it.uri }
                val excludedPaths = excludedFolderPaths()
                val excludedUris = excludedTrackUris()
                val seen = ArrayList<String>(100)
                val batch = ArrayList<LocalMusicTrack>(SCAN_BATCH_SIZE)
                var totalSeen = 0
                val projection = buildList {
                    add(MediaStore.Audio.Media._ID)
                    add(MediaStore.Audio.Media.DISPLAY_NAME)
                    add(MediaStore.Audio.Media.DATE_MODIFIED)
                    add(MediaStore.Audio.Media.SIZE)
                    add(MediaStore.Audio.Media.RELATIVE_PATH)
                    add(MediaStore.MediaColumns.VOLUME_NAME)
                }.toTypedArray()
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${MediaStore.Audio.Media.DISPLAY_NAME} COLLATE NOCASE ASC"
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val modifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                    val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    val pathColumn = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                    val volumeColumn = cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
                    if (pathColumn < 0 || volumeColumn < 0) {
                        throw java.io.IOException("Android no pudo identificar la carpeta seleccionada")
                    }
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() } ?: continue
                        if (!LocalAudioFormatPolicy.isSupportedFileName(name)) continue
                        val relativePath = cursor.getString(pathColumn).orEmpty()
                        val folderPath = relativePath.trim('/')
                        val volumeName = cursor.getString(volumeColumn).orEmpty()
                        if (!isMediaStoreTrackInSelectedFolder(relativePath, volumeName, folderScope)) continue
                        if (isLibraryFolderExcluded(folderPath, excludedPaths)) continue
                        val id = cursor.getLong(idColumn)
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        val key = uri.toString()
                        if (key in excludedUris) continue
                        val modified = cursor.getLong(modifiedColumn).coerceAtLeast(0L) * 1000L
                        val size = cursor.getLong(sizeColumn).coerceAtLeast(0L)
                        seen.add(key)
                        totalSeen++
                        val previous = sourceStates[key]
                        if (previous == null || isTrackSourceChanged(previous.sourceModifiedAt, previous.sourceSizeBytes, modified, size)) {
                            readTrack(uri, name, folderPath, modified, size)?.let { track ->
                                batch.add(track)
                                if (batch.size >= SCAN_BATCH_SIZE) {
                                    persistScannedTracks(batch, sourceKey, scanId)
                                    batch.clear()
                                }
                            }
                        }
                        if (seen.size >= 100) {
                            dao.markSeen(seen.toList(), sourceKey, scanId)
                            seen.clear()
                        }
                    }
                } ?: throw java.io.IOException("Android no pudo consultar la biblioteca de audio")
                if (seen.isNotEmpty()) dao.markSeen(seen, sourceKey, scanId)
                if (batch.isNotEmpty()) persistScannedTracks(batch, sourceKey, scanId)
                if (shouldPreserveIndexedLibraryAfterEmptyScan(totalSeen, sourceStates.size)) {
                    sourceDao.setStatus(sourceKey, "incomplete")
                    return@withContext cachedTracks()
                }
                database.withTransaction {
                    dao.deleteTracksNotSeenInCompletedScan(sourceKey, scanId)
                    database.metadataOverrideDao().deleteOrphanOverrides()
                    database.collectionsDao().deleteOrphanFavorites()
                    database.collectionsDao().deleteOrphanRatings()
                    database.collectionsDao().deleteOrphanPlaylistTracks()
                    sourceDao.complete(sourceKey, System.currentTimeMillis())
                }
                cachedTracks()
            } catch (error: Exception) {
                runCatching { sourceDao.setStatus(sourceKey, "failed") }
                throw error
            }
        }
    }
    }

    suspend fun scan(treeUri: Uri): List<LocalMusicTrack> = scanMutex.withLock {
        scanInternal(treeUri)
    }

    private suspend fun scanInternal(treeUri: Uri): List<LocalMusicTrack> = withContext(Dispatchers.IO) {
        val (root, rootChildren) = resolveReadableSafLibraryRoot(context, treeUri)
        val treeKey = "selected-folder"
        val sourceDao = database.librarySourceDao()
        val previousSource = sourceDao.get(treeKey)
        val scanId = maxOf(System.currentTimeMillis(), (previousSource?.scanId ?: 0L) + 1L)
        sourceDao.upsert(
            LibrarySourceEntity(
                treeUri = treeKey,
                displayName = runCatching { root.name }.getOrNull().orEmpty(),
                scanId = scanId,
                scanStatus = "running",
                lastSuccessfulScanAt = previousSource?.lastSuccessfulScanAt ?: 0L
            )
        )

        try {
            val scanned = ArrayList<LocalMusicTrack>(SCAN_BATCH_SIZE)
            val seenUris = ArrayList<String>(100)
            var totalSeenTracks = 0
            val excludedPaths = excludedFolderPaths()
            val excludedUris = excludedTrackUris()
            val sourceStates = database.localTrackDao().getTrackSourceStates().associateBy { it.uri }.toMutableMap()
            val indexedUris = sourceStates.keys.toHashSet()
            val pending = ArrayDeque<Pair<DocumentFile, String>>()
            val visitedFolders = HashSet<String>()

            suspend fun flushSeen() {
                if (seenUris.isNotEmpty()) {
                    database.localTrackDao().markSeen(seenUris.toList(), treeKey, scanId)
                    seenUris.clear()
                }
            }

            pending.addLast(root to "")
            while (pending.isNotEmpty()) {
                val (folder, relativePath) = pending.removeLast()
                if (!visitedFolders.add(folder.uri.toString())) continue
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
                        child.document.uri.toString() !in excludedUris
                    ) {
                        val childUri = child.document.uri.toString()
                        val previous = sourceStates[childUri]
                        val currentModifiedAt = runCatching { child.document.lastModified() }.getOrDefault(0L)
                        val currentSizeBytes = runCatching { child.document.length() }.getOrDefault(0L)
                        seenUris.add(childUri)
                        totalSeenTracks += 1
                        val isNew = childUri !in indexedUris
                        val changed = previous != null && isTrackSourceChanged(
                            previous.sourceModifiedAt,
                            previous.sourceSizeBytes,
                            currentModifiedAt,
                            currentSizeBytes
                        )
                        if (isNew || changed) {
                            runCatching { readTrack(child.document, relativePath) }.getOrNull()
                                ?.let { track ->
                                    indexedUris.add(childUri)
                                    sourceStates[childUri] = LocalTrackSourceState(
                                        childUri, track.sourceModifiedAt, track.sourceSizeBytes
                                    )
                                    scanned.add(track)
                                    if (scanned.size >= SCAN_BATCH_SIZE) {
                                        persistScannedTracks(scanned, treeKey, scanId)
                                        scanned.clear()
                                    }
                                }
                        } else {
                        }
                        if (seenUris.size >= 100) flushSeen()
                    }
                }
            }

            flushSeen()
            if (scanned.isNotEmpty()) persistScannedTracks(scanned, treeKey, scanId)

            if (shouldPreserveIndexedLibraryAfterEmptyScan(totalSeenTracks, sourceStates.size)) {
                sourceDao.setStatus(treeKey, "incomplete")
                return@withContext cachedTracks()
            }

            database.withTransaction {
                database.localTrackDao().deleteTracksNotSeenInCompletedScan(treeKey, scanId)
                database.metadataOverrideDao().deleteOrphanOverrides()
                database.collectionsDao().deleteOrphanFavorites()
                database.collectionsDao().deleteOrphanRatings()
                database.collectionsDao().deleteOrphanPlaylistTracks()
                sourceDao.complete(treeKey, System.currentTimeMillis())
            }
            cachedTracks()
        } catch (error: Exception) {
            runCatching { sourceDao.setStatus(treeKey, "failed") }
            throw error
        }
    }

    private suspend fun persistScannedTracks(scanned: List<LocalMusicTrack>, treeUri: String, scanId: Long) {
        val artworkSharedTracks = deduplicateArtwork(scanned)
        database.withTransaction {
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
                    track.bitDepth, track.isLossless,
                    sourceModifiedAt = track.sourceModifiedAt,
                    sourceSizeBytes = track.sourceSizeBytes,
                    sourceTreeUri = treeUri,
                    lastSeenScanId = scanId,
                    tagReadVersion = 2
                )
            })
        }
    }

    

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

    

    private fun preserveEmbeddedArtwork(source: ByteArray): ByteArray? = runCatching {
        if (source.isEmpty() || source.size > MAX_EMBEDDED_ARTWORK_BYTES) return@runCatching null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else source
    }.getOrNull()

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
                val lossless = mime == "audio/flac"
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

    private fun readTrack(file: DocumentFile, folderPath: String): LocalMusicTrack? =
        readTrack(file.uri, runCatching { file.name }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: file.uri.lastPathSegment?.substringAfterLast('/') ?: "Pista de audio",
            folderPath, runCatching { file.lastModified() }.getOrDefault(0L),
            runCatching { file.length() }.getOrDefault(0L))

    internal fun readTrack(uri: Uri, fileName: String, folderPath: String, sourceModifiedAt: Long, sourceSizeBytes: Long): LocalMusicTrack? {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (!LocalAudioFormatPolicy.isSupportedFileName(fileName)) return null

        val tags = runCatching { LocalAudioTagReader.read(context, uri, extension) }
            .getOrDefault(AudioTagData())
        val technical = runCatching { readAudioTechnicalInfo(uri) }.getOrNull()
        val retriever = runCatching { MediaMetadataRetriever() }.getOrNull()
        try {
            val retrieverReady = retriever?.let {
                runCatching { it.setDataSource(context, uri); true }.getOrDefault(false)
            } == true
            fun extract(key: Int): String? =
                if (retrieverReady) runCatching { retriever?.extractMetadata(key) }.getOrNull() else null

            val title = tags.title ?: extract(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf(String::isNotBlank) ?: fileName.substringBeforeLast('.')
            val artist = tags.artist ?: extract(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf(String::isNotBlank) ?: "Artista desconocido"
            val album = tags.album ?: extract(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf(String::isNotBlank) ?: "Álbum desconocido"
            val duration = extract(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val genre = tags.genre ?: extract(MediaMetadataRetriever.METADATA_KEY_GENRE)
                ?.trim()?.takeIf { it.isNotEmpty() }
            val artwork = tags.artwork?.let(::preserveEmbeddedArtwork)
            val lyrics = tags.lyrics
            val lyricsSource = if (lyrics != null) "embedded" else null
            val metadata = MediaMetadata.Builder()
                .setTitle(title).setArtist(artist).setAlbumTitle(album).setGenre(genre).build()
            val item = MediaItem.Builder().setMediaId(uri.toString()).setUri(uri).setMediaMetadata(metadata).build()
            return LocalMusicTrack(
                uri, title, artist, album, duration, artwork, item, lyrics, genre, folderPath,
                tags.albumArtist, tags.year, tags.trackNumber.toTagNumber(), tags.discNumber.toTagNumber(),
                tags.composer, tags.lyricist, tags.comment, tags.publisher, tags.copyright,
                tags.toRawJson(), lyricsSource, technical?.mimeType ?: extension.uppercase(),
                technical?.bitrateKbps, technical?.sampleRateHz, technical?.channels, technical?.bitDepth,
                technical?.isLossless ?: (extension == "flac"),
                sourceModifiedAt,
                sourceSizeBytes
            )
        } finally {
            runCatching { retriever?.release() }
        }
    }
}
