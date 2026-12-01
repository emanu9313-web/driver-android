# TaxiGO — guía técnica y puesta en marcha

## 1. Arquitectura

La aplicación Android está escrita en Kotlin y usa Jetpack Compose. Se organiza en interfaz (`ui`), modelos/reglas de dominio (`domain`), acceso a datos (`data`) e inyección de dependencias (`di`). Firebase provee autenticación, Firestore, notificaciones push y Cloud Functions. El mapa se dibuja con OSMDroid; el cálculo de rutas usa OSRM y los nombres de lugares se buscan con el `Geocoder` de Android.

### Qué hace el backend

El backend está en `functions/src/index.ts`:

- `onRequestCreated` notifica a los conductores cercanos. Una reasignación vuelve a emitir la oferta.
- `onRideStatusUpdated`: notifica al pasajero cuando se asigna el conductor o cambia el estado del viaje.
- `onRatingCreated`: recalcula promedio y cantidad de calificaciones del conductor dentro de una transacción.
- `onDriverLocationUpdated` copia la nueva posición GPS del conductor a sus viajes activos para actualizar el mapa del pasajero.
- `getGeminiRideAdvice`: callable que genera una sugerencia textual con Vertex AI. Es una sugerencia, no una ruta GPS ni información de tráfico en tiempo real.

La app confirma la ruta y el importe antes de crear la solicitud. El precio queda fijo en COP durante todo el viaje.

## 2. Firestore: colecciones y documentos

Firestore es NoSQL: los documentos viven dentro de colecciones y no requieren un esquema relacional fijo. Los DTO Kotlin y `firestore.rules` son la referencia de los campos actuales.

| Colección/documento | Contenido y propósito |
|---|---|
| `users/{uid}` | `uid`, `name`, `email`, `phone`, `role` (`PASAJERO`, `CONDUCTOR`, `ADMIN`), `photoUrl`, `createdAtMillis`. Perfil y rol de acceso. |
| `drivers/{uid}` | `uid`, datos personales y del vehículo, `isOnline`, `isApproved`, `isSuspended`, `ratingAverage`, `ratingCount`, `location` (latitud, longitud, dirección, geohash). Disponibilidad, ubicación y perfil del conductor. |
| `rides/{rideId}` | IDs y datos del pasajero/conductor, `pickupLocation`, `destinationLocation`, `driverLocation`, `category`, `status`, tarifa, distancia, ETA, fechas, cancelación y `isRated`. Solicitud, seguimiento e historial del viaje. |
| `ratings/{ratingId}` | `rideId`, `passengerId`, `driverId`, `score`, `comment`, `createdAtMillis`. Opinión del pasajero; una función agrega el promedio al perfil del conductor. |
| `deviceTokens/{uid}` | Guarda el token FCM más reciente de la cuenta y la fecha de actualización. Solo la cuenta puede escribirlo y el backend lo lee para enviar avisos. |

En las nuevas calificaciones, el identificador del documento coincide con el del viaje. Las reglas admiten una puntuación de 1 a 5 del pasajero que completó ese viaje.

Estados de viaje: `SEARCHING` → `DRIVER_ASSIGNED` → `DRIVER_EN_ROUTE` → `ARRIVED` → `IN_PROGRESS` → `COMPLETED`; también puede terminar en `CANCELLED`.

Las reglas e índices se mantienen en `firestore.rules` y `firestore.indexes.json`. Las reglas deben desplegarse al mismo proyecto Firebase que la app.

## 3. Requisitos previos

