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
import androidx.compose.ui.res.stringResource

@Composable
fun LibraryScreen(vm: MainViewModel, nav: Nav, tab: Int, onTab: (Int) -> Unit) {
    val songs by vm.visible.collectAsStateWithLifecycle()
    val pls by vm.playlists.collectAsStateWithLifecycle()
    val hidden by vm.hiddenFolderList.collectAsStateWithLifecycle()
    val st by vm.player.state.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    var newDlg by remember { mutableStateOf(false) }

    val labels = listOf(
        stringResource(R.string.t_playlists), stringResource(R.string.t_favorites),
        stringResource(R.string.recently_played), stringResource(R.string.recently_added),
        stringResource(R.string.most_played), stringResource(R.string.t_hidden)
    )
    val kinds = listOf("", "favorites", "recent", "added", "most")

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.nav_library))
        Chips(labels, tab, onTab)
        Spacer(Modifier.height(8.dp))
        when (tab) {
            0 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomPad.current)) {
                item {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(48.dp)
                            .liquidClick(RoundedCornerShape(18.dp), 0.96f) { newDlg = true }
                            .glass(RoundedCornerShape(18.dp), 1.0f),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.new_playlist), fontWeight = FontWeight.Medium)
                    }
                }
                item {
                    LibraryEntry(Icons.Rounded.Favorite, stringResource(R.string.t_favorites), "${songs.count { it.favorite }} songs") {
                        nav.openDetail(Detail("favorites", "", "Favorites"))
                    }
                }
                items(pls, key = { it.id }) { p ->
                    var menu by remember { mutableStateOf(false) }
                    var rename by remember { mutableStateOf(false) }
                    val first = remember(p, songs) { songs.firstOrNull { it.id in p.songIds } }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                            .liquidClick(RoundedCornerShape(20.dp), 0.97f) { nav.openDetail(Detail("playlist", p.id.toString(), p.name)) }
                            .glass(RoundedCornerShape(20.dp), 0.8f)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Artwork(first, Modifier.size(56.dp), 160, 12.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text("${p.songIds.size} tracks", fontSize = 12.sp, color = cs.onSurfaceVariant)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, null, tint = cs.onSurfaceVariant) }
                            LucidDropdown(expanded = menu, onDismiss = { menu = false }) {
                                DropdownMenuItem(text = { Text("Play") }, onClick = {
                                    menu = false
                                    val byId = songs.associateBy { it.id }
                                    vm.player.play(p.songIds.mapNotNull { byId[it] })
                                })
                                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; rename = true })
                                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; vm.deletePlaylist(p.id) })
                            }
                        }
                    }
                    if (rename) NameDialog("Rename playlist", p.name, { vm.renamePlaylist(p.id, it) }) { rename = false }
                }
            }
            5 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomPad.current)) {
                if (hidden.isEmpty()) item { EmptyState("No hidden folders.\nHide a folder from a song's menu.") }
                items(hidden, key = { it }) { f ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, null, tint = cs.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(folderName(f), fontWeight = FontWeight.SemiBold)
                            Text(f.ifBlank { "/" }, fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { vm.unhideFolder(f) }) { Text("Unhide") }
                    }
                }
            }
            else -> {
                val d = Detail(kinds[tab], "", labels[tab])
                val list = remember(songs, pls, tab) { vm.songsFor(d, songs, pls) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomPad.current)) {
                    if (list.isEmpty()) item { EmptyState("Nothing here yet") }
                    songItems(list, st, nav) { vm.player.play(list, it) }
                }
            }
        }
    }
    if (newDlg) NameDialog("New playlist", "", { vm.createPlaylist(it) }) { newDlg = false }
}

@Composable
private fun LibraryEntry(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            .liquidClick(RoundedCornerShape(20.dp), 0.97f, onClick)
            .glass(RoundedCornerShape(20.dp), 0.8f).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(13.dp)).background(cs.primary.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = cs.primary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
    }
}
