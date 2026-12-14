package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.PresenceStatus
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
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
import kotlin.math.abs

class ProfileRepository(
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

    suspend fun ensureUserProfileInitialized(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        if (uid.isBlank()) return Result.failure(IllegalStateException("Missing user UID"))
        return try {
            // 1. Store owner-isolated private PII (email) under users/{uid}/private/info
            val privateRef = db.collection("users").document(uid)
                .collection("private").document("info")
            val privatePayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            user.email?.takeIf { it.isNotBlank() && it.length <= 200 }?.let {
                privatePayload["email"] = it
            }
            privateRef.set(privatePayload).await()

            // 2. Create public social profile under profiles/{uid} if absent
            val profileRef = db.collection("profiles").document(uid)
            val existing = profileRef.get().await()
            if (!existing.exists()) {
                val rawName = user.displayName?.trim()?.take(50)?.takeIf { it.isNotBlank() }
                    ?: "Pulse Member"
                val sanitizedBase = rawName.lowercase()
                    .replace(Regex("[^a-z0-9_]"), "_")
                    .replace(Regex("_+"), "_")
                    .trim('_')
                    .take(20)
                val uidSuffix = uid.lowercase().replace(Regex("[^a-z0-9]"), "").take(4).ifBlank { "01" }
                val handle = (if (sanitizedBase.length >= 3) "${sanitizedBase}_$uidSuffix" else "pulse_$uidSuffix")
                    .take(30)
                val colorIndex = abs(uid.hashCode()) % 8

                val profilePayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "handle" to handle,
                    "displayName" to rawName,
                    "bio" to "New on Pulse. Say hi in live chat!",
                    "statusText" to "Available",
                    "avatarColorIndex" to colorIndex,
                    "presenceStatus" to PresenceStatus.ONLINE.raw,
                    "discoverable" to true,
                    "followersCount" to 0L,
                    "followingCount" to 0L,
                    "postsCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                user.photoUrl?.toString()?.takeIf { it.isNotBlank() && it.length <= 500 }?.let {
                    profilePayload["avatarUrl"] = it
                }
                profileRef.set(profilePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "profiles/$uid")
            Result.failure(e)
        }
    }

    fun observeProfile(targetUserId: String): Flow<UserProfile?> = flow {
        require(targetUserId.isNotBlank()) { "Target userId must not be blank" }
        val uid = requireUserId()
        val path = "profiles/$targetUserId"
        emitAll(
            db.collection("profiles").document(targetUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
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

    fun observeDiscoverableProfiles(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        val path = "profiles"
        emitAll(
            db.collection("profiles")
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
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

    fun observeMyFollowingIds(): Flow<Set<String>> = flow {
        val uid = requireUserId()
        val path = "follows"
        emitAll(
            db.collection("follows")
                .whereEqualTo("followerId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { it.getString("targetId") }.toSet()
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

    suspend fun updateMyProfile(
        displayName: String,
        handle: String,
        bio: String,
        statusText: String,
        location: String,
        contactPhone: String,
        facebookUrl: String,
        instagramUrl: String,
        youtubeUrl: String,
        tiktokUrl: String,
        websiteUrl: String,
        presenceStatus: PresenceStatus,
        avatarColorIndex: Int,
        discoverable: Boolean
    ): Result<Unit> {
        val cleanName = displayName.trim()
        val cleanHandle = handle.trim().lowercase()
        val cleanBio = bio.trim()
        val cleanStatus = statusText.trim()
        val cleanLocation = location.trim()
        val cleanPhone = contactPhone.trim()
        val cleanFacebook = facebookUrl.trim()
        val cleanInstagram = instagramUrl.trim()
        val cleanYoutube = youtubeUrl.trim()
        val cleanTiktok = tiktokUrl.trim()
        val cleanWebsite = websiteUrl.trim()

        if (cleanName.isEmpty() || cleanName.length > 50) {
            return Result.failure(IllegalArgumentException("Display name must be 1 to 50 characters."))
        }
        if (!cleanHandle.matches(Regex("^[a-z0-9_]{2,30}$"))) {
            return Result.failure(IllegalArgumentException("Handle must be 2–30 lowercase letters, numbers, or underscores."))
        }
        if (cleanBio.length > 240) {
            return Result.failure(IllegalArgumentException("Bio must be 240 characters or fewer."))
        }
        if (cleanStatus.length > 60) {
            return Result.failure(IllegalArgumentException("Status must be 60 characters or fewer."))
        }
        if (cleanLocation.length > 60) {
            return Result.failure(IllegalArgumentException("Location must be 60 characters or fewer."))
        }
        if (cleanPhone.length > 30) {
            return Result.failure(IllegalArgumentException("Phone number must be 30 characters or fewer."))
        }
        if (listOf(cleanFacebook, cleanInstagram, cleanYoutube, cleanTiktok, cleanWebsite).any { it.length > 250 }) {
            return Result.failure(IllegalArgumentException("Social links must be 250 characters or fewer."))
        }

        var path = "profiles"
        return try {
            val uid = requireUserId()
            path = "profiles/$uid"
            val updates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "handle" to cleanHandle,
                "bio" to cleanBio,
                "statusText" to cleanStatus,
                "location" to cleanLocation,
                "contactPhone" to cleanPhone,
                "facebookUrl" to cleanFacebook,
                "instagramUrl" to cleanInstagram,
                "youtubeUrl" to cleanYoutube,
                "tiktokUrl" to cleanTiktok,
                "websiteUrl" to cleanWebsite,
                "avatarColorIndex" to avatarColorIndex.coerceIn(0, 7),
                "presenceStatus" to presenceStatus.raw,
                "discoverable" to discoverable,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("profiles").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePresence(presenceStatus: PresenceStatus, statusText: String): Result<Unit> {
        val cleanStatus = statusText.trim().take(60)
        var path = "profiles"
        return try {
            val uid = requireUserId()
            path = "profiles/$uid"
            db.collection("profiles").document(uid).update(
                mapOf(
                    "presenceStatus" to presenceStatus.raw,
                    "statusText" to cleanStatus,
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

    suspend fun toggleFollow(targetUserId: String, currentlyFollowing: Boolean): Result<Unit> {
        var path = "follows"
        return try {
            val uid = requireUserId()
            require(targetUserId.isNotBlank() && targetUserId != uid) { "Invalid target user" }
            val followId = "${uid}_$targetUserId"
            path = "follows/$followId"

            val followRef = db.collection("follows").document(followId)
            val targetRef = db.collection("profiles").document(targetUserId)
            val selfRef = db.collection("profiles").document(uid)

            val followSnap = followRef.get().await()
            val targetSnap = targetRef.get().await()
            val selfSnap = selfRef.get().await()

            val currentFollowers = targetSnap.getLong("followersCount") ?: 0L
            val currentFollowing = selfSnap.getLong("followingCount") ?: 0L

            val batch = db.batch()
            if (followSnap.exists() || currentlyFollowing) {
                if (followSnap.exists()) {
                    batch.delete(followRef)
                    batch.update(
                        targetRef,
                        mapOf(
                            "followersCount" to (currentFollowers - 1L).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    batch.update(
                        selfRef,
                        mapOf(
                            "followingCount" to (currentFollowing - 1L).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            } else {
                batch.set(
                    followRef,
                    mapOf(
                        "followerId" to uid,
                        "targetId" to targetUserId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    targetRef,
                    mapOf(
                        "followersCount" to currentFollowers + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    selfRef,
                    mapOf(
                        "followingCount" to currentFollowing + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
