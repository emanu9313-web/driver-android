package com.example.driver

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import com.example.driver.domain.model.GeoLocation
import com.example.driver.ui.components.CancelRideAction
import com.example.driver.ui.components.RealOsmMapView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

class TripInteractionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun cancellationRequiresConfirmationAndPreventsRepeatTaps() {
        val cancelling = mutableStateOf(false)
        var calls = 0
        ui.setContent {
            CancelRideAction("viaje", cancelling.value, true) {
                calls++
                cancelling.value = true
            }
        }
        ui.onNodeWithText("Cancelar viaje").performClick()
        ui.onNodeWithText("Mantener viaje").performClick()
        ui.runOnIdle { assertEquals(0, calls) }
        ui.onNodeWithText("Cancelar viaje").performClick()
        ui.onNodeWithText("Sí, cancelar").performClick()
        ui.onNodeWithText("Cancelando viaje…").assertIsNotEnabled()
        ui.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun mapKeepsBothLegsOnGpsUpdateAndLeavesWithTripScreen() {
        val driver = GeoLocation(6.24, -75.58)
        val pickup = GeoLocation(6.245, -75.577)
        val destination = GeoLocation(6.25, -75.57)
        val position = mutableStateOf(driver)
        val visible = mutableStateOf(true)
        ui.setContent {
            Column {
                if (visible.value) RealOsmMapView(pickup, destination, position.value,
                    routePoints = listOf(pickup, destination), approachPoints = listOf(driver, pickup),
                    frameEndpoints = true, modifier = Modifier.height(240.dp))
            }
        }
        val map = onView(isAssignableFrom(MapView::class.java))
        lateinit var tripLine: Polyline
        ui.waitForIdle()
        map.check { view, _ ->
            val lines = (view as MapView).overlays.filterIsInstance<Polyline>()
            assertEquals(2, lines.size)
            assertEquals(listOf(pickup.latitude, destination.latitude), lines[0].actualPoints.map { it.latitude })
            assertEquals(listOf(driver.latitude, pickup.latitude), lines[1].actualPoints.map { it.latitude })
            tripLine = lines.first()
        }
        ui.runOnIdle { position.value = GeoLocation(6.241, -75.579) }
        ui.waitForIdle()
        map.check { view, _ ->
            val overlays = (view as MapView).overlays
            assertSame(tripLine, overlays.filterIsInstance<Polyline>().first())
            assertEquals(6.241, overlays.filterIsInstance<Marker>().last().position.latitude, 0.00001)
        }
        ui.runOnIdle { visible.value = false }
        ui.waitForIdle()
        map.check(doesNotExist())
        ui.runOnIdle { visible.value = true }
        ui.waitForIdle()
        map.check { view, _ -> assertEquals(2, (view as MapView).overlays.filterIsInstance<Polyline>().size) }
    }
}
