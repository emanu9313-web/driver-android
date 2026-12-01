package com.example.driver.domain.repository

import com.example.driver.domain.model.GeoLocation
import com.example.driver.domain.model.Rating
import com.example.driver.domain.model.Ride
import com.example.driver.domain.model.RideStatus
import com.example.driver.domain.model.RideEstimate
import com.example.driver.domain.model.ServiceCategory
import kotlinx.coroutines.flow.Flow

enum class RideReadStatus { LOADING, SERVER, CACHE, ERROR }

data class RideRead<T>(
    val data: T? = null,
    val status: RideReadStatus = RideReadStatus.LOADING,
    val message: String? = null
)

interface RideRepository {
    fun observeActiveRideForPassenger(passengerId: String): Flow<RideRead<Ride>>
    fun observePendingRidesForDriver(): Flow<RideRead<List<Ride>>>
    fun observeActiveRideForDriver(driverId: String): Flow<RideRead<Ride>>
    fun observePassengerHistory(passengerId: String): Flow<RideRead<List<Ride>>>
    fun observeDriverHistory(driverId: String): Flow<RideRead<List<Ride>>>
    fun observeAllRidesAdmin(): Flow<List<Ride>>

    suspend fun requestRide(
        passengerId: String,
        passengerName: String,
        passengerPhone: String,
        pickup: GeoLocation,
        destination: GeoLocation,
        category: ServiceCategory,
        estimate: RideEstimate
    ): Result<Ride>

    suspend fun acceptRide(rideId: String, driverId: String): Result<Unit>
    suspend fun updateRideStatus(rideId: String, nextStatus: RideStatus): Result<Unit>
    suspend fun releaseRide(rideId: String): Result<Unit>
    suspend fun cancelRide(rideId: String, reason: String): Result<Unit>
    suspend fun submitRating(rating: Rating): Result<Unit>
}
