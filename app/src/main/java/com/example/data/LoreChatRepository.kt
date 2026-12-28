package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LoreChatRepository(private val db: FirebaseFirestore) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")

    private fun <T> Flow<T>.logFirestoreErrors(
        uid: String,
        operation: OperationType,
        path: String,
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operation, path)
        }
        throw error
    }

    // --- USER PROFILE ---

    fun observeProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    suspend fun ensureProfile(displayName: String, photoUrl: String?): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val existing = docRef.get().await()
            val cleanName = displayName.trim().ifBlank { "Traveler" }.take(80)
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "bio" to "",
                    "photoUrl" to photoUrl?.take(500),
                    "accentColorHex" to "#C77DFF",
                    "darkTheme" to true,
                    "totalMessages" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (existing.getString("displayName").isNullOrBlank()) {
                    updates["displayName"] = cleanName
                }
                if (existing.getString("photoUrl").isNullOrBlank() && !photoUrl.isNullOrBlank()) {
                    updates["photoUrl"] = photoUrl.take(500)
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(
        displayName: String,
        bio: String,
        avatarData: String?,
        clearPhotoUrl: Boolean = false,
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val cleanName = displayName.trim().ifBlank { "Creator" }.take(80)
            val safeAvatar = PortraitUtils.validateForUpload(avatarData, PortraitUtils.AVATAR_MAX_CHARS)
            val updates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "bio" to bio.trim().take(300),
                "avatarData" to (safeAvatar ?: FieldValue.delete()),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (clearPhotoUrl) {
                updates["photoUrl"] = FieldValue.delete()
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAppearance(darkTheme: Boolean, accentColorHex: String): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "darkTheme" to darkTheme,
                    "accentColorHex" to accentColorHex,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- CHARACTERS ---

    private fun isLegacyStarterCharacter(card: CharacterCard): Boolean {
        val idLower = card.id.lowercase()
        val creatorLower = card.creatorName.trim().lowercase()
        val nameLower = card.name.trim().lowercase()
        return idLower.startsWith("starter_") ||
            idLower.contains("starter") ||
            creatorLower in setOf("lorechat", "lorechat team", "lorechat official", "silvia lambert", "silvia") ||
            nameLower in setOf("captain azure", "captain aurelia", "aurelius", "mira", "silvia lambert") ||
            nameLower.contains("aurelia") ||
            nameLower.contains("azure") ||
            nameLower.contains("starter")
    }

    suspend fun getMessagesOnce(chatId: String): List<ChatMessage> {
        return try {
            val uid = requireUserId()
            val snap = db.collection("users").document(uid).collection("chats").document(chatId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .await()
            snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun observeCommunityCharacters(): Flow<List<CharacterCard>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("characters")
                .whereEqualTo("visibility", "PUBLIC")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CharacterCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filterNot(::isLegacyStarterCharacter)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(uid, OperationType.LIST, "characters")
        )
    }

    fun observeMyCharacters(): Flow<List<CharacterCard>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("characters")
                .whereEqualTo("ownerId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CharacterCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filterNot(::isLegacyStarterCharacter)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(uid, OperationType.LIST, "characters")
        )
    }

    suspend fun cleanupLegacyStarterCharacters() {
        val uid = auth.currentUser?.uid ?: return
        try {
            val snap = db.collection("characters")
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            val legacyCards = snap.toObjects(CharacterCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter(::isLegacyStarterCharacter)
            for (card in legacyCards) {
                deleteCharacter(card.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-critical background cleanup; streams already filter legacy starters out
        }
    }

    suspend fun saveCharacter(
        draft: CharacterDraft,
        creatorName: String,
    ): Result<String> {
        var path = "characters"
        return try {
            val uid = requireUserId()
            val name = draft.name.trim().take(80)
            require(name.isNotEmpty()) { "Character name is required." }
            val description = draft.description.trim().take(6000)
            require(description.isNotEmpty()) { "Character description is required." }

            val col = db.collection("characters")
            val docRef = if (draft.id.isNullOrBlank()) col.document() else col.document(draft.id)
            path = docRef.path

            val safeTags = draft.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(5)
            val safeStyle = PortraitStyle.fromKey(draft.portraitStyle).key
            val safeVisibility = draft.visibility.key
            val worldbookClean = draft.worldbook
                .filter { it.title.isNotBlank() && it.content.isNotBlank() }
                .take(MAX_WORLDBOOK_ENTRIES)

            if (draft.id.isNullOrBlank()) {
                val payload = mapOf(
                    "ownerId" to uid,
                    "creatorName" to creatorName.trim().ifBlank { "Creator" }.take(80),
                    "name" to name,
                    "gender" to (GenderOption.fromKey(draft.gender)?.key ?: ""),
                    "intro" to draft.intro.trim().take(2500),
                    "description" to description,
                    "exampleDialogue" to draft.exampleDialogue.trim().take(3500),
                    "welcomeMessage" to draft.welcomeMessage.trim().take(3000),
                    "tags" to safeTags,
                    "visibility" to safeVisibility,
                    "disallowGroupChat" to draft.disallowGroupChat,
                    "portraitStyle" to safeStyle,
                    "portraitData" to PortraitUtils.validateForUpload(draft.portraitData, PortraitUtils.PORTRAIT_MAX_CHARS),
                    "avatarData" to PortraitUtils.validateForUpload(draft.avatarData, PortraitUtils.AVATAR_MAX_CHARS),
                    "worldbookCount" to worldbookClean.size.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "creatorName" to creatorName.trim().ifBlank { "Creator" }.take(80),
                    "name" to name,
                    "gender" to (GenderOption.fromKey(draft.gender)?.key ?: ""),
                    "intro" to draft.intro.trim().take(2500),
                    "description" to description,
                    "exampleDialogue" to draft.exampleDialogue.trim().take(3500),
                    "welcomeMessage" to draft.welcomeMessage.trim().take(3000),
                    "tags" to safeTags,
                    "visibility" to safeVisibility,
                    "disallowGroupChat" to draft.disallowGroupChat,
                    "portraitStyle" to safeStyle,
                    "worldbookCount" to worldbookClean.size.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                updates["portraitData"] = PortraitUtils.validateForUpload(draft.portraitData, PortraitUtils.PORTRAIT_MAX_CHARS) ?: FieldValue.delete()
                updates["avatarData"] = PortraitUtils.validateForUpload(draft.avatarData, PortraitUtils.AVATAR_MAX_CHARS) ?: FieldValue.delete()
                docRef.update(updates).await()
            }

            // Sync worldbook entries
            syncWorldbookEntries(
                characterId = docRef.id,
                ownerId = uid,
                visibility = safeVisibility,
                entries = worldbookClean,
            )

            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCharacter(characterId: String): Result<Unit> {
        var path = "characters/$characterId"
        return try {
            val uid = requireUserId()
            // Delete owner's worldbook entries first
            val wbSnap = db.collection("characters").document(characterId)
                .collection("worldbook")
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            wbSnap.documents.forEach { it.reference.delete().await() }
            db.collection("characters").document(characterId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun startFreshConversation(currentChat: ChatSession): Result<Unit> {
        var path = "users/unknown/chats/${currentChat.id}"
        return try {
            val uid = requireUserId()
            val rootParentId = currentChat.parentChatId?.ifBlank { null } ?: currentChat.id
            val chatRef = db.collection("users").document(uid).collection("chats").document(currentChat.id)
            path = chatRef.path
            val msgsSnap = chatRef.collection("messages").get().await()

            // 1. Archive current conversation into Version History if it contains messages
            if (!msgsSnap.isEmpty) {
                val archiveRef = db.collection("users").document(uid).collection("chats").document()
                val df = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                val label = "Chat · ${df.format(Date())}"
                val archivePayload = mapOf(
                    "title" to "${currentChat.title.take(80)} · Past Chat".take(120),
                    "chatType" to currentChat.chatType,
                    "memberIds" to currentChat.memberIds.take(MAX_GROUP_BOTS),
                    "memberNames" to currentChat.memberNames.take(MAX_GROUP_BOTS),
                    "memberStyles" to currentChat.memberStyles.take(MAX_GROUP_BOTS),
                    "activePersonaId" to currentChat.activePersonaId,
                    "selectedModel" to currentChat.selectedModel,
                    "chatStyle" to currentChat.chatStyle,
                    "temperature" to currentChat.temperature.coerceIn(0.0, 1.5),
                    "memoryDepth" to currentChat.memoryDepth.coerceIn(4L, 80L),
                    "customInstructions" to currentChat.customInstructions.take(1000),
                    "lastMessagePreview" to currentChat.lastMessagePreview.take(280),
                    "lastSpeakerName" to currentChat.lastSpeakerName.take(80),
                    "messageCount" to msgsSnap.size().toLong(),
                    "hasUserMessage" to msgsSnap.documents.any { hasActiveMessageDoc(it) },
                    "pinned" to false,
                    "archived" to true,
                    "mutedMemberIds" to currentChat.mutedMemberIds.take(MAX_GROUP_BOTS),
                    "userMuted" to currentChat.userMuted,
                    "sceneLocation" to currentChat.sceneLocation.take(120),
                    "sceneTime" to currentChat.sceneTime.take(80),
                    "sceneMood" to currentChat.sceneMood.take(80),
                    "pinnedMemories" to currentChat.pinnedMemories.take(20),
                    "autoSummary" to currentChat.autoSummary.take(5000),
                    "lastSummarizedCount" to currentChat.lastSummarizedCount,
                    "directorMode" to currentChat.directorMode,
                    "relationships" to currentChat.relationships.take(20),
                    "disabledWorldbookEntryIds" to currentChat.disabledWorldbookEntryIds.take(100),
                    "activePersistentWorldbookEntryIds" to currentChat.activePersistentWorldbookEntryIds.take(MAX_WORLDBOOK_ENTRIES),
                    "folderId" to currentChat.folderId,
                    "parentChatId" to rootParentId,
                    "branchLabel" to label,
                    "createdAt" to (currentChat.createdAt ?: FieldValue.serverTimestamp()),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                archiveRef.set(archivePayload).await()

                val archiveMsgs = archiveRef.collection("messages")
                msgsSnap.documents.forEach { doc ->
                    archiveMsgs.document(doc.id).set(doc.data ?: emptyMap<String, Any>()).await()
                }
            }

            // 2. Completely wipe out memory & messages for active chat
            msgsSnap.documents.forEach { it.reference.delete().await() }
            chatRef.update(
                mapOf(
                    "pinnedMemories" to emptyList<String>(),
                    "autoSummary" to "",
                    "lastSummarizedCount" to 0L,
                    "messageCount" to 0L,
                    "hasUserMessage" to false,
                    "sceneLocation" to "",
                    "sceneTime" to "",
                    "sceneMood" to "",
                    "activePersistentWorldbookEntryIds" to emptyList<String>(),
                    "lastMessagePreview" to "Fresh conversation started.",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun revertToPastChat(activeChatId: String, pastChatId: String): Result<Unit> {
        var path = "users/unknown/chats/$activeChatId"
        return try {
            val uid = requireUserId()
            val activeChatRef = db.collection("users").document(uid).collection("chats").document(activeChatId)
            val pastChatRef = db.collection("users").document(uid).collection("chats").document(pastChatId)
            path = activeChatRef.path

            val pastDoc = pastChatRef.get().await()
            if (!pastDoc.exists()) {
                return Result.failure(IllegalStateException("Past conversation not found."))
            }

            val activeMsgsSnap = activeChatRef.collection("messages").get().await()
            if (!activeMsgsSnap.isEmpty) {
                val rootParentId = pastDoc.getString("parentChatId")?.ifBlank { null } ?: activeChatId
                val autoSaveRef = db.collection("users").document(uid).collection("chats").document()
                val df = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                val autoSaveLabel = "Saved before Revert · ${df.format(Date())}"
                val activeDoc = activeChatRef.get().await()
                val data = activeDoc.data ?: emptyMap<String, Any>()
                val autoSavePayload = data.toMutableMap()
                autoSavePayload["parentChatId"] = rootParentId
                autoSavePayload["archived"] = true
                autoSavePayload["branchLabel"] = autoSaveLabel
                autoSavePayload["updatedAt"] = FieldValue.serverTimestamp()
                autoSaveRef.set(autoSavePayload.filterValues { it != null }).await()

                val autoSaveMsgs = autoSaveRef.collection("messages")
                activeMsgsSnap.documents.forEach { doc ->
                    autoSaveMsgs.document(doc.id).set(doc.data ?: emptyMap<String, Any>()).await()
                }
            }

            // Clear current active messages
            activeMsgsSnap.documents.forEach { it.reference.delete().await() }

            // Copy all messages from past chat into active chat
            val pastMsgsSnap = pastChatRef.collection("messages").get().await()
            val activeMsgsCol = activeChatRef.collection("messages")
            pastMsgsSnap.documents.forEach { doc ->
                activeMsgsCol.document(doc.id).set(doc.data ?: emptyMap<String, Any>()).await()
            }

            // Restore memory and scene details onto active chat
            val pinnedMemories = (pastDoc.get("pinnedMemories") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
            val autoSummary = pastDoc.getString("autoSummary").orEmpty()
            val lastSummarizedCount = pastDoc.getLong("lastSummarizedCount") ?: 0L
            val sceneLocation = pastDoc.getString("sceneLocation").orEmpty()
            val sceneTime = pastDoc.getString("sceneTime").orEmpty()
            val sceneMood = pastDoc.getString("sceneMood").orEmpty()
            val lastMessagePreview = pastDoc.getString("lastMessagePreview").orEmpty()
            val lastSpeakerName = pastDoc.getString("lastSpeakerName").orEmpty()
            val messageCount = pastDoc.getLong("messageCount") ?: pastMsgsSnap.size().toLong()
            val persistentIds = (pastDoc.get("activePersistentWorldbookEntryIds") as? List<*>)
                ?.mapNotNull { it as? String }
                .orEmpty()
                .take(MAX_WORLDBOOK_ENTRIES)

            activeChatRef.update(
                mapOf(
                    "pinnedMemories" to pinnedMemories.take(20),
                    "autoSummary" to autoSummary.take(5000),
                    "lastSummarizedCount" to lastSummarizedCount,
                    "sceneLocation" to sceneLocation.take(120),
                    "sceneTime" to sceneTime.take(80),
                    "sceneMood" to sceneMood.take(80),
                    "activePersistentWorldbookEntryIds" to persistentIds,
                    "lastMessagePreview" to lastMessagePreview.take(280),
                    "lastSpeakerName" to lastSpeakerName.take(80),
                    "messageCount" to messageCount,
                    "hasUserMessage" to pastMsgsSnap.documents.any { hasActiveMessageDoc(it) },
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- WORLDBOOK ---

    fun observeWorldbookForOwner(characterId: String): Flow<List<WorldbookEntry>> = flow {
        val uid = requireUserId()
        val path = "characters/$characterId/worldbook"
        emitAll(
            db.collection("characters").document(characterId).collection("worldbook")
                .whereEqualTo("ownerId", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorldbookEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.sortOrder }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun loadWorldbookForChat(characterId: String, ownerId: String): List<WorldbookEntry> {
        val uid = auth.currentUser?.uid ?: return emptyList()
        val path = "characters/$characterId/worldbook"
        return try {
            val query = if (ownerId == uid) {
                db.collection("characters").document(characterId).collection("worldbook")
                    .whereEqualTo("ownerId", uid)
            } else {
                db.collection("characters").document(characterId).collection("worldbook")
                    .whereEqualTo("visibility", "PUBLIC")
            }
            query.get().await()
                .toObjects(WorldbookEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.sortOrder }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }

    private suspend fun syncWorldbookEntries(
        characterId: String,
        ownerId: String,
        visibility: String,
        entries: List<WorldbookDraft>,
    ) {
        val col = db.collection("characters").document(characterId).collection("worldbook")
        val existingSnap = col.whereEqualTo("ownerId", ownerId).get().await()
        val existingIds = existingSnap.documents.mapTo(HashSet()) { it.id }
        val keepIds = entries.mapNotNull { it.id }.toSet()
        var batch = db.batch()
        var opCount = 0
        suspend fun flushIfNeeded(force: Boolean = false) {
            if (opCount > 0 && (force || opCount >= 400)) {
                batch.commit().await()
                batch = db.batch()
                opCount = 0
            }
        }
        existingSnap.documents.forEach { doc ->
            if (doc.id !in keepIds) {
                batch.delete(doc.reference)
                opCount++
                flushIfNeeded()
            }
        }
        entries.forEachIndexed { idx, entry ->
            val keywords = entry.keywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_WORLDBOOK_KEYWORDS)
            val reqKeywords = entry.requireKeywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10)
            val excKeywords = entry.excludeKeywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10)
            val safeSticky = entry.stickyTurns.coerceIn(0, STICKY_UNTIL_MANUAL).toLong()
            val docRef = if (entry.id.isNullOrBlank()) col.document() else col.document(entry.id)
            if (docRef.id !in existingIds) {
                batch.set(
                    docRef,
                    mapOf(
                        "ownerId" to ownerId,
                        "visibility" to visibility,
                        "title" to entry.title.trim().take(120),
                        "content" to entry.content.trim().take(MAX_WORLDBOOK_ENTRY_CHARS),
                        "enabled" to entry.enabled,
                        "everyTurn" to entry.everyTurn,
                        "keywords" to keywords,
                        "requireKeywords" to reqKeywords,
                        "excludeKeywords" to excKeywords,
                        "wholeWord" to entry.wholeWord,
                        "stickyTurns" to safeSticky,
                        "sortOrder" to idx.toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                batch.update(
                    docRef,
                    mapOf(
                        "visibility" to visibility,
                        "title" to entry.title.trim().take(120),
                        "content" to entry.content.trim().take(MAX_WORLDBOOK_ENTRY_CHARS),
                        "enabled" to entry.enabled,
                        "everyTurn" to entry.everyTurn,
                        "keywords" to keywords,
                        "requireKeywords" to reqKeywords,
                        "excludeKeywords" to excKeywords,
                        "wholeWord" to entry.wholeWord,
                        "stickyTurns" to safeSticky,
                        "sortOrder" to idx.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            opCount++
            flushIfNeeded()
        }
        flushIfNeeded(force = true)
    }

    suspend fun appendWorldbookEntriesToCharacter(
        characterId: String,
        entries: List<WorldbookDraft>,
    ): Result<Int> {
        var path = "characters/$characterId/worldbook"
        return try {
            val uid = requireUserId()
            val charRef = db.collection("characters").document(characterId)
            val charSnap = charRef.get().await()
            require(charSnap.exists() && charSnap.getString("ownerId") == uid) {
                "You can only add extracted lore to a bot you own."
            }
            val visibility = charSnap.getString("visibility") ?: "PRIVATE"
            val wbCol = charRef.collection("worldbook")
            val existingCount = wbCol.whereEqualTo("ownerId", uid).get().await().size()
            val roomLeft = (MAX_WORLDBOOK_ENTRIES - existingCount).coerceAtLeast(0)
            val toInsert = entries.filter { it.title.isNotBlank() && it.content.isNotBlank() }.take(roomLeft)
            toInsert.forEachIndexed { idx, entry ->
                wbCol.document().set(
                    mapOf(
                        "ownerId" to uid,
                        "visibility" to visibility,
                        "title" to entry.title.trim().take(120),
                        "content" to entry.content.trim().take(MAX_WORLDBOOK_ENTRY_CHARS),
                        "enabled" to entry.enabled,
                        "everyTurn" to entry.everyTurn,
                        "keywords" to entry.keywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_WORLDBOOK_KEYWORDS),
                        "requireKeywords" to entry.requireKeywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10),
                        "excludeKeywords" to entry.excludeKeywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10),
                        "wholeWord" to entry.wholeWord,
                        "stickyTurns" to entry.stickyTurns.coerceIn(0, STICKY_UNTIL_MANUAL).toLong(),
                        "sortOrder" to (existingCount + idx).toLong().coerceAtMost(100L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            charRef.update(
                mapOf(
                    "worldbookCount" to (existingCount + toInsert.size).toLong().coerceAtMost(MAX_WORLDBOOK_ENTRIES.toLong()),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(toInsert.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleWorldbookEntryEnabled(characterId: String, entryId: String, enabled: Boolean): Result<Unit> {
        val path = "characters/$characterId/worldbook/$entryId"
        return try {
            requireUserId()
            db.collection("characters").document(characterId)
                .collection("worldbook").document(entryId)
                .update(mapOf("enabled" to enabled, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun duplicateCharacter(source: CharacterCard, creatorName: String): Result<String> {
        var path = "characters"
        return try {
            val uid = requireUserId()
            val col = db.collection("characters")
            val newRef = col.document()
            path = newRef.path
            val copyName = "${source.name} (Copy)".take(80)
            val entries = loadWorldbookForChat(source.id, source.ownerId)
            val safeEntries = entries.take(MAX_WORLDBOOK_ENTRIES)

            val payload = mapOf(
                "ownerId" to uid,
                "creatorName" to creatorName.trim().ifBlank { "Creator" }.take(80),
                "name" to copyName,
                "gender" to (GenderOption.fromKey(source.gender)?.key ?: ""),
                "intro" to source.intro.take(2500),
                "description" to source.description.ifBlank { "Character copy" }.take(6000),
                "exampleDialogue" to source.exampleDialogue.take(3500),
                "welcomeMessage" to source.welcomeMessage.take(3000),
                "tags" to source.tags.take(5),
                "visibility" to "PRIVATE",
                "disallowGroupChat" to source.disallowGroupChat,
                "portraitStyle" to PortraitStyle.fromKey(source.portraitStyle).key,
                "portraitData" to PortraitUtils.validateForUpload(source.portraitData, PortraitUtils.PORTRAIT_MAX_CHARS),
                "avatarData" to PortraitUtils.validateForUpload(source.avatarData, PortraitUtils.AVATAR_MAX_CHARS),
                "worldbookCount" to safeEntries.size.toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            newRef.set(payload).await()

            val wbCol = newRef.collection("worldbook")
            safeEntries.forEachIndexed { idx, entry ->
                wbCol.document().set(
                    mapOf(
                        "ownerId" to uid,
                        "visibility" to "PRIVATE",
                        "title" to entry.title.trim().ifBlank { "Lore" }.take(120),
                        "content" to entry.content.trim().ifBlank { "Details" }.take(MAX_WORLDBOOK_ENTRY_CHARS),
                        "enabled" to entry.enabled,
                        "everyTurn" to entry.everyTurn,
                        "keywords" to entry.keywords.take(MAX_WORLDBOOK_KEYWORDS),
                        "requireKeywords" to entry.requireKeywords.take(10),
                        "excludeKeywords" to entry.excludeKeywords.take(10),
                        "wholeWord" to entry.wholeWord,
                        "stickyTurns" to entry.stickyTurns.coerceIn(0L, STICKY_UNTIL_MANUAL.toLong()),
                        "sortOrder" to idx.toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(newRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- FAVORITES ---

    fun observeFavoriteIds(): Flow<Set<String>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/favorites"
        emitAll(
            db.collection("users").document(uid).collection("favorites")
                .snapshots()
                .map { snap -> snap.documents.map { it.id }.toSet() }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun setFavorite(characterId: String, favorite: Boolean): Result<Unit> {
        var path = "users/unknown/favorites/$characterId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("favorites").document(characterId)
            path = ref.path
            if (favorite) {
                ref.set(
                    mapOf(
                        "characterId" to characterId,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- PERSONAS ---

    fun observePersonas(): Flow<List<Persona>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/personas"
        emitAll(
            db.collection("users").document(uid).collection("personas")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Persona::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.defaultSelected }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun savePersona(
        id: String?,
        name: String,
        gender: String,
        description: String,
        portraitStyle: String,
        portraitData: String?,
        avatarData: String?,
        defaultSelected: Boolean,
    ): Result<String> {
        var path = "users/unknown/personas"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Persona name is required." }
            val safeGender = GenderOption.fromKey(gender)?.key ?: ""
            val col = db.collection("users").document(uid).collection("personas")
            val docRef = if (id.isNullOrBlank()) col.document() else col.document(id)
            path = docRef.path

            if (defaultSelected) {
                val existing = col.get().await()
                existing.documents.forEach { d ->
                    if (d.id != docRef.id && d.getBoolean("defaultSelected") == true) {
                        d.reference.update(
                            mapOf("defaultSelected" to false, "updatedAt" to FieldValue.serverTimestamp())
                        ).await()
                    }
                }
            }

            if (id.isNullOrBlank()) {
                val payload = mapOf(
                    "name" to cleanName,
                    "gender" to safeGender,
                    "description" to description.trim().take(4000),
                    "portraitStyle" to PortraitStyle.fromKey(portraitStyle).key,
                    "portraitData" to PortraitUtils.validateForUpload(portraitData, PortraitUtils.PORTRAIT_MAX_CHARS),
                    "avatarData" to PortraitUtils.validateForUpload(avatarData, PortraitUtils.AVATAR_MAX_CHARS),
                    "defaultSelected" to defaultSelected,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "name" to cleanName,
                    "gender" to safeGender,
                    "description" to description.trim().take(4000),
                    "portraitStyle" to PortraitStyle.fromKey(portraitStyle).key,
                    "defaultSelected" to defaultSelected,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                updates["portraitData"] = PortraitUtils.validateForUpload(portraitData, PortraitUtils.PORTRAIT_MAX_CHARS) ?: FieldValue.delete()
                updates["avatarData"] = PortraitUtils.validateForUpload(avatarData, PortraitUtils.AVATAR_MAX_CHARS) ?: FieldValue.delete()
                docRef.update(updates).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePersona(personaId: String): Result<Unit> {
        var path = "users/unknown/personas/$personaId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("personas").document(personaId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CHATS (SOLO & GROUP) ---

    fun observeChats(): Flow<List<ChatSession>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/chats"
        emitAll(
            db.collection("users").document(uid).collection("chats")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeMessages(chatId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/chats/$chatId/messages"
        emitAll(
            db.collection("users").document(uid).collection("chats").document(chatId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun createChatSession(
        title: String,
        chatType: String,
        members: List<CharacterCard>,
        activePersonaId: String?,
        selectedModel: ChatModelOption = ChatModelOption.BOLT_LITE,
        chatStyle: ChatStyleOption = ChatStyleOption.DETAILED,
    ): Result<String> {
        var path = "users/unknown/chats"
        return try {
            val uid = requireUserId()
            val safeMembers = members.take(MAX_GROUP_BOTS)
            require(safeMembers.isNotEmpty()) { "Select at least one character." }
            val ref = db.collection("users").document(uid).collection("chats").document()
            path = ref.path
            val preview = if (chatType == "GROUP") {
                "Group chat with ${safeMembers.joinToString(", ") { it.name }}"
            } else {
                safeMembers.first().intro.ifBlank { "Ready to begin the scene." }
            }.take(300)

            val payload = mapOf(
                "title" to title.trim().ifBlank { safeMembers.first().name }.take(120),
                "chatType" to chatType,
                "memberIds" to safeMembers.map { it.id },
                "memberNames" to safeMembers.map { it.name.take(80) },
                "memberStyles" to safeMembers.map { PortraitStyle.fromKey(it.portraitStyle).key },
                "activePersonaId" to activePersonaId,
                "selectedModel" to selectedModel.key,
                "chatStyle" to chatStyle.key,
                "temperature" to 0.85,
                "memoryDepth" to 32L,
                "customInstructions" to "",
                "lastMessagePreview" to preview,
                "lastSpeakerName" to safeMembers.first().name.take(80),
                "messageCount" to 0L,
                "hasUserMessage" to false,
                "pinned" to false,
                "archived" to false,
                "mutedMemberIds" to emptyList<String>(),
                "userMuted" to false,
                "sceneLocation" to "",
                "sceneTime" to "",
                "sceneMood" to "",
                "pinnedMemories" to emptyList<String>(),
                "autoSummary" to "",
                "lastSummarizedCount" to 0L,
                "directorMode" to (if (chatType == "GROUP") "SMART" else "ROUND_ROBIN"),
                "relationships" to emptyList<String>(),
                "disabledWorldbookEntryIds" to emptyList<String>(),
                "activePersistentWorldbookEntryIds" to emptyList<String>(),
                "branchLabel" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChatSettings(
        chatId: String,
        title: String? = null,
        activePersonaId: String? = null,
        updatePersona: Boolean = false,
        selectedModel: ChatModelOption? = null,
        chatStyle: ChatStyleOption? = null,
        temperature: Double? = null,
        memoryDepth: Long? = null,
        customInstructions: String? = null,
        chatType: String? = null,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            title?.let { updates["title"] = it.trim().ifBlank { "Story" }.take(120) }
            if (updatePersona) {
                updates["activePersonaId"] = activePersonaId ?: FieldValue.delete()
            }
            selectedModel?.let { updates["selectedModel"] = it.key }
            chatStyle?.let { updates["chatStyle"] = it.key }
            temperature?.let { updates["temperature"] = it.coerceIn(0.0, 1.5) }
            memoryDepth?.let { updates["memoryDepth"] = it.coerceIn(4L, 80L) }
            customInstructions?.let { updates["customInstructions"] = it.trim().take(1000) }
            chatType?.let { updates["chatType"] = it }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChatDisabledWorldbookEntries(
        chatId: String,
        disabledEntryIds: List<String>,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            ref.update(
                mapOf(
                    "disabledWorldbookEntryIds" to disabledEntryIds.distinct().take(100),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChatActivePersistentWorldbookEntries(
        chatId: String,
        activeEntryIds: List<String>,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            ref.update(
                mapOf(
                    "activePersistentWorldbookEntryIds" to activeEntryIds.distinct().take(MAX_WORLDBOOK_ENTRIES),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun hasActiveMessageDoc(doc: DocumentSnapshot): Boolean {
        val senderType = doc.getString("senderType")
        return senderType == "USER" ||
            doc.getBoolean("isTwist") == true ||
            (senderType == "BOT" && doc.getString("modelUsed") != "Intro")
    }

    suspend fun appendMessage(
        chatId: String,
        senderType: String,
        senderId: String,
        senderName: String,
        senderStyle: String,
        content: String,
        modelUsed: String,
        triggeredLore: List<String>,
        triggeredLoreDetails: List<String> = emptyList(),
        isOoc: Boolean = false,
        isTwist: Boolean = false,
        whisperTargetId: String? = null,
        whisperTargetName: String? = null,
        markActive: Boolean = (senderType == "USER" || isTwist || (senderType == "BOT" && modelUsed != "Intro")),
    ): Result<String> {
        var path = "users/unknown/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val cleanContent = content.trim().take(12_000)
            require(cleanContent.isNotEmpty()) { "Message cannot be empty." }
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            val msgRef = chatRef.collection("messages").document()
            path = msgRef.path

            val msgPayload = mapOf(
                "senderType" to senderType,
                "senderId" to senderId.take(128),
                "senderName" to senderName.trim().ifBlank { "Speaker" }.take(80),
                "senderStyle" to senderStyle.take(20),
                "content" to cleanContent,
                "modelUsed" to modelUsed.take(60),
                "triggeredLore" to triggeredLore.take(MAX_WORLDBOOK_ENTRIES),
                "triggeredLoreDetails" to triggeredLoreDetails.take(MAX_WORLDBOOK_ENTRIES),
                "isOoc" to isOoc,
                "isTwist" to isTwist,
                "whisperTargetId" to whisperTargetId?.take(128),
                "whisperTargetName" to whisperTargetName?.take(80),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            val chatUpdate = mutableMapOf<String, Any>(
                "lastMessagePreview" to cleanContent.replace("\n", " ").take(280),
                "lastSpeakerName" to senderName.trim().ifBlank { "Speaker" }.take(80),
                "messageCount" to FieldValue.increment(1L),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (markActive) {
                chatUpdate["hasUserMessage"] = true
            }

            // Batch message insert, chat metadata update, and user message counter into one round-trip
            val batch = db.batch()
            batch.set(msgRef, msgPayload)
            batch.update(chatRef, chatUpdate)
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "totalMessages" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()

            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(chatId: String, messageId: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats")
                .document(chatId).collection("messages").document(messageId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearChatMessages(chatId: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            val msgs = chatRef.collection("messages").get().await()
            msgs.documents.forEach { it.reference.delete().await() }
            chatRef.update(
                mapOf(
                    "lastMessagePreview" to "Story cleared — ready to start fresh.",
                    "messageCount" to 0L,
                    "hasUserMessage" to false,
                    "activePersistentWorldbookEntryIds" to emptyList<String>(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChatFlags(
        chatId: String,
        pinned: Boolean? = null,
        archived: Boolean? = null,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            pinned?.let { updates["pinned"] = it }
            archived?.let { updates["archived"] = it }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGroupMembers(
        chatId: String,
        members: List<CharacterCard>,
        mutedMemberIds: List<String>,
        userMuted: Boolean? = null,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val safeMembers = members.distinctBy { it.id }.take(MAX_GROUP_BOTS)
            require(safeMembers.isNotEmpty()) { "At least one member is required." }
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            val safeMuted = mutedMemberIds.filter { id -> safeMembers.any { it.id == id } }.distinct().take(MAX_GROUP_BOTS)
            val updates = mutableMapOf<String, Any>(
                "memberIds" to safeMembers.map { it.id },
                "memberNames" to safeMembers.map { it.name.take(80) },
                "memberStyles" to safeMembers.map { PortraitStyle.fromKey(it.portraitStyle).key },
                "mutedMemberIds" to safeMuted,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            userMuted?.let { updates["userMuted"] = it }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserMuted(
        chatId: String,
        muted: Boolean,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            ref.update(
                mapOf(
                    "userMuted" to muted,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMessageContent(
        chatId: String,
        messageId: String,
        newContent: String,
        variants: List<String>? = null,
        activeVariantIdx: Int? = null,
        modelUsed: String? = null,
        triggeredLore: List<String>? = null,
        triggeredLoreDetails: List<String>? = null,
        updateChatPreview: Boolean = false,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val cleanContent = newContent.trim().take(12_000)
            require(cleanContent.isNotEmpty()) { "Message cannot be empty." }
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            val msgRef = chatRef.collection("messages").document(messageId)
            path = msgRef.path
            val updates = mutableMapOf<String, Any>(
                "content" to cleanContent,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (variants != null) {
                updates["variants"] = variants.map { it.trim().take(12_000) }.filter { it.isNotEmpty() }.take(5)
            }
            if (activeVariantIdx != null) {
                updates["activeVariantIdx"] = activeVariantIdx.coerceIn(0, 4)
            }
            if (modelUsed != null) {
                updates["modelUsed"] = modelUsed.take(60)
            }
            if (triggeredLore != null) {
                updates["triggeredLore"] = triggeredLore.take(MAX_WORLDBOOK_ENTRIES)
            }
            if (triggeredLoreDetails != null) {
                updates["triggeredLoreDetails"] = triggeredLoreDetails.take(MAX_WORLDBOOK_ENTRIES)
            }
            if (updateChatPreview) {
                val batch = db.batch()
                batch.update(msgRef, updates)
                batch.update(
                    chatRef,
                    mapOf(
                        "lastMessagePreview" to cleanContent.replace("\n", " ").take(280),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.commit().await()
            } else {
                msgRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun rewindFromMessage(chatId: String, messageId: String): Result<Int> {
        var path = "users/unknown/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            path = chatRef.path
            val allDocs = chatRef.collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get().await().documents
            val cutIdx = allDocs.indexOfFirst { it.id == messageId }
            if (cutIdx == -1) return Result.success(0)

            val toDelete = allDocs.subList(cutIdx + 1, allDocs.size)
            toDelete.forEach { it.reference.delete().await() }

            val remaining = allDocs.subList(0, cutIdx + 1)
            val lastDoc = remaining.lastOrNull()
            val preview = lastDoc?.getString("content")?.replace("\n", " ")?.take(280)
                ?: "Rewound — ready to continue."
            val lastSpeaker = lastDoc?.getString("senderName").orEmpty().take(80)
            chatRef.update(
                mapOf(
                    "lastMessagePreview" to preview,
                    "lastSpeakerName" to lastSpeaker,
                    "messageCount" to remaining.size.toLong(),
                    "hasUserMessage" to remaining.any { hasActiveMessageDoc(it) },
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(toDelete.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun duplicateChat(source: ChatSession, copyTitle: String? = null): Result<String> {
        var path = "users/unknown/chats"
        return try {
            val uid = requireUserId()
            val chatsCol = db.collection("users").document(uid).collection("chats")
            val srcRef = chatsCol.document(source.id)
            val newRef = chatsCol.document()
            path = newRef.path

            val srcMsgs = srcRef.collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get().await().documents

            val finalTitle = (copyTitle?.trim()?.ifBlank { null } ?: "${source.title} (Copy)").take(120)
            val payload = mapOf(
                "title" to finalTitle,
                "chatType" to source.chatType,
                "memberIds" to source.memberIds.take(MAX_GROUP_BOTS),
                "memberNames" to source.memberNames.take(MAX_GROUP_BOTS),
                "memberStyles" to source.memberStyles.take(MAX_GROUP_BOTS),
                "activePersonaId" to source.activePersonaId,
                "selectedModel" to source.selectedModel,
                "chatStyle" to source.chatStyle,
                "temperature" to source.temperature.coerceIn(0.0, 1.5),
                "memoryDepth" to source.memoryDepth.coerceIn(4L, 80L),
                "customInstructions" to source.customInstructions.take(1000),
                "lastMessagePreview" to source.lastMessagePreview.take(300),
                "lastSpeakerName" to source.lastSpeakerName.take(80),
                "messageCount" to srcMsgs.size.toLong(),
                "hasUserMessage" to srcMsgs.any { hasActiveMessageDoc(it) },
                "pinned" to false,
                "archived" to false,
                "mutedMemberIds" to source.mutedMemberIds.take(MAX_GROUP_BOTS),
                "userMuted" to source.userMuted,
                "sceneLocation" to source.sceneLocation.take(120),
                "sceneTime" to source.sceneTime.take(80),
                "sceneMood" to source.sceneMood.take(80),
                "pinnedMemories" to source.pinnedMemories.take(20),
                "autoSummary" to source.autoSummary.take(5000),
                "lastSummarizedCount" to source.lastSummarizedCount.coerceAtLeast(0L),
                "directorMode" to (if (source.directorMode in listOf("SMART", "ROUND_ROBIN")) source.directorMode else "SMART"),
                "relationships" to source.relationships.take(20),
                "disabledWorldbookEntryIds" to source.disabledWorldbookEntryIds.take(100),
                "activePersistentWorldbookEntryIds" to source.activePersistentWorldbookEntryIds.take(MAX_WORLDBOOK_ENTRIES),
                "folderId" to source.folderId,
                "branchLabel" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            newRef.set(payload).await()

            val newMsgsCol = newRef.collection("messages")
            srcMsgs.forEach { doc ->
                val data = mutableMapOf<String, Any>(
                    "senderType" to (doc.getString("senderType") ?: "USER"),
                    "senderId" to (doc.getString("senderId") ?: "").take(128),
                    "senderName" to (doc.getString("senderName") ?: "Speaker").take(80),
                    "senderStyle" to (doc.getString("senderStyle") ?: "PLUM").take(20),
                    "content" to (doc.getString("content") ?: " ").take(12_000),
                    "modelUsed" to (doc.getString("modelUsed") ?: "").take(60),
                    "triggeredLore" to ((doc.get("triggeredLore") as? List<*>)?.filterIsInstance<String>()?.take(MAX_WORLDBOOK_ENTRIES) ?: emptyList()),
                    "triggeredLoreDetails" to ((doc.get("triggeredLoreDetails") as? List<*>)?.filterIsInstance<String>()?.take(MAX_WORLDBOOK_ENTRIES) ?: emptyList()),
                    "isOoc" to (doc.getBoolean("isOoc") ?: false),
                    "isTwist" to (doc.getBoolean("isTwist") ?: false),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                doc.getString("whisperTargetId")?.let { data["whisperTargetId"] = it.take(128) }
                doc.getString("whisperTargetName")?.let { data["whisperTargetName"] = it.take(80) }
                val vars = (doc.get("variants") as? List<*>)?.filterIsInstance<String>()?.take(5)
                if (!vars.isNullOrEmpty()) {
                    data["variants"] = vars
                    data["activeVariantIdx"] = ((doc.getLong("activeVariantIdx") ?: 0L).toInt()).coerceIn(0, 4)
                }
                newMsgsCol.document().set(data).await()
            }
            Result.success(newRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun forkChatFromMessage(
        source: ChatSession,
        messageId: String,
        branchLabel: String,
    ): Result<String> {
        var path = "users/unknown/chats"
        return try {
            val uid = requireUserId()
            val chatsCol = db.collection("users").document(uid).collection("chats")
            val srcRef = chatsCol.document(source.id)
            val newRef = chatsCol.document()
            path = newRef.path

            val srcMsgs = srcRef.collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get().await().documents
            val cutIdx = srcMsgs.indexOfFirst { it.id == messageId }
            val sliced = if (cutIdx >= 0) srcMsgs.subList(0, cutIdx + 1) else srcMsgs
            val lastDoc = sliced.lastOrNull()
            val preview = lastDoc?.getString("content")?.replace("\n", " ")?.take(280)
                ?: source.lastMessagePreview.take(280)
            val lastSpeaker = lastDoc?.getString("senderName") ?: source.lastSpeakerName
            val rootParentId = source.parentChatId?.ifBlank { null } ?: source.id
            val cleanLabel = branchLabel.trim().ifBlank { "Branch" }.take(80)
            val forkTitle = "${source.title.take(80)} · $cleanLabel".take(120)

            val payload = mapOf(
                "title" to forkTitle,
                "chatType" to source.chatType,
                "memberIds" to source.memberIds.take(MAX_GROUP_BOTS),
                "memberNames" to source.memberNames.take(MAX_GROUP_BOTS),
                "memberStyles" to source.memberStyles.take(MAX_GROUP_BOTS),
                "activePersonaId" to source.activePersonaId,
                "selectedModel" to source.selectedModel,
                "chatStyle" to source.chatStyle,
                "temperature" to source.temperature.coerceIn(0.0, 1.5),
                "memoryDepth" to source.memoryDepth.coerceIn(4L, 80L),
                "customInstructions" to source.customInstructions.take(1000),
                "lastMessagePreview" to preview,
                "lastSpeakerName" to lastSpeaker.take(80),
                "messageCount" to sliced.size.toLong(),
                "hasUserMessage" to sliced.any { hasActiveMessageDoc(it) },
                "pinned" to false,
                "archived" to false,
                "mutedMemberIds" to source.mutedMemberIds.take(MAX_GROUP_BOTS),
                "userMuted" to source.userMuted,
                "sceneLocation" to source.sceneLocation.take(120),
                "sceneTime" to source.sceneTime.take(80),
                "sceneMood" to source.sceneMood.take(80),
                "pinnedMemories" to source.pinnedMemories.take(20),
                "autoSummary" to source.autoSummary.take(5000),
                "lastSummarizedCount" to sliced.size.toLong().coerceAtMost(source.lastSummarizedCount),
                "directorMode" to (if (source.directorMode in listOf("SMART", "ROUND_ROBIN")) source.directorMode else "SMART"),
                "relationships" to source.relationships.take(20),
                "disabledWorldbookEntryIds" to source.disabledWorldbookEntryIds.take(100),
                "activePersistentWorldbookEntryIds" to source.activePersistentWorldbookEntryIds.take(MAX_WORLDBOOK_ENTRIES),
                "folderId" to source.folderId,
                "parentChatId" to rootParentId,
                "forkedFromChatId" to source.id,
                "forkedFromMessageId" to messageId,
                "branchLabel" to cleanLabel,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            newRef.set(payload).await()

            val newMsgsCol = newRef.collection("messages")
            sliced.forEach { doc ->
                val data = mutableMapOf<String, Any>(
                    "senderType" to (doc.getString("senderType") ?: "USER"),
                    "senderId" to (doc.getString("senderId") ?: "").take(128),
                    "senderName" to (doc.getString("senderName") ?: "Speaker").take(80),
                    "senderStyle" to (doc.getString("senderStyle") ?: "PLUM").take(20),
                    "content" to (doc.getString("content") ?: " ").take(12_000),
                    "modelUsed" to (doc.getString("modelUsed") ?: "").take(60),
                    "triggeredLore" to ((doc.get("triggeredLore") as? List<*>)?.filterIsInstance<String>()?.take(MAX_WORLDBOOK_ENTRIES) ?: emptyList()),
                    "triggeredLoreDetails" to ((doc.get("triggeredLoreDetails") as? List<*>)?.filterIsInstance<String>()?.take(MAX_WORLDBOOK_ENTRIES) ?: emptyList()),
                    "isOoc" to (doc.getBoolean("isOoc") ?: false),
                    "isTwist" to (doc.getBoolean("isTwist") ?: false),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                doc.getString("whisperTargetId")?.let { data["whisperTargetId"] = it.take(128) }
                doc.getString("whisperTargetName")?.let { data["whisperTargetName"] = it.take(80) }
                val vars = (doc.get("variants") as? List<*>)?.filterIsInstance<String>()?.take(5)
                if (!vars.isNullOrEmpty()) {
                    data["variants"] = vars
                    data["activeVariantIdx"] = ((doc.getLong("activeVariantIdx") ?: 0L).toInt()).coerceIn(0, 4)
                }
                newMsgsCol.document().set(data).await()
            }
            Result.success(newRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSceneCard(
        chatId: String,
        location: String,
        time: String,
        mood: String,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            ref.update(
                mapOf(
                    "sceneLocation" to location.trim().take(120),
                    "sceneTime" to time.trim().take(80),
                    "sceneMood" to mood.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateStoryMemory(
        chatId: String,
        pinnedMemories: List<String>? = null,
        autoSummary: String? = null,
        lastSummarizedCount: Long? = null,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            pinnedMemories?.let { list ->
                updates["pinnedMemories"] = list
                    .map { it.trim().take(MAX_PINNED_MEMORY_CHARS) }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(MAX_PINNED_MEMORIES)
            }
            autoSummary?.let { updates["autoSummary"] = it.trim().take(5000) }
            lastSummarizedCount?.let { updates["lastSummarizedCount"] = it.coerceAtLeast(0L) }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGroupDynamics(
        chatId: String,
        directorMode: String? = null,
        relationships: List<String>? = null,
    ): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            directorMode?.takeIf { it in listOf("SMART", "ROUND_ROBIN") }?.let {
                updates["directorMode"] = it
            }
            relationships?.let { list ->
                updates["relationships"] = list.filter { it.isNotBlank() }.take(20)
            }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChat(chatId: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            val msgs = chatRef.collection("messages").get().await()
            msgs.documents.forEach { it.reference.delete().await() }
            chatRef.delete().await()

            // Also delete all child branches of this root chat
            val childBranches = db.collection("users").document(uid).collection("chats")
                .whereEqualTo("parentChatId", chatId)
                .get().await()
            childBranches.documents.forEach { bDoc ->
                val bMsgs = bDoc.reference.collection("messages").get().await()
                bMsgs.documents.forEach { it.reference.delete().await() }
                bDoc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- FOLDERS ---

    fun observeFolders(): Flow<List<ChatFolder>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/folders"
        emitAll(
            db.collection("users").document(uid).collection("folders")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatFolder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.sortOrder }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun saveFolder(id: String?, name: String, colorHex: String): Result<String> {
        var path = "users/unknown/folders"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(50)
            require(cleanName.isNotEmpty()) { "Folder name is required." }
            val col = db.collection("users").document(uid).collection("folders")
            val docRef = if (id.isNullOrBlank()) col.document() else col.document(id)
            path = docRef.path
            val safeColor = if (colorHex.length in 7..9 && colorHex.startsWith("#")) colorHex else "#C77DFF"
            if (id.isNullOrBlank()) {
                val count = col.get().await().size().coerceAtMost(50)
                docRef.set(
                    mapOf(
                        "name" to cleanName,
                        "colorHex" to safeColor,
                        "sortOrder" to count.toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "name" to cleanName,
                        "colorHex" to safeColor,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFolder(folderId: String): Result<Unit> {
        var path = "users/unknown/folders/$folderId"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            val folderRef = userRef.collection("folders").document(folderId)
            path = folderRef.path
            val chatsInFolder = userRef.collection("chats").whereEqualTo("folderId", folderId).get().await()
            chatsInFolder.documents.forEach {
                it.reference.update(
                    mapOf(
                        "folderId" to FieldValue.delete(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            folderRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun assignChatFolder(chatId: String, folderId: String?): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            ref.update(
                mapOf(
                    "folderId" to (folderId ?: FieldValue.delete()),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- AI STUDIO SESSIONS (AUTO-SAVED) ---

    fun observeStudioSessions(): Flow<List<StudioSession>> = flow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val query = db.collection("users").document(uid)
            .collection("studioSessions")
            .orderBy("updatedAtMs", Query.Direction.DESCENDING)
            .limit(20)
        emitAll(
            query.snapshots().map { snap ->
                snap.documents.mapNotNull { doc ->
                    val key = doc.getString("key")?.takeIf { it.isNotBlank() } ?: doc.id
                    val botId = doc.getString("botId")?.takeIf { it.isNotBlank() }
                    val title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: "New conversation"
                    val customTitle = doc.getBoolean("customTitle") ?: false
                    val draft = StudioSessionCodec.decodeDraft(doc.getString("draftJson").orEmpty())
                    val turns = StudioSessionCodec.decodeTurns(doc.getString("turnsJson").orEmpty())
                    val updatedAtMs = doc.getLong("updatedAtMs") ?: 0L
                    StudioSession(
                        key = key,
                        botId = botId,
                        title = title,
                        customTitle = customTitle,
                        draft = draft,
                        turns = turns,
                        updatedAtMs = updatedAtMs,
                    )
                }
            }.catch { e ->
                if (e is CancellationException) throw e
                emit(emptyList())
            }
        )
    }

    suspend fun saveStudioSession(session: StudioSession): Result<Unit> {
        val safeId = StudioSessionCodec.sanitizeSessionKey(session.key)
        var path = "users/unknown/studioSessions/$safeId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("studioSessions").document(safeId)
            path = ref.path
            val safeTitle = session.title.trim().ifBlank { "New conversation" }.take(120)
            val draftJson = StudioSessionCodec.encodeDraft(session.draft)
            val turnsJson = StudioSessionCodec.encodeTurns(session.turns)
            val safeUpdatedMs = session.updatedAtMs.coerceAtLeast(0L)
            val exists = ref.get().await().exists()
            if (!exists) {
                val payload = mutableMapOf<String, Any>(
                    "key" to safeId,
                    "title" to safeTitle,
                    "customTitle" to session.customTitle,
                    "draftJson" to draftJson,
                    "turnsJson" to turnsJson,
                    "updatedAtMs" to safeUpdatedMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                session.botId?.takeIf { it.isNotBlank() }?.let { payload["botId"] = it.take(128) }
                ref.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "key" to safeId,
                    "title" to safeTitle,
                    "customTitle" to session.customTitle,
                    "draftJson" to draftJson,
                    "turnsJson" to turnsJson,
                    "updatedAtMs" to safeUpdatedMs,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                updates["botId"] = session.botId?.takeIf { it.isNotBlank() }?.take(128) ?: FieldValue.delete()
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun renameStudioSession(sessionKey: String, newTitle: String): Result<Unit> {
        val safeId = StudioSessionCodec.sanitizeSessionKey(sessionKey)
        var path = "users/unknown/studioSessions/$safeId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("studioSessions").document(safeId)
            path = ref.path
            val safeTitle = newTitle.trim().ifBlank { "New conversation" }.take(120)
            ref.update(
                mapOf(
                    "title" to safeTitle,
                    "customTitle" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudioSession(sessionKey: String): Result<Unit> {
        val safeId = StudioSessionCodec.sanitizeSessionKey(sessionKey)
        var path = "users/unknown/studioSessions/$safeId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("studioSessions").document(safeId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateBranchMetadata(chatId: String, newLabel: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            val cleanLabel = newLabel.trim().ifBlank { "Branch" }.take(80)
            ref.update(
                mapOf(
                    "branchLabel" to cleanLabel,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChatBranch(chatId: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            path = chatRef.path
            val msgs = chatRef.collection("messages").get().await().documents
            msgs.forEach { it.reference.delete().await() }
            chatRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
