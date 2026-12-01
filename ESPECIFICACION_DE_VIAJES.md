# TaxiGO | Especificación del servicio de transporte

**Especificación de entrega · 24 de noviembre de 2026**

El objetivo de la primera entrega es que un pasajero solicite un taxi, un único conductor acepte, ambos sigan el mismo viaje y puedan consultar su resultado después de cerrar la app. Esta revisión se basa en el código local. La operación con dos dispositivos y la configuración desplegada de Firebase quedan pendientes de verificación.

## Alcance funcional

| Área | Base del proyecto | Requisito de entrega |
|---|---|---|
| Acceso | Registro y login con Firebase. La navegación abre una pantalla distinta para pasajero, conductor o administrador según el perfil. | Hacer visible «Entrar como conductor» desde el inicio. Usar la misma cuenta y validar el rol guardado. Mostrar al conductor si su aprobación está pendiente o su cuenta está suspendida. |
| Pasajero | Selección de destino por búsqueda o mapa, recogida por GPS, ruta por calles y cotización en COP según distancia y categoría. | Antes de confirmar, mostrar origen, destino, kilómetros, duración y precio. Explicar cuándo falta permiso de ubicación o no se encuentra una ruta. Evitar solicitudes duplicadas por doble toque o reintento. |
| Conductor | Panel con disponibilidad, solicitudes pendientes, aceptación y avance del viaje. Hay seguimiento de ubicación y funciones de administración. | Distinguir disponible, ocupado y desconectado. Presentar una oferta con zona de recogida, destino aproximado, distancia y tarifa. Permitir aceptarla o dejarla pasar sin cancelar la solicitud del pasajero. |
| Asignación | La aceptación usa una transacción sobre el viaje en Firestore. Comprueba que siga libre y que el conductor esté aprobado, conectado y habilitado. | Registrar la asignación en su propia colección y garantizar también que un conductor no pueda tomar dos viajes activos al mismo tiempo. |
| Historial | La navegación ya consulta viajes por pasajero o por conductor. Ambos historiales leen la colección `rides`. | Mostrar el mismo comprobante en ambas cuentas, con fecha de finalización y tarifa final. Diferenciar viaje completado de cancelado y recuperar el detalle tras reiniciar. |
| Notificaciones y calificación | Hay código para notificar solicitudes y cambios de estado, registrar puntuaciones y actualizar su promedio. | Verificar entrega en segundo plano, apertura del viaje correcto y una sola calificación por viaje. Comprobar qué funciones y reglas están desplegadas. |

## Recorrido que debe poder completar cada rol

1. **Alta.** El pasajero entra con su cuenta. El conductor registra su vehículo y placa. Un administrador aprueba o suspende su perfil. Solo un conductor aprobado puede ponerse disponible.
2. **Solicitud.** El pasajero confirma una cotización. Se crea un viaje en `SEARCHING` y se muestra «Buscando conductor». Si nadie acepta, el pasajero puede cancelar o continuar esperando. La pantalla indica si se pierde la conexión.
3. **Aceptación.** El conductor selecciona una oferta. El sistema confirma la asignación a ambas cuentas, retira la oferta de los demás conductores y muestra al pasajero nombre, vehículo, placa y ubicación del conductor asignado.
4. **Recogida y traslado.** El conductor marca «En camino», «Llegué» e «Iniciar viaje». El pasajero ve cada cambio aunque haya salido y vuelto a entrar. Solo el conductor asignado puede avanzar el viaje.
5. **Cierre.** Al pulsar «Finalizar viaje», ambos ven el resumen. El conductor vuelve a estar disponible según su preferencia. El pasajero puede calificar una vez. El importe confirmado en COP es el precio final.

Secuencia normal: `SEARCHING → DRIVER_ASSIGNED → DRIVER_EN_ROUTE → ARRIVED → IN_PROGRESS → COMPLETED`. La cancelación debe guardar quién canceló, cuándo y el motivo. Hasta ARRIVED el pasajero puede cancelar definitivamente y el conductor puede liberar el viaje. La liberación reabre la misma solicitud al mismo precio.

## Datos en Firestore

| Documento | Contenido y responsabilidad |
|---|---|
| `users/{uid}` y `drivers/{uid}` · existentes | Identidad, rol, vehículo, aprobación y disponibilidad. Añadir una referencia al viaje activo donde corresponda para impedir solicitudes o asignaciones simultáneas. |
| `rides/{rideId}` · existente | Registro común del viaje. Conservar pasajero, conductor asignado, origen, destino, categoría, distancia, duración, cotización y estado. Añadir marcas de tiempo del servidor para aceptación, inicio, finalización y cancelación, además del precio final. |
| `rideAssignments/{assignmentId}` · implementada | Vincula la solicitud aceptada con `passengerId`, `driverId`, `acceptedAt` y, al cerrar, `closedAt` y resultado. Cada aceptación crea un documento nuevo con su propio ID. El viaje referencia la asignación activa. |
| `ratings/{rideId}` · existente | Calificación vinculada al viaje completado y al conductor que lo realizó. |

