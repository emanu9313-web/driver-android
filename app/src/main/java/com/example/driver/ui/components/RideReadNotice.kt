package com.example.driver.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.example.driver.domain.repository.RideRead
import com.example.driver.domain.repository.RideReadStatus

@Composable
fun RideReadNotice(label: String, read: RideRead<*>, retry: () -> Unit) {
    if (read.status == RideReadStatus.SERVER) return
    Column {
        Text(when (read.status) {
            RideReadStatus.LOADING -> "Consultando $label…"
            RideReadStatus.CACHE -> "Sin confirmar con el servidor. Últimos datos disponibles de $label."
            else -> "No se pudo consultar $label. ${read.message.orEmpty()}"
        })
        if (read.status != RideReadStatus.LOADING) TextButton(onClick = retry) { Text("Reintentar") }
    }
}
