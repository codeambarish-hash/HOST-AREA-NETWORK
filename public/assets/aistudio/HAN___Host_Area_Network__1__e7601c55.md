# HAN – Host Area Network

## Android build specification

**Tagline:** Know Your Network. Wherever You Are.

**Document purpose:** This specification defines the product behavior, technical architecture, data model, measurement logic, user flows, storage format, Android permissions, error handling, testing plan, and release criteria for HAN. It is written for implementation with Kotlin and Jetpack Compose.

---

## 1. Product definition

HAN is a local-first Android application for measuring network performance, understanding Wi-Fi and cellular reception, and saving results against manually named physical places.

The app answers these questions:

- How fast is the current internet connection?
- How strong is the current Wi-Fi signal?
- How strong is the mobile signal?
- Is the connection stable?
- Which saved place has the fastest internet?
- Which place has the strongest Wi-Fi signal?
- Which place has the best mobile reception?
- Has a place improved or degraded since the previous test?

The primary differentiator is **My Signal Places**. A user can create a place such as `Room 202`, `Library`, or `Bedroom`, then store many dated measurements for that place. Retesting must append a new measurement and must never overwrite earlier results.

The app must perform real measurements where Android exposes the required data. It must label unavailable, estimated, sample, and actual values separately. It must never display fabricated network values as live measurements.

### 1.1 Release scope

The first release is Android-first and has these modules:

1. Overview dashboard.
2. Wi-Fi analyzer.
3. Mobile signal analyzer.
4. Internet speed test.
5. Network diagnostics.
6. My Signal Places.
7. Location comparison.
8. Measurement history.
9. Local report export.
10. Settings and local data management.

The responsive web application from the original concept is a separate phase. Browser limitations prevent a web app from exposing most Wi-Fi and cellular hardware metrics. Web-specific implementation must not delay the Android release.

### 1.2 Non-goals for version 1

The following features are intentionally excluded from the first release:

- User accounts.
- Login or registration.
- Cloud synchronization.
- A server-side database.
- Automatic GPS tracking.
- Background location collection.
- Wi-Fi password access or storage.
- Router configuration.
- Guaranteed carrier-specific 5G metrics on unsupported devices.
- A floor-plan heatmap editor.
- An arbitrary single “network score” that hides the underlying metrics.

The architecture should leave room for a future floor-plan heatmap without requiring a storage redesign.

---

## 2. Product rules

### 2.1 Local-first behavior

All settings, saved places, measurements, history, and reports remain on the device. The app does not require an account and does not upload personal history.

A network endpoint may be used during a speed test because real download and upload measurements require network traffic. The endpoint is used only for the active test. HAN does not send saved place names, GPS coordinates, or measurement history to that endpoint.

### 2.2 Measurement status

Every metric must carry a status. The UI must not show a number without knowing how the number was obtained.

```kotlin
enum class MetricStatus {
    ACTUAL,        // Read from the Android device or measured by the test engine.
    ESTIMATED,     // Derived from actual values using a documented formula.
    UNAVAILABLE,   // The platform or device did not expose this value.
    PERMISSION_DENIED,
    NOT_APPLICABLE,
    SAMPLE         // Static example data shown only in demo or empty-state content.
}
```

Each value should also have a source:

```kotlin
enum class MetricSource {
    ANDROID_WIFI_API,
    ANDROID_TELEPHONY_API,
    CONNECTIVITY_API,
    SPEED_TEST_ENGINE,
    DIAGNOSTIC_ENGINE,
    USER_INPUT,
    SAMPLE_DATA
}
```

### 2.3 Time and units

- Store timestamps as UTC ISO-8601 strings or epoch milliseconds.
- Render timestamps in the device's current locale and time zone.
- Store speed in Mbps.
- Store latency and jitter in milliseconds.
- Store Wi-Fi and cellular signal levels in dBm when the platform exposes dBm.
- Store frequency in MHz.
- Store link speed in Mbps.
- Store distance in meters if future GPS support is enabled.
- Keep raw values in storage. Round only in the UI.

### 2.4 Privacy rules

- Do not collect GPS unless the user explicitly enables it for a save operation.
- Do not collect or store Wi-Fi passwords.
- Do not log SSIDs, BSSIDs, phone numbers, IMSIs, or precise location in production logs.
- Do not use BSSID as a permanent identity for a location or user.
- Do not run continuous background scans by default.
- Provide a visible `Delete all local data` action.
- State clearly that uninstalling the app may remove local data unless the user exports it first.

---

## 3. Recommended Android architecture

### 3.1 Technology stack

- Kotlin.
- Jetpack Compose and Material 3.
- MVVM with unidirectional data flow.
- Repository pattern.
- Kotlin Coroutines and Flow.
- Preferences DataStore for settings and lightweight preferences.
- Versioned JSON files for places and measurements.
- Android `ConnectivityManager` for active network state.
- Android `WifiManager` and `WifiInfo` for Wi-Fi data.
- Android `TelephonyManager`, `TelephonyCallback`, `CellInfo`, and `CellSignalStrength` for cellular data.
- Android `FileProvider` and the Storage Access Framework for export and import.
- A native chart library compatible with Compose, or custom Compose canvas charts for simple line and bar charts.

### 3.2 Suggested package structure

```text
com.han.network
├── app
│   ├── HanApplication.kt
│   ├── MainActivity.kt
│   └── AppContainer.kt
├── core
│   ├── common
│   ├── permissions
│   ├── time
│   ├── result
│   └── logging
├── data
│   ├── datastore
│   ├── json
│   ├── repositories
│   ├── migrations
│   └── backup
├── domain
│   ├── model
│   ├── usecase
│   ├── quality
│   ├── comparison
│   └── report
├── measurement
│   ├── wifi
│   ├── cellular
│   ├── connectivity
│   ├── speedtest
│   └── diagnostics
├── presentation
│   ├── navigation
│   ├── theme
│   ├── components
│   ├── dashboard
│   ├── wifi
│   ├── cellular
│   ├── speedtest
│   ├── diagnostics
│   ├── places
│   ├── comparison
│   ├── history
│   ├── reports
│   └── settings
└── export
    ├── CsvExporter.kt
    ├── JsonExporter.kt
    └── PdfExporter.kt
```

### 3.3 Layer responsibilities

**Presentation layer:** Displays state, accepts user actions, and sends actions to a ViewModel. It must not call Android system services directly.

**ViewModel layer:** Owns screen state, starts use cases, handles cancellation, exposes `StateFlow`, and maps domain errors to user-readable messages.

**Domain layer:** Contains measurement models, quality classification, comparison rules, validation, report generation, and use cases.

**Measurement layer:** Wraps platform APIs. It returns raw observations plus availability and permission metadata.

**Data layer:** Reads and writes versioned JSON files and DataStore. It performs atomic writes, validation, migration, and recovery.

### 3.4 State model

Each screen should expose an immutable state object.

```kotlin
data class AsyncState<T>(
    val data: T? = null,
    val isLoading: Boolean = false,
    val error: UserVisibleError? = null,
    val lastUpdatedAt: Instant? = null
)
```

Long-running tests must also expose progress and cancellation:

