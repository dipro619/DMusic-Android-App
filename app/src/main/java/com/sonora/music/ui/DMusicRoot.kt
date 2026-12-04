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

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.layer.drawLayer

private fun audioPermission() =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun DMusicRoot(vm: MainViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    DMusicTheme(settings) {
        Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
            PermissionGate(vm) { MainScaffold(vm) }
        }
    }
}

@Composable
private fun PermissionGate(vm: MainViewModel, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    fun has() = ContextCompat.checkSelfPermission(ctx, audioPermission()) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(has()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = has()
        if (granted) vm.scan()
    }
    LaunchedEffect(Unit) { if (granted) vm.scan() }

    if (granted) {
        content()
    } else {
        Box(Modifier.fillMaxSize()) {
            GlassBackground(null)
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier.size(104.dp).glass(RoundedCornerShape(32.dp), 1.4f),
                    contentAlignment = Alignment.Center
                ) { DLogo(72.dp) }
                Spacer(Modifier.height(24.dp))
                Text(stringResource(R.string.perm_title), fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.perm_body), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(28.dp))
                Button(
                    onClick = {
                        val perms = buildList {
                            add(audioPermission())
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        launcher.launch(perms.toTypedArray())
                    },
                    shape = RoundedCornerShape(50)
                ) { Text(stringResource(R.string.grant)) }
            }
        }
    }
}

@Composable
private fun MainScaffold(vm: MainViewModel) {
    val st by vm.player.state.collectAsStateWithLifecycle()
    val all by vm.allSongs.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var exploreTab by rememberSaveable { mutableIntStateOf(0) }
    var libTab by rememberSaveable { mutableIntStateOf(0) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    val stack = remember { mutableStateListOf<Detail>() }
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    var sheetPlaylist by remember { mutableStateOf<Long?>(null) }
    var plSong by remember { mutableStateOf<Song?>(null) }

    var showSearch by rememberSaveable { mutableStateOf(false) }

    val current = remember(all, st.mediaId) { all.firstOrNull { it.id == st.mediaId } }
    // Background artwork: the playing song, otherwise the last played one, so album art is on every screen.
    // (When "Show album art" is switched off, rememberArt() returns nothing and no artwork is drawn anywhere.)
    val bgSong = current ?: remember(all) { all.filter { it.lastPlayed > 0 }.maxByOrNull { it.lastPlayed } ?: all.firstOrNull() }
    val nav = remember {
        Nav(
            openDetail = { stack.add(it) },
            more = { s, pid -> sheetSong = s; sheetPlaylist = pid },
            openPlayer = { showPlayer = true },
            goExplore = { stack.clear(); tab = 1; exploreTab = it },
            goLibrary = { stack.clear(); tab = 2; libTab = it },
            openSearch = { showSearch = true }
        )
    }

    BackHandler(enabled = showPlayer) { showPlayer = false }
    BackHandler(enabled = !showPlayer && stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }

    var bottomPad by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    val backdrop = rememberGraphicsLayer()
    val bg = MaterialTheme.colorScheme.background

    Box(Modifier.fillMaxSize()) {
        // everything the bars should blur is recorded into `backdrop` while still being drawn normally
        Box(
            Modifier.fillMaxSize().drawWithContent {
                backdrop.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop)
            }
        ) {
            GlassBackground(bgSong)
            // screens fill the whole window; the mini player + nav bar float over them
            CompositionLocalProvider(LocalBottomPad provides bottomPad) {
                // screens cross-fade with a soft "liquid" swell when you change tab or open a page
                val animOn = LocalAnimations.current
                AnimatedContent(
                    targetState = ScreenKey(if (stack.isNotEmpty()) -1 else tab, stack.lastOrNull()),
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        if (animOn) {
                            (fadeIn(tween(320)) + scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.7f, stiffness = 300f))) togetherWith
                                (fadeOut(tween(160)) + scaleOut(targetScale = 1.04f, animationSpec = tween(200)))
                        } else EnterTransition.None togetherWith ExitTransition.None
                    },
                    label = "screen"
                ) { k ->
                    val d = k.detail
                    if (d != null) {
                        DetailScreen(vm, nav, d) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
                    } else when (k.tab) {
                        0 -> HomeScreen(vm, nav)
                        1 -> ExploreScreen(vm, nav, exploreTab) { exploreTab = it }
                        2 -> LibraryScreen(vm, nav, libTab) { libTab = it }
                        else -> SettingsScreen(vm)
                    }
                }
            }
            // smooth gradient rising from the navigation bar side
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomPad + 110.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to bg.copy(alpha = 0.35f),
                            1f to bg.copy(alpha = 0.92f)
                        )
                    )
            )
        }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { bottomPad = with(density) { it.height.toDp() } }
            ) {
                if (current != null) MiniPlayer(current, st, vm, nav)
                GlassNavBar(
                    items = listOf(
                        NavItem(Icons.Rounded.Home, stringResource(R.string.nav_home)),
                        NavItem(Icons.Rounded.Explore, stringResource(R.string.nav_explore)),
                        NavItem(Icons.Rounded.LibraryMusic, stringResource(R.string.nav_library)),
                        NavItem(Icons.Rounded.Settings, stringResource(R.string.nav_settings))
                    ),
                    selected = tab,
                    onSelect = { stack.clear(); tab = it }
                )
            }
        }

        // pop-up search: the app behind it is blurred
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            AnimatedVisibility(
                visible = showSearch,
                enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.7f, stiffness = 400f)),
                exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.97f, animationSpec = tween(160))
            ) {
                SearchPopup(vm, nav) { showSearch = false }
            }
        }

        AnimatedVisibility(visible = showPlayer, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            PlayerScreen(vm, current, st) { showPlayer = false }
        }

        sheetSong?.let { s ->
            SongSheet(s, sheetPlaylist, vm, onDismiss = { sheetSong = null }, onPlaylist = { plSong = s; sheetSong = null })
        }
        plSong?.let { PlaylistPicker(it, vm) { plSong = null } }
    }
}

private data class ScreenKey(val tab: Int, val detail: Detail?)