- Android Studio, SDK Android 35 y JDK 21 para el daemon de Gradle. La app genera bytecode para Java 11.
- Un proyecto Firebase con Authentication (correo/contraseña), Cloud Firestore y Cloud Messaging habilitados.
- Node.js 22 y Firebase CLI para compilar/desplegar Functions. Firebase mantiene Node 18 como runtime obsoleto; usa un runtime soportado vigente. ([Guía oficial de runtimes Firebase](https://firebase.google.com/docs/functions/manage-functions))
- Vertex AI habilitado y permisos IAM adecuados si se va a desplegar `getGeminiRideAdvice`.
- Conexión a Internet para mapas, geocodificación y rutas.

## 4. Configuración inicial

1. En Firebase Console, registra una app Android con el application ID `com.example.driver` y descarga su `google-services.json` en `app/google-services.json`. No compartas el archivo de otro proyecto.
2. Habilita Email/Password en Authentication y crea Firestore.
3. Desde la raíz del repo, vincula el proyecto correcto con `firebase login` y `firebase use --add` (o proporciona `--project ID_DEL_PROYECTO` a cada despliegue). Este repo no fija un ID de proyecto.
4. Revisa `firestore.rules` y despliega reglas e índices:

   ```bash
   firebase deploy --only firestore:rules,firestore:indexes
   ```

5. Compila e instala la app desde Android Studio, o ejecuta `./gradlew :app:assembleDebug` en macOS/Linux (`gradlew.bat :app:assembleDebug` en Windows).

## 5. Compilar y desplegar el backend

Desde la raíz del repositorio:

```bash
cd functions
npm ci
npm run build
cd ..
firebase deploy --only functions
```

Para emuladores locales, instala dependencias primero y usa `firebase emulators:start --only auth,firestore,functions`. Si el proyecto de Firebase tiene funciones o configuración de Vertex AI adicionales, ajústalas antes del despliegue. Las credenciales de Admin se administran por Firebase; no agregues claves de servicio al repositorio.

## 6. Librerías declaradas y uso

### Android

| Dependencia | Uso |
|---|---|
| Android Gradle Plugin | Compila y empaqueta la aplicación Android. |
| Kotlin Android y Compose compiler plugin | Compilación Kotlin y generación de UI Compose. |
| Google Services Gradle plugin | Lee la configuración Firebase de `google-services.json`. |
| KAPT | Procesa anotaciones para Hilt. |
| Hilt Android / compiler / navigation-compose | Inyección de dependencias en app y ViewModels/navegación. |
| Jetpack Compose UI, Graphics, Material 3, Icons, Preview y BOM | Interfaz declarativa, componentes y versiones alineadas. |
| Activity Compose | Host Android para Compose. |
| Navigation Compose | Navegación entre pantallas. |
| Core KTX y Lifecycle Runtime KTX | Extensiones Android y APIs de ciclo de vida. |
| OSMDroid | Mapa OpenStreetMap, marcadores y geometría de la ruta. |
| Play Services Location | Ubicación GPS fusionada del dispositivo. |
| Firebase BOM | Alinea versiones de SDK Firebase Android. |
| Firebase Auth | Registro e inicio de sesión. |
| Firebase Firestore | Perfiles, viajes, conductores y calificaciones. |
| Firebase Messaging | Sincroniza el token FCM en Firestore y recibe notificaciones push en Android. |
| Coroutines Play Services | Espera de tareas Google/Firebase desde coroutines. |
| JUnit, AndroidX JUnit, Espresso y Compose UI Test | Dependencias disponibles para pruebas unitarias y de interfaz. |

### Cloud Functions

| Dependencia | Uso |
|---|---|
| `firebase-admin` | Acceso privilegiado de servidor a Firestore y Firebase Cloud Messaging. |
| `firebase-functions` | Triggers de Firestore y funciones callable HTTPS. |
| `@google-cloud/vertexai` | Llamadas a Gemini/Vertex AI desde la función callable. |
| `typescript` | Compila TypeScript a `functions/lib`. |
| `firebase-functions-test` | Herramientas para pruebas de Functions. |

## 7. Mapas y límites del servicio de rutas

El cliente consulta `https://router.project-osrm.org` para obtener geometría vial, distancia y duración. Entre las alternativas que el servicio devuelve se selecciona la de menor distancia; esto no garantiza el mínimo matemático entre todos los caminos posibles. El endpoint público es apropiado para desarrollo/demo, no ofrece SLA para producción. Para operación real, configura un proveedor con contrato o despliega OSRM propio. La ruta y el ETA no incorporan tráfico en tiempo real.

La búsqueda de direcciones usa Android `Geocoder`, cuya cobertura depende del dispositivo/proveedor. Si no se obtiene una ruta, la app informa el error y deshabilita la solicitud en vez de cotizar silenciosamente una línea recta. La función backend conserva Haversine como fallback y deja la distancia aproximada registrada.

## 8. Revisión pendiente antes de producción

- Verificar en un entorno de integración las transiciones y la aceptación simultánea de una misma solicitud por dos conductores.
- No permitir que la app cliente decida campos de negocio sensibles sin validación del backend.
- Ampliar el registro de tokens si se requiere recibir avisos en varios dispositivos de una misma cuenta.
- Añadir límites y mensajes de error a llamadas externas; sustituir el endpoint público OSRM.
- Revisar permisos y políticas de ubicación en segundo plano, privacidad y retención de datos.
- Configurar pruebas y CI; las dependencias están declaradas, pero la guía no afirma que los flujos estén verificados automáticamente.

## 9. Prueba manual del flujo principal

Para preparar el administrador de la demostración, registra una cuenta independiente y cambia su campo `role` a `ADMIN` desde la consola de Firestore en `users/{uid}`. Abre esa cuenta para aprobar al conductor. Usa dos dispositivos o emuladores para el pasajero y el conductor.

1. Registra un pasajero e inicia sesión.
2. Permite ubicación y notificaciones o selecciona el origen; busca un destino o tócalo en el mapa.
3. Espera a ver la ruta vial, distancia, duración estimada y tarifa por categoría.
4. Solicita el viaje y comprueba `rides/{rideId}` en Firestore.
5. Registra un conductor, apruébalo desde un flujo administrativo y ponlo online.
6. Acepta la solicitud, avanza los estados, completa el viaje y envía una calificación.
7. Comprueba las notificaciones, el cambio de estado y `ratingAverage`/`ratingCount`.
