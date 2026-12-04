package com.sonora.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.widget.RemoteViews
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.sonora.music.MainActivity
import com.sonora.music.R
import com.sonora.music.data.AppDb
import com.sonora.music.data.SettingsStore
import com.sonora.music.data.StatEntity
import com.sonora.music.data.toSong
import com.sonora.music.playback.PlaybackService
import com.sonora.music.playback.toMediaItem
import com.sonora.music.record.RecorderService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val ACTION_TOGGLE = "com.dipro.dmusic.widget.TOGGLE"
const val ACTION_NEXT = "com.dipro.dmusic.widget.NEXT"
const val ACTION_PREV = "com.dipro.dmusic.widget.PREV"
const val ACTION_SHUFFLE_MODE = "com.dipro.dmusic.widget.SHUFFLE_MODE"
const val ACTION_SHUFFLE_ALL = "com.dipro.dmusic.widget.SHUFFLE_ALL"
const val ACTION_FAV_SONG = "com.dipro.dmusic.widget.FAV_SONG"
const val ACTION_PLAY_FAVS = "com.dipro.dmusic.widget.PLAY_FAVS"

/** Three home-screen widgets: full player, slim player bar and a shortcuts strip. */
class PlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = WidgetBridge.updateAll(ctx)
}

class MiniWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = WidgetBridge.updateAll(ctx)
}

class QuickWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = WidgetBridge.updateAll(ctx)
}

object WidgetBridge {
    @Volatile private var art: Bitmap? = null
    private const val PREFS = "widget_state"

    /** Called by PlaybackService whenever the track or play state changes. */
    fun push(ctx: Context, title: String, artist: String, playing: Boolean, shuffle: Boolean, cover: Bitmap?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("title", title).putString("artist", artist)
            .putBoolean("playing", playing).putBoolean("shuffle", shuffle).apply()
        art = cover?.let { rounded(it, 22f) }
        updateAll(ctx)
    }

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val title = p.getString("title", "")?.takeIf { it.isNotBlank() } ?: "DMusic"
        val artist = p.getString("artist", "")?.takeIf { it.isNotBlank() } ?: "Tap to open"
        val playing = p.getBoolean("playing", false)
        val shuffle = p.getBoolean("shuffle", false)
        val cover = art

        fun ids(cls: Class<*>) = mgr.getAppWidgetIds(ComponentName(ctx, cls))

