package com.musicaplayer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.graphicsLayer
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
        Triple("Repositorio", Icons.Default.FolderOpen, "Repositorio"),
        Triple("Buscar", Icons.Default.Search, "Buscar")
    )
    MusicaGlassSurface(
        color = MusicaColors.surface,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 7.dp),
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
                    targetValue = if (isSelected) MusicaColors.elevated.copy(alpha = 0.62f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "navigation surface"
                )
                val iconScale by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (isSelected) 1.06f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
                    label = "navigation icon scale"
                )
                Column(
                    Modifier.weight(1f).sizeIn(minWidth = 48.dp, minHeight = 52.dp)
                        .clip(RoundedCornerShape(22.dp))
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
                        modifier = Modifier.size(22.dp).graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                    )
                    Text(
                        label,
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
