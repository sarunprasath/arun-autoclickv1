package com.arun.autoclick.domain

import java.util.Locale

/**
 * Formats countdown durations for the floating control widget and persistent notification.
 */
object TimeFormatter {

    /**
     * Formats remaining milliseconds as MM:SS (or HH:MM:SS if >= 1 hour).
     * Uses ceiling to the nearest second so 04:59.2 displays as 05:00 until it drops below 04:59.0,
     * matching standard countdown timers.
     */
    fun formatCountdown(remainingMs: Long): String {
        val clampedMs = remainingMs.coerceAtLeast(0L)
        val totalSeconds = (clampedMs + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