La bandeja del conductor muestra solicitudes abiertas de `rides`. Al aceptar, una sola transacción debe comprobar que el viaje sigue abierto y el conductor libre, crear la asignación, vincular el conductor al viaje y marcarlo ocupado. Si dos conductores aceptan a la vez, solo uno obtiene confirmación. Al finalizar, otra transacción debe cerrar ambos documentos y liberar al conductor. Repetir una operación ya confirmada debe devolver el mismo resultado.

El historial del pasajero consulta `rides` por `passengerId` y el del conductor por `driverId`. Cada pantalla abre el detalle con el mismo `rideId`. Los viajes anteriores a esta modificación deben seguir apareciendo aunque carezcan de asignación separada, hora de cierre o precio final. En ese caso se muestra la tarifa disponible como estimada.

## Prioridades y criterios de aceptación

| Prioridad | Entrega | Cómo sabremos que funciona |
|---|---|---|
| P0 | Acceso y permisos | Una cuenta de conductor entra en su panel. Una cuenta pendiente o suspendida no puede aceptar. Un pasajero no puede cambiar su rol ni avanzar estados del conductor. |
| P0 | Solicitud, asignación y cierre | Con un pasajero y dos conductores, una solicitud produce un viaje y una asignación. Dos aceptaciones simultáneas dejan un único ganador. Dos solicitudes distintas no pueden ocupar al mismo conductor. |
| P0 | Sincronización e historial | Al terminar, ambas cuentas ven el mismo ID, trayecto, precio final y hora. Tras reiniciar, el viaje sigue visible una sola vez y ya no ocupa al conductor. Si se cancela, figura como cancelado. |
| P0 | Privacidad y recuperación | Un tercero no puede consultar el historial ni los datos de contacto de los participantes. La bandeja previa a la aceptación muestra solo los datos necesarios. Al perder la red durante una aceptación o cierre, la app informa el resultado al reconectar y evita duplicados. |
| P1 | Operación diaria | Definir radio de búsqueda y vencimiento de solicitudes, recuperar contraseña, gestionar permisos GPS y notificaciones, abrir desde una notificación y ofrecer al administrador consulta por ID de viaje para resolver incidencias. |
| P1 | Demostración sin conductores | Permitir recorrer aceptación, llegada y finalización con un conductor simulado en un entorno de prueba. Identificar los viajes de demostración y excluirlos de las ofertas y ganancias reales. |

## Decisiones de entrega

- Una cuenta conserva el rol de su perfil. El conductor debe estar aprobado y disponible.
- El precio confirmado se conserva en `estimatedFare` por compatibilidad con los historiales. Las nuevas solicitudes llevan `fixedFare = true`.
- La cancelación del conductor antes del inicio libera el viaje. La del pasajero cierra la solicitud.
- `rideOffers` publica zonas aproximadas y cotización. `passengerTrips` y el campo `activeRideId` del conductor impiden solapamientos.
- La demostración de la pantalla del pasajero es local y no genera cobros ni ofertas reales.
- Al cambiar las reglas, distribuir el APK y las funciones de la misma versión. Completar o cancelar las solicitudes pendientes antiguas antes del cambio, porque no tienen documento en la bandeja de ofertas.

## Referencias de implementación

### Comprobación reproducible

Desde la raíz del proyecto, con Java 21 y Firebase CLI, ejecutar:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
npx firebase-tools emulators:exec --only firestore --project demo-taxigo "node functions/verify-dispatch.cjs"
```

La prueba de Firestore usa cuentas de prueba y las reglas del repositorio. Confirma un viaje de 9.500 COP, rechaza un cambio de importe, asigna un conductor, rechaza una segunda aceptación y vuelve a ofrecer el viaje al liberarlo. Un segundo conductor lo recoge y lo finaliza. La prueba lee el mismo importe con la cuenta del pasajero y la del conductor final. También comprueba el bloqueo de un segundo viaje para un conductor ocupado y la cancelación definitiva por el pasajero.

Para la presentación en un teléfono, seleccionar un destino, esperar la cotización y pulsar **Simular este viaje sin solicitar taxi**. Para comprobar notificaciones, GPS e historial en el proyecto real, utilizar dos cuentas de distinto rol y publicar primero las reglas, índices y funciones de esta versión.

La navegación por rol está en `TaxiNavGraph.kt`. El flujo de trabajo del conductor está en `DriverControlScreen.kt` y `DriverViewModel.kt`. La aceptación y las consultas de historial están en `RideRepositoryImpl.kt`. Los permisos y automatizaciones se revisan en `firestore.rules` y `functions/src/index.ts`.
