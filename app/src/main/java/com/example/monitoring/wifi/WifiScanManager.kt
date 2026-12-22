package com.example.monitoring.wifi

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.telemetry.NearbyWifiNetwork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class WifiScanStatus(val label: String) {
    IDLE("Ready"),
    SCANNING("Scanning…"),
    FRESH("Fresh scan"),
    CACHED("Cached results"),
    THROTTLED("Scan throttled"),
    PERMISSION_DENIED("Permission required"),
    LOCATION_OFF("Location off"),
    UNAVAILABLE("Scan unavailable")
}

data class WifiScanState(
    val status: WifiScanStatus = WifiScanStatus.IDLE,
    val networks: List<NearbyWifiNetwork> = emptyList(),
    val lastScanTimestampMillis: Long? = null,
    val isConfirmedFresh: Boolean = false,
    val statusDetail: String? = null
)

/**
 * Optional, user-initiated nearby Wi-Fi scanner.
 *
 * Strictly obeys Android Wi-Fi scan restrictions:
 * - Never triggers continuous background scan loops.
 * - Explicitly reports THROTTLED when startScan() returns false.
 * - Uses SCAN_RESULTS_AVAILABLE_ACTION + EXTRA_RESULTS_UPDATED to distinguish
 *   confirmed fresh scans from cached scan results.
 * - Does not interfere with the Phase 1 live monitoring engine.
 */
class WifiScanManager(private val context: Context) {

    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _state = MutableStateFlow(WifiScanState())
    val state: StateFlow<WifiScanState> = _state.asStateFlow()

