package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.ChatThread
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ChatRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeMyChats(): Flow<List<ChatThread>> = flow {
        val uid = requireUserId()
        val path = "chats"
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatThread::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.lastMessageAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCommunityRooms(): Flow<List<ChatThread>> = flow {
        val uid = requireUserId()
        val path = "chats"
        emitAll(
            db.collection("chats")
                .whereEqualTo("chatType", "room")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatThread::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.lastMessageAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeChatThread(chatId: String): Flow<ChatThread?> = flow {
        val uid = requireUserId()
        require(chatId.isNotBlank()) { "chatId must not be blank" }
        val path = "chats/$chatId"
        emitAll(
            db.collection("chats").document(chatId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        ChatThread::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(chatId: String, chatType: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        require(chatId.isNotBlank()) { "chatId must not be blank" }
        val path = "chats/$chatId/messages"
        val messagesRef = db.collection("chats").document(chatId).collection("messages")
        val query = if (chatType == "room") {
            messagesRef.whereEqualTo("chatType", "room")
        } else {
            messagesRef.whereArrayContains("memberUids", uid)
        }
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(Long.MAX_VALUE, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun openOrCreateDirectChat(
        myProfile: UserProfile,
        partnerProfile: UserProfile
    ): Result<ChatThread> {
        var path = "chats"
        return try {
            val uid = requireUserId()
            val partnerUid = partnerProfile.userId
            require(partnerUid.isNotBlank() && partnerUid != uid) { "Invalid chat partner" }

            val chatId = if (uid < partnerUid) "${uid}_$partnerUid" else "${partnerUid}_$uid"
            val chatRef = db.collection("chats").document(chatId)
            path = chatRef.path

            val existing = chatRef.get().await()
            if (existing.exists()) {
                val parsed = existing.toObject(
                    ChatThread::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: ChatThread(id = chatId, chatType = "direct", memberUids = listOf(uid, partnerUid))
                return Result.success(parsed)
            }

            val payload = mapOf(
                "chatType" to "direct",
                "title" to "",
                "memberUids" to listOf(uid, partnerUid),
                "participantNames" to mapOf(
                    uid to myProfile.displayName.ifBlank { "Pulse Member" }.take(50),
                    partnerUid to partnerProfile.displayName.ifBlank { "Pulse Member" }.take(50)
                ),
                "participantHandles" to mapOf(
                    uid to myProfile.handle.ifBlank { "pulse_member" }.take(30),
                    partnerUid to partnerProfile.handle.ifBlank { "pulse_member" }.take(30)
                ),
                "participantAvatarColors" to mapOf(
                    uid to myProfile.resolvedColorIndex().toLong(),
                    partnerUid to partnerProfile.resolvedColorIndex().toLong()
                ),
                "lastMessageText" to "",
                "lastMessageSenderId" to "",
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            chatRef.set(payload).await()

            val created = chatRef.get().await().toObject(
                ChatThread::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: ChatThread(
                id = chatId,
                chatType = "direct",
                memberUids = listOf(uid, partnerUid),
                participantNames = mapOf(
                    uid to myProfile.displayName,
                    partnerUid to partnerProfile.displayName
                ),
                participantHandles = mapOf(
                    uid to myProfile.handle,
                    partnerUid to partnerProfile.handle
                ),
                participantAvatarColors = mapOf(
                    uid to myProfile.resolvedColorIndex().toLong(),
                    partnerUid to partnerProfile.resolvedColorIndex().toLong()
                ),
                createdBy = uid
            )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createCommunityRoom(
        myProfile: UserProfile,
        title: String,
        topic: String
    ): Result<ChatThread> {
        val cleanTitle = title.trim()
        val cleanTopic = topic.trim()
        if (cleanTitle.isEmpty() || cleanTitle.length > 60) {
            return Result.failure(IllegalArgumentException("Room title must be 1 to 60 characters."))
        }
        if (cleanTopic.length > 40) {
            return Result.failure(IllegalArgumentException("Topic must be 40 characters or fewer."))
        }

        var path = "chats"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("chats").document()
            path = roomRef.path

            val payload = mutableMapOf<String, Any>(
                "chatType" to "room",
                "title" to cleanTitle,
                "memberUids" to listOf(uid),
                "participantNames" to mapOf(uid to myProfile.displayName.ifBlank { "Pulse Member" }.take(50)),
                "participantHandles" to mapOf(uid to myProfile.handle.ifBlank { "pulse_member" }.take(30)),
                "participantAvatarColors" to mapOf(uid to myProfile.resolvedColorIndex().toLong()),
                "lastMessageText" to "Room opened by ${myProfile.displayName.ifBlank { "Pulse Member" }}",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanTopic.isNotBlank()) {
                payload["topic"] = cleanTopic
            }
            roomRef.set(payload).await()

            val created = roomRef.get().await().toObject(
                ChatThread::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: ChatThread(
                id = roomRef.id,
                chatType = "room",
                title = cleanTitle,
                topic = cleanTopic.ifBlank { null },
                memberUids = listOf(uid),
                createdBy = uid
            )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoom(chat: ChatThread, myProfile: UserProfile): Result<Unit> {
        var path = "chats/${chat.id}"
        return try {
            val uid = requireUserId()
            if (chat.chatType != "room" || uid in chat.memberUids) return Result.success(Unit)
            if (chat.memberUids.size >= 50) {
                return Result.failure(IllegalStateException("Room has reached maximum capacity (50 members)."))
            }
            val chatRef = db.collection("chats").document(chat.id)
            path = chatRef.path

            val updatedMembers = (chat.memberUids + uid).distinct()
            val updatedNames = chat.participantNames + (uid to myProfile.displayName.ifBlank { "Pulse Member" }.take(50))
            val updatedHandles = chat.participantHandles + (uid to myProfile.handle.ifBlank { "pulse_member" }.take(30))
            val updatedColors = chat.participantAvatarColors + (uid to myProfile.resolvedColorIndex().toLong())

            chatRef.update(
                mapOf(
                    "memberUids" to updatedMembers,
                    "participantNames" to updatedNames,
                    "participantHandles" to updatedHandles,
                    "participantAvatarColors" to updatedColors,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun sendMessage(
        chat: ChatThread,
        senderProfile: UserProfile,
        text: String,
        replyToText: String? = null
    ): Result<Unit> {
        val cleanText = text.trim()
        if (cleanText.isEmpty() || cleanText.length > 1000) {
            return Result.failure(IllegalArgumentException("Message must be 1 to 1000 characters."))
        }
        var path = "chats/${chat.id}/messages"
        return try {
            val uid = requireUserId()
            require(chat.id.isNotBlank()) { "chatId must not be blank" }
            val chatRef = db.collection("chats").document(chat.id)
            val msgRef = chatRef.collection("messages").document()
            path = msgRef.path

            val msgPayload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "chatType" to chat.chatType.ifBlank { "direct" },
                "memberUids" to chat.memberUids.ifEmpty { listOf(uid) },
                "senderId" to uid,
                "senderName" to senderProfile.displayName.ifBlank { "Pulse Member" }.take(50),
                "senderHandle" to senderProfile.handle.ifBlank { "pulse_member" }.take(30),
                "senderAvatarColor" to senderProfile.resolvedColorIndex(),
                "text" to cleanText,
                "createdAt" to FieldValue.serverTimestamp()
            )
            replyToText?.trim()?.takeIf { it.isNotBlank() }?.let {
                msgPayload["replyToText"] = it.take(140)
            }

            val batch = db.batch()
            batch.set(msgRef, msgPayload)
            batch.update(
                chatRef,
                mapOf(
                    "lastMessageText" to cleanText.take(300),
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(chatId: String, messageId: String): Result<Unit> {
        var path = "chats/$chatId/messages/$messageId"
        return try {
            requireUserId()
            require(chatId.isNotBlank() && messageId.isNotBlank()) { "Invalid chat or message ID" }
            val msgRef = db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
            path = msgRef.path
            msgRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
