package com.mirrorwalk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.google.firebase.firestore.*
import com.mirrorwalk.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.tasks.await

internal val db get() = FirebaseFirestore.getInstance("default")
internal fun person(id: String) = db.collection("users").document(id)
private fun directory(term: String, kind: String) =
    db.collection("directory").document("k" + term.take(2).replace('/', '~')).collection(kind)

internal fun indexProfile(tx: Transaction, before: DocumentSnapshot, handle: String, name: String) {
    for ((kind, field, term) in listOf(Triple("names","displayName",name.lowercase()), Triple("handles","username",handle))) {
        val next = directory(term, kind).document(before.id)
        before.getString(field)?.lowercase()?.let {
            val old = directory(it, kind).document(before.id)
            if (old != next) tx.delete(old)
        }
        tx.set(next, mapOf("term" to term))
    }
}

internal class People(val me: String, val nav: NavHostController, val own: String, val scope: CoroutineScope) {
    var ids by mutableStateOf<Set<String>?>(null)
    val explorePages = mutableMapOf<String, ExplorePage>()
    val confirmed = mutableStateMapOf<String, Boolean>()
    val pending = mutableStateMapOf<String, Boolean>()
    var error by mutableStateOf<String?>(null)

    fun follow(id: String, desired: Boolean) {
        if (id == me || pending.containsKey(id)) return
        pending[id] = desired
        scope.launch {
            try {
                db.runTransaction { tx ->
                    val source = person(me)
                    val target = person(id)
                    val edge = source.collection("following").document(id)
                    val reverse = target.collection("followers").document(me)
                    val following = tx.get(edge).exists()
                    val account = tx.get(target)
                    val request = target.collection("followRequests").document(me)
                    if (desired && account.getBoolean("isPrivate") == true && !following) {
                        val version = account.getLong("privacyVersion") ?: 0L
                        if (tx.get(request).getLong("version") == version) tx.delete(request)
                        else tx.set(request, mapOf("version" to version))
                    } else if (following != desired) {
                        val delta = if (desired) 1L else -1L
                        if (desired) com.mirrorwalk.data.alert(id, me, "follow")?.let { tx.set(it.first,it.second) }
                        tx.update(source, "followingCount", FieldValue.increment(delta), "followTarget", id)
                        tx.update(target, "followerCount", FieldValue.increment(delta))
                        tx.set(discovery(id), discoveryFields(account, mapOf(
                            "followerCount" to ((account.getLong("followerCount") ?: 0L) + delta))))
                        for (ref in listOf(edge, reverse)) {
                            if (desired) tx.set(ref, emptyMap<String,String>()) else tx.delete(ref)
                        }
                    }
                    !desired || account.getBoolean("isPrivate") != true || following
                }.await().let { direct ->
                    if (direct && ids?.contains(id) != desired) confirmed[id] = desired
                }
            } catch (e: Exception) {
                error = "Could not change follow status. ${e.localizedMessage}"
            } finally {
                pending.remove(id)
            }
        }
    }
}

internal val LocalPeople = staticCompositionLocalOf<People> { error("Missing people navigation") }