```kotlin
data class SpeedTestState(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    val currentValue: Double? = null,
    val result: InternetMetrics? = null,
    val error: UserVisibleError? = null,
    val isCancellable: Boolean = false
)

enum class SpeedTestPhase {
    IDLE, PREPARING, PING, DOWNLOAD, UPLOAD, FINALIZING, COMPLETE, CANCELLED, FAILED
}
```

---

## 4. Navigation and screen map

Use a bottom navigation bar for the primary areas:

- Dashboard.
- Places.
- History.
- Diagnostics.
- Settings.

Use secondary navigation from the dashboard for Wi-Fi analyzer, mobile analyzer, and speed test.

### 4.1 Routes

```text
/dashboard
/wifi
/mobile
/speed-test
/diagnostics
/places
/places/new
/places/{placeId}
/places/{placeId}/test
/comparison
/history
/history/{measurementId}
/reports
/settings
/settings/data
```

### 4.2 First launch

The first launch should explain three facts:

1. HAN reads network information from the device.
2. Android may require permissions for Wi-Fi and cellular details.
3. Measurements and saved places stay on the device.

The user may skip onboarding. Do not force GPS permission during onboarding.

---

## 5. Domain data model

### 5.1 Location entity

A location is a user-created label for a physical place. It is not necessarily a GPS point.

```kotlin
data class SignalPlace(
    val id: String,
    val name: String,
    val building: String? = null,
    val floor: String? = null,
    val category: PlaceCategory = PlaceCategory.OTHER,
    val description: String? = null,
    val notes: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val schemaVersion: Int = 1
)

enum class PlaceCategory {
    HOME, COLLEGE, OFFICE, PUBLIC_PLACE, OTHER
}
```

Rules:

- `name` is required and must be trimmed.
- Names must be between 1 and 80 characters.
- Duplicate names are allowed because the user may have similarly named places in different buildings.
- GPS fields are optional and must remain null unless the user explicitly grants permission and confirms capture.
- Deleting a place must ask whether its measurements should also be deleted. The default action should delete both because orphaned measurements are confusing.

### 5.2 Measurement entity

```kotlin
data class Measurement(
    val id: String,
    val placeId: String?,
    val capturedAt: Instant,
    val captureMode: CaptureMode,
    val networkSnapshot: NetworkSnapshot,
    val wifi: WifiMetrics,
    val cellular: CellularMetrics,
    val internet: InternetMetrics,
    val diagnostics: DiagnosticsResult?,
    val device: DeviceMetadata,
    val availability: AvailabilityMetadata,
    val schemaVersion: Int = 1
)

enum class CaptureMode {
    WIFI_ONLY,
    CELLULAR_ONLY,
    INTERNET_ONLY,
    COMPLETE_TEST,
    LIVE_SNAPSHOT
}
```

### 5.3 Network snapshot

```kotlin
data class NetworkSnapshot(
    val hasInternetCapability: Boolean?,
    val validatedInternet: Boolean?,
    val transport: NetworkTransport,
    val isMetered: Boolean?,
    val networkIdentifierLabel: String?,
    val capturedAt: Instant
)

enum class NetworkTransport {
    WIFI, CELLULAR, ETHERNET, VPN, BLUETOOTH, NONE, UNKNOWN
}
```

`networkIdentifierLabel` may contain a user-visible SSID when permitted. It must not be used as a stable identity because SSIDs can change and may be sensitive.

### 5.4 Wi-Fi metrics

```kotlin
data class WifiMetrics(
    val connected: Boolean?,
    val ssid: String?,
    val bssid: String?,
    val rssiDbm: Int?,
    val frequencyMhz: Int?,
    val channel: Int?,
    val linkSpeedMbps: Double?,
    val wifiStandard: WifiStandard,
    val ipAddress: String?,
    val gateway: String?,
    val signalQuality: QualityLevel?,
    val source: MetricSource,
    val status: MetricStatus
)

enum class WifiStandard {
    LEGACY, WIFI_4, WIFI_5, WIFI_6, WIFI_6E, WIFI_7, UNKNOWN, UNAVAILABLE
}
```

Implementation notes:

- Use `ConnectivityManager` to determine whether Wi-Fi is the active transport.
- Use `WifiManager.connectionInfo` for the current connection when allowed.
- Read RSSI, frequency, link speed, SSID, and other fields only when available.
- Treat a hidden or redacted SSID as unavailable. Never replace it with a guessed value.
- Derive the channel from frequency only when the frequency-to-channel mapping is unambiguous.
- Do not claim that one scan represents all nearby networks.
- Channel congestion requires scan results, scan permission, a current scan, and a clear scan timestamp.
- Android scan throttling, location services, device manufacturer behavior, and OS version can make scan results incomplete.

### 5.5 Cellular metrics

```kotlin
data class CellularMetrics(
    val connected: Boolean?,
    val operatorName: String?,
    val simSlotIndex: Int?,
    val networkType: CellularNetworkType,
    val genericSignalDbm: Int?,
    val lteRsrpDbm: Int?,
    val lteRsrqDb: Int?,
    val lteRssnrDb: Int?,
    val nrSsRsrpDbm: Int?,
    val nrSsRsrqDb: Int?,
    val nrSsSinrDb: Int?,
    val asuLevel: Int?,
    val signalQuality: QualityLevel?,
    val source: MetricSource,
    val status: MetricStatus
)

enum class CellularNetworkType {
    GSM_2G, UMTS_3G, LTE_4G, NR_5G, CDMA, IWLAN, UNKNOWN, NONE
}
```

Important interpretation rules:

- A generic signal dBm value is not LTE RSRP.
- LTE RSRP must be shown only when the API reports LTE RSRP.
- NR SS-RSRP must be shown only when the API reports NR SS-RSRP.
- Do not convert ASU to a technology-specific dBm value unless the conversion is documented for that radio technology.
- Dual-SIM devices may expose different information per subscription. Show the SIM slot when known.
- Missing permission, airplane mode, no SIM, and unsupported metrics must have separate statuses.

### 5.6 Internet metrics

```kotlin
data class InternetMetrics(
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val pingMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double?,
    val testDurationMs: Long?,
    val endpointLabel: String?,
    val measuredAt: Instant?,
    val status: MetricStatus,
    val source: MetricSource
)
```

### 5.7 Diagnostics result

```kotlin
data class DiagnosticsResult(
    val internetReachable: Boolean?,
    val dnsResolutionSucceeded: Boolean?,
    val gatewayReachable: Boolean?,
    val latencyMs: Double?,
    val stability: StabilityLevel?,
    val findings: List<DiagnosticFinding>,
    val capturedAt: Instant
)

data class DiagnosticFinding(
    val code: String,
    val severity: FindingSeverity,
    val title: String,
    val explanation: String,
    val recommendation: String
)

enum class StabilityLevel { STABLE, VARIABLE, UNSTABLE, UNKNOWN }
enum class FindingSeverity { INFO, WARNING, ERROR }
```

### 5.8 Device metadata

Store only what is needed to explain measurements and reproduce bugs.

```kotlin
data class DeviceMetadata(
    val platform: String = "Android",
    val osVersion: String,
    val apiLevel: Int,
    val manufacturer: String?,
    val model: String?,
    val appVersion: String
)
```

