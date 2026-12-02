package com.example

import android.app.Activity
import com.example.data.AdminAuthClient
import com.example.data.AdminAuthFailureReason
import com.example.data.AdminAuthSnapshot
import com.example.data.AdminPasswordException
import com.example.data.AdminPasswordService
import com.example.data.AuthRepository
import com.example.data.InitialMovies
import com.example.data.PasswordVerificationMethod
import com.example.model.Movie
import com.example.model.MovieCategories
import com.example.model.MovieComment
import com.example.model.MovieOrientation
import com.example.model.MovieRating
import com.example.model.MovieStatus
import com.example.model.NotificationPreferences
import com.example.model.NotificationType
import com.example.model.RatingFormatter
import com.example.model.TransferFormatters
import com.example.model.UploadJobState
import com.example.model.UploadJobStatus
import com.example.model.UserRole
import com.example.model.UserSession
import com.example.model.VideoInspectionResult
import com.example.model.VideoQualityOption
import com.example.util.NotificationPreferencesStore
import com.example.util.UploadStateCalculator
import com.example.util.VideoMediaInspector
import com.example.util.VideoUrlHelper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

private class FakeAdminAuthClient(
    var snapshot: AdminAuthSnapshot?
) : AdminAuthClient {
    var storedPassword: String? = null
    var googlePickerEmail: String = AuthRepository.ADMIN_EMAIL
    var cancelGoogleReauth: Boolean = false
    var forceRequiresRecentLoginOnNextUpdate: Boolean = false
    var googleReauthCalls: Int = 0
    var emailReauthCalls: Int = 0
    var linkCalls: Int = 0
    var updateCalls: Int = 0
    var reloadCalls: Int = 0

    override fun currentSnapshot(): AdminAuthSnapshot? = snapshot

    override suspend fun reloadAndSnapshot(): Result<AdminAuthSnapshot?> {
        reloadCalls++
        return Result.success(snapshot)
    }

    override suspend fun reauthenticateWithGoogle(activity: Activity?, expectedEmail: String): Result<Unit> {
        googleReauthCalls++
        if (cancelGoogleReauth) {
            return Result.failure(
                AdminPasswordException(AdminAuthFailureReason.GOOGLE_CANCELLED, "Verifikasi Google dibatalkan.")
            )
        }
        if (!googlePickerEmail.trim().equals(expectedEmail.trim(), ignoreCase = true)) {
            return Result.failure(
                AdminPasswordException(
                    AdminAuthFailureReason.GOOGLE_ACCOUNT_MISMATCH,
                    "Akun Google yang dipilih tidak cocok."
                )
            )
        }
        return Result.success(Unit)
    }

    override suspend fun linkEmailPassword(email: String, newPassword: String): Result<Unit> {
        linkCalls++
        val cur = snapshot ?: return Result.failure(
            AdminPasswordException(AdminAuthFailureReason.UNAUTHORIZED, "Tidak ada sesi aktif.")
        )
        if (cur.hasPasswordProvider) {
            return Result.failure(
                AdminPasswordException(AdminAuthFailureReason.PROVIDER_ALREADY_LINKED, "Sudah tertaut.")
            )
        }
        storedPassword = newPassword
        snapshot = cur.copy(providerIds = cur.providerIds + "password")
        return Result.success(Unit)
    }

    override suspend fun reauthenticateWithEmailPassword(email: String, currentPassword: String): Result<Unit> {
        emailReauthCalls++
        if (storedPassword == null || storedPassword != currentPassword) {
            return Result.failure(
                AdminPasswordException(AdminAuthFailureReason.WRONG_CURRENT_PASSWORD, "Password saat ini salah.")
            )
        }
        return Result.success(Unit)
    }

    override suspend fun updatePassword(newPassword: String): Result<Unit> {
        updateCalls++
        if (forceRequiresRecentLoginOnNextUpdate) {
            forceRequiresRecentLoginOnNextUpdate = false
            return Result.failure(
                AdminPasswordException(AdminAuthFailureReason.REQUIRES_RECENT_LOGIN, "Perlu login ulang terbaru.")
            )
        }
        storedPassword = newPassword
        return Result.success(Unit)
    }
}

class KpProjectUnitTest {

