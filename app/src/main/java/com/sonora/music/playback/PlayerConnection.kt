package com.sonora.music.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.sonora.music.data.MusicRepository
import com.sonora.music.data.Settings
import com.sonora.music.data.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.sonora.music.data.Song
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

data class PlayerState(
    val ready: Boolean = false,
    val mediaId: Long = -1L,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val queueIds: List<Long> = emptyList(),
    val index: Int = -1,
    val durationMs: Long = 0L
)

/** UI-side handle to the PlaybackService (MediaController). */
@Singleton
class PlayerConnection @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val store: SettingsStore,
    private val repo: MusicRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    /** Sleep timer: remaining ms, 0 = off, -1 = stop at end of current track. */
    val sleepLeft = MutableStateFlow(0L)
    private var sleepJob: Job? = null
    private var sleepAtEnd = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { refresh() }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.mediaId?.toLongOrNull()?.let { id -> scope.launch { repo.bump(id) } }
            if (sleepAtEnd && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                sleepAtEnd = false
                sleepLeft.value = 0L
                controller?.pause()
            }
            save()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) save() }
    }

    init {
        try {
            val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
            val f = MediaController.Builder(ctx, token).buildAsync()
            f.addListener({
                try {
                    controller = f.get().also { it.addListener(listener) }
                    refresh()
                } catch (_: Exception) { }
            }, MoreExecutors.directExecutor())
        } catch (_: Exception) { }
    }

    private fun refresh() {
        val c = controller ?: return
        val ids = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId.toLongOrNull() ?: -1L }
        val cur = c.currentMediaItem
        _state.value = PlayerState(
            ready = true,
            mediaId = cur?.mediaId?.toLongOrNull() ?: -1L,
            title = cur?.mediaMetadata?.title?.toString() ?: "",
            artist = cur?.mediaMetadata?.artist?.toString() ?: "",
            isPlaying = c.isPlaying,
            playWhenReady = c.playWhenReady && c.playbackState != Player.STATE_ENDED,
            shuffle = c.shuffleModeEnabled,
            repeat = c.repeatMode,
            speed = c.playbackParameters.speed,
            queueIds = ids,
            index = c.currentMediaItemIndex,
            durationMs = c.duration.coerceAtLeast(0L)
        )
    }

    private fun save() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val ids = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId.toLongOrNull() ?: -1L }
        val idx = c.currentMediaItemIndex
        val pos = c.currentPosition
        scope.launch { store.saveQueue(ids, idx, pos) }
    }

    private fun window(list: List<Song>, start: Int): Pair<List<Song>, Int> {
        if (list.size <= 500) return list to start.coerceIn(0, list.lastIndex)
        val from = (start - 250).coerceAtLeast(0)
        val to = minOf(list.size, from + 500)
        return list.subList(from, to) to (start - from)
    }

    // ---------- playback ----------
    fun play(list: List<Song>, start: Int = 0, shuffle: Boolean? = null) {
        val c = controller ?: return
        if (list.isEmpty()) return
        val (w, i) = window(list, start)
        if (shuffle != null) c.shuffleModeEnabled = shuffle
        c.setMediaItems(w.map { it.toMediaItem() }, i, 0L)
        c.prepare()
        c.play()
    }

    fun shuffleAll(list: List<Song>) {
        if (list.isEmpty()) return
        play(list, Random.nextInt(list.size), true)
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying || c.playWhenReady) c.pause() else c.play()
    }
    fun next() { controller?.seekToNext() }
    fun previous() {
        val c = controller ?: return
        if (c.currentPosition > 3000) c.seekTo(0) else c.seekToPrevious()
    }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun position(): Long = controller?.currentPosition ?: 0L
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    fun setSpeed(s: Float) {
        controller?.setPlaybackSpeed(s)
        scope.launch { store.set(com.sonora.music.data.K.speed, s) }
    }

    // ---------- queue ----------
    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(listOf(song)); return }
        c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
    }
    fun addToQueue(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) { play(listOf(song)); return }
        c.addMediaItem(song.toMediaItem())
    }
    fun removeAt(i: Int) { controller?.let { if (i in 0 until it.mediaItemCount) it.removeMediaItem(i) } }
    fun move(from: Int, to: Int) {
        controller?.let { if (from in 0 until it.mediaItemCount && to in 0 until it.mediaItemCount) it.moveMediaItem(from, to) }
    }
    fun playIndex(i: Int) { controller?.let { it.seekTo(i, 0L); it.play() } }

    // ---------- sleep timer ----------
    fun startSleep(minutes: Int) {
        sleepJob?.cancel()
        sleepAtEnd = false
        when {
            minutes == 0 -> sleepLeft.value = 0L
            minutes < 0 -> { sleepAtEnd = true; sleepLeft.value = -1L }
            else -> sleepJob = scope.launch {
                var left = minutes * 60_000L
                while (left > 0) {
                    sleepLeft.value = left
                    delay(1000L)
                    left -= 1000L
                }
                sleepLeft.value = 0L
                controller?.pause()
            }
        }
    }

    // ---------- resume on startup ----------
    suspend fun restore(all: List<Song>, s: Settings) {
        val c = controller ?: return
        c.setPlaybackSpeed(s.speed)
        if (!s.resumeOnStart || c.mediaItemCount > 0) return
        val (ids, idx, pos) = store.loadQueue()
        if (ids.isEmpty()) return
        val byId = all.associateBy { it.id }
        val items = ids.mapNotNull { byId[it] }
        if (items.isEmpty()) return
        val startId = ids.getOrNull(idx)
        val startIdx = items.indexOfFirst { it.id == startId }.coerceAtLeast(0)
        c.setMediaItems(items.map { it.toMediaItem() }, startIdx, pos)
        c.prepare()
        if (s.autoPlay) c.play()
    }
}
