package com.sonora.music.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
val Context.stateDataStore: DataStore<Preferences> by preferencesDataStore(name = "state")

object K {
    val theme = stringPreferencesKey("theme")
    val accent = longPreferencesKey("accent")
    val language = stringPreferencesKey("language")
    val animations = booleanPreferencesKey("animations")
    val fontScale = floatPreferencesKey("font_scale")
    val vinyl = booleanPreferencesKey("vinyl")
    val showArt = booleanPreferencesKey("show_art")
    val gapless = booleanPreferencesKey("gapless")
    val crossfade = intPreferencesKey("crossfade")
    val resume = booleanPreferencesKey("resume")
    val autoPlay = booleanPreferencesKey("auto_play")
    val audioFocus = booleanPreferencesKey("audio_focus")
    val pauseOnDisconnect = booleanPreferencesKey("pause_on_disconnect")
    val speed = floatPreferencesKey("speed")
    val eqEnabled = booleanPreferencesKey("eq_enabled")
    val eqLevels = stringPreferencesKey("eq_levels")
    val bass = intPreferencesKey("bass")
    val loudness = intPreferencesKey("loudness")
    val hiddenFolders = stringSetPreferencesKey("hidden_folders")
    val sortKey = stringPreferencesKey("sort_key")
    val sortAsc = booleanPreferencesKey("sort_asc")
    val formats = stringSetPreferencesKey("filter_formats")
    val minDuration = intPreferencesKey("min_duration")
    val showNotification = booleanPreferencesKey("show_notification")
    val lockScreen = booleanPreferencesKey("lock_screen")
    val headphoneControls = booleanPreferencesKey("headphone_controls")

    val autoBackup = booleanPreferencesKey("auto_backup")
    val backupDays = intPreferencesKey("backup_days")
    val backupKeep = intPreferencesKey("backup_keep")
    val lastBackup = longPreferencesKey("last_backup")
    val voiceQuality = stringPreferencesKey("voice_quality")
    val callRecording = booleanPreferencesKey("call_recording")
    val callQuality = stringPreferencesKey("call_quality")

    val queueIds = stringPreferencesKey("queue_ids")
    val queueIndex = intPreferencesKey("queue_index")
    val queuePos = longPreferencesKey("queue_pos")
}

