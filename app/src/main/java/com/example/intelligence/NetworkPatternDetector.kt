package com.example.intelligence

import com.example.data.local.MeasurementRecord
import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.monitoring.NetworkEventTypes
import java.util.Calendar
import java.util.Locale

/**
 * Module 3 — Local Network Pattern Detection Engine.
 * Identifies recurring patterns strictly when minimum sample thresholds are satisfied (>= 3 occurrences).
 * Frames all observations as statistical correlations rather than proven causation.
 */
object NetworkPatternDetector {

    private val DROP_TYPES = setOf(
        NetworkEventTypes.CONNECTION_LOST,
        NetworkEventTypes.INTERNET_UNAVAILABLE,
        "DISCONNECTED"
    )

    private const val MIN_PATTERN_OCCURRENCES = 3
    private const val MIN_SIGNAL_SAMPLES = 5

    fun detect(
        diagnosticSessions: List<DiagnosticSessionEntity>,
        dnsDiagnostics: List<DnsDiagnosticEntity>,
        signalMeasurements: List<SignalMeasurementEntity>,
        events: List<NetworkEventEntity>,
        placeMeasurements: List<MeasurementRecord>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DetectedPattern> {
        val patterns = mutableListOf<DetectedPattern>()

        // 1. Repeated network disconnections + time-of-day clustering
        val drops = events.filter { it.eventType in DROP_TYPES }
        if (drops.size >= MIN_PATTERN_OCCURRENCES) {
            val bySlot = drops.groupBy { timeOfDayLabel(it.timestamp) }
            val topSlot = bySlot.maxByOrNull { it.value.size }
            if (topSlot != null && topSlot.value.size >= MIN_PATTERN_OCCURRENCES &&
                topSlot.value.size.toDouble() / drops.size >= 0.5
            ) {
                patterns += DetectedPattern(
                    key = "pattern_drops_slot_${topSlot.key.lowercase()}",
                    patternType = "REPEATED_DISCONNECTIONS",
                    title = "Interruptions cluster in ${topSlot.key.lowercase()}",
                    description = "Network interruptions were observed more frequently during ${topSlot.key.lowercase()} hours. This reflects correlation in recorded logs and may be linked to congestion or interference.",
                    evidence = "${topSlot.value.size} of ${drops.size} recorded drops occurred in ${topSlot.key.lowercase()}",
                    severity = if (topSlot.value.size >= 5) "HIGH" else "MEDIUM",
                    sampleCount = drops.size,
                    relatedMetric = "Stability",
                    timestampMillis = nowMillis
                )
            } else {
                patterns += DetectedPattern(
                    key = "pattern_drops_general",
                    patternType = "REPEATED_DISCONNECTIONS",
                    title = "Repeated disconnections observed",
                    description = "Multiple connection drops were recorded across the selected window. Review router stability or signal consistency.",
                    evidence = "${drops.size} disconnection events logged",
                    severity = if (drops.size >= 6) "HIGH" else "MEDIUM",
                    sampleCount = drops.size,
                    relatedMetric = "Stability",
                    timestampMillis = nowMillis
                )
            }
        }

        // 2. Frequent internet availability failures (connected without internet)
        val noInternetSessions = diagnosticSessions.filter {
            it.internetStatus.contains("without internet", true) ||
                it.internetStatus.contains("unavailable", true)
        }
        if (noInternetSessions.size >= MIN_PATTERN_OCCURRENCES) {
            patterns += DetectedPattern(
                key = "pattern_internet_failures",
                patternType = "INTERNET_FAILURE",
                title = "Recurring internet availability failures",
                description = "Multiple diagnostic sessions observed active link connectivity without validated internet access. Upstream or DNS issues may be contributing.",
                evidence = "${noInternetSessions.size} of ${diagnosticSessions.size} diagnostic sessions lacked internet",
                severity = "HIGH",
                sampleCount = diagnosticSessions.size,
                relatedMetric = "Internet",
                timestampMillis = nowMillis
            )
        }

        // 3. Repeated DNS failures
        val dnsFails = dnsDiagnostics.filter { !it.success }
        if (dnsFails.size >= MIN_PATTERN_OCCURRENCES) {
            patterns += DetectedPattern(
                key = "pattern_dns_failures",
                patternType = "DNS_FAILURE",
                title = "Repeated DNS resolution failures",
                description = "DNS lookup failures appeared repeatedly in saved diagnostic runs. Comparing an alternate resolver may help isolate whether the default resolver is involved.",
                evidence = "${dnsFails.size} failed lookups out of ${dnsDiagnostics.size} recorded DNS checks",
                severity = if (dnsFails.size >= 5) "HIGH" else "MEDIUM",
                sampleCount = dnsDiagnostics.size,
                relatedMetric = "DNS",
                timestampMillis = nowMillis
            )
        }

        // 4. Recurring high latency (>= 100 ms) by time of day or network type
        val highLatency = diagnosticSessions.filter { (it.averageLatency ?: 0.0) >= 100.0 }
        if (highLatency.size >= MIN_PATTERN_OCCURRENCES) {
            val byNet = highLatency.groupBy { it.networkType }
            val topNet = byNet.maxByOrNull { it.value.size }
            val label = topNet?.key ?: "active network"
            patterns += DetectedPattern(
                key = "pattern_high_latency_${label.lowercase()}",
                patternType = "HIGH_LATENCY",
                title = "Recurring high latency on $label",
                description = "Latency at or above 100 ms appeared repeatedly on $label. Observed association does not prove a single root cause.",
                evidence = "${topNet?.value?.size ?: highLatency.size} sessions ≥100 ms (avg ${fmt(highLatency.mapNotNull { it.averageLatency }.average())} ms)",
                severity = "MEDIUM",
                sampleCount = diagnosticSessions.size,
                relatedMetric = "Latency",
                timestampMillis = nowMillis
            )
        }

        // 5. Frequent jitter spikes (>= 30 ms)
        val highJitter = diagnosticSessions.filter { (it.averageJitter ?: 0.0) >= 30.0 }
        if (highJitter.size >= MIN_PATTERN_OCCURRENCES) {
            patterns += DetectedPattern(
                key = "pattern_jitter_spikes",
                patternType = "JITTER_SPIKES",
                title = "Frequent jitter spikes",
                description = "Multiple diagnostic runs showed jitter of 30 ms or higher, indicating inconsistent round-trip timing.",
                evidence = "${highJitter.size} of ${diagnosticSessions.size} sessions had jitter ≥30 ms",
                severity = "MEDIUM",
                sampleCount = diagnosticSessions.size,
                relatedMetric = "Jitter",
                timestampMillis = nowMillis
            )
        }

        // 6. Consistently weak Wi-Fi signal (RSSI <= -75 dBm)
        val wifiSamples = signalMeasurements.mapNotNull { it.wifiRssi }
        if (wifiSamples.size >= MIN_SIGNAL_SAMPLES) {
            val weakCount = wifiSamples.count { it <= -75 }
            if (weakCount.toDouble() / wifiSamples.size >= 0.6) {
                patterns += DetectedPattern(
                    key = "pattern_weak_wifi",
                    patternType = "WEAK_WIFI",
                    title = "Consistently weak Wi-Fi signal",
                    description = "Most recorded Wi-Fi samples fell at or below -75 dBm. Distance, walls, or band choice may be associated with weaker reception.",
                    evidence = "$weakCount of ${wifiSamples.size} samples ≤ -75 dBm (avg ${fmt(wifiSamples.average())} dBm)",
                    severity = "MEDIUM",
                    sampleCount = wifiSamples.size,
                    relatedMetric = "Wi-Fi RSSI",
                    timestampMillis = nowMillis
                )
            }
        }

        // 7. Repeated Wi-Fi ↔ Mobile switching
        val switches = events.count {
            (it.previousNetworkType == "Wi-Fi" && (it.currentNetworkType == "Cellular" || it.currentNetworkType == "Mobile")) ||
                ((it.previousNetworkType == "Cellular" || it.previousNetworkType == "Mobile") && it.currentNetworkType == "Wi-Fi")
        }
        if (switches >= MIN_PATTERN_OCCURRENCES) {
            patterns += DetectedPattern(
                key = "pattern_transport_switching",
                patternType = "TRANSPORT_SWITCHING",
                title = "Frequent Wi-Fi / Mobile switching",
                description = "The device switched repeatedly between Wi-Fi and mobile data. This can interrupt active connections and often correlates with edge-of-range Wi-Fi.",
                evidence = "$switches Wi-Fi ↔ Mobile handoffs recorded",
                severity = "MEDIUM",
                sampleCount = switches,
                relatedMetric = "Stability",
                timestampMillis = nowMillis
            )
        }

        // 8. Weak signal in a specific saved location
        val wifiByPlace = placeMeasurements
            .filter { it.placeId != null && it.transport == NetworkTransport.WIFI && it.wifiRssiDbm != null }
            .groupBy { it.placeName }
        wifiByPlace.forEach { (placeName, records) ->
            if (records.size >= MIN_PATTERN_OCCURRENCES) {
                val avgRssi = records.mapNotNull { it.wifiRssiDbm }.average()
                if (avgRssi <= -74.0) {
                    patterns += DetectedPattern(
                        key = "pattern_weak_place_${placeName.lowercase().replace(" ", "_")}",
                        patternType = "WEAK_LOCATION",
                        title = "Weaker Wi-Fi at $placeName",
                        description = "Saved Wi-Fi measurements at $placeName average ${fmt(avgRssi)} dBm, lower than recommended for stable high-throughput links.",
                        evidence = "${records.size} saved Wi-Fi measurements at this place",
                        severity = "LOW",
                        sampleCount = records.size,
                        relatedMetric = "Wi-Fi RSSI",
                        timestampMillis = nowMillis
                    )
                }
            }
        }

        return patterns
    }

    internal fun timeOfDayLabel(timestampMillis: Long): String {
        val hour = Calendar.getInstance().apply { timeInMillis = timestampMillis }.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Morning"
            in 12..16 -> "Afternoon"
            in 17..21 -> "Evening"
            else -> "Night"
        }
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)
}
