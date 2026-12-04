package com.sonora.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.composed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sonora.music.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * "Liquid" tap feedback: a circular wave spreads from the finger while the element squishes
 * and springs back with a little overshoot. Put it BEFORE .glass()/.background() so the whole element scales.
 * The effect starts after a tiny delay so scrolling a list never makes rows flicker.
 */
fun Modifier.liquidClick(
    shape: Shape = RoundedCornerShape(16.dp),
    pressScale: Float = 0.94f,
    onClick: () -> Unit
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val radius = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    var center by remember { mutableStateOf(Offset.Zero) }
    val tap = rememberUpdatedState(onClick)
    val waveColor = MaterialTheme.colorScheme.onSurface
    val on = LocalAnimations.current

    this
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .clip(shape)
        .drawWithContent {
            drawContent()
            if (alpha.value > 0.001f) {
                val max = hypot(size.width, size.height)
                drawCircle(waveColor.copy(alpha = 0.20f * alpha.value), radius = max * radius.value, center = center)
            }
        }
        .pointerInput(on) {
            detectTapGestures(
                onPress = { offset ->
                    center = offset
                    var started = false
                    fun press() {
                        started = true
                        scope.launch { alpha.snapTo(1f); radius.snapTo(0f); radius.animateTo(1f, tween(if (on) 480 else 1, easing = FastOutSlowInEasing)) }
                        if (on) scope.launch { scale.animateTo(pressScale, spring(stiffness = Spring.StiffnessMedium)) }
                    }
                    val job = scope.launch { delay(70); press() }
                    val released = tryAwaitRelease()
                    if (released && !started) { job.cancel(); press() } else if (!released) job.cancel()
                    if (started) {
                        scope.launch { alpha.animateTo(0f, tween(320)) }
                        if (on) scope.launch { scale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow)) }
                    }
                },
                onTap = { tap.value() }
            )
        }
        .semantics(mergeDescendants = true) {
            role = Role.Button
            onClick { tap.value(); true }
        }
}

/** App logo: white in dark mode, black in light mode. */
@Composable
fun DLogo(size: Dp, modifier: Modifier = Modifier) {
    val tint = if (LocalDark.current) Color.White else Color.Black
    Image(
        painterResource(R.drawable.logo_d), contentDescription = null,
        modifier = modifier.size(size), colorFilter = ColorFilter.tint(tint)
    )
}

/** See-through glass dropdown menu. */
@Composable
fun LucidDropdown(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val dark = LocalDark.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = if (dark) Color(0xD0161622) else Color(0xE8FFFFFF),
        tonalElevation = 0.dp,
        shadowElevation = 14.dp,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(
                    (if (dark) Color.White else Color.Black).copy(alpha = 0.30f),
                    (if (dark) Color.White else Color.Black).copy(alpha = 0.06f)
                )
            )
        ),
        content = content
    )
}

/** Translucent container colour used by dialogs and sheets. */
@Composable
fun lucidColor(): Color = if (LocalDark.current) Color(0xE6121220) else Color(0xEBFFFFFF)

/** Slider whose thumb swells like a liquid drop while it is dragged. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    modifier: Modifier = Modifier
) {
    val src = remember { MutableInteractionSource() }
    val dragging by src.collectIsDraggedAsState()
    val s by animateFloatAsState(
        if (dragging) 1.55f else 1f,
        spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow), label = "thumb"
    )
    val color = MaterialTheme.colorScheme.primary
    Slider(
        value = value, onValueChange = onValueChange, modifier = modifier,
        valueRange = valueRange, steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = src,
        thumb = {
            Box(
                Modifier.size(22.dp)
                    .graphicsLayer { scaleX = s; scaleY = 1f + (s - 1f) * 0.6f }
                    .background(color, CircleShape)
            )
        }
    )
}
