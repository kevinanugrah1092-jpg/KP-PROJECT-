package com.example.ui.screens

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppNotification
import com.example.model.NotificationPreferences
import com.example.model.NotificationType
import com.example.ui.theme.*
import com.example.util.AppNotificationHelper
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun NotificationsScreen(
    notifications: List<AppNotification>,
    preferences: NotificationPreferences,
    onUpdatePreferences: (NotificationPreferences) -> Unit,
    onBackClick: () -> Unit,
    onNotificationClick: (AppNotification) -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(AppNotificationHelper.hasNotificationPermission(context)) }
    var showPreferencesCard by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        val msg = if (granted) {
            "Notifikasi perangkat aktif!"
        } else {
            "Izin notifikasi ditolak. Anda tetap bisa membaca notifikasi di halaman ini."
        }
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.testTag("notifications_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = MetallicSilver)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = "Notifikasi",
                        color = MetallicSilver,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Rilis film baru, balasan komentar & chat",
                        color = NeonBluePrimary,
                        fontSize = 11.sp
                    )
                }
            }

            IconButton(
                onClick = { showPreferencesCard = !showPreferencesCard },
                modifier = Modifier.testTag("btn_toggle_notification_prefs")
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Pengaturan Notifikasi",
                    tint = if (showPreferencesCard) NeonBluePrimary else MetallicSilver
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (showPreferencesCard) {
            Surface(
                color = CinemaBlackCard,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Preferensi Notifikasi", color = MetallicSilver, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    NotificationPrefSwitchRow(
                        label = "Film Baru Dipublikasikan",
                        checked = preferences.enableNewMovie,
                        onCheckedChange = { onUpdatePreferences(preferences.copy(enableNewMovie = it)) }
                    )
                    NotificationPrefSwitchRow(
                        label = "Balasan Komentar ADMIN KP PROJECT",
                        checked = preferences.enableCommentReply,
                        onCheckedChange = { onUpdatePreferences(preferences.copy(enableCommentReply = it)) }
                    )
                    NotificationPrefSwitchRow(
                        label = "Pesan Chat Bantuan",
                        checked = preferences.enableChatMessage,
                        onCheckedChange = { onUpdatePreferences(preferences.copy(enableChatMessage = it)) }
                    )
                    NotificationPrefSwitchRow(
                        label = "Status Upload / Download Offline",
                        checked = preferences.enableTransferStatus,
                        onCheckedChange = { onUpdatePreferences(preferences.copy(enableTransferStatus = it)) }
                    )
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission) {
            Surface(
                color = NeonBluePrimary.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, NeonBluePrimary),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Izin Notifikasi (Opsional)", color = NeonBluePrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Digunakan untuk memberi tahu film baru, balasan komentar/chat, serta progres upload & download di latar belakang.",
                            color = MetallicSilverMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Izinkan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        if (notifications.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(Icons.Default.NotificationsNone, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(54.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Belum Ada Notifikasi", color = MetallicSilver, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Anda akan menerima pemberitahuan real-time saat ada film baru atau balasan dari ADMIN KP PROJECT.",
                        color = MetallicSilverMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(notifications, key = { it.id }) { notif ->
                    val icon = when (notif.type) {
                        NotificationType.COMMENT_REPLY -> Icons.Default.Forum
                        NotificationType.CHAT_MESSAGE -> Icons.Default.SupportAgent
                        else -> Icons.Default.Movie
                    }
                    val dateText = remember(notif.createdAt) {
                        val date = notif.createdAt?.toDate()
                        if (date != null) SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(date) else "Baru saja"
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CinemaBlackCard),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MetallicSilverBorder.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNotificationClick(notif) }
                            .testTag("notif_item_${notif.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(NeonBluePrimary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = notif.title,
                                        color = MetallicSilver,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(dateText, color = MetallicSilverMuted, fontSize = 10.sp)
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = notif.message,
                                    color = MetallicSilverMuted,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(60.dp)) }
            }
        }
    }
}

@Composable
private fun NotificationPrefSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MetallicSilverMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CinemaBlackBackground,
                checkedTrackColor = NeonBluePrimary
            )
        )
    }
}
