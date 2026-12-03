const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "kingdom-walker-dc2e9";
const ALICE_UID = "alice_sovereign_1";
const BOB_UID = "bob_rival_2";
const CHARLIE_UID = "charlie_outsider_3";
const ADMIN_UID = "admin_operator_99";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

// 1. Default-deny: Unauthenticated access denied across every collection
test("1. Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("appConfig").doc("rewards").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("kingdoms").where("publicVisible", "==", true).get());
  await assertFails(unauth.collection("territories").where("status", "in", ["CLAIMED", "CONTESTED"]).get());
  await assertFails(unauth.collection("battles").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("payoutRequests").where("userId", "==", ALICE_UID).get());
  await assertFails(unauth.collection("alliances").where("publicVisible", "==", true).get());
  await assertFails(unauth.collection("playSubscriptionReceipts").doc("abc123").get());
  await assertFails(unauth.collection("unknownCollection").doc("x").get());
});

// 2. AppConfig feature flag: signed-in read-only, client write blocked
test("2. AppConfig allows signed-in doc get and blocks listing or client writes", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("appConfig").doc("rewards").set({
      realMoneyWithdrawalsEnabled: false,
      minWithdrawalCoins: 100000,
      coinsPerInr: 1000,
      dailyAdCap: 10,
      coinsPerRewardedAd: 15,
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).firestore();

  await assertSucceeds(alice.collection("appConfig").doc("rewards").get());
  await assertFails(alice.collection("appConfig").get());
  await assertFails(
    alice.collection("appConfig").doc("rewards").update({ realMoneyWithdrawalsEnabled: true })
  );
  await assertFails(
    admin.collection("appConfig").doc("rewards").update({ realMoneyWithdrawalsEnabled: true })
  );
});

