package com.example.ui.screens

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AdminCredentialStatus
import com.example.data.PasswordVerificationMethod
import com.example.model.AdminApkDistributionInfo
import com.example.model.AppNotification
import com.example.model.Movie
import com.example.model.MovieComment
import com.example.model.MovieRating
import com.example.model.MovieStatus
import com.example.model.RatingFormatter
import com.example.model.SupportThread
import com.example.model.UploadJobState
import com.example.model.UserProfile
import com.example.model.VideoQualityOption
import com.example.ui.components.AdminUploadStatusCard
import com.example.ui.theme.*
import com.example.ui.viewmodel.AdminState
import kotlinx.coroutines.launch

@Composable
fun AdminScreen(
    adminState: AdminState,
    credentialStatus: AdminCredentialStatus,
    movies: List<Movie>,
    registeredUsers: List<UserProfile>,
    allRatings: List<MovieRating>,
    allComments: List<MovieComment>,
    supportThreads: List<SupportThread>,
    notifications: List<AppNotification>,
    uploadJobState: UploadJobState,
    apkDistributionInfo: AdminApkDistributionInfo?,
    apkGenerationProgress: Int?,
    onLogout: () -> Unit,
    onRefreshCredentialStatus: () -> Unit,
    onCreateInitialPassword: suspend (Activity?, String, String) -> Result<AdminCredentialStatus>,
    onChangeAdminPassword: suspend (Activity?, PasswordVerificationMethod, String, String, String) -> Result<AdminCredentialStatus>,
    onEnqueueBackgroundUpload: (String, String, String, Int, String, String, Uri, String, Long, Uri?, Uri?, VideoQualityOption) -> Result<*>,
    onPauseUpload: () -> Unit,
    onResumeUpload: () -> Unit,
    onCancelUpload: () -> Unit,
    onClearUploadStatus: () -> Unit,
    onGenerateApkLink: suspend () -> Result<AdminApkDistributionInfo>,
    onRefreshApkLink: () -> Unit,
    onDeleteMovie: suspend (String) -> Result<Unit>,
    onEditMovie: suspend (Movie) -> Result<Unit>,
    onOpenSupportThread: (threadUserId: String, threadUserName: String) -> Unit,
    onBackToHome: () -> Unit,
    onMovieClick: (Movie) -> Unit
) {
    if (!adminState.isLoggedIn || !adminState.isVerified) {
        AdminAccessDeniedView(onBackToHome = onBackToHome)
    } else {
        AdminDashboardView(
            adminState = adminState,
            credentialStatus = credentialStatus,
            movies = movies,
            registeredUsers = registeredUsers,
            allRatings = allRatings,
            allComments = allComments,
            supportThreads = supportThreads,
            notifications = notifications,
            uploadJobState = uploadJobState,
            apkDistributionInfo = apkDistributionInfo,
            apkGenerationProgress = apkGenerationProgress,
            onLogout = onLogout,
            onRefreshCredentialStatus = onRefreshCredentialStatus,
            onCreateInitialPassword = onCreateInitialPassword,
            onChangeAdminPassword = onChangeAdminPassword,
            onEnqueueBackgroundUpload = onEnqueueBackgroundUpload,
            onPauseUpload = onPauseUpload,
            onResumeUpload = onResumeUpload,
            onCancelUpload = onCancelUpload,
            onClearUploadStatus = onClearUploadStatus,
            onGenerateApkLink = onGenerateApkLink,
            onRefreshApkLink = onRefreshApkLink,
            onDeleteMovie = onDeleteMovie,
            onEditMovie = onEditMovie,
            onOpenSupportThread = onOpenSupportThread,
            onMovieClick = onMovieClick
        )
    }
}

