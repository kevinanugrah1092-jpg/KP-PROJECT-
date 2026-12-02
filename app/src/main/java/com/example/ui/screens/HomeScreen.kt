package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.UiState
import com.example.model.Movie
import com.example.model.MovieCategories
import com.example.model.MovieRatingSummary
import com.example.model.WatchHistoryItem
import com.example.ui.components.MovieCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.VerticalMovieCard
import com.example.ui.theme.*

@Composable
fun HomeScreen(
    moviesUiState: UiState<List<Movie>>,
    movies: List<Movie>,
    ratingSummaries: Map<String, MovieRatingSummary> = emptyMap(),
    watchHistory: List<WatchHistoryItem> = emptyList(),
    myListMovies: List<Movie> = emptyList(),
    offlineCount: Int = 0,
    isRefreshing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    onDownloadsClick: () -> Unit = {},
    onRemoveWatchHistory: (String) -> Unit = {},
    onMovieClick: (Movie) -> Unit,
    onPlayClick: (Movie) -> Unit,
    onCategoryClick: (String) -> Unit,
    onToggleMyList: (String) -> Unit,
    isInMyList: (String) -> Boolean
) {
    var selectedFormatTab by remember { mutableIntStateOf(0) }

    val landscapeMovies = remember(movies) { movies.filter { it.isLandscape } }
    val portraitMovies = remember(movies) { movies.filter { it.isPortrait } }
    val continueWatchingItems = remember(movies, watchHistory) {
        val byId = movies.associateBy { it.id }
        watchHistory.filter { !it.completed }.mapNotNull { item ->
            byId[item.movieId]?.let { movie -> movie to item }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CinemaBlackCardElevated)
                .border(1.dp, MetallicSilverBorder.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                .padding(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selectedFormatTab == 0) NeonBluePrimary else Color.Transparent)
                    .clickable { selectedFormatTab = 0 }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = null,
                        tint = if (selectedFormatTab == 0) CinemaBlackBackground else MetallicSilver,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Layar Lebar (16:9)",
                        color = if (selectedFormatTab == 0) CinemaBlackBackground else MetallicSilver,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selectedFormatTab == 1) NeonBluePrimary else Color.Transparent)
                    .clickable { selectedFormatTab = 1 }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Smartphone,
                        contentDescription = null,
                        tint = if (selectedFormatTab == 1) CinemaBlackBackground else MetallicSilver,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Vertikal (9:16)",
                        color = if (selectedFormatTab == 1) CinemaBlackBackground else MetallicSilver,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        when {
            moviesUiState is UiState.Loading && movies.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = NeonBluePrimary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Menyinkronkan katalog dari server...", color = MetallicSilverMuted, fontSize = 13.sp)
                    }
                }
            }
            moviesUiState is UiState.Error && movies.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CloudOff, contentDescription = null, tint = AccentRed, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = moviesUiState.message,
                            color = MetallicSilver,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onRefreshClick,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Coba Sinkron Ulang", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            movies.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Movie, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(52.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Belum Ada Film Dipublikasikan",
                            color = MetallicSilver,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Film yang diunggah oleh ADMIN KP PROJECT akan otomatis tampil di semua perangkat.",
                            color = MetallicSilverMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = onRefreshClick,
                            border = BorderStroke(1.dp, NeonBluePrimary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonBluePrimary)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isRefreshing) "Menyinkronkan..." else "Segarkan Katalog")
                        }
                    }
                }
            }
            selectedFormatTab == 0 -> {
                LandscapeHomeContent(
                    movies = if (landscapeMovies.isNotEmpty()) landscapeMovies else movies,
                    ratingSummaries = ratingSummaries,
                    continueWatching = continueWatchingItems,
                    myListMovies = myListMovies,
                    offlineCount = offlineCount,
                    isRefreshing = isRefreshing,
                    onRefreshClick = onRefreshClick,
                    onDownloadsClick = onDownloadsClick,
                    onRemoveWatchHistory = onRemoveWatchHistory,
                    onMovieClick = onMovieClick,
                    onPlayClick = onPlayClick,
                    onCategoryClick = onCategoryClick,
                    onToggleMyList = onToggleMyList,
                    isInMyList = isInMyList,
                    onSwitchToVertical = { selectedFormatTab = 1 }
                )
            }
            else -> {
                PortraitHomeContent(
                    movies = portraitMovies,
                    ratingSummaries = ratingSummaries,
                    onRefreshClick = onRefreshClick,
                    onPlayClick = onPlayClick
                )
            }
        }
    }
}

