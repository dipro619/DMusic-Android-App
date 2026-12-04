package com.sonora.music.playback

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.sonora.music.MainActivity
import com.sonora.music.R
import com.sonora.music.data.MusicRepository
import com.sonora.music.data.Settings
import com.sonora.music.data.SettingsStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import android.content.ContentUris
import android.graphics.Bitmap
import android.provider.MediaStore
import android.util.Size
import com.sonora.music.widget.WidgetBridge
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground media service: ExoPlayer + MediaLibrarySession.
 * Gives notification controls, lock-screen controls, Bluetooth/earphone buttons and Android Auto browsing.
 */
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var repo: MusicRepository
    @Inject lateinit var store: SettingsStore

    private var session: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private val attrs = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    @Volatile private var crossfadeMs = 0L
    @Volatile private var headphoneControls = true
    @Volatile private var lockScreen = true
    @Volatile private var showNotification = true
    @Volatile private var showArt = true
    private var widgetJob: Job? = null
    private var lastArtId: String? = null
    private var lastArt: Bitmap? = null

    private val fadeTick = object : Runnable {
        override fun run() {
            val p = player
            if (crossfadeMs > 0 && p.isPlaying && p.duration > 0) {
                val dur = p.duration
                val pos = p.currentPosition
                val fade = minOf(crossfadeMs, dur / 2)
                val remain = dur - pos
                val v = when {
                    remain < fade -> remain.toFloat() / fade
                    pos < fade -> pos.toFloat() / fade
                    else -> 1f
                }
                p.volume = v.coerceIn(0.05f, 1f)
            } else if (p.volume != 1f) {
                p.volume = 1f
            }
            handler.postDelayed(this, 150)
        }
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFx.attach(audioSessionId)
            }

            override fun onEvents(player: Player, events: Player.Events) { pushWidgets() }
        })
        AudioFx.attach(player.audioSessionId)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaLibrarySession.Builder(this, player, LibCallback())
            .setSessionActivity(open)
            .build()
        setMediaNotificationProvider(DMusicNotificationProvider())

        scope.launch { store.flow.collect { applySettings(it) } }
        handler.post(fadeTick)
    }

    private fun applySettings(s: Settings) {
        player.setAudioAttributes(attrs, s.audioFocus)
        player.setHandleAudioBecomingNoisy(s.pauseOnDisconnect)
        player.setPauseAtEndOfMediaItems(!s.gapless)
        crossfadeMs = s.crossfadeSec * 1000L
        headphoneControls = s.headphoneControls
        lockScreen = s.lockScreen
        showNotification = s.showNotification
        if (showArt != s.showArt) { showArt = s.showArt; pushWidgets() }
        AudioFx.apply(s.eqEnabled, s.eqLevels, s.bass, s.loudness)
    }

    /** Keeps the home-screen widgets in sync with what is playing. */
    private fun pushWidgets() {
        val p = player
        val item = p.currentMediaItem
        val title = item?.mediaMetadata?.title?.toString() ?: ""
        val artist = item?.mediaMetadata?.artist?.toString() ?: ""
        val playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.mediaItemCount > 0
        val shuffle = p.shuffleModeEnabled
        val id = item?.mediaId
        widgetJob?.cancel()
        widgetJob = scope.launch {
            var art: Bitmap? = null
            if (showArt && id != null) {
                art = if (id == lastArtId) lastArt else withContext(Dispatchers.IO) {
                    try {
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toLongOrNull() ?: -1L
                        )
                        contentResolver.loadThumbnail(uri, Size(256, 256), null)
                    } catch (e: Exception) { null }
                }
                lastArtId = id
                lastArt = art
            }
            try { WidgetBridge.push(applicationContext, title, artist, playing, shuffle, art) } catch (_: Exception) { }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        AudioFx.release()
        super.onDestroy()
    }

    private inner class DMusicNotificationProvider : MediaNotification.Provider {
        private val base = DefaultMediaNotificationProvider(this@PlaybackService).also {
            it.setSmallIcon(R.drawable.ic_notification)
        }

        override fun createNotification(
            mediaSession: MediaSession,
            customLayout: ImmutableList<CommandButton>,
            actionFactory: MediaNotification.ActionFactory,
            onNotificationChangedCallback: MediaNotification.Provider.Callback
        ): MediaNotification {
            val n = base.createNotification(mediaSession, customLayout, actionFactory, onNotificationChangedCallback)
            n.notification.visibility =
                if (lockScreen && showNotification) Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_SECRET
            return n
        }

        override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean =
            base.handleCustomCommand(session, action, extras)
    }

    private inner class LibCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId("root")
                .setMediaMetadata(
                    MediaMetadata.Builder().setTitle("DMusic").setIsBrowsable(true).setIsPlayable(false).build()
                ).build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val items = repo.allSongsOnce().map { it.toMediaItem() }
            LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            val s = repo.songById(mediaId.toLongOrNull() ?: -1L)
            if (s == null) LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)
            else LibraryResult.ofItem(s.toMediaItem(), null)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            mediaItems.map { item ->
                val uri = item.requestMetadata.mediaUri
                when {
                    item.localConfiguration != null -> item
                    uri != null -> item.buildUpon().setUri(uri).build()
                    else -> repo.songById(item.mediaId.toLongOrNull() ?: -1L)?.toMediaItem() ?: item
                }
            }.toMutableList()
        }

        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean = !headphoneControls   // true = consume (ignore) headset buttons when disabled
    }
}
