package com.arun.autoclick.domain

import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CoordinateUtilsTest {

    @Test
    fun `orientation keys are distinct for portrait and landscape`() {
        val portraitKey = CoordinateUtils.orientationKey(Configuration.ORIENTATION_PORTRAIT)
        val landscapeKey = CoordinateUtils.orientationKey(Configuration.ORIENTATION_LANDSCAPE)
        assertNotEquals(portraitKey, landscapeKey)
        assertEquals("portrait", portraitKey)
        assertEquals("landscape", landscapeKey)
    }

    @Test
    fun `defaultCenter returns midpoint of screen`() {
        assertEquals(ScreenPoint(1280, 800), CoordinateUtils.defaultCenter(2560, 1600))
    }

    @Test
    fun `clampPoint restricts coordinates within valid pixel bounds`() {
        assertEquals(
            ScreenPoint(0, 0),
            CoordinateUtils.clampPoint(-50f, -10f, 1920, 1200)
        )
        assertEquals(
            ScreenPoint(1919, 1199),
            CoordinateUtils.clampPoint(2500f, 1800f, 1920, 1200)
        )
        assertEquals(
            ScreenPoint(420, 615),
            CoordinateUtils.clampPoint(420.4f, 614.6f, 1920, 1200)
        )
    }

    @Test
    fun `reticleTopLeftForCenter shifts by half reticle size`() {
        assertEquals(
            ScreenPoint(450, 250),
            CoordinateUtils.reticleTopLeftForCenter(ScreenPoint(500, 300), reticleSizePx = 100)
        )
    }

    @Test
    fun `clampWindowPosition keeps control bar inside rotated tablet screen`() {
        // Suppose bar was at x=2200 in landscape (2560x1600), now rotated to portrait (1600x2560)
        val clamped = CoordinateUtils.clampWindowPosition(
            x = 2200,
            y = 100,
            viewWidth = 300,
            viewHeight = 80,
            screenWidth = 1600,
            screenHeight = 2560,
            marginPx = 16
        )
        assertEquals(ScreenPoint(1284, 100), clamped)
    }
}
