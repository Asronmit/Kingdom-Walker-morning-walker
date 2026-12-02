"use strict";

const admin = require("firebase-admin");
const { HttpsError } = require("firebase-functions/v2/https");
const { DEFAULT_REWARDS_CONFIG, levelFromXp } = require("./constants");
const { validateWalkingActivity } = require("./geo");

const FieldValue = admin.firestore.FieldValue;

function sanitizeString(val, fallback, maxLen) {
  const s = String(val || "").trim();
  return (s || fallback).slice(0, maxLen);
}

async function bootstrapUserProfileHandler(db, auth, data) {
  const uid = auth.uid;
  const fullName = sanitizeString(data && data.fullName, auth.token.name || "Royal Walker", 80);
  const kingdomName = sanitizeString(data && data.kingdomName, `${fullName.split(" ")[0]}'s Keep`, 40);
  const avatarId = sanitizeString(data && data.avatarId, "royal_knight", 60);
  const bannerColor = sanitizeString(data && data.bannerColor, "purple", 30);
  const bannerEmblem = sanitizeString(data && data.bannerEmblem, "crown", 40);
  const country = sanitizeString(data && data.country, "India", 80);
  const state = sanitizeString(data && data.state, "", 80);
  const city = sanitizeString(data && data.city, "", 80);
  const platform = data && data.platform === "ios" ? "ios" : "android";

  const userRef = db.collection("users").doc(uid);
  const kingdomRef = db.collection("kingdoms").doc(uid);
  const configRef = db.collection("appConfig").doc("rewards");

  const [userSnap, configSnap] = await Promise.all([userRef.get(), configRef.get()]);
  const nowTs = FieldValue.serverTimestamp();
  const batch = db.batch();

  if (!configSnap.exists) {
    batch.set(configRef, { ...DEFAULT_REWARDS_CONFIG, updatedAt: nowTs });
  }

  if (userSnap.exists) {
    batch.update(userRef, {
      fullName,
      kingdomName,
      avatarId,
      bannerColor,
      bannerEmblem,
      country,
      state,
      city,
      platform,
      updatedAt: nowTs,
    });
    batch.set(
      kingdomRef,
      {
        ownerId: uid,
        ownerDisplayName: fullName,
        kingdomName,
        avatarId,
        bannerColor,
        bannerEmblem,
        country,
        state,
        city,
        publicVisible: true,
        updatedAt: nowTs,
      },
      { merge: true }
    );
    await batch.commit();
    return { created: false, userId: uid };
  }

  batch.set(userRef, {
    userId: uid,
    fullName,
    kingdomName,
    email: auth.token.email || null,
    phoneNumber: auth.token.phone_number || null,
    avatarId,
    bannerColor,
    bannerEmblem,
    level: 1,
    xp: 0,
    coins: 0,
    cashBalance: 0,
    totalCashEarned: 0,
    claimedMilestoneKeys: [],
    shields: 1,
    totalSteps: 0,
    todaySteps: 0,
    todayDistanceMeters: 0,
    todayCalories: 0,
    todayDurationSec: 0,
    totalAreaSqM: 0,
    territoryCount: 0,
    battlesWon: 0,
    battlesLost: 0,
    streakDays: 0,
    lastDailyRewardDay: 0,
    lastDailyRewardEpochDay: 0,
    hideHomeZone: true,
    safetyWarningsEnabled: true,
    notificationsEnabled: true,
    darkModeEnabled: true,
    allianceId: null,
    country,
    state,
    city,
    platform,
    subscriptionActive: false,
    subscriptionTier: "FREE",
    subscriptionPlan: "",
    subscriptionExpiresAtMillis: 0,
    adsWatchedToday: 0,
    lastAdWatchEpochDay: 0,
    lastAdWatchAtMillis: 0,
    createdAt: nowTs,
    updatedAt: nowTs,
  });

  batch.set(kingdomRef, {
    ownerId: uid,
    ownerDisplayName: fullName,
    kingdomName,
    avatarId,
    bannerColor,
    bannerEmblem,
    level: 1,
    xp: 0,
    totalSteps: 0,
    weeklySteps: 0,
    monthlySteps: 0,
    totalAreaSqM: 0,
    territoryCount: 0,
    battlesWon: 0,
    battlesLost: 0,
    population: 100,
    strength: 100,
    country,
    state,
    city,
    allianceId: null,
    publicVisible: true,
    createdAt: nowTs,
    updatedAt: nowTs,
  });

  const starterChallenges = [
    {
      id: "daily_steps_5k",
      title: "Walk 5,000 Steps",
      description: "Complete 5,000 verified outdoor steps today.",
      category: "STEPS",
      targetValue: 5000,
      rewardXp: 120,
      rewardCoins: 25,
      periodType: "DAILY",
    },
    {
      id: "daily_loop_1",
      title: "Claim a Territory",
      description: "Walk a closed GPS loop to expand your kingdom.",
      category: "TERRITORY",
      targetValue: 1,
      rewardXp: 150,
      rewardCoins: 35,
      periodType: "DAILY",
    },
    {
      id: "weekly_steps_35k",
      title: "35,000 Weekly March",
      description: "Log 35,000 verified steps this week.",
      category: "STEPS",
      targetValue: 35000,
      rewardXp: 400,
      rewardCoins: 100,
      periodType: "WEEKLY",
    },
  ];

  for (const ch of starterChallenges) {
    batch.set(userRef.collection("challenges").doc(ch.id), {
      userId: uid,
      title: ch.title,
      description: ch.description,
      category: ch.category,
      targetValue: ch.targetValue,
      currentValue: 0,
      rewardXp: ch.rewardXp,
      rewardCoins: ch.rewardCoins,
      claimed: false,
      periodType: ch.periodType,
      createdAt: nowTs,
      updatedAt: nowTs,
    });
  }

  const starterAchievements = [
    { id: "first_claim", badgeKey: "first_claim", title: "First Banner", description: "Capture your first territory.", target: 1, rewardXp: 150 },
    { id: "steps_10k", badgeKey: "steps_10k", title: "Royal Strider", description: "Reach 10,000 verified lifetime steps.", target: 10000, rewardXp: 250 },
    { id: "battle_victor", badgeKey: "battle_victor", title: "Arena Champion", description: "Win your first territory battle.", target: 1, rewardXp: 300 },
  ];

  for (const ach of starterAchievements) {
    batch.set(userRef.collection("achievements").doc(ach.id), {
      userId: uid,
      badgeKey: ach.badgeKey,
      title: ach.title,
      description: ach.description,
      unlocked: false,
      progress: 0,
      target: ach.target,
      rewardXp: ach.rewardXp,
      createdAt: nowTs,
      updatedAt: nowTs,
    });
  }

  batch.set(userRef.collection("notifications").doc("welcome_scroll"), {
    userId: uid,
    type: "WELCOME",
    title: "Welcome to Kingdom Walker",
    message: `Your kingdom ${kingdomName} has been founded. Walk outdoors to claim territory and earn rewards!`,
    read: false,
    createdAt: nowTs,
    updatedAt: nowTs,
  });

  await batch.commit();
  return { created: true, userId: uid };
}

