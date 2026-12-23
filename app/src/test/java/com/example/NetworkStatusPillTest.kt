package com.example

import com.example.data.local.NetworkTransport
import com.example.data.local.SpeedUnit
import com.example.data.telemetry.LiveNetworkSnapshot
import com.example.data.telemetry.MonitoringState
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.SpeedTestUiState
import com.example.monitoring.ConnectionStatus
import com.example.monitoring.InternetAvailability
import com.example.monitoring.LiveStabilityStatus
import com.example.monitoring.NetworkConnectionState
import com.example.monitoring.Phase1EngineStatus
import com.example.monitoring.Phase1MonitoringState
import com.example.monitoring.StabilityMetrics
import com.example.monitoring.TrafficRateSnapshot
import com.example.ui.components.NetworkPillVisualState
import com.example.ui.components.NetworkStatusPillResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkStatusPillTest {

    @Test
    fun resolve_connectedWifiShowsRealSpeedAndHealthyState() {
        val snapshot = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -54
        )
        val live = LiveNetworkSnapshot(lastActualDownloadMbps = 42.5, lastActualUploadMbps = 18.2)
        val phase1 = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                internetAvailability = InternetAvailability.VALIDATED
            )
        )

        val model = NetworkStatusPillResolver.resolve(
            snapshot = snapshot,
            liveSnapshot = live,
            monitoringState = MonitoringState.RUNNING_PASSIVE,
            phase1State = phase1,
            speedTestState = SpeedTestUiState(),
            speedUnit = SpeedUnit.MBPS,
            stabilityQuality = SignalQuality.EXCELLENT
        )

        assertEquals(NetworkPillVisualState.CONNECTED, model.visualState)
        assertEquals("Wi-Fi", model.connectionLabel)
        assertEquals("↓ 42.5 Mbps", model.compactMetricText)
        assertEquals("42.5 Mbps", model.downloadDisplay)
        assertEquals("18.2 Mbps", model.uploadDisplay)
        assertEquals("Speed Test", model.downloadSourceLabel)
        assertTrue(model.signalDisplay.contains("-54 dBm"))
        assertEquals("Healthy", model.healthStatusLabel)
    }

    @Test
    fun resolve_connectedWithoutMetricsShowsUnavailableInsteadOfZero() {
        val snapshot = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.CELLULAR,
            cellularAvailable = true
        )
        val phase1 = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.CELLULAR,
                internetAvailability = InternetAvailability.VALIDATED
            ),
            trafficRate = TrafficRateSnapshot(isDeviceTrafficSupported = false)
        )

        val model = NetworkStatusPillResolver.resolve(
            snapshot = snapshot,
            liveSnapshot = LiveNetworkSnapshot(),
            monitoringState = MonitoringState.RUNNING_PASSIVE,
            phase1State = phase1,
            speedTestState = SpeedTestUiState(),
            speedUnit = SpeedUnit.MBPS,
            stabilityQuality = SignalQuality.GOOD
        )

        assertEquals(NetworkPillVisualState.CONNECTED, model.visualState)
        assertEquals("Mobile", model.connectionLabel)
        assertEquals("Unavailable", model.compactMetricText)
        assertEquals("Unavailable", model.downloadDisplay)
        assertEquals("Unavailable", model.uploadDisplay)
        assertEquals("Unavailable", model.signalDisplay)
    }

    @Test
    fun resolve_disconnectedShowsNoInternet() {
        val snapshot = NetworkSnapshot(
            isOnline = false,
            isValidated = false,
            transport = NetworkTransport.NONE
        )
        val phase1 = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.DISCONNECTED,
                transport = NetworkTransport.NONE,
                internetAvailability = InternetAvailability.NO_INTERNET
            )
        )

        val model = NetworkStatusPillResolver.resolve(
            snapshot = snapshot,
            liveSnapshot = LiveNetworkSnapshot(),
            monitoringState = MonitoringState.CONNECTION_LOST,
            phase1State = phase1,
            speedTestState = SpeedTestUiState(),
            speedUnit = SpeedUnit.MBPS,
            stabilityQuality = SignalQuality.UNAVAILABLE
        )

        assertEquals(NetworkPillVisualState.DISCONNECTED, model.visualState)
        assertEquals("No Internet", model.compactMetricText)
        assertEquals("No Internet", model.healthStatusLabel)
    }

    @Test
    fun resolve_weakWifiSignalShowsWeakSignal() {
        val snapshot = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -82
        )
        val phase1 = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                internetAvailability = InternetAvailability.VALIDATED
            )
        )

        val model = NetworkStatusPillResolver.resolve(
            snapshot = snapshot,
            liveSnapshot = LiveNetworkSnapshot(),
            monitoringState = MonitoringState.RUNNING_PASSIVE,
            phase1State = phase1,
            speedTestState = SpeedTestUiState(),
            speedUnit = SpeedUnit.MBPS,
            stabilityQuality = SignalQuality.GOOD
        )

        assertEquals(NetworkPillVisualState.WEAK_SIGNAL, model.visualState)
        assertEquals("Weak Signal", model.compactMetricText)
    }

    @Test
    fun resolve_unstableSessionShowsUnstableNetwork() {
        val snapshot = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -58
        )
        val phase1 = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                internetAvailability = InternetAvailability.VALIDATED
            ),
            stability = StabilityMetrics(status = LiveStabilityStatus.UNSTABLE, stabilityScore = 45)
        )

        val model = NetworkStatusPillResolver.resolve(
            snapshot = snapshot,
            liveSnapshot = LiveNetworkSnapshot(),
            monitoringState = MonitoringState.RUNNING_PASSIVE,
            phase1State = phase1,
            speedTestState = SpeedTestUiState(),
            speedUnit = SpeedUnit.MBPS,
            stabilityQuality = SignalQuality.FAIR
        )

        assertEquals(NetworkPillVisualState.UNSTABLE, model.visualState)
        assertEquals("Unstable Network", model.compactMetricText)
    }

    @Test
    fun resolve_monitoringOffTakesPrecedenceWhenStopped() {
        val snapshot = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -55
        )
        val model = NetworkStatusPillResolver.resolve(
            snapshot = snapshot,
            liveSnapshot = LiveNetworkSnapshot(),
            monitoringState = MonitoringState.STOPPED,
            phase1State = Phase1MonitoringState(engineStatus = Phase1EngineStatus.STOPPED),
            speedTestState = SpeedTestUiState(),
            speedUnit = SpeedUnit.MBPS,
            stabilityQuality = SignalQuality.EXCELLENT
        )

        assertEquals(NetworkPillVisualState.MONITORING_OFF, model.visualState)
        assertEquals("Monitoring Off", model.compactMetricText)
        assertEquals("Monitoring Off", model.healthStatusLabel)
    }
}
