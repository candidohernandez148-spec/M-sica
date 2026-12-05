package com.musicaplayer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.ui.theme.bouncePress

@Composable
fun MusicaBottomNavigation(
    selectedDestination: String,
    onDestinationSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val destinations = listOf(
        Triple("Inicio", Pair(Icons.Filled.Home, Icons.Outlined.Home), "Inicio"),
        Triple("Buscar", Pair(Icons.Filled.Search, Icons.Outlined.Search), "Buscar"),
        Triple("Biblioteca", Pair(Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic), "Biblioteca")
    )
    Column(
        modifier.fillMaxWidth()
            .background(MusicaColors.background.copy(alpha = 0.96f))
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = MusicaColors.divider.copy(alpha = 0.45f))
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { (label, icons, destination) ->
                val selected = selectedDestination == destination
                val tint by animateColorAsState(
                    if (selected) MusicaColors.text else MusicaColors.secondary,
                    animationSpec = tween(160), label = "bottom navigation tint"
                )
                Column(
                    Modifier.weight(1f).sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp)).bouncePress(0.97f)
                        .semantics(mergeDescendants = true) { this.selected = selected }
                        .clickable(role = Role.Tab) { onDestinationSelected(destination) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(if (selected) icons.first else icons.second, contentDescription = null,
                        tint = if (selected) MusicaColors.accent else tint, modifier = Modifier.size(22.dp))
                    Text(label, color = tint, fontSize = 10.sp,
                        modifier = Modifier.padding(top = 2.dp),
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}
