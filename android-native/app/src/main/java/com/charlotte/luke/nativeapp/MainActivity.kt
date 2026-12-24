package com.charlotte.luke.nativeapp

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.charlotte.luke.nativeapp.data.AppUpdateChecker
import com.charlotte.luke.nativeapp.data.BiometricAuth
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.DownloadState
import com.charlotte.luke.nativeapp.data.OfflineConnectivity
import com.charlotte.luke.nativeapp.data.ReleaseDownloader
import com.charlotte.luke.nativeapp.data.SessionStore
import com.charlotte.luke.nativeapp.data.canInstallUnknownApps
import com.charlotte.luke.nativeapp.data.installApk
import com.charlotte.luke.nativeapp.data.openUnknownSourcesSettings
import com.charlotte.luke.nativeapp.logic.ReleaseCheckOutcome
import com.charlotte.luke.nativeapp.logic.ReleaseInfo
import com.charlotte.luke.nativeapp.logic.UpdateCheckOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.charlotte.luke.nativeapp.ui.AdventScreen
import com.charlotte.luke.nativeapp.ui.ApartScreen
import com.charlotte.luke.nativeapp.ui.BathroomScreen
import com.charlotte.luke.nativeapp.ui.BucketListScreen
import com.charlotte.luke.nativeapp.ui.CalendarScreen
import com.charlotte.luke.nativeapp.ui.DateSpinnerScreen
import com.charlotte.luke.nativeapp.ui.BingoPayout
import com.charlotte.luke.nativeapp.ui.DateBingoScreen
import com.charlotte.luke.nativeapp.ui.LoveCouponsScreen
import com.charlotte.luke.nativeapp.ui.PhotoHuntScreen
import com.charlotte.luke.nativeapp.ui.DiscoveriesScreen
import com.charlotte.luke.nativeapp.ui.GalleryScreen
import com.charlotte.luke.nativeapp.ui.VideoUploadScreen
import com.charlotte.luke.nativeapp.ui.VideosScreen
import com.charlotte.luke.nativeapp.ui.HubScreen
import com.charlotte.luke.nativeapp.ui.HugsScreen
import com.charlotte.luke.nativeapp.ui.NotificationBell
import com.charlotte.luke.nativeapp.ui.InfoScreen
import com.charlotte.luke.nativeapp.ui.JournalScreen
import com.charlotte.luke.nativeapp.ui.LoginScreen
import com.charlotte.luke.nativeapp.ui.LoveScreen
import com.charlotte.luke.nativeapp.ui.LoveStoreScreen
import com.charlotte.luke.nativeapp.ui.MessagesScreen
import com.charlotte.luke.nativeapp.ui.MilestonesScreen
import com.charlotte.luke.nativeapp.ui.MoodScreen
import com.charlotte.luke.nativeapp.ui.OpenWhenScreen
import com.charlotte.luke.nativeapp.ui.PlantScreen
import com.charlotte.luke.nativeapp.ui.PlushieClawScreen
import com.charlotte.luke.nativeapp.ui.ProfileScreen
import com.charlotte.luke.nativeapp.ui.QuestionNightScreen
import com.charlotte.luke.nativeapp.ui.RosterScanScreen
import com.charlotte.luke.nativeapp.ui.SecretsScreen
import com.charlotte.luke.nativeapp.ui.AchievementsScreen
import com.charlotte.luke.nativeapp.ui.AskTheHeartScreen
import com.charlotte.luke.nativeapp.ui.StatsScreen
import com.charlotte.luke.nativeapp.ui.StickersScreen
import com.charlotte.luke.nativeapp.ui.StoryScreen
import com.charlotte.luke.nativeapp.ui.SweetDreamsScreen
import com.charlotte.luke.nativeapp.ui.TimelineScreen
import com.charlotte.luke.nativeapp.ui.TwoTruthsScreen
import com.charlotte.luke.nativeapp.ui.VaultScreen
import com.charlotte.luke.nativeapp.ui.WatchScreen
import com.charlotte.luke.nativeapp.ui.BallCourseScreen
import com.charlotte.luke.nativeapp.ui.BubblePopScreen
import com.charlotte.luke.nativeapp.ui.ColorTapScreen
import com.charlotte.luke.nativeapp.ui.FourInARowScreen
import com.charlotte.luke.nativeapp.ui.GamesScreen
import com.charlotte.luke.nativeapp.ui.MemoryMatchScreen
import com.charlotte.luke.nativeapp.ui.OurWordScreen
import com.charlotte.luke.nativeapp.ui.SaveTheHeartScreen
import com.charlotte.luke.nativeapp.ui.WhiteboardScreen
import com.charlotte.luke.nativeapp.ui.WhiteboardFullscreen
import com.charlotte.luke.nativeapp.ui.WouldYouRatherScreen
import com.charlotte.luke.nativeapp.ui.WishlistScreen
import com.charlotte.luke.nativeapp.ui.WishesScreen
import com.charlotte.luke.nativeapp.ui.theme.CharlotteLukeTheme
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteCream
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // FragmentActivity (not plain ComponentActivity): the
        // fingerprint / face prompt needs one as its host. It is a
        // ComponentActivity underneath, so nothing else changes.
        // The repository and its stores live in the Application (one
        // per process) so a rotation can't build a second one with a
        // second offline-sync mutex.
        val app = application as CharlotteApplication
        setContent {
            CharlotteLukeTheme {
                CharlotteApp(app.repository, app.sessionStore, app.updateChecker, app.bingoPayout)
            }
        }
    }
}

