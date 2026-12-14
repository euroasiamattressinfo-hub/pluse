package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.PostComment
import com.example.data.model.SocialPost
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

class FeedRepository(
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

    fun observePublicFeed(): Flow<List<SocialPost>> = flow {
        val uid = requireUserId()
        val path = "posts"
        emitAll(
            db.collection("posts")
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SocialPost::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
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

    fun observeUserPosts(targetUserId: String): Flow<List<SocialPost>> = flow {
        val uid = requireUserId()
        val path = "posts"
        val query = if (targetUserId == uid) {
            db.collection("posts").whereEqualTo("authorId", targetUserId)
        } else {
            db.collection("posts")
                .whereEqualTo("authorId", targetUserId)
                .whereEqualTo("visibility", "public")
        }
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SocialPost::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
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

    fun observeMyLikedPostIds(): Flow<Set<String>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/liked_posts"
        emitAll(
            db.collection("users").document(uid).collection("liked_posts")
                .snapshots()
                .map { snapshot -> snapshot.documents.map { it.id }.toSet() }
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

    fun observeComments(postId: String): Flow<List<PostComment>> = flow {
        val uid = requireUserId()
        require(postId.isNotBlank()) { "postId must not be blank" }
        val path = "posts/$postId/comments"
        emitAll(
            db.collection("posts").document(postId).collection("comments")
                .whereEqualTo("postVisibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PostComment::class.java,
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

    suspend fun createPost(
        authorProfile: UserProfile,
        content: String,
        moodTag: String,
        accentStyle: Int,
        mediaType: String = "none",
        mediaUrl: String? = null,
        mediaThumbnail: String? = null,
        videoDurationSec: Long = 0L
    ): Result<Unit> {
        val cleanContent = content.trim()
        val cleanMood = moodTag.trim().ifBlank { "Update" }.take(30)
        val cleanMediaType = mediaType.takeIf { it in setOf("none", "image", "video") } ?: "none"
        val cleanMediaUrl = mediaUrl?.takeIf { it.isNotBlank() }
        val hasMedia = cleanMediaType in setOf("image", "video") && cleanMediaUrl != null

        if (!hasMedia && cleanContent.isEmpty()) {
            return Result.failure(IllegalArgumentException("Write a post or attach a photo/video."))
        }
        if (cleanContent.length > 1000) {
            return Result.failure(IllegalArgumentException("Post must be 1000 characters or fewer."))
        }
        if (cleanMediaUrl != null && cleanMediaUrl.length > 450_000) {
            return Result.failure(IllegalArgumentException("Attached media exceeds size limit."))
        }
        if (mediaThumbnail != null && mediaThumbnail.length > 150_000) {
            return Result.failure(IllegalArgumentException("Video thumbnail exceeds size limit."))
        }
        var path = "posts"
        return try {
            val uid = requireUserId()
            val postRef = db.collection("posts").document()
            val profileRef = db.collection("profiles").document(uid)
            path = postRef.path

            val profileSnap = profileRef.get().await()
            val currentPostsCount = profileSnap.getLong("postsCount") ?: authorProfile.postsCount

            val payload = mutableMapOf<String, Any>(
                "authorId" to uid,
                "authorName" to authorProfile.displayName.ifBlank { "Pulse Member" }.take(50),
                "authorHandle" to authorProfile.handle.ifBlank { "pulse_member" }.take(30),
                "authorAvatarColor" to authorProfile.resolvedColorIndex(),
                "content" to cleanContent,
                "moodTag" to cleanMood,
                "accentStyle" to accentStyle.coerceIn(0, 5),
                "visibility" to "public",
                "likesCount" to 0L,
                "commentsCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (hasMedia && cleanMediaUrl != null) {
                payload["mediaType"] = cleanMediaType
                payload["mediaUrl"] = cleanMediaUrl
                if (!mediaThumbnail.isNullOrBlank()) {
                    payload["mediaThumbnail"] = mediaThumbnail
                }
                if (cleanMediaType == "video" && videoDurationSec > 0L) {
                    payload["videoDurationSec"] = videoDurationSec.coerceIn(0L, 7200L)
                }
            }
            authorProfile.avatarUrl?.takeIf { it.isNotBlank() && it.length <= 500 }?.let {
                payload["authorAvatarUrl"] = it
            }

            val batch = db.batch()
            batch.set(postRef, payload)
            batch.update(
                profileRef,
                mapOf(
                    "postsCount" to currentPostsCount + 1L,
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

    suspend fun deletePost(postId: String): Result<Unit> {
        var path = "posts/$postId"
        return try {
            val uid = requireUserId()
            require(postId.isNotBlank()) { "postId must not be blank" }
            val postRef = db.collection("posts").document(postId)
            val profileRef = db.collection("profiles").document(uid)
            path = postRef.path

            val profileSnap = profileRef.get().await()
            val currentPostsCount = profileSnap.getLong("postsCount") ?: 0L

            val batch = db.batch()
            batch.delete(postRef)
            if (currentPostsCount > 0L) {
                batch.update(
                    profileRef,
                    mapOf(
                        "postsCount" to (currentPostsCount - 1L).coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleLike(postId: String, currentlyLiked: Boolean): Result<Unit> {
        var path = "posts/$postId"
        return try {
            val uid = requireUserId()
            require(postId.isNotBlank()) { "postId must not be blank" }
            val postRef = db.collection("posts").document(postId)
            val likeRef = db.collection("users").document(uid).collection("liked_posts").document(postId)
            path = postRef.path

            val postSnap = postRef.get().await()
            val likeSnap = likeRef.get().await()
            val currentLikes = postSnap.getLong("likesCount") ?: 0L

            val batch = db.batch()
            if (likeSnap.exists() || currentlyLiked) {
                if (likeSnap.exists()) {
                    batch.delete(likeRef)
                    batch.update(
                        postRef,
                        mapOf(
                            "likesCount" to (currentLikes - 1L).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            } else {
                batch.set(
                    likeRef,
                    mapOf(
                        "userId" to uid,
                        "postId" to postId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    postRef,
                    mapOf(
                        "likesCount" to currentLikes + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addComment(post: SocialPost, authorProfile: UserProfile, text: String): Result<Unit> {
        val cleanText = text.trim()
        if (cleanText.isEmpty() || cleanText.length > 500) {
            return Result.failure(IllegalArgumentException("Comment must be 1 to 500 characters."))
        }
        var path = "posts/${post.id}/comments"
        return try {
            val uid = requireUserId()
            require(post.id.isNotBlank()) { "postId must not be blank" }
            val postRef = db.collection("posts").document(post.id)
            val commentRef = postRef.collection("comments").document()
            path = commentRef.path

            val postSnap = postRef.get().await()
            val currentComments = postSnap.getLong("commentsCount") ?: post.commentsCount

            val batch = db.batch()
            batch.set(
                commentRef,
                mapOf(
                    "postId" to post.id,
                    "postVisibility" to post.visibility.ifBlank { "public" },
                    "authorId" to uid,
                    "authorName" to authorProfile.displayName.ifBlank { "Pulse Member" }.take(50),
                    "authorHandle" to authorProfile.handle.ifBlank { "pulse_member" }.take(30),
                    "authorAvatarColor" to authorProfile.resolvedColorIndex(),
                    "text" to cleanText,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                postRef,
                mapOf(
                    "commentsCount" to currentComments + 1L,
                    "lastCommentId" to commentRef.id,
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
}
