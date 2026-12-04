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
import android.os.Build
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.abs

val LocalBottomPad = compositionLocalOf { 0.dp }

val GlassBorderBrush: Brush
    get() = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.25f)))

/** Loads (and caches) the artwork bitmap of a song. */
@Composable
fun rememberArt(song: Song?, px: Int): Bitmap? {
    val ctx = LocalContext.current
    val show = LocalShowArt.current
    val bmp by produceState<Bitmap?>(null, song?.id, px, show) {
        if (song == null || !show) { value = null; return@produceState }
        val key = song.id * 10000 + px
        val hit = ArtCache.cache.get(key)
        if (hit != null) { value = hit; return@produceState }
        value = withContext(Dispatchers.IO) {
            try {
                ctx.contentResolver.loadThumbnail(song.uri, android.util.Size(px, px), null)
                    .also { ArtCache.cache.put(key, it) }
            } catch (e: Exception) { null }
        }
    }
    return bmp
}

@Composable
fun sheetColor(): Color = if (LocalDark.current) Color(0xF2101019) else Color(0xF5F7F5FF)

/** Frosted-glass look: translucent white gradient + bright rim light. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(22.dp), strength: Float = 1f): Modifier = composed {
    val dark = LocalDark.current
    val top = if (dark) 0.14f else 0.70f
    val bottom = if (dark) 0.05f else 0.40f
    val rim1 = if (dark) 0.50f else 0.95f
    val rim2 = if (dark) 0.05f else 0.25f
    val rim3 = if (dark) 0.22f else 0.60f
    this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = (top * strength).coerceAtMost(0.95f)),
                    Color.White.copy(alpha = (bottom * strength).coerceAtMost(0.95f))
                )
            )
        )
        .border(
            1.dp,
            Brush.linearGradient(listOf(Color.White.copy(alpha = rim1), Color.White.copy(alpha = rim2), Color.White.copy(alpha = rim3))),
            shape
        )
}

/** The recorded app content (background + screens) that the floating bars blur behind themselves. */
val LocalBackdrop = compositionLocalOf<GraphicsLayer?> { null }

/**
 * Real frosted glass for the floating bars: blurs whatever is behind the bar (Android 12+),
 * then adds a tint so text stays readable. On Android 10/11 (no RenderEffect) it falls back to a stronger tint.
 */
fun Modifier.frostedGlass(shape: Shape = RoundedCornerShape(22.dp), radius: Dp = 28.dp): Modifier = composed {
    val dark = LocalDark.current
    val source = LocalBackdrop.current
    val blurLayer = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val blurPx = with(LocalDensity.current) { radius.toPx() }
    val canBlur = source != null && Build.VERSION.SDK_INT >= 31
    val tint = if (dark) Color(0xFF0B0B14).copy(alpha = if (canBlur) 0.50f else 0.86f)
               else Color.White.copy(alpha = if (canBlur) 0.55f else 0.90f)
    val rim1 = if (dark) 0.50f else 0.95f
    val rim2 = if (dark) 0.05f else 0.25f
    val rim3 = if (dark) 0.22f else 0.60f
    this
        .clip(shape)
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawBehind {
            if (canBlur && source != null) {
                blurLayer.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                blurLayer.record { translate(-origin.x, -origin.y) { drawLayer(source) } }
                drawLayer(blurLayer)
            }
            drawRect(tint)
        }
        .border(
            1.dp,
            Brush.linearGradient(listOf(Color.White.copy(alpha = rim1), Color.White.copy(alpha = rim2), Color.White.copy(alpha = rim3))),
            shape
        )
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    strength: Float = 1f,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.glass(shape, strength), content = content)
}

/** Full-screen backdrop: blurred artwork of the current song + soft moving colour glow. */
@Composable
fun GlassBackground(song: Song?, modifier: Modifier = Modifier, artAlpha: Float = 0.5f) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalDark.current
    val anim = LocalAnimations.current
    val bmp = rememberArt(song, 48)
    // a tiny 12x12 copy stretched over the screen = a smooth colour wash (no sharp artwork shapes)
    val small = remember(bmp) {
        bmp?.let { try { Bitmap.createScaledBitmap(it.copy(Bitmap.Config.ARGB_8888, false), 12, 12, true) } catch (e: Throwable) { null } }
    }
    val accent = Color(0xFF8E8CFF)
    val t = rememberInfiniteTransition(label = "aurora")
    val drift by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift"
    )
    val d = if (anim) drift else 0.5f

    Box(modifier.fillMaxSize().background(cs.background)) {
        Crossfade(targetState = small, animationSpec = tween(if (anim) 700 else 0), label = "bgart") { b ->
            if (b != null) {
                Image(
                    b.asImageBitmap(), null, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop, alpha = artAlpha, filterQuality = FilterQuality.High
                )
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val a = if (dark) 0.40f else 0.30f
            drawRect(
                Brush.radialGradient(
                    listOf(accent.copy(alpha = a), Color.Transparent),
                    center = Offset(w * (0.1f + 0.35f * d), h * 0.15f), radius = w * 1.0f
                )
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0xFF38BDF8).copy(alpha = a * 0.7f), Color.Transparent),
                    center = Offset(w * (0.95f - 0.35f * d), h * 0.75f), radius = w * 0.95f
                )
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0xFFEC4899).copy(alpha = a * 0.45f), Color.Transparent),
                    center = Offset(w * 0.2f, h * (0.95f - 0.2f * d)), radius = w * 0.8f
                )
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                if (dark) Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.55f)))
                else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.45f)))
            )
        )
    }
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    boxSize: Dp = 44.dp
) {
    Box(
        modifier.size(boxSize).liquidClick(CircleShape, 0.86f, onClick).glass(CircleShape, 1f),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(boxSize * 0.5f)) }
}

