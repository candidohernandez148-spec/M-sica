package com.musicaplayer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
        Triple("Inicio", Icons.Default.Home, "Inicio"),
        Triple("Biblioteca", Icons.Default.LibraryMusic, "Biblioteca"),
        Triple("Carpetas", Icons.Default.FolderOpen, "Repositorio"),
        Triple("Buscar", Icons.Default.Search, "Buscar")
    )
    MusicaGlassSurface(
        color = MusicaColors.surface,
        shape = RoundedCornerShape(26.dp),
        modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { (label, icon, destination) ->
                val isSelected = selectedDestination == destination
                val tint by animateColorAsState(
                    targetValue = if (isSelected) MusicaColors.accent else MusicaColors.secondary,
                    animationSpec = tween(180),
                    label = "navigation tint"
                )
                val surface by animateColorAsState(
                    targetValue = if (isSelected) MusicaColors.accentSurface else Color.Transparent,
                    animationSpec = tween(180),
                    label = "navigation surface"
                )
                Column(
                    Modifier.weight(1f).sizeIn(minWidth = 48.dp, minHeight = 56.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(surface)
                        .bouncePress(0.98f)
                        .semantics(mergeDescendants = true) { selected = isSelected }
                        .clickable(role = Role.Tab) { onDestinationSelected(destination) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        label,
                        color = tint,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 3.dp),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
