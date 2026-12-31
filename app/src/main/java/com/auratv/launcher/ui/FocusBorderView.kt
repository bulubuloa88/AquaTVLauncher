package com.auratv.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.auratv.launcher.data.LauncherPrefs

// [v1.0.5] Custom View vẽ hiệu ứng viền quanh thẻ ứng dụng & thẻ Home Screen Channels:
// Hỗ trợ Viền tĩnh, Viền phát sáng nhịp (Pulse Glow), Viền cầu vồng xoay (RGB Aurora), và chế độ Sắp xếp (vàng cam).
class FocusBorderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var style: Int = LauncherPrefs.FOCUS_STYLE_PULSE
    private var accentColor: Int = 0xFF38BDF8.toInt()
    private var cornerRadiusPx: Float = 24f
    private var isActive: Boolean = false
    private var isReordering: Boolean = false

    private var animPhase: Float = 0f
    private var animator: ValueAnimator? = null

    private val rect = RectF()
    private val shaderMatrix = Matrix()
    private var sweepGradient: SweepGradient? = null

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
    }

    private val auroraColors = intArrayOf(
        0xFF38BDF8.toInt(),
        0xFFA855F7.toInt(),
        0xFFF43F5E.toInt(),
        0xFFF59E0B.toInt(),
        0xFF10B981.toInt(),
        0xFF38BDF8.toInt()
    )

    fun configure(style: Int, accentColor: Int, cornerRadiusPx: Float) {
        this.style = style
        this.accentColor = accentColor
        this.cornerRadiusPx = cornerRadiusPx
        invalidate()
    }

    fun setFocusedState(focused: Boolean, reordering: Boolean = false) {
        this.isActive = focused || reordering
        this.isReordering = reordering

        if (!isActive || (style == LauncherPrefs.FOCUS_STYLE_NONE && !reordering)) {
            stopAnim()
            visibility = INVISIBLE
            return
        }

        visibility = VISIBLE
        if (reordering || style == LauncherPrefs.FOCUS_STYLE_PULSE || style == LauncherPrefs.FOCUS_STYLE_AURORA) {
            startAnim()
        } else {
            stopAnim()
            invalidate()
        }
    }

    private fun startAnim() {
        if (animator?.isRunning == true) return
        val duration = if (style == LauncherPrefs.FOCUS_STYLE_AURORA && !isReordering) 2600L else 1400L
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            repeatCount = ValueAnimator.INFINITE
            repeatMode = if (style == LauncherPrefs.FOCUS_STYLE_AURORA && !isReordering) {
                ValueAnimator.RESTART
            } else {
                ValueAnimator.REVERSE
            }
            interpolator = LinearInterpolator()
            addUpdateListener {
                animPhase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopAnim() {
        animator?.cancel()
        animator = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            sweepGradient = SweepGradient(w / 2f, h / 2f, auroraColors, null)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isActive || width <= 0 || height <= 0) return

        val density = resources.displayMetrics.density
        val strokePx = (if (isReordering) 3.5f else 2.8f) * density
        val half = strokePx / 2f
        rect.set(half, half, width - half, height - half)

        if (isReordering) {
            // Viền vàng cam nổi bật khi đang giữ ứng dụng để di chuyển
            val pulseAlpha = (165 + (90 * animPhase)).toInt().coerceIn(0, 255)
            borderPaint.shader = null
            borderPaint.color = Color.argb(pulseAlpha, 251, 191, 36)
            borderPaint.strokeWidth = strokePx
            canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, borderPaint)
            return
        }

        when (style) {
            LauncherPrefs.FOCUS_STYLE_SUBTLE -> {
                borderPaint.shader = null
                borderPaint.color = accentColor
                borderPaint.strokeWidth = 2.2f * density
                canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, borderPaint)
            }

            LauncherPrefs.FOCUS_STYLE_PULSE -> {
                // Lớp hào quang mềm (outer halo) nhịp thở mượt mà
                val haloAlpha = (55 + (75 * animPhase)).toInt().coerceIn(0, 255)
                glowPaint.shader = null
                glowPaint.color = Color.argb(
                    haloAlpha,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
                glowPaint.strokeWidth = (5.5f + 2.0f * animPhase) * density
                canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, glowPaint)

                // Lớp viền chính sắc nét
                val coreAlpha = (195 + (60 * animPhase)).toInt().coerceIn(0, 255)
                borderPaint.shader = null
                borderPaint.color = Color.argb(
                    coreAlpha,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
                borderPaint.strokeWidth = strokePx
                canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, borderPaint)
            }

            LauncherPrefs.FOCUS_STYLE_AURORA -> {
                // Viền cầu vồng xoay mượt quanh thẻ kiểu Projectivy Premium
                val sg = sweepGradient ?: return
                shaderMatrix.setRotate(animPhase * 360f, width / 2f, height / 2f)
                sg.setLocalMatrix(shaderMatrix)
                borderPaint.shader = sg
                borderPaint.strokeWidth = 3.2f * density
                canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, borderPaint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        stopAnim()
        super.onDetachedFromWindow()
    }
}
