package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.signOut
import com.example.data.firebase.ChatRepository
import com.example.data.firebase.FeedRepository
import com.example.data.firebase.ProfileRepository
import com.example.data.model.SocialPost
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageManager
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.stringsForLanguage
import com.example.ui.screens.ChatListScreen
import com.example.ui.screens.ChatThreadScreen
import com.example.ui.screens.CommentsBottomSheet
import com.example.ui.screens.CreatePostDialog
import com.example.ui.screens.CreateRoomDialog
import com.example.ui.screens.EditProfileDialog
import com.example.ui.screens.FeedScreen
import com.example.ui.screens.LanguagePickerDialog
import com.example.ui.screens.PeopleScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.StartDirectChatDialog
import com.example.ui.theme.PulseTheme
import com.example.ui.viewmodel.AppDestination
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.PulseViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        LanguageManager.initAsync(applicationContext)
        setContent {
            val currentLanguage by LanguageManager.currentLanguage.collectAsStateWithLifecycle()
            val strings = remember(currentLanguage) { stringsForLanguage(currentLanguage) }
            val layoutDir = if (currentLanguage.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalStrings provides strings,
                LocalLayoutDirection provides layoutDir
            ) {
                PulseTheme {
                    AppContent(
                        currentLanguage = currentLanguage,
                        onLanguageSelected = { lang ->
                            LanguageManager.setLanguage(this@MainActivity, lang)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AppContent(
    currentLanguage: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit
) {
    val context = LocalContext.current
    var authInstance by remember { mutableStateOf<FirebaseAuth?>(null) }
    var currentUser by remember { mutableStateOf<FirebaseUser?>(null) }
    var firebaseConfigMissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val initialized = withContext(Dispatchers.IO) {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        }
        if (!initialized) {
            firebaseConfigMissing = true
            return@LaunchedEffect
        }
        val auth = withContext(Dispatchers.IO) { Firebase.auth }
        currentUser = auth.currentUser
        authInstance = auth
    }

    if (firebaseConfigMissing) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 2.dp
            ) {
                Text(
                    text = "Firebase configuration (google-services.json) is missing from this build. Add app/google-services.json in GitHub or configure GOOGLE_SERVICES_JSON secret and rebuild.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(20.dp)
                )
            }
        }
        return
    }

    val activeAuth = authInstance
    if (activeAuth == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
        return
    }

    DisposableEffect(activeAuth) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        activeAuth.addAuthStateListener(listener)
        onDispose { activeAuth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            currentLanguage = currentLanguage,
            onLanguageSelected = onLanguageSelected,
            onAuthSuccess = { currentUser = activeAuth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            PulseAuthenticatedRoot(
                currentUserId = uid,
                currentLanguage = currentLanguage,
                onLanguageSelected = onLanguageSelected
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PulseAuthenticatedRoot(
    currentUserId: String,
    currentLanguage: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit
) {
    val strings = LocalStrings.current
    val viewModel: PulseViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                PulseViewModel(
                    profileRepository = ProfileRepository(db),
                    feedRepository = FeedRepository(db),
                    chatRepository = ChatRepository(db),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val myProfileState by viewModel.myProfile.collectAsStateWithLifecycle()
    val discoverableProfilesState by viewModel.discoverableProfiles.collectAsStateWithLifecycle()
    val followingIds by viewModel.followingIds.collectAsStateWithLifecycle()
    val publicFeedState by viewModel.publicFeed.collectAsStateWithLifecycle()
    val myPostsState by viewModel.myPosts.collectAsStateWithLifecycle()
    val likedPostIds by viewModel.likedPostIds.collectAsStateWithLifecycle()
    val myChatsState by viewModel.myChats.collectAsStateWithLifecycle()
    val roomsState by viewModel.communityRooms.collectAsStateWithLifecycle()
    val inspectedProfileState by viewModel.inspectedProfile.collectAsStateWithLifecycle()
    val inspectedUserPostsState by viewModel.inspectedUserPosts.collectAsStateWithLifecycle()
    val activeChatThread by viewModel.activeChatThread.collectAsStateWithLifecycle()
    val activeChatMessagesState by viewModel.activeChatMessages.collectAsStateWithLifecycle()
    val activeCommentsState by viewModel.activePostComments.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.FEED) }
    var destination by remember { mutableStateOf<AppDestination>(AppDestination.Tabs) }

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showCreatePostDialog by remember { mutableStateOf(false) }
    var initialPostMediaMode by remember { mutableStateOf<String?>(null) }
    var showCreateRoomDialog by remember { mutableStateOf(false) }
    var showStartDmDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var activeCommentPost by remember { mutableStateOf<SocialPost?>(null) }

    val openUserProfile: (String) -> Unit = { targetId ->
        if (targetId == currentUserId) {
            destination = AppDestination.Tabs
            currentTab = MainTab.PROFILE
        } else {
            viewModel.setInspectedUser(targetId)
            destination = AppDestination.UserProfileView(targetId)
        }
    }

    val openDirectChatById: (String) -> Unit = { targetId ->
        val profiles = (discoverableProfilesState as? UiState.Success)?.data ?: emptyList()
        val partner = profiles.firstOrNull { it.userId == targetId }
        if (partner != null) {
            viewModel.openDirectChat(partner) { opened ->
                destination = AppDestination.ChatThreadView(opened)
            }
        } else {
            openUserProfile(targetId)
        }
    }

    when (val dest = destination) {
        is AppDestination.ChatThreadView -> {
            val liveChat = activeChatThread ?: dest.chat
            ChatThreadScreen(
                chat = liveChat,
                currentUserId = currentUserId,
                messagesState = activeChatMessagesState,
                onBack = {
                    viewModel.setActiveChat(null)
                    destination = AppDestination.Tabs
                },
                onOpenPartnerProfile = { partnerId ->
                    viewModel.setActiveChat(null)
                    openUserProfile(partnerId)
                },
                onJoinRoom = { viewModel.joinRoom(liveChat) },
                onSendMessage = { text, replyTo ->
                    viewModel.sendMessage(liveChat, text, replyTo) {}
                },
                onDeleteMessage = { msgId ->
                    viewModel.deleteMessage(liveChat.id, msgId)
                }
            )
        }

        is AppDestination.UserProfileView -> {
            ProfileScreen(
                isOwnProfile = false,
                currentUserId = currentUserId,
                profileState = inspectedProfileState,
                postsState = inspectedUserPostsState,
                likedPostIds = likedPostIds,
                isFollowing = dest.userId in followingIds,
                onBack = {
                    viewModel.setInspectedUser(null)
                    destination = AppDestination.Tabs
                },
                onToggleFollow = { targetId, following ->
                    viewModel.toggleFollow(targetId, following)
                },
                onStartChat = { partner ->
                    viewModel.openDirectChat(partner) { opened ->
                        viewModel.setInspectedUser(null)
                        destination = AppDestination.ChatThreadView(opened)
                    }
                },
                onLikeClick = { postId, liked -> viewModel.toggleLike(postId, liked) },
                onCommentsClick = { post ->
                    activeCommentPost = post
                    viewModel.setActiveCommentsPost(post.id)
                },
                onDeletePostClick = { postId -> viewModel.deletePost(postId) }
            )
        }

        is AppDestination.Tabs -> {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                Row(modifier = Modifier.fillMaxSize()) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { TabIcon(tab = tab, selected = selected) },
                                    label = { Text(tabLabel(tab)) }
                                )
                            }
                        }
                    }

                    Scaffold(
                        modifier = Modifier.weight(1f),
                        contentWindowInsets = WindowInsets.statusBars,
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                        topBar = {
                            if (currentTab != MainTab.PROFILE) {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    title = {
                                        Row(
                                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.primary
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Bolt,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(4.dp)
                                                )
                                            }
                                            Text(
                                                text = when (currentTab) {
                                                    MainTab.FEED -> strings.topBarFeed
                                                    MainTab.PEOPLE -> strings.topBarPeople
                                                    MainTab.CHAT -> strings.topBarChat
                                                    MainTab.PROFILE -> strings.navProfile
                                                },
                                                style = MaterialTheme.typography.titleLarge,
                                                modifier = Modifier.padding(start = 10.dp)
                                            )
                                        }
                                    },
                                    actions = {
                                        IconButton(
                                            onClick = { showLanguageDialog = true },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("topbar_language_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Language,
                                                contentDescription = strings.appLanguageLabel,
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                )
                            }
                        },
                        bottomBar = {
                            if (!useNavRail) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    windowInsets = WindowInsets.navigationBars
                                ) {
                                    MainTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = { TabIcon(tab = tab, selected = selected) },
                                            label = { Text(tabLabel(tab)) },
                                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        },
                        floatingActionButton = {
                            if (currentTab == MainTab.FEED) {
                                FloatingActionButton(
                                    onClick = { showCreatePostDialog = true },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("fab_create_post")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = strings.newPostButton
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        val myProfile = (myProfileState as? UiState.Success)?.data
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(innerPadding)
                        ) {
                            when (currentTab) {
                                MainTab.FEED -> FeedScreen(
                                    myProfile = myProfile,
                                    currentUserId = currentUserId,
                                    feedState = publicFeedState,
                                    likedPostIds = likedPostIds,
                                    followingIds = followingIds,
                                    onComposeClick = { mediaMode ->
                                        initialPostMediaMode = mediaMode
                                        showCreatePostDialog = true
                                    },
                                    onAuthorClick = openUserProfile,
                                    onLikeClick = { postId, liked ->
                                        viewModel.toggleLike(postId, liked)
                                    },
                                    onCommentsClick = { post ->
                                        activeCommentPost = post
                                        viewModel.setActiveCommentsPost(post.id)
                                    },
                                    onMessageAuthorClick = openDirectChatById,
                                    onDeletePostClick = { postId -> viewModel.deletePost(postId) }
                                )

                                MainTab.PEOPLE -> PeopleScreen(
                                    currentUserId = currentUserId,
                                    profilesState = discoverableProfilesState,
                                    followingIds = followingIds,
                                    onProfileClick = { profile ->
                                        openUserProfile(profile.userId)
                                    },
                                    onToggleFollow = { targetId, following ->
                                        viewModel.toggleFollow(targetId, following)
                                    },
                                    onStartChat = { partner ->
                                        viewModel.openDirectChat(partner) { opened ->
                                            destination = AppDestination.ChatThreadView(opened)
                                        }
                                    }
                                )

                                MainTab.CHAT -> ChatListScreen(
                                    currentUserId = currentUserId,
                                    myChatsState = myChatsState,
                                    roomsState = roomsState,
                                    onChatClick = { chat ->
                                        viewModel.setActiveChat(chat)
                                        destination = AppDestination.ChatThreadView(chat)
                                    },
                                    onNewDirectChatClick = { showStartDmDialog = true },
                                    onNewRoomClick = { showCreateRoomDialog = true }
                                )

                                MainTab.PROFILE -> ProfileScreen(
                                    isOwnProfile = true,
                                    currentUserId = currentUserId,
                                    profileState = myProfileState,
                                    postsState = myPostsState,
                                    likedPostIds = likedPostIds,
                                    isFollowing = false,
                                    currentLanguage = currentLanguage,
                                    onOpenLanguagePicker = { showLanguageDialog = true },
                                    onEditProfileClick = { showEditProfileDialog = true },
                                    onSignOutClick = {
                                        viewModel.setActiveChat(null)
                                        viewModel.setInspectedUser(null)
                                        viewModel.setActiveCommentsPost(null)
                                        signOut(CredentialManager.create(context), scope)
                                    },
                                    onQuickPresenceChange = { status, statusText ->
                                        viewModel.updatePresence(status, statusText)
                                    },
                                    onLikeClick = { postId, liked ->
                                        viewModel.toggleLike(postId, liked)
                                    },
                                    onCommentsClick = { post ->
                                        activeCommentPost = post
                                        viewModel.setActiveCommentsPost(post.id)
                                    },
                                    onDeletePostClick = { postId -> viewModel.deletePost(postId) },
                                    onCreatePostClick = { showCreatePostDialog = true }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentLanguage = currentLanguage,
            onSelectLanguage = onLanguageSelected,
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showEditProfileDialog) {
        val currentProfile = (myProfileState as? UiState.Success)?.data
        if (currentProfile != null) {
            EditProfileDialog(
                profile = currentProfile,
                isBusy = isBusy,
                onDismiss = { showEditProfileDialog = false },
                onSave = { name, handle, bio, statusText, location, phone, fb, ig, yt, tt, web, presence, colorIdx, discoverable ->
                    viewModel.updateProfile(
                        displayName = name,
                        handle = handle,
                        bio = bio,
                        statusText = statusText,
                        location = location,
                        contactPhone = phone,
                        facebookUrl = fb,
                        instagramUrl = ig,
                        youtubeUrl = yt,
                        tiktokUrl = tt,
                        websiteUrl = web,
                        presenceStatus = presence,
                        avatarColorIndex = colorIdx,
                        discoverable = discoverable,
                        onSuccess = { showEditProfileDialog = false }
                    )
                }
            )
        }
    }

    if (showCreatePostDialog) {
        CreatePostDialog(
            isBusy = isBusy,
            initialMediaMode = initialPostMediaMode,
            onDismiss = {
                showCreatePostDialog = false
                initialPostMediaMode = null
            },
            onPublish = { content, mood, accent, mediaType, mediaUrl, mediaThumbnail, durationSec ->
                viewModel.createPost(
                    content = content,
                    moodTag = mood,
                    accentStyle = accent,
                    mediaType = mediaType,
                    mediaUrl = mediaUrl,
                    mediaThumbnail = mediaThumbnail,
                    videoDurationSec = durationSec
                ) {
                    showCreatePostDialog = false
                    initialPostMediaMode = null
                }
            }
        )
    }

    if (showCreateRoomDialog) {
        CreateRoomDialog(
            isBusy = isBusy,
            onDismiss = { showCreateRoomDialog = false },
            onCreate = { title, topic ->
                viewModel.createCommunityRoom(title, topic) { createdRoom ->
                    showCreateRoomDialog = false
                    destination = AppDestination.ChatThreadView(createdRoom)
                }
            }
        )
    }

    if (showStartDmDialog) {
        StartDirectChatDialog(
            currentUserId = currentUserId,
            profilesState = discoverableProfilesState,
            onDismiss = { showStartDmDialog = false },
            onSelectUser = { partner ->
                showStartDmDialog = false
                viewModel.openDirectChat(partner) { opened ->
                    destination = AppDestination.ChatThreadView(opened)
                }
            }
        )
    }

    activeCommentPost?.let { post ->
        CommentsBottomSheet(
            post = post,
            commentsState = activeCommentsState,
            onDismiss = {
                activeCommentPost = null
                viewModel.setActiveCommentsPost(null)
            },
            onSendComment = { text ->
                viewModel.addComment(post, text) {}
            }
        )
    }
}

@Composable
private fun TabIcon(tab: MainTab, selected: Boolean) {
    val icon = when (tab) {
        MainTab.FEED -> if (selected) Icons.Rounded.DynamicFeed else Icons.Outlined.DynamicFeed
        MainTab.PEOPLE -> if (selected) Icons.Rounded.Group else Icons.Outlined.Group
        MainTab.CHAT -> if (selected) Icons.AutoMirrored.Rounded.Chat else Icons.AutoMirrored.Outlined.Chat
        MainTab.PROFILE -> if (selected) Icons.Rounded.Person else Icons.Outlined.Person
    }
    Icon(imageVector = icon, contentDescription = tabLabel(tab))
}

@Composable
private fun tabLabel(tab: MainTab): String {
    val strings = LocalStrings.current
    return when (tab) {
        MainTab.FEED -> strings.navFeed
        MainTab.PEOPLE -> strings.navPeople
        MainTab.CHAT -> strings.navChat
        MainTab.PROFILE -> strings.navProfile
    }
}
