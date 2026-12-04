package app.kod.field.map

import android.location.Address
import android.location.Geocoder
import android.os.Build
import app.kod.field.data.local.AndroidPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

private const val GEOCODE_TIMEOUT_MS = 8_000L

actual suspend fun geocode(address: String): LatLng? {
    if (!Geocoder.isPresent()) return null
    return try {
        withTimeoutOrNull(GEOCODE_TIMEOUT_MS) {
            val geocoder = Geocoder(AndroidPlatform.context, Locale.getDefault())
            val found: List<Address> = if (Build.VERSION.SDK_INT >= 33) {
                suspendCancellableCoroutine { continuation ->
                    geocoder.getFromLocationName(
                        address,
                        1,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (continuation.isActive) continuation.resume(addresses)
                            }

                            override fun onError(errorMessage: String?) {
                                if (continuation.isActive) continuation.resume(emptyList())
                            }
                        },
                    )
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(address, 1).orEmpty()
                }
            }
            found.firstOrNull()?.let { LatLng(it.latitude, it.longitude) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
