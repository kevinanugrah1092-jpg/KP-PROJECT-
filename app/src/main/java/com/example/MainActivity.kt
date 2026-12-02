package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AuthRepository
import com.example.data.MovieRepository
import com.example.data.SocialRepository
import com.example.data.authStateFlow
import com.example.model.NotificationType
import com.example.service.MovieUploadForegroundService
import com.example.ui.components.AppBottomNavigation
import com.example.ui.components.AppTopBar
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CategoryBrowseScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MovieDetailScreen
import com.example.ui.screens.MyListScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SupportChatScreen
import com.example.ui.theme.CinemaBlackBackground
import com.example.ui.theme.KPProjectMovieTheme
import com.example.ui.viewmodel.MovieViewModel
import com.example.ui.viewmodel.Screen
import com.example.util.AppNotificationHelper
import com.example.util.OfflineDownloadManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val pendingDeepLinkIntent = MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppNotificationHelper.ensureChannel(this)
        pendingDeepLinkIntent.value = intent

        setContent {
            val deepLinkIntent by pendingDeepLinkIntent.collectAsStateWithLifecycle()
            KPProjectMovieTheme {
                AppContent(
                    deepLinkIntent = deepLinkIntent,
                    onConsumeDeepLink = { pendingDeepLinkIntent.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDeepLinkIntent.value = intent
    }
}

@Composable
fun AppContent(
    deepLinkIntent: Intent? = null,
    onConsumeDeepLink: () -> Unit = {}
) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: MovieViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        MovieViewModel(
                            repository = MovieRepository(db, auth),
                            socialRepository = SocialRepository(db, auth),
                            db = db,
                            currentUserId = uid,
                            appContext = app.applicationContext,
                            initialFirebaseUser = user
                        )
                    }
                }
            )
            MainFeatureScreen(
                viewModel = viewModel,
                deepLinkIntent = deepLinkIntent,
                onConsumeDeepLink = onConsumeDeepLink
            )
        }
    }
}

