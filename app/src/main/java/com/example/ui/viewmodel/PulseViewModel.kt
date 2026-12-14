package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.ChatRepository
import com.example.data.firebase.FeedRepository
import com.example.data.firebase.ProfileRepository
import com.example.data.firebase.unwrapFirestoreError
import com.example.data.model.ChatMessage
import com.example.data.model.ChatThread
import com.example.data.model.PostComment
import com.example.data.model.PresenceStatus
import com.example.data.model.SocialPost
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PulseViewModel(
    private val profileRepository: ProfileRepository,
    private val feedRepository: FeedRepository,
    private val chatRepository: ChatRepository,
    val currentUserId: String
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _inspectedUserId = MutableStateFlow<String?>(null)
    private val _activeChatKey = MutableStateFlow<Pair<String, String>?>(null)
    private val _activeCommentsPostId = MutableStateFlow<String?>(null)

    init {
        val currentUser = Firebase.auth.currentUser
        if (currentUser != null && currentUser.uid == currentUserId) {
            viewModelScope.launch {
                val result = profileRepository.ensureUserProfileInitialized(currentUser)
                result.onFailure { err ->
                    Log.w(TAG, "Profile initialization warning", err)
                    _events.tryEmit(err.localizedMessage ?: "Could not initialize profile")
                }
            }
        }
    }

    val myProfile: StateFlow<UiState<UserProfile?>> =
        profileRepository.observeProfile(currentUserId)
            .asUiState("Failed to load profile")

    val discoverableProfiles: StateFlow<UiState<List<UserProfile>>> =
        profileRepository.observeDiscoverableProfiles()
            .asUiState("Failed to load community directory")

    val followingIds: StateFlow<Set<String>> =
        profileRepository.observeMyFollowingIds()
            .catch { err ->
                val root = unwrapFirestoreError(err)
                Log.w(TAG, "Failed to observe following IDs", root)
                emit(emptySet())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val publicFeed: StateFlow<UiState<List<SocialPost>>> =
        feedRepository.observePublicFeed()
            .asUiState("Failed to load community feed")

    val myPosts: StateFlow<UiState<List<SocialPost>>> =
        feedRepository.observeUserPosts(currentUserId)
            .asUiState("Failed to load your posts")

    val likedPostIds: StateFlow<Set<String>> =
        feedRepository.observeMyLikedPostIds()
            .catch { err ->
                val root = unwrapFirestoreError(err)
                Log.w(TAG, "Failed to observe liked posts", root)
                emit(emptySet())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val myChats: StateFlow<UiState<List<ChatThread>>> =
        chatRepository.observeMyChats()
            .asUiState("Failed to load your chats")

    val communityRooms: StateFlow<UiState<List<ChatThread>>> =
        chatRepository.observeCommunityRooms()
            .asUiState("Failed to load community rooms")

    val inspectedProfile: StateFlow<UiState<UserProfile?>> =
        _inspectedUserId.flatMapLatest { targetId ->
            if (targetId.isNullOrBlank()) flowOf(null)
            else profileRepository.observeProfile(targetId)
        }.asUiState("Failed to load user profile")

    val inspectedUserPosts: StateFlow<UiState<List<SocialPost>>> =
        _inspectedUserId.flatMapLatest { targetId ->
            if (targetId.isNullOrBlank()) flowOf(emptyList())
            else feedRepository.observeUserPosts(targetId)
        }.asUiState("Failed to load user posts")

    val activeChatThread: StateFlow<ChatThread?> =
        _activeChatKey.flatMapLatest { key ->
            if (key == null) flowOf(null)
            else chatRepository.observeChatThread(key.first)
        }.catch { err ->
            val root = unwrapFirestoreError(err)
            Log.w(TAG, "Failed to observe active chat thread", root)
            emit(null)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val activeChatMessages: StateFlow<UiState<List<ChatMessage>>> =
        _activeChatKey.flatMapLatest { key ->
            if (key == null) flowOf(emptyList())
            else chatRepository.observeMessages(key.first, key.second)
        }.asUiState("Failed to load messages")

    val activePostComments: StateFlow<UiState<List<PostComment>>> =
        _activeCommentsPostId.flatMapLatest { postId ->
            if (postId.isNullOrBlank()) flowOf(emptyList())
            else feedRepository.observeComments(postId)
        }.asUiState("Failed to load comments")

    fun setInspectedUser(userId: String?) {
        _inspectedUserId.value = userId
    }

    fun setActiveChat(chat: ChatThread?) {
        _activeChatKey.value = chat?.let { it.id to it.chatType }
    }

    fun setActiveCommentsPost(postId: String?) {
        _activeCommentsPostId.value = postId
    }

    fun updateProfile(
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
        discoverable: Boolean,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = profileRepository.updateMyProfile(
                displayName = displayName,
                handle = handle,
                bio = bio,
                statusText = statusText,
                location = location,
                contactPhone = contactPhone,
                facebookUrl = facebookUrl,
                instagramUrl = instagramUrl,
                youtubeUrl = youtubeUrl,
                tiktokUrl = tiktokUrl,
                websiteUrl = websiteUrl,
                presenceStatus = presenceStatus,
                avatarColorIndex = avatarColorIndex,
                discoverable = discoverable
            )
            _isBusy.value = false
            result.fold(
                onSuccess = {
                    _events.tryEmit("Profile updated")
                    onSuccess()
                },
                onFailure = { err ->
                    _events.tryEmit(err.localizedMessage ?: "Failed to update profile")
                }
            )
        }
    }

    fun updatePresence(status: PresenceStatus, statusText: String) {
        viewModelScope.launch {
            val result = profileRepository.updatePresence(status, statusText)
            result.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Failed to update presence")
            }
        }
    }

    fun toggleFollow(targetUserId: String, currentlyFollowing: Boolean) {
        viewModelScope.launch {
            val result = profileRepository.toggleFollow(targetUserId, currentlyFollowing)
            result.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Could not update follow status")
            }
        }
    }

    fun createPost(
        content: String,
        moodTag: String,
        accentStyle: Int,
        mediaType: String = "none",
        mediaUrl: String? = null,
        mediaThumbnail: String? = null,
        videoDurationSec: Long = 0L,
        onSuccess: () -> Unit
    ) {
        val profile = (myProfile.value as? UiState.Success)?.data ?: run {
            _events.tryEmit("Profile is still loading. Please wait a moment.")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = feedRepository.createPost(
                authorProfile = profile,
                content = content,
                moodTag = moodTag,
                accentStyle = accentStyle,
                mediaType = mediaType,
                mediaUrl = mediaUrl,
                mediaThumbnail = mediaThumbnail,
                videoDurationSec = videoDurationSec
            )
            _isBusy.value = false
            result.fold(
                onSuccess = {
                    _events.tryEmit("Post published")
                    onSuccess()
                },
                onFailure = { err ->
                    _events.tryEmit(err.localizedMessage ?: "Could not publish post")
                }
            )
        }
    }

    fun deletePost(postId: String) {
        viewModelScope.launch {
            val result = feedRepository.deletePost(postId)
            result.fold(
                onSuccess = { _events.tryEmit("Post deleted") },
                onFailure = { err -> _events.tryEmit(err.localizedMessage ?: "Failed to delete post") }
            )
        }
    }

    fun toggleLike(postId: String, currentlyLiked: Boolean) {
        viewModelScope.launch {
            val result = feedRepository.toggleLike(postId, currentlyLiked)
            result.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Failed to update like")
            }
        }
    }

    fun addComment(post: SocialPost, text: String, onSuccess: () -> Unit) {
        val profile = (myProfile.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            val result = feedRepository.addComment(post, profile, text)
            result.fold(
                onSuccess = { onSuccess() },
                onFailure = { err -> _events.tryEmit(err.localizedMessage ?: "Failed to send comment") }
            )
        }
    }

    fun openDirectChat(partnerProfile: UserProfile, onOpened: (ChatThread) -> Unit) {
        val profile = (myProfile.value as? UiState.Success)?.data ?: run {
            _events.tryEmit("Loading your profile...")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = chatRepository.openOrCreateDirectChat(profile, partnerProfile)
            _isBusy.value = false
            result.fold(
                onSuccess = { chat ->
                    setActiveChat(chat)
                    onOpened(chat)
                },
                onFailure = { err ->
                    _events.tryEmit(err.localizedMessage ?: "Could not open chat")
                }
            )
        }
    }

    fun createCommunityRoom(title: String, topic: String, onCreated: (ChatThread) -> Unit) {
        val profile = (myProfile.value as? UiState.Success)?.data ?: run {
            _events.tryEmit("Loading your profile...")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = chatRepository.createCommunityRoom(profile, title, topic)
            _isBusy.value = false
            result.fold(
                onSuccess = { room ->
                    setActiveChat(room)
                    onCreated(room)
                },
                onFailure = { err ->
                    _events.tryEmit(err.localizedMessage ?: "Could not create room")
                }
            )
        }
    }

    fun joinRoom(chat: ChatThread) {
        val profile = (myProfile.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            val result = chatRepository.joinRoom(chat, profile)
            result.fold(
                onSuccess = { _events.tryEmit("Joined ${chat.title}") },
                onFailure = { err -> _events.tryEmit(err.localizedMessage ?: "Could not join room") }
            )
        }
    }

    fun sendMessage(
        chat: ChatThread,
        text: String,
        replyToText: String?,
        onSent: () -> Unit
    ) {
        val profile = (myProfile.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            val result = chatRepository.sendMessage(chat, profile, text, replyToText)
            result.fold(
                onSuccess = { onSent() },
                onFailure = { err -> _events.tryEmit(err.localizedMessage ?: "Failed to send message") }
            )
        }
    }

    fun deleteMessage(chatId: String, messageId: String) {
        viewModelScope.launch {
            val result = chatRepository.deleteMessage(chatId, messageId)
            result.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "Could not delete message")
            }
        }
    }

    private fun <T> Flow<T>.asUiState(fallbackError: String): StateFlow<UiState<T>> {
        return this
            .map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val rootError = unwrapFirestoreError(error)
                Log.w(TAG, fallbackError, rootError)
                emit(UiState.Error(rootError.localizedMessage ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )
    }

    private companion object {
        const val TAG = "PulseVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
