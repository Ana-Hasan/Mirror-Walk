package com.mirrorwalk.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.*
import com.mirrorwalk.data.UserProfile
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

private const val pageSize = 12L
private const val peerLimit = 3
private const val connectionsPerPeer = 8L

private enum class ExploreFilter(val label: String, val sort: String) {
    Suggested("Suggested", "activeAt"),
    Popular("Popular", "followerCount"),
    New("New", "createdAt")
}

internal data class ExplorePerson(
    val uid: String,
    val profile: UserProfile,
    val privateAccount: Boolean,
    val mutuals: List<String> = emptyList()
)

internal class ExplorePage {
    val people = mutableStateListOf<ExplorePerson>()
    var initialized by mutableStateOf(false)
    var more by mutableStateOf(true)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var cursor: DocumentSnapshot? = null
    var recentExhausted = false
    var mutualsLoaded = false
    var searchIds: List<String>? = null
    var searchOffset = 0
    var pagesLoaded by mutableIntStateOf(0)
}

private fun DocumentSnapshot.card(mutuals: List<String> = emptyList()): ExplorePerson? {
    val profile = toObject(UserProfile::class.java)?.takeIf { it.username.isNotBlank() } ?: return null
    return ExplorePerson(id, profile, getBoolean("isPrivate") == true, mutuals)
}

private suspend fun mutualSuggestions(following: Set<String>, me: String): List<ExplorePerson> = coroutineScope {
    val peers = following.sorted().take(peerLimit)
    val samples = peers.map { peer ->
        async {
            val account = person(peer).get(Source.SERVER).await()
            val handle = account.getString("username") ?: return@async emptyList()
            val links = person(peer).collection("following").limit(connectionsPerPeer)
                .get(Source.SERVER).await()
            links.documents.map { it.id to handle }
        }
    }.awaitAll().flatten()
    val ranked = samples.filterNot { (uid, _) -> uid == me || uid in following }
        .groupBy({ it.first }, { it.second })
    val accounts = ranked.keys.chunked(pageSize.toInt()).map { ids ->
        async {
            db.collection("discovery").whereIn(FieldPath.documentId(), ids).limit(pageSize)
                .get(Source.SERVER).await().documents.mapNotNull { it.card(ranked.getValue(it.id).distinct()) }
        }
    }.awaitAll().flatten()
    accounts.sortedWith(compareByDescending<ExplorePerson> { it.mutuals.size }
        .thenByDescending { it.profile.followerCount }.thenBy { it.profile.username })
}

