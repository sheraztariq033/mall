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
const CHARLIE = "charlie_thief";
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

function validRoom(code, hostUid, members) {
  const ts = new Date(Date.now() - 2000);
  return {
    roomCode: code,
    hostUid,
    status: "LOBBY",
    memberUids: members,
    maxPlayers: 6,
    guardCount: 2,
    thiefCount: 4,
    botBackfill: true,
    mapSeed: 4242,
    strikes: 0,
    swappedCount: 0,
    activeEvent: "NONE",
    winner: "NONE",
    alarmActive: false,
    alarmX: 0,
    alarmZ: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPlayer(uid, name, members, role, team) {
  const ts = new Date(Date.now() - 2000);
  return {
    userId: uid,
    displayName: name,
    memberUids: members,
    role,
    team,
    ready: true,
    playerState: "ROAMING",
    posX: 0,
    posZ: 18,
    yaw: 0,
    equippedHat: "hat_none",
    outfitHex: "#2CE5A7",
    isDisguised: false,
    carryingItemId: "",
    carryingFake: false,
    emote: "",
    pingX: 0,
    pingZ: 0,
    pingType: "",
    lastHeartbeatMs: 1000,
    lastCallout: "",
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

  await assertFails(bobDb.collection("users").doc(ALICE).get());
  await assertFails(bobDb.collection("users").doc(ALICE).update({ bucks: 9999 }));
  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(BOB).set({ ...validProfile(BOB), isAdmin: true })
  );
});

test("Gallery supports expanded item categories and prevents double voting", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("gallery").doc("fake_crown").set({
      authorUid: ALICE,
      authorName: "SneakKing",
      itemType: "CROWN",
      title: "Paper Ruby Crown",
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

  await assertSucceeds(
    bobDb.collection("gallery").doc("fake_crown").update({
      funniestVotes: 1,
      voterUids: [BOB],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("gallery").doc("fake_crown").update({
      funniestVotes: 2,
      voterUids: [BOB, BOB],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Host-configurable room, team role assignment, tiered vaults, and dual-channel radio work", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE).firestore();
  const ts = new Date(Date.now() - 2000);

  // Alice creates room
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").set(validRoom("K9X2", ALICE, [ALICE]))
  );

  // Alice configures team size as host
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").update({
      maxPlayers: 8,
      guardCount: 3,
      thiefCount: 5,
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Bob & Charlie join
  await assertSucceeds(
    bobDb.collection("rooms").doc("K9X2").update({
      memberUids: [ALICE, BOB],
      updatedAt: new Date(Date.now() - 1400),
    })
  );
  await assertSucceeds(
    charlieDb.collection("rooms").doc("K9X2").update({
      memberUids: [ALICE, BOB, CHARLIE],
      updatedAt: new Date(Date.now() - 1300),
    })
  );

  const members = [ALICE, BOB, CHARLIE];
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("players").doc(ALICE)
      .set(validPlayer(ALICE, "Alice", members, "BOOTLEGGER", "THIEF"))
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc("K9X2").collection("players").doc(BOB)
      .set(validPlayer(BOB, "OfficerBob", members, "MALL_COP", "GUARD"))
  );
  await assertSucceeds(
    charlieDb.collection("rooms").doc("K9X2").collection("players").doc(CHARLIE)
      .set(validPlayer(CHARLIE, "Charlie", members, "BOOTLEGGER", "THIEF"))
  );

  // Host can reassign Bob's role/team in lobby
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("players").doc(BOB).update({
      role: "BOOTLEGGER",
      team: "THIEF",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Restore Bob to GUARD
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("players").doc(BOB).update({
      role: "MALL_COP",
      team: "GUARD",
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Non-host Charlie cannot reconfigure room team counts
  await assertFails(
    charlieDb.collection("rooms").doc("K9X2").update({
      guardCount: 1,
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Legendary vault case
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("vaults").doc("vault_crown").set({
      vaultId: "vault_crown",
      memberUids: members,
      itemId: "item_ruby_crown",
      itemType: "CROWN",
      rarity: "LEGENDARY",
      vaultStatus: "REAL",
      alarmTriggered: false,
      thiefUid: "",
      forgeryGrade: "",
      fakeImageBase64: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("vaults").doc("vault_crown").update({
      vaultStatus: "SWAPPED",
      alarmTriggered: true,
      thiefUid: ALICE,
      forgeryGrade: "Certified Bootleg",
      fakeImageBase64: "BBBB",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // ALL chat message allowed for all members
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("messages").doc("m_all_1").set({
      messageId: "m_all_1",
      memberUids: members,
      channel: "ALL",
      senderUid: ALICE,
      senderName: "Alice",
      senderTeam: "THIEF",
      kind: "TEXT",
      text: "Nice hat Bob!",
      pingX: 0,
      pingZ: 0,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc("K9X2").collection("messages")
      .where("memberUids", "array-contains", BOB)
      .where("channel", "==", "ALL")
      .get()
  );

  // Thief Team chat allowed for Alice & Charlie, denied for Guard Bob
  await assertSucceeds(
    aliceDb.collection("rooms").doc("K9X2").collection("messages").doc("m_thief_1").set({
      messageId: "m_thief_1",
      memberUids: members,
      channel: "THIEF_TEAM",
      senderUid: ALICE,
      senderName: "Alice",
      senderTeam: "THIEF",
      kind: "QUICK",
      text: "Distract East Wing!",
      pingX: 20,
      pingZ: -5,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    charlieDb.collection("rooms").doc("K9X2").collection("messages").doc("m_thief_1").get()
  );
  await assertFails(
    bobDb.collection("rooms").doc("K9X2").collection("messages").doc("m_thief_1").get()
  );
  await assertFails(
    bobDb.collection("rooms").doc("K9X2").collection("messages").doc("m_thief_spoof").set({
      messageId: "m_thief_spoof",
      memberUids: members,
      channel: "THIEF_TEAM",
      senderUid: BOB,
      senderName: "OfficerBob",
      senderTeam: "THIEF",
      kind: "TEXT",
      text: "Fake thief msg",
      pingX: 0,
      pingZ: 0,
      createdAt: ts,
    })
  );

  // Guard Radio allowed for Bob, denied for Thief Alice
  await assertSucceeds(
    bobDb.collection("rooms").doc("K9X2").collection("messages").doc("m_guard_1").set({
      messageId: "m_guard_1",
      memberUids: members,
      channel: "GUARD_RADIO",
      senderUid: BOB,
      senderName: "OfficerBob",
      senderTeam: "GUARD",
      kind: "PING",
      text: "Alarm in North Courtyard!",
      pingX: 0,
      pingZ: -28,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc("K9X2").collection("messages")
      .where("memberUids", "array-contains", BOB)
      .where("channel", "==", "GUARD_RADIO")
      .get()
  );
  await assertFails(
    aliceDb.collection("rooms").doc("K9X2").collection("messages").doc("m_guard_1").get()
  );
});
