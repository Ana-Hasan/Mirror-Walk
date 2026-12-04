package com.mirrorwalk.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.auth.FirebaseUser
import com.mirrorwalk.SocialViewModel
import com.mirrorwalk.data.FirestoreListState
import com.mirrorwalk.data.PublicRunPost
import com.mirrorwalk.data.UserProfile

@Composable
fun HomeScreen(
    user: FirebaseUser,
    profile: UserProfile?,
    socialViewModel: SocialViewModel,
    onOpenProfile: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenRoute: (String) -> Unit
) {
    val publicPosts by androidx.compose.runtime.key(user.uid) {
        remember { followingFeed(user.uid) }
            .collectAsStateWithLifecycle(initialValue = FirestoreListState<PublicRunPost>())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 22.dp, top = 14.dp, end = 22.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(Modifier.weight(1f)) { MirrorWalkWordmark(label = "MirrorWalk", logoSize = 30.dp, fontSize = 18.sp) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InboxBell()
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = "Search people",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp).peopleLink("search").padding(8.dp)
                    )
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).tapFeedback().clickable(onClick = onOpenProfile),
                        contentAlignment = Alignment.Center
                    ) {
                        ProfileAvatar(
                            displayName = profile?.displayName ?: user.displayName.orEmpty(),
                            avatarUrl = profile?.avatarUrl ?: user.photoUrl?.toString(),
                            avatarBase64 = profile?.avatarBase64,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        item {
            Column {
                Text(
                    "Runs from you and people you follow.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        when {
            publicPosts.loading -> item {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            publicPosts.error != null -> item {
                EmptyPublicFeed(
                    title = "Could not load your feed",
                    detail = publicPosts.error ?: "Check your connection and retry.",
                    showIcon = false
                )
            }
            publicPosts.items.isEmpty() -> item {
                EmptyPublicFeed(
                    title = "No shared runs yet",
                    detail = "Follow people or share a run."
                )
            }
            else -> items(publicPosts.items, key = { it.id }) { post ->
                PublicRunPostCard(
                    post = post,
                    uid = user.uid,
                    socialViewModel = socialViewModel,
                    onOpen = { onOpenPost(post.id) },
                    onOpenRoute = { onOpenRoute(post.id) }
                )
            }
        }
    }
}

@Composable
private fun EmptyPublicFeed(title: String, detail: String, showIcon: Boolean = true) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (showIcon) {
                Icon(Icons.Outlined.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(14.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}
