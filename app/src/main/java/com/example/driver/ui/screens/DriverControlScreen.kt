package com.example.driver.ui.screens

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
                        Text(if (activeRide != null) "Ocupado" else if (isOnline) "En línea" else "Sin conexión", style = MaterialTheme.typography.labelMedium)
                    Switch(
                        checked = isOnline,
                        enabled = activeRide == null && (canGoOnline || isOnline),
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
                if (!canGoOnline) {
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
        if (isOnline && activeRide == null) RideReadNotice("ofertas", offersRead, viewModel::retryRideReads)
        val error by viewModel.actionError.collectAsState()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        activeRide?.takeIf { it.status in listOf(RideStatus.DRIVER_ASSIGNED, RideStatus.DRIVER_EN_ROUTE, RideStatus.ARRIVED) }?.let { ride ->
            androidx.compose.material3.TextButton(onClick = { viewModel.releaseRide(ride.id) }) {
                Text("Cancelar y volver a ofrecer el viaje")
            }
        }
        if (activeRide != null) {
            Text(
                text = "Tu viaje actual",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))
            DriverRideCard(
                ride = activeRide!!,
                onAccept = { },
                onAdvanceState = { viewModel.advanceRideStatus(activeRide!!) }
            )
        } else if (rideRead.status == RideReadStatus.SERVER) {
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
                        DriverRideCard(
                            ride = ride,
                            onAccept = { viewModel.acceptRide(ride.id) },
                            onAdvanceState = { viewModel.advanceRideStatus(ride) }
                        )
                        androidx.compose.material3.TextButton(onClick = { skipped.add(ride.id) }) { Text("Dejar pasar") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DriverRideCard(
    ride: Ride,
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
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Aceptar viaje", fontWeight = FontWeight.Bold)
                    }
                }
                RideStatus.DRIVER_ASSIGNED, RideStatus.DRIVER_EN_ROUTE, RideStatus.ARRIVED, RideStatus.IN_PROGRESS -> {
                    Button(
                        onClick = onAdvanceState,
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
