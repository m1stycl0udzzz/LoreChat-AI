package com.example.data

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val READ_TIMEOUT_MS = 20_000L
private const val WRITE_TIMEOUT_MS = 15_000L
private const val BATCH_TIMEOUT_MS = 20_000L

private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

class LoreChatRepository(private val db: FirebaseFirestore) {
    constructor(context: Context) : this(FirestoreProvider.getInstance(context))

    private val auth = Firebase.auth
    private val studioSaveMutex = Mutex()
    private val worldbookCache = ConcurrentHashMap<String, List<WorldbookEntry>>()
    private val studioSyncedPayloadHashes = ConcurrentHashMap<String, Int>()
    private val knownStudioSessionIds = ConcurrentHashMap.newKeySet<String>()

    private fun rethrowIfRealCancellation(e: Throwable) {
        if (e is CancellationException && e !is TimeoutCancellationException) {
            throw e
        }
    }

    private fun timeoutFailure(action: String): Result<Nothing> =
        Result.failure(Exception("Timed out trying to $action. Please check your connection and try again."))

    private suspend inline fun commitDocsInBatches(
        items: List<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>,
    ) {
        items.chunked(200).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { (ref, data) -> batch.set(ref, data) }
            withTimeout(BATCH_TIMEOUT_MS) { batch.commit().await() }
        }
    }

    private suspend inline fun updateDocsInBatches(
        items: List<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>,
    ) {
        items.chunked(200).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { (ref, data) -> batch.update(ref, data) }
            withTimeout(BATCH_TIMEOUT_MS) { batch.commit().await() }
        }
    }

    fun newChatId(): String {
        val uid = auth.currentUser?.uid
        return if (uid != null) {
            db.collection("users").document(uid).collection("chats").document().id
        } else {
            java.util.UUID.randomUUID().toString().replace("-", "").take(20)
        }
    }

    fun newMessageId(chatId: String): String {
        val uid = auth.currentUser?.uid
        return if (uid != null && chatId.isNotBlank()) {
            db.collection("users").document(uid).collection("chats").document(chatId)
                .collection("messages").document().id
        } else {
            java.util.UUID.randomUUID().toString().replace("-", "").take(20)
        }
    }

    private fun worldbookCacheKey(characterId: String, uid: String, ownerId: String): String =
        if (ownerId == uid) "$characterId|OWNER|$uid" else "$characterId|PUBLIC"

    private fun invalidateWorldbookCache(characterId: String) {
        val prefix = "$characterId|"
        worldbookCache.keys.removeIf { it.startsWith(prefix) }
    }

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
            val existing = withTimeout(READ_TIMEOUT_MS) { docRef.get().await() }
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
                withTimeout(WRITE_TIMEOUT_MS) { docRef.set(payload).await() }
            } else {
                val updates = mutableMapOf<String, Any>()
                if (existing.getString("displayName").isNullOrBlank()) {
                    updates["displayName"] = cleanName
                }
                if (existing.getString("photoUrl").isNullOrBlank() && !photoUrl.isNullOrBlank()) {
                    updates["photoUrl"] = photoUrl.take(500)
                }
                if (existing.getString("accentColorHex").isNullOrBlank()) {
                    updates["accentColorHex"] = "#C77DFF"
                }
                if (existing.getBoolean("darkTheme") == null) {
                    updates["darkTheme"] = true
                }
                if (existing.getLong("totalMessages") == null) {
                    updates["totalMessages"] = 0L
                }
                if (updates.isNotEmpty()) {
                    updates["updatedAt"] = FieldValue.serverTimestamp()
                    withTimeout(WRITE_TIMEOUT_MS) { docRef.update(updates).await() }
                }
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("set up profile")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("set up profile")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(formatWriteErrorMessage("set up profile", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) { docRef.update(updates).await() }

            // Also update creatorName on all characters created by this user
            syncOwnedCharacterCreatorNamesInternal(uid, cleanName)

            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update profile")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update profile")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update profile", e), e))
        }
    }

    suspend fun syncOwnedCharacterCreatorNames(newCreatorName: String) {
        try {
            val uid = requireUserId()
            val cleanName = newCreatorName.trim().ifBlank { return }.take(80)
            syncOwnedCharacterCreatorNamesInternal(uid, cleanName)
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
        } catch (_: Exception) {
            // Non-blocking background sync
        }
    }

    private suspend fun syncOwnedCharacterCreatorNamesInternal(uid: String, cleanName: String) {
        val myCharsSnap = withTimeout(READ_TIMEOUT_MS) {
            db.collection("characters").whereEqualTo("ownerId", uid).get().await()
        }
        val staleDocs = myCharsSnap.documents.filter { doc ->
            doc.getString("creatorName") != cleanName
        }
        if (staleDocs.isEmpty()) return
        staleDocs.chunked(200).forEach { chunk ->
            try {
                val batch = db.batch()
                for (doc in chunk) {
                    batch.update(doc.reference, "creatorName", cleanName, "updatedAt", FieldValue.serverTimestamp())
                }
                withTimeout(BATCH_TIMEOUT_MS) { batch.commit().await() }
            } catch (e: CancellationException) {
                rethrowIfRealCancellation(e)
            } catch (_: Exception) {
                // If one legacy doc fails rule validation, update remaining docs individually
                for (doc in chunk) {
                    try {
                        withTimeout(10_000L) {
                            doc.reference.update(
                                "creatorName", cleanName,
                                "updatedAt", FieldValue.serverTimestamp(),
                            ).await()
                        }
                    } catch (ce: CancellationException) {
                        rethrowIfRealCancellation(ce)
                    } catch (_: Exception) {
                        // Ignore single invalid legacy doc so other bots still sync
                    }
                }
            }
        }
    }

    suspend fun updateAppearance(darkTheme: Boolean, accentColorHex: String): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            withTimeout(WRITE_TIMEOUT_MS) {
                docRef.update(
                    mapOf(
                        "darkTheme" to darkTheme,
                        "accentColorHex" to accentColorHex,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("save appearance")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("save appearance")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("save appearance", e), e))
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
            val query = db.collection("users").document(uid).collection("chats").document(chatId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
            val cached = runCatching { query.get(Source.CACHE).await() }.getOrNull()
            if (cached != null && !cached.isEmpty) {
                return cached.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            val snap = withTimeout(15_000L) { query.get().await() }
            snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            emptyList()
        } catch (_: Exception) {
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
            val snap = withTimeout(15_000L) {
                db.collection("characters")
                    .whereEqualTo("ownerId", uid)
                    .get()
                    .await()
            }
            val legacyCards = snap.toObjects(CharacterCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter(::isLegacyStarterCharacter)
            for (card in legacyCards) {
                deleteCharacter(card.id)
            }
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
        } catch (_: Exception) {
            // Non-critical background cleanup; streams already filter legacy starters out
        }
    }

    suspend fun saveCharacter(
        draft: CharacterDraft,
        creatorName: String,
        skipPortraitUpload: Boolean = false,
        skipAvatarUpload: Boolean = false,
        onStepChange: (String) -> Unit = {},
    ): Result<String> {
        var path = "characters"
        var saveStep = "1. checking auth"
        onStepChange(saveStep)
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("Please sign in with Google to continue.")
            val uid = user.uid
            withTimeout(10_000L) { user.getIdToken(false).await() }

            val name = draft.name.trim().take(80)
            require(name.isNotEmpty()) { "Character name is required." }
            val description = draft.description.trim().take(20000)
            require(description.isNotEmpty()) { "Character description is required." }

            val col = db.collection("characters")
            val isNew = draft.id.isNullOrBlank()
            val docRef = if (isNew) col.document() else col.document(draft.id!!)
            path = docRef.path

            val safeTags = draft.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(5)
            val safeStyle = PortraitStyle.fromKey(draft.portraitStyle).key
            val safeVisibility = draft.visibility.key
            val worldbookClean = draft.worldbook
                .filter { it.title.isNotBlank() && it.content.isNotBlank() }
                .take(MAX_WORLDBOOK_ENTRIES)

            saveStep = "2. uploading image (if any)"
            onStepChange(saveStep)
            val (safePortrait, safeAvatar) = withContext(Dispatchers.Default) {
                withTimeout(15_000L) {
                    val p = if (draft.portraitData != null) {
                        PortraitUtils.validateForUpload(draft.portraitData, PortraitUtils.PORTRAIT_MAX_CHARS)
                    } else null
                    val a = if (draft.avatarData != null) {
                        PortraitUtils.validateForUpload(draft.avatarData, PortraitUtils.AVATAR_MAX_CHARS)
                    } else null
                    p to a
                }
            }

            saveStep = "3. writing bot document"
            onStepChange(saveStep)
            if (isNew) {
                val payload = mapOf(
                    "ownerId" to uid,
                    "creatorName" to creatorName.trim().ifBlank { "Creator" }.take(80),
                    "name" to name,
                    "gender" to (GenderOption.fromKey(draft.gender)?.key ?: ""),
                    "intro" to draft.intro.trim().take(8000),
                    "description" to description,
                    "directives" to draft.directives.trim().take(8000),
                    "limitations" to draft.limitations.trim().take(8000),
                    "exampleDialogue" to draft.exampleDialogue.trim().take(10000),
                    "welcomeMessage" to draft.welcomeMessage.trim().take(10000),
                    "tags" to safeTags,
                    "visibility" to safeVisibility,
                    "disallowGroupChat" to draft.disallowGroupChat,
                    "portraitStyle" to safeStyle,
                    "portraitData" to safePortrait,
                    "avatarData" to safeAvatar,
                    "worldbookCount" to worldbookClean.size.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                withTimeout(WRITE_TIMEOUT_MS) { docRef.set(payload).await() }
            } else {
                // Fast local ownership check from in-memory cache; never blocks on server
                val cachedOwner = runCatching { docRef.get(Source.CACHE).await() }.getOrNull()?.getString("ownerId").orEmpty()
                if (cachedOwner.isNotBlank() && cachedOwner != uid) {
                    return Result.failure(IllegalStateException("Only the creator can edit this bot."))
                }
                val updates = mutableMapOf<String, Any>(
                    "creatorName" to creatorName.trim().ifBlank { "Creator" }.take(80),
                    "name" to name,
                    "gender" to (GenderOption.fromKey(draft.gender)?.key ?: ""),
                    "intro" to draft.intro.trim().take(8000),
                    "description" to description,
                    "directives" to draft.directives.trim().take(8000),
                    "limitations" to draft.limitations.trim().take(8000),
                    "exampleDialogue" to draft.exampleDialogue.trim().take(10000),
                    "welcomeMessage" to draft.welcomeMessage.trim().take(10000),
                    "tags" to safeTags,
                    "visibility" to safeVisibility,
                    "disallowGroupChat" to draft.disallowGroupChat,
                    "portraitStyle" to safeStyle,
                    "worldbookCount" to worldbookClean.size.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (!skipPortraitUpload) {
                    updates["portraitData"] = safePortrait ?: FieldValue.delete()
                }
                if (!skipAvatarUpload) {
                    updates["avatarData"] = safeAvatar ?: FieldValue.delete()
                }
                try {
                    withTimeout(WRITE_TIMEOUT_MS) { docRef.update(updates).await() }
                } catch (notFoundErr: FirebaseFirestoreException) {
                    if (notFoundErr.code != FirebaseFirestoreException.Code.NOT_FOUND) {
                        throw notFoundErr
                    }
                    val recreatePayload = mapOf(
                        "ownerId" to uid,
                        "creatorName" to creatorName.trim().ifBlank { "Creator" }.take(80),
                        "name" to name,
                        "gender" to (GenderOption.fromKey(draft.gender)?.key ?: ""),
                        "intro" to draft.intro.trim().take(8000),
                        "description" to description,
                        "directives" to draft.directives.trim().take(8000),
                        "limitations" to draft.limitations.trim().take(8000),
                        "exampleDialogue" to draft.exampleDialogue.trim().take(10000),
                        "welcomeMessage" to draft.welcomeMessage.trim().take(10000),
                        "tags" to safeTags,
                        "visibility" to safeVisibility,
                        "disallowGroupChat" to draft.disallowGroupChat,
                        "portraitStyle" to safeStyle,
                        "portraitData" to safePortrait,
                        "avatarData" to safeAvatar,
                        "worldbookCount" to worldbookClean.size.toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ).filterValues { it != null }
                    withTimeout(WRITE_TIMEOUT_MS) { docRef.set(recreatePayload).await() }
                }
            }

            // Sync worldbook entries (diffed + chunked + cached)
            syncWorldbookEntries(
                characterId = docRef.id,
                ownerId = uid,
                visibility = safeVisibility,
                entries = worldbookClean,
                isNewCharacter = isNew,
            )

            Result.success(docRef.id)
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Timed out at: $saveStep", e))
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            Result.failure(Exception("Timed out at: $saveStep", e))
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            val fs = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            val message = when {
                isQuotaExceededError(e) ->
                    "Firestore quota exceeded (429 / RESOURCE_EXHAUSTED) while trying to save bot at $saveStep. Please wait until daily quota resets."
                fs?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                    fs?.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Timed out at: $saveStep (${fs.localizedMessage ?: fs.code.name})"
                else -> formatWriteErrorMessage("save bot", e)
            }
            Result.failure(Exception(message, e))
        }
    }

    private fun isQuotaExceededError(e: Throwable): Boolean =
        generateSequence<Throwable>(e) { it.cause }.any { t ->
            (t as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ||
                t.message?.contains("RESOURCE_EXHAUSTED", ignoreCase = true) == true ||
                t.message?.contains("quota exceeded", ignoreCase = true) == true ||
                t.message?.contains("HTTP 429", ignoreCase = true) == true
        }

    private fun formatWriteErrorMessage(action: String, e: Exception): String {
        if (isQuotaExceededError(e)) {
            return "Daily database quota exceeded (429 / RESOURCE_EXHAUSTED) while trying to $action. Please wait until your quota resets."
        }
        val fs = generateSequence<Throwable>(e) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        return when (fs?.code) {
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                "Daily database quota exceeded (429 / RESOURCE_EXHAUSTED) while trying to $action. Please wait until your quota resets."
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Missing or insufficient permissions to $action (${fs.localizedMessage ?: "PERMISSION_DENIED"})."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "Record not found while trying to $action (${fs.localizedMessage ?: "NOT_FOUND"})."
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Timed out trying to $action. Please check your connection and try again."
            FirebaseFirestoreException.Code.INVALID_ARGUMENT ->
                "Could not $action because a field exceeded size or format limits (${fs.localizedMessage ?: "INVALID_ARGUMENT"})."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Could not $action."
        }
    }

    private suspend fun deleteDocRefsInBatches(refs: List<com.google.firebase.firestore.DocumentReference>) {
        refs.distinctBy { it.path }.chunked(300).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it) }
            withTimeout(BATCH_TIMEOUT_MS) { batch.commit().await() }
        }
    }

    private suspend fun deleteChatsAndMessages(
        chatsCol: com.google.firebase.firestore.CollectionReference,
        chatIds: Collection<String>,
    ) {
        val uniqueIds = chatIds.distinct()
        if (uniqueIds.isEmpty()) return
        val refsToDelete = mutableListOf<com.google.firebase.firestore.DocumentReference>()
        coroutineScope {
            val messageSnaps = uniqueIds.map { id ->
                async {
                    val chatRef = chatsCol.document(id)
                    chatRef to withTimeout(READ_TIMEOUT_MS) { chatRef.collection("messages").get().await() }
                }
            }.awaitAll()
            messageSnaps.forEach { (chatRef, msgsSnap) ->
                msgsSnap.documents.forEach { refsToDelete.add(it.reference) }
                refsToDelete.add(chatRef)
            }
        }
        deleteDocRefsInBatches(refsToDelete)
    }

    suspend fun deleteCharacter(characterId: String): Result<List<String>> {
        var path = "characters/$characterId"
        return try {
            val uid = requireUserId()
            val charRef = db.collection("characters").document(characterId)
            val userRef = db.collection("users").document(uid)
            val chatsCol = userRef.collection("chats")
            val studioCol = userRef.collection("studioSessions")

            // Parallelize all discovery reads into a single network roundtrip stage
            val (charSnap, wbSnap, allChatsSnap, linkedStudio) = coroutineScope {
                val charDeferred = async { withTimeout(READ_TIMEOUT_MS) { charRef.get().await() } }
                val wbDeferred = async {
                    withTimeout(READ_TIMEOUT_MS) {
                        charRef.collection("worldbook").whereEqualTo("ownerId", uid).get().await()
                    }
                }
                val chatsDeferred = async { withTimeout(READ_TIMEOUT_MS) { chatsCol.get().await() } }
                val studioDeferred = async {
                    withTimeout(READ_TIMEOUT_MS) { studioCol.whereEqualTo("botId", characterId).get().await() }
                }
                Tuple4(
                    charDeferred.await(),
                    wbDeferred.await(),
                    chatsDeferred.await(),
                    studioDeferred.await(),
                )
            }

            if (charSnap.exists()) {
                val ownerId = charSnap.getString("ownerId").orEmpty()
                if (ownerId.isNotBlank() && ownerId != uid) {
                    return Result.failure(IllegalStateException("You can only delete bots you created."))
                }
            }

            // Delete worldbook entries + character doc + favorite + studio sessions together in batched deletes
            invalidateWorldbookCache(characterId)
            val rootDeleteRefs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            wbSnap.documents.forEach { rootDeleteRefs.add(it.reference) }
            if (charSnap.exists()) {
                rootDeleteRefs.add(charRef)
            }
            // Blind delete favorite and deterministic studio session (rules allow owner delete directly)
            rootDeleteRefs.add(userRef.collection("favorites").document(characterId))
            linkedStudio.documents.forEach { rootDeleteRefs.add(it.reference) }
            val deterministicStudioKey = StudioSessionCodec.sanitizeSessionKey("bot_$characterId")
            val deterministicStudioRef = studioCol.document(deterministicStudioKey)
            rootDeleteRefs.add(deterministicStudioRef)
            rootDeleteRefs.forEach { ref ->
                if (ref.parent.id == "studioSessions") {
                    studioSyncedPayloadHashes.remove(ref.id)
                    knownStudioSessionIds.remove(ref.id)
                }
            }
            if (rootDeleteRefs.isNotEmpty()) {
                deleteDocRefsInBatches(rootDeleteRefs)
            }

            path = chatsCol.path
            val chatsToDelete = linkedSetOf<String>()
            val groupUpdates = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()

            for (doc in allChatsSnap.documents) {
                val memberIds = (doc.get("memberIds") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val docBotId = doc.getString("botId")
                val docCharId = doc.getString("characterId")
                val matches = characterId in memberIds || docBotId == characterId || docCharId == characterId
                if (!matches) continue

                val chatType = doc.getString("chatType") ?: "SOLO"
                val memberNames = (doc.get("memberNames") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val memberStyles = (doc.get("memberStyles") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val keepIndices = memberIds.indices.filter { memberIds[it] != characterId }

                if (chatType != "GROUP" || keepIndices.isEmpty()) {
                    chatsToDelete.add(doc.id)
                } else {
                    val nextIds = keepIndices.map { memberIds[it] }.take(MAX_GROUP_BOTS)
                    val nextNames = keepIndices.map { idx -> memberNames.getOrElse(idx) { "Bot" }.take(80) }.take(MAX_GROUP_BOTS)
                    val nextStyles = keepIndices.map { idx ->
                        PortraitStyle.fromKey(memberStyles.getOrElse(idx) { "PLUM" }).key
                    }.take(MAX_GROUP_BOTS)
                    val existingMuted = (doc.get("mutedMemberIds") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                    val nextMuted = existingMuted.filter { it in nextIds }.distinct().take(MAX_GROUP_BOTS)
                    val existingRels = (doc.get("relationships") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                    val nextRels = existingRels.filter { encoded ->
                        val rel = BotRelationship.decode(encoded)
                        rel == null || (rel.botAId != characterId && rel.botBId != characterId)
                    }.take(20)

                    groupUpdates.add(
                        doc.reference to mapOf(
                            "memberIds" to nextIds,
                            "memberNames" to nextNames,
                            "memberStyles" to nextStyles,
                            "mutedMemberIds" to nextMuted,
                            "relationships" to nextRels,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }

            if (groupUpdates.isNotEmpty()) {
                updateDocsInBatches(groupUpdates)
            }

            // Include child branches / archived past chats linked via parentChatId in memory without extra queries
            if (chatsToDelete.isNotEmpty()) {
                var addedAny: Boolean
                do {
                    addedAny = false
                    for (doc in allChatsSnap.documents) {
                        val parentId = doc.getString("parentChatId")
                        if (!parentId.isNullOrBlank() && parentId in chatsToDelete && doc.id !in chatsToDelete) {
                            chatsToDelete.add(doc.id)
                            addedAny = true
                        }
                    }
                } while (addedAny)
                deleteChatsAndMessages(chatsCol, chatsToDelete)
            }

            Result.success(chatsToDelete.toList())
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("delete bot")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("delete bot")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("delete bot", e), e))
        }
    }

    suspend fun startFreshConversation(currentChat: ChatSession): Result<Unit> {
        var path = "users/unknown/chats/${currentChat.id}"
        return try {
            val uid = requireUserId()
            val rootParentId = currentChat.parentChatId?.ifBlank { null } ?: currentChat.id
            val chatRef = db.collection("users").document(uid).collection("chats").document(currentChat.id)
            path = chatRef.path
            val msgsSnap = withTimeout(READ_TIMEOUT_MS) { chatRef.collection("messages").get().await() }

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
                    "memoryDepth" to currentChat.memoryDepth.coerceIn(4L, 150L),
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
                withTimeout(WRITE_TIMEOUT_MS) { archiveRef.set(archivePayload).await() }

                val archiveMsgs = archiveRef.collection("messages")
                commitDocsInBatches(
                    msgsSnap.documents.map { doc ->
                        archiveMsgs.document(doc.id) to (doc.data ?: emptyMap())
                    }
                )
            }

            // 2. Completely wipe out memory & messages for active chat in batches
            deleteDocRefsInBatches(msgsSnap.documents.map { it.reference })
            withTimeout(WRITE_TIMEOUT_MS) {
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
            }

            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("start fresh conversation")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("start fresh conversation")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(formatWriteErrorMessage("start fresh conversation", e), e))
        }
    }

    suspend fun revertToPastChat(activeChatId: String, pastChatId: String): Result<Unit> {
        var path = "users/unknown/chats/$activeChatId"
        return try {
            val uid = requireUserId()
            val chatsCol = db.collection("users").document(uid).collection("chats")
            val activeChatRef = chatsCol.document(activeChatId)
            val pastChatRef = chatsCol.document(pastChatId)
            path = activeChatRef.path

            val (pastDoc, activeDoc, activeMsgsSnap, pastMsgsSnap) = coroutineScope {
                val pDoc = async { withTimeout(READ_TIMEOUT_MS) { pastChatRef.get().await() } }
                val aDoc = async { withTimeout(READ_TIMEOUT_MS) { activeChatRef.get().await() } }
                val aMsgs = async { withTimeout(READ_TIMEOUT_MS) { activeChatRef.collection("messages").get().await() } }
                val pMsgs = async { withTimeout(READ_TIMEOUT_MS) { pastChatRef.collection("messages").get().await() } }
                Tuple4(pDoc.await(), aDoc.await(), aMsgs.await(), pMsgs.await())
            }
            if (!pastDoc.exists()) {
                return Result.failure(IllegalStateException("Past conversation not found."))
            }

            if (!activeMsgsSnap.isEmpty) {
                val rootParentId = pastDoc.getString("parentChatId")?.ifBlank { null } ?: activeChatId
                val autoSaveRef = chatsCol.document()
                val df = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                val autoSaveLabel = "Saved before Revert · ${df.format(Date())}"
                val data = activeDoc.data ?: emptyMap<String, Any>()
                val autoSavePayload = data.toMutableMap()
                autoSavePayload["parentChatId"] = rootParentId
                autoSavePayload["archived"] = true
                autoSavePayload["branchLabel"] = autoSaveLabel
                autoSavePayload["updatedAt"] = FieldValue.serverTimestamp()
                withTimeout(WRITE_TIMEOUT_MS) {
                    autoSaveRef.set(autoSavePayload.filterValues { it != null }).await()
                }

                val autoSaveMsgs = autoSaveRef.collection("messages")
                commitDocsInBatches(
                    activeMsgsSnap.documents.map { doc ->
                        autoSaveMsgs.document(doc.id) to (doc.data ?: emptyMap())
                    }
                )
            }

            // Clear current active messages
            deleteDocRefsInBatches(activeMsgsSnap.documents.map { it.reference })

            // Copy all messages from past chat into active chat
            val activeMsgsCol = activeChatRef.collection("messages")
            commitDocsInBatches(
                pastMsgsSnap.documents.map { doc ->
                    activeMsgsCol.document(doc.id) to (doc.data ?: emptyMap())
                }
            )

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

            withTimeout(WRITE_TIMEOUT_MS) {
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
            }

            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("revert conversation")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("revert conversation")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(formatWriteErrorMessage("revert conversation", e), e))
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

    suspend fun loadWorldbookForChat(
        characterId: String,
        ownerId: String,
        forceRefresh: Boolean = false,
    ): List<WorldbookEntry> {
        val uid = auth.currentUser?.uid ?: return emptyList()
        val cacheKey = worldbookCacheKey(characterId, uid, ownerId)
        if (!forceRefresh) {
            worldbookCache[cacheKey]?.let { return it }
        }
        val path = "characters/$characterId/worldbook"
        return try {
            val query = if (ownerId == uid) {
                db.collection("characters").document(characterId).collection("worldbook")
                    .whereEqualTo("ownerId", uid)
            } else {
                db.collection("characters").document(characterId).collection("worldbook")
                    .whereEqualTo("visibility", "PUBLIC")
            }
            val loaded = withTimeout(READ_TIMEOUT_MS) {
                query.get().await()
                    .toObjects(WorldbookEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.sortOrder }
            }
            worldbookCache[cacheKey] = loaded
            loaded
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            worldbookCache[cacheKey].orEmpty()
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            worldbookCache[cacheKey].orEmpty()
        }
    }

    private fun docMatchesWorldbookEntry(
        doc: DocumentSnapshot,
        visibility: String,
        title: String,
        content: String,
        enabled: Boolean,
        everyTurn: Boolean,
        keywords: List<String>,
        reqKeywords: List<String>,
        excKeywords: List<String>,
        wholeWord: Boolean,
        stickyTurns: Long,
        sortOrder: Long,
    ): Boolean {
        val docKeywords = (doc.get("keywords") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val docReq = (doc.get("requireKeywords") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val docExc = (doc.get("excludeKeywords") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        return doc.getString("visibility") == visibility &&
            doc.getString("title") == title &&
            doc.getString("content") == content &&
            (doc.getBoolean("enabled") ?: true) == enabled &&
            (doc.getBoolean("everyTurn") ?: false) == everyTurn &&
            docKeywords == keywords &&
            docReq == reqKeywords &&
            docExc == excKeywords &&
            (doc.getBoolean("wholeWord") ?: false) == wholeWord &&
            (doc.getLong("stickyTurns") ?: 0L) == stickyTurns &&
            (doc.getLong("sortOrder") ?: 0L) == sortOrder
    }

    private suspend fun syncWorldbookEntries(
        characterId: String,
        ownerId: String,
        visibility: String,
        entries: List<WorldbookDraft>,
        isNewCharacter: Boolean = false,
    ) {
        val col = db.collection("characters").document(characterId).collection("worldbook")
        val existingDocs = if (isNewCharacter) {
            emptyList()
        } else {
            withTimeout(READ_TIMEOUT_MS) {
                col.whereEqualTo("ownerId", ownerId).get().await().documents
            }
        }
        if (entries.isEmpty() && existingDocs.isEmpty()) {
            invalidateWorldbookCache(characterId)
            worldbookCache[worldbookCacheKey(characterId, ownerId, ownerId)] = emptyList()
            if (visibility == "PUBLIC") {
                worldbookCache["$characterId|PUBLIC"] = emptyList()
            }
            return
        }
        val existingById = existingDocs.associateBy { it.id }
        val keepIds = entries.mapNotNull { it.id }.toSet()
        var batch = db.batch()
        var opCount = 0
        var batchChars = 0
        suspend fun flushIfNeeded(force: Boolean = false) {
            if (opCount > 0 && (force || opCount >= 150 || batchChars >= 450_000)) {
                withTimeout(BATCH_TIMEOUT_MS) { batch.commit().await() }
                batch = db.batch()
                opCount = 0
                batchChars = 0
            }
        }
        existingDocs.forEach { doc ->
            if (doc.id !in keepIds) {
                batch.delete(doc.reference)
                opCount++
                batchChars += 128
                flushIfNeeded()
            }
        }
        val cachedEntries = ArrayList<WorldbookEntry>(entries.size)
        entries.forEachIndexed { idx, entry ->
            val safeTitle = entry.title.trim().take(120)
            val safeContent = entry.content.trim().take(MAX_WORLDBOOK_ENTRY_CHARS)
            val keywords = entry.keywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_WORLDBOOK_KEYWORDS)
            val reqKeywords = entry.requireKeywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10)
            val excKeywords = entry.excludeKeywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10)
            val safeSticky = entry.stickyTurns.coerceIn(0, STICKY_UNTIL_MANUAL).toLong()
            val sortOrder = idx.toLong()
            val docRef = if (entry.id.isNullOrBlank()) col.document() else col.document(entry.id)
            val existingDoc = existingById[docRef.id]

            cachedEntries.add(
                WorldbookEntry(
                    id = docRef.id,
                    ownerId = ownerId,
                    visibility = visibility,
                    title = safeTitle,
                    content = safeContent,
                    enabled = entry.enabled,
                    everyTurn = entry.everyTurn,
                    keywords = keywords,
                    requireKeywords = reqKeywords,
                    excludeKeywords = excKeywords,
                    wholeWord = entry.wholeWord,
                    stickyTurns = safeSticky,
                    sortOrder = sortOrder,
                )
            )

            if (existingDoc == null) {
                batch.set(
                    docRef,
                    mapOf(
                        "ownerId" to ownerId,
                        "visibility" to visibility,
                        "title" to safeTitle,
                        "content" to safeContent,
                        "enabled" to entry.enabled,
                        "everyTurn" to entry.everyTurn,
                        "keywords" to keywords,
                        "requireKeywords" to reqKeywords,
                        "excludeKeywords" to excKeywords,
                        "wholeWord" to entry.wholeWord,
                        "stickyTurns" to safeSticky,
                        "sortOrder" to sortOrder,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                opCount++
                batchChars += safeTitle.length + safeContent.length + keywords.sumOf { it.length } + 256
                flushIfNeeded()
            } else if (!docMatchesWorldbookEntry(
                    doc = existingDoc,
                    visibility = visibility,
                    title = safeTitle,
                    content = safeContent,
                    enabled = entry.enabled,
                    everyTurn = entry.everyTurn,
                    keywords = keywords,
                    reqKeywords = reqKeywords,
                    excKeywords = excKeywords,
                    wholeWord = entry.wholeWord,
                    stickyTurns = safeSticky,
                    sortOrder = sortOrder,
                )
            ) {
                batch.update(
                    docRef,
                    mapOf(
                        "visibility" to visibility,
                        "title" to safeTitle,
                        "content" to safeContent,
                        "enabled" to entry.enabled,
                        "everyTurn" to entry.everyTurn,
                        "keywords" to keywords,
                        "requireKeywords" to reqKeywords,
                        "excludeKeywords" to excKeywords,
                        "wholeWord" to entry.wholeWord,
                        "stickyTurns" to safeSticky,
                        "sortOrder" to sortOrder,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                opCount++
                batchChars += safeTitle.length + safeContent.length + keywords.sumOf { it.length } + 256
                flushIfNeeded()
            }
        }
        flushIfNeeded(force = true)

        invalidateWorldbookCache(characterId)
        worldbookCache[worldbookCacheKey(characterId, ownerId, ownerId)] = cachedEntries
        if (visibility == "PUBLIC") {
            worldbookCache["$characterId|PUBLIC"] = cachedEntries
        }
    }

    suspend fun appendWorldbookEntriesToCharacter(
        characterId: String,
        entries: List<WorldbookDraft>,
    ): Result<Int> {
        var path = "characters/$characterId/worldbook"
        return try {
            val uid = requireUserId()
            val charRef = db.collection("characters").document(characterId)
            val wbCol = charRef.collection("worldbook")
            val (charSnap, existingSnap) = coroutineScope {
                val cDef = async { withTimeout(READ_TIMEOUT_MS) { charRef.get().await() } }
                val wDef = async { withTimeout(READ_TIMEOUT_MS) { wbCol.whereEqualTo("ownerId", uid).get().await() } }
                cDef.await() to wDef.await()
            }
            require(charSnap.exists() && charSnap.getString("ownerId") == uid) {
                "You can only add extracted lore to a bot you own."
            }
            val visibility = charSnap.getString("visibility") ?: "PRIVATE"
            val existingCount = existingSnap.size()
            val roomLeft = (MAX_WORLDBOOK_ENTRIES - existingCount).coerceAtLeast(0)
            val toInsert = entries.filter { it.title.isNotBlank() && it.content.isNotBlank() }.take(roomLeft)
            if (toInsert.isNotEmpty()) {
                val items = toInsert.mapIndexed { idx, entry ->
                    wbCol.document() to mapOf(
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
                }
                commitDocsInBatches(items)
                withTimeout(WRITE_TIMEOUT_MS) {
                    charRef.update(
                        mapOf(
                            "worldbookCount" to (existingCount + toInsert.size).toLong().coerceAtMost(MAX_WORLDBOOK_ENTRIES.toLong()),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }
            invalidateWorldbookCache(characterId)
            Result.success(toInsert.size)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("add lore entries")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("add lore entries")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(formatWriteErrorMessage("add lore entries", e), e))
        }
    }

    suspend fun toggleWorldbookEntryEnabled(characterId: String, entryId: String, enabled: Boolean): Result<Unit> {
        val path = "characters/$characterId/worldbook/$entryId"
        return try {
            requireUserId()
            withTimeout(WRITE_TIMEOUT_MS) {
                db.collection("characters").document(characterId)
                    .collection("worldbook").document(entryId)
                    .update(mapOf("enabled" to enabled, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
            invalidateWorldbookCache(characterId)
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update lore entry")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update lore entry")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update lore entry", e), e))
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
                "intro" to source.intro.take(8000),
                "description" to source.description.ifBlank { "Character copy" }.take(20000),
                "directives" to source.directives.take(8000),
                "limitations" to source.limitations.take(8000),
                "exampleDialogue" to source.exampleDialogue.take(10000),
                "welcomeMessage" to source.welcomeMessage.take(10000),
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
            withTimeout(WRITE_TIMEOUT_MS) { newRef.set(payload).await() }

            if (safeEntries.isNotEmpty()) {
                val wbCol = newRef.collection("worldbook")
                val wbItems = safeEntries.mapIndexed { idx, entry ->
                    wbCol.document() to mapOf(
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
                }
                commitDocsInBatches(wbItems)
            }
            Result.success(newRef.id)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("duplicate bot")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("duplicate bot")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(Exception(formatWriteErrorMessage("duplicate bot", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) {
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
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update favorite")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update favorite")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(formatWriteErrorMessage("update favorite", e), e))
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

            val batch = db.batch()
            if (defaultSelected) {
                val existing = withTimeout(READ_TIMEOUT_MS) { col.whereEqualTo("defaultSelected", true).get().await() }
                existing.documents.forEach { d ->
                    if (d.id != docRef.id) {
                        batch.update(
                            d.reference,
                            mapOf("defaultSelected" to false, "updatedAt" to FieldValue.serverTimestamp())
                        )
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
                batch.set(docRef, payload)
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
                batch.update(docRef, updates)
            }
            withTimeout(WRITE_TIMEOUT_MS) { batch.commit().await() }
            Result.success(docRef.id)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("save persona")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("save persona")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(formatWriteErrorMessage("save persona", e), e))
        }
    }

    suspend fun clearDefaultPersonas(): Result<Unit> {
        var path = "users/unknown/personas"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("personas")
            path = col.path
            val snap = withTimeout(READ_TIMEOUT_MS) { col.whereEqualTo("defaultSelected", true).get().await() }
            if (!snap.isEmpty) {
                updateDocsInBatches(
                    snap.documents.map { doc ->
                        doc.reference to mapOf("defaultSelected" to false, "updatedAt" to FieldValue.serverTimestamp())
                    }
                )
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("clear default persona")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("clear default persona")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("clear default persona", e), e))
        }
    }

    suspend fun deletePersona(personaId: String): Result<Unit> {
        var path = "users/unknown/personas/$personaId"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            val ref = userRef.collection("personas").document(personaId)
            path = ref.path
            val chatsWithPersona = withTimeout(READ_TIMEOUT_MS) {
                userRef.collection("chats").whereEqualTo("activePersonaId", personaId).get().await()
            }
            val batch = db.batch()
            batch.delete(ref)
            chatsWithPersona.documents.forEach { chatDoc ->
                batch.update(
                    chatDoc.reference,
                    mapOf(
                        "activePersonaId" to FieldValue.delete(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            withTimeout(WRITE_TIMEOUT_MS) { batch.commit().await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("delete persona")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("delete persona")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("delete persona", e), e))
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
                        .distinctBy { it.id }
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
        explicitChatId: String? = null,
    ): Result<String> {
        var path = "users/unknown/chats"
        return try {
            val uid = requireUserId()
            val safeMembers = members.take(MAX_GROUP_BOTS)
            require(safeMembers.isNotEmpty()) { "Select at least one character." }
            val chatsCol = db.collection("users").document(uid).collection("chats")
            val ref = if (!explicitChatId.isNullOrBlank()) chatsCol.document(explicitChatId) else chatsCol.document()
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
            val commitTask = ref.set(payload)
            try {
                withTimeout(15_000L) { commitTask.await() }
            } catch (_: TimeoutCancellationException) {
                // Firestore already queued the write in local persistence FIFO; proceed without stalling UI
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("start chat")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(Exception(formatWriteErrorMessage("start chat", e), e))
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
            memoryDepth?.let { updates["memoryDepth"] = it.coerceIn(4L, 150L) }
            customInstructions?.let { updates["customInstructions"] = it.trim().take(1000) }
            chatType?.let { updates["chatType"] = it }
            withTimeout(WRITE_TIMEOUT_MS) { ref.update(updates).await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update chat settings")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update chat settings")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update chat settings", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) {
                ref.update(
                    mapOf(
                        "disabledWorldbookEntryIds" to disabledEntryIds.distinct().take(100),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update lore toggles")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update lore toggles")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update lore toggles", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) {
                ref.update(
                    mapOf(
                        "activePersistentWorldbookEntryIds" to activeEntryIds.distinct().take(MAX_WORLDBOOK_ENTRIES),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update active lore")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update active lore")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update active lore", e), e))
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
        explicitMessageId: String? = null,
    ): Result<String> {
        var path = "users/unknown/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val cleanContent = content.trim().take(12_000)
            require(cleanContent.isNotEmpty()) { "Message cannot be empty." }
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            val msgsCol = chatRef.collection("messages")
            val msgRef = if (!explicitMessageId.isNullOrBlank()) msgsCol.document(explicitMessageId) else msgsCol.document()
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

            // Commit message + chat metadata together; keep user message counter decoupled so
            // profile rules or delays never block sending or receiving messages.
            val batch = db.batch()
            batch.set(msgRef, msgPayload)
            batch.update(chatRef, chatUpdate)
            val commitTask = batch.commit()
            try {
                withTimeout(15_000L) { commitTask.await() }
                // Best-effort profile counter increment (non-blocking for chat flow)
                db.collection("users").document(uid).update(
                    mapOf(
                        "totalMessages" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } catch (_: TimeoutCancellationException) {
                // Local persistence already accepted the batch; allow reply generation to continue
            }

            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("send message")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(Exception(formatWriteErrorMessage("send message", e), e))
        }
    }

    suspend fun deleteMessage(chatId: String, messageId: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            val msgRef = chatRef.collection("messages").document(messageId)
            path = msgRef.path

            val allDocs = withTimeout(READ_TIMEOUT_MS) {
                chatRef.collection("messages")
                    .orderBy("createdAt", Query.Direction.ASCENDING)
                    .get().await().documents
            }
            val remaining = allDocs.filterNot { it.id == messageId }
            val lastDoc = remaining.lastOrNull()
            val preview = lastDoc?.getString("content")?.replace("\n", " ")?.take(280)
                ?: "Ready to continue."
            val lastSpeaker = lastDoc?.getString("senderName").orEmpty().take(80)

            val batch = db.batch()
            batch.delete(msgRef)
            batch.update(
                chatRef,
                mapOf(
                    "lastMessagePreview" to preview,
                    "lastSpeakerName" to lastSpeaker,
                    "messageCount" to remaining.size.toLong(),
                    "hasUserMessage" to remaining.any { hasActiveMessageDoc(it) },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            withTimeout(WRITE_TIMEOUT_MS) { batch.commit().await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("delete message")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("delete message")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("delete message", e), e))
        }
    }

    suspend fun clearChatMessages(chatId: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            val msgs = withTimeout(READ_TIMEOUT_MS) { chatRef.collection("messages").get().await() }
            deleteDocRefsInBatches(msgs.documents.map { it.reference })
            withTimeout(WRITE_TIMEOUT_MS) {
                chatRef.update(
                    mapOf(
                        "lastMessagePreview" to "Story cleared — ready to start fresh.",
                        "messageCount" to 0L,
                        "hasUserMessage" to false,
                        "activePersistentWorldbookEntryIds" to emptyList<String>(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("clear messages")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("clear messages")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("clear messages", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) { ref.update(updates).await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update chat")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update chat")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update chat", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) { ref.update(updates).await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update group members")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update group members")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update group members", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) {
                ref.update(
                    mapOf(
                        "userMuted" to muted,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update mute setting")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update mute setting")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update mute setting", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) {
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
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update message")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update message")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update message", e), e))
        }
    }

    suspend fun rewindFromMessage(chatId: String, messageId: String): Result<Int> {
        var path = "users/unknown/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            path = chatRef.path
            val allDocs = withTimeout(READ_TIMEOUT_MS) {
                chatRef.collection("messages")
                    .orderBy("createdAt", Query.Direction.ASCENDING)
                    .get().await().documents
            }
            val cutIdx = allDocs.indexOfFirst { it.id == messageId }
            if (cutIdx == -1) return Result.success(0)

            val toDelete = allDocs.subList(cutIdx + 1, allDocs.size)
            val remaining = allDocs.subList(0, cutIdx + 1)
            val lastDoc = remaining.lastOrNull()
            val preview = lastDoc?.getString("content")?.replace("\n", " ")?.take(280)
                ?: "Rewound — ready to continue."
            val lastSpeaker = lastDoc?.getString("senderName").orEmpty().take(80)
            val chatUpdates = mapOf(
                "lastMessagePreview" to preview,
                "lastSpeakerName" to lastSpeaker,
                "messageCount" to remaining.size.toLong(),
                "hasUserMessage" to remaining.any { hasActiveMessageDoc(it) },
                "lastSummarizedCount" to 0L,
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            // Commit deletions atomically in batches (one Firestore snapshot per chunk instead of per message)
            if (toDelete.isEmpty()) {
                withTimeout(WRITE_TIMEOUT_MS) { chatRef.update(chatUpdates).await() }
            } else {
                val chunks = toDelete.chunked(300)
                chunks.forEachIndexed { idx, chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    if (idx == chunks.lastIndex) {
                        batch.update(chatRef, chatUpdates)
                    }
                    withTimeout(BATCH_TIMEOUT_MS) { batch.commit().await() }
                }
            }
            Result.success(toDelete.size)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("rewind conversation")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("rewind conversation")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("rewind conversation", e), e))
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

            val srcMsgs = withTimeout(READ_TIMEOUT_MS) {
                srcRef.collection("messages")
                    .orderBy("createdAt", Query.Direction.ASCENDING)
                    .get().await().documents
            }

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
                "memoryDepth" to source.memoryDepth.coerceIn(4L, 150L),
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
            withTimeout(WRITE_TIMEOUT_MS) { newRef.set(payload).await() }

            if (srcMsgs.isNotEmpty()) {
                val newMsgsCol = newRef.collection("messages")
                val copyItems = srcMsgs.map { doc ->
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
                        "createdAt" to (doc.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    doc.getString("whisperTargetId")?.let { data["whisperTargetId"] = it.take(128) }
                    doc.getString("whisperTargetName")?.let { data["whisperTargetName"] = it.take(80) }
                    val vars = (doc.get("variants") as? List<*>)?.filterIsInstance<String>()?.take(5)
                    if (!vars.isNullOrEmpty()) {
                        data["variants"] = vars
                        data["activeVariantIdx"] = ((doc.getLong("activeVariantIdx") ?: 0L).toInt()).coerceIn(0, 4)
                    }
                    newMsgsCol.document() to data
                }
                commitDocsInBatches(copyItems)
            }
            Result.success(newRef.id)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("duplicate chat")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("duplicate chat")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(Exception(formatWriteErrorMessage("duplicate chat", e), e))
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

            val srcMsgs = withTimeout(READ_TIMEOUT_MS) {
                srcRef.collection("messages")
                    .orderBy("createdAt", Query.Direction.ASCENDING)
                    .get().await().documents
            }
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
                "memoryDepth" to source.memoryDepth.coerceIn(4L, 150L),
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
            withTimeout(WRITE_TIMEOUT_MS) { newRef.set(payload).await() }

            if (sliced.isNotEmpty()) {
                val newMsgsCol = newRef.collection("messages")
                val forkItems = sliced.map { doc ->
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
                        "createdAt" to (doc.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    doc.getString("whisperTargetId")?.let { data["whisperTargetId"] = it.take(128) }
                    doc.getString("whisperTargetName")?.let { data["whisperTargetName"] = it.take(80) }
                    val vars = (doc.get("variants") as? List<*>)?.filterIsInstance<String>()?.take(5)
                    if (!vars.isNullOrEmpty()) {
                        data["variants"] = vars
                        data["activeVariantIdx"] = ((doc.getLong("activeVariantIdx") ?: 0L).toInt()).coerceIn(0, 4)
                    }
                    newMsgsCol.document() to data
                }
                commitDocsInBatches(forkItems)
            }
            Result.success(newRef.id)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("create branch")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("create branch")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(Exception(formatWriteErrorMessage("create branch", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) {
                ref.update(
                    mapOf(
                        "sceneLocation" to location.trim().take(120),
                        "sceneTime" to time.trim().take(80),
                        "sceneMood" to mood.trim().take(80),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update scene card")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update scene card")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update scene card", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) { ref.update(updates).await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update story memory")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update story memory")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update story memory", e), e))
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
            withTimeout(WRITE_TIMEOUT_MS) { ref.update(updates).await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("update group dynamics")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("update group dynamics")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("update group dynamics", e), e))
        }
    }

    suspend fun deleteChat(chatId: String): Result<List<String>> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val chatsCol = db.collection("users").document(uid).collection("chats")
            val toDelete = linkedSetOf(chatId)
            val childBranches = withTimeout(READ_TIMEOUT_MS) {
                chatsCol.whereEqualTo("parentChatId", chatId).get().await()
            }
            childBranches.documents.forEach { toDelete.add(it.id) }
            deleteChatsAndMessages(chatsCol, toDelete)
            Result.success(toDelete.toList())
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("delete chat")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("delete chat")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("delete chat", e), e))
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
                val count = withTimeout(READ_TIMEOUT_MS) { col.get().await().size().coerceAtMost(50) }
                withTimeout(WRITE_TIMEOUT_MS) {
                    docRef.set(
                        mapOf(
                            "name" to cleanName,
                            "colorHex" to safeColor,
                            "sortOrder" to count.toLong(),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            } else {
                withTimeout(WRITE_TIMEOUT_MS) {
                    docRef.update(
                        mapOf(
                            "name" to cleanName,
                            "colorHex" to safeColor,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }
            Result.success(docRef.id)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("save folder")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("save folder")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(formatWriteErrorMessage("save folder", e), e))
        }
    }

    suspend fun deleteFolder(folderId: String): Result<Unit> {
        var path = "users/unknown/folders/$folderId"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            val folderRef = userRef.collection("folders").document(folderId)
            path = folderRef.path
            val chatsInFolder = withTimeout(READ_TIMEOUT_MS) {
                userRef.collection("chats").whereEqualTo("folderId", folderId).get().await()
            }
            val batch = db.batch()
            chatsInFolder.documents.forEach {
                batch.update(
                    it.reference,
                    mapOf(
                        "folderId" to FieldValue.delete(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.delete(folderRef)
            withTimeout(WRITE_TIMEOUT_MS) { batch.commit().await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("delete folder")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("delete folder")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("delete folder", e), e))
        }
    }

    suspend fun assignChatFolder(chatId: String, folderId: String?): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            withTimeout(WRITE_TIMEOUT_MS) {
                ref.update(
                    mapOf(
                        "folderId" to (folderId ?: FieldValue.delete()),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("move chat to folder")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("move chat to folder")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("move chat to folder", e), e))
        }
    }

    // --- AI STUDIO SESSIONS (AUTO-SAVED) ---

    private fun computeStudioPayloadHash(
        uid: String,
        safeId: String,
        botId: String?,
        safeTitle: String,
        customTitle: Boolean,
        draftJson: String,
        turnsJson: String,
    ): Int = listOf(
        uid,
        safeId,
        botId.orEmpty(),
        safeTitle,
        customTitle.toString(),
        draftJson,
        turnsJson,
    ).hashCode()

    fun observeStudioSessions(): Flow<List<StudioSession>> = flow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/studioSessions"
        val query = db.collection("users").document(uid)
            .collection("studioSessions")
            .orderBy("updatedAtMs", Query.Direction.DESCENDING)
            .limit(20)
        emitAll(
            query.snapshots().map { snap ->
                snap.documents.forEach { knownStudioSessionIds.add(it.id) }
                withContext(Dispatchers.Default) {
                    snap.documents.mapNotNull { doc ->
                        runCatching {
                            val key = doc.getString("key")?.takeIf { it.isNotBlank() } ?: doc.id
                            val botId = doc.getString("botId")?.takeIf { it.isNotBlank() }
                            val title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: "New conversation"
                            val customTitle = doc.getBoolean("customTitle") ?: false
                            val draft = StudioSessionCodec.decodeDraft(doc.getString("draftJson").orEmpty())
                            val turns = StudioSessionCodec.decodeTurns(doc.getString("turnsJson").orEmpty())
                            val updatedAtMs = doc.getLong("updatedAtMs") ?: 0L
                            val safeId = StudioSessionCodec.sanitizeSessionKey(key)
                            studioSyncedPayloadHashes[safeId] = computeStudioPayloadHash(
                                uid = uid,
                                safeId = safeId,
                                botId = botId,
                                safeTitle = title.trim().ifBlank { "New conversation" }.take(120),
                                customTitle = customTitle,
                                draftJson = StudioSessionCodec.encodeDraft(draft),
                                turnsJson = StudioSessionCodec.encodeTurns(turns),
                            )
                            StudioSession(
                                key = key,
                                botId = botId,
                                title = title,
                                customTitle = customTitle,
                                draft = draft,
                                turns = turns,
                                updatedAtMs = updatedAtMs,
                            )
                        }.getOrNull()
                    }
                }
            }.logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun saveStudioSession(session: StudioSession): Result<Unit> = studioSaveMutex.withLock {
        val safeId = StudioSessionCodec.sanitizeSessionKey(session.key)
        var path = "users/unknown/studioSessions/$safeId"
        return@withLock try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("studioSessions").document(safeId)
            path = ref.path
            val safeTitle = session.title.trim().ifBlank { "New conversation" }.take(120)
            val (draftJson, turnsJson) = withContext(Dispatchers.Default) {
                StudioSessionCodec.encodeDraft(session.draft) to StudioSessionCodec.encodeTurns(session.turns)
            }
            val payloadHash = computeStudioPayloadHash(
                uid = uid,
                safeId = safeId,
                botId = session.botId,
                safeTitle = safeTitle,
                customTitle = session.customTitle,
                draftJson = draftJson,
                turnsJson = turnsJson,
            )
            if (studioSyncedPayloadHashes[safeId] == payloadHash) {
                return@withLock Result.success(Unit)
            }
            val safeUpdatedMs = session.updatedAtMs.coerceAtLeast(0L)
            val createPayload = mutableMapOf<String, Any>(
                "key" to safeId,
                "title" to safeTitle,
                "customTitle" to session.customTitle,
                "draftJson" to draftJson,
                "turnsJson" to turnsJson,
                "updatedAtMs" to safeUpdatedMs,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).apply {
                session.botId?.takeIf { it.isNotBlank() }?.let { put("botId", it.take(128)) }
            }
            val updatePayload = mutableMapOf<String, Any>(
                "key" to safeId,
                "title" to safeTitle,
                "customTitle" to session.customTitle,
                "draftJson" to draftJson,
                "turnsJson" to turnsJson,
                "updatedAtMs" to safeUpdatedMs,
                "updatedAt" to FieldValue.serverTimestamp(),
                "botId" to (session.botId?.takeIf { it.isNotBlank() }?.take(128) ?: FieldValue.delete()),
            )

            withTimeout(WRITE_TIMEOUT_MS) {
                if (safeId in knownStudioSessionIds) {
                    try {
                        ref.update(updatePayload).await()
                    } catch (e: FirebaseFirestoreException) {
                        if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                            ref.set(createPayload).await()
                        } else {
                            throw e
                        }
                    }
                } else {
                    val existingSnap = ref.get().await()
                    if (!existingSnap.exists()) {
                        ref.set(createPayload).await()
                    } else {
                        val remoteUpdatedMs = existingSnap.getLong("updatedAtMs") ?: 0L
                        val remoteMatches = existingSnap.getString("draftJson").orEmpty() == draftJson &&
                            existingSnap.getString("turnsJson").orEmpty() == turnsJson &&
                            existingSnap.getString("title").orEmpty() == safeTitle &&
                            (existingSnap.getBoolean("customTitle") ?: false) == session.customTitle &&
                            existingSnap.getString("botId").orEmpty() == session.botId.orEmpty()
                        if (remoteMatches || remoteUpdatedMs > safeUpdatedMs) {
                            knownStudioSessionIds.add(safeId)
                            studioSyncedPayloadHashes[safeId] = payloadHash
                            return@withTimeout
                        }
                        ref.update(updatePayload).await()
                    }
                }
            }
            knownStudioSessionIds.add(safeId)
            studioSyncedPayloadHashes[safeId] = payloadHash
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("auto-save studio session")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("auto-save studio session")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(formatWriteErrorMessage("auto-save studio session", e), e))
        }
    }

    suspend fun renameStudioSession(sessionKey: String, newTitle: String): Result<Unit> = studioSaveMutex.withLock {
        val safeId = StudioSessionCodec.sanitizeSessionKey(sessionKey)
        var path = "users/unknown/studioSessions/$safeId"
        return@withLock try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("studioSessions").document(safeId)
            path = ref.path
            val safeTitle = newTitle.trim().ifBlank { "New conversation" }.take(120)
            withTimeout(WRITE_TIMEOUT_MS) {
                ref.update(
                    mapOf(
                        "title" to safeTitle,
                        "customTitle" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("rename studio session")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("rename studio session")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("rename studio session", e), e))
        }
    }

    suspend fun deleteStudioSession(sessionKey: String): Result<Unit> = studioSaveMutex.withLock {
        val safeId = StudioSessionCodec.sanitizeSessionKey(sessionKey)
        var path = "users/unknown/studioSessions/$safeId"
        return@withLock try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("studioSessions").document(safeId)
            path = ref.path
            studioSyncedPayloadHashes.remove(safeId)
            knownStudioSessionIds.remove(safeId)
            withTimeout(WRITE_TIMEOUT_MS) { ref.delete().await() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("delete studio session")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("delete studio session")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("delete studio session", e), e))
        }
    }

    suspend fun updateBranchMetadata(chatId: String, newLabel: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("chats").document(chatId)
            path = ref.path
            val cleanLabel = newLabel.trim().ifBlank { "Branch" }.take(80)
            withTimeout(WRITE_TIMEOUT_MS) {
                ref.update(
                    mapOf(
                        "branchLabel" to cleanLabel,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("rename branch")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("rename branch")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(formatWriteErrorMessage("rename branch", e), e))
        }
    }

    suspend fun deleteChatBranch(chatId: String): Result<Unit> {
        var path = "users/unknown/chats/$chatId"
        return try {
            val uid = requireUserId()
            val chatsCol = db.collection("users").document(uid).collection("chats")
            val chatRef = chatsCol.document(chatId)
            path = chatRef.path
            deleteChatsAndMessages(chatsCol, listOf(chatId))
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            timeoutFailure("delete branch")
        } catch (e: CancellationException) {
            rethrowIfRealCancellation(e)
            timeoutFailure("delete branch")
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(Exception(formatWriteErrorMessage("delete branch", e), e))
        }
    }
}
