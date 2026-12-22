package com.example.production

/**
 * Phase 10 security & input validation utilities.
 *
 * - Guards against malformed/oversized JSON backup imports.
 * - Neutralizes CSV spreadsheet formula injection while keeping real negative numbers intact.
 * - Validates hostnames/IPs before issuing diagnostic probes.
 * - Redacts potentially sensitive network identifiers (SSID, BSSID, local IPs) when requested.
 */
object SecurityInputValidator {

    const val MAX_IMPORT_BYTES = 10 * 1024 * 1024 // 10 MB

    private val SAFE_HOST_REGEX = Regex("^[a-zA-Z0-9._:\\-]{1,253}$")
    private val NUMERIC_VALUE_REGEX = Regex("^-?\\d+(\\.\\d+)?$")
    private val IPV4_REGEX = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
    private val MAC_REGEX = Regex("(?i)\\b(?:[0-9a-f]{2}:){5}[0-9a-f]{2}\\b")

    /**
     * Returns a validated trimmed hostname/IP string or null if invalid or unsafe.
     */
    fun validateHostOrIp(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 253) return null
        if (trimmed.contains("..") || trimmed.startsWith("-")) return null
        if (!SAFE_HOST_REGEX.matches(trimmed)) return null
        return trimmed
    }

    /**
     * Guards backup import payloads against oversized inputs and blank strings.
     */
    fun validateImportPayloadSize(rawJson: String): Result<String> {
        val bytes = rawJson.toByteArray(Charsets.UTF_8).size
        return when {
            rawJson.isBlank() -> Result.failure(IllegalArgumentException("Import payload is empty."))
            bytes > MAX_IMPORT_BYTES -> Result.failure(IllegalArgumentException("Backup exceeds 10 MB safety limit."))
            else -> Result.success(rawJson)
        }
    }

    /**
     * Escapes CSV cell values and prefixes formula-injection triggers (=, +, -, @, tab, CR)
     * with a single quote unless the value is a valid plain number (e.g. "-65", "-12.5").
     */
    fun sanitizeCsvCell(value: String): String {
        val clean = if (value.isNotEmpty()) {
            val first = value[0]
            val isFormulaTrigger = first == '=' || first == '+' || first == '-' ||
                first == '@' || first == '\t' || first == '\r'
            if (isFormulaTrigger && !NUMERIC_VALUE_REGEX.matches(value)) {
                "'$value"
            } else {
                value
            }
        } else {
            value
        }
        val needsQuotes = clean.contains(',') || clean.contains('"') ||
            clean.contains('\n') || clean.contains('\r')
        return if (needsQuotes) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }

    /**
     * Redacts IPv4 addresses and MAC/BSSID identifiers from exported diagnostic summaries.
     */
    fun redactSensitiveText(text: String): String {
        return text
            .replace(MAC_REGEX, "[REDACTED-MAC]")
            .replace(IPV4_REGEX, "[REDACTED-IP]")
    }

    fun redactIdentifier(value: String?, redact: Boolean): String? {
        if (value.isNullOrBlank()) return value
        return if (redact) "[REDACTED]" else value
    }
}
