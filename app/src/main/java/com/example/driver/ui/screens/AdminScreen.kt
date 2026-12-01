package com.example.driver.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.Box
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
import com.example.driver.domain.model.DriverProfile
import com.example.driver.domain.model.Ride
import com.example.driver.domain.model.RidePricing
import com.example.driver.ui.viewmodel.AdminViewModel

@Composable
fun AdminScreen(
    viewModel: AdminViewModel,
    modifier: Modifier = Modifier
) {
    val drivers by viewModel.allDrivers.collectAsState()
    val rides by viewModel.allRides.collectAsState()
    val busyDrivers = rides.filter { it.status.name in setOf("DRIVER_ASSIGNED", "DRIVER_EN_ROUTE", "ARRIVED", "IN_PROGRESS") }.mapNotNull { it.driverId }.toSet()
    val availableDrivers = drivers.filter { it.isOnline && it.isApproved && !it.isSuspended && it.uid !in busyDrivers }
    val pendingRides = rides.filter { it.status.name == "SEARCHING" }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Panel administrativo", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text("Gestiona conductores y asigna solicitudes activas.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    AdminMetric("Disponibles", availableDrivers.size.toString())
                    AdminMetric("Pendientes", pendingRides.size.toString())
                    AdminMetric("Total viajes", rides.size.toString())
                }
            }
        }

        item { SectionTitle("Conductores") }
        items(drivers, key = { it.uid }) { driver ->
            DriverAdminCard(
                driver = driver,
                onApprove = { viewModel.approveDriver(driver.uid) },
                onSuspend = { viewModel.suspendDriver(driver.uid, !driver.isSuspended) }
            )
        }

        item { SectionTitle("Solicitudes pendientes") }
        if (pendingRides.isEmpty()) {
            item {
                EmptyCard("No hay solicitudes esperando conductor.")
            }
        } else {
            items(pendingRides, key = { it.id }) { ride ->
                RideAssignmentCard(
                    ride = ride,
                    availableDrivers = availableDrivers,
                    onAssign = { driverId -> viewModel.assignDriverToRide(ride.id, driverId) }
                )
            }
        }
    }
}

@Composable
private fun AdminMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        Text(label, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 11.sp)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun EmptyCard(message: String) {
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Text(message, modifier = Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DriverAdminCard(
    driver: DriverProfile,
    onApprove: () -> Unit,
    onSuspend: () -> Unit
) {
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(driver.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text("${driver.vehicleModel} · ${driver.vehiclePlate}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = when {
                        driver.isSuspended -> "SUSPENDIDO"
                        !driver.isApproved -> "PENDIENTE"
                        driver.isOnline -> "EN LÍNEA"
                        else -> "DESCONECTADO"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = if (driver.isSuspended) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!driver.isApproved) {
                    Button(onClick = onApprove, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                        Text("Aprobar")
                    }
                }
                Button(
                    onClick = onSuspend,
                    colors = ButtonDefaults.buttonColors(containerColor = if (driver.isSuspended) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                ) {
                    Text(if (driver.isSuspended) "Reactivar" else "Suspender")
                }
            }
        }
    }
}

@Composable
private fun RideAssignmentCard(
    ride: Ride,
    availableDrivers: List<DriverProfile>,
    onAssign: (String) -> Unit
) {
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) {
            Text("${ride.pickupLocation.addressName} → ${ride.destinationLocation.addressName}", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("${ride.category.displayName} · $${RidePricing.formatCop(ride.estimatedFare)} COP", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            if (availableDrivers.isEmpty()) {
                Text("No hay conductores aprobados y en línea.", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            } else {
                var expanded by remember { mutableStateOf(false) }
                Box {
                    Button(onClick = { expanded = true }) { Text("Elegir conductor") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        availableDrivers.forEach { driver ->
                            DropdownMenuItem(text = { Text("${driver.name} · ${driver.vehiclePlate}") },
                                onClick = { expanded = false; onAssign(driver.uid) })
                        }
                    }
                }
            }
        }
    }
}