private enum class Tab(val route: String, val label: String, val icon: String) {
    Hub("hub", "Hub", "🏠"),
    Calendar("calendar", "Calendar", "📅"),
    Mood("mood", "Mood", "😊"),
    Plant("plant", "Plant", "🌱"),
    Gallery("gallery", "Gallery", "📷"),
    Games("games", "Games", "🎮"),
}

@Composable
private fun CharlotteApp(
    repository: CharlotteRepository,
    sessionStore: SessionStore,
    updateChecker: AppUpdateChecker,
    bingoPayout: BingoPayout,
) {
    var signedInUser by remember { mutableStateOf(sessionStore.user?.takeIf { sessionStore.isSignedIn }) }

    // Fingerprint / face unlock for the sign-in. Built up here so the
    // login screen can use it too; it only holds the application
    // context and the session store, never an activity.
    val context = LocalContext.current
    val biometricAuth = remember { BiometricAuth(context.applicationContext, sessionStore) }

    if (signedInUser == null) {
        LoginScreen(
            repository = repository,
            biometricAuth = biometricAuth,
            onSignedIn = { user -> signedInUser = user },
        )
        return
    }

    val user = signedInUser ?: return
    // The NavController lives below the sign-in return on purpose:
    // signing out forgets it, so signing back in starts with a fresh
    // empty back stack instead of the old one.
    val navController = rememberNavController()

    // One way to move between screens: a double-tap can't stack the
    // same screen twice, and a link the app has no screen for (a
    // retired page in a notification) is ignored instead of crashing.
    fun go(route: String) {
        try {
            navController.navigate(route) { launchSingleTop = true }
        } catch (_: IllegalArgumentException) {
            // Unknown route — stay where we are.
        }
    }

    val scope = rememberCoroutineScope()
    val releaseDownloader = remember { ReleaseDownloader() }

    // Release updates, once per sign-in. Releases are the source of
    // truth for installable updates: a newer `native-v*` release
    // offers a Download button on the Hub and in Profile. Anything
    // else falls back to the branch-head check (pull + rebuild) —
    // including when no releases are published yet.
    var updateNotice by remember { mutableStateOf<UpdateCheckOutcome.Available?>(null) }
    var releaseNotice by remember { mutableStateOf<ReleaseInfo?>(null) }
    var downloadState by remember { mutableStateOf<DownloadState>(DownloadState.Idle) }
    LaunchedEffect(user) {
        try {
            when (val release = updateChecker.checkRelease(BuildConfig.VERSION_CODE)) {
                is ReleaseCheckOutcome.Available -> releaseNotice = release.release
                else -> when (val result = updateChecker.check(BuildConfig.BUILD_COMMIT_SHA)) {
                    is UpdateCheckOutcome.Available -> updateNotice = result
                    else -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Update checks are silent on launch, even if one fails oddly.
        }
    }

    // Downloads a release APK into the app's private files dir, with
    // progress. Never downloads from anywhere except a `native-v*`
    // release asset on this repo (ReleaseDownloader enforces that).
    fun startReleaseDownload(info: ReleaseInfo) {
        // A double-tap must not start two downloads writing the same file.
        if (downloadState is DownloadState.Downloading) return
        scope.launch {
            downloadState = DownloadState.Downloading(0f)
            try {
                val file = releaseDownloader.download(context.applicationContext, info) { progress ->
                    downloadState = DownloadState.Downloading(progress)
                }
                downloadState = DownloadState.Downloaded(file, info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                downloadState = DownloadState.Failed(
                    e.message ?: "The download failed. Try again when you're online.",
                )
            }
        }
    }

    // Opens the downloaded APK in the system installer. Android 8+
    // only allows that once "Install unknown apps" is on for this
    // app, so when it is off the state says so and the Open Settings
    // button sends Luke to that exact setting — the download stays
    // ready, and Install works once he comes back.
    fun installRelease() {
        val downloaded = when (val state = downloadState) {
            is DownloadState.Downloaded -> state.file to state.release
            is DownloadState.NeedsPermission -> state.file to state.release
            else -> return
        }
        val (file, release) = downloaded
        if (!canInstallUnknownApps(context)) {
            downloadState = DownloadState.NeedsPermission(file, release)
            return
        }
        if (installApk(context, file)) {
            // The system installer takes over from here; if Luke
            // cancels it, the next Download reuses the file already
            // on the phone, so it is instant.
            downloadState = DownloadState.Idle
        } else {
            downloadState = DownloadState.Failed("Could not open the installer. Try again.")
        }
    }

    // Flush the bathroom/mood outbox whenever the connection comes
    // back, while the app is alive. The Mood and Bathroom screens
    // flush on load too, for the case the app was fully closed.
    DisposableEffect(Unit) {
        val connectivity = OfflineConnectivity(context)
        connectivity.register {
            scope.launch {
                try {
                    repository.syncOfflineQueue()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The queue stays saved for the next reconnection.
                }
            }
        }
        onDispose { connectivity.unregister() }
    }
    // The whiteboard's true fullscreen (WhiteboardScreen) hides the
    // bottom nav and the Scaffold padding too, so the board is
    // edge-to-edge; everything comes back when it shrinks.
    val whiteboardFullscreen = WhiteboardFullscreen.isFullscreen
    Scaffold(
        containerColor = SiteCream,
        // Batch A (parity): the notification bell lives in the top bar
        // on every screen once signed in (the login screen returns
        // before this Scaffold). It hides itself until its first
        // successful fetch, and stays hidden on the whiteboard's
        // fullscreen board along with the bottom nav.
        topBar = {
            if (!whiteboardFullscreen) {
                // statusBarsPadding: with targetSdk 36 the app is
                // edge-to-edge on Android 15+, so without it the
                // title and bell sit under the status bar. On older
                // Android it adds nothing — the window is already
                // inset there. The background paints behind the
                // status bar, the content sits below it.
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color.White).statusBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Charlotte & Luke 💛",
                        fontWeight = FontWeight.Bold,
                        color = SiteNavyHeading,
                        fontSize = 16.sp,
                    )
                    NotificationBell(repository, user, onNavigate = ::go)
                }
            }
        },
        bottomBar = {
            if (!whiteboardFullscreen) {
                NavigationBar(containerColor = Color.White.copy(alpha = 0.96f)) {
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val current = backStackEntry?.destination?.route?.substringBefore("/")
                    for (tab in Tab.entries) {
                        val selected = current == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                // Land on the tab itself, not back inside
                                // a child screen: without this, tapping
                                // Games while a game is open restores the
                                // saved [games, game] stack and the tab
                                // feels stuck. The child's saved state is
                                // discarded — each screen reloads its own.
                                navController.popBackStack(tab.route, inclusive = false)
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Text(tab.icon, fontSize = 20.sp) },
                            label = { Text(tab.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = SiteBlue,
                                selectedTextColor = SiteBlue,
                                indicatorColor = Color(0xFFEAF4FB),
                                unselectedIconColor = SiteNavyHeading,
                                unselectedTextColor = Color(0xFF5C7C93),
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Tab.Hub.route,
            modifier = if (whiteboardFullscreen) Modifier else Modifier.padding(padding),
        ) {
            composable(Tab.Hub.route) {
                HubScreen(
                    repository, user,
                    onSignOut = {
                        repository.signOut()
                        signedInUser = null
                    },
                    onNavigate = ::go,
                    updateAvailable = updateNotice,
                    releaseAvailable = releaseNotice,
                    downloadState = downloadState,
                    onDownloadRelease = ::startReleaseDownload,
                    onInstallRelease = ::installRelease,
                    onOpenUnknownSources = { openUnknownSourcesSettings(context) },
                )
            }
            composable(Tab.Calendar.route) { CalendarScreen(repository, user, onNavigate = ::go) }
            composable(Tab.Mood.route) { MoodScreen(repository, user) }
            composable(Tab.Plant.route) { PlantScreen(repository, user) }
            composable(Tab.Gallery.route) { GalleryScreen(repository) }
            // Full screens reached from hub panels (not bottom tabs).
            composable("advent") { AdventScreen(repository, user, onNavigate = ::go) }
            composable("wyr") { WouldYouRatherScreen(repository, user) }
            composable("secrets") { SecretsScreen(repository, user) }
            composable("open-when") { OpenWhenScreen(repository, user) }
            composable("vault") { VaultScreen(repository) }
            composable("messages") { MessagesScreen(repository, user) }
            composable("apart") { ApartScreen(repository, user) }
            composable("bathroom") { BathroomScreen(repository, user) }
            composable("question-night") { QuestionNightScreen(repository, user) }
            // Batch D: games + whiteboard (games.html, ball-course.html,
            // hangman.html, whiteboard.html).
            composable("games") { GamesScreen(onNavigate = ::go) }
            composable("date-bingo") { DateBingoScreen(repository, user, bingoPayout) }
            composable("photo-hunt") { PhotoHuntScreen(repository, user) }
            composable("love-coupons") { LoveCouponsScreen(repository, user) }
            composable("four-in-a-row") { FourInARowScreen(repository, user) }
            composable("bubble-pop") { BubblePopScreen(repository, user) }
            composable("color-tap") { ColorTapScreen() }
            composable("ball-course") { BallCourseScreen(user) }
            composable("memory-match") { MemoryMatchScreen(repository, user) }
            composable("our-word") { OurWordScreen(repository, user) }
            composable("save-the-heart") { SaveTheHeartScreen(repository, user) }
            composable("ask-the-heart") { AskTheHeartScreen() }
            composable("plushie-claw") { PlushieClawScreen(repository, user) }
            composable("two-truths") { TwoTruthsScreen(repository, user) }
            composable("whiteboard") { WhiteboardScreen(repository, user) }
            composable("spinner") { DateSpinnerScreen() }
            composable("love") { LoveScreen(repository, user) }
            composable("hugs") { HugsScreen(repository, user) }
            composable("wishes") { WishesScreen(repository, user) }
            composable("sweet-dreams") { SweetDreamsScreen(repository, user) }
            composable("love-store") { LoveStoreScreen(repository, user) }
            composable("discoveries") { DiscoveriesScreen(repository, user, onNavigate = ::go) }
            composable("videos") { VideosScreen(repository, user, onNavigate = ::go) }
            composable("video-upload") { VideoUploadScreen(repository) }
            composable("stickers") { StickersScreen(repository, user) }
            composable("roster-scan") { RosterScanScreen(repository, user, onBack = { navController.popBackStack() }) }
            composable("achievements") { AchievementsScreen(repository, user) }
            composable("stats") { StatsScreen(repository, user) }
            composable("about") { InfoScreen(repository, user, "about", onNavigate = ::go) }
            composable("rules") { InfoScreen(repository, user, "rules") }
            composable("privacy") { InfoScreen(repository, user, "privacy", onNavigate = ::go) }
            composable("terms") { InfoScreen(repository, user, "terms", onNavigate = ::go) }
            composable("watch") { WatchScreen(repository, user) }
            composable("journal") { JournalScreen(repository, user) }
            composable("wishlist") { WishlistScreen(repository, user) }
            composable("bucket") { BucketListScreen(repository, user) }
            composable("milestones") { MilestonesScreen(repository, user) }
            composable("timeline") { TimelineScreen(repository, user) }
            composable("story") { StoryScreen(repository, user) }
            composable("profile") {
                ProfileScreen(
                    repository, user,
                    biometricAuth = biometricAuth,
                    updateChecker = updateChecker,
                    releaseAvailable = releaseNotice,
                    downloadState = downloadState,
                    onDownloadRelease = ::startReleaseDownload,
                    onInstallRelease = ::installRelease,
                    onOpenUnknownSources = { openUnknownSourcesSettings(context) },
                    onSignOut = {
                        repository.signOut()
                        signedInUser = null
                    },
                )
            }
        }
    }
}
