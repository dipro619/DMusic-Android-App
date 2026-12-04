package com.sonora.music.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import kotlinx.coroutines.flow.MutableStateFlow

/** Holds system audio effects (equalizer, bass boost, loudness) attached to the player's audio session. */
object AudioFx {
    data class Info(
        val bands: Int = 5,
        val min: Int = -1500,
        val max: Int = 1500,
        val freqsHz: List<Int> = listOf(60, 230, 910, 3600, 14000)
    )

    val info = MutableStateFlow(Info())

    private var eq: Equalizer? = null
    private var bb: BassBoost? = null
    private var le: LoudnessEnhancer? = null

    private var enabled = false
    private var levels: List<Int> = emptyList()
    private var bass = 0
    private var loud = 0

    @Synchronized
    fun attach(session: Int) {
        release()
        if (session == 0) return
        try {
            val e = Equalizer(0, session)
            val r = e.bandLevelRange
            info.value = Info(
                e.numberOfBands.toInt(), r[0].toInt(), r[1].toInt(),
                (0 until e.numberOfBands.toInt()).map { e.getCenterFreq(it.toShort()) / 1000 }
            )
            eq = e
        } catch (_: Throwable) { }
        try { bb = BassBoost(0, session) } catch (_: Throwable) { }
        try { le = LoudnessEnhancer(session) } catch (_: Throwable) { }
        push()
    }

    @Synchronized
    fun apply(enabled: Boolean, levels: List<Int>, bass: Int, loudness: Int) {
        this.enabled = enabled
        this.levels = levels
        this.bass = bass
        this.loud = loudness
        push()
    }

    private fun push() {
        try {
            eq?.let { e ->
                e.setEnabled(enabled)
                val i = info.value
                for (b in 0 until e.numberOfBands.toInt()) {
                    val v = levels.getOrElse(b) { 0 }.coerceIn(i.min, i.max)
                    e.setBandLevel(b.toShort(), v.toShort())
                }
            }
        } catch (_: Throwable) { }
        try {
            bb?.let {
                it.setStrength(bass.coerceIn(0, 1000).toShort())
                it.setEnabled(enabled && bass > 0)
            }
        } catch (_: Throwable) { }
        try {
            le?.let {
                it.setTargetGain(loud.coerceIn(0, 1000))
                it.setEnabled(enabled && loud > 0)
            }
        } catch (_: Throwable) { }
    }

    @Synchronized
    fun release() {
        try { eq?.release() } catch (_: Throwable) { }
        try { bb?.release() } catch (_: Throwable) { }
        try { le?.release() } catch (_: Throwable) { }
        eq = null; bb = null; le = null
    }
}
