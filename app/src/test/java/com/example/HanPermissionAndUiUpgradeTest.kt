package com.example

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.data.telemetry.NetworkSnapshot
import com.example.monitoring.Phase1EngineStatus
import com.example.monitoring.Phase1MonitoringState
import com.example.overlay.OverlayPermissionStatus
import com.example.overlay.OverlayStateResolver
import com.example.permissions.HanPermissionManager
import com.example.permissions.HanPermissionSnapshot
import com.example.permissions.HanPermissionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPermissionAndUiUpgradeTest {

    @Test
    fun permissionStatus_shouldShowPrompt_hidesWhenGrantedOrUnsupported() {
        assertTrue(HanPermissionStatus.NOT_GRANTED.shouldShowPrompt)
        assertTrue(HanPermissionStatus.PERMANENTLY_DENIED.shouldShowPrompt)
        assertFalse(HanPermissionStatus.GRANTED.shouldShowPrompt)
        assertFalse(HanPermissionStatus.UNSUPPORTED.shouldShowPrompt)

        assertTrue(HanPermissionStatus.GRANTED.isGranted)
        assertFalse(HanPermissionStatus.NOT_GRANTED.isGranted)
        assertFalse(HanPermissionStatus.PERMANENTLY_DENIED.isGranted)
        assertFalse(HanPermissionStatus.UNSUPPORTED.isGranted)
    }

    @Test
    fun resolveRuntimePermission_handlesThreeStates() {
        assertEquals(
            HanPermissionStatus.GRANTED,
            HanPermissionManager.resolveRuntimePermission(granted = true, permanentlyDenied = false)
        )
        // Granted always wins even if key was previously marked permanently denied
        assertEquals(
            HanPermissionStatus.GRANTED,
            HanPermissionManager.resolveRuntimePermission(granted = true, permanentlyDenied = true)
        )
        assertEquals(
            HanPermissionStatus.NOT_GRANTED,
            HanPermissionManager.resolveRuntimePermission(granted = false, permanentlyDenied = false)
        )
        assertEquals(
            HanPermissionStatus.PERMANENTLY_DENIED,
            HanPermissionManager.resolveRuntimePermission(granted = false, permanentlyDenied = true)
        )
    }

    @Test
    fun inspect_apiBelow33_marksNotificationsAndNearbyWifiGranted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val snapshot = HanPermissionManager.inspect(
            context = context,
            permanentlyDeniedKeys = setOf(
                HanPermissionManager.KEY_NOTIFICATIONS,
                HanPermissionManager.KEY_NEARBY_WIFI
            ),
            sdkInt = Build.VERSION_CODES.S_V2
        )

        assertEquals(HanPermissionStatus.GRANTED, snapshot.notifications)
        assertEquals(HanPermissionStatus.GRANTED, snapshot.nearbyWifi)
    }

    @Test
    fun inspect_api33Plus_reflectsPermanentlyDeniedKeys() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val snapshot = HanPermissionManager.inspect(
            context = context,
            permanentlyDeniedKeys = setOf(
                HanPermissionManager.KEY_LOCATION,
                HanPermissionManager.KEY_PHONE_STATE
            ),
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )

        assertEquals(HanPermissionStatus.PERMANENTLY_DENIED, snapshot.location)
        assertEquals(HanPermissionStatus.PERMANENTLY_DENIED, snapshot.phoneState)
        assertFalse(snapshot.allGranted)
    }

    @Test
    fun permissionSnapshot_allGranted_trueOnlyWhenNoPromptsRemain() {
        val allGranted = HanPermissionSnapshot(
            overlay = HanPermissionStatus.GRANTED,
            notifications = HanPermissionStatus.GRANTED,
            location = HanPermissionStatus.GRANTED,
            phoneState = HanPermissionStatus.GRANTED,
            nearbyWifi = HanPermissionStatus.GRANTED,
            usageAccess = HanPermissionStatus.UNSUPPORTED
        )
        assertTrue(allGranted.allGranted)

        val missingOverlay = allGranted.copy(overlay = HanPermissionStatus.NOT_GRANTED)
        assertFalse(missingOverlay.allGranted)
    }

    @Test
    fun overlayStateResolver_transitionsFromDeniedToGranted() {
        val phase1 = Phase1MonitoringState(engineStatus = Phase1EngineStatus.ACTIVE)
        val network = NetworkSnapshot(isOnline = true, isValidated = true)

        val denied = OverlayStateResolver.resolve(
            phase1State = phase1,
            snapshot = network,
            isOverlayEnabled = true,
            isOverlayVisible = false,
            isUsingNotificationFallback = true,
            permissionStatus = OverlayPermissionStatus.DENIED
        )
        assertEquals(OverlayPermissionStatus.DENIED, denied.permissionStatus)
        assertTrue(denied.isUsingNotificationFallback)

        val granted = OverlayStateResolver.resolve(
            phase1State = phase1,
            snapshot = network,
            isOverlayEnabled = true,
            isOverlayVisible = true,
            isUsingNotificationFallback = false,
            permissionStatus = OverlayPermissionStatus.GRANTED
        )
        assertEquals(OverlayPermissionStatus.GRANTED, granted.permissionStatus)
        assertTrue(granted.isOverlayVisible)
        assertFalse(granted.isUsingNotificationFallback)
    }
}
