package com.nexus.audio

import android.os.Bundle
import android.os.SystemClock
import android.view.ViewTreeObserver
import com.nexus.audio.performance.PerformanceRuntime
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import com.nexus.audio.playback.PlaybackViewModel
import com.nexus.audio.library.LibraryViewModel
import com.nexus.audio.library.audioPermission
import com.nexus.audio.playlist.PlaylistViewModel
import com.nexus.audio.lyrics.LyricsViewModel
import com.nexus.audio.metadata.MetadataViewModel
import com.nexus.audio.intelligence.IntelligenceViewModel
import com.nexus.audio.studio.StudioViewModel
import com.nexus.audio.analytics.ListeningRuntime
import com.nexus.audio.dsp.DspRuntime
import com.nexus.audio.dsp.AudiophileRuntime
import com.nexus.audio.dsp.HeadphoneRuntime
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.nexus.audio.ui.*

class MainActivity : ComponentActivity() {
    private val playback by lazy { ViewModelProvider(this)[PlaybackViewModel::class.java] }
    private val studio by lazy { ViewModelProvider(this)[StudioViewModel::class.java] }
    private val intelligence by lazy { ViewModelProvider(this)[IntelligenceViewModel::class.java] }
    private val metadata by lazy { ViewModelProvider(this)[MetadataViewModel::class.java] }
    private val lyrics by lazy { ViewModelProvider(this)[LyricsViewModel::class.java] }
    private val playlists by lazy { ViewModelProvider(this)[PlaylistViewModel::class.java] }
    private val library by lazy { ViewModelProvider(this)[LibraryViewModel::class.java] }
    override fun onStart() { super.onStart(); DspRuntime.foreground = true; playback.setForeground(true) }
    override fun onResume() { super.onResume(); library.refreshIfNeeded() }
    override fun onStop() { DspRuntime.foreground = false; if (!isChangingConfigurations) playback.setForeground(false); super.onStop() }
    override fun onCreate(savedInstanceState: Bundle?) {
        val started=SystemClock.elapsedRealtime()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DspRuntime.initialize(this)
        AudiophileRuntime.initialize(this)
        HeadphoneRuntime.initialize(this)
        ListeningRuntime.initialize(this)
        val prefs = getSharedPreferences("nexus_ui", MODE_PRIVATE)
        val decor=window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object:ViewTreeObserver.OnPreDrawListener{
            override fun onPreDraw():Boolean{
                if(decor.viewTreeObserver.isAlive)decor.viewTreeObserver.removeOnPreDrawListener(this)
                PerformanceRuntime.startupMeasured(SystemClock.elapsedRealtime()-started)
                return true
            }
        })
        setContent {
            NexusTheme {
                var showMini by remember { mutableStateOf(prefs.getBoolean("show_mini", true)) }
                var motion by remember { mutableStateOf(prefs.getBoolean("motion", true)) }
                NexusApp(playback, library, playlists, lyrics, metadata, { intelligence }, { studio }, showMini, { showMini = it; prefs.edit().putBoolean("show_mini", it).apply() },
                    motion, { motion = it; prefs.edit().putBoolean("motion", it).apply() })
            }
        }
    }
}