data class Settings(
    val theme: String = "dark",
    val accent: Long = 0xFFFFFFFF,
    val language: String = "",
    val animations: Boolean = true,
    val fontScale: Float = 1f,
    val vinyl: Boolean = false,
    val showArt: Boolean = true,
    val gapless: Boolean = true,
    val crossfadeSec: Int = 0,
    val resumeOnStart: Boolean = true,
    val autoPlay: Boolean = false,
    val audioFocus: Boolean = true,
    val pauseOnDisconnect: Boolean = true,
    val speed: Float = 1f,
    val eqEnabled: Boolean = false,
    val eqLevels: List<Int> = listOf(0, 0, 0, 0, 0),
    val bass: Int = 0,
    val loudness: Int = 0,
    val hiddenFolders: Set<String> = emptySet(),
    val sortKey: String = "title",
    val sortAsc: Boolean = true,
    val formats: Set<String> = emptySet(),
    val minDurationSec: Int = 0,
    val showNotification: Boolean = true,
    val lockScreen: Boolean = true,
    val headphoneControls: Boolean = true,
    val autoBackup: Boolean = false,
    val backupDays: Int = 7,
    val backupKeep: Int = 5,
    val lastBackup: Long = 0L,
    val voiceQuality: String = "normal",
    val callRecording: Boolean = false,
    val callQuality: String = "normal"
)

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val ds get() = ctx.settingsDataStore
    private val state get() = ctx.stateDataStore

    val flow: Flow<Settings> = ctx.settingsDataStore.data.map { p ->
        Settings(
            theme = p[K.theme] ?: "dark",
            accent = p[K.accent] ?: 0xFFFFFFFF,
            language = p[K.language] ?: "",
            animations = p[K.animations] ?: true,
            fontScale = p[K.fontScale] ?: 1f,
            vinyl = p[K.vinyl] ?: false,
            showArt = p[K.showArt] ?: true,
            gapless = p[K.gapless] ?: true,
            crossfadeSec = p[K.crossfade] ?: 0,
            resumeOnStart = p[K.resume] ?: true,
            autoPlay = p[K.autoPlay] ?: false,
            audioFocus = p[K.audioFocus] ?: true,
            pauseOnDisconnect = p[K.pauseOnDisconnect] ?: true,
            speed = p[K.speed] ?: 1f,
            eqEnabled = p[K.eqEnabled] ?: false,
            eqLevels = p[K.eqLevels]?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
                ?.takeIf { it.isNotEmpty() } ?: listOf(0, 0, 0, 0, 0),
            bass = p[K.bass] ?: 0,
            loudness = p[K.loudness] ?: 0,
            hiddenFolders = p[K.hiddenFolders] ?: emptySet(),
            sortKey = p[K.sortKey] ?: "title",
            sortAsc = p[K.sortAsc] ?: true,
            formats = p[K.formats] ?: emptySet(),
            minDurationSec = p[K.minDuration] ?: 0,
            showNotification = p[K.showNotification] ?: true,
            lockScreen = p[K.lockScreen] ?: true,
            headphoneControls = p[K.headphoneControls] ?: true,
            autoBackup = p[K.autoBackup] ?: false,
            backupDays = p[K.backupDays] ?: 7,
            backupKeep = p[K.backupKeep] ?: 5,
            lastBackup = p[K.lastBackup] ?: 0L,
            voiceQuality = p[K.voiceQuality] ?: "normal",
            callRecording = p[K.callRecording] ?: false,
            callQuality = p[K.callQuality] ?: "normal"
        )
    }.distinctUntilChanged()

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        ds.edit { it[key] = value }
    }

    suspend fun edit(block: (MutablePreferences) -> Unit) {
        ds.edit { block(it) }
    }

    /** Wipes every setting back to its default (library, playlists, favorites and the saved queue are untouched). */
    suspend fun resetAll() {
        ds.edit { it.clear() }
    }

    suspend fun saveQueue(ids: List<Long>, index: Int, pos: Long) {
        state.edit {
            it[K.queueIds] = ids.joinToString(",")
            it[K.queueIndex] = index
            it[K.queuePos] = pos
        }
    }

    suspend fun loadQueue(): Triple<List<Long>, Int, Long> {
        val p = state.data.first()
        val ids = p[K.queueIds]?.split(",")?.mapNotNull { it.toLongOrNull() } ?: emptyList()
        return Triple(ids, p[K.queueIndex] ?: 0, p[K.queuePos] ?: 0L)
    }

    suspend fun export(): JSONObject {
        val p = ds.data.first()
        val o = JSONObject()
        p.asMap().forEach { (k, v) ->
            if (k.name == K.lastBackup.name) return@forEach
            val e = JSONObject()
            when (v) {
                is Set<*> -> { e.put("t", "set"); e.put("v", JSONArray(v.map { it.toString() })) }
                is Boolean -> { e.put("t", "b"); e.put("v", v) }
                is Int -> { e.put("t", "i"); e.put("v", v) }
                is Long -> { e.put("t", "l"); e.put("v", v) }
                is Float -> { e.put("t", "f"); e.put("v", v.toDouble()) }
                is String -> { e.put("t", "s"); e.put("v", v) }
                else -> return@forEach
            }
            o.put(k.name, e)
        }
        return o
    }

    suspend fun import(o: JSONObject) {
        ds.edit { p ->
            o.keys().forEach { name ->
                val e = o.getJSONObject(name)
                when (e.getString("t")) {
                    "set" -> {
                        val a = e.getJSONArray("v")
                        p[stringSetPreferencesKey(name)] = (0 until a.length()).map { a.getString(it) }.toSet()
                    }
                    "b" -> p[booleanPreferencesKey(name)] = e.getBoolean("v")
                    "i" -> p[intPreferencesKey(name)] = e.getInt("v")
                    "l" -> p[longPreferencesKey(name)] = e.getLong("v")
                    "f" -> p[floatPreferencesKey(name)] = e.getDouble("v").toFloat()
                    "s" -> p[stringPreferencesKey(name)] = e.getString("v")
                }
            }
        }
    }
}