    @Test
    fun testAdminBrandNameAndAntiImpersonation() {
        assertEquals("ADMIN KP PROJECT", AuthRepository.ADMIN_NAME)
        assertTrue(AuthRepository.isReservedAdminName("ADMIN KP PROJECT"))
        assertTrue(AuthRepository.isReservedAdminName("admin kp project"))
        assertTrue(AuthRepository.isReservedAdminName("admin_kp_project"))
        assertFalse(AuthRepository.isReservedAdminName("Penonton Setia"))

        val verifiedAdmin = UserSession(
            isLoggedIn = true,
            uid = "admin_uid_1",
            email = AuthRepository.ADMIN_EMAIL,
            name = "Ignored",
            role = UserRole.ADMIN,
            isVerified = true
        )
        assertTrue(verifiedAdmin.isAdmin)
        assertEquals("ADMIN KP PROJECT", verifiedAdmin.displayName)

        val unverified = verifiedAdmin.copy(isVerified = false)
        assertFalse(unverified.isAdmin)

        val attacker = UserSession(
            isLoggedIn = true,
            uid = "attacker_uid",
            email = "attacker@gmail.com",
            name = "ADMIN KP PROJECT",
            role = UserRole.ADMIN,
            isVerified = true
        )
        assertFalse(attacker.isAdmin)
        assertTrue(attacker.isUser)
    }

    @Test
    fun testRegularAndUnverifiedUsersBlockedFromPasswordSetupAndChange() = runTest {
        val unauthService = AdminPasswordService(FakeAdminAuthClient(null))
        assertTrue(unauthService.inspectCredentialStatus().isFailure)
        assertTrue(unauthService.createInitialPassword(null, "Admin1234", "Admin1234").isFailure)

        val viewerClient = FakeAdminAuthClient(
            AdminAuthSnapshot(
                uid = "viewer_uid",
                email = "penonton@gmail.com",
                isEmailVerified = true,
                providerIds = setOf("google.com", "password")
            )
        )
        val viewerService = AdminPasswordService(viewerClient)
        val statusErr = viewerService.inspectCredentialStatus().exceptionOrNull() as AdminPasswordException
        assertEquals(AdminAuthFailureReason.UNAUTHORIZED, statusErr.reason)

        val createErr = viewerService.createInitialPassword(null, "Admin1234", "Admin1234").exceptionOrNull() as AdminPasswordException
        assertEquals(AdminAuthFailureReason.UNAUTHORIZED, createErr.reason)

        val changeErr = viewerService.changePassword(
            null,
            PasswordVerificationMethod.GOOGLE_REAUTH,
            "",
            "Admin1234",
            "Admin1234"
        ).exceptionOrNull() as AdminPasswordException
        assertEquals(AdminAuthFailureReason.UNAUTHORIZED, changeErr.reason)
        assertEquals(0, viewerClient.linkCalls)
        assertEquals(0, viewerClient.updateCalls)
        assertEquals(0, viewerClient.googleReauthCalls)

        val unverifiedAdminClient = FakeAdminAuthClient(
            AdminAuthSnapshot(
                uid = "admin_uid",
                email = AuthRepository.ADMIN_EMAIL,
                isEmailVerified = false,
                providerIds = setOf("google.com")
            )
        )
        assertTrue(AdminPasswordService(unverifiedAdminClient).createInitialPassword(null, "Admin1234", "Admin1234").isFailure)
        assertEquals(0, unverifiedAdminClient.linkCalls)
    }

    @Test
    fun testFirstTimeAdminPasswordSetupViaGoogleReauthAndLinking() = runTest {
        val client = FakeAdminAuthClient(
            AdminAuthSnapshot(
                uid = "admin_uid_1",
                email = AuthRepository.ADMIN_EMAIL,
                isEmailVerified = true,
                providerIds = setOf("google.com")
            )
        )
        val service = AdminPasswordService(client)

        val initialStatus = service.inspectCredentialStatus().getOrThrow()
        assertTrue(initialStatus.isAdminVerified)
        assertTrue(initialStatus.hasGoogleProvider)
        assertFalse(initialStatus.hasPasswordProvider)
        assertTrue(initialStatus.requiresFirstTimeSetup)

        // Validation guards run before touching Google reauth or linking
        assertTrue(service.createInitialPassword(null, "short1", "short1").isFailure)
        assertTrue(service.createInitialPassword(null, "onlyletters", "onlyletters").isFailure)
        assertTrue(service.createInitialPassword(null, "Admin 1234", "Admin 1234").isFailure)
        assertTrue(service.createInitialPassword(null, "Admin1234", "Different1").isFailure)
        assertEquals(0, client.googleReauthCalls)
        assertEquals(0, client.linkCalls)

        // Mismatched Google account must block linking
        client.googlePickerEmail = "wrongaccount@gmail.com"
        val mismatchErr = service.createInitialPassword(null, "Admin1234", "Admin1234").exceptionOrNull() as AdminPasswordException
        assertEquals(AdminAuthFailureReason.GOOGLE_ACCOUNT_MISMATCH, mismatchErr.reason)
        assertEquals(0, client.linkCalls)

        // Cancelled Google prompt must block linking
        client.googlePickerEmail = AuthRepository.ADMIN_EMAIL
        client.cancelGoogleReauth = true
        val cancelErr = service.createInitialPassword(null, "Admin1234", "Admin1234").exceptionOrNull() as AdminPasswordException
        assertEquals(AdminAuthFailureReason.GOOGLE_CANCELLED, cancelErr.reason)
        assertEquals(0, client.linkCalls)

        // Successful Google verification + Email/Password linking
        client.cancelGoogleReauth = false
        val linkedStatus = service.createInitialPassword(null, "KpMovie2026", "KpMovie2026").getOrThrow()
        assertTrue(linkedStatus.isAdminVerified)
        assertTrue(linkedStatus.hasGoogleProvider)
        assertTrue(linkedStatus.hasPasswordProvider)
        assertFalse(linkedStatus.requiresFirstTimeSetup)
        assertEquals(1, client.linkCalls)
        assertEquals("KpMovie2026", client.storedPassword)

        // Second createInitialPassword call is rejected safely with PROVIDER_ALREADY_LINKED
        val duplicateErr = service.createInitialPassword(null, "KpMovie2027", "KpMovie2027").exceptionOrNull() as AdminPasswordException
        assertEquals(AdminAuthFailureReason.PROVIDER_ALREADY_LINKED, duplicateErr.reason)
    }

