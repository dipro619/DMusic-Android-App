package com.sonora.music.ui

import android.content.Context
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonora.music.data.*
import com.sonora.music.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

data class Detail(val kind: String, val key: String, val title: String)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repo: MusicRepository,
    private val store: SettingsStore,
    val player: PlayerConnection,
    @ApplicationContext private val ctx: Context
) : ViewModel() {

    val settings = store.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val allSongs = repo.songs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val playlists = repo.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val scanning = MutableStateFlow(false)

    /** Songs after hidden-folder exclusion, filters and custom sorting. */
    val visible: StateFlow<List<Song>> = combine(allSongs, settings) { s, st -> applyFilters(s, st) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val albums: StateFlow<List<Group>> = visible.map { l ->
        l.groupBy { it.albumId }.values.map { g ->
            Group(g[0].albumId.toString(), g[0].album, "${g[0].artist} • ${g.size} tracks", g)
        }.sortedBy { it.title.lowercase() }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val artists: StateFlow<List<Group>> = visible.map { l ->
        l.groupBy { it.artist }.map { (k, g) -> Group(k, k, "${g.size} songs", g) }
            .sortedBy { it.title.lowercase() }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val genres: StateFlow<List<Group>> = visible.map { l ->
        l.groupBy { it.genre }.map { (k, g) -> Group(k, k, "${g.size} songs", g) }
            .sortedBy { it.title.lowercase() }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val folders: StateFlow<List<Group>> = visible.map { l ->
        l.groupBy { it.folder }.map { (k, g) -> Group(k, folderName(k), "${k.ifBlank { "/" }} • ${g.size} songs", g) }
            .sortedBy { it.title.lowercase() }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val hiddenFolderList: StateFlow<List<String>> = combine(allSongs, settings) { s, st ->
        s.map { it.folder }.distinct().filter { it in st.hiddenFolders }.sorted()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            player.state.first { it.ready }
            val s = store.flow.first()
            val songs = withTimeoutOrNull(8000) { repo.songs.first { it.isNotEmpty() } } ?: emptyList()
            player.restore(songs, s)
        }
    }

    private fun applyFilters(all: List<Song>, s: Settings): List<Song> {
        var l = all.filter { it.folder !in s.hiddenFolders && it.durationMs >= s.minDurationSec * 1000L }
        if (s.formats.isNotEmpty()) l = l.filter { it.ext in s.formats }
        val ci = String.CASE_INSENSITIVE_ORDER
        val cmp: Comparator<Song> = when (s.sortKey) {
            "artist" -> compareBy<Song, String>(ci) { it.artist }
            "album" -> compareBy<Song, String>(ci) { it.album }
            "added" -> compareBy<Song> { it.dateAdded }
            "duration" -> compareBy<Song> { it.durationMs }
            "plays" -> compareBy<Song> { it.playCount }
            else -> compareBy<Song, String>(ci) { it.title }
        }
        val sorted = l.sortedWith(cmp)
        return if (s.sortAsc) sorted else sorted.reversed()
    }

    fun songsFor(d: Detail, songs: List<Song>, pls: List<PlaylistUi>): List<Song> = when (d.kind) {
        "album" -> songs.filter { it.albumId.toString() == d.key }
        "artist" -> songs.filter { it.artist == d.key }
        "genre" -> songs.filter { it.genre == d.key }
        "folder" -> songs.filter { it.folder == d.key }
        "playlist" -> {
            val byId = songs.associateBy { it.id }
            pls.firstOrNull { it.id.toString() == d.key }?.songIds?.mapNotNull { byId[it] } ?: emptyList()
        }
        "favorites" -> songs.filter { it.favorite }
        "recent" -> songs.filter { it.lastPlayed > 0 }.sortedByDescending { it.lastPlayed }.take(100)
        "added" -> songs.sortedByDescending { it.dateAdded }.take(100)
        "most" -> songs.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(100)
        else -> songs
    }

    // ---------- library ----------
    fun scan() {
        if (scanning.value) return
        viewModelScope.launch {
            scanning.value = true
            try { repo.rescan() } finally { scanning.value = false }
        }
    }

    fun toggleFavorite(song: Song) { viewModelScope.launch { repo.setFavorite(song.id, !song.favorite) } }

    fun createPlaylist(name: String, firstSong: Song? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repo.createPlaylist(name)
            if (firstSong != null) repo.addToPlaylist(id, firstSong.id)
        }
    }
    fun renamePlaylist(id: Long, name: String) { if (name.isNotBlank()) viewModelScope.launch { repo.renamePlaylist(id, name) } }
    fun deletePlaylist(id: Long) { viewModelScope.launch { repo.deletePlaylist(id) } }
    fun addToPlaylist(pid: Long, song: Song) { viewModelScope.launch { repo.addToPlaylist(pid, song.id) } }
    fun removeFromPlaylist(pid: Long, song: Song) { viewModelScope.launch { repo.removeFromPlaylist(pid, song.id) } }

    // ---------- settings ----------
    fun <T> set(key: Preferences.Key<T>, value: T) { viewModelScope.launch { store.set(key, value) } }

    fun setLanguage(tag: String) {
        set(K.language, tag)
        applyLocale(tag)
    }

    private fun applyLocale(tag: String) {
        AppCompatDelegate.setApplicationLocales(
            if (tag.isBlank()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        )
    }

    fun hideFolder(folder: String) {
        viewModelScope.launch { store.edit { it[K.hiddenFolders] = (it[K.hiddenFolders] ?: emptySet()) + folder } }
    }
    fun unhideFolder(folder: String) {
        viewModelScope.launch { store.edit { it[K.hiddenFolders] = (it[K.hiddenFolders] ?: emptySet()) - folder } }
    }

    fun toggleFormat(ext: String) {
        viewModelScope.launch {
            store.edit {
                val cur = it[K.formats] ?: emptySet()
                it[K.formats] = if (ext in cur) cur - ext else cur + ext
            }
        }
    }
    fun resetFilters() {
        viewModelScope.launch { store.edit { it[K.formats] = emptySet(); it[K.minDuration] = 0 } }
    }

    // ---------- backup / restore (zip, local storage) ----------
    init {
        viewModelScope.launch {
            settings.map { it.autoBackup to it.backupDays }.distinctUntilChanged()
                .collect { (on, days) -> BackupScheduler.apply(ctx, on, days) }
        }
    }

    /** Saves a zip into Download/DMusic Backups. */
    fun backupNow(done: (Boolean) -> Unit) {
        viewModelScope.launch { done(BackupManager.saveLocal(ctx) != null) }
    }

    /** Saves a zip to a location the user picked. */
    fun backupTo(uri: Uri, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = try {
                val os = ctx.contentResolver.openOutputStream(uri) ?: error("no stream")
                BackupManager.writeZip(ctx, os)
                store.set(K.lastBackup, System.currentTimeMillis())
                true
            } catch (e: Exception) { false }
            done(ok)
        }
    }

    fun restoreFrom(uri: Uri, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = try {
                val ins = ctx.contentResolver.openInputStream(uri) ?: error("no stream")
                BackupManager.restore(ctx, ins)
            } catch (e: Exception) { false }
            if (ok) applyLocale(store.flow.first().language)
            done(ok)
        }
    }

    /** Puts every setting back to its default. Library, playlists and favorites are kept. */
    fun resetSettings(done: () -> Unit) {
        viewModelScope.launch {
            store.resetAll()
            applyLocale("")
            player.setSpeed(1f)
            done()
        }
    }

    fun clearCache() {
        ArtCache.cache.evictAll()
        ctx.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }
}
