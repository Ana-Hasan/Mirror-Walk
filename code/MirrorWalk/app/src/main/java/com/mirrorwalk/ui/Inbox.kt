package com.mirrorwalk.ui

import android.app.*
import android.app.job.*
import android.content.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import com.mirrorwalk.MainActivity
import com.mirrorwalk.data.inbox
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

internal val openInbox = mutableStateOf(false)
private var unread by mutableIntStateOf(0)
private const val id = 741
private fun uid() = FirebaseAuth.getInstance().currentUser?.uid
private fun Context.prefs() = getSharedPreferences("inbox",0)
private fun Context.manager() = getSystemService(NotificationManager::class.java)
private fun recent(user:String) = inbox(user).orderBy("at",Query.Direction.DESCENDING)
private fun DocumentSnapshot.time() = getTimestamp("at")?.let { it.seconds * 1000000000L + it.nanoseconds } ?: 0L
private fun DocumentSnapshot.action() = when(getString("kind")) {
    "follow" -> "started following you"
    "like" -> "liked your run"
    "heart" -> "liked your comment"
    "reply" -> "replied to your comment"
    else -> "commented on your run"
}

// Foreground listener and background job share one watermark on the main thread.
private fun Context.ping(user:String, event:DocumentSnapshot) {
    val p = prefs()
    if (uid()!=user || !manager().areNotificationsEnabled() || event.time() <=
        maxOf(p.getLong("ping$user",0), p.getLong("read$user",0))) return
    manager().createNotificationChannel(NotificationChannel("social","Social activity",NotificationManager.IMPORTANCE_DEFAULT))
    val intent = Intent(this,MainActivity::class.java).setAction("MirrorWalk.inbox")
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val alert = Notification.Builder(this,"social").setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle("MirrorWalk").setContentText("Someone " + event.action())
        .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
        .setContentIntent(PendingIntent.getActivity(this,id,intent,PendingIntent.FLAG_IMMUTABLE)).build()
    try {
        manager().notify(id,alert)
        p.edit().putLong("ping$user",event.time()).apply()
    } catch (_:SecurityException) { /* Permission revoked. */ }
}

class InboxJob : JobService() {
    private var task:Job? = null
    override fun onStartJob(params:JobParameters):Boolean {
        val user = uid() ?: return false
        if (!manager().areNotificationsEnabled()) return false
        task = CoroutineScope(Dispatchers.Main).launch {
            try { recent(user).limit(1).get(Source.SERVER).await().documents.firstOrNull()?.let { ping(user,it) } }
            catch (e:FirebaseFirestoreException) { android.util.Log.w("Inbox","Refresh: ${e.code}") }
            finally { if (isActive) jobFinished(params,false) }
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean { task?.cancel(); return false }
}

@Composable
internal fun InboxBell() {
    IconButton({ openInbox.value = true }) {
        BadgedBox(badge = { if (unread>0) Badge { Text(if (unread>=30) "30+" else "$unread") } }) {
            Icon(Icons.Outlined.Notifications,"Notifications")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InboxOverlay(user:String,nav:NavController) {
 key(user) {
    val ctx = LocalContext.current
    val life = LocalLifecycleOwner.current.lifecycle
    val p = remember { ctx.prefs() }
    var read by remember { mutableLongStateOf(p.getLong("read$user",0)) }
    var enabled by remember { mutableStateOf(ctx.manager().areNotificationsEnabled()) }
    var docs by remember { mutableStateOf<List<DocumentSnapshot>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var limit by remember { mutableLongStateOf(30) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        enabled = it
        p.edit().putBoolean("asked",true).apply()
    }
    DisposableEffect(user) {
        val scheduler = ctx.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(id)==null)
            scheduler.schedule(JobInfo.Builder(id,ComponentName(ctx,InboxJob::class.java))
                .setPeriodic(900000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
        onDispose {
            unread = 0
            if (uid()!=user) {
                ctx.manager().cancel(id)
                scheduler.cancel(id)
                openInbox.value = false
            }
        }
    }
    LaunchedEffect(life,limit,retry) {
        life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            enabled = ctx.manager().areNotificationsEnabled()
            error = null
            try {
                recent(user).limit(limit).snapshots(MetadataChanges.INCLUDE).collect {
                    docs = it.documents
                    if (!it.metadata.isFromCache && !openInbox.value)
                        it.documents.firstOrNull()?.let { event -> ctx.ping(user,event) }
                }
            } catch (e:FirebaseFirestoreException) { error = "Cannot load notifications · ${e.code}" }
        }
    }
    val count = docs.orEmpty().count { it.time()>read }
    SideEffect { unread = count }
    if (openInbox.value) {
        val previous = remember { read }
        val newest = docs?.firstOrNull()?.time() ?: 0L
        LaunchedEffect(newest) {
            ctx.manager().cancel(id)
            if (newest>read) {
                read = newest
                p.edit().putLong("read$user",read).apply()
            }
        }
        ModalBottomSheet(onDismissRequest = { openInbox.value = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxHeight(.85f).padding(horizontal = 18.dp)) {
                Text("Notifications",style = MaterialTheme.typography.titleLarge)
                TextButton({
                    if (!enabled && android.os.Build.VERSION.SDK_INT>=33 && !p.getBoolean("asked",false))
                        permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else ctx.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,ctx.packageName))
                }) { Text(if (enabled) "Manage phone alerts" else "Enable phone alerts") }
                error?.let { Text(it); TextButton({ retry++ }) { Text("Retry") } }
                if (error==null && docs==null) CircularProgressIndicator()
                if (error==null && docs?.isEmpty()==true) Text("No notifications yet")
                LazyColumn {
                    items(docs.orEmpty(),key = { it.id }) { event ->
                        val actor = event.getString("actor").orEmpty()
                        val post = event.getString("post").orEmpty()
                        val person = liveProfile(actor,null)
                        fun go(route:String) { openInbox.value = false; nav.navigate(route) }
                        ListItem(
                            modifier = Modifier.clickable { go(if (post.isEmpty()) "person/$actor" else "post/$post") },
                            headlineContent = { Text((person?.let { "@"+it.username } ?: "Someone") + " " + event.action()) },
                            supportingContent = { Text(android.text.format.DateUtils.getRelativeTimeSpanString(
                                event.time()/1000000L,System.currentTimeMillis(),60000L).toString()) },
                            leadingContent = { person?.let { ProfileAvatar(it.displayName,it.avatarUrl,it.avatarBase64,
                                Modifier.size(40.dp).clickable { go("person/$actor") }) } },
                            trailingContent = { if (event.time()>previous) Badge() })
                    }
                    if (docs?.size?.toLong()==limit) item { TextButton({ limit += 30 }) { Text("Load older") } }
                }
            }
        }
    } else LaunchedEffect(Unit) { limit = 30 }
 }
}
