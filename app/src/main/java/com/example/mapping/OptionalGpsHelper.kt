package com.example.mapping

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Strictly optional, foreground-only, one-shot GPS coordinate helper.
 *
 * Privacy guarantees:
 * - Never runs continuous tracking or background location services.
 * - Never fabricates coordinates.
 * - Gracefully returns null when permission is denied, GPS is disabled, or no recent fix exists.
 */
data class OneShotGpsReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val isApproximate: Boolean,
    val provider: String,
    val timestampMillis: Long
)

object OptionalGpsHelper {

    fun hasAnyLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasFineLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    /**
     * Reads the freshest available last-known platform fix without starting continuous GPS polling.
     */
    @SuppressLint("MissingPermission")
    suspend fun readOneShotLastKnown(context: Context): OneShotGpsReading? = withContext(Dispatchers.IO) {
        if (!hasAnyLocationPermission(context)) return@withContext null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@withContext null
        val hasFine = hasFineLocationPermission(context)

        val candidates = mutableListOf<Location>()
        val providers = buildList {
            if (hasFine) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }

        for (provider in providers) {
            runCatching {
                lm.getLastKnownLocation(provider)?.let { candidates.add(it) }
            }
        }

        val best = candidates.maxByOrNull { it.time } ?: return@withContext null
        OneShotGpsReading(
            latitude = best.latitude,
            longitude = best.longitude,
            accuracyMeters = if (best.hasAccuracy()) best.accuracy else null,
            isApproximate = !hasFine || (best.hasAccuracy() && best.accuracy > 100f),
            provider = best.provider ?: "system",
            timestampMillis = best.time
        )
    }
}
