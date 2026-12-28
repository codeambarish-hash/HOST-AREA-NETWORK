package com.example.overlay

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager

/**
 * Calculates safe, adaptive top-of-screen positioning for the Dynamic Island-inspired
 * floating overlay across punch-hole cameras, traditional notches, center cutouts,
 * edge-to-edge screens, different densities, and orientation changes.
 */
object OverlayCutoutPositioner {

    private const val TAG = "HanOverlayCutout"

    fun calculate(context: Context, windowManager: WindowManager): OverlayPlacement {
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)
        var screenWidth = dm.widthPixels
        var statusBarTop = getLegacyStatusBarHeight(context)
        var cutoutRects: List<Rect> = emptyList()
        var cutoutSafeTop = 0

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val metrics = windowManager.currentWindowMetrics
                if (metrics.bounds.width() > 0) {
                    screenWidth = metrics.bounds.width()
                }
                val insets = metrics.windowInsets
                val metricsStatusTop = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
                if (metricsStatusTop > 0) {
                    statusBarTop = metricsStatusTop
                }
                val cutout = insets.displayCutout
                cutoutSafeTop = cutout?.safeInsetTop ?: 0
                cutoutRects = cutout?.boundingRects ?: emptyList()
            }.onFailure {
                Log.w(TAG, "currentWindowMetrics unavailable; falling back to DisplayMetrics", it)
            }
        }

        return computePlacement(
            screenWidthPx = screenWidth,
            statusBarTopPx = statusBarTop,
            cutoutSafeTopPx = cutoutSafeTop,
            cutoutRects = cutoutRects,
            density = density
        )
    }

    /**
     * Pure placement solver (deterministic & unit-testable without hardware).
     */
    fun computePlacement(
        screenWidthPx: Int,
        statusBarTopPx: Int,
        cutoutSafeTopPx: Int,
        cutoutRects: List<Rect>,
        density: Float
    ): OverlayPlacement {
        val safeDensity = density.coerceAtLeast(1f)
        val horizontalMarginPx = (16f * safeDensity).toInt()
        val gapBelowCutoutPx = (6f * safeDensity).toInt()
        val defaultTopPx = (8f * safeDensity).toInt()

        val maxSafeTop = maxOf(statusBarTopPx, cutoutSafeTopPx)
        val topCutout = cutoutRects.firstOrNull { it.top <= maxSafeTop + (12f * safeDensity).toInt() }

        // Position near the top-center camera area while keeping clear of the physical cutout & status icons
        val yPx = when {
            topCutout != null && topCutout.bottom > 0 -> topCutout.bottom + gapBelowCutoutPx
            maxSafeTop > 0 -> maxSafeTop + gapBelowCutoutPx
            else -> defaultTopPx
        }

        // Offset slightly only if a very wide off-center cutout would push against left/right
        val safeScreenWidth = screenWidthPx.coerceAtLeast((240f * safeDensity).toInt())
        val maxExpandedWidthPx = minOf(
            (safeScreenWidth - (horizontalMarginPx * 2)).coerceAtLeast((200f * safeDensity).toInt()),
            (340f * safeDensity).toInt()
        )

        return OverlayPlacement(
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            x = 0,
            y = yPx.coerceAtLeast(0),
            maxExpandedWidthPx = maxExpandedWidthPx,
            safeTopPx = maxSafeTop
        )
    }

    private fun getLegacyStatusBarHeight(context: Context): Int {
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) context.resources.getDimensionPixelSize(resId) else (24f * context.resources.displayMetrics.density).toInt()
    }
}
