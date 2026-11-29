package com.musicaplayer

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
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

@Dao
interface LibraryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: MusicFolderEntity)

    @Query("SELECT * FROM audio_tracks ORDER BY artist COLLATE NOCASE, album COLLATE NOCASE, title COLLATE NOCASE")
    fun observeTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM audio_tracks WHERE album = :album ORDER BY title COLLATE NOCASE")
    fun tracksInAlbum(album: String): Flow<List<TrackEntity>>

    @Query("SELECT DISTINCT album FROM audio_tracks WHERE album != '' ORDER BY album COLLATE NOCASE")
    fun observeAlbums(): Flow<List<String>>

    @Query("SELECT DISTINCT artist FROM audio_tracks WHERE artist != '' ORDER BY artist COLLATE NOCASE")
    fun observeArtists(): Flow<List<String>>

    @Query("SELECT * FROM music_folders ORDER BY addedAt DESC")
    fun observeFolders(): Flow<List<MusicFolderEntity>>

    @Query("DELETE FROM audio_tracks WHERE folderUri = :folderUri")
    suspend fun deleteFolderTracks(folderUri: String)
}

@Database(entities = [TrackEntity::class, MusicFolderEntity::class], version = 1, exportSchema = false)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile private var INSTANCE: LibraryDatabase? = null

        fun get(context: Context): LibraryDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                LibraryDatabase::class.java,
                "music_library.db"
            ).build().also { INSTANCE = it }
        }
    }
}
