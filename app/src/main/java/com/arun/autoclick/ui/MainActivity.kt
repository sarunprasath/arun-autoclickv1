package com.arun.autoclick.ui

import android.Manifest
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.arun.autoclick.R
import com.arun.autoclick.data.AppPreferences
import com.arun.autoclick.databinding.ActivityMainBinding
import com.arun.autoclick.domain.IntervalValidator
import com.arun.autoclick.permissions.PermissionHelper
import com.arun.autoclick.service.OverlayForegroundService
import com.arun.autoclick.service.ServiceStateBus
import kotlinx.coroutines.launch

/**
 * Permission onboarding & configuration dashboard (FR-1, FR-2, AC-1, AC-6).
 *
 * Adapts automatically between a single-column layout on compact screens and a
 * two-pane dashboard on Android tablets (sw600dp).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var preferences: AppPreferences

    private var isIntervalValid: Boolean = true

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                startActivity(PermissionHelper.createNotificationSettingsIntent(this))
            }
            refreshPermissionStates()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        preferences = AppPreferences(this)

        setupPermissionActions()
        setupConfigurationInputs()
        observeServiceState()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStates()
        refreshSavedTargetLabel()
    }

    private fun setupPermissionActions() {
        val perms = binding.includePermissions

        perms.btnGrantOverlay.setOnClickListener {
            startActivity(PermissionHelper.createOverlayPermissionIntent(this))
        }

        perms.btnGrantAccessibility.setOnClickListener {
            startActivity(PermissionHelper.createAccessibilitySettingsIntent())
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.rowNotificationPermission.visibility = View.VISIBLE
            perms.btnGrantNotifications.setOnClickListener {
                if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else if (!PermissionHelper.hasNotificationPermission(this)) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    startActivity(PermissionHelper.createNotificationSettingsIntent(this))
                }
            }
        } else {
            perms.rowNotificationPermission.visibility = View.GONE
        }
    }

    private fun setupConfigurationInputs() {
        val cfg = binding.includeConfiguration

        // Restore persisted values (FR-2.3, AC-6)
        cfg.etInterval.setText(preferences.intervalMinutes.toString())
        cfg.switchFireImmediately.isChecked = preferences.fireImmediately
        cfg.switchKeepScreenAwake.isChecked = preferences.keepScreenAwake
        cfg.switchVolumeStop.isChecked = preferences.volumeKeyStopEnabled

        cfg.etInterval.doAfterTextChanged { editable ->
            validateAndPersistInterval(editable?.toString())
        }

        val presets = listOf(
            cfg.chip1m to 1,
            cfg.chip2m to 2,
            cfg.chip5m to 5,
            cfg.chip10m to 10,
            cfg.chip30m to 30,
            cfg.chip60m to 60
        )
        presets.forEach { (chip, minutes) ->
            chip.setOnClickListener {
                cfg.etInterval.setText(minutes.toString())
                cfg.etInterval.setSelection(cfg.etInterval.text?.length ?: 0)
            }
        }

        cfg.switchFireImmediately.setOnCheckedChangeListener { _, isChecked ->
            preferences.fireImmediately = isChecked
        }

        cfg.switchKeepScreenAwake.setOnCheckedChangeListener { _, isChecked ->
            preferences.keepScreenAwake = isChecked
        }

        cfg.switchVolumeStop.setOnCheckedChangeListener { _, isChecked ->
            preferences.volumeKeyStopEnabled = isChecked
        }

        cfg.btnLaunchOverlay.setOnClickListener {
            onLaunchOverlayClicked()
        }

        cfg.btnStopOverlay.setOnClickListener {
            startService(OverlayForegroundService.createCloseIntent(this))
        }

        validateAndPersistInterval(cfg.etInterval.text?.toString())
    }

    private fun observeServiceState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ServiceStateBus.state.collect { state ->
                    binding.tvOverlayActiveBanner.visibility =
                        if (state.isOverlayActive) View.VISIBLE else View.GONE
                    binding.includeConfiguration.btnStopOverlay.visibility =
                        if (state.isOverlayActive) View.VISIBLE else View.GONE
                    refreshPermissionStates()
                    refreshSavedTargetLabel()
                }
            }
        }
    }

    private fun validateAndPersistInterval(rawText: String?): Boolean {
        val cfg = binding.includeConfiguration
        when (val result = IntervalValidator.validate(rawText)) {
            is IntervalValidator.ValidationResult.Valid -> {
                cfg.tilInterval.error = null
                preferences.intervalMinutes = result.minutes
                isIntervalValid = true
            }

            is IntervalValidator.ValidationResult.Invalid -> {
                cfg.tilInterval.error = when (result.reason) {
                    IntervalValidator.InvalidReason.EMPTY -> getString(R.string.error_interval_empty)
                    IntervalValidator.InvalidReason.NOT_A_NUMBER -> getString(R.string.error_interval_invalid)
                    IntervalValidator.InvalidReason.TOO_SMALL -> getString(R.string.error_interval_too_small)
                    IntervalValidator.InvalidReason.TOO_LARGE -> getString(R.string.error_interval_too_large)
                }
                isIntervalValid = false
            }
        }
        updateLaunchButtonEnabled()
        return isIntervalValid
    }

    private fun refreshPermissionStates() {
        val perms = binding.includePermissions

        val hasOverlay = PermissionHelper.hasOverlayPermission(this)
        updateStatusBadge(
            badge = perms.tvOverlayStatus,
            isGranted = hasOverlay,
            isOptional = false
        )
        perms.btnGrantOverlay.visibility = if (hasOverlay) View.GONE else View.VISIBLE

        val hasAccessibility = PermissionHelper.isAccessibilityServiceEnabled(this)
        updateStatusBadge(
            badge = perms.tvAccessibilityStatus,
            isGranted = hasAccessibility,
            isOptional = false
        )
        perms.btnGrantAccessibility.visibility = if (hasAccessibility) View.GONE else View.VISIBLE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotifications = PermissionHelper.hasNotificationPermission(this)
            updateStatusBadge(
                badge = perms.tvNotificationStatus,
                isGranted = hasNotifications,
                isOptional = true
            )
            perms.btnGrantNotifications.visibility = if (hasNotifications) View.GONE else View.VISIBLE
        }

        val allMandatoryGranted = hasOverlay && hasAccessibility
        binding.includeConfiguration.tvPermissionHint.visibility =
            if (allMandatoryGranted) View.GONE else View.VISIBLE

        updateLaunchButtonEnabled()
    }

    private fun updateStatusBadge(badge: TextView, isGranted: Boolean, isOptional: Boolean) {
        when {
            isGranted -> {
                badge.setText(R.string.status_granted)
                badge.setBackgroundResource(R.drawable.bg_status_chip_granted)
                badge.setTextColor(ContextCompat.getColor(this, R.color.status_granted_text))
            }

            isOptional -> {
                badge.setText(R.string.status_recommended)
                badge.setBackgroundResource(R.drawable.bg_status_chip_optional)
                badge.setTextColor(ContextCompat.getColor(this, R.color.status_optional_text))
            }

            else -> {
                badge.setText(R.string.status_required)
                badge.setBackgroundResource(R.drawable.bg_status_chip_missing)
                badge.setTextColor(ContextCompat.getColor(this, R.color.status_missing_text))
            }
        }
    }

    private fun updateLaunchButtonEnabled() {
        val allMandatoryGranted = PermissionHelper.hasAllMandatoryPermissions(this)
        binding.includeConfiguration.btnLaunchOverlay.isEnabled =
            allMandatoryGranted && isIntervalValid
    }

    private fun refreshSavedTargetLabel() {
        val orientation = resources.configuration.orientation
        val orientationName = if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
            getString(R.string.orientation_landscape)
        } else {
            getString(R.string.orientation_portrait)
        }
        val savedPoint = preferences.getTargetPoint(orientation)
        binding.includeConfiguration.tvSavedTarget.text = if (savedPoint != null) {
            getString(R.string.saved_target_format, orientationName, savedPoint.x, savedPoint.y)
        } else {
            getString(R.string.saved_target_default, orientationName)
        }
    }

    private fun onLaunchOverlayClicked() {
        if (!PermissionHelper.hasAllMandatoryPermissions(this)) {
            refreshPermissionStates()
            return
        }
        if (!validateAndPersistInterval(binding.includeConfiguration.etInterval.text?.toString())) {
            return
        }

        val intent = OverlayForegroundService.createLaunchIntent(this)
        ContextCompat.startForegroundService(this, intent)

        // Minimize app so user immediately lands on the target app to position the reticle (Section 4)
        moveTaskToBack(true)
    }
}
