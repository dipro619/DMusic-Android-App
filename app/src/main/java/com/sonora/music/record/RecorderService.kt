package com.sonora.music.record

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.sonora.music.MainActivity
import com.sonora.music.R
import com.sonora.music.data.ScanWorker
import com.sonora.music.data.SettingsStore
import com.sonora.music.widget.WidgetBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecState(val recording: Boolean = false, val kind: String = "", val startedAt: Long = 0L)

/**
 * Microphone recorder with two completely separate modes:
 *  - voice : normal voice recordings   -> Music/DMusic Recordings/Voice
 *  - call  : automatic call recording  -> Music/DMusic Recordings/Calls
 * Files are saved as AAC (.m4a) through MediaStore, so they also show up in the music library.
 */
class RecorderService : Service() {

    companion object {
        const val ACTION_START = "com.dipro.dmusic.REC_START"
        const val ACTION_STOP = "com.dipro.dmusic.REC_STOP"
        const val EXTRA_KIND = "kind"
        const val KIND_VOICE = "voice"
        const val KIND_CALL = "call"
        private const val CHANNEL = "recorder"
        private const val NOTIF_ID = 4711

        val state = MutableStateFlow(RecState())

        fun start(ctx: Context, kind: String) {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, RecorderService::class.java).setAction(ACTION_START).putExtra(EXTRA_KIND, kind)
            )
        }

        fun stop(ctx: Context) {
            try {
                ctx.startService(Intent(ctx, RecorderService::class.java).setAction(ACTION_STOP))
            } catch (_: Exception) { }
        }
    }

    private var recorder: MediaRecorder? = null
    private var pfd: ParcelFileDescriptor? = null
    private var outUri: Uri? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finishRecording()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val kind = intent?.getStringExtra(EXTRA_KIND) ?: KIND_VOICE
        if (state.value.recording) return START_NOT_STICKY
        if (!begin(kind)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(kind: String): Boolean {
        val call = kind == KIND_CALL
        // the foreground notification has to appear immediately
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Recording", NotificationManager.IMPORTANCE_LOW))
            val stopPi = PendingIntent.getService(
                this, 1, Intent(this, RecorderService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val openPi = PendingIntent.getActivity(
                this, 2, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val n: Notification = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(if (call) "Recording call" else "Recording voice")
                .setContentText("Tap Stop to save the recording")
                .setOngoing(true)
                .setContentIntent(openPi)
                .addAction(0, "Stop", stopPi)
                .build()
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            Toast.makeText(this, "Android did not allow recording to start here", Toast.LENGTH_LONG).show()
            return false
        }

        val s = runBlocking { SettingsStore(applicationContext).flow.first() }
        val quality = if (call) s.callQuality else s.voiceQuality
        val bitrate = when (quality) { "low" -> 48_000; "high" -> 192_000; else -> 96_000 }

        val name = (if (call) "Call_" else "Voice_") +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".m4a"
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/DMusic Recordings/" + if (call) "Calls" else "Voice")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv) ?: return false
        try {
            val fd = contentResolver.openFileDescriptor(uri, "w") ?: error("no file")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(bitrate)
            r.setAudioSamplingRate(44100)
            r.setAudioChannels(1)
            r.setOutputFile(fd.fileDescriptor)
            r.prepare()
            r.start()
            recorder = r
            pfd = fd
            outUri = uri
            state.value = RecState(true, kind, System.currentTimeMillis())
            try { WidgetBridge.updateAll(applicationContext) } catch (_: Exception) { }
            return true
        } catch (e: Exception) {
            try { contentResolver.delete(uri, null, null) } catch (_: Exception) { }
            Toast.makeText(this, "Could not start recording (microphone busy or permission missing)", Toast.LENGTH_LONG).show()
            return false
        }
    }

    private fun finishRecording() {
        val r = recorder
        val uri = outUri
        var ok = r != null && uri != null
        try { r?.stop() } catch (e: RuntimeException) { ok = false }   // thrown when stopped too quickly
        try { r?.release() } catch (_: Exception) { }
        try { pfd?.close() } catch (_: Exception) { }
        recorder = null; pfd = null; outUri = null
        state.value = RecState()
        try { WidgetBridge.updateAll(applicationContext) } catch (_: Exception) { }
        if (uri == null) return
        if (ok) {
            try {
                contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                WorkManager.getInstance(applicationContext).enqueue(OneTimeWorkRequestBuilder<ScanWorker>().build())
                Toast.makeText(this, "Recording saved", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) { }
        } else {
            try { contentResolver.delete(uri, null, null) } catch (_: Exception) { }
        }
    }

    override fun onDestroy() {
        if (state.value.recording) finishRecording()
        super.onDestroy()
    }
}
