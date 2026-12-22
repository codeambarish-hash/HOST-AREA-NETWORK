package com.example.diagnostics

import com.example.data.local.NetworkTransport
import com.example.data.telemetry.NetworkSnapshot

/**
 * Classifies active internet connectivity into all 10 Phase 3 states using Android
 * ConnectivityManager/NetworkCapabilities plus optional DNS & HTTPS probe evidence.
 * Never treats a Wi-Fi or cellular radio connection alone as proof of working internet.
 */
object InternetConnectivityAnalyzer {

    fun analyze(
        snapshot: NetworkSnapshot,
        dnsResult: DnsQueryResult? = null,
        httpsResult: HttpsDiagnosticResult? = null,
        wasPreviouslyOffline: Boolean = false
    ): InternetConnectivityResult {
        val networkType = when (snapshot.transport) {
            NetworkTransport.WIFI -> "Wi-Fi"
            NetworkTransport.CELLULAR -> "Mobile Data"
            NetworkTransport.ETHERNET -> "Ethernet"
            NetworkTransport.NONE -> "None"
            else -> snapshot.transport.label
        }
        val connected = snapshot.isOnline || snapshot.wifiConnected || snapshot.cellularAvailable
        val hasInternetCap = snapshot.isOnline
        val validated = snapshot.isValidated

        val state = when {
            !connected -> InternetDiagnosticState.NO_ACTIVE_NETWORK
            dnsResult != null && !dnsResult.success && dnsResult.timedOut ->
                InternetDiagnosticState.CONNECTION_TIMEOUT
            httpsResult != null && !httpsResult.connected && httpsResult.timedOut ->
                InternetDiagnosticState.CONNECTION_TIMEOUT
            dnsResult != null && !dnsResult.success ->
                InternetDiagnosticState.DNS_RESOLUTION_FAILURE
            httpsResult != null && !httpsResult.connected ->
                InternetDiagnosticState.HTTPS_CONNECTION_FAILURE
            validated && wasPreviouslyOffline ->
                InternetDiagnosticState.NETWORK_RESTORED
            validated ->
                InternetDiagnosticState.INTERNET_AVAILABLE
            hasInternetCap && !validated ->
                InternetDiagnosticState.CONNECTED_WITHOUT_INTERNET
            snapshot.wifiConnected && !hasInternetCap ->
                InternetDiagnosticState.CONNECTED_WITHOUT_INTERNET
            snapshot.cellularAvailable && !hasInternetCap ->
                InternetDiagnosticState.NETWORK_TEMPORARILY_UNAVAILABLE
            snapshot.transport == NetworkTransport.WIFI ->
                InternetDiagnosticState.WIFI_CONNECTED
            snapshot.transport == NetworkTransport.CELLULAR ->
                InternetDiagnosticState.MOBILE_CONNECTED
            else -> InternetDiagnosticState.NETWORK_TEMPORARILY_UNAVAILABLE
        }

        val (statusLine, explanation) = when (state) {
            InternetDiagnosticState.NO_ACTIVE_NETWORK ->
                "Disconnected • No active network" to "No Wi-Fi, mobile data, or Ethernet interface is connected."
            InternetDiagnosticState.INTERNET_AVAILABLE ->
                "Connected • Internet Available" to "Android validated upstream internet connectivity on $networkType."
            InternetDiagnosticState.NETWORK_RESTORED ->
                "Connection Restored • Internet Available" to "Validated internet access has returned on $networkType."
            InternetDiagnosticState.CONNECTED_WITHOUT_INTERNET ->
                "Connected to $networkType • Internet Unavailable" to
                    "Device is linked to $networkType, but internet access is not validated. Possible captive portal, DNS, or upstream outage."
            InternetDiagnosticState.DNS_RESOLUTION_FAILURE ->
                "Connected to $networkType • DNS Resolution Failure" to
                    "Active network failed to resolve DNS queries (${dnsResult?.errorMessage ?: "resolver error"})."
            InternetDiagnosticState.HTTPS_CONNECTION_FAILURE ->
                "Connected to $networkType • HTTPS Connection Failure" to
                    "Secure HTTPS check failed (${httpsResult?.errorMessage ?: "destination or TLS issue"})."
            InternetDiagnosticState.CONNECTION_TIMEOUT ->
                "Connected to $networkType • Connection Timeout" to
                    "Diagnostic probes timed out waiting for a response."
            InternetDiagnosticState.NETWORK_TEMPORARILY_UNAVAILABLE ->
                "Network Temporarily Unavailable" to
                    "Active transport is present but internet routing is currently unavailable."
            InternetDiagnosticState.WIFI_CONNECTED ->
                "Wi-Fi Connected • Unverified" to
                    "Wi-Fi link is active; run DNS/HTTPS checks to confirm internet availability."
            InternetDiagnosticState.MOBILE_CONNECTED ->
                "Mobile Connected • Unverified" to
                    "Cellular link is active; run DNS/HTTPS checks to confirm internet availability."
        }

        return InternetConnectivityResult(
            state = state,
            networkType = networkType,
            isConnected = connected,
            hasInternetCapability = hasInternetCap,
            isValidated = validated,
            isVpnActive = snapshot.isVpnActive,
            statusLine = statusLine,
            explanation = explanation
        )
    }
}
