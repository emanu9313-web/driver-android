package com.example.driver.ui.viewmodel

import com.example.driver.domain.repository.RideRead
import com.example.driver.domain.repository.RideReadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RideSubscriptionsTest {
    @Test
    fun retainsTripThroughCacheFailureAndRetryUntilServerConfirmsClosure() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val owner = MutableStateFlow<String?>("pasajero")
            val events = MutableSharedFlow<RideRead<String>>(extraBufferCapacity = 1)
            val subscriptions = RideSubscriptions(scope)
            val ride = subscriptions.observe(owner) { events }
            events.tryEmit(RideRead("viaje", RideReadStatus.SERVER))
            events.tryEmit(RideRead(status = RideReadStatus.CACHE))
            assertEquals(RideRead("viaje", RideReadStatus.CACHE), ride.value)
            events.tryEmit(RideRead(status = RideReadStatus.ERROR, message = "Permiso denegado"))
            assertEquals(RideRead("viaje", RideReadStatus.ERROR, "Permiso denegado"), ride.value)
            subscriptions.retry()
            assertEquals(RideRead("viaje", RideReadStatus.LOADING), ride.value)
            events.tryEmit(RideRead(status = RideReadStatus.SERVER))
            assertNull(ride.value.data)
            events.tryEmit(RideRead("otro viaje", RideReadStatus.SERVER))
            owner.value = "otra cuenta"
            assertNull(ride.value.data)
        } finally {
            scope.cancel()
        }
    }
}
