package com.arun.autoclick.data

import android.content.SharedPreferences
import android.content.res.Configuration
import com.arun.autoclick.domain.IntervalValidator
import com.arun.autoclick.domain.ScreenPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPreferencesTest {

    @Test
    fun `AC-6 persists interval options and per-orientation coordinates`() {
        val backingPrefs = InMemorySharedPreferences()
        val firstSession = AppPreferences(backingPrefs)

        // Defaults
        assertEquals(IntervalValidator.DEFAULT_INTERVAL_MINUTES, firstSession.intervalMinutes)
        assertTrue(firstSession.fireImmediately)
        assertFalse(firstSession.keepScreenAwake)
        assertTrue(firstSession.volumeKeyStopEnabled)
        assertNull(firstSession.getTargetPoint(Configuration.ORIENTATION_PORTRAIT))
        assertNull(firstSession.getTargetPoint(Configuration.ORIENTATION_LANDSCAPE))

        // Persist user choices
        firstSession.intervalMinutes = 12
        firstSession.fireImmediately = false
        firstSession.keepScreenAwake = true
        firstSession.volumeKeyStopEnabled = false
        firstSession.saveTargetPoint(Configuration.ORIENTATION_PORTRAIT, ScreenPoint(410, 920))
        firstSession.saveTargetPoint(Configuration.ORIENTATION_LANDSCAPE, ScreenPoint(1450, 620))

        // Simulate app restart with a fresh AppPreferences instance reading the same store
        val reopenedSession = AppPreferences(backingPrefs)
        assertEquals(12, reopenedSession.intervalMinutes)
        assertFalse(reopenedSession.fireImmediately)
        assertTrue(reopenedSession.keepScreenAwake)
        assertFalse(reopenedSession.volumeKeyStopEnabled)
        assertEquals(
            ScreenPoint(410, 920),
            reopenedSession.getTargetPoint(Configuration.ORIENTATION_PORTRAIT)
        )
        assertEquals(
            ScreenPoint(1450, 620),
            reopenedSession.getTargetPoint(Configuration.ORIENTATION_LANDSCAPE)
        )
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val map = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            map[key] as? MutableSet<String> ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) map.clear()
                pending.forEach { (k, v) ->
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
    }
}
