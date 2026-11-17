package com.example.driver.location

import com.example.driver.domain.model.GeoLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class DrivingRoute(
    val points: List<GeoLocation>,
    val distanceKm: Double,
    val durationSeconds: Long
)

/** Retrieves driving routes from the OSRM Route API. The public OSRM endpoint is for demos. */
class RouteService {
    suspend fun getShortestDrivingRoute(origin: GeoLocation, destination: GeoLocation): DrivingRoute? =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val coordinates = "${origin.longitude},${origin.latitude};${destination.longitude},${destination.latitude}"
                val url = URL("https://router.project-osrm.org/route/v1/driving/$coordinates?alternatives=true&overview=full&geometries=geojson")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 12_000
                    setRequestProperty("User-Agent", "TaxiGO-Android/1.0")
                }
                if (connection.responseCode !in 200..299) return@withContext null
                val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                if (json.optString("code") != "Ok") return@withContext null
                val routes = json.optJSONArray("routes") ?: return@withContext null
                if (routes.length() == 0) return@withContext null

                // OSRM returns its fastest route plus alternatives; choose the shortest returned route.
                val route = (0 until routes.length())
                    .map { routes.getJSONObject(it) }
                    .minByOrNull { it.optDouble("distance", Double.MAX_VALUE) }
                    ?: return@withContext null
                val coordinatesArray = route.getJSONObject("geometry").getJSONArray("coordinates")
                val points = (0 until coordinatesArray.length()).map { index ->
                    val pair = coordinatesArray.getJSONArray(index)
                    GeoLocation(latitude = pair.getDouble(1), longitude = pair.getDouble(0))
                }
                if (points.size < 2) return@withContext null
                DrivingRoute(
                    points = points,
                    distanceKm = route.getDouble("distance") / 1_000.0,
                    durationSeconds = route.getDouble("duration").toLong()
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            } finally {
                connection?.disconnect()
            }
        }
}