// 3. Users profile: zero-initialized create allowed; economic/progression/subscription tampering DENIED
test("3. Users enforce PII isolation, zero-value initial create, and block client balance/step/subscription writes", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(10000);

  // Reject creating a profile with pre-inflated coins or Pro subscription
  await assertFails(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      kingdomName: "Alice Keep",
      level: 1,
      xp: 0,
      coins: 999999,
      subscriptionActive: false,
      subscriptionTier: "FREE",
      subscriptionPlan: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      kingdomName: "Alice Keep",
      level: 1,
      xp: 0,
      coins: 0,
      subscriptionActive: true,
      subscriptionTier: "PRO",
      subscriptionPlan: "yearly",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid zero-initialized profile creation succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Roshan Prasad",
      kingdomName: "Gangtok Keep",
      email: "roshan@example.com",
      avatarId: "royal_knight",
      bannerColor: "purple",
      bannerEmblem: "crown",
      level: 1,
      xp: 0,
      coins: 0,
      cashBalance: 0,
      totalCashEarned: 0,
      claimedMilestoneKeys: [],
      shields: 0,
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
      country: "India",
      state: "Sikkim",
      city: "Gangtok",
      platform: "android",
      subscriptionActive: false,
      subscriptionTier: "FREE",
      subscriptionPlan: "",
      adsWatchedToday: 0,
      lastAdWatchEpochDay: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cross-user PII read & collection list denied
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(alice.collection("users").get());

  // Cosmetic/preference update succeeds for owner
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      kingdomName: "Sikkim Crown",
      hideHomeZone: false,
      updatedAt: pastDate(1000),
    })
  );

  // Client MUST NOT modify coins, cashBalance, totalSteps, xp, level, subscription, or adsWatchedToday
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({ coins: 500000, updatedAt: pastDate(900) })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({ cashBalance: 500.0, updatedAt: pastDate(800) })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({ totalSteps: 100000, updatedAt: pastDate(700) })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({ todaySteps: 25000, updatedAt: pastDate(600) })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      subscriptionActive: true,
      subscriptionTier: "PRO",
      subscriptionPlan: "monthly",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({ adsWatchedToday: 1, updatedAt: pastDate(400) })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      claimedMilestoneKeys: ["steps_5000_2026_12_02"],
      updatedAt: pastDate(300),
    })
  );

  // Strictly bounded +15 rewarded-ad credit succeeds (1/10 today)
  const adEpoch = Math.floor(Date.now() / 86400000);
  const firstWatchMs = Date.now() - 20000;
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 15,
      adsWatchedToday: 1,
      lastAdWatchEpochDay: adEpoch,
      lastAdWatchAtMillis: firstWatchMs,
      updatedAt: pastDate(200),
    })
  );

  // Rapid spam within 10s cooldown or coin inflation (+16) MUST FAIL
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 30,
      adsWatchedToday: 2,
      lastAdWatchEpochDay: adEpoch,
      lastAdWatchAtMillis: firstWatchMs + 3000,
      updatedAt: pastDate(150),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 31,
      adsWatchedToday: 2,
      lastAdWatchEpochDay: adEpoch,
      lastAdWatchAtMillis: firstWatchMs + 15000,
      updatedAt: pastDate(100),
    })
  );

  // Valid Day 1 Daily Check-In Bonus (+15 coins, +40 xp) succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 30,
      xp: 40,
      level: 1,
      streakDays: 1,
      lastDailyRewardDay: 1,
      lastDailyRewardEpochDay: adEpoch,
      updatedAt: pastDate(90),
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("rewardClaims").doc(`daily_${adEpoch}`).set({
      userId: ALICE_UID,
      rewardKey: `daily_${adEpoch}`,
      title: "Day 1 Check-In Bonus",
      category: "DAILY_CHECKIN",
      coinsEarned: 15,
      cashEarned: 0,
      platform: "android",
      createdAt: pastDate(90),
      updatedAt: pastDate(90),
    })
  );

  // Duplicate same-day check-in or inflated day bonus MUST FAIL
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 50,
      xp: 90,
      level: 1,
      streakDays: 2,
      lastDailyRewardDay: 2,
      lastDailyRewardEpochDay: adEpoch,
      updatedAt: pastDate(80),
    })
  );

  // Step milestone without enough todaySteps MUST FAIL
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 50,
      xp: 100,
      level: 1,
      claimedMilestoneKeys: [`milestone_${adEpoch}_steps_5000`],
      updatedAt: pastDate(70),
    })
  );

  // Step milestone with sufficient todaySteps succeeds once, duplicate fails
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).update({ todaySteps: 6000 });
  });
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 50,
      xp: 100,
      level: 1,
      claimedMilestoneKeys: [`milestone_${adEpoch}_steps_5000`],
      updatedAt: pastDate(60),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 70,
      xp: 160,
      level: 1,
      claimedMilestoneKeys: [`milestone_${adEpoch}_steps_5000`, `milestone_${adEpoch}_steps_5000`],
      updatedAt: pastDate(50),
    })
  );
});

