package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.Movie
import com.example.model.MovieRatingSummary
import com.example.model.RatingFormatter
import com.example.model.UserSession
import com.example.ui.theme.*
import com.example.ui.viewmodel.Screen

@Composable
fun AppTopBar(
    currentScreen: Screen,
    userSession: UserSession,
    notificationCount: Int = 0,
    isRefreshing: Boolean = false,
    onRefreshClick: (() -> Unit)? = null,
    onNotificationsClick: () -> Unit = {},
    onSearchClick: () -> Unit,
    onAdminClick: () -> Unit,
    onProfileClick: () -> Unit,
    onLogoClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        CinemaBlackBackground,
                        CinemaBlackBackground.copy(alpha = 0.95f),
                        Color.Transparent
                    )
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable { onLogoClick() }
                .testTag("app_logo_button")
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_kp_logo),
                contentDescription = "Logo KP PROJECT MOVIE",
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, NeonBluePrimary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "KP PROJECT",
                    color = NeonBluePrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "MOVIE STREAMING",
                    color = MetallicSilverMuted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onRefreshClick != null && currentScreen is Screen.Home) {
                IconButton(
                    onClick = onRefreshClick,
                    enabled = !isRefreshing,
                    modifier = Modifier.testTag("topbar_refresh_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            color = NeonBluePrimary,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Segarkan Katalog",
                            tint = MetallicSilver
                        )
                    }
                }
            }

            Box {
                IconButton(
                    onClick = onNotificationsClick,
                    modifier = Modifier.testTag("topbar_notifications_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = "Notifikasi",
                        tint = if (currentScreen is Screen.Notifications) NeonBluePrimary else MetallicSilver
                    )
                }
                if (notificationCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 8.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(NeonBluePrimary)
                    )
                }
            }

            IconButton(
                onClick = onSearchClick,
                modifier = Modifier.testTag("topbar_search_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Cari Film",
                    tint = if (currentScreen is Screen.Search) NeonBluePrimary else MetallicSilver
                )
            }

            if (userSession.isAdmin) {
                IconButton(
                    onClick = onAdminClick,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NeonBluePrimary.copy(alpha = 0.2f))
                        .border(1.dp, NeonBluePrimary, CircleShape)
                        .testTag("topbar_admin_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AdminPanelSettings,
                        contentDescription = "ADMIN KP PROJECT",
                        tint = if (currentScreen is Screen.Admin) NeonBluePrimary else MetallicSilver
                    )
                }
            } else {
                IconButton(
                    onClick = onProfileClick,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(CinemaBlackCardElevated)
                        .testTag("topbar_profile_button")
                ) {
                    if (userSession.photoUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(userSession.photoUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = "Profil Pengguna",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = "Profil Pengguna",
                            tint = if (currentScreen is Screen.Profile) NeonBluePrimary else MetallicSilverMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MovieCard(
    movie: Movie,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Int = 130,
    height: Int = 190,
    ratingSummary: MovieRatingSummary? = null
) {
    Column(
        modifier = modifier
            .width(width.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .testTag("movie_card_${movie.id}")
    ) {
        Box(
            modifier = Modifier
                .width(width.dp)
                .height(height.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(CinemaBlackCard)
                .border(1.dp, MetallicSilverBorder.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(movie.posterUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = movie.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Category tag on top right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .background(CinemaBlackBackground.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = movie.category.replace("Film ", ""),
                    color = NeonBluePrimary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Rating on bottom left (Skala 1-10)
            val hasRatings = ratingSummary?.hasRatings == true
            val scoreText = if (hasRatings) {
                RatingFormatter.formatOutOfTen(ratingSummary!!.average, ratingSummary.count)
            } else {
                "-/10"
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, CinemaBlackBackground.copy(alpha = 0.9f))
                        )
                    )
                    .padding(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = if (hasRatings) AccentGold else MetallicSilverMuted,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = scoreText,
                        color = if (hasRatings) MetallicSilver else MetallicSilverMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = movie.year.toString(),
                        color = MetallicSilverMuted,
                        fontSize = 10.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = movie.title,
            color = MetallicSilver,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Kartu khusus format Video Vertikal (Potret 9:16) ala TikTok / Reels
 */
@Composable
fun VerticalMovieCard(
    movie: Movie,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Int = 145,
    height: Int = 245,
    ratingSummary: MovieRatingSummary? = null
) {
    Column(
        modifier = modifier
            .width(width.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .testTag("vertical_movie_card_${movie.id}")
    ) {
        Box(
            modifier = Modifier
                .width(width.dp)
                .height(height.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CinemaBlackCard)
                .border(1.5.dp, NeonBluePrimary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(movie.posterUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = movie.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Top gradient & 9:16 Tag
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(CinemaBlackBackground.copy(alpha = 0.8f), Color.Transparent)
                        )
                    )
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = NeonBluePrimary,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "📱 9:16",
                        color = CinemaBlackBackground,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                Surface(
                    color = CinemaBlackBackground.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = movie.duration,
                        color = MetallicSilver,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            // Center subtle play icon
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(CinemaBlackBackground.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = NeonBluePrimary,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Bottom gradient with title and views
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, CinemaBlackBackground.copy(alpha = 0.95f))
                        )
                    )
                    .padding(8.dp)
            ) {
                Text(
                    text = movie.title,
                    color = MetallicSilver,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val hasVertRatings = ratingSummary?.hasRatings == true
                    val vertScore = if (hasVertRatings) {
                        RatingFormatter.formatOutOfTen(ratingSummary!!.average, ratingSummary.count)
                    } else {
                        "-/10"
                    }
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = if (hasVertRatings) AccentGold else MetallicSilverMuted,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = vertScore,
                        color = if (hasVertRatings) MetallicSilver else MetallicSilverMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "• ${movie.views}x",
                        color = NeonBluePrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = movie.category.replace("Film ", ""),
                        color = MetallicSilverMuted,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    onSeeAllClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(18.dp)
                    .background(NeonBluePrimary, RoundedCornerShape(2.dp))
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                color = MetallicSilver,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
        if (onSeeAllClick != null) {
            Text(
                text = "Lihat Semua >",
                color = NeonBluePrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable { onSeeAllClick() }
                    .testTag("see_all_$title")
            )
        }
    }
}

@Composable
fun AppBottomNavigation(
    currentScreen: Screen,
    userSession: UserSession,
    onNavigate: (Screen) -> Unit
) {
    NavigationBar(
        containerColor = CinemaBlackSurface,
        tonalElevation = 8.dp,
        modifier = Modifier.navigationBarsPadding()
    ) {
        val fifthItem = if (userSession.isAdmin) {
            Triple("👑 Admin", Icons.Default.Security, Screen.Admin)
        } else {
            Triple("Akun Saya", Icons.Default.AccountCircle, Screen.Profile)
        }

        val items = listOf(
            Triple("Beranda", Icons.Default.Home, Screen.Home),
            Triple("Kategori", Icons.Default.GridView, Screen.CategoryBrowse("Semua")),
            Triple("Cari", Icons.Default.Search, Screen.Search),
            Triple("Daftar Saya", Icons.Default.Bookmark, Screen.MyList),
            fifthItem
        )

        items.forEach { (label, icon, screen) ->
            val isSelected = when {
                screen is Screen.Home && currentScreen is Screen.Home -> true
                screen is Screen.CategoryBrowse && currentScreen is Screen.CategoryBrowse -> true
                screen is Screen.Search && currentScreen is Screen.Search -> true
                screen is Screen.MyList && currentScreen is Screen.MyList -> true
                screen is Screen.Admin && currentScreen is Screen.Admin -> true
                screen is Screen.Profile && currentScreen is Screen.Profile -> true
                else -> false
            }

            NavigationBarItem(
                selected = isSelected,
                onClick = { onNavigate(screen) },
                icon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (isSelected) NeonBluePrimary else MetallicSilverMuted
                    )
                },
                label = {
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) NeonBluePrimary else MetallicSilverMuted
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = NeonBluePrimary.copy(alpha = 0.15f)
                ),
                modifier = Modifier.testTag("bottom_nav_$label")
            )
        }
    }
}
