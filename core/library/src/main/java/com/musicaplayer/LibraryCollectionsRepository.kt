package com.musicaplayer

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
            dao.clearPlaylistTracks(playlistId)
            dao.deletePlaylist(playlistId)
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

    suspend fun updatePlaylist(playlistId: Long, name: String, description: String, coverUri: String?) =
        withContext(Dispatchers.IO) {
            val cleanName = name.trim()
            require(cleanName.isNotEmpty()) { "El nombre de la lista no puede estar vacío" }
            dao.updatePlaylistDetails(playlistId, cleanName, description.trim(), coverUri, System.currentTimeMillis())
        }

    /** Persists the full new order; [orderedUris] must be the playlist's tracks in the desired order. */
    suspend fun reorderPlaylist(playlistId: Long, orderedUris: List<String>) = withContext(Dispatchers.IO) {
        database.withTransaction {
            orderedUris.forEachIndexed { index, uri -> dao.setPlaylistTrackPosition(playlistId, uri, index) }
            dao.touchPlaylist(playlistId, System.currentTimeMillis())
        }
    }

    /** Creates a smart playlist whose [rulesJson] is re-evaluated by SmartFilterEngine on demand. */
    suspend fun createSmartPlaylist(name: String, rulesJson: String): Long {
        val id = createPlaylist(name)
        setSmartRules(id, rulesJson)
        return id
    }

    suspend fun setSmartRules(playlistId: Long, rulesJson: String?) = withContext(Dispatchers.IO) {
        dao.setSmartRules(playlistId, rulesJson, System.currentTimeMillis())
    }

    suspend fun ratings(): Map<String, Int> = withContext(Dispatchers.IO) {
        dao.getRatings().associate { it.trackUri to it.rating }
    }

    /** Rating 1..5; 0 clears it. */
    suspend fun setRating(trackUri: String, rating: Int) = withContext(Dispatchers.IO) {
        require(rating in 0..5) { "La valoración debe estar entre 0 y 5" }
        if (rating == 0) dao.clearRating(trackUri)
        else dao.upsertRating(TrackRatingEntity(trackUri, rating, System.currentTimeMillis()))
    }

    suspend fun recordPlay(trackUri: String, listenedMs: Long, playedAt: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            dao.insertPlayEvent(PlayEventEntity(trackUri = trackUri, playedAt = playedAt, listenedMs = listenedMs.coerceAtLeast(0L)))
        }

    suspend fun playCounts(): List<PlayCountRow> = withContext(Dispatchers.IO) { dao.getPlayCounts() }

    suspend fun playEventsSince(since: Long): List<PlayEventEntity> = withContext(Dispatchers.IO) {
        dao.getPlayEventsSince(since)
    }

    suspend fun totalListenedMs(): Long = withContext(Dispatchers.IO) { dao.totalListenedMs() }
}
