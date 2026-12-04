package com.mirrorwalk.data

import android.net.Uri
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ListenerRegistration
import com.mirrorwalk.data.SocialActionException
import com.mirrorwalk.data.SocialActionFailure
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Date

class SocialRepository {
    private val firestore = FirebaseFirestore.getInstance(FIRESTORE_DATABASE_ID)
    private val posts = firestore.collection(SocialCollections.POSTS)

    fun observePublicPosts(): Flow<FirestoreListState<PublicRunPost>> = observeQuery(
        posts.whereEqualTo("visibility", VISIBILITY_PUBLIC)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(FEED_LIMIT)
    ) { document -> document.toObject(PublicRunPost::class.java)?.copy(id = document.id) }

    fun observeUserPosts(uid: String): Flow<FirestoreListState<PublicRunPost>> = observeQuery(
        posts.whereEqualTo("authorUid", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(PROFILE_POST_LIMIT)
    ) { document -> document.toObject(PublicRunPost::class.java)?.copy(id = document.id) }

    /** Query used by a future public profile; callers must only render this for signed-in viewers. */
    fun observePublicUserPosts(uid: String): Flow<FirestoreListState<PublicRunPost>> = observeQuery(
        posts.whereEqualTo("authorUid", uid)
            .whereEqualTo("visibility", VISIBILITY_PUBLIC)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(PROFILE_POST_LIMIT)
    ) { document -> document.toObject(PublicRunPost::class.java)?.copy(id = document.id) }

    fun observePost(postId: String): Flow<FirestoreDocumentState<PublicRunPost>> = callbackFlow {
        val registration = posts.document(postId).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, exception ->
            when {
                exception != null -> trySend(FirestoreDocumentState(error = when (exception.code) {
                    com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                        "This post is private, deleted, or unavailable to your account."
                    else -> "Could not load this post. Check your connection and reopen the link."
                }, loading = false))
                snapshot?.metadata?.isFromCache == true -> trySend(FirestoreDocumentState<PublicRunPost>(loading = true))
                snapshot == null || !snapshot.exists() -> trySend(FirestoreDocumentState(loading = false))
                else -> trySend(
                    FirestoreDocumentState(
                        item = snapshot.toObject(PublicRunPost::class.java)?.copy(id = snapshot.id),
                        loading = false
                    )
                )
            }
        }
        awaitClose { registration.remove() }
    }

    fun observeRouteChunks(postId: String): Flow<FirestoreListState<PublicRouteChunk>> = observeQuery(
        posts.document(postId).collection(ROUTE_CHUNKS).orderBy("sequence")
    ) { document -> document.toObject(PublicRouteChunk::class.java) }

    fun observePhotos(postId: String): Flow<FirestoreListState<PublicPostPhoto>> = observeQuery(
        posts.document(postId).collection(PHOTOS).orderBy("sequence")
    ) { document -> document.toObject(PublicPostPhoto::class.java)?.copy(id = document.id) }

