package com.arun.autoclick.domain

import android.content.res.Configuration
import kotlin.math.roundToInt

/**
 * Represents an absolute screen coordinate in physical pixels.
 */
data class ScreenPoint(
    val x: Int,
    val y: Int
)

/**
 * Utilities for clamping tap coordinates and window positions across orientations.
 */
object CoordinateUtils {

    fun orientationKey(orientation: Int): String = when (orientation) {
        Configuration.ORIENTATION_LANDSCAPE -> "landscape"
        else -> "portrait"
    }

    fun defaultCenter(screenWidth: Int, screenHeight: Int): ScreenPoint {
        val safeW = screenWidth.coerceAtLeast(1)
        val safeH = screenHeight.coerceAtLeast(1)
        return ScreenPoint(x = safeW / 2, y = safeH / 2)
    }

    fun clampPoint(x: Float, y: Float, screenWidth: Int, screenHeight: Int): ScreenPoint {
        val maxX = (screenWidth - 1).coerceAtLeast(0)
        val maxY = (screenHeight - 1).coerceAtLeast(0)
        return ScreenPoint(
            x = x.roundToInt().coerceIn(0, maxX),
            y = y.roundToInt().coerceIn(0, maxY)
        )
    }

    fun clampPoint(point: ScreenPoint, screenWidth: Int, screenHeight: Int): ScreenPoint {
        val maxX = (screenWidth - 1).coerceAtLeast(0)
        val maxY = (screenHeight - 1).coerceAtLeast(0)
        return ScreenPoint(
            x = point.x.coerceIn(0, maxX),
            y = point.y.coerceIn(0, maxY)
        )
    }

    /**
     * Converts a desired reticle center (tapX, tapY) into the WindowManager top-left (x, y)
     * for a square reticle of size [reticleSizePx].
     */
    fun reticleTopLeftForCenter(center: ScreenPoint, reticleSizePx: Int): ScreenPoint {
        val half = reticleSizePx / 2
        return ScreenPoint(
            x = center.x - half,
            y = center.y - half
        )
    }

    /**
     * Clamps a floating toolbar's top-left corner so it stays fully visible inside screen bounds.
     */
    fun clampWindowPosition(
        x: Int,
        y: Int,
        viewWidth: Int,
        viewHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
        marginPx: Int = 0
    ): ScreenPoint {
        val minX = marginPx.coerceAtLeast(0)
        val minY = marginPx.coerceAtLeast(0)
        val maxX = (screenWidth - viewWidth - marginPx).coerceAtLeast(minX)
        val maxY = (screenHeight - viewHeight - marginPx).coerceAtLeast(minY)
        return ScreenPoint(
            x = x.coerceIn(minX, maxX),
            y = y.coerceIn(minY, maxY)
        )
    }
}
