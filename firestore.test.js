const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const DATABASE_ID = "ai-studio-android-homestay-5782726d-2406-400f-a6cf-de4e1bb62a59";

const PARENT1_UID = "parent1_uid";
const PARENT1_EMAIL = "parent1@example.com";
const PARENT2_UID = "parent2_uid";
const PARENT2_EMAIL = "parent2@example.com";
const STRANGER_UID = "stranger_uid";
const STRANGER_EMAIL = "stranger@example.com";
const HOMESTAY_ID = "homestay_family_01";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

function dbFor(uid, email, emailVerified = true) {
  return testEnv
    .authenticatedContext(uid, { email, email_verified: emailVerified })
    .firestore();
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(PARENT1_UID).get());
  await assertFails(unauthDb.collection("homestays").doc(HOMESTAY_ID).get());
  await assertFails(unauthDb.collection("homestays").get());
  await assertFails(
    unauthDb
      .collection("homestays")
      .doc(HOMESTAY_ID)
      .collection("guests")
      .doc("g1")
      .set({
        userId: PARENT1_UID,
        memberUids: [PARENT1_UID],
        allowedEmails: [PARENT1_EMAIL],
        name: "Unauthorized",
        city: "Pune",
        sampleData: false,
        visitCount: 0,
        lastVisitDate: "",
        createdAt: pastDate(),
        updatedAt: pastDate(),
      })
  );
});

