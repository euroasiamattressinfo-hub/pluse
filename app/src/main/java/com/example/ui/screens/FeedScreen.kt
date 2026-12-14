package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.SocialPost
import com.example.data.model.UserProfile
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PostCard
import com.example.ui.components.UserAvatar
import com.example.ui.i18n.LocalStrings
import com.example.ui.viewmodel.UiState

@Composable
fun FeedScreen(
    myProfile: UserProfile?,
    currentUserId: String,
    feedState: UiState<List<SocialPost>>,
    likedPostIds: Set<String>,
    followingIds: Set<String>,
    onComposeClick: (initialMediaMode: String?) -> Unit,
    onAuthorClick: (String) -> Unit,
    onLikeClick: (String, Boolean) -> Unit,
    onCommentsClick: (SocialPost) -> Unit,
    onMessageAuthorClick: (String) -> Unit,
    onDeletePostClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    var showFollowingOnly by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                QuickComposeCard(
                    myProfile = myProfile,
                    onComposeClick = onComposeClick
                )
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !showFollowingOnly,
                        onClick = { showFollowingOnly = false },
                        label = { Text(strings.filterCommunity) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("feed_filter_all")
                    )
                    FilterChip(
                        selected = showFollowingOnly,
                        onClick = { showFollowingOnly = true },
                        label = { Text("${strings.filterFollowing} (${followingIds.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("feed_filter_following")
                    )
                }
            }

            when (feedState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.Forum,
                            title = "Could not load feed",
                            subtitle = feedState.message
                        )
                    }
                }
                is UiState.Success -> {
                    val displayed = if (showFollowingOnly) {
                        feedState.data.filter { it.authorId in followingIds || it.authorId == currentUserId }
                    } else {
                        feedState.data
                    }
                    if (displayed.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.AutoAwesome,
                                title = if (showFollowingOnly) strings.emptyFollowingTitle else strings.emptyFeedTitle,
                                subtitle = if (showFollowingOnly) strings.emptyFollowingDesc else strings.emptyFeedDesc
                            )
                        }
                    } else {
                        items(displayed, key = { it.id }) { post ->
                            PostCard(
                                post = post,
                                isLiked = post.id in likedPostIds,
                                isOwnPost = post.authorId == currentUserId,
                                onAuthorClick = { onAuthorClick(post.authorId) },
                                onLikeClick = { onLikeClick(post.id, post.id in likedPostIds) },
                                onCommentsClick = { onCommentsClick(post) },
                                onMessageAuthorClick = { onMessageAuthorClick(post.authorId) },
                                onDeleteClick = { onDeletePostClick(post.id) }
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun QuickComposeCard(
    myProfile: UserProfile?,
    onComposeClick: (initialMediaMode: String?) -> Unit
) {
    val strings = LocalStrings.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .clickable { onComposeClick(null) }
                    .padding(14.dp)
                    .testTag("quick_compose_card"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UserAvatar(
                    displayName = myProfile?.displayName ?: "You",
                    avatarUrl = myProfile?.avatarUrl,
                    colorIndex = myProfile?.resolvedColorIndex() ?: 0,
                    presenceStatus = myProfile?.resolvedPresence(),
                    size = 42.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = strings.quickComposeHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ComposeActionPill(
                    icon = Icons.Rounded.Image,
                    iconTint = Color(0xFF2E9E5B),
                    label = strings.addPhotoButton,
                    onClick = { onComposeClick("image") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_compose_photo")
                )
                ComposeActionPill(
                    icon = Icons.Rounded.Videocam,
                    iconTint = Color(0xFFE04848),
                    label = strings.addVideoButton,
                    onClick = { onComposeClick("video") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_compose_video")
                )
                ComposeActionPill(
                    icon = Icons.Rounded.EditNote,
                    iconTint = MaterialTheme.colorScheme.primary,
                    label = strings.postAction,
                    onClick = { onComposeClick(null) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_compose_text")
                )
            }
        }
    }
}

@Composable
private fun ComposeActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
