package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthRepository
import com.example.data.InitialMovies
import com.example.data.MovieRepository
import com.example.data.SocialRepository
import com.example.model.Movie
import com.example.model.MovieCategories
import com.example.model.MovieComment
import com.example.model.MovieOrientation
import com.example.model.MovieRating
import com.example.model.MovieStatus
import com.example.model.RatingFormatter
import com.example.model.UserRole
import com.example.model.UserSession
import com.example.ui.viewmodel.MovieViewModel
import com.example.ui.viewmodel.Screen
import com.example.util.OfflineDownloadManager
import com.example.util.VideoUrlHelper
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Application
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val dbId = context.getString(R.string.firestore_database_id)
        db = FirebaseFirestore.getInstance(dbId)
        auth = FirebaseAuth.getInstance()
    }

    @Test
    fun testInitialMoviesLoadedAndOrientationsValid() {
        val movies = InitialMovies.sampleList
        assertTrue("Movies should be populated with sample list", movies.isNotEmpty())
        assertTrue(movies.any { it.category == MovieCategories.HOROR })
        assertTrue(movies.any { it.category == MovieCategories.ACTION })
        assertTrue(movies.any { it.orientation == MovieOrientation.PORTRAIT })
        assertTrue(movies.any { it.orientation == MovieOrientation.LANDSCAPE })
    }

    @Test
    fun testStrictRbacSessionEnforcementAndAdminBrandName() {
        val verifiedAdmin = UserSession(
            isLoggedIn = true,
            uid = "admin_uid_1",
            email = AuthRepository.ADMIN_EMAIL,
            name = "Ignored Personal Name",
            role = UserRole.ADMIN,
            isVerified = true
        )
        assertTrue("Verified owner email must have admin privileges", verifiedAdmin.isAdmin)
        assertEquals("Admin displayName must always be ADMIN KP PROJECT", "ADMIN KP PROJECT", verifiedAdmin.displayName)
        assertEquals("ADMIN KP PROJECT", AuthRepository.ADMIN_NAME)
        assertTrue(AuthRepository.isReservedAdminName("ADMIN KP PROJECT"))
        assertTrue(AuthRepository.isReservedAdminName("admin kp project"))
        assertFalse(AuthRepository.isReservedAdminName("Penonton Setia"))

        val unverifiedAdmin = verifiedAdmin.copy(isVerified = false)
        assertFalse("Unverified email must NOT grant admin privileges", unverifiedAdmin.isAdmin)

        val tamperedUser = UserSession(
            isLoggedIn = true,
            uid = "user_uid_1",
            email = "attacker@gmail.com",
            name = "Attacker",
            role = UserRole.ADMIN,
            isVerified = true
        )
        assertFalse("Non-owner email must NEVER gain admin privileges", tamperedUser.isAdmin)
    }

    @Test
    fun testMovieCreateMapExcludesDocumentIdAndAlignsWithRules() {
        val movie = Movie(
            id = "ignored-doc-id",
            title = "Garuda Strike",
            description = "Sinopsis film",
            category = MovieCategories.ACTION,
            posterUrl = "https://example.com/poster.jpg",
            videoUrl = "https://example.com/video.mp4",
            featured = true,
            popular = true,
            newRelease = false,
            addedByAdmin = true,
            orientation = MovieOrientation.LANDSCAPE,
            status = MovieStatus.PUBLISHED,
            storageProvider = "firebase_storage"
        )

        val map = movie.toCreateMap("admin_uid_1")
        assertFalse("@DocumentId 'id' must NEVER appear inside document body", map.containsKey("id"))
        assertEquals("admin_uid_1", map["createdByUid"])
        assertEquals("firebase_storage", map["storageProvider"])
        assertEquals(true, map["featured"])
        assertEquals(true, map["popular"])
        assertEquals(false, map["newRelease"])
        assertEquals(MovieStatus.PUBLISHED, map["status"])
        assertEquals(MovieOrientation.LANDSCAPE, map["orientation"])
        assertTrue(map.containsKey("createdAt"))
        assertTrue(map.containsKey("updatedAt"))
    }

    @Test
    fun testRegularUserCannotNavigateToAdminOrModifyCatalog() = runTest {
        val repo = MovieRepository(db, auth)
        val socialRepo = SocialRepository(db, auth)
        val viewModel = MovieViewModel(
            repository = repo,
            socialRepository = socialRepo,
            db = db,
            currentUserId = "regular_user_uid",
            appContext = context,
            initialFirebaseUser = null
        )

        assertFalse("Non-admin cannot modify catalog", viewModel.canCurrentUserModifyCatalog())

        viewModel.navigateTo(Screen.Admin)
        assertNotEquals("Regular user must stay out of Admin screen", Screen.Admin, viewModel.currentScreen.value)
        assertNotNull("Access denial error should be surfaced", viewModel.authError.value)

        val addResult = viewModel.addNewMovie(
            title = "Unauthorized Film",
            description = "Should fail",
            category = MovieCategories.ACTION,
            posterUrl = "",
            videoUrl = "https://example.com/illegal.mp4"
        )
        assertTrue("Regular user movie upload must fail", addResult.isFailure)

        val deleteResult = viewModel.deleteMovie("kp-001")
        assertTrue("Regular user movie deletion must fail", deleteResult.isFailure)

        val createPassResult = viewModel.createInitialAdminPassword(null, "NewPass123", "NewPass123")
        assertTrue("Regular user must NOT be able to create admin password", createPassResult.isFailure)

        val changePassResult = viewModel.changeAdminPassword(
            null,
            com.example.data.PasswordVerificationMethod.CURRENT_PASSWORD,
            "OldPass123",
            "NewPass123",
            "NewPass123"
        )
        assertTrue("Regular user must NOT be able to change admin password", changePassResult.isFailure)

        val impersonateProfileResult = AuthRepository.updateOwnProfile(db, "regular_user_uid", "ADMIN KP PROJECT", null)
        assertTrue("Regular user must NOT be able to use reserved ADMIN KP PROJECT display name", impersonateProfileResult.isFailure)
    }

    @Test
    fun testOneToTenRatingCalculationAndFormatting() {
        val emptySummary = RatingFormatter.calculateSummary(emptyList())
        assertEquals(0, emptySummary.count)
        assertEquals("-/10", RatingFormatter.formatOutOfTen(emptySummary.average, emptySummary.count))
        assertEquals("Belum ada penilaian", RatingFormatter.formatCountLabel(emptySummary.count))

        val ratings = listOf(
            MovieRating(movieId = "m1", userId = "u1", stars = 7, raterRole = "USER", countAsViewerRating = true),
            MovieRating(movieId = "m1", userId = "u2", stars = 10, raterRole = "USER", countAsViewerRating = true),
            // Admin non-viewer rating should be excluded from viewer average
            MovieRating(movieId = "m1", userId = "admin1", stars = 10, raterRole = "ADMIN", countAsViewerRating = false),
            // Out-of-bounds ignored
            MovieRating(movieId = "m1", userId = "bad", stars = 11, raterRole = "USER", countAsViewerRating = true)
        )
        val summary = RatingFormatter.calculateSummary(ratings)
        assertEquals(2, summary.count)
        assertEquals(8.5, summary.average, 0.001)
        assertEquals("8,5/10", RatingFormatter.formatOutOfTen(summary.average, summary.count))
        assertEquals("2 penilaian", RatingFormatter.formatCountLabel(summary.count))

        assertEquals("7/10", RatingFormatter.formatOutOfTen(7.0, 1))
        assertEquals("10/10", RatingFormatter.formatOutOfTen(10.0, 3))

        // Admin explicit opt-in viewer rating counts when countAsViewerRating = true
        val withAdminViewer = listOf(
            MovieRating(movieId = "m1", userId = "u1", stars = 8, raterRole = "USER", countAsViewerRating = true),
            MovieRating(movieId = "m1", userId = "admin1", stars = 10, raterRole = "ADMIN", countAsViewerRating = true)
        )
        val adminIncludedSummary = RatingFormatter.calculateSummary(withAdminViewer)
        assertEquals(2, adminIncludedSummary.count)
        assertEquals("9/10", RatingFormatter.formatOutOfTen(adminIncludedSummary.average, adminIncludedSummary.count))
    }

    @Test
    fun testOfflineDownloadVaultIsAppPrivateAndScopedPerUser() {
        val userA = "user_alpha"
        val userB = "user_beta"
        val fakeFile = File(context.filesDir, "offline_vault/$userA/kp_offline_kp001.dat")
        fakeFile.parentFile?.mkdirs()
        fakeFile.writeText("sample-binary")

        val indexA = File(context.filesDir, "offline_vault/$userA/downloads_index.json")
        indexA.writeText(
            """[{"movieId":"kp-001","userId":"$userA","title":"Test Film","category":"Film Action","posterUrl":"","orientation":"landscape","localVideoPath":"${fakeFile.absolutePath.replace("\\", "\\\\")}","fileSizeBytes":13,"downloadedAtMillis":1000}]"""
        )

        assertEquals(1, OfflineDownloadManager.loadDownloadsForUser(context, userA).size)
        assertEquals(0, OfflineDownloadManager.loadDownloadsForUser(context, userB).size)
        assertNotNull(OfflineDownloadManager.getOfflineFileForMovie(context, userA, "kp-001"))
        assertNull(OfflineDownloadManager.getOfflineFileForMovie(context, userB, "kp-001"))

        val remaining = OfflineDownloadManager.deleteOfflineDownload(context, userA, "kp-001")
        assertTrue(remaining.isEmpty())
        assertFalse(fakeFile.exists())
    }

    @Test
    fun testCommentAdminFlagAndSafeEnumDeserialization() {
        assertEquals(UserRole.ADMIN, UserRole.fromRaw("ADMIN"))
        assertEquals(UserRole.USER, UserRole.fromRaw("USER"))
        assertEquals(UserRole.USER, UserRole.fromRaw("UNKNOWN_FUTURE_ROLE"))
        assertEquals(UserRole.USER, UserRole.fromRaw(null))

        val adminComment = MovieComment(authorRole = UserRole.ADMIN.name, adminReply = true)
        val userComment = MovieComment(authorRole = UserRole.USER.name, adminReply = false)
        assertTrue(adminComment.isFromAdmin)
        assertFalse(userComment.isFromAdmin)
    }

    @Test
    fun testVideoUrlHelperDiagnosis() {
        val err404 = VideoUrlHelper.diagnosePlaybackError("https://example.com/video.mp4", "HTTP 404 Not Found")
        assertTrue(err404.contains("404"))

        val youtubeLink = VideoUrlHelper.isYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(youtubeLink)
    }
}