@Composable
private fun AdminAccessDeniedView(onBackToHome: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground)
            .statusBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(color = AccentRed.copy(alpha = 0.14f), shape = RoundedCornerShape(18.dp), modifier = Modifier.size(68.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = AccentRed, modifier = Modifier.size(36.dp))
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text("Akses Dashboard Ditolak", color = MetallicSilver, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Dashboard Administrator hanya tersedia untuk akun pemilik resmi ADMIN KP PROJECT yang terverifikasi oleh server.",
            color = MetallicSilverMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onBackToHome,
            colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_denied_back_button")
        ) {
            Text("Kembali ke Beranda", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun AdminDashboardView(
    adminState: AdminState,
    credentialStatus: AdminCredentialStatus,
    movies: List<Movie>,
    registeredUsers: List<UserProfile>,
    allRatings: List<MovieRating>,
    allComments: List<MovieComment>,
    supportThreads: List<SupportThread>,
    notifications: List<AppNotification>,
    uploadJobState: UploadJobState,
    apkDistributionInfo: AdminApkDistributionInfo?,
    apkGenerationProgress: Int?,
    onLogout: () -> Unit,
    onRefreshCredentialStatus: () -> Unit,
    onCreateInitialPassword: suspend (Activity?, String, String) -> Result<AdminCredentialStatus>,
    onChangeAdminPassword: suspend (Activity?, PasswordVerificationMethod, String, String, String) -> Result<AdminCredentialStatus>,
    onEnqueueBackgroundUpload: (String, String, String, Int, String, String, Uri, String, Long, Uri?, Uri?, VideoQualityOption) -> Result<*>,
    onPauseUpload: () -> Unit,
    onResumeUpload: () -> Unit,
    onCancelUpload: () -> Unit,
    onClearUploadStatus: () -> Unit,
    onGenerateApkLink: suspend () -> Result<AdminApkDistributionInfo>,
    onRefreshApkLink: () -> Unit,
    onDeleteMovie: suspend (String) -> Result<Unit>,
    onEditMovie: suspend (Movie) -> Result<Unit>,
    onOpenSupportThread: (threadUserId: String, threadUserName: String) -> Unit,
    onMovieClick: (Movie) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showUploadDialog by remember { mutableStateOf(false) }
    var movieToEdit by remember { mutableStateOf<Movie?>(null) }
    var activeTab by remember { mutableIntStateOf(0) } // 0=Statistik, 1=Film, 2=Pengguna, 3=Chat, 4=Komentar, 5=Pengaturan Akun

    val totalUnreadChats = supportThreads.sumOf { it.unreadByAdmin }
    val dayAgoMillis = remember { System.currentTimeMillis() - 86_400_000L }
    val activeTodayCount = remember(registeredUsers, dayAgoMillis) {
        registeredUsers.count { (it.lastActiveAt?.toDate()?.time ?: 0L) >= dayAgoMillis }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground)
            .padding(horizontal = 16.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(10.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = CinemaBlackCardElevated),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(26.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("ADMIN KP PROJECT", color = MetallicSilver, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Text("${adminState.adminEmail} • Server Verified", color = NeonBluePrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { activeTab = 5 },
                            modifier = Modifier.testTag("admin_account_settings_button")
                        ) {
                            Icon(
                                Icons.Default.ManageAccounts,
                                contentDescription = "Pengaturan Akun",
                                tint = if (activeTab == 5) NeonBluePrimary else MetallicSilver
                            )
                        }
                        IconButton(onClick = onLogout, modifier = Modifier.testTag("admin_logout_button")) {
                            Icon(Icons.Default.Logout, contentDescription = "Keluar Admin", tint = AccentRed)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = { showUploadDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("upload_movie_button")
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("UPLOAD FILM BARU", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, letterSpacing = 0.8.sp)
            }

            if (uploadJobState.jobId.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                AdminUploadStatusCard(
                    job = uploadJobState,
                    onPause = onPauseUpload,
                    onResume = onResumeUpload,
                    onCancel = onCancelUpload,
                    onDismissFinished = onClearUploadStatus
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            val tabs = listOf(
                "Statistik",
                "Film (${movies.size})",
                "Pengguna (${registeredUsers.size})",
                if (totalUnreadChats > 0) "Chat ($totalUnreadChats)" else "Chat (${supportThreads.size})",
                "Komentar (${allComments.size})",
                "Pengaturan Akun"
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonBluePrimary,
                            selectedLabelColor = CinemaBlackBackground,
                            containerColor = CinemaBlackCard,
                            labelColor = MetallicSilver
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        when (activeTab) {
            0 -> {
                item {
                    val communitySummary = remember(allRatings) { RatingFormatter.calculateSummary(allRatings) }
                    val avgCommunity = RatingFormatter.formatOutOfTen(communitySummary.average, communitySummary.count)
                    val stats = listOf(
                        Triple("Pengguna Terdaftar", registeredUsers.size.toString(), Icons.Default.People),
                        Triple("Total Login Pengguna", registeredUsers.sumOf { it.loginCount }.toString(), Icons.Default.Login),
                        Triple("Aktif Hari Ini", activeTodayCount.toString(), Icons.Default.OnlinePrediction),
                        Triple("Film Dipublikasikan", movies.count { it.status == MovieStatus.PUBLISHED }.toString(), Icons.Default.Movie),
                        Triple("Film Proses Upload", movies.count { it.status == MovieStatus.UPLOADING }.toString(), Icons.Default.HourglassTop),
                        Triple("Total Views", movies.sumOf { it.views }.toString(), Icons.Default.Visibility),
                        Triple("Rating (${communitySummary.count})", avgCommunity, Icons.Default.Star),
                        Triple("Pesan Chat & Notif", "${supportThreads.size} / ${notifications.size}", Icons.Default.NotificationsActive)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        stats.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { (label, value, icon) ->
                                    Surface(
                                        color = CinemaBlackCard,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MetallicSilverBorder.copy(alpha = 0.35f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Icon(icon, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(20.dp))
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(value, color = MetallicSilver, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                                            Text(label, color = MetallicSilverMuted, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                items(movies, key = { it.id }) { movie ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CinemaBlackCard),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onMovieClick(movie) }.testTag("admin_movie_row_${movie.id}")
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(movie.posterUrl).crossfade(true).build(),
                                contentDescription = movie.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(width = 44.dp, height = 62.dp).clip(RoundedCornerShape(6.dp)).background(CinemaBlackCardElevated)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(movie.title, color = MetallicSilver, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${if (movie.isPortrait) "9:16" else "16:9"} • ${movie.category} • ${movie.storageProvider}",
                                    color = NeonBluePrimary,
                                    fontSize = 11.sp
                                )
                                Text("${movie.views} views • ${movie.status}", color = MetallicSilverMuted, fontSize = 10.sp)
                            }
                            IconButton(onClick = { movieToEdit = movie }, modifier = Modifier.testTag("edit_movie_${movie.id}")) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Film", tint = NeonBluePrimary)
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        onDeleteMovie(movie.id).onSuccess {
                                            Toast.makeText(context, "Film '${movie.title}' dihapus", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("delete_movie_${movie.id}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Film", tint = AccentRed)
                            }
                        }
                    }
                }
            }

            2 -> {
                if (registeredUsers.isEmpty()) {
                    item {
                        EmptyAdminSection("Belum Ada Pengguna Terdaftar", "Akun penonton yang masuk akan tampil secara real-time di sini.")
                    }
                } else {
                    items(registeredUsers, key = { it.id }) { user ->
                        val name = user.displayName.ifBlank { user.email.substringBefore("@") }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CinemaBlackCard),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(40.dp).clip(CircleShape).background(CinemaBlackCardElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (user.photoUrl.isNotBlank()) {
                                        AsyncImage(model = user.photoUrl, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
                                    } else {
                                        Text(name.take(1).uppercase(), color = NeonBluePrimary, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(name, color = MetallicSilver, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(user.email, color = MetallicSilverMuted, fontSize = 11.sp)
                                    Text("Gabung ${user.joinedAt} • ${user.loginCount}x login", color = NeonBluePrimary, fontSize = 10.sp)
                                }
                                IconButton(onClick = { onOpenSupportThread(user.userId.ifBlank { user.id }, name) }) {
                                    Icon(Icons.Default.Chat, contentDescription = "Chat Pengguna", tint = NeonBluePrimary)
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                if (supportThreads.isEmpty()) {
                    item {
                        EmptyAdminSection("Belum Ada Pesan Bantuan", "Pesan dari pengguna di menu Pusat Bantuan akan muncul di sini.")
                    }
                } else {
                    items(supportThreads, key = { it.id }) { thread ->
                        val uid = thread.userId.ifBlank { thread.id }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CinemaBlackCard),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (thread.unreadByAdmin > 0) NeonBluePrimary else MetallicSilverBorder.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onOpenSupportThread(uid, thread.userName) }
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.SupportAgent, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(thread.userName.ifBlank { "Penonton" }, color = MetallicSilver, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(thread.lastMessage, color = MetallicSilverMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (thread.unreadByAdmin > 0) {
                                    Surface(color = NeonBluePrimary, shape = CircleShape) {
                                        Text(
                                            text = thread.unreadByAdmin.toString(),
                                            color = CinemaBlackBackground,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                if (allComments.isEmpty()) {
                    item { EmptyAdminSection("Belum Ada Komentar", "Komentar penonton dari seluruh film akan tampil di sini.") }
                } else {
                    items(allComments, key = { it.id }) { c ->
                        val movie = movies.firstOrNull { it.id == c.movieId }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CinemaBlackCard),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable { if (movie != null) onMovieClick(movie) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = if (c.isFromAdmin) "ADMIN KP PROJECT" else c.authorName,
                                        color = if (c.isFromAdmin) NeonBluePrimary else AccentGold,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(movie?.title ?: "Film", color = MetallicSilverMuted, fontSize = 11.sp)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(c.text, color = MetallicSilver, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            else -> {
                item {
                    AdminAccountSettingsSection(
                        adminState = adminState,
                        credentialStatus = credentialStatus,
                        apkDistributionInfo = apkDistributionInfo,
                        apkGenerationProgress = apkGenerationProgress,
                        onRefreshCredentialStatus = onRefreshCredentialStatus,
                        onCreateInitialPassword = onCreateInitialPassword,
                        onChangeAdminPassword = onChangeAdminPassword,
                        onGenerateApkLink = onGenerateApkLink,
                        onRefreshApkLink = onRefreshApkLink,
                        onLogout = onLogout
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }

    if (showUploadDialog) {
        DeviceVideoUploadDialog(
            onDismiss = { showUploadDialog = false },
            onEnqueueBackgroundUpload = onEnqueueBackgroundUpload
        )
    }

    if (movieToEdit != null) {
        EditMovieDialog(
            movie = movieToEdit!!,
            onDismiss = { movieToEdit = null },
            onConfirm = { updated ->
                scope.launch {
                    onEditMovie(updated).onSuccess {
                        Toast.makeText(context, "Informasi film diperbarui", Toast.LENGTH_SHORT).show()
                        movieToEdit = null
                    }
                }
            }
        )
    }
}

@Composable
private fun EmptyAdminSection(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = MetallicSilver, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Text(subtitle, color = MetallicSilverMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}
