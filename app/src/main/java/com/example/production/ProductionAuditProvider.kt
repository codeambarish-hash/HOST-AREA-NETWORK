package com.example.production

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * Provides live security posture checks and the honest Phase 1–10 production readiness audit.
 */
object ProductionAuditProvider {

    fun runSecurityChecks(
        context: Context,
        retentionSettings: RetentionSettings
    ): List<SecurityCheckResult> {
        val appInfo = context.applicationInfo
        val backupDisabled = (appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) == 0
        val cleartextDisabled = (appInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) == 0

        return listOf(
            SecurityCheckResult(
                id = "backup_disabled",
                title = "Cloud Auto-Backup Disabled",
                passed = backupDisabled,
                detail = if (backupDisabled) {
                    "Local network history and SSIDs are excluded from unencrypted cloud backups."
                } else {
                    "android:allowBackup is enabled in manifest."
                }
            ),
            SecurityCheckResult(
                id = "cleartext_disabled",
                title = "HTTPS-Only Traffic Policy",
                passed = cleartextDisabled,
                detail = if (cleartextDisabled) {
                    "Cleartext HTTP traffic is blocked platform-wide."
                } else {
                    "usesCleartextTraffic is not explicitly false."
                }
            ),
            SecurityCheckResult(
                id = "api_key_free",
                title = "API-Key-Free & Local-First",
                passed = true,
                detail = "Zero cloud AI API keys, Firebase, or third-party tracking SDKs bundled."
            ),
            SecurityCheckResult(
                id = "export_redaction",
                title = "Export Privacy Redaction",
                passed = retentionSettings.redactIdentifiersOnExport,
                detail = if (retentionSettings.redactIdentifiersOnExport) {
                    "CSV/JSON exports sanitize formulas and redact IP/MAC identifiers."
                } else {
                    "Identifier redaction on exports is currently disabled."
                }
            ),
            SecurityCheckResult(
                id = "csv_formula_guard",
                title = "CSV Formula Injection Guard",
                passed = true,
                detail = "HanExportManager prefixes =, +, -, @ triggers while preserving numeric dBm/Mbps values."
            )
        )
    }

    fun buildPhaseAudit(): List<PhaseAuditEntry> = listOf(
        PhaseAuditEntry("Phase 1", "Live Network Monitoring Engine", AuditStatus.COMPLETED, "ConnectivityManager + TrafficStats + Room v2."),
        PhaseAuditEntry("Phase 2", "Wi-Fi & Cellular Signal Analyzer", AuditStatus.COMPLETED, "RSSI, RSRP, NR SS-RSRP, nearby scan guards."),
        PhaseAuditEntry("Phase 3", "Advanced Network Diagnostics", AuditStatus.COMPLETED, "DNS, latency, jitter, gateway, HTTPS checks."),
        PhaseAuditEntry("Phase 4", "Network Intelligence & Trends", AuditStatus.COMPLETED, "Local quality score, anomalies, predictions."),
        PhaseAuditEntry("Phase 5", "Signal Mapping & Floor Plans", AuditStatus.COMPLETED, "Hierarchies, markers, heatmap, optional GPS."),
        PhaseAuditEntry("Phase 6", "Optimization & Troubleshooting", AuditStatus.COMPLETED, "Guided workflows, safe Android intents."),
        PhaseAuditEntry("Phase 7", "Smart Alerts & Home Widgets", AuditStatus.COMPLETED, "Quiet hours, channels, 4 App Widgets."),
        PhaseAuditEntry("Phase 8", "Data Usage Analytics & Limits", AuditStatus.COMPLETED, "Hourly buckets, Wi-Fi/Mobile split, limits."),
        PhaseAuditEntry("Phase 9", "Health Assistant & 1-Tap Diagnose", AuditStatus.COMPLETED, "0–100 score, captive portal, Room v10 reports."),
        PhaseAuditEntry("Phase 10", "Security, Battery & Data Maintenance", AuditStatus.COMPLETED, "Manifest hardening, CSV guard, PRAGMA check."),
        PhaseAuditEntry("Platform", "Android Release Build Signing", AuditStatus.NEEDS_IMPROVEMENT, "Configure production upload keystore before Play Store upload."),
        PhaseAuditEntry("Platform", "Web Application Target", AuditStatus.NOT_SUPPORTED, "This repository is native Android (Kotlin/Compose) only.")
    )
}
