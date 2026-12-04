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

@Composable
fun DetailScreen(vm: MainViewModel, nav: Nav, d: Detail, onBack: () -> Unit) {
    val all by vm.visible.collectAsStateWithLifecycle()
    val pls by vm.playlists.collectAsStateWithLifecycle()
    val st by vm.player.state.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    val songs = remember(all, pls, d) { vm.songsFor(d, all, pls) }
    val playlistId = if (d.kind == "playlist") d.key.toLongOrNull() else null
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(8.dp))
            GlassIconButton(Icons.Rounded.ArrowBack, onBack, boxSize = 42.dp)
            Spacer(Modifier.width(12.dp))
            Text(d.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (d.kind == "playlist" || d.kind == "folder") {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, null) }
                    LucidDropdown(expanded = menu, onDismiss = { menu = false }) {
                        if (d.kind == "playlist") {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; rename = true })
                            DropdownMenuItem(text = { Text("Delete playlist") }, onClick = {
                                menu = false; playlistId?.let { vm.deletePlaylist(it) }; onBack()
                            })
                        } else {
                            DropdownMenuItem(text = { Text("Hide folder") }, onClick = {
                                menu = false; vm.hideFolder(d.key); onBack()
                            })
                        }
                    }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomPad.current)) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Artwork(songs.firstOrNull(), Modifier.size(170.dp), 512, if (d.kind == "artist") 85.dp else 24.dp)
                    Spacer(Modifier.height(12.dp))
                    Text("${songs.size} tracks • ${fmtLong(songs.sumOf { it.durationMs })}", color = cs.onSurfaceVariant, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { vm.player.play(songs, 0, false) }, enabled = songs.isNotEmpty(), shape = RoundedCornerShape(50)) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Play")
                        }
                        FilledTonalButton(onClick = { vm.player.shuffleAll(songs) }, enabled = songs.isNotEmpty(), shape = RoundedCornerShape(50)) {
                            Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(4.dp)); Text("Shuffle")
                        }
                    }
                }
            }
            if (songs.isEmpty()) item { EmptyState("Nothing here yet") }
            songItems(songs, st, nav, playlistId) { vm.player.play(songs, it) }
        }
    }
    if (rename && playlistId != null) NameDialog("Rename playlist", d.title, { vm.renamePlaylist(playlistId, it) }) { rename = false }
}
