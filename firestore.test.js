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

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowMinus(ms = 2000) {
  return new Date(Date.now() - ms);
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

function sampleCharacter(ownerId, visibility = "PRIVATE") {
  const ts = nowMinus(5000);
  return {
    ownerId,
    creatorName: "Alice Creator",
    name: "Aurelius",
    gender: "MALE",
    intro: "A friendly clockmaker in brass goggles.",
    description: "Tall and warm-hearted, always carrying wind-up songbirds.",
    exampleDialogue: "*adjusts his brass lens* \"Care to hear a chime?\"",
    welcomeMessage: "The workshop ticks softly around you.",
    tags: ["Sci-Fi", "Adventure"],
    visibility,
    disallowGroupChat: false,
    portraitStyle: "TEAL",
    worldbookCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function sampleWorldbookEntry(ownerId, visibility = "PRIVATE") {
  const ts = nowMinus(4000);
  return {
    ownerId,
    visibility,
    title: "Clockwork Citadel",
    content: "A floating brass city suspended above cloud banks.",
    enabled: true,
    everyTurn: false,
    keywords: ["citadel", "brass", "floating"],
    sortOrder: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("characters").where("visibility", "==", "PUBLIC").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("personas").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("chats").get());
  await assertFails(unauth.collection("characters").doc("char_1").set(sampleCharacter(ALICE_UID, "PUBLIC")));
});

test("User profile enforces ownership and blocks cross-user reads/writes", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowMinus(5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      accentColorHex: "#C77DFF",
      darkTheme: true,
      totalMessages: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial update allowed (including profile bio & cropped avatarData)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Updated",
      bio: "Storyteller & worldbuilder.",
      avatarData: "data:image/jpeg;base64,AAAA",
      accentColorHex: "#4ADEDE",
      darkTheme: false,
      totalMessages: 5,
      updatedAt: nowMinus(1000),
    })
  );

  // Oversized bio (> 300 chars) rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      bio: "x".repeat(305),
      updatedAt: nowMinus(500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user access denied
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ displayName: "Hijack", updatedAt: nowMinus(500) }));
  // Cannot list /users
  await assertFails(alice.collection("users").get());
});

test("Characters support owner private CRUD, public discovery, and block spoofed ownerId/id", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  // Create private + public characters
  await assertSucceeds(alice.collection("characters").doc("char_priv").set(sampleCharacter(ALICE_UID, "PRIVATE")));
  await assertSucceeds(alice.collection("characters").doc("char_pub").set(sampleCharacter(ALICE_UID, "PUBLIC")));

  // Reject spoofed ownerId
  await assertFails(alice.collection("characters").doc("char_spoof").set(sampleCharacter(BOB_UID, "PUBLIC")));

  // Reject `@DocumentId` id field
  const withId = { ...sampleCharacter(ALICE_UID, "PUBLIC"), id: "char_bad" };
  await assertFails(alice.collection("characters").doc("char_bad").set(withId));

  // Bob can read/list PUBLIC characters, cannot read PRIVATE or unfiltered list
  await assertSucceeds(bob.collection("characters").doc("char_pub").get());
  await assertSucceeds(bob.collection("characters").where("visibility", "==", "PUBLIC").get());
  await assertFails(bob.collection("characters").doc("char_priv").get());
  await assertFails(bob.collection("characters").get());

  // Bob cannot edit/delete Alice's character
  await assertFails(bob.collection("characters").doc("char_pub").update({ name: "Hacked", updatedAt: nowMinus(500) }));
  await assertFails(bob.collection("characters").doc("char_pub").delete());

  // Alice can list her own characters and update partial fields
  await assertSucceeds(alice.collection("characters").where("ownerId", "==", ALICE_UID).get());
  await assertSucceeds(
    alice.collection("characters").doc("char_priv").update({
      name: "Aurelius Prime",
      worldbookCount: 1,
      updatedAt: nowMinus(500),
    })
  );

  // Immutable createdAt cannot change
  await assertFails(
    alice.collection("characters").doc("char_priv").update({
      createdAt: nowMinus(100),
      updatedAt: nowMinus(100),
    })
  );
});

