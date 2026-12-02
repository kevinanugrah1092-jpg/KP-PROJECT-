package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.UserSession
import com.example.ui.theme.*
import com.example.util.CloudStorageUploader
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    userSession: UserSession,
    totalMovies: Int,
    myListCount: Int,
    offlineCount: Int,
    notificationCount: Int,
    unreadSupportCount: Int,
    onUpdateProfile: suspend (newName: String, newPhotoUrl: String?) -> Result<Unit>,
    onNavigateToAdmin: () -> Unit,
    onNavigateToMyList: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToSupportChat: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Konfirmasi Keluar", color = MetallicSilver, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Apakah Anda yakin ingin keluar dari akun ${userSession.displayName}? Sesi login di perangkat ini akan diakhiri.",
                    color = MetallicSilverMuted,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        onLogout()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935))
                ) {
                    Text("Keluar", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("Batal", color = MetallicSilver) }
            },
            containerColor = CinemaBlackCardElevated,
            shape = RoundedCornerShape(16.dp)
        )
    }

    if (showEditProfileDialog) {
        var nameDraft by remember(userSession.displayName) { mutableStateOf(userSession.displayName) }
        var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
        var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
        var showCameraRationale by remember { mutableStateOf(false) }
        var isSaving by remember { mutableStateOf(false) }

        val photoPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri: Uri? ->
            if (uri != null) pickedPhotoUri = uri
        }

        val takePictureLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.TakePicture()
        ) { success ->
            if (success && pendingCameraUri != null) {
                pickedPhotoUri = pendingCameraUri
            }
        }

        val launchCameraCapture = {
            runCatching {
                val cameraDir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
                val photoFile = java.io.File(cameraDir, "avatar_${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
                pendingCameraUri = uri
                takePictureLauncher.launch(uri)
            }.onFailure {
                Toast.makeText(context, "Kamera tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
            }
        }

        val cameraPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                launchCameraCapture()
            } else {
                Toast.makeText(
                    context,
                    "Izin kamera ditolak. Anda tetap bisa memilih foto profil dari Galeri.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        if (showCameraRationale) {
            AlertDialog(
                onDismissRequest = { showCameraRationale = false },
                containerColor = CinemaBlackCardElevated,
                title = { Text("Izin Kamera (Opsional)", color = MetallicSilver, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = "Kamera hanya digunakan saat Anda memilih mengambil foto profil baru secara langsung.",
                        color = MetallicSilverMuted,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showCameraRationale = false
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground)
                    ) {
                        Text("Izinkan Kamera", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCameraRationale = false }) {
                        Text("Batal", color = MetallicSilverMuted)
                    }
                }
            )
        }

        AlertDialog(
            onDismissRequest = { if (!isSaving) showEditProfileDialog = false },
            containerColor = CinemaBlackCardElevated,
            title = { Text("Edit Profil Saya", color = MetallicSilver, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(CinemaBlackCard)
                            .border(2.dp, NeonBluePrimary, CircleShape)
                            .clickable(enabled = !isSaving) {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val preview: Any? = pickedPhotoUri ?: userSession.photoUrl.takeIf { it.isNotBlank() }
                        if (preview != null) {
                            AsyncImage(
                                model = preview,
                                contentDescription = "Foto Profil",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        } else {
                            Icon(Icons.Default.AddAPhoto, contentDescription = "Pilih Foto", tint = NeonBluePrimary, modifier = Modifier.size(28.dp))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = !isSaving,
                            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            border = BorderStroke(1.dp, NeonBluePrimary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonBluePrimary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Galeri", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            enabled = !isSaving,
                            onClick = {
                                val hasCam = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasCam) {
                                    launchCameraCapture()
                                } else {
                                    showCameraRationale = true
                                }
                            },
                            border = BorderStroke(1.dp, MetallicSilverBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MetallicSilver),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Kamera", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        label = { Text("Nama Tampilan") },
                        singleLine = true,
                        enabled = !isSaving && !userSession.isAdmin,
                        modifier = Modifier.fillMaxWidth().testTag("edit_profile_name_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MetallicSilver,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = NeonBluePrimary
                        )
                    )

                    Text(
                        text = "Email: ${userSession.email} (tidak dapat diubah)",
                        color = MetallicSilverMuted,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSaving && nameDraft.isNotBlank(),
                    onClick = {
                        val trimmedName = nameDraft.trim()
                        if (!userSession.isAdmin && com.example.data.AuthRepository.isReservedAdminName(trimmedName)) {
                            Toast.makeText(
                                context,
                                "Nama 'ADMIN KP PROJECT' hanya untuk identitas resmi administrator.",
                                Toast.LENGTH_LONG
                            ).show()
                            return@Button
                        }
                        isSaving = true
                        scope.launch {
                            var photoUrlResult: String? = null
                            if (pickedPhotoUri != null) {
                                val upRes = CloudStorageUploader.uploadImage(context, pickedPhotoUri!!, folder = "avatars")
                                if (upRes.isFailure) {
                                    Toast.makeText(context, "Gagal mengunggah foto profil: ${upRes.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                                    isSaving = false
                                    return@launch
                                }
                                photoUrlResult = upRes.getOrNull()
                            }
                            onUpdateProfile(trimmedName, photoUrlResult)
                                .onSuccess {
                                    Toast.makeText(context, "Profil diperbarui!", Toast.LENGTH_SHORT).show()
                                    showEditProfileDialog = false
                                }
                            isSaving = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground)
                ) {
                    Text(if (isSaving) "Menyimpan..." else "Simpan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                if (!isSaving) {
                    TextButton(onClick = { showEditProfileDialog = false }) { Text("Batal", color = MetallicSilverMuted) }
                }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(CinemaBlackBackground)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text(
                text = "Akun & Profil Saya",
                color = MetallicSilver,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Informasi akun dan pusat bantuan KP PROJECT MOVIE",
                color = MetallicSilverMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 18.dp)
            )

            Surface(
                color = CinemaBlackCard,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    1.5.dp,
                    if (userSession.isAdmin) NeonBluePrimary else MetallicSilverBorder.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(if (userSession.isAdmin) NeonBluePrimary.copy(alpha = 0.2f) else CinemaBlackSurface)
                            .border(2.dp, if (userSession.isAdmin) NeonBluePrimary else MetallicSilverMuted, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (userSession.photoUrl.isNotBlank() && !userSession.isAdmin) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(userSession.photoUrl).crossfade(true).build(),
                                contentDescription = userSession.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        } else if (userSession.isAdmin) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(42.dp))
                        } else {
                            Text(
                                text = userSession.displayName.take(1).uppercase(),
                                color = NeonBluePrimary,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = userSession.displayName,
                        color = MetallicSilver,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = userSession.email.ifBlank { "Akun Google" },
                        color = MetallicSilverMuted,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Bergabung ${userSession.joinedAt} • ${userSession.loginCount}x masuk",
                        color = MetallicSilverMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Surface(
                        color = if (userSession.isAdmin) NeonBluePrimary else Color(0xFF1B5E20),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (userSession.isAdmin) Icons.Default.Verified else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (userSession.isAdmin) CinemaBlackBackground else Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (userSession.isAdmin) "ADMIN KP PROJECT" else "PENGGUNA AKTIF",
                                color = if (userSession.isAdmin) CinemaBlackBackground else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    if (!userSession.isAdmin) {
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { showEditProfileDialog = true },
                            border = BorderStroke(1.dp, NeonBluePrimary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonBluePrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("btn_edit_profile")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Edit Nama & Foto Profil", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (userSession.isAdmin) {
                Surface(
                    color = NeonBluePrimary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.5.dp, NeonBluePrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToAdmin() }
                        .testTag("profile_btn_open_admin")
                ) {
                    Row(modifier = Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = NeonBluePrimary, shape = CircleShape, modifier = Modifier.size(46.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, tint = CinemaBlackBackground, modifier = Modifier.size(24.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Buka Dashboard ADMIN KP PROJECT", color = NeonBluePrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("Upload film, statistik, komentar & chat penonton", color = MetallicSilverMuted, fontSize = 11.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = NeonBluePrimary)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileStatCard(
                    title = "Katalog Film",
                    value = "$totalMovies Judul",
                    icon = Icons.Default.Movie,
                    modifier = Modifier.weight(1f)
                )
                ProfileStatCard(
                    title = "Unduhan Offline",
                    value = "$offlineCount Film",
                    icon = Icons.Default.DownloadDone,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateToDownloads
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                color = CinemaBlackCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MetallicSilverBorder.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Layanan & Fitur Akun",
                        color = MetallicSilver,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    if (!userSession.isAdmin) {
                        ProfileOptionRow(
                            icon = Icons.Default.SupportAgent,
                            title = "Chat ADMIN KP PROJECT (Pusat Bantuan)",
                            subtitle = if (unreadSupportCount > 0) "$unreadSupportCount pesan baru dari admin" else "Hubungi admin atau kirim screenshot kendala",
                            onClick = onNavigateToSupportChat
                        )
                        HorizontalDivider(color = MetallicSilverBorder.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 10.dp))
                    }

                    ProfileOptionRow(
                        icon = Icons.Default.Notifications,
                        title = "Notifikasi & Pemberitahuan",
                        subtitle = "$notificationCount pembaruan real-time",
                        onClick = onNavigateToNotifications
                    )
                    HorizontalDivider(color = MetallicSilverBorder.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 10.dp))

                    ProfileOptionRow(
                        icon = Icons.Default.DownloadForOffline,
                        title = "Film Tersimpan Offline",
                        subtitle = "$offlineCount video siap ditonton tanpa kuota",
                        onClick = onNavigateToDownloads
                    )
                    HorizontalDivider(color = MetallicSilverBorder.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 10.dp))

                    ProfileOptionRow(
                        icon = Icons.Default.Bookmark,
                        title = "Daftar Tontonan Favorit",
                        subtitle = "Lihat $myListCount film yang Anda simpan",
                        onClick = onNavigateToMyList
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { showLogoutDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A1517)),
                border = BorderStroke(1.dp, Color(0xFFE53935)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_logout")
            ) {
                Icon(Icons.Default.Logout, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Keluar dari Akun (Logout)", color = Color(0xFFFFCDD2), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun ProfileStatCard(
    title: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Surface(
        color = CinemaBlackCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MetallicSilverBorder.copy(alpha = 0.3f)),
        modifier = modifier.clickable(enabled = onClick != null) { onClick?.invoke() }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(icon, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(8.dp))
            Text(value, color = MetallicSilver, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(title, color = MetallicSilverMuted, fontSize = 11.sp)
        }
    }
}

@Composable
fun ProfileOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MetallicSilver, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MetallicSilverMuted, fontSize = 11.sp)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MetallicSilverMuted, modifier = Modifier.size(18.dp))
    }
}
