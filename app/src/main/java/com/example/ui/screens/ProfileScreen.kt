package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PostAdd
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.PresenceStatus
import com.example.data.model.SocialPost
import com.example.data.model.UserProfile
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PostCard
import com.example.ui.components.PresencePill
import com.example.ui.components.UserAvatar
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalStrings
import com.example.ui.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    isOwnProfile: Boolean,
    currentUserId: String,
    profileState: UiState<UserProfile?>,
    postsState: UiState<List<SocialPost>>,
    likedPostIds: Set<String>,
    isFollowing: Boolean,
    currentLanguage: AppLanguage = AppLanguage.ENGLISH,
    onOpenLanguagePicker: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    onEditProfileClick: () -> Unit = {},
    onSignOutClick: () -> Unit = {},
    onQuickPresenceChange: (PresenceStatus, String) -> Unit = { _, _ -> },
    onToggleFollow: (String, Boolean) -> Unit = { _, _ -> },
    onStartChat: (UserProfile) -> Unit = {},
    onLikeClick: (String, Boolean) -> Unit,
    onCommentsClick: (SocialPost) -> Unit,
    onDeletePostClick: (String) -> Unit,
    onCreatePostClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (!isOwnProfile && onBack != null) {
        BackHandler(onBack = onBack)
    }

    val strings = LocalStrings.current

    val content: @Composable (Modifier) -> Unit = { innerMod ->
        Box(
            modifier = innerMod
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            when (profileState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.padding(16.dp)) {
                        EmptyStateCard(
                            icon = Icons.Rounded.PostAdd,
                            title = "Could not load profile",
                            subtitle = profileState.message
                        )
                    }
                }
                is UiState.Success -> {
                    val profile = profileState.data
                    if (profile == null) {
                        Box(Modifier.padding(16.dp)) {
                            EmptyStateCard(
                                icon = Icons.Rounded.PostAdd,
                                title = "Setting up profile...",
                                subtitle = "Preparing your Pulse profile card."
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .widthIn(max = 620.dp)
                                .fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 84.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                ProfileHeroHeader(
                                    profile = profile,
                                    isOwnProfile = isOwnProfile,
                                    isFollowing = isFollowing,
                                    onEditProfileClick = onEditProfileClick,
                                    onSignOutClick = onSignOutClick,
                                    onQuickPresenceChange = onQuickPresenceChange,
                                    onToggleFollow = { onToggleFollow(profile.userId, isFollowing) },
                                    onMessageClick = { onStartChat(profile) }
                                )
                            }

                            if (profile.hasContactOrSocialLinks()) {
                                item {
                                    ContactAndSocialCard(profile = profile)
                                }
                            }

                            if (isOwnProfile) {
                                item {
                                    LanguageSettingsCard(
                                        currentLanguage = currentLanguage,
                                        onClick = onOpenLanguagePicker
                                    )
                                }
                                item {
                                    ShareInviteCard(profile = profile)
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (isOwnProfile) strings.yourPostsTitle else strings.postsTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    if (isOwnProfile) {
                                        OutlinedButton(
                                            onClick = onCreatePostClick,
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier.testTag("profile_new_post_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PostAdd,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(strings.newPostButton)
                                        }
                                    }
                                }
                            }

                            when (postsState) {
                                is UiState.Loading -> {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 32.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator()
                                        }
                                    }
                                }
                                is UiState.Error -> {
                                    item {
                                        Box(Modifier.padding(horizontal = 16.dp)) {
                                            EmptyStateCard(
                                                icon = Icons.Rounded.PostAdd,
                                                title = "Could not load posts",
                                                subtitle = postsState.message
                                            )
                                        }
                                    }
                                }
                                is UiState.Success -> {
                                    if (postsState.data.isEmpty()) {
                                        item {
                                            Box(Modifier.padding(horizontal = 16.dp)) {
                                                EmptyStateCard(
                                                    icon = Icons.Rounded.PostAdd,
                                                    title = strings.postsTitle,
                                                    subtitle = if (isOwnProfile) strings.emptyMyPostsDesc else strings.emptyOtherPostsDesc
                                                )
                                            }
                                        }
                                    } else {
                                        items(postsState.data, key = { it.id }) { post ->
                                            Box(Modifier.padding(horizontal = 16.dp)) {
                                                PostCard(
                                                    post = post,
                                                    isLiked = post.id in likedPostIds,
                                                    isOwnPost = post.authorId == currentUserId,
                                                    onAuthorClick = {},
                                                    onLikeClick = { onLikeClick(post.id, post.id in likedPostIds) },
                                                    onCommentsClick = { onCommentsClick(post) },
                                                    onMessageAuthorClick = { onStartChat(profile) },
                                                    onDeleteClick = { onDeletePostClick(post.id) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (!isOwnProfile && onBack != null) {
        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                TopAppBar(
                    title = {
                        val title = (profileState as? UiState.Success)?.data?.displayName ?: strings.navProfile
                        Text(title, style = MaterialTheme.typography.titleLarge)
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("profile_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = strings.backLabel
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { innerPadding ->
            content(Modifier.padding(innerPadding))
        }
    } else {
        content(modifier)
    }
}

@Composable
private fun LanguageSettingsCard(
    currentLanguage: AppLanguage,
    onClick: () -> Unit
) {
    val strings = LocalStrings.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("profile_language_setting")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.appLanguageLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = currentLanguage.nativeName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = strings.chooseLanguageTitle,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ShareInviteCard(profile: UserProfile) {
    val strings = LocalStrings.current
    val context = LocalContext.current

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .clip(MaterialTheme.shapes.large)
            .clickable {
                val shareBody = "${strings.inviteShareMessage}: ${profile.displayName} (@${profile.handle})"
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, strings.appName)
                    putExtra(Intent.EXTRA_TEXT, shareBody)
                }
                try {
                    context.startActivity(Intent.createChooser(sendIntent, strings.inviteShareTitle))
                } catch (_: Exception) {
                }
            }
            .testTag("profile_share_invite_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.inviteShareTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = strings.inviteShareSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = strings.inviteShareTitle,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactAndSocialCard(profile: UserProfile) {
    val strings = LocalStrings.current
    val context = LocalContext.current

    fun openExternalUrl(raw: String, prefixBase: String) {
        val trimmed = raw.trim()
        val resolved = when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.contains(".") && !trimmed.startsWith("@") -> "https://$trimmed"
            else -> "$prefixBase${trimmed.trimStart('@')}"
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(resolved)))
        } catch (_: Exception) {
        }
    }

    fun dialPhone(phone: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.trim()}")))
        } catch (_: Exception) {
        }
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .testTag("profile_contact_social_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = strings.contactAndSocialTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                profile.contactPhone?.takeIf { it.isNotBlank() }?.let { phone ->
                    SocialContactChip(
                        icon = Icons.Rounded.Phone,
                        label = phone,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = { dialPhone(phone) }
                    )
                }
                profile.facebookUrl?.takeIf { it.isNotBlank() }?.let { fb ->
                    SocialContactChip(
                        icon = Icons.Rounded.Public,
                        label = "Facebook",
                        containerColor = Color(0xFFE7F0FF),
                        contentColor = Color(0xFF185ABC),
                        onClick = { openExternalUrl(fb, "https://facebook.com/") }
                    )
                }
                profile.instagramUrl?.takeIf { it.isNotBlank() }?.let { ig ->
                    SocialContactChip(
                        icon = Icons.Rounded.CameraAlt,
                        label = "Instagram",
                        containerColor = Color(0xFFFCE8F3),
                        contentColor = Color(0xFFA81D65),
                        onClick = { openExternalUrl(ig, "https://instagram.com/") }
                    )
                }
                profile.youtubeUrl?.takeIf { it.isNotBlank() }?.let { yt ->
                    SocialContactChip(
                        icon = Icons.Rounded.PlayCircle,
                        label = "YouTube",
                        containerColor = Color(0xFFFDEAEA),
                        contentColor = Color(0xFFB31919),
                        onClick = { openExternalUrl(yt, "https://youtube.com/@") }
                    )
                }
                profile.tiktokUrl?.takeIf { it.isNotBlank() }?.let { tt ->
                    SocialContactChip(
                        icon = Icons.Rounded.MusicNote,
                        label = "TikTok",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        onClick = { openExternalUrl(tt, "https://tiktok.com/@") }
                    )
                }
                profile.websiteUrl?.takeIf { it.isNotBlank() }?.let { web ->
                    SocialContactChip(
                        icon = Icons.Rounded.Link,
                        label = web.removePrefix("https://").removePrefix("http://").take(26),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { openExternalUrl(web, "https://") }
                    )
                }
            }
        }
    }
}

@Composable
private fun SocialContactChip(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor
            )
        }
    }
}

@Composable
private fun ProfileHeroHeader(
    profile: UserProfile,
    isOwnProfile: Boolean,
    isFollowing: Boolean,
    onEditProfileClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onQuickPresenceChange: (PresenceStatus, String) -> Unit,
    onToggleFollow: () -> Unit,
    onMessageClick: () -> Unit
) {
    val strings = LocalStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                AsyncImage(
                    model = R.drawable.img_profile_cover,
                    contentDescription = "Profile cover banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f))
                            )
                        )
                )

                if (isOwnProfile) {
                    IconButton(
                        onClick = onSignOutClick,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                            .minimumInteractiveComponentSize()
                            .testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = strings.signOutLabel,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Box(modifier = Modifier.offset(y = (-36).dp)) {
                        UserAvatar(
                            displayName = profile.displayName,
                            avatarUrl = profile.avatarUrl,
                            colorIndex = profile.resolvedColorIndex(),
                            presenceStatus = profile.resolvedPresence(),
                            size = 86.dp,
                            borderColor = MaterialTheme.colorScheme.surface
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        if (isOwnProfile) {
                            OutlinedButton(
                                onClick = onEditProfileClick,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("edit_profile_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.editProfileButton)
                            }
                        } else {
                            if (isFollowing) {
                                OutlinedButton(
                                    onClick = onToggleFollow,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(strings.followingButton)
                                }
                            } else {
                                Button(
                                    onClick = onToggleFollow,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(strings.followButton)
                                }
                            }
                            Button(
                                onClick = onMessageClick,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("profile_message_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Chat,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.chatButton)
                            }
                        }
                    }
                }

                Column(modifier = Modifier.offset(y = (-18).dp)) {
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "@${profile.handle}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PresencePill(
                            status = profile.resolvedPresence(),
                            statusText = profile.statusText
                        )
                        if (!profile.location.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = profile.location,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (profile.bio.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = profile.bio,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (isOwnProfile) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PresenceStatus.entries.forEach { st ->
                                val stLabel = when (st) {
                                    PresenceStatus.ONLINE -> strings.presenceOnline
                                    PresenceStatus.AWAY -> strings.presenceAway
                                    PresenceStatus.BUSY -> strings.presenceBusy
                                }
                                FilterChip(
                                    selected = profile.resolvedPresence() == st,
                                    onClick = { onQuickPresenceChange(st, profile.statusText) },
                                    label = { Text(stLabel) }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            StatColumn(value = profile.postsCount, label = strings.postsLabel)
                            StatColumn(value = profile.followersCount, label = strings.followersLabel)
                            StatColumn(value = profile.followingCount, label = strings.followingLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatColumn(value: Long, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
