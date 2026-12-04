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

import android.util.LruCache
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.geometry.CornerRadius

object ArtCache { val cache = LruCache<Long, Bitmap>(80) }

@Stable
class Nav(
    val openDetail: (Detail) -> Unit,
    val more: (Song, Long?) -> Unit,
    val openPlayer: () -> Unit,
    val goExplore: (Int) -> Unit,
    val goLibrary: (Int) -> Unit,
    val openSearch: () -> Unit = {}
)

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

fun fmtLong(ms: Long): String {
    val m = ms / 60000
    return if (m >= 60) "${m / 60} hr ${m % 60} min" else "$m min"
}

@Composable
fun Artwork(
    song: Song?,
    modifier: Modifier = Modifier,
    px: Int = 256,
    corner: Dp = 14.dp,
    onBitmap: ((Bitmap?) -> Unit)? = null
) {
    val bmp = rememberArt(song, px)
    LaunchedEffect(bmp) { onBitmap?.invoke(bmp) }
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(Color(0xFF4A4A5C), Color(0xFF1B1B2E)))),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.fillMaxSize(0.4f))
    }
}

@Composable
fun EqBars(playing: Boolean, color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    val anim = LocalAnimations.current
    val t = rememberInfiniteTransition(label = "eq")
    val hs = (0 until 4).map { i ->
        t.animateFloat(
            0.2f, 1f,
            infiniteRepeatable(tween(380 + i * 130, easing = LinearEasing), RepeatMode.Reverse),
            label = "bar$i"
        )
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        hs.forEach { h ->
            Box(
                Modifier.width(3.dp)
                    .fillMaxHeight(if (playing && anim) h.value else 0.3f)
                    .background(color, RoundedCornerShape(2.dp))
            )
        }
    }
}

/** Waveform-style seek bar (bars are generated from the track id). Tap or drag to seek. */
@Composable
fun Waveform(seed: Long, progress: Float, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    val bars = remember(seed) {
        val r = java.util.Random(seed)
        List(56) { 0.22f + r.nextFloat() * 0.78f }
    }
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
    var drag by remember { mutableStateOf<Float?>(null) }
    val p = drag ?: progress
    Canvas(
        modifier
            .pointerInput(Unit) { detectTapGestures { o -> onSeek((o.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let(onSeek); drag = null },
                    onDragCancel = { drag = null }
                ) { c, _ -> drag = (c.position.x / size.width).coerceIn(0f, 1f) }
            }
    ) {
        val n = bars.size
        val slot = size.width / n
        val bw = slot * 0.6f
        bars.forEachIndexed { i, h ->
            val bh = h * size.height
            drawRoundRect(
                color = if ((i + 0.5f) / n <= p) on else off,
                topLeft = Offset(i * slot + (slot - bw) / 2, (size.height - bh) / 2),
                size = androidx.compose.ui.geometry.Size(bw, bh),
                cornerRadius = CornerRadius(bw / 2)
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) {
            Box(
                Modifier.liquidClick(RoundedCornerShape(50), 0.88f, onAction).glass(RoundedCornerShape(50), 0.8f)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) { Text(action, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
fun Chips(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val acc = LocalAccent.current
    val onAcc = LocalOnAccent.current
    val ls = rememberLazyListState()
    LaunchedEffect(selected) { ls.animateScrollToItem(selected.coerceIn(0, (labels.size - 1).coerceAtLeast(0))) }
    LazyRow(state = ls, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(labels) { i, l ->
            val sel = i == selected
            val pill = RoundedCornerShape(50)
            // the fill fades / swells in with a spring, so switching chips feels fluid
            val a by animateFloatAsState(
                if (sel) 1f else 0f,
                if (LocalAnimations.current) spring<Float>(dampingRatio = 0.6f, stiffness = 380f) else snap<Float>(), label = "chip"
            )
            Box(
                Modifier.liquidClick(pill, 0.9f) { onSelect(i) }
                    .glass(pill, 0.9f)
                    .background(acc.copy(alpha = a.coerceIn(0f, 1f)))
                    .border(1.dp, cs.onSurface.copy(alpha = 0.45f * a.coerceIn(0f, 1f)), pill)
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text(l, color = androidx.compose.ui.graphics.lerp(cs.onSurface, onAcc, a.coerceIn(0f, 1f)), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun SongRow(song: Song, current: Boolean, playing: Boolean, onClick: () -> Unit, onMore: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            .liquidClick(RoundedCornerShape(20.dp), 0.97f, onClick)
            .glass(RoundedCornerShape(20.dp), if (current) 1.6f else 0.8f)
            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Artwork(song, Modifier.size(50.dp), 128, 13.dp)
            if (current) {
                Box(
                    Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center
                ) { EqBars(playing, Color.White) }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold, color = if (current) cs.primary else cs.onSurface
            )
            Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        if (song.favorite) {
            Icon(Icons.Rounded.Favorite, null, tint = cs.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(fmt(song.durationMs), fontSize = 12.sp, color = cs.onSurfaceVariant)
        IconButton(onClick = onMore) { Icon(Icons.Rounded.MoreVert, null, tint = cs.onSurfaceVariant) }
    }
}

fun LazyListScope.songItems(
    songs: List<Song>,
    st: PlayerState,
    nav: Nav,
    playlistId: Long? = null,
    onPlay: (Int) -> Unit
) {
    itemsIndexed(songs, key = { _, s -> s.id }) { i, s ->
        SongRow(s, s.id == st.mediaId, st.isPlaying, { onPlay(i) }, { nav.more(s, playlistId) })
    }
}

@Composable
fun SongCard(song: Song, onClick: () -> Unit) {
    Column(Modifier.width(144.dp).liquidClick(RoundedCornerShape(22.dp), 0.95f, onClick).glass(RoundedCornerShape(22.dp), 0.9f).padding(8.dp)) {
        Artwork(song, Modifier.size(128.dp), 320, 16.dp)
        Spacer(Modifier.height(6.dp))
        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun GroupRow(group: Group, round: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            .liquidClick(RoundedCornerShape(20.dp), 0.97f, onClick)
            .glass(RoundedCornerShape(20.dp), 0.8f)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(group.songs.firstOrNull(), Modifier.size(54.dp), 160, if (round) 27.dp else 13.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(group.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(group.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ScreenTitle(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun EmptyState(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.MusicNote, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction, shape = RoundedCornerShape(50)) { Text(action) }
        }
    }
}