    /** Grid/feed path: query only thumbnail documents, with a sampled original fallback for older posts. */
    fun observePhotoThumbnails(postId: String): Flow<FirestoreListState<PublicPostPhotoThumbnail>> = callbackFlow {
        val post = posts.document(postId)
        var fallbackRegistration: ListenerRegistration? = null
        var thumbnailFailure: Throwable? = null
        fun watchOriginalPhotos() {
            if (fallbackRegistration != null) return
            Log.w(TAG, "Photo thumbnail read failed for post=$postId; trying original photo documents", thumbnailFailure)
            fallbackRegistration = post.collection(PHOTOS).orderBy("sequence")
                .addSnapshotListener(MetadataChanges.INCLUDE) { photos, photoError ->
                    when {
                        photoError != null -> trySend(
                            FirestoreListState(
                                error = "Thumbnail and original photo reads failed. ${photoError.localizedMessage ?: photoError.javaClass.simpleName}",
                                loading = false
                            )
                        )
                        photos?.metadata?.isFromCache == true -> trySend(FirestoreListState())
                photos == null -> trySend(
                            FirestoreListState(error = "Firestore returned no result for the post photos.", loading = false)
                        )
                        else -> {
                            val previews = photos.documents.mapNotNull { document ->
                                runCatching {
                                    document.toObject(PublicPostPhoto::class.java)?.let { photo ->
                                        PublicPostPhotoThumbnail(
                                            id = document.id,
                                            sequence = photo.sequence,
                                            thumbnail = photo.thumbnail ?: photo.image
                                        )
                                    }
                                }.getOrNull()
                            }.filter { it.thumbnail != null }
                            val missingPhotoMessage = if (previews.isEmpty() && thumbnailFailure != null) {
                                "Thumbnail access failed and this post has no readable original photo. ${thumbnailFailure?.localizedMessage.orEmpty()}"
                            } else null
                            trySend(FirestoreListState(items = previews, error = missingPhotoMessage, loading = false))
                        }
                    }
                }
        }
        val thumbnailRegistration = post.collection(PHOTO_THUMBNAILS).orderBy("sequence")
            .addSnapshotListener(MetadataChanges.INCLUDE) { thumbnails, thumbnailError ->
                when {
                    thumbnailError != null -> {
                        thumbnailFailure = thumbnailError
                        watchOriginalPhotos()
                    }
                    thumbnails?.metadata?.isFromCache == true -> trySend(FirestoreListState())
                thumbnails == null -> {
                        thumbnailFailure = IllegalStateException("Firestore returned no result for the photo thumbnails.")
                        watchOriginalPhotos()
                    }
                    thumbnails.isEmpty -> watchOriginalPhotos()
                    else -> {
                        val previews = thumbnails.documents.mapNotNull { document ->
                            runCatching {
                                document.toObject(PublicPostPhotoThumbnail::class.java)?.copy(id = document.id)
                            }.getOrNull()
                        }
                        if (previews.size != thumbnails.size() || previews.any { it.thumbnail == null }) {
                            thumbnailFailure = IllegalStateException("One or more thumbnail documents contain no image bytes.")
                            watchOriginalPhotos()
                        } else {
                            fallbackRegistration?.remove()
                            fallbackRegistration = null
                            trySend(FirestoreListState(items = previews, loading = false))
                        }
                    }
                }
            }
        awaitClose {
            thumbnailRegistration.remove()
            fallbackRegistration?.remove()
        }
    }

    /**
     * Loads photos for the posts supplied by a profile query. Keeping the input as posts
     * makes this reusable for the current profile and future public profiles without
     * exposing private post paths or relying on a collection-group query.
     */
    suspend fun loadPhotosForPosts(profilePosts: List<PublicRunPost>): List<ProfilePhotoItem> = coroutineScope {
        val queryGate = Semaphore(8)
        profilePosts.asSequence()
            .filter { it.photoCount > 0 && it.id.isNotBlank() }
            .distinctBy { it.id }
            .map { post ->
                async {
                    queryGate.withPermit {
                        val thumbnailDocuments = try {
                            posts.document(post.id).collection(PHOTO_THUMBNAILS)
                                .orderBy("sequence")
                                .limit(MAX_POST_PHOTOS.toLong())
                                .get(Source.SERVER)
                                .await()
                                .documents
                        } catch (exception: Exception) {
                            Log.w(
                                TAG,
                                "Profile thumbnail read failed for post=${post.id}; trying original photos. " +
                                    "code=${(exception as? FirebaseFirestoreException)?.code ?: "CLIENT_ERROR"}",
                                exception
                            )
                            emptyList()
                        }
                        val thumbnailItems = thumbnailDocuments.mapNotNull { doc ->
                            runCatching {
                                doc.toObject(PublicPostPhotoThumbnail::class.java)?.copy(id = doc.id)
                            }.getOrNull()
                        }
                        val hasUsableThumbnails = thumbnailItems.isNotEmpty() && thumbnailItems.all { it.thumbnail != null }
                        val photoItems = if (hasUsableThumbnails) thumbnailItems else {
                            posts.document(post.id).collection(PHOTOS)
                                .orderBy("sequence").limit(MAX_POST_PHOTOS.toLong()).get(Source.SERVER).await().documents
                                .mapNotNull { doc ->
                                    runCatching {
                                        doc.toObject(PublicPostPhoto::class.java)?.let { photo ->
                                            PublicPostPhotoThumbnail(id = doc.id, sequence = photo.sequence, thumbnail = photo.thumbnail ?: photo.image)
                                        }
                                    }.getOrNull()
                                }
                        }
                        photoItems.filter { it.thumbnail != null }.map { photo ->
                            ProfilePhotoItem(postId = post.id, postCreatedAt = post.createdAt, photo = photo)
                        }
                    }
                }
            }
            .toList()
            .awaitAll()
            .flatten()
            .sortedWith(
                compareByDescending<ProfilePhotoItem> { it.postCreatedAt?.toDate()?.time ?: Long.MIN_VALUE }
                    .thenBy { it.photo.sequence }
            )
    }

