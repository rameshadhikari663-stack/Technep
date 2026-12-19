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

function pastTimestamp(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function futureTimestamp(offsetMs = 60000) {
  return new Date(Date.now() + offsetMs);
}

function validSettingsPayload(uid, ts = pastTimestamp()) {
  return {
    userId: uid,
    backendUrl: "http://10.0.2.2:8000/",
    preferPythonBackend: true,
    accountBalance: 10000.0,
    riskPerTradePct: 1.0,
    maxDailyRiskPct: 3.0,
    maxDrawdownPct: 10.0,
    minRiskRewardRatio: 1.5,
    minIndicatorAgreement: 3,
    maxStalenessSeconds: 900,
    requireMtfConfirmation: true,
    notificationsEnabled: true,
    preNewsRestrictionMinutes: 30,
    postNewsRestrictionMinutes: 20,
    asianStartUtcHour: 0,
    asianEndUtcHour: 9,
    londonStartUtcHour: 7,
    londonEndUtcHour: 16,
    nyStartUtcHour: 13,
    nyEndUtcHour: 22,
    pivotLength: 5,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validSignalPayload(uid, ts = pastTimestamp()) {
  return {
    userId: uid,
    symbol: "BTC-USD",
    assetName: "Bitcoin",
    marketType: "CRYPTO",
    action: "BUY",
    timeframe: "15m",
    entryPrice: 95000.0,
    stopLoss: 94000.0,
    takeProfit: 97500.0,
    riskRewardRatio: 2.5,
    calibratedConfidence: 0.78,
    rawEnsembleScore: 0.65,
    trendDirection: "BULLISH",
    regime: "TRENDING",
    supportingIndicatorsSummary: "Bullish 15m FVG + SSL Sweep + MSS",
    rationale: "Confluence aligned with 4H bullish order block.",
    engineOrigin: "LOCAL_ICT_SMC",
    dataStatus: "LIVE",
    generatedAtMillis: Date.now() - 5000,
    expiresAtMillis: Date.now() + 3600000,
    outcomeStatus: "OPEN",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validAlertPayload(uid, ts = pastTimestamp()) {
  return {
    userId: uid,
    title: "BTC-USD Bullish 15m FVG",
    message: "Price entered discount order block after SSL sweep.",
    severity: "SIGNAL",
    symbol: "BTC-USD",
    createdAtMillis: Date.now() - 2000,
    read: false,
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("watchlist").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .doc("sig_1")
      .set(validSignalPayload(ALICE_UID))
  );
});

test("Owner can create, read, update profile while non-owner and list are denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTimestamp();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Trader",
      email: "alice@example.com",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Pro",
      updatedAt: pastTimestamp(1000),
    })
  );
  // Cross-user PII read & root users list blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
  // Shadow field injection rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastTimestamp(500),
    })
  );
});

test("Owner watchlist CRUD and cross-user isolation match Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTimestamp();

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("watchlist")
      .doc("EURUSD_eq_X")
      .set({
        userId: ALICE_UID,
        symbol: "EURUSD=X",
        addedAtMillis: Date.now() - 1000,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Matches Kotlin repository: collection("users").document(uid).collection("watchlist").orderBy("addedAtMillis")
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("watchlist")
      .orderBy("addedAtMillis")
      .get()
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("watchlist")
      .doc("EURUSD_eq_X")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("watchlist")
      .doc("EURUSD_eq_X")
      .delete()
  );
  // Reject invalid future timestamp & extra @DocumentId field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("watchlist")
      .doc("BTC-USD")
      .set({
        id: "BTC-USD",
        userId: ALICE_UID,
        symbol: "BTC-USD",
        addedAtMillis: Date.now(),
        createdAt: ts,
        updatedAt: ts,
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("watchlist")
      .doc("ETH-USD")
      .set({
        userId: ALICE_UID,
        symbol: "ETH-USD",
        addedAtMillis: Date.now(),
        createdAt: futureTimestamp(),
        updatedAt: ts,
      })
  );
});

test("Signals create, list, outcome update, and immutable field guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const payload = validSignalPayload(ALICE_UID);
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .doc("sig_001")
      .set(payload)
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .orderBy("generatedAtMillis", "desc")
      .limit(200)
      .get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .doc("sig_001")
      .update({
        outcomeStatus: "HIT_TP",
        updatedAt: pastTimestamp(500),
      })
  );
  // Cannot mutate immutable entryPrice or createdAt
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .doc("sig_001")
      .update({
        entryPrice: 1.0,
        updatedAt: pastTimestamp(200),
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .doc("sig_001")
      .update({
        createdAt: pastTimestamp(200),
        updatedAt: pastTimestamp(200),
      })
  );
  // Reject invalid enum & cross-user read
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .doc("sig_002")
      .set({ ...payload, action: "SHORT_ALL_IN" })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .doc("sig_001")
      .get()
  );
});

test("Alerts create, read flag update, list, and delete obey schema bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("alerts")
      .doc("alert_1")
      .set(validAlertPayload(ALICE_UID))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("alerts")
      .orderBy("createdAtMillis", "desc")
      .limit(100)
      .get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("alerts")
      .doc("alert_1")
      .update({
        read: true,
        updatedAt: pastTimestamp(500),
      })
  );
  // Cannot alter severity or message on update
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("alerts")
      .doc("alert_1")
      .update({
        severity: "EMERGENCY",
        updatedAt: pastTimestamp(200),
      })
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("alerts")
      .doc("alert_1")
      .delete()
  );
});

test("Settings create, partial update, and out-of-bounds rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .set(validSettingsPayload(ALICE_UID))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .update({
        pivotLength: 8,
        minRiskRewardRatio: 2.0,
        updatedAt: pastTimestamp(500),
      })
  );
  // Reject invalid pivotLength out of [2,50]
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .update({
        pivotLength: 1,
        updatedAt: pastTimestamp(200),
      })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .get()
  );
});