Do not store hardware identifiers, phone numbers, SIM identifiers, or advertising IDs.

### 5.9 Availability metadata

```kotlin
data class AvailabilityMetadata(
    val wifi: AvailabilityState,
    val cellular: AvailabilityState,
    val internet: AvailabilityState,
    val diagnostics: AvailabilityState,
    val missingPermissions: List<String>,
    val notes: List<String>
)

enum class AvailabilityState {
    AVAILABLE, PARTIAL, UNAVAILABLE, PERMISSION_REQUIRED, NOT_APPLICABLE
}
```

---

## 6. Quality classification

Quality labels must be metric-specific. They are summaries, not replacements for raw values.

### 6.1 Wi-Fi RSSI

Use less-negative values as stronger signals.

| RSSI | Classification |
|---:|---|
| `>= -50 dBm` | Excellent |
| `-51 to -60 dBm` | Good |
| `-61 to -70 dBm` | Fair |
| `-71 to -80 dBm` | Weak |
| `< -80 dBm` | Poor |

These thresholds are user-facing heuristics. Store the raw RSSI and show a tooltip explaining that throughput can also be affected by interference, congestion, and router capacity.

### 6.2 Generic cellular signal

Do not apply Wi-Fi thresholds to cellular values. Use technology-specific thresholds where the metric is known. If only a generic value is available, show a generic signal label based on Android's signal level or mark classification as unavailable.

### 6.3 Speed

Use configurable labels for display:

| Download speed | Classification |
|---:|---|
| `>= 100 Mbps` | Excellent |
| `25–99.99 Mbps` | Good |
| `5–24.99 Mbps` | Fair |
| `< 5 Mbps` | Poor |

The classification is informational. It must not claim that a connection is suitable for a particular activity unless the app has a documented rule for that activity.

### 6.4 Latency and jitter

| Metric | Good | Fair | Poor |
|---|---:|---:|---:|
| Ping | `< 50 ms` | `50–100 ms` | `> 100 ms` |
| Jitter | `< 20 ms` | `20–50 ms` | `> 50 ms` |

### 6.5 Combined summaries

The dashboard may show separate labels such as `Good Wi-Fi`, `Fair latency`, and `Unavailable cellular metrics`. It must not create a combined score unless the formula is visible in the app and documented in this specification.

---

## 7. Wi-Fi analyzer logic

### 7.1 Read-current-Wi-Fi flow

1. Check whether the app has the required permissions for the current Android version.
2. Check whether location services are required and enabled for the requested API.
3. Read the active network from `ConnectivityManager`.
4. Confirm that the active transport is Wi-Fi.
5. Read `WifiInfo` from `WifiManager` where supported.
6. Normalize Android values such as unknown SSID or invalid RSSI.
7. Build a `WifiMetrics` object with status for each field.
8. Classify signal quality from RSSI only when RSSI is actual.
9. Emit the result through a repository and update the screen.

### 7.2 Refresh behavior

- Refresh when the user opens the Wi-Fi screen.
- Provide a visible `Refresh` button.
- Allow an optional refresh interval in settings.
- Do not start an aggressive scan loop.
- Stop collection when the screen leaves the foreground unless the user explicitly starts a monitored session.
- Debounce refresh requests so repeated taps do not create concurrent API calls.

### 7.3 Wi-Fi screen

Show:

- Connected or not connected state.
- SSID when available.
- RSSI in dBm.
- Frequency and band.
- Channel when derived or reported.
- Link speed.
- Wi-Fi standard when available.
- IP address and gateway when available.
- Last updated time.
- Permission and availability explanations.
- A `Save snapshot` action.
- A `Run complete test` action.

A channel congestion section should be hidden when scan data is unavailable. If shown, include scan time and state that the result is based only on networks visible in that scan.

---

## 8. Cellular analyzer logic

### 8.1 Read-current-cellular flow

1. Check whether telephony hardware is present.
2. Check SIM and airplane mode state where accessible.
3. Check runtime permissions.
4. Create a `TelephonyCallback` on supported API levels.
5. Fall back to the compatible legacy listener for older API levels.
6. Read current `CellInfo` records.
7. Identify the registered cell when possible.
8. Read technology-specific signal metrics.
9. Keep generic signal strength separate from LTE and NR values.
10. Map the radio technology to a display label.
11. Emit a `CellularMetrics` result with availability details.
12. Unregister callbacks when the screen is destroyed or collection stops.

### 8.2 Cellular states

The UI must distinguish:

- No telephony hardware.
- No SIM detected.
- Airplane mode enabled.
- Permission denied.
- Cellular data inactive but cellular radio available.
- Connected with partial metrics.
- Connected with full supported metrics.
- Unsupported metric on this device or Android version.

### 8.3 Cellular screen

Show:

- Operator name when available.
- SIM slot when known.
- Current network type.
- Generic signal strength when available.
- LTE RSRP and RSRQ when the registered cell exposes them.
- LTE RSSNR or SINR when exposed.
- 5G NR SS-RSRP, SS-RSRQ, and SS-SINR when exposed.
- Last updated time.
- A short explanation for every unavailable field.
- A `Save snapshot` action.

The screen must not imply that 5G is active simply because a device supports 5G.

---

## 9. Internet speed-test engine

### 9.1 Endpoint design

A real speed test needs reachable test resources. Endpoint URLs must be isolated in configuration and must be replaceable without changing UI code.

```kotlin
data class SpeedTestEndpoint(
    val id: String,
    val baseUrl: String,
    val region: String?,
    val supportsDownload: Boolean,
    val supportsUpload: Boolean,
    val supportsLatency: Boolean
)
```

The endpoint must:

- Use HTTPS.
- Be controlled or explicitly approved for the project.
- Accept a large download request without caching artifacts.
- Accept upload requests if upload is supported.
- Return clear HTTP errors.
- Avoid requiring a private API key in the APK.
- Have a timeout and cancellation policy.

If no upload endpoint is configured, the upload card must show `Unavailable` rather than a simulated value.

### 9.2 Ping measurement

Use repeated request-response operations to a reliable endpoint. HTTP request duration may include server and TLS overhead, so label the result as application-level latency.

Recommended procedure:

1. Perform one warm-up request and exclude it from the result.
2. Perform at least five timed requests.
3. Apply a per-request timeout.
4. Record successful response times.
5. Calculate the median ping for the main result.
6. Calculate packet loss from timed-out or failed requests.
7. Mark the result unavailable if there are too few successful samples.

### 9.3 Jitter calculation

Use mean absolute difference between consecutive successful latency samples:

```text
jitter = average(abs(latency[i] - latency[i - 1]))
```

Document this definition in the UI help text. Do not silently use a different calculation in another screen.

### 9.4 Download calculation

```text
megabitsPerSecond = (downloadedBytes * 8.0) / (elapsedSeconds * 1_000_000.0)
```

Requirements:

- Use a sufficiently large transfer.
- Measure elapsed time with a monotonic clock.
- Do not calculate a final speed from a tiny transfer.
- Read the stream in chunks.
- Update progress without blocking the main thread.
- Stop when the configured test duration or byte threshold is reached.
- Cancel the HTTP call when the user cancels.
- Record actual bytes received.

