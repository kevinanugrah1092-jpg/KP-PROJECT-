package com.example.ui.screens

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AdminCredentialStatus
import com.example.data.PasswordVerificationMethod
import com.example.data.findActivity
import com.example.model.AdminApkDistributionInfo
import com.example.ui.components.AdminApkDistributionCard
import com.example.ui.theme.*
import com.example.ui.viewmodel.AdminState
import kotlinx.coroutines.launch

@Composable
fun AdminAccountSettingsSection(
    adminState: AdminState,
    credentialStatus: AdminCredentialStatus,
    apkDistributionInfo: AdminApkDistributionInfo?,
    apkGenerationProgress: Int?,
    onRefreshCredentialStatus: () -> Unit,
    onCreateInitialPassword: suspend (activity: Activity?, newPassword: String, confirmPassword: String) -> Result<AdminCredentialStatus>,
    onChangeAdminPassword: suspend (activity: Activity?, verificationMethod: PasswordVerificationMethod, currentPassword: String, newPassword: String, confirmPassword: String) -> Result<AdminCredentialStatus>,
    onGenerateApkLink: suspend () -> Result<AdminApkDistributionInfo>,
    onRefreshApkLink: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var verificationMethod by remember { mutableStateOf(PasswordVerificationMethod.CURRENT_PASSWORD) }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    var showCurrentPassword by remember { mutableStateOf(false) }
    var showNewPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }

    var isSubmitting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }
    var showLogoutConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshCredentialStatus()
    }

    DisposableEffect(Unit) {
        onDispose {
            currentPassword = ""
            newPassword = ""
            confirmPassword = ""
        }
    }

    if (showLogoutConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirmDialog = false },
            containerColor = CinemaBlackCardElevated,
            title = {
                Text("Keluar dari Sesi Admin?", color = MetallicSilver, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = "Anda akan keluar dari akun ADMIN KP PROJECT di perangkat ini.",
                    color = MetallicSilverMuted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirmDialog = false
                        onLogout()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White)
                ) {
                    Text("Keluar", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirmDialog = false }) {
                    Text("Batal", color = MetallicSilver)
                }
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Admin Identity & Linked Provider Status Card
        Surface(
            color = CinemaBlackCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = "ADMIN KP PROJECT",
                            tint = NeonBluePrimary,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "ADMIN KP PROJECT",
                                color = MetallicSilver,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = adminState.adminEmail,
                                color = NeonBluePrimary,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "Pengaturan Akun Khusus Administrator",
                                color = MetallicSilverMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = onRefreshCredentialStatus,
                        enabled = !credentialStatus.isChecking && !isSubmitting,
                        modifier = Modifier.testTag("refresh_admin_credential_status")
                    ) {
                        if (credentialStatus.isChecking) {
                            CircularProgressIndicator(
                                color = NeonBluePrimary,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Muat ulang status akun",
                                tint = NeonBluePrimary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProviderStatusPill(
                        label = if (credentialStatus.hasGoogleProvider) "Google: Aktif" else "Google: Terhubung",
                        isActive = true,
                        modifier = Modifier.weight(1f)
                    )
                    ProviderStatusPill(
                        label = if (credentialStatus.hasPasswordProvider) "Password: Aktif" else "Password: Belum Ada",
                        isActive = credentialStatus.hasPasswordProvider,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Password Setup or Change Card
        Surface(
            color = CinemaBlackCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MetallicSilverBorder.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isFirstTimeSetup = !credentialStatus.hasPasswordProvider

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isFirstTimeSetup) Icons.Default.AddModerator else Icons.Default.LockReset,
                        contentDescription = null,
                        tint = NeonBluePrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isFirstTimeSetup) "Buat Password Firebase Pertama" else "Ganti Password",
                        color = MetallicSilver,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Text(
                    text = if (isFirstTimeSetup) {
                        "Akun ADMIN KP PROJECT saat ini masuk menggunakan Google Sign-In. Verifikasi ulang akun Google Anda untuk menautkan password Firebase pertama tanpa mengubah hak akses Admin."
                    } else {
                        "Password diverifikasi langsung oleh Firebase Authentication (tidak disimpan di Firestore maupun kode). Login Google dan status ADMIN KP PROJECT tetap aktif."
                    },
                    color = MetallicSilverMuted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )

                if (!isFirstTimeSetup) {
                    Text(
                        text = "Metode Verifikasi Identitas Admin:",
                        color = MetallicSilver,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = verificationMethod == PasswordVerificationMethod.CURRENT_PASSWORD,
                            onClick = {
                                verificationMethod = PasswordVerificationMethod.CURRENT_PASSWORD
                                statusMessage = null
                            },
                            label = { Text("Password Saat Ini", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonBluePrimary,
                                selectedLabelColor = CinemaBlackBackground,
                                containerColor = CinemaBlackCardElevated,
                                labelColor = MetallicSilver
                            ),
                            modifier = Modifier.weight(1f).testTag("verify_method_current_password")
                        )
                        FilterChip(
                            selected = verificationMethod == PasswordVerificationMethod.GOOGLE_REAUTH,
                            onClick = {
                                verificationMethod = PasswordVerificationMethod.GOOGLE_REAUTH
                                currentPassword = ""
                                statusMessage = null
                            },
                            label = { Text("Verifikasi Google", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonBluePrimary,
                                selectedLabelColor = CinemaBlackBackground,
                                containerColor = CinemaBlackCardElevated,
                                labelColor = MetallicSilver
                            ),
                            modifier = Modifier.weight(1f).testTag("verify_method_google")
                        )
                    }

                    if (verificationMethod == PasswordVerificationMethod.CURRENT_PASSWORD) {
                        PasswordOutlinedField(
                            value = currentPassword,
                            onValueChange = {
                                currentPassword = it
                                statusMessage = null
                            },
                            label = "Password saat ini",
                            showPassword = showCurrentPassword,
                            onToggleVisibility = { showCurrentPassword = !showCurrentPassword },
                            enabled = !isSubmitting,
                            testTag = "admin_current_password_input"
                        )
                    } else {
                        Surface(
                            color = NeonBluePrimary.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Saat tombol ditekan, Google Sign-In akan memverifikasi akun ADMIN KP PROJECT sebelum memperbarui password.",
                                    color = MetallicSilver,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }

                PasswordOutlinedField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        statusMessage = null
                    },
                    label = "Password baru",
                    supportingText = "Minimal 8 karakter, kombinasi huruf dan angka (tanpa spasi)",
                    showPassword = showNewPassword,
                    onToggleVisibility = { showNewPassword = !showNewPassword },
                    enabled = !isSubmitting,
                    testTag = "admin_new_password_input"
                )

                PasswordOutlinedField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        statusMessage = null
                    },
                    label = "Konfirmasi password baru",
                    showPassword = showConfirmPassword,
                    onToggleVisibility = { showConfirmPassword = !showConfirmPassword },
                    enabled = !isSubmitting,
                    testTag = "admin_confirm_password_input"
                )

                if (!statusMessage.isNullOrBlank()) {
                    Surface(
                        color = if (isErrorStatus) AccentRed.copy(alpha = 0.14f) else AccentGreen.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (isErrorStatus) AccentRed else AccentGreen),
                        modifier = Modifier.fillMaxWidth().testTag("admin_password_status_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isErrorStatus) Icons.Default.ErrorOutline else Icons.Default.CheckCircleOutline,
                                contentDescription = null,
                                tint = if (isErrorStatus) AccentRed else AccentGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = statusMessage!!,
                                color = if (isErrorStatus) Color(0xFFFFCDD2) else MetallicSilver,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                val canSubmit = if (isFirstTimeSetup || verificationMethod == PasswordVerificationMethod.GOOGLE_REAUTH) {
                    !isSubmitting && newPassword.isNotEmpty() && confirmPassword.isNotEmpty()
                } else {
                    !isSubmitting && currentPassword.isNotEmpty() && newPassword.isNotEmpty() && confirmPassword.isNotEmpty()
                }

                Button(
                    enabled = canSubmit,
                    onClick = {
                        isSubmitting = true
                        statusMessage = null
                        val activity = context.findActivity()
                        scope.launch {
                            val result = if (isFirstTimeSetup) {
                                onCreateInitialPassword(activity, newPassword, confirmPassword)
                            } else {
                                onChangeAdminPassword(
                                    activity,
                                    verificationMethod,
                                    currentPassword,
                                    newPassword,
                                    confirmPassword
                                )
                            }
                            result.onSuccess {
                                currentPassword = ""
                                newPassword = ""
                                confirmPassword = ""
                                isErrorStatus = false
                                statusMessage = if (isFirstTimeSetup) {
                                    "Password Firebase pertama berhasil ditautkan. Akun Google & hak akses ADMIN KP PROJECT tetap aktif."
                                } else {
                                    "Password akun ADMIN KP PROJECT berhasil diperbarui. Login Google & hak akses Admin tetap aktif."
                                }
                            }.onFailure { err ->
                                isErrorStatus = true
                                statusMessage = err.localizedMessage ?: "Gagal memproses password akun Admin."
                            }
                            isSubmitting = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonBluePrimary,
                        contentColor = CinemaBlackBackground
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag(if (isFirstTimeSetup) "admin_create_password_button" else "admin_save_password_button")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            color = CinemaBlackBackground,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Memverifikasi...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            imageVector = if (isFirstTimeSetup) Icons.Default.VerifiedUser else Icons.Default.Key,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isFirstTimeSetup -> "Verifikasi Google & Buat Password"
                                verificationMethod == PasswordVerificationMethod.GOOGLE_REAUTH -> "Verifikasi Google & Ganti Password"
                                else -> "Verifikasi & Simpan Password"
                            },
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        AdminApkDistributionCard(
            apkDistributionInfo = apkDistributionInfo,
            apkGenerationProgress = apkGenerationProgress,
            onGenerateApkLink = onGenerateApkLink,
            onRefreshApkLink = onRefreshApkLink
        )

        Button(
            onClick = { showLogoutConfirmDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A1517)),
            border = BorderStroke(1.dp, AccentRed),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("admin_settings_logout_button")
        ) {
            Icon(Icons.Default.Logout, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Keluar dari Sesi (Logout)", color = Color(0xFFFFCDD2), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ProviderStatusPill(
    label: String,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isActive) AccentGreen.copy(alpha = 0.14f) else AccentGold.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (isActive) AccentGreen.copy(alpha = 0.6f) else AccentGold.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isActive) Icons.Default.CheckCircle else Icons.Default.Info,
                contentDescription = null,
                tint = if (isActive) AccentGreen else AccentGold,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = MetallicSilver,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PasswordOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    showPassword: Boolean,
    onToggleVisibility: () -> Unit,
    enabled: Boolean,
    testTag: String,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = supportingText?.let { msg ->
            { Text(msg, color = MetallicSilverMuted, fontSize = 11.sp) }
        },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = onToggleVisibility) {
                Icon(
                    imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (showPassword) "Sembunyikan $label" else "Tampilkan $label",
                    tint = MetallicSilverMuted
                )
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MetallicSilver,
            unfocusedTextColor = MetallicSilver,
            focusedBorderColor = NeonBluePrimary,
            unfocusedBorderColor = MetallicSilverBorder
        ),
        modifier = Modifier.fillMaxWidth().testTag(testTag)
    )
}
