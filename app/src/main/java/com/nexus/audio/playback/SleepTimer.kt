package com.nexus.audio.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal fun remainingSleepMs(deadline: Long?, now: Long): Long = deadline?.let { (it - now).coerceAtLeast(0L) } ?: 0L

// Both the service and UI live in the default app process. The service alone
// consumes expiration and pauses the player. No timer survives process death.
internal object SleepTimer {
    private val deadline = MutableStateFlow<Long?>(null)
    val state = deadline.asStateFlow()
    fun start(minutes: Int) {
        require(minutes in 1..180)
        deadline.value = SystemClock.elapsedRealtime() + minutes * 60_000L
    }
    fun cancel() { deadline.value = null }
    fun consumeExpired(now: Long = SystemClock.elapsedRealtime()): Boolean {
        val current = deadline.value ?: return false
        return now >= current && deadline.compareAndSet(current, null)
    }
}
