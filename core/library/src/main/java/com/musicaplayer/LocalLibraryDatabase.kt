package com.musicaplayer

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(
    tableName = "local_tracks",
    indices = [
        Index(value = ["sourceTreeUri", "lastSeenScanId"]),
        Index(value = ["tagReadVersion"])
    ]
)
data class LocalTrackEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkBytes: ByteArray?,
    val lyrics: String? = null,
    val genre: String? = null,
    val folderPath: String? = null,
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
    val tagReadVersion: Int = 1,
    @ColumnInfo(defaultValue = "0") val sourceModifiedAt: Long = 0L,
    @ColumnInfo(defaultValue = "0") val sourceSizeBytes: Long = 0L,
    val sourceTreeUri: String? = null,
    @ColumnInfo(defaultValue = "0") val lastSeenScanId: Long = 0L
)

@Entity(tableName = "library_sources")
data class LibrarySourceEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val scanId: Long,
    val scanStatus: String,
    val lastSuccessfulScanAt: Long
)

@Entity(tableName = "track_metadata_overrides")
data class TrackMetadataOverrideEntity(
    @PrimaryKey val trackUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String?
)

@Entity(tableName = "favorite_tracks")
data class FavoriteTrackEntity(
    @PrimaryKey val trackUri: String,
    val addedAt: Long
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "") val description: String = "",
    val coverUri: String? = null,
    // Non-null marks a smart playlist; JSON produced by SmartFilter.toJson (lib/smart_filter_engine.dart).
    val smartRulesJson: String? = null
)

@Entity(tableName = "track_ratings")
data class TrackRatingEntity(
    @PrimaryKey val trackUri: String,
    val rating: Int,
    val ratedAt: Long
)

@Entity(
    tableName = "play_events",
    indices = [Index(value = ["trackUri"]), Index(value = ["playedAt"])]
)
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackUri: String,
    val playedAt: Long,
    val listenedMs: Long
)

data class PlayCountRow(val trackUri: String, val plays: Int, val listenedMs: Long, val lastPlayedAt: Long)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackUri"],
    indices = [Index(value = ["playlistId", "position"])]
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val trackUri: String,
    val position: Int,
    val addedAt: Long
)

data class LocalTrackSourceState(
    val uri: String,
    val sourceModifiedAt: Long,
    val sourceSizeBytes: Long
)

data class LocalTrackMetadataRow(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val lyrics: String?,
    val genre: String?,
    val folderPath: String?,
    val albumArtist: String?,
    val year: String?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val composer: String?,
    val lyricist: String?,
    val comment: String?,
    val publisher: String?,
    val copyright: String?,
    val lyricsSource: String?,
    val codec: String?,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val channels: Int?,
    val bitDepth: Int?,
    val isLossless: Boolean?,
    val sourceSizeBytes: Long
)

data class LocalTrackArtworkRow(
    val uri: String,
    val artworkBytes: ByteArray?
)

@Dao
interface LocalTrackDao {
    @Query("SELECT * FROM local_tracks ORDER BY title COLLATE NOCASE")
    suspend fun getAll(): List<LocalTrackEntity>

    @Query("SELECT uri FROM local_tracks")
    suspend fun getIndexedTrackUris(): List<String>

    @Query("SELECT uri, sourceModifiedAt, sourceSizeBytes FROM local_tracks")
    suspend fun getTrackSourceStates(): List<LocalTrackSourceState>

    @Query("SELECT COUNT(*) FROM local_tracks WHERE sourceTreeUri = :sourceUri")
    suspend fun countTracksForSource(sourceUri: String): Int

    @Query("SELECT uri, title, artist, album, durationMs, lyrics, genre, folderPath, albumArtist, year, trackNumber, discNumber, composer, lyricist, comment, publisher, copyright, lyricsSource, codec, bitrateKbps, sampleRateHz, channels, bitDepth, isLossless, sourceSizeBytes FROM local_tracks ORDER BY title COLLATE NOCASE")
    suspend fun getAllMetadata(): List<LocalTrackMetadataRow>

    @Query("SELECT * FROM local_tracks WHERE tagReadVersion < 2 ORDER BY title COLLATE NOCASE LIMIT :limit")
    suspend fun getTracksNeedingTagScan(limit: Int): List<LocalTrackEntity>

    @Query("SELECT track.uri AS uri, track.artworkBytes AS artworkBytes FROM local_tracks AS track INNER JOIN (SELECT MIN(uri) AS uri FROM local_tracks WHERE artworkBytes IS NOT NULL GROUP BY CASE WHEN artist = 'Artista desconocido' OR album = 'Álbum desconocido' THEN uri ELSE artist || '|' || album END) AS artwork_tracks ON artwork_tracks.uri = track.uri")
    suspend fun getAlbumArtworks(): List<LocalTrackArtworkRow>

