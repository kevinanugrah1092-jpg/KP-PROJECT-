package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.DownloadProgressState
import com.example.model.DownloadStatus
import com.example.model.Movie
import com.example.model.MovieComment
import com.example.model.MovieRating
import com.example.model.MovieRatingSummary
import com.example.model.RatingFormatter
import com.example.model.TransferFormatters
import com.example.ui.components.MovieCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun MovieDetailScreen(
    movie: Movie,
    relatedMovies: List<Movie>,
    inMyList: Boolean,
    currentUserId: String,
    isCurrentUserAdmin: Boolean,
    ratings: List<MovieRating>,
    ratingSummaries: Map<String, MovieRatingSummary> = emptyMap(),
    comments: List<MovieComment>,
    isDownloadedOffline: Boolean,
    downloadProgress: DownloadProgressState?,
    onBackClick: () -> Unit,
    onPlayMovieClick: () -> Unit,
    onPlayTrailerClick: () -> Unit,
    onToggleMyList: () -> Unit,
    onDownloadOfflineClick: () -> Unit,
    onPauseDownloadClick: () -> Unit = {},
    onResumeDownloadClick: () -> Unit = {},
    onCancelDownloadClick: () -> Unit = {},
    onDeleteOfflineClick: () -> Unit,
    onSubmitRating: suspend (stars: Int, countAsViewer: Boolean) -> Result<Unit>,
    onPostComment: suspend (text: String, parentCommentId: String, parentOwnerUid: String) -> Result<Unit>,
    onEditComment: suspend (commentId: String, newText: String) -> Result<Unit>,
    onDeleteComment: suspend (commentId: String) -> Result<Unit>,
    onRelatedMovieClick: (Movie) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val ratingSummary = remember(ratings) {
        RatingFormatter.calculateSummary(ratings)
    }
    val userRatingObj = remember(ratings, currentUserId) {
        ratings.firstOrNull { it.userId == currentUserId }
    }
    val userStars = userRatingObj?.stars ?: 0
    var adminRateAsViewer by remember(userRatingObj) {
        mutableStateOf(userRatingObj?.countAsViewerRating ?: false)
    }
    var isSavingRating by remember { mutableStateOf(false) }

    var commentDraft by remember { mutableStateOf("") }
    var isSendingComment by remember { mutableStateOf(false) }
    var replyingTo by remember { mutableStateOf<MovieComment?>(null) }
    var editingComment by remember { mutableStateOf<MovieComment?>(null) }
    var editCommentDraft by remember { mutableStateOf("") }

    if (editingComment != null) {
        AlertDialog(
            onDismissRequest = { editingComment = null },
            containerColor = CinemaBlackCardElevated,
            title = { Text("Edit Komentar", color = MetallicSilver, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editCommentDraft,
                    onValueChange = { editCommentDraft = it },
                    label = { Text("Komentar") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MetallicSilver,
                        unfocusedTextColor = MetallicSilver,
                        focusedBorderColor = NeonBluePrimary
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = editingComment ?: return@Button
                        val trimmed = editCommentDraft.trim()
                        if (trimmed.isBlank()) return@Button
                        scope.launch {
                            onEditComment(target.id, trimmed).onSuccess {
                                editingComment = null
                                Toast.makeText(context, "Komentar diperbarui", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground)
                ) {
                    Text("Simpan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingComment = null }) {
                    Text("Batal", color = MetallicSilverMuted)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(if (movie.backdropUrl.isNotBlank()) movie.backdropUrl else movie.posterUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = movie.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    CinemaBlackBackground.copy(alpha = 0.6f),
                                    Color.Transparent,
                                    CinemaBlackBackground.copy(alpha = 0.85f),
                                    CinemaBlackBackground
                                )
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(CinemaBlackBackground.copy(alpha = 0.7f))
                            .testTag("detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = MetallicSilver)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Tonton ${movie.title} di KP PROJECT MOVIE")
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Tonton '${movie.title}' (${movie.category}) di aplikasi KP PROJECT MOVIE! Tonton di perangkat Android Anda sekarang."
                                    )
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Bagikan ke TikTok / Media Sosial"))
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(CinemaBlackBackground.copy(alpha = 0.7f))
                                .testTag("detail_share_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Bagikan", tint = NeonBluePrimary)
                        }

                        IconButton(
                            onClick = onToggleMyList,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(CinemaBlackBackground.copy(alpha = 0.7f))
                                .testTag("detail_bookmark_button")
                        ) {
                            Icon(
                                imageVector = if (inMyList) Icons.Default.BookmarkAdded else Icons.Default.BookmarkBorder,
                                contentDescription = "Simpan ke Daftar",
                                tint = if (inMyList) NeonBluePrimary else MetallicSilver
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = movie.title,
                    color = MetallicSilver,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = NeonBluePrimary.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, NeonBluePrimary)
                    ) {
                        Text(
                            text = movie.category,
                            color = NeonBluePrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${movie.year} • ${movie.duration}",
                        color = MetallicSilverMuted,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "${movie.views} views",
                        color = MetallicSilverMuted,
                        fontSize = 11.sp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onPlayMovieClick,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("detail_play_movie_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Tonton Film", tint = CinemaBlackBackground)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isDownloadedOffline) "Putar Sekarang (Offline Tersedia)" else "Tonton Film Full HD",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (movie.trailerUrl.isNotBlank()) {
                                onPlayTrailerClick()
                            } else {
                                Toast.makeText(context, "Trailer belum tersedia untuk film ini.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MetallicSilverBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MetallicSilver),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag("detail_play_trailer_button")
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = "Trailer", tint = NeonBluePrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Trailer", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    if (isDownloadedOffline) {
                        OutlinedButton(
                            onClick = onDeleteOfflineClick,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, AccentGreen),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentGreen),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("detail_offline_delete_button")
                        ) {
                            Icon(Icons.Default.DownloadDone, contentDescription = "Hapus Offline", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tersimpan (Hapus)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        val isPaused = downloadProgress?.status == DownloadStatus.PAUSED
                        OutlinedButton(
                            onClick = {
                                if (isPaused) onResumeDownloadClick() else onDownloadOfflineClick()
                            },
                            enabled = downloadProgress == null || isPaused,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (isPaused) AccentGold else NeonBluePrimary),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (isPaused) AccentGold else NeonBluePrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("detail_offline_download_button")
                        ) {
                            Icon(
                                imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Download,
                                contentDescription = "Download Offline",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    downloadProgress == null -> "Download Offline"
                                    isPaused -> "Lanjutkan (${downloadProgress.percent}%)"
                                    else -> "Mengunduh ${downloadProgress.percent}%"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (downloadProgress != null) {
                    val isPaused = downloadProgress.status == DownloadStatus.PAUSED
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = CinemaBlackCard,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, (if (isPaused) AccentGold else NeonBluePrimary).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            LinearProgressIndicator(
                                progress = { downloadProgress.percent / 100f },
                                color = if (isPaused) AccentGold else NeonBluePrimary,
                                trackColor = CinemaBlackCardElevated,
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val sizeStr = if (downloadProgress.totalBytes > 0L) {
                                    "${TransferFormatters.formatBytes(downloadProgress.downloadedBytes)} / ${TransferFormatters.formatBytes(downloadProgress.totalBytes)}"
                                } else {
                                    TransferFormatters.formatBytes(downloadProgress.downloadedBytes)
                                }
                                val speedStr = if (isPaused) "Dijeda" else TransferFormatters.formatSpeed(downloadProgress.speedBytesPerSec)
                                Text(
                                    text = "${downloadProgress.percent}% • $sizeStr • $speedStr",
                                    color = MetallicSilverMuted,
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (isPaused) {
                                        TextButton(onClick = onResumeDownloadClick) {
                                            Text("Lanjutkan", color = NeonBluePrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    } else {
                                        TextButton(onClick = onPauseDownloadClick) {
                                            Text("Jeda", color = AccentGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    TextButton(onClick = onCancelDownloadClick) {
                                        Text("Batal", color = AccentRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(text = "Sinopsis", color = MetallicSilver, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = movie.description, color = MetallicSilverMuted, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "Sutradara: ${movie.director}", color = MetallicSilverMuted, fontSize = 12.sp)

                Spacer(modifier = Modifier.height(20.dp))

                // 1-10 MOVIE RATING CARD (X/10)
                Surface(
                    color = CinemaBlackCard,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Rating Penonton", color = MetallicSilver, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (ratingSummary.hasRatings) {
                                        "${RatingFormatter.formatOutOfTen(ratingSummary.average, ratingSummary.count)} • ${RatingFormatter.formatCountLabel(ratingSummary.count)}"
                                    } else {
                                        "Belum ada penilaian"
                                    },
                                    color = NeonBluePrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Surface(
                                color = CinemaBlackCardElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (ratingSummary.hasRatings) AccentGold.copy(alpha = 0.7f) else MetallicSilverBorder.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = if (ratingSummary.hasRatings) AccentGold else MetallicSilverMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = RatingFormatter.formatOutOfTen(ratingSummary.average, ratingSummary.count),
                                        color = MetallicSilver,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        if (isCurrentUserAdmin) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                color = CinemaBlackCardElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Beri penilaian sebagai penonton",
                                            color = MetallicSilver,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Rating ADMIN KP PROJECT hanya dihitung jika diaktifkan",
                                            color = MetallicSilverMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Switch(
                                        checked = adminRateAsViewer,
                                        onCheckedChange = { adminRateAsViewer = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = CinemaBlackBackground,
                                            checkedTrackColor = NeonBluePrimary
                                        ),
                                        modifier = Modifier.testTag("admin_viewer_rating_switch")
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MetallicSilverBorder.copy(alpha = 0.2f))
                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = when {
                                isCurrentUserAdmin && !adminRateAsViewer -> "Aktifkan saklar di atas jika ingin menilai sebagai penonton."
                                userStars > 0 -> "Penilaian Anda: $userStars/10 (ketuk angka untuk mengubah)"
                                else -> "Pilih penilaian 1/10 hingga 10/10:"
                            },
                            color = MetallicSilverMuted,
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        val canSubmitRating = !isSavingRating && (!isCurrentUserAdmin || adminRateAsViewer)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1..5, 6..10).forEach { range ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    range.forEach { score ->
                                        val isSelected = userStars == score && (!isCurrentUserAdmin || adminRateAsViewer)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isSelected) NeonBluePrimary else CinemaBlackCardElevated)
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isSelected) NeonBluePrimary else MetallicSilverBorder.copy(alpha = 0.45f),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .clickable(enabled = !isSavingRating) {
                                                    if (isCurrentUserAdmin && !adminRateAsViewer) {
                                                        Toast.makeText(
                                                            context,
                                                            "Aktifkan 'Beri penilaian sebagai penonton' terlebih dahulu.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                        return@clickable
                                                    }
                                                    isSavingRating = true
                                                    scope.launch {
                                                        onSubmitRating(score, if (isCurrentUserAdmin) adminRateAsViewer else true)
                                                            .onSuccess {
                                                                Toast.makeText(context, "Penilaian $score/10 tersimpan!", Toast.LENGTH_SHORT).show()
                                                            }
                                                        isSavingRating = false
                                                    }
                                                }
                                                .testTag("rating_score_$score"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$score/10",
                                                color = if (isSelected) CinemaBlackBackground else if (canSubmitRating) MetallicSilver else MetallicSilverMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // REAL-TIME COMMENTS & ADMIN REPLIES
                Text(
                    text = "Komentar Penonton (${comments.size})",
                    color = MetallicSilver,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))

                if (replyingTo != null) {
                    Surface(
                        color = NeonBluePrimary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, NeonBluePrimary),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Membalas ${replyingTo?.authorName}: \"${replyingTo?.text?.take(40)}\"",
                                color = NeonBluePrimary,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = { replyingTo = null }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Batal Balas", tint = MetallicSilver, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = commentDraft,
                        onValueChange = { commentDraft = it },
                        placeholder = {
                            Text(
                                if (replyingTo != null) "Tulis balasan ADMIN KP PROJECT..." else "Tulis ulasan atau komentar Anda...",
                                fontSize = 12.sp
                            )
                        },
                        maxLines = 3,
                        modifier = Modifier.weight(1f).testTag("comment_input_field"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MetallicSilver,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = NeonBluePrimary
                        )
                    )
                    IconButton(
                        enabled = !isSendingComment && commentDraft.isNotBlank(),
                        onClick = {
                            val textToSend = commentDraft.trim()
                            val parent = replyingTo
                            isSendingComment = true
                            scope.launch {
                                onPostComment(
                                    textToSend,
                                    parent?.id ?: "",
                                    parent?.userId ?: ""
                                ).onSuccess {
                                    commentDraft = ""
                                    replyingTo = null
                                }
                                isSendingComment = false
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (commentDraft.isNotBlank()) NeonBluePrimary else CinemaBlackCardElevated)
                            .testTag("comment_send_button")
                    ) {
                        if (isSendingComment) {
                            CircularProgressIndicator(color = CinemaBlackBackground, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Kirim Komentar",
                                tint = if (commentDraft.isNotBlank()) CinemaBlackBackground else MetallicSilverMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        if (comments.isEmpty()) {
            item {
                Text(
                    text = "Belum ada komentar. Jadilah penonton pertama yang berkomentar!",
                    color = MetallicSilverMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        } else {
            items(comments, key = { it.id }) { comment ->
                CommentItemCard(
                    comment = comment,
                    canEdit = comment.userId == currentUserId,
                    canDelete = comment.userId == currentUserId || isCurrentUserAdmin,
                    canReplyAsAdmin = isCurrentUserAdmin && !comment.isFromAdmin,
                    onEditClick = {
                        editingComment = comment
                        editCommentDraft = comment.text
                    },
                    onDeleteClick = {
                        scope.launch { onDeleteComment(comment.id) }
                    },
                    onReplyClick = { replyingTo = comment }
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(20.dp))
            val filteredRelated = relatedMovies.filter { it.id != movie.id }
            if (filteredRelated.isNotEmpty()) {
                SectionHeader(title = "Film Serupa Lainnya")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredRelated, key = { it.id }) { item ->
                        MovieCard(
                            movie = item,
                            onClick = { onRelatedMovieClick(item) },
                            ratingSummary = ratingSummaries[item.id]
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(40.dp))
        }
    }
}

@Composable
private fun CommentItemCard(
    comment: MovieComment,
    canEdit: Boolean,
    canDelete: Boolean,
    canReplyAsAdmin: Boolean,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onReplyClick: () -> Unit
) {
    val timeText = remember(comment.createdAt) {
        val date = comment.createdAt?.toDate()
        if (date != null) SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(date) else "Baru saja"
    }
    Surface(
        color = if (comment.isFromAdmin) NeonBluePrimary.copy(alpha = 0.08f) else CinemaBlackCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (comment.isFromAdmin) NeonBluePrimary.copy(alpha = 0.65f) else MetallicSilverBorder.copy(alpha = 0.25f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (comment.isFromAdmin) NeonBluePrimary else CinemaBlackCardElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        if (comment.authorPhotoUrl.isNotBlank() && !comment.isFromAdmin) {
                            AsyncImage(
                                model = comment.authorPhotoUrl,
                                contentDescription = comment.authorName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        } else {
                            Text(
                                text = if (comment.isFromAdmin) "KP" else comment.authorName.take(1).uppercase(),
                                color = if (comment.isFromAdmin) CinemaBlackBackground else NeonBluePrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (comment.isFromAdmin) "ADMIN KP PROJECT" else comment.authorName,
                                color = if (comment.isFromAdmin) NeonBluePrimary else MetallicSilver,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (comment.isFromAdmin) {
                                Surface(color = NeonBluePrimary, shape = RoundedCornerShape(4.dp)) {
                                    Text(
                                        text = "RESMI",
                                        color = CinemaBlackBackground,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(text = timeText, color = MetallicSilverMuted, fontSize = 10.sp)
                    }
                }

                Row {
                    if (canReplyAsAdmin) {
                        IconButton(onClick = onReplyClick, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Balas Admin", tint = NeonBluePrimary, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (canEdit) {
                        IconButton(onClick = onEditClick, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Komentar", tint = MetallicSilverMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (canDelete) {
                        IconButton(onClick = onDeleteClick, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Komentar", tint = AccentRed, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(text = comment.text, color = MetallicSilver, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}
