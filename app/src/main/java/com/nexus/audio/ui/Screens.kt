package com.nexus.audio.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import com.nexus.audio.playback.*

@Composable fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(22.dp), content = content)
}
@Composable fun HomeScreen(audio: PlaybackState, onLibrary: () -> Unit, onPlayer: () -> Unit, onPick: () -> Unit) {
    ScreenColumn {
        PageHeader("N E X U S   /   A U D I O", "Your sound.", "A space for the music you own.")
        NexusPanel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Artwork(Modifier.size(88.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Make it yours", style = MaterialTheme.typography.titleLarge)
                    Text("Offline listening, without distractions.", color = Muted)
                }
            }
            Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text("Open audio files") }
            OutlinedButton(onClick = onLibrary, modifier = Modifier.fillMaxWidth()) { Text("Explore library") }
        }
        SectionTitle("Current session")
        if (audio.hasTrack) NexusPanel {
            Text(audio.title, style = MaterialTheme.typography.titleMedium)
            Text(if (audio.playing) "Playing" else "Paused", color = Muted)
            TextButton(onClick = onPlayer) { Text("Open Now Playing") }
        } else EmptyPanel("Nothing loaded", "Choose audio files to begin listening.")
        SectionTitle("Your listening space")
        NexusPanel {
            Text("Now Playing", style = MaterialTheme.typography.titleMedium)
            Text("Control playback and manage your current queue.", color = Muted)
            OutlinedButton(onClick = onPlayer) { Text("Open player") }
        }
    }
}
@Composable fun LibraryScreen(audio: PlaybackState, playback: PlaybackViewModel, onPick: () -> Unit, onAppend: () -> Unit) {
    var category by rememberSaveable { mutableStateOf(LibraryFilter.SONGS) }
    ScreenColumn {
        PageHeader("COLLECTION", "Library", "Choose local audio files. Automatic indexing arrives in Phase 04.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryFilter.entries.forEach { filter ->
                FilterChip(selected = category == filter, onClick = { category = filter }, label = { Text(filter.label) })
            }
        }
        Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text("Open audio files") }
        if (category == LibraryFilter.SONGS) {
            QueuePanel(audio, playback, onAppend)
        } else EmptyPanel("No indexed " + category.label.lowercase(), "Automatic library organization arrives in Phase 04.")
    }
}
@Composable fun PlayerScreen(audio: PlaybackState, playback: PlaybackViewModel, onBack: () -> Unit, onLibrary: () -> Unit, onPick: () -> Unit, onAppend: () -> Unit) {
    var drag by remember(audio.queue.getOrNull(audio.index)?.id) { mutableStateOf<Float?>(null) }
    val fraction = if (audio.durationMs > 0) (audio.positionMs.toDouble() / audio.durationMs).toFloat().coerceIn(0f, 1f) else 0f
    ScreenColumn {
        TextButton(onClick = onBack) { Text("‹  Back") }
        PageHeader("PLAYER", "Now Playing", if (audio.buffering) "Buffering" else if (audio.playing) "Playing" else if (audio.hasTrack) "Paused" else "No track selected")
        Artwork(Modifier.fillMaxWidth().aspectRatio(1f))
        Text(audio.title.ifBlank { "Nothing playing" }, style = MaterialTheme.typography.headlineMedium)
        Text(audio.artist.ifBlank { if (audio.hasTrack) "Local audio" else "Open an audio file to listen." }, color = Muted)
        Slider(value = drag ?: fraction, onValueChange = { drag = it }, onValueChangeFinished = {
            drag?.let { playback.seek((it.toDouble() * audio.durationMs).toLong()) }
            drag = null
        }, enabled = audio.seekable, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatPlaybackTime(drag?.let { (it.toDouble() * audio.durationMs).toLong() } ?: audio.positionMs), color = Muted)
            Text(formatPlaybackTime(audio.durationMs), color = Muted)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = playback::previous, enabled = audio.canPrevious) { Text("Previous") }
            Button(onClick = playback::togglePlay, enabled = audio.hasTrack) { Text(if (audio.playRequested) "Pause" else "Play") }
            TextButton(onClick = playback::next, enabled = audio.canNext) { Text("Next") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = audio.shuffle, onClick = playback::toggleShuffle, label = { Text("Shuffle") })
            FilterChip(selected = audio.repeat != RepeatSetting.OFF, onClick = playback::cycleRepeat, label = { Text("Repeat: " + audio.repeat.name.lowercase()) })
        }
        audio.error?.let { message ->
            NexusPanel {
                Text(message, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = playback::retry) { Text("Retry") }
            }
        }
        Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text(if (audio.hasTrack) "Replace queue" else "Open audio files") }
        OutlinedButton(onClick = onLibrary, modifier = Modifier.fillMaxWidth()) { Text("Browse library") }
        QueuePanel(audio, playback, onAppend)
    }
}
@Composable private fun QueuePanel(audio: PlaybackState, playback: PlaybackViewModel, onAppend: () -> Unit) {
    SectionTitle("Playback queue · " + audio.queue.size)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = onAppend) { Text("Add files") }
        TextButton(onClick = playback::clear, enabled = audio.queue.isNotEmpty()) { Text("Clear") }
    }
    if (audio.queue.isEmpty()) EmptyPanel("Queue is empty", "Choose one or more audio files.")
    audio.queue.forEachIndexed { index, track ->
        key(track.id) {
            NexusPanel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (index == audio.index) "▶" else (index + 1).toString(), color = Violet)
                    Text(track.title, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { playback.select(index) }) { Text("Play") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { playback.move(index, index - 1) }, enabled = index > 0) { Text("Up") }
                    TextButton(onClick = { playback.move(index, index + 1) }, enabled = index < audio.queue.lastIndex) { Text("Down") }
                    TextButton(onClick = { playback.remove(index) }) { Text("Remove") }
                }
            }
        }
    }
}
@Composable fun LabScreen() {
    ScreenColumn {
        PageHeader("SOUND CONTROL", "Audio Lab", "Precision listening and analysis.")
        NexusPanel {
            Text("Signal path", style = MaterialTheme.typography.titleLarge)
            Text("Source  →  DSP  →  Output", color = Violet)
            Text("Inactive · no audio engine connected", color = Muted)
        }
        SectionTitle("Audio tools")
        listOf(
            "Parametric equalizer" to "Frequency, gain and Q controls · Phase 11",
            "DSP engine" to "Real-time audio processing · Phase 10",
            "Headphone profiles" to "Per-device sound preferences · Phase 13",
            "Producer Studio" to "Loudness, waveform and A/B tools · Phase 15"
        ).forEach { (title, detail) ->
            NexusPanel {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, color = Muted)
                Text("Not available yet", color = Violet, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
@Composable fun SettingsScreen(showMini: Boolean, onMini: (Boolean) -> Unit, motion: Boolean, onMotion: (Boolean) -> Unit) {
    ScreenColumn {
        PageHeader("PREFERENCES", "Settings", "Make NEXUS Audio feel like yours.")
        SectionTitle("Appearance")
        NexusPanel {
            Text("AMOLED black", style = MaterialTheme.typography.titleMedium)
            Text("Obsidian surfaces and violet accents", color = Muted)
            HorizontalDivider(color = Line)
            SettingRow("Show mini-player", "Keep player access above navigation.", showMini, onMini)
            HorizontalDivider(color = Line)
            SettingRow("Screen transitions", "Fade between navigation destinations.", motion, onMotion)
        }
        SectionTitle("About")
        NexusPanel {
            Text("NEXUS Audio", style = MaterialTheme.typography.titleLarge)
            Text("0.3.0 · Core playback build", color = Violet)
            Text("Offline-first. No account or ads. Local playback is available. Background media sessions and advanced audio processing are planned for later phases.", color = Muted)
        }
    }
}
@Composable fun MiniPlayer(audio: PlaybackState, onToggle: () -> Unit, onOpen: () -> Unit) {
    Surface(onClick = onOpen, color = Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.padding(10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Artwork(Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
                Text(audio.title.ifBlank { "Nothing playing" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (audio.buffering) "Buffering" else if (audio.playing) "Playing" else "Open player", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            if (audio.hasTrack) TextButton(onClick = onToggle) { Text(if (audio.playRequested) "Pause" else "Play") }
            Text("›", color = Violet, style = MaterialTheme.typography.headlineMedium)
        }
    }
}
