package com.musicaplayer

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

internal fun Modifier.edgeSwipeToBack(key: Any?, onBack: () -> Unit): Modifier = pointerInput(key) {
    var startX = 0f
    var dragDistance = 0f
    var triggered = false
    detectHorizontalDragGestures(
        onDragStart = {
            startX = it.x
            dragDistance = 0f
            triggered = false
        },
        onHorizontalDrag = { change, dragAmount ->
            if (!triggered && startX <= 32.dp.toPx() && dragAmount > 0f) {
                dragDistance += dragAmount
                if (dragDistance >= 76.dp.toPx()) {
                    triggered = true
                    change.consume()
                    onBack()
                }
            }
        },
        onDragEnd = {
            startX = 0f
            dragDistance = 0f
            triggered = false
        },
        onDragCancel = {
            startX = 0f
            dragDistance = 0f
            triggered = false
        }
    )
}
