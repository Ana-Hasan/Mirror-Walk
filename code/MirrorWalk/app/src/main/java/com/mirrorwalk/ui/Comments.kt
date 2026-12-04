package com.mirrorwalk.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.*
import com.mirrorwalk.data.PublicRunComment
import com.mirrorwalk.data.PublicRunPost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private fun DocumentSnapshot.comment() = toObject(PublicRunComment::class.java)?.copy(id = id)
private val PublicRunComment.thread get() = rootId ?: id

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun commentPanel(post: PublicRunPost, uid: String): () -> Unit = key(post.id, uid) {
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf("") }
    var target by remember { mutableStateOf<PublicRunComment?>(null) }
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var retryId by remember { mutableStateOf<String?>(null) }
    if (open) {
        val db = FirebaseFirestore.getInstance("default")
        val parent = db.collection("posts").document(post.id)
        val records = parent.collection("comments")
        val expanded = remember { mutableStateMapOf<String,Boolean>() }
        var limit by remember { mutableIntStateOf(20) }
        var refresh by remember { mutableIntStateOf(0) }
        var rows by remember { mutableStateOf<List<PublicRunComment>?>(null) }
        var total by remember { mutableStateOf<Long?>(null) }
        var loadError by remember { mutableStateOf<String?>(null) }
        var deleting by remember { mutableStateOf<PublicRunComment?>(null) }
        val focus = remember { FocusRequester() }
        val scroll = rememberLazyListState()
        fun act(work: suspend () -> Unit) {
            scope.launch {
                failure = null
                try { work() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { failure = e.localizedMessage ?: "Request failed. Try again." }
            }
        }
        LaunchedEffect(limit,refresh) {
            loadError = null
            try {
                records.orderBy("createdAt", Query.Direction.DESCENDING).limit(limit + 1L)
                    .snapshots(MetadataChanges.INCLUDE).collect { rows = if (it.metadata.isFromCache) null else it.documents.mapNotNull { doc -> doc.comment() } }
            } catch (e: FirebaseFirestoreException) { loadError = e.message }
        }
        LaunchedEffect(post.discussionAt,refresh) {
            try { total = records.count().get(AggregateSource.SERVER).await().count }
            catch (e: FirebaseFirestoreException) { loadError = e.message }
        }
        ModalBottomSheet(onDismissRequest = { open = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            val me = liveProfile(uid,null)
            val send = {
                if (!busy && me != null && draft.isNotBlank()) {
                    val text = draft.trim()
                    val to = target
                    busy = true
                    act {
                        try {
                            if (editing) records.document(to!!.id).update("text",text).await()
                            else {
                                val ref = retryId?.let { records.document(it) } ?: records.document()
                                retryId = ref.id
                                if (to != null) expanded[to.thread] = true
                                // Batch writes appear in local snapshot listeners before acknowledgement.
                                db.batch().apply {
                                    set(ref,mapOf("authorUid" to uid,"authorUsername" to me.username,
                                        "authorDisplayName" to me.displayName,"text" to text,
                                        "parentId" to to?.id,"rootId" to to?.thread,
                                        "replyToUsername" to to?.authorUsername,
                                        "createdAt" to FieldValue.serverTimestamp()))
                                    update(parent,"discussionAt",FieldValue.serverTimestamp())
                                    if (to?.authorUid != post.authorUid)
                                        com.mirrorwalk.data.alert(post.authorUid,uid,"comment",post.id,ref.id)?.let { set(it.first,it.second) }
                                    if (to != null)
                                        com.mirrorwalk.data.alert(to.authorUid,uid,"reply",post.id,ref.id)?.let { set(it.first,it.second) }
                                }.commit().await()
                            }
                            draft = ""
                            retryId = null
                            target = null
                            editing = false
                        } finally { busy = false }
                    }
                    if (!editing) scope.launch { scroll.scrollToItem(0) }
                }
            }
            val render: @Composable (PublicRunComment) -> Unit = { row ->
                CommentLine(row,uid,post.authorUid, !busy && row.createdAt != null,
                    select = { edit ->
                        if (edit || editing) draft = if (edit) row.text else ""
                        editing = edit
                        target = row
                        focus.requestFocus()
                    },
                    remove = { deleting = row },
                    like = { act {
                        val ref = records.document(row.id)
                        val adding = uid !in row.likedBy
                        db.runTransaction { tx ->
                            val likes = tx.get(ref).get("likedBy") as? List<*> ?: emptyList<String>()
                            if (likes.contains(uid) != adding) {
                                tx.update(ref,"likedBy",if (adding) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid))
                                if (adding) com.mirrorwalk.data.alert(row.authorUid,uid,"heart",post.id,row.id)?.let {
                                    tx.set(it.first,it.second)
                                }
                            }
                            Unit
                        }.await()
                    } })
            }
            Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).imePadding().padding(horizontal = 16.dp)) {
                Text("Comments · " + (total?.toString() ?: "…"), style = MaterialTheme.typography.titleLarge)
                LazyColumn(Modifier.weight(1f), state = scroll) {
                    val page = rows
                    if (loadError != null) item {
                        Text(loadError!!,color = MaterialTheme.colorScheme.error)
                        TextButton({ refresh++ }) { Text("Retry") }
                    }
                    if (page == null && loadError == null) item { CircularProgressIndicator() }
                    if (page?.isEmpty() == true && loadError == null) item {
                        Text("Be the first to comment",Modifier.padding(vertical = 24.dp))
                    }
                    page.orEmpty().take(limit).groupBy { it.thread }.forEach { (root, group) ->
                        item(key = "thread:$root") {
                            DiscussionThread(records,root,group.firstOrNull { it.id == root },
                                post.discussionAt, refresh, expanded[root] == true,
                                { expanded[root] = expanded[root] != true }, render)
                        }
                    }
                    if (page != null && page.size > limit) item {
                        TextButton({ limit += 20 }) { Text("Load older comments") }
                    }
                }
                HorizontalDivider()
                failure?.let { Text(it,color = MaterialTheme.colorScheme.error,maxLines = 3) }
                target?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (editing) "Editing comment" else "Replying to @${it.authorUsername}",Modifier.weight(1f))
                        TextButton({ target = null; editing = false; draft = ""; retryId = null; failure = null },enabled = !busy) { Text("Cancel") }
                    }
                }
                Row(Modifier.padding(vertical = 8.dp),verticalAlignment = Alignment.CenterVertically) {
                    if (me != null) ProfileAvatar(me.displayName,me.avatarUrl,me.avatarBase64,Modifier.size(34.dp).personLink(uid))
                    OutlinedTextField(draft,{ if (it.length <= 500) draft = it },
                        Modifier.weight(1f).padding(start = 8.dp).focusRequester(focus),
                        readOnly = busy,maxLines = 3,placeholder = { Text("Comment…") })
                    TextButton(send,enabled = !busy && draft.isNotBlank() && me != null) {
                        Text(when { busy -> "Sending…"; failure != null -> "Retry"; editing -> "Save"; else -> "Send" })
                    }
                }
                if (me == null) Text("Your profile must load before you can send.")
            }
            deleting?.let { row ->
                AlertDialog(onDismissRequest = { deleting = null },title = { Text("Delete comment?") },
                    text = { Text("Replies will remain visible.") },
                    dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
                    confirmButton = { TextButton({
                        deleting = null
                        act {
                            db.batch().delete(records.document(row.id))
                                .update(parent,"discussionAt",FieldValue.serverTimestamp()).commit().await()
                        }
                    }) { Text("Delete") } })
            }
        }
    }
    val show: () -> Unit = { open = true }
    show
}

