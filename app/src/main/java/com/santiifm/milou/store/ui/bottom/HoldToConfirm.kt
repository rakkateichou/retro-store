package com.santiifm.milou.store.ui.bottom

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback

/** How long a press must last before it starts or stops anything. */
const val HOLD_MS = 600L

/** How long "Keep holding" shows after a press that was too short. */
const val KEEP_HOLDING_MS = 1_500L

private enum class HoldOutcome { HELD, RELEASED, CANCELLED }

/** 0 to 1 over [HOLD_MS] while [pressed], back to 0 quickly after. */
@Composable
fun holdFill(pressed: Boolean): () -> Float {
    val fill = remember { Animatable(0f) }
    LaunchedEffect(pressed) {
        if (pressed) fill.animateTo(1f, tween(HOLD_MS.toInt(), easing = LinearEasing))
        else fill.animateTo(0f, tween(150))
    }
    return { fill.value }
}

/**
 * The hold gesture: acts only after a [HOLD_MS] press. Thumbs rest beside the bottom screen, and stopping a torrent
 * loses its progress, so a brush mustn't start or stop anything. Letting go early calls onTooShort (the caller says
 * "Keep holding") and does nothing, as does a press that slides off or turns into a scroll. The press is consumed, so a row under the button doesn't take it as a tap of its own; a list
 * that scrolls consumes the moves, which cancels the hold.
 *
 * A hold does what the button did when the thumb went down, not what it shows by the time the hold is complete (a
 * download can finish or fail meanwhile). Callers whose button can come to mean another game or another action
 * mid-press key it on those, so such a press is cancelled.
 */
@Composable
fun Modifier.holdToConfirm(
    enabled: Boolean,
    onPressed: (Boolean) -> Unit,
    onHeld: () -> Unit,
    onTooShort: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val pressed by rememberUpdatedState(onPressed)
    val held by rememberUpdatedState(onHeld)
    val tooShort by rememberUpdatedState(onTooShort)
    return pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            awaitFirstDown().consume()
            val action = held // as pressed
            pressed(true)
            val outcome = try {
                withTimeoutOrNull(HOLD_MS) {
                    val up = waitForUpOrCancellation()
                    if (up != null) {
                        up.consume()
                        HoldOutcome.RELEASED
                    } else HoldOutcome.CANCELLED
                } ?: HoldOutcome.HELD
            } finally {
                pressed(false)
            }
            when (outcome) {
                HoldOutcome.HELD -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    action()
                    waitForUpOrCancellation()?.consume()
                }
                HoldOutcome.RELEASED -> tooShort()
                HoldOutcome.CANCELLED -> Unit
            }
        }
    }
}
