package com.musicaplayer.ui.theme

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures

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

    fun enterFadeSlideUp() =
        fadeIn(tween(DURATION_SLOW, easing = Emphasized)) +
            slideInVertically(
                animationSpec = tween(DURATION_SLOW, easing = Emphasized),
                initialOffsetY = { it / 5 }
            )

    fun exitFadeSlideDown() =
        fadeOut(tween(DURATION_MED, easing = Emphasized)) +
            slideOutVertically(
                animationSpec = tween(DURATION_MED, easing = Emphasized),
                targetOffsetY = { it / 5 }
            )

    fun <T> defaultTween() = tween<T>(DURATION_MED, easing = Emphasized)
}


fun Modifier.bouncePress(pressedScale: Float = 0.96f): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = Motion.SpringBouncy,
        label = "bouncePressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    try {
                        tryAwaitRelease()
                    } finally {
                        pressed = false
                    }
                }
            )
        }
}
