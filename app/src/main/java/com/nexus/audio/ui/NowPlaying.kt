package com.nexus.audio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nexus.audio.library.LibraryArtwork
import com.nexus.audio.library.rememberArtworkAccent
import com.nexus.audio.playback.*
import com.nexus.audio.playlist.*
import com.nexus.audio.lyrics.LyricsViewModel

private data class CoverKey(val uri: String?, val modified: Long)

@Composable fun PlayerScreen(audio: PlaybackState, playback: PlaybackViewModel, onBack: () -> Unit, onLibrary: () -> Unit, onPick: () -> Unit, onAppend: () -> Unit, motion: Boolean, playlists: PlaylistViewModel, playlistState: PlaylistState, indexed: Boolean, lyrics: LyricsViewModel) {
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    var playlistUri by rememberSaveable { mutableStateOf<String?>(null) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var timerOpen by rememberSaveable { mutableStateOf(false) }
    var infoOpen by rememberSaveable { mutableStateOf(false) }
    val cover = CoverKey(audio.currentUri, audio.artworkVersion)
    val targetAccent = rememberArtworkAccent(cover.uri, cover.modified)
    val accent by animateColorAsState(targetAccent, tween(if (motion) 350 else 0), label = "artwork accent")
    var drag by remember(audio.queue.getOrNull(audio.index)?.id) { mutableStateOf<Float?>(null) }
    val fraction = if (audio.durationMs > 0) (audio.positionMs.toDouble() / audio.durationMs).toFloat().coerceIn(0f, 1f) else 0f
    val status = when {
        audio.error != null -> "Playback needs attention"
        !audio.connected -> "Connecting"
        audio.buffering -> "Buffering"
        audio.playing -> "Playing"
        audio.hasTrack -> "Paused"
        else -> "No track selected"
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(accent.copy(alpha = .16f), Obsidian, Obsidian)))) {
        val coverSize = minOf(maxWidth - 40.dp, if (maxWidth > 600.dp) 360.dp else 420.dp, maxOf(140.dp, maxHeight * .44f)).coerceAtLeast(96.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "Close player" }) { Text("⌄", style = MaterialTheme.typography.headlineMedium) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("N O W  P L A Y I N G", color = accent, style = MaterialTheme.typography.labelSmall)
                    Text(status, color = Muted, style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = { queueOpen = true }, modifier = Modifier.semantics { contentDescription = "Playback queue" }) { Text("≡", style = MaterialTheme.typography.headlineMedium) }
            }
            Crossfade(targetState = cover, animationSpec = tween(if (motion) 250 else 0), label = "cover",
                modifier = Modifier.size(coverSize).pointerInput(audio.canNext, audio.canPrevious) {
                    var distance = 0f
                    detectHorizontalDragGestures(onDragStart = { distance = 0f }, onDragCancel = { distance = 0f }, onDragEnd = {
                        if (distance < -72.dp.toPx() && audio.canNext) playback.next()
                        if (distance > 72.dp.toPx() && audio.canPrevious) playback.previous()
                    }) { change, delta -> change.consume(); distance += delta }
                }) { key -> LibraryArtwork(key.uri, Modifier.fillMaxSize(), key.modified) }
            if (audio.hasTrack) Text("Swipe artwork to change tracks", color = Muted, style = MaterialTheme.typography.labelSmall)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(audio.title.ifBlank { "Nothing playing" }, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(audio.artist.ifBlank { if (audio.hasTrack) "Unknown artist" else "Open audio files or browse your library" }, color = Muted, maxLines = 2)
                if (audio.album.isNotBlank()) Text(audio.album, color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.fillMaxWidth()) {
                Slider(value = drag ?: fraction, onValueChange = { drag = it }, onValueChangeFinished = {
                    drag?.let { playback.seek((it.toDouble() * audio.durationMs).toLong()) }; drag = null
                }, enabled = audio.seekable, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Playback position" },
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatPlaybackTime(drag?.let { (it.toDouble() * audio.durationMs).toLong() } ?: audio.positionMs), color = Muted)
                    Text(formatPlaybackTime(audio.durationMs), color = Muted)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = playback::toggleShuffle, enabled = audio.connected, modifier = Modifier.semantics { contentDescription = if (audio.shuffle) "Shuffle on" else "Shuffle off" }) { TransportGlyph("shuffle", if (audio.shuffle) accent else Muted) }
                IconButton(onClick = playback::previous, enabled = audio.canPrevious, modifier = Modifier.semantics { contentDescription = "Previous track" }) { TransportGlyph("previous", if (audio.canPrevious) Color.White else Muted) }
                FilledIconButton(onClick = playback::togglePlay, enabled = audio.hasTrack, modifier = Modifier.size(68.dp).semantics { contentDescription = if (audio.playRequested) "Pause" else "Play" },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent, contentColor = Obsidian)) {
                    TransportGlyph(if (audio.playRequested) "pause" else "play", Obsidian, Modifier.size(30.dp))
                }
                IconButton(onClick = playback::next, enabled = audio.canNext, modifier = Modifier.semantics { contentDescription = "Next track" }) { TransportGlyph("next", if (audio.canNext) Color.White else Muted) }
                IconButton(onClick = playback::cycleRepeat, enabled = audio.connected, modifier = Modifier.semantics { contentDescription = "Repeat " + audio.repeat.name.lowercase() }) {
                    Box(contentAlignment = Alignment.Center) {
                        TransportGlyph("repeat", if (audio.repeat == RepeatSetting.OFF) Muted else accent)
                        if (audio.repeat == RepeatSetting.ONE) Text("1", color = accent, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { timerOpen = true }, enabled = audio.connected, modifier = Modifier.weight(1f)) {
                    Text(if (audio.sleepRemainingMs > 0) "Sleep " + formatPlaybackTime(audio.sleepRemainingMs) else "Sleep timer", maxLines = 1)
                }
                OutlinedButton(onClick = { infoOpen = true }, enabled = audio.hasTrack, modifier = Modifier.weight(1f)) { Text("Audio info") }
            }
            if (indexed && audio.currentUri != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { audio.currentUri?.let(playlists::toggleFavorite) }, enabled = !playlistState.loading, modifier = Modifier.weight(1f)) {
                        Text(if (audio.currentUri in playlistState.favorites) "♥ Favorite" else "♡ Favorite")
                    }
                    OutlinedButton(onClick = { playlistUri = audio.currentUri }, enabled = !playlistState.loading, modifier = Modifier.weight(1f)) { Text("Add to playlist") }
                }
            }
            if (audio.hasTrack) Text(listOfNotNull(audio.details.mime?.removePrefix("audio/")?.uppercase() ?: "Local audio", audio.details.sampleRate?.let { "$it Hz" },audio.details.bitDepth?.let { "$it-bit" }).joinToString(" · "), color = accent, style = MaterialTheme.typography.labelMedium)
            audio.error?.let { message -> NexusPanel { Text(message, color = MaterialTheme.colorScheme.error); TextButton(onClick = playback::retry) { Text("Retry") } } }
            if (!audio.hasTrack) Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text("Open audio files") }
            OutlinedButton(onClick = { lyricsOpen = true }, enabled = audio.hasTrack, modifier = Modifier.fillMaxWidth()) { Text("Lyrics") }
            TextButton(onClick = onLibrary) { Text("Browse library") }
        }
    }
    playlistUri?.let { AddPlaylistDialog(listOf(it), playlists, playlistState) { playlistUri = null } }
    if (queueOpen) QueueDialog(audio, playback, { queueOpen = false }, onAppend, onPick)
    if (timerOpen) SleepDialog(audio, playback, { timerOpen = false })
    if (infoOpen) AudioInfoDialog(audio, { infoOpen = false })
    if (lyricsOpen) LyricsScreen(audio, playback, lyrics, motion) { lyricsOpen = false }
}