@Composable
internal fun PeopleHost(me: String, profile: UserProfile?, nav: NavHostController, own: String, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val people = remember(me, nav) { People(me, nav, own, scope) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(people, retry) {
        person(me).collection("following").snapshots(MetadataChanges.INCLUDE).catch {
            people.error = "Cannot load following. ${it.localizedMessage}"
        }.collect { snapshot ->
            people.ids = if (snapshot.metadata.isFromCache) null else snapshot.documents.map { it.id }.toSet()
            people.ids?.let { ids ->
                people.confirmed.keys.toList().forEach { id ->
                    if (people.confirmed[id] == ids.contains(id)) people.confirmed.remove(id)
                }
            }
        }
    }
    LaunchedEffect(me, profile != null, retry) {
        if (profile != null) try {
            db.runTransaction { tx ->
                val before = tx.get(person(me))
                val ranked = tx.get(discovery(me))
                val fields = discoveryFields(before)
                val handle = before.getString("username")!!
                val name = before.getString("displayName")!!
                if (!tx.get(directory(handle,"handles").document(me)).exists() ||
                    !tx.get(directory(name.lowercase(),"names").document(me)).exists()) {
                    indexProfile(tx, before, handle, name)
                }
                if (ranked.data != fields) tx.set(discovery(me), fields)
            }.await()
        } catch (e: Exception) { people.error = "Search registration failed. ${e.localizedMessage}" }
    }
    CompositionLocalProvider(LocalPeople provides people, content = content)
    people.error?.let { message ->
        AlertDialog(onDismissRequest = { people.error = null }, text = { Text(message) },
            confirmButton = { TextButton({ people.error = null; retry++ }) { Text("Refresh") } },
            dismissButton = { TextButton({ people.error = null }) { Text("Close") } })
    }
}

@Composable
internal fun Modifier.peopleLink(route: String): Modifier {
    val nav = LocalPeople.current.nav
    return tapFeedback().clickable { nav.navigate(route) { launchSingleTop = true } }
}

@Composable
internal fun Modifier.personLink(id: String): Modifier {
    val p = LocalPeople.current
    return peopleLink(if (id == p.me) p.own else "person/$id")
}

@Composable
internal fun FollowButton(id: String, isPrivate: Boolean? = null) {
    val p = LocalPeople.current
    if (id == p.me) return
    val following = p.pending[id]?.takeUnless { isPrivate == true } ?: p.confirmed[id] ?: p.ids?.contains(id)
    val profile by remember(id, isPrivate) {
        if (isPrivate == null || isPrivate) person(id).snapshots() else flowOf(null)
    }.collectPrivacy<DocumentSnapshot>()
    // Older public profiles predate isPrivate. A loaded document without the field is public.
    val loadedProfile = profile?.takeIf { it.exists() }
    val privateAccount = loadedProfile?.let { it.getBoolean("isPrivate") ?: false } ?: isPrivate
    val request by remember(id,p.me,privateAccount) {
        if (privateAccount == true) person(id).collection("followRequests").document(p.me).snapshots()
        else flowOf(null)
    }
        .collectPrivacy<DocumentSnapshot>()
    val requested = privateAccount == true &&
        request?.getLong("version") == (profile?.getLong("privacyVersion") ?: 0L)
    val canStartOrCancelFollow = privateAccount == false ||
        (privateAccount == true && loadedProfile != null && request != null)
    OutlinedButton(onClick = { p.follow(id, following != true) },
        enabled = id !in p.pending && (following == true || (following == false && canStartOrCancelFollow)),
        modifier = Modifier.tapFeedback(),
        colors = mirrorOutlinedButtonColors()) {
        Text(when(following) { true -> "Unfollow"; false -> if (requested) "Requested" else "Follow"; null -> "…" })
    }
}

@Composable
internal fun liveProfile(id: String, initial: UserProfile?, placeholder: Modifier = Modifier): UserProfile? {
    var value by remember(id) { mutableStateOf(initial) }
    var problem by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        person(id).snapshots().catch { problem = it.localizedMessage }.collect {
            value = it.toObject(UserProfile::class.java)
            problem = if (value == null) "Profile unavailable" else null
        }
    }
    if (value == null && id != LocalPeople.current.me) {
        Text(problem ?: "Loading profile…", placeholder.padding(20.dp))
    }
    return value
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun followingFeed(me: String): Flow<FirestoreListState<PublicRunPost>> =
    person(me).collection("following").snapshots(MetadataChanges.INCLUDE)
        .map { snapshot -> listOf(me) + if (snapshot.metadata.isFromCache) emptyList() else snapshot.documents.map { it.id } }.distinctUntilChanged()
        .flatMapLatest { ids ->
            combine(ids.chunked(1).map { group ->
                db.collection("posts").whereEqualTo("authorUid", group.single()).whereEqualTo("visibility","public")
                    .orderBy("createdAt", Query.Direction.DESCENDING).limit(50).snapshots(MetadataChanges.INCLUDE)
                    .map<QuerySnapshot, QuerySnapshot?> { it }
                    .catch { exception ->
                        if ((exception as? FirebaseFirestoreException)?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED)
                            throw exception
                        emit(null)
                    }
            }) { pages ->
                val posts = pages.filterNotNull().filterNot { it.metadata.isFromCache }.flatMap { it.documents }.mapNotNull {
                    it.toObject(PublicRunPost::class.java)?.copy(id = it.id)
                }.sortedByDescending { it.createdAt }.take(50)
                FirestoreListState(items = posts, loading = false)
            }.onStart { emit(FirestoreListState()) }
        }.catch { emit(FirestoreListState(error = it.localizedMessage, loading = false)) }

@Composable
internal fun PeopleList(id: String? = null, kind: String = "search") {
    val people = LocalPeople.current
    val access = if (id == null) true else profileAccess(id)
    if (!access) {
        Column(Modifier.safeDrawingPadding().padding(16.dp)) {
            TextButton({ people.nav.popBackStack() }) { Text("Back") }
            PrivateAccountMessage()
        }
        return
    }
    var input by rememberSaveable { mutableStateOf("") }
    val prefix = input.trim().removePrefix("@").lowercase()
    var limit by rememberSaveable { mutableIntStateOf(20) }
    var ids by remember(prefix,id,kind) { mutableStateOf<List<String>?>(null) }
    var more by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(prefix,id,kind,limit,retry) {
        failure = null
        more = false
        try {
            if (id != null) {
                person(id).collection(kind).orderBy(FieldPath.documentId()).limit(limit.toLong()+1)
                    .snapshots(MetadataChanges.INCLUDE).collect { page ->
                        if (page.metadata.isFromCache) { ids = null; return@collect }
                        ids = page.documents.take(limit).map { it.id }
                        more = page.size() > limit
                    }
            } else if (prefix.length >= 2) {
                delay(320)
                ids = searchPeople(prefix)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failure = e.localizedMessage ?: "Could not load people." }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ people.nav.popBackStack() }) { Text("Back") }
            Text(kind.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge)
        }
        if (id == null) OutlinedTextField(input, { input = it.take(51) }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Name or @username") })
        when {
            failure != null && ids.isNullOrEmpty() -> { Text(failure!!); TextButton({ retry++ }) { Text("Retry") } }
            id == null && prefix.length < 2 -> Text("Enter at least two characters.")
            ids == null -> CircularProgressIndicator()
            ids!!.isEmpty() -> Text(when(kind) {
                "followers" -> "No followers yet"
                "following" -> "Not following anyone yet"
                else -> "No users found. For older accounts, try the full @username."
            })
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                failure?.let { message ->
                    item { Text(message); TextButton({ retry++ }) { Text("Retry") } }
                }
                items(ids!!, key = { it }) { uid ->
                    val profile = liveProfile(uid,null)
                    if (profile != null) Card(Modifier.fillMaxWidth().personLink(uid)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            ProfileAvatar(profile.displayName,profile.avatarUrl,profile.avatarBase64,Modifier.size(42.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                Text(profile.displayName)
                                Text("@${profile.username}", style = MaterialTheme.typography.bodySmall)
                            }
                            FollowButton(uid)
                        }
                    }
                }
                if (more) item { TextButton({ limit += 20 }) { Text("Load more") } }
            }
        }
    }
}

@Composable
internal fun profileAccess(id: String): Boolean {
    val people = LocalPeople.current
    val profile by remember(id) {
        person(id).snapshots(MetadataChanges.INCLUDE).map { it.takeUnless { doc -> doc.metadata.isFromCache } }
    }.collectPrivacy<DocumentSnapshot>()
    return id == people.me || (profile != null &&
        (profile?.getBoolean("isPrivate") != true || people.ids?.contains(id) == true))
}

internal suspend fun searchPeople(prefix: String): List<String> {
    val exact = if (prefix.matches(Regex("[a-z0-9_]{3,20}")) && !prefix.matches(Regex("__.*__"))) {
        db.collection("usernames").document(prefix).get(Source.SERVER).await().getString("uid")
    } else null
    val matches = coroutineScope {
        listOf("handles", "names").map { kind -> async {
            directory(prefix, kind).orderBy("term").startAt(prefix).endAt(prefix + '\uf8ff')
                .limit(20).get(Source.SERVER).await().documents.map { it.id }
        } }.awaitAll().flatten()
    }
    return (listOfNotNull(exact) + matches).distinct()
}
