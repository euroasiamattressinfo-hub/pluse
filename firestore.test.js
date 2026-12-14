const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";
const CHARLIE_UID = "charlie_uid_303";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

function validProfilePayload(uid, handle, displayName, overrides = {}) {
  const ts = pastDate(5000);
  return {
    userId: uid,
    handle,
    displayName,
    bio: "Exploring Pulse social community.",
    statusText: "Available",
    avatarColorIndex: 1,
    presenceStatus: "online",
    discoverable: true,
    followersCount: 0,
    followingCount: 0,
    postsCount: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validPostPayload(uid, handle, displayName, overrides = {}) {
  const ts = pastDate(4000);
  return {
    authorId: uid,
    authorName: displayName,
    authorHandle: handle,
    authorAvatarColor: 1,
    content: "Hello Pulse community!",
    moodTag: "Vibe",
    accentStyle: 0,
    visibility: "public",
    likesCount: 0,
    commentsCount: 0,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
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

test("Unauthenticated user: denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("profiles").where("discoverable", "==", true).get());
  await assertFails(unauthDb.collection("posts").where("visibility", "==", "public").get());
  await assertFails(unauthDb.collection("chats").where("chatType", "==", "room").get());
  await assertFails(
    unauthDb
      .collection("profiles")
      .doc(ALICE_UID)
      .set(validProfilePayload(ALICE_UID, "alice_k", "Alice"))
  );
});

test("PII isolation: private/info and liked_posts strictly restricted to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("private")
      .doc("info")
      .set({
        userId: ALICE_UID,
        email: "alice@example.com",
        updatedAt: pastDate(),
      })
  );

  // Bob cannot read or write Alice's private PII
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("private").doc("info").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("private")
      .doc("info")
      .update({ email: "hijack@example.com", updatedAt: pastDate() })
  );
  // Owner read succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("info").get()
  );
});

