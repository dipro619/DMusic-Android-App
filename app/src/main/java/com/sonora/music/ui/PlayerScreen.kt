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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonora.music.R
import com.sonora.music.data.*
import com.sonora.music.playback.*
import kotlinx.coroutines.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role

import android.content.Context
import android.media.AudioManager
import androidx.palette.graphics.Palette
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Now Playing — the whole screen fits in one view: no scrolling needed.
 * Everything extra (equalizer, speed, sleep timer, volume, queue) opens in a glass sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(vm: MainViewModel, song: Song?, st: PlayerState, onClose: () -> Unit) {
    if (song == null) { LaunchedEffect(Unit) { onClose() }; return }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val sleep by vm.player.sleepLeft.collectAsStateWithLifecycle()
    val all by vm.allSongs.collectAsStateWithLifecycle()
    val player = vm.player
    val cs = MaterialTheme.colorScheme
    val anim = LocalAnimations.current

    // dynamic tint from the artwork
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    val dom by produceState(cs.surface, bmp) {
        val b = bmp
        value = if (b == null) cs.surface else withContext(Dispatchers.Default) {
            val p = Palette.from(b).generate()
            Color(p.getDarkVibrantColor(p.getDarkMutedColor(p.getDominantColor(0xFF2A1450.toInt()))))
        }
    }
    val tint by animateColorAsState(dom, tween(if (anim) 600 else 0), label = "bg")

    // smooth progress
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(st.mediaId, st.isPlaying) {
        while (true) { pos = player.position(); delay(if (st.isPlaying) 100L else 500L) }
    }
    val dur = if (st.durationMs > 0) st.durationMs else song.durationMs
    val prog = (pos.toFloat() / maxOf(1L, dur)).coerceIn(0f, 1f)
    val animProg by animateFloatAsState(prog, tween(if (anim) 120 else 0, easing = LinearEasing), label = "progress")

    var sheet by remember { mutableIntStateOf(0) }
    var dx by remember { mutableFloatStateOf(0f) }
    // swipe down anywhere on the player to close it (the screen follows your finger)
    var dragY by remember { mutableFloatStateOf(0f) }
    val dragScope = rememberCoroutineScope()

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = dragY; alpha = 1f - (dragY / 1800f).coerceIn(0f, 0.35f) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragY > 260f) onClose()
                        else dragScope.launch { animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.7f)) { v, _ -> dragY = v } }
                    },
                    onDragCancel = { dragScope.launch { animate(dragY, 0f) { v, _ -> dragY = v } } }
                ) { change, amount ->
                    change.consume()
                    dragY = (dragY + amount).coerceAtLeast(0f)
                }
            }
    ) {
        GlassBackground(song, artAlpha = 0.65f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.55f), Color.Transparent))))

        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 22.dp).padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // top bar
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.Rounded.KeyboardArrowDown, onClose, boxSize = 42.dp)
                Text("Now Playing", Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 14.sp, color = cs.onSurfaceVariant)
                GlassIconButton(
                    if (song.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    { vm.toggleFavorite(song) }, boxSize = 42.dp,
                    tint = if (song.favorite) cs.primary else cs.onSurface
                )
            }

            // artwork — takes whatever height is left, always square (swipe left/right to change songs)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                Box(
                    Modifier.size(side)
                        .graphicsLayer { translationX = dx * 0.4f }
                        .pointerInput(song.id) {
                            detectHorizontalDragGestures(
                                onDragStart = { dx = 0f },
                                onDragEnd = {
                                    if (dx > 140f) player.previous() else if (dx < -140f) player.next()
                                    dx = 0f
                                },
                                onDragCancel = { dx = 0f }
                            ) { _, d -> dx += d }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (settings.vinyl) VinylDisc(song, st.isPlaying) { bmp = it }
                    else Artwork(
                        song,
                        Modifier.fillMaxSize().border(1.dp, GlassBorderBrush, RoundedCornerShape(32.dp)),
                        800, 32.dp
                    ) { bmp = it }
                }
            }

            // title + artist
            Text(song.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Spacer(Modifier.height(2.dp))
            Text("${song.artist} • ${song.album}", color = cs.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))

            Waveform(song.id, animProg, { f -> player.seekTo((f * dur).toLong()) }, Modifier.fillMaxWidth().height(44.dp))
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmt(pos), fontSize = 12.sp, color = cs.onSurfaceVariant)
                Text(fmt(dur), fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))

            // transport controls (shuffle / repeat show an explicit ON / OFF indicator)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                ToggleIcon(st.shuffle, Icons.Rounded.Shuffle, if (st.shuffle) "ON" else "OFF", { player.toggleShuffle() })
                IconButton(onClick = { player.previous() }, Modifier.size(52.dp)) { Icon(Icons.Rounded.SkipPrevious, null, Modifier.size(34.dp)) }
                Box(
                    Modifier.size(70.dp).liquidClick(CircleShape, 0.88f) { player.toggle() }.background(Color.White)
                        .border(2.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (st.playWhenReady) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color(0xFF14142A), modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = { player.next() }, Modifier.size(52.dp)) { Icon(Icons.Rounded.SkipNext, null, Modifier.size(34.dp)) }
                val rep = st.repeat
                ToggleIcon(
                    rep != androidx.media3.common.Player.REPEAT_MODE_OFF,
                    if (rep == androidx.media3.common.Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    when (rep) {
                        androidx.media3.common.Player.REPEAT_MODE_ONE -> "ONE"
                        androidx.media3.common.Player.REPEAT_MODE_ALL -> "ALL"
                        else -> "OFF"
                    },
                    { player.cycleRepeat() }
                )
            }
            Spacer(Modifier.height(10.dp))

            // glass pill: equalizer / speed / sleep timer / volume / queue
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), 1.2f).padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { sheet = 4 }) { Icon(Icons.Rounded.Tune, null) }
                TextButton(onClick = { sheet = 2 }) {
                    Text("${"%.2f".format(st.speed).trimEnd('0').trimEnd('.')}x", fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { sheet = 3 }) {
                    Icon(Icons.Rounded.Timer, null, Modifier.size(20.dp), tint = if (sleep != 0L) cs.primary else cs.onSurface)
                    if (sleep > 0) { Spacer(Modifier.width(4.dp)); Text(fmt(sleep), fontSize = 12.sp, color = cs.primary) }
                    if (sleep < 0) { Spacer(Modifier.width(4.dp)); Text("End", fontSize = 12.sp, color = cs.primary) }
                }
                IconButton(onClick = { sheet = 5 }) { Icon(Icons.Rounded.VolumeUp, null) }
                IconButton(onClick = { sheet = 1 }) { Icon(Icons.Rounded.QueueMusic, null) }
            }
        }
    }

    if (sheet != 0) {
        ModalBottomSheet(
            onDismissRequest = { sheet = 0 },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = lucidColor(),
            scrimColor = Color.Black.copy(alpha = 0.35f)
        ) {
            when (sheet) {
                1 -> QueuePanel(vm, st, all)
                2 -> {
                    Text("Playback speed", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { sp ->
                            val on = st.speed == sp
                            FilterChip(
                                selected = on, onClick = { player.setSpeed(sp) }, label = { Text("${sp}x") },
                                colors = glassChipColors(),
                                leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null
                            )
                        }
                    }
                }
                3 -> {
                    Text("Sleep timer", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    listOf(0 to "Off", 5 to "5 minutes", 10 to "10 minutes", 15 to "15 minutes", 30 to "30 minutes",
                        45 to "45 minutes", 60 to "1 hour", -1 to "End of current track").forEach { (m, l) ->
                        Row(
                            Modifier.fillMaxWidth().liquidClick(RoundedCornerShape(14.dp), 1f) { player.startSleep(m); sheet = 0 }.padding(horizontal = 24.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(l, Modifier.weight(1f))
                            val active = (m == 0 && sleep == 0L) || (m == -1 && sleep == -1L)
                            if (active) Icon(Icons.Rounded.Check, null, tint = cs.primary)
                        }
                    }
                }
                5 -> {
                    Text("Volume", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) { VolumeControl() }
                }
                else -> Column(Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
                    Text("Equalizer", Modifier.padding(horizontal = 8.dp, vertical = 8.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    EqualizerPanel(vm)
                }
            }
            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }
    }
}

@Composable
private fun QueuePanel(vm: MainViewModel, st: PlayerState, all: List<Song>) {
    val cs = MaterialTheme.colorScheme
    val byId = remember(all) { all.associateBy { it.id } }
    Text("Queue (${st.queueIds.size})", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
    LazyColumn(Modifier.heightIn(max = 480.dp)) {
        itemsIndexed(st.queueIds) { i, id ->
            val s = byId[id] ?: return@itemsIndexed
            Row(
                Modifier.fillMaxWidth().liquidClick(RoundedCornerShape(14.dp), 1f) { vm.player.playIndex(i) }.padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(s, Modifier.size(42.dp), 96, 10.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (i == st.index) cs.primary else cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = cs.onSurfaceVariant)
                }
                IconButton(onClick = { vm.player.move(i, i - 1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, null) }
                IconButton(onClick = { vm.player.move(i, i + 1) }, enabled = i < st.queueIds.size - 1) { Icon(Icons.Rounded.KeyboardArrowDown, null) }
                IconButton(onClick = { vm.player.removeAt(i) }) { Icon(Icons.Rounded.Close, null) }
            }
        }
    }
}

@Composable
private fun VinylDisc(song: Song, playing: Boolean, onBitmap: (Bitmap?) -> Unit) {
    val anim = LocalAnimations.current
    val rot = remember { Animatable(0f) }
    LaunchedEffect(playing, anim) {
        if (playing && anim) { while (true) { rot.animateTo(rot.value + 360f, tween(9000, easing = LinearEasing)) } }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = rot.value }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Color(0xFF0D0D10), radius = r)
            listOf(0.97f, 0.9f, 0.83f, 0.76f, 0.69f).forEach {
                drawCircle(Color.White.copy(alpha = 0.06f), radius = r * it, style = Stroke(1.dp.toPx()))
            }
        }
        Artwork(song, Modifier.fillMaxSize(0.62f), 600, 999.dp, onBitmap)
        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(0xFF0D0D10)))
    }
}

