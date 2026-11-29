package com.musicaplayer

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "audio_tracks")
data class TrackEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val durationMs: Long,
    val mimeType: String,
    val sampleRate: Int?,
    val bitsPerSample: Int?,
    val discNumber: Int?,
    val trackNumber: Int?,
    val artwork: ByteArray?,
    val folderUri: String,
    val indexedAt: Long
)

@Entity(tableName = "music_folders")
data class MusicFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAt: Long
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "trackUri"])
data class PlaylistTrackEntity(
    val playlistId: Long,
    val trackUri: String,
    val position: Int
)

@Dao
interface LibraryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: MusicFolderEntity)

    @Query("SELECT * FROM audio_tracks ORDER BY artist COLLATE NOCASE, album COLLATE NOCASE, discNumber, trackNumber, title COLLATE NOCASE")
    fun observeTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM audio_tracks WHERE album = :album ORDER BY discNumber, trackNumber, title COLLATE NOCASE")
    fun tracksInAlbum(album: String): Flow<List<TrackEntity>>

    @Query("SELECT DISTINCT album FROM audio_tracks WHERE album != '' ORDER BY album COLLATE NOCASE")
    fun observeAlbums(): Flow<List<String>>

    @Query("SELECT DISTINCT artist FROM audio_tracks WHERE artist != '' ORDER BY artist COLLATE NOCASE")
    fun observeArtists(): Flow<List<String>>

    @Query("SELECT * FROM music_folders ORDER BY addedAt DESC")
    fun observeFolders(): Flow<List<MusicFolderEntity>>

    @Query("DELETE FROM audio_tracks WHERE folderUri = :folderUri")
    suspend fun deleteFolderTracks(folderUri: String)

    @Query("DELETE FROM audio_tracks WHERE folderUri = :folderUri AND uri NOT IN (:keepUris)")
    suspend fun deleteMissingFolderTracks(folderUri: String, keepUris: List<String>)

    @Query("DELETE FROM playlist_tracks WHERE trackUri NOT IN (SELECT uri FROM audio_tracks)")
    suspend fun deleteOrphanedPlaylistTracks()

    @Query("DELETE FROM audio_tracks WHERE lower(displayName) LIKE '%.mp3' OR lower(mimeType) IN ('audio/mpeg', 'audio/mp3')")
    suspend fun deleteMp3Tracks()

    @Insert
    suspend fun createPlaylist(playlist: PlaylistEntity): Long

    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addPlaylistTracks(tracks: List<PlaylistTrackEntity>)

    @Query("SELECT audio_tracks.* FROM audio_tracks INNER JOIN playlist_tracks ON audio_tracks.uri = playlist_tracks.trackUri WHERE playlist_tracks.playlistId = :playlistId ORDER BY playlist_tracks.position ASC")
    suspend fun getPlaylistTracks(playlistId: Long): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun getPlaylistTrackCount(playlistId: Long): Int
}

@Database(entities = [TrackEntity::class, MusicFolderEntity::class, PlaylistEntity::class, PlaylistTrackEntity::class], version = 3, exportSchema = false)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                database.execSQL("CREATE TABLE IF NOT EXISTS playlist_tracks (playlistId INTEGER NOT NULL, trackUri TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(playlistId, trackUri))")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE audio_tracks ADD COLUMN discNumber INTEGER")
                database.execSQL("ALTER TABLE audio_tracks ADD COLUMN trackNumber INTEGER")
            }
        }

        @Volatile private var INSTANCE: LibraryDatabase? = null

        fun get(context: Context): LibraryDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                LibraryDatabase::class.java,
                "music_library.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
        }
    }
}
