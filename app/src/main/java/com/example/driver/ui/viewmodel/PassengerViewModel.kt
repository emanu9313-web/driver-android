package com.example.driver.ui.viewmodel

import com.example.driver.data.repository.rideMessage
import kotlinx.coroutines.flow.map
import com.example.driver.domain.repository.RideReadStatus
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.driver.domain.model.GeoLocation
import com.example.driver.domain.model.Rating
import com.example.driver.domain.model.Ride
import com.example.driver.domain.model.RideEstimate
import com.example.driver.domain.model.RidePricing
import com.example.driver.domain.model.ServiceCategory
import com.example.driver.domain.model.User
import com.example.driver.domain.repository.AuthRepository
import com.example.driver.domain.repository.RideRepository
import com.example.driver.location.LocationService
import com.example.driver.location.DrivingRoute
import com.example.driver.location.RouteService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PassengerViewModel @Inject constructor(
    application: Application,
    private val authRepository: AuthRepository,
    private val rideRepository: RideRepository
) : AndroidViewModel(application) {

    data class RideRequestState(
        val isSubmitting: Boolean = false,
        val error: String? = null
    )

    data class RouteState(
        val route: DrivingRoute? = null,
        val isLoading: Boolean = false,
        val error: String? = null,
        val origin: GeoLocation? = null,
        val destination: GeoLocation? = null
    )

    private val _rideRequestState = MutableStateFlow(RideRequestState())
    val rideRequestState: StateFlow<RideRequestState> = _rideRequestState.asStateFlow()

    private val locationService = LocationService(application)
    private val routeService = RouteService()
    private val _routeState = MutableStateFlow(RouteState(isLoading = true))
    val routeState: StateFlow<RouteState> = _routeState.asStateFlow()
    private var routeJob: Job? = null
    private var searchJob: Job? = null

    private val _pickupLocation = MutableStateFlow(
        GeoLocation(4.6097, -74.0817, "Plaza Central - Centro")
    )
    private val _pickupConfirmed = MutableStateFlow(false)
    val pickupConfirmed = _pickupConfirmed.asStateFlow()
    private var gpsJob: Job? = null
    val pickupLocation: StateFlow<GeoLocation> = _pickupLocation.asStateFlow()

    private val _destinationLocation = MutableStateFlow(
        GeoLocation(4.6560, -74.0595, "Zona Rosa - Chapinero")
    )
    val destinationLocation: StateFlow<GeoLocation> = _destinationLocation.asStateFlow()

    private val _selectedCategory = MutableStateFlow(ServiceCategory.STANDARD)
    val selectedCategory: StateFlow<ServiceCategory> = _selectedCategory.asStateFlow()

    private val _searchResults = MutableStateFlow<List<GeoLocation>>(emptyList())
    val searchResults: StateFlow<List<GeoLocation>> = _searchResults.asStateFlow()

    val currentUser: StateFlow<User?> = authRepository.observeAuthState()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val subscriptions = RideSubscriptions(viewModelScope)
    private val owner = authRepository.observeAuthState().map { it?.uid }
    fun retryRideReads() = subscriptions.retry()
    val activeRide = subscriptions.observe(owner, rideRepository::observeActiveRideForPassenger)

    val passengerHistory = subscriptions.observe(owner, rideRepository::observePassengerHistory)

    init {
        refreshRoute()
    }

    fun fetchCurrentGpsLocation() {
        gpsJob?.cancel()
        gpsJob = viewModelScope.launch {
            val gps = locationService.getCurrentGpsLocation()
            if (gps != null) {
                _pickupConfirmed.value = true
                _pickupLocation.value = gps
                refreshRoute()
            } else _rideRequestState.value = RideRequestState(error = "No se pudo obtener tu ubicación. Revisa el permiso y activa el GPS.")
        }
    }

    fun searchAddress(query: String) {
        searchJob?.cancel()
        if (query.trim().length < 3) {
            _searchResults.value = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(350)
            _searchResults.value = locationService.searchAddressByName(query)
        }
    }

    private var destinationJob: Job? = null
    private val _resolvingDestination = MutableStateFlow(false)
    val resolvingDestination = _resolvingDestination.asStateFlow()

    fun selectMapPoint(point: GeoLocation, pickup: Boolean) {
        if (pickup) {
            gpsJob?.cancel()
            _pickupConfirmed.value = false
            gpsJob = viewModelScope.launch {
                val name = locationService.getAddressFromCoordinates(point.latitude, point.longitude)
                _pickupLocation.value = point.copy(addressName = name)
                _pickupConfirmed.value = true
                refreshRoute()
            }
        } else {
            destinationJob?.cancel()
            _resolvingDestination.value = true
            destinationJob = viewModelScope.launch {
                val name = locationService.getAddressFromCoordinates(point.latitude, point.longitude)
                _destinationLocation.value = point.copy(addressName = name)
                _resolvingDestination.value = false
                refreshRoute()
            }
        }
    }

    fun setPickup(loc: GeoLocation) {
        gpsJob?.cancel()
        _pickupLocation.value = loc
        _pickupConfirmed.value = true
        refreshRoute()
    }
    fun setDestination(loc: GeoLocation) {
        destinationJob?.cancel()
        _resolvingDestination.value = false
        _destinationLocation.value = loc
        refreshRoute()
    }
    fun setCategory(category: ServiceCategory) { _selectedCategory.value = category }

    fun estimate(category: ServiceCategory): RideEstimate =
        routeState.value.route
            ?.takeIf { routeState.value.origin == _pickupLocation.value && routeState.value.destination == _destinationLocation.value }
            ?.let { RidePricing.estimate(it.distanceKm, it.durationSeconds, category) }
            ?: RidePricing.estimate(_pickupLocation.value, _destinationLocation.value, category)

    private fun refreshRoute() {
        val pickup = _pickupLocation.value
        val destination = _destinationLocation.value
        loadRouteFor(pickup, destination)
    }

    fun loadRouteFor(pickup: GeoLocation, destination: GeoLocation) {
        val current = _routeState.value
        if (current.origin == pickup && current.destination == destination &&
            (current.route != null || current.isLoading)
        ) return
        routeJob?.cancel()
        _routeState.value = RouteState(isLoading = true, origin = pickup, destination = destination)
        routeJob = viewModelScope.launch {
            val route = routeService.getShortestDrivingRoute(pickup, destination)
            _routeState.value = if (route != null) {
                RouteState(route = route, origin = pickup, destination = destination)
            } else {
                RouteState(error = "No se pudo calcular la ruta. Revisa tu conexión e inténtalo de nuevo.", origin = pickup, destination = destination)
            }
        }
    }

    fun requestRide(destinationReference: String) {
        if (_resolvingDestination.value || !_pickupConfirmed.value || _rideRequestState.value.isSubmitting || activeRide.value.status != RideReadStatus.SERVER || activeRide.value.data != null) return
        val user = currentUser.value
        if (user == null) {
            _rideRequestState.value = RideRequestState(error = "Inicia sesión para solicitar un viaje.")
            return
        }
        val pickup = _pickupLocation.value
        val destination = _destinationLocation.value
        val route = routeState.value.route
        if (route == null || routeState.value.origin != pickup || routeState.value.destination != destination) {
            _rideRequestState.value = RideRequestState(error = "Espera a que se calcule una ruta válida antes de solicitar el viaje.")
            return
        }
        if (pickup.latitude == destination.latitude && pickup.longitude == destination.longitude) {
            _rideRequestState.value = RideRequestState(error = "El origen y el destino deben ser distintos.")
            return
        }

        viewModelScope.launch {
            dismissCancellation()
            _rideRequestState.value = RideRequestState(isSubmitting = true)
            val result = rideRepository.requestRide(
                passengerId = user.uid,
                passengerName = user.name,
                passengerPhone = user.phone,
                pickup = pickup,
                destination = if (destinationReference.isBlank()) destination else destination.copy(
                    addressName = listOf(destination.addressName, destinationReference.trim()).joinToString(", ")
                ),
                category = _selectedCategory.value,
                estimate = RidePricing.estimate(route.distanceKm, route.durationSeconds, _selectedCategory.value)
            )
            _rideRequestState.value = result.fold(
                onSuccess = { RideRequestState() },
                onFailure = { error ->
                    RideRequestState(error = error.rideMessage("No se pudo guardar el viaje."))
                }
            )
        }
    }

    data class Cancellation(val rideId: String, val error: String? = null, val confirmed: Boolean = false)
    private val _cancellation = MutableStateFlow<Cancellation?>(null)
    val cancellation = _cancellation.asStateFlow()

    fun cancelActiveRide(rideId: String) {
        val ride = activeRide.value.data ?: return
        if (ride.id != rideId || !ride.status.passengerCanCancel) return
        if (_cancellation.value?.let { it.rideId == rideId && it.error == null } == true) return
        _cancellation.value = Cancellation(rideId)
        viewModelScope.launch {
            _cancellation.value = rideRepository.cancelRide(rideId, "Cancelado por el pasajero").fold(
                onSuccess = { Cancellation(rideId, confirmed = true) },
                onFailure = { Cancellation(rideId, error = it.rideMessage("No se pudo cancelar el viaje. Inténtalo de nuevo.")) }
            )
        }
    }

    fun dismissCancellation() {
        if (_cancellation.value?.confirmed == true) _cancellation.value = null
    }

    fun submitRating(ride: Ride, score: Int, comment: String) {
        val driverId = ride.driverId ?: return
        val userId = authRepository.currentUserId ?: return
        viewModelScope.launch {
            val rating = Rating(
                rideId = ride.id,
                passengerId = userId,
                driverId = driverId,
                score = score,
                comment = comment
            )
            rideRepository.submitRating(rating)
        }
    }
}
