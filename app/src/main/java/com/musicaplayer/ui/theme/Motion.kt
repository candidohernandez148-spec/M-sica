package com.musicaplayer.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Rect

object Motion {
    const val DURATION_FAST = 200
    const val DURATION_MED = 350
    const val DURATION_SLOW = 500

    val Emphasized = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    val SpringDefault = spring<Float>(dampingRatio = 0.9f, stiffness = 400f)
    val SpringBouncy = spring<Float>(dampingRatio = 0.6f, stiffness = 300f)
    val SpringSnappy = spring<Float>(dampingRatio = 1.0f, stiffness = 600f)
    val SpringBounds = spring<Rect>(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)

    fun <T> defaultTween() = tween<T>(DURATION_MED, easing = Emphasized)
}
