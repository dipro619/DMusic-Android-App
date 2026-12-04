package com.sonora.music.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val genre: String,
    val folder: String,
    val fileName: String,
    val durationMs: Long,
    val dateAdded: Long,
    val mime: String
)

@Entity(tableName = "stats")
data class StatEntity(
    @PrimaryKey val songId: Long,
    val playCount: Int = 0,
    val lastPlayed: Long = 0L,
    val favorite: Boolean = false
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(tableName = "playlist_items", primaryKeys = ["playlistId", "songId"])
data class PlaylistItemEntity(val playlistId: Long, val songId: Long, val addedAt: Long)

@Dao
interface MusicDao {
    @Query("SELECT * FROM songs") fun songs(): Flow<List<SongEntity>>
    @Query("SELECT * FROM stats") fun stats(): Flow<List<StatEntity>>
    @Query("SELECT * FROM playlists ORDER BY name") fun playlists(): Flow<List<PlaylistEntity>>
    @Query("SELECT * FROM playlist_items") fun playlistItems(): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM stats") suspend fun statsOnce(): List<StatEntity>
    @Query("SELECT * FROM playlists") suspend fun playlistsOnce(): List<PlaylistEntity>
    @Query("SELECT * FROM playlist_items") suspend fun playlistItemsOnce(): List<PlaylistItemEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertStats(list: List<StatEntity>)

    @Query("SELECT * FROM songs WHERE id = :id") suspend fun songById(id: Long): SongEntity?
    @Query("SELECT * FROM songs") suspend fun allSongsOnce(): List<SongEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertSongs(list: List<SongEntity>)
    @Query("DELETE FROM songs") suspend fun clearSongs()

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertStat(s: StatEntity)
    @Query("UPDATE stats SET favorite = :fav WHERE songId = :id") suspend fun setFav(id: Long, fav: Boolean)
    @Query("UPDATE stats SET playCount = playCount + 1, lastPlayed = :t WHERE songId = :id")
    suspend fun bump(id: Long, t: Long)

    @Insert suspend fun insertPlaylist(p: PlaylistEntity): Long
    @Query("UPDATE playlists SET name = :name WHERE id = :id") suspend fun renamePlaylist(id: Long, name: String)
    @Query("DELETE FROM playlists WHERE id = :id") suspend fun deletePlaylist(id: Long)
    @Query("DELETE FROM playlist_items WHERE playlistId = :id") suspend fun clearPlaylist(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addToPlaylist(i: PlaylistItemEntity)
    @Query("DELETE FROM playlist_items WHERE playlistId = :p AND songId = :s")
    suspend fun removeFromPlaylist(p: Long, s: Long)
}

@Database(
    entities = [SongEntity::class, StatEntity::class, PlaylistEntity::class, PlaylistItemEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): MusicDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "dmusic.db")
                .build().also { inst = it }
        }
    }
}
