package com.example.data.telemetry

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Typed domain errors for network telemetry, speed testing, diagnostics, and local storage
 * (Spec Section 19).
 */
sealed interface HanError {
    data object NoActiveNetwork : HanError
    data class PermissionRequired(val permissionName: String) : HanError
    data class FeatureUnavailable(val featureName: String) : HanError
    data class Timeout(val phase: String) : HanError
    data class EndpointUnavailable(val endpointLabel: String, val detail: String? = null) : HanError
    data class TestInterrupted(val detail: String) : HanError
    data class ConnectionTooSlow(val detail: String) : HanError
    data object Cancelled : HanError
    data class InvalidData(val detail: String) : HanError
    data class StorageFailure(val detail: String) : HanError
    data class Unknown(val causeSummary: String) : HanError
}

class HanErrorException(
    val hanError: HanError,
    message: String = hanError.toUserVisibleError().explanation,
    cause: Throwable? = null
) : Exception(message, cause)

data class UserVisibleError(
    val title: String,
    val explanation: String,
    val nextAction: String,
    val technicalDetails: String? = null
)

fun HanError.toUserVisibleError(): UserVisibleError = when (this) {
    HanError.NoActiveNetwork -> UserVisibleError(
        title = "No Active Network",
        explanation = "Your device is currently offline or has no internet-capable transport.",
        nextAction = "Connect to Wi-Fi or mobile data, then retry the test.",
        technicalDetails = "ErrorType: NoActiveNetwork"
    )
    is HanError.PermissionRequired -> UserVisibleError(
        title = "Permission Required",
        explanation = "Android requires $permissionName permission to read this hardware telemetry.",
        nextAction = "Grant the permission when prompted or continue with available metrics.",
        technicalDetails = "ErrorType: PermissionRequired($permissionName)"
    )
    is HanError.FeatureUnavailable -> UserVisibleError(
        title = "Metric Unavailable",
        explanation = "$featureName is not exposed by this device or Android version.",
        nextAction = "Continue using the remaining available telemetry fields.",
        technicalDetails = "ErrorType: FeatureUnavailable($featureName)"
    )
    is HanError.Timeout -> UserVisibleError(
        title = "Connection Timed Out",
        explanation = "The network did not respond in time during the $phase phase.",
        nextAction = "Check signal strength, move closer to the access point, or retry.",
        technicalDetails = "ErrorType: Timeout(phase=$phase)"
    )
    is HanError.EndpointUnavailable -> UserVisibleError(
        title = "Speed Test Unavailable",
        explanation = "Could not reach $endpointLabel to complete throughput measurement.",
        nextAction = "Verify internet access, check VPN/firewall settings, and try again.",
        technicalDetails = sanitizeTechnicalDetail("Endpoint=$endpointLabel ${detail.orEmpty()}")
    )
    is HanError.TestInterrupted -> UserVisibleError(
        title = "Test Interrupted",
        explanation = detail,
        nextAction = "Wait for a stable connection and retry."
    )
    is HanError.ConnectionTooSlow -> UserVisibleError(
        title = "Connection Too Slow",
        explanation = detail,
        nextAction = "Move closer to your router or switch to a stronger connection."
    )
    HanError.Cancelled -> UserVisibleError(
        title = "Measurement Cancelled",
        explanation = "The active test was stopped before completion.",
        nextAction = "Start a new test whenever you are ready."
    )
    is HanError.InvalidData -> UserVisibleError(
        title = "Invalid Data Format",
        explanation = "The selected file or input could not be validated.",
        nextAction = "Select a valid HAN JSON export file and retry.",
        technicalDetails = sanitizeTechnicalDetail(detail)
    )
    is HanError.StorageFailure -> UserVisibleError(
        title = "Local Storage Error",
        explanation = "HAN could not save data to local app storage.",
        nextAction = "Ensure sufficient device storage space is free and retry.",
        technicalDetails = sanitizeTechnicalDetail(detail)
    )
    is HanError.Unknown -> UserVisibleError(
        title = "Measurement Failed",
        explanation = "An unexpected network or system error interrupted this operation.",
        nextAction = "Retry the measurement or check Diagnostics for connectivity issues.",
        technicalDetails = sanitizeTechnicalDetail(causeSummary)
    )
}

fun Throwable.toHanError(defaultPhase: String = "measurement"): HanError = when (this) {
    is HanErrorException -> hanError
    is SocketTimeoutException -> HanError.Timeout(defaultPhase)
    is UnknownHostException -> HanError.NoActiveNetwork
    is SSLException -> HanError.EndpointUnavailable(
        endpointLabel = "HTTPS test endpoint",
        detail = "TLS handshake failed (${this.javaClass.simpleName})"
    )
    else -> HanError.Unknown("${this.javaClass.simpleName}: ${this.message?.take(120) ?: "unknown"}")
}

private fun sanitizeTechnicalDetail(raw: String): String {
    return raw.trim()
        .replace(Regex("[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}"), "[redacted-mac]")
        .take(180)
        .ifBlank { "No additional details" }
}