    @Test
    fun testAdminChangePasswordWithCurrentPasswordAndGoogleReauthFallback() = runTest {
        val client = FakeAdminAuthClient(
            AdminAuthSnapshot(
                uid = "admin_uid_1",
                email = AuthRepository.ADMIN_EMAIL,
                isEmailVerified = true,
                providerIds = setOf("google.com")
            )
        )
        val service = AdminPasswordService(client)

        // Cannot change before first password exists
        assertTrue(
            service.changePassword(
                null,
                PasswordVerificationMethod.CURRENT_PASSWORD,
                "KpMovie2026",
                "KpMovie2027",
                "KpMovie2027"
            ).isFailure
        )

        // Link first password
        service.createInitialPassword(null, "KpMovie2026", "KpMovie2026").getOrThrow()

        // Wrong current password rejected without updating password or falling back silently
        val wrongErr = service.changePassword(
            null,
            PasswordVerificationMethod.CURRENT_PASSWORD,
            "WrongPass1",
            "KpMovie2027",
            "KpMovie2027"
        ).exceptionOrNull() as AdminPasswordException
        assertEquals(AdminAuthFailureReason.WRONG_CURRENT_PASSWORD, wrongErr.reason)
        assertEquals("KpMovie2026", client.storedPassword)
        assertEquals(0, client.updateCalls)

        // Same password rejected
        assertTrue(
            service.changePassword(
                null,
                PasswordVerificationMethod.CURRENT_PASSWORD,
                "KpMovie2026",
                "KpMovie2026",
                "KpMovie2026"
            ).isFailure
        )

        // Successful change with current password
        val changedStatus = service.changePassword(
            null,
            PasswordVerificationMethod.CURRENT_PASSWORD,
            "KpMovie2026",
            "KpMovie2027",
            "KpMovie2027"
        ).getOrThrow()
        assertTrue(changedStatus.isAdminVerified)
        assertTrue(changedStatus.hasGoogleProvider)
        assertTrue(changedStatus.hasPasswordProvider)
        assertEquals("KpMovie2027", client.storedPassword)

        // Old password no longer works
        assertTrue(
            service.changePassword(
                null,
                PasswordVerificationMethod.CURRENT_PASSWORD,
                "KpMovie2026",
                "KpMovie2028",
                "KpMovie2028"
            ).isFailure
        )

        // Automatic Google reauthentication fallback when updatePassword hits REQUIRES_RECENT_LOGIN
        val googleCallsBeforeFallback = client.googleReauthCalls
        client.forceRequiresRecentLoginOnNextUpdate = true
        val fallbackStatus = service.changePassword(
            null,
            PasswordVerificationMethod.CURRENT_PASSWORD,
            "KpMovie2027",
            "KpMovie2028",
            "KpMovie2028"
        ).getOrThrow()
        assertEquals(googleCallsBeforeFallback + 1, client.googleReauthCalls)
        assertEquals("KpMovie2028", client.storedPassword)
        assertTrue(fallbackStatus.hasGoogleProvider)
        assertTrue(fallbackStatus.hasPasswordProvider)

        // Explicit GOOGLE_REAUTH mode works and never leaks secret into status string
        val explicitStatus = service.changePassword(
            null,
            PasswordVerificationMethod.GOOGLE_REAUTH,
            "",
            "KpMovie2029",
            "KpMovie2029"
        ).getOrThrow()
        assertEquals("KpMovie2029", client.storedPassword)
        assertFalse(explicitStatus.toString().contains("KpMovie2029"))
        assertTrue(explicitStatus.isAdminVerified)
    }