@Composable
fun VolumeControl() {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var v by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = v,
            onValueChange = { v = it; am.setStreamVolume(AudioManager.STREAM_MUSIC, it.roundToInt(), 0) },
            valueRange = 0f..max.toFloat(), modifier = Modifier.weight(1f).padding(start = 8.dp)
        )
    }
}

@Composable
fun MiniPlayer(song: Song, st: PlayerState, vm: MainViewModel, nav: Nav) {
    val cs = MaterialTheme.colorScheme
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(st.mediaId) { while (true) { pos = vm.player.position(); delay(500L) } }
    val prog = (pos.toFloat() / maxOf(1L, song.durationMs)).coerceIn(0f, 1f)
    var dx by remember { mutableFloatStateOf(0f) }
    Column(
        Modifier.padding(horizontal = 24.dp, vertical = 3.dp)
            .frostedGlass(RoundedCornerShape(24.dp))
            .clickable { nav.openPlayer() }
            .pointerInput(song.id) { detectVerticalDragGestures { _, d -> if (d < -20f) nav.openPlayer() } }
            .pointerInput(song.id) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (dx > 120f) vm.player.previous() else if (dx < -120f) vm.player.next(); dx = 0f },
                    onDragCancel = { dx = 0f }
                ) { _, d -> dx += d }
            }
    ) {
        Row(Modifier.padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(song, Modifier.size(40.dp), 128, 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
            EqBars(st.isPlaying, cs.primary)
            IconButton(onClick = { vm.player.toggle() }, modifier = Modifier.size(44.dp)) {
                Icon(if (st.playWhenReady) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(32.dp))
            }
            IconButton(onClick = { vm.player.next() }, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.SkipNext, null, Modifier.size(32.dp)) }
        }
        LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth().height(2.dp), color = cs.primary, trackColor = Color.Transparent)
    }
}