@Composable private fun SleepDialog(audio: PlaybackState, playback: PlaybackViewModel, dismiss: () -> Unit) {
    var custom by rememberSaveable { mutableStateOf("30") }
    val minutes = custom.toIntOrNull()?.takeIf { it in 1..180 }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Sleep timer") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (audio.sleepRemainingMs > 0) "Remaining: " + formatPlaybackTime(audio.sleepRemainingMs) else "Pause playback after a selected time.")
            listOf(listOf(15,30,45),listOf(60,90,120)).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { value -> FilterChip(selected = custom == value.toString(), onClick = { custom = value.toString() }, label = { Text("$value min") }) }
                }
            }
            OutlinedTextField(value = custom, onValueChange = { custom = it.filter(Char::isDigit).take(3) }, label = { Text("Minutes (1–180)") }, singleLine = true, isError = minutes == null)
            Text("Counts down while the playback service is alive, even with the screen off.", color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }, confirmButton = { TextButton(enabled = minutes != null, onClick = { minutes?.let(playback::startSleepTimer); dismiss() }) { Text("Start") } },
        dismissButton = { TextButton(onClick = { if (audio.sleepRemainingMs > 0) playback.cancelSleepTimer(); dismiss() }) { Text(if (audio.sleepRemainingMs > 0) "Cancel timer" else "Close") } })
}

