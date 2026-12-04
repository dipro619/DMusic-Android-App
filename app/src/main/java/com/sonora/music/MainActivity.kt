package com.sonora.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.sonora.music.record.RecorderService
import com.sonora.music.ui.MainViewModel
import com.sonora.music.ui.DMusicRoot
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    companion object { const val EXTRA_RECORD = "dmusic_record" }

    private val vm: MainViewModel by viewModels()

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) RecorderService.start(this, RecorderService.KIND_VOICE)
        else Toast.makeText(this, "Microphone permission is needed to record", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { DMusicRoot(vm) }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** The "Record" button of the shortcuts widget opens the app and toggles the voice recorder. */
    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_RECORD, false) != true) return
        i.removeExtra(EXTRA_RECORD)
        if (RecorderService.state.value.recording) {
            RecorderService.stop(this)
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            RecorderService.start(this, RecorderService.KIND_VOICE)
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
