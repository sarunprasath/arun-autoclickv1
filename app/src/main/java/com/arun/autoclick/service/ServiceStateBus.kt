package com.arun.autoclick.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PauseReason {
    NONE,
    USER_STOPPED,
    ORIENTATION_CHANGED,
    SCREEN_OFF,
    VOLUME_KEY_FAILSAFE
}

data class OverlayServiceState(
    val isOverlayActive: Boolean = false,
    val isClickingRunning: Boolean = false,
    val isAccessibilityConnected: Boolean = false,
    val pauseReason: PauseReason = PauseReason.NONE
)

/**
 * Shared in-process state & event bridge between [OverlayForegroundService],
 * [AutoClickAccessibilityService], and [com.arun.autoclick.ui.MainActivity].
 */
object ServiceStateBus {
    private val _state = MutableStateFlow(OverlayServiceState())
    val state: StateFlow<OverlayServiceState> = _state.asStateFlow()

    @Volatile
    var onAccessibilityDisconnected: (() -> Unit)? = null

    @Volatile
    var onVolumeKeyEmergencyStop: (() -> Unit)? = null

    fun setOverlayActive(active: Boolean) {
        _state.value = _state.value.copy(
            isOverlayActive = active,
            isClickingRunning = if (active) _state.value.isClickingRunning else false,
            pauseReason = if (active) _state.value.pauseReason else PauseReason.NONE
        )
    }

    fun setClickingRunning(running: Boolean, pauseReason: PauseReason = PauseReason.NONE) {
        _state.value = _state.value.copy(
            isClickingRunning = running,
            pauseReason = if (running) PauseReason.NONE else pauseReason
        )
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _state.value = _state.value.copy(isAccessibilityConnected = connected)
    }

    fun isClickingRunning(): Boolean = _state.value.isClickingRunning
}