    @Test
    fun testOneToTenRatingMathAndFormatting() {
        val empty = RatingFormatter.calculateSummary(emptyList())
        assertEquals(0, empty.count)
        assertEquals("-/10", RatingFormatter.formatOutOfTen(empty.average, empty.count))
        assertEquals("Belum ada penilaian", RatingFormatter.formatCountLabel(empty.count))

        val ratings = listOf(
            MovieRating(movieId = "m1", userId = "u1", stars = 7, raterRole = "USER", countAsViewerRating = true),
            MovieRating(movieId = "m1", userId = "u2", stars = 10, raterRole = "USER", countAsViewerRating = true),
            MovieRating(movieId = "m1", userId = "adm", stars = 10, raterRole = "ADMIN", countAsViewerRating = false),
            MovieRating(movieId = "m1", userId = "bad", stars = 11, raterRole = "USER", countAsViewerRating = true),
            MovieRating(movieId = "m1", userId = "zero", stars = 0, raterRole = "USER", countAsViewerRating = true)
        )
        val summary = RatingFormatter.calculateSummary(ratings)
        assertEquals(2, summary.count)
        assertEquals(8.5, summary.average, 0.001)
        assertEquals("8,5/10", RatingFormatter.formatOutOfTen(summary.average, summary.count))
        assertEquals("2 penilaian", RatingFormatter.formatCountLabel(summary.count))

        assertEquals("7/10", RatingFormatter.formatOutOfTen(7.0, 1))
        assertEquals("10/10", RatingFormatter.formatOutOfTen(10.0, 4))

        val optInAdmin = listOf(
            MovieRating(movieId = "m1", userId = "u1", stars = 8, raterRole = "USER", countAsViewerRating = true),
            MovieRating(movieId = "m1", userId = "adm", stars = 10, raterRole = "ADMIN", countAsViewerRating = true)
        )
        val included = RatingFormatter.calculateSummary(optInAdmin)
        assertEquals(2, included.count)
        assertEquals("9/10", RatingFormatter.formatOutOfTen(included.average, included.count))
    }

    @Test
    fun testInitialMoviesHaveNoFakeRatingsAndCreateMapValid() {
        assertTrue(InitialMovies.sampleList.all { it.rating == 0.0 })

        val movie = Movie(
            id = "ignored-doc-id",
            title = "Garuda Strike",
            description = "Sinopsis film",
            category = MovieCategories.ACTION,
            posterUrl = "https://example.com/poster.jpg",
            videoUrl = "https://example.com/video.mp4",
            orientation = MovieOrientation.LANDSCAPE,
            status = MovieStatus.PUBLISHED
        )
        assertEquals(0.0, movie.rating, 0.001)
        val map = movie.toCreateMap("admin_uid_1")
        assertFalse(map.containsKey("id"))
        assertEquals(0.0, map["rating"])
        assertEquals("admin_uid_1", map["createdByUid"])
    }

