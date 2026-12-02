package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.SupportMessage
import com.example.ui.theme.*
import com.example.util.CloudStorageUploader
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun SupportChatScreen(
    threadTitle: String,
    isAdminViewer: Boolean,
    messages: List<SupportMessage>,
    onMarkRead: () -> Unit,
    onSendMessage: suspend (text: String, screenshotUrl: String) -> Result<Unit>,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var messageText by remember { mutableStateOf("") }
    var selectedScreenshotUri by remember { mutableStateOf<Uri?>(null) }
    var isSending by remember { mutableStateOf(false) }

    val screenshotPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) selectedScreenshotUri = uri
    }

    LaunchedEffect(messages.size) {
        onMarkRead()
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground)
    ) {
        Surface(
            color = CinemaBlackSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.testTag("support_chat_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = MetallicSilver)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(NeonBluePrimary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.SupportAgent, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = threadTitle,
                        color = MetallicSilver,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isAdminViewer) "Balas sebagai ADMIN KP PROJECT" else "Terhubung langsung ke ADMIN KP PROJECT",
                        color = NeonBluePrimary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        if (messages.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Chat, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(50.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Mulai Percakapan", color = MetallicSilver, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isAdminViewer) {
                            "Belum ada pesan pada percakapan ini."
                        } else {
                            "Kirim keluhan, permintaan film, atau screenshot kendala langsung kepada ADMIN KP PROJECT."
                        },
                        color = MetallicSilverMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    val isMine = (isAdminViewer && msg.isFromAdmin) || (!isAdminViewer && !msg.isFromAdmin)
                    ChatMessageBubble(msg = msg, isMine = isMine)
                }
            }
        }

        if (selectedScreenshotUri != null) {
            Surface(
                color = CinemaBlackCardElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, NeonBluePrimary),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = selectedScreenshotUri,
                            contentDescription = "Lampiran Screenshot",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Screenshot siap dikirim", color = NeonBluePrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(onClick = { selectedScreenshotUri = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Hapus Lampiran", tint = AccentRed)
                    }
                }
            }
        }

        Surface(
            color = CinemaBlackSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    enabled = !isSending,
                    onClick = {
                        screenshotPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.size(44.dp).testTag("chat_attach_screenshot_button")
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Lampirkan Screenshot", tint = NeonBluePrimary)
                }

                OutlinedTextField(
                    value = messageText,
                    onValueChange = { messageText = it },
                    placeholder = { Text("Tulis pesan...", fontSize = 13.sp) },
                    maxLines = 4,
                    enabled = !isSending,
                    modifier = Modifier.weight(1f).testTag("chat_message_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MetallicSilver,
                        unfocusedTextColor = MetallicSilver,
                        focusedBorderColor = NeonBluePrimary
                    )
                )

                IconButton(
                    enabled = !isSending && (messageText.isNotBlank() || selectedScreenshotUri != null),
                    onClick = {
                        val txt = messageText.trim()
                        val shot = selectedScreenshotUri
                        isSending = true
                        scope.launch {
                            var uploadedUrl = ""
                            if (shot != null) {
                                val upRes = CloudStorageUploader.uploadImage(context, shot, folder = "support_screenshots")
                                upRes.onSuccess { uploadedUrl = it }.onFailure { err ->
                                    Toast.makeText(context, "Gagal mengunggah screenshot: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
                                    isSending = false
                                    return@launch
                                }
                            }
                            onSendMessage(txt, uploadedUrl).onSuccess {
                                messageText = ""
                                selectedScreenshotUri = null
                            }
                            isSending = false
                        }
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (messageText.isNotBlank() || selectedScreenshotUri != null) NeonBluePrimary
                            else CinemaBlackCardElevated
                        )
                        .testTag("chat_send_button")
                ) {
                    if (isSending) {
                        CircularProgressIndicator(color = CinemaBlackBackground, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Kirim Pesan",
                            tint = if (messageText.isNotBlank() || selectedScreenshotUri != null) CinemaBlackBackground else MetallicSilverMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(msg: SupportMessage, isMine: Boolean) {
    val timeText = remember(msg.createdAt) {
        val date = msg.createdAt?.toDate()
        if (date != null) SimpleDateFormat("HH:mm", Locale.getDefault()).format(date) else "..."
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = if (isMine) NeonBluePrimary.copy(alpha = 0.16f) else CinemaBlackCardElevated,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
                1.dp,
                if (msg.isFromAdmin) NeonBluePrimary.copy(alpha = 0.65f) else MetallicSilverBorder.copy(alpha = 0.35f)
            ),
            modifier = Modifier.widthIn(max = 290.dp)
        ) {
            Column(modifier = Modifier.padding(11.dp)) {
                Text(
                    text = if (msg.isFromAdmin) "ADMIN KP PROJECT" else msg.senderName,
                    color = if (msg.isFromAdmin) NeonBluePrimary else AccentGold,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (msg.screenshotUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(msg.screenshotUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = "Screenshot Pendukung",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
                if (msg.text.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = msg.text, color = MetallicSilver, fontSize = 13.sp, lineHeight = 18.sp)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(timeText, color = MetallicSilverMuted, fontSize = 9.sp)
                    if (isMine) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (msg.readByRecipient) Icons.Default.DoneAll else Icons.Default.Check,
                            contentDescription = if (msg.readByRecipient) "Dibaca" else "Terkirim",
                            tint = if (msg.readByRecipient) NeonBluePrimary else MetallicSilverMuted,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}
