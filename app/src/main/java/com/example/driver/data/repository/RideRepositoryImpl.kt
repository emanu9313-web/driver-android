package com.example.driver.data.repository

import com.example.driver.domain.model.GeoLocation
import com.example.driver.domain.model.Rating
import com.example.driver.domain.model.Ride
import com.example.driver.domain.model.RideEstimate
import com.example.driver.domain.model.RideStatus
import com.example.driver.domain.model.ServiceCategory
import com.example.driver.domain.repository.RideRepository
import com.google.firebase.firestore.FirebaseFirestore
import com.example.driver.domain.repository.RideRead
import com.example.driver.domain.repository.RideReadStatus
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RideRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : RideRepository {

    private fun <T> observeRides(query: Query, select: (List<Ride>) -> T?): Flow<RideRead<T>> = callbackFlow {
        val registration = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                trySend(RideRead(status = RideReadStatus.ERROR, message = error.rideMessage("Reintenta la consulta.")))
            } else if (snapshot != null) {
                try {
                    val rides = snapshot.documents.mapNotNull { it.toObject(RideDto::class.java)?.toDomain() }
                    val status = if (snapshot.metadata.isFromCache || snapshot.metadata.hasPendingWrites()) RideReadStatus.CACHE else RideReadStatus.SERVER
                    trySend(RideRead(select(rides), status))
                } catch (failure: RuntimeException) {
                    trySend(RideRead(status = RideReadStatus.ERROR, message = "Hay datos del viaje que no se pudieron leer."))
                }
            }
        }
        awaitClose { registration.remove() }
    }

    private fun activeRide(rides: List<Ride>) = rides.firstOrNull {
        it.status != RideStatus.COMPLETED && it.status != RideStatus.CANCELLED
    }

    override fun observeActiveRideForPassenger(passengerId: String) =
        observeRides(firestore.collection("rides").whereEqualTo("passengerId", passengerId), ::activeRide)

    override fun observeActiveRideForDriver(driverId: String) =
        observeRides(firestore.collection("rides").whereEqualTo("driverId", driverId), ::activeRide)

    override fun observePendingRidesForDriver() = observeRides(firestore.collection("rideOffers")) { it }

    override fun observePassengerHistory(passengerId: String) =
        observeRides(firestore.collection("rides").whereEqualTo("passengerId", passengerId)) { rides ->
            rides.sortedByDescending { it.createdAtMillis }
        }

    override fun observeDriverHistory(driverId: String) = observeRides(
        firestore.collection("rides").whereEqualTo("driverId", driverId)
            .orderBy("createdAtMillis", Query.Direction.DESCENDING)
    ) { it }

    override fun observeAllRidesAdmin(): Flow<List<Ride>> = callbackFlow {
        val subscription = firestore.collection("rides")
            .orderBy("createdAtMillis", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val rides = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(RideDto::class.java)?.toDomain()
                } ?: emptyList()
                trySend(rides)
            }
        awaitClose { subscription.remove() }
    }

    private fun offer(ride: Ride): Map<String, Any> {
        return mapOf("id" to ride.id, "passengerId" to ride.passengerId,
            "pickupLocation" to GeoLocationDto.fromDomain(ride.pickupLocation), "destinationLocation" to GeoLocationDto.fromDomain(ride.destinationLocation),
            "category" to ride.category.name, "estimatedFare" to ride.estimatedFare,
            "estimatedDistanceKm" to ride.estimatedDistanceKm, "estimatedEtaSeconds" to ride.estimatedEtaSeconds)
    }

    override suspend fun requestRide(
        passengerId: String,
        passengerName: String,
        passengerPhone: String,
        pickup: GeoLocation,
        destination: GeoLocation,
        category: ServiceCategory,
        estimate: RideEstimate
    ): Result<Ride> = runCatching {
        val rideId = UUID.randomUUID().toString()
        val ride = Ride(
            id = rideId,
            fixedFare = true,
            passengerId = passengerId,
            passengerName = passengerName,
            passengerPhone = passengerPhone,
            pickupLocation = pickup,
            destinationLocation = destination,
            category = category,
            status = RideStatus.SEARCHING,
            estimatedFare = estimate.fareCop,
            estimatedDistanceKm = estimate.distanceKm,
            estimatedEtaSeconds = estimate.etaSeconds,
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis()
        )

        val lock = firestore.collection("passengerTrips").document(passengerId)
        firestore.runTransaction { tx ->
            check(tx.get(lock).getString("rideId") == null) { "Ya tienes un viaje activo." }
            tx.set(firestore.collection("rideOffers").document(rideId), offer(ride))
            tx.set(lock, mapOf("rideId" to rideId))
            tx.set(firestore.collection("rides").document(rideId), RideDto.fromDomain(ride))
        }.await()

        ride
    }

    override suspend fun acceptRide(rideId: String, driverId: String): Result<Unit> = runCatching {
        val driverRef = firestore.collection("drivers").document(driverId)
        val rideRef = firestore.collection("rides").document(rideId)
        firestore.runTransaction { transaction ->
            val driverDoc = transaction.get(driverRef)
            check(driverDoc.getString("activeRideId") == null) { "Ya tienes un viaje activo" }
            val driverProfile = driverDoc.toObject(DriverDto::class.java)?.toDomain()
                ?: throw IllegalStateException("Perfil de conductor no encontrado")
            val offerRef = firestore.collection("rideOffers").document(rideId)
            val ride = transaction.get(offerRef).toObject(RideDto::class.java)?.toDomain()
                ?: throw IllegalStateException("Solicitud no encontrada")
            check(ride.status == RideStatus.SEARCHING && ride.driverId == null) {
                "La solicitud ya fue tomada por otro conductor"
            }
            check(driverProfile.isOnline && driverProfile.isApproved && !driverProfile.isSuspended) {
                "Debes estar aprobado y en línea para aceptar un servicio"
            }

            val assignment = firestore.collection("rideAssignments").document()
            transaction.delete(offerRef)
            transaction.set(assignment, mapOf(
                "rideId" to rideId, "driverId" to driverId, "passengerId" to ride.passengerId,
                "status" to "ACTIVE", "acceptedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            ))
            transaction.update(driverRef, "activeRideId", rideId)
            transaction.update(rideRef, mapOf(
                "assignmentId" to assignment.id,
                "driverId" to driverId,
                "driverName" to driverProfile.name,
                "driverPhone" to driverProfile.phone,
                "vehiclePlate" to driverProfile.vehiclePlate,
                "vehicleModel" to driverProfile.vehicleModel,
                "driverLocation" to GeoLocationDto.fromDomain(driverProfile.location),
                "status" to RideStatus.DRIVER_ASSIGNED.name,
                "updatedAtMillis" to System.currentTimeMillis()
            ))
        }.await()
    }

    override suspend fun updateRideStatus(rideId: String, nextStatus: RideStatus): Result<Unit> =
        transition(rideId, nextStatus)

    override suspend fun cancelRide(rideId: String, reason: String): Result<Unit> =
        transition(rideId, RideStatus.CANCELLED, reason)

    override suspend fun releaseRide(rideId: String): Result<Unit> =
        transition(rideId, RideStatus.SEARCHING)

    private suspend fun transition(rideId: String, status: RideStatus, reason: String? = null): Result<Unit> = runCatching {
        val ref = firestore.collection("rides").document(rideId)
        firestore.runTransaction { tx ->
            val previous = tx.get(ref)
            val current = previous.getString("status")
            if (status == RideStatus.CANCELLED) {
                if (current == RideStatus.CANCELLED.name) return@runTransaction
                check(RideStatus.entries.any { it.name == current && it.passengerCanCancel }) {
                    "Este viaje ya no admite cancelación."
                }
            }
            val driverId = previous.getString("driverId")
            val assignmentId = previous.getString("assignmentId")
            val changes = mutableMapOf<String, Any?>("status" to status.name, "updatedAtMillis" to System.currentTimeMillis())
            if (reason != null) changes["cancellationReason"] = reason
            if (status == RideStatus.COMPLETED) changes["completedAtMillis"] = System.currentTimeMillis()
            if (status == RideStatus.SEARCHING) {
                listOf("driverId", "driverName", "driverPhone", "driverLocation", "vehicleModel", "vehiclePlate", "assignmentId")
                    .forEach { changes[it] = null }
            }
            if (assignmentId != null && driverId != null && status in listOf(RideStatus.COMPLETED, RideStatus.SEARCHING, RideStatus.CANCELLED)) {
                tx.update(firestore.collection("rideAssignments").document(assignmentId), mapOf(
                    "status" to if (status == RideStatus.SEARCHING) "RELEASED" else status.name,
                    "closedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                ))
                tx.update(firestore.collection("drivers").document(driverId), "activeRideId", null)
            }
            if (previous.getBoolean("fixedFare") == true && status in listOf(RideStatus.COMPLETED, RideStatus.CANCELLED)) {
                val passengerId = checkNotNull(previous.getString("passengerId"))
                tx.update(firestore.collection("passengerTrips").document(passengerId), "rideId", null)
            }
            val offers = firestore.collection("rideOffers").document(rideId)
            if (status == RideStatus.SEARCHING) {
                tx.set(offers, offer(checkNotNull(previous.toObject(RideDto::class.java)).toDomain()))
            } else if (previous.getString("status") == RideStatus.SEARCHING.name && previous.getBoolean("fixedFare") == true) {
                tx.delete(offers)
            }
            tx.update(ref, changes)
        }.await()
        Unit
    }

    override suspend fun submitRating(rating: Rating): Result<Unit> = runCatching {
        val ratingWithId = rating.copy(id = rating.rideId)

        firestore.collection("ratings").document(rating.rideId)
            .set(RatingDto.fromDomain(ratingWithId))
            .await()
    }
}

data class RideDto(
    val id: String = "",
    val passengerId: String = "",
    val passengerName: String = "",
    val passengerPhone: String = "",
    val driverId: String? = null,
    val driverName: String? = null,
    val driverPhone: String? = null,
    val vehiclePlate: String? = null,
    val vehicleModel: String? = null,
    val pickupLocation: GeoLocationDto = GeoLocationDto(),
    val destinationLocation: GeoLocationDto = GeoLocationDto(),
    val driverLocation: GeoLocationDto? = null,
    val category: String = ServiceCategory.STANDARD.name,
    val status: String = RideStatus.SEARCHING.name,
    val fixedFare: Boolean = false,
    val completedAtMillis: Long? = null,
    val estimatedFare: Double = 0.0,
    val estimatedDistanceKm: Double = 0.0,
    val estimatedEtaSeconds: Long = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val cancellationReason: String? = null,
    @get:com.google.firebase.firestore.PropertyName("isRated")
    val isRated: Boolean = false
) {
    fun toDomain() = Ride(
        id = id,
        passengerId = passengerId,
        passengerName = passengerName,
        passengerPhone = passengerPhone,
        driverId = driverId,
        driverName = driverName,
        driverPhone = driverPhone,
        vehiclePlate = vehiclePlate,
        vehicleModel = vehicleModel,
        pickupLocation = pickupLocation.toDomain(),
        destinationLocation = destinationLocation.toDomain(),
        driverLocation = driverLocation?.toDomain(),
        category = try { ServiceCategory.valueOf(category) } catch (e: Exception) { ServiceCategory.STANDARD },
        status = try { RideStatus.valueOf(status) } catch (e: Exception) { RideStatus.SEARCHING },
        fixedFare = fixedFare,
        completedAtMillis = completedAtMillis,
        estimatedFare = estimatedFare,
        estimatedDistanceKm = estimatedDistanceKm,
        estimatedEtaSeconds = estimatedEtaSeconds,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        cancellationReason = cancellationReason,
        isRated = isRated
    )

    companion object {
        fun fromDomain(r: Ride) = RideDto(
            id = r.id,
            passengerId = r.passengerId,
            passengerName = r.passengerName,
            passengerPhone = r.passengerPhone,
            driverId = r.driverId,
            driverName = r.driverName,
            driverPhone = r.driverPhone,
            vehiclePlate = r.vehiclePlate,
            vehicleModel = r.vehicleModel,
            pickupLocation = GeoLocationDto.fromDomain(r.pickupLocation),
            destinationLocation = GeoLocationDto.fromDomain(r.destinationLocation),
            driverLocation = r.driverLocation?.let { GeoLocationDto.fromDomain(it) },
            category = r.category.name,
            status = r.status.name,
            fixedFare = r.fixedFare,
            completedAtMillis = r.completedAtMillis,
            estimatedFare = r.estimatedFare,
            estimatedDistanceKm = r.estimatedDistanceKm,
            estimatedEtaSeconds = r.estimatedEtaSeconds,
            createdAtMillis = r.createdAtMillis,
            updatedAtMillis = r.updatedAtMillis,
            cancellationReason = r.cancellationReason,
            isRated = r.isRated
        )
    }
}

data class RatingDto(
    val id: String = "",
    val rideId: String = "",
    val passengerId: String = "",
    val driverId: String = "",
    val score: Int = 5,
    val comment: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun toDomain() = Rating(id, rideId, passengerId, driverId, score, comment, createdAtMillis)

    companion object {
        fun fromDomain(r: Rating) = RatingDto(
            id = r.id,
            rideId = r.rideId,
            passengerId = r.passengerId,
            driverId = r.driverId,
            score = r.score,
            comment = r.comment,
            createdAtMillis = r.createdAtMillis
        )
    }
}
