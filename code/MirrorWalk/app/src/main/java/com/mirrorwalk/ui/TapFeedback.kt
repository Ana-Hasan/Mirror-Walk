package com.mirrorwalk.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** A non-consuming touch observer: gives any clickable control a quick, shared press fade. */
fun Modifier.tapFeedback(): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        targetValue = if (pressed) 0.68f else 1f,
        animationSpec = tween(durationMillis = 50),
        label = "tap-feedback-alpha"
    )
    graphicsLayer { this.alpha = alpha }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pressed = true
                try {
                    while (awaitPointerEvent(pass = PointerEventPass.Initial).changes.any { it.id == down.id && it.pressed }) {
                        // Observe through the normal clickable pass without consuming its events.
                    }
                } finally {
                    pressed = false
                }
            }
        }
}
