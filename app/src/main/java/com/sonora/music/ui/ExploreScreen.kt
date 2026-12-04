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

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll

private val sortOptions = listOf(
    "title" to "Title", "artist" to "Artist", "album" to "Album",
    "added" to "Date added", "duration" to "Duration", "plays" to "Most played"
)
private val formatOptions = listOf("MP3", "FLAC", "WAV", "AAC", "M4A", "OGG", "OPUS", "WMA")

@Composable
fun ExploreScreen(vm: MainViewModel, nav: Nav, tab: Int, onTab: (Int) -> Unit) {
    val songs by vm.visible.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val artists by vm.artists.collectAsStateWithLifecycle()
    val genres by vm.genres.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val st by vm.player.state.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme

    var sortMenu by remember { mutableStateOf(false) }
    var filterDlg by remember { mutableStateOf(false) }
    val filterActive = settings.formats.isNotEmpty() || settings.minDurationSec > 0

    val labels = listOf(
        stringResource(R.string.t_songs), stringResource(R.string.t_albums), stringResource(R.string.t_artists),
        stringResource(R.string.t_genres), stringResource(R.string.t_folders)
    )
    val shownSongs = songs
    fun List<Group>.f() = this

    // Swipe left / right to move between Songs · Albums · Artists · Genres · Folders
    val pager = rememberPagerState(initialPage = tab.coerceIn(0, labels.size - 1), pageCount = { labels.size })
    val currentTab by rememberUpdatedState(tab)
    LaunchedEffect(tab) { if (pager.currentPage != tab) pager.animateScrollToPage(tab.coerceIn(0, labels.size - 1)) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { if (it != currentTab) onTab(it) }
    }

    // Scrolling down folds the search bar into a search icon; scrolling up brings it back.
    val collapsedState = remember { mutableStateOf(false) }
    val collapsed = collapsedState.value
    val nested = remember {
        object : NestedScrollConnection {
            var acc = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy == 0f) return Offset.Zero
                if ((dy < 0f) != (acc < 0f)) acc = 0f
                acc += dy
                if (acc < -70f) collapsedState.value = true else if (acc > 70f) collapsedState.value = false
                return Offset.Zero
            }
        }
    }
    val anim = LocalAnimations.current

    Column(Modifier.fillMaxSize().nestedScroll(nested)) {
        // header: app icon + name are always visible
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(42.dp).glass(RoundedCornerShape(14.dp), 1.2f), contentAlignment = Alignment.Center) { DLogo(30.dp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("DMusic", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(stringResource(R.string.nav_explore), fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1)
            }
            AnimatedVisibility(
                visible = collapsed,
                enter = fadeIn(tween(if (anim) 220 else 0)) + expandHorizontally(spring(dampingRatio = 0.6f, stiffness = 380f)),
                exit = fadeOut(tween(if (anim) 150 else 0)) + shrinkHorizontally()
            ) {
                Row {
                    GlassIconButton(Icons.Rounded.Search, nav.openSearch, boxSize = 42.dp)
                    Spacer(Modifier.width(8.dp))
                }
            }
            Box {
                GlassIconButton(Icons.Rounded.Sort, { sortMenu = true }, boxSize = 42.dp)
                LucidDropdown(expanded = sortMenu, onDismiss = { sortMenu = false }) {
                    sortOptions.forEach { (k, l) ->
                        DropdownMenuItem(
                            text = {
                                Text(l + if (settings.sortKey == k) (if (settings.sortAsc) "  ↑" else "  ↓") else "",
                                    color = if (settings.sortKey == k) cs.primary else cs.onSurface)
                            },
                            onClick = {
                                if (settings.sortKey == k) vm.set(K.sortAsc, !settings.sortAsc) else vm.set(K.sortKey, k)
                                sortMenu = false
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            GlassIconButton(
                Icons.Rounded.FilterList, { filterDlg = true }, boxSize = 42.dp,
                tint = if (filterActive) cs.primary else cs.onSurface
            )
        }
        AnimatedVisibility(
            visible = !collapsed,
            enter = fadeIn(tween(if (anim) 220 else 0)) + expandVertically(spring(dampingRatio = 0.7f, stiffness = 400f)),
            exit = fadeOut(tween(if (anim) 150 else 0)) + shrinkVertically()
        ) {
            Column {
                SearchPill(nav.openSearch)
                Spacer(Modifier.height(10.dp))
            }
        }
        Chips(labels, pager.currentPage, onTab)
        Spacer(Modifier.height(6.dp))

        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
            when (page) {
                0 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomPad.current)) {
                    if (shownSongs.isEmpty()) item { EmptyState(stringResource(R.string.empty_songs)) }
                    songItems(shownSongs, st, nav) { vm.player.play(shownSongs, it) }
                }
                1 -> {
                    val list = albums.f()
                    LazyVerticalGrid(
                        GridCells.Fixed(2), Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalBottomPad.current),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        gridItems(list, key = { it.key }) { g ->
                            Column(
                                Modifier.liquidClick(RoundedCornerShape(22.dp), 0.95f) { nav.openDetail(Detail("album", g.key, g.title)) }
                                    .glass(RoundedCornerShape(22.dp), 0.9f).padding(8.dp)
                            ) {
                                Artwork(g.songs.first(), Modifier.fillMaxWidth().aspectRatio(1f), 400, 16.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text(g.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
                2 -> GroupList(artists.f(), true) { nav.openDetail(Detail("artist", it.key, it.title)) }
                3 -> GroupList(genres.f(), false) { nav.openDetail(Detail("genre", it.key, it.title)) }
                else -> GroupList(folders.f(), false) { nav.openDetail(Detail("folder", it.key, it.title)) }
            }
        }
    }
    if (filterDlg) FilterDialog(vm, settings) { filterDlg = false }
}

@Composable
private fun GroupList(list: List<Group>, round: Boolean, onClick: (Group) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomPad.current)) {
        if (list.isEmpty()) item { EmptyState("Nothing here yet") }
        items(list, key = { it.key }) { g -> GroupRow(g, round) { onClick(g) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterDialog(vm: MainViewModel, s: Settings, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = lucidColor(),
        title = { Text("Filter songs") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = { vm.resetFilters() }) { Text("Reset") } },
        text = {
            Column {
                Text("Format", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    formatOptions.forEach { f ->
                        val on = f in s.formats
                        FilterChip(
                            selected = on, onClick = { vm.toggleFormat(f) }, label = { Text(f) },
                            colors = glassChipColors(),
                            leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Minimum length", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(0, 30, 60, 120, 180).forEach { sec ->
                        val on = s.minDurationSec == sec
                        FilterChip(
                            selected = on,
                            onClick = { vm.set(K.minDuration, sec) },
                            colors = glassChipColors(),
                            leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null,
                            label = { Text(if (sec == 0) "Any" else if (sec < 60) "${sec}s" else "${sec / 60} min") }
                        )
                    }
                }
            }
        }
    )
}

/** Looks like a search field, but opens the pop-up search (blurred background) when tapped. */
@Composable
private fun SearchPill(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp)
            .liquidClick(shape, 0.97f, onClick).glass(shape, 1f).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.search_hint), color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
