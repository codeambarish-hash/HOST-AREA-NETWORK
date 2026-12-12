package com.example.ui.components

import com.example.data.local.SpeedUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatSpeedValue(mbps: Double, unit: SpeedUnit): String {
    val converted = when (unit) {
        SpeedUnit.MBPS -> mbps
        SpeedUnit.MBS -> mbps / 8.0
    }
    return String.format(Locale.US, "%.1f", converted)
}

fun formatSpeedWithUnit(mbps: Double, unit: SpeedUnit): String {
    return "${formatSpeedValue(mbps, unit)} ${unit.label}"
}

fun formatTimestamp(millis: Long): String {
    val formatter = SimpleDateFormat("MMM dd, hh:mm a", Locale.US)
    return formatter.format(Date(millis))
}

fun formatTimestampFull(millis: Long): String {
    val formatter = SimpleDateFormat("MMM dd, yyyy • hh:mm a", Locale.US)
    return formatter.format(Date(millis))
}
