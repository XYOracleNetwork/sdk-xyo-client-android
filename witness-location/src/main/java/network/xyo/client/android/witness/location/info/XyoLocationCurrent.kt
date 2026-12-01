package network.xyo.client.android.witness.location.info

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import com.google.android.gms.location.LocationServices
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resumeWithException

@JsonClass(generateAdapter = true)
class XyoLocationCurrent {
    companion object {

        @RequiresApi(Build.VERSION_CODES.O)
        @SuppressLint("MissingPermission")
        @JvmOverloads
        suspend fun detect(context: Context, maxAgeMillis: Long? = null): Pair<LocationPayload, LocationPayloadRaw>? {
            require(maxAgeMillis == null || maxAgeMillis >= 0)
            if (LocationPermissions.check((context)) && LocationPermissions.checkGooglePlayServices(context)) {
                val fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(context)
                return suspendCancellableCoroutine { continuation ->
                    fusedLocationProviderClient.lastLocation
                        .addOnSuccessListener { location ->
                            continuation.resumeWith(Result.success(location?.let {
                                fromLocation(it, maxAgeMillis)
                            }))
                        }
                        .addOnFailureListener { exception ->
                            // Resume the coroutine with an exception if the task fails
                            continuation.resumeWithException(exception)
                        }
                }
            }
            return null
        }

        @RequiresApi(Build.VERSION_CODES.O)
        internal fun fromLocation(
            location: Location,
            maxAgeMillis: Long? = null,
            nowNanos: Long = SystemClock.elapsedRealtimeNanos()
        ): Pair<LocationPayload, LocationPayloadRaw>? {
            if (maxAgeMillis != null) {
                require(maxAgeMillis >= 0)
                val acquired = location.elapsedRealtimeNanos
                if (acquired <= 0L || acquired > nowNanos ||
                    nowNanos - acquired > java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(maxAgeMillis)) return null
            }
            val coordinates = Coordinates(
                location.accuracy,
                location.altitude,
                null,
                location.bearing,
                location.latitude,
                location.longitude,
                location.speed
            )
            return LocationPayload(CurrentLocation(coordinates, location.time)) to buildRawLocationPayload(location)
        }

        @RequiresApi(Build.VERSION_CODES.O)
        private fun buildRawLocationPayload(location: Location): LocationPayloadRaw {
            return LocationPayloadRaw.detect(
                location.provider,
                location.latitude,
                location.longitude,
                location.altitude,
                location.accuracy,
                location.bearing,
                location.bearingAccuracyDegrees,
                location.speed,
                location.speedAccuracyMetersPerSecond,
                location.verticalAccuracyMeters,
                location.time,
                handleIsMock(location),
                location.extras
            )
        }

        private fun handleIsMock(location: Location): Boolean {
            // Conditionally figure out if using mocked location
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                location.isMock
            } else {
                @Suppress("DEPRECATION")
                location.isFromMockProvider
            }
        }
    }
}