test("Worldbook entries inherit creator write gate and denormalized visibility reads", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(alice.collection("characters").doc("char_pub").set(sampleCharacter(ALICE_UID, "PUBLIC")));
  await assertSucceeds(
    alice.collection("characters").doc("char_pub").collection("worldbook").doc("entry_1").set(
      sampleWorldbookEntry(ALICE_UID, "PUBLIC")
    )
  );
  await assertSucceeds(
    alice.collection("characters").doc("char_pub").collection("worldbook").doc("entry_priv").set(
      sampleWorldbookEntry(ALICE_UID, "PRIVATE")
    )
  );

  // Bob can query PUBLIC worldbook entries, cannot write or read PRIVATE
  await assertSucceeds(
    bob.collection("characters").doc("char_pub").collection("worldbook").where("visibility", "==", "PUBLIC").get()
  );
  await assertFails(
    bob.collection("characters").doc("char_pub").collection("worldbook").doc("entry_priv").get()
  );
  await assertFails(
    bob.collection("characters").doc("char_pub").collection("worldbook").doc("entry_bob").set(
      sampleWorldbookEntry(BOB_UID, "PUBLIC")
    )
  );
  await assertSucceeds(
    alice.collection("characters").doc("char_pub").collection("worldbook").where("ownerId", "==", ALICE_UID).get()
  );
});

test("Personas, favorites, chats (solo/group), and messages enforce strict owner isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowMinus(5000);

  // Persona
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("personas").doc("p_1").set({
      name: "Captain Nova",
      description: "Interstellar explorer with a brass compass.",
      portraitStyle: "INDIGO",
      defaultSelected: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("personas").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("personas").get());

  // Favorite
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("favorites").doc("char_pub").set({
      characterId: "char_pub",
      createdAt: ts,
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("favorites").get());

  // Group Chat
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_grp").set({
      title: "Airship Crew",
      chatType: "GROUP",
      memberIds: ["char_1", "char_2"],
      memberNames: ["Captain Azure", "Aurelius"],
      memberStyles: ["EMBER", "TEAL"],
      activePersonaId: "p_1",
      selectedModel: "BOLT_LITE",
      chatStyle: "DETAILED",
      temperature: 0.9,
      memoryDepth: 16,
      customInstructions: "Keep banter lively.",
      lastMessagePreview: "Group chat started",
      lastSpeakerName: "System",
      messageCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("chats").doc("chat_grp").get());

  // Message
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_grp").collection("messages").doc("m_1").set({
      senderType: "USER",
      senderId: "p_1",
      senderName: "Captain Nova",
      senderStyle: "INDIGO",
      content: "Welcome aboard the brass airship!",
      modelUsed: "",
      triggeredLore: ["Clockwork Citadel"],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("chats").doc("chat_grp").collection("messages").get()
  );

  // Reject invalid chatType mutation
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_grp").update({
      chatType: "SOLO",
      updatedAt: nowMinus(500),
    })
  );
});