async function submitWalkingSessionHandler(db, uid, data) {
  const analysis = validateWalkingActivity(data || {});
  const userRef = db.collection("users").doc(uid);
  const kingdomRef = db.collection("kingdoms").doc(uid);
  const sessionRef = userRef.collection("walkingSessions").doc();

  // Check active battles involving this user so verified steps count toward live battles
  const activeBattlesSnap = await db
    .collection("battles")
    .where("memberUids", "array-contains", uid)
    .where("status", "==", "ACTIVE")
    .get();

  const challengesSnap = await userRef.collection("challenges").get();
  const achievementsSnap = await userRef.collection("achievements").get();

  let createdTerritoryId = null;
  const nowTs = FieldValue.serverTimestamp();

  const result = await db.runTransaction(async (tx) => {
    const userSnap = await tx.get(userRef);
    if (!userSnap.exists) {
      throw new HttpsError("failed-precondition", "User profile not found.");
    }

    const user = userSnap.data();
    const xpGain = analysis.verified
      ? Math.min(500, Math.floor(analysis.steps / 50) + (analysis.loopClosed ? 60 : 0))
      : 0;
    const coinGain = analysis.verified
      ? Math.min(40, Math.floor(analysis.steps / 500) * 2 + (analysis.loopClosed ? 10 : 0))
      : 0;

    const newTotalSteps = Number(user.totalSteps || 0) + analysis.steps;
    const newTodaySteps = Number(user.todaySteps || 0) + analysis.steps;
    const newTodayDistance = Number(user.todayDistanceMeters || 0) + (analysis.verified ? analysis.distanceMeters : 0);
    const newTodayCalories = Number(user.todayCalories || 0) + (analysis.verified ? analysis.calories : 0);
    const newTodayDuration = Number(user.todayDurationSec || 0) + analysis.durationSeconds;
    const newXp = Number(user.xp || 0) + xpGain;
    const newLevel = levelFromXp(newXp);
    const newCoins = Number(user.coins || 0) + coinGain;
    const newArea = Number(user.totalAreaSqM || 0) + analysis.capturedAreaSqM;
    const newTerrCount = Number(user.territoryCount || 0) + (analysis.loopClosed ? 1 : 0);

    tx.set(sessionRef, {
      userId: uid,
      steps: analysis.steps,
      distanceMeters: analysis.distanceMeters,
      durationSeconds: analysis.durationSeconds,
      calories: analysis.calories,
      avgSpeedMps: analysis.avgSpeedMps,
      maxSpeedMps: analysis.maxSpeedMps,
      capturedAreaSqM: analysis.capturedAreaSqM,
      loopClosed: analysis.loopClosed,
      antiCheatStatus: analysis.antiCheatStatus,
      simulated: false,
      routePoints: analysis.points,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    tx.update(userRef, {
      totalSteps: newTotalSteps,
      todaySteps: newTodaySteps,
      todayDistanceMeters: Math.round(newTodayDistance * 10) / 10,
      todayCalories: newTodayCalories,
      todayDurationSec: newTodayDuration,
      xp: newXp,
      level: newLevel,
      coins: newCoins,
      totalAreaSqM: Math.round(newArea * 10) / 10,
      territoryCount: newTerrCount,
      updatedAt: nowTs,
    });

    tx.set(
      kingdomRef,
      {
        level: newLevel,
        xp: newXp,
        totalSteps: newTotalSteps,
        weeklySteps: FieldValue.increment(analysis.steps),
        monthlySteps: FieldValue.increment(analysis.steps),
        totalAreaSqM: Math.round(newArea * 10) / 10,
        territoryCount: newTerrCount,
        population: 100 + newTerrCount * 25,
        strength: 100 + newLevel * 30 + Math.floor(newArea / 200),
        updatedAt: nowTs,
      },
      { merge: true }
    );

    if (analysis.verified && analysis.loopClosed && analysis.points.length >= 3) {
      const territoryRef = db.collection("territories").doc();
      createdTerritoryId = territoryRef.id;
      tx.set(territoryRef, {
        ownerId: uid,
        kingdomId: uid,
        kingdomName: String(user.kingdomName || "Royal Keep"),
        ownerLevel: newLevel,
        areaSqM: analysis.capturedAreaSqM,
        stepsUsed: analysis.steps,
        distanceMeters: analysis.distanceMeters,
        centerLat: analysis.centroid.lat,
        centerLng: analysis.centroid.lng,
        polygonPoints: analysis.points.slice(0, 120),
        walkingSessionId: sessionRef.id,
        status: "CLAIMED",
        lastBattleId: null,
        simulated: false,
        createdAt: nowTs,
        updatedAt: nowTs,
      });

      const notifRef = userRef.collection("notifications").doc();
      tx.set(notifRef, {
        userId: uid,
        type: "TERRITORY",
        title: "Territory Captured",
        message: `Claimed ${Math.round(analysis.capturedAreaSqM).toLocaleString()} m² with ${analysis.steps} verified steps!`,
        read: false,
        createdAt: nowTs,
        updatedAt: nowTs,
      });
    }

    // Credit verified steps to active battles
    if (analysis.verified && analysis.steps > 0) {
      for (const bDoc of activeBattlesSnap.docs) {
        const b = bDoc.data();
        if (b.endsAtMillis && Date.now() > Number(b.endsAtMillis)) continue;
        if (b.attackerId === uid) {
          tx.update(bDoc.ref, {
            attackerSteps: Number(b.attackerSteps || 0) + analysis.steps,
            updatedAt: nowTs,
          });
        } else if (b.defenderId === uid) {
          tx.update(bDoc.ref, {
            defenderSteps: Number(b.defenderSteps || 0) + analysis.steps,
            updatedAt: nowTs,
          });
        }
      }
    }

    // Update challenges & achievements server-side
    if (analysis.verified) {
      for (const chDoc of challengesSnap.docs) {
        const ch = chDoc.data();
        if (ch.claimed) continue;
        const delta = ch.category === "TERRITORY" ? (analysis.loopClosed ? 1 : 0) : analysis.steps;
        if (delta > 0) {
          tx.update(chDoc.ref, {
            currentValue: Number(ch.currentValue || 0) + delta,
            updatedAt: nowTs,
          });
        }
      }
      for (const achDoc of achievementsSnap.docs) {
        const ach = achDoc.data();
        let nextProgress = Number(ach.progress || 0);
        if (ach.badgeKey === "first_claim") nextProgress = newTerrCount;
        if (ach.badgeKey === "steps_10k") nextProgress = newTotalSteps;
        if (nextProgress !== Number(ach.progress || 0)) {
          tx.update(achDoc.ref, {
            progress: nextProgress,
            unlocked: ach.unlocked || nextProgress >= Number(ach.target || 1),
            updatedAt: nowTs,
          });
        }
      }
    }

    return {
      sessionId: sessionRef.id,
      territoryId: createdTerritoryId,
      verified: analysis.verified,
      antiCheatStatus: analysis.antiCheatStatus,
      flags: analysis.flags,
      verifiedSteps: analysis.steps,
      capturedAreaSqM: analysis.capturedAreaSqM,
      coinsEarned: coinGain,
      xpEarned: xpGain,
    };
  });

  return result;
}

async function createBattleHandler(db, uid, data) {
  const territoryId = String((data && data.territoryId) || "").trim();
  if (!territoryId) {
    throw new HttpsError("invalid-argument", "territoryId is required.");
  }

  const territoryRef = db.collection("territories").doc(territoryId);
  const attackerRef = db.collection("users").doc(uid);
  const battleRef = db.collection("battles").doc();
  const nowMs = Date.now();
  const durationHours = 24;
  const nowTs = FieldValue.serverTimestamp();

  return db.runTransaction(async (tx) => {
    const [terrSnap, attackerSnap] = await Promise.all([tx.get(territoryRef), tx.get(attackerRef)]);
    if (!terrSnap.exists || !attackerSnap.exists) {
      throw new HttpsError("not-found", "Territory or attacker profile not found.");
    }

    const terr = terrSnap.data();
    if (terr.ownerId === uid) {
      throw new HttpsError("failed-precondition", "You already own this territory.");
    }
    if (terr.status === "CONTESTED") {
      throw new HttpsError("failed-precondition", "This territory is already under battle.");
    }

    const defenderRef = db.collection("users").doc(terr.ownerId);
    const defenderKingdomRef = db.collection("kingdoms").doc(terr.ownerId);
    const [defenderSnap, defenderKingdomSnap] = await Promise.all([
      tx.get(defenderRef),
      tx.get(defenderKingdomRef),
    ]);

    const attacker = attackerSnap.data();
    const defender = defenderSnap.exists ? defenderSnap.data() : {};
    const defK = defenderKingdomSnap.exists ? defenderKingdomSnap.data() : {};

    tx.set(battleRef, {
      attackerId: uid,
      attackerName: String(attacker.fullName || "Challenger"),
      attackerKingdomName: String(attacker.kingdomName || "Royal Keep"),
      attackerAvatarId: String(attacker.avatarId || "royal_knight"),
      attackerLevel: Number(attacker.level || 1),
      defenderId: terr.ownerId,
      defenderName: String(defK.ownerDisplayName || defender.fullName || "Defender"),
      defenderKingdomName: String(terr.kingdomName || defK.kingdomName || "Rival Keep"),
      defenderAvatarId: String(defK.avatarId || "crimson_lord"),
      defenderLevel: Number(terr.ownerLevel || defK.level || 1),
      memberUids: [uid, terr.ownerId],
      territoryId,
      contestedAreaSqM: Number(terr.areaSqM || 0),
      attackerSteps: 0,
      defenderSteps: 0,
      status: "ACTIVE",
      winnerId: null,
      winnerKingdomName: null,
      durationHours,
      startsAtMillis: nowMs,
      endsAtMillis: nowMs + durationHours * 3600 * 1000,
      simulated: false,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    tx.update(territoryRef, {
      status: "CONTESTED",
      lastBattleId: battleRef.id,
      updatedAt: nowTs,
    });

    tx.set(defenderRef.collection("notifications").doc(), {
      userId: terr.ownerId,
      type: "BATTLE",
      title: "Territory Under Attack!",
      message: `${attacker.kingdomName || "A rival"} challenged your territory. Walk more steps in 24h to defend!`,
      read: false,
      createdAt: nowTs,
      updatedAt: nowTs,
    });

    return { battleId: battleRef.id, status: "ACTIVE" };
  });
}

async function respondToBattleHandler(db, uid, data) {
  const battleId = String((data && data.battleId) || "").trim();
  const accept = Boolean(data && data.accept);
  if (!battleId) {
    throw new HttpsError("invalid-argument", "battleId is required.");
  }

  const battleRef = db.collection("battles").doc(battleId);
  const nowMs = Date.now();
  const nowTs = FieldValue.serverTimestamp();

  return db.runTransaction(async (tx) => {
    const snap = await tx.get(battleRef);
    if (!snap.exists) {
      throw new HttpsError("not-found", "Battle not found.");
    }
    const b = snap.data();
    if (b.defenderId !== uid) {
      throw new HttpsError("permission-denied", "Only the defending ruler can respond.");
    }
    if (b.status !== "PENDING") {
      throw new HttpsError("failed-precondition", "Battle is no longer pending.");
    }

    const nextStatus = accept ? "ACTIVE" : "DECLINED";
    tx.update(battleRef, {
      status: nextStatus,
      startsAtMillis: nowMs,
      endsAtMillis: nowMs + Number(b.durationHours || 24) * 3600 * 1000,
      updatedAt: nowTs,
    });
    if (!accept && b.territoryId) {
      tx.update(db.collection("territories").doc(b.territoryId), {
        status: "CLAIMED",
        updatedAt: nowTs,
      });
    }
    return { battleId, status: nextStatus };
  });
}

async function resolveBattleHandler(db, uid, data) {
  const battleId = String((data && data.battleId) || "").trim();
  if (!battleId) {
    throw new HttpsError("invalid-argument", "battleId is required.");
  }

  const battleRef = db.collection("battles").doc(battleId);
  const nowMs = Date.now();
  const nowTs = FieldValue.serverTimestamp();

  return db.runTransaction(async (tx) => {
    const battleSnap = await tx.get(battleRef);
    if (!battleSnap.exists) {
      throw new HttpsError("not-found", "Battle not found.");
    }
    const b = battleSnap.data();
    if (!Array.isArray(b.memberUids) || !b.memberUids.includes(uid)) {
      throw new HttpsError("permission-denied", "Only battle participants can request resolution.");
    }
    if (b.status !== "ACTIVE") {
      throw new HttpsError("failed-precondition", `Battle is already ${b.status}.`);
    }
    if (Number(b.endsAtMillis || 0) > nowMs) {
      throw new HttpsError("failed-precondition", "Battle timer has not ended yet.");
    }

    const attackerSteps = Number(b.attackerSteps || 0);
    const defenderSteps = Number(b.defenderSteps || 0);
    // Strict server-side adjudication: tie favors defender
    const attackerWon = attackerSteps > defenderSteps;
    const winnerId = attackerWon ? b.attackerId : b.defenderId;
    const loserId = attackerWon ? b.defenderId : b.attackerId;
    const winnerKingdomName = attackerWon ? b.attackerKingdomName : b.defenderKingdomName;

    const territoryRef = db.collection("territories").doc(b.territoryId);
    const winnerUserRef = db.collection("users").doc(winnerId);
    const loserUserRef = db.collection("users").doc(loserId);
    const winnerKingdomRef = db.collection("kingdoms").doc(winnerId);
    const loserKingdomRef = db.collection("kingdoms").doc(loserId);

    const [terrSnap, winnerSnap, loserSnap] = await Promise.all([
      tx.get(territoryRef),
      tx.get(winnerUserRef),
      tx.get(loserUserRef),
    ]);

    tx.update(battleRef, {
      status: "COMPLETED",
      winnerId,
      winnerKingdomName,
      updatedAt: nowTs,
    });

    const area = terrSnap.exists ? Number(terrSnap.data().areaSqM || 0) : Number(b.contestedAreaSqM || 0);

    if (terrSnap.exists) {
      if (attackerWon) {
        tx.update(territoryRef, {
          ownerId: b.attackerId,
          kingdomId: b.attackerId,
          kingdomName: b.attackerKingdomName,
          ownerLevel: Number(b.attackerLevel || 1),
          status: "CLAIMED",
          updatedAt: nowTs,
        });
      } else {
        tx.update(territoryRef, {
          status: "CLAIMED",
          updatedAt: nowTs,
        });
      }
    }

    if (winnerSnap.exists) {
      const w = winnerSnap.data();
      const bonusXp = 200;
      const bonusCoins = 50;
      const newXp = Number(w.xp || 0) + bonusXp;
      const newLevel = levelFromXp(newXp);
      const areaDelta = attackerWon ? area : 0;
      const countDelta = attackerWon ? 1 : 0;
      tx.update(winnerUserRef, {
        battlesWon: Number(w.battlesWon || 0) + 1,
        xp: newXp,
        level: newLevel,
        coins: Number(w.coins || 0) + bonusCoins,
        totalAreaSqM: Math.max(0, Number(w.totalAreaSqM || 0) + areaDelta),
        territoryCount: Math.max(0, Number(w.territoryCount || 0) + countDelta),
        updatedAt: nowTs,
      });
      tx.set(
        winnerKingdomRef,
        {
          battlesWon: FieldValue.increment(1),
          xp: newXp,
          level: newLevel,
          totalAreaSqM: Math.max(0, Number(w.totalAreaSqM || 0) + areaDelta),
          territoryCount: Math.max(0, Number(w.territoryCount || 0) + countDelta),
          updatedAt: nowTs,
        },
        { merge: true }
      );
      tx.set(winnerUserRef.collection("notifications").doc(), {
        userId: winnerId,
        type: "BATTLE",
        title: "Battle Victory!",
        message: `You won the territory battle (${attackerSteps} vs ${defenderSteps} steps) and earned +50 coins!`,
        read: false,
        createdAt: nowTs,
        updatedAt: nowTs,
      });
    }

    if (loserSnap.exists) {
      const l = loserSnap.data();
      const areaLoss = attackerWon ? area : 0;
      const countLoss = attackerWon ? 1 : 0;
      tx.update(loserUserRef, {
        battlesLost: Number(l.battlesLost || 0) + 1,
        totalAreaSqM: Math.max(0, Number(l.totalAreaSqM || 0) - areaLoss),
        territoryCount: Math.max(0, Number(l.territoryCount || 0) - countLoss),
        updatedAt: nowTs,
      });
      tx.set(
        loserKingdomRef,
        {
          battlesLost: FieldValue.increment(1),
          totalAreaSqM: Math.max(0, Number(l.totalAreaSqM || 0) - areaLoss),
          territoryCount: Math.max(0, Number(l.territoryCount || 0) - countLoss),
          updatedAt: nowTs,
        },
        { merge: true }
      );
    }

    return {
      battleId,
      winnerId,
      winnerKingdomName,
      territoryTransferred: attackerWon,
    };
  });
}

async function createAllianceHandler(db, uid, data) {
  const name = sanitizeString(data && data.name, "", 50);
  const tag = sanitizeString(data && data.tag, "", 8).toUpperCase();
  const description = sanitizeString(data && data.description, "March together and expand.", 240);
  const emblem = sanitizeString(data && data.emblem, "shield", 40);

  if (name.length < 2 || tag.length < 2) {
    throw new HttpsError("invalid-argument", "Alliance name and tag must be at least 2 characters.");
  }

  const userRef = db.collection("users").doc(uid);
  const kingdomRef = db.collection("kingdoms").doc(uid);
  const allianceRef = db.collection("alliances").doc();
  const nowTs = FieldValue.serverTimestamp();

  return db.runTransaction(async (tx) => {
    const userSnap = await tx.get(userRef);
    if (!userSnap.exists) throw new HttpsError("not-found", "User profile not found.");
    const u = userSnap.data();

    tx.set(allianceRef, {
      name,
      tag,
      emblem,
      description,
      leaderId: uid,
      leaderName: String(u.fullName || "Founder"),
      memberUids: [uid],
      memberCount: 1,
      totalAreaSqM: Number(u.totalAreaSqM || 0),
      totalSteps: Number(u.totalSteps || 0),
      publicVisible: true,
      createdAt: nowTs,
      updatedAt: nowTs,
    });
    tx.update(userRef, { allianceId: allianceRef.id, updatedAt: nowTs });
    tx.set(kingdomRef, { allianceId: allianceRef.id, updatedAt: nowTs }, { merge: true });
    return { allianceId: allianceRef.id };
  });
}

async function joinAllianceHandler(db, uid, data) {
  const allianceId = String((data && data.allianceId) || "").trim();
  if (!allianceId) throw new HttpsError("invalid-argument", "allianceId is required.");

  const userRef = db.collection("users").doc(uid);
  const kingdomRef = db.collection("kingdoms").doc(uid);
  const allianceRef = db.collection("alliances").doc(allianceId);
  const nowTs = FieldValue.serverTimestamp();

  return db.runTransaction(async (tx) => {
    const [userSnap, allySnap] = await Promise.all([tx.get(userRef), tx.get(allianceRef)]);
    if (!userSnap.exists || !allySnap.exists) {
      throw new HttpsError("not-found", "User or alliance not found.");
    }
    const u = userSnap.data();
    const ally = allySnap.data();
    const members = Array.isArray(ally.memberUids) ? [...ally.memberUids] : [];
    if (members.includes(uid)) {
      return { allianceId, alreadyMember: true };
    }
    if (members.length >= 50) {
      throw new HttpsError("resource-exhausted", "Alliance is full (max 50 members).");
    }
    members.push(uid);

    tx.update(allianceRef, {
      memberUids: members,
      memberCount: members.length,
      totalAreaSqM: Number(ally.totalAreaSqM || 0) + Number(u.totalAreaSqM || 0),
      totalSteps: Number(ally.totalSteps || 0) + Number(u.totalSteps || 0),
      updatedAt: nowTs,
    });
    tx.update(userRef, { allianceId, updatedAt: nowTs });
    tx.set(kingdomRef, { allianceId, updatedAt: nowTs }, { merge: true });
    return { allianceId, memberCount: members.length };
  });
}

module.exports = {
  bootstrapUserProfileHandler,
  submitWalkingSessionHandler,
  createBattleHandler,
  respondToBattleHandler,
  resolveBattleHandler,
  createAllianceHandler,
  joinAllianceHandler,
};
