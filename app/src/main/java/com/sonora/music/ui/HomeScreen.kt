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

@Composable
fun HomeScreen(vm: MainViewModel, nav: Nav) {
    val songs by vm.visible.collectAsStateWithLifecycle()
    val all by vm.allSongs.collectAsStateWithLifecycle()
    val st by vm.player.state.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme

    val recent = remember(songs) { songs.filter { it.lastPlayed > 0 }.sortedByDescending { it.lastPlayed }.take(15) }
    val added = remember(songs) { songs.sortedByDescending { it.dateAdded }.take(15) }
    val most = remember(songs) { songs.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(15) }

    // The hero card always shows the artwork of the song that is playing (or was played last).
    val featured = remember(songs, all, st.mediaId) {
        all.firstOrNull { it.id == st.mediaId }
            ?: songs.filter { it.lastPlayed > 0 }.maxByOrNull { it.lastPlayed }
            ?: songs.firstOrNull()
    }

    val sMost = stringResource(R.string.most_played)
    val sRecent = stringResource(R.string.recently_played)
    val sAdded = stringResource(R.string.recently_added)
    val sAll = stringResource(R.string.see_all)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp + LocalBottomPad.current)) {
        item {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(42.dp).glass(RoundedCornerShape(14.dp), 1.2f), contentAlignment = Alignment.Center) {
                    DLogo(30.dp)
                }
                Spacer(Modifier.width(10.dp))
                Text("DMusic", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                Spacer(Modifier.weight(1f))
                GlassIconButton(Icons.Rounded.Search, nav.openSearch, boxSize = 42.dp)
                Spacer(Modifier.width(8.dp))
                if (scanning) {
                    Box(Modifier.size(42.dp).glass(CircleShape, 1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                } else {
                    GlassIconButton(Icons.Rounded.Refresh, { vm.scan() }, boxSize = 42.dp)
                }
            }
        }
        item {
            val shape = RoundedCornerShape(30.dp)
            Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(210.dp).clip(shape)) {
                // background picture = artwork of the current song
                Crossfade(targetState = featured, animationSpec = tween(700), label = "hero") { s ->
                    Artwork(s, Modifier.fillMaxSize(), 800, 0.dp)
                }
                Box(
                    Modifier.matchParentSize().background(
                        Brush.horizontalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.40f), Color.Black.copy(alpha = 0.05f))
                        )
                    )
                )
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)))
                    )
                )
                Box(Modifier.matchParentSize().border(1.dp, GlassBorderBrush, shape))
                Column(Modifier.padding(22.dp).align(Alignment.CenterStart)) {
                    Text(
                        stringResource(R.string.hero_title), color = Color.White, fontSize = 26.sp,
                        fontWeight = FontWeight.Bold, lineHeight = 30.sp, modifier = Modifier.fillMaxWidth(0.68f)
                    )
                    if (featured != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${featured.title} • ${featured.artist}", color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(0.68f)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = { vm.player.shuffleAll(songs) }, shape = RoundedCornerShape(50)) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.listen_now))
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                QuickTile(Icons.Rounded.MusicNote, stringResource(R.string.t_songs)) { nav.goExplore(0) }
                QuickTile(Icons.Rounded.Album, stringResource(R.string.t_albums)) { nav.goExplore(1) }
                QuickTile(Icons.Rounded.Person, stringResource(R.string.t_artists)) { nav.goExplore(2) }
                QuickTile(Icons.Rounded.Folder, stringResource(R.string.t_folders)) { nav.goExplore(4) }
            }
        }
        if (songs.isEmpty()) {
            item { EmptyState(stringResource(R.string.empty_songs), stringResource(R.string.scan_now)) { vm.scan() } }
        } else {
            if (most.isNotEmpty()) homeSection(sMost, sAll, most, vm) { nav.openDetail(Detail("most", "", sMost)) }
            if (recent.isNotEmpty()) homeSection(sRecent, sAll, recent, vm) { nav.openDetail(Detail("recent", "", sRecent)) }
            homeSection(sAdded, sAll, added, vm) { nav.openDetail(Detail("added", "", sAdded)) }
        }
    }
}

private fun LazyListScope.homeSection(title: String, action: String, list: List<Song>, vm: MainViewModel, onAll: () -> Unit) {
    item { SectionHeader(title, action, onAll) }
    item {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(list) { i, s -> SongCard(s) { vm.player.play(list, i) } }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(76.dp).liquidClick(RoundedCornerShape(16.dp), 0.9f, onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).glass(RoundedCornerShape(20.dp), 1.1f), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = cs.primary)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