@Composable
fun MainFeatureScreen(
    viewModel: MovieViewModel,
    deepLinkIntent: Intent? = null,
    onConsumeDeepLink: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentScreen by viewModel.currentScreen.collectAsState()
    val moviesUiState by viewModel.moviesUiState.collectAsState()
    val allMovies by viewModel.allMovies.collectAsState()
    val filteredMovies by viewModel.filteredMovies.collectAsState()
    val myListMovies by viewModel.myListMovies.collectAsState()
    val watchHistory by viewModel.watchHistory.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val adminState by viewModel.adminState.collectAsState()
    val adminCredentialStatus by viewModel.adminCredentialStatus.collectAsState()
    val userSession by viewModel.userSession.collectAsState()
    val authError by viewModel.authError.collectAsState()
    val isRefreshingCatalog by viewModel.isRefreshingCatalog.collectAsState()
    val offlineDownloads by viewModel.offlineDownloads.collectAsState()
    val downloadProgressMap by viewModel.downloadProgressMap.collectAsState()
    val notifications by viewModel.notifications.collectAsState()
    val ratingSummaries by viewModel.ratingSummaries.collectAsState()
    val ownSupportThread by viewModel.ownSupportThread.collectAsState()
    val registeredUsersForAdmin by viewModel.registeredUsersForAdmin.collectAsState()
    val allRatingsForAdmin by viewModel.allRatingsForAdmin.collectAsState()
    val allCommentsForAdmin by viewModel.allCommentsForAdmin.collectAsState()
    val allSupportThreadsForAdmin by viewModel.allSupportThreadsForAdmin.collectAsState()
    val uploadJobState by viewModel.uploadJobState.collectAsState()
    val notificationPreferences by viewModel.notificationPreferences.collectAsState()
    val apkDistributionInfo by viewModel.apkDistributionInfo.collectAsState()
    val apkGenerationProgress by viewModel.apkGenerationProgress.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(authError) {
        val msg = authError
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearAuthError()
        }
    }

    // Dispatch local Android notifications for newly arrived Firestore items (without spamming history on start)
    val seenNotifIds = remember { mutableSetOf<String>() }
    var initializedNotifs by remember { mutableStateOf(false) }
    LaunchedEffect(notifications) {
        if (!initializedNotifs) {
            notifications.forEach { seenNotifIds.add(it.id) }
            initializedNotifs = true
        } else {
            notifications.forEach { notif ->
                if (notif.id.isNotBlank() && !seenNotifIds.contains(notif.id)) {
                    seenNotifIds.add(notif.id)
                    if (notif.createdByUid != viewModel.currentUserId) {
                        AppNotificationHelper.showSystemNotification(context, notif)
                    }
                }
            }
        }
    }

    // Handle deep links when tapping an Android notification
    LaunchedEffect(deepLinkIntent, allMovies, userSession.isAdmin) {
        val intent = deepLinkIntent ?: return@LaunchedEffect
        val openAdminUpload = intent.getBooleanExtra(MovieUploadForegroundService.EXTRA_OPEN_ADMIN_UPLOAD, false)
        val targetMovieId = intent.getStringExtra(AppNotificationHelper.EXTRA_MOVIE_ID).orEmpty()
        val targetChatUid = intent.getStringExtra(AppNotificationHelper.EXTRA_OPEN_CHAT_USER_ID).orEmpty()
        if (openAdminUpload && userSession.isAdmin) {
            viewModel.navigateTo(Screen.Admin)
            onConsumeDeepLink()
        } else if (targetChatUid.isNotBlank()) {
            val threadName = if (userSession.isAdmin) {
                allSupportThreadsForAdmin.firstOrNull { it.userId == targetChatUid || it.id == targetChatUid }?.userName
                    ?: "Penonton"
            } else {
                "ADMIN KP PROJECT"
            }
            viewModel.navigateTo(Screen.SupportChat(targetChatUid, threadName))
            onConsumeDeepLink()
        } else if (targetMovieId.isNotBlank()) {
            val foundMovie = allMovies.firstOrNull { it.id == targetMovieId }
            if (foundMovie != null) {
                viewModel.navigateTo(Screen.Detail(foundMovie))
                onConsumeDeepLink()
            }
        }
    }

    val performLogout: () -> Unit = {
        AuthRepository.signOut(credentialManager = credentialManager, scope = scope)
    }

    BackHandler(enabled = currentScreen !is Screen.Home) {
        viewModel.navigateBack()
    }

    val isPlayerScreen = currentScreen is Screen.Player
    val hideTopBar = isPlayerScreen || currentScreen is Screen.Detail || currentScreen is Screen.SupportChat
    val hideBottomBar = isPlayerScreen || currentScreen is Screen.SupportChat

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground),
        containerColor = CinemaBlackBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (!hideTopBar) {
                AppTopBar(
                    currentScreen = currentScreen,
                    userSession = userSession,
                    notificationCount = notifications.size,
                    isRefreshing = isRefreshingCatalog,
                    onRefreshClick = { viewModel.refreshCatalogFromServer() },
                    onNotificationsClick = { viewModel.navigateTo(Screen.Notifications) },
                    onSearchClick = { viewModel.navigateTo(Screen.Search) },
                    onAdminClick = { viewModel.navigateTo(Screen.Admin) },
                    onProfileClick = { viewModel.navigateTo(Screen.Profile) },
                    onLogoClick = { viewModel.navigateTo(Screen.Home) }
                )
            }
        },
        bottomBar = {
            if (!hideBottomBar) {
                AppBottomNavigation(
                    currentScreen = currentScreen,
                    userSession = userSession,
                    onNavigate = { screen -> viewModel.navigateTo(screen) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isPlayerScreen) PaddingValues() else innerPadding)
        ) {
            when (val screen = currentScreen) {
                is Screen.Home -> {
                    HomeScreen(
                        moviesUiState = moviesUiState,
                        movies = allMovies,
                        ratingSummaries = ratingSummaries,
                        watchHistory = watchHistory,
                        myListMovies = myListMovies,
                        offlineCount = offlineDownloads.size,
                        isRefreshing = isRefreshingCatalog,
                        onRefreshClick = { viewModel.refreshCatalogFromServer() },
                        onDownloadsClick = { viewModel.navigateTo(Screen.Downloads) },
                        onRemoveWatchHistory = { id -> viewModel.removeWatchHistory(id) },
                        onMovieClick = { movie -> viewModel.navigateTo(Screen.Detail(movie)) },
                        onPlayClick = { movie -> viewModel.playMovie(movie, isTrailer = false) },
                        onCategoryClick = { cat -> viewModel.navigateTo(Screen.CategoryBrowse(cat)) },
                        onToggleMyList = { movieId -> viewModel.toggleMyList(movieId) },
                        isInMyList = { movieId -> viewModel.isMovieInMyList(movieId) }
                    )
                }

                is Screen.Detail -> {
                    val movieRatings by remember(screen.movie.id) {
                        viewModel.observeMovieRatings(screen.movie.id)
                    }.collectAsState(initial = emptyList())
                    val movieComments by remember(screen.movie.id) {
                        viewModel.observeMovieComments(screen.movie.id)
                    }.collectAsState(initial = emptyList())
                    val isDownloaded = offlineDownloads.any { it.movieId == screen.movie.id }
                    val progress = downloadProgressMap[screen.movie.id]

                    MovieDetailScreen(
                        movie = screen.movie,
                        relatedMovies = allMovies.filter { it.category == screen.movie.category },
                        inMyList = viewModel.isMovieInMyList(screen.movie.id),
                        currentUserId = viewModel.currentUserId,
                        isCurrentUserAdmin = userSession.isAdmin,
                        ratings = movieRatings,
                        ratingSummaries = ratingSummaries,
                        comments = movieComments,
                        isDownloadedOffline = isDownloaded,
                        downloadProgress = progress,
                        onBackClick = { viewModel.navigateBack() },
                        onPlayMovieClick = { viewModel.playMovie(screen.movie, isTrailer = false) },
                        onPlayTrailerClick = { viewModel.playMovie(screen.movie, isTrailer = true) },
                        onToggleMyList = { viewModel.toggleMyList(screen.movie.id) },
                        onDownloadOfflineClick = { viewModel.startOfflineDownload(context, screen.movie) },
                        onPauseDownloadClick = { viewModel.pauseOfflineDownload(screen.movie.id) },
                        onResumeDownloadClick = { viewModel.startOfflineDownload(context, screen.movie) },
                        onCancelDownloadClick = { viewModel.cancelOfflineDownload(context, screen.movie.id) },
                        onDeleteOfflineClick = { viewModel.deleteOfflineDownload(context, screen.movie.id) },
                        onSubmitRating = { stars, countAsViewer ->
                            viewModel.submitMovieRating(screen.movie.id, stars, countAsViewer)
                        },
                        onPostComment = { text, parentId, parentOwnerUid ->
                            viewModel.postMovieComment(screen.movie.id, screen.movie.title, text, parentId, parentOwnerUid)
                        },
                        onEditComment = { commentId, newText ->
                            viewModel.editMovieComment(screen.movie.id, commentId, newText)
                        },
                        onDeleteComment = { commentId ->
                            viewModel.deleteMovieComment(screen.movie.id, commentId)
                        },
                        onRelatedMovieClick = { related -> viewModel.navigateTo(Screen.Detail(related)) }
                    )
                }

                is Screen.Player -> {
                    val offlineFile = remember(screen.movie.id, viewModel.currentUserId) {
                        OfflineDownloadManager.getOfflineFileForMovie(context, viewModel.currentUserId, screen.movie.id)?.absolutePath
                    }
                    PlayerScreen(
                        movie = screen.movie,
                        isTrailer = screen.isTrailer,
                        startPositionMs = screen.startPositionMs,
                        offlineFilePath = offlineFile,
                        onSaveWatchProgress = { pos, dur -> viewModel.saveWatchProgress(screen.movie, pos, dur) },
                        onBackClick = { viewModel.navigateBack() }
                    )
                }

                is Screen.Search -> {
                    SearchScreen(
                        searchQuery = searchQuery,
                        onSearchQueryChange = { q -> viewModel.setSearchQuery(q) },
                        selectedCategory = selectedCategory,
                        onCategorySelect = { cat -> viewModel.setSelectedCategory(cat) },
                        movies = filteredMovies,
                        ratingSummaries = ratingSummaries,
                        onMovieClick = { movie -> viewModel.navigateTo(Screen.Detail(movie)) }
                    )
                }

                is Screen.CategoryBrowse -> {
                    CategoryBrowseScreen(
                        currentCategory = screen.category,
                        onCategoryChange = { newCat -> viewModel.navigateTo(Screen.CategoryBrowse(newCat)) },
                        movies = allMovies,
                        ratingSummaries = ratingSummaries,
                        onMovieClick = { movie -> viewModel.navigateTo(Screen.Detail(movie)) }
                    )
                }

                is Screen.MyList -> {
                    MyListScreen(
                        myListMovies = myListMovies,
                        ratingSummaries = ratingSummaries,
                        onMovieClick = { movie -> viewModel.navigateTo(Screen.Detail(movie)) },
                        onExploreClick = { viewModel.navigateTo(Screen.Home) }
                    )
                }

                is Screen.Downloads -> {
                    DownloadsScreen(
                        downloads = offlineDownloads,
                        downloadProgressMap = downloadProgressMap,
                        allMovies = allMovies,
                        onBackClick = { viewModel.navigateBack() },
                        onPlayOfflineMovie = { movie -> viewModel.playMovie(movie, isTrailer = false) },
                        onPauseDownload = { movieId -> viewModel.pauseOfflineDownload(movieId) },
                        onResumeDownload = { movie -> viewModel.startOfflineDownload(context, movie) },
                        onCancelDownload = { movieId -> viewModel.cancelOfflineDownload(context, movieId) },
                        onDeleteDownload = { movieId -> viewModel.deleteOfflineDownload(context, movieId) },
                        onExploreClick = { viewModel.navigateTo(Screen.Home) }
                    )
                }

                is Screen.Notifications -> {
                    NotificationsScreen(
                        notifications = notifications,
                        preferences = notificationPreferences,
                        onUpdatePreferences = { prefs -> viewModel.updateNotificationPreferences(context, prefs) },
                        onBackClick = { viewModel.navigateBack() },
                        onNotificationClick = { notif ->
                            when (notif.type) {
                                NotificationType.CHAT_MESSAGE -> {
                                    val uidTarget = notif.chatUserId.ifBlank { viewModel.currentUserId }
                                    viewModel.navigateTo(Screen.SupportChat(uidTarget, "Pusat Bantuan"))
                                }
                                else -> {
                                    val target = allMovies.firstOrNull { it.id == notif.movieId }
                                    if (target != null) {
                                        viewModel.navigateTo(Screen.Detail(target))
                                    }
                                }
                            }
                        }
                    )
                }

                is Screen.SupportChat -> {
                    val chatMessages by remember(screen.threadUserId) {
                        viewModel.observeChatMessages(screen.threadUserId)
                    }.collectAsState(initial = emptyList())

                    SupportChatScreen(
                        threadTitle = if (userSession.isAdmin) "Chat: ${screen.threadUserName}" else "ADMIN KP PROJECT",
                        isAdminViewer = userSession.isAdmin,
                        messages = chatMessages,
                        onMarkRead = { viewModel.markSupportThreadRead(screen.threadUserId) },
                        onSendMessage = { text, screenshotUrl ->
                            viewModel.sendSupportMessage(
                                threadUserId = screen.threadUserId,
                                threadUserName = if (userSession.isAdmin) screen.threadUserName else userSession.displayName,
                                threadUserPhotoUrl = if (userSession.isAdmin) "" else userSession.photoUrl,
                                text = text,
                                screenshotUrl = screenshotUrl
                            )
                        },
                        onBackClick = { viewModel.navigateBack() }
                    )
                }

                is Screen.Profile -> {
                    ProfileScreen(
                        userSession = userSession,
                        totalMovies = allMovies.size,
                        myListCount = myListMovies.size,
                        offlineCount = offlineDownloads.size,
                        notificationCount = notifications.size,
                        unreadSupportCount = ownSupportThread?.unreadByUser ?: 0,
                        onUpdateProfile = { newName, newPhoto -> viewModel.updateOwnProfile(newName, newPhoto) },
                        onNavigateToAdmin = { viewModel.navigateTo(Screen.Admin) },
                        onNavigateToMyList = { viewModel.navigateTo(Screen.MyList) },
                        onNavigateToDownloads = { viewModel.navigateTo(Screen.Downloads) },
                        onNavigateToNotifications = { viewModel.navigateTo(Screen.Notifications) },
                        onNavigateToSupportChat = {
                            viewModel.navigateTo(Screen.SupportChat(viewModel.currentUserId, "ADMIN KP PROJECT"))
                        },
                        onLogout = performLogout
                    )
                }

                is Screen.Admin -> {
                    AdminScreen(
                        adminState = adminState,
                        credentialStatus = adminCredentialStatus,
                        movies = allMovies,
                        registeredUsers = registeredUsersForAdmin,
                        allRatings = allRatingsForAdmin,
                        allComments = allCommentsForAdmin,
                        supportThreads = allSupportThreadsForAdmin,
                        notifications = notifications,
                        uploadJobState = uploadJobState,
                        apkDistributionInfo = apkDistributionInfo,
                        apkGenerationProgress = apkGenerationProgress,
                        onLogout = performLogout,
                        onRefreshCredentialStatus = { viewModel.refreshAdminCredentialStatus() },
                        onCreateInitialPassword = { activity, newPass, confirm ->
                            viewModel.createInitialAdminPassword(activity, newPass, confirm)
                        },
                        onChangeAdminPassword = { activity, method, cur, newPass, confirm ->
                            viewModel.changeAdminPassword(activity, method, cur, newPass, confirm)
                        },
                        onEnqueueBackgroundUpload = { title, desc, cat, yr, dir, ori, vidUri, vidName, vidSize, posUri, trUri, quality ->
                            viewModel.enqueueBackgroundMovieUpload(
                                context = context,
                                title = title,
                                description = desc,
                                category = cat,
                                year = yr,
                                director = dir,
                                orientation = ori,
                                videoUri = vidUri,
                                videoFileName = vidName,
                                videoFileSizeBytes = vidSize,
                                posterUri = posUri,
                                trailerUri = trUri,
                                qualityOption = quality
                            )
                        },
                        onPauseUpload = { viewModel.pauseBackgroundMovieUpload(context) },
                        onResumeUpload = { viewModel.resumeBackgroundMovieUpload(context) },
                        onCancelUpload = { viewModel.cancelBackgroundMovieUpload(context) },
                        onClearUploadStatus = { viewModel.clearFinishedUploadJob(context) },
                        onGenerateApkLink = { viewModel.generateAdminApkDistributionLink(context) },
                        onRefreshApkLink = { viewModel.loadAdminApkDistribution(context) },
                        onDeleteMovie = { id -> viewModel.deleteMovie(id) },
                        onEditMovie = { movie -> viewModel.updateMovie(movie) },
                        onOpenSupportThread = { threadUid, threadName ->
                            viewModel.navigateTo(Screen.SupportChat(threadUid, threadName))
                        },
                        onBackToHome = { viewModel.navigateTo(Screen.Home) },
                        onMovieClick = { movie -> viewModel.navigateTo(Screen.Detail(movie)) }
                    )
                }
            }
        }
    }
}
