package com.arun.autoclick.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.TextView
import com.arun.autoclick.R
import com.arun.autoclick.domain.CoordinateUtils
import com.arun.autoclick.domain.ScreenPoint
import com.arun.autoclick.domain.TimeFormatter
import kotlin.math.roundToInt

/**
 * Manages the two system overlay windows:
 * 1. The draggable Target Reticle (switches to FLAG_NOT_TOUCHABLE click-through mode while running).
 * 2. The draggable Floating Control Widget (Play/Stop, Countdown, Close) with >= 48dp touch targets.
 */
class OverlayController(
    private val context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onPlayStopClicked()
        fun onCloseClicked()
        fun onTargetMoved(center: ScreenPoint)
    }

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density
    private val reticleSizePx = (RETICLE_SIZE_DP * density).roundToInt()

    private var reticleView: ReticleView? = null
    private var reticleParams: WindowManager.LayoutParams? = null

    private var controlBarView: View? = null
    private var controlBarParams: WindowManager.LayoutParams? = null
    private var btnPlayStop: ImageButton? = null
    private var btnClose: ImageButton? = null
    private var tvCountdown: TextView? = null
    private var tvStateLabel: TextView? = null

    private var isRunning: Boolean = false
    private var configuredIntervalMinutes: Int = 1
    private var lastKnownTapCenter: ScreenPoint = ScreenPoint(0, 0)

    val isShowing: Boolean
        get() = reticleView != null || controlBarView != null

    fun show(initialTarget: ScreenPoint?, intervalMinutes: Int) {
        configuredIntervalMinutes = intervalMinutes
        val (screenW, screenH) = getScreenSize()
        val target = if (initialTarget != null) {
            CoordinateUtils.clampPoint(initialTarget, screenW, screenH)
        } else {
            CoordinateUtils.defaultCenter(screenW, screenH)
        }
        lastKnownTapCenter = target

        if (reticleView == null) {
            attachReticle(target)
        } else {
            moveReticleToCenter(target)
        }

        if (controlBarView == null) {
            attachControlBar(screenH)
        }

        updateStoppedStateUI(pausedLabel = null)
    }

    fun dismiss() {
        reticleView?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
        }
        controlBarView?.let { view ->
            runCatching { windowManager.removeViewImmediate(view) }
        }
        reticleView = null
        reticleParams = null
        controlBarView = null
        controlBarParams = null
        btnPlayStop = null
        btnClose = null
        tvCountdown = null
        tvStateLabel = null
        isRunning = false
    }

    fun updateIntervalMinutes(intervalMinutes: Int) {
        configuredIntervalMinutes = intervalMinutes
        if (!isRunning) {
            updateStoppedStateUI(pausedLabel = null)
        }
    }

    /**
     * Toggles between Positioning Mode (touchable reticle) and Running Mode (click-through reticle).
     */
    fun setRunningMode(running: Boolean, keepScreenAwake: Boolean, pausedLabel: String? = null) {
        isRunning = running

        reticleView?.setRunningMode(running)
        val rParams = reticleParams
        val rView = reticleView
        if (rParams != null && rView != null) {
            rParams.flags = if (running) {
                RETICLE_FLAGS_CLICK_THROUGH
            } else {
                RETICLE_FLAGS_POSITIONING
            }
            // Keep alpha safely below Android 12+ obscuring-touch threshold during click-through
            rParams.alpha = if (running) ALPHA_CLICK_THROUGH else ALPHA_POSITIONING
            runCatching { windowManager.updateViewLayout(rView, rParams) }
        }

        val cParams = controlBarParams
        val cView = controlBarView
        if (cParams != null && cView != null) {
            cParams.flags = if (running && keepScreenAwake) {
                CONTROL_BAR_FLAGS or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            } else {
                CONTROL_BAR_FLAGS
            }
            runCatching { windowManager.updateViewLayout(cView, cParams) }
        }

        if (running) {
            btnPlayStop?.apply {
                setBackgroundResource(R.drawable.bg_circle_stop)
                setImageResource(R.drawable.ic_stop)
                contentDescription = context.getString(R.string.cd_stop_clicking)
            }
            tvStateLabel?.text = context.getString(R.string.floating_status_running)
        } else {
            updateStoppedStateUI(pausedLabel)
        }
    }

    fun updateCountdown(remainingMs: Long) {
        tvCountdown?.text = TimeFormatter.formatCountdown(remainingMs)
    }

    fun pulseReticleFeedback() {
        reticleView?.pulseClickFeedback()
    }

    /**
     * Returns the exact screen pixel coordinate at the visual center of the reticle crosshair.
     */
    fun getCurrentTapCoordinates(): ScreenPoint {
        val (screenW, screenH) = getScreenSize()
        val view = reticleView
        if (view != null && view.isAttachedToWindow && view.width > 0 && view.height > 0) {
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            val centerX = location[0] + view.width / 2f
            val centerY = location[1] + view.height / 2f
            val clamped = CoordinateUtils.clampPoint(centerX, centerY, screenW, screenH)
            lastKnownTapCenter = clamped
            return clamped
        }
        return CoordinateUtils.clampPoint(lastKnownTapCenter, screenW, screenH)
    }

    /**
     * Repositions the reticle and clamps the floating toolbar after a Portrait <-> Landscape rotation.
     */
    fun repositionForOrientation(savedPointForNewOrientation: ScreenPoint?) {
        val (screenW, screenH) = getScreenSize()
        val target = if (savedPointForNewOrientation != null) {
            CoordinateUtils.clampPoint(savedPointForNewOrientation, screenW, screenH)
        } else {
            CoordinateUtils.defaultCenter(screenW, screenH)
        }
        lastKnownTapCenter = target
        moveReticleToCenter(target)

        // Keep floating control bar comfortably inside the new screen bounds
        val cView = controlBarView
        val cParams = controlBarParams
        if (cView != null && cParams != null) {
            val margin = (12 * density).roundToInt()
            val viewW = cView.width.takeIf { it > 0 } ?: (240 * density).roundToInt()
            val viewH = cView.height.takeIf { it > 0 } ?: (64 * density).roundToInt()
            val clampedPos = CoordinateUtils.clampWindowPosition(
                x = cParams.x,
                y = cParams.y,
                viewWidth = viewW,
                viewHeight = viewH,
                screenWidth = screenW,
                screenHeight = screenH,
                marginPx = margin
            )
            cParams.x = clampedPos.x
            cParams.y = clampedPos.y
            runCatching { windowManager.updateViewLayout(cView, cParams) }
        }
    }

    fun getScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachReticle(center: ScreenPoint) {
        val topLeft = CoordinateUtils.reticleTopLeftForCenter(center, reticleSizePx)
        val params = WindowManager.LayoutParams(
            reticleSizePx,
            reticleSizePx,
            overlayWindowType(),
            RETICLE_FLAGS_POSITIONING,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = topLeft.x
            y = topLeft.y
            alpha = ALPHA_POSITIONING
            applyCutoutMode(this)
        }

        val view = ReticleView(context)
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        view.setOnTouchListener { _, event ->
            if (isRunning) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val (screenW, screenH) = getScreenSize()
                    val half = reticleSizePx / 2
                    val newX = (initialX + (event.rawX - initialTouchX)).roundToInt()
                        .coerceIn(-half, screenW - 1 - half)
                    val newY = (initialY + (event.rawY - initialTouchY)).roundToInt()
                        .coerceIn(-half, screenH - 1 - half)
                    params.x = newX
                    params.y = newY
                    runCatching { windowManager.updateViewLayout(view, params) }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val centerPoint = getCurrentTapCoordinates()
                    listener.onTargetMoved(centerPoint)
                    true
                }

                else -> false
            }
        }

        reticleView = view
        reticleParams = params
        windowManager.addView(view, params)
        alignReticleAfterLayout(view, params, center)
    }

    private fun moveReticleToCenter(center: ScreenPoint) {
        val view = reticleView ?: return
        val params = reticleParams ?: return
        val topLeft = CoordinateUtils.reticleTopLeftForCenter(center, reticleSizePx)
        params.x = topLeft.x
        params.y = topLeft.y
        runCatching { windowManager.updateViewLayout(view, params) }
        alignReticleAfterLayout(view, params, center)
    }

    /**
     * Corrects any subtle OEM window-origin offset (such as status bar or display cutout inset)
     * so the visual crosshair center lands on the exact target physical pixel.
     */
    private fun alignReticleAfterLayout(
        view: ReticleView,
        params: WindowManager.LayoutParams,
        desiredCenter: ScreenPoint
    ) {
        view.post {
            if (!view.isAttachedToWindow || view.width == 0 || view.height == 0) return@post
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            val actualCenterX = loc[0] + view.width / 2
            val actualCenterY = loc[1] + view.height / 2
            val dx = desiredCenter.x - actualCenterX
            val dy = desiredCenter.y - actualCenterY
            if (dx != 0 || dy != 0) {
                params.x += dx
                params.y += dy
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun attachControlBar(screenH: Int) {
        val themedContext = ContextThemeWrapper(context, R.style.Theme_AutoSingleClick)
        val view = LayoutInflater.from(themedContext).inflate(R.layout.view_floating_controls, null)

        val margin = (20 * density).roundToInt()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            CONTROL_BAR_FLAGS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = margin
            y = (screenH * 0.14f).roundToInt().coerceAtLeast(margin)
            applyCutoutMode(this)
        }

        val dragHandle = view.findViewById<View>(R.id.ivDragHandle)
        val statusContainer = view.findViewById<View>(R.id.statusContainer)
        btnPlayStop = view.findViewById(R.id.btnPlayStop)
        btnClose = view.findViewById(R.id.btnClose)
        tvCountdown = view.findViewById(R.id.tvCountdown)
        tvStateLabel = view.findViewById(R.id.tvStateLabel)

        btnPlayStop?.setOnClickListener { listener.onPlayStopClicked() }
        btnClose?.setOnClickListener { listener.onCloseClicked() }

        val dragListener = createControlBarDragListener(view, params)
        dragHandle.setOnTouchListener(dragListener)
        statusContainer.setOnTouchListener(dragListener)

        controlBarView = view
        controlBarParams = params
        windowManager.addView(view, params)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createControlBarDragListener(
        rootView: View,
        params: WindowManager.LayoutParams
    ): View.OnTouchListener {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        return View.OnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val (screenW, screenH) = getScreenSize()
                    val clamped = CoordinateUtils.clampWindowPosition(
                        x = (initialX + (event.rawX - initialTouchX)).roundToInt(),
                        y = (initialY + (event.rawY - initialTouchY)).roundToInt(),
                        viewWidth = rootView.width,
                        viewHeight = rootView.height,
                        screenWidth = screenW,
                        screenHeight = screenH,
                        marginPx = (8 * density).roundToInt()
                    )
                    params.x = clamped.x
                    params.y = clamped.y
                    runCatching { windowManager.updateViewLayout(rootView, params) }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    private fun updateStoppedStateUI(pausedLabel: String?) {
        btnPlayStop?.apply {
            setBackgroundResource(R.drawable.bg_circle_play)
            setImageResource(R.drawable.ic_play)
            contentDescription = context.getString(R.string.cd_start_clicking)
        }
        tvCountdown?.text = TimeFormatter.formatCountdown(configuredIntervalMinutes * 60_000L)
        tvStateLabel?.text = pausedLabel
            ?: context.getString(R.string.floating_status_ready, configuredIntervalMinutes)
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun applyCutoutMode(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    companion object {
        private const val RETICLE_SIZE_DP = 68
        private const val ALPHA_POSITIONING = 0.95f
        private const val ALPHA_CLICK_THROUGH = 0.72f

        private const val RETICLE_FLAGS_POSITIONING =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        private const val RETICLE_FLAGS_CLICK_THROUGH =
            RETICLE_FLAGS_POSITIONING or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

        private const val CONTROL_BAR_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    }
}
