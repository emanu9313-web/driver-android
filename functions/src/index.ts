import * as functions from "firebase-functions";
import * as admin from "firebase-admin";
import { onCall } from "firebase-functions/v2/https";
import { VertexAI } from "@google-cloud/vertexai";

admin.initializeApp();
const db = admin.firestore();

// Inicializar Vertex AI (Gemini) en Cloud Functions
const vertexAI = new VertexAI({ project: process.env.GCLOUD_PROJECT || "taxigo-driver-app", location: "us-central1" });

// 1. Asistente IA Gemini: Sugerencia de ruta y análisis de tráfico inteligente
export const getGeminiRideAdvice = onCall(async (request) => {
  try {
    if (!request.auth) throw new functions.https.HttpsError("unauthenticated", "Inicia sesión.");
    const model = vertexAI.preview.getGenerativeModel({ model: process.env.GEMINI_MODEL || "gemini-2.5-flash" });
    const pickup = request.data.pickupAddress || "Origen";
    const destination = request.data.destinationAddress || "Destino";
    const category = request.data.category || "STANDARD";

    const prompt = `Actúa como un despachador experto de una app de taxis. Analiza un viaje categoría ${category} desde "${pickup}" hasta "${destination}". Proporciona una recomendación de ruta en español de máximo 2 oraciones optimizada para evitar congestión vehicular.`;

    const result = await model.generateContent({ contents: [{ role: "user", parts: [{ text: prompt }] }] });
    const response = await result.response;
    const adviceText = response.candidates?.[0]?.content?.parts?.[0]?.text || "Ruta óptima principal recomendada.";

    return { success: true, advice: adviceText };
  } catch (error: any) {
    return { success: false, advice: "Siga la ruta principal recomendada por GPS." };
  }
});

// 2. Trigger al crear una solicitud de servicio (rides/{rideId})
export const onRequestCreated = functions.firestore
  .document("rides/{rideId}")
  .onCreate(async (snapshot, context) => {
    const rideId = context.params.rideId;
    const ride = snapshot.data();

    if (!ride) return;

    await notifyAvailableDrivers(rideId, ride.pickupLocation);
  });

async function notifyAvailableDrivers(rideId: string, pickup: {latitude: number; longitude: number; addressName?: string}) {
    const onlineDrivers = await db
      .collection("drivers")
      .where("isOnline", "==", true)
      .where("isApproved", "==", true)
      .where("isSuspended", "==", false)
      .get();

    const eligibleDriverIds: string[] = [];
    onlineDrivers.forEach((doc) => {
      const driver = doc.data();
      const location = driver.location;
      if (
        !driver.activeRideId && location &&
        calculateHaversineKm(pickup.latitude, pickup.longitude, location.latitude, location.longitude) <= 15
      ) {
        eligibleDriverIds.push(doc.id);
      }
    });

    const tokenSnapshots = await Promise.all(
      eligibleDriverIds.map((driverId) => db.collection("deviceTokens").doc(driverId).get())
    );
    const tokens = tokenSnapshots.map((doc) => doc.data()?.token).filter((token): token is string => Boolean(token));

    if (tokens.length > 0) {
      await admin.messaging().sendEachForMulticast({
        tokens: tokens,
        notification: {
          title: "🚖 Nueva Solicitud de Taxi",
          body: "Hay una solicitud de viaje cerca de ti.",
        },
        data: {
          rideId: rideId,
          type: "RIDE_REQUEST",
        },
      });
    }
}

