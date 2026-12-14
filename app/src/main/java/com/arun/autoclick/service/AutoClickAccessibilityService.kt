package com.arun.autoclick.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.arun.autoclick.data.AppPreferences

/**
 * Accessibility Service responsible solely for dispatching single-tap gestures at user-selected
 * coordinates (FR-5.2) and optional hardware volume-key emergency stop (Section 5).
 *
 * Privacy guarantee (Section 6): canRetrieveWindowContent="false" in accessibility_service_config.xml;
 * this service never reads, logs, or transmits any screen content.
 */
class AutoClickAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var preferences: AppPreferences

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        ServiceStateBus.setAccessibilityConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally no-op: screen content is never inspected or collected.
    }

    override fun onInterrupt() {
        // No ongoing speech or feedback to interrupt.
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event != null &&
            event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            if (ServiceStateBus.isClickingRunning() && preferences.volumeKeyStopEnabled) {
                mainHandler.post {
                    ServiceStateBus.onVolumeKeyEmergencyStop?.invoke()
                }
                return true
            }
        }
        return super.onKeyEvent(event)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        notifyDisconnected()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        notifyDisconnected()
        super.onDestroy()
    }

    private fun notifyDisconnected() {
        if (instance === this) {
            instance = null
        }
        ServiceStateBus.setAccessibilityConnected(false)
        mainHandler.post {
            ServiceStateBus.onAccessibilityDisconnected?.invoke()
        }
    }

    /**
     * Dispatches a single tap gesture at absolute screen pixel ([x], [y]) using [dispatchGesture].
     *
     * @param x Horizontal screen pixel coordinate.
     * @param y Vertical screen pixel coordinate.
     * @param durationMs Tap contact duration (50ms–100ms recommended; defaults to 60ms).
     * @param onResult Optional callback invoked with true if completed, false if cancelled.
     * @return true if the gesture request was accepted by the framework.
     */
    fun dispatchSingleTap(
        x: Float,
        y: Float,
        durationMs: Long = DEFAULT_TAP_DURATION_MS,
        onResult: ((Boolean) -> Unit)? = null
    ): Boolean {
        val safeX = x.coerceAtLeast(0f)
        val safeY = y.coerceAtLeast(0f)
        val path = Path().apply {
            moveTo(safeX, safeY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        val callback = if (onResult != null) {
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    onResult(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    onResult(false)
                }
            }
        } else {
            null
        }

        return dispatchGesture(gesture, callback, null)
    }

    companion object {
        const val DEFAULT_TAP_DURATION_MS = 60L

        @Volatile
        var instance: AutoClickAccessibilityService? = null
            private set

        val isRunning: Boolean
            get() = instance != null
    }
}