### 9.5 Upload calculation

```text
megabitsPerSecond = (uploadedBytes * 8.0) / (elapsedSeconds * 1_000_000.0)
```

Use generated random data rather than sensitive user files. Do not persist the upload payload. Stop and discard the request when the user cancels.

### 9.6 Packet-loss estimation

```text
packetLossPercent = failedRequests / totalRequests * 100.0
```

This is an estimate based on the test protocol. It is not a complete measure of all packets on the network.

### 9.7 Test phases

The test state machine is:

```text
IDLE
  -> PREPARING
  -> PING
  -> DOWNLOAD
  -> UPLOAD
  -> FINALIZING
  -> COMPLETE
```

Failure transitions from any active state to `FAILED`. User cancellation transitions to `CANCELLED`.

The UI must show:

- Current phase.
- Progress.
- Current measured value.
- Cancel button.
- Endpoint label.
- Error details when a phase fails.
- A retry action.

The ViewModel must own a `CoroutineJob` for the test and cancel it in `onCleared()`.

---

## 10. Network diagnostics

Diagnostics are a sequence of independent checks. One failure must not hide the results of other checks.

### 10.1 Checks

1. **Transport check:** Read active network and transport type.
2. **Network capability check:** Read whether the active network claims internet capability.
3. **Validated internet check:** Read Android's validation state where available.
4. **DNS check:** Resolve a configured hostname with a timeout.
5. **Gateway check:** Use the gateway address only when safely available.
6. **Latency check:** Use the speed-test latency procedure.
7. **Wi-Fi check:** Read Wi-Fi signal information.
8. **Cellular check:** Read supported cellular information.
9. **Stability check:** Use repeated latency and failure observations.

### 10.2 Diagnostic findings

Examples:

- Weak Wi-Fi: `Move closer to the router or reduce physical obstacles.`
- High latency: `Response time is high. Test again on another network or closer to the access point.`
- DNS failure: `DNS resolution failed. Check the network configuration or try another network.`
- No validated internet: `The device is connected to a network, but internet access could not be confirmed.`
- No Wi-Fi permission: `Allow the requested Android permission to read available Wi-Fi details.`
- No SIM: `No active SIM was detected. Cellular measurements are unavailable.`

A failed ping alone must not be reported as proof that the entire network is offline.

### 10.3 Diagnostics screen

Show a checklist with one row per check. Each row contains:

- Check name.
- Pass, warning, fail, or unavailable state.
- Measured value if available.
- Short explanation.
- Recommended action.

Provide `Run diagnostics again` and `Save result` actions.

---

## 11. My Signal Places

### 11.1 Create place flow

When the user selects `Save this place`:

1. Open the create-place form.
2. Require a place name.
3. Offer optional building, floor, category, description, and notes.
4. Offer optional GPS capture with a clear explanation.
5. Let the user choose a capture mode:
   - Wi-Fi only.
   - Mobile signal only.
   - Internet speed only.
   - Complete network test.
   - Save current snapshot without running a speed test.
6. Validate the form.
7. Save the place first.
8. Run or capture the selected measurement.
9. Append the new measurement with the new place ID.
10. Show the place details page.

If measurement capture fails, keep the newly created place and show the failure. Do not silently delete the place.

### 11.2 Retest flow

1. Open a saved place.
2. Select `Run new test`.
3. Show the capture-mode selector.
4. Run the selected measurement.
5. Append a new measurement record.
6. Refresh latest, best, average, and trend summaries.
7. Keep all previous measurements.

### 11.3 Place card

Each card should show:

- Place name.
- Building and floor when present.
- Category.
- Last tested time.
- Latest Wi-Fi signal.
- Latest download speed.
- Latest upload speed.
- Latest ping.
- Latest cellular type and signal when available.
- Separate quality labels.

Actions:

- View details.
- Retest.
- Compare.
- Edit.
- Delete.

Empty fields must show `Unavailable`, not zero and not a fake placeholder measurement.

### 11.4 Place detail page

Show:

- Place identity and notes.
- Last test time.
- Latest measurement cards.
- Best recorded result.
- Average result.
- Signal history chart.
- Speed history chart.
- Ping and jitter trend.
- Previous test list.
- Measurement status and source details.

Actions:

- Run new test.
- Edit place.
- Export report.
- Delete place.

### 11.5 Aggregate calculations

For each place and metric:

- **Latest:** most recent compatible actual value.
- **Best:** maximum for speed and signal strength; minimum for ping, jitter, and packet loss.
- **Average:** arithmetic mean of compatible actual values.
- **Trend:** compare the latest value with the selected baseline.

A baseline can be the previous compatible measurement or a user-selected date range. Do not compare incompatible metrics, different radio technologies, or records without the required value.

### 11.6 Compatibility rules

Measurements are compatible when they share the required comparison context.

Examples:

- Compare Wi-Fi RSSI only with Wi-Fi RSSI.
- Compare LTE RSRP only with LTE RSRP.
- Compare NR SS-RSRP only with NR SS-RSRP.
- Compare download speed only when the endpoint and test type are known, or clearly label the endpoint difference.
- Do not compare a Wi-Fi speed test with a cellular speed test as if they were the same network.
- Display network transport beside every internet result.

---

## 12. Location comparison

### 12.1 Selection

Allow the user to select at least two saved places. Support a practical maximum such as eight places so charts remain readable.

Filters:

- Category.
- Network transport.
- Date range.
- Metric availability.

### 12.2 Comparison output

Provide:

- Comparison table.
- Metric-specific bar charts.
- Optional time-series chart for selected places.
- Best Wi-Fi location.
- Fastest download location.
- Fastest upload location.
- Best cellular reception.
- Lowest latency location.
- Highest stability classification.

Each result must state the metric used. For example: `Best Wi-Fi: Library, based on latest RSSI of -48 dBm`.

### 12.3 Winner selection

- Wi-Fi RSSI: highest dBm, meaning least negative.
- Cellular values: highest value only when the same metric and radio technology are used.
- Download and upload: highest Mbps.
- Ping and jitter: lowest milliseconds.
- Packet loss: lowest percentage.
- Stability: stable is better than variable, which is better than unstable.

If there is a tie, show all tied places. If the records are incompatible, show `Cannot compare` with the reason.

Do not calculate one combined winner across unrelated metrics unless the user explicitly chooses a documented weighting model in a future release.

---

## 13. Measurement history

History includes every saved measurement, including unassigned tests.

Features:

- List measurements newest first.
- Filter by date range.
- Filter by place.
- Filter by transport.
- Filter by capture mode.
- Search by place name or operator label.
- Sort by date, download, ping, Wi-Fi RSSI, or cellular value.
- Open a detailed result.
- Delete one measurement.
- Delete all measurements after confirmation.
- Export JSON and CSV.

History must work without internet access. If a measurement contains unavailable values, retain the record with its status metadata.

---

## 14. Reports and export

### 14.1 JSON export

Export a versioned envelope:

```json
{
  "format": "han-export",
  "schemaVersion": 1,
  "exportedAt": "2026-12-12T00:00:00Z",
  "places": [],
  "measurements": [],
  "settings": {}
}
```

The export must include enough metadata to preserve unavailable and permission-related states.

