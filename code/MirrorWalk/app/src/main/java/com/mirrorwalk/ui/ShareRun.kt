package com.mirrorwalk.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.google.firebase.firestore.Source
import com.mirrorwalk.data.PublicRunPost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private const val host = "mirror-walk.web.app"
private val postIdPattern = Regex("[A-Za-z0-9_-]{1,160}")

internal fun sharedPostId(intent: Intent): String? {
    val uri = intent.data ?: return null
    if (intent.action != Intent.ACTION_VIEW || uri.scheme != "https" || uri.encodedAuthority != host) return null
    return uri.pathSegments.takeIf { it.size == 2 && it[0] == "p" }
        ?.get(1)?.takeIf(postIdPattern::matches)
}

@Composable
internal fun rememberShareRun(): (PublicRunPost) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return { post ->
        if (postIdPattern.matches(post.id)) scope.launch {
            try {
                val author = person(post.authorUid).get(Source.SERVER).await()
                val isPrivate = author.getBoolean("isPrivate") == true
                if (!isPrivate) {
                    val preview = db.collection("webShares").document(post.id)
                    db.runTransaction { transaction ->
                        // Read the original inside the transaction so the projection matches current content.
                        val original = transaction.get(db.collection("posts").document(post.id))
                        val fields = listOf("authorDisplayName", "authorUsername", "caption", "distanceMeters",
                            "durationMillis", "averagePaceSecondsPerKm", "routeThumbnailBase64", "photoCount", "createdAt")
                        val data = fields.associateWith { field -> checkNotNull(original.get(field)) }
                        transaction.set(preview, data)
                    }.await()
                }
                val url = Uri.Builder().scheme("https").authority(host).appendPath("p").appendPath(post.id).build()
                val text = if (isPrivate) "Open this shared run in MirrorWalk. Sign-in and access are required."
                    else "Check out this run on MirrorWalk."
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "$text\n$url")
                }
                context.startActivity(Intent.createChooser(send, "Share MirrorWalk run"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Could not share this run. Check access and try again.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
