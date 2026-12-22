package com.example.monitoring.cellular

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager

/**
 * Safe summary of one active SIM subscription without exposing phone numbers, ICCIDs, or IMSIs.
 */
data class SimSubscriptionSummary(
    val subscriptionId: Int,
    val slotIndex: Int, // 0-based hardware slot; UI renders slotIndex + 1
    val carrierName: String,
    val displayName: String,
    val isDefaultDataSim: Boolean
)

/**
 * Normalized radio generation bucket used to adapt UI cards strictly to the active radio.
 */
enum class CellularGeneration(val label: String) {
    GEN_5G_SA("5G SA"),
    GEN_5G_NSA("5G NSA"),
    GEN_5G("5G NR"),
    GEN_4G_LTE("4G LTE"),
    GEN_3G("3G WCDMA"),
    GEN_2G("2G GSM"),
    UNKNOWN("Unknown")
}

/**
 * Parsed technology-specific cellular metrics. Unavailable fields remain strictly null.
 */
data class ParsedCellularMetrics(
    val generation: CellularGeneration = CellularGeneration.UNKNOWN,
    val lteRsrpDbm: Int? = null,
    val lteRsrqDb: Int? = null,
    val lteRssiDbm: Int? = null,
    val lteRssnrDb: Int? = null,
    val lteTimingAdvance: Int? = null,
    val lteLevel: Int? = null,
    val nrSsRsrpDbm: Int? = null,
    val nrSsRsrqDb: Int? = null,
    val nrSsSinrDb: Int? = null,
    val nrLevel: Int? = null,
    val gsmDbm: Int? = null,
    val gsmAsu: Int? = null,
    val gsmLevel: Int? = null,
    val gsmBitErrorRate: Int? = null,
    val wcdmaDbm: Int? = null,
    val wcdmaAsu: Int? = null,
    val wcdmaLevel: Int? = null,
    val wcdmaEcNoDb: Int? = null
)

/**
 * Pure parser and helper functions for Android cellular radio telemetry.
 * Strictly validates hardware sentinel values (CellInfo.UNAVAILABLE, INT_MAX) and
 * never fabricates LTE/NR metrics from generic dBm values.
 */
object CellularMetricsParser {

    fun serviceStateLabel(serviceState: Int?): String = when (serviceState) {
        ServiceState.STATE_IN_SERVICE -> "In service"
        ServiceState.STATE_OUT_OF_SERVICE -> "Out of service"
        ServiceState.STATE_EMERGENCY_ONLY -> "Emergency only"
        ServiceState.STATE_POWER_OFF -> "Power off"
        else -> "Unknown"
    }

