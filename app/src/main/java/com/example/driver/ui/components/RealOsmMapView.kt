package com.example.driver.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clipToBounds
import androidx.core.view.doOnLayout
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.driver.ui.theme.Charcoal
import com.example.driver.ui.theme.Ivory
import com.example.driver.ui.theme.MarbleWhite
import com.example.driver.ui.theme.Stone
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.driver.domain.model.GeoLocation
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint as OsmGeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

// Fuente de baldosas profesionales públicas ArcGIS Esri World Street Map
val ESRI_WORLD_STREET_TILE_SOURCE = object : OnlineTileSourceBase(
    "EsriWorldStreetMap",
    0, 19, 256, ".jpg",
    arrayOf(
        "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/",
        "https://services.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/"
    )
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        return baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
                MapTileIndex.getY(pMapTileIndex) + "/" +
                MapTileIndex.getX(pMapTileIndex)
    }
}

@Composable
fun RealOsmMapView(
    pickupLocation: GeoLocation,
    destinationLocation: GeoLocation,
    taxiLocation: GeoLocation?,
    routePoints: List<GeoLocation> = emptyList(),
    frameEndpoints: Boolean = false,
    approachPoints: List<GeoLocation> = emptyList(),
    etaMinutes: Int? = null,
    distanceKm: Double? = null,
    onMapClick: ((GeoLocation) -> Unit)? = null,
    onMyLocationClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val currentMapClick by androidx.compose.runtime.rememberUpdatedState(onMapClick)
    val mapView = remember {
        val prefs = context.getSharedPreferences("osmdroid_map_prefs", Context.MODE_PRIVATE)
        Configuration.getInstance().load(context, prefs)
        Configuration.getInstance().userAgentValue = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"
        MapView(context).apply {
            setDestroyMode(false)
            setTileSource(ESRI_WORLD_STREET_TILE_SOURCE)
            overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }))
            setMultiTouchControls(true)
            controller.setZoom(15.0)
            controller.setCenter(OsmGeoPoint(pickupLocation.latitude, pickupLocation.longitude))
        }
    }

    val tripLine = remember(mapView) { routeLine(mapView, Charcoal) }
    val approachLine = remember(mapView) { routeLine(mapView, ApproachColor) }
    val pickup = remember(mapView) { pointMarker(mapView, "O", Ivory, Charcoal) }
    val destination = remember(mapView) { pointMarker(mapView, "D", Charcoal, MarbleWhite) }
    val taxi = remember(mapView) {
        pointMarker(mapView, "T", ApproachColor, Color.White).apply {
            title = "Conductor"
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            isEnabled = false
        }
    }
    LaunchedEffect(mapView) {
        mapView.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: OsmGeoPoint?): Boolean {
                val click = currentMapClick ?: return false
                if (p == null) return false
                click(GeoLocation(p.latitude, p.longitude))
                return true
            }
            override fun longPressHelper(p: OsmGeoPoint?): Boolean = false
        }))
        mapView.overlays.addAll(listOf(tripLine, approachLine, pickup, destination, taxi))
    }
    LaunchedEffect(routePoints) {
        tripLine.setPoints(routePoints.map { OsmGeoPoint(it.latitude, it.longitude) })
        mapView.invalidate()
    }
    LaunchedEffect(approachPoints) {
        approachLine.setPoints(approachPoints.map { OsmGeoPoint(it.latitude, it.longitude) })
        mapView.invalidate()
    }
    LaunchedEffect(pickupLocation, destinationLocation) {
        pickup.position = OsmGeoPoint(pickupLocation.latitude, pickupLocation.longitude)
        pickup.title = "Origen: ${pickupLocation.addressName}"
        destination.position = OsmGeoPoint(destinationLocation.latitude, destinationLocation.longitude)
        destination.title = "Destino: ${destinationLocation.addressName}"
        mapView.invalidate()
    }
    LaunchedEffect(taxiLocation) {
        taxi.isEnabled = taxiLocation != null
        if (taxiLocation != null) taxi.position = OsmGeoPoint(taxiLocation.latitude, taxiLocation.longitude)
        mapView.invalidate()
    }

    // Encuadrar al recibir cada tramo por primera vez y respetar después el zoom del conductor.
    LaunchedEffect(pickupLocation.latitude, pickupLocation.longitude, destinationLocation.latitude,
        destinationLocation.longitude, routePoints.isNotEmpty(), approachPoints.isNotEmpty(), frameEndpoints) {
        val points = if (frameEndpoints) {
            routePoints + approachPoints + listOfNotNull(pickupLocation, destinationLocation, taxiLocation)
        } else routePoints
        if (points.size >= 2) {
            val bounds = BoundingBox(points.maxOf { it.latitude }, points.maxOf { it.longitude },
                points.minOf { it.latitude }, points.minOf { it.longitude })
            mapView.doOnLayout { mapView.zoomToBoundingBox(bounds, false, 64, 18.0, null) }
        } else {
            mapView.controller.setCenter(OsmGeoPoint(pickupLocation.latitude, pickupLocation.longitude))
        }
    }

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.onDetach() }
        )

        Surface(
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(6.dp)
        ) {
            Text(
                text = "© Esri · OpenStreetMap contributors · rutas OSRM",
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp
            )
        }

        // Botones de zoom y GPS
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (onMyLocationClick != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    IconButton(onClick = onMyLocationClick) {
                        Icon(Icons.Outlined.MyLocation, "Usar mi ubicación como origen", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp
            ) {
                Column {
                    IconButton(onClick = { mapView.controller.zoomIn() }) {
                        Icon(Icons.Outlined.Add, "Acercar mapa")
                    }
                    Spacer(
                        modifier = Modifier
                            .width(28.dp)
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    IconButton(onClick = { mapView.controller.zoomOut() }) {
                        Icon(Icons.Outlined.Remove, "Alejar mapa")
                    }
                }
            }
        }

        // Overlay superior de tiempo y distancia
        if (etaMinutes != null && distanceKm != null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(MaterialTheme.colorScheme.onPrimaryContainer, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Trayecto: ",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "$etaMinutes min",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "• ${String.format(java.util.Locale.US, "%.1f", distanceKm)} km",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

internal val ApproachColor = Color(0xFF007FA3)

private fun routeLine(map: MapView, color: Color) = Polyline(map).apply {
    outlinePaint.color = color.toArgb()
    outlinePaint.strokeWidth = 4f * map.resources.displayMetrics.density
    outlinePaint.strokeCap = Paint.Cap.ROUND
}

private fun pointMarker(map: MapView, label: String, fill: Color, ink: Color) = Marker(map).apply {
    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
    icon = mapMarker(map.context, label, fill, ink)
}

private fun mapMarker(context: Context, label: String, fill: Color, ink: Color): BitmapDrawable {
    val size = (28 * context.resources.displayMetrics.density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = ink.toArgb()
    canvas.drawCircle(center, center, center, paint)
    paint.color = fill.toArgb()
    canvas.drawCircle(center, center, center * 0.86f, paint)
    paint.color = ink.toArgb()
    paint.textAlign = Paint.Align.CENTER
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.textSize = size * 0.52f
    canvas.drawText(label, center, center - (paint.ascent() + paint.descent()) / 2f, paint)
    return BitmapDrawable(context.resources, bitmap)
}
