package com.sonora.music.record

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import com.sonora.music.data.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Starts / stops the call recorder when a call begins / ends (only if "Record calls" is switched on).
 * Android only lets normal apps capture the microphone, so the other person is only heard on speakerphone.
 */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val st = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val on = runBlocking { SettingsStore(ctx.applicationContext).flow.first().callRecording }
        if (!on) return
        when (st) {
            TelephonyManager.EXTRA_STATE_OFFHOOK ->
                try { RecorderService.start(ctx.applicationContext, RecorderService.KIND_CALL) } catch (_: Exception) { }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                val r = RecorderService.state.value
                if (r.recording && r.kind == RecorderService.KIND_CALL) RecorderService.stop(ctx.applicationContext)
            }
        }
    }
}