test("Profiles: valid creation, query alignment, ghost-field & future-timestamp denial, atomic follow", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb
      .collection("profiles")
      .doc(ALICE_UID)
      .set(validProfilePayload(ALICE_UID, "alice_k", "Alice Kim"))
  );
  await assertSucceeds(
    bobDb
      .collection("profiles")
      .doc(BOB_UID)
      .set(validProfilePayload(BOB_UID, "bob_m", "Bob Miller"))
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("profiles").doc(ALICE_UID).update({
      isVerified: true,
      updatedAt: pastDate(),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("profiles").doc(ALICE_UID).update({
      bio: "Future bio",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Valid owner edit with contact phone and social links succeeds
  await assertSucceeds(
    aliceDb.collection("profiles").doc(ALICE_UID).update({
      bio: "Designing live social spaces",
      statusText: "Coffee & code",
      contactPhone: "+8801711000000",
      facebookUrl: "https://facebook.com/alice.pulse",
      instagramUrl: "https://instagram.com/alice.pulse",
      youtubeUrl: "https://youtube.com/@alicepulse",
      tiktokUrl: "https://tiktok.com/@alicepulse",
      websiteUrl: "https://alice.example.com",
      updatedAt: pastDate(500),
    })
  );

  // Filtered query succeeds; unfiltered query fails
  await assertSucceeds(
    bobDb.collection("profiles").where("discoverable", "==", true).get()
  );
  await assertFails(bobDb.collection("profiles").get());

  // Non-atomic followersCount spoof fails
  await assertFails(
    bobDb.collection("profiles").doc(ALICE_UID).update({
      followersCount: 1,
      updatedAt: pastDate(400),
    })
  );

  // Atomic batch follow succeeds
  const followBatch = bobDb.batch();
  const followId = `${BOB_UID}_${ALICE_UID}`;
  followBatch.set(bobDb.collection("follows").doc(followId), {
    followerId: BOB_UID,
    targetId: ALICE_UID,
    createdAt: pastDate(300),
  });
  followBatch.update(bobDb.collection("profiles").doc(ALICE_UID), {
    followersCount: 1,
    updatedAt: pastDate(300),
  });
  followBatch.update(bobDb.collection("profiles").doc(BOB_UID), {
    followingCount: 1,
    updatedAt: pastDate(300),
  });
  await assertSucceeds(followBatch.commit());
});

test("Posts, likes & comments: Kotlin parity, @DocumentId guard, atomic reactions & filtered queries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb
      .collection("profiles")
      .doc(ALICE_UID)
      .set(validProfilePayload(ALICE_UID, "alice_k", "Alice Kim"))
  );

  // Creating post with forbidden `id` field fails
  await assertFails(
    aliceDb
      .collection("posts")
      .doc("post_bad")
      .set({
        id: "post_bad",
        ...validPostPayload(ALICE_UID, "alice_k", "Alice Kim"),
      })
  );

  // Valid text post creation succeeds
  await assertSucceeds(
    aliceDb
      .collection("posts")
      .doc("post_1")
      .set(validPostPayload(ALICE_UID, "alice_k", "Alice Kim"))
  );

  // Valid photo post without caption succeeds
  await assertSucceeds(
    aliceDb
      .collection("posts")
      .doc("post_photo")
      .set(
        validPostPayload(ALICE_UID, "alice_k", "Alice Kim", {
          content: "",
          mediaType: "image",
          mediaUrl: "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
        })
      )
  );

  // Empty post without media fails
  await assertFails(
    aliceDb
      .collection("posts")
      .doc("post_empty")
      .set(
        validPostPayload(ALICE_UID, "alice_k", "Alice Kim", {
          content: "",
          mediaType: "none",
        })
      )
  );

  // Valid video post with thumbnail & duration succeeds
  await assertSucceeds(
    aliceDb
      .collection("posts")
      .doc("post_video")
      .set(
        validPostPayload(ALICE_UID, "alice_k", "Alice Kim", {
          content: "Check out this clip!",
          mediaType: "video",
          mediaUrl: "file:///data/user/0/com.aistudio.pulsesocial.xkqmrw/files/post_media/sample.mp4",
          mediaThumbnail: "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
          videoDurationSec: 18,
        })
      )
  );

  // Filtered public feed query succeeds; unfiltered query fails
  await assertSucceeds(
    bobDb.collection("posts").where("visibility", "==", "public").get()
  );
  await assertFails(bobDb.collection("posts").get());

  // Bob cannot edit Alice's post content
  await assertFails(
    bobDb.collection("posts").doc("post_1").update({
      content: "Hacked post",
      updatedAt: pastDate(300),
    })
  );

  // Atomic like by Bob succeeds
  const likeBatch = bobDb.batch();
  likeBatch.set(
    bobDb.collection("users").doc(BOB_UID).collection("liked_posts").doc("post_1"),
    {
      userId: BOB_UID,
      postId: "post_1",
      createdAt: pastDate(200),
    }
  );
  likeBatch.update(bobDb.collection("posts").doc("post_1"), {
    likesCount: 1,
    updatedAt: pastDate(200),
  });
  await assertSucceeds(likeBatch.commit());

  // Atomic comment by Bob succeeds
  const commentBatch = bobDb.batch();
  commentBatch.set(
    bobDb.collection("posts").doc("post_1").collection("comments").doc("c_1"),
    {
      postId: "post_1",
      postVisibility: "public",
      authorId: BOB_UID,
      authorName: "Bob Miller",
      authorHandle: "bob_m",
      authorAvatarColor: 2,
      text: "Great update!",
      createdAt: pastDate(100),
    }
  );
  commentBatch.update(bobDb.collection("posts").doc("post_1"), {
    commentsCount: 1,
    lastCommentId: "c_1",
    updatedAt: pastDate(100),
  });
  await assertSucceeds(commentBatch.commit());

  // Filtered comments query succeeds
  await assertSucceeds(
    aliceDb
      .collection("posts")
      .doc("post_1")
      .collection("comments")
      .where("postVisibility", "==", "public")
      .get()
  );
});

test("Live Chats & Messages: DM isolation, community rooms, and real-time messaging", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  const dmId = `${ALICE_UID}_${BOB_UID}`;
  const ts = pastDate(3000);

  // Alice creates direct chat with Bob
  await assertSucceeds(
    aliceDb.collection("chats").doc(dmId).set({
      chatType: "direct",
      title: "",
      memberUids: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "Alice Kim", [BOB_UID]: "Bob Miller" },
      participantHandles: { [ALICE_UID]: "alice_k", [BOB_UID]: "bob_m" },
      participantAvatarColors: { [ALICE_UID]: 1, [BOB_UID]: 2 },
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageAt: ts,
      createdBy: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Charlie (non-member) cannot read DM or list unfiltered chats
  await assertFails(charlieDb.collection("chats").doc(dmId).get());
  await assertFails(charlieDb.collection("chats").get());

  // Bob's memberUids query succeeds
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Bob sends a live message + updates lastMessage atomically
  const msgBatch = bobDb.batch();
  msgBatch.set(
    bobDb.collection("chats").doc(dmId).collection("messages").doc("msg_1"),
    {
      chatId: dmId,
      chatType: "direct",
      memberUids: [ALICE_UID, BOB_UID],
      senderId: BOB_UID,
      senderName: "Bob Miller",
      senderHandle: "bob_m",
      senderAvatarColor: 2,
      text: "Hey Alice, ready for live chat?",
      createdAt: pastDate(500),
    }
  );
  msgBatch.update(bobDb.collection("chats").doc(dmId), {
    lastMessageText: "Hey Alice, ready for live chat?",
    lastMessageSenderId: BOB_UID,
    lastMessageAt: pastDate(500),
    updatedAt: pastDate(500),
  });
  await assertSucceeds(msgBatch.commit());

  // Alice reads DM messages with memberUids filter; Charlie is denied
  await assertSucceeds(
    aliceDb
      .collection("chats")
      .doc(dmId)
      .collection("messages")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );
  await assertFails(
    charlieDb
      .collection("chats")
      .doc(dmId)
      .collection("messages")
      .doc("msg_1")
      .get()
  );
  await assertFails(
    charlieDb
      .collection("chats")
      .doc(dmId)
      .collection("messages")
      .get()
  );
  await assertFails(
    charlieDb
      .collection("chats")
      .doc(dmId)
      .collection("messages")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );

  // Alice creates a public community room; Charlie can read & message in it
  await assertSucceeds(
    aliceDb.collection("chats").doc("room_lounge").set({
      chatType: "room",
      title: "Pulse Lounge",
      topic: "General",
      memberUids: [ALICE_UID],
      participantNames: { [ALICE_UID]: "Alice Kim" },
      participantHandles: { [ALICE_UID]: "alice_k" },
      participantAvatarColors: { [ALICE_UID]: 1 },
      lastMessageText: "Welcome to Pulse Lounge!",
      lastMessageSenderId: ALICE_UID,
      lastMessageAt: pastDate(400),
      createdBy: ALICE_UID,
      createdAt: pastDate(400),
      updatedAt: pastDate(400),
    })
  );

  await assertSucceeds(
    charlieDb.collection("chats").where("chatType", "==", "room").get()
  );
  await assertSucceeds(
    charlieDb
      .collection("chats")
      .doc("room_lounge")
      .collection("messages")
      .where("chatType", "==", "room")
      .get()
  );
  await assertSucceeds(
    charlieDb.collection("chats").doc("room_lounge").collection("messages").doc("m_charlie").set({
      chatId: "room_lounge",
      chatType: "room",
      memberUids: [ALICE_UID],
      senderId: CHARLIE_UID,
      senderName: "Charlie",
      senderHandle: "charlie_c",
      senderAvatarColor: 4,
      text: "Hello everyone!",
      createdAt: pastDate(100),
    })
  );
});
