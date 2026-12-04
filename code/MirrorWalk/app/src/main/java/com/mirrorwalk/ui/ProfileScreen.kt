package com.mirrorwalk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.auth.FirebaseUser
import com.mirrorwalk.SocialViewModel
import com.mirrorwalk.data.FirestoreListState
import com.mirrorwalk.data.PublicRunPost
import com.mirrorwalk.data.ProfilePhotoItem
import com.mirrorwalk.data.UserProfile
import com.mirrorwalk.ui.theme.SubtitleFont

private enum class ProfileSection(val title: String) {
    ACTIVITY("Activity"), ACHIEVEMENTS("Achievements"), PHOTOS("Photos")
}

@Composable
fun ProfileScreen(
    user: FirebaseUser,
    initialProfile: UserProfile?,
    socialViewModel: SocialViewModel,
    onEdit: () -> Unit,
    onSettings: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenRoute: (String) -> Unit,
    onViewAll: () -> Unit,
    id: String = user.uid,
    onBack: () -> Unit = {},
    onHome: () -> Unit = {}
) {
    val own = id == user.uid
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!own) Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.tapFeedback()) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                TextButton(onClick = onHome, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                    Text("Home")
                }
            }
        }
    ) { padding ->
        val profile = liveProfile(id, initialProfile, Modifier.padding(padding))
        if (!own && profile == null) return@Scaffold
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selectedSection by rememberSaveable { mutableStateOf(ProfileSection.ACTIVITY) }
    val canView = profileAccess(id)
    val ownPostsFlow = remember(id, canView) {
        if (!canView) kotlinx.coroutines.flow.flowOf(FirestoreListState<PublicRunPost>())
        else if (own) socialViewModel.observeUserPosts(id) else socialViewModel.observePublicUserPosts(id)
    }
    val ownPosts by ownPostsFlow.collectAsStateWithLifecycle(initialValue = FirestoreListState<PublicRunPost>())
    val displayName = profile?.displayName?.takeIf(String::isNotBlank)
        ?: user.displayName?.takeIf(String::isNotBlank)

        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
        ) {
            ProfileCover(displayName = displayName.orEmpty(), profile = profile, user = user)
            Spacer(Modifier.height(48.dp))
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            displayName ?: "Your profile",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        profile?.username?.takeIf(String::isNotBlank)?.let {
                            Text("@$it", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (!own) FollowButton(id) else Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = onEdit,
                            modifier = Modifier.tapFeedback(),
                            colors = mirrorOutlinedButtonColors(),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                            Text("Edit", modifier = Modifier.padding(start = 6.dp), fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = onSettings, modifier = Modifier.padding(start = 4.dp).tapFeedback()) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }
                    }
                }

                profile?.bio?.takeIf(String::isNotBlank)?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                if (profile == null) {
                    Text(
                        "Profile setup is pending. Complete it to use the social features.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                ProfileStats(
                    id = id,
                    activities = profile?.activityCount,
                    followers = profile?.followerCount,
                    following = profile?.followingCount,
                    modifier = Modifier.padding(top = 22.dp)
                )
                Spacer(Modifier.height(22.dp))
                if (!canView) {
                    PrivateAccountMessage()
                    return@Column
                }
                ProfileSectionTabs(selected = selectedSection, onSelect = { selectedSection = it })
                Spacer(Modifier.height(22.dp))

                when (selectedSection) {
                    ProfileSection.ACTIVITY -> {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Recent Activity", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { if (own) onViewAll() else expanded = !expanded }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                                Text(if (expanded) "Show less" else "View all", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                            }
                        }
                        when {
                            ownPosts.loading -> Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                                androidx.compose.material3.CircularProgressIndicator()
                            }
                            ownPosts.error != null -> EmptyProfileSection(
                                title = "Activity is unavailable",
                                detail = ownPosts.error ?: "Check your connection and retry.",
                                icon = "run"
                            )
                            ownPosts.items.isEmpty() -> EmptyProfileSection(
                                title = "No shared runs yet",
                                detail = "Shared runs will appear here.",
                                icon = "run"
                            )
                            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ownPosts.items.take(if (expanded) Int.MAX_VALUE else 3).forEach { post ->
                                    CompactPublicActivity(
                                        post = post,
                                        uid = user.uid,
                                        socialViewModel = socialViewModel,
                                        onClick = { onOpenPost(post.id) },
                                        onOpenRoute = { onOpenRoute(post.id) }
                                    )
                                }
                            }
                        }
                    }
                    ProfileSection.ACHIEVEMENTS -> AchievementsSection(id, own)
                    ProfileSection.PHOTOS -> ProfilePhotosGrid(
                        posts = ownPosts.items,
                        postsLoading = ownPosts.loading,
                        postsError = ownPosts.error,
                        socialViewModel = socialViewModel
                    )
                }

                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun ProfilePhotosGrid(
    posts: List<PublicRunPost>,
    postsLoading: Boolean,
    postsError: String?,
    socialViewModel: SocialViewModel
) {
    var selectedPhoto by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val photosState by produceState(
        initialValue = FirestoreListState<ProfilePhotoItem>(loading = true),
        key1 = posts,
        key2 = postsLoading,
        key3 = postsError
    ) {
        when {
            postsLoading -> value = FirestoreListState(loading = true)
            postsError != null -> value = FirestoreListState(error = postsError, loading = false)
            else -> {
                value = FirestoreListState(loading = true)
                value = try {
                    FirestoreListState(items = socialViewModel.loadPhotosForPosts(posts), loading = false)
                } catch (exception: Exception) {
                    FirestoreListState(error = exception.localizedMessage ?: "Could not load profile photos.", loading = false)
                }
            }
        }
    }

    when {
        photosState.loading -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        photosState.error != null -> EmptyProfileSection(
            title = "Photos are unavailable",
            detail = photosState.error ?: "Check your connection and retry.",
            icon = "photo"
        )
        photosState.items.isEmpty() -> EmptyProfileSection(
            title = "No photos yet",
            detail = "Photos you share with activities will appear here.",
            icon = "photo"
        )
        else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            photosState.items.chunked(3).forEach { rowPhotos ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    rowPhotos.forEach { item ->
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                                .tapFeedback().clickable { selectedPhoto = item.postId to item.photo.sequence }
                        ) {
                            PostPhotoThumbnailImage(item.photo, Modifier.fillMaxSize())
                        }
                    }
                    repeat(3 - rowPhotos.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    selectedPhoto?.let { selection ->
        PostPhotoFullscreenViewer(selection.first, selection.second, socialViewModel) { selectedPhoto = null }
    }
}

@Composable
private fun ProfileCover(displayName: String, profile: UserProfile?, user: FirebaseUser) {
    val colors = MaterialTheme.colorScheme
    val banner = remember(profile?.bannerBase64) {
        profile?.bannerBase64?.let { encoded -> runCatching {
            BitmapFactory.decodeByteArray(Base64.decode(encoded, Base64.DEFAULT), 0, Base64.decode(encoded, Base64.DEFAULT).size)
        }.getOrNull() }
    }
    Box(Modifier.fillMaxWidth().height(220.dp)) {
        Box(
            Modifier.fillMaxWidth().height(180.dp)
                .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(colors.primaryContainer, colors.primary.copy(alpha = 0.72f), colors.surfaceVariant),
                        start = Offset.Zero,
                        end = Offset(900f, 620f)
                    )
                )
        ) {
            if (banner != null) Image(banner.asImageBitmap(), "Profile banner photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Canvas(Modifier.fillMaxSize()) {
                val far = Path().apply {
                    moveTo(0f, size.height * 0.76f)
                    lineTo(size.width * 0.25f, size.height * 0.26f)
                    lineTo(size.width * 0.40f, size.height * 0.62f)
                    lineTo(size.width * 0.62f, size.height * 0.18f)
                    lineTo(size.width * 0.82f, size.height * 0.64f)
                    lineTo(size.width, size.height * 0.32f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(far, colors.onPrimaryContainer.copy(alpha = 0.12f))
                val near = Path().apply {
                    moveTo(0f, size.height * 0.88f)
                    lineTo(size.width * 0.22f, size.height * 0.56f)
                    lineTo(size.width * 0.44f, size.height * 0.84f)
                    lineTo(size.width * 0.68f, size.height * 0.50f)
                    lineTo(size.width, size.height * 0.78f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(near, colors.onPrimaryContainer.copy(alpha = 0.28f))
                drawCircle(colors.primary.copy(alpha = 0.22f), radius = size.minDimension * 0.20f, center = Offset(size.width * 0.82f, size.height * 0.22f))
            }
        }

        Surface(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 22.dp).offset(y = 46.dp).size(116.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(4.dp, MaterialTheme.colorScheme.surface),
            shadowElevation = 8.dp
        ) {
            ProfileAvatar(
                displayName = displayName,
                avatarUrl = profile?.avatarUrl ?: user.photoUrl?.toString()?.takeIf { profile == null || profile.uid == user.uid },
                avatarBase64 = profile?.avatarBase64,
                modifier = Modifier.fillMaxSize().padding(4.dp).clip(CircleShape)
            )
        }
    }
}

@Composable
private fun ProfileStats(
    id: String,
    activities: Long?,
    followers: Long?,
    following: Long?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 16.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatColumn("Activities", activities, Modifier.weight(1f))
        VerticalStatDivider()
        StatColumn("Followers", followers, Modifier.weight(1f).peopleLink("connections/$id/followers"))
        VerticalStatDivider()
        StatColumn("Following", following, Modifier.weight(1f).peopleLink("connections/$id/following"))
    }
}

@Composable
private fun StatColumn(label: String, count: Long?, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            count?.toString() ?: "—",
            fontFamily = SubtitleFont,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun VerticalStatDivider() {
    Box(Modifier.size(width = 1.dp, height = 34.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

@Composable
private fun ProfileSectionTabs(selected: ProfileSection, onSelect: (ProfileSection) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            ProfileSection.entries.forEach { section ->
                val isSelected = section == selected
                Surface(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).tapFeedback().clickable { onSelect(section) },
                    shape = RoundedCornerShape(18.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    contentColor = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    shadowElevation = if (isSelected) 2.dp else 0.dp
                ) {
                    Box(Modifier.padding(vertical = 11.dp, horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(section.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyProfileSection(title: String, detail: String, icon: String) {
    val marker = when (icon) {
        "run" -> "○"
        "achievement" -> "✧"
        else -> "⌕"
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(marker, color = MaterialTheme.colorScheme.secondary, fontFamily = SubtitleFont, fontSize = 30.sp)
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