    @Test
    fun testCommentFlagsAndVideoHelper() {
        assertEquals(UserRole.ADMIN, UserRole.fromRaw("ADMIN"))
        assertEquals(UserRole.USER, UserRole.fromRaw("UNKNOWN"))
        assertTrue(MovieComment(authorRole = "ADMIN", adminReply = true).isFromAdmin)
        assertFalse(MovieComment(authorRole = "USER", adminReply = false).isFromAdmin)
        assertTrue(VideoUrlHelper.isYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun testUploadDeduplicationSpeedAndFormatters() {
        val fp = UploadStateCalculator.buildFingerprint(
            fileName = "Film_Laga.mp4",
            fileSizeBytes = 350_000_000L,
            title = "Garuda Strike",
            quality = VideoQualityOption.HD_720
        )
        assertEquals(
            fp,
            UploadStateCalculator.buildFingerprint("  film_laga.mp4 ", 350_000_000L, " garuda strike ", VideoQualityOption.HD_720)
        )

        val pausedJob = UploadJobState(
            jobId = "job_1",
            contentFingerprint = fp,
            status = UploadJobStatus.PAUSED
        )
        assertTrue(UploadStateCalculator.shouldReuseExistingJob(pausedJob, fp))
        assertTrue(UploadStateCalculator.shouldReuseExistingJob(pausedJob.copy(status = UploadJobStatus.WAITING_NETWORK), fp))
        assertTrue(UploadStateCalculator.shouldReuseExistingJob(pausedJob.copy(status = UploadJobStatus.UPLOADING), fp))
        assertFalse(UploadStateCalculator.shouldReuseExistingJob(pausedJob.copy(status = UploadJobStatus.COMPLETED), fp))
        assertFalse(UploadStateCalculator.shouldReuseExistingJob(pausedJob, "other_fp"))

        assertEquals(1024L, UploadStateCalculator.smoothSpeedBytesPerSec(0L, 1024L, 1000L))
        assertEquals(1316L, UploadStateCalculator.smoothSpeedBytesPerSec(1024L, 2000L, 1000L))

        assertEquals("0 B", TransferFormatters.formatBytes(0L))
        assertEquals("1.0 MB/detik", TransferFormatters.formatSpeed(1024L * 1024L))
        assertEquals("2m 5d", TransferFormatters.formatEta(125L))
        assertNull(TransferFormatters.computeSizeRecommendation(50L * 1024L * 1024L))
        assertNotNull(TransferFormatters.computeSizeRecommendation(250L * 1024L * 1024L))
        assertTrue(
            TransferFormatters.computeSizeRecommendation(600L * 1024L * 1024L)
                .orEmpty()
                .contains("sangat besar", ignoreCase = true)
        )
    }

    @Test
    fun testVideoInspectorCodecHelpersAndStreamValidation() {
        assertTrue(VideoMediaInspector.isSupportedContainerMime("video/mp4"))
        assertFalse(VideoMediaInspector.isSupportedContainerMime("video/x-matroska"))
        assertTrue(VideoMediaInspector.isH264CodecMime("video/avc"))
        assertFalse(VideoMediaInspector.isH264CodecMime("video/hevc"))
        assertTrue(VideoMediaInspector.isAacAudioMime("audio/mp4a-latm"))
        assertFalse(VideoMediaInspector.isAacAudioMime("audio/opus"))
        assertEquals("H.265/HEVC", VideoMediaInspector.readableVideoCodecName("video/hevc"))
        assertEquals("H.264", VideoMediaInspector.readableVideoCodecName("video/avc"))

        val compatible = VideoInspectionResult(
            fileName = "film.mp4",
            mimeType = "video/mp4",
            isMp4Container = true,
            isH264Video = true,
            isAacAudio = true,
            hasAudioTrack = true
        )
        assertTrue(compatible.isStreamingCompatible)

        val incompatible = compatible.copy(isH264Video = false, videoCodec = "H.265/HEVC")
        assertFalse(incompatible.isStreamingCompatible)
        assertTrue(incompatible.compatibilitySummary.contains("H.265"))

        assertTrue(VideoUrlHelper.isValidVideoHttpResponse(200, "video/mp4"))
        assertTrue(VideoUrlHelper.isValidVideoHttpResponse(206, "application/octet-stream"))
        assertFalse(VideoUrlHelper.isValidVideoHttpResponse(404, "video/mp4"))
        assertFalse(VideoUrlHelper.isValidVideoHttpResponse(200, "text/html; charset=utf-8"))

        val diagnosed404 = VideoUrlHelper.diagnosePlaybackError("https://tmpfiles.org/dl/123.mp4", "HTTP 404 Not Found")
        assertTrue(diagnosed404.contains("404") || diagnosed404.contains("Firebase"))
        val diagnosedContainer = VideoUrlHelper.diagnosePlaybackError(
            "https://firebasestorage.googleapis.com/v0/b/x/o/v.mkv",
            "UnrecognizedInputFormatException",
            "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED"
        )
        assertTrue(diagnosedContainer.contains("MP4"))
    }

    @Test
    fun testNotificationPreferencesAndMovieDefaults() {
        val prefs = NotificationPreferences(
            enableNewMovie = false,
            enableCommentReply = true,
            enableChatMessage = false,
            enableTransferStatus = true
        )
        assertFalse(NotificationPreferencesStore.isTypeEnabled(prefs, NotificationType.NEW_MOVIE))
        assertTrue(NotificationPreferencesStore.isTypeEnabled(prefs, NotificationType.COMMENT_REPLY))
        assertFalse(NotificationPreferencesStore.isTypeEnabled(prefs, NotificationType.CHAT_MESSAGE))

        val defaultMovie = Movie()
        assertEquals("", defaultMovie.backupVideoUrl)
        assertEquals("firebase_storage", defaultMovie.storageProvider)
    }
}
