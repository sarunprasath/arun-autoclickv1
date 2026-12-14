package com.arun.autoclick.domain

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClickSchedulerTest {

    @Test
    fun `AC-2 fires immediately on Start then repeats every 2 minutes accurately`() = runTest {
        val clickTimestamps = mutableListOf<Long>()
        val scheduler = ClickScheduler(
            scope = this,
            clock = { testScheduler.currentTime },
            preDispatchDelayMs = 0L
        )

        scheduler.start(
            intervalMinutes = 2,
            fireImmediately = true,
            onDispatchClick = {
                clickTimestamps.add(testScheduler.currentTime)
                true
            },
            onCountdownTick = {}
        )

        runCurrent()
        assertEquals(listOf(0L), clickTimestamps)

        // Advance 6 minutes -> should fire at 2m, 4m, 6m
        advanceTimeBy(6 * 60_000L)
        runCurrent()

        assertEquals(
            listOf(0L, 120_000L, 240_000L, 360_000L),
            clickTimestamps
        )

        scheduler.stop()
    }

    @Test
    fun `delayed start waits full interval before first click`() = runTest {
        val clickTimestamps = mutableListOf<Long>()
        val scheduler = ClickScheduler(
            scope = this,
            clock = { testScheduler.currentTime },
            preDispatchDelayMs = 0L
        )

        scheduler.start(
            intervalMinutes = 3,
            fireImmediately = false,
            onDispatchClick = {
                clickTimestamps.add(testScheduler.currentTime)
                true
            },
            onCountdownTick = {}
        )

        runCurrent()
        assertTrue(clickTimestamps.isEmpty())

        advanceTimeBy(179_999L)
        runCurrent()
        assertTrue(clickTimestamps.isEmpty())

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(listOf(180_000L), clickTimestamps)

        scheduler.stop()
    }

    @Test
    fun `AC-4 stop cancels immediately and prevents any queued click from firing`() = runTest {
        val clickTimestamps = mutableListOf<Long>()
        val scheduler = ClickScheduler(
            scope = this,
            clock = { testScheduler.currentTime },
            preDispatchDelayMs = 100L
        )

        scheduler.start(
            intervalMinutes = 1,
            fireImmediately = true,
            onDispatchClick = {
                clickTimestamps.add(testScheduler.currentTime)
                true
            },
            onCountdownTick = {}
        )

        // Stop before even pre-dispatch delay finishes
        advanceTimeBy(50L)
        scheduler.stop()
        assertFalse(scheduler.isRunning)

        advanceTimeBy(10 * 60_000L)
        runCurrent()
        assertTrue(clickTimestamps.isEmpty())
    }

    @Test
    fun `stop after first click prevents subsequent scheduled clicks`() = runTest {
        var clickCount = 0
        val scheduler = ClickScheduler(
            scope = this,
            clock = { testScheduler.currentTime },
            preDispatchDelayMs = 0L
        )

        scheduler.start(
            intervalMinutes = 1,
            fireImmediately = true,
            onDispatchClick = {
                clickCount++
                true
            },
            onCountdownTick = {}
        )

        runCurrent()
        assertEquals(1, clickCount)

        advanceTimeBy(30_000L)
        scheduler.stop()
        assertFalse(scheduler.isRunning)

        advanceTimeBy(5 * 60_000L)
        runCurrent()
        assertEquals(1, clickCount)
    }

    @Test
    fun `halts automatically when dispatch returns false (e g accessibility service lost)`() = runTest {
        var attempts = 0
        val scheduler = ClickScheduler(
            scope = this,
            clock = { testScheduler.currentTime },
            preDispatchDelayMs = 0L
        )

        scheduler.start(
            intervalMinutes = 1,
            fireImmediately = true,
            onDispatchClick = {
                attempts++
                false
            },
            onCountdownTick = {}
        )

        runCurrent()
        assertEquals(1, attempts)
        assertFalse(scheduler.isRunning)

        advanceTimeBy(5 * 60_000L)
        runCurrent()
        assertEquals(1, attempts)
    }

    @Test
    fun `countdown ticks fire at exact second boundaries`() {
        assertEquals(0L, ClickScheduler.computeNextSleepMs(0L))
        assertEquals(500L, ClickScheduler.computeNextSleepMs(500L))
        assertEquals(1000L, ClickScheduler.computeNextSleepMs(1000L))
        assertEquals(250L, ClickScheduler.computeNextSleepMs(4250L))
        assertEquals(1000L, ClickScheduler.computeNextSleepMs(60_000L))
    }
}
