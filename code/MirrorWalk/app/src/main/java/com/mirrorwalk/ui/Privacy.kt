package com.mirrorwalk.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.firestore.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
internal fun <T> Flow<T?>.collectPrivacy(): State<T?> {
    val safe = remember(this) { catch { emit(null) } }
    return safe.collectAsStateWithLifecycle(initialValue = null)
}

@Composable
internal fun PrivateAccountMessage() {
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Lock, contentDescription = null)
        Text("This account is private", Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun confirmedPrivacy(uid: String): DocumentSnapshot? {
    val flow = remember(uid) {
        person(uid).snapshots(MetadataChanges.INCLUDE)
            .map { it.takeUnless { doc -> doc.metadata.isFromCache || !doc.exists() } }
    }
    return flow.collectPrivacy<DocumentSnapshot>().value
}

private fun listenRequests(uid: String, version: Long) = person(uid).collection("followRequests")
    .whereEqualTo("version", version).snapshots(MetadataChanges.INCLUDE)
    .map { it.takeUnless { page -> page.metadata.isFromCache } }

@Composable
internal fun PrivacySettings(uid: String, onRequests: () -> Unit) {
    val profile = confirmedPrivacy(uid)
    val private = profile?.getBoolean("isPrivate") == true
    val version = profile?.getLong("privacyVersion") ?: 0L
    val requests by remember(uid, private, version) {
        if (private) listenRequests(uid, version) else flowOf(null)
    }.collectPrivacy<QuerySnapshot>()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Text("Privacy", style = MaterialTheme.typography.titleLarge)
    Card {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Private account")
                    Text("Only approved followers can see your runs and connections.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = private, enabled = profile != null && !busy, onCheckedChange = { desired ->
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            db.runTransaction { tx ->
                                val ref = person(uid)
                                val current = tx.get(ref)
                                if ((current.getBoolean("isPrivate") ?: false) != desired) {
                                    tx.set(com.mirrorwalk.data.discovery(uid),
                                        com.mirrorwalk.data.discoveryFields(current, mapOf("isPrivate" to desired)))
                                    tx.update(ref, "isPrivate", desired,
                                        "privacyVersion", (current.getLong("privacyVersion") ?: 0L) + 1)
                                }
                            }.await()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = "Could not change privacy. ${e.localizedMessage}"
                        } finally {
                            busy = false
                        }
                    }
                })
            }
            if (profile == null) Text("Connect to Firestore to manage privacy.")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (private) TextButton(onRequests) {
                val count = requests?.size()
                Text(if (count == null) "Follow requests" else "Follow requests ($count)")
            }
        }
    }
}

@Composable
internal fun FollowRequestsScreen(uid: String, back: () -> Unit) {
    val profile = confirmedPrivacy(uid)
    val private = profile?.getBoolean("isPrivate") == true
    val version = profile?.getLong("privacyVersion") ?: 0L
    val requests by remember(uid, private, version) {
        if (private) listenRequests(uid, version) else flowOf(null)
    }.collectPrivacy<QuerySnapshot>()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun resolve(source: String, approve: Boolean) {
        busy = source
        error = null
        scope.launch {
            try {
                db.runTransaction { tx ->
                    val target = person(uid)
                    val requester = person(source)
                    val request = target.collection("followRequests").document(source)
                    val current = tx.get(target)
                    val entry = tx.get(request)
                    check(current.getBoolean("isPrivate") == true && entry.exists() &&
                        entry.getLong("version") == (current.getLong("privacyVersion") ?: 0L)) {
                        "This request has expired or was canceled."
                    }
                    if (approve) {
                        tx.set(requester.collection("following").document(uid), emptyMap<String, String>())
                        tx.set(target.collection("followers").document(source), emptyMap<String, String>())
                        tx.update(requester, "followingCount", FieldValue.increment(1L), "followTarget", uid)
                        tx.update(target, "followerCount", FieldValue.increment(1L), "approvedSource", source)
                        tx.set(com.mirrorwalk.data.discovery(uid), com.mirrorwalk.data.discoveryFields(
                            current, mapOf("followerCount" to ((current.getLong("followerCount") ?: 0L) + 1L))))
                    }
                    tx.delete(request)
                }.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Could not resolve request. ${e.localizedMessage}"
            } finally {
                busy = null
            }
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(back) { Text("Back") }
            Text("Follow requests", style = MaterialTheme.typography.titleLarge)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when {
            profile == null -> Text("Connect to Firestore to check your requests.")
            !private || requests?.isEmpty == true -> Text("No pending requests")
            requests == null -> Text("Waiting for follow requests…")
            else -> LazyColumn {
                items(requests!!.documents, key = { it.id }) { request ->
                    val sender = liveProfile(request.id, null)
                    if (sender != null) {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Row(Modifier.personLink(request.id), verticalAlignment = Alignment.CenterVertically) {
                                ProfileAvatar(sender.displayName, sender.avatarUrl, sender.avatarBase64,
                                    Modifier.size(44.dp))
                                Text("${sender.displayName} · @${sender.username}", Modifier.padding(start = 8.dp))
                            }
                            Row {
                                TextButton({ resolve(request.id, true) }, enabled = busy == null) { Text("Approve") }
                                TextButton({ resolve(request.id, false) }, enabled = busy == null) { Text("Decline") }
                            }
                        }
                    }
                }
            }
        }
    }
}
