package com.mirrorwalk.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.IgnoreExtraProperties

object SocialCollections {
    const val USERS = "users"
    const val USERNAMES = "usernames"
    const val FOLLOWS = "follows"
    const val POSTS = "posts"
    const val LIKES = "likes"
    const val COMMENTS = "comments"
}

@IgnoreExtraProperties
data class UserProfile(
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val bio: String = "",
    val avatarUrl: String? = null,
    val avatarBase64: String? = null,
    val bannerBase64: String? = null,
    /** Number of publicly shared activities; the post flow updates this in a transaction. */
    val activityCount: Long = 0L,
    /** Last public post created with the activity counter in the same transaction. */
    val lastActivityPostId: String? = null,
    /** Updated only with follow-edge transactions; profile edits preserve this value. */
    val followerCount: Long = 0L,
    /** Updated only with follow-edge transactions; profile edits preserve this value. */
    val followingCount: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class FollowEdge(
    val followerUid: String = "",
    val followedUid: String = "",
    val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class PublicRunPost(
    val id: String = "",
    val authorUid: String = "",
    val authorDisplayName: String = "",
    val authorUsername: String = "",
    val authorAvatarUrl: String? = null,
    val authorAvatarBase64: String? = null,
    val discussionAt: Timestamp? = null,
    val localRunId: Long = 0L,
    val startedAt: Timestamp? = null,
    val endedAt: Timestamp? = null,
    val distanceMeters: Double = 0.0,
    val durationMillis: Long = 0L,
    val averagePaceSecondsPerKm: Double = 0.0,
    val routePointCount: Int = 0,
    val routeChunkCount: Int = 0,
    val photoCount: Int = 0,
    val caption: String = "",
    val visibility: String = "public",
    val routeThumbnailBase64: String = "",
    val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class PublicPostPhoto(
    val id: String = "",
    val sequence: Int = 0,
    val image: Blob? = null,
    val thumbnail: Blob? = null,
    val contentType: String = "image/jpeg"
)

@IgnoreExtraProperties
data class PublicPostPhotoThumbnail(
    val id: String = "",
    val sequence: Int = 0,
    val thumbnail: Blob? = null
)

data class ProfilePhotoItem(
    val postId: String = "",
    val postCreatedAt: Timestamp? = null,
    val photo: PublicPostPhotoThumbnail = PublicPostPhotoThumbnail()
)

data class PostEngagementCounts(
    val likes: Long,
    val comments: Long
)

@IgnoreExtraProperties
data class PublicRouteChunk(
    val sequence: Int = 0,
    val points: List<Map<String, Any>> = emptyList()
)

@IgnoreExtraProperties
data class PublicRunComment(
    val id: String = "",
    val authorUid: String = "",
    val authorDisplayName: String = "",
    val authorUsername: String = "",
    val text: String = "",
    val createdAt: Timestamp? = null,
    val parentId: String? = null,
    val rootId: String? = null,
    val replyToUsername: String? = null,
    val likedBy: List<String> = emptyList()
)

data class FirestoreListState<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null
)

data class FirestoreDocumentState<T>(
    val item: T? = null,
    val loading: Boolean = true,
    val error: String? = null
)

data class SocialActionFailure(
    val step: String,
    val errorCode: String,
    val message: String
)

class SocialActionException(
    val failure: SocialActionFailure,
    cause: Throwable? = null
) : Exception("${failure.step} failed [${failure.errorCode}]: ${failure.message}", cause)

fun isValidUsername(username: String): Boolean =
    username.matches(Regex("^[a-z0-9_]{3,20}$"))
