package com.sonora.music.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val genre: String,
    val folder: String,
    val fileName: String,
    val durationMs: Long,
    val dateAdded: Long,
    val mime: String,
    val playCount: Int = 0,
    val lastPlayed: Long = 0L,
    val favorite: Boolean = false
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val albumArtUri: Uri get() = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
    val ext: String get() = fileName.substringAfterLast('.', "").uppercase()
}

data class Group(val key: String, val title: String, val subtitle: String, val songs: List<Song>)

data class PlaylistUi(val id: Long, val name: String, val songIds: List<Long>)

fun SongEntity.toSong(playCount: Int = 0, lastPlayed: Long = 0L, favorite: Boolean = false) = Song(
    id, title, artist, album, albumId, genre, folder, fileName, durationMs, dateAdded, mime,
    playCount, lastPlayed, favorite
)

fun folderName(path: String): String =
    path.trimEnd('/').substringAfterLast('/').ifBlank { "Internal storage" }
