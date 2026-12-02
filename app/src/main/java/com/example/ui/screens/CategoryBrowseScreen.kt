package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Movie
import com.example.model.MovieCategories
import com.example.model.MovieRatingSummary
import com.example.ui.components.MovieCard
import com.example.ui.theme.*

@Composable
fun CategoryBrowseScreen(
    currentCategory: String,
    onCategoryChange: (String) -> Unit,
    movies: List<Movie>,
    ratingSummaries: Map<String, MovieRatingSummary> = emptyMap(),
    onMovieClick: (Movie) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlackBackground)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Kategori Film",
            color = MetallicSilver,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Categories selector
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(MovieCategories.list) { cat ->
                val isSelected = cat == currentCategory
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isSelected) NeonBluePrimary else CinemaBlackCardElevated)
                        .border(
                            1.dp,
                            if (isSelected) NeonBluePrimary else MetallicSilverBorder.copy(alpha = 0.5f),
                            RoundedCornerShape(20.dp)
                        )
                        .clickable { onCategoryChange(cat) }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("browse_category_$cat")
                ) {
                    Text(
                        text = cat,
                        color = if (isSelected) CinemaBlackBackground else MetallicSilver,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        val displayList = if (currentCategory == MovieCategories.ALL) {
            movies
        } else {
            movies.filter { it.category.equals(currentCategory, ignoreCase = true) }
        }

        Text(
            text = "$currentCategory (${displayList.size} judul)",
            color = MetallicSilverMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 90.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(displayList) { movie ->
                MovieCard(
                    movie = movie,
                    onClick = { onMovieClick(movie) },
                    width = 110,
                    height = 160,
                    ratingSummary = ratingSummaries[movie.id]
                )
            }
        }
    }
}
