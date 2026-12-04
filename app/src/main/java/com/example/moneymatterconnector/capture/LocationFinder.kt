package com.example.moneymatterconnector.capture

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Reads where the phone is. Every method returns null instead of failing when no position is available. */
class LocationFinder(private val context: Context) {
    private val client by lazy { LocationServices.getFusedLocationProviderClient(context) }

    /** True when the app may read the location. */
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * A fresh position if one arrives within [timeoutMs], otherwise the last known position.
     * Returns null when the app has no location permission or the phone has no position at all.
     */
    // The permission is checked on the first line, which lint cannot follow into the calls below.
    @SuppressLint("MissingPermission")
    suspend fun current(timeoutMs: Long = 8_000L): Location? {
        if (!hasPermission()) return null
        val source = CancellationTokenSource()
        val fresh = try {
            withTimeoutOrNull(timeoutMs) {
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, source.token).awaitOrNull()
            }
        } finally {
            source.cancel()
        }
        return fresh ?: client.lastLocation.awaitOrNull()
    }
}

private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine<T?> { cont ->
    addOnSuccessListener { cont.resumeWith(Result.success(it)) }
    addOnFailureListener { cont.resumeWith(Result.success(null)) }
}
