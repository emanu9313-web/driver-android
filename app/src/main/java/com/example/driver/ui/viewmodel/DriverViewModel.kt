package com.example.driver.ui.viewmodel

import kotlinx.coroutines.flow.map
import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.driver.domain.model.DriverProfile
import com.example.driver.domain.model.GeoLocation
import com.example.driver.domain.model.Ride
import com.example.driver.domain.model.RideStatus
import com.example.driver.domain.repository.AuthRepository
import com.example.driver.domain.repository.DriverRepository
import com.example.driver.domain.repository.RideRepository
import com.example.driver.location.DriverLocationService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DriverViewModel @Inject constructor(
    application: Application,
    private val authRepository: AuthRepository,
    private val driverRepository: DriverRepository,
    private val rideRepository: RideRepository
) : AndroidViewModel(application) {

    val currentDriverId: String? get() = authRepository.currentUserId

    val driverProfile: StateFlow<DriverProfile?> = authRepository.observeAuthState()
        .flatMapLatest { user ->
            if (user != null) {
                driverRepository.observeDriverProfile(user.uid)
            } else {
                flowOf(null)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val subscriptions = RideSubscriptions(viewModelScope)
    private val owner = authRepository.observeAuthState().map { it?.uid }
    fun retryRideReads() = subscriptions.retry()
    val activeRide = subscriptions.observe(owner, rideRepository::observeActiveRideForDriver)
    val driverHistory = subscriptions.observe(owner, rideRepository::observeDriverHistory)
    val pendingRides = subscriptions.observe(driverProfile.map { driver ->
        driver?.takeIf { it.isOnline && it.isApproved && !it.isSuspended }?.uid
    }) { rideRepository.observePendingRidesForDriver() }

    fun toggleOnlineStatus(isOnline: Boolean) {
        val driverId = currentDriverId ?: return
        val app = getApplication<Application>()
        val intent = Intent(app, DriverLocationService::class.java)
            .putExtra(DriverLocationService.EXTRA_DRIVER_ID, driverId)
        if (isOnline && DriverLocationService.hasPermission(app)) {
            DriverLocationService.availabilityError.value = null
            try {
                ContextCompat.startForegroundService(app, intent)
                return
            } catch (error: RuntimeException) {
                DriverLocationService.availabilityError.value = "No se pudo iniciar la ubicación del conductor."
            }
        } else if (isOnline) {
            DriverLocationService.availabilityError.value = DriverLocationService.PERMISSION_MESSAGE
        }
        app.stopService(intent)
        viewModelScope.launch {
            driverRepository.updateOnlineStatus(driverId, false).onFailure {
                actionError.value = it.localizedMessage
            }
        }
    }

    fun updateLocation(location: GeoLocation) {
        val driverId = currentDriverId ?: return
        viewModelScope.launch {
            driverRepository.updateLocation(driverId, location)
        }
    }

    val actionError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    fun releaseRide(rideId: String) {
        viewModelScope.launch {
            actionError.value = rideRepository.releaseRide(rideId).exceptionOrNull()?.localizedMessage
        }
    }

    fun acceptRide(rideId: String) {
        if (!DriverLocationService.hasPermission(getApplication())) {
            toggleOnlineStatus(false)
            actionError.value = DriverLocationService.PERMISSION_MESSAGE
            return
        }
        val driverId = currentDriverId ?: return
        viewModelScope.launch {
            actionError.value = rideRepository.acceptRide(rideId, driverId).exceptionOrNull()?.localizedMessage
        }
    }

    fun advanceRideStatus(ride: Ride) {
        val nextStatus = when (ride.status) {
            RideStatus.SEARCHING -> RideStatus.DRIVER_ASSIGNED
            RideStatus.DRIVER_ASSIGNED -> RideStatus.DRIVER_EN_ROUTE
            RideStatus.DRIVER_EN_ROUTE -> RideStatus.ARRIVED
            RideStatus.ARRIVED -> RideStatus.IN_PROGRESS
            RideStatus.IN_PROGRESS -> RideStatus.COMPLETED
            else -> ride.status
        }
        viewModelScope.launch {
            actionError.value = rideRepository.updateRideStatus(ride.id, nextStatus).exceptionOrNull()?.localizedMessage
        }
    }
}
