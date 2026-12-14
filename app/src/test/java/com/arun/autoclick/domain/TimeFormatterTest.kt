package com.arun.autoclick.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatterTest {

    @Test
    fun `formats sub-hour countdowns as MM colon SS`() {
        assertEquals("00:00", TimeFormatter.formatCountdown(0L))
        assertEquals("00:00", TimeFormatter.formatCountdown(-500L))
        assertEquals("00:01", TimeFormatter.formatCountdown(1L))
        assertEquals("00:01", TimeFormatter.formatCountdown(1000L))
        assertEquals("04:59", TimeFormatter.formatCountdown(299_000L))
        assertEquals("05:00", TimeFormatter.formatCountdown(300_000L))
    }

    @Test
    fun `formats hour or longer countdowns as HH colon MM colon SS`() {
        assertEquals("01:00:00", TimeFormatter.formatCountdown(3_600_000L))
        assertEquals("01:05:09", TimeFormatter.formatCountdown((3600 + 309) * 1000L))
        assertEquals("24:00:00", TimeFormatter.formatCountdown(1440 * 60_000L))
    }
}
