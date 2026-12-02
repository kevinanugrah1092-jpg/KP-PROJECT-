const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "kp_admin_uid_001";
const ADMIN_EMAIL = "kevinanugrah1092@gmail.com";
const USER_A_UID = "viewer_alice_101";
const USER_B_UID = "viewer_bob_202";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowMinus(ms = 1000) {
  return new Date(Date.now() - ms);
}

function validMoviePayload(creatorUid, status = "PUBLISHED") {
  const ts = nowMinus(5000);
  return {
    title: "Garuda Cyber Strike",
    description: "Film aksi nasional resolusi Full HD.",
    category: "Film Action",
    posterUrl: "https://example.com/poster.jpg",
    backdropUrl: "https://example.com/backdrop.jpg",
    videoUrl: "https://example.com/video.mp4",
    localFilePath: "",
    trailerUrl: "",
    backupVideoUrl: "https://example.com/backup.mp4",
    storageProvider: "cloud_cdn",
    year: 2025,
    rating: 9.0,
    duration: "1j 50m",
    director: "KP PROJECT",
    views: 1,
    featured: true,
    popular: true,
    newRelease: true,
    addedByAdmin: true,
    orientation: "landscape",
    status,
    createdByUid: creatorUid,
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

test("1. Unauthenticated callers cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("movies").where("status", "==", "PUBLISHED").get());
  await assertFails(unauthDb.collection("users").doc(USER_A_UID).get());
  await assertFails(unauthDb.collection("supportChats").doc(USER_A_UID).get());
  await assertFails(unauthDb.collection("notifications").where("recipientId", "==", "ALL").get());
});

test("2. RBAC & PII: Users cannot self-assign ADMIN, spoof unverified email, or read other profiles", async () => {
  const ts = nowMinus(2000);
  const aliceDb = testEnv
    .authenticatedContext(USER_A_UID, { email: "alice@example.com", email_verified: true })
    .firestore();

  // Regular user cannot self-assign ADMIN
  await assertFails(
    aliceDb.collection("users").doc(USER_A_UID).set({
      userId: USER_A_UID,
      email: "alice@example.com",
      displayName: "Alice",
      photoUrl: "",
      role: "ADMIN",
      joinedAt: "01 Des 2026",
      loginCount: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Regular user can create USER profile and update displayName/photoUrl ONLY (not role)
  await assertSucceeds(
    aliceDb.collection("users").doc(USER_A_UID).set({
      userId: USER_A_UID,
      email: "alice@example.com",
      displayName: "Alice",
      photoUrl: "",
      role: "USER",
      joinedAt: "01 Des 2026",
      loginCount: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(USER_A_UID).update({
      displayName: "Alice Baru",
      photoUrl: "https://example.com/alice.jpg",
      updatedAt: nowMinus(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(USER_A_UID).update({
      role: "ADMIN",
      updatedAt: nowMinus(400),
    })
  );

  // Unverified admin email spoofing rejected
  const spoofDb = testEnv
    .authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(
    spoofDb.collection("movies").doc("spoof_movie").set(validMoviePayload("spoof_uid"))
  );

  // Cross-user PII read rejected
  const bobDb = testEnv
    .authenticatedContext(USER_B_UID, { email: "bob@example.com", email_verified: true })
    .firestore();
  await assertFails(bobDb.collection("users").doc(USER_A_UID).get());
  await assertFails(bobDb.collection("users").get());

  // Non-admin CANNOT use reserved ADMIN KP PROJECT displayName
  await assertFails(
    bobDb.collection("users").doc(USER_B_UID).set({
      userId: USER_B_UID,
      email: "bob@example.com",
      displayName: "ADMIN KP PROJECT",
      photoUrl: "",
      role: "USER",
      joinedAt: "01 Des 2026",
      loginCount: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(USER_A_UID).update({
      displayName: "admin kp project",
      updatedAt: nowMinus(300),
    })
  );
});

test("3. Verified Admin KP PROJECT can upload HTTPS movies, edit, delete; local file:// videoUrl rejected", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();

  // Reject local file:// URI in Firestore movie catalog
  const localInvalidPayload = validMoviePayload(ADMIN_UID, "PUBLISHED");
  localInvalidPayload.videoUrl = "file:///data/local/video.mp4";
  await assertFails(adminDb.collection("movies").doc("movie_local").set(localInvalidPayload));

  // Valid HTTPS movie publish succeeds
  await assertSucceeds(
    adminDb.collection("movies").doc("movie_cloud").set(validMoviePayload(ADMIN_UID, "PUBLISHED"))
  );

  // Admin can list users & collectionGroup ratings/comments
  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(adminDb.collectionGroup("ratings").get());
  await assertSucceeds(adminDb.collectionGroup("comments").get());

  // Regular user cannot create/edit/delete movies
  const aliceDb = testEnv
    .authenticatedContext(USER_A_UID, { email: "alice@example.com", email_verified: true })
    .firestore();
  await assertFails(
    aliceDb.collection("movies").doc("movie_hacker").set(validMoviePayload(USER_A_UID, "PUBLISHED"))
  );
  await assertFails(
    aliceDb.collection("movies").doc("movie_cloud").update({ title: "Hacked", updatedAt: nowMinus(200) })
  );
  await assertFails(aliceDb.collection("movies").doc("movie_cloud").delete());

  // Admin deletes movie cleanly
  await assertSucceeds(adminDb.collection("movies").doc("movie_cloud").delete());
});

test("4. Ratings (1-10) & Comments: Users rate 1-10, update rating, cannot impersonate ADMIN KP PROJECT; Admin replies & deletes", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  const aliceDb = testEnv
    .authenticatedContext(USER_A_UID, { email: "alice@example.com", email_verified: true })
    .firestore();
  const bobDb = testEnv
    .authenticatedContext(USER_B_UID, { email: "bob@example.com", email_verified: true })
    .firestore();

  await assertSucceeds(
    adminDb.collection("movies").doc("m1").set(validMoviePayload(ADMIN_UID, "PUBLISHED"))
  );

  const ts = nowMinus(1000);
  // Alice rates 7/10, Bob rates 10/10
  await assertSucceeds(
    aliceDb.collection("movies").doc("m1").collection("ratings").doc(USER_A_UID).set({
      movieId: "m1",
      userId: USER_A_UID,
      stars: 7,
      raterRole: "USER",
      countAsViewerRating: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("movies").doc("m1").collection("ratings").doc(USER_B_UID).set({
      movieId: "m1",
      userId: USER_B_UID,
      stars: 10,
      raterRole: "USER",
      countAsViewerRating: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Alice updates her rating to 9/10
  await assertSucceeds(
    aliceDb.collection("movies").doc("m1").collection("ratings").doc(USER_A_UID).update({
      stars: 9,
      raterRole: "USER",
      countAsViewerRating: true,
      updatedAt: nowMinus(400),
    })
  );
  // Signed-in users can read collectionGroup ratings to compute X/10 poster averages
  await assertSucceeds(aliceDb.collectionGroup("ratings").get());

  // Out-of-bounds ratings (0 and 11) and role spoofing MUST FAIL
  await assertFails(
    aliceDb.collection("movies").doc("m1").collection("ratings").doc(USER_A_UID).update({
      stars: 11,
      updatedAt: nowMinus(300),
    })
  );
  await assertFails(
    aliceDb.collection("movies").doc("m1").collection("ratings").doc(USER_A_UID).update({
      stars: 0,
      updatedAt: nowMinus(300),
    })
  );
  await assertFails(
    aliceDb.collection("movies").doc("m1").collection("ratings").doc(USER_B_UID).set({
      movieId: "m1",
      userId: USER_B_UID,
      stars: 8,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Alice posts normal comment
  await assertSucceeds(
    aliceDb.collection("movies").doc("m1").collection("comments").doc("c1").set({
      movieId: "m1",
      userId: USER_A_UID,
      authorName: "Alice",
      authorPhotoUrl: "",
      authorRole: "USER",
      text: "Filmnya keren!",
      parentCommentId: "",
      adminReply: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Alice CANNOT impersonate ADMIN or use ADMIN KP PROJECT name
  await assertFails(
    aliceDb.collection("movies").doc("m1").collection("comments").doc("c_spoof").set({
      movieId: "m1",
      userId: USER_A_UID,
      authorName: "Admin Palsu",
      authorPhotoUrl: "",
      authorRole: "ADMIN",
      text: "Halo ini admin palsu",
      parentCommentId: "",
      adminReply: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("movies").doc("m1").collection("comments").doc("c_spoof_name").set({
      movieId: "m1",
      userId: USER_A_UID,
      authorName: "ADMIN KP PROJECT",
      authorPhotoUrl: "",
      authorRole: "USER",
      text: "Menyamar jadi admin",
      parentCommentId: "",
      adminReply: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob cannot edit/delete Alice's comment
  await assertFails(
    bobDb.collection("movies").doc("m1").collection("comments").doc("c1").update({
      text: "Diubah Bob",
      updatedAt: nowMinus(500),
    })
  );
  await assertFails(bobDb.collection("movies").doc("m1").collection("comments").doc("c1").delete());

  // Admin KP PROJECT can reply with ADMIN role and can delete comments
  await assertSucceeds(
    adminDb.collection("movies").doc("m1").collection("comments").doc("c_reply").set({
      movieId: "m1",
      userId: ADMIN_UID,
      authorName: "ADMIN KP PROJECT",
      authorPhotoUrl: "",
      authorRole: "ADMIN",
      text: "Terima kasih sudah menonton!",
      parentCommentId: "c1",
      adminReply: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(adminDb.collection("movies").doc("m1").collection("comments").doc("c1").delete());
});

test("5. Support Chat & Notifications: Strict per-user isolation + Admin access + Broadcast control", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  const aliceDb = testEnv
    .authenticatedContext(USER_A_UID, { email: "alice@example.com", email_verified: true })
    .firestore();
  const bobDb = testEnv
    .authenticatedContext(USER_B_UID, { email: "bob@example.com", email_verified: true })
    .firestore();
  const ts = nowMinus(1000);

  // Alice creates support chat thread & sends message
  await assertSucceeds(
    aliceDb.collection("supportChats").doc(USER_A_UID).set({
      userId: USER_A_UID,
      userName: "Alice",
      userPhotoUrl: "",
      lastMessage: "Halo admin, butuh bantuan",
      lastSenderRole: "USER",
      unreadByAdmin: 1,
      unreadByUser: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("supportChats").doc(USER_A_UID).collection("messages").doc("msg1").set({
      userId: USER_A_UID,
      senderId: USER_A_UID,
      senderName: "Alice",
      senderPhotoUrl: "",
      senderRole: "USER",
      text: "Halo admin, butuh bantuan",
      screenshotUrl: "",
      readByRecipient: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Alice CANNOT send support message using ADMIN KP PROJECT senderName
  await assertFails(
    aliceDb.collection("supportChats").doc(USER_A_UID).collection("messages").doc("msg_spoof").set({
      userId: USER_A_UID,
      senderId: USER_A_UID,
      senderName: "ADMIN KP PROJECT",
      senderPhotoUrl: "",
      senderRole: "USER",
      text: "Halo menyamar",
      screenshotUrl: "",
      readByRecipient: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob CANNOT read Alice's chat thread or messages or list all supportChats
  await assertFails(bobDb.collection("supportChats").doc(USER_A_UID).get());
  await assertFails(
    bobDb.collection("supportChats").doc(USER_A_UID).collection("messages").get()
  );
  await assertFails(bobDb.collection("supportChats").get());

  // Bob's filtered query for his own chats succeeds
  await assertSucceeds(
    bobDb.collection("supportChats").where("userId", "==", USER_B_UID).get()
  );

  // Admin can list all threads and reply to Alice
  await assertSucceeds(adminDb.collection("supportChats").get());
  await assertSucceeds(
    adminDb.collection("supportChats").doc(USER_A_UID).collection("messages").doc("msg2").set({
      userId: USER_A_UID,
      senderId: ADMIN_UID,
      senderName: "ADMIN KP PROJECT",
      senderPhotoUrl: "",
      senderRole: "ADMIN",
      text: "Baik kak, kami bantu cek ya.",
      screenshotUrl: "",
      readByRecipient: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Notifications: Admin can broadcast NEW_MOVIE; Alice CANNOT broadcast NEW_MOVIE
  await assertSucceeds(
    adminDb.collection("notifications").doc("n1").set({
      recipientId: "ALL",
      type: "NEW_MOVIE",
      title: "KP PROJECT MOVIE",
      message: "Film baru telah tersedia di KP PROJECT MOVIE",
      movieId: "m1",
      posterUrl: "https://example.com/poster.jpg",
      chatUserId: "",
      createdByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("notifications").doc("n_spoof").set({
      recipientId: "ALL",
      type: "NEW_MOVIE",
      title: "Palsu",
      message: "Spam",
      movieId: "m1",
      posterUrl: "",
      chatUserId: "",
      createdByUid: USER_A_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("notifications").where("recipientId", "==", "ALL").get()
  );
  await assertSucceeds(
    aliceDb.collection("notifications").where("recipientId", "==", USER_A_UID).get()
  );
});

test("6. Movie storage/codec metadata & Admin-only BuildDistribution APK link RBAC", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  const aliceDb = testEnv
    .authenticatedContext(USER_A_UID, { email: "alice@example.com", email_verified: true })
    .firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = nowMinus(1000);

  // Admin can publish movie with full MP4 H.264/AAC & Firebase Storage path metadata
  const richMovie = {
    ...validMoviePayload(ADMIN_UID, "PUBLISHED"),
    storageProvider: "firebase_storage",
    storagePath: "videos/1700000_garuda.mp4",
    posterStoragePath: "posters/1700000_garuda.jpg",
    trailerStoragePath: "trailers/1700000_trailer.mp4",
    videoMimeType: "video/mp4",
    videoCodec: "H.264",
    audioCodec: "AAC",
    videoWidth: 1920,
    videoHeight: 1080,
    durationMs: 6600000,
    fileSizeBytes: 524288000,
  };
  await assertSucceeds(adminDb.collection("movies").doc("m_hd").set(richMovie));
  await assertSucceeds(aliceDb.collection("movies").doc("m_hd").get());

  // Regular user & unauthenticated CANNOT read or write buildDistribution
  const buildDoc = {
    releaseId: "latest",
    versionName: "1.0",
    versionCode: 1,
    apkFileName: "kp-project-movie-v1.0.apk",
    fileSizeBytes: 24500000,
    storagePath: "admin_builds/kp-project-movie-v1.0.apk",
    downloadUrl: "https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0423450063.firebasestorage.app/o/admin_builds%2Fkp.apk?alt=media&token=abc",
    sha256: "abc123",
    generatedByUid: ADMIN_UID,
    generatedByName: "ADMIN KP PROJECT",
    createdAt: ts,
    updatedAt: ts,
  };

  await assertFails(unauthDb.collection("buildDistribution").doc("latest").get());
  await assertFails(aliceDb.collection("buildDistribution").doc("latest").get());
  await assertFails(aliceDb.collection("buildDistribution").get());
  await assertFails(aliceDb.collection("buildDistribution").doc("latest").set(buildDoc));

  // Unverified admin email CANNOT read or write buildDistribution
  const spoofDb = testEnv
    .authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(spoofDb.collection("buildDistribution").doc("latest").set(buildDoc));
  await assertFails(spoofDb.collection("buildDistribution").doc("latest").get());

  // Verified Admin KP PROJECT can create, update, read, and delete buildDistribution
  await assertSucceeds(adminDb.collection("buildDistribution").doc("latest").set(buildDoc));
  await assertSucceeds(adminDb.collection("buildDistribution").doc("latest").get());
  await assertSucceeds(
    adminDb.collection("buildDistribution").doc("latest").update({
      downloadUrl: "https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0423450063.firebasestorage.app/o/admin_builds%2Fkp-v2.apk?alt=media&token=xyz",
      updatedAt: nowMinus(200),
    })
  );
  await assertSucceeds(adminDb.collection("buildDistribution").doc("latest").delete());
});