@Composable
fun LandscapeHomeContent(
    movies: List<Movie>,
    ratingSummaries: Map<String, MovieRatingSummary> = emptyMap(),
    continueWatching: List<Pair<Movie, WatchHistoryItem>> = emptyList(),
    myListMovies: List<Movie> = emptyList(),
    offlineCount: Int = 0,
    isRefreshing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    onDownloadsClick: () -> Unit = {},
    onRemoveWatchHistory: (String) -> Unit = {},
    onMovieClick: (Movie) -> Unit,
    onPlayClick: (Movie) -> Unit,
    onCategoryClick: (String) -> Unit,
    onToggleMyList: (String) -> Unit,
    isInMyList: (String) -> Boolean,
    onSwitchToVertical: () -> Unit
) {
    val featuredMovie = movies.firstOrNull { it.featured } ?: movies.firstOrNull()

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            if (featuredMovie != null) {
                HeroBillboard(
                    movie = featuredMovie,
                    onPlayClick = { onPlayClick(featuredMovie) },
                    onInfoClick = { onMovieClick(featuredMovie) },
                    onToggleMyList = { onToggleMyList(featuredMovie.id) },
                    inMyList = isInMyList(featuredMovie.id)
                )
            }
        }

        item {
            CategoryChipsRow(
                offlineCount = offlineCount,
                isRefreshing = isRefreshing,
                onRefreshClick = onRefreshClick,
                onDownloadsClick = onDownloadsClick,
                onCategoryClick = onCategoryClick
            )
        }

        if (continueWatching.isNotEmpty()) {
            item {
                SectionHeader(title = "Lanjutkan Menonton")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(continueWatching, key = { it.first.id }) { (movie, history) ->
                        ContinueWatchingCard(
                            movie = movie,
                            history = history,
                            onPlayClick = { onPlayClick(movie) },
                            onRemoveClick = { onRemoveWatchHistory(movie.id) }
                        )
                    }
                }
            }
        }

        if (myListMovies.isNotEmpty()) {
            item {
                SectionHeader(title = "Daftar Tontonan Saya")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(myListMovies, key = { it.id }) { movie ->
                        MovieCard(
                            movie = movie,
                            onClick = { onMovieClick(movie) },
                            ratingSummary = ratingSummaries[movie.id]
                        )
                    }
                }
            }
        }

        item {
            val latest = remember(movies) {
                movies.filter { it.newRelease || it.addedByAdmin }.ifEmpty { movies }
            }
            MovieShelfRow(
                title = "Terbaru",
                movies = latest,
                ratingSummaries = ratingSummaries,
                onSeeAll = { onCategoryClick(MovieCategories.TERBARU) },
                onMovieClick = onMovieClick
            )
        }

        item {
            val popular = remember(movies) {
                movies.filter { it.popular }.ifEmpty { movies }.sortedByDescending { it.views }
            }
            MovieShelfRow(
                title = "Populer & Sedang Tren",
                movies = popular,
                ratingSummaries = ratingSummaries,
                onSeeAll = { onCategoryClick(MovieCategories.PILIHAN) },
                onMovieClick = onMovieClick
            )
        }

        item {
            val featuredList = remember(movies) { movies.filter { it.featured } }
            if (featuredList.isNotEmpty()) {
                MovieShelfRow(
                    title = "Pilihan Editor",
                    movies = featuredList,
                    ratingSummaries = ratingSummaries,
                    onSeeAll = { onCategoryClick(MovieCategories.PILIHAN) },
                    onMovieClick = onMovieClick
                )
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CinemaBlackCardElevated),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, NeonBluePrimary.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .clickable { onSwitchToVertical() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = NeonBluePrimary,
                            shape = CircleShape,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = CinemaBlackBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Beralih ke Video Vertikal (9:16)",
                                color = MetallicSilver,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Tonton film pendek vertikal ala TikTok & Reels",
                                color = MetallicSilverMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = NeonBluePrimary
                    )
                }
            }
        }

        val genreSections = listOf(
            MovieCategories.HOROR to "Film Horor",
            MovieCategories.KOMEDI to "Film Komedi",
            MovieCategories.ACTION to "Film Action",
            MovieCategories.DRAMA to "Film Drama",
            MovieCategories.INDONESIA to "Film Indonesia"
        )
        genreSections.forEach { (catKey, label) ->
            item {
                val filtered = remember(movies, catKey) {
                    movies.filter { it.category.equals(catKey, ignoreCase = true) || it.category.contains(catKey.removePrefix("Film "), ignoreCase = true) }
                }
                if (filtered.isNotEmpty()) {
                    MovieShelfRow(
                        title = label,
                        movies = filtered,
                        ratingSummaries = ratingSummaries,
                        onSeeAll = { onCategoryClick(catKey) },
                        onMovieClick = onMovieClick
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(40.dp)) }
    }
}

