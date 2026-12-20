const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_bootleg";
const BOB = "bob_cop";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfile(uid) {
  const ts = new Date(Date.now() - 2000);
  return {
    userId: uid,
    displayName: "SneakKing",
    bucks: 500,
    gems: 15,
    rp: 100,
    rankTier: "BRONZE",
    wins: 0,
    matchesPlayed: 0,
    cleanSwaps: 0,
    jailbreaks: 0,
    correctArrests: 0,
    equippedHat: "hat_none",
    equippedOutfit: "outfit_street",
    equippedSegway: "segway_classic",
    equippedBrush: "brush_sharpie",
    equippedArrestFx: "fx_cuffs",
    unlockedItems: ["hat_none", "outfit_street", "segway_classic", "brush_sharpie", "fx_cuffs"],
    missionDay: "2026-12-20",
    missionSwaps: 0,
    missionEscapes: 0,
    missionArrests: 0,
    claimedMissions: [],
    createdAt: ts,
    updatedAt: ts,
  };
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write profiles, rooms, or gallery", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE).get());
  await assertFails(unauth.collection("users").doc(ALICE).set(validProfile(ALICE)));
  await assertFails(unauth.collection("gallery").where("visibility", "==", "PUBLIC").get());
  await assertFails(unauth.collection("rooms").doc("AB12").get());
});

test("Owner profile create/update succeeds; cross-user and extra keys fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set(validProfile(ALICE)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).update({
      bucks: 900,
      cleanSwaps: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE).get());
  await assertFails(bobDb.collection("users").doc(ALICE).update({ bucks: 9999 }));

  // Immutable createdAt rejection
  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Shadow field injection rejected
  await assertFails(
    bobDb.collection("users").doc(BOB).set({ ...validProfile(BOB), isAdmin: true })
  );

  // Future timestamp rejected
  await assertFails(
    bobDb.collection("users").doc(BOB).set({
      ...validProfile(BOB),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Leaderboard public query works when filtered; writes are owner-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("leaderboard").doc(ALICE).set({
      userId: ALICE,
      displayName: "SneakKing",
      rankTier: "GOLD",
      rp: 650,
      wins: 5,
      cleanSwaps: 14,
      equippedHat: "hat_cone",
      visibility: "PUBLIC",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(bobDb.collection("leaderboard").where("visibility", "==", "PUBLIC").get());
  await assertFails(bobDb.collection("leaderboard").get());
  await assertFails(bobDb.collection("leaderboard").doc(ALICE).update({ rp: 0 }));
});

test("Gallery create & single-vote increment rules work and prevent double voting", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("gallery").doc("fake_1").set({
      authorUid: ALICE,
      authorName: "SneakKing",
      itemType: "SNEAKER",
      title: "Air Wobble 99",
      forgeryGrade: "Cursed Artifact",
      matchScore: 22,
      fakeImageBase64: "AAAA",
      funniestVotes: 0,
      cursedVotes: 0,
      masterVotes: 0,
      voterUids: [],
      visibility: "PUBLIC",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(bobDb.collection("gallery").where("visibility", "==", "PUBLIC").get());
  await assertFails(bobDb.collection("gallery").get());

  // Bob casts 1 funniest vote
  await assertSucceeds(
    bobDb.collection("gallery").doc("fake_1").update({
      funniestVotes: 1,
      voterUids: [BOB],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Double vote rejected
  await assertFails(
    bobDb.collection("gallery").doc("fake_1").update({
      funniestVotes: 2,
      voterUids: [BOB, BOB],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("4-letter Room join, player sync, and vault swap rules work cleanly", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").set({
      roomCode: "K9X2",
      hostUid: ALICE,
      status: "LOBBY",
      memberUids: [ALICE],
      strikes: 0,
      swappedCount: 0,
      activeEvent: "NONE",
      winner: "NONE",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered room list matches client query
  await assertSucceeds(aliceDb.collection("rooms").where("memberUids", "array-contains", ALICE).get());
  await assertFails(bobDb.collection("rooms").get());

  // Bob joins lobby
  await assertSucceeds(
    bobDb.collection("rooms").doc("K9X2").update({
      memberUids: [ALICE, BOB],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice adds player doc & vault doc
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("players").doc(ALICE).set({
      userId: ALICE,
      displayName: "SneakKing",
      memberUids: [ALICE, BOB],
      role: "BOOTLEGGER",
      ready: true,
      playerState: "ROAMING",
      posX: 0,
      posZ: 0,
      yaw: 0,
      equippedHat: "hat_none",
      lastCallout: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("vaults").doc("vault_1").set({
      vaultId: "vault_1",
      memberUids: [ALICE, BOB],
      itemType: "SNEAKER",
      vaultStatus: "REAL",
      thiefUid: "",
      forgeryGrade: "",
      fakeImageBase64: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    bobDb.collection("rooms").doc("K9X2").collection("vaults").where("memberUids", "array-contains", BOB).get()
  );

  // Member updates vault swap
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("vaults").doc("vault_1").update({
      vaultStatus: "SWAPPED",
      thiefUid: ALICE,
      forgeryGrade: "Certified Bootleg",
      fakeImageBase64: "BBBB",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
