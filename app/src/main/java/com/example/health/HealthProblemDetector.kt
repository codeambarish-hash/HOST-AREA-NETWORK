package com.example.health

import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.NetworkSnapshot
import java.util.Locale

/**
 * Rule-based local problem detector and contextual recommendation generator.
 * Never reports issues that cannot be verified from real device readings.
 */
object HealthProblemDetector {

    data class DetectionOutput(
        val issues: List<DetectedHealthIssue>,
        val recommendations: List<ContextualRecommendation>
    )

    fun detect(
        snapshot: NetworkSnapshot,
        inputs: HealthEvaluationInputs,
        stability: StabilityAnalysisReport
    ): DetectionOutput {
        val issues = mutableListOf<DetectedHealthIssue>()
        val recommendations = mutableListOf<ContextualRecommendation>()

        // 1. Captive portal / restricted connectivity
        if (snapshot.isCaptivePortal) {
            issues += DetectedHealthIssue(
                id = "captive_portal",
                title = "Captive Portal Login Required",
                severity = HealthIssueSeverity.HIGH,
                detectedCondition = "Android reported NET_CAPABILITY_CAPTIVE_PORTAL on ${snapshot.activeTransport}.",
                possibleCause = "Public Wi-Fi, hotel, campus, or corporate hotspot requires browser sign-in or terms acceptance.",
                recommendedSolution = "Open your browser or tap the Wi-Fi notification to complete network sign-in.",
                diagnosticResult = "Restricted connectivity until authentication completes.",
                steps = listOf(
                    TroubleshootingStep(1, "Open sign-in page", "Tap the Wi-Fi sign-in prompt or open a browser.", "Login portal should appear."),
                    TroubleshootingStep(2, "Accept terms or sign in", "Complete the hotspot authentication.", "Wait 5–10 seconds for Android to validate."),
                    TroubleshootingStep(3, "Re-run Diagnose Network", "Return to HAN and tap Diagnose Network.", "Internet status should switch to Validated.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_captive_portal",
                title = "Check whether a captive portal requires login",
                actionSummary = "Complete hotspot login in your browser before running speed tests.",
                evidence = "Active network advertises captive portal capability.",
                priority = HealthIssueSeverity.HIGH
            )
        }

        // 2. Connected to Wi-Fi but no validated internet
        if (snapshot.wifiConnected && !snapshot.isValidated && !snapshot.isCaptivePortal) {
            issues += DetectedHealthIssue(
                id = "wifi_no_internet",
                title = "Connected to Wi-Fi Without Internet",
                severity = HealthIssueSeverity.CRITICAL,
                detectedCondition = "Wi-Fi is connected (${snapshot.wifiSsid ?: "Active Wi-Fi"}), but internet validation failed.",
                possibleCause = "Router WAN cable unplugged, ISP outage, stale DHCP lease, or upstream DNS failure.",
                recommendedSolution = "Check router internet light, restart the modem/router if needed, or switch temporarily to mobile data.",
                diagnosticResult = "Local link present; internet reachability not confirmed.",
                steps = listOf(
                    TroubleshootingStep(1, "Check router status", "Verify the router's Internet/WAN LED is solid green or white.", "Blinking red/amber indicates an upstream outage."),
                    TroubleshootingStep(2, "Toggle Wi-Fi", "Turn Wi-Fi off for 5 seconds and reconnect.", "Obtains a fresh DHCP address and routes."),
                    TroubleshootingStep(3, "Restart router if necessary", "Power-cycle modem/router for 30 seconds.", "Reconnect after lights stabilize."),
                    TroubleshootingStep(4, "Test mobile data fallback", "Temporarily disable Wi-Fi to confirm internet works over cellular.", "Confirms whether the issue is local to Wi-Fi.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_wifi_no_internet",
                title = "Restart the router or check your upstream connection",
                actionSummary = "Verify router WAN status, or switch to mobile data while Wi-Fi lacks internet.",
                evidence = "Wi-Fi transport active, NET_CAPABILITY_VALIDATED is false.",
                priority = HealthIssueSeverity.CRITICAL
            )
        }

        // 3. No active connection at all
        val hasAnyNetwork = snapshot.isOnline || snapshot.wifiConnected ||
            snapshot.transport.name == "CELLULAR" || snapshot.transport.name == "ETHERNET"
        if (!hasAnyNetwork) {
            issues += DetectedHealthIssue(
                id = "no_network",
                title = "No Active Network Connection",
                severity = HealthIssueSeverity.CRITICAL,
                detectedCondition = if (snapshot.isAirplaneModeOn) {
                    "Airplane mode is currently enabled."
                } else {
                    "Neither Wi-Fi, mobile data, nor Ethernet is connected."
                },
                possibleCause = "Airplane mode enabled, Wi-Fi turned off, out of coverage, or mobile data disabled.",
                recommendedSolution = if (snapshot.isAirplaneModeOn) {
                    "Disable Airplane mode to restore wireless radios."
                } else {
                    "Enable Wi-Fi or mobile data in Android Settings."
                },
                diagnosticResult = "Offline — active probes skipped.",
                steps = listOf(
                    TroubleshootingStep(1, "Check Airplane mode", "Ensure Airplane mode is turned off in Quick Settings.", "Wireless icons should become active."),
                    TroubleshootingStep(2, "Enable Wi-Fi or Mobile Data", "Connect to a known Wi-Fi network or enable mobile data.", "Wait for Android to report Connected."),
                    TroubleshootingStep(3, "Re-diagnose", "Tap Diagnose Network once connected.", "All reachable checks will execute.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_no_network",
                title = "Check your internet connection",
                actionSummary = "Enable Wi-Fi or mobile data and verify Airplane mode is off.",
                evidence = "No active network transport reported by ConnectivityManager.",
                priority = HealthIssueSeverity.CRITICAL
            )
        }

        // 4. Weak Wi-Fi signal (only when RSSI is actually measured)
        if (snapshot.wifiConnected && snapshot.wifiRssiDbm != null && snapshot.wifiRssiDbm <= -73) {
            val rssi = snapshot.wifiRssiDbm
            val sev = if (rssi <= -82) HealthIssueSeverity.HIGH else HealthIssueSeverity.MEDIUM
            issues += DetectedHealthIssue(
                id = "weak_wifi_signal",
                title = "Weak Wi-Fi Signal",
                severity = sev,
                detectedCondition = "Measured Wi-Fi RSSI is $rssi dBm (${snapshot.wifiBand ?: "active band"}).",
                possibleCause = "Distance from router, thick walls/metal obstructions, or crowded 2.4 GHz / 5 GHz channel.",
                recommendedSolution = "Move closer to the Wi-Fi router or switch bands if dual-band is available.",
                diagnosticResult = "Signal below recommended -70 dBm comfort threshold.",
                steps = listOf(
                    TroubleshootingStep(1, "Move closer to router", "Reduce distance and obstacles between your device and the access point.", "Check if RSSI rises above -67 dBm."),
                    TroubleshootingStep(2, "Avoid obstructions", "Keep clear of concrete walls, appliances, and metal shelving.", "Signal attenuation drops significantly with line of sight."),
                    TroubleshootingStep(3, "Try another Wi-Fi band", "2.4 GHz reaches farther through walls; 5 GHz gives higher speeds nearby.", "Compare stability after switching.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_weak_wifi",
                title = "Move closer to your Wi-Fi router",
                actionSummary = "Improve line of sight or test the 2.4 GHz band for better wall penetration.",
                evidence = "Measured RSSI is $rssi dBm (weak threshold: ≤ -73 dBm).",
                priority = sev
            )
        }

        // 5. No mobile network signal (strictly permission & hardware guarded)
        val cellularHardwareOk = snapshot.hasTelephonyHardware &&
            snapshot.cellularState != CellularRadioState.NO_TELEPHONY_HARDWARE &&
            snapshot.cellularState != CellularRadioState.NO_SIM &&
            snapshot.cellularState != CellularRadioState.PERMISSION_DENIED &&
            !snapshot.isAirplaneModeOn
        if (cellularHardwareOk && snapshot.isCellularOutOfService) {
            issues += DetectedHealthIssue(
                id = "no_mobile_signal",
                title = "No Mobile Network Signal",
                severity = if (snapshot.wifiConnected) HealthIssueSeverity.LOW else HealthIssueSeverity.HIGH,
                detectedCondition = "Cellular radio reports Out of Service (${snapshot.cellularServiceStateLabel}).",
                possibleCause = "Indoor dead zone, basement/elevator shielding, or temporary carrier tower outage.",
                recommendedSolution = "Move near a window or outdoors, or use Wi-Fi calling / Wi-Fi when available.",
                diagnosticResult = "Telephony service state reports no registered network.",
                steps = listOf(
                    TroubleshootingStep(1, "Move toward a window", "Check reception near an exterior wall or outdoors.", "Service state should switch to In Service."),
                    TroubleshootingStep(2, "Refresh radio registration", "Toggle Airplane mode on for 10 seconds, then off.", "Forces device to re-scan nearest cell towers."),
                    TroubleshootingStep(3, "Rely on Wi-Fi if indoors", "Keep Wi-Fi enabled where cellular coverage is weak.", "Avoids missed calls and dropped data.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_no_mobile_signal",
                title = "Move to an area with better mobile coverage",
                actionSummary = "Step closer to a window or use Wi-Fi while cellular is out of service.",
                evidence = "Cellular hardware and SIM are present, but service state is Out of Service.",
                priority = if (snapshot.wifiConnected) HealthIssueSeverity.LOW else HealthIssueSeverity.HIGH
            )
        }

        // 6. DNS resolution failure
        if (hasAnyNetwork && (inputs.dnsResolved == false || inputs.dnsProbeFailed)) {
            issues += DetectedHealthIssue(
                id = "dns_failure",
                title = "DNS Resolution Failed",
                severity = HealthIssueSeverity.HIGH,
                detectedCondition = "Active domain lookup failed while network transport is up.",
                possibleCause = "Unreachable DNS server, misconfigured Private DNS, VPN DNS leak/block, or captive portal.",
                recommendedSolution = "Check Private DNS or VPN settings and test an alternate DNS resolver.",
                diagnosticResult = "Hostname could not be resolved to an IP address.",
                steps = listOf(
                    TroubleshootingStep(1, "Compare DNS resolvers", "Open Diagnostics → DNS Test to compare system DNS vs 1.1.1.1 / 8.8.8.8.", "Identifies whether only the default resolver is failing."),
                    TroubleshootingStep(2, "Check Private DNS & VPN", "Temporarily pause VPN or set Private DNS to Automatic.", "Rules out custom resolver blocking."),
                    TroubleshootingStep(3, "Restart router DNS", "Reboot the router if all devices on Wi-Fi fail lookups.", "Clears stale router DNS cache.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_dns_failure",
                title = "Investigate DNS connectivity",
                actionSummary = "Compare alternate resolvers in Diagnostics and review Private DNS/VPN settings.",
                evidence = "DNS resolution probe failed on ${snapshot.activeTransport}.",
                priority = HealthIssueSeverity.HIGH
            )
        }

        // 7. High latency
        if (inputs.latencyMs != null && inputs.latencyMs >= 120.0) {
            val lat = inputs.latencyMs
            val sev = if (lat >= 220.0) HealthIssueSeverity.HIGH else HealthIssueSeverity.MEDIUM
            issues += DetectedHealthIssue(
                id = "high_latency",
                title = "High Network Latency",
                severity = sev,
                detectedCondition = "Average measured latency is ${String.format(Locale.US, "%.0f", lat)} ms.",
                possibleCause = "Network congestion, background downloads/uploads, distant server, or weak wireless signal.",
                recommendedSolution = "Pause large background transfers and switch to a less congested network or band.",
                diagnosticResult = "Round-trip time exceeds responsive 120 ms target.",
                steps = listOf(
                    TroubleshootingStep(1, "Check active traffic", "Check HAN's live monitor for heavy uploads or downloads.", "Saturated bandwidth drives latency spikes."),
                    TroubleshootingStep(2, "Switch Wi-Fi band or network", "Try 5 GHz Wi-Fi or compare mobile data latency.", "Identifies local congestion."),
                    TroubleshootingStep(3, "Re-test after 1 minute", "Tap Diagnose Network again.", "Determines if spike was transient.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_high_latency",
                title = "Check for network congestion or switch to a calmer network",
                actionSummary = "Pause heavy downloads/uploads or move closer to the access point to lower RTT.",
                evidence = "Measured average latency is ${String.format(Locale.US, "%.0f", lat)} ms.",
                priority = sev
            )
        }

        // 8. Unstable connectivity / frequent disconnections (from real Room events)
        if (stability.interruptionCount >= 3 || (stability.stabilityPercent != null && stability.stabilityPercent < 80.0)) {
            val drops = stability.interruptionCount
            val pctText = stability.stabilityPercent?.let { "${String.format(Locale.US, "%.0f", it)}%" } ?: "low"
            issues += DetectedHealthIssue(
                id = "unstable_connectivity",
                title = "Unstable Connectivity & Frequent Disconnections",
                severity = if (drops >= 5) HealthIssueSeverity.HIGH else HealthIssueSeverity.MEDIUM,
                detectedCondition = "$drops connection interruption(s) recorded (${stability.windowLabel}); stability $pctText.",
                possibleCause = "Edge-of-range Wi-Fi switching, router instability, or fluctuating cellular coverage.",
                recommendedSolution = "Switch to a more stable network, disable aggressive auto-switching if needed, or restart the router.",
                diagnosticResult = "History shows repeated loss and recovery events.",
                steps = listOf(
                    TroubleshootingStep(1, "Check Stability tab", "Review interruption count and recovery pattern.", "Confirms whether drops occur on Wi-Fi or mobile."),
                    TroubleshootingStep(2, "Switch to a more stable network", "Prefer strong Wi-Fi or reliable cellular over a borderline signal.", "Prevents repeated handoff loops."),
                    TroubleshootingStep(3, "Restart router if on Wi-Fi", "Power-cycle the router if disconnects affect multiple devices.", "Resolves unstable AP radios.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_unstable",
                title = "Switch to a more stable network",
                actionSummary = "Use a consistent Wi-Fi band or cellular connection while interruptions remain frequent.",
                evidence = "$drops interruption(s) detected in ${stability.windowLabel} (stability $pctText).",
                priority = if (drops >= 5) HealthIssueSeverity.HIGH else HealthIssueSeverity.MEDIUM
            )
        }

        // 9. Slow download speed (only when a real speed test exists)
        if (inputs.downloadMbps != null && inputs.downloadMbps < 5.0) {
            issues += DetectedHealthIssue(
                id = "slow_download",
                title = "Slow Download Speed",
                severity = HealthIssueSeverity.MEDIUM,
                detectedCondition = "Recent speed test measured ${String.format(Locale.US, "%.1f", inputs.downloadMbps)} Mbps download.",
                possibleCause = "ISP throttling, shared bandwidth, weak signal, or congested Wi-Fi channel.",
                recommendedSolution = "Test closer to the router, pause competing streams, or compare on mobile data.",
                diagnosticResult = "Download throughput is below 5 Mbps.",
                steps = listOf(
                    TroubleshootingStep(1, "Check Wi-Fi signal", "Verify signal strength is stronger than -67 dBm.", "Weak links drastically cap download rate."),
                    TroubleshootingStep(2, "Check competing devices", "Pause video streams, cloud backups, or game updates.", "Frees shared router bandwidth."),
                    TroubleshootingStep(3, "Run a fresh Speed Test", "Verify whether the slowdown persists.", "Distinguishes a brief dip from a sustained cap.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_slow_download",
                title = "Improve download throughput",
                actionSummary = "Pause competing transfers and verify signal strength or switch to 5 GHz Wi-Fi.",
                evidence = "Latest completed download test: ${String.format(Locale.US, "%.1f", inputs.downloadMbps)} Mbps.",
                priority = HealthIssueSeverity.MEDIUM
            )
        }

        // 10. Slow upload speed (only when a real speed test exists)
        if (inputs.uploadMbps != null && inputs.uploadMbps < 1.5) {
            issues += DetectedHealthIssue(
                id = "slow_upload",
                title = "Slow Upload Speed",
                severity = HealthIssueSeverity.LOW,
                detectedCondition = "Recent speed test measured ${String.format(Locale.US, "%.1f", inputs.uploadMbps)} Mbps upload.",
                possibleCause = "Asymmetric ISP plan, cloud backup saturation, or weak transmit signal.",
                recommendedSolution = "Pause active photo/video backups and check signal strength before video calls.",
                diagnosticResult = "Upload throughput is below 1.5 Mbps.",
                steps = listOf(
                    TroubleshootingStep(1, "Pause cloud uploads", "Check if backups or attachments are running.", "Upload saturation immediately hurts calls and browsing."),
                    TroubleshootingStep(2, "Move closer to access point", "Transmit power from phones is lower than routers.", "Better proximity improves upload rates first."),
                    TroubleshootingStep(3, "Compare cellular upload", "Test mobile data if urgent video upload is needed.", "Often provides higher uplink speeds.")
                )
            )
            recommendations += ContextualRecommendation(
                id = "rec_slow_upload",
                title = "Check background uploads",
                actionSummary = "Pause photo/cloud backups before video calls or large uploads.",
                evidence = "Latest completed upload test: ${String.format(Locale.US, "%.1f", inputs.uploadMbps)} Mbps.",
                priority = HealthIssueSeverity.LOW
            )
        }

        // Healthy fallback recommendation when zero issues are detected and online.
        if (issues.isEmpty() && hasAnyNetwork && snapshot.isValidated) {
            recommendations += ContextualRecommendation(
                id = "rec_healthy",
                title = "Connection looks healthy",
                actionSummary = "No immediate changes needed. Run Diagnose Network periodically to keep a baseline.",
                evidence = "Internet validated with no verified problems on ${snapshot.activeTransport}.",
                priority = HealthIssueSeverity.INFO
            )
        }

        return DetectionOutput(
            issues = issues.sortedBy { it.severity.rank },
            recommendations = recommendations.sortedBy { it.priority.rank }
        )
    }
}