// 3. Trigger al actualizar el estado de un viaje
export const onRideStatusUpdated = functions.firestore
  .document("rides/{rideId}")
  .onUpdate(async (change, context) => {
    const beforeData = change.before.data();
    const afterData = change.after.data();

    if (beforeData.status === afterData.status) return;

    if (afterData.status === "SEARCHING") {
      await notifyAvailableDrivers(context.params.rideId, afterData.pickupLocation);
    }
    const passengerId = afterData.passengerId;
    const passengerTokenDoc = await db.collection("deviceTokens").doc(passengerId).get();
    const fcmToken = passengerTokenDoc.data()?.token;

    let notificationTitle = "";
    let notificationBody = "";

    switch (afterData.status) {
      case "SEARCHING":
        notificationTitle = "Buscando otro conductor";
        notificationBody = "Tu viaje sigue disponible al precio confirmado.";
        break;
      case "DRIVER_ASSIGNED":
        notificationTitle = "✅ Taxi Asignado";
        notificationBody = `${afterData.driverName || "Tu conductor"} ha aceptado el viaje.`;
        break;
      case "DRIVER_EN_ROUTE":
        notificationTitle = "🚘 Conductor en camino";
        notificationBody = "Tu taxi se está desplazando hacia tu ubicación.";
        break;
      case "ARRIVED":
        notificationTitle = "📍 ¡Tu taxi ha llegado!";
        notificationBody = "El conductor está afuera esperándote.";
        break;
      case "IN_PROGRESS":
        notificationTitle = "🏁 Viaje iniciado";
        notificationBody = "¡Buen viaje hacia tu destino!";
        break;
      case "COMPLETED":
        notificationTitle = "🎉 Viaje finalizado";
        notificationBody = "Has llegado a tu destino. ¡No olvides calificar la atención!";
        break;
      case "CANCELLED":
        notificationTitle = "❌ Servicio cancelado";
        notificationBody = "La solicitud de servicio fue cancelada.";
        break;
    }

    if (fcmToken && notificationTitle) {
      await admin.messaging().send({
        token: fcmToken,
        notification: {
          title: notificationTitle,
          body: notificationBody,
        },
        data: {
          rideId: context.params.rideId,
          status: afterData.status,
        },
      });
    }
  });

// 4. Trigger al registrar una calificación (ratings/{ratingId})
export const onRatingCreated = functions.firestore
  .document("ratings/{ratingId}")
  .onCreate(async (snapshot) => {
    const rating = snapshot.data();
    if (!rating || !rating.driverId || !rating.rideId || !Number.isInteger(rating.score) || rating.score < 1 || rating.score > 5) return;

    const driverRef = db.collection("drivers").doc(rating.driverId);

    await db.runTransaction(async (transaction) => {
      const driverDoc = await transaction.get(driverRef);
      if (!driverDoc.exists) return;

      const rideRef = db.collection("rides").doc(rating.rideId);
      const rideDoc = await transaction.get(rideRef);
      if (!rideDoc.exists || rideDoc.get("isRated") === true) return;

      const currentAverage = driverDoc.data()?.ratingAverage || 5.0;
      const currentCount = driverDoc.data()?.ratingCount || 0;

      const newCount = currentCount + 1;
      const newAverage =
        Math.round(((currentAverage * currentCount + rating.score) / newCount) * 10) / 10;

      transaction.update(driverRef, {
        ratingAverage: newAverage,
        ratingCount: newCount,
      });
      transaction.update(rideRef, { isRated: true, updatedAtMillis: Date.now() });
    });
  });

// Mantiene la posición del conductor asignado en el viaje para el seguimiento del pasajero.
export const onDriverLocationUpdated = functions.firestore
  .document("drivers/{driverId}")
  .onUpdate(async (change, context) => {
    const before = change.before.data().location;
    const after = change.after.data().location;
    if (!after || (before?.latitude === after.latitude && before?.longitude === after.longitude)) return;

    const activeStatuses = ["DRIVER_ASSIGNED", "DRIVER_EN_ROUTE", "ARRIVED", "IN_PROGRESS"];
    const rides = await db.collection("rides").where("driverId", "==", context.params.driverId).get();
    await Promise.all(rides.docs.filter(doc => activeStatuses.includes(doc.get("status"))).map(doc =>
      db.runTransaction(async tx => {
        const current = await tx.get(doc.ref);
        if (current.get("driverId") === context.params.driverId && activeStatuses.includes(current.get("status"))) {
          tx.update(doc.ref, {driverLocation: after});
        }
      })
    ));
  });

// Función matemática auxiliar para cálculo de distancia Haversine
function calculateHaversineKm(
  lat1: number,
  lon1: number,
  lat2: number,
  lon2: number
): number {
  const R = 6371; // Radio de la Tierra en km
  const dLat = ((lat2 - lat1) * Math.PI) / 180;
  const dLon = ((lon2 - lon1) * Math.PI) / 180;
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos((lat1 * Math.PI) / 180) *
      Math.cos((lat2 * Math.PI) / 180) *
      Math.sin(dLon / 2) *
      Math.sin(dLon / 2);
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  const d = R * c;
  return Math.max(1.0, Math.round(d * 10) / 10);
}
