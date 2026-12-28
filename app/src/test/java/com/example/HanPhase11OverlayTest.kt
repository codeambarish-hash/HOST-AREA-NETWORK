package com.example

import android.graphics.Rect
import android.view.Gravity
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NetworkTransport
import com.example.data.telemetry.NetworkSnapshot
import com.example.monitoring.ConnectionStatus
import com.example.monitoring.InternetAvailability
import com.example.monitoring.LiveStabilityStatus
import com.example.monitoring.NetworkConnectionState
import com.example.monitoring.Phase1EngineStatus
import com.example.monitoring.Phase1MonitoringState
import com.example.monitoring.StabilityMetrics
import com.example.monitoring.TrafficRateSnapshot
import com.example.overlay.OverlayCutoutPositioner
import com.example.overlay.OverlayPermissionStatus
import com.example.overlay.OverlayPreferences
import com.example.overlay.OverlayStateResolver
import com.example.overlay.OverlayVisualState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPhase11OverlayTest {

    @Test
    fun resolve_monitoringOff_showsMonitoringOffAndUnavailableRates() {
        val state = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.STOPPED,
            trafficRate = TrafficRateSnapshot(downloadBytesPerSec = 5_000_000L, uploadBytesPerSec = 1_000_000L)
        )
        val result = OverlayStateResolver.resolve(
            phase1State = state,
            snapshot = NetworkSnapshot(isOnline = true, isValidated = true, transport = NetworkTransport.WIFI),
            isOverlayEnabled = false,
            isOverlayVisible = false,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.GRANTED
        )
        assertEquals(OverlayVisualState.MONITORING_OFF, result.visualState)
        assertEquals("Monitoring Off", result.compactStatusText)
        assertEquals("Unavailable", result.downloadDisplay)
        assertEquals("Unavailable", result.uploadDisplay)
        assertFalse(result.isMonitoringActive)
    }

    @Test
    fun resolve_connectedWifi_formatsLiveSpeedAndSignal() {
        val state = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.BACKGROUND,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                networkTypeLabel = "Wi-Fi",
                internetAvailability = InternetAvailability.VALIDATED
            ),
            trafficRate = TrafficRateSnapshot(
                downloadBytesPerSec = 2_097_152L,
                uploadBytesPerSec = 524_288L,
                isDeviceTrafficSupported = true
            ),
            stability = StabilityMetrics(status = LiveStabilityStatus.STABLE)
        )
        val result = OverlayStateResolver.resolve(
            phase1State = state,
            snapshot = NetworkSnapshot(
                isOnline = true,
                isValidated = true,
                transport = NetworkTransport.WIFI,
                wifiRssiDbm = -55
            ),
            isOverlayEnabled = true,
            isOverlayVisible = true,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.GRANTED
        )
        assertEquals(OverlayVisualState.CONNECTED, result.visualState)
        assertEquals("Wi-Fi", result.connectionTypeLabel)
        assertTrue(result.compactStatusText.startsWith("↓ "))
        assertEquals("2.00 MB/s", result.downloadDisplay)
        assertEquals("512.0 KB/s", result.uploadDisplay)
        assertEquals("-55 dBm (Good)", result.signalDisplay)
        assertEquals("Internet Available", result.internetLabel)
        assertEquals("Healthy", result.healthStatusLabel)
        assertTrue(result.isMonitoringActive)
    }

    @Test
    fun resolve_disconnectedWifi_hidesStaleSpeed() {
        val state = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                networkTypeLabel = "Wi-Fi",
                internetAvailability = InternetAvailability.NO_INTERNET
            ),
            trafficRate = TrafficRateSnapshot(
                downloadBytesPerSec = 8_000_000L,
                uploadBytesPerSec = 2_000_000L,
                isDeviceTrafficSupported = true
            )
        )
        val result = OverlayStateResolver.resolve(
            phase1State = state,
            snapshot = NetworkSnapshot(isOnline = false, isValidated = false, transport = NetworkTransport.WIFI),
            isOverlayEnabled = true,
            isOverlayVisible = true,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.GRANTED
        )
        assertEquals(OverlayVisualState.DISCONNECTED, result.visualState)
        assertEquals("No Internet", result.compactStatusText)
        assertEquals("Unavailable", result.downloadDisplay)
        assertEquals("Unavailable", result.uploadDisplay)
        assertEquals("No Internet", result.internetLabel)
    }

    @Test
    fun resolve_weakWifiSignal_returnsWeakSignalState() {
        val state = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                networkTypeLabel = "Wi-Fi",
                internetAvailability = InternetAvailability.VALIDATED
            ),
            stability = StabilityMetrics(status = LiveStabilityStatus.STABLE)
        )
        val result = OverlayStateResolver.resolve(
            phase1State = state,
            snapshot = NetworkSnapshot(
                isOnline = true,
                isValidated = true,
                transport = NetworkTransport.WIFI,
                wifiRssiDbm = -78
            ),
            isOverlayEnabled = true,
            isOverlayVisible = true,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.GRANTED
        )
        assertEquals(OverlayVisualState.WEAK_SIGNAL, result.visualState)
        assertEquals("Weak Signal", result.compactStatusText)
        assertEquals("-78 dBm (Weak)", result.signalDisplay)
    }

    @Test
    fun resolve_unstableOrCaptivePortal_returnsUnstableState() {
        val state = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.CELLULAR,
                networkTypeLabel = "Cellular",
                internetAvailability = InternetAvailability.VALIDATED
            ),
            stability = StabilityMetrics(status = LiveStabilityStatus.UNSTABLE)
        )
        val result = OverlayStateResolver.resolve(
            phase1State = state,
            snapshot = NetworkSnapshot(
                isOnline = true,
                isValidated = true,
                transport = NetworkTransport.CELLULAR,
                isCaptivePortal = false
            ),
            isOverlayEnabled = true,
            isOverlayVisible = true,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.GRANTED
        )
        assertEquals(OverlayVisualState.UNSTABLE, result.visualState)
        assertEquals("Unstable", result.compactStatusText)
        assertEquals("Mobile", result.connectionTypeLabel)
        assertEquals("Unavailable", result.signalDisplay)
    }

    @Test
    fun resolve_missingTrafficStats_displaysUnavailableRatherThanZero() {
        val state = Phase1MonitoringState(
            engineStatus = Phase1EngineStatus.ACTIVE,
            connectionState = NetworkConnectionState(
                status = ConnectionStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                networkTypeLabel = "Wi-Fi",
                internetAvailability = InternetAvailability.VALIDATED
            ),
            trafficRate = TrafficRateSnapshot(
                downloadBytesPerSec = null,
                uploadBytesPerSec = null,
                isDeviceTrafficSupported = false
            )
        )
        val result = OverlayStateResolver.resolve(
            phase1State = state,
            snapshot = NetworkSnapshot(isOnline = true, isValidated = true, transport = NetworkTransport.WIFI),
            isOverlayEnabled = true,
            isOverlayVisible = true,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.GRANTED
        )
        assertEquals("Unavailable", result.downloadDisplay)
        assertEquals("Unavailable", result.uploadDisplay)
        assertEquals("Unavailable", result.compactStatusText)
    }

    @Test
    fun computePlacement_centerPunchHole_placesBelowCutoutAndCapsWidth() {
        val cutout = Rect(500, 12, 580, 92)
        val placement = OverlayCutoutPositioner.computePlacement(
            screenWidthPx = 1080,
            statusBarTopPx = 104,
            cutoutSafeTopPx = 92,
            cutoutRects = listOf(cutout),
            density = 2.75f
        )
        assertEquals(Gravity.TOP or Gravity.CENTER_HORIZONTAL, placement.gravity)
        assertEquals(0, placement.x)
        assertTrue("Expected overlay below cutout bottom", placement.y > cutout.bottom)
        assertTrue("Expanded width must never cover full screen", placement.maxExpandedWidthPx < 1080)
    }

    @Test
    fun computePlacement_traditionalNotch_avoidsNotchRect() {
        val notch = Rect(300, 0, 780, 110)
        val placement = OverlayCutoutPositioner.computePlacement(
            screenWidthPx = 1080,
            statusBarTopPx = 110,
            cutoutSafeTopPx = 110,
            cutoutRects = listOf(notch),
            density = 3.0f
        )
        assertEquals(0, placement.x)
        assertTrue(placement.y > notch.bottom)
        assertEquals(110, placement.safeTopPx)
    }

    @Test
    fun computePlacement_landscapeAndNoCutout_staysCenteredAndBounded() {
        val landscape = OverlayCutoutPositioner.computePlacement(
            screenWidthPx = 2400,
            statusBarTopPx = 72,
            cutoutSafeTopPx = 0,
            cutoutRects = emptyList(),
            density = 2.5f
        )
        assertEquals(0, landscape.x)
        assertTrue(landscape.y > 72)
        assertTrue(landscape.maxExpandedWidthPx <= (340f * 2.5f).toInt())
        assertTrue(landscape.maxExpandedWidthPx < 2400)

        val noInset = OverlayCutoutPositioner.computePlacement(
            screenWidthPx = 720,
            statusBarTopPx = 0,
            cutoutSafeTopPx = 0,
            cutoutRects = emptyList(),
            density = 2.0f
        )
        assertTrue(noInset.y > 0)
        assertTrue(noInset.maxExpandedWidthPx < 720)
    }

    @Test
    fun overlayPreferences_persistsEnabledAndDisclosureFlags() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = OverlayPreferences(context)
        prefs.setOverlayEnabled(false)
        assertFalse(prefs.isOverlayEnabled())

        prefs.setOverlayEnabled(true)
        assertTrue(prefs.isOverlayEnabled())

        prefs.markDisclosureShown()
        assertTrue(prefs.hasShownDisclosure())

        prefs.setOverlayEnabled(false)
        assertFalse(prefs.isOverlayEnabled())

        prefs.setPendingEnableAfterGrant(true)
        assertTrue(prefs.isPendingEnableAfterGrant())
        prefs.setPendingEnableAfterGrant(false)
        assertFalse(prefs.isPendingEnableAfterGrant())

        assertFalse(prefs.hasUserExplicitlyDisabled())
        prefs.setUserExplicitlyDisabled(true)
        assertTrue(prefs.hasUserExplicitlyDisabled())
        prefs.setUserExplicitlyDisabled(false)
        assertFalse(prefs.hasUserExplicitlyDisabled())
    }

    @Test
    fun buildOverlaySettingsIntents_includesOrderedFallbacksAndRespectsActivityResultFlag() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        val forAppCtx = OverlayStateResolver.buildOverlaySettingsIntents(context, forActivityResult = false)
        assertEquals(4, forAppCtx.size)
        assertEquals(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, forAppCtx[0].action)
        assertEquals("package:${context.packageName}", forAppCtx[0].dataString)
        assertEquals(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, forAppCtx[1].action)
        assertEquals(null, forAppCtx[1].dataString)
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, forAppCtx[2].action)
        assertEquals(android.provider.Settings.ACTION_SETTINGS, forAppCtx[3].action)
        assertTrue((forAppCtx[0].flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val forResult = OverlayStateResolver.buildOverlaySettingsIntents(context, forActivityResult = true)
        assertEquals(4, forResult.size)
        assertEquals(0, forResult[0].flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK)

        val appDetailsForResult = OverlayStateResolver.buildAppDetailsIntent(context, forActivityResult = true)
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appDetailsForResult.action)
        assertEquals(0, appDetailsForResult.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun overlayController_attachesUpdatesAndDetachesWhenPermissionGranted() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW)
        // ShadowSettings.setCanDrawOverlays makes Settings.canDrawOverlays return true under Robolectric
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)

        val attachmentChanges = mutableListOf<Boolean>()
        val controller = com.example.overlay.DynamicIslandOverlayController(
            context = context,
            onStopMonitoringRequested = {},
            onAttachmentChanged = { attachmentChanges.add(it) }
        )

        val initialSnapshot = OverlayStateResolver.resolve(
            phase1State = Phase1MonitoringState(
                engineStatus = Phase1EngineStatus.ACTIVE,
                connectionState = NetworkConnectionState(
                    status = ConnectionStatus.CONNECTED,
                    transport = NetworkTransport.WIFI,
                    networkTypeLabel = "Wi-Fi",
                    internetAvailability = InternetAvailability.VALIDATED
                ),
                trafficRate = TrafficRateSnapshot(
                    downloadBytesPerSec = 1_500_000L,
                    uploadBytesPerSec = 400_000L,
                    isDeviceTrafficSupported = true
                ),
                stability = StabilityMetrics(status = LiveStabilityStatus.STABLE)
            ),
            snapshot = NetworkSnapshot(isOnline = true, isValidated = true, transport = NetworkTransport.WIFI, wifiRssiDbm = -52),
            isOverlayEnabled = true,
            isOverlayVisible = false,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.GRANTED
        )

        assertTrue(controller.attach(initialSnapshot))
        assertTrue(controller.isShowing())
        assertTrue(attachmentChanges.contains(true))

        // Re-attaching must reuse the single window instead of creating duplicates
        assertTrue(controller.attach(initialSnapshot))
        assertTrue(controller.isShowing())

        controller.update(initialSnapshot.copy(compactStatusText = "↓ 2.50 MB/s"))
        assertTrue(controller.isShowing())

        controller.detach()
        assertFalse(controller.isShowing())
        assertEquals(false, attachmentChanges.last())
    }

    @Test
    fun overlayController_refusesAttachWhenPermissionDenied() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)

        val controller = com.example.overlay.DynamicIslandOverlayController(
            context = context,
            onStopMonitoringRequested = {}
        )

        val snapshot = OverlayStateResolver.resolve(
            phase1State = Phase1MonitoringState(engineStatus = Phase1EngineStatus.ACTIVE),
            snapshot = NetworkSnapshot(isOnline = true, isValidated = true, transport = NetworkTransport.WIFI),
            isOverlayEnabled = true,
            isOverlayVisible = false,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.DENIED
        )

        assertFalse(controller.attach(snapshot))
        assertFalse(controller.isShowing())
    }
}
