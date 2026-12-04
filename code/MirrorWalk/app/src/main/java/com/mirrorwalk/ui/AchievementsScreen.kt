package com.mirrorwalk.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import com.mirrorwalk.RunViewModel
import com.mirrorwalk.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.tasks.await
import java.text.DateFormat
import java.util.Date

private fun awards(uid: String) = person(uid).collection("achievements")

private class AchievementsState {
    var facts by mutableStateOf<BadgeFacts?>(null)
    var backfill by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var celebration by mutableStateOf<Badge?>(null)
    var extra by mutableIntStateOf(0)
    var retry by mutableIntStateOf(0)
}

private val LocalAchievementState = staticCompositionLocalOf<AchievementsState> { error("Achievements host missing") }

@Composable
internal fun AchievementsHost(uid: String, runViewModel: RunViewModel, content: @Composable () -> Unit) {
    val state = remember(uid) { AchievementsState() }
    LaunchedEffect(uid, state.retry) {
        state.error = null
        val publicEvidence = combine(
            person(uid).snapshots(MetadataChanges.INCLUDE).filterNot { it.metadata.isFromCache },
            db.collection("posts").whereEqualTo("authorUid", uid)
                .whereEqualTo("visibility", "public").orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(1).snapshots(MetadataChanges.INCLUDE).filterNot { it.metadata.isFromCache }
        ) { profile, posts ->
            if (!profile.metadata.isFromCache && profile.exists() && !posts.metadata.isFromCache &&
                profile.getBoolean("isPrivate") != true) posts.documents.firstOrNull()?.id else null
        }.map<String?, Pair<Boolean, String?>> { true to it }
            .onStart { emit(false to null) }
            .catch { emit(false to null) }
        var publicBaselineSeen = false
        var previous: Set<String>? = null
        val processed = mutableSetOf<String>()
        combine(
            runViewModel.observeRuns().map { runFacts(it, runViewModel::decodePath) }.flowOn(Dispatchers.Default),
            publicEvidence,
            snapshotFlow { state.backfill }
        ) { local, evidence, backfill ->
            Triple(local.copy(publicPost = evidence.second), evidence.first, backfill)
        }.catch { state.error = "Could not check badge progress." }
            .collect { (facts, publicConfirmed, backfill) ->
                state.facts = facts
                val qualifying = badges.filter { it.progress(facts).met }
                val before = previous
                previous = qualifying.map { it.id }.toSet()
                // Existing records are awarded when the user opens Achievements. New milestones celebrate.
                val newlyMet = qualifying.filter {
                    before != null && it.id !in before && (it.id != "going_public" || publicBaselineSeen)
                }
                if (publicConfirmed) publicBaselineSeen = true
                val created = mutableListOf<Badge>()
                state.error = null
                for (badge in qualifying) {
                    if ((badge !in newlyMet && !backfill) || badge.id in processed) continue
                    try {
                        val awarded = db.runTransaction { transaction ->
                            val doc = awards(uid).document(badge.id)
                            if (transaction.get(doc).exists()) false else {
                                val data = mutableMapOf<String, Any>("earnedAt" to FieldValue.serverTimestamp())
                                if (badge.id == "going_public") data["postId"] = requireNotNull(facts.publicPost)
                                transaction.set(doc, data)
                                true
                            }
                        }.await()
                        processed.add(badge.id)
                        if (awarded && badge in newlyMet) created += badge
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        state.error = "Could not sync badges. Check your connection and retry."
                    }
                }
                if (created.isNotEmpty()) {
                    if (state.celebration == null) {
                        state.celebration = created.first()
                        state.extra = created.size - 1
                    } else state.extra += created.size
                }
            }
    }

    CompositionLocalProvider(LocalAchievementState provides state, content = content)
    state.celebration?.let { badge ->
        AlertDialog(
            onDismissRequest = { state.celebration = null },
            title = { Text("Badge earned") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    BadgeArt(badge, 140)
                    Text(badge.title, style = MaterialTheme.typography.titleLarge)
                    if (state.extra > 0) Text("+ ${state.extra} more in Achievements")
                }
            },
            confirmButton = { TextButton({ state.celebration = null }) { Text("Done") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AchievementsSection(uid: String, own: Boolean) {
    val state = LocalAchievementState.current
    LaunchedEffect(own) { if (own) state.backfill = true }
    var earned by remember(uid) { mutableStateOf<Map<String, Date>?>(null) }
    var error by remember(uid) { mutableStateOf<String?>(null) }
    var retry by remember(uid) { mutableIntStateOf(0) }
    var selected by remember(uid) { mutableStateOf<Badge?>(null) }
    LaunchedEffect(uid, retry) {
        error = null
        awards(uid).snapshots(MetadataChanges.INCLUDE).catch {
            earned = null
            error = "Could not load achievements."
        }.collect { snapshot ->
            earned = if (snapshot.metadata.isFromCache) null else snapshot.documents.mapNotNull { doc ->
                doc.getTimestamp("earnedAt")?.toDate()?.let { doc.id to it }
            }.toMap()
        }
    }
    if (error != null) Row(verticalAlignment = Alignment.CenterVertically) {
        Text(error.orEmpty(), Modifier.weight(1f))
        TextButton({ retry++ }) { Text("Retry") }
    }
    if (own && state.error != null) Row(verticalAlignment = Alignment.CenterVertically) {
        Text(state.error.orEmpty(), Modifier.weight(1f))
        TextButton({ state.retry++ }) { Text("Retry sync") }
    }
    val dates = earned
    if (dates == null) {
        if (error == null) Text("Loading achievements…")
        return
    }
    val unlocked = badges.filter { it.id in dates }.sortedByDescending { dates[it.id] }
    Text("${unlocked.size} of ${badges.size} earned", style = MaterialTheme.typography.titleLarge)
    if (unlocked.isEmpty()) {
        Text(if (own) "Save your first run to earn First Steps." else "No badges earned yet.")
    } else {
        Spacer(Modifier.height(12.dp))
        Text("Earned badges", style = MaterialTheme.typography.titleMedium)
        for (pair in unlocked.chunked(2)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (badge in pair) {
                    Card(Modifier.weight(1f).clickable { selected = badge }) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            BadgeArt(badge, 92)
                            Text(badge.title, textAlign = TextAlign.Center)
                            Text(dateLabel(dates.getValue(badge.id)), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    if (own) {
        val facts = state.facts
        val locked = badges.filterNot { it.id in dates }
        if (locked.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Available badges", style = MaterialTheme.typography.titleMedium)
            val rows = locked.map { it to facts?.let(it.progress) }
                .sortedByDescending { (_, progress) -> progress?.let { it.value / it.target } ?: 0.0 }
            rows.forEach { (badge, progress) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BadgeArt(badge, 64, locked = true)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(badge.title, style = MaterialTheme.typography.titleSmall)
                        Text(badge.requirement, style = MaterialTheme.typography.bodySmall)
                        if (progress != null) {
                            val ratio = (progress.value / progress.target).coerceIn(0.0, 1.0).toFloat()
                            LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp))
                            Text("${number(progress.value)} / ${number(progress.target)} ${progress.unit}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
    selected?.let { badge ->
        val earnedDate = dates[badge.id]
        if (earnedDate != null) ModalBottomSheet(onDismissRequest = { selected = null }) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                BadgeArt(badge, 220)
                Text(badge.title, style = MaterialTheme.typography.headlineSmall)
                Text(badge.requirement, textAlign = TextAlign.Center)
                Text("Earned ${dateLabel(earnedDate)}", Modifier.padding(top = 10.dp))
            }
        }
    }
}

@Composable
private fun BadgeArt(badge: Badge, size: Int, locked: Boolean = false) {
    val grayscale = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    Image(painterResource(badge.artwork), contentDescription = null,
        modifier = Modifier.size(size.dp).alpha(if (locked) .53f else 1f),
        colorFilter = if (locked) grayscale else null)
}

private fun dateLabel(date: Date): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(date)
private fun number(value: Double): String = java.text.NumberFormat.getNumberInstance().apply {
    maximumFractionDigits = 2
}.format(value)
