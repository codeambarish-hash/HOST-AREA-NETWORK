package com.example

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MetricStatus
import com.example.data.local.NetworkTransport
import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.NetworkSnapshot
import com.example.widget.HanMiniWidgetProvider
import com.example.widget.HanNetworkMonitorWidgetProvider
import com.example.widget.HanSpeedTestWidgetProvider
import com.example.widget.HanSpeedTestWidgetService
import com.example.widget.HanSpeedometerWidgetProvider
import com.example.widget.HanWidgetKind
import com.example.widget.HanWidgetPinHelper
import com.example.widget.HanWidgetState
import com.example.widget.SpeedometerGaugeRenderer
import com.example.widget.SpeedometerScale
import com.example.widget.TrafficRateCalculator
import com.example.widget.TrafficSample
import com.example.widget.WidgetStatusFormatter
import com.example.widget.WidgetStatusInfo
import com.example.widget.WidgetStatusTone
import com.example.widget.buildMiniRemoteViews
import com.example.widget.buildNetworkMonitorRemoteViews
import com.example.widget.buildSpeedTestRemoteViews
import com.example.widget.buildSpeedometerRemoteViews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanWidgetTest {

    @Test
    fun `all four HAN widgets are registered for launcher widget picker`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
            `package` = context.packageName
        }
        val receivers = pm.queryBroadcastReceivers(intent, 0).map { it.activityInfo.name }.toSet()

        assertTrue(receivers.contains(HanMiniWidgetProvider::class.java.name))
        assertTrue(receivers.contains(HanNetworkMonitorWidgetProvider::class.java.name))
        assertTrue(receivers.contains(HanSpeedTestWidgetProvider::class.java.name))
        assertTrue(receivers.contains(HanSpeedometerWidgetProvider::class.java.name))
    }

    @Test
    fun `speed test foreground service declares dataSync type`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val serviceInfo = context.packageManager.getServiceInfo(
            ComponentName(context, HanSpeedTestWidgetService::class.java),
            0
        )
        assertFalse(serviceInfo.exported)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, serviceInfo.foregroundServiceType)
        }
    }

    @Test
    fun `traffic rate calculator applies exact formula and handles edge cases honestly`() {
        // 1,250,000 bytes in 1 second == 10.0 Mbps
        val prev = TrafficSample(rxBytes = 10_000_000L, txBytes = 5_000_000L, elapsedRealtimeMs = 1_000L)
        val curr = TrafficSample(rxBytes = 11_250_000L, txBytes = 5_625_000L, elapsedRealtimeMs = 2_000L)
        val rate = TrafficRateCalculator.calculate(prev, curr)
        assertTrue(rate.isSupported)
        assertEquals(10.0, rate.downloadMbps!!, 0.001)
        assertEquals(5.0, rate.uploadMbps!!, 0.001)

        // Idle traffic == 0.0 Mbps
        val idle = TrafficRateCalculator.calculate(
            TrafficSample(1_000L, 1_000L, 1_000L),
            TrafficSample(1_000L, 1_000L, 2_000L)
        )
        assertEquals(0.0, idle.downloadMbps!!, 0.0001)
        assertEquals(0.0, idle.uploadMbps!!, 0.0001)

        // First baseline read == null (never fabricates)
        val first = TrafficRateCalculator.calculate(null, curr)
        assertTrue(first.isSupported)
        assertNull(first.downloadMbps)

        // Counter reset after reboot == null
        val reset = TrafficRateCalculator.calculate(curr, TrafficSample(100L, 50L, 3_000L))
        assertNull(reset.downloadMbps)

        // Unsupported TrafficStats == isSupported false
        val unsupported = TrafficRateCalculator.calculate(prev, TrafficSample(-1L, -1L, 3_000L))
        assertFalse(unsupported.isSupported)
        assertNull(unsupported.downloadMbps)
    }

    @Test
    fun `speedometer scale adapts cleanly without clipping`() {
        assertEquals(10.0, SpeedometerScale.resolveMaxMbps(0.0), 0.001)
        assertEquals(10.0, SpeedometerScale.resolveMaxMbps(6.5), 0.001)
        assertEquals(50.0, SpeedometerScale.resolveMaxMbps(12.0), 0.001)
        assertEquals(100.0, SpeedometerScale.resolveMaxMbps(75.0), 0.001)
        assertEquals(250.0, SpeedometerScale.resolveMaxMbps(160.0), 0.001)
        assertEquals(500.0, SpeedometerScale.resolveMaxMbps(320.0), 0.001)
        assertEquals(1000.0, SpeedometerScale.resolveMaxMbps(700.0), 0.001)
        assertTrue(SpeedometerScale.resolveMaxMbps(1200.0) >= 1200.0 * 1.15)
    }

    @Test
    fun `status formatter distinguishes offline, airplane, weak, reconnecting, and permission honesty`() {
        val airplane = NetworkSnapshot(isOnline = false, isAirplaneModeOn = true)
        assertEquals("Airplane Mode on", WidgetStatusFormatter.evaluateStatus(airplane).label)

        val reconnecting = NetworkSnapshot(isOnline = false, isWifiEnabled = true, isWifiReconnecting = true)
        assertEquals("Reconnecting", WidgetStatusFormatter.evaluateStatus(reconnecting).label)

        val weakWifi = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -79,
            wifiStatus = MetricStatus.ACTUAL
        )
        assertEquals("Weak signal", WidgetStatusFormatter.evaluateStatus(weakWifi).label)
        assertEquals(WidgetStatusTone.WEAK, WidgetStatusFormatter.evaluateStatus(weakWifi).tone)

        // Missing location permission must NOT falsely claim "No Wi-Fi signal"
        val wifiNoPerm = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = null,
            wifiStatus = MetricStatus.PERMISSION_DENIED,
            hasLocationPermission = false
        )
        assertEquals("Online", WidgetStatusFormatter.evaluateStatus(wifiNoPerm).label)

        val noSimOffline = NetworkSnapshot(
            isOnline = false,
            isWifiEnabled = false,
            hasTelephonyHardware = true,
            cellularState = CellularRadioState.NO_SIM
        )
        assertEquals("Network unavailable", WidgetStatusFormatter.evaluateStatus(noSimOffline).label)

        val noInternetWifi = NetworkSnapshot(
            isOnline = false,
            wifiConnected = true,
            transport = NetworkTransport.WIFI
        )
        assertEquals("No internet", WidgetStatusFormatter.evaluateStatus(noInternetWifi).label)
    }

    @Test
    fun `speedometer bitmap renderer and all four remote views build cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val darkBitmap = SpeedometerGaugeRenderer.render(
            speedMbps = 42.5,
            maxScaleMbps = 50.0,
            isSupported = true,
            statusTone = WidgetStatusTone.ONLINE,
            isDarkTheme = true,
            widthPx = 400,
            heightPx = 280
        )
        assertEquals(400, darkBitmap.width)
        assertEquals(280, darkBitmap.height)

        val lightUnavailable = SpeedometerGaugeRenderer.render(
            speedMbps = null,
            maxScaleMbps = 10.0,
            isSupported = false,
            statusTone = WidgetStatusTone.OFFLINE,
            isDarkTheme = false,
            widthPx = 300,
            heightPx = 220
        )
        assertEquals(300, lightUnavailable.width)

        val state = HanWidgetState(
            status = WidgetStatusInfo("online", "Online", WidgetStatusTone.ONLINE),
            isOnline = true,
            isValidated = true,
            networkTypeLabel = "Wi-Fi 6",
            networkName = "StudioNet",
            liveDownloadMbps = 12.4,
            liveUploadMbps = 3.2,
            isTrafficSupported = true,
            wifiSignalDbm = -54,
            cellularSignalLabel = "-92 dBm (LTE)",
            cellularSignalDbm = -92,
            primarySignalText = "-54 dBm",
            recentPingMs = 18.0,
            lastTestDownloadMbps = 184.6,
            lastTestUploadMbps = 62.1,
            lastTestPingMs = 16.4,
            lastTestTimestampMillis = System.currentTimeMillis() - 60_000L,
            lastTestNetworkType = "Wi-Fi",
            speedTestStatusMessage = "Test completed",
            isSpeedTestRunning = false,
            observedMaxMbps = 48.0,
            lastUpdatedMillis = System.currentTimeMillis()
        )

        val miniViews = buildMiniRemoteViews(context, state)
        val monitorViews = buildNetworkMonitorRemoteViews(context, state)
        val speedViews = buildSpeedTestRemoteViews(context, state)
        val speedoViews = buildSpeedometerRemoteViews(
            context,
            state,
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 220)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 200)
            },
            isDarkTheme = true
        )

        assertNotNull(miniViews.apply(context, null))
        assertNotNull(monitorViews.apply(context, null))
        assertNotNull(speedViews.apply(context, null))
        assertNotNull(speedoViews.apply(context, null))
    }

    @Test
    fun `widget catalog exposes all four unique registered widgets and pin helper counts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val kinds = HanWidgetKind.entries
        assertEquals(4, kinds.size)
        assertEquals(4, kinds.map { it.id }.toSet().size)

        val updateReceivers = context.packageManager.queryBroadcastReceivers(
            Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply { `package` = context.packageName },
            0
        ).map { it.activityInfo.name }.toSet()

        kinds.forEach { kind ->
            assertTrue(updateReceivers.contains(kind.providerClass.name))
        }

        val counts = HanWidgetPinHelper.installedCountsMap(context)
        assertEquals(4, counts.size)
        kinds.forEach { kind ->
            assertEquals(0, counts[kind])
        }
    }
}
