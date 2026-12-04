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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongSheet(song: Song, playlistId: Long?, vm: MainViewModel, onDismiss: () -> Unit, onPlaylist: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),   // swipe down anywhere on the sheet to close it
        containerColor = lucidColor(),
        scrimColor = Color.Black.copy(alpha = 0.35f)
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(song, Modifier.size(56.dp), 128, 12.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                Text("${song.artist} • ${song.album}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp, color = cs.onSurfaceVariant)
                Text("${fmt(song.durationMs)} • ${folderName(song.folder)}", maxLines = 1,
                    overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = cs.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = cs.outline.copy(alpha = 0.4f))
        SheetItem(Icons.Rounded.SkipNext, "Play next") { vm.player.playNext(song); onDismiss() }
        SheetItem(Icons.Rounded.QueueMusic, "Add to queue") { vm.player.addToQueue(song); onDismiss() }
        SheetItem(Icons.Rounded.PlaylistAdd, "Add to playlist") { onPlaylist() }
        SheetItem(
            if (song.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (song.favorite) "Remove from favorites" else "Add to favorites"
        ) { vm.toggleFavorite(song); onDismiss() }
        if (playlistId != null) {
            SheetItem(Icons.Rounded.Delete, "Remove from this playlist") {
                vm.removeFromPlaylist(playlistId, song); onDismiss()
            }
        }
        SheetItem(Icons.Rounded.VisibilityOff, "Hide folder \"${folderName(song.folder)}\"") {
            vm.hideFolder(song.folder); onDismiss()
        }
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}

@Composable
fun SheetItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().liquidClick(RoundedCornerShape(14.dp), 1f, onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(18.dp))
        Text(label, fontSize = 15.sp)
    }
}

@Composable
fun PlaylistPicker(song: Song, vm: MainViewModel, onDismiss: () -> Unit) {
    val pls by vm.playlists.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = lucidColor(),
        title = { Text("Add to playlist") },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) { vm.createPlaylist(name, song); onDismiss() }
            }) { Text("Create & add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column {
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(pls, key = { it.id }) { p ->
                        Row(
                            Modifier.fillMaxWidth().liquidClick(RoundedCornerShape(14.dp), 1f) { vm.addToPlaylist(p.id, song); onDismiss() }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    name, { name = it }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = glassFieldColors(),
                    label = { Text("New playlist name") }, modifier = Modifier.fillMaxWidth()
                )
            }
        }
    )
}

@Composable
fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = lucidColor(),
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onConfirm(name); onDismiss() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
