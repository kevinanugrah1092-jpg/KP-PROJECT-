package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminAuthFailureReason
import com.example.data.AdminCredentialStatus
import com.example.data.AdminPasswordException
import com.example.data.AuthRepository
import com.example.data.MovieRepository
import com.example.data.PasswordVerificationMethod
import com.example.data.SocialRepository
import com.example.data.UiState
import com.example.model.AdminApkDistributionInfo
import com.example.model.AppNotification
import com.example.model.DownloadProgressState
import com.example.model.DownloadStatus
import com.example.model.Movie
import com.example.model.MovieCategories
import com.example.model.MovieComment
import com.example.model.MovieOrientation
import com.example.model.MovieRating
import com.example.model.MovieRatingSummary
import com.example.model.NotificationPreferences
import com.example.model.OfflineDownloadItem
import com.example.model.SupportMessage
import com.example.model.SupportThread
import com.example.model.UploadJobState
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.UserSession
import com.example.model.VideoQualityOption
import com.example.model.WatchHistoryItem
import com.example.util.AdminApkDistributionHelper
import com.example.util.DownloadCancelledException
import com.example.util.DownloadPausedException
import com.example.util.NotificationPreferencesStore
import com.example.util.OfflineDownloadManager
import com.example.util.UploadTaskCoordinator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class Screen {
    object Home : Screen()
    data class Detail(val movie: Movie) : Screen()
    data class Player(val movie: Movie, val isTrailer: Boolean = false, val startPositionMs: Long = 0L) : Screen()
    object Search : Screen()
    data class CategoryBrowse(val category: String) : Screen()
    object MyList : Screen()
    object Downloads : Screen()
    object Notifications : Screen()
    data class SupportChat(val threadUserId: String, val threadUserName: String = "ADMIN KP PROJECT") : Screen()
    object Admin : Screen()
    object Profile : Screen()
}

