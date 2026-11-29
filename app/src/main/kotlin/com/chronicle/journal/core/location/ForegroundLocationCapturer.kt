package com.chronicle.journal.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.domain.model.EntryLocation
import com.chronicle.journal.domain.model.LocationSource
import java.time.LocalDate
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface ForegroundLocationResult {
    data class Success(val location: EntryLocation) : ForegroundLocationResult
    data object PermissionDenied : ForegroundLocationResult
    data object ProviderDisabled : ForegroundLocationResult
    data object Unavailable : ForegroundLocationResult
}

/**
 * Strictly foreground-only single-fix location helper using Android LocationManager.
 * Never requests ACCESS_BACKGROUND_LOCATION, never tracks continuously, and never
 * auto-attaches current location to backdated entries.
 */
class ForegroundLocationCapturer(
    private val context: Context,
    private val clockProvider: ClockProvider,
) {
    fun hasAnyLocationPermission(): Boolean {
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun shouldAutoAttachForDate(occurredDate: LocalDate, locationTaggingEnabled: Boolean): Boolean =
        locationTaggingEnabled && occurredDate == clockProvider.todayLocalDate()

    @SuppressLint("MissingPermission")
    suspend fun captureSingleForegroundFix(
        preferPrecise: Boolean,
        existingPlaceName: String? = null,
    ): ForegroundLocationResult {
        if (!hasAnyLocationPermission()) return ForegroundLocationResult.PermissionDenied

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return ForegroundLocationResult.Unavailable

        val usePrecise = preferPrecise && hasFineLocationPermission()
        val provider = when {
            usePrecise && lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return ForegroundLocationResult.ProviderDisabled
        }

        val source = if (usePrecise && provider == LocationManager.GPS_PROVIDER) {
            LocationSource.FOREGROUND_PRECISE
        } else {
            LocationSource.FOREGROUND_APPROXIMATE
        }

        val fix: Location? = withTimeoutOrNull(8_000L) {
            requestOneLocation(lm, provider)
        } ?: lm.getLastKnownLocation(provider)

        if (fix == null) return ForegroundLocationResult.Unavailable

        return ForegroundLocationResult.Success(
            EntryLocation(
                latitude = fix.latitude,
                longitude = fix.longitude,
                accuracyMeters = if (fix.hasAccuracy()) fix.accuracy else null,
                placeName = existingPlaceName?.trim()?.takeIf { it.isNotEmpty() },
                source = source,
                capturedAtUtc = clockProvider.nowInstant(),
            ),
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestOneLocation(lm: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                lm.getCurrentLocation(
                    provider,
                    signal,
                    context.mainExecutor,
                ) { location ->
                    if (cont.isActive) cont.resume(location)
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        lm.removeUpdates(this)
                        if (cont.isActive) cont.resume(location)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) {
                        lm.removeUpdates(this)
                        if (cont.isActive) cont.resume(null)
                    }
                }
                cont.invokeOnCancellation { lm.removeUpdates(listener) }
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        }
}
