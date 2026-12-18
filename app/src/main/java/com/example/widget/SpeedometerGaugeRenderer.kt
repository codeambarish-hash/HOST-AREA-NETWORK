package com.example.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders the HAN Speedometer widget dial as a crisp, memory-safe Bitmap resembling a
 * modern motorcycle/bike digital cockpit cluster.
 *
 * Uses exact measured TrafficStats download rate (never simulated or animated randomly)
 * and auto-scales the dial ceiling so the needle and labels never clip.
 */
object SpeedometerGaugeRenderer {

    // Start at lower-left (145°) and sweep 250° clockwise to lower-right (35°), classic bike gauge geometry
    private const val START_ANGLE_DEG = 145f
    private const val SWEEP_ANGLE_DEG = 250f

    fun render(
        speedMbps: Double?,
        maxScaleMbps: Double,
        isSupported: Boolean,
        statusTone: WidgetStatusTone,
        isDarkTheme: Boolean = true,
        widthPx: Int = 520,
        heightPx: Int = 340
    ): Bitmap {
        val safeW = widthPx.coerceIn(220, 640)
        val safeH = heightPx.coerceIn(150, 420)
        // RGB_565 uses half the memory of ARGB_8888; use ARGB_8888 only when transparency is needed
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = safeW / 2f
        val cy = safeH * 0.62f
        val radius = minOf(safeW * 0.42f, safeH * 0.56f)
        val trackStroke = (radius * 0.135f).coerceIn(10f, 24f)

        val bgCenterColor = if (isDarkTheme) Color.parseColor("#0B2342") else Color.parseColor("#F0F6FF")
        val bgEdgeColor = if (isDarkTheme) Color.parseColor("#031427") else Color.parseColor("#DCE9FF")
        val trackBaseColor = if (isDarkTheme) Color.parseColor("#183254") else Color.parseColor("#C6D8F2")
        val bezelColor = if (isDarkTheme) Color.parseColor("#2A4C7A") else Color.parseColor("#9EB8DF")
        val textPrimary = if (isDarkTheme) Color.WHITE else Color.parseColor("#0B1C30")
        val textSecondary = if (isDarkTheme) Color.parseColor("#8FAED6") else Color.parseColor("#425E83")
        val tickMinorColor = if (isDarkTheme) Color.parseColor("#3B5D8A") else Color.parseColor("#7D9BC4")
        val tickMajorColor = if (isDarkTheme) Color.parseColor("#B6D3F8") else Color.parseColor("#284B78")

        val safeMax = maxScaleMbps.coerceAtLeast(10.0)
        val ratio = if (isSupported && speedMbps != null && speedMbps.isFinite()) {
            (speedMbps / safeMax).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

        // Subtle radial cockpit backing glow
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy - radius * 0.15f, radius * 1.18f,
                intArrayOf(bgCenterColor, bgEdgeColor),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, radius * 1.14f, bgPaint)

        // Outer metallic bezel ring
        val bezelRect = RectF(
            cx - radius - trackStroke * 0.72f,
            cy - radius - trackStroke * 0.72f,
            cx + radius + trackStroke * 0.72f,
            cy + radius + trackStroke * 0.72f
        )
        val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (radius * 0.022f).coerceIn(2f, 4f)
            color = bezelColor
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(bezelRect, START_ANGLE_DEG - 2f, SWEEP_ANGLE_DEG + 4f, false, bezelPaint)

        val arcRect = RectF(
            cx - radius,
            cy - radius,
            cx + radius,
            cy + radius
        )

        // Unfilled base track
        val baseTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = trackStroke
            strokeCap = Paint.Cap.ROUND
            color = trackBaseColor
        }
        canvas.drawArc(arcRect, START_ANGLE_DEG, SWEEP_ANGLE_DEG, false, baseTrackPaint)

