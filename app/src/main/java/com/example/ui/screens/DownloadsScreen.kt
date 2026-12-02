package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
import com.example.model.DownloadProgressState
import com.example.model.DownloadStatus
import com.example.model.Movie
import com.example.model.OfflineDownloadItem
import com.example.model.TransferFormatters
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DownloadsScreen(
    downloads: List<OfflineDownloadItem>,
    downloadProgressMap: Map<String, DownloadProgressState>,
    allMovies: List<Movie>,
    onBackClick: () -> Unit,
    onPlayOfflineMovie: (Movie) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (Movie) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onExploreClick: () -> Unit
) {
    val totalBytes = downloads.sumOf { it.fileSizeBytes }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.testTag("downloads_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = MetallicSilver)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Download Saya",
                    color = MetallicSilver,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "${downloads.size} film • Total ${TransferFormatters.formatBytes(totalBytes)}",
                    color = NeonBluePrimary,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Surface(
            color = CinemaBlackCardElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Tersimpan di ruang pribadi aplikasi khusus akun Anda. Video tidak masuk Galeri atau folder Download umum dan akan ikut terhapus jika aplikasi dicopot.",
                    color = MetallicSilverMuted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }

        if (downloadProgressMap.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            downloadProgressMap.forEach { (movieId, state) ->
                val targetMovie = allMovies.firstOrNull { it.id == movieId }
                val movieTitle = targetMovie?.title ?: "Mengunduh Film..."
                val isPaused = state.status == DownloadStatus.PAUSED
                Surface(
                    color = CinemaBlackCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = movieTitle,
                                color = MetallicSilver,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${state.percent}%",
                                color = NeonBluePrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { state.percent / 100f },
                            color = if (isPaused) AccentGold else NeonBluePrimary,
                            trackColor = CinemaBlackCardElevated,
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val sizeText = if (state.totalBytes > 0L) {
                            "${TransferFormatters.formatBytes(state.downloadedBytes)} / ${TransferFormatters.formatBytes(state.totalBytes)}"
                        } else {
                            TransferFormatters.formatBytes(state.downloadedBytes)
                        }
                        val speedText = if (isPaused) "Dijeda" else TransferFormatters.formatSpeed(state.speedBytesPerSec)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("$sizeText • $speedText", color = MetallicSilverMuted, fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isPaused && targetMovie != null) {
                                    TextButton(onClick = { onResumeDownload(targetMovie) }) {
                                        Text("Lanjutkan", color = NeonBluePrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    TextButton(onClick = { onPauseDownload(movieId) }) {
                                        Text("Jeda", color = AccentGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                TextButton(onClick = { onCancelDownload(movieId) }) {
                                    Text("Batalkan", color = AccentRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (downloads.isEmpty() && downloadProgressMap.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(56.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Belum Ada Film Offline", color = MetallicSilver, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Buka halaman detail film lalu ketuk tombol Download Offline untuk menonton tanpa internet.",
                        color = MetallicSilverMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onExploreClick,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground)
                    ) {
                        Text("Jelajahi Katalog", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(downloads, key = { it.movieId }) { item ->
                    val resolvedMovie = allMovies.firstOrNull { it.id == item.movieId } ?: Movie(
                        id = item.movieId,
                        title = item.title,
                        category = item.category,
                        posterUrl = item.posterUrl,
                        orientation = item.orientation,
                        localFilePath = item.localVideoPath
                    )
                    val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(item.downloadedAtMillis))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CinemaBlackCard),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MetallicSilverBorder.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayOfflineMovie(resolvedMovie) }
                            .testTag("offline_item_${item.movieId}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(item.posterUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 56.dp, height = 80.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CinemaBlackCardElevated)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    color = MetallicSilver,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.category} • ${TransferFormatters.formatBytes(item.fileSizeBytes)}",
                                    color = NeonBluePrimary,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "Diunduh: $dateStr",
                                    color = MetallicSilverMuted,
                                    fontSize = 10.sp
                                )
                            }
                            IconButton(
                                onClick = { onPlayOfflineMovie(resolvedMovie) },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(NeonBluePrimary)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Putar Offline", tint = CinemaBlackBackground)
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = { onDeleteDownload(item.movieId) },
                                modifier = Modifier.testTag("delete_offline_${item.movieId}")
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus Offline", tint = AccentRed)
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(60.dp)) }
            }
        }
    }
}
