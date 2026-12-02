package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.Movie
import com.example.model.MovieCategories
import com.example.model.MovieOrientation
import com.example.model.TransferFormatters
import com.example.model.VideoInspectionResult
import com.example.model.VideoQualityOption
import com.example.ui.theme.*
import com.example.util.AppNotificationHelper
import com.example.util.CloudStorageUploader
import com.example.util.VideoMediaInspector
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceVideoUploadDialog(
    onDismiss: () -> Unit,
    onEnqueueBackgroundUpload: (
        title: String,
        description: String,
        category: String,
        year: Int,
        director: String,
        orientation: String,
        videoUri: Uri,
        videoFileName: String,
        videoFileSizeBytes: Long,
        posterUri: Uri?,
        trailerUri: Uri?,
        qualityOption: VideoQualityOption
    ) -> Result<*>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(MovieCategories.ACTION) }
    var yearStr by remember { mutableStateOf("2025") }
    var director by remember { mutableStateOf("ADMIN KP PROJECT") }
    var expandedCat by remember { mutableStateOf(false) }

    var selectedOrientation by remember { mutableStateOf(MovieOrientation.LANDSCAPE) }
    var selectedQuality by remember { mutableStateOf(VideoQualityOption.ORIGINAL) }

    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var inspectionResult by remember { mutableStateOf<VideoInspectionResult?>(null) }
    var isInspectingVideo by remember { mutableStateOf(false) }

    var selectedTrailerUri by remember { mutableStateOf<Uri?>(null) }
    var selectedTrailerName by remember { mutableStateOf("") }

    var selectedPosterUri by remember { mutableStateOf<Uri?>(null) }
    var hasNotifPermission by remember { mutableStateOf(AppNotificationHelper.hasNotificationPermission(context)) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedVideoUri = uri
            isInspectingVideo = true
            scope.launch {
                val info = VideoMediaInspector.inspectVideo(context, uri)
                inspectionResult = info
                selectedOrientation = info.detectedOrientation
                if (title.isBlank() && info.fileName.isNotBlank()) {
                    title = info.fileName.substringBeforeLast(".")
                        .replace("_", " ")
                        .replace("-", " ")
                        .capitalizeWords()
                }
                isInspectingVideo = false
            }
        }
    }

    val trailerPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedTrailerUri = uri
            selectedTrailerName = CloudStorageUploader.getFileNameAndSize(context, uri).first
        }
    }

    val posterPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedPosterUri = uri
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaBlackCardElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Upload Film ke Firebase Storage", color = MetallicSilver, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text("1. Pilih Video Utama *", color = MetallicSilver, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    if (selectedVideoUri == null) {
                        OutlinedButton(
                            onClick = { videoPickerLauncher.launch(arrayOf("video/*", "video/mp4", "video/x-matroska", "video/quicktime")) },
                            border = BorderStroke(1.5.dp, NeonBluePrimary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonBluePrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("btn_pick_video_file")
                        ) {
                            Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Pilih File Video dari HP", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    } else {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CinemaBlackCard),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = inspectionResult?.fileName ?: "Video terpilih",
                                            color = MetallicSilver,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val info = inspectionResult
                                        if (info != null) {
                                            Text(
                                                text = "${TransferFormatters.formatBytes(info.fileSizeBytes)} • ${info.width}x${info.height} • ${info.formattedDuration.ifBlank { "Video" }}",
                                                color = NeonBluePrimary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    TextButton(onClick = { videoPickerLauncher.launch(arrayOf("video/*")) }) {
                                        Text("Ganti", color = NeonBluePrimary, fontSize = 11.sp)
                                    }
                                }

                                if (isInspectingVideo) {
                                    LinearProgressIndicator(color = NeonBluePrimary, modifier = Modifier.fillMaxWidth())
                                    Text("Memeriksa container MP4, codec H.264 & audio AAC...", color = MetallicSilverMuted, fontSize = 10.sp)
                                } else {
                                    inspectionResult?.let { info ->
                                        Surface(
                                            color = if (info.isStreamingCompatible) AccentGreen.copy(alpha = 0.14f) else AccentGold.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = info.compatibilitySummary,
                                                color = if (info.isStreamingCompatible) AccentGreen else AccentGold,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        info.sizeRecommendation?.let { advice ->
                                            Text(
                                                text = advice,
                                                color = AccentGold,
                                                fontSize = 10.sp,
                                                lineHeight = 14.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Text("2. Pilihan Kualitas & Ukuran Upload", color = MetallicSilver, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VideoQualityOption.entries.forEach { opt ->
                            val isSel = selectedQuality == opt
                            Surface(
                                color = if (isSel) NeonBluePrimary.copy(alpha = 0.14f) else CinemaBlackCard,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (isSel) NeonBluePrimary else MetallicSilverBorder.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth().clickable { selectedQuality = opt }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = isSel,
                                        onClick = { selectedQuality = opt },
                                        colors = RadioButtonDefaults.colors(selectedColor = NeonBluePrimary)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        Text(opt.label, color = MetallicSilver, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text(opt.description, color = MetallicSilverMuted, fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Text("3. Trailer Video (Opsional)", color = MetallicSilver, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { trailerPickerLauncher.launch(arrayOf("video/*", "video/mp4")) },
                        border = BorderStroke(1.dp, MetallicSilverBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MetallicSilver),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("btn_pick_trailer_file")
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedTrailerName.isBlank()) "Pilih File Trailer (Opsional)" else selectedTrailerName,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                item {
                    Text("4. Format Orientasi Video *", color = MetallicSilver, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val isLand = selectedOrientation == MovieOrientation.LANDSCAPE
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isLand) NeonBluePrimary else CinemaBlackCard)
                                .border(1.dp, if (isLand) NeonBluePrimary else MetallicSilverBorder, RoundedCornerShape(8.dp))
                                .clickable { selectedOrientation = MovieOrientation.LANDSCAPE }
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Lanskap (16:9)", color = if (isLand) CinemaBlackBackground else MetallicSilver, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        val isPort = selectedOrientation == MovieOrientation.PORTRAIT
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isPort) NeonBluePrimary else CinemaBlackCard)
                                .border(1.dp, if (isPort) NeonBluePrimary else MetallicSilverBorder, RoundedCornerShape(8.dp))
                                .clickable { selectedOrientation = MovieOrientation.PORTRAIT }
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Potret (9:16)", color = if (isPort) CinemaBlackBackground else MetallicSilver, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                item {
                    Text("5. Poster Film dari Galeri", color = MetallicSilver, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 56.dp, height = 80.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(CinemaBlackCard)
                                .border(1.dp, MetallicSilverBorder, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selectedPosterUri != null) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context).data(selectedPosterUri).crossfade(true).build(),
                                    contentDescription = "Preview Poster",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Default.Image, contentDescription = null, tint = MetallicSilverMuted)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        OutlinedButton(
                            onClick = { posterPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MetallicSilverBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MetallicSilver),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (selectedPosterUri == null) "Pilih Poster" else "Ganti Poster", fontSize = 12.sp)
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Judul Film *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("upload_title_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MetallicSilver,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = NeonBluePrimary
                        )
                    )
                }

                item {
                    ExposedDropdownMenuBox(
                        expanded = expandedCat,
                        onExpandedChange = { expandedCat = !expandedCat }
                    ) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Kategori Film *") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCat) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = MetallicSilver,
                                unfocusedTextColor = MetallicSilver,
                                focusedBorderColor = NeonBluePrimary
                            )
                        )
                        ExposedDropdownMenu(
                            expanded = expandedCat,
                            onDismissRequest = { expandedCat = false },
                            modifier = Modifier.background(CinemaBlackCardElevated)
                        ) {
                            MovieCategories.list.filter { it != MovieCategories.ALL }.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat, color = MetallicSilver) },
                                    onClick = {
                                        category = cat
                                        expandedCat = false
                                    }
                                )
                            }
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = yearStr,
                            onValueChange = { yearStr = it },
                            label = { Text("Tahun") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = MetallicSilver,
                                unfocusedTextColor = MetallicSilver,
                                focusedBorderColor = NeonBluePrimary
                            )
                        )
                        OutlinedTextField(
                            value = director,
                            onValueChange = { director = it },
                            label = { Text("Sutradara") },
                            singleLine = true,
                            modifier = Modifier.weight(1.5f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = MetallicSilver,
                                unfocusedTextColor = MetallicSilver,
                                focusedBorderColor = NeonBluePrimary
                            )
                        )
                    }
                }

                item {
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Sinopsis Film") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("upload_desc_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MetallicSilver,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = NeonBluePrimary
                        )
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                    item {
                        Surface(
                            color = NeonBluePrimary.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Izinkan notifikasi agar progres upload tetap tampil saat pindah aplikasi.",
                                    color = MetallicSilverMuted,
                                    fontSize = 10.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                    Text("Izinkan", color = NeonBluePrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val videoUri = selectedVideoUri
                    if (videoUri == null || title.isBlank()) {
                        Toast.makeText(context, "Video dan judul wajib diisi", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val info = inspectionResult
                    val res = onEnqueueBackgroundUpload(
                        title.trim(),
                        description.ifBlank { "Film resmi diunggah oleh ADMIN KP PROJECT." },
                        category,
                        yearStr.toIntOrNull() ?: 2025,
                        director.ifBlank { "ADMIN KP PROJECT" },
                        selectedOrientation,
                        videoUri,
                        info?.fileName ?: "movie.mp4",
                        info?.fileSizeBytes ?: 0L,
                        selectedPosterUri,
                        selectedTrailerUri,
                        selectedQuality
                    )
                    res.onSuccess {
                        Toast.makeText(
                            context,
                            "Upload berjalan di latar belakang! Anda dapat memantau progres di Dashboard atau berpindah aplikasi.",
                            Toast.LENGTH_LONG
                        ).show()
                        onDismiss()
                    }.onFailure { err ->
                        Toast.makeText(context, err.localizedMessage ?: "Gagal memulai upload.", Toast.LENGTH_LONG).show()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground),
                enabled = selectedVideoUri != null && title.isNotBlank() && !isInspectingVideo,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_submit_upload_film")
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Mulai Upload Resumable", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tutup", color = MetallicSilverMuted) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditMovieDialog(
    movie: Movie,
    onDismiss: () -> Unit,
    onConfirm: (Movie) -> Unit
) {
    var title by remember { mutableStateOf(movie.title) }
    var description by remember { mutableStateOf(movie.description) }
    var category by remember { mutableStateOf(movie.category) }
    var yearStr by remember { mutableStateOf(movie.year.toString()) }
    var director by remember { mutableStateOf(movie.director) }
    var orientation by remember { mutableStateOf(movie.orientation) }
    var expandedCat by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaBlackCardElevated,
        title = { Text("Edit Informasi Film (Tanpa Re-upload)", color = MetallicSilver, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Judul Film") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MetallicSilver,
                        unfocusedTextColor = MetallicSilver,
                        focusedBorderColor = NeonBluePrimary
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isL = orientation == MovieOrientation.LANDSCAPE
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isL) NeonBluePrimary else CinemaBlackCard)
                            .clickable { orientation = MovieOrientation.LANDSCAPE }
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Lanskap 16:9", color = if (isL) CinemaBlackBackground else MetallicSilver, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    val isP = orientation == MovieOrientation.PORTRAIT
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isP) NeonBluePrimary else CinemaBlackCard)
                            .clickable { orientation = MovieOrientation.PORTRAIT }
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Potret 9:16", color = if (isP) CinemaBlackBackground else MetallicSilver, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
                ExposedDropdownMenuBox(expanded = expandedCat, onExpandedChange = { expandedCat = !expandedCat }) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Kategori") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCat) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MetallicSilver,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = NeonBluePrimary
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = expandedCat,
                        onDismissRequest = { expandedCat = false },
                        modifier = Modifier.background(CinemaBlackCardElevated)
                    ) {
                        MovieCategories.list.filter { it != MovieCategories.ALL }.forEach { cat ->
                            DropdownMenuItem(text = { Text(cat, color = MetallicSilver) }, onClick = { category = cat; expandedCat = false })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = yearStr,
                        onValueChange = { yearStr = it },
                        label = { Text("Tahun") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MetallicSilver,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = NeonBluePrimary
                        )
                    )
                    OutlinedTextField(
                        value = director,
                        onValueChange = { director = it },
                        label = { Text("Sutradara") },
                        singleLine = true,
                        modifier = Modifier.weight(1.5f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MetallicSilver,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = NeonBluePrimary
                        )
                    )
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Sinopsis") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MetallicSilver,
                        unfocusedTextColor = MetallicSilver,
                        focusedBorderColor = NeonBluePrimary
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val yr = yearStr.toIntOrNull() ?: movie.year
                    onConfirm(
                        movie.copy(
                            title = title,
                            description = description,
                            category = category,
                            year = yr,
                            director = director.ifBlank { "ADMIN KP PROJECT" },
                            orientation = orientation
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground)
            ) {
                Text("Simpan Perubahan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = MetallicSilverMuted) }
        }
    )
}

private fun String.capitalizeWords(): String =
    split(" ").joinToString(" ") { w ->
        w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
