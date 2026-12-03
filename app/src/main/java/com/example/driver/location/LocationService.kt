package com.example.driver.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import com.example.driver.domain.model.GeoLocation
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

class LocationService(context: Context) {

    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
    private val geocoder = Geocoder(context, Locale.getDefault())

    @SuppressLint("MissingPermission")
    suspend fun getCurrentGpsLocation(): GeoLocation? = withContext(Dispatchers.IO) {
        try {
            val cancellationTokenSource = CancellationTokenSource()
            val location: Location? = suspendCancellableCoroutine { cont ->
                fusedLocationClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    cancellationTokenSource.token
                ).addOnSuccessListener { loc ->
                    if (cont.isActive) cont.resume(loc)
                }.addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
            }

            if (location != null) {
                val addressName = getAddressFromCoordinates(location.latitude, location.longitude)
                GeoLocation(location.latitude, location.longitude, addressName)
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun getAddressFromCoordinates(lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        try {
            @Suppress("DEPRECATION")
            val addresses = geocoder.getFromLocation(lat, lng, 1)
            addresses?.firstOrNull()?.let(::describeAddress) ?: "Punto marcado en el mapa"
        } catch (e: java.io.IOException) {
            "Punto marcado en el mapa"
        } catch (e: IllegalArgumentException) {
            "Punto marcado en el mapa"
        }
    }

    private fun describeAddress(address: android.location.Address): String {
        val street = listOfNotNull(address.thoroughfare, address.subThoroughfare)
            .filter(String::isNotBlank).joinToString(" ")
        val place = address.featureName?.takeIf { name ->
            name.any(Char::isLetter) && !street.contains(name, ignoreCase = true)
        }
        val line = street.ifBlank { address.getAddressLine(0).orEmpty() }
        return listOfNotNull(place, line, address.subLocality, address.locality)
            .filter(String::isNotBlank).distinctBy { it.lowercase(Locale.ROOT) }
            .joinToString(", ").ifBlank { "Punto marcado en el mapa" }
    }

    suspend fun searchAddressByName(queryName: String): List<GeoLocation> = withContext(Dispatchers.IO) {
        try {
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocationName(queryName, 5)
            if (!results.isNullOrEmpty()) {
                results.map { addr ->
                    val name = describeAddress(addr)
                    GeoLocation(addr.latitude, addr.longitude, name)
                }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
