package com.nexus.audio.playback

internal fun playNextTarget(index: Int, current: Int, count: Int): Int? {
    if (index !in 0 until count || current !in 0 until count || index == current) return null
    return if (index < current) current else current + 1
}
