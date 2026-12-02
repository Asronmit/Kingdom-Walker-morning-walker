"use strict";

const admin = require("firebase-admin");
const { HttpsError } = require("firebase-functions/v2/https");
const {
  DAILY_CHECKIN_REWARDS,
  STEP_MILESTONES,
  utcEpochDay,
  levelFromXp,
  getRewardsConfig,
} = require("./constants");

const FieldValue = admin.firestore.FieldValue;

function sanitizePlatform(platform) {
  return platform === "ios" ? "ios" : "android";
}

function validateDestination(method, destination) {
  const trimmed = String(destination || "").trim();
  if (trimmed.length < 3 || trimmed.length > 120) {
    throw new HttpsError("invalid-argument", "Invalid payout destination length.");
  }
  if (method === "UPI" && !/^[a-zA-Z0-9._\-]{2,}@[a-zA-Z]{2,}$/.test(trimmed)) {
    throw new HttpsError("invalid-argument", "Enter a valid UPI ID (e.g. name@bank).");
  }
  if (method === "PAYPAL" && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmed)) {
    throw new HttpsError("invalid-argument", "Enter a valid PayPal email address.");
  }
  return trimmed;
}

async function claimDailyCheckInHandler(db, uid, data) {
  const platform = sanitizePlatform(data && data.platform);
  const today = utcEpochDay();
  const claimId = `daily_checkin_${today}`;

  const userRef = db.collection("users").doc(uid);
  const kingdomRef = db.collection("kingdoms").doc(uid);
  const claimRef = userRef.collection("rewardClaims").doc(claimId);

  return db.runTransaction(async (tx) => {
    const [userSnap, claimSnap] = await Promise.all([tx.get(userRef), tx.get(claimRef)]);
    if (!userSnap.exists) {
      throw new HttpsError("failed-precondition", "User profile not initialized.");
    }
    if (claimSnap.exists) {
      throw new HttpsError("already-exists", "Daily check-in already claimed today.");
    }

    const user = userSnap.data();
    const lastDay = Number(user.lastDailyRewardEpochDay || 0);
    if (lastDay >= today) {
      throw new HttpsError("already-exists", "Daily check-in already claimed today.");
    }

    const consecutive = lastDay === today - 1;
    const nextStreak = consecutive ? Number(user.streakDays || 0) + 1 : 1;
    const rewardIndex = (nextStreak - 1) % DAILY_CHECKIN_REWARDS.length;
    const reward = DAILY_CHECKIN_REWARDS[rewardIndex];

    const newCoins = Number(user.coins || 0) + reward.coins;
    const newXp = Number(user.xp || 0) + reward.xp;
    const newLevel = levelFromXp(newXp);
    const nowTs = FieldValue.serverTimestamp();

    tx.update(userRef, {
      coins: newCoins,
      xp: newXp,
      level: newLevel,
      streakDays: nextStreak,
      lastDailyRewardDay: reward.day,
      lastDailyRewardEpochDay: today,
      updatedAt: nowTs,
    });
    tx.set(
      kingdomRef,
      { xp: newXp, level: newLevel, updatedAt: nowTs },
      { merge: true }
    );
    tx.set(claimRef, {
      userId: uid,
      rewardKey: claimId,
      idempotencyKey: claimId,
      title: `Day ${reward.day} Daily Check-In`,
      category: "DAILY_CHECKIN",
      coinsEarned: reward.coins,
      cashEarned: 0,
      platform,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    return {
      claimId,
      day: reward.day,
      streakDays: nextStreak,
      coinsEarned: reward.coins,
      xpEarned: reward.xp,
      newCoins,
    };
  });
}

async function claimStepMilestoneHandler(db, uid, data) {
  const milestoneId = String((data && data.milestoneId) || "");
  const milestone = STEP_MILESTONES[milestoneId];
  if (!milestone) {
    throw new HttpsError("invalid-argument", "Unknown step milestone.");
  }

  const platform = sanitizePlatform(data && data.platform);
  const today = utcEpochDay();
  const claimId = `milestone_${today}_${milestone.id}`;

  const userRef = db.collection("users").doc(uid);
  const kingdomRef = db.collection("kingdoms").doc(uid);
  const claimRef = userRef.collection("rewardClaims").doc(claimId);

  return db.runTransaction(async (tx) => {
    const [userSnap, claimSnap] = await Promise.all([tx.get(userRef), tx.get(claimRef)]);
    if (!userSnap.exists) {
      throw new HttpsError("failed-precondition", "User profile not initialized.");
    }
    if (claimSnap.exists) {
      throw new HttpsError("already-exists", "Milestone already claimed today.");
    }

    const user = userSnap.data();
    const verifiedTodaySteps = Number(user.todaySteps || 0);
    if (verifiedTodaySteps < milestone.targetSteps) {
      throw new HttpsError(
        "failed-precondition",
        `Walk ${milestone.targetSteps - verifiedTodaySteps} more verified steps to unlock this reward.`
      );
    }

    const claimedKeys = Array.isArray(user.claimedMilestoneKeys) ? [...user.claimedMilestoneKeys] : [];
    if (claimedKeys.includes(claimId)) {
      throw new HttpsError("already-exists", "Milestone already claimed today.");
    }
    claimedKeys.push(claimId);
    const trimmedKeys = claimedKeys.slice(-60);

    const newCoins = Number(user.coins || 0) + milestone.coins;
    const newXp = Number(user.xp || 0) + milestone.xp;
    const newLevel = levelFromXp(newXp);
    const nowTs = FieldValue.serverTimestamp();

    tx.update(userRef, {
      coins: newCoins,
      xp: newXp,
      level: newLevel,
      claimedMilestoneKeys: trimmedKeys,
      updatedAt: nowTs,
    });
    tx.set(kingdomRef, { xp: newXp, level: newLevel, updatedAt: nowTs }, { merge: true });
    tx.set(claimRef, {
      userId: uid,
      rewardKey: claimId,
      idempotencyKey: claimId,
      title: milestone.title,
      category: "STEP_MILESTONE",
      coinsEarned: milestone.coins,
      cashEarned: 0,
      platform,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    return {
      claimId,
      coinsEarned: milestone.coins,
      xpEarned: milestone.xp,
      newCoins,
    };
  });
}

async function claimChallengeRewardHandler(db, uid, data) {
  const challengeId = String((data && data.challengeId) || "").trim();
  if (!challengeId || challengeId.length > 100) {
    throw new HttpsError("invalid-argument", "Invalid challenge ID.");
  }

  const platform = sanitizePlatform(data && data.platform);
  const userRef = db.collection("users").doc(uid);
  const kingdomRef = db.collection("kingdoms").doc(uid);
  const challengeRef = userRef.collection("challenges").doc(challengeId);
  const claimId = `quest_${challengeId}`;
  const claimRef = userRef.collection("rewardClaims").doc(claimId);

  return db.runTransaction(async (tx) => {
    const [userSnap, challengeSnap, claimSnap] = await Promise.all([
      tx.get(userRef),
      tx.get(challengeRef),
      tx.get(claimRef),
    ]);
    if (!userSnap.exists || !challengeSnap.exists) {
      throw new HttpsError("not-found", "Profile or challenge not found.");
    }
    if (claimSnap.exists || challengeSnap.data().claimed === true) {
      throw new HttpsError("already-exists", "Quest reward already claimed.");
    }

    const challenge = challengeSnap.data();
    if (Number(challenge.currentValue || 0) < Number(challenge.targetValue || 1)) {
      throw new HttpsError("failed-precondition", "Quest target not yet reached.");
    }

    const coinsEarned = Math.min(500, Math.max(0, Number(challenge.rewardCoins || 0)));
    const xpEarned = Math.min(2000, Math.max(0, Number(challenge.rewardXp || 0)));
    const user = userSnap.data();
    const newCoins = Number(user.coins || 0) + coinsEarned;
    const newXp = Number(user.xp || 0) + xpEarned;
    const newLevel = levelFromXp(newXp);
    const nowTs = FieldValue.serverTimestamp();

    tx.update(challengeRef, { claimed: true, updatedAt: nowTs });
    tx.update(userRef, { coins: newCoins, xp: newXp, level: newLevel, updatedAt: nowTs });
    tx.set(kingdomRef, { xp: newXp, level: newLevel, updatedAt: nowTs }, { merge: true });
    tx.set(claimRef, {
      userId: uid,
      rewardKey: claimId,
      idempotencyKey: claimId,
      title: String(challenge.title || "Quest Completed"),
      category: "QUEST",
      coinsEarned,
      cashEarned: 0,
      platform,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    return { claimId, coinsEarned, xpEarned, newCoins };
  });
}

async function claimRewardedAdHandler(db, uid, data) {
  const platform = sanitizePlatform(data && data.platform);
  const adNonce = String((data && data.adNonce) || "").trim();
  if (adNonce.length < 8 || adNonce.length > 128) {
    throw new HttpsError("invalid-argument", "Missing ad verification nonce.");
  }

  const config = await getRewardsConfig(db);
  const today = utcEpochDay();
  const nowMs = Date.now();
  const userRef = db.collection("users").doc(uid);

  return db.runTransaction(async (tx) => {
    const userSnap = await tx.get(userRef);
    if (!userSnap.exists) {
      throw new HttpsError("failed-precondition", "User profile not initialized.");
    }

    const user = userSnap.data();
    if (user.subscriptionActive === true) {
      throw new HttpsError("failed-precondition", "Pro subscribers enjoy an ad-free experience.");
    }

    const lastWatchAt = Number(user.lastAdWatchAtMillis || 0);
    if (nowMs - lastWatchAt < config.adCooldownMillis) {
      throw new HttpsError("resource-exhausted", "Please wait a few seconds before watching the next ad.");
    }

    const sameDay = Number(user.lastAdWatchEpochDay || 0) === today;
    const currentCount = sameDay ? Number(user.adsWatchedToday || 0) : 0;
    if (currentCount >= config.dailyAdCap) {
      throw new HttpsError("resource-exhausted", `Daily limit of ${config.dailyAdCap} rewarded ads reached.`);
    }

    const nextCount = currentCount + 1;
    const claimId = `ad_${today}_${nextCount}`;
    const claimRef = userRef.collection("rewardClaims").doc(claimId);
    const existingClaim = await tx.get(claimRef);
    if (existingClaim.exists) {
      throw new HttpsError("already-exists", "This ad reward slot was already credited.");
    }

    const coinsEarned = Number(config.coinsPerRewardedAd || 15);
    const newCoins = Number(user.coins || 0) + coinsEarned;
    const nowTs = FieldValue.serverTimestamp();

    tx.update(userRef, {
      coins: newCoins,
      adsWatchedToday: nextCount,
      lastAdWatchEpochDay: today,
      lastAdWatchAtMillis: nowMs,
      updatedAt: nowTs,
    });
    tx.set(claimRef, {
      userId: uid,
      rewardKey: claimId,
      idempotencyKey: `${claimId}_${adNonce.slice(0, 24)}`,
      title: `Watch & Earn Ad #${nextCount}`,
      category: "REWARDED_AD",
      coinsEarned,
      cashEarned: 0,
      platform,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    return {
      claimId,
      coinsEarned,
      adsWatchedToday: nextCount,
      dailyAdCap: config.dailyAdCap,
      newCoins,
    };
  });
}

async function convertCoinsToCashHandler(db, uid, data) {
  const config = await getRewardsConfig(db);
  if (!config.realMoneyWithdrawalsEnabled) {
    throw new HttpsError(
      "failed-precondition",
      config.noticeMessage || "Real-money conversions are currently disabled."
    );
  }

  const coinsToConvert = Math.floor(Number((data && data.coins) || 0));
  const minCoins = Number(config.minWithdrawalCoins || 100000);
  const coinsPerInr = Number(config.coinsPerInr || 1000);
  if (coinsToConvert < minCoins || coinsToConvert % coinsPerInr !== 0) {
    throw new HttpsError(
      "invalid-argument",
      `Minimum conversion is ${minCoins.toLocaleString()} coins in increments of ${coinsPerInr}.`
    );
  }

  const platform = sanitizePlatform(data && data.platform);
  const requestId = String((data && data.idempotencyKey) || `conv_${Date.now()}`).replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 80);
  const userRef = db.collection("users").doc(uid);
  const claimRef = userRef.collection("rewardClaims").doc(`conv_${requestId}`);

  return db.runTransaction(async (tx) => {
    const [userSnap, claimSnap] = await Promise.all([tx.get(userRef), tx.get(claimRef)]);
    if (!userSnap.exists) {
      throw new HttpsError("failed-precondition", "User profile not found.");
    }
    if (claimSnap.exists) {
      throw new HttpsError("already-exists", "Conversion already processed.");
    }

    const user = userSnap.data();
    const currentCoins = Number(user.coins || 0);
    if (currentCoins < coinsToConvert) {
      throw new HttpsError("failed-precondition", "Insufficient coin balance.");
    }

    const cashEarned = Math.round((coinsToConvert / coinsPerInr) * 100) / 100;
    const newCoins = currentCoins - coinsToConvert;
    const newCash = Math.round((Number(user.cashBalance || 0) + cashEarned) * 100) / 100;
    const newTotalEarned = Math.round((Number(user.totalCashEarned || 0) + cashEarned) * 100) / 100;
    const nowTs = FieldValue.serverTimestamp();

    tx.update(userRef, {
      coins: newCoins,
      cashBalance: newCash,
      totalCashEarned: newTotalEarned,
      updatedAt: nowTs,
    });
    tx.set(claimRef, {
      userId: uid,
      rewardKey: `conv_${requestId}`,
      idempotencyKey: requestId,
      title: `Converted ${coinsToConvert.toLocaleString()} Coins`,
      category: "COIN_CONVERSION",
      coinsEarned: 0,
      cashEarned,
      platform,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    return { coinsConverted: coinsToConvert, cashEarned, newCoins, newCashBalance: newCash };
  });
}

async function requestPayoutHandler(db, uid, data) {
  const config = await getRewardsConfig(db);
  if (!config.realMoneyWithdrawalsEnabled) {
    throw new HttpsError(
      "failed-precondition",
      config.noticeMessage || "Cash withdrawals are currently disabled until backend verification is complete."
    );
  }

  const method = String((data && data.payoutMethod) || "");
  if (!["UPI", "PAYPAL", "BANK", "GIFT_CARD"].includes(method)) {
    throw new HttpsError("invalid-argument", "Unsupported payout method.");
  }

  const destination = validateDestination(method, data && data.payoutDestination);
  const currency = data && data.currency === "USD" ? "USD" : "INR";
  const platform = sanitizePlatform(data && data.platform);
  const minCoins = Number(config.minWithdrawalCoins || 100000);
  const coinsPerInr = Number(config.coinsPerInr || 1000);
  const minCash = minCoins / coinsPerInr;

  const requestedCash = Math.round(Number((data && data.cashAmount) || 0) * 100) / 100;
  if (!Number.isFinite(requestedCash) || requestedCash < minCash || requestedCash > 100000) {
    throw new HttpsError("invalid-argument", `Minimum withdrawal is ₹${minCash.toFixed(0)} (${minCoins.toLocaleString()} coins).`);
  }

  const userRef = db.collection("users").doc(uid);
  const payoutRef = db.collection("payoutRequests").doc();
  const notifRef = userRef.collection("notifications").doc();

  return db.runTransaction(async (tx) => {
    const userSnap = await tx.get(userRef);
    if (!userSnap.exists) {
      throw new HttpsError("failed-precondition", "User profile not found.");
    }
    const user = userSnap.data();
    const currentCash = Number(user.cashBalance || 0);
    if (currentCash < requestedCash) {
      throw new HttpsError("failed-precondition", "Insufficient cash balance.");
    }

    const newCash = Math.round((currentCash - requestedCash) * 100) / 100;
    const coinsEquivalent = Math.round(requestedCash * coinsPerInr);
    const nowTs = FieldValue.serverTimestamp();

    tx.update(userRef, { cashBalance: newCash, updatedAt: nowTs });
    tx.set(payoutRef, {
      userId: uid,
      userName: String(user.fullName || "Walker"),
      userEmail: user.email || null,
      payoutMethod: method,
      payoutDestination: destination,
      coinsRedeemed: coinsEquivalent,
      cashAmount: requestedCash,
      currency,
      status: "PENDING",
      platform,
      createdAt: nowTs,
      updatedAt: nowTs,
    });
    tx.set(notifRef, {
      userId: uid,
      type: "PAYOUT",
      title: "Withdrawal Request Submitted",
      message: `Your ₹${requestedCash.toFixed(2)} ${method} withdrawal is pending admin review.`,
      read: false,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    return { payoutId: payoutRef.id, status: "PENDING", remainingCashBalance: newCash };
  });
}

async function processPayoutStatusHandler(db, auth, data) {
  if (!auth || !auth.token || auth.token.admin !== true) {
    throw new HttpsError("permission-denied", "Administrator privileges are required to update payout statuses.");
  }

  const payoutId = String((data && data.payoutId) || "").trim();
  const nextStatus = String((data && data.status) || "");
  const rejectionReason = String((data && data.rejectionReason) || "").trim().slice(0, 200);

  if (!payoutId || !["APPROVED", "PAID", "REJECTED"].includes(nextStatus)) {
    throw new HttpsError("invalid-argument", "Invalid payoutId or target status.");
  }

  const payoutRef = db.collection("payoutRequests").doc(payoutId);

  return db.runTransaction(async (tx) => {
    const payoutSnap = await tx.get(payoutRef);
    if (!payoutSnap.exists) {
      throw new HttpsError("not-found", "Payout request not found.");
    }
    const payout = payoutSnap.data();
    if (payout.status === "PAID" || payout.status === "REJECTED") {
      throw new HttpsError("failed-precondition", `Payout is already in terminal state ${payout.status}.`);
    }

    const userRef = db.collection("users").doc(payout.userId);
    const userSnap = await tx.get(userRef);
    const nowTs = FieldValue.serverTimestamp();

    tx.update(payoutRef, {
      status: nextStatus,
      reviewedBy: auth.uid,
      reviewedAt: nowTs,
      rejectionReason: nextStatus === "REJECTED" ? rejectionReason || "Rejected during review" : null,
      updatedAt: nowTs,
    });

    if (nextStatus === "REJECTED" && userSnap.exists) {
      const refund = Number(payout.cashAmount || 0);
      const restoredCash = Math.round((Number(userSnap.data().cashBalance || 0) + refund) * 100) / 100;
      tx.update(userRef, { cashBalance: restoredCash, updatedAt: nowTs });
    }

    if (userSnap.exists) {
      const notifRef = userRef.collection("notifications").doc();
      tx.set(notifRef, {
        userId: payout.userId,
        type: "PAYOUT",
        title: `Payout ${nextStatus}`,
        message:
          nextStatus === "REJECTED"
            ? `Your ₹${Number(payout.cashAmount || 0).toFixed(2)} payout was rejected and refunded to your wallet.`
            : `Your ₹${Number(payout.cashAmount || 0).toFixed(2)} payout status is now ${nextStatus}.`,
        read: false,
        createdAt: nowTs,
        updatedAt: nowTs,
      });
    }

    return { payoutId, status: nextStatus };
  });
}

module.exports = {
  claimDailyCheckInHandler,
  claimStepMilestoneHandler,
  claimChallengeRewardHandler,
  claimRewardedAdHandler,
  convertCoinsToCashHandler,
  requestPayoutHandler,
  processPayoutStatusHandler,
};
