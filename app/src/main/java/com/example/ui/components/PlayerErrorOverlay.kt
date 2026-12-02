package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.PlaybackErrorInfo
import com.example.ui.theme.*
import java.io.File

@Composable
fun PlayerErrorOverlay(
    playbackError: PlaybackErrorInfo,
    activeVideoUrl: String,
    localFilePath: String,
    backupVideoUrl: String,
    isCheckingBackup: Boolean,
    backupCheckError: String?,
    onRetryClick: () -> Unit,
    onUseLocalFileClick: (File) -> Unit,
    onUseBackupClick: () -> Unit,
    onBackClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground.copy(alpha = 0.95f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = CinemaBlackCardElevated),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, AccentRed.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player_error_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    color = AccentRed.copy(alpha = 0.15f),
                    shape = CircleShape,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Error",
                            tint = AccentRed,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Gagal Memutar Video",
                    color = MetallicSilver,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = playbackError.diagnosis,
                    color = MetallicSilverMuted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(6.dp))

                Surface(
                    color = CinemaBlackBackground,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(
                        text = "Kode Error: ${playbackError.errorCode}",
                        color = NeonBluePrimary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (!backupCheckError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = backupCheckError,
                        color = AccentRed,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onRetryClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonBluePrimary,
                        contentColor = CinemaBlackBackground
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Coba Putar Ulang", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(8.dp))

                val local = if (localFilePath.isNotBlank()) File(localFilePath) else null
                if (local != null && local.exists() && local.length() > 0L && !activeVideoUrl.contains(local.name)) {
                    Button(
                        onClick = { onUseLocalFileClick(local) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentGreen,
                            contentColor = CinemaBlackBackground
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Default.SdStorage, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Putar File Lokal di HP", fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                val trimmedBackup = backupVideoUrl.trim()
                if (trimmedBackup.startsWith("http", ignoreCase = true) && activeVideoUrl != trimmedBackup) {
                    OutlinedButton(
                        enabled = !isCheckingBackup,
                        onClick = onUseBackupClick,
                        border = BorderStroke(1.dp, NeonBluePrimary),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonBluePrimary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        if (isCheckingBackup) {
                            CircularProgressIndicator(
                                color = NeonBluePrimary,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Memeriksa Stream Cadangan...", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Gunakan Stream Cadangan (HD)", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                TextButton(
                    onClick = onBackClick,
                    modifier = Modifier.testTag("error_back_button")
                ) {
                    Text("Kembali ke Detail Film", color = MetallicSilverMuted)
                }
            }
        }
    }
}