    @Query("""
        SELECT cover.artworkBytes
        FROM local_tracks AS target
        JOIN local_tracks AS cover ON cover.uri = (
            SELECT MIN(candidate.uri)
            FROM local_tracks AS candidate
            WHERE candidate.artworkBytes IS NOT NULL
              AND (CASE WHEN target.artist = 'Artista desconocido' OR target.album = 'Álbum desconocido'
                        THEN candidate.uri ELSE candidate.artist || '|' || candidate.album END)
                  = (CASE WHEN target.artist = 'Artista desconocido' OR target.album = 'Álbum desconocido'
                          THEN target.uri ELSE target.artist || '|' || target.album END)
        )
        WHERE target.uri = :uri
        LIMIT 1
    """)
    suspend fun getArtwork(uri: String): ByteArray?

    @Query("UPDATE local_tracks SET artworkBytes = :artwork WHERE uri = :uri")
    suspend fun updateArtwork(uri: String, artwork: ByteArray?)

    @Query("UPDATE local_tracks SET artworkBytes = NULL WHERE artworkBytes IS NOT NULL AND uri NOT IN (SELECT MIN(uri) FROM local_tracks WHERE artworkBytes IS NOT NULL GROUP BY CASE WHEN artist = 'Artista desconocido' OR album = 'Álbum desconocido' THEN uri ELSE artist || '|' || album END)")
    suspend fun keepOneArtworkPerAlbum()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tracks: List<LocalTrackEntity>)

    @Query("SELECT uri FROM local_tracks WHERE COALESCE(folderPath, '') = :folderPath OR (:folderPath <> '' AND substr(COALESCE(folderPath, ''), 1, length(:descendantPrefix)) = :descendantPrefix)")
    suspend fun getUrisInFolder(folderPath: String, descendantPrefix: String): List<String>

    @Query("DELETE FROM local_tracks WHERE COALESCE(folderPath, '') = :folderPath OR (:folderPath <> '' AND substr(COALESCE(folderPath, ''), 1, length(:descendantPrefix)) = :descendantPrefix)")
    suspend fun deleteFolderTracks(folderPath: String, descendantPrefix: String): Int

    @Query("UPDATE local_tracks SET sourceTreeUri = :treeUri, lastSeenScanId = :scanId WHERE uri IN (:uris)")
    suspend fun markSeen(uris: List<String>, treeUri: String, scanId: Long)

    @Query("DELETE FROM local_tracks WHERE sourceTreeUri IS NULL OR sourceTreeUri <> :treeUri OR lastSeenScanId <> :scanId")
    suspend fun deleteTracksNotSeenInCompletedScan(treeUri: String, scanId: Long): Int

    @Query("DELETE FROM local_tracks")
    suspend fun deleteAll()
}

@Dao
interface LibrarySourceDao {
    @Query("SELECT * FROM library_sources WHERE treeUri = :treeUri LIMIT 1")
    suspend fun get(treeUri: String): LibrarySourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: LibrarySourceEntity)

    @Query("UPDATE library_sources SET scanStatus = :status WHERE treeUri = :treeUri")
    suspend fun setStatus(treeUri: String, status: String)

    @Query("UPDATE library_sources SET scanStatus = 'complete', lastSuccessfulScanAt = :completedAt WHERE treeUri = :treeUri")
    suspend fun complete(treeUri: String, completedAt: Long)
}

@Dao
interface TrackMetadataOverrideDao {
    @Query("SELECT * FROM track_metadata_overrides")
    suspend fun getAll(): List<TrackMetadataOverrideEntity>

    @Query("DELETE FROM track_metadata_overrides WHERE trackUri NOT IN (SELECT uri FROM local_tracks)")
    suspend fun deleteOrphanOverrides()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(override: TrackMetadataOverrideEntity)
}

@Dao
interface LibraryCollectionsDao {
    @Query("SELECT EXISTS(SELECT 1 FROM favorite_tracks WHERE trackUri = :trackUri)")
    suspend fun isFavorite(trackUri: String): Boolean

