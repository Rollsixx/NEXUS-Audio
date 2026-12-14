package com.nexus.audio.ui

import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.nexus.audio.library.LibraryArtwork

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
@Composable fun SettingsScreen(showMini: Boolean, onMini: (Boolean) -> Unit, motion: Boolean, onMotion: (Boolean) -> Unit, onAnalytics: () -> Unit, onBackup: () -> Unit, onDiagnostics: () -> Unit) {
    val prefs=androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("nexus_ui",0)
    var restoreQueue by remember { mutableStateOf(prefs.getBoolean("restore_queue",true)) }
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
        SectionTitle("Playback preferences")
        NexusPanel {
            SettingRow("Restore playback queue","Restore the last queue and position on launch without autoplay.",restoreQueue){
                restoreQueue=it;prefs.edit().putBoolean("restore_queue",it).apply()
            }
        }
        SectionTitle("Listening and privacy")
        NexusPanel {
            Text("Local listening analytics",style=MaterialTheme.typography.titleMedium)
            Text("Optional history, recap and privacy controls. Disabled until enabled.",color=Muted)
            Button(onClick=onAnalytics,modifier=Modifier.fillMaxWidth()){Text("Listening analytics")}
        }
        SectionTitle("Backup and storage")
        NexusPanel {
            Text("Protect local application data",color=Muted)
            Button(onClick=onBackup,modifier=Modifier.fillMaxWidth()){Text("Backup and settings")}
        }
        SectionTitle("Performance")
        NexusPanel { Button(onClick=onDiagnostics,modifier=Modifier.fillMaxWidth()){Text("Performance diagnostics")} }
        SectionTitle("About")
        NexusPanel {
            Text("NEXUS Audio", style = MaterialTheme.typography.titleLarge)
            Text("0.18.0 · Performance optimization build", color = Violet)
            Text("Offline-first. No account or ads. Local playback is available. Background playback uses Android media controls. Audio Lab includes optional PCM processing; graphic and parametric EQ are available; precision-aware playback and output inspection are available.", color = Muted)
        }
    }
}
@Composable fun MiniPlayer(audio: PlaybackState, onToggle: () -> Unit, onOpen: () -> Unit, onNext: () -> Unit) {
    val accent = com.nexus.audio.library.rememberArtworkAccent(audio.currentUri, audio.artworkVersion)
    val progress = if (audio.durationMs > 0) (audio.positionMs.toDouble() / audio.durationMs).toFloat().coerceIn(0f, 1f) else 0f
    Surface(color = Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable(onClick = onOpen).padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LibraryArtwork(audio.currentUri, Modifier.size(48.dp), audio.artworkVersion,192)
                    Column(Modifier.weight(1f)) {
                        Text(audio.title.ifBlank { "Nothing playing" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (!audio.connected) "Connecting" else if (audio.buffering) "Buffering" else audio.artist.ifBlank { "Open player" }, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                    }
                }
                IconButton(onClick = onToggle, enabled = audio.hasTrack, modifier = Modifier.semantics { contentDescription = if (audio.playRequested) "Pause" else "Play" }) {
                    TransportGlyph(if (audio.playRequested) "pause" else "play", if (audio.hasTrack) accent else Muted)
                }
                IconButton(onClick = onNext, enabled = audio.canNext, modifier = Modifier.semantics { contentDescription = "Next track" }) {
                    TransportGlyph("next", if (audio.canNext) accent else Muted)
                }
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp), color = accent, trackColor = Raised)
        }
    }
}
