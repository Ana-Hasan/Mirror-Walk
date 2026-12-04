package com.mirrorwalk

import android.os.Bundle
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mirrorwalk.auth.AuthUiState
import com.mirrorwalk.auth.AuthViewModel
import com.mirrorwalk.AppearanceViewModel
import com.mirrorwalk.data.FirestoreListState
import com.mirrorwalk.data.UserProfile
import com.mirrorwalk.ui.AppBottomBar
import com.mirrorwalk.ui.AuthScreen
import com.mirrorwalk.ui.HomeScreen
import com.mirrorwalk.ui.MainTab
import com.mirrorwalk.ui.ProfileFormScreen
import com.mirrorwalk.ui.ProfileScreen
import com.mirrorwalk.ui.RunScreen
import com.mirrorwalk.ui.RunSummaryScreen
import com.mirrorwalk.ui.RunsListScreen
import com.mirrorwalk.ui.GhostArScreen
import com.mirrorwalk.ui.MyPublicPostsScreen
import com.mirrorwalk.ui.PublicRunDetailsScreen
import com.mirrorwalk.ui.PublicRouteMapScreen
import com.mirrorwalk.ui.RunPostEditorScreen
import com.mirrorwalk.ui.SettingsScreen
import com.mirrorwalk.ui.theme.ThemeMode
import com.mirrorwalk.ui.theme.MirrorWalkTheme

class MainActivity : ComponentActivity() {
    private val pendingPost = androidx.compose.runtime.mutableStateOf<String?>(null)

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingPost", pendingPost.value)
        super.onSaveInstanceState(outState)
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        com.mirrorwalk.ui.sharedPostId(intent)?.let { pendingPost.value = it }
        if (intent.action == "MirrorWalk.inbox") com.mirrorwalk.ui.openInbox.value = true
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null && intent.action == "MirrorWalk.inbox") com.mirrorwalk.ui.openInbox.value = true
        pendingPost.value = if (savedInstanceState == null) com.mirrorwalk.ui.sharedPostId(intent)
            else savedInstanceState.getString("pendingPost")
        setContent { MirrorWalkApp(window, pendingPost.value, { pendingPost.value = null }) }
    }
}

@Composable
private fun MirrorWalkApp(
    window: Window,
    pendingPost: String?,
    onPostOpened: () -> Unit,
    authViewModel: AuthViewModel = viewModel(),
    socialViewModel: SocialViewModel = viewModel(),
    appearanceViewModel: AppearanceViewModel = viewModel()
) {
    val account by authViewModel.uiState.collectAsStateWithLifecycle()
    val themeMode by appearanceViewModel.themeMode.collectAsStateWithLifecycle()
    MirrorWalkTheme(themeMode, isSystemInDarkTheme(), window) {
        when {
            account.checkingSession || (account.user != null && account.checkingProfile) -> LoadingAccount()
            account.user == null -> AuthScreen(account, authViewModel)
            account.profile == null && !account.profileSetupDeferred ->
                ProfileFormScreen(
                    account.user!!,
                    null,
                    account,
                    authViewModel,
                    onContinueWithoutCloudProfile = authViewModel::continueWithoutCloudProfile
                )
            else -> androidx.compose.runtime.key(account.user!!.uid) {
                SignedInApp(account, account.profile, authViewModel, viewModel(key = "runs:" + account.user!!.uid),
                    socialViewModel, appearanceViewModel, themeMode, pendingPost, onPostOpened)
            }
        }
    }
}