### 14.2 CSV export

Use one flattened row per measurement. Include stable column names:

```text
measurement_id,place_id,place_name,captured_at,capture_mode,transport,wifi_rssi_dbm,wifi_frequency_mhz,wifi_channel,cellular_type,generic_cellular_dbm,lte_rsrp_dbm,nr_ss_rsrp_dbm,download_mbps,upload_mbps,ping_ms,jitter_ms,packet_loss_percent
```

Empty values must remain empty. Do not convert unavailable values to zero.

### 14.3 PDF export

PDF is optional for the first release. If implemented, generate it locally and share it using Android's share sheet. It should contain:

- Report title.
- Place details.
- Test date range.
- Latest and average metrics.
- Charts where data is available.
- A measurement availability note.
- No automatic upload.

### 14.4 Import

Support JSON import with:

- Schema version validation.
- Duplicate ID handling.
- Transaction-like replacement or merge choice.
- Validation of required fields.
- Rejection of malformed records without crashing.
- A summary of imported, skipped, and repaired records.

---

## 15. Local persistence without a database

### 15.1 Files

Use the app's internal files directory:

```text
files/han-data/
├── places.json
├── measurements.json
├── schema.json
├── backups/
│   └── last-valid-backup.json
└── exports/
```

Settings belong in Preferences DataStore:

```text
settings:
- theme
- refreshIntervalSeconds
- preferredSpeedUnit
- preferredLatencyUnit
- showUnavailableMetrics
- confirmBeforeDelete
- allowOptionalGpsCapture
```

### 15.2 Atomic writes

Never overwrite the only valid file directly.

Write algorithm:

1. Serialize the complete new model.
2. Validate the serialized JSON by parsing it back.
3. Write to `places.json.tmp` or `measurements.json.tmp`.
4. Flush and close the file.
5. Rename the existing file to a backup if needed.
6. Rename the temporary file to the final file.
7. Keep the last valid backup.
8. If a write fails, leave the previous valid file untouched.

For small and moderate collections, serialize the full file. If measurement volume becomes large, split measurements into date-bucket files while retaining the repository interface.

### 15.3 Schema migration

Every top-level export and file has a `schemaVersion`. On read:

1. Parse the envelope.
2. Check the version.
3. Apply ordered migrations.
4. Validate the resulting domain model.
5. Save the migrated version atomically.
6. Preserve a pre-migration backup.

### 15.4 Corruption recovery

If the primary file is invalid:

1. Try the last valid backup.
2. Validate the backup.
3. Restore it as the primary file.
4. Show a non-technical warning that local data was recovered.
5. Offer export of the recovered data.
6. If both files fail, start with empty data and explain what happened.

### 15.5 Concurrency

All JSON mutations must pass through a single repository mutex. Do not allow two save operations to serialize and write the same file concurrently.

---

## 16. Android permissions

Request permissions only when the user starts a feature that needs them. Explain the reason before the system dialog.

### 16.1 Likely permissions

Declare only the permissions required by the chosen implementation and target SDK. Possible permissions include:

- `android.permission.ACCESS_NETWORK_STATE`
- `android.permission.ACCESS_WIFI_STATE`
- `android.permission.INTERNET`
- `android.permission.ACCESS_FINE_LOCATION` for APIs and scan information that require location access.
- `android.permission.NEARBY_WIFI_DEVICES` for Android versions and target SDK behavior that require it.
- `android.permission.READ_PHONE_STATE` where required for cellular information.
- `android.permission.ACCESS_COARSE_LOCATION` only if the chosen API path genuinely allows coarse location.

Permissions and platform behavior vary by Android version and manufacturer. Implement a capability check rather than assuming that a granted permission guarantees a metric.

### 16.2 Permission UX

When permission is denied:

- Keep the rest of the app usable.
- Show the metric as unavailable.
- Explain the missing permission in plain language.
- Offer `Try again` and `Open app settings` when appropriate.
- Do not repeatedly show the system dialog after permanent denial.

GPS permission is never required merely to create a named place.

---

## 17. UI and design system

### 17.1 Visual direction

Use a clean professional interface with:

- Navy primary color.
- Blue secondary color.
- White and light-gray surfaces.
- Green for excellent or passed results.
- Amber for moderate or variable results.
- Red for poor or failed results.
- A readable sans-serif typeface.
- Material 3 components.
- Consistent spacing and card shapes.
- Light and dark themes.
- Accessible contrast and touch targets.

Avoid excessive gradients, glassmorphism, gaming-style dashboards, fake live values, and dense screens that hide the measurement source.

### 17.2 Dashboard

The dashboard should show:

- Current connection and transport.
- Internet validation state.
- Download and upload cards.
- Ping and jitter.
- Wi-Fi RSSI or cellular signal summary.
- Stability indicator.
- Last refresh time.
- Recent measurements.
- Actions for speed test, Wi-Fi analysis, mobile analysis, diagnostics, and save place.

The dashboard must use the latest actual snapshot. Before the first snapshot, show `Not measured yet` rather than a placeholder number.

### 17.3 Empty and unavailable states

Every empty state must explain what the user can do next.

Examples:

- `No saved places yet. Save a named place after taking a measurement.`
- `Wi-Fi RSSI is unavailable on this device or permission is missing.`
- `No speed test has been completed.`
- `No cellular SIM or supported cellular data is available.`

### 17.4 Accessibility

- Provide content descriptions for signal indicators and charts.
- Do not use color as the only status signal.
- Support large font sizes.
- Ensure charts have a text summary.
- Use semantic headings and labels.
- Make destructive actions explicit and confirmable.

---

## 18. Settings and data management

Settings should include:

- Light, dark, or system theme.
- Refresh interval.
- Show or hide unavailable metric rows.
- Speed and latency display units.
- Optional GPS capture preference.
- Export data.
- Import data.
- Delete all places.
- Delete all measurements.
- Reset settings.
- App version.
- Privacy explanation.

Deletion must be local and explicit. The app must state which data will be removed before the user confirms.

---

## 19. Error handling

Use typed domain errors rather than exposing raw exceptions to the UI.

```kotlin
sealed interface HanError {
    data object NoActiveNetwork : HanError
    data object PermissionRequired : HanError
    data object FeatureUnavailable : HanError
    data object Timeout : HanError
    data object EndpointUnavailable : HanError
    data object Cancelled : HanError
    data object InvalidData : HanError
    data object StorageFailure : HanError
    data class Unknown(val causeMessage: String? = null) : HanError
}
```

Map each error to:

- A short title.
- A plain-language explanation.
- A next action.
- Optional technical details behind an expandable section.

Never log full exception data if it could include network identifiers or personal information.

---

## 20. Testing strategy

### 20.1 Unit tests

Test:

- RSSI quality classification.
- Cellular metric classification.
- Speed formulas.
- Jitter calculation.
- Packet-loss calculation.
- Compatibility rules.
- Winner selection.
- Trend calculations.
- Place validation.
- JSON serialization and parsing.
- Migration from every supported schema version.
- Corruption recovery.
- CSV escaping.

### 20.2 Repository tests

Test:

- Creating a place.
- Adding multiple measurements.
- Retesting without overwriting.
- Updating a place.
- Deleting a place and associated measurements.
- Import merge behavior.
- Atomic write failure.
- Recovery from a broken primary file.
- Recovery from a broken backup.

### 20.3 Instrumentation tests

Test on multiple Android API levels:

- Dashboard navigation.
- Permission denial and retry.
- Wi-Fi unavailable state.
- No SIM state.
- Airplane mode state.
- Speed-test cancellation.
- Offline mode.
- Rotation and process recreation.
- Dark theme.
- Large text.
- Export and Android share sheet.

### 20.4 Real-device test matrix

Use at least:

- One Wi-Fi-only tablet or device.
- One single-SIM phone.
- One dual-SIM phone.
- One LTE device.
- One 5G-capable device.
- One older Android version supported by the app.
- One current Android version.

The test report must record which metrics were actually available on each device. Availability differences are expected and must not be treated as app failures when the platform does not expose the metric.

### 20.5 Network test scenarios

Test:

- Fast Wi-Fi.
- Slow Wi-Fi.
- Weak Wi-Fi.
- Cellular only.
- Captive portal.
- DNS failure.
- No internet with a connected local network.
- Endpoint timeout.
- Endpoint HTTP error.
- User cancellation during each speed-test phase.
- Metered network.
- Network transition during a test.

---

## 21. Development phases

### Phase 1: Foundation

- Create the Android project.
- Configure Kotlin, Compose, Material 3, Coroutines, Flow, and DataStore.
- Create package structure.
- Create navigation shell.
- Add theme and reusable components.
- Add domain models and JSON envelopes.
- Add test framework and lint rules.

**Exit criteria:** The app launches, navigates between placeholder screens, and has working settings persistence.

### Phase 2: Local storage and places

- Implement JSON repositories.
- Implement atomic writes and recovery.
- Implement schema versioning.
- Implement create, edit, list, detail, and delete place flows.
- Implement append-only measurements.
- Add import and export.

**Exit criteria:** A place and at least three measurements survive app restart, and a retest does not overwrite previous records.

### Phase 3: Connectivity and Wi-Fi

- Implement active network detection.
- Implement current Wi-Fi metrics.
- Implement permissions and unavailable states.
- Add Wi-Fi analyzer UI.
- Add snapshot capture.

**Exit criteria:** The app displays actual supported Wi-Fi values on a test device and clearly labels missing values.

### Phase 4: Cellular

- Implement TelephonyManager integration.
- Implement callbacks and lifecycle cleanup.
- Implement SIM, permission, airplane mode, and unsupported states.
- Add cellular analyzer UI.
- Add cellular snapshot capture.

**Exit criteria:** The app displays actual supported cellular values and does not confuse generic signal dBm with LTE or NR metrics.

### Phase 5: Speed test

- Configure an approved HTTPS endpoint.
- Implement ping, jitter, packet loss, download, and upload.
- Add progress and cancellation.
- Add timeout and endpoint failure handling.
- Add result persistence.

**Exit criteria:** A test performs real transfers and records actual measured results without blocking the UI.

### Phase 6: Diagnostics and dashboard

- Implement independent diagnostic checks.
- Add findings and recommendations.
- Connect latest snapshots to the dashboard.
- Add refresh behavior.

**Exit criteria:** The dashboard reflects current observations and diagnostics identify failures without overstating them.

### Phase 7: Comparison and history

- Add history filters and sorting.
- Add place aggregates.
- Add charts.
- Add compatibility-aware location comparison.
- Add best, average, latest, and trend summaries.

**Exit criteria:** Users can compare places using metric-specific rules and can inspect all underlying records.

### Phase 8: Reports and polish

- Complete CSV and JSON export.
- Add optional local PDF generation.
- Complete accessibility.
- Complete dark theme.
- Add analytics-free local error reporting.
- Optimize rendering and file handling.

**Exit criteria:** Release candidate passes the test matrix and contains no fake live values.

---

## 22. Acceptance criteria

The Android release is complete when all of the following are true:

1. The app reads actual supported Wi-Fi values from Android APIs.
2. The app reads actual supported cellular values from Android APIs.
3. The app performs real speed-test transfers through a configured endpoint.
4. Ping, jitter, download, upload, and packet-loss logic is implemented or individually marked unavailable.
5. The user can create a manually named place without granting GPS permission.
6. A place can contain many dated measurements.
7. Retesting preserves all previous measurements.
8. The app shows latest, best, average, and trend data where compatible records exist.
9. Users can compare multiple saved places.
10. Comparison rules are metric-specific and visible.
11. History persists after process death and app restart.
12. JSON and CSV export work locally.
13. JSON import validates and migrates data.
14. Storage writes are atomic and corruption recovery is implemented.
15. The app works without an account or cloud database.
16. The app works offline for stored places, history, and reports.
17. Unsupported metrics are clearly labeled unavailable.
18. Permission denial does not break unrelated features.
19. The app does not expose Wi-Fi passwords or sensitive device identifiers.
20. The UI does not present sample values as real measurements.
21. The app supports light and dark themes.
22. The main screens are usable on phones and tablets.
23. Speed tests can be cancelled during every active phase.
24. Network failures, timeouts, and endpoint errors produce actionable messages.
25. The release build contains no hardcoded private keys.

---

## 23. Implementation rules for the development team

- Build each phase as working functionality, not as a static mockup.
- Keep Android platform APIs behind interfaces so they can be tested with fakes.
- Keep raw measurements and derived labels separate.
- Never replace missing values with zero.
- Never fabricate a metric to make a card look complete.
- Never overwrite a measurement during a retest.
- Do not request all permissions at startup.
- Do not use a database, Firebase, Supabase, or cloud storage in the Android release.
- Do not upload local history automatically.
- Keep endpoint configuration isolated and replaceable.
- Show the measurement timestamp and source wherever a value could be misunderstood.
- Prefer a clear unavailable state over an incorrect approximation.
- Treat Android version and device differences as expected product states.

---

## 24. Future floor-plan heatmap extension

The future heatmap feature should build on the existing place and measurement IDs.

Potential future entities:

```kotlin
data class FloorPlan(
    val id: String,
    val placeId: String,
    val imageUri: String?,
    val width: Int,
    val height: Int,
    val createdAt: Instant
)

data class FloorPlanMarker(
    val id: String,
    val floorPlanId: String,
    val label: String,
    val x: Float,
    val y: Float,
    val measurementId: String?
)
```

The first release should not require this feature. Its storage design must remain independent from the core place and measurement records.

---

## 25. Product promise

HAN measures the network that the device can actually observe, saves those measurements against places the user understands, and makes comparisons from the stored evidence. Its core promise is:

> Measure your network. Save your places. Discover the best-connected areas.


---

# 26. Critical real-time monitoring specification

This section is mandatory and supersedes any earlier wording that describes HAN only as an on-demand snapshot or static dashboard. Production HAN must provide genuine, continuously updating monitoring. It must never use hardcoded, random, simulated, or fabricated measurements.

## 26.1 Monitoring modes

HAN must distinguish three different kinds of network information:

