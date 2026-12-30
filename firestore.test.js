const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_racer_1";
const BOB_UID = "bob_racer_2";
const ROOM_CODE = "APX789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("multiplayerRooms").where("status", "==", "WAITING").get());
  await assertFails(unauth.collection("leaderboard").where("publicEntry", "==", true).get());
});

test("User profile isolation and strict schema validation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "ApexAlice",
      coins: 2500,
      selectedBikeId: "valkyrie_600",
      unlockedBikeIds: ["valkyrie_600"],
      highestUnlockedMap: 1,
      totalWins: 0,
      totalRaces: 0,
      bestTopSpeedKmh: 0,
      controlMode: "BUTTONS",
      graphicsQuality: "ULTRA",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ coins: 99999, updatedAt: new Date(Date.now() - 1000) }));

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 3200,
      totalWins: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field & future timestamp
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      coins: 5000,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Bike upgrades & map progress are owner-only", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("bikes").doc("valkyrie_600").set({
      userId: ALICE_UID,
      bikeId: "valkyrie_600",
      engineLevel: 2,
      tiresLevel: 1,
      aeroLevel: 0,
      nitroLevel: 1,
      brakesLevel: 0,
      paintIndex: 3,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("bikes").doc("valkyrie_600").get());

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("mapProgress").doc("map_0").set({
      userId: ALICE_UID,
      mapIndex: 0,
      highestLevelCompleted: 5,
      starsTotal: 14,
      bestTimeMs: 42310,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("mapProgress").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("mapProgress").get());
});

test("Multiplayer room join, telemetry isolation, and terminal lock", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    alice.collection("multiplayerRooms").doc(ROOM_CODE).set({
      hostId: ALICE_UID,
      hostName: "ApexAlice",
      roomCode: ROOM_CODE,
      mapIndex: 0,
      levelNumber: 1,
      status: "WAITING",
      participantUids: [ALICE_UID],
      maxPlayers: 4,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Open lobby list query succeeds
  await assertSucceeds(alice.collection("multiplayerRooms").where("status", "==", "WAITING").get());
  // Unfiltered list fails
  await assertFails(alice.collection("multiplayerRooms").get());

  // Bob joins waiting room
  await assertSucceeds(
    bob.collection("multiplayerRooms").doc(ROOM_CODE).update({
      participantUids: [ALICE_UID, BOB_UID],
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Telemetry write & cross-read within room succeeds
  await assertSucceeds(
    alice.collection("multiplayerRooms").doc(ROOM_CODE).collection("racers").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "ApexAlice",
      bikeId: "valkyrie_600",
      paintIndex: 1,
      trackProgress: 120.5,
      lateralOffset: -1.2,
      speedKmh: 245.0,
      leanAngle: -22.5,
      nitroActive: true,
      finished: false,
      finishTimeMs: 0,
      createdAt: now,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    bob.collection("multiplayerRooms").doc(ROOM_CODE).collection("racers").doc(ALICE_UID).get()
  );
  // Bob cannot overwrite Alice's telemetry
  await assertFails(
    bob.collection("multiplayerRooms").doc(ROOM_CODE).collection("racers").doc(ALICE_UID).update({
      trackProgress: 999,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Host starts race, then Alice finishes and locks room
  await assertSucceeds(
    alice.collection("multiplayerRooms").doc(ROOM_CODE).update({
      status: "RACING",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    alice.collection("multiplayerRooms").doc(ROOM_CODE).update({
      status: "FINISHED",
      winnerUid: ALICE_UID,
      winnerName: "ApexAlice",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Terminal lock prevents further mutation
  await assertFails(
    alice.collection("multiplayerRooms").doc(ROOM_CODE).update({
      status: "RACING",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Global leaderboard allows public reads and owner-only writes", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    alice.collection("leaderboard").doc(`${ALICE_UID}_0`).set({
      userId: ALICE_UID,
      displayName: "ApexAlice",
      mapIndex: 0,
      bikeId: "valkyrie_600",
      bestTimeMs: 38200,
      topSpeedKmh: 312,
      wins: 4,
      publicEntry: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(bob.collection("leaderboard").where("publicEntry", "==", true).get());
  await assertFails(bob.collection("leaderboard").doc(`${ALICE_UID}_0`).update({ wins: 99, updatedAt: new Date(Date.now() - 1000) }));
});
