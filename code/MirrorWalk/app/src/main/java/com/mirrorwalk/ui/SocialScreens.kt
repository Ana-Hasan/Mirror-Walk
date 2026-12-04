package com.mirrorwalk.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.google.firebase.firestore.Blob
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.mirrorwalk.BuildConfig
import com.mirrorwalk.RunViewModel
import com.mirrorwalk.SocialViewModel
import com.mirrorwalk.data.FirestoreListState
import com.mirrorwalk.data.PublicPostPhoto
import com.mirrorwalk.data.PublicPostPhotoThumbnail
import com.mirrorwalk.data.ProfilePhotoItem
import com.mirrorwalk.data.PostEngagementCounts
import com.mirrorwalk.data.PublicRunComment
import com.mirrorwalk.data.PublicRunPost
import com.mirrorwalk.data.RecordedPoint
import com.mirrorwalk.data.RouteThumbnailGenerator
import com.mirrorwalk.data.SocialActionException
import com.mirrorwalk.data.SocialActionFailure
import com.mirrorwalk.data.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class RunPostPreview(
    val points: List<RecordedPoint>,
    val bitmap: Bitmap?,
    val error: String? = null
)

private data class PhotoBitmapState(val loading: Boolean, val bitmap: Bitmap?)

@Composable
fun RunPostEditorScreen(
    runId: Long,
    uid: String,
    profile: UserProfile?,
    runViewModel: RunViewModel,
    socialViewModel: SocialViewModel,
    onBack: () -> Unit,
    onPosted: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val runFlow = remember(runId) { runViewModel.observeRun(runId) }
    val run by runFlow.collectAsStateWithLifecycle(initialValue = null)
    val routeJson = run?.pathJson
    val routeDistanceMeters = run?.totalDistanceMeters
    val preview by produceState<RunPostPreview?>(null, routeJson, routeDistanceMeters) {
        val currentRun = run
        val currentPathJson = routeJson
        if (currentRun == null || currentPathJson == null) {
            value = null
        } else {
            value = withContext(Dispatchers.Default) {
                try {
                    val routePoints = runViewModel.decodePath(currentPathJson)
                    val routeBitmap = if (routePoints.size >= 2 && currentRun.totalDistanceMeters > 0.0) {
                        RouteThumbnailGenerator.render(routePoints, currentRun.totalDistanceMeters)
                    } else null
                    RunPostPreview(
                        points = routePoints,
                        bitmap = routeBitmap,
                        error = if (routePoints.size < 2) "This run does not contain enough GPS points for a route thumbnail." else null
                    )
                } catch (exception: Exception) {
                    RunPostPreview(
                        points = emptyList(),
                        bitmap = null,
                        error = exception.localizedMessage ?: "Could not read this saved run’s GPS route."
                    )
                }
            }
        }
    }
    val points = preview?.points.orEmpty()
    val thumbnail = preview?.bitmap
    var caption by rememberSaveable(runId) { mutableStateOf("") }
    var selectedPhotos by remember(runId) { mutableStateOf<List<Uri>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<SocialActionFailure?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(3)) { uris ->
        selectedPhotos = uris.take(3)
    }
    DisposableEffect(thumbnail) {
        onDispose { thumbnail?.recycle() }
    }
    val hasRoute = points.size >= 2 && (run?.totalDistanceMeters ?: 0.0) > 0.0 && thumbnail != null

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.tapFeedback()) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                Text("Share a run", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }

            if (run == null) {
                Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                when {
                    thumbnail != null -> Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = "Square route thumbnail for this run",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp))
                    )
                    preview == null -> Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                    else -> Text(
                        preview?.error ?: "Could not prepare the route thumbnail.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                RunSummaryCard(
                    distanceMeters = run!!.totalDistanceMeters,
                    durationMillis = run!!.averagePaceSecondsPerKm.takeIf { it > 0.0 }?.let {
                        (it * run!!.totalDistanceMeters / 1000.0 * 1000.0).toLong()
                    } ?: (run!!.endedAt - run!!.startedAt),
                    paceSecondsPerKm = run!!.averagePaceSecondsPerKm,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it.take(MAX_CAPTION_CHARS) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Caption (optional)") },
                    supportingText = { Text("${caption.length}/$MAX_CAPTION_CHARS") },
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(18.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            enabled = !busy && selectedPhotos.size < 3,
                            modifier = Modifier.tapFeedback(),
                            colors = mirrorOutlinedButtonColors()
                        ) {
                            Icon(Icons.Default.AddAPhoto, contentDescription = null)
                            Text("Add photos (optional)", modifier = Modifier.padding(start = 8.dp))
                        }
                        Text("${selectedPhotos.size}/3", modifier = Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selectedPhotos.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            selectedPhotos.forEachIndexed { index, uri ->
                                Box(Modifier.size(96.dp)) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Selected run photo ${index + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                                    )
                                    IconButton(
                                        onClick = { selectedPhotos = selectedPhotos.filterIndexed { photoIndex, _ -> photoIndex != index } },
                                        modifier = Modifier.align(Alignment.TopEnd).size(30.dp)
                                            .background(MaterialTheme.colorScheme.scrim, CircleShape).tapFeedback()
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove photo", tint = MaterialTheme.colorScheme.onPrimary)
                                    }
                                }
                            }
                        }
                        Text(
                            "Photos are compressed and stored with this public post.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (preview != null && !hasRoute) {
                    Text(
                        preview?.error ?: "This run has no recorded GPS route to share. Only runs with a route and distance can be posted.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (profile == null) {
                    Text(
                        "Finish your cloud profile before posting publicly.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                failure?.let { publishFailure ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Could not publish this run", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                            Text("Step: ${publishFailure.step}", color = MaterialTheme.colorScheme.onErrorContainer)
                            Text("Firestore/error code: ${publishFailure.errorCode}", color = MaterialTheme.colorScheme.onErrorContainer)
                            Text(publishFailure.message, color = MaterialTheme.colorScheme.onErrorContainer)
                            TextButton(onClick = {
                                clipboardManager.setText(AnnotatedString(buildSocialDiagnostics("Post run", uid, publishFailure)))
                                Toast.makeText(context, "Diagnostic details copied", Toast.LENGTH_SHORT).show()
                            }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null)
                                Text("Copy details", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
                Text(
                    "Shared run · visibility follows your account privacy setting. Your original run stays saved in this device’s Room database.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            failure = null
                            try {
                                socialViewModel.publishRun(context, uid, run!!, points, caption, selectedPhotos)
                                onPosted()
                            } catch (exception: Exception) {
                                failure = (exception as? SocialActionException)?.failure ?: SocialActionFailure(
                                    step = "Prepare publish request",
                                    errorCode = (exception as? FirebaseFirestoreException)?.code?.name ?: "CLIENT_ERROR",
                                    message = exception.localizedMessage ?: "Could not publish this run."
                                )
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && hasRoute && profile != null && caption.length <= MAX_CAPTION_CHARS,
                    modifier = Modifier.fillMaxWidth().height(54.dp).tapFeedback()
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text("Post run publicly", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun PublicRunPostCard(
    post: PublicRunPost,
    uid: String,
    socialViewModel: SocialViewModel,
    onOpen: () -> Unit,
    onOpenRoute: () -> Unit = onOpen
) {
    val shareRun = rememberShareRun()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val likedFlow = remember(post.id, uid) { socialViewModel.observeLiked(post.id, uid) }
    val liked by likedFlow.collectAsStateWithLifecycle(initialValue = false)
    val photosFlow = remember(post.id, post.photoCount) {
        if (post.photoCount > 0) socialViewModel.observePhotoThumbnails(post.id)
        else flowOf(FirestoreListState<PublicPostPhotoThumbnail>(loading = false))
    }
    val photosState by photosFlow.collectAsStateWithLifecycle(initialValue = FirestoreListState())
    var likeBusy by remember(post.id) { mutableStateOf(false) }
    var actionError by remember(post.id) { mutableStateOf<String?>(null) }
    var photoPagerStart by remember(post.id) { mutableStateOf<Int?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(Modifier.fillMaxWidth().personLink(post.authorUid), verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(
                    displayName = post.authorDisplayName,
                    avatarUrl = post.authorAvatarUrl,
                    avatarBase64 = post.authorAvatarBase64,
                    modifier = Modifier.size(44.dp)
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(post.authorDisplayName, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text(postActivityMetadata(post), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }

            Text(postTitle(post), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            RunSummaryCard(
                distanceMeters = post.distanceMeters,
                durationMillis = post.durationMillis,
                paceSecondsPerKm = post.averagePaceSecondsPerKm,
                modifier = Modifier.fillMaxWidth()
            )
            PublicPostMediaRow(
                post = post,
                photos = photosState.items,
                photosLoading = photosState.loading,
                photosError = photosState.error,
                onOpenRoute = onOpenRoute,
                onOpenPhoto = { photoPagerStart = it },
                height = 184.dp
            )
            if (post.caption.isNotBlank()) Text(post.caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            val openComments = commentPanel(post, uid)
            PostEngagementCountRow(post.id, socialViewModel, liked to post.discussionAt, openComments)
            PostActionButtons(
                liked = liked,
                likeBusy = likeBusy,
                onLike = {
                    if (!likeBusy) scope.launch {
                        likeBusy = true
                        actionError = null
                        try {
                            socialViewModel.toggleLike(post.id, uid)
                        } catch (exception: Exception) {
                            actionError = exception.localizedMessage ?: "Could not update like."
                        } finally {
                            likeBusy = false
                        }
                    }
                },
                onComment = openComments,
                onShare = { shareRun(post) }
            )
            actionError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (photoPagerStart != null) {
        PostPhotoFullscreenViewer(post.id, photoPagerStart ?: 0, socialViewModel) { photoPagerStart = null }
    }
}

@Composable
private fun PublicPostMediaRow(
    post: PublicRunPost,
    photos: List<PublicPostPhotoThumbnail>,
    photosLoading: Boolean,
    onOpenRoute: () -> Unit,
    onOpenPhoto: (Int) -> Unit,
    height: androidx.compose.ui.unit.Dp,
    photosError: String? = null
) {
    val firstPhoto = photos.firstOrNull()
    if (post.photoCount > 0) {
        Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                    .tapFeedback().clickable(onClick = onOpenRoute)
            ) {
                RouteThumbnailImage(post.routeThumbnailBase64, Modifier.fillMaxSize())
            }
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                    .tapFeedback().clickable(enabled = firstPhoto != null, onClick = { onOpenPhoto(0) })
            ) {
                if (firstPhoto != null) {
                    PostPhotoThumbnailImage(firstPhoto, Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        Text(
                            if (photosLoading) "Loading photo…" else photoUnavailableLabel(photosError),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                val extraPhotos = (post.photoCount - 1).coerceAtLeast(0)
                if (extraPhotos > 0) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        contentColor = Color.White
                    ) {
                        Text("+$extraPhotos", modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    } else {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.55f).clip(RoundedCornerShape(16.dp))
                .tapFeedback().clickable(onClick = onOpenRoute)
        ) {
            RouteThumbnailImage(post.routeThumbnailBase64, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun PostEngagementCountRow(
    postId: String,
    socialViewModel: SocialViewModel,
    refreshKey: Any?,
    openComments: () -> Unit
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var counts by remember(postId) { mutableStateOf<PostEngagementCounts?>(null) }
    var errorCode by remember(postId) { mutableStateOf<String?>(null) }
    var resumeRevision by remember(postId) { mutableStateOf(0) }
    DisposableEffect(lifecycle, postId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeRevision += 1
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(postId, refreshKey, resumeRevision) {
        try {
            counts = socialViewModel.getEngagementCounts(postId)
            errorCode = null
        } catch (exception: Exception) {
            counts = null
            errorCode = (exception as? FirebaseFirestoreException)?.code?.name ?: "CLIENT_ERROR"
        }
    }
    val label = counts?.let { "${it.likes} likes  ·  ${it.comments} comments" }
        ?: errorCode?.let { "Counts unavailable · $it" }
        ?: "Loading counts…"
    Text(label, modifier = Modifier.tapFeedback().clickable(onClick = openComments).padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
}

private fun photoUnavailableLabel(error: String?): String = when {
    error?.contains("PERMISSION_DENIED", ignoreCase = true) == true ||
        error?.contains("permission", ignoreCase = true) == true -> "Photo access denied · update Firestore rules"
    error != null -> "Photo failed to load · open run details"
    else -> "Photo missing from post"
}

@Composable
private fun PostActionButtons(
    liked: Boolean,
    likeBusy: Boolean,
    onLike: () -> Unit,
    onComment: () -> Unit,
    onShare: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onLike, enabled = !likeBusy, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
            if (likeBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, contentDescription = null,
                tint = if (liked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
            Text(if (liked) "Liked" else "Like", modifier = Modifier.padding(start = 5.dp))
        }
        TextButton(onClick = onComment, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
            Icon(Icons.Outlined.Comment, contentDescription = null)
            Text("Comment", modifier = Modifier.padding(start = 5.dp))
        }
        TextButton(onClick = onShare, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
            Icon(Icons.Outlined.Share, contentDescription = null)
            Text("Share", modifier = Modifier.padding(start = 5.dp))
        }
    }
}

@Composable
fun PostPhotoPagerDialog(photos: List<PublicPostPhoto>, initialPage: Int, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, (photos.size - 1).coerceAtLeast(0))) {
                photos.size
            }
            Box(Modifier.fillMaxSize()) {
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), key = { photos[it].id }) { index ->
                    PostPhotoImage(photos[index], Modifier.fillMaxSize())
                }
                IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).tapFeedback()) {
                    Icon(Icons.Default.Close, contentDescription = "Close photo", tint = Color.White)
                }
                if (photos.size > 1) {
                    Text(
                        "${pagerState.currentPage + 1} / ${photos.size}",
                        color = Color.White,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun PostPhotoFullscreenViewer(
    postId: String,
    initialIndex: Int,
    socialViewModel: SocialViewModel,
    onDismiss: () -> Unit
) {
    val flow = remember(postId) { socialViewModel.observePhotos(postId) }
    val state by flow.collectAsStateWithLifecycle(initialValue = FirestoreListState())
    when {
        state.loading -> Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }
        state.items.isNotEmpty() -> PostPhotoPagerDialog(state.items, initialIndex, onDismiss)
        else -> Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.error ?: "Photo is unavailable.")
                        TextButton(onClick = onDismiss) { Text("Close", color = Color.White) }
                    }
                }
            }
        }
    }
}

@Composable
fun RunRouteThumbnail(base64: String, modifier: Modifier = Modifier) {
    RouteThumbnailImage(base64, modifier)
}

@Composable
private fun RouteThumbnailImage(base64: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = base64) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                decodeSampledBitmap(bytes, ROUTE_PREVIEW_MAX_SIDE)
            }.getOrNull()
        }
    }
    val loadedBitmap = bitmap
    DisposableEffect(loadedBitmap) { onDispose { loadedBitmap?.recycle() } }
    if (loadedBitmap != null) {
        Image(loadedBitmap.asImageBitmap(), contentDescription = "Run route thumbnail", contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Text("Route preview unavailable", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RunSummaryCard(
    distanceMeters: Double,
    durationMillis: Long,
    paceSecondsPerKm: Double,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            RunStat("DISTANCE", String.format(Locale.US, "%.2f km", distanceMeters / 1000.0))
            RunStat("PACE", formatPace(paceSecondsPerKm))
            RunStat("TIME", formatDuration(durationMillis))
        }
    }
}

@Composable
private fun RunStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun PublicRunDetailsScreen(
    postId: String,
    uid: String,
    socialViewModel: SocialViewModel,
    onBack: () -> Unit,
    onOpenRoute: () -> Unit
) {
    val shareRun = rememberShareRun()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val postFlow = remember(postId) { socialViewModel.observePost(postId) }
    val postState by postFlow.collectAsStateWithLifecycle(initialValue = com.mirrorwalk.data.FirestoreDocumentState())
    val photosFlow = remember(postId) { socialViewModel.observePhotos(postId) }
    val photosState by photosFlow.collectAsStateWithLifecycle(initialValue = FirestoreListState())
    val thumbnailsFlow = remember(postId) { socialViewModel.observePhotoThumbnails(postId) }
    val thumbnailsState by thumbnailsFlow.collectAsStateWithLifecycle(initialValue = FirestoreListState())
    val likedFlow = remember(postId, uid) { socialViewModel.observeLiked(postId, uid) }
    val liked by likedFlow.collectAsStateWithLifecycle(initialValue = false)
    var interactionError by remember { mutableStateOf<String?>(null) }
    var photoPagerStart by remember(postId) { mutableStateOf<Int?>(null) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background
    ) { insets ->
        LazyColumn(
            Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.tapFeedback()) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                    Text("Public run", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
            }
            val post = postState.item
            if (postState.loading) {
                item { Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else if (post == null) {
                item {
                    Text(
                        postState.error ?: "This post was deleted or does not exist.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                item {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth().personLink(post.authorUid), verticalAlignment = Alignment.CenterVertically) {
                                ProfileAvatar(post.authorDisplayName, post.authorAvatarUrl, post.authorAvatarBase64, Modifier.size(48.dp))
                                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                    Text(post.authorDisplayName, fontWeight = FontWeight.Bold)
                                    Text(postActivityMetadata(post), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text(postTitle(post), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            RunSummaryCard(post.distanceMeters, post.durationMillis, post.averagePaceSecondsPerKm, Modifier.fillMaxWidth())
                            PublicPostMediaRow(
                                post = post,
                                photos = thumbnailsState.items,
                                photosLoading = thumbnailsState.loading,
                                photosError = thumbnailsState.error,
                                onOpenRoute = onOpenRoute,
                                onOpenPhoto = { photoPagerStart = it },
                                height = 300.dp
                            )
                            if (post.caption.isNotBlank()) {
                                Text(post.caption, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                            }
                            val openComments = commentPanel(post, uid)
            PostEngagementCountRow(post.id, socialViewModel, liked to post.discussionAt, openComments)
                            PostActionButtons(
                                liked = liked,
                                likeBusy = false,
                                onLike = {
                                    scope.launch {
                                        interactionError = null
                                        runCatching { socialViewModel.toggleLike(post.id, uid) }
                                            .onFailure { interactionError = it.localizedMessage ?: "Could not update like." }
                                    }
                                },
                                onComment = openComments,
                                onShare = { shareRun(post) }
                            )
                        }
                    }
                }
                val photoLoadError = photosState.error ?: thumbnailsState.error
                if (photoLoadError != null) {
                    item {
                        Text("Run photos could not be loaded: $photoLoadError", color = MaterialTheme.colorScheme.error)
                    }
                }
                interactionError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
    val postForPhotos = postState.item
    if (photoPagerStart != null && postForPhotos != null && photosState.items.isNotEmpty()) {
        PostPhotoPagerDialog(photosState.items, photoPagerStart ?: 0) { photoPagerStart = null }
    }
}

@Composable
fun PublicRouteMapScreen(
    postId: String,
    socialViewModel: SocialViewModel,
    onBack: () -> Unit
) {
    val chunksFlow = remember(postId) { socialViewModel.observeRouteChunks(postId) }
    val chunksState by chunksFlow.collectAsStateWithLifecycle(initialValue = FirestoreListState())
    val points = remember(chunksState.items) {
        chunksState.items.sortedBy { it.sequence }.flatMap { chunk ->
            chunk.points.mapNotNull { point ->
                val latitude = (point["lat"] as? Number)?.toDouble() ?: return@mapNotNull null
                val longitude = (point["lng"] as? Number)?.toDouble() ?: return@mapNotNull null
                val timestamp = (point["time"] as? Number)?.toLong() ?: 0L
                if (!latitude.isFinite() || !longitude.isFinite() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
                    null
                } else {
                    RecordedPoint(latitude, longitude, timestamp)
                }
            }
        }
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.tapFeedback()) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
                Text("Run route", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            when {
                chunksState.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                chunksState.error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(chunksState.error ?: "Could not load this route.", color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                }
                points.size < 2 -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("This post does not contain a complete GPS route.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                else -> RouteMap(
                    points = points,
                    myLocation = false,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    fitRoute = true
                )
            }
        }
    }
}

@Composable
fun MyPublicPostsScreen(
    uid: String,
    socialViewModel: SocialViewModel,
    onBack: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenRoute: (String) -> Unit,
    onPostDeleted: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val flow = remember(uid) { socialViewModel.observeUserPosts(uid) }
    val state by flow.collectAsStateWithLifecycle(initialValue = FirestoreListState())
    var postToDelete by remember { mutableStateOf<PublicRunPost?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteFailure by remember { mutableStateOf<SocialActionFailure?>(null) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.tapFeedback()) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                Text("Your public activity", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(state.error ?: "Could not load public runs.", color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                }
                else -> {
                    deleteFailure?.let { failure ->
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Could not delete this run", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                                Text("Step: ${failure.step} · Code: ${failure.errorCode}", color = MaterialTheme.colorScheme.onErrorContainer)
                                Text(failure.message, color = MaterialTheme.colorScheme.onErrorContainer)
                                TextButton(onClick = {
                                    clipboardManager.setText(AnnotatedString(buildSocialDiagnostics("Delete post", uid, failure)))
                                    Toast.makeText(context, "Diagnostic details copied", Toast.LENGTH_SHORT).show()
                                }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) { Text("Copy details") }
                            }
                        }
                    }
                    if (state.items.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text("No shared runs yet. Post a saved run to see it here.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(state.items, key = { it.id }) { post ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    PublicRunPostCard(
                                        post = post,
                                        uid = uid,
                                        socialViewModel = socialViewModel,
                                        onOpen = { onOpenPost(post.id) },
                                        onOpenRoute = { onOpenRoute(post.id) }
                                    )
                                    if (post.authorUid == uid) {
                                        TextButton(
                                            onClick = { deleteFailure = null; postToDelete = post },
                                            enabled = !deleting,
                                            modifier = Modifier.tapFeedback(),
                                            colors = mirrorTextButtonColors()
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = null)
                                            Text("Delete this post", modifier = Modifier.padding(start = 6.dp))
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
    postToDelete?.let { post ->
        AlertDialog(
            onDismissRequest = { if (!deleting) postToDelete = null },
            title = { Text("Delete public run?") },
            text = { Text("This removes the post, route, photos, likes, comments, and its activity count. Your original run remains on this device.") },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    modifier = Modifier.tapFeedback(),
                    colors = mirrorTextButtonColors(),
                    onClick = {
                        scope.launch {
                            deleting = true
                            deleteFailure = null
                            try {
                                socialViewModel.deleteOwnPost(uid, post.id)
                                postToDelete = null
                                onPostDeleted()
                            } catch (exception: Exception) {
                                deleteFailure = (exception as? SocialActionException)?.failure ?: SocialActionFailure(
                                    step = "Delete post",
                                    errorCode = (exception as? FirebaseFirestoreException)?.code?.name ?: "CLIENT_ERROR",
                                    message = exception.localizedMessage ?: "Could not delete this public run."
                                )
                            } finally {
                                deleting = false
                            }
                        }
                    }
                ) { if (deleting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Delete") }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { postToDelete = null }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun CompactPublicActivity(
    post: PublicRunPost,
    uid: String,
    socialViewModel: SocialViewModel,
    onClick: () -> Unit,
    onOpenRoute: () -> Unit
) {
    val shareRun = rememberShareRun()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val likedFlow = remember(post.id, uid) { socialViewModel.observeLiked(post.id, uid) }
    val liked by likedFlow.collectAsStateWithLifecycle(initialValue = false)
    var likeBusy by remember(post.id) { mutableStateOf(false) }
    var actionError by remember(post.id) { mutableStateOf<String?>(null) }
    val photosFlow = remember(post.id, post.photoCount) {
        if (post.photoCount > 0) socialViewModel.observePhotoThumbnails(post.id)
        else flowOf(FirestoreListState<PublicPostPhotoThumbnail>(loading = false))
    }
    val photosState by photosFlow.collectAsStateWithLifecycle(initialValue = FirestoreListState())
    var photoPagerStart by remember(post.id) { mutableStateOf<Int?>(null) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().personLink(post.authorUid), verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(
                    displayName = post.authorDisplayName,
                    avatarUrl = post.authorAvatarUrl,
                    avatarBase64 = post.authorAvatarBase64,
                    modifier = Modifier.size(34.dp)
                )
                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                    Text(post.authorDisplayName, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(postActivityMetadata(post), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(postTitle(post), fontWeight = FontWeight.Bold, maxLines = 1)
            RunSummaryCard(post.distanceMeters, post.durationMillis, post.averagePaceSecondsPerKm, Modifier.fillMaxWidth())
            PublicPostMediaRow(
                post, photosState.items, photosState.loading, onOpenRoute,
                onOpenPhoto = { photoPagerStart = it }, height = 112.dp
            )
            if (post.caption.isNotBlank()) Text(post.caption, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            val openComments = commentPanel(post, uid)
            PostEngagementCountRow(post.id, socialViewModel, liked to post.discussionAt, openComments)
            PostActionButtons(
                liked = liked,
                likeBusy = likeBusy,
                onLike = {
                    if (!likeBusy) scope.launch {
                        likeBusy = true
                        actionError = null
                        try {
                            socialViewModel.toggleLike(post.id, uid)
                        } catch (exception: Exception) {
                            actionError = exception.localizedMessage ?: "Could not update like."
                        } finally {
                            likeBusy = false
                        }
                    }
                },
                onComment = openComments,
                onShare = { shareRun(post) }
            )
            actionError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (photoPagerStart != null) {
        PostPhotoFullscreenViewer(post.id, photoPagerStart ?: 0, socialViewModel) { photoPagerStart = null }
    }
}

@Composable
fun PostPhotoImage(photo: PublicPostPhoto, modifier: Modifier = Modifier) {
    AsyncBlobImage(photo.image ?: photo.thumbnail, DETAIL_PHOTO_MAX_SIDE, ContentScale.Fit, modifier)
}

@Composable
fun PostPhotoThumbnailImage(photo: PublicPostPhotoThumbnail, modifier: Modifier = Modifier) {
    AsyncBlobImage(photo.thumbnail, POST_PHOTO_THUMBNAIL_MAX_SIDE, ContentScale.Crop, modifier)
}

@Composable
private fun AsyncBlobImage(blob: Blob?, maxSide: Int, scale: ContentScale, modifier: Modifier) {
    val decoded by produceState(PhotoBitmapState(loading = blob != null, bitmap = null), blob, maxSide) {
        value = PhotoBitmapState(loading = blob != null, bitmap = null)
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = blob?.toBytes() ?: return@runCatching null
                decodeSampledBitmap(bytes, maxSide)
            }.getOrNull()
        }
        value = PhotoBitmapState(loading = false, bitmap = bitmap)
    }
    val loadedBitmap = decoded.bitmap
    DisposableEffect(loadedBitmap) { onDispose { loadedBitmap?.recycle() } }
    when {
        loadedBitmap != null -> Image(
            loadedBitmap.asImageBitmap(),
            contentDescription = "Photo from this run",
            contentScale = scale,
            modifier = modifier
        )
        decoded.loading -> Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        else -> Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Text(
                if (blob == null) "No image bytes" else "Image data could not be decoded",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun decodeSampledBitmap(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxSide || bounds.outHeight / sampleSize > maxSide) sampleSize *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

private const val ROUTE_PREVIEW_MAX_SIDE = 512
private const val POST_PHOTO_THUMBNAIL_MAX_SIDE = 512
private const val DETAIL_PHOTO_MAX_SIDE = 2048

private fun formatDuration(millis: Long): String {
    val totalSeconds = millis.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(Locale.US, "%d:%02d", minutes, seconds)
}

private fun formatPace(secondsPerKm: Double): String {
    if (secondsPerKm <= 0.0 || !secondsPerKm.isFinite()) return "—"
    val seconds = secondsPerKm.toInt()
    return String.format(Locale.US, "%d:%02d /km", seconds / 60, seconds % 60)
}

private fun postActivityMetadata(post: PublicRunPost): String {
    val activityDate = post.startedAt?.toDate() ?: post.createdAt?.toDate()
    val dateLabel = activityDate?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(it) }
    return if (dateLabel == null) "Run" else "$dateLabel · Run"
}

private fun postTitle(post: PublicRunPost): String {
    post.caption.lineSequence().firstOrNull()?.trim()?.takeIf(String::isNotBlank)?.let { return it }
    val activityDate = post.startedAt?.toDate() ?: post.createdAt?.toDate() ?: return "Run"
    val hour = Calendar.getInstance().apply { time = activityDate }.get(Calendar.HOUR_OF_DAY)
    return if (hour in 4..11) "Morning Run" else "Evening Run"
}

private fun buildSocialDiagnostics(
    action: String,
    uid: String,
    failure: SocialActionFailure
): String {
    val currentUser = FirebaseAuth.getInstance().currentUser
    val projectId = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull() ?: "unknown"
    val shortUid = if (uid.length <= 8) uid else "${uid.take(4)}…${uid.takeLast(4)}"
    val cleanMessage = failure.message.replace('\n', ' ').take(500)
    return buildString {
        appendLine("MirrorWalk diagnostic details")
        appendLine("Action: $action")
        appendLine("App version: ${BuildConfig.VERSION_NAME}")
        appendLine("Build number: ${BuildConfig.VERSION_CODE}")
        appendLine("Firebase project ID: $projectId")
        appendLine("Firestore database: default")
        appendLine("Signed in: ${currentUser != null}")
        appendLine("User ID (short): $shortUid")
        appendLine("Failing step: ${failure.step}")
        appendLine("Error code: ${failure.errorCode}")
        appendLine("Error message: $cleanMessage")
    }
}

private const val MAX_CAPTION_CHARS = 280
private const val MAX_COMMENT_CHARS = 500
