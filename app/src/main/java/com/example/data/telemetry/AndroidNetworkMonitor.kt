package com.example.data.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.SupplicantState
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telephony.CellInfo
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellSignalStrength
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.data.local.MetricSource
import com.example.data.local.MetricStatus
import com.example.data.local.NetworkTransport
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.net.Inet4Address
import java.net.Inet6Address
import java.util.concurrent.Executors

class AndroidNetworkMonitor(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val telephonyManager =
        context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    fun hasLocationPermission(): Boolean {
        val fine = hasFineLocationPermission()
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

    fun hasNearbyWifiPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun hasTelephonyHardware(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    fun isAirplaneModeOn(): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    }.getOrDefault(false)

    fun isWifiEnabled(): Boolean = runCatching {
        wifiManager?.isWifiEnabled == true
    }.getOrDefault(false)

    fun isLocationServicesEnabled(): Boolean = runCatching {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@runCatching false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun isMobileDataEnabled(): Boolean? {
        if (!hasTelephonyHardware()) return null
        val tm = telephonyManager ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val direct = runCatching { tm.isDataEnabled }.getOrNull()
            if (direct != null) return direct
        }
        return runCatching {
            val raw = Settings.Global.getInt(context.contentResolver, "mobile_data", -1)
            when (raw) {
                1 -> true
                0 -> false
                else -> null
            }
        }.getOrNull()
    }

    /**
     * Reads current device battery percentage (1..100) without requiring extra permissions.
     */
    fun getBatteryPercent(): Int? {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val direct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (direct != null && direct in 1..100) return direct
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else null
    }

    /**
     * Returns whether the device screen is currently interactive (awake).
     */
    fun isScreenInteractive(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isInteractive ?: true
    }

    /**
     * Emits whenever ConnectivityManager detects network/capability/link changes or
     * API 31+ TelephonyCallback receives signal strength or display-info updates.
     * Unregisters callbacks cleanly when the collecting coroutine scope cancels.
     */
    fun observeRadioAndNetworkEvents(): Flow<Unit> = callbackFlow {
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(Unit) }
            override fun onLost(network: Network) { trySend(Unit) }
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(Unit)
            }
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                trySend(Unit)
            }
        }
        val registeredNet = runCatching {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
            true
        }.getOrDefault(false)

        val systemStateReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                trySend(Unit)
            }
        }
        val stateFilter = IntentFilter().apply {
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        }
        val registeredReceiver = runCatching {
            ContextCompat.registerReceiver(
                context,
                systemStateReceiver,
                stateFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrDefault(false)

        var telephonyExecutor: java.util.concurrent.ExecutorService? = null
        var registeredTelephonyCallback: Any? = null
        val tm = telephonyManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && tm != null && hasTelephonyHardware()) {
            val exec = Executors.newSingleThreadExecutor()
            val cb = object : TelephonyCallback(),
                TelephonyCallback.SignalStrengthsListener,
                TelephonyCallback.DisplayInfoListener,
                TelephonyCallback.ServiceStateListener {
                override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                    trySend(Unit)
                }

                override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                    trySend(Unit)
                }

                override fun onServiceStateChanged(serviceState: ServiceState) {
                    trySend(Unit)
                }
            }
            val registered = runCatching {
                tm.registerTelephonyCallback(exec, cb)
                true
            }.getOrDefault(false)
            if (registered) {
                telephonyExecutor = exec
                registeredTelephonyCallback = cb
            } else {
                exec.shutdownNow()
            }
        }

        awaitClose {
            if (registeredNet) {
                runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
            }
            if (registeredReceiver) {
                runCatching { context.unregisterReceiver(systemStateReceiver) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && tm != null && registeredTelephonyCallback is TelephonyCallback) {
                runCatching { tm.unregisterTelephonyCallback(registeredTelephonyCallback) }
            }
            telephonyExecutor?.shutdownNow()
        }
    }

    @SuppressLint("MissingPermission")
    fun captureSnapshot(): NetworkSnapshot {
        val locationGranted = hasLocationPermission()
        val phoneStateGranted = hasPhoneStatePermission()
        val nearbyWifiGranted = hasNearbyWifiPermission()

        val activeNetwork = connectivityManager.activeNetwork
        val capabilities = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val linkProperties = activeNetwork?.let { connectivityManager.getLinkProperties(it) }

        val isOnline = capabilities != null &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = capabilities != null &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val isWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isCellular = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val isEthernet = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val isVpn = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val isBluetooth = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) == true
        val isMetered = connectivityManager.isActiveNetworkMetered

        val transport = when {
            isWifi -> NetworkTransport.WIFI
            isCellular -> NetworkTransport.CELLULAR
            isEthernet -> NetworkTransport.ETHERNET
            isBluetooth -> NetworkTransport.BLUETOOTH
            isVpn -> NetworkTransport.VPN
            isOnline -> NetworkTransport.UNKNOWN
            else -> NetworkTransport.NONE
        }

        val availabilityNotes = mutableListOf<String>()

        // --- Wi-Fi Telemetry ---
        val airplaneOn = isAirplaneModeOn()
        val wifiEnabled = isWifiEnabled()
        val locationServicesEnabled = isLocationServicesEnabled()
        val mobileDataEnabled = isMobileDataEnabled()
        val telephonyHardware = hasTelephonyHardware()

        val wifiInfo: WifiInfo? = extractWifiInfo(capabilities)
        val supplicant = runCatching { wifiInfo?.supplicantState }.getOrNull()
        val wifiReconnecting = !isWifi && wifiEnabled && supplicant in setOf(
            SupplicantState.ASSOCIATING,
            SupplicantState.ASSOCIATED,
            SupplicantState.AUTHENTICATING,
            SupplicantState.FOUR_WAY_HANDSHAKE,
            SupplicantState.GROUP_HANDSHAKE
        )
        val rawSsid = wifiInfo?.ssid?.removeSurrounding("\"")
        val cleanSsid = rawSsid?.takeIf {
            it.isNotBlank() && it != "<unknown ssid>" && it != "0x"
        }
        val wifiRssi = extractWifiRssi(capabilities, wifiInfo)
        val wifiFreq = wifiInfo?.frequency?.takeIf { it > 0 }
        val wifiBand = wifiFreq?.let { frequencyToBand(it) }
        val wifiChannel = wifiFreq?.let { frequencyToChannel(it) }?.takeIf { it > 0 }
        val wifiStandard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null) {
            wifiStandardLabel(wifiInfo.wifiStandard)
        } else if (isWifi) {
            "Wi-Fi"
        } else {
            null
        }
        val wifiLinkSpeed = wifiInfo?.linkSpeed?.takeIf { it > 0 }
        val wifiBssid = wifiInfo?.bssid?.takeIf {
            it.isNotBlank() && it != "02:00:00:00:00:00"
        }

        val (wifiStatus, wifiExplanation) = when {
            !isWifi -> MetricStatus.NOT_APPLICABLE to "Wi-Fi is not the active transport."
            wifiRssi != null && cleanSsid != null -> MetricStatus.ACTUAL to null
            wifiRssi != null && !locationGranted -> {
                availabilityNotes.add("Wi-Fi SSID requires Location permission on this Android version.")
                MetricStatus.ACTUAL to "RSSI measured; grant Location permission to reveal SSID and nearby access points."
            }
            !locationGranted -> {
                availabilityNotes.add("Grant Location permission to read Wi-Fi details.")
                MetricStatus.PERMISSION_DENIED to "Location permission is needed to inspect SSID and scan results."
            }
            else -> MetricStatus.UNAVAILABLE to "Wi-Fi link metrics are unavailable from the platform."
        }

        // --- Cellular Telemetry (strict separation of generic vs LTE RSRP vs 5G NR SS-RSRP) ---
        val cellularData = captureCellularMetrics(isCellular, locationGranted, phoneStateGranted, availabilityNotes)

        // --- Link Properties (IPv4, IPv6, Gateway, DNS) ---
        val localIpv4 = linkProperties?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
        val localIpv6 = linkProperties?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet6Address && !it.isLoopbackAddress }
            ?.hostAddress
        val gatewayAddress = linkProperties?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway != null && !it.gateway!!.isAnyLocalAddress }
            ?.gateway
            ?.hostAddress
            ?: linkProperties?.routes
                ?.mapNotNull { it.gateway }
                ?.firstOrNull { !it.isAnyLocalAddress && !it.isLoopbackAddress }
                ?.hostAddress
        val dnsList = linkProperties?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()

        val downEstMbps = capabilities?.linkDownstreamBandwidthKbps
            ?.takeIf { it > 0 }
            ?.let { it / 1000.0 }
        val upEstMbps = capabilities?.linkUpstreamBandwidthKbps
            ?.takeIf { it > 0 }
            ?.let { it / 1000.0 }

        val primaryName = when {
            isWifi && cleanSsid != null -> cleanSsid
            isWifi -> "Connected Wi-Fi"
            isCellular && cellularData.carrier != null -> "${cellularData.carrier} (${cellularData.networkType ?: "Mobile"})"
            isCellular -> cellularData.networkType ?: "Mobile Data"
            isEthernet -> "Wired Ethernet"
            isOnline -> "Active Network"
            else -> "Offline"
        }

        val canReadScans = locationGranted && locationServicesEnabled && wifiEnabled &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || nearbyWifiGranted || locationGranted)
        val nearbyNetworks = if (canReadScans) readNearbyWifiScans() else emptyList()
        val scanTime = if (nearbyNetworks.isNotEmpty()) System.currentTimeMillis() else null

        val deviceSummary = "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

        return NetworkSnapshot(
            isOnline = isOnline,
            isValidated = isValidated,
            transport = transport,
            activeTransport = transport.label,
            primaryNetworkName = primaryName,
            wifiConnected = isWifi,
            wifiSsid = cleanSsid,
            wifiBssid = wifiBssid,
            wifiRssiDbm = wifiRssi,
            wifiFrequencyMhz = wifiFreq,
            wifiChannel = wifiChannel,
            wifiBand = wifiBand,
            wifiStandard = wifiStandard,
            wifiLinkSpeedMbps = wifiLinkSpeed,
            wifiStatus = wifiStatus,
            wifiSource = MetricSource.ANDROID_WIFI_API,
            wifiExplanation = wifiExplanation,
            cellularAvailable = cellularData.available,
            cellularState = cellularData.state,
            cellularCarrier = cellularData.carrier,
            cellularSimSlot = cellularData.simSlot,
            cellularType = cellularData.networkType,
            cellularLevel = cellularData.signalLevel,
            cellularGenericDbm = cellularData.genericDbm,
            lteRsrpDbm = cellularData.lteRsrpDbm,
            lteRsrqDb = cellularData.lteRsrqDb,
            lteRssnrDb = cellularData.lteRssnrDb,
            nrSsRsrpDbm = cellularData.nrSsRsrpDbm,
            nrSsRsrqDb = cellularData.nrSsRsrqDb,
            nrSsSinrDb = cellularData.nrSsSinrDb,
            cellularAsu = cellularData.asuLevel,
            cellularStatus = cellularData.status,
            cellularSource = MetricSource.ANDROID_TELEPHONY_API,
            isMetered = isMetered,
            isVpnActive = isVpn,
            interfaceName = linkProperties?.interfaceName,
            localIpv4 = localIpv4,
            localIpv6 = localIpv6,
            gatewayAddress = gatewayAddress,
            dnsServers = dnsList,
            linkDownstreamMbps = downEstMbps,
            linkUpstreamMbps = upEstMbps,
            hasLocationPermission = locationGranted,
            hasPhoneStatePermission = phoneStateGranted,
            hasNearbyWifiPermission = nearbyWifiGranted,
            isAirplaneModeOn = airplaneOn,
            isWifiEnabled = wifiEnabled,
            isWifiReconnecting = wifiReconnecting,
            isMobileDataEnabled = mobileDataEnabled,
            isLocationServicesEnabled = locationServicesEnabled,
            hasTelephonyHardware = telephonyHardware,
            isCellularOutOfService = cellularData.isOutOfService,
            isCellularSearching = cellularData.isSearching,
            wifiScanAvailable = canReadScans,
            nearbyWifiNetworks = nearbyNetworks,
            scanTimestampMillis = scanTime,
            deviceSummary = deviceSummary,
            availabilityNotes = availabilityNotes,
            timestampMillis = System.currentTimeMillis()
        )
    }

    private data class CellularCapture(
        val available: Boolean,
        val state: CellularRadioState,
        val carrier: String?,
        val simSlot: Int?,
        val networkType: String?,
        val signalLevel: Int?,
        val genericDbm: Int?,
        val lteRsrpDbm: Int?,
        val lteRsrqDb: Int?,
        val lteRssnrDb: Int?,
        val nrSsRsrpDbm: Int?,
        val nrSsRsrqDb: Int?,
        val nrSsSinrDb: Int?,
        val asuLevel: Int?,
        val status: MetricStatus,
        val isOutOfService: Boolean = false,
        val isSearching: Boolean = false
    )

    @SuppressLint("MissingPermission")
    private fun captureCellularMetrics(
        isCellularActive: Boolean,
        locationGranted: Boolean,
        phoneStateGranted: Boolean,
        availabilityNotes: MutableList<String>
    ): CellularCapture {
        val tm = telephonyManager
        if (!hasTelephonyHardware() || tm == null) {
            availabilityNotes.add("No telephony hardware detected on this device.")
            return CellularCapture(
                available = false,
                state = CellularRadioState.NO_TELEPHONY_HARDWARE,
                carrier = null, simSlot = null, networkType = null,
                signalLevel = null, genericDbm = null,
                lteRsrpDbm = null, lteRsrqDb = null, lteRssnrDb = null,
                nrSsRsrpDbm = null, nrSsRsrqDb = null, nrSsSinrDb = null,
                asuLevel = null, status = MetricStatus.NOT_APPLICABLE
            )
        }

        if (isAirplaneModeOn()) {
            availabilityNotes.add("Airplane mode is enabled.")
            return CellularCapture(
                available = false,
                state = CellularRadioState.AIRPLANE_MODE,
                carrier = null, simSlot = null, networkType = null,
                signalLevel = null, genericDbm = null,
                lteRsrpDbm = null, lteRsrqDb = null, lteRssnrDb = null,
                nrSsRsrpDbm = null, nrSsRsrqDb = null, nrSsSinrDb = null,
                asuLevel = null, status = MetricStatus.UNAVAILABLE
            )
        }

        val simState = runCatching { tm.simState }.getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN)
        if (simState == TelephonyManager.SIM_STATE_ABSENT) {
            availabilityNotes.add("No SIM card detected.")
            return CellularCapture(
                available = false,
                state = CellularRadioState.NO_SIM,
                carrier = null, simSlot = null, networkType = null,
                signalLevel = null, genericDbm = null,
                lteRsrpDbm = null, lteRsrqDb = null, lteRssnrDb = null,
                nrSsRsrpDbm = null, nrSsRsrqDb = null, nrSsSinrDb = null,
                asuLevel = null, status = MetricStatus.UNAVAILABLE
            )
        }

        val carrier = runCatching {
            tm.networkOperatorName?.takeIf { it.isNotBlank() }
        }.getOrNull()

        val simSlot: Int? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val subId = SubscriptionManager.getDefaultDataSubscriptionId()
                if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                    val slot = SubscriptionManager.getSlotIndex(subId)
                    if (slot >= 0) slot + 1 else null
                } else null
            }.getOrNull()
        } else null

        val networkType = if (phoneStateGranted) {
            runCatching {
                cellularTypeLabel(tm.dataNetworkType)
            }.getOrNull()
        } else null

        var genericDbm: Int? = null
        var signalLevel: Int? = null
        var asuLevel: Int? = null
        var lteRsrp: Int? = null
        var lteRsrq: Int? = null
        var lteRssnr: Int? = null
        var nrSsRsrp: Int? = null
        var nrSsRsrq: Int? = null
        var nrSsSinr: Int? = null

        // 1. Inspect SignalStrength API (API 29+) — separates LTE and NR cleanly
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val ss = runCatching { tm.signalStrength }.getOrNull()
            if (ss != null) {
                signalLevel = ss.level.takeIf { it in 0..4 }
                ss.cellSignalStrengths.forEach { css ->
                    when (css) {
                        is CellSignalStrengthNr -> {
                            css.ssRsrp.takeIf { it != CellInfo.UNAVAILABLE && it in -156..-31 }?.let { nrSsRsrp = it }
                            css.ssRsrq.takeIf { it != CellInfo.UNAVAILABLE && it in -43..20 }?.let { nrSsRsrq = it }
                            css.ssSinr.takeIf { it != CellInfo.UNAVAILABLE && it in -23..40 }?.let { nrSsSinr = it }
                            css.asuLevel.takeIf { it != CellInfo.UNAVAILABLE && it in 0..97 }?.let { asuLevel = it }
                        }
                        is CellSignalStrengthLte -> {
                            css.rsrp.takeIf { it != CellInfo.UNAVAILABLE && it in -140..-43 }?.let { lteRsrp = it }
                            css.rsrq.takeIf { it != CellInfo.UNAVAILABLE && it in -34..3 }?.let { lteRsrq = it }
                            css.rssnr.takeIf { it != CellInfo.UNAVAILABLE && it in -20..30 }?.let { lteRssnr = it }
                            css.asuLevel.takeIf { it != CellInfo.UNAVAILABLE && it in 0..97 }?.let { asuLevel = it }
                        }
                        else -> {
                            css.dbm.takeIf { it != CellInfo.UNAVAILABLE && it in -140..-30 }?.let {
                                if (genericDbm == null) genericDbm = it
                            }
                            css.asuLevel.takeIf { it != CellInfo.UNAVAILABLE && it in 0..97 }?.let {
                                if (asuLevel == null) asuLevel = it
                            }
                        }
                    }
                }
            }
        }

        // 2. Inspect registered CellInfo when fine location permission is granted
        if (locationGranted) {
            val cellInfos = runCatching { tm.allCellInfo ?: emptyList() }.getOrDefault(emptyList())
            val registered = cellInfos.filter { it.isRegistered }
            registered.forEach { info ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) {
                    val css = info.cellSignalStrength as? CellSignalStrengthNr
                    if (css != null) {
                        if (nrSsRsrp == null) css.ssRsrp.takeIf { it != CellInfo.UNAVAILABLE && it in -156..-31 }?.let { nrSsRsrp = it }
                        if (nrSsRsrq == null) css.ssRsrq.takeIf { it != CellInfo.UNAVAILABLE && it in -43..20 }?.let { nrSsRsrq = it }
                        if (nrSsSinr == null) css.ssSinr.takeIf { it != CellInfo.UNAVAILABLE && it in -23..40 }?.let { nrSsSinr = it }
                    }
                } else if (info is CellInfoLte) {
                    val css = info.cellSignalStrength
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        if (lteRsrp == null) css.rsrp.takeIf { it in -140..-43 }?.let { lteRsrp = it }
                        if (lteRsrq == null) css.rsrq.takeIf { it in -34..3 }?.let { lteRsrq = it }
                        if (lteRssnr == null) css.rssnr.takeIf { it in -20..30 }?.let { lteRssnr = it }
                    }
                }
            }
        }

        val hasTechSpecific = nrSsRsrp != null || lteRsrp != null
        val hasAnySignal = hasTechSpecific || genericDbm != null || signalLevel != null

        val (state, status) = when {
            !phoneStateGranted && !locationGranted && !hasAnySignal -> {
                availabilityNotes.add("Cellular radio details require Phone State or Location permission.")
                CellularRadioState.PERMISSION_DENIED to MetricStatus.PERMISSION_DENIED
            }
            hasTechSpecific && isCellularActive -> CellularRadioState.CONNECTED_FULL to MetricStatus.ACTUAL
            hasAnySignal && !isCellularActive -> CellularRadioState.STANDBY to MetricStatus.ACTUAL
            hasAnySignal -> CellularRadioState.CONNECTED_PARTIAL to MetricStatus.ACTUAL
            !phoneStateGranted -> {
                availabilityNotes.add("Grant Phone permission to read cellular network type.")
                CellularRadioState.PERMISSION_DENIED to MetricStatus.PERMISSION_DENIED
            }
            else -> CellularRadioState.UNAVAILABLE to MetricStatus.UNAVAILABLE
        }

        val serviceState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            (phoneStateGranted || locationGranted)
        ) {
            runCatching { tm.serviceState }.getOrNull()
        } else null
        val isOutOfService = serviceState?.state == ServiceState.STATE_OUT_OF_SERVICE ||
            serviceState?.state == ServiceState.STATE_EMERGENCY_ONLY
        val isSearching = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && serviceState != null) {
            runCatching { serviceState.isSearching }.getOrDefault(false)
        } else false

        return CellularCapture(
            available = (isCellularActive || carrier != null || hasAnySignal) && !isOutOfService,
            state = state,
            carrier = carrier,
            simSlot = simSlot,
            networkType = networkType,
            signalLevel = signalLevel,
            genericDbm = genericDbm,
            lteRsrpDbm = lteRsrp,
            lteRsrqDb = lteRsrq,
            lteRssnrDb = lteRssnr,
            nrSsRsrpDbm = nrSsRsrp,
            nrSsRsrqDb = nrSsRsrq,
            nrSsSinrDb = nrSsSinr,
            asuLevel = asuLevel,
            status = status,
            isOutOfService = isOutOfService,
            isSearching = isSearching
        )
    }

    @Suppress("DEPRECATION")
    private fun extractWifiInfo(capabilities: NetworkCapabilities?): WifiInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val transportInfo = capabilities?.transportInfo
            if (transportInfo is WifiInfo) return transportInfo
        }
        return runCatching { wifiManager?.connectionInfo }.getOrNull()
    }

    private fun extractWifiRssi(capabilities: NetworkCapabilities?, wifiInfo: WifiInfo?): Int? {
        val infoRssi = wifiInfo?.rssi?.takeIf { it in -126..-1 }
        if (infoRssi != null) return infoRssi
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        ) {
            val sig = capabilities.signalStrength
            if (sig != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && sig in -126..-1) {
                return sig
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readNearbyWifiScans(): List<NearbyWifiNetwork> {
        val results: List<ScanResult> = runCatching {
            wifiManager?.scanResults ?: emptyList()
        }.getOrDefault(emptyList())

        return results
            .filter { !it.SSID.isNullOrBlank() }
            .sortedByDescending { it.level }
            .distinctBy { "${it.SSID}_${it.BSSID}" }
            .take(15)
            .map { sr ->
                NearbyWifiNetwork(
                    ssid = sr.SSID,
                    bssid = sr.BSSID ?: "",
                    rssiDbm = sr.level,
                    frequencyMhz = sr.frequency,
                    channel = frequencyToChannel(sr.frequency),
                    band = frequencyToBand(sr.frequency),
                    capabilities = sr.capabilities ?: ""
                )
            }
    }

    private fun frequencyToBand(freqMhz: Int): String = when {
        freqMhz in 2400..2500 -> "2.4 GHz"
        freqMhz in 4900..5900 -> "5 GHz"
        freqMhz >= 5925 -> "6 GHz"
        else -> "$freqMhz MHz"
    }

    private fun frequencyToChannel(freqMhz: Int): Int = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
        freqMhz in 5170..5825 -> (freqMhz - 5000) / 5
        freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
        else -> 0
    }

    private fun wifiStandardLabel(standard: Int): String = when (standard) {
        ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7"
        ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6"
        ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5"
        ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4"
        ScanResult.WIFI_STANDARD_LEGACY -> "Legacy Wi-Fi"
        else -> "Wi-Fi"
    }

    @Suppress("DEPRECATION")
    private fun cellularTypeLabel(type: Int): String? = when (type) {
        TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
        TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
        TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_UMTS -> "3G UMTS"
        TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_GPRS,
        TelephonyManager.NETWORK_TYPE_GSM -> "2G GSM"
        TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A,
        TelephonyManager.NETWORK_TYPE_EVDO_B -> "CDMA"
        TelephonyManager.NETWORK_TYPE_IWLAN -> "IWLAN"
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> null
        else -> "Cellular"
    }
}