@Composable
private fun MovieShelfRow(
    title: String,
    movies: List<Movie>,
    ratingSummaries: Map<String, MovieRatingSummary> = emptyMap(),
    onSeeAll: () -> Unit,
    onMovieClick: (Movie) -> Unit
) {
    SectionHeader(title = title, onSeeAllClick = onSeeAll)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(movies, key = { "${title}_${it.id}" }) { movie ->
            MovieCard(
                movie = movie,
                onClick = { onMovieClick(movie) },
                ratingSummary = ratingSummaries[movie.id]
            )
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    movie: Movie,
    history: WatchHistoryItem,
    onPlayClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    val progress = if (history.durationMs > 0L) {
        (history.positionMs.toFloat() / history.durationMs.toFloat()).coerceIn(0.03f, 0.99f)
    } else {
        0.1f
    }
    Column(
        modifier = Modifier
            .width(134.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onPlayClick() }
    ) {
        Box(
            modifier = Modifier
                .width(134.dp)
                .height(190.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(CinemaBlackCard)
                .border(1.dp, NeonBluePrimary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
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
            IconButton(
                onClick = onRemoveClick,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(CinemaBlackBackground.copy(alpha = 0.8f))
            ) {
                Icon(Icons.Default.Close, contentDescription = "Hapus Riwayat", tint = MetallicSilver, modifier = Modifier.size(14.dp))
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(CinemaBlackBackground.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Lanjutkan", tint = NeonBluePrimary, modifier = Modifier.size(24.dp))
            }
            LinearProgressIndicator(
                progress = { progress },
                color = NeonBluePrimary,
                trackColor = MetallicSilverBorder.copy(alpha = 0.4f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(4.dp)
            )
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

@Composable
fun PortraitHomeContent(
    movies: List<Movie>,
    ratingSummaries: Map<String, MovieRatingSummary> = emptyMap(),
    onRefreshClick: () -> Unit = {},
    onPlayClick: (Movie) -> Unit
) {
    if (movies.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Smartphone, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(10.dp))
                Text("Belum Ada Video Vertikal (9:16)", color = MetallicSilver, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Text("Video berorientasi potret yang diunggah admin akan muncul di sini.", color = MetallicSilverMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onRefreshClick,
                    border = BorderStroke(1.dp, NeonBluePrimary),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonBluePrimary)
                ) {
                    Text("Segarkan Katalog")
                }
            }
        }
        return
    }

    val topVertical = movies.firstOrNull()
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            if (topVertical != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CinemaBlackCard),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, NeonBluePrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clickable { onPlayClick(topVertical) }
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(topVertical.posterUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = topVertical.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier.fillMaxSize().background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        CinemaBlackBackground.copy(alpha = 0.5f),
                                        CinemaBlackBackground.copy(alpha = 0.95f)
                                    )
                                )
                            )
                        )
                        Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                            Surface(color = NeonBluePrimary, shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    text = "SOROTAN VERTIKAL 9:16",
                                    color = CinemaBlackBackground,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(text = topVertical.title, color = MetallicSilver, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = topVertical.description,
                                color = MetallicSilverMuted,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { onPlayClick(topVertical) },
                                colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tonton Vertikal 9:16", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(title = "Video Vertikal Populer (9:16)")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(movies, key = { "pop_${it.id}" }) { item ->
                    VerticalMovieCard(
                        movie = item,
                        onClick = { onPlayClick(item) },
                        ratingSummary = ratingSummaries[item.id]
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = "Semua Koleksi Vertikal")
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                movies.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEach { m ->
                            Box(modifier = Modifier.weight(1f)) {
                                VerticalMovieCard(
                                    movie = m,
                                    onClick = { onPlayClick(m) },
                                    width = 175,
                                    height = 280,
                                    modifier = Modifier.fillMaxWidth(),
                                    ratingSummary = ratingSummaries[m.id]
                                )
                            }
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(50.dp)) }
    }
}

@Composable
fun HeroBillboard(
    movie: Movie,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit,
    onToggleMyList: () -> Unit,
    inMyList: Boolean
) {
    Box(modifier = Modifier.fillMaxWidth().height(420.dp)) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(if (movie.backdropUrl.isNotBlank()) movie.backdropUrl else movie.posterUrl)
                .crossfade(true)
                .build(),
            contentDescription = movie.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        CinemaBlackBackground.copy(alpha = 0.5f),
                        CinemaBlackBackground.copy(alpha = 0.95f),
                        CinemaBlackBackground
                    ),
                    startY = 100f
                )
            )
        )
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = NeonBluePrimary.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, NeonBluePrimary)
                ) {
                    Text(
                        text = "KP EXCLUSIVE 16:9",
                        color = NeonBluePrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Surface(color = CinemaBlackCardElevated, shape = RoundedCornerShape(4.dp)) {
                    Text(
                        text = movie.category,
                        color = MetallicSilver,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = "${movie.year} • ${movie.duration}",
                    color = MetallicSilverMuted,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = movie.title,
                color = MetallicSilver,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = movie.description,
                color = MetallicSilverMuted,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { onToggleMyList() }
                        .padding(horizontal = 16.dp)
                        .testTag("hero_my_list_button")
                ) {
                    Icon(
                        imageVector = if (inMyList) Icons.Default.Check else Icons.Default.Add,
                        contentDescription = "Daftar Saya",
                        tint = if (inMyList) NeonBluePrimary else MetallicSilver
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (inMyList) "Tersimpan" else "Daftar Saya",
                        color = MetallicSilverMuted,
                        fontSize = 10.sp
                    )
                }

                Button(
                    onClick = onPlayClick,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBluePrimary, contentColor = CinemaBlackBackground),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .padding(horizontal = 8.dp)
                        .testTag("hero_play_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Putar", tint = CinemaBlackBackground, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Putar Film", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { onInfoClick() }
                        .padding(horizontal = 16.dp)
                        .testTag("hero_info_button")
                ) {
                    Icon(Icons.Default.Info, contentDescription = "Info Detail", tint = MetallicSilver)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(text = "Detail Info", color = MetallicSilverMuted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
fun CategoryChipsRow(
    offlineCount: Int = 0,
    isRefreshing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    onDownloadsClick: () -> Unit = {},
    onCategoryClick: (String) -> Unit
) {
    val scrollState = rememberScrollState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(NeonBluePrimary.copy(alpha = 0.14f))
                .border(1.dp, NeonBluePrimary, RoundedCornerShape(20.dp))
                .clickable(enabled = !isRefreshing) { onRefreshClick() }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("chip_refresh_catalog")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Refresh, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isRefreshing) "Menyinkronkan..." else "Segarkan",
                    color = NeonBluePrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(CinemaBlackCardElevated)
                .border(1.dp, NeonBluePrimary.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .clickable { onDownloadsClick() }
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("chip_offline_downloads")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DownloadDone, contentDescription = null, tint = NeonBluePrimary, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (offlineCount > 0) "Offline ($offlineCount)" else "Offline",
                    color = MetallicSilver,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        MovieCategories.list.forEach { category ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(CinemaBlackCardElevated)
                    .border(1.dp, MetallicSilverBorder.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .clickable { onCategoryClick(category) }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("category_chip_$category")
            ) {
                Text(
                    text = category,
                    color = MetallicSilver,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