private fun Context.dismissals(uid: String) = getSharedPreferences("explore_$uid", Context.MODE_PRIVATE)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExploreScreen() {
    val people = LocalPeople.current
    val context = LocalContext.current
    val preferences = remember(people.me) { context.dismissals(people.me) }
    val dismissed = remember(people.me) {
        mutableStateListOf<String>().apply { addAll(preferences.getStringSet("dismissed", emptySet()).orEmpty()) }
    }
    var filter by rememberSaveable { mutableStateOf(ExploreFilter.Suggested) }
    var input by rememberSaveable { mutableStateOf("") }
    val prefix = input.trim().removePrefix("@").lowercase()
    val searching = input.isNotBlank()
    val key = if (searching) "search:$prefix" else filter.name
    val page = remember(key, people) {
        // The three ranked tabs retain their cursors for this signed-in session.
        if (searching) ExplorePage() else people.explorePages.getOrPut(key) { ExplorePage() }
    }
    val scope = rememberCoroutineScope()
    val following = people.ids

    fun load(reset: Boolean = false) {
        if (page.loading || following == null || (searching && prefix.length < 2)) return
        if (!reset && !page.more) return
        if (reset) {
            page.cursor = null
            page.mutualsLoaded = false
            page.recentExhausted = false
            page.searchIds = null
            page.searchOffset = 0
            page.more = true
            page.people.clear()
            page.pagesLoaded = 0
        }
        page.loading = true
        page.error = null
        scope.launch {
            var operation = if (searching) "Search" else filter.label
            try {
                val added = if (searching) {
                    val ids = page.searchIds ?: searchPeople(prefix)
                        .filterNot { it == people.me || it in following || it in dismissed }
                        .also { page.searchIds = it }
                    val batch = ids.drop(page.searchOffset).take(pageSize.toInt())
                    val results = coroutineScope {
                        batch.map { id -> async { person(id).get(Source.SERVER).await().card() } }.awaitAll().filterNotNull()
                    }
                    page.searchOffset += batch.size
                    page.more = page.searchOffset < ids.size
                    results
                } else {
                    if (filter == ExploreFilter.Suggested && !page.mutualsLoaded && following.isNotEmpty()) {
                        operation = "Suggested connections"
                        page.people.addAll(mutualSuggestions(following, people.me))
                        page.mutualsLoaded = true
                    }
                    operation = filter.label
                    val active = filter == ExploreFilter.Suggested && !page.recentExhausted
                    val order = if (filter == ExploreFilter.Suggested && !active) "createdAt" else filter.sort
                    val collection = db.collection("discovery")
                    var query = if (active) collection.whereGreaterThan("activeAt", Timestamp(0, 0)) else collection
                    query = query.orderBy(order, Query.Direction.DESCENDING)
                    page.cursor?.let { query = query.startAfter(it) }
                    val result = query.limit(pageSize).get(Source.SERVER).await()
                    page.cursor = result.documents.lastOrNull()
                    if (active && result.size() < pageSize) {
                        page.recentExhausted = true
                        page.cursor = null
                    } else page.more = result.size() == pageSize.toInt()
                    result.documents.mapNotNull { it.card() }
                }
                val known = page.people.mapTo(mutableSetOf()) { it.uid }
                page.people.addAll(added.filter { known.add(it.uid) })
                page.pagesLoaded++
                page.initialized = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val code = (e as? FirebaseFirestoreException)?.code?.let { " · $it" }.orEmpty()
                page.error = "$operation couldn’t load$code. ${e.localizedMessage.orEmpty()}"
            } finally {
                page.loading = false
            }
        }
    }

    LaunchedEffect(page, following != null) {
        if (!page.initialized) {
            if (searching) delay(320)
            load()
        }
    }
    val listState = key(key) { rememberLazyListState() }
    fun hidden(card: ExplorePerson): Boolean {
        val id = card.uid
        return id == people.me || id in dismissed || following == null || id in following ||
            people.confirmed[id] == true || (!card.privateAccount && people.pending[id] == true)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Text("Explore", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp))
        OutlinedTextField(
            value = input, onValueChange = { input = it.take(51) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), label = { Text("Name or @username") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (input.isNotEmpty()) IconButton({ input = "" }, Modifier.tapFeedback()) {
                    Icon(Icons.Outlined.Close, "Clear search")
                }
            }
        )
        if (!searching) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExploreFilter.entries.forEach { option ->
                FilterChip(filter == option, { filter = option }, { Text(option.label) }, Modifier.tapFeedback())
            }
        }
        PullToRefreshBox(
            modifier = Modifier.weight(1f),
            isRefreshing = page.loading && page.initialized,
            onRefresh = { load(reset = true) }
        ) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp)) {
                if (searching && prefix.length < 2) item {
                    Text("Enter at least two characters.", Modifier.padding(vertical = 18.dp))
                } else if (following == null || !page.initialized && page.error == null) {
                    items(4) { ExploreSkeleton() }
                }
                items(page.people, key = { it.uid }) { card ->
                    ExploreVisibility(!hidden(card)) {
                        PersonCard(card, if (searching) null else {
                            {
                                dismissed.add(card.uid)
                                preferences.edit().putStringSet("dismissed", dismissed.toSet()).apply()
                            }
                        })
                    }
                }
                val failure = page.error
                if (failure != null) item {
                    Text(failure, color = MaterialTheme.colorScheme.error)
                    TextButton({ load() }, Modifier.tapFeedback()) { Text("Retry") }
                } else if (page.initialized && page.more && following != null) item("next-page") {
                    // The footer enters composition only near the end of the loaded list.
                    val cursor = page.cursor?.id
                    val offset = page.searchOffset
                    val exhausted = page.recentExhausted
                    val visible = page.people.count { !hidden(it) }
                    if (page.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    else if (visible == 0 && page.pagesLoaded >= 2) {
                        Text(if (searching) "No matching people in these results." else "No new people to show right now")
                        TextButton({ load() }, Modifier.tapFeedback()) { Text("Check more") }
                    } else LaunchedEffect(page, cursor, offset, exhausted, page.pagesLoaded) { load() }
                } else if (page.initialized && page.people.none { !hidden(it) }) item {
                    Text(if (searching) "No users found." else "No new people to show right now",
                        Modifier.padding(vertical = 18.dp))
                }
            }
        }
    }
}

@Composable
private fun ExploreSkeleton() {
    val color = MaterialTheme.colorScheme.surfaceVariant
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).background(color, CircleShape))
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.fillMaxWidth(.5f).height(11.dp).background(color, RoundedCornerShape(6.dp)))
            Box(Modifier.fillMaxWidth(.75f).height(9.dp).background(color, RoundedCornerShape(6.dp)))
        }
    }
}

@Composable
private fun PersonCard(person: ExplorePerson, dismiss: (() -> Unit)?) {
    val profile = person.profile
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp).personLink(person.uid)) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(profile.displayName, profile.avatarUrl, profile.avatarBase64, Modifier.size(42.dp))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(profile.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (person.privateAccount) Icon(Icons.Outlined.Lock, "Private account",
                        Modifier.padding(end = 4.dp).size(13.dp))
                    Text("@${profile.username}", style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                if (profile.bio.isNotBlank()) Text(profile.bio, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${profile.activityCount} activities · ${profile.followerCount} followers",
                    style = MaterialTheme.typography.bodySmall)
                if (person.mutuals.isNotEmpty()) {
                    val others = person.mutuals.size - 1
                    val suffix = if (others == 0) "" else if (others == 1) " and 1 other" else " and $others others"
                    Text("Followed by @${person.mutuals.first()}$suffix", style = MaterialTheme.typography.bodySmall)
                }
            }
            FollowButton(person.uid, person.privateAccount)
            if (dismiss != null) IconButton(dismiss, Modifier.tapFeedback().size(40.dp)) {
                Icon(Icons.Outlined.Close, "Dismiss suggestion", Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ExploreVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, exit = shrinkVertically() + fadeOut()) { content() }
}
