package com.auratv.launcher.ui

import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

object WaveFocusHelper {

    private val overshoot = OvershootInterpolator(1.25f)
    private val decelerate = DecelerateInterpolator(1.5f)

    fun onCardFocusChanged(
        cardView: View,
        hasFocus: Boolean,
        waveEnabled: Boolean
    ) {
        val rv = cardView.parent as? RecyclerView
        val density = cardView.resources.displayMetrics.density

        if (!waveEnabled || rv == null) {
            val targetScale = if (hasFocus) 1.09f else 1.0f
            cardView.animate()
                .scaleX(targetScale)
                .scaleY(targetScale)
                .translationY(0f)
                .alpha(1f)
                .setDuration(140)
                .setInterpolator(decelerate)
                .start()
            cardView.z = if (hasFocus) 12f else 0f
            return
        }

        if (hasFocus) {
            val focusedPos = rv.getChildAdapterPosition(cardView)
            if (focusedPos == RecyclerView.NO_POSITION) return
            applyWave(rv, focusedPos, density)
            smoothCenterCard(rv, cardView)
        } else {
            // Defer reset: if focus moved to another card in the SAME row, applyWave handles it seamlessly.
            // If focus left this row completely, settle all cards smoothly back to rest.
            rv.post {
                if (!rv.hasFocus()) {
                    resetRow(rv)
                }
            }
        }
    }

    private fun applyWave(rv: RecyclerView, focusedPos: Int, density: Float) {
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i) ?: continue
            val pos = rv.getChildAdapterPosition(child)
            if (pos == RecyclerView.NO_POSITION) continue

            val dist = abs(pos - focusedPos)
            val (scale, liftDp, zOrder, alpha, interp, duration) = when (dist) {
                0 -> WaveParams(1.11f, -10f, 16f, 1.0f, overshoot, 190L)
                1 -> WaveParams(1.045f, -4.5f, 8f, 0.96f, decelerate, 170L)
                2 -> WaveParams(1.015f, -1.5f, 3f, 0.90f, decelerate, 160L)
                else -> WaveParams(1.0f, 0f, 0f, 0.84f, decelerate, 150L)
            }

            child.animate().cancel()
            child.animate()
                .scaleX(scale)
                .scaleY(scale)
                .translationY(liftDp * density)
                .alpha(alpha)
                .setDuration(duration)
                .setInterpolator(interp)
                .start()
            child.z = zOrder
        }
    }

    fun resetRow(rv: RecyclerView) {
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i) ?: continue
            child.animate().cancel()
            child.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .translationY(0f)
                .alpha(1.0f)
                .setDuration(150)
                .setInterpolator(decelerate)
                .start()
            child.z = 0f
        }
    }

    fun resetRecycledCard(cardView: View) {
        cardView.animate().cancel()
        cardView.scaleX = 1.0f
        cardView.scaleY = 1.0f
        cardView.translationY = 0f
        cardView.alpha = 1.0f
        cardView.z = 0f
    }

    private fun smoothCenterCard(rv: RecyclerView, cardView: View) {
        if (rv.width <= 0) return
        val cardCenter = (cardView.left + cardView.right) / 2
        val rvCenter = rv.width / 2
        val dx = cardCenter - rvCenter
        if (abs(dx) > 24) {
            rv.smoothScrollBy(dx, 0)
        }
    }

    private data class WaveParams(
        val scale: Float,
        val liftDp: Float,
        val zOrder: Float,
        val alpha: Float,
        val interpolator: android.animation.TimeInterpolator,
        val duration: Long
    )
}
