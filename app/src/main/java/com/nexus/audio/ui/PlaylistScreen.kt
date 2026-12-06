package com.nexus.audio.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.audio.library.*
import com.nexus.audio.playback.PlaybackViewModel
import com.nexus.audio.playlist.*

@Composable fun AddPlaylistDialog(uris: List<String>, model: PlaylistViewModel, state: PlaylistState, dismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Add to playlist") }, text = {
        LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("${uris.distinct().size} track(s)", color = Muted) }
            items(state.playlists, key = { it.id }) { p ->
                TextButton(onClick = { model.add(p.id, uris); dismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text(p.name + " · " + p.uris.size)
                }
            }
            item { OutlinedTextField(value = name, onValueChange = { name = it.take(100) }, label = { Text("New playlist") }, singleLine = true) }
        }
    }, confirmButton = { TextButton(enabled = name.isNotBlank() && !state.loading, onClick = { model.create(name, uris); dismiss() }) { Text("Create & add") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Close") } })
}

@Composable fun PlaylistScreen(collection: LibraryState, state: PlaylistState, model: PlaylistViewModel, playback: PlaybackViewModel, onBack: () -> Unit) {
    val audio by playback.state.collectAsState()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf("Recent") }
    var sortOpen by remember { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var addQuery by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    val lookup = remember(collection.tracks) { collection.tracks.associateBy { it.uri } }
    val recent = remember(collection.tracks, collection.hidden) {
        Playlist(RECENT_ID, "Recently added", recentTracks(collection.tracks.filterNot { it.uri in collection.hidden }, System.currentTimeMillis()/1000).map { it.uri })
    }
    val favorites = state.playlists.firstOrNull { it.id == FAVORITES_ID } ?: Playlist(FAVORITES_ID,"Favorites")
    val custom = state.playlists.filterNot { it.id == FAVORITES_ID }
    val all = listOf(favorites, recent) + when(order) {
        "Name" -> custom.sortedBy { it.name.lowercase() }
        "Size" -> custom.sortedByDescending { it.uris.size }
        else -> custom.sortedByDescending { it.updatedAt }
    }
    val current = all.firstOrNull { it.id == selected }
    val available = current?.uris.orEmpty().mapNotNull(lookup::get)
    val visible = available.filter { t -> listOf(t.title,t.artist,t.album,t.fileName).any { it.contains(query,true) } }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { model.importPlaylist(it, collection.tracks) }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.apple.mpegurl")) { uri ->
        val p = all.firstOrNull { it.id == exportId }
        if (uri != null && p != null) model.exportPlaylist(uri,p,collection.tracks)
        exportId = null
    }
    fun back() { if (selected != null) { selected = null; query = "" } else onBack() }
    BackHandler { back() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TextButton(onClick = { back() }) { Text(if (current == null) "‹ Library" else "‹ Playlists") } }
        item { PageHeader("COLLECTION", current?.name ?: "Playlists", if (current == null) "Your favorites and personal collections" else "${current.uris.size} tracks · ${available.size} indexed") }
        state.message?.let { msg -> item {
            NexusPanel { Text(msg); TextButton(onClick = model::clearMessage) { Text("Dismiss") } }
        } }
        if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (!collection.authorized) item { Text("Allow library audio access to resolve and play saved tracks.", color = Muted) }
        item { OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (current == null) "Search playlists or tracks" else "Search playlist tracks") }, singleLine = true) }
        if (current == null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { name = ""; editing = false; naming = true }, enabled = !state.loading) { Text("New playlist") }
                    OutlinedButton(onClick = { importFile.launch(arrayOf("*/*")) }, enabled = collection.authorized && !state.loading) { Text("Import M3U") }
                }
                Box {
                    TextButton(onClick = { sortOpen = true }) { Text("Sort: $order") }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        listOf("Recent","Name","Size").forEach { value ->
                            DropdownMenuItem(text = { Text(value) }, onClick = { order = value; sortOpen = false })
                        }
                    }
                }
            }
            items(all.filter { p -> p.name.contains(query,true) || p.uris.any { uri -> lookup[uri]?.let { t -> listOf(t.title,t.artist,t.album).any { it.contains(query,true) } } == true } }, key = { it.id }) { p ->
                val cover = p.uris.firstNotNullOfOrNull(lookup::get)
                Surface(onClick = { selected = p.id; query = "" }, color = Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LibraryArtwork(cover?.uri, Modifier.size(64.dp), cover?.modifiedSeconds ?: 0)
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text("${p.uris.size} tracks", color = Muted)
                        }
                        Text("›", color = Violet)
                    }
                }
            }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { playback.playPlaylist(visible, shuffle = false) }, enabled = visible.isNotEmpty()) { Text("Play") }
                    OutlinedButton(onClick = { playback.playPlaylist(visible, shuffle = true) }, enabled = visible.isNotEmpty()) { Text("Shuffle") }
                    TextButton(onClick = { playback.playLibrary(visible, append = true) }, enabled = visible.isNotEmpty()) { Text("Queue") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { exportId = current.id; exportFile.launch(current.name.replace(Regex("[^A-Za-z0-9._ -]"), "_") + ".m3u8") }, enabled = available.isNotEmpty()) { Text("Export") }
                    if (current.id != RECENT_ID) TextButton(onClick = { addQuery = ""; chosen = emptySet(); adding = true }, enabled = collection.authorized) { Text("Add tracks") }
                    if (current.id != RECENT_ID && current.id != FAVORITES_ID) {
                        TextButton(onClick = { name = current.name; editing = true; naming = true }) { Text("Rename") }
                        TextButton(onClick = { deleting = true }) { Text("Delete") }
                    }
                }
                if (current.uris.size != available.size) Text("Unavailable tracks are retained in the playlist but skipped during playback.", color = Muted)
            }
            items(current.uris.filter { uri -> query.isBlank() || lookup[uri]?.let { it in visible } == true }, key = { it }) { uri ->
                val track = lookup[uri]
                var menu by remember { mutableStateOf(false) }
                val position = current.uris.indexOf(uri)
                Surface(color = Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LibraryArtwork(track?.uri, Modifier.size(48.dp), track?.modifiedSeconds ?: 0)
                        Column(Modifier.weight(1f)) {
                            Text(track?.title ?: "Unavailable track", maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(track?.artist ?: "Missing from current library", color = Muted, maxLines = 1)
                        }
                        TextButton(onClick = { playback.playLibrary(visible, startUri = uri) }, enabled = track != null) { Text("Play") }
                        Box {
                            TextButton(onClick = { menu = true }) { Text("More") }
                            DropdownMenu(expanded = menu,onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Add to queue") }, enabled = track != null, onClick = { menu = false; track?.let { playback.playLibrary(listOf(it), append = true) } })
                                DropdownMenuItem(text = { Text("Play next") }, enabled = track != null && audio.connected && !audio.shuffle && audio.repeat != com.nexus.audio.playback.RepeatSetting.ONE, onClick = { menu = false; track?.let { playback.insertNext(it) } })
                                if (current.id != RECENT_ID) {
                                    DropdownMenuItem(text = { Text("Move up") }, enabled = position > 0, onClick = { menu = false; model.move(current.id,uri,-1) })
                                    DropdownMenuItem(text = { Text("Move down") }, enabled = position < current.uris.lastIndex, onClick = { menu = false; model.move(current.id,uri,1) })
                                    DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; model.remove(current.id,uri) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (naming) AlertDialog(onDismissRequest = { naming = false }, title = { Text(if (editing) "Rename playlist" else "New playlist") }, text = {
        OutlinedTextField(value = name, onValueChange = { name = it.take(100) }, singleLine = true, label = { Text("Name") })
    }, confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
        if (editing) current?.let { model.rename(it.id,name) } else model.create(name)
        naming = false
    }) { Text("Save") } }, dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } })
    if (deleting && current != null) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete playlist?") }, text = { Text("Music files will not be deleted.") },
        confirmButton = { TextButton(onClick = { model.delete(current.id); selected = null; deleting = false }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
    if (adding && current != null) AlertDialog(onDismissRequest = { adding = false }, title = { Text("Add tracks") }, text = {
        Column {
            OutlinedTextField(value = addQuery, onValueChange = { addQuery = it }, singleLine = true, label = { Text("Search music") })
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(collection.tracks.filter { it.uri !in collection.hidden && it.uri !in current.uris && listOf(it.title,it.artist,it.album).any { value -> value.contains(addQuery,true) } }, key = { it.uri }) { t ->
                    Row(Modifier.fillMaxWidth().clickable { chosen = if (t.uri in chosen) chosen - t.uri else chosen + t.uri }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = t.uri in chosen, onCheckedChange = null)
                        Text(t.title, modifier = Modifier.weight(1f), maxLines = 2)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(enabled = chosen.isNotEmpty(), onClick = { model.add(current.id,chosen.toList()); adding = false }) { Text("Add ${chosen.size}") } },
        dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } })
}