// 4. Private subcollections: owner read-only; ALL client writes blocked (except notification read/delete)
test("4. Subcollections isolate GPS routes & rewards to owner and block client writes", async () => {
  const ts = pastDate(5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).collection("walkingSessions").doc("sess_1").set({
      userId: ALICE_UID,
      steps: 2400,
      distanceMeters: 1850,
      durationSeconds: 1200,
      antiCheatStatus: "VERIFIED",
      routePoints: [{ lat: 27.3389, lng: 88.6065 }],
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("users").doc(ALICE_UID).collection("rewardClaims").doc("daily_20789").set({
      userId: ALICE_UID,
      rewardKey: "daily_20789",
      title: "Day 1 Check-In",
      category: "DAILY_CHECKIN",
      coinsEarned: 15,
      cashEarned: 0,
      platform: "android",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("users").doc(ALICE_UID).collection("challenges").doc("daily_5k").set({
      userId: ALICE_UID,
      title: "Walk 5,000 Steps",
      targetValue: 5000,
      currentValue: 2400,
      claimed: false,
      periodType: "DAILY",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").set({
      userId: ALICE_UID,
      type: "WELCOME",
      title: "Welcome",
      message: "Welcome to Kingdom Walker",
      read: false,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  // Owner can read own subcollections; Bob cannot
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("walkingSessions").get());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("rewardClaims").get());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("challenges").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("walkingSessions").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("rewardClaims").get());

  // Clients cannot write walkingSessions, rewardClaims, challenges, achievements, or forge notifications
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("walkingSessions").doc("fake").set({
      userId: ALICE_UID,
      steps: 50000,
      distanceMeters: 40000,
      durationSeconds: 300,
      antiCheatStatus: "VERIFIED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("rewardClaims").doc("fake_claim").set({
      userId: ALICE_UID,
      rewardKey: "fake",
      title: "Free Coins",
      category: "REWARDED_AD",
      coinsEarned: 100000,
      cashEarned: 100,
      platform: "android",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("challenges").doc("daily_5k").update({
      currentValue: 5000,
      claimed: true,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("notifications").doc("fake_n").set({
      userId: ALICE_UID,
      type: "SYSTEM",
      title: "Spoof",
      message: "Spoof",
      read: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner CAN mark notification read or delete it
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").update({
      read: true,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").delete()
  );
});

// 5. Payout Requests: owner & admin reads only; ALL client writes blocked
test("5. PayoutRequests isolate payment destinations to owner/admin and block all client writes", async () => {
  const ts = pastDate(5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("payoutRequests").doc("payout_1").set({
      userId: ALICE_UID,
      userName: "Roshan Prasad",
      userEmail: "roshan@example.com",
      payoutMethod: "UPI",
      payoutDestination: "roshan@upi",
      coinsRedeemed: 100000,
      cashAmount: 100.0,
      currency: "INR",
      status: "PENDING",
      platform: "android",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).firestore();

  // Owner filtered query & direct get succeed
  await assertSucceeds(alice.collection("payoutRequests").doc("payout_1").get());
  await assertSucceeds(alice.collection("payoutRequests").where("userId", "==", ALICE_UID).get());

  // Unfiltered query by non-admin fails; Bob cannot read Alice's payout destination
  await assertFails(alice.collection("payoutRequests").get());
  await assertFails(bob.collection("payoutRequests").doc("payout_1").get());
  await assertFails(bob.collection("payoutRequests").where("userId", "==", ALICE_UID).get());

  // Admin with custom claim can read and list payout requests for review
  await assertSucceeds(admin.collection("payoutRequests").doc("payout_1").get());
  await assertSucceeds(admin.collection("payoutRequests").get());

  // Clients (even owner or admin via client SDK) cannot directly create, approve, or delete payout docs
  await assertFails(
    alice.collection("payoutRequests").doc("payout_2").set({
      userId: ALICE_UID,
      userName: "Roshan",
      payoutMethod: "UPI",
      payoutDestination: "roshan@upi",
      coinsRedeemed: 100000,
      cashAmount: 100.0,
      currency: "INR",
      status: "PENDING",
      platform: "android",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    alice.collection("payoutRequests").doc("payout_1").update({ status: "PAID", updatedAt: pastDate(500) })
  );
  await assertFails(alice.collection("payoutRequests").doc("payout_1").delete());
});

// 6. Kingdoms: public filtered reads, cosmetic owner updates only; stats blocked
test("6. Kingdoms allow filtered leaderboard queries and block client stat inflation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    alice.collection("kingdoms").doc(ALICE_UID).set({
      ownerId: ALICE_UID,
      ownerDisplayName: "Roshan",
      kingdomName: "Gangtok Keep",
      avatarId: "royal_knight",
      bannerColor: "purple",
      bannerEmblem: "crown",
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
      country: "India",
      state: "Sikkim",
      city: "Gangtok",
      publicVisible: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered query works; unfiltered denied
  await assertSucceeds(bob.collection("kingdoms").where("publicVisible", "==", true).get());
  await assertFails(bob.collection("kingdoms").get());

  // Cosmetic edit succeeds
  await assertSucceeds(
    alice.collection("kingdoms").doc(ALICE_UID).update({
      kingdomName: "Himalayan Crown",
      updatedAt: pastDate(1000),
    })
  );

  // Stat inflation denied even for owner
  await assertFails(
    alice.collection("kingdoms").doc(ALICE_UID).update({
      totalAreaSqM: 999999,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    alice.collection("kingdoms").doc(ALICE_UID).update({
      battlesWon: 50,
      updatedAt: pastDate(400),
    })
  );
});

// 7. Territories & Battles: backend-only ownership transfers and battle resolution
test("7. Territories and Battles prevent unauthorized ownership transfer and battle spoofing", async () => {
  const ts = pastDate(5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("territories").doc("terr_1").set({
      ownerId: BOB_UID,
      kingdomId: BOB_UID,
      kingdomName: "Ironhold",
      ownerLevel: 3,
      areaSqM: 12000,
      polygonPoints: [
        { lat: 27.338, lng: 88.606 },
        { lat: 27.339, lng: 88.607 },
        { lat: 27.337, lng: 88.608 },
      ],
      status: "CONTESTED",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("battles").doc("battle_1").set({
      attackerId: ALICE_UID,
      defenderId: BOB_UID,
      memberUids: [ALICE_UID, BOB_UID],
      territoryId: "terr_1",
      contestedAreaSqM: 12000,
      attackerSteps: 500,
      defenderSteps: 600,
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlie = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  // Filtered territory read succeeds; client create/update/transfer/delete ALL denied
  await assertSucceeds(
    alice.collection("territories").where("status", "in", ["CLAIMED", "CONTESTED"]).get()
  );
  await assertFails(alice.collection("territories").get());
  await assertFails(
    alice.collection("territories").doc("terr_1").update({
      ownerId: ALICE_UID,
      kingdomId: ALICE_UID,
      status: "CLAIMED",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(alice.collection("territories").doc("terr_1").delete());

  // Battle participant read succeeds; outsider denied; client step spoof & self-win denied
  await assertSucceeds(alice.collection("battles").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(charlie.collection("battles").doc("battle_1").get());
  await assertFails(
    alice.collection("battles").doc("battle_1").update({
      attackerSteps: 99999,
      status: "COMPLETED",
      winnerId: ALICE_UID,
      updatedAt: pastDate(500),
    })
  );
});

// 8. Friendships: only recipient can accept/decline; requester cannot self-accept
test("8. Friendships allow requester creation and restrict accept/decline strictly to recipient", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlie = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    alice.collection("friendships").doc("f_alice_bob").set({
      requesterId: ALICE_UID,
      requesterName: "Roshan",
      requesterKingdomName: "Gangtok Keep",
      recipientId: BOB_UID,
      recipientName: "Aman",
      recipientKingdomName: "Ironhold",
      memberUids: [ALICE_UID, BOB_UID],
      status: "PENDING",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Outsider cannot read
  await assertFails(charlie.collection("friendships").doc("f_alice_bob").get());
  // Requester cannot self-accept
  await assertFails(
    alice.collection("friendships").doc("f_alice_bob").update({
      status: "ACCEPTED",
      updatedAt: pastDate(1000),
    })
  );
  // Recipient CAN accept
  await assertSucceeds(
    bob.collection("friendships").doc("f_alice_bob").update({
      status: "ACCEPTED",
      updatedAt: pastDate(500),
    })
  );
});

// 9. PlaySubscriptionReceipts & Alliances
test("9. PlaySubscriptionReceipts are completely hidden and Alliances block direct client writes", async () => {
  const ts = pastDate(5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("playSubscriptionReceipts").doc("hash_1").set({
      userId: ALICE_UID,
      productId: "step_kingdom_pro_monthly",
      plan: "monthly",
      platform: "android",
      expiresAtMillis: Date.now() + 86400000,
      verifiedAt: ts,
    });
    await db.collection("alliances").doc("ally_1").set({
      name: "Himalayan Walkers",
      tag: "HMLY",
      leaderId: ALICE_UID,
      memberUids: [ALICE_UID],
      memberCount: 1,
      publicVisible: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).firestore();

  await assertFails(alice.collection("playSubscriptionReceipts").doc("hash_1").get());
  await assertFails(admin.collection("playSubscriptionReceipts").doc("hash_1").get());
  await assertSucceeds(alice.collection("alliances").where("publicVisible", "==", true).get());
  await assertFails(alice.collection("alliances").get());
  await assertFails(
    alice.collection("alliances").doc("ally_1").update({ totalAreaSqM: 999999, updatedAt: pastDate(500) })
  );
});