    private var receiverRegistered = false

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) return
            val updated = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
            publishCachedResults(
                confirmedFresh = updated,
                statusIfResults = if (updated) WifiScanStatus.FRESH else WifiScanStatus.CACHED,
                detail = if (updated) {
                    "Confirmed fresh scan results from Android Wi-Fi."
                } else {
                    "Showing cached results (Android throttled or skipped a fresh scan)."
                }
            )
        }
    }

    fun register() {
        if (receiverRegistered) return
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        runCatching {
            ContextCompat.registerReceiver(
                context,
                scanReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
    }

    fun unregister() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(scanReceiver) }
        receiverRegistered = false
    }

    /**
     * Loads currently cached scan results if permissions and settings permit, without
     * issuing a new scan request. Always clearly labeled as [WifiScanStatus.CACHED].
     */
    fun loadCachedIfPermitted(
        hasLocationPermission: Boolean,
        isLocationEnabled: Boolean,
        isWifiEnabled: Boolean
    ) {
        when {
            wifiManager == null -> _state.update {
                it.copy(
                    status = WifiScanStatus.UNAVAILABLE,
                    isConfirmedFresh = false,
                    statusDetail = "Wi-Fi service unavailable on this device."
                )
            }
            !isWifiEnabled -> _state.update {
                it.copy(
                    status = WifiScanStatus.UNAVAILABLE,
                    isConfirmedFresh = false,
                    networks = emptyList(),
                    statusDetail = "Turn Wi-Fi on to scan nearby networks."
                )
            }
            !hasLocationPermission -> _state.update {
                it.copy(
                    status = WifiScanStatus.PERMISSION_DENIED,
                    isConfirmedFresh = false,
                    networks = emptyList(),
                    statusDetail = "Grant Location permission to read nearby Wi-Fi networks."
                )
            }
            !isLocationEnabled -> _state.update {
                it.copy(
                    status = WifiScanStatus.LOCATION_OFF,
                    isConfirmedFresh = false,
                    networks = emptyList(),
                    statusDetail = "Enable Location services to view Wi-Fi scan results."
                )
            }
            else -> publishCachedResults(
                confirmedFresh = false,
                statusIfResults = WifiScanStatus.CACHED,
                detail = "Showing last cached results from Android Wi-Fi."
            )
        }
    }

    /**
     * Triggers a single user-initiated scan request while respecting Android scan throttling.
     * Returns the resulting status immediately (fresh results arrive asynchronously via receiver).
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun requestScan(
        hasLocationPermission: Boolean,
        isLocationEnabled: Boolean,
        isWifiEnabled: Boolean
    ): WifiScanStatus {
        val wm = wifiManager
        if (wm == null || !isWifiEnabled) {
            _state.update {
                it.copy(
                    status = WifiScanStatus.UNAVAILABLE,
                    isConfirmedFresh = false,
                    statusDetail = if (!isWifiEnabled) "Wi-Fi is turned off." else "Wi-Fi scanner unavailable."
                )
            }
            return WifiScanStatus.UNAVAILABLE
        }
        if (!hasLocationPermission) {
            _state.update {
                it.copy(
                    status = WifiScanStatus.PERMISSION_DENIED,
                    isConfirmedFresh = false,
                    statusDetail = "Location permission required for nearby Wi-Fi scanning."
                )
            }
            return WifiScanStatus.PERMISSION_DENIED
        }
        if (!isLocationEnabled) {
            _state.update {
                it.copy(
                    status = WifiScanStatus.LOCATION_OFF,
                    isConfirmedFresh = false,
                    statusDetail = "Location services must be enabled on this Android version."
                )
            }
            return WifiScanStatus.LOCATION_OFF
        }

        register()
        _state.update {
            it.copy(
                status = WifiScanStatus.SCANNING,
                statusDetail = "Requesting Wi-Fi scan…"
            )
        }

        val started = runCatching { wm.startScan() }.getOrDefault(false)
        return if (started) {
            WifiScanStatus.SCANNING
        } else {
            publishCachedResults(
                confirmedFresh = false,
                statusIfResults = WifiScanStatus.THROTTLED,
                detail = "Android throttled the scan request (showing cached results if available)."
            )
            WifiScanStatus.THROTTLED
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun publishCachedResults(
        confirmedFresh: Boolean,
        statusIfResults: WifiScanStatus,
        detail: String
    ) {
        val results: List<ScanResult> = runCatching {
            wifiManager?.scanResults ?: emptyList()
        }.getOrDefault(emptyList())

        val mapped = results
            .filter { sr ->
                val name = extractSsid(sr)
                name.isNotBlank()
            }
            .sortedByDescending { it.level }
            .distinctBy { "${extractSsid(it)}_${it.BSSID}" }
            .take(25)
            .map { sr ->
                val ssid = extractSsid(sr)
                NearbyWifiNetwork(
                    ssid = ssid,
                    bssid = sr.BSSID.orEmpty(),
                    rssiDbm = sr.level,
                    frequencyMhz = sr.frequency,
                    channel = WifiChannelMapper.frequencyToChannel(sr.frequency) ?: 0,
                    band = WifiChannelMapper.frequencyToBand(sr.frequency) ?: "${sr.frequency} MHz",
                    capabilities = sr.capabilities.orEmpty()
                )
            }

        val now = System.currentTimeMillis()
        _state.update {
            it.copy(
                status = if (mapped.isEmpty() && statusIfResults == WifiScanStatus.CACHED) WifiScanStatus.IDLE else statusIfResults,
                networks = mapped,
                lastScanTimestampMillis = if (mapped.isNotEmpty() || confirmedFresh) now else it.lastScanTimestampMillis,
                isConfirmedFresh = confirmedFresh,
                statusDetail = if (mapped.isEmpty()) "No nearby networks visible in scan results." else detail
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSsid(sr: ScanResult): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val modern = runCatching { sr.wifiSsid?.toString()?.removeSurrounding("\"") }.getOrNull()
            if (!modern.isNullOrBlank() && modern != "<unknown ssid>") return modern
        }
        return sr.SSID.orEmpty().removeSurrounding("\"").takeUnless { it == "<unknown ssid>" }.orEmpty()
    }
}