test("Wave 2: folders, advanced lore rules, scene/branch chats, and OOC/twist/whisper messages", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowMinus(5000);

  // Custom color folder
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("folders").doc("fld_1").set({
      name: "Fantasy Arc",
      colorHex: "#C77DFF",
      sortOrder: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("folders").get());

  // Shared worldbooks collection is denied by default
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("worldbooks").doc("wb_1").set({
      ownerId: ALICE_UID,
      title: "Aetherverse",
      description: "Removed feature",
      entryCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Character worldbook advanced AND/NOT/wholeWord/stickyTurns entry
  await assertSucceeds(
    alice.collection("characters").doc("char_adv").set({
      ownerId: ALICE_UID,
      creatorName: "Alice",
      name: "Skywarden",
      gender: "OTHER",
      intro: "Guardian",
      description: "Guards the harbor.",
      exampleDialogue: "",
      welcomeMessage: "Look sharp.",
      tags: ["Fantasy"],
      visibility: "PRIVATE",
      disallowGroupChat: false,
      portraitStyle: "TEAL",
      worldbookCount: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("characters").doc("char_adv").collection("worldbook").doc("e_1").set({
      ownerId: ALICE_UID,
      visibility: "PRIVATE",
      title: "Skyglass Reactor",
      content: "Powers the upper fleet with resonant crystal cores.",
      enabled: true,
      everyTurn: false,
      keywords: ["reactor", "skyglass"],
      requireKeywords: ["airship"],
      excludeKeywords: ["ruined"],
      wholeWord: true,
      stickyTurns: 3,
      sortOrder: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Chat with Wave 2 scene card, director mode, relationships, folderId, and parentChatId
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_w2").set({
      title: "Skyglass Harbor · Alternate",
      chatType: "GROUP",
      memberIds: ["char_1", "char_2"],
      memberNames: ["Captain Azure", "Aurelius"],
      memberStyles: ["EMBER", "TEAL"],
      selectedModel: "BOLT_LITE",
      chatStyle: "DETAILED",
      temperature: 0.9,
      memoryDepth: 16,
      customInstructions: "",
      lastMessagePreview: "Branch started",
      lastSpeakerName: "Plot Twist",
      messageCount: 1,
      sceneLocation: "Skyglass Harbor",
      sceneTime: "Midnight",
      sceneMood: "Suspenseful",
      pinnedMemories: ["Captain Azure lost her compass"],
      autoSummary: "Crew arrived at the harbor.",
      lastSummarizedCount: 12,
      directorMode: "SMART",
      relationships: ["char_1|char_2|Rivals|Hiding the key"],
      folderId: "fld_1",
      parentChatId: "chat_grp",
      forkedFromMessageId: "m_1",
      branchLabel: "Alternate",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // OOC, Whisper, and Plot Twist SYSTEM message
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_w2").collection("messages").doc("m_twist").set({
      senderType: "SYSTEM",
      senderId: "narrator",
      senderName: "Plot Twist",
      senderStyle: "GOLD",
      content: "The harbor bell rings three times in the dark.",
      modelUsed: "Twist",
      triggeredLore: ["Skyglass Reactor"],
      triggeredLoreDetails: ["Skyglass Reactor|Matched: skyglass|Powers the upper fleet"],
      isOoc: false,
      isTwist: true,
      whisperTargetId: "char_2",
      whisperTargetName: "Aurelius",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Group chat 9-bot cap, userMuted, forkedFromChatId, and sharper image caps", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = nowMinus(5000);

  const nineIds = ["c1", "c2", "c3", "c4", "c5", "c6", "c7", "c8", "c9"];
  const nineNames = nineIds.map((i) => `Bot ${i}`);
  const nineStyles = nineIds.map(() => "TEAL");

  // 9 bots allowed with userMuted + forkedFromChatId
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_9").set({
      title: "Full Ensemble",
      chatType: "GROUP",
      memberIds: nineIds,
      memberNames: nineNames,
      memberStyles: nineStyles,
      selectedModel: "BOLT_LITE",
      chatStyle: "DETAILED",
      temperature: 0.9,
      memoryDepth: 16,
      customInstructions: "",
      lastMessagePreview: "Started",
      lastSpeakerName: "System",
      messageCount: 0,
      hasUserMessage: false,
      userMuted: true,
      parentChatId: "chat_root",
      forkedFromChatId: "chat_branch_1",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Toggling userMuted and hasUserMessage on update succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_9").update({
      userMuted: false,
      hasUserMessage: true,
      updatedAt: nowMinus(500),
    })
  );

  // 10 bots rejected
  const tenIds = [...nineIds, "c10"];
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_10").set({
      title: "Too Many Bots",
      chatType: "GROUP",
      memberIds: tenIds,
      memberNames: [...nineNames, "Bot c10"],
      memberStyles: [...nineStyles, "EMBER"],
      selectedModel: "BOLT_LITE",
      chatStyle: "DETAILED",
      temperature: 0.9,
      memoryDepth: 16,
      customInstructions: "",
      lastMessagePreview: "Started",
      lastSpeakerName: "System",
      messageCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Sharper persona portrait (350k) & avatar (100k) allowed; over caps rejected
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("personas").doc("p_hd").set({
      name: "HD Explorer",
      description: "Crisp portrait test.",
      portraitStyle: "CUSTOM",
      portraitData: "a".repeat(350000),
      avatarData: "b".repeat(100000),
      defaultSelected: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("personas").doc("p_too_big").set({
      name: "Too Big",
      description: "Over cap test.",
      portraitStyle: "CUSTOM",
      portraitData: "a".repeat(460000),
      defaultSelected: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Worldbook 50-entry cap, stickyTurns 12, persistent active IDs, and 15+ triggered lore", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = nowMinus(5000);

  // Character worldbookCount 50 allowed, 51 rejected
  await assertSucceeds(
    alice.collection("characters").doc("char_50").set({
      ...sampleCharacter(ALICE_UID, "PRIVATE"),
      worldbookCount: 50,
    })
  );
  await assertFails(
    alice.collection("characters").doc("char_51").set({
      ...sampleCharacter(ALICE_UID, "PRIVATE"),
      worldbookCount: 51,
    })
  );

  // stickyTurns 12 (until manually disabled) allowed, 13 rejected
  await assertSucceeds(
    alice.collection("characters").doc("char_50").collection("worldbook").doc("e_manual").set({
      ...sampleWorldbookEntry(ALICE_UID, "PRIVATE"),
      stickyTurns: 12,
    })
  );
  await assertFails(
    alice.collection("characters").doc("char_50").collection("worldbook").doc("e_bad_sticky").set({
      ...sampleWorldbookEntry(ALICE_UID, "PRIVATE"),
      stickyTurns: 13,
    })
  );

  // activePersistentWorldbookEntryIds allowed on create & update up to 50, rejected at 51
  const fiftyIds = Array.from({ length: 50 }, (_, i) => `e_${i}`);
  const fiftyOneIds = [...fiftyIds, "e_50"];
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_persist").set({
      title: "Persistent Lore",
      chatType: "SOLO",
      memberIds: ["char_50"],
      memberNames: ["Aurelius"],
      memberStyles: ["TEAL"],
      selectedModel: "BOLT_LITE",
      chatStyle: "DETAILED",
      temperature: 0.9,
      memoryDepth: 16,
      customInstructions: "",
      lastMessagePreview: "Started",
      lastSpeakerName: "System",
      messageCount: 0,
      activePersistentWorldbookEntryIds: fiftyIds,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_persist").update({
      activePersistentWorldbookEntryIds: ["e_0", "e_1"],
      updatedAt: nowMinus(500),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_persist").update({
      activePersistentWorldbookEntryIds: fiftyOneIds,
      updatedAt: nowMinus(400),
    })
  );

  // triggeredLore and triggeredLoreDetails allow 15 entries, reject 51
  const fifteenTitles = Array.from({ length: 15 }, (_, i) => `Lore ${i + 1}`);
  const fifteenDetails = Array.from({ length: 15 }, (_, i) => `Lore ${i + 1}|Matched: k${i + 1}|Snippet`);
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_persist").collection("messages").doc("m_15").set({
      senderType: "BOT",
      senderId: "char_50",
      senderName: "Aurelius",
      senderStyle: "TEAL",
      content: "All fifteen runes glow at once.",
      modelUsed: "Bolt",
      triggeredLore: fifteenTitles,
      triggeredLoreDetails: fifteenDetails,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_persist").collection("messages").doc("m_51").set({
      senderType: "BOT",
      senderId: "char_50",
      senderName: "Aurelius",
      senderStyle: "TEAL",
      content: "Too many lore entries.",
      modelUsed: "Bolt",
      triggeredLore: Array.from({ length: 51 }, (_, i) => `Lore ${i + 1}`),
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Chat styles allow DRAMATIC and PLAYFUL and reject invalid values", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = nowMinus(4000);
  const chatRef = alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_styles");

  await assertSucceeds(
    chatRef.set({
      title: "Style Test",
      chatType: "SOLO",
      memberIds: ["char_1"],
      memberNames: ["Vex"],
      memberStyles: ["PLUM"],
      selectedModel: "BOLT_LITE",
      chatStyle: "DRAMATIC",
      temperature: 0.85,
      memoryDepth: 32,
      customInstructions: "",
      lastMessagePreview: "Ready",
      lastSpeakerName: "Vex",
      messageCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    chatRef.update({
      chatStyle: "PLAYFUL",
      updatedAt: nowMinus(1000),
    })
  );

  await assertFails(
    chatRef.update({
      chatStyle: "UNSUPPORTED_STYLE",
      updatedAt: nowMinus(500),
    })
  );
});

test("Characters support directives and limitations up to 8000 chars and reject oversized values", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charRef = alice.collection("characters").doc("char_limits");

  // Create with optional directives and limitations succeeds
  await assertSucceeds(
    charRef.set({
      ...sampleCharacter(ALICE_UID, "PRIVATE"),
      directives: "Always stay in role and use active roster names.",
      limitations: "Do not break character. Never speak for {{user}}.",
    })
  );

  // Update directives & limitations within 8000 chars succeeds
  await assertSucceeds(
    charRef.update({
      directives: "d".repeat(8000),
      limitations: "x".repeat(8000),
      updatedAt: nowMinus(500),
    })
  );

  // Oversized directives or limitations (> 8000 chars) fail
  await assertFails(
    charRef.update({
      directives: "d".repeat(8001),
      updatedAt: nowMinus(400),
    })
  );
  await assertFails(
    charRef.update({
      limitations: "x".repeat(8001),
      updatedAt: nowMinus(400),
    })
  );
});

test("Signed-in users can check missing character/worldbook docs without PERMISSION_DENIED and deleteCharacter cleanup succeeds", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowMinus(5000);

  // Checking non-existent character or worldbook docs returns missing (no null resource rule crash)
  const missingCharSnap = await assertSucceeds(alice.collection("characters").doc("non_existent_bot").get());
  if (missingCharSnap.exists) throw new Error("Expected missing character doc not to exist");
  const missingWbSnap = await assertSucceeds(
    alice.collection("characters").doc("non_existent_bot").collection("worldbook").doc("non_existent_wb").get()
  );
  if (missingWbSnap.exists) throw new Error("Expected missing worldbook doc not to exist");

  // Seed owned bot, worldbook, solo chat, group chat, favorite, and studio session
  await assertSucceeds(alice.collection("characters").doc("char_del").set(sampleCharacter(ALICE_UID, "PUBLIC")));
  await assertSucceeds(
    alice.collection("characters").doc("char_del").collection("worldbook").doc("wb_1").set(
      sampleWorldbookEntry(ALICE_UID, "PUBLIC")
    )
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("favorites").doc("char_del").set({
      characterId: "char_del",
      createdAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("studioSessions").doc("bot_char_del").set({
      key: "bot_char_del",
      botId: "char_del",
      title: "Aurelius",
      customTitle: false,
      draftJson: "{}",
      turnsJson: "[]",
      updatedAtMs: 1000,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_solo").set({
      title: "Aurelius",
      chatType: "SOLO",
      memberIds: ["char_del"],
      memberNames: ["Aurelius"],
      memberStyles: ["TEAL"],
      selectedModel: "BOLT_LITE",
      chatStyle: "DETAILED",
      temperature: 0.85,
      memoryDepth: 32,
      customInstructions: "",
      lastMessagePreview: "Hi",
      lastSpeakerName: "Aurelius",
      messageCount: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_solo").collection("messages").doc("m_1").set({
      senderType: "BOT",
      senderId: "char_del",
      senderName: "Aurelius",
      senderStyle: "TEAL",
      content: "Hello!",
      modelUsed: "Intro",
      triggeredLore: [],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_group").set({
      title: "Squad",
      chatType: "GROUP",
      memberIds: ["char_del", "char_other"],
      memberNames: ["Aurelius", "Nora"],
      memberStyles: ["TEAL", "PLUM"],
      mutedMemberIds: ["char_del"],
      relationships: ["char_del|char_other|Friends|Team"],
      selectedModel: "BOLT_LITE",
      chatStyle: "DETAILED",
      temperature: 0.85,
      memoryDepth: 32,
      customInstructions: "",
      lastMessagePreview: "Group started",
      lastSpeakerName: "Aurelius",
      messageCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cross-user cannot delete Alice's worldbook, character, favorite, studio session, or chats
  await assertFails(
    bob.collection("characters").doc("char_del").collection("worldbook").doc("wb_1").delete()
  );
  await assertFails(bob.collection("characters").doc("char_del").delete());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("favorites").doc("char_del").delete());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("studioSessions").doc("bot_char_del").delete());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("chats").doc("chat_solo").delete());

  // Alice executes full deleteCharacter cascade cleanly
  await assertSucceeds(
    alice.collection("characters").doc("char_del").collection("worldbook").where("ownerId", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    alice.collection("characters").doc("char_del").collection("worldbook").doc("wb_1").delete()
  );
  await assertSucceeds(alice.collection("characters").doc("char_del").delete());
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_group").update({
      memberIds: ["char_other"],
      memberNames: ["Nora"],
      memberStyles: ["PLUM"],
      mutedMemberIds: [],
      relationships: [],
      updatedAt: nowMinus(400),
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_solo").collection("messages").doc("m_1").delete()
  );
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("chats").doc("chat_solo").delete());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("favorites").doc("char_del").delete());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("studioSessions").doc("bot_char_del").delete());
});