| Mode | What it does | Network traffic |
|---|---|---|
| Passive live monitoring | Reads device, Wi-Fi, cellular, and connectivity state from Android APIs | Normally none created by HAN |
| Active speed monitoring | Performs real download and upload transfers at configured intervals | Consumes network data |
| Manual test | Runs one complete user-started speed and diagnostics test | Consumes network data |

Passive monitoring may continue without active speed testing. Active speed monitoring must be disabled by default until the user starts it and confirms the data-use notice when appropriate.

The UI must always label the current mode. For example:

- `Passive signal monitoring`
- `Active speed test running`
- `Last active speed test: 2 minutes ago`
- `Speed unavailable: no upload transfer has completed`

A passive observation must never be presented as measured download or upload speed.

## 26.2 Monitoring state machine

The monitoring controller owns the lifecycle of continuous monitoring.

```kotlin
enum class MonitoringState {
    STOPPED,
    STARTING,
    RUNNING_PASSIVE,
    RUNNING_ACTIVE_TEST,
    PAUSED,
    CONNECTION_LOST,
    PERMISSION_REQUIRED,
    FAILED
}
```

Valid transitions:

```text
STOPPED
  -> STARTING
  -> RUNNING_PASSIVE
  -> RUNNING_ACTIVE_TEST
  -> RUNNING_PASSIVE
  -> PAUSED
  -> STOPPED

RUNNING_PASSIVE
  -> RUNNING_ACTIVE_TEST
  -> CONNECTION_LOST
  -> PAUSED
  -> STOPPED

RUNNING_ACTIVE_TEST
  -> RUNNING_PASSIVE
  -> CONNECTION_LOST
  -> PAUSED
  -> STOPPED

PAUSED
  -> STARTING
  -> STOPPED
```

A failed measurement must not cause the controller to invent a replacement value. The controller should retain the previous successful value with its original timestamp and show the new attempt as failed or unavailable.

## 26.3 Monitoring configuration

Store the configuration in Preferences DataStore.

```kotlin
data class MonitoringConfig(
    val passiveSignalIntervalSeconds: Long = 5,
    val activeTestIntervalMinutes: Long = 15,
    val activeTestDurationSeconds: Long = 10,
    val runDownloadTests: Boolean = true,
    val runUploadTests: Boolean = true,
    val runPingTests: Boolean = true,
    val allowMobileData: Boolean = false,
    val allowMeteredNetwork: Boolean = false,
    val pauseWhenScreenIsOff: Boolean = true,
    val pauseWhenBatteryIsLow: Boolean = true,
    val lowBatteryThresholdPercent: Int = 20,
    val retainLivePoints: Int = 120
)
```

Validation rules:

- Passive signal interval: minimum 2 seconds, default 5 seconds.
- Active test interval: minimum 1 minute, default 15 minutes.
- Active test duration: minimum 5 seconds, default 10 seconds.
- Live chart retention: minimum 10 points and maximum 500 points.
- Upload testing may be disabled independently from download testing.
- If upload testing is disabled, the upload value must be `Unavailable` unless a real upload test has previously completed.
- The user must be able to configure passive monitoring separately from active speed monitoring.

Do not silently change the user's configuration. If a requested interval is unsupported or unsafe, show the allowed range and require a valid selection.

## 26.4 Live monitoring controller

Implement one application-scoped monitoring coordinator that combines platform observations and active test results.

```kotlin
interface LiveMonitoringController {
    val state: StateFlow<MonitoringState>
    val liveSnapshot: StateFlow<LiveNetworkSnapshot>
    val recentPoints: StateFlow<List<LiveMeasurementPoint>>

    suspend fun start(config: MonitoringConfig)
    suspend fun pause()
    suspend fun resume()
    suspend fun stop()
    suspend fun refreshNow()
    suspend fun saveCurrentMeasurement(placeId: String?)
}
```

Use structured concurrency. Every collector, callback, timer, and HTTP request must be tied to the monitoring scope. Stopping or pausing monitoring must unregister callbacks and cancel active requests.

The controller must prevent duplicate sessions. If `Start Live Monitoring` is pressed while monitoring is already running, the existing session remains active and no second timer or callback set is created.

## 26.5 Passive Wi-Fi monitoring

Passive Wi-Fi monitoring reads the current connection without intentionally generating speed-test traffic.

Flow:

1. Register a `ConnectivityManager.NetworkCallback` for network capability changes.
2. Read the current active network immediately when monitoring starts.
3. Register a Wi-Fi signal or connectivity callback where the target Android API supports it.
4. Refresh the current `WifiInfo` at the configured passive interval.
5. Normalize unavailable or redacted fields.
6. Emit a new live point only when a new observation is obtained.
7. Record the observation timestamp from the device clock.
8. Update the dashboard and charts through `StateFlow`.

The monitoring layer must respond to:

- Wi-Fi connected.
- Wi-Fi disconnected.
- Wi-Fi network changed.
- Wi-Fi signal changed.
- Wi-Fi permission revoked.
- Location services disabled when required by the platform.
- Active transport changed from Wi-Fi to cellular or another transport.

Do not repeatedly start Wi-Fi scans for passive monitoring. Scans can be throttled and can increase battery use. Current connection information and scan-derived nearby-channel information are separate features.

## 26.6 Passive cellular monitoring

Use `TelephonyCallback` on supported Android versions and a compatible listener path on older supported versions.

Flow:

1. Register the callback when live monitoring starts.
2. Read current `CellInfo` immediately.
3. Identify the registered cell when possible.
4. Read generic signal strength and technology-specific LTE or NR metrics.
5. Keep each metric's source and status.
6. Emit an observation when Android reports a change or the configured refresh interval requires a refresh.
7. Unregister callbacks when monitoring pauses or stops.

The controller must handle:

- SIM insertion or removal.
- Dual-SIM changes.
- Airplane mode.
- Data subscription changes.
- Registered network changes.
- Permission denial.
- Unsupported LTE or 5G fields.
- No cellular service.

The app must not poll cellular APIs more frequently than needed. Callback events are preferred over aggressive polling.

## 26.7 Live internet speed monitoring

Live internet speed monitoring uses actual network transfers. It is not inferred from link speed, RSSI, Android network capability, or previously recorded tests.

At each active-test interval:

1. Check that a usable network is active.
2. Check whether the current transport is allowed by the user's configuration.
3. Check whether the network is metered.
4. Show or log a data-use warning according to the user's choice.
5. Run a real ping sequence if enabled.
6. Run a real download transfer if enabled.
7. Run a real upload transfer if enabled and the endpoint supports it.
8. Calculate each result from actual bytes and elapsed time.
9. Store the result and source.
10. Return to passive monitoring.

A speed cycle must be independent for download and upload:

```kotlin
data class ActiveSpeedCycleResult(
    val startedAt: Instant,
    val completedAt: Instant?,
    val download: MetricResult<Double>,
    val upload: MetricResult<Double>,
    val ping: MetricResult<Double>,
    val jitter: MetricResult<Double>,
    val packetLoss: MetricResult<Double>,
    val endpointId: String?,
    val networkTransport: NetworkTransport,
    val cancelled: Boolean
)
```

If download succeeds and upload fails:

- Keep the actual download result.
- Mark upload as failed or unavailable.
- Do not copy the download value into upload.
- Explain the upload failure.

