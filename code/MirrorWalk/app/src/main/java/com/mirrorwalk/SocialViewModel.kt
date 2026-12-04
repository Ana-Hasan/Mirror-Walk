package com.mirrorwalk

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import com.mirrorwalk.data.FirestoreDocumentState
import com.mirrorwalk.data.FirestoreListState
import com.mirrorwalk.data.PublicPostPhoto
import com.mirrorwalk.data.PublicPostPhotoThumbnail
import com.mirrorwalk.data.ProfilePhotoItem
import com.mirrorwalk.data.PostEngagementCounts
import com.mirrorwalk.data.PublicRouteChunk
import com.mirrorwalk.data.PublicRunComment
import com.mirrorwalk.data.PublicRunPost
import com.mirrorwalk.data.RecordedPoint
import com.mirrorwalk.data.RouteThumbnailGenerator
import com.mirrorwalk.data.RunEntity
import com.mirrorwalk.data.RunPostMediaProcessor
import com.mirrorwalk.data.SocialActionException
import com.mirrorwalk.data.SocialActionFailure
import com.mirrorwalk.data.SocialRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class SocialViewModel : ViewModel() {
    private val repository = SocialRepository()

    fun observePublicPosts(): Flow<FirestoreListState<PublicRunPost>> = repository.observePublicPosts()
    fun observeUserPosts(uid: String): Flow<FirestoreListState<PublicRunPost>> = repository.observeUserPosts(uid)
    fun observePublicUserPosts(uid: String): Flow<FirestoreListState<PublicRunPost>> = repository.observePublicUserPosts(uid)
    fun observePost(postId: String): Flow<FirestoreDocumentState<PublicRunPost>> = repository.observePost(postId)
    fun observeRouteChunks(postId: String): Flow<FirestoreListState<PublicRouteChunk>> = repository.observeRouteChunks(postId)
    fun observePhotos(postId: String): Flow<FirestoreListState<PublicPostPhoto>> = repository.observePhotos(postId)
    fun observePhotoThumbnails(postId: String): Flow<FirestoreListState<PublicPostPhotoThumbnail>> = repository.observePhotoThumbnails(postId)
    fun observeComments(postId: String): Flow<FirestoreListState<PublicRunComment>> = repository.observeComments(postId)
    fun observeLiked(postId: String, uid: String): Flow<Boolean> = repository.observeLiked(postId, uid)
    suspend fun loadPhotosForPosts(posts: List<PublicRunPost>): List<ProfilePhotoItem> = repository.loadPhotosForPosts(posts)
    suspend fun getEngagementCounts(postId: String): PostEngagementCounts = repository.getEngagementCounts(postId)

    suspend fun publishRun(
        context: Context,
        uid: String,
        run: RunEntity,
        points: List<RecordedPoint>,
        caption: String,
        photoUris: List<Uri>
    ): String {
        var step = "Generate route thumbnail"
        try {
            val thumbnail = withContext(Dispatchers.Default) {
                val bitmap = RouteThumbnailGenerator.render(points, run.totalDistanceMeters)
                try {
                    withContext(Dispatchers.IO) { RouteThumbnailGenerator.encodeJpeg(bitmap) }
                } finally {
                    bitmap.recycle()
                }
            }
            step = "Compress selected run photos"
            val photoBytes = RunPostMediaProcessor.compressPhotos(context.applicationContext, photoUris)
            step = "Firestore atomic publish (post, route chunks, photos, profile activity counter)"
            return repository.publishRun(uid, run, points, caption, thumbnail, photoBytes)
        } catch (exception: SocialActionException) {
            throw exception
        } catch (exception: Exception) {
            val firestoreException = exception as? FirebaseFirestoreException
            throw SocialActionException(
                SocialActionFailure(
                    step = step,
                    errorCode = firestoreException?.code?.name ?: "CLIENT_ERROR",
                    message = exception.message ?: "Could not publish this run."
                ),
                exception
            )
        }
    }

    suspend fun deleteOwnPost(uid: String, postId: String) = repository.deleteOwnPost(uid, postId)

    suspend fun toggleLike(postId: String, uid: String) = repository.toggleLike(postId, uid)
}