@Composable private fun NexusApp(playback: PlaybackViewModel, library: LibraryViewModel, playlists: PlaylistViewModel, lyrics: LyricsViewModel, metadata: MetadataViewModel, intelligence: () -> IntelligenceViewModel, studio: () -> StudioViewModel, showMini: Boolean, onMini: (Boolean) -> Unit, motion: Boolean, onMotion: (Boolean) -> Unit) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { library.refresh() }
    val openTracks = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> playback.importTracks(uris) }
    val appendTracks = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> playback.importTracks(uris, append = true) }
    val pick: () -> Unit = { openTracks.launch(arrayOf("audio/*")) }
    val append: () -> Unit = { appendTracks.launch(arrayOf("audio/*")) }
    var tab by rememberSaveable { mutableStateOf(Destination.HOME) }
    var diagnosticsOpen by rememberSaveable { mutableStateOf(false) }
    var backupOpen by rememberSaveable { mutableStateOf(false) }
    var analyticsOpen by rememberSaveable { mutableStateOf(false) }
    var studioOpen by rememberSaveable { mutableStateOf(false) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val nav = NavigationState(tab, playerOpen)
    fun navigate(destination: Destination) {
        val next = nav.select(destination)
        tab = next.tab
        playerOpen = next.playerOpen
    }
    fun back() {
        val next = nav.back()
        tab = next.tab
        playerOpen = next.playerOpen
    }
    BackHandler(enabled = playerOpen || tab != Destination.HOME) { back() }
    Scaffold(containerColor = Obsidian, contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (!playerOpen) {
                Column {
                    if (showMini) { val audio by playback.state.collectAsState(); MiniPlayer(audio, playback::togglePlay, { navigate(Destination.PLAYER) }, playback::next) }
                    HorizontalDivider(color = Line)
                    NavigationBar(containerColor = Obsidian, tonalElevation = 0.dp) {
                        mainDestinations.forEach { destination ->
                            NavigationBarItem(
                                selected = tab == destination,
                                onClick = { navigate(destination) },
                                icon = { DestinationIcon(destination, tab == destination) },
                                label = { Text(destination.label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = Violet, selectedTextColor = Violet, indicatorColor = Raised, unselectedIconColor = Muted, unselectedTextColor = Muted)
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Crossfade(targetState = nav.current, modifier = Modifier.fillMaxSize().padding(padding),
            animationSpec = tween(durationMillis = if (motion) 180 else 0), label = "navigation") { route ->
            when (route) {
                Destination.HOME -> { val audio by playback.state.collectAsState(); HomeScreen(audio, { navigate(Destination.LIBRARY) }, { navigate(Destination.PLAYER) }, pick) }
                Destination.LIBRARY -> { val collection by library.state.collectAsState(); val playlistState by playlists.state.collectAsState(); MusicLibraryScreen(collection, library, playback, { permission.launch(audioPermission()) }, pick, playlists, playlistState, metadata, intelligence) }
                Destination.LAB -> if(studioOpen) { val collection by library.state.collectAsState(); StudioScreen(collection,studio(),playback){studioOpen=false} } else { val audio by playback.state.collectAsState(); DspLabScreen(audio.playing, audio.details, audio.title){studioOpen=true} }
                Destination.SETTINGS -> when {
                    diagnosticsOpen -> PerformanceScreen { diagnosticsOpen=false }
                    backupOpen -> BackupScreen { backupOpen=false }
                    analyticsOpen -> ListeningScreen { analyticsOpen=false }
                    else -> SettingsScreen(showMini, onMini, motion, onMotion, {analyticsOpen=true}, {backupOpen=true}, {diagnosticsOpen=true})
                }
                Destination.PLAYER -> { val audio by playback.state.collectAsState(); val collection by library.state.collectAsState(); val playlistState by playlists.state.collectAsState(); PlayerScreen(audio, playback, { back() }, { navigate(Destination.LIBRARY) }, pick, append, motion, playlists, playlistState, collection.tracks.any { it.uri == audio.currentUri }, lyrics) }
            }
        }
    }
}

@Composable private fun DestinationIcon(destination: Destination, selected: Boolean) {
    val color = if (selected) Violet else Muted
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(color, Offset(x1*u,y1*u), Offset(x2*u,y2*u), strokeWidth = 1.8f*u, cap = StrokeCap.Round)
        }
        when (destination) {
            Destination.HOME -> {
                val path = Path().apply { moveTo(3*u,11*u); lineTo(12*u,3*u); lineTo(21*u,11*u); lineTo(21*u,21*u); lineTo(15*u,21*u); lineTo(15*u,15*u); lineTo(9*u,15*u); lineTo(9*u,21*u); lineTo(3*u,21*u); close() }
                drawPath(path,color,style=Stroke(1.8f*u))
            }
            Destination.LIBRARY -> {
                line(5f,4f,5f,20f); line(10f,4f,10f,20f); line(15f,4f,15f,20f); line(18f,5f,22f,19f)
            }
            Destination.LAB -> {
                line(4f,9f,4f,15f); line(8f,5f,8f,19f); line(12f,2f,12f,22f); line(16f,7f,16f,17f); line(20f,10f,20f,14f)
            }
            Destination.SETTINGS -> {
                line(3f,6f,21f,6f); line(3f,12f,21f,12f); line(3f,18f,21f,18f)
                listOf(Offset(8*u,6*u),Offset(16*u,12*u),Offset(10*u,18*u)).forEach { center ->
                    drawCircle(Raised, 3*u, center); drawCircle(color, 3*u, center, style=Stroke(1.8f*u))
                }
            }
            Destination.PLAYER -> {
                val path = Path().apply { moveTo(7*u,4*u); lineTo(20*u,12*u); lineTo(7*u,20*u); close() }
                drawPath(path,color)
            }
        }
    }
}