If no upload transfer occurred, the upload result must be `UNAVAILABLE`, not zero and not an estimated value.

## 26.8 Active speed-test calculations

For every active transfer, use a monotonic elapsed-time source.

```text
downloadMbps = downloadedBytes × 8 / elapsedSeconds / 1,000,000
uploadMbps = uploadedBytes × 8 / elapsedSeconds / 1,000,000
```

The test must reject or label results as insufficient when:

- The transfer ended before the minimum sample size.
- The elapsed time is too short to produce a stable result.
- No bytes were successfully transferred.
- The response was cached or otherwise invalid for the configured endpoint.
- The network changed during the transfer.
- The request timed out.
- The user cancelled the test.

The endpoint configuration must support cache-busting and must be validated before production release. Endpoint failures must be represented as endpoint failures, not as zero-speed measurements.

## 26.9 Data-use and battery protection

The active speed monitor can consume significant mobile data and battery. HAN must protect the user without hiding what the app is doing.

Required controls:

- Separate enablement for passive and active monitoring.
- Separate download and upload toggles.
- `Wi-Fi only` option for active tests.
- `Allow mobile data` option that is off by default.
- `Allow metered network` option that is off by default.
- Data-use notice before the first active monitor session.
- Current cycle indicator while transfers are running.
- Stop or pause control always visible during a transfer.
- Battery-aware pause when the configured low-battery threshold is reached.
- Optional pause when the screen is off.
- No hidden background upload or download loop.

If the app is intended to monitor while the screen is off in a future release, use an explicitly user-started foreground service with a persistent notification and the required Android service permissions. Do not start a background service silently.

## 26.10 Live snapshot model

Live observations are separate from saved historical measurements until the user chooses to save them.

```kotlin
data class LiveNetworkSnapshot(
    val capturedAt: Instant,
    val monitoringState: MonitoringState,
    val network: NetworkSnapshot,
    val wifi: WifiMetrics,
    val cellular: CellularMetrics,
    val internet: InternetMetrics,
    val diagnostics: DiagnosticsResult?,
    val isPassiveObservation: Boolean,
    val activeTestId: String?
)

data class LiveMeasurementPoint(
    val timestamp: Instant,
    val wifiRssiDbm: Int?,
    val cellularSignalDbm: Int?,
    val lteRsrpDbm: Int?,
    val nrSsRsrpDbm: Int?,
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val pingMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double?,
    val source: LivePointSource
)

enum class LivePointSource {
    PASSIVE_ANDROID_OBSERVATION,
    ACTIVE_SPEED_TEST,
    MIXED,
    FAILED_ATTEMPT
}
```

The chart must not draw a failed attempt as a zero. It may display a gap or a visible failed marker with an explanation.

## 26.11 Live dashboard behavior

The live dashboard must display:

- Current transport and connection status.
- Monitoring state.
- Live Wi-Fi RSSI when available.
- Live cellular signal when applicable.
- Technology-specific LTE and 5G values when available.
- Latest actual download result.
- Latest actual upload result.
- Ping and jitter from the latest completed active test.
- Packet loss from the latest reliable test sequence.
- A live chart for recent signal observations.
- A separate chart for active speed-test results.
- Last successful update timestamp for each metric group.
- A `Stale` label when the last value is older than the configured freshness threshold.
- Source labels such as `Android Wi-Fi API`, `Telephony API`, or `Active HTTP test`.

Do not present all cards as if they were updated at the same time. Wi-Fi signal may update every few seconds while active speed results update only after a transfer completes. Each card must show its own timestamp or a clearly grouped timestamp for the same observation.

### Dashboard controls

Provide the following controls:

- `Start Live Monitoring`.
- `Pause Monitoring`.
- `Resume Monitoring`.
- `Stop Monitoring`.
- `Refresh Now`.
- `Save Current Measurement`.
- `Configure intervals`.
- `View data-use settings`.

`Refresh Now` performs one immediate passive refresh and does not silently start an active speed test. A separate action must start an active speed cycle.

## 26.12 Monitoring freshness

Define freshness per metric group:

```kotlin
data class FreshnessPolicy(
    val passiveSignalMaxAgeSeconds: Long = 15,
    val activeSpeedMaxAgeSeconds: Long = 300,
    val diagnosticsMaxAgeSeconds: Long = 300
)
```

When data exceeds its freshness limit:

- Keep the last actual value visible.
- Show the timestamp.
- Add a `Stale` label.
- Do not update the timestamp until a new observation succeeds.
- Do not replace the stale value with a current-looking placeholder.

## 26.13 Save-current-measurement behavior

When the user selects `Save Current Measurement`:

1. Read the current live snapshot.
2. Verify that the snapshot contains at least one actual observation.
3. Let the user select an existing place or create a new named place.
4. Preserve the snapshot's original timestamp.
5. Preserve each metric's source, status, and availability metadata.
6. Append a new `Measurement` record.
7. Never overwrite a prior record.
8. Show which metric groups were passive observations and which came from active tests.

If the current snapshot contains only unavailable values, disable the save action or explain that there is no actual measurement to save. Do not save a fabricated empty result as a successful test.

## 26.14 Web monitoring behavior

If a web application is implemented, it must use only genuine browser-supported information.

Allowed browser information may include:

- Online or offline state.
- Browser Network Information API values where supported.
- Fetch-based latency or transfer tests against configured HTTPS endpoints.
- Actual download and upload tests only when the browser and endpoint support them.

The browser must not display:

- Android Wi-Fi RSSI.
- Android SSID or BSSID.
- LTE RSRP, RSRQ, or SINR.
- 5G NR metrics.
- Simulated replacements for those fields.

Browser UI text must say `Unavailable in browser` for native-only metrics. Web active tests must show the endpoint, transfer direction, timestamp, and data-use implication. Browser monitoring must stop when the page is hidden unless the user explicitly starts a supported page-lifetime monitoring mode.

## 26.15 Additional real-time acceptance criteria

The production application must also satisfy all of the following:

1. Passive Wi-Fi monitoring updates from actual Android observations.
2. Passive cellular monitoring updates from actual Android callbacks or supported API reads.
3. Network transport changes are reflected without requiring an app restart.
4. Permission denial produces a permission state instead of a fake metric.
5. Unsupported LTE and 5G fields remain unavailable rather than being inferred.
6. Live monitoring exposes start, pause, resume, stop, and refresh controls.
7. Active download speed is calculated from actual transferred bytes and elapsed time.
8. Active upload speed is calculated independently from an actual upload transfer.
9. The app never reports upload speed when no upload test occurred.
10. Active monitoring has configurable intervals and test durations.
11. The app warns before active tests can consume mobile data.
12. Active tests can be cancelled and their requests are terminated.
13. Failed tests produce a failure or unavailable state, not zero or random values.
14. The dashboard shows metric-specific last-updated timestamps.
15. Live charts contain actual observations only and visibly represent failed attempts.
16. Battery and data-use safeguards pause or restrict active monitoring according to user settings.
17. Saving a live observation creates a new historical record with its actual timestamp.
18. Saving a later observation never overwrites an earlier place measurement.
19. Web builds clearly separate browser-supported monitoring from Android-only metrics.
20. No production dashboard card contains hardcoded demo measurements.
