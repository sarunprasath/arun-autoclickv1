package com.arun.autoclick.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Drift-free monotonic scheduler for automated single clicks (FR-5.1, FR-5.4).
 *
 * Uses [Clock.elapsedRealtime] anchored to the schedule start time so long-running
 * sessions do not accumulate timer drift and idle CPU stays negligible between clicks.
 */
class ClickScheduler(
    private val scope: CoroutineScope,
    private val clock: Clock = SystemMonotonicClock,
    private val preDispatchDelayMs: Long = DEFAULT_PRE_DISPATCH_DELAY_MS
) {
    private var job: Job? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    /**
     * Starts a repeating single-click schedule.
     *
     * @param intervalMinutes Interval between clicks in minutes (1..1440).
     * @param fireImmediately Whether to dispatch the first click immediately upon starting.
     * @param onDispatchClick Invoked when a click should be dispatched. Return false to halt immediately.
     * @param onCountdownTick Invoked periodically (at 1s boundaries) with milliseconds remaining until next click.
     */
    fun start(
        intervalMinutes: Int,
        fireImmediately: Boolean,
        onDispatchClick: () -> Boolean,
        onCountdownTick: (remainingMs: Long) -> Unit
    ) {
        require(intervalMinutes in IntervalValidator.MIN_INTERVAL_MINUTES..IntervalValidator.MAX_INTERVAL_MINUTES) {
            "Interval must be between ${IntervalValidator.MIN_INTERVAL_MINUTES} and ${IntervalValidator.MAX_INTERVAL_MINUTES} minutes"
        }

        stop()
        isRunning = true

        val intervalMs = intervalMinutes * MILLIS_PER_MINUTE

        job = scope.launch {
            // Allow WindowManager FLAG_NOT_TOUCHABLE update to commit before first tap hits
            if (preDispatchDelayMs > 0L) {
                delay(preDispatchDelayMs)
            }

            if (!isActive || !isRunning) return@launch

            val anchorMs = clock.elapsedRealtime()
            if (fireImmediately) {
                val dispatched = onDispatchClick()
                if (!dispatched || !isActive || !isRunning) {
                    isRunning = false
                    return@launch
                }
            }

            var nextClickAtMs = anchorMs + intervalMs

            while (isActive && isRunning) {
                val now = clock.elapsedRealtime()
                val remainingMs = nextClickAtMs - now

                if (remainingMs <= 0L) {
                    val dispatched = onDispatchClick()
                    if (!dispatched || !isActive || !isRunning) {
                        isRunning = false
                        return@launch
                    }

                    // Advance next target strictly along the monotonic grid without burst-firing
                    // if the device slept past multiple intervals.
                    val postDispatchNow = clock.elapsedRealtime()
                    nextClickAtMs += intervalMs
                    while (nextClickAtMs <= postDispatchNow) {
                        nextClickAtMs += intervalMs
                    }
                } else {
                    onCountdownTick(remainingMs)
                    val sleepMs = computeNextSleepMs(remainingMs)
                    delay(sleepMs)
                }
            }
        }
    }

    /**
     * Immediately halts any active schedule so no queued click fires afterward (AC-4).
     */
    fun stop() {
        isRunning = false
        job?.cancel()
        job = null
    }

    companion object {
        const val MILLIS_PER_MINUTE = 60_000L
        const val DEFAULT_PRE_DISPATCH_DELAY_MS = 100L

        internal fun computeNextSleepMs(remainingMs: Long): Long {
            if (remainingMs <= 0L) return 0L
            val remainder = remainingMs % 1000L
            val alignedDelay = if (remainder == 0L) 1000L else remainder
            return minOf(remainingMs, alignedDelay)
        }
    }
}