data class AdminState(
    val isLoggedIn: Boolean = false,
    val adminName: String = AuthRepository.ADMIN_NAME,
    val adminEmail: String = AuthRepository.ADMIN_EMAIL,
    val isVerified: Boolean = false,
    val loginError: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class MovieViewModel(
    private val repository: MovieRepository,
    private val socialRepository: SocialRepository,
    private val db: FirebaseFirestore,
    val currentUserId: String,
    appContext: Context? = null,
    initialFirebaseUser: FirebaseUser? = Firebase.auth.currentUser
) : ViewModel() {

    private companion object {
        const val TAG = "MovieViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }

    private val _userSession = MutableStateFlow(
        AuthRepository.buildSessionFromFirebaseUser(initialFirebaseUser)
    )
    val userSession: StateFlow<UserSession> = _userSession.asStateFlow()

    private val _adminState = MutableStateFlow(
        AdminState(
            isLoggedIn = _userSession.value.isAdmin,
            adminName = AuthRepository.ADMIN_NAME,
            adminEmail = AuthRepository.ADMIN_EMAIL,
            isVerified = _userSession.value.isAdmin
        )
    )
    val adminState: StateFlow<AdminState> = _adminState.asStateFlow()

    private val _adminCredentialStatus = MutableStateFlow(
        AdminCredentialStatus(
            isAdminVerified = _userSession.value.isAdmin,
            hasGoogleProvider = initialFirebaseUser?.providerData?.any { it.providerId == "google.com" } == true,
            hasPasswordProvider = initialFirebaseUser?.providerData?.any { it.providerId == "password" } == true,
            isChecking = false
        )
    )
    val adminCredentialStatus: StateFlow<AdminCredentialStatus> = _adminCredentialStatus.asStateFlow()

    private val _currentScreen = MutableStateFlow<Screen>(
        if (_userSession.value.isAdmin) Screen.Admin else Screen.Home
    )
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _screenHistory = mutableListOf<Screen>()
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow(MovieCategories.ALL)
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _isRefreshingCatalog = MutableStateFlow(false)
    val isRefreshingCatalog: StateFlow<Boolean> = _isRefreshingCatalog.asStateFlow()

    private val _offlineDownloads = MutableStateFlow<List<OfflineDownloadItem>>(
        if (appContext != null) OfflineDownloadManager.loadDownloadsForUser(appContext, currentUserId) else emptyList()
    )
    val offlineDownloads: StateFlow<List<OfflineDownloadItem>> = _offlineDownloads.asStateFlow()

    private val _downloadProgressMap = MutableStateFlow<Map<String, DownloadProgressState>>(emptyMap())
    val downloadProgressMap: StateFlow<Map<String, DownloadProgressState>> = _downloadProgressMap.asStateFlow()

    val uploadJobState: StateFlow<UploadJobState> = UploadTaskCoordinator.jobState
    val notificationPreferences: StateFlow<NotificationPreferences> = NotificationPreferencesStore.preferences

    private val _apkDistributionInfo = MutableStateFlow<AdminApkDistributionInfo?>(null)
    val apkDistributionInfo: StateFlow<AdminApkDistributionInfo?> = _apkDistributionInfo.asStateFlow()

    private val _apkGenerationProgress = MutableStateFlow<Int?>(null)
    val apkGenerationProgress: StateFlow<Int?> = _apkGenerationProgress.asStateFlow()

    private val isAdminFlow: StateFlow<Boolean> = userSession
        .map { it.isAdmin }
        .stateIn(viewModelScope, SharingStarted.Eagerly, _userSession.value.isAdmin)

    val moviesUiState: StateFlow<UiState<List<Movie>>> = isAdminFlow
        .flatMapLatest { isAdmin ->
            repository.observeMovies(isAdmin)
                .map<List<Movie>, UiState<List<Movie>>> { list ->
                    UiState.Success(list)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing movies", rootError)
                    emit(UiState.Error(rootError.localizedMessage ?: "Gagal memuat katalog film dari server."))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val allMovies: StateFlow<List<Movie>> = moviesUiState
        .map { state ->
            when (state) {
                is UiState.Success -> state.data
                is UiState.Loading, is UiState.Error -> emptyList()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val myListIds: StateFlow<Set<String>> = repository.observeWatchlistIds(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptySet())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptySet())

    val watchHistory: StateFlow<List<WatchHistoryItem>> = repository.observeWatchHistory(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val notifications: StateFlow<List<AppNotification>> = isAdminFlow
        .flatMapLatest { isAdmin ->
            socialRepository.observeNotifications(currentUserId, isAdmin)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val ownSupportThread: StateFlow<SupportThread?> = socialRepository.observeOwnSupportThread(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val ratingSummaries: StateFlow<Map<String, MovieRatingSummary>> = socialRepository.observeAllRatingSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyMap())

    // Admin-only real-time dashboard streams
    val registeredUsersForAdmin: StateFlow<List<UserProfile>> = isAdminFlow
        .flatMapLatest { isAdmin ->
            if (isAdmin) socialRepository.observeRegisteredUsersForAdmin() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val allRatingsForAdmin: StateFlow<List<MovieRating>> = isAdminFlow
        .flatMapLatest { isAdmin ->
            if (isAdmin) socialRepository.observeAllRatingsForAdmin() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val allCommentsForAdmin: StateFlow<List<MovieComment>> = isAdminFlow
        .flatMapLatest { isAdmin ->
            if (isAdmin) socialRepository.observeAllCommentsForAdmin() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val allSupportThreadsForAdmin: StateFlow<List<SupportThread>> = isAdminFlow
        .flatMapLatest { isAdmin ->
            if (isAdmin) socialRepository.observeAllSupportThreadsForAdmin() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val filteredMovies: StateFlow<List<Movie>> = combine(
        allMovies,
        _searchQuery,
        _selectedCategory
    ) { movies, query, category ->
        var list = movies
        if (category != MovieCategories.ALL) {
            list = when (category) {
                MovieCategories.TERBARU -> movies.filter { it.newRelease || it.addedByAdmin }
                MovieCategories.PILIHAN -> movies.filter { it.featured || it.popular }
                else -> movies.filter { it.category.equals(category, ignoreCase = true) }
            }
        }
        if (query.isNotBlank()) {
            val q = query.trim().lowercase()
            list = list.filter {
                it.title.lowercase().contains(q) ||
                    it.description.lowercase().contains(q) ||
                    it.director.lowercase().contains(q) ||
                    it.category.lowercase().contains(q)
            }
        }
        list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val myListMovies: StateFlow<List<Movie>> = combine(allMovies, myListIds) { movies, ids ->
        movies.filter { ids.contains(it.id) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    init {
        if (appContext != null) {
            NotificationPreferencesStore.load(appContext)
            UploadTaskCoordinator.restorePersistedStateIfNeeded(appContext)
        }
        if (initialFirebaseUser != null) {
            viewModelScope.launch {
                val syncResult = AuthRepository.syncAuthenticatedUserProfile(db, initialFirebaseUser)
                syncResult.onSuccess { syncedSession ->
                    _userSession.value = syncedSession
                    _adminState.value = AdminState(
                        isLoggedIn = syncedSession.isAdmin,
                        adminName = AuthRepository.ADMIN_NAME,
                        adminEmail = AuthRepository.ADMIN_EMAIL,
                        isVerified = syncedSession.isAdmin,
                        loginError = null
                    )
                    if (syncedSession.isAdmin) {
                        repository.seedInitialCatalogIfEmpty(currentUserId)
                        refreshAdminCredentialStatus()
                        if (appContext != null) {
                            loadAdminApkDistribution(appContext)
                        }
                        if (_currentScreen.value == Screen.Home && _screenHistory.isEmpty()) {
                            _currentScreen.value = Screen.Admin
                        }
                    }
                }.onFailure { err ->
                    Log.w(TAG, "User profile sync warning: ${err.message}")
                }
            }
        }
    }

    fun navigateTo(screen: Screen) {
        if (screen is Screen.Admin && !userSession.value.isAdmin) {
            _authError.value = "Akses ditolak: Hanya akun Administrator KP PROJECT yang diizinkan membuka Dashboard Admin."
            return
        }
        if (_currentScreen.value != screen) {
            _screenHistory.add(_currentScreen.value)
            _currentScreen.value = screen
        }
    }

    fun navigateBack(): Boolean {
        if (_screenHistory.isNotEmpty()) {
            val prev = _screenHistory.removeAt(_screenHistory.size - 1)
            _currentScreen.value = prev
            return true
        }
        if (_currentScreen.value !is Screen.Home) {
            _currentScreen.value = Screen.Home
            return true
        }
        return false
    }

    fun refreshCatalogFromServer() {
        viewModelScope.launch {
            _isRefreshingCatalog.value = true
            repository.refreshCatalogFromServer(userSession.value.isAdmin)
                .onFailure { err ->
                    _authError.value = err.localizedMessage ?: "Gagal menyegarkan katalog dari server."
                }
            _isRefreshingCatalog.value = false
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedCategory(cat: String) {
        _selectedCategory.value = cat
    }

    fun toggleMyList(movieId: String) {
        val movie = allMovies.value.firstOrNull { it.id == movieId } ?: return
        val currentlyInList = myListIds.value.contains(movieId)
        viewModelScope.launch {
            repository.toggleWatchlist(currentUserId, movie, currentlyInList)
                .onFailure { err ->
                    _authError.value = err.localizedMessage ?: "Gagal memperbarui Daftar Tontonan."
                }
        }
    }

    fun isMovieInMyList(movieId: String): Boolean = myListIds.value.contains(movieId)

    fun playMovie(movie: Movie, isTrailer: Boolean = false) {
        val savedPos = watchHistory.value
            .firstOrNull { it.movieId == movie.id && !it.completed }
            ?.positionMs ?: 0L
        viewModelScope.launch {
            repository.incrementViews(movie.id)
        }
        navigateTo(Screen.Player(movie, isTrailer, if (isTrailer) 0L else savedPos))
    }

    fun saveWatchProgress(movie: Movie, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            repository.recordWatchProgress(currentUserId, movie, positionMs, durationMs)
        }
    }

    fun removeWatchHistory(movieId: String) {
        viewModelScope.launch {
            repository.removeWatchHistory(currentUserId, movieId)
        }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    // --- OFFLINE DOWNLOADS (APP-PRIVATE STORAGE SCOPED TO USER UID) ---

    fun reloadOfflineDownloads(context: Context) {
        _offlineDownloads.value = OfflineDownloadManager.loadDownloadsForUser(context, currentUserId)
    }

    fun startOfflineDownload(context: Context, movie: Movie) {
        val currentState = _downloadProgressMap.value[movie.id]
        if (currentState != null && currentState.status == DownloadStatus.DOWNLOADING) return
        viewModelScope.launch {
            _downloadProgressMap.value = _downloadProgressMap.value + (
                movie.id to DownloadProgressState(
                    movieId = movie.id,
                    percent = currentState?.percent ?: 0,
                    downloadedBytes = currentState?.downloadedBytes ?: 0L,
                    totalBytes = currentState?.totalBytes ?: movie.fileSizeBytes,
                    status = DownloadStatus.DOWNLOADING
                )
            )
            OfflineDownloadManager.downloadMovieForOffline(
                context = context,
                userId = currentUserId,
                movie = movie,
                onProgress = { progressState ->
                    _downloadProgressMap.value = _downloadProgressMap.value + (movie.id to progressState)
                }
            ).onSuccess {
                reloadOfflineDownloads(context)
                _downloadProgressMap.value = _downloadProgressMap.value - movie.id
                _authError.value = "Berhasil mengunduh '${movie.title}' untuk ditonton offline."
            }.onFailure { err ->
                when (err) {
                    is DownloadPausedException -> {
                        val cur = _downloadProgressMap.value[movie.id]
                        if (cur != null) {
                            _downloadProgressMap.value = _downloadProgressMap.value + (
                                movie.id to cur.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
                            )
                        }
                    }
                    is DownloadCancelledException -> {
                        _downloadProgressMap.value = _downloadProgressMap.value - movie.id
                    }
                    else -> {
                        _downloadProgressMap.value = _downloadProgressMap.value - movie.id
                        _authError.value = err.localizedMessage ?: "Gagal mengunduh film offline."
                    }
                }
            }
        }
    }

    fun pauseOfflineDownload(movieId: String) {
        OfflineDownloadManager.requestPause(movieId)
    }

    fun cancelOfflineDownload(context: Context, movieId: String) {
        OfflineDownloadManager.requestCancel(context, currentUserId, movieId)
        _downloadProgressMap.value = _downloadProgressMap.value - movieId
    }

    fun deleteOfflineDownload(context: Context, movieId: String) {
        _offlineDownloads.value = OfflineDownloadManager.deleteOfflineDownload(context, currentUserId, movieId)
    }

    fun updateNotificationPreferences(context: Context, updated: NotificationPreferences) {
        NotificationPreferencesStore.update(context, updated)
    }

    // --- RATINGS, COMMENTS, SUPPORT CHAT, PROFILE EDIT ---

    fun observeMovieRatings(movieId: String): Flow<List<MovieRating>> =
        socialRepository.observeMovieRatings(movieId)

    fun observeMovieComments(movieId: String): Flow<List<MovieComment>> =
        socialRepository.observeMovieComments(movieId)

    fun observeChatMessages(threadUserId: String): Flow<List<SupportMessage>> =
        socialRepository.observeChatMessages(threadUserId)

    suspend fun submitMovieRating(movieId: String, stars: Int, countAsViewerRating: Boolean = true): Result<Unit> {
        return socialRepository.submitMovieRating(
            movieId = movieId,
            userId = currentUserId,
            stars = stars,
            isAdmin = userSession.value.isAdmin,
            countAsViewerRating = countAsViewerRating
        ).onFailure { _authError.value = it.localizedMessage ?: "Gagal menyimpan rating." }
    }

    suspend fun postMovieComment(
        movieId: String,
        movieTitle: String,
        text: String,
        parentCommentId: String = "",
        parentCommentOwnerUid: String = ""
    ): Result<Unit> {
        val session = userSession.value
        return socialRepository.postComment(
            movieId = movieId,
            movieTitle = movieTitle,
            authorName = session.displayName,
            authorPhotoUrl = session.photoUrl,
            isAdmin = session.isAdmin,
            text = text,
            parentCommentId = parentCommentId,
            parentCommentOwnerUid = parentCommentOwnerUid
        ).onFailure { _authError.value = it.localizedMessage ?: "Gagal mengirim komentar." }
    }

    suspend fun editMovieComment(movieId: String, commentId: String, newText: String): Result<Unit> {
        val session = userSession.value
        return socialRepository.updateComment(
            movieId = movieId,
            commentId = commentId,
            newText = newText,
            authorName = session.displayName,
            authorPhotoUrl = session.photoUrl
        ).onFailure { _authError.value = it.localizedMessage ?: "Gagal mengubah komentar." }
    }

    suspend fun deleteMovieComment(movieId: String, commentId: String): Result<Unit> {
        return socialRepository.deleteComment(movieId, commentId)
            .onFailure { _authError.value = it.localizedMessage ?: "Gagal menghapus komentar." }
    }

    suspend fun sendSupportMessage(
        threadUserId: String,
        threadUserName: String,
        threadUserPhotoUrl: String,
        text: String,
        screenshotUrl: String = ""
    ): Result<Unit> {
        val session = userSession.value
        return socialRepository.sendSupportMessage(
            threadUserId = threadUserId,
            threadUserName = threadUserName,
            threadUserPhotoUrl = threadUserPhotoUrl,
            senderName = session.displayName,
            senderPhotoUrl = session.photoUrl,
            isAdminSender = session.isAdmin,
            text = text,
            screenshotUrl = screenshotUrl
        ).onFailure { _authError.value = it.localizedMessage ?: "Gagal mengirim pesan chat." }
    }

    fun markSupportThreadRead(threadUserId: String) {
        viewModelScope.launch {
            socialRepository.markThreadRead(threadUserId, userSession.value.isAdmin)
        }
    }

    suspend fun updateOwnProfile(newName: String, newPhotoUrl: String?): Result<Unit> {
        return AuthRepository.updateOwnProfile(db, currentUserId, newName, newPhotoUrl)
            .onSuccess {
                val cur = _userSession.value
                _userSession.value = cur.copy(
                    name = if (cur.isAdmin) AuthRepository.ADMIN_NAME else newName.trim().take(80),
                    photoUrl = newPhotoUrl ?: cur.photoUrl
                )
            }
            .onFailure { _authError.value = it.localizedMessage ?: "Gagal memperbarui profil." }
    }

    fun refreshAdminCredentialStatus() {
        if (!userSession.value.isAdmin) {
            _adminCredentialStatus.value = AdminCredentialStatus(isAdminVerified = false)
            return
        }
        viewModelScope.launch {
            _adminCredentialStatus.value = _adminCredentialStatus.value.copy(isChecking = true)
            AuthRepository.inspectAdminCredentialStatus()
                .onSuccess { status ->
                    _adminCredentialStatus.value = status
                }
                .onFailure {
                    _adminCredentialStatus.value = _adminCredentialStatus.value.copy(isChecking = false)
                }
        }
    }

    suspend fun createInitialAdminPassword(
        activity: Activity?,
        newPassword: String,
        confirmPassword: String
    ): Result<AdminCredentialStatus> {
        if (!userSession.value.isAdmin) {
            val msg = "Akses ditolak: Hanya akun ADMIN KP PROJECT yang diizinkan membuat password."
            _authError.value = msg
            return Result.failure(AdminPasswordException(AdminAuthFailureReason.UNAUTHORIZED, msg))
        }
        return AuthRepository.createInitialAdminPassword(activity, newPassword, confirmPassword)
            .onSuccess { updatedStatus ->
                _adminCredentialStatus.value = updatedStatus
                preserveVerifiedAdminState()
            }
            .onFailure { err ->
                if (err is AdminPasswordException && err.reason == AdminAuthFailureReason.PROVIDER_ALREADY_LINKED) {
                    refreshAdminCredentialStatus()
                }
            }
    }

    suspend fun changeAdminPassword(
        activity: Activity?,
        verificationMethod: PasswordVerificationMethod,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ): Result<AdminCredentialStatus> {
        if (!userSession.value.isAdmin) {
            val msg = "Akses ditolak: Hanya akun ADMIN KP PROJECT yang diizinkan mengganti password."
            _authError.value = msg
            return Result.failure(AdminPasswordException(AdminAuthFailureReason.UNAUTHORIZED, msg))
        }
        return AuthRepository.changeAdminPassword(
            activity = activity,
            verificationMethod = verificationMethod,
            currentPassword = currentPassword,
            newPassword = newPassword,
            confirmPassword = confirmPassword
        ).onSuccess { updatedStatus ->
            _adminCredentialStatus.value = updatedStatus
            preserveVerifiedAdminState()
        }
    }

    private fun preserveVerifiedAdminState() {
        val currentSession = _userSession.value
        if (currentSession.email.trim().equals(AuthRepository.ADMIN_EMAIL, ignoreCase = true)) {
            _userSession.value = currentSession.copy(
                role = UserRole.ADMIN,
                isVerified = true,
                name = AuthRepository.ADMIN_NAME
            )
            _adminState.value = _adminState.value.copy(
                isLoggedIn = true,
                isVerified = true,
                adminName = AuthRepository.ADMIN_NAME,
                adminEmail = AuthRepository.ADMIN_EMAIL,
                loginError = null
            )
        }
    }

    // --- ADMIN MOVIE MANAGEMENT & RESUMABLE BACKGROUND UPLOAD ---

    fun enqueueBackgroundMovieUpload(
        context: Context,
        title: String,
        description: String,
        category: String,
        year: Int,
        director: String,
        orientation: String,
        videoUri: Uri,
        videoFileName: String,
        videoFileSizeBytes: Long,
        posterUri: Uri?,
        trailerUri: Uri?,
        qualityOption: VideoQualityOption
    ): Result<UploadJobState> {
        if (!userSession.value.isAdmin) {
            val msg = "Akses ditolak: Hanya akun ADMIN KP PROJECT yang diizinkan mengunggah film."
            _authError.value = msg
            return Result.failure(SecurityException(msg))
        }
        val started = UploadTaskCoordinator.startNewUpload(
            context = context,
            title = title,
            description = description,
            category = category,
            year = year,
            director = director,
            orientation = orientation,
            videoUri = videoUri,
            videoFileName = videoFileName,
            videoFileSizeBytes = videoFileSizeBytes,
            posterUri = posterUri,
            trailerUri = trailerUri,
            qualityOption = qualityOption
        )
        return Result.success(started)
    }

    fun pauseBackgroundMovieUpload(context: Context) {
        if (!userSession.value.isAdmin) return
        UploadTaskCoordinator.pauseUpload(context)
    }

    fun resumeBackgroundMovieUpload(context: Context) {
        if (!userSession.value.isAdmin) return
        UploadTaskCoordinator.resumeUpload(context)
    }

    fun cancelBackgroundMovieUpload(context: Context) {
        if (!userSession.value.isAdmin) return
        UploadTaskCoordinator.cancelUpload(context)
    }

    fun clearFinishedUploadJob(context: Context) {
        if (!userSession.value.isAdmin) return
        UploadTaskCoordinator.clearFinishedJob(context)
    }

    fun loadAdminApkDistribution(context: Context) {
        if (!userSession.value.isAdmin) return
        viewModelScope.launch {
            AdminApkDistributionHelper.fetchLatestDistributionForAdmin(context)
                .onSuccess { info -> _apkDistributionInfo.value = info }
        }
    }

    suspend fun generateAdminApkDistributionLink(context: Context): Result<AdminApkDistributionInfo> {
        if (!userSession.value.isAdmin) {
            val msg = "Akses ditolak: Hanya akun ADMIN KP PROJECT yang berhak mengakses link download APK."
            _authError.value = msg
            return Result.failure(SecurityException(msg))
        }
        _apkGenerationProgress.value = 0
        val res = AdminApkDistributionHelper.generateAndPublishCurrentApkLink(
            context = context,
            onProgress = { pct -> _apkGenerationProgress.value = pct }
        )
        _apkGenerationProgress.value = null
        res.onSuccess { info -> _apkDistributionInfo.value = info }
            .onFailure { err -> _authError.value = err.localizedMessage ?: "Gagal membuat link distribusi APK." }
        return res
    }

    suspend fun addNewMovie(
        title: String,
        description: String,
        category: String,
        posterUrl: String,
        videoUrl: String,
        localFilePath: String = "",
        trailerUrl: String = "",
        year: Int = 2025,
        director: String = AuthRepository.ADMIN_NAME,
        orientation: String = MovieOrientation.LANDSCAPE,
        storageProvider: String = "firebase_storage"
    ): Result<Movie> {
        if (!userSession.value.isAdmin) {
            val msg = "Akses ditolak: Hanya akun Administrator KP PROJECT yang diizinkan mengunggah film."
            _authError.value = msg
            return Result.failure(SecurityException(msg))
        }
        return repository.addMovie(
            title = title,
            description = description,
            category = category,
            posterUrl = posterUrl,
            videoUrl = videoUrl,
            localFilePath = localFilePath,
            trailerUrl = trailerUrl,
            year = year,
            director = director,
            orientation = orientation,
            storageProvider = storageProvider,
            publishImmediately = true
        ).onFailure { err ->
            _authError.value = err.localizedMessage ?: "Gagal menyimpan film ke database cloud."
        }
    }

    suspend fun updateMovie(movie: Movie): Result<Unit> {
        if (!userSession.value.isAdmin) {
            val msg = "Akses ditolak: Hanya akun Administrator KP PROJECT yang diizinkan mengubah film."
            _authError.value = msg
            return Result.failure(SecurityException(msg))
        }
        return repository.updateMovie(movie).onFailure { err ->
            _authError.value = err.localizedMessage ?: "Gagal memperbarui film di database cloud."
        }
    }

    suspend fun deleteMovie(movieId: String): Result<Unit> {
        if (!userSession.value.isAdmin) {
            val msg = "Akses ditolak: Hanya akun Administrator KP PROJECT yang diizinkan menghapus film."
            _authError.value = msg
            return Result.failure(SecurityException(msg))
        }
        return repository.deleteMovie(movieId).onFailure { err ->
            _authError.value = err.localizedMessage ?: "Gagal menghapus film dari database cloud."
        }
    }

    fun canCurrentUserModifyCatalog(): Boolean =
        userSession.value.isAdmin && userSession.value.role == UserRole.ADMIN
}
