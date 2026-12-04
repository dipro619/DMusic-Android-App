package com.sonora.music.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore.Audio.Media as A
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicRepository @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val db: AppDb
) {
    private val dao = db.dao()

    val songs: Flow<List<Song>> = combine(dao.songs(), dao.stats()) { s, st ->
        val m = st.associateBy { it.songId }
        s.map { e ->
            val x = m[e.id]
            e.toSong(x?.playCount ?: 0, x?.lastPlayed ?: 0L, x?.favorite ?: false)
        }
    }

    val playlists: Flow<List<PlaylistUi>> = combine(dao.playlists(), dao.playlistItems()) { p, i ->
        val g = i.groupBy { it.playlistId }
        p.map { pl ->
            PlaylistUi(pl.id, pl.name, (g[pl.id] ?: emptyList()).sortedBy { it.addedAt }.map { it.songId })
        }
    }

    suspend fun songById(id: Long): Song? = dao.songById(id)?.toSong()
    suspend fun allSongsOnce(): List<Song> = dao.allSongsOnce().map { it.toSong() }

    /** Scans MediaStore for audio on local storage. Returns song count, or -1 if not possible. */
    suspend fun rescan(): Int = withContext(Dispatchers.IO) {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(ctx, perm) != PackageManager.PERMISSION_GRANTED) return@withContext -1

        val proj = mutableListOf(
            A._ID, A.TITLE, A.ARTIST, A.ALBUM, A.ALBUM_ID, A.DURATION,
            A.DATE_ADDED, A.MIME_TYPE, A.DISPLAY_NAME, A.RELATIVE_PATH
        )
        if (Build.VERSION.SDK_INT >= 30) proj += A.GENRE
        val sel = "${A.DURATION} >= 10000 AND ${A.IS_RINGTONE} = 0 AND " +
            "${A.IS_NOTIFICATION} = 0 AND ${A.IS_ALARM} = 0"

        val out = ArrayList<SongEntity>()
        val cursor = try {
            ctx.contentResolver.query(A.EXTERNAL_CONTENT_URI, proj.toTypedArray(), sel, null, null)
        } catch (e: Exception) { null } ?: return@withContext -1

        cursor.use { c ->
            val iId = c.getColumnIndexOrThrow(A._ID)
            val iTitle = c.getColumnIndexOrThrow(A.TITLE)
            val iArtist = c.getColumnIndexOrThrow(A.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(A.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(A.ALBUM_ID)
            val iDur = c.getColumnIndexOrThrow(A.DURATION)
            val iAdded = c.getColumnIndexOrThrow(A.DATE_ADDED)
            val iMime = c.getColumnIndexOrThrow(A.MIME_TYPE)
            val iName = c.getColumnIndexOrThrow(A.DISPLAY_NAME)
            val iPath = c.getColumnIndexOrThrow(A.RELATIVE_PATH)
            val iGenre = if (Build.VERSION.SDK_INT >= 30) c.getColumnIndex(A.GENRE) else -1
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: ""
                val artist = c.getString(iArtist)?.takeIf { it != "<unknown>" && it.isNotBlank() } ?: "Unknown artist"
                val album = c.getString(iAlbum)?.takeIf { it.isNotBlank() } ?: "Unknown album"
                val genre = if (iGenre >= 0) c.getString(iGenre)?.takeIf { it.isNotBlank() } else null
                out += SongEntity(
                    id = c.getLong(iId),
                    title = c.getString(iTitle)?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                    artist = artist,
                    album = album,
                    albumId = c.getLong(iAlbumId),
                    genre = genre ?: "Unknown",
                    folder = c.getString(iPath) ?: "",
                    fileName = name,
                    durationMs = c.getLong(iDur),
                    dateAdded = c.getLong(iAdded),
                    mime = c.getString(iMime) ?: ""
                )
            }
        }
        db.withTransaction {
            dao.clearSongs()
            dao.upsertSongs(out)
        }
        out.size
    }

    private suspend fun ensureStat(id: Long) = dao.insertStat(StatEntity(id))

    suspend fun bump(id: Long) {
        ensureStat(id)
        dao.bump(id, System.currentTimeMillis())
    }

    suspend fun setFavorite(id: Long, fav: Boolean) {
        ensureStat(id)
        dao.setFav(id, fav)
    }

    suspend fun createPlaylist(name: String): Long = dao.insertPlaylist(PlaylistEntity(name = name.trim()))
    suspend fun renamePlaylist(id: Long, name: String) = dao.renamePlaylist(id, name.trim())
    suspend fun deletePlaylist(id: Long) {
        dao.clearPlaylist(id)
        dao.deletePlaylist(id)
    }
    suspend fun addToPlaylist(pid: Long, songId: Long) =
        dao.addToPlaylist(PlaylistItemEntity(pid, songId, System.currentTimeMillis()))
    suspend fun removeFromPlaylist(pid: Long, songId: Long) = dao.removeFromPlaylist(pid, songId)
}
