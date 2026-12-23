# HAN — Dynamic Island-Style In-App Network Pill Implementation Plan

## 1. Architecture & Reuse
- **In-app component only:** Renders inside the HAN dashboard (`OverviewScreen`) and never attempts to control or alter the physical device notch or status bar.
- **Zero duplicate listeners:** `NetworkStatusPillResolver` is a pure mapper over existing `StateFlow` snapshots already collected by `OverviewScreen` (`NetworkSnapshot`, `LiveNetworkSnapshot`, `MonitoringState`, `Phase1MonitoringState`, `SpeedTestUiState`).
- **API-key-free & real telemetry only:** Uses real speed-test readings or Android `TrafficStats` live byte rates. Unavailable readings are explicitly shown as `"Unavailable"` rather than `0`.

## 2. Files Added / Updated
- `app/src/main/java/com/example/ui/theme/Color.kt` — Added semantic obsidian capsule tokens (`DynamicIslandBackground`, `DynamicIslandSurface`, `DynamicIslandBorder`, `DynamicIslandOnSurface`, `DynamicIslandOnSurfaceMuted`, and status indicator colors).
- `app/src/main/java/com/example/ui/components/NetworkStatusPill.kt` — Reusable `NetworkPillVisualState`, `NetworkPillUiModel`, `NetworkStatusPillResolver`, and `NetworkStatusPill` Composable.
- `app/src/main/java/com/example/ui/screens/OverviewScreen.kt` — Integrates `NetworkStatusPill` at the top of the main dashboard `LazyColumn`, centered with `widthIn(max = 520.dp)` so it never overlaps cards across phone, foldable, or tablet layouts.
- `app/src/test/java/com/example/NetworkStatusPillTest.kt` — Unit tests covering all 5 dynamic states, unavailable-metric handling, and transport classification.

## 3. Dynamic State Precedence
1. **Monitoring Off** (neutral dot, `"Monitoring Off"`): When both live and Phase 1 monitoring engines are stopped/paused and no active speed test is running.
2. **Disconnected** (red dot, `"No Internet"`): When offline, internet availability is `NO_INTERNET`, or monitoring reports `CONNECTION_LOST`.
3. **Unstable Network** (yellow dot, `"Unstable Network"`): When stability is `UNSTABLE`/`POOR`, captive portal is detected, Wi-Fi is reconnecting, or internet is not validated.
4. **Weak Signal** (orange dot, `"Weak Signal"`): When active Wi-Fi or cellular signal quality is `WEAK` or `POOR`.
5. **Connected** (green dot, Wi-Fi/Mobile icon, live download speed): Displays active speed-test rate, live device `TrafficStats` rate, latest recorded speed, or `"Unavailable"`.

## 4. Interaction & Motion
- **Compact capsule:** Minimum `48.dp` touch target, `RoundedCornerShape(28.dp)`, single-line `HAN • [dot] • [icon] [type] [metric]` readout with subtle pulsing dot animation.
- **Expand / collapse:** Tap toggles expanded 2×2 metric grid (**Download**, **Upload**, **Signal Strength**, **Network Health**) with `animateContentSize(spring(...))`, `AnimatedVisibility`, and rotating chevron. Tap again to collapse.
- **Theme compatibility:** High-contrast obsidian surface with hairline border renders cleanly on both light and dark Material 3 themes.

## 5. Platform Scope
- **Android:** Fully implemented in Jetpack Compose.
- **Web:** Not supported in this repository (native Android Kotlin/Compose project only).
