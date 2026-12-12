const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_horde_01";
const BOB_UID = "bob_alliance_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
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

test("Unauthenticated user is denied access to all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("characters").get()
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("watchlist").get()
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      defaultRegion: "EU",
      defaultRuleset: "PvP",
      defaultFaction: "HORDE",
      createdAt: pastTime(),
      updatedAt: pastTime(),
    })
  );
});

test("User preferences: owner can create and partially update; cross-user and ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      defaultRegion: "EU",
      defaultRuleset: "PvP",
      defaultFaction: "HORDE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeCharacterId: "char_thrall",
      updatedAt: pastTime(1000),
    })
  );

  // Cannot mutate createdAt or add ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastTime(500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      defaultRegion: "US",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user read & write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      defaultRegion: "US",
      updatedAt: pastTime(1000),
    })
  );
});

test("Characters subcollection: valid Kotlin create, list, partial update, and isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  // Empty subcollection list succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("characters").get()
  );

  const charRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("characters")
    .doc("char_maru_main");

  await assertSucceeds(
    charRef.set({
      userId: ALICE_UID,
      name: "Marublade",
      region: "EU",
      ruleset: "PvP",
      faction: "HORDE",
      wowClass: "WARRIOR",
      spec: "Fury",
      level: 60,
      averageItemLevel: 63,
      sourceType: "WOWSIMS_IMPORT",
      talentsSummary: "17/34/0",
      equippedSlots: [
        { slot: "HEAD", itemId: 12640, name: "Lionheart Helm", itemLevel: 61, rarity: "EPIC" },
      ],
      baseStats: { strength: 290, agility: 145, stamina: 260, hitPct: 7.0, critPct: 24.5 },
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject storing @DocumentId `id` inside payload
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("char_bad_id")
      .set({
        id: "char_bad_id",
        userId: ALICE_UID,
        name: "Bad",
        region: "EU",
        ruleset: "PvP",
        faction: "HORDE",
        wowClass: "MAGE",
        spec: "Frost",
        level: 45,
        averageItemLevel: 44,
        sourceType: "SIMC_IMPORT",
        equippedSlots: [],
        baseStats: {},
        createdAt: created,
        updatedAt: created,
      })
  );

  // Partial update succeeds
  await assertSucceeds(
    charRef.update({
      averageItemLevel: 65,
      updatedAt: pastTime(1000),
    })
  );

  // Cross-user list & get rejected
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("characters").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("char_maru_main")
      .get()
  );
});

test("SimProfiles subcollection enforces parent character existence and owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastTime(10000);

  // Fails when referenced character does not exist
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("simProfiles")
      .doc("sim_orphan")
      .set({
        userId: ALICE_UID,
        characterId: "missing_char",
        label: "Raid Boss",
        fightStyle: "PATCHWERK",
        fightDurationSec: 180,
        buffFlags: ["MONGOOSE", "FOOD"],
        lastSimulatedDps: 812.4,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Create parent character first
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("char_1")
      .set({
        userId: ALICE_UID,
        name: "Shibamage",
        region: "US",
        ruleset: "Normal",
        faction: "HORDE",
        wowClass: "MAGE",
        spec: "Frost",
        level: 60,
        averageItemLevel: 60,
        sourceType: "SIMC_IMPORT",
        equippedSlots: [],
        baseStats: { intellect: 310, spellPower: 380 },
        createdAt: created,
        updatedAt: created,
      })
  );

  // Now simProfile creation succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("simProfiles")
      .doc("sim_raid_1")
      .set({
        userId: ALICE_UID,
        characterId: "char_1",
        label: "MC Boss",
        fightStyle: "PATCHWERK",
        fightDurationSec: 180,
        buffFlags: ["FLASK_SUPREME", "ARCANE_ELIXIR"],
        lastSimulatedDps: 695.2,
        createdAt: created,
        updatedAt: created,
      })
  );
});

test("Watchlist subcollection: valid create, targetPrice update, and immutable itemId", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  const watchRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("watchlist")
    .doc("item_13512");

  await assertSucceeds(
    watchRef.set({
      userId: ALICE_UID,
      itemId: 13512,
      itemName: "Flask of Supreme Power",
      region: "EU",
      ruleset: "PvP",
      category: "Consumables",
      targetPriceCopper: 1200000,
      lastSeenPriceCopper: 1345000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Update target price
  await assertSucceeds(
    watchRef.update({
      targetPriceCopper: 1150000,
      updatedAt: pastTime(1000),
    })
  );

  // Cannot change itemId
  await assertFails(
    watchRef.update({
      itemId: 99999,
      updatedAt: pastTime(500),
    })
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("watchlist").get()
  );
});
