package com.arun.autoclick.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.arun.autoclick.R
import com.arun.autoclick.data.AppPreferences
import com.arun.autoclick.domain.ClickScheduler
import com.arun.autoclick.domain.ScreenPoint
import com.arun.autoclick.domain.TimeFormatter
import com.arun.autoclick.permissions.PermissionHelper
import com.arun.autoclick.ui.MainActivity
import com.arun.autoclick.ui.overlay.OverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Foreground Service managing the floating target reticle, control bar, monotonic click scheduler,
 * persistent status/failsafe notification, screen-off pause, and orientation-change safety pause.
 */
class OverlayForegroundService : Service(), OverlayController.Listener {

    private lateinit var preferences: AppPreferences
    private lateinit var overlayController: OverlayController
    private lateinit var notificationManager: NotificationManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var scheduler: ClickScheduler

    private var currentOrientation: Int = Configuration.ORIENTATION_UNDEFINED
    private var lastNotificationSecond: Long = -1L
    private var isScreenReceiverRegistered: Boolean = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && scheduler.isRunning) {
                stopClicking(
                    reason = PauseReason.SCREEN_OFF,
                    showToastMessage = null
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        overlayController = OverlayController(this, this)
        scheduler = ClickScheduler(serviceScope)
        currentOrientation = resources.configuration.orientation

        ensureNotificationChannels()
        registerScreenOffReceiver()
        registerServiceCallbacks()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_CLICKING -> {
                stopClicking(reason = PauseReason.USER_STOPPED, showToastMessage = null)
                return START_STICKY
            }

            ACTION_CLOSE_OVERLAY -> {
                closeOverlayAndStopSelf()
                return START_NOT_STICKY
            }
        }

        // Verify mandatory permissions before showing overlay
        if (!PermissionHelper.hasOverlayPermission(this)) {
            Toast.makeText(this, R.string.toast_overlay_permission_missing, Toast.LENGTH_LONG).show()
            closeOverlayAndStopSelf()
            return START_NOT_STICKY
        }

        if (!PermissionHelper.isAccessibilityServiceEnabled(this)) {
            Toast.makeText(this, R.string.toast_accessibility_missing, Toast.LENGTH_LONG).show()
            closeOverlayAndStopSelf()
            return START_NOT_STICKY
        }

        startAsForeground(buildStatusNotification(remainingMs = null, pauseReason = PauseReason.NONE))

        val intervalMinutes = preferences.intervalMinutes
        val savedTarget = preferences.getTargetPoint(currentOrientation)
        if (!overlayController.isShowing) {
            overlayController.show(savedTarget, intervalMinutes)
        } else {
            overlayController.updateIntervalMinutes(intervalMinutes)
        }

        ServiceStateBus.setOverlayActive(true)
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.orientation != currentOrientation) {
            val wasRunning = scheduler.isRunning
            currentOrientation = newConfig.orientation

            // AC-5: Auto-pause clicking immediately on screen rotation to prevent unintended taps
            if (wasRunning) {
                stopClicking(
                    reason = PauseReason.ORIENTATION_CHANGED,
                    showToastMessage = getString(R.string.toast_paused_rotation)
                )
            }

            if (overlayController.isShowing) {
                val savedForNewOrientation = preferences.getTargetPoint(currentOrientation)
                overlayController.repositionForOrientation(savedForNewOrientation)
            }
        }
    }

    override fun onPlayStopClicked() {
        if (scheduler.isRunning) {
            stopClicking(reason = PauseReason.USER_STOPPED, showToastMessage = null)
        } else {
            startClicking()
        }
    }

    override fun onCloseClicked() {
        closeOverlayAndStopSelf()
    }

    override fun onTargetMoved(center: ScreenPoint) {
        preferences.saveTargetPoint(currentOrientation, center)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scheduler.stop()
        overlayController.dismiss()
        ServiceStateBus.onAccessibilityDisconnected = null
        ServiceStateBus.onVolumeKeyEmergencyStop = null
        ServiceStateBus.setOverlayActive(false)

        if (isScreenReceiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            isScreenReceiverRegistered = false
        }

        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startClicking() {
        val accessibilityService = AutoClickAccessibilityService.instance
        if (accessibilityService == null) {
            Toast.makeText(this, R.string.toast_accessibility_missing, Toast.LENGTH_LONG).show()
            handleAccessibilityLost()
            return
        }

        val intervalMinutes = preferences.intervalMinutes
        val fireImmediately = preferences.fireImmediately
        val keepScreenAwake = preferences.keepScreenAwake

        // Persist the exact reticle center before locking into Click-Through Mode
        val target = overlayController.getCurrentTapCoordinates()
        preferences.saveTargetPoint(currentOrientation, target)

        // Switch reticle to FLAG_NOT_TOUCHABLE (AC-3)
        overlayController.setRunningMode(running = true, keepScreenAwake = keepScreenAwake)
        ServiceStateBus.setClickingRunning(true)

        lastNotificationSecond = -1L
        updateNotification(
            buildStatusNotification(
                remainingMs = intervalMinutes * ClickScheduler.MILLIS_PER_MINUTE,
                pauseReason = PauseReason.NONE
            )
        )

        scheduler.start(
            intervalMinutes = intervalMinutes,
            fireImmediately = fireImmediately,
            onDispatchClick = { dispatchConfiguredClick() },
            onCountdownTick = { remainingMs ->
                overlayController.updateCountdown(remainingMs)
                val roundedSeconds = (remainingMs + 999L) / 1000L
                if (roundedSeconds != lastNotificationSecond) {
                    lastNotificationSecond = roundedSeconds
                    updateNotification(
                        buildStatusNotification(
                            remainingMs = remainingMs,
                            pauseReason = PauseReason.NONE
                        )
                    )
                }
            }
        )
    }

    private fun dispatchConfiguredClick(): Boolean {
        val accessibilityService = AutoClickAccessibilityService.instance
        if (accessibilityService == null) {
            handleAccessibilityLost()
            return false
        }

        val tapPoint = overlayController.getCurrentTapCoordinates()
        val accepted = accessibilityService.dispatchSingleTap(
            x = tapPoint.x.toFloat(),
            y = tapPoint.y.toFloat()
        )
        if (accepted) {
            overlayController.pulseReticleFeedback()
        }
        return true
    }

    private fun stopClicking(reason: PauseReason, showToastMessage: String?) {
        scheduler.stop()
        ServiceStateBus.setClickingRunning(false, pauseReason = reason)

        val pausedLabel = when (reason) {
            PauseReason.ORIENTATION_CHANGED,
            PauseReason.SCREEN_OFF,
            PauseReason.VOLUME_KEY_FAILSAFE -> getString(R.string.floating_status_paused)
            else -> null
        }

        if (overlayController.isShowing) {
            overlayController.setRunningMode(
                running = false,
                keepScreenAwake = false,
                pausedLabel = pausedLabel
            )
        }

        updateNotification(buildStatusNotification(remainingMs = null, pauseReason = reason))

        if (!showToastMessage.isNullOrEmpty()) {
            Toast.makeText(this, showToastMessage, Toast.LENGTH_LONG).show()
        }
    }

    private fun handleAccessibilityLost() {
        scheduler.stop()
        overlayController.dismiss()
        ServiceStateBus.setOverlayActive(false)
        postAccessibilityDisconnectedAlert()
        stopForegroundCompat()
        stopSelf()
    }

    private fun closeOverlayAndStopSelf() {
        scheduler.stop()
        overlayController.dismiss()
        ServiceStateBus.setOverlayActive(false)
        stopForegroundCompat()
        stopSelf()
    }

    private fun registerServiceCallbacks() {
        ServiceStateBus.onAccessibilityDisconnected = {
            handleAccessibilityLost()
        }
        ServiceStateBus.onVolumeKeyEmergencyStop = {
            if (scheduler.isRunning) {
                stopClicking(
                    reason = PauseReason.VOLUME_KEY_FAILSAFE,
                    showToastMessage = getString(R.string.toast_paused_volume)
                )
            }
        }
    }

    private fun registerScreenOffReceiver() {
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenOffReceiver, filter)
        }
        isScreenReceiverRegistered = true
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val statusChannel = NotificationChannel(
                CHANNEL_ID_STATUS,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }

            val alertChannel = NotificationChannel(
                CHANNEL_ID_ALERT,
                getString(R.string.notif_alert_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.notif_alert_channel_desc)
            }

            notificationManager.createNotificationChannel(statusChannel)
            notificationManager.createNotificationChannel(alertChannel)
        }
    }

    private fun buildStatusNotification(
        remainingMs: Long?,
        pauseReason: PauseReason
    ): Notification {
        val isRunning = scheduler.isRunning
        val intervalMinutes = preferences.intervalMinutes
        val target = overlayController.getCurrentTapCoordinates()

        val title = when {
            isRunning -> getString(R.string.notif_title_running)
            pauseReason != PauseReason.NONE && pauseReason != PauseReason.USER_STOPPED ->
                getString(R.string.notif_title_paused)
            else -> getString(R.string.notif_title_ready)
        }

        val text = when {
            isRunning -> getString(
                R.string.notif_text_running,
                TimeFormatter.formatCountdown(remainingMs ?: 0L),
                intervalMinutes,
                target.x,
                target.y
            )
            pauseReason == PauseReason.ORIENTATION_CHANGED ->
                getString(R.string.notif_text_paused_rotation)
            pauseReason == PauseReason.SCREEN_OFF ->
                getString(R.string.notif_text_paused_screen_off)
            pauseReason == PauseReason.VOLUME_KEY_FAILSAFE ->
                getString(R.string.notif_text_paused_volume)
            else -> getString(R.string.notif_text_ready, intervalMinutes)
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_APP,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            pendingIntentFlags()
        )

        val closeOverlayIntent = PendingIntent.getService(
            this,
            REQUEST_CLOSE_OVERLAY,
            Intent(this, OverlayForegroundService::class.java).setAction(ACTION_CLOSE_OVERLAY),
            pendingIntentFlags()
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID_STATUS)
            .setSmallIcon(R.drawable.ic_target)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (isRunning) {
            val stopClickingIntent = PendingIntent.getService(
                this,
                REQUEST_STOP_CLICKING,
                Intent(this, OverlayForegroundService::class.java).setAction(ACTION_STOP_CLICKING),
                pendingIntentFlags()
            )
            builder.addAction(
                R.drawable.ic_stop,
                getString(R.string.notif_action_stop),
                stopClickingIntent
            )
        }

        builder.addAction(
            R.drawable.ic_close,
            getString(R.string.notif_action_close),
            closeOverlayIntent
        )

        return builder.build()
    }

    private fun postAccessibilityDisconnectedAlert() {
        val openAppIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_APP_ALERT,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            pendingIntentFlags()
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID_ALERT)
            .setSmallIcon(R.drawable.ic_target)
            .setContentTitle(getString(R.string.notif_accessibility_lost_title))
            .setContentText(getString(R.string.notif_accessibility_lost_text))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(getString(R.string.notif_accessibility_lost_text))
            )
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        notificationManager.notify(NOTIFICATION_ID_ALERT, notification)
    }

    private fun startAsForeground(notification: Notification) {
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID_STATUS, notification, foregroundType)
    }

    private fun updateNotification(notification: Notification) {
        notificationManager.notify(NOTIFICATION_ID_STATUS, notification)
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun pendingIntentFlags(): Int {
        return PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }

    companion object {
        const val ACTION_LAUNCH_OVERLAY = "com.arun.autoclick.action.LAUNCH_OVERLAY"
        const val ACTION_STOP_CLICKING = "com.arun.autoclick.action.STOP_CLICKING"
        const val ACTION_CLOSE_OVERLAY = "com.arun.autoclick.action.CLOSE_OVERLAY"

        private const val CHANNEL_ID_STATUS = "auto_single_click_status"
        private const val CHANNEL_ID_ALERT = "auto_single_click_alerts"
        private const val NOTIFICATION_ID_STATUS = 1001
        private const val NOTIFICATION_ID_ALERT = 1002

        private const val REQUEST_OPEN_APP = 2001
        private const val REQUEST_STOP_CLICKING = 2002
        private const val REQUEST_CLOSE_OVERLAY = 2003
        private const val REQUEST_OPEN_APP_ALERT = 2004

        fun createLaunchIntent(context: Context): Intent {
            return Intent(context, OverlayForegroundService::class.java)
                .setAction(ACTION_LAUNCH_OVERLAY)
        }

        fun createCloseIntent(context: Context): Intent {
            return Intent(context, OverlayForegroundService::class.java)
                .setAction(ACTION_CLOSE_OVERLAY)
        }
    }
}