    suspend fun getEngagementCounts(postId: String): PostEngagementCounts {
        val post = posts.document(postId)
        val likes = post.collection(LIKES).count().get(AggregateSource.SERVER).await().count
        val comments = post.collection(COMMENTS).count().get(AggregateSource.SERVER).await().count
        return PostEngagementCounts(likes = likes, comments = comments)
    }

    fun observeComments(postId: String): Flow<FirestoreListState<PublicRunComment>> = observeQuery(
        posts.document(postId).collection(COMMENTS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(COMMENT_LIMIT)
    ) { document -> document.toObject(PublicRunComment::class.java)?.copy(id = document.id) }

    fun observeLiked(postId: String, uid: String): Flow<Boolean> = callbackFlow {
        val registration = posts.document(postId).collection(LIKES).document(uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, _ -> trySend(snapshot?.exists() == true) }
        awaitClose { registration.remove() }
    }

    suspend fun publishRun(
        uid: String,
        run: RunEntity,
        points: List<RecordedPoint>,
        caption: String,
        thumbnailBase64: String,
        photos: List<ProcessedRunPhoto>
    ): String {
        require(run.id > 0L) { "This saved run has an invalid ID and cannot be posted." }
        require(points.size >= MIN_ROUTE_POINTS) { "This run has no GPS route to publish yet." }
        require(run.totalDistanceMeters.isFinite() && run.totalDistanceMeters > 0.0) {
            "This run has no valid recorded distance to publish."
        }
        require(run.endedAt >= run.startedAt) { "This run has an invalid start or finish time." }
        require(run.averagePaceSecondsPerKm.isFinite() && run.averagePaceSecondsPerKm >= 0.0) {
            "This run has an invalid average pace."
        }
        require(caption.length <= MAX_CAPTION_CHARS) { "Caption must be 280 characters or fewer." }
        require(thumbnailBase64.length in MIN_THUMBNAIL_BASE64_LENGTH..MAX_THUMBNAIL_BASE64_LENGTH) {
            "The route thumbnail is too large to publish. Please try again."
        }
        require(photos.size <= MAX_POST_PHOTOS) { "Choose up to $MAX_POST_PHOTOS photos." }
        require(photos.all { it.imageBytes.size <= MAX_PHOTO_BYTES }) { "A selected photo is too large. Choose another image." }
        require(photos.all { it.thumbnailBytes.size <= MAX_THUMBNAIL_PHOTO_BYTES }) { "A photo thumbnail is too large. Choose another image." }

        val routeChunks = points.chunked(ROUTE_POINTS_PER_CHUNK)
        // post + profile + route chunks + photos + (possible username reservation repair)
        require(routeChunks.size + (photos.size * 2) + 3 <= FIRESTORE_TRANSACTION_WRITE_LIMIT) {
            "This route is too large to publish in one post."
        }
        val signedInUser = FirebaseAuth.getInstance().currentUser
        check(signedInUser?.uid == uid) {
            "Your sign-in session changed. Sign in again before posting."
        }
        try {
            signedInUser.getIdToken(true).await()
        } catch (exception: Exception) {
            throw SocialActionException(
                SocialActionFailure(
                    step = "Refresh Firebase sign-in token",
                    errorCode = (exception as? FirebaseAuthException)?.errorCode ?: "AUTH_REFRESH_FAILED",
                    message = exception.message ?: "Firebase could not refresh the signed-in session."
                ),
                exception
            )
        }
        val postId = "${uid}_${run.id}"
        val postRef = posts.document(postId)
        val userRef = firestore.collection(SocialCollections.USERS).document(uid)
        val activeDurationMillis = run.activeMs ?: if (run.averagePaceSecondsPerKm > 0.0 && run.averagePaceSecondsPerKm.isFinite()) {
            (run.averagePaceSecondsPerKm * (run.totalDistanceMeters / 1000.0) * 1000.0).toLong()
        } else {
            (run.endedAt - run.startedAt).coerceAtLeast(0L)
        }

        return try {
            firestore.runTransaction { transaction ->
                val userSnapshot = transaction.get(userRef)
                check(userSnapshot.exists()) { "Complete your cloud profile before posting a run." }
                val profile = userSnapshot.toObject(UserProfile::class.java)
                    ?: error("Complete your cloud profile before posting a run.")
                check(profile.username.isNotBlank() && profile.displayName.isNotBlank()) {
                    "Complete your cloud profile before posting a run."
                }
                check(profile.displayName.length <= MAX_DISPLAY_NAME_CHARS && profile.bio.length <= MAX_BIO_CHARS) {
                    "Your saved profile has invalid details. Edit your profile before posting."
                }
                check(profile.avatarBase64 == null || profile.avatarBase64.length <= MAX_AVATAR_BASE64_LENGTH) {
                    "Your saved avatar is too large. Choose a smaller avatar before posting."
                }
                check(isValidUsername(profile.username)) {
                    "Your saved username is invalid. Edit your profile before posting."
                }

                // profileWriteIsValid() requires the username reservation to exist after
                // every profile update. Read it as part of this transaction and safely
                // restore a missing reservation. A conflicting reservation aborts.
                val usernameRef = firestore.collection(SocialCollections.USERNAMES).document(profile.username)
                val usernameReservation = transaction.get(usernameRef)
                if (usernameReservation.exists()) {
                    check(usernameReservation.getString("uid") == uid) {
                        "Your profile username is reserved by another account. Edit your profile before posting."
                    }
                }

                val postData = mapOf(
                    "authorUid" to uid,
                    "authorDisplayName" to profile.displayName,
                    "authorUsername" to profile.username,
                    "authorAvatarUrl" to profile.avatarUrl,
                    "authorAvatarBase64" to profile.avatarBase64,
                    "localRunId" to run.id,
                    "startedAt" to Timestamp(Date(run.startedAt)),
                    "endedAt" to Timestamp(Date(run.endedAt)),
                    "distanceMeters" to run.totalDistanceMeters,
                    "durationMillis" to activeDurationMillis,
                    "averagePaceSecondsPerKm" to run.averagePaceSecondsPerKm,
                    "routePointCount" to points.size,
                    "routeChunkCount" to routeChunks.size,
                    "photoCount" to photos.size,
                    "caption" to caption.trim(),
                    "visibility" to VISIBILITY_PUBLIC,
                    "routeThumbnailBase64" to thumbnailBase64,
                    "createdAt" to FieldValue.serverTimestamp()
                )

                // All transaction reads are complete before the first write.
                if (!usernameReservation.exists()) {
                    transaction.set(usernameRef, mapOf("uid" to uid))
                }
                transaction.set(postRef, postData)
                routeChunks.forEachIndexed { index, routeChunk ->
                    val chunkRef = postRef.collection(ROUTE_CHUNKS).document(index.toString().padStart(4, '0'))
                    val serializedPoints = routeChunk.map { point ->
                        mapOf("lat" to point.latitude, "lng" to point.longitude, "time" to point.timestamp)
                    }
                    transaction.set(chunkRef, mapOf("sequence" to index, "points" to serializedPoints))
                }
                photos.forEachIndexed { index, photo ->
                    val photoId = index.toString().padStart(2, '0')
                    val photoRef = postRef.collection(PHOTOS).document(photoId)
                    val thumbnailRef = postRef.collection(PHOTO_THUMBNAILS).document(photoId)
                    transaction.set(
                        photoRef,
                        mapOf(
                            "sequence" to index,
                            "image" to Blob.fromBytes(photo.imageBytes),
                            "thumbnail" to Blob.fromBytes(photo.thumbnailBytes),
                            "contentType" to "image/jpeg"
                        )
                    )
                    transaction.set(
                        thumbnailRef,
                        mapOf("sequence" to index, "thumbnail" to Blob.fromBytes(photo.thumbnailBytes))
                    )
                }
                transaction.update(
                    userRef,
                    mapOf(
                        "activityCount" to (profile.activityCount + 1),
                        "lastActivityPostId" to postId,
                        // Migrate profiles created before social counters were added.
                        // The security rules require these fields on every profile write.
                        "followerCount" to (userSnapshot.getLong("followerCount") ?: profile.followerCount),
                        "followingCount" to (userSnapshot.getLong("followingCount") ?: profile.followingCount),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.set(discovery(uid), discoveryFields(userSnapshot, mapOf(
                    "activityCount" to (profile.activityCount + 1L), "updatedAt" to FieldValue.serverTimestamp())))
                postId
            }.await()
        } catch (exception: FirebaseFirestoreException) {
            val projectId = FirebaseApp.getInstance().options.projectId
            Log.e(
                TAG,
                "publishRun failed: project=$projectId database=$FIRESTORE_DATABASE_ID uid=${shortUid(uid)} " +
                    "postId=$postId routeChunks=${routeChunks.size} photos=${photos.size} " +
                    "code=${exception.code} message=${exception.message}",
                exception
            )
            throw SocialActionException(
                SocialActionFailure(
                    step = "Firestore atomic publish (post, route chunks, photos, profile activity counter)",
                    errorCode = exception.code.name,
                    message = exception.message ?: "Firestore rejected the atomic publish."
                ),
                exception
            )
        }
    }

    /**
     * Removes a public post and its child documents in one Firestore batch. The parent
     * remains readable during rule evaluation, so the rules can verify its author while
     * authorizing deletion of each child. The profile counter is decremented in that same
     * atomic batch and is tied by rules to deletion of this exact post.
     */
    suspend fun deleteOwnPost(uid: String, postId: String) {
        var stage = "Verify signed-in post author"
        try {
            val signedInUser = FirebaseAuth.getInstance().currentUser
            check(signedInUser?.uid == uid) {
                "Your sign-in session changed. Sign in again before deleting this post."
            }
            val postRef = posts.document(postId)
            val userRef = firestore.collection(SocialCollections.USERS).document(uid)

            stage = "Read post and verify its author"
            val postSnapshot = postRef.get().await()
            check(postSnapshot.exists()) { "This public run has already been deleted." }
            check(postSnapshot.getString("authorUid") == uid) { "Only the author can delete this run." }
            check(postSnapshot.getString("visibility") == VISIBILITY_PUBLIC) { "This public run is no longer available." }

            stage = "Read profile activity counter"
            val userSnapshot = userRef.get().await()
            check(userSnapshot.exists()) { "Your cloud profile could not be found." }
            val profile = userSnapshot.toObject(UserProfile::class.java)
                ?: error("Your cloud profile could not be read.")
            check(profile.activityCount > 0L) { "The profile activity count is missing; refresh your profile before deleting." }

            stage = "Read post photos, route, likes, and comments"
            val childCollections = listOf(ROUTE_CHUNKS, PHOTOS, PHOTO_THUMBNAILS, LIKES, COMMENTS)
            val childDocuments = childCollections.flatMap { collectionName ->
                postRef.collection(collectionName).get().await().documents
            }
            val writeCount = childDocuments.size + 3 // post, profile counter, discovery
            require(writeCount <= FIRESTORE_TRANSACTION_WRITE_LIMIT) {
                "This post has too many related items to delete in one free client-side operation."
            }

            stage = "Firestore atomic delete batch (post children, post, profile activity counter)"
            val batch = firestore.batch()
            childDocuments.forEach { batch.delete(it.reference) }
            batch.delete(postRef)
            batch.update(
                userRef,
                mapOf(
                    "activityCount" to (profile.activityCount - 1L),
                    // The rules use this field to tie the decrement to the post deleted in this batch.
                    "lastActivityPostId" to postId,
                    "followerCount" to (userSnapshot.getLong("followerCount") ?: profile.followerCount),
                    "followingCount" to (userSnapshot.getLong("followingCount") ?: profile.followingCount),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(discovery(uid), discoveryFields(userSnapshot, mapOf(
                "activityCount" to (profile.activityCount - 1L), "updatedAt" to FieldValue.serverTimestamp())))
            batch.commit().await()
        } catch (exception: SocialActionException) {
            throw exception
        } catch (exception: Exception) {
            val firestoreException = exception as? FirebaseFirestoreException
            val projectId = FirebaseApp.getInstance().options.projectId
            Log.e(
                TAG,
                "deleteOwnPost failed: project=$projectId database=$FIRESTORE_DATABASE_ID " +
                    "uid=${shortUid(uid)} step=$stage code=${firestoreException?.code ?: "CLIENT_ERROR"} " +
                    "message=${exception.message}",
                exception
            )
            throw SocialActionException(
                SocialActionFailure(
                    stage,
                    firestoreException?.code?.name ?: "CLIENT_ERROR",
                    exception.message ?: "Could not delete this public run."
                ),
                exception
            )
        }
    }

    suspend fun toggleLike(postId: String, uid: String) {
        val postRef = posts.document(postId)
        val likeRef = postRef.collection(LIKES).document(uid)
        firestore.runTransaction { transaction ->
            val post = transaction.get(postRef)
            val like = transaction.get(likeRef)
            check(post.exists() && post.getString("visibility") == VISIBILITY_PUBLIC) {
                "This public run is no longer available."
            }
            if (like.exists()) transaction.delete(likeRef)
            else {
                transaction.set(likeRef, mapOf("uid" to uid, "createdAt" to FieldValue.serverTimestamp()))
                alert(post.getString("authorUid")!!, uid, "like", postId)?.let { transaction.set(it.first, it.second) }
            }
        }.await()
    }

    private fun <T> observeQuery(
        query: Query,
        mapper: (com.google.firebase.firestore.DocumentSnapshot) -> T?
    ): Flow<FirestoreListState<T>> = callbackFlow {
        val registration = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, exception ->
            when {
                exception != null -> trySend(FirestoreListState(error = exception.localizedMessage, loading = false))
                snapshot?.metadata?.isFromCache == true -> trySend(FirestoreListState())
                snapshot == null -> trySend(FirestoreListState(loading = false))
                else -> trySend(FirestoreListState(items = snapshot.documents.mapNotNull(mapper), loading = false))
            }
        }
        awaitClose { registration.remove() }
    }

    private fun shortUid(uid: String): String =
        if (uid.length <= 8) uid else "${uid.take(4)}…${uid.takeLast(4)}"

    private companion object {
        const val FIRESTORE_DATABASE_ID = "default"
        const val TAG = "MirrorWalkPublish"
        const val VISIBILITY_PUBLIC = "public"
        const val ROUTE_CHUNKS = "routeChunks"
        const val PHOTOS = "photos"
        const val PHOTO_THUMBNAILS = "photoThumbnails"
        const val LIKES = "likes"
        const val COMMENTS = "comments"
        const val FEED_LIMIT = 30L
        const val PROFILE_POST_LIMIT = 100L
        const val COMMENT_LIMIT = 100L
        const val MIN_ROUTE_POINTS = 2
        const val MAX_CAPTION_CHARS = 280
        const val MAX_COMMENT_CHARS = 500
        const val MAX_POST_PHOTOS = 3
        const val MAX_PHOTO_BYTES = 180 * 1024
        const val MAX_THUMBNAIL_PHOTO_BYTES = 48 * 1024
        const val MIN_THUMBNAIL_BASE64_LENGTH = 101
        const val MAX_THUMBNAIL_BASE64_LENGTH = 90_000
        const val MAX_AVATAR_BASE64_LENGTH = 90_000
        const val MAX_DISPLAY_NAME_CHARS = 50
        const val MAX_BIO_CHARS = 160
        const val ROUTE_POINTS_PER_CHUNK = 200
        const val FIRESTORE_TRANSACTION_WRITE_LIMIT = 500
    }
}
