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
const DEVICE_ALICE = "hw_device_alice_abc123";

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

test("Unauthenticated users cannot read or write any collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("packages").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("payment_requests").where("uid", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("activation_codes").doc("CODE1").get());
});

test("Users can create own profile, update session token, but cannot spoof plan or change boundDeviceId", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      boundDeviceId: DEVICE_ALICE,
      activeSessionToken: "token_1",
      hasUsedTrial: false,
      planStatus: "free",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Session refresh on same device succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeSessionToken: "token_2",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Changing boundDeviceId or directly spoofing planStatus fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      boundDeviceId: "other_device",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      planStatus: "active",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob cannot read Alice's profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
});

test("4-Hour Trial atomic claim succeeds once per hardware device and rejects second attempt", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      boundDeviceId: DEVICE_ALICE,
      activeSessionToken: "token_1",
      hasUsedTrial: false,
      planStatus: "free",
      createdAt: now,
      updatedAt: now,
    })
  );

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("trial_devices").doc(DEVICE_ALICE), {
    deviceId: DEVICE_ALICE,
    uid: ALICE_UID,
    claimedAt: new Date(Date.now() - 1000),
  });
  batch.update(aliceDb.collection("users").doc(ALICE_UID), {
    hasUsedTrial: true,
    planStatus: "trial",
    activePackageName: "4-Hour Free Trial",
    planExpiresAt: new Date(Date.now() + 4 * 3600 * 1000),
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(batch.commit());

  // Second trial claim on same device must fail
  await assertFails(
    aliceDb.collection("trial_devices").doc(DEVICE_ALICE).set({
      deviceId: DEVICE_ALICE,
      uid: ALICE_UID,
      claimedAt: new Date(Date.now() - 500),
    })
  );
});

test("Activation code list is forbidden; single get and atomic redemption succeed once", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("activation_codes").doc("PROMO99").set({
      code: "PROMO99",
      targetPackage: "any",
      durationDays: 30,
      isActive: true,
      isUsed: false,
    });
    await db.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      boundDeviceId: DEVICE_ALICE,
      activeSessionToken: "token_1",
      hasUsedTrial: false,
      planStatus: "free",
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 5000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("activation_codes").get());
  await assertSucceeds(aliceDb.collection("activation_codes").doc("PROMO99").get());

  const batch = aliceDb.batch();
  batch.update(aliceDb.collection("activation_codes").doc("PROMO99"), {
    isUsed: true,
    usedByUid: ALICE_UID,
    usedAt: new Date(Date.now() - 500),
  });
  batch.update(aliceDb.collection("users").doc(ALICE_UID), {
    planStatus: "active",
    activePackageName: "Monthly Pro",
    planExpiresAt: new Date(Date.now() + 30 * 86400 * 1000),
    redeemedCode: "PROMO99",
    updatedAt: new Date(Date.now() - 500),
  });
  await assertSucceeds(batch.commit());
});

test("Payment request creation, unique TrxID lock, and scoped query succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("used_trx_ids").doc("TRX123456").set({
      trxId: "TRX123456",
      uid: ALICE_UID,
      method: "bkash",
      createdAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("payment_requests").doc("req_1").set({
      uid: ALICE_UID,
      userId: ALICE_UID,
      userEmail: "alice@example.com",
      packageId: "pkg_1",
      packageName: "Monthly Pro",
      amountBdt: 250,
      durationDays: 30,
      method: "bkash",
      senderNumber: "01700000000",
      trxId: "TRX123456",
      status: "pending",
      deviceId: DEVICE_ALICE,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("payment_requests").where("uid", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("payment_requests").get());
  await assertFails(bobDb.collection("payment_requests").doc("req_1").get());
});

test("FamsUpTasks trial_devices_famsup claim succeeds once and expiresAtFamsUp spoofing is rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      boundDeviceId: DEVICE_ALICE,
      activeSessionToken: "token_1",
      hasUsedTrial: false,
      planStatus: "free",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Direct spoofing of expiresAtFamsUp without trial doc or code must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      planStatusFamsUp: "active",
      planTypeFamsUp: "active",
      expiresAtFamsUp: new Date(Date.now() + 30 * 86400 * 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Atomic 4h FamsUp trial claim succeeds once per hardware device
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("trial_devices_famsup").doc(DEVICE_ALICE), {
    deviceId: DEVICE_ALICE,
    uid: ALICE_UID,
    claimedAt: new Date(Date.now() - 1000),
  });
  batch.update(aliceDb.collection("users").doc(ALICE_UID), {
    hasUsedTrialFamsUp: true,
    planStatusFamsUp: "trial",
    planTypeFamsUp: "trial",
    activePackageNameFamsUp: "FamsUp 4-Hour Free Trial",
    planExpiresAtFamsUp: new Date(Date.now() + 4 * 3600 * 1000),
    expiresAtFamsUp: new Date(Date.now() + 4 * 3600 * 1000),
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(batch.commit());

  // Second FamsUp trial claim on same device must fail
  await assertFails(
    aliceDb.collection("trial_devices_famsup").doc(DEVICE_ALICE).set({
      deviceId: DEVICE_ALICE,
      uid: ALICE_UID,
      claimedAt: new Date(Date.now() - 500),
    })
  );
});

