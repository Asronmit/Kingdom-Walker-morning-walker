"use strict";

const crypto = require("crypto");
const admin = require("firebase-admin");
const { google } = require("googleapis");
const { HttpsError } = require("firebase-functions/v2/https");
const { SUBSCRIPTION_PRODUCTS, ANTI_CHEAT } = require("./constants");

const FieldValue = admin.firestore.FieldValue;

/**
 * Verifies a Google Play subscription purchase token against the Google Play Developer API
 * (androidpublisher v3 purchases.subscriptionsv2.get) using Application Default Credentials
 * or a configured service account authorized in Google Play Console.
 *
 * Requires the Firebase Blaze plan because Cloud Functions make outbound requests to
 * https://androidpublisher.googleapis.com.
 */
async function verifyPlaySubscriptionHandler(db, uid, data) {
  const productId = String((data && data.productId) || "").trim();
  const purchaseToken = String((data && data.purchaseToken) || "").trim();
  const plan = SUBSCRIPTION_PRODUCTS[productId];

  if (!plan) {
    throw new HttpsError("invalid-argument", "Unrecognized subscription product ID.");
  }
  if (purchaseToken.length < 16 || purchaseToken.length > 2048) {
    throw new HttpsError("invalid-argument", "Invalid Google Play purchase token.");
  }

  // Authenticate with Google Play Developer API
  const auth = new google.auth.GoogleAuth({
    scopes: ["https://www.googleapis.com/auth/androidpublisher"],
  });
  const androidPublisher = google.androidpublisher({ version: "v3", auth });

  let subscriptionData;
  try {
    const response = await androidPublisher.purchases.subscriptionsv2.get({
      packageName: ANTI_CHEAT.ANDROID_PACKAGE_NAME,
      token: purchaseToken,
    });
    subscriptionData = response.data;
  } catch (err) {
    throw new HttpsError(
      "failed-precondition",
      `Google Play verification failed: ${err && err.message ? err.message : "Unable to verify purchase token"}`
    );
  }

  const state = subscriptionData && subscriptionData.subscriptionState;
  const activeStates = new Set([
    "SUBSCRIPTION_STATE_ACTIVE",
    "SUBSCRIPTION_STATE_IN_GRACE_PERIOD",
  ]);
  const isActive = activeStates.has(state);

  const lineItems = Array.isArray(subscriptionData && subscriptionData.lineItems)
    ? subscriptionData.lineItems
    : [];
  const matchedItem = lineItems.find((item) => item.productId === productId) || lineItems[0];
  const expiryTimeIso = matchedItem && matchedItem.expiryTime;
  const expiresAtMillis = expiryTimeIso ? Date.parse(expiryTimeIso) : 0;

  if (!isActive || (expiresAtMillis > 0 && expiresAtMillis < Date.now())) {
    throw new HttpsError("failed-precondition", "Google Play subscription is not active or has expired.");
  }

  const tokenHash = crypto.createHash("sha256").update(purchaseToken).digest("hex");
  const receiptRef = db.collection("playSubscriptionReceipts").doc(tokenHash);
  const userRef = db.collection("users").doc(uid);
  const nowTs = FieldValue.serverTimestamp();

  return db.runTransaction(async (tx) => {
    const [receiptSnap, userSnap] = await Promise.all([tx.get(receiptRef), tx.get(userRef)]);
    if (!userSnap.exists) {
      throw new HttpsError("not-found", "User profile not found.");
    }
    if (receiptSnap.exists && receiptSnap.data().userId !== uid) {
      throw new HttpsError("permission-denied", "This subscription receipt is already linked to another account.");
    }

    tx.set(receiptRef, {
      userId: uid,
      productId,
      plan,
      platform: "android",
      expiresAtMillis,
      status: state,
      verifiedAt: nowTs,
    });

    tx.update(userRef, {
      subscriptionActive: true,
      subscriptionTier: "PRO",
      subscriptionPlan: plan,
      subscriptionExpiresAtMillis: expiresAtMillis,
      updatedAt: nowTs,
    });

    tx.set(userRef.collection("notifications").doc(), {
      userId: uid,
      type: "SUBSCRIPTION",
      title: "Kingdom Pro Activated",
      message: `Your ${plan} ad-free Kingdom Pro subscription has been verified.`,
      read: false,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    return {
      verified: true,
      subscriptionActive: true,
      subscriptionTier: "PRO",
      subscriptionPlan: plan,
      expiresAtMillis,
    };
  });
}

module.exports = {
  verifyPlaySubscriptionHandler,
};