        // Thin quality-zone guide band outside main track (green -> cyan -> amber -> red)
        val zoneRect = RectF(
            cx - radius - trackStroke * 0.56f,
            cy - radius - trackStroke * 0.56f,
            cx + radius + trackStroke * 0.56f,
            cy + radius + trackStroke * 0.56f
        )
        val zoneStroke = (trackStroke * 0.22f).coerceIn(3f, 6f)
        val zonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = zoneStroke
            strokeCap = Paint.Cap.BUTT
        }
        // Green (0-45%)
        zonePaint.color = Color.parseColor("#22C55E")
        canvas.drawArc(zoneRect, START_ANGLE_DEG, SWEEP_ANGLE_DEG * 0.45f, false, zonePaint)
        // Cyan/Blue (45-75%)
        zonePaint.color = Color.parseColor("#38BDF8")
        canvas.drawArc(zoneRect, START_ANGLE_DEG + SWEEP_ANGLE_DEG * 0.45f, SWEEP_ANGLE_DEG * 0.30f, false, zonePaint)
        // Amber (75-90%)
        zonePaint.color = Color.parseColor("#F59E0B")
        canvas.drawArc(zoneRect, START_ANGLE_DEG + SWEEP_ANGLE_DEG * 0.75f, SWEEP_ANGLE_DEG * 0.15f, false, zonePaint)
        // Red (90-100%)
        zonePaint.color = Color.parseColor("#EF4444")
        canvas.drawArc(zoneRect, START_ANGLE_DEG + SWEEP_ANGLE_DEG * 0.90f, SWEEP_ANGLE_DEG * 0.10f, false, zonePaint)

        // Active glowing progress arc matching measured traffic speed
        if (ratio > 0.004f) {
            val activeSweep = SWEEP_ANGLE_DEG * ratio
            val activeEndColor = when {
                statusTone == WidgetStatusTone.OFFLINE -> Color.parseColor("#EF4444")
                ratio >= 0.90f -> Color.parseColor("#EF4444")
                ratio >= 0.75f -> Color.parseColor("#F59E0B")
                ratio >= 0.45f -> Color.parseColor("#38BDF8")
                else -> Color.parseColor("#22C55E")
            }
            val glowColor = when (activeEndColor) {
                Color.parseColor("#EF4444") -> Color.argb(95, 239, 68, 68)
                Color.parseColor("#F59E0B") -> Color.argb(95, 245, 158, 11)
                Color.parseColor("#22C55E") -> Color.argb(95, 34, 197, 94)
                else -> Color.argb(105, 56, 189, 248)
            }
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = trackStroke * 1.45f
                strokeCap = Paint.Cap.ROUND
                color = glowColor
            }
            canvas.drawArc(arcRect, START_ANGLE_DEG, activeSweep, false, glowPaint)

            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = trackStroke * 0.96f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    cx - radius, cy, cx + radius, cy - radius * 0.5f,
                    intArrayOf(Color.parseColor("#2563EB"), Color.parseColor("#22D3EE"), activeEndColor),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawArc(arcRect, START_ANGLE_DEG, activeSweep, false, activePaint)
        }

        // Major and minor ticks inside track
        val tickCount = 20
        val tickOuter = radius - trackStroke * 0.78f
        val tickMinorInner = tickOuter - radius * 0.065f
        val tickMajorInner = tickOuter - radius * 0.13f

        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = (radius * 0.115f).coerceIn(13f, 22f)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val majorLabelStep = 5 // 0, 25%, 50%, 75%, 100%
        for (i in 0..tickCount) {
            val frac = i.toFloat() / tickCount.toFloat()
            val angleDeg = START_ANGLE_DEG + SWEEP_ANGLE_DEG * frac
            val angleRad = Math.toRadians(angleDeg.toDouble())
            val isMajor = i % majorLabelStep == 0

            val innerR = if (isMajor) tickMajorInner else tickMinorInner
            tickPaint.strokeWidth = if (isMajor) 3.2f else 1.8f
            tickPaint.color = if (i <= (ratio * tickCount).toInt() && ratio > 0f) {
                Color.parseColor("#38BDF8")
            } else if (isMajor) {
                tickMajorColor
            } else {
                tickMinorColor
            }

            val sx = cx + (tickOuter * cos(angleRad)).toFloat()
            val sy = cy + (tickOuter * sin(angleRad)).toFloat()
            val ex = cx + (innerR * cos(angleRad)).toFloat()
            val ey = cy + (innerR * sin(angleRad)).toFloat()
            canvas.drawLine(sx, sy, ex, ey, tickPaint)

            if (isMajor) {
                val labelVal = safeMax * frac
                val labelText = formatScaleLabel(labelVal)
                val labelR = tickMajorInner - radius * 0.13f
                val lx = cx + (labelR * cos(angleRad)).toFloat()
                val ly = cy + (labelR * sin(angleRad)).toFloat() + labelPaint.textSize * 0.35f
                canvas.drawText(labelText, lx, ly, labelPaint)
            }
        }

        // Tapered motorcycle speedometer needle
        val needleAngleDeg = START_ANGLE_DEG + SWEEP_ANGLE_DEG * ratio
        val needleAngleRad = Math.toRadians(needleAngleDeg.toDouble())
        val needleTipR = radius - trackStroke * 0.62f
        val needleTailR = radius * 0.16f
        val halfWidth = (radius * 0.036f).coerceIn(3.5f, 7f)

        val perpRad = needleAngleRad + Math.PI / 2.0
        val tipX = cx + (needleTipR * cos(needleAngleRad)).toFloat()
        val tipY = cy + (needleTipR * sin(needleAngleRad)).toFloat()
        val tailX = cx - (needleTailR * cos(needleAngleRad)).toFloat()
        val tailY = cy - (needleTailR * sin(needleAngleRad)).toFloat()
        val leftX = cx + (halfWidth * cos(perpRad)).toFloat()
        val leftY = cy + (halfWidth * sin(perpRad)).toFloat()
        val rightX = cx - (halfWidth * cos(perpRad)).toFloat()
        val rightY = cy - (halfWidth * sin(perpRad)).toFloat()

        val needlePath = Path().apply {
            moveTo(tipX, tipY)
            lineTo(leftX, leftY)
            lineTo(tailX, tailY)
            lineTo(rightX, rightY)
            close()
        }
        val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = when {
                !isSupported || speedMbps == null -> if (isDarkTheme) Color.parseColor("#64748B") else Color.parseColor("#94A3B8")
                statusTone == WidgetStatusTone.OFFLINE -> Color.parseColor("#EF4444")
                ratio >= 0.90f -> Color.parseColor("#EF4444")
                ratio >= 0.75f -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#38BDF8")
            }
        }
        canvas.drawPath(needlePath, needlePaint)

        // Needle center cap
        val hubOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isDarkTheme) Color.parseColor("#102A49") else Color.parseColor("#FFFFFF")
        }
        canvas.drawCircle(cx, cy, radius * 0.105f, hubOuter)
        val hubRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#38BDF8")
        }
        canvas.drawCircle(cx, cy, radius * 0.105f, hubRing)

        // Digital numeric speed centered cleanly below needle hub (zero overlap with arc labels!)
        val speedText = if (isSupported && speedMbps != null) {
            WidgetStatusFormatter.formatMbpsNumber(speedMbps)
        } else {
            "--"
        }
        val readoutY = cy + radius * 0.42f
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = (radius * 0.36f).coerceIn(28f, 64f)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(speedText, cx, readoutY, valuePaint)

        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(if (isDarkTheme) "#38BDF8" else "#0051D5")
            textSize = (radius * 0.135f).coerceIn(13f, 24f)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("Mbps", cx, readoutY + unitPaint.textSize * 1.15f, unitPaint)

        val subLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = (radius * 0.088f).coerceIn(10f, 15f)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val microLabel = when {
            statusTone == WidgetStatusTone.TESTING -> "TESTING"
            !isSupported -> "UNAVAILABLE"
            else -> "LIVE TRAFFIC"
        }
        canvas.drawText(microLabel, cx, readoutY + unitPaint.textSize * 2.15f, subLabelPaint)

        // Explicit min/max edge anchor callouts if needed? Already drawn clearly at 0% and 100% ticks.
        // Draw subtle top cyan sheen ring for premium digital cluster finish
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            shader = SweepGradient(
                cx, cy,
                intArrayOf(Color.TRANSPARENT, Color.argb(60, 56, 189, 248), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f)
            )
        }
        canvas.drawCircle(cx, cy, radius * 1.07f, sheenPaint)

        return bitmap
    }

    private fun formatScaleLabel(value: Double): String {
        val rounded = kotlin.math.round(value)
        return if (rounded >= 1000.0) {
            val k = rounded / 1000.0
            if (k % 1.0 == 0.0) "${k.toInt()}k" else String.format(java.util.Locale.US, "%.1fk", k)
        } else {
            rounded.toInt().toString()
        }
    }
}