@Composable private fun AudioInfoDialog(audio: PlaybackState, dismiss: () -> Unit) {
    val d = audio.details
    AlertDialog(onDismissRequest = dismiss, title = { Text("Audio information") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(audio.title, style = MaterialTheme.typography.titleMedium)
            listOf("Source codec / MIME" to d.mime, "Sample rate" to d.sampleRate?.let { "$it Hz" },
                "Reported source bit depth" to d.bitDepth?.let { "$it-bit" }, "Channels" to d.channels?.toString(), "Reported bitrate" to d.bitrate?.let { "${it / 1000} kbps" },
                "Duration" to formatPlaybackTime(audio.durationMs)).forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, color = Muted, modifier = Modifier.weight(1f)); Text(value ?: "Unavailable")
                }
            }
            Text("Source metadata only. Bit depth is shown when reported; actual DAC output and bit-perfect status are not measured. See Audio Lab for the signal path.", color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("Close") } })
}

@Composable private fun QueueDialog(audio: PlaybackState, playback: PlaybackViewModel, dismiss: () -> Unit, append: () -> Unit, replace: () -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = Panel, modifier = Modifier.fillMaxWidth().fillMaxHeight(.88f)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Queue", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = dismiss) { Text("Done") }
                }
                Text("${audio.queue.size} tracks · " + if (audio.shuffle) "Shuffle on" else "Queue order", color = Muted)
                if (audio.shuffle || audio.repeat == RepeatSetting.ONE) Text("Turn off shuffle or repeat one to use Play next.", color = Muted, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = append) { Text("Add files") }
                    TextButton(onClick = replace) { Text("Replace") }
                    TextButton(onClick = { confirmClear = true }, enabled = audio.queue.isNotEmpty()) { Text("Clear") }
                }
                if (audio.queue.isEmpty()) Text("No queued tracks", color = Muted)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(audio.queue, key = { _, track -> track.id }) { index, track ->
                        var menu by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().background(if (index == audio.index) Raised else Panel, RoundedCornerShape(12.dp)).padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LibraryArtwork(track.uri, Modifier.size(44.dp), track.modified)
                            Column(Modifier.weight(1f)) {
                                Text(track.title, color = if (index == audio.index) Violet else Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(if (index == audio.index) "Current track" else track.artist.ifBlank { "Local audio" }, color = Muted, maxLines = 1)
                            }
                            IconButton(onClick = { playback.selectTrack(track.id) }, modifier = Modifier.semantics { contentDescription = "Play " + track.title }) { TransportGlyph("play", Violet) }
                            Box {
                                IconButton(onClick = { menu = true }, modifier = Modifier.semantics { contentDescription = "Queue actions for " + track.title }) { Text("⋮") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Play next") }, enabled = index != audio.index && !audio.shuffle && audio.repeat != RepeatSetting.ONE, onClick = { menu = false; playback.playNext(track.id) })
                                    DropdownMenuItem(text = { Text("Move up") }, enabled = index > 0, onClick = { menu = false; playback.moveTrack(track.id, -1) })
                                    DropdownMenuItem(text = { Text("Move down") }, enabled = index < audio.queue.lastIndex, onClick = { menu = false; playback.moveTrack(track.id, 1) })
                                    DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; playback.removeTrack(track.id) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Clear queue?") }, text = { Text("Playback will stop. Your music files will not be deleted.") },
        confirmButton = { TextButton(onClick = { playback.clear(); confirmClear = false }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
}

@Composable internal fun TransportGlyph(kind: String, color: Color, modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val u = size.width / 24f
        fun line(x: Float, y: Float, x2: Float, y2: Float) = drawLine(color, Offset(x*u,y*u), Offset(x2*u,y2*u), 1.8f*u, StrokeCap.Round)
        fun triangle(reverse: Boolean = false) {
            val a = if (reverse) 18f else 6f
            val b = if (reverse) 6f else 18f
            drawPath(Path().apply { moveTo(a*u,4*u); lineTo(b*u,12*u); lineTo(a*u,20*u); close() }, color)
        }
        when (kind) {
            "play" -> triangle()
            "pause" -> { drawLine(color, Offset(8*u,5*u), Offset(8*u,19*u), 4*u, StrokeCap.Round); drawLine(color, Offset(16*u,5*u), Offset(16*u,19*u), 4*u, StrokeCap.Round) }
            "next" -> { triangle(); line(20f,5f,20f,19f) }
            "previous" -> { triangle(true); line(4f,5f,4f,19f) }
            "shuffle" -> { line(3f,6f,7f,6f); line(7f,6f,17f,18f); line(17f,18f,21f,18f); line(3f,18f,7f,18f); line(7f,18f,17f,6f); line(17f,6f,21f,6f); line(18f,3f,21f,6f); line(18f,9f,21f,6f); line(18f,15f,21f,18f); line(18f,21f,21f,18f) }
            "repeat" -> { line(4f,9f,4f,5f); line(4f,5f,20f,5f); line(17f,2f,20f,5f); line(17f,8f,20f,5f); line(20f,15f,20f,19f); line(20f,19f,4f,19f); line(7f,16f,4f,19f); line(7f,22f,4f,19f) }
        }
    }
}
