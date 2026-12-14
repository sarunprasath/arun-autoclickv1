package com.arun.autoclick.ui.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.arun.autoclick.R

/**
 * Semi-transparent circular target crosshair overlay (FR-3.1, FR-5.3).
 *
 * Visually distinguishes Positioning Mode (draggable) vs Click-Through Running Mode,
 * and pulses for 200ms whenever a simulated tap is dispatched.
 */
class ReticleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val positioningColor = ContextCompat.getColor(context, R.color.reticle_positioning)
    private val runningColor = ContextCompat.getColor(context, R.color.reticle_running)
    private val pulseColor = ContextCompat.getColor(context, R.color.reticle_pulse)

    private var isRunningMode: Boolean = false
    private var pulseProgress: Float = 0f
    private var pulseAnimator: ValueAnimator? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(170, 0, 0, 0)
        strokeWidth = 5f * density
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.75f * density
    }

    private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.75f * density
        strokeCap = Paint.Cap.ROUND
    }

    private val centerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val pulseRipplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = pulseColor
        strokeWidth = 3f * density
    }

    init {
        contentDescription = context.getString(R.string.cd_target_reticle)
    }

    fun setRunningMode(running: Boolean) {
        if (isRunningMode != running) {
            isRunningMode = running
            invalidate()
        }
    }

    /**
     * Triggers a 200ms visual highlight pulse whenever a tap is dispatched (FR-5.3).
     */
    fun pulseClickFeedback() {
        pulseAnimator?.cancel()
        pulseAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = PULSE_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                pulseProgress = animator.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val maxRadius = (minOf(width, height) / 2f) - (4f * density)
        if (maxRadius <= 0f) return

        val outerRadius = maxRadius * 0.78f
        val innerGap = 6f * density
        val crosshairOuter = maxRadius * 0.94f

        val baseColor = if (isRunningMode) runningColor else positioningColor
        val activeColor = if (pulseProgress > 0.05f) blendColors(baseColor, pulseColor, pulseProgress) else baseColor

        // Semi-transparent center disc
        fillPaint.color = Color.argb(
            if (pulseProgress > 0.05f) (75 + (70 * pulseProgress).toInt()) else 42,
            Color.red(activeColor),
            Color.green(activeColor),
            Color.blue(activeColor)
        )
        canvas.drawCircle(cx, cy, outerRadius, fillPaint)

        // Contrast halo + primary outer ring
        canvas.drawCircle(cx, cy, outerRadius, haloPaint)
        ringPaint.color = activeColor
        ringPaint.strokeWidth = (2.75f + 1.5f * pulseProgress) * density
        canvas.drawCircle(cx, cy, outerRadius, ringPaint)

        // Expanding pulse ripple during tap dispatch
        if (pulseProgress > 0.02f) {
            val rippleRadius = outerRadius + (maxRadius - outerRadius) * (1f - pulseProgress)
            pulseRipplePaint.alpha = (230 * pulseProgress).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, rippleRadius, pulseRipplePaint)
        }

        // Crosshair segments leaving a small gap around the exact center pixel
        crosshairPaint.color = Color.argb(180, 0, 0, 0)
        crosshairPaint.strokeWidth = 3.2f * density
        drawCrosshairLines(canvas, cx, cy, innerGap, crosshairOuter, crosshairPaint)

        crosshairPaint.color = activeColor
        crosshairPaint.strokeWidth = 1.75f * density
        drawCrosshairLines(canvas, cx, cy, innerGap, crosshairOuter, crosshairPaint)

        // Exact center tap pixel dot
        centerDotPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 3.2f * density, centerDotPaint)
        centerDotPaint.color = activeColor
        canvas.drawCircle(cx, cy, 2.0f * density, centerDotPaint)
    }

    private fun drawCrosshairLines(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        innerGap: Float,
        outerReach: Float,
        paint: Paint
    ) {
        canvas.drawLine(cx - outerReach, cy, cx - innerGap, cy, paint)
        canvas.drawLine(cx + innerGap, cy, cx + outerReach, cy, paint)
        canvas.drawLine(cx, cy - outerReach, cx, cy - innerGap, paint)
        canvas.drawLine(cx, cy + innerGap, cx, cy + outerReach, paint)
    }

    private fun blendColors(from: Int, to: Int, ratio: Float): Int {
        val clamped = ratio.coerceIn(0f, 1f)
        val inverse = 1f - clamped
        val r = (Color.red(from) * inverse + Color.red(to) * clamped).toInt()
        val g = (Color.green(from) * inverse + Color.green(to) * clamped).toInt()
        val b = (Color.blue(from) * inverse + Color.blue(to) * clamped).toInt()
        return Color.rgb(r, g, b)
    }

    companion object {
        const val PULSE_DURATION_MS = 200L
    }
}
