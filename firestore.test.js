const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const DEVICE_A = "a1b2c3d4e5f60708192a3b4c5d6e7f80";
const DEVICE_B = "f0e1d2c3b4a5968778695a4b3c2d1e0f";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("packages").get());
  await assertFails(unauthDb.collection("activation_codes").doc("test_code").get());
  await assertFails(unauthDb.collection("payment_requests").where("uid", "==", ALICE_UID).get());
});

test("User signup create, session update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      boundDeviceId: DEVICE_A,
      activeDeviceId: DEVICE_A,
      activeSessionToken: "token_1",
      planType: "none",
      hasUsedTrial: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cannot self-assign paid plan on create
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      email: "bob@example.com",
      boundDeviceId: DEVICE_B,
      activeDeviceId: DEVICE_B,
      activeSessionToken: "token_2",
      planType: "paid",
      hasUsedTrial: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      boundDeviceId: DEVICE_B,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Session refresh succeeds without altering boundDeviceId
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeDeviceId: DEVICE_A,
      activeSessionToken: "token_2",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("30-minute free trial enforces 1 device = 1 trial ever", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const trialExp = new Date(Date.now() + 30 * 60 * 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      boundDeviceId: DEVICE_A,
      activeDeviceId: DEVICE_A,
      activeSessionToken: "token_1",
      planType: "none",
      hasUsedTrial: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("trial_devices").doc(DEVICE_A), {
    deviceId: DEVICE_A,
    uid: ALICE_UID,
    createdAt: new Date(Date.now() - 1000),
  });
  batch.update(aliceDb.collection("users").doc(ALICE_UID), {
    hasUsedTrial: true,
    planType: "trial",
    expiresAt: trialExp,
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(batch.commit());

  // Second account on same hardware device cannot claim trial
  await assertFails(
    bobDb.collection("trial_devices").doc(DEVICE_A).set({
      deviceId: DEVICE_A,
      uid: BOB_UID,
      createdAt: new Date(Date.now() - 500),
    })
  );
});

test("activation_codes denies list queries and validates atomic redemption", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("activation_codes").doc("CODE15D").set({
      active: true,
      maxUses: 1,
      usedCount: 0,
      targetPackage: "any",
      durationDays: 15,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // List query on activation_codes MUST fail
  await assertFails(aliceDb.collection("activation_codes").get());
  // Single-doc lookup succeeds
  await assertSucceeds(aliceDb.collection("activation_codes").doc("CODE15D").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      boundDeviceId: DEVICE_A,
      activeDeviceId: DEVICE_A,
      activeSessionToken: "t1",
      planType: "none",
      hasUsedTrial: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  const batch = aliceDb.batch();
  batch.update(aliceDb.collection("activation_codes").doc("CODE15D"), {
    usedCount: 1,
    lastUsedBy: ALICE_UID,
    lastUsedAt: new Date(Date.now() - 1000),
  });
  batch.update(aliceDb.collection("users").doc(ALICE_UID), {
    planType: "15 Days Pro",
    expiresAt: new Date(Date.now() + 15 * 86400 * 1000),
    lastActivatedCode: "CODE15D",
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(batch.commit());

  // Second redemption beyond maxUses=1 fails
  await assertFails(
    bobDb.collection("activation_codes").doc("CODE15D").update({
      usedCount: 2,
      lastUsedBy: BOB_UID,
      lastUsedAt: new Date(Date.now() - 500),
    })
  );
});

test("payment_requests enforces owner-scoped list, pending status, and unique TrxID", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Unfiltered list fails
  await assertFails(aliceDb.collection("payment_requests").get());

  // Nagad payment paired atomically with used_trx_ids
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("used_trx_ids").doc("TRX998877"), {
    uid: ALICE_UID,
    trxId: "TRX998877",
    method: "nagad",
    createdAt: now,
  });
  batch.set(aliceDb.collection("payment_requests").doc("req_001"), {
    uid: ALICE_UID,
    email: "alice@example.com",
    packageId: "pkg_15d",
    packageName: "15 Days Pro",
    durationDays: 15,
    amountBdt: 50,
    amountUsd: 0.4,
    method: "nagad",
    senderNumber: "01711223344",
    trxId: "TRX998877",
    status: "pending",
    createdAt: now,
  });
  await assertSucceeds(batch.commit());

  // Owner-filtered query succeeds
  await assertSucceeds(aliceDb.collection("payment_requests").where("uid", "==", ALICE_UID).get());

  // Cannot self-approve
  await assertFails(
    aliceDb.collection("payment_requests").doc("req_002").set({
      uid: ALICE_UID,
      email: "alice@example.com",
      packageId: "pkg_15d",
      packageName: "15 Days Pro",
      durationDays: 15,
      amountBdt: 50,
      amountUsd: 0.4,
      method: "binance",
      senderBinanceId: "88112233",
      screenshotBase64: "abc123",
      status: "approved",
      createdAt: now,
    })
  );

  // Duplicate TrxID fails
  await assertFails(
    bobDb.collection("used_trx_ids").doc("TRX998877").set({
      uid: BOB_UID,
      trxId: "TRX998877",
      method: "nagad",
      createdAt: now,
    })
  );

  // Binance Pay with screenshot succeeds
  await assertSucceeds(
    bobDb.collection("payment_requests").doc("req_003").set({
      uid: BOB_UID,
      email: "bob@example.com",
      packageId: "pkg_30d",
      packageName: "30 Days Pro",
      durationDays: 30,
      amountBdt: 100,
      amountUsd: 0.8,
      method: "binance",
      senderBinanceId: "554433221",
      screenshotBase64: "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
      status: "pending",
      createdAt: now,
    })
  );
});
