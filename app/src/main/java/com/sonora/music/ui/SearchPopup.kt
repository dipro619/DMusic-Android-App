package com.sonora.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonora.music.R
import com.sonora.music.data.Song

/**
 * Pop-up search: the whole app behind it is blurred (frosted glass), the keyboard opens at once
 * and results (songs, albums, artists) appear as you type.
 */
@Composable
fun SearchPopup(vm: MainViewModel, nav: Nav, onDismiss: () -> Unit) {
    val songs by vm.visible.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val artists by vm.artists.collectAsStateWithLifecycle()
    val st by vm.player.state.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme

    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { focus.requestFocus() } catch (_: Exception) { } }
    BackHandler { onDismiss() }

    val foundSongs: List<Song> = remember(songs, q) {
        if (q.isEmpty()) emptyList() else songs.filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        }.take(40)
    }
    val foundAlbums = remember(albums, q) {
        if (q.isEmpty()) emptyList() else albums.filter { it.title.contains(q, true) || it.subtitle.contains(q, true) }.take(15)
    }
    val foundArtists = remember(artists, q) {
        if (q.isEmpty()) emptyList() else artists.filter { it.title.contains(q, true) }.take(15)
    }

    Box(
        Modifier.fillMaxSize()
            .frostedGlass(RectangleShape, 40.dp)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    IconButton(onClick = { if (query.isNotEmpty()) query = "" else onDismiss() }) { Icon(Icons.Rounded.Close, null) }
                },
                shape = RoundedCornerShape(50),
                colors = glassFieldColors(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).focusRequester(focus)
            )
            val nothing = q.isNotEmpty() && foundSongs.isEmpty() && foundAlbums.isEmpty() && foundArtists.isEmpty()
            if (q.isEmpty() || nothing) {
                Text(
                    if (q.isEmpty()) "Search songs, albums and artists" else "No results for \"$q\"",
                    color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 40.dp)
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (foundSongs.isNotEmpty()) {
                        item(key = "h_songs") { SectionHeader("Songs") }
                        itemsIndexed(foundSongs, key = { _, s -> "s${s.id}" }) { i, s ->
                            SongRow(s, s.id == st.mediaId, st.isPlaying, { vm.player.play(foundSongs, i) }, { nav.more(s, null) })
                        }
                    }
                    if (foundAlbums.isNotEmpty()) {
                        item(key = "h_albums") { SectionHeader("Albums") }
                        itemsIndexed(foundAlbums, key = { _, g -> "al${g.key}" }) { _, g ->
                            GroupRow(g) { nav.openDetail(Detail("album", g.key, g.title)); onDismiss() }
                        }
                    }
                    if (foundArtists.isNotEmpty()) {
                        item(key = "h_artists") { SectionHeader("Artists") }
                        itemsIndexed(foundArtists, key = { _, g -> "ar${g.key}" }) { _, g ->
                            GroupRow(g, round = true) { nav.openDetail(Detail("artist", g.key, g.title)); onDismiss() }
                        }
                    }
                }
            }
        }
    }
}
