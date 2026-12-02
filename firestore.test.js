const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_sovereign_1";
const BOB_UID = "bob_rival_2";
const CHARLIE_UID = "charlie_outsider_3";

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

// 1. Unauthenticated access denied everywhere
test("Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("kingdoms").where("publicVisible", "==", true).get());
  await assertFails(unauth.collection("territories").where("status", "in", ["CLAIMED", "CONTESTED"]).get());
  await assertFails(unauth.collection("battles").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("alliances").where("publicVisible", "==", true).get());
});

// 2. Private user profile PII isolation & Kotlin payload parity
test("Users collection enforces owner PII isolation, strict schema, and immutable createdAt", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  // Exact Kotlin StepKingdomRepository.createInitialProfileAndKingdom payload (no @DocumentId `id`)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Roshan Prasad",
      kingdomName: "Roshan's Keep",
      email: "roshan@example.com",
      avatarId: "royal_knight",
      bannerColor: "purple",
      bannerEmblem: "crown",
      level: 1,
      xp: 0,
      coins: 150,
      shields: 1,
      totalSteps: 0,
      todaySteps: 0,
      todayDistanceMeters: 0.0,
      todayCalories: 0,
      todayDurationSec: 0,
      totalAreaSqM: 0.0,
      territoryCount: 0,
      battlesWon: 0,
      battlesLost: 0,
      streakDays: 1,
      lastDailyRewardDay: 0,
      lastDailyRewardEpochDay: 0,
      hideHomeZone: true,
      safetyWarningsEnabled: true,
      notificationsEnabled: true,
      darkModeEnabled: true,
      demoModeEnabled: false,
      country: "United States",
      state: "California",
      city: "San Francisco",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob CANNOT read or update Alice's private PII document
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ kingdomName: "Hacked" }));

  // Alice partial update succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      demoModeEnabled: true,
      updatedAt: pastDate(1000),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );

  // Reject future timestamp tampering
  await assertFails(
    bob.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      fullName: "Bob",
      kingdomName: "Bob Realm",
      level: 1,
      xp: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject @DocumentId `id` field in create payload
  await assertFails(
    bob.collection("users").doc(BOB_UID).set({
      id: BOB_UID,
      userId: BOB_UID,
      fullName: "Bob",
      kingdomName: "Bob Realm",
      level: 1,
      xp: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
});

// 3. User-scoped subcollections (walkingSessions, challenges, achievements, notifications)
test("User subcollections isolate reads/writes to owner and allow empty list", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  // Empty subcollection list succeeds for owner, fails for others
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("walkingSessions").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("walkingSessions").get());

  // Create walking session mirroring Kotlin repository
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("walkingSessions").doc("sess_1").set({
      userId: ALICE_UID,
      steps: 1450,
      distanceMeters: 1120.5,
      durationSeconds: 780,
      calories: 61,
      avgSpeedMps: 1.43,
      maxSpeedMps: 1.85,
      capturedAreaSqM: 28500.0,
      loopClosed: true,
      antiCheatStatus: "VERIFIED",
      simulated: false,
      routePoints: [
        { lat: 37.769, lng: -122.486 },
        { lat: 37.770, lng: -122.485 },
        { lat: 37.768, lng: -122.484 },
      ],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Create challenge & claim update
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("challenges").doc("daily_5k").set({
      userId: ALICE_UID,
      title: "Walk 5,000 Steps",
      description: "Complete this royal quest.",
      category: "STEPS",
      targetValue: 5000,
      currentValue: 5000,
      rewardXp: 250,
      rewardCoins: 125,
      claimed: false,
      periodType: "DAILY",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("challenges").doc("daily_5k").update({
      claimed: true,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("challenges").doc("daily_5k").get()
  );
});

// 4. Public Kingdoms leaderboard queries & owner-only mutation
test("Kingdoms allow filtered publicVisible query and block unfiltered list & rival edits", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    alice.collection("kingdoms").doc(ALICE_UID).set({
      ownerId: ALICE_UID,
      ownerDisplayName: "Roshan Prasad",
      kingdomName: "Roshan's Keep",
      avatarId: "royal_knight",
      bannerColor: "purple",
      bannerEmblem: "crown",
      level: 1,
      xp: 0,
      totalSteps: 0,
      weeklySteps: 0,
      monthlySteps: 0,
      totalAreaSqM: 0.0,
      territoryCount: 0,
      battlesWon: 0,
      battlesLost: 0,
      population: 120,
      strength: 150,
      country: "United States",
      state: "California",
      city: "San Francisco",
      publicVisible: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered Kotlin query succeeds
  await assertSucceeds(bob.collection("kingdoms").where("publicVisible", "==", true).get());
  // Unfiltered query is rejected
  await assertFails(bob.collection("kingdoms").get());
  // Bob cannot overwrite Alice's kingdom
  await assertFails(bob.collection("kingdoms").doc(ALICE_UID).update({ xp: 99999, updatedAt: pastDate(500) }));
});

// 5. Territories polygon creation, filtered map query & ownership validation
test("Territories enforce valid polygons, filtered map list, and ownership checks", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    alice.collection("territories").doc("terr_1").set({
      ownerId: ALICE_UID,
      kingdomId: ALICE_UID,
      kingdomName: "Roshan's Keep",
      ownerLevel: 2,
      areaSqM: 28500.0,
      stepsUsed: 1450,
      distanceMeters: 1120.0,
      centerLat: 37.769,
      centerLng: -122.486,
      polygonPoints: [
        { lat: 37.769, lng: -122.486 },
        { lat: 37.770, lng: -122.485 },
        { lat: 37.768, lng: -122.484 },
      ],
      walkingSessionId: "sess_1",
      status: "CLAIMED",
      simulated: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Kotlin map query succeeds; unfiltered query fails
  await assertSucceeds(
    bob.collection("territories").where("status", "in", ["CLAIMED", "CONTESTED"]).get()
  );
  await assertFails(bob.collection("territories").get());

  // Reject identity spoofing on create
  await assertFails(
    bob.collection("territories").doc("terr_spoof").set({
      ownerId: ALICE_UID,
      kingdomId: ALICE_UID,
      kingdomName: "Spoof",
      areaSqM: 1200.0,
      polygonPoints: [
        { lat: 37.769, lng: -122.486 },
        { lat: 37.770, lng: -122.485 },
        { lat: 37.768, lng: -122.484 },
      ],
      status: "CLAIMED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

// 6. Battles: participant isolation, own-step-only sync, and terminal state lock
test("Battles enforce participant scoping, per-player step updates, and terminal COMPLETED lock", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlie = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    alice.collection("battles").doc("battle_1").set({
      attackerId: ALICE_UID,
      attackerName: "Roshan",
      attackerKingdomName: "Roshan's Keep",
      attackerAvatarId: "royal_knight",
      attackerLevel: 3,
      defenderId: BOB_UID,
      defenderName: "Aman",
      defenderKingdomName: "Ironhold",
      defenderAvatarId: "crimson_lord",
      defenderLevel: 4,
      memberUids: [ALICE_UID, BOB_UID],
      territoryId: "terr_bob_1",
      contestedAreaSqM: 34000.0,
      attackerSteps: 0,
      defenderSteps: 0,
      status: "ACTIVE",
      durationHours: 24,
      startsAtMillis: Date.now() - 10000,
      endsAtMillis: Date.now() + 86400000,
      simulated: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Scoped participant query succeeds; outsider cannot read or list
  await assertSucceeds(alice.collection("battles").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(charlie.collection("battles").doc("battle_1").get());
  await assertFails(charlie.collection("battles").get());

  // Attacker updates own steps (succeeds), cannot spoof defenderSteps (fails)
  await assertSucceeds(
    alice.collection("battles").doc("battle_1").update({
      attackerSteps: 1250,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("battles").doc("battle_1").update({
      defenderSteps: 999,
      updatedAt: pastDate(900),
    })
  );

  // Complete battle -> terminal state locked!
  await assertSucceeds(
    alice.collection("battles").doc("battle_1").update({
      status: "COMPLETED",
      attackerSteps: 1250,
      defenderSteps: 800,
      winnerId: ALICE_UID,
      winnerKingdomName: "Roshan's Keep",
      updatedAt: pastDate(500),
    })
  );

  // Any subsequent update after COMPLETED must fail (Terminal State Lock)
  await assertFails(
    bob.collection("battles").doc("battle_1").update({
      defenderSteps: 9999,
      updatedAt: pastDate(100),
    })
  );
});

// 7. Friendships & Alliances
test("Friendships isolate to participants and Alliances allow publicVisible queries", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlie = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    alice.collection("friendships").doc("f_1").set({
      requesterId: ALICE_UID,
      requesterName: "Roshan",
      requesterKingdomName: "Roshan's Keep",
      recipientId: BOB_UID,
      recipientName: "Aman",
      recipientKingdomName: "Ironhold",
      memberUids: [ALICE_UID, BOB_UID],
      status: "PENDING",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bob.collection("friendships").where("memberUids", "array-contains", BOB_UID).get());
  await assertFails(charlie.collection("friendships").doc("f_1").get());
  await assertSucceeds(
    bob.collection("friendships").doc("f_1").update({
      status: "ACCEPTED",
      updatedAt: pastDate(500),
    })
  );

  await assertSucceeds(
    alice.collection("alliances").doc("ally_1").set({
      name: "Crown Walkers",
      tag: "CRWN",
      emblem: "shield",
      description: "March together.",
      leaderId: ALICE_UID,
      leaderName: "Roshan",
      memberUids: [ALICE_UID],
      memberCount: 1,
      totalAreaSqM: 28500.0,
      totalSteps: 1450,
      publicVisible: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bob.collection("alliances").where("publicVisible", "==", true).get());
  await assertFails(bob.collection("alliances").get());
});
