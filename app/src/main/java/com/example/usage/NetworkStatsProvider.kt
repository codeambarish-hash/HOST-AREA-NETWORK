package com.example.usage

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * Optional Android NetworkStatsManager integration.
 *
 * - Exact device-wide Wi-Fi / Mobile totals via querySummaryForDevice when Usage Access is granted.
 * - Optional per-application breakdown via querySummary when Usage Access is granted.
 * - Fails gracefully with PERMISSION_REQUIRED or UNSUPPORTED when denied or restricted by the OEM/OS.
 */
class NetworkStatsProvider(private val context: Context) {

    private val appContext = context.applicationContext
    private val networkStatsManager =
        appContext.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager

    @Suppress("DEPRECATION")
    fun hasUsageAccessPermission(): Boolean {
        return runCatching {
            val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return@runCatching false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    appContext.packageName
                )
            } else {
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    appContext.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun openUsageAccessSettings(): Boolean {
        return runCatching {
            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Queries exact device-level Wi-Fi or Mobile byte totals for [startMillis, endMillis].
     * Returns null when Usage Access is denied, unsupported, or the API throws SecurityException.
     */
    @Suppress("DEPRECATION")
    fun queryDeviceTotals(
        networkType: String,
        startMillis: Long,
        endMillis: Long
    ): UsageTotals? {
        val manager = networkStatsManager ?: return null
        if (!hasUsageAccessPermission()) return null
        val transportType = when (networkType) {
            UsageNetworkTypes.WIFI -> ConnectivityManager.TYPE_WIFI
            UsageNetworkTypes.MOBILE -> ConnectivityManager.TYPE_MOBILE
            else -> return null
        }
        return runCatching {
            val bucket = manager.querySummaryForDevice(transportType, null, startMillis, endMillis)
            UsageTotals(
                rxBytes = bucket.rxBytes.coerceAtLeast(0L),
                txBytes = bucket.txBytes.coerceAtLeast(0L),
                isApproximate = false,
                hasData = bucket.rxBytes > 0L || bucket.txBytes > 0L
            )
        }.getOrNull()
    }

    /**
     * Queries optional per-application consumption across Wi-Fi and Mobile networks.
     * Respects Android package visibility and Usage Access permission; never fabricates entries.
     */
    @Suppress("DEPRECATION")
    fun queryAppUsage(
        startMillis: Long,
        endMillis: Long,
        networkFilter: UsageNetworkFilter = UsageNetworkFilter.ALL,
        maxResults: Int = 25
    ): Pair<AppUsageAvailability, List<AppUsageEntry>> {
        val manager = networkStatsManager ?: return AppUsageAvailability.UNSUPPORTED to emptyList()
        if (!hasUsageAccessPermission()) return AppUsageAvailability.PERMISSION_REQUIRED to emptyList()

        val pm = appContext.packageManager
        val rxByUid = HashMap<Int, Long>()
        val txByUid = HashMap<Int, Long>()

        val transports = when (networkFilter) {
            UsageNetworkFilter.WIFI -> listOf(ConnectivityManager.TYPE_WIFI)
            UsageNetworkFilter.MOBILE -> listOf(ConnectivityManager.TYPE_MOBILE)
            UsageNetworkFilter.ALL -> listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)
        }

        val queriedAny = runCatching {
            var ok = false
            for (transport in transports) {
                var stats: NetworkStats? = null
                try {
                    stats = manager.querySummary(transport, null, startMillis, endMillis)
                    val bucket = NetworkStats.Bucket()
                    while (stats.hasNextBucket()) {
                        stats.getNextBucket(bucket)
                        val uid = bucket.uid
                        if (uid < 0) continue
                        rxByUid[uid] = (rxByUid[uid] ?: 0L) + bucket.rxBytes.coerceAtLeast(0L)
                        txByUid[uid] = (txByUid[uid] ?: 0L) + bucket.txBytes.coerceAtLeast(0L)
                    }
                    ok = true
                } finally {
                    stats?.close()
                }
            }
            ok
        }.getOrDefault(false)

        if (!queriedAny) return AppUsageAvailability.UNSUPPORTED to emptyList()

        val entries = rxByUid.keys
            .mapNotNull { uid ->
                val rx = rxByUid[uid] ?: 0L
                val tx = txByUid[uid] ?: 0L
                if (rx + tx <= 0L) return@mapNotNull null
                val (pkgName, label) = resolveUidLabel(pm, uid)
                AppUsageEntry(
                    uid = uid,
                    packageName = pkgName,
                    appName = label,
                    rxBytes = rx,
                    txBytes = tx
                )
            }
            .sortedByDescending { it.totalBytes }
            .take(maxResults)

        return AppUsageAvailability.AVAILABLE to entries
    }

    private fun resolveUidLabel(pm: PackageManager, uid: Int): Pair<String, String> {
        if (uid == 1000) return "android.uid.system" to "Android System"
        val packages = runCatching { pm.getPackagesForUid(uid) }.getOrNull()
        val pkg = packages?.firstOrNull() ?: return "uid.$uid" to "System UID $uid"
        val label = runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
        return pkg to label
    }
}
