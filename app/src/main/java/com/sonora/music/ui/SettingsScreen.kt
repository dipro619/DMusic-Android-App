package com.sonora.music.ui

import android.graphics.Bitmap
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonora.music.R
import com.sonora.music.data.*
import com.sonora.music.playback.*
import kotlinx.coroutines.*
import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.sonora.music.record.RecorderService

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val all by vm.allSongs.collectAsStateWithLifecycle()
    val hidden by vm.hiddenFolderList.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var dlg by remember { mutableStateOf("") }

    val backupL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.backupTo(uri) { ok ->
            Toast.makeText(ctx, if (ok) "Backup saved" else "Backup failed", Toast.LENGTH_SHORT).show()
        }
    }
    val restoreL = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restoreFrom(uri) { ok ->
            Toast.makeText(ctx, if (ok) "Backup restored" else "Restore failed", Toast.LENGTH_SHORT).show()
        }
    }

    // recording: voice and call recording have their own switches, quality and permissions
    val rec by RecorderService.state.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(rec.recording) { while (rec.recording) { now = System.currentTimeMillis(); delay(1000) } }
    val micL = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) RecorderService.start(ctx, RecorderService.KIND_VOICE)
        else Toast.makeText(ctx, "Microphone permission is needed", Toast.LENGTH_SHORT).show()
    }
    val callL = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) vm.set(K.callRecording, true)
        else Toast.makeText(ctx, "Microphone and phone permissions are needed", Toast.LENGTH_SHORT).show()
    }
    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    fun mmss(ms: Long): String { val t = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(t / 60, t % 60) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.nav_settings))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp + LocalBottomPad.current)) {

            SGroup(stringResource(R.string.s_appearance)) {
                ChoiceRow("Theme", listOf("dark" to "Dark", "light" to "Light", "system" to "System"), s.theme) { vm.set(K.theme, it) }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Accent color", fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        AccentChoices.forEach { c ->
                            val sel = s.accent == c
                            val isBlack = c == 0xFF000000L
                            Column(Modifier.liquidClick(RoundedCornerShape(14.dp), 0.8f) { vm.set(K.accent, c) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape).background(Color(c))
                                        .border(if (sel) 3.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (sel) Icon(Icons.Rounded.Check, null, tint = if (isBlack) Color.White else Color.Black, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(if (isBlack) "Black" else "White", fontSize = 11.sp)
                            }
                        }
                    }
                }
                ChoiceRow("App language", listOf("" to "System", "en" to "English", "bn" to "বাংলা"), s.language) { vm.setLanguage(it) }
                SwitchRow("Animations", "Equalizer bars, vinyl rotation, transitions", s.animations) { vm.set(K.animations, it) }
                SwitchRow("Rotating vinyl disc", "Show artwork on a spinning record in the player", s.vinyl) { vm.set(K.vinyl, it) }
                SliderRow("Font size", "${(s.fontScale * 100).toInt()}%", s.fontScale, 0.8f..1.4f, 5) { vm.set(K.fontScale, it) }
            }

            SGroup(stringResource(R.string.s_playback)) {
                SwitchRow("Gapless playback", "Off = pause at the end of every track", s.gapless) { vm.set(K.gapless, it) }
                SliderRow("Crossfade", if (s.crossfadeSec == 0) "Off" else "${s.crossfadeSec} s", s.crossfadeSec.toFloat(), 0f..12f, 11) { vm.set(K.crossfade, it.toInt()) }
                SwitchRow("Resume on startup", "Restore last queue and position", s.resumeOnStart) { vm.set(K.resume, it) }
                SwitchRow("Auto play", "Start playing automatically when resumed", s.autoPlay) { vm.set(K.autoPlay, it) }
                SwitchRow("Audio focus", "Pause/resume correctly when other apps play audio", s.audioFocus) { vm.set(K.audioFocus, it) }
                SwitchRow("Pause when headphones disconnect", null, s.pauseOnDisconnect) { vm.set(K.pauseOnDisconnect, it) }
                ChoiceRow("Playback speed", listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map { it.toString() to "${it}x" }, s.speed.toString()) {
                    vm.player.setSpeed(it.toFloat())
                }
            }

            SGroup(stringResource(R.string.s_audio)) {
                EqualizerPanel(vm)
            }

            SGroup(stringResource(R.string.s_library)) {
                ClickRow(
                    stringResource(R.string.scan_now),
                    if (scanning) "Scanning…" else "${all.size} songs found on this device", Icons.Rounded.Refresh
                ) { vm.scan() }
                SwitchRow("Album art", "Show artwork in lists, the player and as the app background. Off = no artwork anywhere", s.showArt) { vm.set(K.showArt, it) }
                ChoiceRow(
                    "Sort by",
                    listOf("title" to "Title", "artist" to "Artist", "album" to "Album", "added" to "Date added", "duration" to "Duration", "plays" to "Plays"),
                    s.sortKey
                ) { vm.set(K.sortKey, it) }
                SwitchRow("Ascending order", null, s.sortAsc) { vm.set(K.sortAsc, it) }
                Text("Excluded folders", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 15.sp)
                if (hidden.isEmpty()) {
                    Text("None. Hide a folder from any song's menu.", Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                hidden.forEach { f ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(folderName(f), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { vm.unhideFolder(f) }) { Text("Unhide") }
                    }
                }
            }

            SGroup(stringResource(R.string.s_notification)) {
                SwitchRow("Show notification", "Media controls in the notification shade", s.showNotification) { vm.set(K.showNotification, it) }
                SwitchRow("Lock screen controls", null, s.lockScreen) { vm.set(K.lockScreen, it) }
                SwitchRow("Headphone / Bluetooth buttons", "Respond to earphone and Bluetooth media buttons", s.headphoneControls) { vm.set(K.headphoneControls, it) }
            }

            SGroup("Backup & restore") {
                SwitchRow("Auto backup", "Saves a .zip to Downloads/DMusic Backups on its own", s.autoBackup) { vm.set(K.autoBackup, it) }
                AnimatedVisibility(visible = s.autoBackup) {
                    Column {
                        ChoiceRow("Back up every", listOf("1" to "Day", "7" to "Week", "30" to "Month"), s.backupDays.toString()) { vm.set(K.backupDays, it.toInt()) }
                        ChoiceRow("Keep the latest", listOf("3" to "3", "5" to "5", "10" to "10", "20" to "20"), s.backupKeep.toString()) { vm.set(K.backupKeep, it.toInt()) }
                    }
                }
                val last = if (s.lastBackup > 0) "Last backup: " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(s.lastBackup)) else "No backup yet"
                ClickRow("Back up now", last, Icons.Rounded.Backup) {
                    vm.backupNow { ok -> Toast.makeText(ctx, if (ok) "Backup saved to Downloads/DMusic Backups" else "Backup failed", Toast.LENGTH_SHORT).show() }
                }
                ClickRow("Save backup as…", "Choose a folder for the .zip file", Icons.Rounded.SaveAlt) {
                    backupL.launch("dmusic-backup.zip")
                }
                ClickRow("Restore from this phone", "Pick one of the backups made by DMusic", Icons.Rounded.History) { dlg = "local" }
                ClickRow("Restore from file…", "Open a .zip (or an older .json) backup", Icons.Rounded.Restore) {
                    restoreL.launch(arrayOf("application/zip", "application/json", "*/*"))
                }
                Text(
                    "A backup holds your settings, favorites, play counts and playlists. Everything stays on your device.",
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SGroup("Voice recording") {
                val voiceOn = rec.recording && rec.kind == RecorderService.KIND_VOICE
                ClickRow(
                    if (voiceOn) "Stop recording  ·  " + mmss(now - rec.startedAt) else "Start voice recording",
                    "Saved to Music/DMusic Recordings/Voice", if (voiceOn) Icons.Rounded.Stop else Icons.Rounded.Mic
                ) {
                    if (voiceOn) RecorderService.stop(ctx)
                    else if (granted(Manifest.permission.RECORD_AUDIO)) RecorderService.start(ctx, RecorderService.KIND_VOICE)
                    else micL.launch(Manifest.permission.RECORD_AUDIO)
                }
                ChoiceRow("Voice quality", listOf("low" to "Small file", "normal" to "Standard", "high" to "High"), s.voiceQuality) { vm.set(K.voiceQuality, it) }
            }

            SGroup("Call recording") {
                SwitchRow("Record calls automatically", "Starts when a call is answered, stops when it ends", s.callRecording) { on ->
                    if (!on) vm.set(K.callRecording, false)
                    else if (granted(Manifest.permission.RECORD_AUDIO) && granted(Manifest.permission.READ_PHONE_STATE)) vm.set(K.callRecording, true)
                    else callL.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE))
                }
                ChoiceRow("Call quality", listOf("low" to "Small file", "normal" to "Standard", "high" to "High"), s.callQuality) { vm.set(K.callQuality, it) }
                Text(
                    "Saved to Music/DMusic Recordings/Calls. Android does not let normal apps capture the other person's voice, " +
                        "so use speakerphone. Some phones block background recording completely.",
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SGroup(stringResource(R.string.s_privacy)) {
                ClickRow("Clear cache", "Remove cached artwork", Icons.Rounded.DeleteSweep) {
                    vm.clearCache(); Toast.makeText(ctx, "Cache cleared", Toast.LENGTH_SHORT).show()
                }
                ClickRow("Privacy policy", null, Icons.Rounded.PrivacyTip) { dlg = "privacy" }
                ClickRow("About application", null, Icons.Rounded.Info) { dlg = "about" }
            }

            SGroup("Reset") {
                ClickRow("Reset all settings", "Back to defaults. Library, playlists and favorites are kept", Icons.Rounded.RestartAlt) { dlg = "reset" }
            }
        }
    }

    if (dlg == "privacy") {
        AlertDialog(
            onDismissRequest = { dlg = "" },
            shape = RoundedCornerShape(28.dp),
        containerColor = lucidColor(),
            confirmButton = { TextButton(onClick = { dlg = "" }) { Text("OK") } },
            title = { Text("Privacy policy") },
            text = {
                Text(
                    "DMusic works fully offline. It reads the audio files on your device to build your library and stores " +
                        "playlists, favorites and settings only on your phone. It has no ads, no trackers, no analytics and never uploads your music or data."
                )
            }
        )
    }
    if (dlg == "about") AboutDialog { dlg = "" }
    if (dlg == "reset") {
        AlertDialog(
            onDismissRequest = { dlg = "" },
            shape = RoundedCornerShape(28.dp),
            containerColor = lucidColor(),
            title = { Text("Reset all settings?") },
            text = { Text("Theme, playback, audio, backup, recording and every other option go back to their defaults. Your music library, playlists and favorites are not touched.") },
            confirmButton = {
                TextButton(onClick = {
                    dlg = ""
                    vm.resetSettings { Toast.makeText(ctx, "Settings reset", Toast.LENGTH_SHORT).show() }
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { dlg = "" }) { Text("Cancel") } }
        )
    }
    if (dlg == "local") {
        var list by remember { mutableStateOf<List<BackupManager.LocalBackup>?>(null) }
        LaunchedEffect(Unit) { list = withContext(Dispatchers.IO) { BackupManager.listLocal(ctx) } }
        AlertDialog(
            onDismissRequest = { dlg = "" },
            shape = RoundedCornerShape(28.dp),
            containerColor = lucidColor(),
            title = { Text("Restore from this phone") },
            text = {
                val l = list
                if (l == null) {
                    Text("Looking for backups…")
                } else if (l.isEmpty()) {
                    Text("No DMusic backups were found in Downloads/DMusic Backups. Use \"Restore from file…\" to pick one.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(l, key = { it.uri.toString() }) { b ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .liquidClick(RoundedCornerShape(14.dp), 0.97f) {
                                        dlg = ""
                                        vm.restoreFrom(b.uri) { ok ->
                                            Toast.makeText(ctx, if (ok) "Backup restored" else "Restore failed", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Text(b.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                                        .format(java.util.Date(b.modifiedSec * 1000)) + "  ·  " + (b.size / 1024) + " KB",
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dlg = "" }) { Text("Close") } }
        )
    }
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = lucidColor(),
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(84.dp).glass(RoundedCornerShape(26.dp), 1.4f), contentAlignment = Alignment.Center) {
                    DLogo(58.dp)
                }
                Spacer(Modifier.height(12.dp))
                Text("DMusic", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text("Version 1.0.0", fontSize = 12.sp, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("An ad-free offline music player with a glass UI.", fontSize = 13.sp, textAlign = TextAlign.Center, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(18.dp))
                Text("DEVELOPER", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text("Dipro Saha", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                AboutLink(Icons.Rounded.Language, "Website", "sahadipro.vercel.app") { uri.openUri("https://sahadipro.vercel.app") }
                Spacer(Modifier.height(8.dp))
                AboutLink(Icons.Rounded.Chat, "WhatsApp", "01821646983") { uri.openUri("https://wa.me/8801821646983") }
            }
        }
    )
}

@Composable
private fun AboutLink(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().liquidClick(RoundedCornerShape(16.dp), 0.97f, onClick).glass(RoundedCornerShape(16.dp), 0.9f).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = cs.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = cs.onSurfaceVariant)
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Icon(Icons.Rounded.OpenInNew, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
    }
}

private class EqPreset(val name: String, val gains: List<Int>, val bass: Int)

private val eqPresets = listOf(
    EqPreset("Flat", listOf(0, 0, 0, 0, 0), 0),
    EqPreset("Bass Boost", listOf(6, 4, 0, 0, 0), 500),
    EqPreset("Treble", listOf(0, 0, 0, 3, 6), 0),
    EqPreset("Vocal", listOf(-2, 0, 4, 3, 0), 0),
    EqPreset("Pop", listOf(-1, 2, 4, 2, -1), 100),
    EqPreset("Rock", listOf(5, 3, -1, 3, 5), 200),
    EqPreset("Jazz", listOf(3, 2, -2, 2, 4), 0),
    EqPreset("Classical", listOf(4, 3, -2, 3, 4), 0),
    EqPreset("Dance", listOf(6, 4, 0, 3, 4), 400),
    EqPreset("Hip-Hop", listOf(5, 4, 0, 1, 3), 400)
)

/** Spreads a 5-point preset curve over however many bands the device equalizer has (levels in millibels). */
private fun presetLevels(p: EqPreset, bands: Int, min: Int, max: Int): List<Int> =
    List(bands) { i ->
        val pos = if (bands <= 1) 0f else i.toFloat() / (bands - 1) * (p.gains.size - 1)
        val lo = pos.toInt().coerceIn(0, p.gains.size - 1)
        val hi = (lo + 1).coerceAtMost(p.gains.size - 1)
        val g = p.gains[lo] + (p.gains[hi] - p.gains[lo]) * (pos - lo)
        (g * 100).toInt().coerceIn(min, max)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerPanel(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val info by AudioFx.info.collectAsStateWithLifecycle()
    Column {
        SwitchRow("Equalizer & effects", "Applies to all playback", s.eqEnabled) { vm.set(K.eqEnabled, it) }
        // Everything below only exists while the equalizer is ON
        AnimatedVisibility(visible = s.eqEnabled) {
            Column {
                val levels = List(info.bands) { s.eqLevels.getOrElse(it) { 0 } }
                val active = eqPresets.firstOrNull {
                    presetLevels(it, info.bands, info.min, info.max) == levels && it.bass == s.bass
                }
                Text("Mode", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    eqPresets.forEach { p ->
                        val on = active == p
                        FilterChip(
                            selected = on,
                            onClick = {
                                vm.set(K.eqLevels, presetLevels(p, info.bands, info.min, info.max).joinToString(","))
                                vm.set(K.bass, p.bass)
                            },
                            label = { Text(p.name) },
                            colors = glassChipColors(),
                            leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null
                        )
                    }
                    if (active == null) {
                        FilterChip(
                            selected = true, onClick = {}, label = { Text("Custom") },
                            colors = glassChipColors(),
                            leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp)) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Customize", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                for (i in 0 until info.bands) {
                    val f = info.freqsHz.getOrNull(i) ?: 0
                    SliderRow(
                        if (f >= 1000) "${f / 1000} kHz" else "$f Hz", "${levels[i] / 100} dB", levels[i].toFloat(),
                        info.min.toFloat()..info.max.toFloat()
                    ) { nv ->
                        val nl = levels.toMutableList()
                        nl[i] = nv.toInt()
                        vm.set(K.eqLevels, nl.joinToString(","))
                    }
                }
                SliderRow("Bass booster", "${s.bass / 10}%", s.bass.toFloat(), 0f..1000f) { vm.set(K.bass, it.toInt()) }
                SliderRow("Loudness gain", "+${s.loudness / 100} dB", s.loudness.toFloat(), 0f..1000f) { vm.set(K.loudness, it.toInt()) }
            }
        }
    }
}

@Composable
private fun SGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, color = cs.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), 0.9f).padding(vertical = 4.dp), content = content)
    }
}

@Composable
private fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().liquidClick(RoundedCornerShape(14.dp), 1f) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            if (sub != null) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GlassSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(
    title: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>,
    steps: Int = 0, onDone: (Float) -> Unit
) {
    var v by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row {
            Text(title, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(valueText, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        }
        LiquidSlider(value = v, onValueChange = { v = it }, onValueChangeFinished = { onDone(v) }, valueRange = range, steps = steps)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceRow(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEach { (k, l) ->
                FilterChip(
                    selected = k == selected, onClick = { onSelect(k) }, label = { Text(l) },
                    colors = glassChipColors(),
                    leadingIcon = if (k == selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null
                )
            }
        }
    }
}

@Composable
private fun ClickRow(title: String, sub: String?, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().liquidClick(RoundedCornerShape(14.dp), 1f, onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            if (sub != null) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
