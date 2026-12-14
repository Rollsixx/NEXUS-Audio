package com.nexus.audio.library

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

fun audioPermission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

class LibraryViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("nexus_library", 0)
    private val repo = LibraryRepository(app)
    private val cache = LibraryCache(app)
    private val mutable = MutableStateFlow(LibraryState(hidden = prefs.getStringSet("hidden", emptySet()).orEmpty().toSet()))
    val state = mutable.asStateFlow()
    private var scanJob: Job? = null
    private var debounce: Job? = null
    private var observing = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            debounce?.cancel()
            debounce = viewModelScope.launch { delay(900); refresh() }
        }
    }
    fun refreshIfNeeded() {
        val allowed=app.checkSelfPermission(audioPermission())==PackageManager.PERMISSION_GRANTED
        if(allowed!=mutable.value.authorized || (!observing && allowed) || mutable.value.error!=null)refresh()
    }
    fun refresh() {
        val allowed = app.checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED
        scanJob?.cancel()
        if (!allowed) {
            if (observing) { app.contentResolver.unregisterContentObserver(observer); observing = false }
            mutable.update { it.copy(authorized = false, tracks = emptyList(), loading = false, cached = false, error = null) }
            return
        }
        if (!observing) {
            app.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
            observing = true
        }
        mutable.update { it.copy(authorized = true, loading = true, error = null) }
        scanJob = viewModelScope.launch {
            try {
                val existing=mutable.value.tracks
                val previous = if(existing.isNotEmpty())existing else withContext(Dispatchers.IO) { runCatching { cache.read() }.getOrDefault(emptyList()) }
                if (mutable.value.tracks.isEmpty() && previous.isNotEmpty()) mutable.update { it.copy(tracks = previous, cached = true) }
                val fresh = withContext(Dispatchers.IO) { repo.scan(previous).also { currentCoroutineContext().ensureActive();if(it!=previous)cache.replace(it) } }
                mutable.update { it.copy(tracks = fresh, loading = false, cached = false, error = null) }
            } catch (e: CancellationException) { throw e }
            catch (e: SecurityException) {
                mutable.update { it.copy(authorized = false, tracks = emptyList(), loading = false, cached = false, error = "Audio access was revoked.") }
            } catch (e: Exception) {
                mutable.update { it.copy(loading = false, cached = it.tracks.isNotEmpty(), error = "Library refresh failed. Try again.") }
            }
        }
    }
    fun setHidden(uri: String, hidden: Boolean) {
        val next = if (hidden) mutable.value.hidden + uri else mutable.value.hidden - uri
        prefs.edit().putStringSet("hidden", next).apply()
        mutable.update { it.copy(hidden = next) }
    }
    override fun onCleared() {
        if (observing) app.contentResolver.unregisterContentObserver(observer)
        scanJob?.cancel(); debounce?.cancel()
        // Each database operation owns its cursor/transaction; helper is process-local.
        super.onCleared()
    }
}