test("UserProfile is strictly owner-only and rejects invalid payloads", async () => {
  const p1 = dbFor(PARENT1_UID, PARENT1_EMAIL);
  const stranger = dbFor(STRANGER_UID, STRANGER_EMAIL);
  const now = pastDate();

  await assertSucceeds(
    p1.collection("users").doc(PARENT1_UID).set({
      userId: PARENT1_UID,
      displayName: "Aai & Baba",
      email: PARENT1_EMAIL,
      activeHomestayId: HOMESTAY_ID,
      language: "en",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update language to Marathi
  await assertSucceeds(
    p1.collection("users").doc(PARENT1_UID).update({
      language: "mr",
      updatedAt: pastDate(1000),
    })
  );

  // Stranger cannot read or list
  await assertFails(stranger.collection("users").doc(PARENT1_UID).get());
  await assertFails(p1.collection("users").get());

  // Reject immutable createdAt tamper and ghost field
  await assertFails(
    p1.collection("users").doc(PARENT1_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    p1.collection("users").doc(PARENT1_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
  // Reject future timestamp
  await assertFails(
    p1.collection("users").doc(PARENT1_UID).update({
      language: "en",
      updatedAt: new Date(Date.now() + 120000),
    })
  );
});

test("Homestay creation, second parent invite/join, and stranger denial", async () => {
  const p1 = dbFor(PARENT1_UID, PARENT1_EMAIL);
  const p2 = dbFor(PARENT2_UID, PARENT2_EMAIL, true);
  const p2Unverified = dbFor(PARENT2_UID, PARENT2_EMAIL, false);
  const stranger = dbFor(STRANGER_UID, STRANGER_EMAIL, true);
  const now = pastDate(10000);

  // Parent 1 creates family homestay
  await assertSucceeds(
    p1.collection("homestays").doc(HOMESTAY_ID).set({
      ownerId: PARENT1_UID,
      name: "Sahyadri Family Homestay",
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL],
      defaultLanguage: "en",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Parent 1 authorizes Parent 2's email
  await assertSucceeds(
    p1.collection("homestays").doc(HOMESTAY_ID).update({
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      updatedAt: pastDate(5000),
    })
  );

  // Parent 2 with unverified email MUST be rejected (Email Spoofing Test)
  await assertFails(p2Unverified.collection("homestays").doc(HOMESTAY_ID).get());

  // Parent 2 with verified email can query & read & join memberUids
  await assertSucceeds(
    p2.collection("homestays").where("allowedEmails", "array-contains", PARENT2_EMAIL).get()
  );
  await assertSucceeds(
    p2.collection("homestays").doc(HOMESTAY_ID).update({
      memberUids: [PARENT1_UID, PARENT2_UID],
      updatedAt: pastDate(2000),
    })
  );

  // Parent 2 can now query by memberUids
  await assertSucceeds(
    p2.collection("homestays").where("memberUids", "array-contains", PARENT2_UID).get()
  );

  // Stranger is completely blocked
  await assertFails(stranger.collection("homestays").doc(HOMESTAY_ID).get());
  await assertFails(stranger.collection("homestays").get());
  await assertFails(
    stranger.collection("homestays").doc(HOMESTAY_ID).update({
      name: "Hacked",
      updatedAt: pastDate(1000),
    })
  );
});

test("Guests and Visits: relational Kotlin payloads, Marathi text, demo separation, and query alignment", async () => {
  const p1 = dbFor(PARENT1_UID, PARENT1_EMAIL);
  const p2 = dbFor(PARENT2_UID, PARENT2_EMAIL, true);
  const stranger = dbFor(STRANGER_UID, STRANGER_EMAIL, true);
  const now = pastDate(10000);

  await assertSucceeds(
    p1.collection("homestays").doc(HOMESTAY_ID).set({
      ownerId: PARENT1_UID,
      name: "Green Valley Homestay",
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      defaultLanguage: "en",
      createdAt: now,
      updatedAt: now,
    })
  );

  const guestsRef = p1.collection("homestays").doc(HOMESTAY_ID).collection("guests");
  const visitsRef = p1.collection("homestays").doc(HOMESTAY_ID).collection("visits");

  // Create guest (NO @DocumentId `id` field, optional strings omitted or valid)
  await assertSucceeds(
    guestsRef.doc("guest_deshmukh").set({
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      name: "Deshmukh Family",
      familyName: "Deshmukh",
      nameMarathi: "देशमुख कुटुंब",
      city: "Pune / पुणे",
      phone: "9822012345",
      notes: "Prefers ground floor room",
      sampleData: false,
      visitCount: 1,
      lastVisitDate: "2026-10-20",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject guest payload containing forbidden `@DocumentId` field `id`
  await assertFails(
    guestsRef.doc("guest_bad_id").set({
      id: "guest_bad_id",
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      name: "Bad Guest",
      city: "Pune",
      sampleData: false,
      visitCount: 0,
      lastVisitDate: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Create linked visit
  await assertSucceeds(
    visitsRef.doc("visit_01").set({
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      guestId: "guest_deshmukh",
      guestName: "Deshmukh Family",
      guestCity: "Pune / पुणे",
      checkInDate: "2026-10-20",
      checkOutDate: "2026-10-23",
      guestCount: 4,
      notes: "Diwali family trip",
      sampleData: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject invalid visit date and oversized guestCount
  await assertFails(
    visitsRef.doc("visit_bad").set({
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      guestId: "guest_deshmukh",
      guestName: "Deshmukh Family",
      guestCity: "Pune",
      checkInDate: "20-10-2026",
      checkOutDate: "2026-10-23",
      guestCount: 99,
      sampleData: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Aligned list query succeeds for member; unfiltered list fails
  await assertSucceeds(guestsRef.where("memberUids", "array-contains", PARENT1_UID).get());
  await assertSucceeds(visitsRef.where("memberUids", "array-contains", PARENT1_UID).get());
  await assertFails(guestsRef.get());
  await assertFails(visitsRef.get());

  // Parent 2 with verified allowed email can list via allowedEmails and update guest
  const p2Guests = p2.collection("homestays").doc(HOMESTAY_ID).collection("guests");
  await assertSucceeds(p2Guests.where("allowedEmails", "array-contains", PARENT2_EMAIL).get());
  await assertSucceeds(
    p2Guests.doc("guest_deshmukh").update({
      notes: "Also loves morning poha",
      updatedAt: pastDate(1000),
    })
  );

  // Cannot flip sampleData flag on update
  await assertFails(
    p2Guests.doc("guest_deshmukh").update({
      sampleData: true,
      updatedAt: pastDate(500),
    })
  );

  // Stranger cannot read or delete
  const sGuests = stranger.collection("homestays").doc(HOMESTAY_ID).collection("guests");
  await assertFails(sGuests.doc("guest_deshmukh").get());
  await assertFails(sGuests.doc("guest_deshmukh").delete());
  await assertFails(sGuests.where("memberUids", "array-contains", PARENT1_UID).get());
  await assertFails(sGuests.where("allowedEmails", "array-contains", PARENT1_EMAIL).get());
  await assertFails(sGuests.get());
  const emptySnap = await assertSucceeds(sGuests.where("memberUids", "array-contains", STRANGER_UID).get());
  if (emptySnap.size !== 0) {
    throw new Error(`Expected 0 docs for stranger, got ${emptySnap.size}`);
  }
});

test("Spreadsheet import payloads: empty city and billAmount / totalBillAmount bounds", async () => {
  const p1 = dbFor(PARENT1_UID, PARENT1_EMAIL);
  const p2 = dbFor(PARENT2_UID, PARENT2_EMAIL, true);
  const stranger = dbFor(STRANGER_UID, STRANGER_EMAIL, true);
  const now = pastDate(10000);

  await assertSucceeds(
    p1.collection("homestays").doc(HOMESTAY_ID).set({
      ownerId: PARENT1_UID,
      name: "Riddhi Home Stay",
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      defaultLanguage: "en",
      createdAt: now,
      updatedAt: now,
    })
  );

  const guestsRef = p1.collection("homestays").doc(HOMESTAY_ID).collection("guests");
  const visitsRef = p1.collection("homestays").doc(HOMESTAY_ID).collection("visits");

  // Guest with empty city and valid totalBillAmount succeeds
  await assertSucceeds(
    guestsRef.doc("rhs_g_abc123def456").set({
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      name: "Sagar Jadhav",
      familyName: "Jadhav",
      city: "",
      sampleData: false,
      visitCount: 9,
      totalBillAmount: 4160,
      lastVisitDate: "2026-11-10",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Visit with empty guestCity and valid billAmount succeeds
  await assertSucceeds(
    visitsRef.doc("rhs_v_2026_0001").set({
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      guestId: "rhs_g_abc123def456",
      guestName: "Sagar Jadhav",
      guestCity: "",
      checkInDate: "2026-11-10",
      checkOutDate: "2026-11-10",
      guestCount: 1,
      billAmount: 600,
      notes: "Sr no 1 (2026)",
      sampleData: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Negative totalBillAmount fails
  await assertFails(
    guestsRef.doc("rhs_g_negbill").set({
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      name: "Invalid Guest",
      city: "",
      sampleData: false,
      visitCount: 1,
      totalBillAmount: -100,
      lastVisitDate: "2026-11-10",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Negative and oversized billAmount fail
  await assertFails(
    visitsRef.doc("rhs_v_neg").set({
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      guestId: "rhs_g_abc123def456",
      guestName: "Sagar Jadhav",
      guestCity: "",
      checkInDate: "2026-11-10",
      checkOutDate: "2026-11-10",
      guestCount: 1,
      billAmount: -1,
      sampleData: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    visitsRef.doc("rhs_v_huge").set({
      userId: PARENT1_UID,
      memberUids: [PARENT1_UID],
      allowedEmails: [PARENT1_EMAIL, PARENT2_EMAIL],
      guestId: "rhs_g_abc123def456",
      guestName: "Sagar Jadhav",
      guestCity: "",
      checkInDate: "2026-11-10",
      checkOutDate: "2026-11-10",
      guestCount: 1,
      billAmount: 99999999,
      sampleData: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Parent 2 can update billAmount and totalBillAmount
  await assertSucceeds(
    p2.collection("homestays").doc(HOMESTAY_ID).collection("visits").doc("rhs_v_2026_0001").update({
      billAmount: 750,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    p2.collection("homestays").doc(HOMESTAY_ID).collection("guests").doc("rhs_g_abc123def456").update({
      totalBillAmount: 4310,
      city: "Kolhapur",
      updatedAt: pastDate(1000),
    })
  );

  // Stranger remains denied
  await assertFails(
    stranger.collection("homestays").doc(HOMESTAY_ID).collection("visits").doc("rhs_v_2026_0001").get()
  );
});