    /**
     * Classifies registered network technology + optional API 30+ override network type
     * to distinguish 5G SA vs 5G NSA vs 4G LTE vs 3G vs 2G accurately.
     */
    @Suppress("DEPRECATION")
    fun classifyGeneration(
        dataNetworkType: Int?,
        overrideNetworkType: Int? = null,
        hasNrMetrics: Boolean = false,
        hasLteMetrics: Boolean = false
    ): CellularGeneration {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && overrideNetworkType != null) {
            when (overrideNetworkType) {
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> return CellularGeneration.GEN_5G_NSA
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA,
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO -> return CellularGeneration.GEN_4G_LTE
            }
        }
        return when (dataNetworkType) {
            TelephonyManager.NETWORK_TYPE_NR -> if (hasNrMetrics && !hasLteMetrics) {
                CellularGeneration.GEN_5G_SA
            } else {
                CellularGeneration.GEN_5G
            }
            TelephonyManager.NETWORK_TYPE_LTE -> CellularGeneration.GEN_4G_LTE
            TelephonyManager.NETWORK_TYPE_UMTS,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_TD_SCDMA,
            TelephonyManager.NETWORK_TYPE_EVDO_0,
            TelephonyManager.NETWORK_TYPE_EVDO_A,
            TelephonyManager.NETWORK_TYPE_EVDO_B,
            TelephonyManager.NETWORK_TYPE_EHRPD -> CellularGeneration.GEN_3G
            TelephonyManager.NETWORK_TYPE_GSM,
            TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_CDMA,
            TelephonyManager.NETWORK_TYPE_1xRTT,
            TelephonyManager.NETWORK_TYPE_IDEN -> CellularGeneration.GEN_2G
            else -> when {
                hasNrMetrics -> CellularGeneration.GEN_5G
                hasLteMetrics -> CellularGeneration.GEN_4G_LTE
                else -> CellularGeneration.UNKNOWN
            }
        }
    }

    /**
     * Reads valid active SIM subscriptions safely (never reads phone numbers, ICCID, or IMSI).
     * Never assumes slot 1 is the active data SIM.
     */
    @SuppressLint("MissingPermission")
    fun readActiveSubscriptions(context: Context, hasPhoneStatePermission: Boolean): List<SimSubscriptionSummary> {
        if (!hasPhoneStatePermission) return emptyList()
        val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            ?: return emptyList()
        val defaultDataSubId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { SubscriptionManager.getDefaultDataSubscriptionId() }
                .getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        } else {
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }
        val infos = runCatching { sm.activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
        return infos
            .sortedBy { it.simSlotIndex }
            .map { info ->
                val carrier = info.carrierName?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown carrier"
                val display = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${info.simSlotIndex + 1}"
                SimSubscriptionSummary(
                    subscriptionId = info.subscriptionId,
                    slotIndex = info.simSlotIndex,
                    carrierName = carrier,
                    displayName = display,
                    isDefaultDataSim = info.subscriptionId == defaultDataSubId
                )
            }
    }

    /**
     * Parses valid technology-specific values out of Android SignalStrength + registered CellInfo.
     */
    fun parseFromCellInfos(
        registeredCellInfos: List<CellInfo>,
        base: ParsedCellularMetrics = ParsedCellularMetrics()
    ): ParsedCellularMetrics {
        var acc = base
        registeredCellInfos.forEach { info ->
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr -> {
                    val css = info.cellSignalStrength as? CellSignalStrengthNr ?: return@forEach
                    acc = acc.mergeNr(css)
                }
                info is CellInfoLte -> {
                    acc = acc.mergeLte(info.cellSignalStrength)
                }
                info is CellInfoWcdma -> {
                    acc = acc.mergeWcdma(info.cellSignalStrength)
                }
                info is CellInfoGsm -> {
                    acc = acc.mergeGsm(info.cellSignalStrength)
                }
            }
        }
        return acc
    }

    fun ParsedCellularMetrics.mergeNr(css: CellSignalStrengthNr): ParsedCellularMetrics {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return this
        val rsrp = css.ssRsrp.takeIf { it != CellInfo.UNAVAILABLE && it in -156..-31 }
        val rsrq = css.ssRsrq.takeIf { it != CellInfo.UNAVAILABLE && it in -43..20 }
        val sinr = css.ssSinr.takeIf { it != CellInfo.UNAVAILABLE && it in -23..40 }
        val lvl = css.level.takeIf { it in 0..4 }
        return copy(
            nrSsRsrpDbm = nrSsRsrpDbm ?: rsrp,
            nrSsRsrqDb = nrSsRsrqDb ?: rsrq,
            nrSsSinrDb = nrSsSinrDb ?: sinr,
            nrLevel = nrLevel ?: lvl
        )
    }

    fun ParsedCellularMetrics.mergeLte(css: CellSignalStrengthLte): ParsedCellularMetrics {
        val rsrp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            css.rsrp.takeIf { it != CellInfo.UNAVAILABLE && it in -140..-43 }
        } else null
        val rsrq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            css.rsrq.takeIf { it != CellInfo.UNAVAILABLE && it in -34..3 }
        } else null
        val rssi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            css.rssi.takeIf { it != CellInfo.UNAVAILABLE && it in -113..-51 }
        } else null
        val rssnr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            css.rssnr.takeIf { it != CellInfo.UNAVAILABLE && it in -20..30 }
        } else null
        val ta = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            css.timingAdvance.takeIf { it != CellInfo.UNAVAILABLE && it in 0..1282 }
        } else null
        val lvl = css.level.takeIf { it in 0..4 }
        return copy(
            lteRsrpDbm = lteRsrpDbm ?: rsrp,
            lteRsrqDb = lteRsrqDb ?: rsrq,
            lteRssiDbm = lteRssiDbm ?: rssi,
            lteRssnrDb = lteRssnrDb ?: rssnr,
            lteTimingAdvance = lteTimingAdvance ?: ta,
            lteLevel = lteLevel ?: lvl
        )
    }

    fun ParsedCellularMetrics.mergeWcdma(css: CellSignalStrengthWcdma): ParsedCellularMetrics {
        val dbm = css.dbm.takeIf { it != CellInfo.UNAVAILABLE && it in -120..-24 }
        val asu = css.asuLevel.takeIf { it != CellInfo.UNAVAILABLE && it in 0..97 }
        val lvl = css.level.takeIf { it in 0..4 }
        val ecNo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            css.ecNo.takeIf { it != CellInfo.UNAVAILABLE && it in -24..1 }
        } else null
        return copy(
            wcdmaDbm = wcdmaDbm ?: dbm,
            wcdmaAsu = wcdmaAsu ?: asu,
            wcdmaLevel = wcdmaLevel ?: lvl,
            wcdmaEcNoDb = wcdmaEcNoDb ?: ecNo
        )
    }

    fun ParsedCellularMetrics.mergeGsm(css: CellSignalStrengthGsm): ParsedCellularMetrics {
        val dbm = css.dbm.takeIf { it != CellInfo.UNAVAILABLE && it in -113..-51 }
        val asu = css.asuLevel.takeIf { it != CellInfo.UNAVAILABLE && it in 0..31 }
        val lvl = css.level.takeIf { it in 0..4 }
        val ber = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            css.bitErrorRate.takeIf { it != CellInfo.UNAVAILABLE && it in 0..7 }
        } else null
        return copy(
            gsmDbm = gsmDbm ?: dbm,
            gsmAsu = gsmAsu ?: asu,
            gsmLevel = gsmLevel ?: lvl,
            gsmBitErrorRate = gsmBitErrorRate ?: ber
        )
    }

    /**
     * Converts LTE Timing Advance (0..1282) into an approximate distance label in meters/km
     * using the 3GPP formula (1 TA ≈ 78.12 m). Returns null when TA is unavailable.
     */
    fun timingAdvanceLabel(ta: Int?): String? {
        val value = ta?.takeIf { it in 0..1282 } ?: return null
        val meters = (value * 78.12).toInt()
        return if (meters >= 1000) {
            "$value (≈ ${String.format(java.util.Locale.US, "%.1f", meters / 1000.0)} km)"
        } else {
            "$value (≈ $meters m)"
        }
    }
}