        // full player
        ids(PlayerWidgetProvider::class.java).forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_player)
            fill(ctx, v, title, artist, playing, cover)
            v.setOnClickPendingIntent(R.id.w_prev, act(ctx, ACTION_PREV))
            v.setOnClickPendingIntent(R.id.w_next, act(ctx, ACTION_NEXT))
            v.setOnClickPendingIntent(R.id.w_shuffle, act(ctx, ACTION_SHUFFLE_MODE))
            v.setOnClickPendingIntent(R.id.w_fav, act(ctx, ACTION_FAV_SONG))
            v.setInt(R.id.w_shuffle, "setColorFilter", if (shuffle) Color.parseColor("#FF8E8CFF") else Color.WHITE)
            mgr.updateAppWidget(id, v)
        }
        // slim bar
        ids(MiniWidgetProvider::class.java).forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_mini)
            fill(ctx, v, title, artist, playing, cover)
            v.setOnClickPendingIntent(R.id.w_prev, act(ctx, ACTION_PREV))
            v.setOnClickPendingIntent(R.id.w_next, act(ctx, ACTION_NEXT))
            mgr.updateAppWidget(id, v)
        }
        // shortcuts
        ids(QuickWidgetProvider::class.java).forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_quick)
            v.setOnClickPendingIntent(R.id.q_shuffle, act(ctx, ACTION_SHUFFLE_ALL))
            v.setOnClickPendingIntent(R.id.q_fav, act(ctx, ACTION_PLAY_FAVS))
            v.setOnClickPendingIntent(R.id.q_rec, openActivity(ctx, record = true))
            v.setOnClickPendingIntent(R.id.q_open, openActivity(ctx, record = false))
            val rec = RecorderService.state.value.recording
            v.setTextViewText(R.id.q_rec_label, if (rec) "Stop" else "Record")
            mgr.updateAppWidget(id, v)
        }
    }

    private fun fill(ctx: Context, v: RemoteViews, title: String, artist: String, playing: Boolean, cover: Bitmap?) {
        v.setTextViewText(R.id.w_title, title)
        v.setTextViewText(R.id.w_artist, artist)
        v.setImageViewResource(R.id.w_play, if (playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
        if (cover != null) v.setImageViewBitmap(R.id.w_art, cover) else v.setImageViewResource(R.id.w_art, R.drawable.logo_d)
        v.setOnClickPendingIntent(R.id.w_play, act(ctx, ACTION_TOGGLE))
        v.setOnClickPendingIntent(R.id.w_art, openActivity(ctx, record = false))
        v.setOnClickPendingIntent(R.id.w_title, openActivity(ctx, record = false))
        v.setOnClickPendingIntent(R.id.w_artist, openActivity(ctx, record = false))
    }

    private fun act(ctx: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        ctx, action.hashCode(), Intent(ctx, WidgetActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun openActivity(ctx: Context, record: Boolean): PendingIntent = PendingIntent.getActivity(
        ctx, if (record) 9001 else 9000,
        Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_RECORD, record),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun rounded(src: Bitmap, radiusDp: Float): Bitmap {
        val size = minOf(src.width, src.height)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = size * (radiusDp / 96f)
        c.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        c.drawBitmap(src, ((size - src.width) / 2f), ((size - src.height) / 2f), paint)
        return out
    }
}

/** Handles taps on widget buttons by talking to the PlaybackService through a short-lived MediaController. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = ctx.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                withTimeoutOrNull(9000) { handle(app, action) }
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(ctx: Context, action: String) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val c = MediaController.Builder(ctx, token).buildAsync().await()
        try {
            val dao = AppDb.get(ctx).dao()
            when (action) {
                ACTION_TOGGLE -> {
                    if (c.mediaItemCount == 0) {
                        restoreOrShuffle(ctx, c)
                    } else if (c.isPlaying || c.playWhenReady) c.pause() else c.play()
                }
                ACTION_NEXT -> c.seekToNext()
                ACTION_PREV -> if (c.currentPosition > 3000) c.seekTo(0) else c.seekToPrevious()
                ACTION_SHUFFLE_MODE -> c.shuffleModeEnabled = !c.shuffleModeEnabled
                ACTION_SHUFFLE_ALL -> playAll(ctx, c, favoritesOnly = false)
                ACTION_PLAY_FAVS -> playAll(ctx, c, favoritesOnly = true)
                ACTION_FAV_SONG -> {
                    val id = c.currentMediaItem?.mediaId?.toLongOrNull()
                    if (id != null) {
                        val cur = dao.statsOnce().firstOrNull { it.songId == id }
                        dao.upsertStats(listOf((cur ?: StatEntity(id)).copy(favorite = !(cur?.favorite ?: false))))
                    }
                }
            }
            delay(350)   // give the session time to receive the command before we disconnect
        } finally {
            c.release()
        }
    }

    private suspend fun visibleSongs(ctx: Context): List<com.sonora.music.data.Song> {
        val hidden = SettingsStore(ctx).flow.first().hiddenFolders
        return AppDb.get(ctx).dao().allSongsOnce().map { it.toSong() }.filter { it.folder !in hidden }
    }

    private suspend fun playAll(ctx: Context, c: MediaController, favoritesOnly: Boolean) {
        var list = visibleSongs(ctx)
        if (favoritesOnly) {
            val favs = AppDb.get(ctx).dao().statsOnce().filter { it.favorite }.map { it.songId }.toSet()
            list = list.filter { it.id in favs }
        }
        if (list.isEmpty()) return
        val pick = list.shuffled().take(500)
        c.shuffleModeEnabled = true
        c.setMediaItems(pick.map { it.toMediaItem() }, 0, 0L)
        c.prepare()
        c.play()
    }

    private suspend fun restoreOrShuffle(ctx: Context, c: MediaController) {
        val all = visibleSongs(ctx)
        val (ids, idx, pos) = SettingsStore(ctx).loadQueue()
        val byId = all.associateBy { it.id }
        val items = ids.mapNotNull { byId[it] }
        if (items.isNotEmpty()) {
            val startId = ids.getOrNull(idx)
            val start = items.indexOfFirst { it.id == startId }.coerceAtLeast(0)
            c.setMediaItems(items.map { it.toMediaItem() }, start, pos)
            c.prepare()
            c.play()
        } else {
            playAll(ctx, c, favoritesOnly = false)
        }
    }
}
