package com.mirrorwalk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.*
import com.mirrorwalk.data.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.DateFormat

private const val messageLimit = 40L
private const val maxMessageLength = 1000
private fun directThreads() = db.collection("directThreads")
private fun threadMembers(me: String, peer: String) = listOf(me, peer).sorted()
private fun threadRef(me: String, peer: String) = directThreads().document(threadMembers(me, peer).joinToString(":"))

private fun failure(label: String, error: Exception): String {
    val code = (error as? FirebaseFirestoreException)?.code?.name
    return listOfNotNull(label, code, error.localizedMessage).joinToString(" · ")
}

@Composable
internal fun DirectInbox() {
    val people = LocalPeople.current
    var latest by remember(people.me) { mutableStateOf<List<DocumentSnapshot>?>(null) }
    var older by remember(people.me) { mutableStateOf(emptyList<DocumentSnapshot>()) }
    var more by remember { mutableStateOf(true) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var loadingMore by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val query = remember(people.me) {
        directThreads().whereArrayContains("members", people.me).orderBy("updatedAt", Query.Direction.DESCENDING)
    }

    LaunchedEffect(query, retry) {
        problem = null
        try {
            query.limit(messageLimit).snapshots(MetadataChanges.INCLUDE).collect { snapshot ->
                if (!snapshot.metadata.isFromCache) latest = snapshot.documents
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = failure("Could not load Inbox", e)
        }
    }

    fun open(peer: String) {
        choosing = false
        people.nav.navigate("message/${android.net.Uri.encode(peer)}") { launchSingleTop = true }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (choosing) "New message" else "Inbox", Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall)
            TextButton({ choosing = !choosing }, Modifier.tapFeedback()) {
                Text(if (choosing) "Cancel" else "New message")
            }
        }
        if (choosing) {
            val following = people.ids
            when {
                following == null -> Text("Checking whom you follow…")
                following.isEmpty() -> Text("Follow someone to start a conversation.")
                else -> LazyColumn {
                    items(following.sorted(), key = { it }) { peer ->
                        val profile = liveProfile(peer, null)
                        if (profile != null) MessagePerson(profile, "Start a conversation") { open(peer) }
                    }
                }
            }
        } else {
            problem?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton({ retry++ }, Modifier.tapFeedback()) { Text("Retry") }
            }
            val conversations = latest
            when {
                conversations == null && problem == null -> CircularProgressIndicator()
                conversations?.isEmpty() == true -> Text("No messages yet. Tap New message to start a conversation.")
                conversations != null -> LazyColumn {
                    items((conversations + older).distinctBy { it.id }, key = { it.id }) { thread ->
                        val peer = (thread.get("members") as? List<*>)?.filterIsInstance<String>()
                            ?.firstOrNull { it != people.me }
                        if (peer != null) {
                            val profile = liveProfile(peer, null)
                            if (profile != null) MessagePerson(profile, thread.getString("preview").orEmpty()) { open(peer) }
                        }
                    }
                    if (conversations.size == messageLimit.toInt() && more) item {
                        TextButton(enabled = !loadingMore, onClick = {
                            val cursor = older.lastOrNull() ?: conversations.last()
                            loadingMore = true
                            scope.launch {
                                try {
                                    val page = query.startAfter(cursor).limit(messageLimit).get(Source.SERVER).await()
                                    older = older + page.documents
                                    more = page.size() == messageLimit.toInt()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    problem = failure("Could not load older conversations", e)
                                } finally {
                                    loadingMore = false
                                }
                            }
                        }, modifier = Modifier.tapFeedback()) { Text("Load older conversations") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessagePerson(profile: UserProfile, preview: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.tapFeedback().clickable(onClick = onClick),
        headlineContent = {
            Text(profile.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(preview, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingContent = {
            ProfileAvatar(profile.displayName, profile.avatarUrl, profile.avatarBase64, Modifier.size(42.dp))
        }
    )
}

@Composable
internal fun DirectConversation(peer: String, back: () -> Unit) {
    val people = LocalPeople.current
    val me = people.me
    if (peer == me || !peer.matches(Regex("[A-Za-z0-9_-]{1,128}"))) {
        Column(Modifier.statusBarsPadding().padding(16.dp)) {
            TextButton(back) { Text("Back") }
            Text("Conversation unavailable.")
        }
        return
    }
    val thread = remember(me, peer) { threadRef(me, peer) }
    val messages = remember(thread) {
        thread.collection("messages").orderBy("createdAt", Query.Direction.DESCENDING)
    }
    var exists by remember(thread) { mutableStateOf<Boolean?>(null) }
    var latest by remember(thread) { mutableStateOf(emptyList<DocumentSnapshot>()) }
    var older by remember(thread) { mutableStateOf(emptyList<DocumentSnapshot>()) }
    var problem by remember(thread) { mutableStateOf<String?>(null) }
    var sendError by remember(thread) { mutableStateOf<String?>(null) }
    var loadingOlder by remember(thread) { mutableStateOf(false) }
    var more by remember(thread) { mutableStateOf(true) }
    var retry by remember(thread) { mutableIntStateOf(0) }
    var draft by rememberSaveable(thread.id) { mutableStateOf("") }
    var sending by remember(thread) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scroll = rememberLazyListState()
    val following = people.confirmed[peer] ?: people.ids?.contains(peer)

    LaunchedEffect(thread, retry) {
        problem = null
        try {
            thread.snapshots(MetadataChanges.INCLUDE).collect {
                if (!it.metadata.isFromCache) exists = it.exists()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = failure("Could not open conversation", e)
        }
    }
    LaunchedEffect(thread, exists, retry) {
        if (exists != true) return@LaunchedEffect
        try {
            messages.limit(messageLimit).snapshots(MetadataChanges.INCLUDE).collect {
                if (!it.metadata.isFromCache) latest = it.documents
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = failure("Could not load messages", e)
        }
    }

    fun send() {
        val text = draft.trim()
        if (following != true || sending || text.isEmpty()) return
        sending = true
        sendError = null
        scope.launch {
            try {
                val record = thread.collection("messages").document()
                val now = FieldValue.serverTimestamp()
                db.batch().set(thread, mapOf(
                    "members" to threadMembers(me, peer), "lastMessageId" to record.id,
                    "preview" to text, "updatedAt" to now, "lastSender" to me
                )).set(record, mapOf("sender" to me, "recipient" to peer, "text" to text, "createdAt" to now))
                    .commit().await()
                draft = ""
                scroll.animateScrollToItem(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendError = failure("Could not send message. Check your connection or follow status, then tap Send again.", e)
            } finally {
                sending = false
            }
        }
    }

    val profile = liveProfile(peer, null)
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(back, Modifier.tapFeedback()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Column(Modifier.weight(1f).personLink(peer)) {
                Text(profile?.displayName ?: "Conversation", style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                profile?.let { Text("@${it.username}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        problem?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            TextButton({ retry++ }, Modifier.tapFeedback()) { Text("Retry") }
        }
        if (exists == false) Text("Start the conversation.", Modifier.padding(vertical = 8.dp))
        if (exists == null && problem == null) CircularProgressIndicator(Modifier.size(24.dp))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = scroll, reverseLayout = true,
            contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items((latest + older).distinctBy { it.id }, key = { it.id }) { message ->
                val mine = message.getString("sender") == me
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(.85f),
                        color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(message.getString("text").orEmpty())
                            message.getTimestamp("createdAt")?.toDate()?.let {
                                Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(it),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            if (latest.size == messageLimit.toInt() && more) item {
                TextButton(onClick = {
                    val cursor = older.lastOrNull() ?: latest.last()
                    loadingOlder = true
                    scope.launch {
                        try {
                            val page = messages.startAfter(cursor).limit(messageLimit).get(Source.SERVER).await()
                            older = older + page.documents
                            more = page.size() == messageLimit.toInt()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            problem = failure("Could not load older messages", e)
                        } finally {
                            loadingOlder = false
                        }
                    }
                }, enabled = !loadingOlder, modifier = Modifier.tapFeedback()) { Text("Load older messages") }
            }
        }
        sendError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (following == false) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Follow this person to reply.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            FollowButton(peer)
        } else Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                draft, { draft = it.take(maxMessageLength) }, Modifier.weight(1f),
                placeholder = { Text("Message") }, enabled = following == true && !sending, maxLines = 4
            )
            IconButton(::send, Modifier.tapFeedback(), enabled = following == true && draft.isNotBlank() && !sending) {
                if (sending) CircularProgressIndicator(Modifier.size(18.dp))
                else Icon(Icons.AutoMirrored.Filled.Send, "Send message")
            }
        }
    }
}
