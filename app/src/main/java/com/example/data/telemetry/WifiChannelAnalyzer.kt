package com.example.data.telemetry

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

enum class WifiBandFilter(val label: String) {
    BAND_2_4("2.4 GHz"),
    BAND_5("5 GHz"),
    BAND_6("6 GHz")
}

enum class ChannelCongestionLevel(val label: String) {
    OPTIMAL("Clean"),
    LOW("Low"),
    MODERATE("Moderate"),
    HIGH("High"),
    CONGESTED("Congested")
}

data class ChannelScore(
    val channel: Int,
    val band: WifiBandFilter,
    val interferencePercent: Int,
    val overlappingApCount: Int,
    val strongestNeighborDbm: Int?,
    val level: ChannelCongestionLevel,
    val isCurrentChannel: Boolean,
    val isRecommended: Boolean
)

data class WifiChannelReport(
    val band: WifiBandFilter,
    val networksInBand: List<NearbyWifiNetwork>,
    val scores: List<ChannelScore>,
    val recommendedChannel: ChannelScore?,
    val currentChannelScore: ChannelScore?,
    val currentNetworkChannel: Int?,
    val summaryReason: String
)

/**
 * Computes real RF channel overlap and interference scores strictly from scanned Android
 * WifiManager ScanResult entries. Never generates synthetic or simulated access points.
 */
object WifiChannelAnalyzer {

    val CHANNELS_2_4_ALL: List<Int> = (1..13).toList()
    val CHANNELS_2_4_NON_OVERLAPPING: Set<Int> = setOf(1, 6, 11)
    val CHANNELS_5_COMMON: List<Int> = listOf(36, 40, 44, 48, 52, 56, 60, 64, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144, 149, 153, 157, 161, 165)

    fun detectDefaultBand(snapshot: NetworkSnapshot): WifiBandFilter {
        return when {
            snapshot.wifiBand?.contains("6") == true -> WifiBandFilter.BAND_6
            snapshot.wifiBand?.contains("5") == true -> WifiBandFilter.BAND_5
            snapshot.wifiBand?.contains("2.4") == true -> WifiBandFilter.BAND_2_4
            snapshot.nearbyWifiNetworks.any { bandOf(it) == WifiBandFilter.BAND_2_4 } -> WifiBandFilter.BAND_2_4
            snapshot.nearbyWifiNetworks.any { bandOf(it) == WifiBandFilter.BAND_5 } -> WifiBandFilter.BAND_5
            snapshot.nearbyWifiNetworks.any { bandOf(it) == WifiBandFilter.BAND_6 } -> WifiBandFilter.BAND_6
            else -> WifiBandFilter.BAND_2_4
        }
    }

    fun bandOf(network: NearbyWifiNetwork): WifiBandFilter = when {
        network.frequencyMhz >= 5925 || network.band.contains("6") -> WifiBandFilter.BAND_6
        network.frequencyMhz in 4900..5900 || network.band.contains("5") -> WifiBandFilter.BAND_5
        else -> WifiBandFilter.BAND_2_4
    }

    fun channelWidthHalfSpan(band: WifiBandFilter): Float = when (band) {
        WifiBandFilter.BAND_2_4 -> 2.2f // ~22 MHz spans ~4.4 channel indices on 2.4 GHz
        WifiBandFilter.BAND_5 -> 2.0f   // 20 MHz channels spaced by 4 indices (36, 40, 44...)
        WifiBandFilter.BAND_6 -> 2.0f
    }

    /**
     * Evaluates spectral overlap weight between a candidate channel and an AP centered on [apChannel].
     */
    fun overlapWeight(band: WifiBandFilter, candidateChannel: Int, apChannel: Int): Double {
        val diff = abs(candidateChannel - apChannel)
        return when (band) {
            WifiBandFilter.BAND_2_4 -> when (diff) {
                0 -> 1.00
                1 -> 0.78
                2 -> 0.50
                3 -> 0.25
                4 -> 0.08
                else -> 0.0
            }
            WifiBandFilter.BAND_5, WifiBandFilter.BAND_6 -> when (diff) {
                0 -> 1.00
                4 -> 0.10 // minor guard-band bleed on immediate adjacent 20 MHz channel
                else -> 0.0
            }
        }
    }

    /**
     * Converts RSSI dBm into relative RF energy weight (stronger nearby routers dominate congestion).
     */
    private fun signalEnergyWeight(rssiDbm: Int): Double {
        val clamped = rssiDbm.coerceIn(-100, -30)
        // Maps -95 dBm -> ~0.08, -70 dBm -> ~0.40, -50 dBm -> ~0.78, -35 dBm -> ~1.0
        val normalized = (clamped + 100).toDouble() / 70.0
        return normalized.pow(1.6).coerceIn(0.05, 1.0)
    }

    private fun classifyCongestion(scorePercent: Int): ChannelCongestionLevel = when {
        scorePercent <= 10 -> ChannelCongestionLevel.OPTIMAL
        scorePercent <= 28 -> ChannelCongestionLevel.LOW
        scorePercent <= 52 -> ChannelCongestionLevel.MODERATE
        scorePercent <= 75 -> ChannelCongestionLevel.HIGH
        else -> ChannelCongestionLevel.CONGESTED
    }

