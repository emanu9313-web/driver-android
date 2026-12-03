package com.example.driver.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.driver.domain.model.*

@Composable
fun ServiceTypeCard(category: ServiceCategory, estimatedFare: Double, etaMinutes: Int,
                    isSelected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp),
        color = if (isSelected) colors.primaryContainer else colors.surface,
        border = BorderStroke(1.dp, if (isSelected) colors.primary else colors.outlineVariant),
        modifier = modifier.fillMaxWidth()) {
        Row(Modifier.selectable(isSelected, role = Role.RadioButton, onClick = onSelect).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RadioButton(selected = isSelected, onClick = null)
            Column(Modifier.weight(1f)) {
                Text(category.displayName, style = MaterialTheme.typography.titleMedium)
                Text(category.description, style = MaterialTheme.typography.bodyMedium)
                Text("$etaMinutes min de viaje", style = MaterialTheme.typography.labelMedium)
            }
            Text("$${RidePricing.formatCop(estimatedFare)} COP", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun DriverDetailsCard(driver: DriverProfile, rideStatus: RideStatus,
                      modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (rideStatus != RideStatus.SEARCHING) {
            TripStatusBadge(rideStatus)
            Text(driver.name, style = MaterialTheme.typography.titleLarge)
            Text("${driver.vehicleModel} · Placa ${driver.vehiclePlate}")
            Text("Teléfono: ${driver.phone}", color = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun CancelRideAction(rideId: String, cancelling: Boolean, connected: Boolean, onConfirm: () -> Unit) {
    var dialog by androidx.compose.runtime.saveable.rememberSaveable(rideId) { mutableStateOf(false) }
    val enabled = !cancelling && connected
    OutlinedButton(onClick = { dialog = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(if (cancelling) "Cancelando viaje…" else "Cancelar viaje")
    }
    if (dialog) AlertDialog(onDismissRequest = { dialog = false },
        title = { Text("¿Cancelar este viaje?") },
        text = { Text("Se cerrará tu solicitud y podrás pedir otro taxi.") },
        confirmButton = { TextButton(enabled = enabled, onClick = {
            dialog = false
            onConfirm()
        }) { Text("Sí, cancelar") } },
        dismissButton = { TextButton(onClick = { dialog = false }) { Text("Mantener viaje") } })
}

@Composable
fun TripStatusBadge(status: RideStatus) {
    val colors = MaterialTheme.colorScheme
    val (background, foreground) = when (status) {
        RideStatus.CANCELLED -> colors.errorContainer to colors.onErrorContainer
        RideStatus.SEARCHING, RideStatus.DRIVER_ASSIGNED -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }
    Surface(color = background, contentColor = foreground, shape = RoundedCornerShape(10.dp)) {
        Text(status.label, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
}
