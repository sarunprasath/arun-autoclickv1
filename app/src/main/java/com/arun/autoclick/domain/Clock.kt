package com.arun.autoclick.domain

import android.os.SystemClock

/**
 * Abstraction over a monotonic clock to allow drift-free timing and deterministic unit testing.
 */
fun interface Clock {
    fun elapsedRealtime(): Long
}

object SystemMonotonicClock : Clock {
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
}