    @Query("SELECT trackUri FROM favorite_tracks ORDER BY addedAt DESC")
    suspend fun getFavoriteUris(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorite(favorite: FavoriteTrackEntity)

    @Query("DELETE FROM favorite_tracks WHERE trackUri = :trackUri")
    suspend fun removeFavorite(trackUri: String)

    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE")
    suspend fun getPlaylists(): List<PlaylistEntity>

    @Insert
    suspend fun createPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String, updatedAt: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT trackUri FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position")
    suspend fun getPlaylistTrackUris(playlistId: Long): List<String>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPlaylistPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addPlaylistTrack(track: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackUri = :trackUri")
    suspend fun removePlaylistTrack(playlistId: Long, trackUri: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    @Query("UPDATE playlists SET name = :name, description = :description, coverUri = :coverUri, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun updatePlaylistDetails(playlistId: Long, name: String, description: String, coverUri: String?, updatedAt: Long)

    @Query("UPDATE playlists SET smartRulesJson = :rulesJson, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun setSmartRules(playlistId: Long, rulesJson: String?, updatedAt: Long)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: Long, updatedAt: Long)

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackUri = :trackUri")
    suspend fun setPlaylistTrackPosition(playlistId: Long, trackUri: String, position: Int)

    @Query("SELECT * FROM track_ratings")
    suspend fun getRatings(): List<TrackRatingEntity>

    @Query("SELECT rating FROM track_ratings WHERE trackUri = :trackUri")
    suspend fun getRating(trackUri: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRating(rating: TrackRatingEntity)

    @Query("DELETE FROM track_ratings WHERE trackUri = :trackUri")
    suspend fun clearRating(trackUri: String)

    @Insert
    suspend fun insertPlayEvent(event: PlayEventEntity)

    @Query("SELECT trackUri, COUNT(*) AS plays, SUM(listenedMs) AS listenedMs, MAX(playedAt) AS lastPlayedAt FROM play_events GROUP BY trackUri")
    suspend fun getPlayCounts(): List<PlayCountRow>

    @Query("SELECT * FROM play_events WHERE playedAt >= :since ORDER BY playedAt DESC")
    suspend fun getPlayEventsSince(since: Long): List<PlayEventEntity>

    @Query("SELECT COALESCE(SUM(listenedMs), 0) FROM play_events")
    suspend fun totalListenedMs(): Long

    @Query("DELETE FROM play_events")
    suspend fun clearPlayEvents()

    @Query("DELETE FROM track_ratings WHERE trackUri NOT IN (SELECT uri FROM local_tracks)")
    suspend fun deleteOrphanRatings()

    @Query("DELETE FROM favorite_tracks WHERE trackUri NOT IN (SELECT uri FROM local_tracks)")
    suspend fun deleteOrphanFavorites()

    @Query("DELETE FROM playlist_tracks WHERE trackUri NOT IN (SELECT uri FROM local_tracks)")
    suspend fun deleteOrphanPlaylistTracks()
}

@Database(
    entities = [
        LocalTrackEntity::class,
        TrackMetadataOverrideEntity::class,
        FavoriteTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        LibrarySourceEntity::class,
        TrackRatingEntity::class,
        PlayEventEntity::class
    ],
    version = 13,
    exportSchema = false
)
abstract class LocalLibraryDatabase : RoomDatabase() {
    abstract fun localTrackDao(): LocalTrackDao
    abstract fun metadataOverrideDao(): TrackMetadataOverrideDao
    abstract fun collectionsDao(): LibraryCollectionsDao
    abstract fun librarySourceDao(): LibrarySourceDao

    companion object {
        

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE local_tracks SET artworkBytes = NULL, tagReadVersion = 0")
            }
        }

        
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE local_tracks SET lyrics = NULL, lyricsSource = NULL WHERE lyricsSource = 'sidecar'")
            }
        }

        
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN sourceTreeUri TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN lastSeenScanId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS library_sources (treeUri TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, scanId INTEGER NOT NULL, scanStatus TEXT NOT NULL, lastSuccessfulScanAt INTEGER NOT NULL)")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_tracks_sourceTreeUri_lastSeenScanId` ON `local_tracks` (`sourceTreeUri`, `lastSeenScanId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_tracks_tagReadVersion` ON `local_tracks` (`tagReadVersion`)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN description TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlists ADD COLUMN coverUri TEXT")
                db.execSQL("ALTER TABLE playlists ADD COLUMN smartRulesJson TEXT")
                db.execSQL("CREATE TABLE IF NOT EXISTS track_ratings (trackUri TEXT NOT NULL PRIMARY KEY, rating INTEGER NOT NULL, ratedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS play_events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, trackUri TEXT NOT NULL, playedAt INTEGER NOT NULL, listenedMs INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_trackUri ON play_events(trackUri)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_playedAt ON play_events(playedAt)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN sourceModifiedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN sourceSizeBytes INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN albumArtist TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN year TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN trackNumber INTEGER")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN discNumber INTEGER")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN composer TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN lyricist TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN comment TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN publisher TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN copyright TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN rawTagsJson TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN lyricsSource TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN codec TEXT")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN bitrateKbps INTEGER")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN sampleRateHz INTEGER")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN channels INTEGER")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN bitDepth INTEGER")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN isLossless INTEGER")
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN tagReadVersion INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS track_metadata_overrides (" +
                        "trackUri TEXT NOT NULL PRIMARY KEY, " +
                        "title TEXT NOT NULL, " +
                        "artist TEXT NOT NULL, " +
                        "album TEXT NOT NULL, " +
                        "genre TEXT)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN folderPath TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN genre TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_tracks ADD COLUMN lyrics TEXT")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS favorite_tracks (trackUri TEXT NOT NULL PRIMARY KEY, addedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS playlist_tracks (playlistId INTEGER NOT NULL, trackUri TEXT NOT NULL, position INTEGER NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(playlistId, trackUri))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_tracks_playlistId_position ON playlist_tracks(playlistId, position)")
            }
        }
    }
}