@Composable
private fun DiscussionThread(records: CollectionReference, root: String, initial: PublicRunComment?,
    revision: Any?, refresh: Int, expanded: Boolean, toggle: () -> Unit,
    render: @Composable (PublicRunComment) -> Unit) {
    var head by remember(root) { mutableStateOf(initial) }
    var loaded by remember(root) { mutableStateOf(initial != null) }
    var count by remember(root) { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val replies = remember(root) { records.whereEqualTo("rootId",root) }
    LaunchedEffect(root,refresh,retry) {
        try { records.document(root).snapshots(MetadataChanges.INCLUDE).collect { head = if (it.metadata.isFromCache) null else it.comment(); loaded = !it.metadata.isFromCache } }
        catch (e: FirebaseFirestoreException) { error = e.message }
    }
    LaunchedEffect(root,revision,refresh,retry) {
        try { count = replies.count().get(AggregateSource.SERVER).await().count }
        catch (e: FirebaseFirestoreException) { error = e.message }
    }
    Column {
        head?.let { render(it) } ?: Text(if (loaded) "Comment deleted" else "Loading…")
        if (count > 0 || expanded) TextButton(toggle) {
            Text(if (expanded) "Hide replies" else "View $count replies")
        }
        if (expanded) {
            var limit by remember { mutableIntStateOf(10) }
            var page by remember { mutableStateOf<List<PublicRunComment>?>(null) }
            LaunchedEffect(root,limit,refresh,retry) {
                try {
                    replies.orderBy("createdAt",Query.Direction.DESCENDING).limit(limit + 1L)
                        .snapshots(MetadataChanges.INCLUDE).collect { page = if (it.metadata.isFromCache) null else it.documents.mapNotNull { doc -> doc.comment() } }
                } catch (e: FirebaseFirestoreException) { error = e.message }
            }
            Column(Modifier.padding(start = 28.dp)) {
                if (page == null && error == null) CircularProgressIndicator(Modifier.size(20.dp))
                page.orEmpty().take(limit).forEach { key(it.id) { render(it) } }
                if (page.orEmpty().size > limit) TextButton({ limit += 10 }) { Text("More replies") }
            }
        }
        error?.let {
            Text(it,color = MaterialTheme.colorScheme.error)
            TextButton({ error = null; retry++ }) { Text("Retry") }
        }
    }
}

@Composable
private fun CommentLine(row: PublicRunComment, uid: String, owner: String, enabled: Boolean,
    select: (Boolean) -> Unit, remove: () -> Unit, like: () -> Unit) {
    val profile = liveProfile(row.authorUid,null)
    val minutes = row.createdAt?.let { (System.currentTimeMillis()-it.toDate().time)/60000 }
    val age = when {
        minutes == null -> "Sending…"
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m"
        minutes < 1440 -> "${minutes/60}h"
        else -> "${minutes/1440}d"
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).personLink(row.authorUid)) {
        ProfileAvatar(row.authorDisplayName,profile?.avatarUrl,profile?.avatarBase64,Modifier.size(36.dp))
        Column(Modifier.padding(start = 10.dp)) {
            Text(profile?.displayName ?: row.authorDisplayName,style = MaterialTheme.typography.titleSmall)
            Text("@${profile?.username ?: row.authorUsername} · $age",style = MaterialTheme.typography.bodySmall)
        }
    }
    row.replyToUsername?.let { Text("Replying to @$it",color = MaterialTheme.colorScheme.secondary) }
    Text(row.text,Modifier.padding(top = 5.dp))
    Row {
        TextButton(like,enabled = enabled) { Text((if (uid in row.likedBy) "♥ " else "♡ ") + row.likedBy.size) }
        TextButton({ select(false) },enabled = enabled) { Text("Reply") }
        if (uid == row.authorUid || uid == owner) Box {
            var menu by remember { mutableStateOf(false) }
            TextButton({ menu = true },enabled = enabled) { Text("More") }
            DropdownMenu(menu,{ menu = false }) {
                if (uid == row.authorUid) DropdownMenuItem({ Text("Edit") },{ menu = false; select(true) })
                DropdownMenuItem({ Text("Delete") },{ menu = false; remove() })
            }
        }
    }
}
