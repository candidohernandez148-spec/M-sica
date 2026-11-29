package com.musicaplayer

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "local_tracks")
data class LocalTrackEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkBytes: ByteArray?
)

@Dao
interface LocalTrackDao {
    @Query("SELECT * FROM local_tracks ORDER BY title COLLATE NOCASE")
    suspend fun getAll(): List<LocalTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tracks: List<LocalTrackEntity>)

    @Query("DELETE FROM local_tracks")
    suspend fun deleteAll()
}

@Database(entities = [LocalTrackEntity::class], version = 1, exportSchema = false)
abstract class LocalLibraryDatabase : RoomDatabase() {
    abstract fun localTrackDao(): LocalTrackDao
}
