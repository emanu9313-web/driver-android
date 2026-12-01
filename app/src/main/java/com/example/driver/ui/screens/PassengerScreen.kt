package com.example.driver.ui.screens

import com.example.driver.ui.components.RideReadNotice
import com.example.driver.domain.repository.RideReadStatus
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.driver.domain.model.DriverProfile
import com.example.driver.domain.model.GeoLocation
import com.example.driver.domain.model.RideStatus
import com.example.driver.domain.model.RidePricing
import com.example.driver.domain.model.ServiceCategory
import com.example.driver.ui.components.DriverDetailsCard
import com.example.driver.ui.components.RealOsmMapView
import com.example.driver.ui.components.ServiceTypeCard
import com.example.driver.ui.viewmodel.PassengerViewModel

@Composable
fun PassengerScreen(
    viewModel: PassengerViewModel,
    modifier: Modifier = Modifier
) {
    val pickupConfirmed by viewModel.pickupConfirmed.collectAsState()
    var selectingPickup by rememberSaveable { mutableStateOf(false) }
    val pickup by viewModel.pickupLocation.collectAsState()
    val destination by viewModel.destinationLocation.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val rideRead by viewModel.activeRide.collectAsState()
    val activeRide = rideRead.data
    val historyRead by viewModel.passengerHistory.collectAsState()
    val passengerHistory = historyRead.data.orEmpty()
    val searchResults by viewModel.searchResults.collectAsState()
    val rideRequestState by viewModel.rideRequestState.collectAsState()
    val routeState by viewModel.routeState.collectAsState()
    val routeMatchesSelection = routeState.origin == pickup && routeState.destination == destination
    val selectedRoute = routeState.route.takeIf { routeMatchesSelection }
    val routeEstimate = selectedRoute?.let { viewModel.estimate(selectedCategory) }
    val mapPickup = activeRide?.pickupLocation ?: pickup
    val mapDestination = activeRide?.destinationLocation ?: destination
    val visibleRoute = routeState.route.takeIf {
        routeState.origin == mapPickup && routeState.destination == mapDestination
    }
    val completedUnratedRide = passengerHistory.firstOrNull {
        it.status == RideStatus.COMPLETED && !it.isRated && it.driverId != null
    }

    LaunchedEffect(activeRide?.id, activeRide?.pickupLocation, activeRide?.destinationLocation) {
        if (activeRide != null) {
            viewModel.loadRouteFor(activeRide!!.pickupLocation, activeRide!!.destinationLocation)
        } else {
            viewModel.loadRouteFor(pickup, destination)
        }
    }

    var showPickupDropdown by remember { mutableStateOf(false) }
    var showDestDropdown by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable(destination) { mutableStateOf(destination.addressName) }
    val focus = LocalFocusManager.current
    val destinationConfirmed = searchQuery == destination.addressName

    var demoStep by rememberSaveable { mutableIntStateOf(-1) }
    var demoFare by rememberSaveable { mutableStateOf("") }
    var showRatingDialog by remember { mutableStateOf(false) }
    var ratingScore by remember { mutableIntStateOf(5) }
    var ratingComment by remember { mutableStateOf("") }

    LaunchedEffect(completedUnratedRide?.id) {
        if (completedUnratedRide != null) showRatingDialog = true
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 1. Mapa Real OpenStreetMap (OsmDroid)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.1f)
        ) {
            RealOsmMapView(
                pickupLocation = mapPickup,
                destinationLocation = mapDestination,
                taxiLocation = activeRide?.driverLocation,
                routePoints = visibleRoute?.points.orEmpty(),
                etaMinutes = activeRide?.estimatedEtaSeconds?.let { (it / 60).toInt() }
                    ?: routeEstimate?.etaSeconds?.let { (it / 60).toInt() },
                distanceKm = activeRide?.estimatedDistanceKm ?: routeEstimate?.distanceKm,
                onMapClick = { newPoint ->
                    if (activeRide == null) {
                        if (selectingPickup) {
                            viewModel.setPickup(newPoint)
                            selectingPickup = false
                        } else {
                            viewModel.setDestination(newPoint)
                            searchQuery = newPoint.addressName
                        }
                        showDestDropdown = false
                        focus.clearFocus()
                    }
                },
                onMyLocationClick = if (activeRide == null) viewModel::fetchCurrentGpsLocation else null
            )
        }

        // 2. Panel Inferior Moderno
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.0f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                RideReadNotice("viaje", rideRead, viewModel::retryRideReads)
                if (activeRide == null && selectingPickup) {
                    Text("Toca el mapa para marcar la recogida. Después podrás elegir el destino.")
                }
                val currentRide = activeRide

                if (currentRide != null && currentRide.status != RideStatus.CANCELLED) {
                    rideRequestState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    // Seguimiento del servicio activo
                    Text(
                        text = if (currentRide.driverId == null) "Solicitud de viaje registrada" else "Tu viaje en curso",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    if (currentRide.status == RideStatus.DRIVER_EN_ROUTE || currentRide.status == RideStatus.IN_PROGRESS) {
                        LinearProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    if (currentRide.driverId == null && currentRide.status == RideStatus.SEARCHING) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Buscando conductor", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Tu solicitud está disponible. Aquí verás los datos del conductor cuando acepte el viaje.",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("Distancia estimada: " + String.format("%.1f", currentRide.estimatedDistanceKm) + " km")
                                Text("Tarifa del viaje: $${RidePricing.formatCop(currentRide.estimatedFare)} COP")
                                Text("Categoría: ${currentRide.category.displayName}")
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { viewModel.cancelActiveRide() },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Cancelar solicitud")
                                }
                            }
                        }
                    } else {
                        DriverDetailsCard(
                            driver = DriverProfile(
                                uid = currentRide.driverId.orEmpty(),
                                name = currentRide.driverName ?: "Buscando conductor...",
                                phone = currentRide.driverPhone ?: "---",
                                vehicleModel = currentRide.vehicleModel ?: "Asignando vehículo",
                                vehiclePlate = currentRide.vehiclePlate ?: "...",
                                location = currentRide.driverLocation ?: currentRide.pickupLocation
                            ),
                            rideStatus = currentRide.status,
                            onCancelTrip = { viewModel.cancelActiveRide() }
                        )
                    }
                } else if (rideRead.status == RideReadStatus.SERVER) {
                    // Formulario de Solicitud de Taxi
                    Text(
                        text = "¿A dónde vamos hoy?",
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    // Origen
                    LocationSelectorBox(
                        label = if (selectingPickup) "Toca el mapa para elegir la recogida" else if (pickupConfirmed) "Recogida confirmada" else "Elige el punto de recogida",

                        currentLocation = pickup,
                        onClick = { showPickupDropdown = true }
                    ) {
                        DropdownMenu(
                            expanded = showPickupDropdown,
                            onDismissRequest = { showPickupDropdown = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Elegir recogida en el mapa") },
                                onClick = { selectingPickup = true; showPickupDropdown = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Confirmar este punto de recogida") },
                                onClick = {
                                    viewModel.setPickup(pickup)
                                    selectingPickup = false
                                    showPickupDropdown = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Usar mi ubicación actual", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    selectingPickup = false
                                    viewModel.fetchCurrentGpsLocation()
                                    showPickupDropdown = false
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Búsqueda de Destino
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { query ->
                            selectingPickup = false
                            searchQuery = query
                            viewModel.searchAddress(query)
                            showDestDropdown = true
                        },
                        label = { Text("Destino") },
                        placeholder = { Text("Dirección o lugar") },
                        supportingText = { Text(if (destinationConfirmed) "También puedes elegir un punto en el mapa." else "Selecciona una sugerencia o toca el mapa para confirmar.") },
                        leadingIcon = { Icon(Icons.Outlined.Place, null) },
                        trailingIcon = { if (searchQuery.isNotEmpty()) IconButton(onClick = {
                            searchQuery = ""
                            viewModel.searchAddress("")
                        }) { Icon(Icons.Outlined.Close, "Borrar destino de búsqueda") } },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (showDestDropdown && searchResults.isNotEmpty()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            searchResults.forEach { res ->
                                DropdownMenuItem(
                                    text = { Text("${res.addressName}") },
                                    onClick = {
                                        viewModel.setDestination(res)
                                        searchQuery = res.addressName
                                        focus.clearFocus()
                                        showDestDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    if (destinationConfirmed) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Elige tu taxi",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        when {
                            routeState.isLoading || !routeMatchesSelection -> Text("Calculando la ruta por calles…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            routeState.error != null -> {
                                Text(routeState.error.orEmpty(), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                                Button(onClick = { viewModel.loadRouteFor(pickup, destination) }) {
                                    Text("Reintentar ruta")
                                }
                            }
                            routeEstimate != null -> Text(
                                "Ruta más corta encontrada: ${String.format(java.util.Locale("es", "CO"), "%.1f", routeEstimate.distanceKm)} km · ${(routeEstimate.etaSeconds / 60).toInt()} min aprox.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        if (routeEstimate != null) {
                            ServiceCategory.entries.forEach { category ->
                                val estimate = viewModel.estimate(category)
                                ServiceTypeCard(
                                    category = category,
                                    estimatedFare = estimate.fareCop,
                                    etaMinutes = (estimate.etaSeconds / 60).toInt(),
                                    isSelected = selectedCategory == category,
                                    onSelect = { viewModel.setCategory(category) }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Al confirmar, el precio queda fijo aunque cambie el conductor. La duración puede variar por tráfico.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    rideRequestState.error?.let { error ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    if (destinationConfirmed && routeEstimate != null) {
                        androidx.compose.material3.TextButton(onClick = {
                            demoFare = RidePricing.formatCop(routeEstimate.fareCop)
                            demoStep = 0
                        }) { Text("Simular este viaje sin solicitar taxi") }
                    }
                    Button(
                        onClick = { viewModel.requestRide() },
                        enabled = pickupConfirmed && !selectingPickup && !rideRequestState.isSubmitting && selectedRoute != null && destinationConfirmed,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        Text(
                            text = if (rideRequestState.isSubmitting) "Solicitando taxi…" else routeEstimate?.let { "Confirmar por $${RidePricing.formatCop(it.fareCop)} COP" } ?: "Selecciona una ruta",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp
                        )
                    }
                }
            }
        }
    }

    if (demoStep >= 0) {
        val stages = listOf("Solicitud recibida", "Conductor de prueba asignado", "Llegó al punto de recogida", "Viaje en curso", "Viaje finalizado")
        AlertDialog(
            onDismissRequest = { demoStep = -1 },
            title = { Text("Demostración · " + stages[demoStep]) },
            text = { Text("Tarifa fija: " + demoFare + " COP") },
            confirmButton = {
                Button(onClick = { demoStep = if (demoStep == stages.lastIndex) -1 else demoStep + 1 }) {
                    Text(listOf("Simular aceptación", "Simular llegada", "Iniciar viaje", "Finalizar viaje", "Cerrar")[demoStep])
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { demoStep = -1 }) { Text("Salir") } }
        )
    }

    // Diálogo de Calificación al completar viaje
    if (showRatingDialog && completedUnratedRide != null) {
        AlertDialog(
            onDismissRequest = { showRatingDialog = false },
            title = { Text("¿Cómo estuvo tu viaje?", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Califica la atención del conductor:")
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        (1..5).forEach { star ->
                            Text(
                                text = if (star <= ratingScore) "⭐" else "☆",
                                fontSize = 28.sp,
                                modifier = Modifier.clickable { ratingScore = star }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = ratingComment,
                        onValueChange = { ratingComment = it },
                        placeholder = { Text("Escribe un comentario opcional...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.submitRating(completedUnratedRide, ratingScore, ratingComment)
                        showRatingDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text("Enviar calificación", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun LocationSelectorBox(
    label: String,
    currentLocation: GeoLocation,
    onClick: () -> Unit,
    dropdownMenu: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.MyLocation, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(text = label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                    Text(
                        text = currentLocation.addressName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            dropdownMenu()
        }
    }
}
