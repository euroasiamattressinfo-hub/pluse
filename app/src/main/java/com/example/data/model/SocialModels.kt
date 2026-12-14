package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PresenceStatus(val raw: String, val label: String) {
    ONLINE("online", "Online"),
    AWAY("away", "Away"),
    BUSY("busy", "Focus");

    companion object {
        fun fromRaw(value: String?): PresenceStatus {
            return entries.firstOrNull { it.raw.equals(value, ignoreCase = true) } ?: ONLINE
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val userId: String = "",
    val handle: String = "",
    val displayName: String = "",
    val bio: String = "",
    val statusText: String = "",
    val location: String? = null,
    val contactPhone: String? = null,
    val facebookUrl: String? = null,
    val instagramUrl: String? = null,
    val youtubeUrl: String? = null,
    val tiktokUrl: String? = null,
    val websiteUrl: String? = null,
    val avatarUrl: String? = null,
    val avatarColorIndex: Long = 0L,
    val presenceStatus: String = PresenceStatus.ONLINE.raw,
    val discoverable: Boolean = true,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val postsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedPresence(): PresenceStatus = PresenceStatus.fromRaw(presenceStatus)
    fun resolvedColorIndex(): Int = (avatarColorIndex.toInt()).coerceIn(0, 7)
    fun hasContactOrSocialLinks(): Boolean = listOf(
        contactPhone,
        facebookUrl,
        instagramUrl,
        youtubeUrl,
        tiktokUrl,
        websiteUrl
    ).any { !it.isNullOrBlank() }
}

@Keep
@IgnoreExtraProperties
data class FollowEdge(
    @DocumentId val id: String = "",
    val followerId: String = "",
    val targetId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SocialPost(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val authorAvatarColor: Long = 0L,
    val authorAvatarUrl: String? = null,
    val content: String = "",
    val mediaType: String = "none",
    val mediaUrl: String? = null,
    val mediaThumbnail: String? = null,
    val videoDurationSec: Long = 0L,
    val moodTag: String = "Update",
    val accentStyle: Long = 0L,
    val visibility: String = "public",
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    val lastCommentId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PostComment(
    @DocumentId val id: String = "",
    val postId: String = "",
    val postVisibility: String = "public",
    val authorId: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val authorAvatarColor: Long = 0L,
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val chatType: String = "direct",
    val title: String = "",
    val topic: String? = null,
    val memberUids: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val participantHandles: Map<String, String> = emptyMap(),
    val participantAvatarColors: Map<String, Long> = emptyMap(),
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun partnerUid(currentUid: String): String? {
        return memberUids.firstOrNull { it != currentUid }
    }

    fun displayTitle(currentUid: String): String {
        if (chatType == "room") return title.ifBlank { "Community Room" }
        val otherUid = partnerUid(currentUid) ?: return title.ifBlank { "Direct Chat" }
        return participantNames[otherUid]?.takeIf { it.isNotBlank() } ?: "Pulse Member"
    }

    fun displayHandle(currentUid: String): String {
        if (chatType == "room") return topic?.takeIf { it.isNotBlank() } ?: "Live Room"
        val otherUid = partnerUid(currentUid) ?: return ""
        val handle = participantHandles[otherUid]
        return if (!handle.isNullOrBlank()) "@$handle" else ""
    }

    fun partnerColorIndex(currentUid: String): Int {
        val otherUid = if (chatType == "room") createdBy else (partnerUid(currentUid) ?: createdBy)
        val raw = (participantAvatarColors[otherUid] as? Number)?.toInt() ?: 0
        return raw.coerceIn(0, 7)
    }
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val chatType: String = "direct",
    val memberUids: List<String> = emptyList(),
    val senderId: String = "",
    val senderName: String = "",
    val senderHandle: String = "",
    val senderAvatarColor: Long = 0L,
    val text: String = "",
    val replyToText: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)
