package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.TransferFormatters
import com.example.model.UploadJobState
import com.example.model.UploadJobStatus
import com.example.ui.theme.*

@Composable
fun AdminUploadStatusCard(
    job: UploadJobState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDismissFinished: () -> Unit
) {
    if (job.jobId.isBlank() || job.status == UploadJobStatus.IDLE) return

    val statusColor = when (job.status) {
        UploadJobStatus.COMPLETED -> AccentGreen
        UploadJobStatus.FAILED, UploadJobStatus.CANCELLED -> AccentRed
        UploadJobStatus.PAUSED, UploadJobStatus.WAITING_NETWORK -> AccentGold
        else -> NeonBluePrimary
    }

    Surface(
        color = CinemaBlackCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_live_upload_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.title.ifBlank { job.fileName },
                        color = MetallicSilver,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = job.status.toDisplayLabel(),
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "${job.progressPercent}%",
                    color = statusColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            LinearProgressIndicator(
                progress = { job.progressPercent / 100f },
                color = statusColor,
                trackColor = CinemaBlackCardElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            val sizeLine = buildString {
                append(TransferFormatters.formatBytes(job.bytesTransferred))
                if (job.totalBytes > 0L) {
                    append(" / ")
                    append(TransferFormatters.formatBytes(job.totalBytes))
                }
                if (job.speedBytesPerSec > 0L && job.status == UploadJobStatus.UPLOADING) {
                    append(" • ")
                    append(TransferFormatters.formatSpeed(job.speedBytesPerSec))
                }
                if (job.etaSeconds > 0L && job.status == UploadJobStatus.UPLOADING) {
                    append(" • Sisa ~")
                    append(TransferFormatters.formatEta(job.etaSeconds))
                }
            }
            Text(
                text = sizeLine,
                color = MetallicSilverMuted,
                fontSize = 11.sp
            )

            if (!job.errorMessage.isNullOrBlank()) {
                Text(
                    text = job.errorMessage,
                    color = if (job.status == UploadJobStatus.WAITING_NETWORK) AccentGold else AccentRed,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    job.status.isActiveTransfer -> {
                        OutlinedButton(
                            onClick = onPause,
                            border = BorderStroke(1.dp, AccentGold),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentGold),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).testTag("btn_pause_upload")
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Jeda", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            border = BorderStroke(1.dp, AccentRed),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentRed),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).testTag("btn_cancel_upload")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Batalkan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    job.status.isResumable -> {
                        Button(
                            onClick = onResume,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).testTag("btn_resume_upload")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Lanjutkan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            border = BorderStroke(1.dp, AccentRed),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentRed),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f).testTag("btn_cancel_paused_upload")
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Batalkan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    else -> {
                        OutlinedButton(
                            onClick = onDismissFinished,
                            border = BorderStroke(1.dp, MetallicSilverBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MetallicSilver),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().testTag("btn_dismiss_upload_status")
                        ) {
                            Text("Tutup Status Upload", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
