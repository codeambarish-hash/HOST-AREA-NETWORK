package com.example.monitoring.wifi

import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.os.Build

/**
 * Pure Wi-Fi frequency, band, channel, standard, and security-type mapping utilities.
 * Handles 2.4 GHz, 5 GHz, and 6 GHz accurately without inventing unsupported channels.
 */
object WifiChannelMapper {

    fun frequencyToBand(freqMhz: Int?): String? {
        val f = freqMhz?.takeIf { it > 0 } ?: return null
        return when {
            f in 2400..2500 -> "2.4 GHz"
            f in 4900..5900 -> "5 GHz"
            f in 5925..7125 -> "6 GHz"
            else -> "$f MHz"
        }
    }

    /**
     * Maps center frequency in MHz to IEEE 802.11 channel number.
     * Returns null when the frequency does not map cleanly to a standard Wi-Fi channel.
     */
    fun frequencyToChannel(freqMhz: Int?): Int? {
        val f = freqMhz?.takeIf { it > 0 } ?: return null
        return when {
            f == 2484 -> 14
            f in 2412..2472 && (f - 2407) % 5 == 0 -> (f - 2407) / 5
            f in 5170..5895 && (f - 5000) % 5 == 0 -> (f - 5000) / 5
            f in 4915..4980 && (f - 4000) % 5 == 0 -> (f - 4000) / 5
            f == 5935 -> 2 // 6 GHz channel 2 (special spacing)
            f in 5955..7115 && (f - 5950) % 5 == 0 -> (f - 5950) / 5
            else -> null
        }
    }

    /**
     * Returns a human-readable Wi-Fi generation label.
     * Correctly distinguishes Wi-Fi 6E when operating on 6 GHz with 802.11ax.
     */
    fun standardLabel(wifiStandard: Int?, frequencyMhz: Int? = null): String? {
        val std = wifiStandard ?: return null
        val is6Ghz = frequencyMhz != null && frequencyMhz in 5925..7125
        return when (std) {
            ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7 (802.11be)"
            ScanResult.WIFI_STANDARD_11AX -> if (is6Ghz) "Wi-Fi 6E (802.11ax)" else "Wi-Fi 6 (802.11ax)"
            ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
            ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
            ScanResult.WIFI_STANDARD_LEGACY -> "Legacy (802.11a/b/g)"
            else -> null
        }
    }

    /**
     * Maps Android's WifiInfo.currentSecurityType (API 31+) to a clear human-readable label.
     * Returns null when unknown or unsupported on the device.
     */
    fun securityTypeLabel(securityType: Int?): String? {
        val type = securityType ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return when (type) {
            WifiInfo.SECURITY_TYPE_OPEN -> "Open"
            WifiInfo.SECURITY_TYPE_WEP -> "WEP"
            WifiInfo.SECURITY_TYPE_PSK -> "WPA/WPA2-PSK"
            WifiInfo.SECURITY_TYPE_EAP -> "WPA2 Enterprise (EAP)"
            WifiInfo.SECURITY_TYPE_SAE -> "WPA3-SAE"
            WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> "WPA3 Enterprise (192-bit)"
            WifiInfo.SECURITY_TYPE_OWE -> "Enhanced Open (OWE)"
            WifiInfo.SECURITY_TYPE_WAPI_PSK -> "WAPI-PSK"
            WifiInfo.SECURITY_TYPE_WAPI_CERT -> "WAPI-CERT"
            WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE -> "WPA3 Enterprise"
            WifiInfo.SECURITY_TYPE_PASSPOINT_R1_R2 -> "Passpoint R1/R2"
            WifiInfo.SECURITY_TYPE_PASSPOINT_R3 -> "Passpoint R3"
            else -> null
        }
    }

    /**
     * Extracts human-readable security type from ScanResult.capabilities string.
     */
    fun parseSecurityFromCapabilities(capabilities: String?): String {
        val caps = capabilities?.uppercase().orEmpty()
        return when {
            caps.isBlank() -> "Unknown"
            caps.contains("SAE") && caps.contains("PSK") -> "WPA2/WPA3"
            caps.contains("SAE") -> "WPA3-SAE"
            caps.contains("WPA3") && caps.contains("EAP") -> "WPA3 Enterprise"
            caps.contains("OWE") -> "Enhanced Open (OWE)"
            caps.contains("WPA2") && caps.contains("EAP") -> "WPA2 Enterprise"
            caps.contains("WPA2") -> "WPA2-PSK"
            caps.contains("WPA") && caps.contains("EAP") -> "WPA Enterprise"
            caps.contains("WPA") -> "WPA-PSK"
            caps.contains("WEP") -> "WEP"
            else -> "Open"
        }
    }

    /**
     * Formats ScanResult channelWidth constant (API 23+) cleanly.
     */
    fun channelWidthLabel(channelWidth: Int?): String? = when (channelWidth) {
        ScanResult.CHANNEL_WIDTH_20MHZ -> "20 MHz"
        ScanResult.CHANNEL_WIDTH_40MHZ -> "40 MHz"
        ScanResult.CHANNEL_WIDTH_80MHZ -> "80 MHz"
        ScanResult.CHANNEL_WIDTH_160MHZ -> "160 MHz"
        ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> "80+80 MHz"
        4 /* ScanResult.CHANNEL_WIDTH_320MHZ (API 33+) */ -> "320 MHz"
        else -> null
    }
}
