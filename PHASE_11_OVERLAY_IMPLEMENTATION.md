# HAN Phase 11 — Android System-Level Dynamic Island Overlay

## Summary
Phase 11 adds a native Android **system-level** floating network dashboard (`WindowManager` + `TYPE_APPLICATION_OVERLAY` + `SYSTEM_ALERT_WINDOW`) that stays visible outside HAN — on the home screen and over other apps — without duplicating HAN's monitoring engine or modifying the physical notch/status bar.

## Architecture & Single-Engine Sync
- **Single Source of Truth**: Reuses `HanMonitoringHolder` and the single process-scoped `LiveNetworkMonitoringEngine` shared by `HanViewModel` and `NetworkMonitoringService`. Zero duplicate monitoring loops or duplicate overlay windows.
- **Native Overlay Layer (`com.example.overlay`)**:
  - `OverlayModels.kt`: Immutable `OverlayUiSnapshot`, `OverlayVisualState`, `OverlayPermissionStatus`, and `OverlayPlacement`.
  - `OverlayPreferences.kt`: Lightweight `SharedPreferences` persistence (`han_phase11_overlay_prefs`) for process-recreation recovery.
  - `OverlayCutoutPositioner.kt`: Uses `WindowMetrics` + `DisplayCutout` (`boundingRects` / `safeInsetTop` / `statusBars` insets, API 30+) with legacy fallback (API 24–29). Recalculated automatically on `onConfigurationChanged`.
  - `OverlayStateResolver.kt`: Pure state resolver enforcing **zero stale speed** when disconnected or stopped, `"Unavailable"` for missing metrics, and runtime permission/settings helpers.
  - `DynamicIslandOverlayController.kt`: Lightweight native Android Views (`LinearLayout`, `TextView`, `GradientDrawable`, `AutoTransition`, `ObjectAnimator`) inside a single `TYPE_APPLICATION_OVERLAY` window (no Compose overhead in a background service).
- **Foreground Service Integration**: `NetworkMonitoringService` (`foregroundServiceType="specialUse"`) manages overlay attachment/detachment via `ACTION_START_OVERLAY`, `ACTION_STOP_OVERLAY`, and `ACTION_REFRESH_OVERLAY`, updates the overlay only on actual state changes, detaches cleanly in `onDestroy()`, and repositions on rotation.
- **In-App Controls & Synchronization**:
  - `FloatingOverlayCard.kt` in `SettingsScreen` provides a live status badge, toggle, explicit disclosure dialog before opening Android Settings, **Open Overlay Settings** button when denied, and **Stop Monitoring & Hide** action.
  - `MainActivity` re-checks overlay permission on `Lifecycle.Event.ON_RESUME` so returning from Android Settings immediately resumes overlay setup.

## Visual States
| State | Indicator | Compact Text | Speed Behavior |
|---|---|---|---|
| Connected | Green (`#22C55E`) | `↓ <speed>` + Wi-Fi/Mobile | Live `TrafficStats` rate (or `Unavailable`) |
| Disconnected | Red (`#EF4444`) | `No Internet` | Hidden (`Unavailable`, never stale) |
| Weak Signal | Orange (`#F97316`) | `Weak Signal` | Live rate shown only in expanded view if supported |
| Unstable / Captive Portal | Yellow (`#EAB308`) | `Unstable` | Live rate shown only in expanded view if supported |
| Monitoring Stopped | Neutral (`#94A3B8`) | `Monitoring Off` | Hidden (`Unavailable`) |

Expanded view (capped at `min(screenWidth - 32dp, 340dp)`, never full-screen): Connection type, Download speed, Upload speed, Signal strength (when supported), Internet connectivity, Network health status, plus **Collapse**, **Open HAN**, and **Stop**.

## Permission & Notification Fallback Flow
1. User enables **Floating Dynamic Island Overlay** in Settings.
2. If `SYSTEM_ALERT_WINDOW` is missing, HAN displays an explanatory disclosure dialog before launching `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` (with fallback to `ACTION_APPLICATION_DETAILS_SETTINGS`).
3. If denied or revoked while active, `NetworkMonitoringService` detaches the overlay immediately and labels the ongoing notification as the fallback monitoring surface so monitoring remains available.
4. On `ON_RESUME` after granting permission in Settings, HAN automatically attaches the floating overlay.

## Compatibility & Platform Status
- **Android**: Supported on API 24+ (`TYPE_APPLICATION_OVERLAY` on API 26+). Adapts to punch-hole cameras, center cutouts, traditional notches, edge-to-edge screens, and orientation changes. Appearance/persistence remain subject to OEM overlay and battery restrictions.
- **Web**: **Not Supported** (this repository is native Android Kotlin/Compose only; no web overlay simulation is included).

## Verification Checklist
- `OverlayStateResolver`: all 5 states, zero stale speeds when disconnected/stopped, `"Unavailable"` for unsupported metrics.
- `OverlayCutoutPositioner`: punch-hole, notch, landscape, and no-cutout displays.
- `OverlayPreferences`: enabled & disclosure flags persisted across reloads.
- Existing Phases 1–10 and in-app `NetworkStatusPill` remain intact.