/** Glass switch with an explicit ON / OFF indicator (icon in the thumb + text in the track). */
@Composable
fun GlassSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val acc = LocalAccent.current
    val onAcc = LocalOnAccent.current
    val anim = LocalAnimations.current
    val pos by animateFloatAsState(
        if (checked) 1f else 0f,
        if (anim) spring<Float>(dampingRatio = 0.5f, stiffness = 400f) else snap<Float>(), label = "sw"
    )
    val track by animateColorAsState(
        if (checked) acc else cs.onSurface.copy(alpha = 0.10f),
        tween(if (anim) 220 else 0), label = "swc"
    )
    Box(
        modifier.width(66.dp).height(34.dp).clip(CircleShape).background(track)
            .border(1.dp, cs.onSurface.copy(alpha = if (checked) 0.45f else 0.28f), CircleShape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
    ) {
        Text(
            if (checked) "ON" else "OFF",
            fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
            color = if (checked) onAcc else cs.onSurface.copy(alpha = 0.60f),
            modifier = Modifier.align(if (checked) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 10.dp)
        )
        Box(
            Modifier.padding(3.dp).offset(x = 32.dp * pos).size(28.dp).clip(CircleShape)
                .background(if (checked) onAcc else cs.onSurface.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (checked) Icons.Rounded.Check else Icons.Rounded.Close, null,
                Modifier.size(16.dp), tint = if (checked) acc else cs.background
            )
        }
    }
}

/** Icon button for on/off features (shuffle, repeat) with a visible ON / OFF label underneath. */
@Composable
fun ToggleIcon(on: Boolean, icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.liquidClick(RoundedCornerShape(16.dp), 0.88f, onClick).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(26.dp).padding(top = 2.dp), tint = if (on) cs.primary else cs.onSurface.copy(alpha = 0.65f))
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(if (on) cs.primary.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 7.dp, vertical = 1.dp)
        ) {
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = if (on) cs.primary else cs.onSurface.copy(alpha = 0.55f))
        }
    }
}

class NavItem(val icon: ImageVector, val label: String)

@Composable
fun GlassNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val acc = LocalAccent.current
    val onAcc = LocalOnAccent.current
    val anim = LocalAnimations.current
    val pill = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().frostedGlass(RoundedCornerShape(28.dp)).padding(5.dp)) {
            val itemW = maxWidth / items.size
            val target = itemW * selected
            // the highlight slides like a drop of liquid: it springs to the new tab and stretches while it travels
            val x by animateDpAsState(
                target,
                if (anim) spring<Dp>(dampingRatio = 0.55f, stiffness = 260f) else snap<Dp>(), label = "navx"
            )
            val travel = if (anim) (abs((x - target).value) / itemW.value).coerceIn(0f, 1f) else 0f
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier.offset(x = x).width(itemW).fillMaxHeight()
                        .graphicsLayer { scaleX = 1f + 0.35f * travel; scaleY = 1f - 0.12f * travel }
                        .clip(pill).background(acc)
                        .border(1.dp, cs.onSurface.copy(alpha = 0.40f), pill)
                )
            }
            Row(Modifier.fillMaxWidth()) {
                items.forEachIndexed { i, item ->
                    val sel = i == selected
                    val tint by animateColorAsState(if (sel) onAcc else cs.onSurfaceVariant, tween(if (anim) 260 else 0), label = "navt")
                    val pop by animateFloatAsState(
                        if (sel) 1.14f else 1f,
                        if (anim) spring<Float>(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow) else snap<Float>(), label = "navp"
                    )
                    Column(
                        Modifier.weight(1f).liquidClick(pill, 0.9f) { onSelect(i) }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(item.icon, null, tint = tint, modifier = Modifier.size(28.dp).graphicsLayer { scaleX = pop; scaleY = pop })
                        Text(item.label, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, color = tint)
                    }
                }
            }
        }
    }
}

@Composable
fun glassChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
    labelColor = MaterialTheme.colorScheme.onSurface,
    selectedContainerColor = LocalAccent.current,
    selectedLabelColor = LocalOnAccent.current,
    selectedLeadingIconColor = LocalOnAccent.current
)

@Composable
fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White.copy(alpha = 0.10f),
    unfocusedContainerColor = Color.White.copy(alpha = 0.07f),
    focusedBorderColor = Color.White.copy(alpha = 0.55f),
    unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
)
