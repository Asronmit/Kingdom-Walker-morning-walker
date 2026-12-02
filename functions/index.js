"use strict";

const admin = require("firebase-admin");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const {
  claimDailyCheckInHandler,
  claimStepMilestoneHandler,
  claimChallengeRewardHandler,
  claimRewardedAdHandler,
  convertCoinsToCashHandler,
  requestPayoutHandler,
  processPayoutStatusHandler,
} = require("./src/rewards");
const {
  bootstrapUserProfileHandler,
  submitWalkingSessionHandler,
  createBattleHandler,
  respondToBattleHandler,
  resolveBattleHandler,
  createAllianceHandler,
  joinAllianceHandler,
} = require("./src/gameplay");
const { verifyPlaySubscriptionHandler } = require("./src/subscriptions");

admin.initializeApp();
const db = admin.firestore();

// Enforce Firebase App Check on every callable function in production.
const CALLABLE_OPTIONS = {
  region: "us-central1",
  enforceAppCheck: process.env.ENFORCE_APP_CHECK !== "false",
  consumeAppCheckToken: false,
};

function requireAuth(request) {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Authentication is required.");
  }
  return request.auth;
}

exports.bootstrapUserProfile = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return bootstrapUserProfileHandler(db, auth, request.data);
});

exports.submitWalkingSession = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return submitWalkingSessionHandler(db, auth.uid, request.data);
});

exports.claimDailyCheckIn = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return claimDailyCheckInHandler(db, auth.uid, request.data);
});

exports.claimStepMilestone = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return claimStepMilestoneHandler(db, auth.uid, request.data);
});

exports.claimChallengeReward = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return claimChallengeRewardHandler(db, auth.uid, request.data);
});

exports.claimRewardedAd = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return claimRewardedAdHandler(db, auth.uid, request.data);
});

exports.convertCoinsToCash = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return convertCoinsToCashHandler(db, auth.uid, request.data);
});

exports.requestPayout = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return requestPayoutHandler(db, auth.uid, request.data);
});

exports.processPayoutStatus = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return processPayoutStatusHandler(db, auth, request.data);
});

exports.verifyPlaySubscription = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return verifyPlaySubscriptionHandler(db, auth.uid, request.data);
});

exports.createBattle = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return createBattleHandler(db, auth.uid, request.data);
});

exports.respondToBattle = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return respondToBattleHandler(db, auth.uid, request.data);
});

exports.resolveBattle = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return resolveBattleHandler(db, auth.uid, request.data);
});

exports.createAlliance = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return createAllianceHandler(db, auth.uid, request.data);
});

exports.joinAlliance = onCall(CALLABLE_OPTIONS, async (request) => {
  const auth = requireAuth(request);
  return joinAllianceHandler(db, auth.uid, request.data);
});
