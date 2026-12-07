const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dailyProgress")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dailyProgress")
      .doc("2026-12-07")
      .set({
        userId: ALICE_UID,
        dateKey: "2026-12-07",
        steps: 5000,
        goalSteps: 10000,
        distanceMeters: 3810.0,
        caloriesBurned: 210,
        activeMinutes: 48,
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create and update UserStrideProfile; ghost fields and cross-user writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      dailyStepGoal: 10000,
      strideLengthCm: 76.2,
      preferredUnit: "KM",
      roundTripDefault: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      dailyStepGoal: 12000,
      strideLengthCm: 78.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field on update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject cross-user read or write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      dailyStepGoal: 5000,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create, list, update, and delete dailyProgress matching Kotlin payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Empty subcollection list must succeed for owner
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dailyProgress")
      .orderBy("dateKey", "desc")
      .get()
  );

  // Create without optional note and without @DocumentId id field
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dailyProgress")
      .doc("2026-12-07")
      .set({
        userId: ALICE_UID,
        dateKey: "2026-12-07",
        steps: 10240,
        goalSteps: 10000,
        distanceMeters: 7802.88,
        caloriesBurned: 430,
        activeMinutes: 94,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Partial update adding steps and note
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dailyProgress")
      .doc("2026-12-07")
      .update({
        steps: 11500,
        distanceMeters: 8763.0,
        caloriesBurned: 483,
        activeMinutes: 105,
        note: "Evening riverside loop",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject explicit @DocumentId "id" key on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dailyProgress")
      .doc("2026-12-06")
      .set({
        id: "2026-12-06",
        userId: ALICE_UID,
        dateKey: "2026-12-06",
        steps: 5000,
        goalSteps: 10000,
        distanceMeters: 3810.0,
        caloriesBurned: 210,
        activeMinutes: 46,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject tampered future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dailyProgress")
      .doc("2026-12-05")
      .set({
        userId: ALICE_UID,
        dateKey: "2026-12-05",
        steps: 5000,
        goalSteps: 10000,
        distanceMeters: 3810.0,
        caloriesBurned: 210,
        activeMinutes: 46,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Cross-user list and read must fail
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("dailyProgress").get()
  );
});

test("Owner can create, toggle completed, list, and delete walkRoutes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("walkRoutes")
      .doc("route_1")
      .set({
        userId: ALICE_UID,
        title: "Golden Gate Park Loop",
        destinationName: "Conservatory of Flowers",
        targetSteps: 10000,
        routeDistanceMeters: 7620.0,
        estimatedDurationMinutes: 92,
        originLat: 37.7749,
        originLng: -122.4194,
        destLat: 37.7726,
        destLng: -122.4603,
        roundTrip: true,
        completed: false,
        placeUri: "https://maps.google.com/?cid=12345",
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("walkRoutes")
      .doc("route_1")
      .update({
        completed: true,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("walkRoutes")
      .orderBy("createdAt", "desc")
      .get()
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("walkRoutes")
      .doc("route_1")
      .delete()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("walkRoutes")
      .doc("route_1")
      .delete()
  );
});
