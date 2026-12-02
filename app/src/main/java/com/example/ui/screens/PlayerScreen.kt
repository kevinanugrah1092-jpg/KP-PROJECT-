package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.model.Movie
import com.example.model.MovieOrientation
import com.example.ui.components.PlayerErrorOverlay
import com.example.ui.theme.*
import com.example.util.VideoUrlHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackErrorInfo(
    val errorCode: String,
    val errorMessage: String,
    val diagnosis: String
)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    movie: Movie,
    isTrailer: Boolean = false,
    startPositionMs: Long = 0L,
    offlineFilePath: String? = null,
    onSaveWatchProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity

    // Reset orientation on exit
    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BackHandler {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onBackClick()
    }

    // Resolve URL: Check user's app-private offline file first, then local file, then HTTPS cloud stream
    val initialUrl = remember(movie, isTrailer, offlineFilePath) {
        if (isTrailer && movie.trailerUrl.isNotBlank()) {
            movie.trailerUrl
        } else {
            val offline = if (!offlineFilePath.isNullOrBlank()) File(offlineFilePath) else null
            val local = if (movie.localFilePath.isNotBlank()) File(movie.localFilePath) else null
            when {
                offline != null && offline.exists() && offline.length() > 0 -> Uri.fromFile(offline).toString()
                local != null && local.exists() && local.length() > 0 -> Uri.fromFile(local).toString()
                movie.videoUrl.isNotBlank() -> movie.videoUrl
                else -> movie.backupVideoUrl
            }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    var activeVideoUrl by remember { mutableStateOf(VideoUrlHelper.normalizeUrl(initialUrl)) }
    val isYouTube = remember(activeVideoUrl) { VideoUrlHelper.isYouTubeUrl(activeVideoUrl) }

    // Refresh Firebase Storage download URL dynamically from storagePath if needed
    LaunchedEffect(movie.id, isTrailer, offlineFilePath) {
        val targetStoragePath = if (isTrailer) movie.trailerStoragePath else movie.storagePath
        if (offlineFilePath.isNullOrBlank() && targetStoragePath.isNotBlank()) {
            val freshUrl = VideoUrlHelper.resolvePlayableStreamUrl(activeVideoUrl, targetStoragePath)
            if (freshUrl.startsWith("https://", ignoreCase = true) && freshUrl != activeVideoUrl) {
                activeVideoUrl = freshUrl
            }
        }
    }

    var isPlaying by remember { mutableStateOf(true) }
    var currentPosition by remember { mutableLongStateOf(startPositionMs) }
    var duration by remember { mutableLongStateOf(0L) }
    var seekRequestMs by remember { mutableStateOf<Long?>(null) }
    var showControls by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<PlaybackErrorInfo?>(null) }
    var isBuffering by remember { mutableStateOf(true) }
    var isCheckingBackup by remember { mutableStateOf(false) }
    var backupCheckError by remember { mutableStateOf<String?>(null) }
    var selectedQuality by remember { mutableStateOf("1080p Full HD (Otomatis)") }
    var showQualityMenu by remember { mutableStateOf(false) }

    // Orientation state (Landscape vs Portrait player)
    val isPortraitVideo = movie.isPortrait
    var isLandscapeFullscreen by remember { mutableStateOf(false) }

    // Resize mode: FIT (no cropping) vs ZOOM (fill)
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    // Like count state for portrait mode
    var isLiked by remember { mutableStateOf(false) }
    var likeCount by remember { mutableLongStateOf(movie.views / 3) }

    // Auto-hide controls timer
    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying && playbackError == null) {
            delay(if (isPortraitVideo) 5000 else 4000)
            showControls = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                showControls = !showControls
            }
            .testTag("player_screen_root")
    ) {
        if (isYouTube) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        loadUrl(VideoUrlHelper.getYouTubeEmbedUrl(activeVideoUrl))
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // ExoPlayer with DefaultDataSource supporting HTTP, HTTPS, File, and Content URIs
            val exoPlayer = remember(activeVideoUrl) {
                val httpDataSourceFactory = DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(25000)
                    .setReadTimeoutMs(30000)
                    .setUserAgent("KP-Project-Movie/1.0 (Android ExoPlayer)")

                val dataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
                val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
                val loadControl = DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 50_000, 2_500, 5_000)
                    .build()

                ExoPlayer.Builder(context)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .setLoadControl(loadControl)
                    .build()
                    .apply {
                        val inferredMime = VideoUrlHelper.inferStreamingMimeType(activeVideoUrl, movie.videoMimeType)
                        val mediaItem = MediaItem.Builder()
                            .setUri(Uri.parse(activeVideoUrl))
                            .apply { if (inferredMime != null) setMimeType(inferredMime) }
                            .build()
                        setMediaItem(mediaItem)
                        if (startPositionMs > 0L) {
                            seekTo(startPositionMs)
                        }
                        prepare()
                        playWhenReady = true

                        addListener(object : Player.Listener {
                            override fun onPlaybackStateChanged(playbackState: Int) {
                                when (playbackState) {
                                    Player.STATE_BUFFERING -> isBuffering = true
                                    Player.STATE_READY -> {
                                        isBuffering = false
                                        duration = this@apply.duration.coerceAtLeast(0L)
                                        playbackError = null
                                        backupCheckError = null
                                    }
                                    Player.STATE_ENDED -> {
                                        isPlaying = false
                                        isBuffering = false
                                    }
                                    Player.STATE_IDLE -> {
                                        isBuffering = false
                                    }
                                }
                            }

                            override fun onIsPlayingChanged(playing: Boolean) {
                                isPlaying = playing
                            }

                            override fun onPlayerError(error: PlaybackException) {
                                isBuffering = false
                                val diagnosis = VideoUrlHelper.diagnosePlaybackError(
                                    url = activeVideoUrl,
                                    exceptionMessage = error.localizedMessage,
                                    errorCodeName = error.errorCodeName
                                )
                                playbackError = PlaybackErrorInfo(
                                    errorCode = error.errorCodeName,
                                    errorMessage = error.localizedMessage ?: "Terjadi kesalahan saat streaming video",
                                    diagnosis = diagnosis
                                )

                                Toast.makeText(
                                    context,
                                    "Gagal memutar video: $diagnosis",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        })
                    }
            }

            DisposableEffect(exoPlayer) {
                onDispose {
                    onSaveWatchProgress(
                        exoPlayer.currentPosition.coerceAtLeast(0L),
                        exoPlayer.duration.coerceAtLeast(0L)
                    )
                    exoPlayer.release()
                }
            }

            LaunchedEffect(exoPlayer, isPlaying) {
                exoPlayer.playWhenReady = isPlaying
                while (true) {
                    if (exoPlayer.isPlaying) {
                        currentPosition = exoPlayer.currentPosition
                        duration = exoPlayer.duration.coerceAtLeast(0L)
                    }
                    delay(500)
                }
            }

            LaunchedEffect(exoPlayer, seekRequestMs) {
                val target = seekRequestMs
                if (target != null) {
                    exoPlayer.seekTo(target.coerceAtLeast(0L))
                    seekRequestMs = null
                }
            }

            // ExoPlayer View (with resizeMode set to FIT so it never crops crucial video areas)
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        this.resizeMode = resizeMode
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { playerView ->
                    playerView.resizeMode = resizeMode
                },
                modifier = Modifier.fillMaxSize()
            )

            // Buffering Spinner
            if (isBuffering && playbackError == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            color = NeonBluePrimary,
                            modifier = Modifier.size(48.dp),
                            strokeWidth = 4.dp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (isPortraitVideo) "Memuat video vertikal 9:16..." else "Memuat video layar lebar 16:9...",
                            color = MetallicSilver,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // ERROR OVERLAY
            if (playbackError != null) {
                PlayerErrorOverlay(
                    playbackError = playbackError!!,
                    activeVideoUrl = activeVideoUrl,
                    localFilePath = movie.localFilePath,
                    backupVideoUrl = movie.backupVideoUrl,
                    isCheckingBackup = isCheckingBackup,
                    backupCheckError = backupCheckError,
                    onRetryClick = {
                        playbackError = null
                        backupCheckError = null
                        isBuffering = true
                        coroutineScope.launch {
                            val targetPath = if (isTrailer) movie.trailerStoragePath else movie.storagePath
                            val refreshed = VideoUrlHelper.resolvePlayableStreamUrl(activeVideoUrl, targetPath)
                            if (refreshed.isNotBlank() && refreshed != activeVideoUrl) {
                                activeVideoUrl = refreshed
                            } else {
                                exoPlayer.seekTo(0)
                                exoPlayer.prepare()
                                exoPlayer.play()
                            }
                        }
                    },
                    onUseLocalFileClick = { local ->
                        playbackError = null
                        backupCheckError = null
                        activeVideoUrl = Uri.fromFile(local).toString()
                        Toast.makeText(context, "Beralih ke file lokal di HP...", Toast.LENGTH_SHORT).show()
                    },
                    onUseBackupClick = {
                        isCheckingBackup = true
                        backupCheckError = null
                        coroutineScope.launch {
                            val check = VideoUrlHelper.verifyBackupStreamUrl(movie.backupVideoUrl)
                            isCheckingBackup = false
                            check.onSuccess { validBackupUrl ->
                                playbackError = null
                                activeVideoUrl = validBackupUrl
                                Toast.makeText(context, "Beralih ke stream cadangan HD...", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                backupCheckError = err.localizedMessage ?: "Stream cadangan tidak tersedia atau rusak."
                            }
                        }
                    },
                    onBackClick = onBackClick
                )
            }
        }

        // ==================== CONTROLS OVERLAY ====================
        if (showControls && playbackError == null) {
            if (isPortraitVideo) {
                // ==================== TAMPILAN CONTROLS VERTIKAL 9:16 (TIKTOK / REELS STYLE) ====================
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    CinemaBlackBackground.copy(alpha = 0.75f),
                                    Color.Transparent,
                                    CinemaBlackBackground.copy(alpha = 0.85f)
                                )
                            )
                        )
                ) {
                    // Top Bar (Back button, Format badge, Quality)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(CinemaBlackBackground.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Kembali", tint = MetallicSilver)
                        }

                        Surface(
                            color = NeonBluePrimary,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "📱 VERTIKAL 9:16",
                                color = CinemaBlackBackground,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        // Resize mode toggle (Fit vs Zoom)
                        IconButton(
                            onClick = {
                                resizeMode = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                val modeName = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) "Fit 9:16 (Asli)" else "Penuh Layar (Zoom)"
                                Toast.makeText(context, "Mode Tampilan: $modeName", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(CinemaBlackBackground.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                imageVector = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) Icons.Default.AspectRatio else Icons.Default.Fullscreen,
                                contentDescription = "Rasio Video",
                                tint = NeonBluePrimary
                            )
                        }
                    }

                    // Center Play/Pause Indicator
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(if (!isPlaying) NeonBluePrimary else Color.Transparent)
                            .clickable { isPlaying = !isPlaying },
                        contentAlignment = Alignment.Center
                    ) {
                        if (!isPlaying) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = CinemaBlackBackground, modifier = Modifier.size(42.dp))
                        }
                    }

                    // Floating Right Actions Sidebar (Like, Share, Bookmark)
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp, bottom = 80.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Like Button
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = {
                                    isLiked = !isLiked
                                    if (isLiked) likeCount++ else likeCount--
                                },
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(CinemaBlackBackground.copy(alpha = 0.6f))
                            ) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Suka",
                                    tint = if (isLiked) AccentRed else MetallicSilver,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Text(text = "$likeCount", color = MetallicSilver, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        // Share Button (TikTok / WhatsApp ready)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Tonton di KP PROJECT MOVIE")
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Tonton video '${movie.title}' (${movie.category}) di aplikasi KP PROJECT MOVIE!"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Bagikan ke TikTok / Media Sosial"))
                                },
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(CinemaBlackBackground.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Bagikan", tint = NeonBluePrimary, modifier = Modifier.size(22.dp))
                            }
                            Text(text = "Bagikan", color = MetallicSilver, fontSize = 10.sp)
                        }

                        // Play/Pause button
                        IconButton(
                            onClick = { isPlaying = !isPlaying },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(CinemaBlackBackground.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = MetallicSilver,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Bottom Caption & Progress
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 70.dp, bottom = 12.dp)
                    ) {
                        Text(
                            text = "ADMIN KP PROJECT • Official",
                            color = NeonBluePrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = movie.title,
                            color = MetallicSilver,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = movie.description,
                            color = MetallicSilverMuted,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // Slim Seekbar
                        Slider(
                            value = if (duration > 0) currentPosition.toFloat() / duration else 0f,
                            onValueChange = { frac ->
                                val target = (frac * duration).toLong()
                                currentPosition = target
                                seekRequestMs = target
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = NeonBluePrimary,
                                activeTrackColor = NeonBluePrimary,
                                inactiveTrackColor = MetallicSilverBorder
                            ),
                            modifier = Modifier.fillMaxWidth().height(20.dp)
                        )
                    }
                }
            } else {
                // ==================== TAMPILAN CONTROLS LANSKAP 16:9 (NETFLIX CINEMA STYLE) ====================
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    CinemaBlackBackground.copy(alpha = 0.85f),
                                    Color.Transparent,
                                    CinemaBlackBackground.copy(alpha = 0.85f)
                                )
                            )
                        )
                ) {
                    // Top control bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(CinemaBlackBackground.copy(alpha = 0.6f))
                                .testTag("player_back_button")
                        ) {
                            Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Kembali", tint = MetallicSilver)
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = movie.title,
                                color = MetallicSilver,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = if (isTrailer) "Trailer Resmi • Layar Lebar 16:9" else "${movie.category} • Full HD 1080p (16:9)",
                                color = NeonBluePrimary,
                                fontSize = 11.sp
                            )
                        }

                        // Quality & Fullscreen buttons
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    isLandscapeFullscreen = !isLandscapeFullscreen
                                    activity?.requestedOrientation = if (isLandscapeFullscreen) {
                                        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    }
                                },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(CinemaBlackBackground.copy(alpha = 0.6f))
                            ) {
                                Icon(
                                    imageVector = if (isLandscapeFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    contentDescription = "Rotasi Layar Penuh",
                                    tint = NeonBluePrimary
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            Box {
                                IconButton(
                                    onClick = { showQualityMenu = !showQualityMenu },
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(CinemaBlackBackground.copy(alpha = 0.6f))
                                        .testTag("player_settings_button")
                                ) {
                                    Icon(imageVector = Icons.Default.Settings, contentDescription = "Pengaturan", tint = MetallicSilver)
                                }

                                DropdownMenu(
                                    expanded = showQualityMenu,
                                    onDismissRequest = { showQualityMenu = false },
                                    modifier = Modifier.background(CinemaBlackCardElevated)
                                ) {
                                    listOf("1080p Full HD (Otomatis)", "720p HD", "480p Hemat Kuota").forEach { q ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(text = q, color = if (selectedQuality == q) NeonBluePrimary else MetallicSilver)
                                            },
                                            onClick = {
                                                selectedQuality = q
                                                showQualityMenu = false
                                                Toast.makeText(context, "Kualitas: $q", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Center Play/Pause & Skip Controls
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val target = (currentPosition - 10000).coerceAtLeast(0L)
                                currentPosition = target
                                seekRequestMs = target
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(CinemaBlackBackground.copy(alpha = 0.6f))
                                .testTag("rewind_10s_button")
                        ) {
                            Icon(imageVector = Icons.Default.Replay10, contentDescription = "Mundur 10 detik", tint = MetallicSilver, modifier = Modifier.size(28.dp))
                        }

                        Spacer(modifier = Modifier.width(32.dp))

                        IconButton(
                            onClick = { isPlaying = !isPlaying },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(NeonBluePrimary)
                                .testTag("play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = CinemaBlackBackground,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(32.dp))

                        IconButton(
                            onClick = {
                                val target = (currentPosition + 10000).coerceAtMost(duration)
                                currentPosition = target
                                seekRequestMs = target
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(CinemaBlackBackground.copy(alpha = 0.6f))
                                .testTag("forward_10s_button")
                        ) {
                            Icon(imageVector = Icons.Default.Forward10, contentDescription = "Maju 10 detik", tint = MetallicSilver, modifier = Modifier.size(28.dp))
                        }
                    }

                    // Bottom Seekbar & Timestamp Bar
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = formatTime(currentPosition), color = MetallicSilver, fontSize = 12.sp, fontWeight = FontWeight.Medium)

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(text = selectedQuality, color = NeonBluePrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(text = formatTime(duration), color = MetallicSilverMuted, fontSize = 12.sp)
                            }
                        }

                        Slider(
                            value = if (duration > 0) currentPosition.toFloat() / duration else 0f,
                            onValueChange = { frac ->
                                val target = (frac * duration).toLong()
                                currentPosition = target
                                seekRequestMs = target
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = NeonBluePrimary,
                                activeTrackColor = NeonBluePrimary,
                                inactiveTrackColor = MetallicSilverBorder
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("player_progress_slider")
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}
