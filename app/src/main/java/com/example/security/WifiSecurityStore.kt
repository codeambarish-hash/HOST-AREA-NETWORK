package com.example.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local-only persistent store for Phase 13 / 13.1 Wi-Fi security settings,
 * privacy-conscious network baselines & user classifications, bounded event history,
 * and alert cooldowns.
 *
 * Privacy guarantee: never stores Wi-Fi passwords, never captures traffic,
 * and never uploads network data off-device.
 */
class WifiSecurityStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): WifiSecuritySettings {
        return WifiSecuritySettings(
            monitoringEnabled = prefs.getBoolean(KEY_MONITORING_ENABLED, true),
            threatAlertsEnabled = prefs.getBoolean(KEY_THREAT_ALERTS_ENABLED, true),
            automaticProtectionEnabled = prefs.getBoolean(KEY_AUTO_PROTECTION_ENABLED, false),
            riskThreshold = prefs.getInt(KEY_RISK_THRESHOLD, WifiSecuritySettings.DEFAULT_RISK_THRESHOLD)
                .coerceIn(21, 95),
            cooldownMinutes = prefs.getInt(KEY_COOLDOWN_MINUTES, WifiSecuritySettings.DEFAULT_COOLDOWN_MINUTES)
                .coerceIn(1, 60),
            quietAlertsWhenTrusted = prefs.getBoolean(KEY_QUIET_TRUSTED, true)
        )
    }

    fun saveSettings(settings: WifiSecuritySettings) {
        prefs.edit()
            .putBoolean(KEY_MONITORING_ENABLED, settings.monitoringEnabled)
            .putBoolean(KEY_THREAT_ALERTS_ENABLED, settings.threatAlertsEnabled)
            .putBoolean(KEY_AUTO_PROTECTION_ENABLED, settings.automaticProtectionEnabled)
            .putInt(KEY_RISK_THRESHOLD, settings.riskThreshold.coerceIn(21, 95))
            .putInt(KEY_COOLDOWN_MINUTES, settings.cooldownMinutes.coerceIn(1, 60))
            .putBoolean(KEY_QUIET_TRUSTED, settings.quietAlertsWhenTrusted)
            .apply()
    }

    fun loadBaselines(): Map<String, WifiNetworkBaseline> {
        val raw = prefs.getString(KEY_BASELINES_JSON, null) ?: return emptyMap()
        val result = linkedMapOf<String, WifiNetworkBaseline>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val key = obj.optString("networkKey").takeIf { it.isNotBlank() } ?: continue
                val trust = runCatching {
                    WifiTrustLevel.valueOf(obj.optString("trustLevel", WifiTrustLevel.UNKNOWN.name))
                }.getOrDefault(WifiTrustLevel.UNKNOWN)
                val networkType = if (obj.has("networkType")) {
                    runCatching {
                        WifiNetworkType.valueOf(obj.optString("networkType", WifiNetworkType.UNKNOWN.name))
                    }.getOrDefault(trust.toNetworkType())
                } else {
                    trust.toNetworkType()
                }
                val isUserClassified = obj.optBoolean(
                    "isUserClassified",
                    networkType != WifiNetworkType.UNKNOWN
                )
                val lastRiskLevel = runCatching {
                    WifiRiskLevel.valueOf(obj.optString("lastRiskLevel", WifiRiskLevel.UNKNOWN.name))
                }.getOrDefault(WifiRiskLevel.UNKNOWN)
                val lastRiskScore = if (obj.has("lastRiskScore") && !obj.isNull("lastRiskScore")) {
                    obj.optInt("lastRiskScore")
                } else {
                    null
                }
                result[key] = WifiNetworkBaseline(
                    networkKey = key,
                    displayName = obj.optString("displayName", "Wi-Fi Network"),
                    trustLevel = trust,
                    networkType = networkType,
                    isUserClassified = isUserClassified,
                    knownGateways = obj.optJSONArray("knownGateways").toStringSet(),
                    knownDnsServers = obj.optJSONArray("knownDnsServers").toStringSet(),
                    knownSecurityTypes = obj.optJSONArray("knownSecurityTypes").toStringSet(),
                    knownBssids = obj.optJSONArray("knownBssids").toStringSet(),
                    lastSeenMillis = obj.optLong("lastSeenMillis", 0L),
                    lastRiskScore = lastRiskScore,
                    lastRiskLevel = lastRiskLevel
                )
            }
        }.onFailure {
            Log.w(TAG, "Failed to parse stored Wi-Fi baselines", it)
        }
        return result
    }

    fun getBaseline(networkKey: String): WifiNetworkBaseline? = loadBaselines()[networkKey]

    /**
     * Records observed metadata for a network without auto-trusting it.
     * Never overrides an explicit user classification.
     */
    fun recordObservation(
        networkKey: String,
        displayName: String,
        gateway: String?,
        dnsServers: List<String>,
        securityType: String?,
        bssid: String?,
        nowMillis: Long = System.currentTimeMillis(),
        riskScore: Int? = null,
        riskLevel: WifiRiskLevel? = null
    ): WifiNetworkBaseline {
        val all = loadBaselines().toMutableMap()
        val existing = all[networkKey]
        val updated = WifiNetworkBaseline(
            networkKey = networkKey,
            displayName = displayName.ifBlank { existing?.displayName ?: "Wi-Fi Network" },
            trustLevel = existing?.trustLevel ?: WifiTrustLevel.UNKNOWN,
            networkType = existing?.networkType ?: WifiNetworkType.UNKNOWN,
            isUserClassified = existing?.isUserClassified ?: false,
            knownGateways = ((existing?.knownGateways ?: emptySet()) + listOfNotNull(gateway?.takeIf { it.isNotBlank() }))
                .takeLastSet(MAX_VALUES_PER_NETWORK),
            knownDnsServers = ((existing?.knownDnsServers ?: emptySet()) + dnsServers.filter { it.isNotBlank() })
                .takeLastSet(MAX_VALUES_PER_NETWORK),
            knownSecurityTypes = ((existing?.knownSecurityTypes ?: emptySet()) + listOfNotNull(securityType?.takeIf { it.isNotBlank() }))
                .takeLastSet(MAX_VALUES_PER_NETWORK),
            knownBssids = ((existing?.knownBssids ?: emptySet()) + listOfNotNull(bssid?.takeIf { it.isNotBlank() }))
                .takeLastSet(MAX_VALUES_PER_NETWORK),
            lastSeenMillis = nowMillis,
            lastRiskScore = riskScore ?: existing?.lastRiskScore,
            lastRiskLevel = riskLevel ?: existing?.lastRiskLevel ?: WifiRiskLevel.UNKNOWN
        )
        all[networkKey] = updated
        saveBaselines(all)
        return updated
    }

    fun setNetworkClassification(
        networkKey: String,
        displayName: String,
        networkType: WifiNetworkType
    ) {
        val all = loadBaselines().toMutableMap()
        val existing = all[networkKey]
        val trust = when (networkType) {
            WifiNetworkType.TRUSTED_PERSONAL -> WifiTrustLevel.TRUSTED
            WifiNetworkType.PUBLIC -> WifiTrustLevel.PUBLIC
            WifiNetworkType.UNKNOWN -> WifiTrustLevel.UNKNOWN
        }
        all[networkKey] = (existing ?: WifiNetworkBaseline(networkKey = networkKey, displayName = displayName))
            .copy(
                displayName = displayName.ifBlank { existing?.displayName ?: "Wi-Fi Network" },
                trustLevel = trust,
                networkType = networkType,
                isUserClassified = true,
                lastSeenMillis = System.currentTimeMillis()
            )
        saveBaselines(all)
    }

    fun setTrustLevel(networkKey: String, displayName: String, trustLevel: WifiTrustLevel) {
        setNetworkClassification(networkKey, displayName, trustLevel.toNetworkType())
    }

    private fun saveBaselines(baselines: Map<String, WifiNetworkBaseline>) {
        val trimmed = baselines.values
            .sortedByDescending { it.lastSeenMillis }
            .take(MAX_NETWORK_BASELINES)
        val array = JSONArray()
        for (item in trimmed) {
            array.put(
                JSONObject().apply {
                    put("networkKey", item.networkKey)
                    put("displayName", item.displayName)
                    put("trustLevel", item.trustLevel.name)
                    put("networkType", item.networkType.name)
                    put("isUserClassified", item.isUserClassified)
                    put("knownGateways", JSONArray(item.knownGateways.toList()))
                    put("knownDnsServers", JSONArray(item.knownDnsServers.toList()))
                    put("knownSecurityTypes", JSONArray(item.knownSecurityTypes.toList()))
                    put("knownBssids", JSONArray(item.knownBssids.toList()))
                    put("lastSeenMillis", item.lastSeenMillis)
                    if (item.lastRiskScore != null) {
                        put("lastRiskScore", item.lastRiskScore)
                    } else {
                        put("lastRiskScore", JSONObject.NULL)
                    }
                    put("lastRiskLevel", item.lastRiskLevel.name)
                }
            )
        }
        prefs.edit().putString(KEY_BASELINES_JSON, array.toString()).apply()
    }

    fun removeBaseline(networkKey: String) {
        val all = loadBaselines().toMutableMap()
        if (all.remove(networkKey) != null) {
            saveBaselines(all)
        }
    }

    fun loadHistory(): List<WifiSecurityEvent> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
        val events = mutableListOf<WifiSecurityEvent>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val level = runCatching {
                    WifiRiskLevel.valueOf(obj.optString("riskLevel", WifiRiskLevel.UNKNOWN.name))
                }.getOrDefault(WifiRiskLevel.UNKNOWN)
                val score = if (obj.has("riskScore") && !obj.isNull("riskScore")) obj.optInt("riskScore") else null
                events.add(
                    WifiSecurityEvent(
                        id = obj.optString("id", "$i"),
                        timestampMillis = obj.optLong("timestampMillis", 0L),
                        networkKey = obj.optString("networkKey", "unknown"),
                        networkDisplayName = obj.optString("networkDisplayName", "Unknown Wi-Fi"),
                        riskScore = score,
                        riskLevel = level,
                        conditionSummary = obj.optString("conditionSummary", ""),
                        protectiveAction = obj.optString("protectiveAction", "None"),
                        actionResult = obj.optString("actionResult", "Logged")
                    )
                )
            }
        }.onFailure {
            Log.w(TAG, "Failed to parse stored Wi-Fi security history", it)
        }
        return events.sortedByDescending { it.timestampMillis }
    }

    fun appendHistoryEvent(event: WifiSecurityEvent): List<WifiSecurityEvent> {
        val updated = (listOf(event) + loadHistory()).take(MAX_HISTORY_EVENTS)
        val array = JSONArray()
        for (item in updated) {
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("timestampMillis", item.timestampMillis)
                    put("networkKey", item.networkKey)
                    put("networkDisplayName", item.networkDisplayName)
                    if (item.riskScore != null) put("riskScore", item.riskScore) else put("riskScore", JSONObject.NULL)
                    put("riskLevel", item.riskLevel.name)
                    put("conditionSummary", item.conditionSummary)
                    put("protectiveAction", item.protectiveAction)
                    put("actionResult", item.actionResult)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY_JSON, array.toString()).apply()
        return updated
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY_JSON).apply()
    }

    /**
     * Intelligent alert cooldown keyed by network+condition fingerprint.
     * Always allows the very first notification for a fingerprint.
     */
    fun shouldNotifyWithCooldown(
        fingerprint: String,
        cooldownMinutes: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (fingerprint.isBlank()) return false
        val map = loadCooldownMap()
        val lastMillis = map[fingerprint]
        val windowMillis = cooldownMinutes.coerceIn(1, 60) * 60_000L
        if (lastMillis != null && nowMillis - lastMillis < windowMillis) return false
        map[fingerprint] = nowMillis
        saveCooldownMap(map, nowMillis)
        return true
    }

    fun resetCooldowns() {
        prefs.edit().remove(KEY_COOLDOWNS_JSON).apply()
    }

    private fun loadCooldownMap(): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_COOLDOWNS_JSON, null) ?: return mutableMapOf()
        val map = mutableMapOf<String, Long>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optLong(k, 0L)
            }
        }.onFailure {
            Log.w(TAG, "Failed to parse alert cooldown map", it)
        }
        return map
    }

    private fun saveCooldownMap(map: Map<String, Long>, nowMillis: Long) {
        val cutoff = nowMillis - (24L * 60L * 60L * 1000L)
        val obj = JSONObject()
        map.entries
            .filter { it.value >= cutoff }
            .sortedByDescending { it.value }
            .take(MAX_COOLDOWN_ENTRIES)
            .forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_COOLDOWNS_JSON, obj.toString()).apply()
    }

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        val set = linkedSetOf<String>()
        for (i in 0 until length()) {
            val v = optString(i)
            if (v.isNotBlank()) set.add(v)
        }
        return set
    }

    private fun Set<String>.takeLastSet(limit: Int): Set<String> {
        if (size <= limit) return this
        return toList().takeLast(limit).toSet()
    }

    companion object {
        private const val TAG = "WifiSecurityStore"
        private const val PREFS_NAME = "han_wifi_security_store"
        private const val KEY_MONITORING_ENABLED = "monitoring_enabled"
        private const val KEY_THREAT_ALERTS_ENABLED = "threat_alerts_enabled"
        private const val KEY_AUTO_PROTECTION_ENABLED = "auto_protection_enabled"
        private const val KEY_RISK_THRESHOLD = "risk_threshold"
        private const val KEY_COOLDOWN_MINUTES = "cooldown_minutes"
        private const val KEY_QUIET_TRUSTED = "quiet_alerts_when_trusted"
        private const val KEY_BASELINES_JSON = "network_baselines_json"
        private const val KEY_HISTORY_JSON = "security_history_json"
        private const val KEY_COOLDOWNS_JSON = "alert_cooldowns_json"
        private const val MAX_NETWORK_BASELINES = 60
        private const val MAX_VALUES_PER_NETWORK = 8
        private const val MAX_HISTORY_EVENTS = 200
        private const val MAX_COOLDOWN_ENTRIES = 60
    }
}
