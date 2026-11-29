package com.musicaplayer

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Offline-only favorites and playlists backed by the local Room database. */
class LibraryCollectionsRepository(private val database: LocalLibraryDatabase) {
    private val dao get() = database.collectionsDao()

    suspend fun isFavorite(trackUri: String): Boolean = withContext(Dispatchers.IO) {
        dao.isFavorite(trackUri)
    }

    suspend fun favoriteUris(): List<String> = withContext(Dispatchers.IO) {
        dao.getFavoriteUris()
    }

    suspend fun setFavorite(trackUri: String, favorite: Boolean) = withContext(Dispatchers.IO) {
        if (favorite) dao.addFavorite(FavoriteTrackEntity(trackUri, System.currentTimeMillis()))
        else dao.removeFavorite(trackUri)
    }

    suspend fun playlists(): List<PlaylistEntity> = withContext(Dispatchers.IO) {
        dao.getPlaylists()
    }

    suspend fun createPlaylist(name: String): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "El nombre de la lista no puede estar vacío" }
        dao.createPlaylist(
            PlaylistEntity(name = cleanName, createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())
        )
    }

    suspend fun renamePlaylist(playlistId: Long, name: String) = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "El nombre de la lista no puede estar vacío" }
        dao.renamePlaylist(playlistId, cleanName, System.currentTimeMillis())
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        database.withTransaction {
            dao.deletePlaylist(playlistId)
            // Explicitly remove children because this schema deliberately avoids cascading deletion.
            dao.getPlaylistTrackUris(playlistId).forEach { dao.removePlaylistTrack(playlistId, it) }
        }
    }

    suspend fun addTrack(playlistId: Long, trackUri: String) = withContext(Dispatchers.IO) {
        val position = dao.nextPlaylistPosition(playlistId)
        dao.addPlaylistTrack(PlaylistTrackEntity(playlistId, trackUri, position, System.currentTimeMillis()))
    }

    suspend fun removeTrack(playlistId: Long, trackUri: String) = withContext(Dispatchers.IO) {
        dao.removePlaylistTrack(playlistId, trackUri)
    }

    suspend fun playlistTrackUris(playlistId: Long): List<String> = withContext(Dispatchers.IO) {
        dao.getPlaylistTrackUris(playlistId)
    }
}
