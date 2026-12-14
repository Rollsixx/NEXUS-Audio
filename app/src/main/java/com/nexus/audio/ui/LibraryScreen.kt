package com.nexus.audio.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.audio.library.*
import com.nexus.audio.playback.PlaybackViewModel
import com.nexus.audio.playlist.*
import com.nexus.audio.metadata.MetadataViewModel
import com.nexus.audio.intelligence.IntelligenceViewModel
import com.nexus.audio.playback.formatPlaybackTime

@Composable fun MusicLibraryScreen(state: LibraryState, library: LibraryViewModel, playback: PlaybackViewModel, onPermission: () -> Unit, onPick: () -> Unit, playlists: PlaylistViewModel, playlistState: PlaylistState, metadata: MetadataViewModel, intelligence: () -> IntelligenceViewModel) {
    var intelligenceOpen by rememberSaveable { mutableStateOf(false) }
    if (intelligenceOpen) {
        IntelligenceScreen(state, intelligence(), playback, playlists) { intelligenceOpen = false }
        return
    }
    var editTracks by remember { mutableStateOf<List<LibraryTrack>?>(null) }
    var backupsOpen by rememberSaveable { mutableStateOf(false) }
    val metadataState by metadata.state.collectAsState()
    var playlistOpen by rememberSaveable { mutableStateOf(false) }
    var addUris by remember { mutableStateOf<List<String>?>(null) }
    if (playlistOpen) {
        PlaylistScreen(state, playlistState, playlists, playback) { playlistOpen = false }
        return
    }
    var category by rememberSaveable { mutableStateOf(LibraryCategory.SONGS) }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.TITLE) }
    var descending by rememberSaveable { mutableStateOf(false) }
    var hiddenOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var groupKey by rememberSaveable { mutableStateOf<String?>(null) }
    var sortOpen by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<LibraryTrack?>(null) }
    val source=state.tracks
    val hidden=state.hidden
    val authorized=state.authorized
    var tracks by remember(source,hidden,query,hiddenOnly,sort,descending,authorized){mutableStateOf(emptyList<LibraryTrack>())}
    LaunchedEffect(source,hidden,query,hiddenOnly,sort,descending,authorized){
        if(authorized){
            if(query.isNotBlank())kotlinx.coroutines.delay(150)
            tracks=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default){visibleTracks(source,query,hidden,hiddenOnly,sort,descending)}
        }
    }
    var groups by remember(tracks,category){mutableStateOf(emptyList<LibraryGroup>())}
    LaunchedEffect(tracks,category){
        groups=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default){groupTracks(tracks,category)}
    }
    val group = groups.firstOrNull { it.key == groupKey }
    val shown = if (!state.authorized) emptyList() else if (category == LibraryCategory.SONGS) tracks else group?.tracks.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PageHeader("COLLECTION", "Library", if (state.authorized) "${state.tracks.size} indexed audio files" else "Your offline music collection")
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { if (state.authorized) library.refresh() else onPermission() }) { Text(if (state.authorized) "Refresh" else "Allow audio access") }
                OutlinedButton(onClick = onPick) { Text("Open files") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { playlistOpen = true }) { Text("Playlists & Favorites") }
            }
            Row {
                TextButton(onClick = { backupsOpen = true }, enabled = !metadataState.busy) { Text("Metadata backups") }
            }
            Row {
                FilledTonalButton(onClick = { intelligenceOpen = true }) { Text("Music intelligence") }
            }
        }
        if (!state.authorized) {
            item { EmptyPanel("Audio access required", "Allow audio access to discover your music. You can still open individual files without granting library access.") }
        } else {
            if (state.loading) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            if (state.cached) item { Text("Showing cached index while refresh is pending or failed.", color = Muted) }
            state.error?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }
            item {
                OutlinedTextField(value = query, onValueChange = { query = it; groupKey = null }, singleLine = true,
                    label = { Text("Search music") }, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = ""; groupKey = null }) { Text("Clear") } })
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibraryCategory.entries.forEach { value ->
                        FilterChip(selected = category == value, onClick = { category = value; groupKey = null }, label = { Text(value.label) })
                    }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        OutlinedButton(onClick = { sortOpen = true }) { Text(sort.label) }
                        DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                            LibrarySort.entries.forEach { value ->
                                DropdownMenuItem(text = { Text(value.label) }, onClick = { sort = value; sortOpen = false })
                            }
                        }
                    }
                    FilterChip(selected = descending, onClick = { descending = !descending }, label = { Text(if (descending) "Descending" else "Ascending") })
                    FilterChip(selected = hiddenOnly, onClick = { hiddenOnly = !hiddenOnly; groupKey = null }, label = { Text("Hidden") })
                }
            }
            if (group != null) item {
                TextButton(onClick = { groupKey = null }) { Text("‹ All " + category.label.lowercase()) }
                SectionTitle(group.title)
            }
            if (category == LibraryCategory.SONGS || group != null) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { playback.playLibrary(shown) }, enabled = shown.isNotEmpty()) { Text("Play all") }
                        OutlinedButton(onClick = { playback.playLibrary(shown, append = true) }, enabled = shown.isNotEmpty()) { Text("Add all") }
                    }
                    TextButton(onClick = { addUris = shown.map { it.uri } }, enabled = shown.isNotEmpty() && !playlistState.loading) { Text("Save collection to playlist") }
                    TextButton(onClick = { editTracks = shown }, enabled = shown.isNotEmpty() && shown.size <= 50 && !metadataState.busy) { Text("Batch edit metadata (" + shown.size + ")") }
                    if (shown.size > 50) Text("Filter to 50 tracks or fewer for batch editing.", color = Muted)
                }
                if (shown.isEmpty() && !state.loading) item { EmptyPanel("No matching tracks", "Refresh the library or change your search and filters.") }
                items(shown, key = { it.uri }) { track ->
                    LibraryTrackRow(track, hiddenOnly, onPlay = { playback.playLibrary(shown, startUri = track.uri) },
                        onAdd = { playback.playLibrary(listOf(track), append = true) }, onHide = { library.setHidden(track.uri, !hiddenOnly) },
                        onDetails = { detail = track }, onEdit = { if (!metadataState.busy) editTracks = listOf(track) }, favorite = track.uri in playlistState.favorites,
                        onFavorite = { playlists.toggleFavorite(track.uri) }, onPlaylist = { addUris = listOf(track.uri) })
                }
            } else {
                if (groups.isEmpty() && !state.loading) item { EmptyPanel("No matching collections", "Try another search or refresh the library.") }
                items(groups, key = { it.key }) { collection ->
                    Surface(onClick = { groupKey = collection.key }, color = Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val first = collection.tracks.first()
                            LibraryArtwork(first.uri, Modifier.size(56.dp), first.modifiedSeconds,192)
                            Column(Modifier.weight(1f)) {
                                Text(collection.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOf(collection.subtitle, "${collection.tracks.size} tracks").filter { it.isNotBlank() }.joinToString(" · "), color = Muted, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text("›", color = Violet)
                        }
                    }
                }
            }
        }
    }
    editTracks?.let { MetadataEditor(it, metadata, playback, library::refresh) { editTracks = null } }
    if (backupsOpen) MetadataBackups(metadata) { backupsOpen = false }
    addUris?.let { AddPlaylistDialog(it, playlists, playlistState) { addUris = null } }
    detail?.let { track ->
        AlertDialog(onDismissRequest = { detail = null }, title = { Text(track.title) }, text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LibraryArtwork(track.uri, Modifier.fillMaxWidth().aspectRatio(1.7f), track.modifiedSeconds)
                listOf("Artist" to track.artist, "Album" to track.album, "Album artist" to track.albumArtist,
                    "Genre" to track.genre, "File" to track.fileName, "Folder" to track.folder, "Volume" to track.volume,
                    "Duration" to formatPlaybackTime(track.durationMs), "Format" to track.mimeType, "Size" to "${track.sizeBytes} bytes",
                    "Year" to track.year.takeIf { it > 0 }?.toString().orEmpty(), "Track" to track.trackNumber.takeIf { it > 0 }?.toString().orEmpty()).forEach { (label, value) ->
                    Text("$label: " + value.ifBlank { "Unknown" }, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }, confirmButton = { TextButton(onClick = { detail = null }) { Text("Close") } })
    }
}

