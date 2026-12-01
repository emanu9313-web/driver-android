package com.example.driver.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class RidePricingTest {
    @Test
    fun `route estimate preserves routed distance and duration`() {
        val estimate = RidePricing.estimate(
            distanceKm = 7.25,
            durationSeconds = 1_140,
            category = ServiceCategory.STANDARD
        )

        assertEquals(7.25, estimate.distanceKm, 0.001)
        assertEquals(1_140, estimate.etaSeconds)
        assertEquals(12_200.0, estimate.fareCop, 0.001)
    }

    @Test
    fun `straight line fallback has a minimum distance`() {
        val samePlace = GeoLocation(4.6097, -74.0817)
        val estimate = RidePricing.estimate(samePlace, samePlace, ServiceCategory.COMFORT)

        assertEquals(1.0, estimate.distanceKm, 0.001)
        assertEquals(180, estimate.etaSeconds)
    }
}