@Composable
private fun LoadingAccount() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text("Loading your MirrorWalk account…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SignedInApp(
    account: AuthUiState,
    profile: UserProfile?,
    authViewModel: AuthViewModel,
    runViewModel: RunViewModel,
    socialViewModel: SocialViewModel,
    appearanceViewModel: AppearanceViewModel,
    themeMode: ThemeMode,
    pendingPost: String?,
    onPostOpened: () -> Unit
) {
    val user = account.user ?: return
    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()
    androidx.compose.runtime.LaunchedEffect(pendingPost, entry != null) {
        if (pendingPost != null && entry != null) {
            navController.navigate("post/$pendingPost") { launchSingleTop = true }
            onPostOpened()
        }
    }
    val route = entry?.destination?.route ?: MainTab.HOME.route
    val mainRoute = route in setOf(MainTab.HOME.route, MainTab.EXPLORE.route, MainTab.RECORD.route, MainTab.INBOX.route, MainTab.PROFILE.route)
    val selectedTab = when (route) {
        MainTab.HOME.route -> MainTab.HOME
        MainTab.EXPLORE.route -> MainTab.EXPLORE
        MainTab.INBOX.route, "message/{peer}" -> MainTab.INBOX
        MainTab.PROFILE.route, "edit-profile", "settings" -> MainTab.PROFILE
        else -> MainTab.RECORD
    }

    fun selectTab(tab: MainTab) {
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
                val contentModifier = if (mainRoute) {
                    Modifier.fillMaxSize().padding(bottom = 98.dp)
                } else Modifier.fillMaxSize()
                com.mirrorwalk.ui.PeopleHost(user.uid, profile, navController, MainTab.PROFILE.route) {
                com.mirrorwalk.ui.AchievementsHost(user.uid, runViewModel) {
                com.mirrorwalk.ui.InboxOverlay(user.uid, navController)
                NavHost(
                    navController = navController,
                    startDestination = MainTab.HOME.route,
                    modifier = contentModifier
                ) {
                    composable("search") { com.mirrorwalk.ui.PeopleList() }
                    composable("connections/{id}/{kind}") {
                        com.mirrorwalk.ui.PeopleList(it.arguments!!.getString("id")!!, it.arguments!!.getString("kind")!!)
                    }
                    composable("person/{id}") {
                        ProfileScreen(user, null, socialViewModel, {}, {},
                            { navController.navigate("post/$it") },
                            { navController.navigate("public-route/$it") }, {},
                            it.arguments!!.getString("id")!!,
                            onBack = { navController.popBackStack() },
                            onHome = { navController.popBackStack(MainTab.HOME.route, false) })
                    }
                    composable(MainTab.HOME.route) {
                        HomeScreen(
                            user = user,
                            profile = profile,
                            socialViewModel = socialViewModel,
                            onOpenProfile = { selectTab(MainTab.PROFILE) },
                            onOpenPost = { postId -> navController.navigate("post/$postId") },
                            onOpenRoute = { postId -> navController.navigate("public-route/$postId") }
                        )
                    }
                    composable(MainTab.EXPLORE.route) {
                        com.mirrorwalk.ui.ExploreScreen()
                    }
                    composable(MainTab.INBOX.route) {
                        com.mirrorwalk.ui.DirectInbox()
                    }
                    composable("message/{peer}") { destination ->
                        com.mirrorwalk.ui.DirectConversation(destination.arguments?.getString("peer").orEmpty()) {
                            navController.popBackStack()
                        }
                    }
                    composable(MainTab.RECORD.route) {
                        val state by runViewModel.uiState.collectAsStateWithLifecycle()
                        
                        RunScreen(
                            state = state,
                            onStartOrResume = runViewModel::startOrResume,
                            onPause = runViewModel::pause,
                            onStop = runViewModel::stop,
                            onNewRun = runViewModel::clearForNewRun,
                            onShowSavedRun = { id -> navController.navigate("summary/$id") },
                            onOpenArGhost = { navController.navigate("ar-ghost") },
                            onGhostModeChanged = runViewModel::setGhostModeEnabled,
                            onOpenRuns = { navController.navigate("runs") },
                            profileSetupPending = profile == null,
                            savedRunCount = state.runCount
                        )
                    }
                    composable(MainTab.PROFILE.route) {
                        ProfileScreen(
                            user = user,
                            initialProfile = profile,
                            socialViewModel = socialViewModel,
                            onEdit = { navController.navigate("edit-profile") },
                            onSettings = { navController.navigate("settings") },
                            onOpenPost = { postId -> navController.navigate("post/$postId") },
                            onOpenRoute = { postId -> navController.navigate("public-route/$postId") },
                            onViewAll = { navController.navigate("my-posts") },
                        )
                    }
                    composable("follow-requests") { com.mirrorwalk.ui.FollowRequestsScreen(user.uid) { navController.popBackStack() } }
                    composable("settings") {
                        SettingsScreen(
                            uid = user.uid,
                            onRequests = { navController.navigate("follow-requests") },
                            themeMode = themeMode,
                            onThemeModeSelected = appearanceViewModel::setThemeMode,
                            onSignOut = authViewModel::signOut,
                            onBack = navController::popBackStack
                        )
                    }
                    composable("edit-profile") {
                        ProfileFormScreen(user, profile, account, authViewModel, onBack = navController::popBackStack)
                    }
                    composable("runs") {
                        val ownPostsFlow = androidx.compose.runtime.remember(user.uid) {
                            socialViewModel.observeUserPosts(user.uid)
                        }
                        val ownPosts by ownPostsFlow.collectAsStateWithLifecycle(
                            initialValue = FirestoreListState()
                        )
                        RunsListScreen(
                            viewModel = runViewModel,
                            publicRunIds = ownPosts.items.mapTo(mutableSetOf()) { it.localRunId },
                            onBack = navController::popBackStack,
                            onOpenRun = { id -> navController.navigate("summary/$id") },
                            onPostRun = { id -> navController.navigate("post-run/$id") }
                        )
                    }
                    composable("post-run/{runId}") { destination ->
                        val runId = destination.arguments?.getString("runId")?.toLongOrNull() ?: return@composable
                        RunPostEditorScreen(
                            runId = runId,
                            uid = user.uid,
                            profile = profile,
                            runViewModel = runViewModel,
                            socialViewModel = socialViewModel,
                            onBack = navController::popBackStack,
                            onPosted = {
                                authViewModel.refreshProfile()
                                navController.popBackStack()
                            }
                        )
                    }
                    composable("post/{postId}") { destination ->
                        val postId = destination.arguments?.getString("postId") ?: return@composable
                        PublicRunDetailsScreen(
                            postId = postId,
                            uid = user.uid,
                            socialViewModel = socialViewModel,
                            onBack = navController::popBackStack,
                            onOpenRoute = { navController.navigate("public-route/$postId") }
                        )
                    }
                    composable("public-route/{postId}") { destination ->
                        val postId = destination.arguments?.getString("postId") ?: return@composable
                        PublicRouteMapScreen(
                            postId = postId,
                            socialViewModel = socialViewModel,
                            onBack = navController::popBackStack
                        )
                    }
                    composable("my-posts") {
                        MyPublicPostsScreen(
                            uid = user.uid,
                            socialViewModel = socialViewModel,
                            onBack = navController::popBackStack,
                            onOpenPost = { postId -> navController.navigate("post/$postId") },
                            onOpenRoute = { postId -> navController.navigate("public-route/$postId") },
                            onPostDeleted = authViewModel::refreshProfile
                        )
                    }
                    composable("summary/{runId}") { destination ->
                        val runId = destination.arguments?.getString("runId")?.toLongOrNull() ?: return@composable
                        RunSummaryScreen(runId = runId, viewModel = runViewModel, onBack = navController::popBackStack)
                    }
                    composable("ar-ghost") {
                        val state by runViewModel.uiState.collectAsStateWithLifecycle()
                        if (state.ghost == null) androidx.compose.runtime.LaunchedEffect(Unit) { navController.popBackStack() }
                        else GhostArScreen(state, navController::popBackStack, runViewModel::pause, runViewModel::startOrResume)
                    }
                }
                }
                }
                if (mainRoute) {
                    AppBottomBar(
                        selectedTab = selectedTab,
                        onSelect = ::selectTab,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
        }
    }
}
