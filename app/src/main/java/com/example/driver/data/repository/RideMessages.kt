package com.example.driver.data.repository

import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code

internal fun Throwable.rideMessage(fallback: String): String {
    val validation = generateSequence(this) { it.cause }.filterIsInstance<IllegalStateException>().firstOrNull()
    if (validation != null) return validation.message ?: fallback
    return when ((this as? FirebaseFirestoreException)?.code) {
        Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> "No se pudo conectar con el servidor. Revisa tu conexión y vuelve a intentarlo."
        Code.PERMISSION_DENIED -> "Tu cuenta ya no tiene acceso a esta operación. Actualiza los datos del viaje."
        Code.UNAUTHENTICATED -> "Vuelve a iniciar sesión para continuar."
        Code.ABORTED, Code.NOT_FOUND -> "El viaje cambió. Revisa su estado antes de continuar."
        Code.FAILED_PRECONDITION -> "El servidor no pudo completar la operación con el estado actual."
        else -> fallback
    }
}