    fun analyzeBand(
        band: WifiBandFilter,
        nearbyNetworks: List<NearbyWifiNetwork>,
        activeBssid: String? = null,
        activeSsid: String? = null,
        activeChannel: Int? = null,
        activeBandLabel: String? = null
    ): WifiChannelReport {
        val networksInBand = nearbyNetworks.filter { bandOf(it) == band && it.channel > 0 }
        val activeMatchesBand = when (band) {
            WifiBandFilter.BAND_2_4 -> activeBandLabel?.contains("2.4") == true
            WifiBandFilter.BAND_5 -> activeBandLabel?.contains("5") == true
            WifiBandFilter.BAND_6 -> activeBandLabel?.contains("6") == true
        }
        val currentCh = activeChannel?.takeIf { activeMatchesBand && it > 0 }

        val candidateChannels = when (band) {
            WifiBandFilter.BAND_2_4 -> CHANNELS_2_4_ALL
            WifiBandFilter.BAND_5 -> {
                val scanned = networksInBand.map { it.channel }
                val base = if (scanned.isEmpty()) {
                    listOf(36, 40, 44, 48, 149, 153, 157, 161)
                } else {
                    (listOf(36, 40, 44, 48, 149, 153, 157, 161, 165) + scanned + listOfNotNull(currentCh))
                }
                base.filter { it in 32..177 }.distinct().sorted()
            }
            WifiBandFilter.BAND_6 -> {
                val scanned = networksInBand.map { it.channel }
                val base = if (scanned.isEmpty()) {
                    listOf(1, 5, 9, 13, 17, 21, 25, 29, 33, 37)
                } else {
                    (scanned + listOfNotNull(currentCh))
                }
                base.distinct().sorted()
            }
        }

        // Exclude the user's own active AP when computing external neighbor interference
        val neighbors = networksInBand.filterNot { ap ->
            (activeBssid != null && ap.bssid.equals(activeBssid, ignoreCase = true)) ||
                (activeBssid == null && activeSsid != null && ap.ssid == activeSsid && ap.channel == currentCh)
        }

        val rawScores = candidateChannels.map { ch ->
            var energySum = 0.0
            var overlapCount = 0
            var strongestDbm: Int? = null
            neighbors.forEach { ap ->
                val weight = overlapWeight(band, ch, ap.channel)
                if (weight > 0.0) {
                    energySum += weight * signalEnergyWeight(ap.rssiDbm)
                    if (weight >= 0.25) overlapCount++
                    val currentStrongest = strongestDbm
                    if (currentStrongest == null || ap.rssiDbm > currentStrongest) {
                        strongestDbm = ap.rssiDbm
                    }
                }
            }
            // Saturating exponential mapping so 0 neighbors = 0%, dense interference approaches 100%
            val percent = if (energySum <= 0.001) {
                0
            } else {
                ((1.0 - kotlin.math.exp(-energySum * 0.72)) * 100.0).roundToInt().coerceIn(1, 100)
            }
            ChannelScore(
                channel = ch,
                band = band,
                interferencePercent = percent,
                overlappingApCount = overlapCount,
                strongestNeighborDbm = strongestDbm,
                level = classifyCongestion(percent),
                isCurrentChannel = ch == currentCh,
                isRecommended = false
            )
        }

        // Pick optimal channel: prefer non-overlapping 1, 6, 11 on 2.4 GHz to prevent partial overlap harm
        val bestPool = if (band == WifiBandFilter.BAND_2_4) {
            rawScores.filter { it.channel in CHANNELS_2_4_NON_OVERLAPPING }.ifEmpty { rawScores }
        } else {
            rawScores
        }
        val recommendedRaw = if (neighbors.isEmpty() && networksInBand.isEmpty()) {
            null
        } else {
            bestPool.minWithOrNull(
                compareBy<ChannelScore> { it.interferencePercent }
                    .thenBy { it.overlappingApCount }
                    .thenBy { if (it.isCurrentChannel) 0 else 1 }
                    .thenBy { it.channel }
            )
        }

        val finalScores = rawScores.map { score ->
            score.copy(isRecommended = recommendedRaw != null && score.channel == recommendedRaw.channel)
        }
        val recommended = finalScores.firstOrNull { it.isRecommended }
        val currentScore = finalScores.firstOrNull { it.isCurrentChannel }

        val summaryReason = when {
            networksInBand.isEmpty() -> "No networks scanned on ${band.label}. Tap Refresh with Location enabled to detect interference."
            recommended == null -> "Insufficient channel data to recommend an optimal channel."
            currentScore != null && currentScore.channel == recommended.channel ->
                "Your current Channel ${currentScore.channel} is already optimal (${currentScore.interferencePercent}% interference)."
            currentScore != null && currentScore.interferencePercent > recommended.interferencePercent -> {
                val delta = currentScore.interferencePercent - recommended.interferencePercent
                "Switching from Ch ${currentScore.channel} to Ch ${recommended.channel} avoids ~$delta% interference (${recommended.overlappingApCount} overlapping AP(s))."
            }
            recommended.overlappingApCount == 0 ->
                "Channel ${recommended.channel} is clear with zero nearby overlapping access points."
            else ->
                "Channel ${recommended.channel} has the lowest interference (${recommended.interferencePercent}%, ${recommended.overlappingApCount} nearby AP(s))."
        }

        return WifiChannelReport(
            band = band,
            networksInBand = networksInBand,
            scores = finalScores,
            recommendedChannel = recommended,
            currentChannelScore = currentScore,
            currentNetworkChannel = currentCh,
            summaryReason = summaryReason
        )
    }

    fun isCurrentNetwork(
        ap: NearbyWifiNetwork,
        activeBssid: String?,
        activeSsid: String?,
        activeChannel: Int?
    ): Boolean {
        if (!activeBssid.isNullOrBlank() && ap.bssid.equals(activeBssid, ignoreCase = true)) return true
        return !activeSsid.isNullOrBlank() && ap.ssid == activeSsid && ap.channel == activeChannel
    }
}