@Composable private fun LibraryTrackRow(track: LibraryTrack, hidden: Boolean, onPlay: () -> Unit, onAdd: () -> Unit, onHide: () -> Unit, onDetails: () -> Unit, onEdit: () -> Unit, favorite: Boolean, onFavorite: () -> Unit, onPlaylist: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Surface(color = Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            LibraryArtwork(track.uri, Modifier.size(52.dp), track.modifiedSeconds,192)
            Column(Modifier.weight(1f)) {
                Text((if (favorite) "♥ " else "") + track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist + " · " + formatPlaybackTime(track.durationMs), color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onPlay) { Text("Play") }
            Box {
                TextButton(onClick = { menu = true },modifier=Modifier.semantics{contentDescription="Actions for "+track.title}) { Text("More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Add to queue") }, onClick = { menu = false; onAdd() })
                    DropdownMenuItem(text = { Text(if (favorite) "Remove favorite" else "Add favorite") }, onClick = { menu = false; onFavorite() })
                    DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; onPlaylist() })
                    DropdownMenuItem(text = { Text("Edit metadata / rename") }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("Details") }, onClick = { menu = false; onDetails() })
                    DropdownMenuItem(text = { Text(if (hidden) "Restore to library" else "Hide from library") }, onClick = { menu = false; onHide() })
                }
            }
        }
    }
}
