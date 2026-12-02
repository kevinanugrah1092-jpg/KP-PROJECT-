package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AdminApkDistributionInfo
import com.example.model.TransferFormatters
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdminApkDistributionCard(
    apkDistributionInfo: AdminApkDistributionInfo?,
    apkGenerationProgress: Int?,
    onGenerateApkLink: suspend () -> Result<AdminApkDistributionInfo>,
    onRefreshApkLink: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val isGenerating = apkGenerationProgress != null

    LaunchedEffect(Unit) {
        onRefreshApkLink()
    }

    Surface(
        color = CinemaBlackCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdateAlt,
                        contentDescription = "Distribusi APK Admin",
                        tint = NeonBluePrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Distribusi APK (Khusus Admin)",
                        color = MetallicSilver,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                IconButton(
                    onClick = onRefreshApkLink,
                    enabled = !isGenerating,
                    modifier = Modifier.testTag("btn_refresh_apk_distribution")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Segarkan Link APK", tint = NeonBluePrimary)
                }
            }

            Text(
                text = "Buat link download HTTPS resmi dari APK KP PROJECT MOVIE saat ini di Firebase Cloud Storage. Hanya akun ADMIN KP PROJECT yang dapat mengakses dan membagikan link ini.",
                color = MetallicSilverMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )

            if (isGenerating) {
                val pct = apkGenerationProgress ?: 0
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    color = NeonBluePrimary,
                    trackColor = CinemaBlackCardElevated,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                )
                Text(
                    text = "Mengunggah APK ke Firebase Cloud Storage... $pct%",
                    color = NeonBluePrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (apkDistributionInfo != null && apkDistributionInfo.downloadUrl.isNotBlank()) {
                val updatedLabel = remember(apkDistributionInfo.updatedAtMillis) {
                    if (apkDistributionInfo.updatedAtMillis > 0L) {
                        SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault())
                            .format(Date(apkDistributionInfo.updatedAtMillis))
                    } else {
                        "Terbaru"
                    }
                }
                Surface(
                    color = CinemaBlackCardElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Versi ${apkDistributionInfo.versionName} (Build ${apkDistributionInfo.versionCode})",
                                color = MetallicSilver,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = TransferFormatters.formatBytes(apkDistributionInfo.fileSizeBytes),
                                color = AccentGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (apkDistributionInfo.sha256.isNotBlank()) {
                            Text(
                                text = "SHA-256: ${apkDistributionInfo.sha256.take(20)}...",
                                color = MetallicSilverMuted,
                                fontSize = 10.sp
                            )
                        }
                        Text(
                            text = "Diperbarui: $updatedLabel oleh ${apkDistributionInfo.generatedByName}",
                            color = MetallicSilverMuted,
                            fontSize = 10.sp
                        )
                        SelectionContainer {
                            Text(
                                text = apkDistributionInfo.downloadUrl,
                                color = NeonBluePrimary,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("apk_distribution_url_text")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText("KP Project Movie APK Link", apkDistributionInfo.downloadUrl)
                                    )
                                    Toast.makeText(context, "Link download APK disalin ke clipboard.", Toast.LENGTH_SHORT).show()
                                },
                                border = BorderStroke(1.dp, NeonBluePrimary),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonBluePrimary),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).testTag("btn_copy_apk_link")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Salin Link", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "KP PROJECT MOVIE v${apkDistributionInfo.versionName} APK")
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Download APK KP PROJECT MOVIE v${apkDistributionInfo.versionName} (Build ${apkDistributionInfo.versionCode}):\n${apkDistributionInfo.downloadUrl}"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Bagikan Link APK"))
                                },
                                border = BorderStroke(1.dp, MetallicSilverBorder),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MetallicSilver),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).testTag("btn_share_apk_link")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Bagikan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage!!,
                    color = AccentRed,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            Button(
                onClick = {
                    errorMessage = null
                    scope.launch {
                        onGenerateApkLink().onSuccess {
                            Toast.makeText(context, "Link download APK aman berhasil dibuat!", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            errorMessage = err.localizedMessage ?: "Gagal membuat link APK."
                        }
                    }
                },
                enabled = !isGenerating,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NeonBluePrimary,
                    contentColor = CinemaBlackBackground
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_generate_apk_link")
            ) {
                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (apkDistributionInfo == null) "Buat Link Download APK" else "Perbarui Link Download APK",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp
                )
            }
        }
    }
}
