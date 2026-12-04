package com.sonora.music.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backups are .zip files kept on the phone's own storage (no cloud).
 *  - settings.json : every app setting
 *  - library.json  : favorites, play counts and playlists (songs are matched again by id, then by file name + length)
 * Automatic and "Back up now" copies go to  Download/DMusic Backups/.
 */
object BackupManager {
    const val DIR = "DMusic Backups"

    class LocalBackup(val uri: Uri, val name: String, val size: Long, val modifiedSec: Long)

    // ---------- create ----------
    suspend fun writeZip(ctx: Context, out: OutputStream) = withContext(Dispatchers.IO) {
        val store = SettingsStore(ctx)
        val dao = AppDb.get(ctx).dao()
        val songs = dao.allSongsOnce().associateBy { it.id }
        val stats = dao.statsOnce()
        val playlists = dao.playlistsOnce()
        val items = dao.playlistItemsOnce().groupBy { it.playlistId }

        fun ref(id: Long): JSONObject {
            val j = JSONObject().put("id", id)
            songs[id]?.let { j.put("file", it.fileName).put("dur", it.durationMs).put("title", it.title) }
            return j
        }

        val favs = JSONArray()
        val st = JSONArray()
        stats.forEach { e ->
            if (e.favorite) favs.put(ref(e.songId))
            if (e.playCount > 0 || e.lastPlayed > 0) {
                st.put(ref(e.songId).put("plays", e.playCount).put("last", e.lastPlayed))
            }
        }
        val pls = JSONArray()
        playlists.forEach { p ->
            val arr = JSONArray()
            (items[p.id] ?: emptyList()).sortedBy { it.addedAt }.forEach { arr.put(ref(it.songId)) }
            pls.put(JSONObject().put("name", p.name).put("songs", arr))
        }
        val lib = JSONObject().put("favorites", favs).put("stats", st).put("playlists", pls)
        val meta = JSONObject().put("app", "dmusic").put("version", 2).put("created", System.currentTimeMillis())
        val settings = store.export()

        ZipOutputStream(BufferedOutputStream(out)).use { z ->
            fun put(name: String, text: String) {
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
            put("meta.json", meta.toString(2))
            put("settings.json", settings.toString(2))
            put("library.json", lib.toString(2))
        }
    }

    /** Saves a timestamped zip into Download/DMusic Backups. Returns the file's uri or null on failure. */
    suspend fun saveLocal(ctx: Context): Uri? = withContext(Dispatchers.IO) {
        val name = "dmusic-backup-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".zip"
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/$DIR")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: return@withContext null
        try {
            val os = ctx.contentResolver.openOutputStream(uri) ?: error("no stream")
            writeZip(ctx, os)
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            ctx.contentResolver.update(uri, done, null, null)
            val store = SettingsStore(ctx)
            store.set(K.lastBackup, System.currentTimeMillis())
            prune(ctx, store.flow.first().backupKeep)
            uri
        } catch (e: Exception) {
            try { ctx.contentResolver.delete(uri, null, null) } catch (_: Exception) { }
            null
        }
    }

    fun listLocal(ctx: Context): List<LocalBackup> {
        val out = ArrayList<LocalBackup>()
        try {
            val proj = arrayOf(
                MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED
            )
            val sel = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
            val args = arrayOf("Download/$DIR%", "dmusic-backup-%")
            ctx.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, args,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    out += LocalBackup(
                        ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)),
                        c.getString(1) ?: "backup.zip", c.getLong(2), c.getLong(3)
                    )
                }
            }
        } catch (_: Exception) { }
        return out
    }

    private fun prune(ctx: Context, keep: Int) {
        listLocal(ctx).drop(keep.coerceAtLeast(1)).forEach {
            try { ctx.contentResolver.delete(it.uri, null, null) } catch (_: Exception) { }
        }
    }

    // ---------- restore ----------
    /** Accepts the new .zip format and the older single-file .json backups. */
    suspend fun restore(ctx: Context, input: InputStream): Boolean = withContext(Dispatchers.IO) {
        try {
            val bytes = input.use { it.readBytes() }
            var settings: JSONObject? = null
            var lib: JSONObject? = null
            if (bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                    var e = z.nextEntry
                    while (e != null) {
                        val text = z.readBytes().toString(Charsets.UTF_8)
                        when (e.name) {
                            "settings.json" -> settings = JSONObject(text)
                            "library.json" -> lib = JSONObject(text)
                        }
                        e = z.nextEntry
                    }
                }
            } else {
                val o = JSONObject(bytes.toString(Charsets.UTF_8))
                settings = o.optJSONObject("settings")
                lib = o
            }
            if (settings == null && lib == null) return@withContext false

            settings?.let { SettingsStore(ctx).import(it) }
            lib?.let { restoreLibrary(ctx, it) }
            true
        } catch (e: Exception) { false }
    }

    private suspend fun restoreLibrary(ctx: Context, lib: JSONObject) {
        val dao = AppDb.get(ctx).dao()
        val songs = dao.allSongsOnce()
        val byId = songs.associateBy { it.id }
        val byFile = songs.groupBy { it.fileName }

        // a reference is either a plain id (old backups) or {id, file, dur}
        fun resolve(any: Any?): Long? {
            if (any is Number) return any.toLong().takeIf { it in byId }
            val j = any as? JSONObject ?: return null
            val id = j.optLong("id", -1L)
            val file = j.optString("file", "")
            val dur = j.optLong("dur", -1L)
            val hit = byId[id]
            if (hit != null && (file.isEmpty() || hit.fileName == file)) return id
            if (file.isNotEmpty()) {
                val m = byFile[file]?.firstOrNull { dur < 0 || Math.abs(it.durationMs - dur) < 1500 }
                if (m != null) return m.id
            }
            return null
        }

        val have = dao.statsOnce().associateBy { it.songId }.toMutableMap()
        fun merge(id: Long, fav: Boolean, plays: Int, last: Long) {
            val old = have[id]
            have[id] = StatEntity(
                id,
                maxOf(old?.playCount ?: 0, plays),
                maxOf(old?.lastPlayed ?: 0L, last),
                (old?.favorite ?: false) || fav
            )
        }
        val touched = HashSet<Long>()
        lib.optJSONArray("favorites")?.let { a ->
            for (i in 0 until a.length()) resolve(a.get(i))?.let { merge(it, true, 0, 0L); touched += it }
        }
        lib.optJSONArray("stats")?.let { a ->
            for (i in 0 until a.length()) {
                val j = a.optJSONObject(i) ?: continue
                resolve(j)?.let { merge(it, false, j.optInt("plays"), j.optLong("last")); touched += it }
            }
        }
        if (touched.isNotEmpty()) dao.upsertStats(touched.mapNotNull { have[it] })

        lib.optJSONArray("playlists")?.let { pl ->
            val existing = dao.playlistsOnce().associateBy { it.name }.toMutableMap()
            for (i in 0 until pl.length()) {
                val p = pl.getJSONObject(i)
                val name = p.getString("name")
                val pid = existing[name]?.id
                    ?: dao.insertPlaylist(PlaylistEntity(name = name)).also { existing[name] = PlaylistEntity(it, name) }
                val a = p.getJSONArray("songs")
                var t = System.currentTimeMillis()
                for (j in 0 until a.length()) {
                    resolve(a.get(j))?.let { dao.addToPlaylist(PlaylistItemEntity(pid, it, t++)) }
                }
            }
        }
    }
}

/** Runs the scheduled automatic backup. */
class AutoBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val s = SettingsStore(applicationContext).flow.first()
        if (!s.autoBackup) return Result.success()
        return if (BackupManager.saveLocal(applicationContext) != null) Result.success() else Result.retry()
    }
}

object BackupScheduler {
    private const val NAME = "auto_backup"
    fun apply(ctx: Context, enabled: Boolean, days: Int) {
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork(NAME); return }
        val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(days.coerceAtLeast(1).toLong(), TimeUnit.DAYS).build()
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
