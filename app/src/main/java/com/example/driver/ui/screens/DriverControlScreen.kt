package com.example.driver.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.width
import com.example.driver.ui.components.ApproachColor
import com.example.driver.ui.theme.Charcoal
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.example.driver.location.LocationService
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.example.driver.domain.model.GeoLocation
import com.example.driver.location.DrivingRoute
import com.example.driver.location.RouteService
import com.example.driver.ui.components.RealOsmMapView
import com.example.driver.location.DriverLocationService
import androidx.compose.runtime.setValue
import com.example.driver.ui.components.RideReadNotice
import com.example.driver.domain.repository.RideReadStatus
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalTaxi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.driver.domain.model.Ride
import com.example.driver.domain.model.RidePricing
import com.example.driver.domain.model.RideStatus
import com.example.driver.ui.components.TripStatusBadge
import com.example.driver.ui.viewmodel.DriverViewModel

@Composable
fun DriverControlScreen(
    viewModel: DriverViewModel,
    modifier: Modifier = Modifier
) {
    val driverProfile by viewModel.driverProfile.collectAsState()
    val rideRead by viewModel.activeRide.collectAsState()
    val activeRide = rideRead.data
    val offersRead by viewModel.pendingRides.collectAsState()
    val historyRead by viewModel.driverHistory.collectAsState()

    val acceptingRideId by viewModel.acceptingRideId.collectAsState()
    val driverHistory = historyRead.data.orEmpty()
    val pendingRides = offersRead.data.orEmpty()
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var permissionGranted by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(DriverLocationService.hasPermission(context))
    }
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                permissionGranted = DriverLocationService.hasPermission(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    androidx.compose.runtime.LaunchedEffect(driverProfile?.isOnline, permissionGranted) {
        if (driverProfile?.isOnline == true && !permissionGranted) viewModel.toggleOnlineStatus(false)
    }
    val requestPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionGranted = DriverLocationService.hasPermission(context)
        viewModel.toggleOnlineStatus(true)
    }
    val serviceError by DriverLocationService.availabilityError.collectAsState()
    val isOnline = driverProfile?.isOnline == true && permissionGranted && serviceError == null
    val canGoOnline = driverProfile?.isApproved == true && driverProfile?.isSuspended == false
    val skipped = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val visiblePendingRides = if (isOnline && canGoOnline) pendingRides.filter { it.id !in skipped } else emptyList()
    val completedCount = driverHistory.count { it.status == RideStatus.COMPLETED }
    val totalEarnings = driverHistory.filter { it.status == RideStatus.COMPLETED }.sumOf { it.estimatedFare }

    var selectedOfferId by rememberSaveable(viewModel.currentDriverId) { mutableStateOf<String?>(null) }
    LaunchedEffect(activeRide?.id, isOnline) {
        if (activeRide != null || !isOnline) selectedOfferId = null
    }
    val error by viewModel.actionError.collectAsState()
    val changingRide by viewModel.changingRide.collectAsState()
    val selected = visiblePendingRides.firstOrNull { it.id == selectedOfferId }
    val acceptedOffer by viewModel.acceptedOffer.collectAsState()
    val acceptingSelected = selectedOfferId != null && (selectedOfferId == acceptingRideId || selectedOfferId == acceptedOffer)
    var lastOffer by remember(selectedOfferId) { mutableStateOf<Ride?>(null) }
    LaunchedEffect(selected) { if (selected != null) lastOffer = selected }
    val closed = driverHistory.any { it.id == selectedOfferId && it.status in listOf(RideStatus.CANCELLED, RideStatus.COMPLETED) }
    val trip = activeRide ?: selected ?: lastOffer?.takeIf { acceptingSelected && !closed && isOnline }
    if (trip != null || (selectedOfferId != null && isOnline)) {
        val preview = activeRide == null
        val goBack = {
            selectedOfferId = null
            viewModel.actionError.value = null
        }
        BackHandler(enabled = preview, onBack = goBack)
        Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (preview) TextButton(onClick = goBack) { Text("Volver a solicitudes") }
            Text(if (preview) "Detalle de la solicitud" else "Tu viaje actual",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                style = MaterialTheme.typography.titleLarge)
            if (trip == null) {
                Column(Modifier.padding(16.dp)) {
                    RideReadNotice("ofertas", offersRead, viewModel::retryRideReads)
                    Text(error ?: if (acceptingRideId != null) "Aceptando viaje…" else
                        if (offersRead.status == RideReadStatus.SERVER) "La oferta se retiró del panel." else "Actualizando solicitud…")
                }
            } else key(trip.id) {
                val displayTrip = withReadableAddresses(trip)
                val currentRead = rideRead.status == RideReadStatus.SERVER
                DriverTripDetail(displayTrip, if (preview) null else driverProfile?.location ?: trip.driverLocation) {
                    RideReadNotice("viaje", rideRead, viewModel::retryRideReads)
                    if (preview) RideReadNotice("ofertas", offersRead, viewModel::retryRideReads)
                    if (!preview && (!permissionGranted || serviceError != null)) Text(serviceError ?: DriverLocationService.PERMISSION_MESSAGE)
                    error?.let { Text(it) }
                    if (preview && trip.pickupLocation.addressName.startsWith("Zona aproximada"))
                        Text("Esta solicitud anterior solo publicó puntos aproximados.")
                    if (preview && acceptedOffer == trip.id) Text("Viaje aceptado. Sincronizando la asignación…")
                    DriverRideCard(displayTrip, if (acceptingSelected) selectedOfferId else acceptingRideId,
                        canAccept = currentRead && offersRead.status == RideReadStatus.SERVER,
                        canAdvance = currentRead && !changingRide,
                        onAccept = { viewModel.acceptRide(trip.id) },
                        onAdvanceState = { viewModel.advanceRideStatus(trip) })
                    if (!preview && trip.status.passengerCanCancel) {
                        var confirm by rememberSaveable { mutableStateOf(false) }
                        TextButton(onClick = { confirm = true }, enabled = currentRead && !changingRide) {
                            Text("Liberar viaje")
                        }
                        if (confirm) AlertDialog(onDismissRequest = { confirm = false },
                            title = { Text("¿Liberar este viaje?") },
                            text = { Text("Otro conductor podrá aceptar la solicitud del pasajero con la misma tarifa.") },
                            confirmButton = { TextButton(enabled = currentRead && !changingRide, onClick = {
                                confirm = false
                                viewModel.releaseRide(trip)
                            }) { Text("Liberar viaje") } },
                            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Seguir con el viaje") } })
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        // Banner de Control
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Panel del conductor",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = driverProfile?.let { "${it.name} · ${it.vehiclePlate}" } ?: "Cargando perfil…",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 13.sp
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (isOnline) "En línea" else "Fuera de servicio", style = MaterialTheme.typography.labelMedium)
                    Switch(
                        checked = isOnline,
                        enabled = canGoOnline || isOnline,
                        onCheckedChange = { enabled ->
                            if (enabled && !DriverLocationService.hasPermission(context)) {
                                requestPermission.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION,
                                    android.Manifest.permission.ACCESS_COARSE_LOCATION))
                            } else viewModel.toggleOnlineStatus(enabled)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                    }
                }

                if (!permissionGranted || serviceError != null) {
                    Text(serviceError ?: DriverLocationService.PERMISSION_MESSAGE)
                }
                if (driverProfile != null && !canGoOnline) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (driverProfile?.isSuspended == true) "Tu cuenta está suspendida. Contacta al administrador." else "Tu perfil debe ser aprobado antes de conectarte.",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = completedCount.toString(), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(text = "Viajes completados", fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$${RidePricing.formatCop(totalEarnings)} COP",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                        Text(text = "Ganancias estimadas", fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        RideReadNotice("viaje", rideRead, viewModel::retryRideReads)
        RideReadNotice("historial", historyRead, viewModel::retryRideReads)
        if (isOnline) RideReadNotice("ofertas", offersRead, viewModel::retryRideReads)
        error?.let { Text(it) }
        if (rideRead.status == RideReadStatus.SERVER) {
            Text(
                text = "Solicitudes disponibles",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (skipped.isNotEmpty()) {
                androidx.compose.material3.TextButton(onClick = { skipped.clear() }) { Text("Mostrar ofertas omitidas") }
            }
            if (visiblePendingRides.isEmpty() && (!isOnline || offersRead.status == RideReadStatus.SERVER)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier.padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            androidx.compose.material3.Icon(Icons.Outlined.LocalTaxi, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (isOnline) "Esperando solicitudes de pasajeros..." else "Ponte en línea para recibir servicios",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(items = visiblePendingRides, key = { ride -> ride.id }) { ride ->
                        Card(onClick = { viewModel.openOffer(); selectedOfferId = ride.id }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(ride.category.displayName + " · " + RidePricing.formatCop(ride.estimatedFare) + " COP",
                                    fontWeight = FontWeight.Bold)
                                val label = ride.destinationLocation.addressName
                                Text(if (needsAddressLookup(label)) "Destino marcado en el mapa" else "Destino: $label")
                                Text("Ver mapa y detalles", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        androidx.compose.material3.TextButton(onClick = { skipped.add(ride.id) }) { Text("Dejar pasar") }
                    }
                }
            }
        }
    }
}

private fun needsAddressLookup(name: String): Boolean =
    name.isBlank() || name.startsWith("Zona aproximada") || name.startsWith("Ubicación (") ||
        name.startsWith("Ubicación GPS (") || name == "Ubicación seleccionada" ||
        name == "Punto marcado en el mapa" || name.matches(Regex("""-?[0-9.]+,\s*-?[0-9.]+"""))

@Composable
private fun withReadableAddresses(ride: Ride): Ride {
    val context = LocalContext.current
    val service = remember(context) { LocationService(context) }
    suspend fun resolve(point: GeoLocation) = if (needsAddressLookup(point.addressName)) {
        point.copy(addressName = service.getAddressFromCoordinates(point.latitude, point.longitude))
    } else point
    val pickup by produceState(ride.pickupLocation, ride.pickupLocation) { value = resolve(ride.pickupLocation) }
    val destination by produceState(ride.destinationLocation, ride.destinationLocation) { value = resolve(ride.destinationLocation) }
    return ride.copy(pickupLocation = pickup, destinationLocation = destination)
}

private data class MapLeg(val route: DrivingRoute? = null, val loading: Boolean = true)

@Composable
private fun roadLeg(service: RouteService, from: GeoLocation, to: GeoLocation, attempt: Int): MapLeg {
    val leg by produceState(MapLeg(), from.latitude, from.longitude, to.latitude, to.longitude, attempt) {
        value = MapLeg(value.route)
        value = MapLeg(service.getShortestDrivingRoute(from, to), loading = false)
    }
    return leg
}

@Composable
private fun DriverTripDetail(ride: Ride, location: GeoLocation?, actions: @Composable () -> Unit) {
    val service = remember { RouteService() }
    var tripAttempt by remember { mutableIntStateOf(0) }
    var approachAttempt by remember { mutableIntStateOf(0) }
    val trip = roadLeg(service, ride.pickupLocation, ride.destinationLocation, tripAttempt)
    val gps = location?.takeUnless { it.latitude == 0.0 && it.longitude == 0.0 }
    var routeOrigin by remember(ride.status.approachingPickup) { mutableStateOf<GeoLocation?>(null) }
    LaunchedEffect(gps, ride.status.approachingPickup) {
        if (ride.status.approachingPickup && gps != null) {
            val last = routeOrigin
            val distance = FloatArray(1)
            if (last != null) android.location.Location.distanceBetween(last.latitude, last.longitude,
                gps.latitude, gps.longitude, distance)
            if (last == null || distance[0] >= 250f) routeOrigin = gps
        }
    }
    val approach = routeOrigin?.takeIf { ride.status.approachingPickup }?.let {
        roadLeg(service, it, ride.pickupLocation, approachAttempt)
    }
    Column(Modifier.fillMaxSize()) {
        RealOsmMapView(ride.pickupLocation, ride.destinationLocation, gps, trip.route?.points.orEmpty(),
            frameEndpoints = true, approachPoints = approach?.route?.points.orEmpty(),
            modifier = Modifier.fillMaxWidth().weight(1f))
        Column(Modifier.fillMaxWidth().weight(1.15f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ride.status.approachingPickup) {
                RouteLegend(ApproachColor, "Conductor → recogida")
                when {
                    gps == null -> Text("Esperando tu ubicación para trazar la llegada.")
                    approach == null || approach.loading -> Text("Calculando llegada a la recogida…")
                    approach.route == null -> TextButton(onClick = { approachAttempt++ }) { Text("Reintentar ruta a la recogida") }
                }
            }
            RouteLegend(Charcoal, "Recogida → destino · " +
                String.format(java.util.Locale.forLanguageTag("es-CO"), "%.1f km", ride.estimatedDistanceKm) +
                " · ${(ride.estimatedEtaSeconds / 60).coerceAtLeast(1)} min")
            if (trip.loading) Text("Calculando el recorrido del pasajero…")
            else if (trip.route == null) TextButton(onClick = { tripAttempt++ }) { Text("Reintentar ruta al destino") }
            actions()
        }
    }
}

@Composable
private fun RouteLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(24.dp).height(5.dp).background(color, RoundedCornerShape(3.dp)))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DriverRideCard(
    ride: Ride,
    acceptingRideId: String? = null,
    canAccept: Boolean = true,
    canAdvance: Boolean = true,
    onAccept: () -> Unit,
    onAdvanceState: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ride.category.displayName,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$${RidePricing.formatCop(ride.estimatedFare)} COP",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            TripStatusBadge(status = ride.status)

            Spacer(modifier = Modifier.height(12.dp))
            Text(text = "Origen: ${ride.pickupLocation.addressName}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = "Destino: ${ride.destinationLocation.addressName}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Spacer(modifier = Modifier.height(14.dp))

            when (ride.status) {
                RideStatus.SEARCHING -> {
                    Button(
                        onClick = onAccept,
                        enabled = canAccept && acceptingRideId == null,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = if (acceptingRideId == ride.id) "Aceptando viaje…" else "Aceptar viaje", fontWeight = FontWeight.Bold)
                    }
                }
                RideStatus.DRIVER_ASSIGNED, RideStatus.DRIVER_EN_ROUTE, RideStatus.ARRIVED, RideStatus.IN_PROGRESS -> {
                    Button(
                        onClick = onAdvanceState,
                        enabled = canAdvance,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val label = when (ride.status) {
                            RideStatus.DRIVER_ASSIGNED -> "Ir al punto de recogida"
                            RideStatus.DRIVER_EN_ROUTE -> "Confirmar llegada"
                            RideStatus.ARRIVED -> "Iniciar viaje"
                            RideStatus.IN_PROGRESS -> "Finalizar viaje"
                            else -> "AVANZAR ESTADO"
                        }
                        Text(text = label, fontWeight = FontWeight.Bold)
                    }
                }
                else -> {}
            }
        }
    }
}
