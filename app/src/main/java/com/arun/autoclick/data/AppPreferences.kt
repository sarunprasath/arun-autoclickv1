package com.arun.autoclick.data

import android.content.Context
import android.content.SharedPreferences
import com.arun.autoclick.domain.CoordinateUtils
import com.arun.autoclick.domain.IntervalValidator
import com.arun.autoclick.domain.ScreenPoint

/**
 * Persists interval configuration, user options, and per-orientation target coordinates (FR-2.3, FR-3.4, AC-6).
 */
class AppPreferences(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    var intervalMinutes: Int
        get() = prefs.getInt(KEY_INTERVAL_MINUTES, IntervalValidator.DEFAULT_INTERVAL_MINUTES)
            .coerceIn(IntervalValidator.MIN_INTERVAL_MINUTES, IntervalValidator.MAX_INTERVAL_MINUTES)
        set(value) {
            val clamped = value.coerceIn(
                IntervalValidator.MIN_INTERVAL_MINUTES,
                IntervalValidator.MAX_INTERVAL_MINUTES
            )
            prefs.edit().putInt(KEY_INTERVAL_MINUTES, clamped).apply()
        }

    var fireImmediately: Boolean
        get() = prefs.getBoolean(KEY_FIRE_IMMEDIATELY, true)
        set(value) {
            prefs.edit().putBoolean(KEY_FIRE_IMMEDIATELY, value).apply()
        }

    var keepScreenAwake: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_AWAKE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_KEEP_SCREEN_AWAKE, value).apply()
        }

    var volumeKeyStopEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOLUME_STOP, true)
        set(value) {
            prefs.edit().putBoolean(KEY_VOLUME_STOP, value).apply()
        }

    fun getTargetPoint(orientation: Int): ScreenPoint? {
        val keyPrefix = CoordinateUtils.orientationKey(orientation)
        val xKey = "${KEY_TARGET_X_PREFIX}$keyPrefix"
        val yKey = "${KEY_TARGET_Y_PREFIX}$keyPrefix"
        if (!prefs.contains(xKey) || !prefs.contains(yKey)) {
            return null
        }
        return ScreenPoint(
            x = prefs.getInt(xKey, 0),
            y = prefs.getInt(yKey, 0)
        )
    }

    fun saveTargetPoint(orientation: Int, point: ScreenPoint) {
        val keyPrefix = CoordinateUtils.orientationKey(orientation)
        prefs.edit()
            .putInt("${KEY_TARGET_X_PREFIX}$keyPrefix", point.x)
            .putInt("${KEY_TARGET_Y_PREFIX}$keyPrefix", point.y)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "auto_single_click_prefs"
        private const val KEY_INTERVAL_MINUTES = "interval_minutes"
        private const val KEY_FIRE_IMMEDIATELY = "fire_immediately"
        private const val KEY_KEEP_SCREEN_AWAKE = "keep_screen_awake"
        private const val KEY_VOLUME_STOP = "volume_stop_enabled"
        private const val KEY_TARGET_X_PREFIX = "target_x_"
        private const val KEY_TARGET_Y_PREFIX = "target_y_"
    }
}
