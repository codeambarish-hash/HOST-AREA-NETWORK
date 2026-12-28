package com.example.overlay

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.widget.HanWidgetIntents

/**
 * Native Android system-level Dynamic Island-inspired floating overlay controller.
 *
 * Uses [WindowManager] with `TYPE_APPLICATION_OVERLAY` (API 26+) and lightweight
 * platform Views (no Compose overhead inside the background service).
 * Guarantees at most ONE attached window instance and releases all resources on [detach].
 */
class DynamicIslandOverlayController(
    private val context: Context,
    private val onStopMonitoringRequested: () -> Unit,
    private val onAttachmentChanged: (Boolean) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private var uiContext: Context = appContext
    private var windowManager: WindowManager? = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private fun resolveOverlayContextAndWindowManager(): Pair<Context, WindowManager?> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val display = appContext.getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY)
            if (display != null) {
                val windowCtx = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        appContext.createWindowContext(
                            display,
                            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                            null
                        )
                    } else {
                        appContext.createDisplayContext(display).createWindowContext(
                            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                            null
                        )
                    }
                }.onFailure {
                    Log.w(TAG, "createWindowContext failed; using application context", it)
                }.getOrNull()
                if (windowCtx != null) {
                    val wm = windowCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                    if (wm != null) {
                        uiContext = windowCtx
                        windowManager = wm
                        return windowCtx to wm
                    }
                }
            }
        }
        val fallbackWm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        uiContext = appContext
        windowManager = fallbackWm
        return appContext to fallbackWm
    }

    private var rootView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var dotView: View? = null
    private var compactTransportText: TextView? = null
    private var compactMetricText: TextView? = null
    private var expandedContainer: LinearLayout? = null
    private var valueConnection: TextView? = null
    private var valueDownload: TextView? = null
    private var valueUpload: TextView? = null
    private var valueSignal: TextView? = null
    private var valueInternet: TextView? = null
    private var valueHealth: TextView? = null
    private var pulseAnimator: ObjectAnimator? = null

    private var isExpanded = false
    private var isAttached = false
    private var currentPlacement: OverlayPlacement? = null
    private var lastRenderedSnapshot: OverlayUiSnapshot? = null

    fun isShowing(): Boolean = isAttached && rootView != null

    /**
     * Attaches the floating overlay capsule if permitted and not already attached.
     * Returns true if the overlay window is actively attached.
     */
    fun attach(initialSnapshot: OverlayUiSnapshot): Boolean {
        if (OverlayStateResolver.checkPermission(appContext) != OverlayPermissionStatus.GRANTED) {
            detach()
            return false
        }
        if (isAttached && rootView != null) {
            update(initialSnapshot)
            return true
        }

        val (overlayCtx, wm) = resolveOverlayContextAndWindowManager()
        if (wm == null) {
            Log.w(TAG, "WindowManager unavailable; cannot attach overlay")
            onAttachmentChanged(false)
            return false
        }

        if (tryAttachWith(overlayCtx, wm, initialSnapshot)) {
            return true
        }

        // Fallback: if a windowContext was rejected on an OEM ROM / emulator, retry with application WindowManager.
        if (overlayCtx !== appContext) {
            val fallbackWm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (fallbackWm != null) {
                uiContext = appContext
                windowManager = fallbackWm
                if (tryAttachWith(appContext, fallbackWm, initialSnapshot)) {
                    return true
                }
            }
        }

        rootView = null
        layoutParams = null
        isAttached = false
        onAttachmentChanged(false)
        return false
    }

    private fun tryAttachWith(
        overlayCtx: Context,
        wm: WindowManager,
        initialSnapshot: OverlayUiSnapshot
    ): Boolean {
        val placement = OverlayCutoutPositioner.calculate(overlayCtx, wm)
        currentPlacement = placement
        val view = buildCapsuleView(overlayCtx, placement)
        val params = createLayoutParams(placement)

        return runCatching {
            wm.addView(view, params)
            rootView = view
            layoutParams = params
            isAttached = true
            isExpanded = false
            lastRenderedSnapshot = null
            update(initialSnapshot)
            onAttachmentChanged(true)
            true
        }.onFailure { error ->
            Log.w(TAG, "Failed to attach floating overlay window with ${overlayCtx.javaClass.simpleName}", error)
        }.getOrDefault(false)
    }

    /**
     * Updates the overlay contents only when [snapshot] actually changed.
     */
    fun update(snapshot: OverlayUiSnapshot) {
        if (!isAttached || rootView == null) return
        if (OverlayStateResolver.checkPermission(appContext) != OverlayPermissionStatus.GRANTED) {
            detach()
            return
        }
        if (lastRenderedSnapshot == snapshot) return
        lastRenderedSnapshot = snapshot

        val dotColor = statusColor(snapshot.visualState)
        dotView?.background = circleDrawable(dotColor)

        compactTransportText?.apply {
            text = when {
                snapshot.visualState == OverlayVisualState.CONNECTED -> snapshot.connectionTypeLabel
                else -> ""
            }
            visibility = if (snapshot.visualState == OverlayVisualState.CONNECTED) View.VISIBLE else View.GONE
        }
        compactMetricText?.apply {
            text = snapshot.compactStatusText
            setTextColor(
                when (snapshot.visualState) {
                    OverlayVisualState.CONNECTED -> COLOR_TEXT_PRIMARY
                    OverlayVisualState.MONITORING_OFF -> COLOR_TEXT_MUTED
                    else -> dotColor
                }
            )
        }

        valueConnection?.text = snapshot.connectionTypeLabel
        valueDownload?.text = snapshot.downloadDisplay
        valueUpload?.text = snapshot.uploadDisplay
        valueSignal?.text = snapshot.signalDisplay
        valueInternet?.text = snapshot.internetLabel
        valueHealth?.apply {
            text = snapshot.healthStatusLabel
            setTextColor(dotColor)
        }

        updatePulseAnimation(snapshot.visualState)
    }

    /**
     * Recalculates safe cutout/display position on orientation or configuration change.
     */
    fun repositionOnConfigChange() {
        val wm = windowManager ?: return
        val view = rootView ?: return
        val params = layoutParams ?: return
        if (!isAttached) return

        val placement = OverlayCutoutPositioner.calculate(uiContext, wm)
        currentPlacement = placement
        params.gravity = placement.gravity
        params.x = placement.x
        params.y = placement.y
        if (isExpanded) {
            params.width = placement.maxExpandedWidthPx
        } else {
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
        }
        runCatching { wm.updateViewLayout(view, params) }
            .onFailure { Log.w(TAG, "Failed to reposition overlay on config change", it) }
    }

    /**
     * Cleanly removes the overlay window, stops animations, and clears references.
     */
    fun detach() {
        stopPulseAnimation()
        val wm = windowManager
        val view = rootView
        if (wm != null && view != null && isAttached) {
            runCatching { wm.removeView(view) }
                .onFailure { Log.w(TAG, "Failed to remove overlay window", it) }
        }
        rootView = null
        layoutParams = null
        dotView = null
        compactTransportText = null
        compactMetricText = null
        expandedContainer = null
        valueConnection = null
        valueDownload = null
        valueUpload = null
        valueSignal = null
        valueInternet = null
        valueHealth = null
        isAttached = false
        isExpanded = false
        lastRenderedSnapshot = null
        onAttachmentChanged(false)
    }

    private fun toggleExpanded() {
        val wm = windowManager ?: return
        val root = rootView ?: return
        val expanded = expandedContainer ?: return
        val params = layoutParams ?: return
        val placement = currentPlacement ?: OverlayCutoutPositioner.calculate(uiContext, wm).also {
            currentPlacement = it
        }

        isExpanded = !isExpanded

        val transition = AutoTransition().apply { duration = 180L }
        TransitionManager.beginDelayedTransition(root, transition)

        expanded.visibility = if (isExpanded) View.VISIBLE else View.GONE
        params.width = if (isExpanded) placement.maxExpandedWidthPx else WindowManager.LayoutParams.WRAP_CONTENT

        val cornerRadiusPx = dp(if (isExpanded) 24f else 28f).toFloat()
        root.background = capsuleDrawable(cornerRadiusPx)

        runCatching { wm.updateViewLayout(root, params) }
            .onFailure { Log.w(TAG, "Failed to update overlay layout during toggle", it) }
    }

    private fun createLayoutParams(placement: OverlayPlacement): WindowManager.LayoutParams {
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = placement.gravity
            x = placement.x
            y = placement.y
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // We already calculate exact y from statusBarTop + cutoutSafeTop; prevent double inset shifting.
                fitInsetsTypes = 0
            }
        }
    }

    private fun buildCapsuleView(viewContext: Context, placement: OverlayPlacement): LinearLayout {
        val root = LinearLayout(viewContext).apply {
            orientation = LinearLayout.VERTICAL
            background = capsuleDrawable(dp(28f).toFloat())
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            isClickable = true
            isFocusable = true
            minimumHeight = dp(38f)
            contentDescription = "HAN live network status overlay. Tap to expand or collapse."
            setOnClickListener { toggleExpanded() }
        }

        // Compact capsule header row
        val header = LinearLayout(viewContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = TextView(viewContext).apply {
            text = "HAN"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }
        header.addView(brand)

        val dot = View(viewContext).apply {
            background = circleDrawable(COLOR_INACTIVE)
            layoutParams = LinearLayout.LayoutParams(dp(7f), dp(7f)).apply {
                marginStart = dp(7f)
                marginEnd = dp(7f)
            }
        }
        dotView = dot
        header.addView(dot)

        val transport = TextView(viewContext).apply {
            text = "Wi-Fi"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6f)
            }
        }
        compactTransportText = transport
        header.addView(transport)

        val metric = TextView(viewContext).apply {
            text = "Monitoring Off"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            maxLines = 1
        }
        compactMetricText = metric
        header.addView(metric)

        root.addView(header)

        // Expanded details container (compact card — never covers full screen)
        val expanded = LinearLayout(viewContext).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10f)
            }
        }

        val divider = View(viewContext).apply {
            setBackgroundColor(COLOR_BORDER)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1f)
            ).apply {
                bottomMargin = dp(8f)
            }
        }
        expanded.addView(divider)

        val connRow = createDetailRow(viewContext, "Connection")
        valueConnection = connRow.second
        expanded.addView(connRow.first)

        val dlRow = createDetailRow(viewContext, "Download")
        valueDownload = dlRow.second
        expanded.addView(dlRow.first)

        val ulRow = createDetailRow(viewContext, "Upload")
        valueUpload = ulRow.second
        expanded.addView(ulRow.first)

        val sigRow = createDetailRow(viewContext, "Signal")
        valueSignal = sigRow.second
        expanded.addView(sigRow.first)

        val netRow = createDetailRow(viewContext, "Internet")
        valueInternet = netRow.second
        expanded.addView(netRow.first)

        val healthRow = createDetailRow(viewContext, "Health")
        valueHealth = healthRow.second
        expanded.addView(healthRow.first)

        // Action row: Collapse | Open HAN | Stop
        val actions = LinearLayout(viewContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10f)
            }
        }

        actions.addView(createActionButton(viewContext, "Collapse", COLOR_TEXT_MUTED) { toggleExpanded() })
        actions.addView(createActionButton(viewContext, "Open HAN", COLOR_TEXT_PRIMARY) {
            val openIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(HanWidgetIntents.EXTRA_NAV_DESTINATION, HanWidgetIntents.DEST_DASHBOARD)
            }
            runCatching { appContext.startActivity(openIntent) }
                .onFailure { Log.w(TAG, "Failed to open HAN from overlay", it) }
            if (isExpanded) toggleExpanded()
        })
        actions.addView(createActionButton(viewContext, "Stop", COLOR_DISCONNECTED) {
            onStopMonitoringRequested()
        })

        expanded.addView(actions)
        expandedContainer = expanded
        root.addView(expanded)

        return root
    }

    private fun createDetailRow(viewContext: Context, label: String): Pair<LinearLayout, TextView> {
        val row = LinearLayout(viewContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3f), 0, dp(3f))
        }
        val labelView = TextView(viewContext).apply {
            text = label
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueView = TextView(viewContext).apply {
            text = "Unavailable"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.END
            maxLines = 1
        }
        row.addView(labelView)
        row.addView(valueView)
        return row to valueView
    }

    private fun createActionButton(viewContext: Context, label: String, textColor: Int, onClick: () -> Unit): TextView {
        return TextView(viewContext).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minHeight = dp(36f)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12f).toFloat()
                setColor(COLOR_SURFACE)
                setStroke(dp(1f), COLOR_BORDER)
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(3f)
                marginEnd = dp(3f)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun updatePulseAnimation(state: OverlayVisualState) {
        val dot = dotView ?: return
        if (state == OverlayVisualState.MONITORING_OFF) {
            stopPulseAnimation()
            dot.alpha = 1f
            return
        }
        val durationMs = when (state) {
            OverlayVisualState.DISCONNECTED -> 750L
            OverlayVisualState.UNSTABLE -> 1000L
            else -> 1600L
        }
        if (pulseAnimator?.duration == durationMs && pulseAnimator?.isRunning == true) return
        stopPulseAnimation()
        pulseAnimator = ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.35f, 1f).apply {
            duration = durationMs
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopPulseAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = null
    }

    private fun statusColor(state: OverlayVisualState): Int = when (state) {
        OverlayVisualState.CONNECTED -> COLOR_CONNECTED
        OverlayVisualState.DISCONNECTED -> COLOR_DISCONNECTED
        OverlayVisualState.WEAK_SIGNAL -> COLOR_WEAK
        OverlayVisualState.UNSTABLE -> COLOR_UNSTABLE
        OverlayVisualState.MONITORING_OFF -> COLOR_INACTIVE
    }

    private fun capsuleDrawable(cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(COLOR_PURE_BLACK)
            setStroke(dp(1f), COLOR_BORDER)
        }

    private fun circleDrawable(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            uiContext.resources.displayMetrics
        ).toInt()

    companion object {
        private const val TAG = "HanOverlay"
        private val COLOR_PURE_BLACK = Color.parseColor("#000000")
        private val COLOR_SURFACE = Color.parseColor("#12161E")
        private val COLOR_BORDER = Color.parseColor("#2A3242")
        private val COLOR_TEXT_PRIMARY = Color.parseColor("#F8FAFC")
        private val COLOR_TEXT_MUTED = Color.parseColor("#94A3B8")
        private val COLOR_CONNECTED = Color.parseColor("#22C55E")
        private val COLOR_DISCONNECTED = Color.parseColor("#EF4444")
        private val COLOR_WEAK = Color.parseColor("#F97316")
        private val COLOR_UNSTABLE = Color.parseColor("#EAB308")
        private val COLOR_INACTIVE = Color.parseColor("#94A3B8")
    }
}
