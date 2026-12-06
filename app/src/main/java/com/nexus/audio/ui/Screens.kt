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

@Composable fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(22.dp), content = content)
}
@Composable fun HomeScreen(onLibrary: () -> Unit, onPlayer: () -> Unit) {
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
            Button(onClick = onLibrary, modifier = Modifier.fillMaxWidth()) { Text("Explore library") }
        }
        SectionTitle("Recently played")
        EmptyPanel("Nothing played yet", "Your listening history will appear here once playback is available.")
        SectionTitle("Your listening space")
        NexusPanel {
            Text("Now Playing", style = MaterialTheme.typography.titleMedium)
            Text("Open the player layout to explore the interface.", color = Muted)
            OutlinedButton(onClick = onPlayer) { Text("Open player") }
        }
    }
}
@Composable fun LibraryScreen() {
    var category by rememberSaveable { mutableStateOf(LibraryFilter.SONGS) }
    ScreenColumn {
        PageHeader("COLLECTION", "Library", "Your local music, organized your way.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryFilter.entries.forEach { filter ->
                FilterChip(selected = category == filter, onClick = { category = filter }, label = { Text(filter.label) })
            }
        }
        EmptyPanel("No " + category.label.lowercase() + " yet", "Local library scanning and indexing arrive in Phase 04. No music files have been accessed.")
    }
}
@Composable fun PlayerScreen(onBack: () -> Unit, onLibrary: () -> Unit) {
    ScreenColumn {
        TextButton(onClick = onBack) { Text("‹  Back") }
        PageHeader("PLAYER", "Now Playing", "No track selected")
        Artwork(Modifier.fillMaxWidth().aspectRatio(1f))
        Text("Nothing playing", style = MaterialTheme.typography.headlineMedium)
        Text("Select a local track when the playback engine is available.", color = Muted)
        LinearProgressIndicator(progress = { 0f }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0:00", color = Muted)
            Text("0:00", color = Muted)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {}, enabled = false) { Text("Previous") }
            Button(onClick = {}, enabled = false) { Text("Play") }
            TextButton(onClick = {}, enabled = false) { Text("Next") }
        }
        OutlinedButton(onClick = onLibrary, modifier = Modifier.fillMaxWidth()) { Text("Browse library") }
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
            Text("0.2.0 · Design system build", color = Violet)
            Text("Offline-first. No account or ads. Playback and audio processing are not implemented in this build.", color = Muted)
        }
    }
}
@Composable fun MiniPlayer(onOpen: () -> Unit) {
    Surface(onClick = onOpen, color = Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.padding(10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Artwork(Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
                Text("Nothing playing", style = MaterialTheme.typography.titleMedium)
                Text("Open player", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Text("›", color = Violet, style = MaterialTheme.typography.headlineMedium)
        }
    }
}
