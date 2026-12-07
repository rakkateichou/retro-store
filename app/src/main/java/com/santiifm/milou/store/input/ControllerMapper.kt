package com.santiifm.milou.store.input

import android.view.KeyEvent
import com.santiifm.milou.store.state.Button

/**
 * Turns the activity's key events into the store's inputs (pure: the event's numbers in, a [Mapped] out, so it is
 * tested on the JVM). The store consumes every controller key itself, in `Activity.dispatchKeyEvent`, so Compose's
 * focus, touch mode (which the Thor's two screens share) and Android's fallback keys never come into it.
 *
 * - The Odin's buttons come as KEYBOARD|GAMEPAD (0x501), its hat D-pad and left stick as DPAD keys with source
 *   JOYSTICK; both are the controller ([GamepadTextFieldKeys.fromController]).
 * - A keyboard (Megingiard's virtual keyboard is KEYBOARD|DPAD, 0x301; a hardware one) types while the search field
 *   takes text: letters, digits and punctuation as themselves, Del as '\b', Enter as '\n'. Its arrows still move.
 * - The system's Back is B.
 * - A held D-pad's auto-repeats are moves (the views retarget, so holding stays fast); other keys' repeats are
 *   swallowed, so holding A doesn't open a page and then Get.
 * - The up of a key goes where its down went (as the old app's shortcuts paired them): a key whose down the
 *   store took has its up taken too, and nothing else sees half a press.
 */
class ControllerMapper {
    sealed interface Mapped {
        data class Press(val button: Button, val repeat: Boolean) : Mapped
        data class Type(val ch: Char) : Mapped
        /** Taken, nothing to do (an up, a swallowed repeat). */
        data object Consumed : Mapped
        /** Not the store's: the activity passes it on (volume keys...). */
        data object Pass : Mapped
    }

    private val taken = HashSet<Int>()

    /**
     * [unicodeChar]: `KeyEvent.getUnicodeChar(metaState)` (0 when the key types nothing). [acceptsTyping]: the search
     * field takes text now.
     */
    fun onKey(action: Int, keyCode: Int, source: Int, repeatCount: Int, unicodeChar: Int, acceptsTyping: Boolean): Mapped {
        when (action) {
            KeyEvent.ACTION_UP -> return if (taken.remove(keyCode)) Mapped.Consumed else Mapped.Pass
            KeyEvent.ACTION_DOWN -> Unit
            else -> return if (keyCode in taken) Mapped.Consumed else Mapped.Pass
        }
        val controller = GamepadTextFieldKeys.fromController(source)
        val mapped = if (!controller && acceptsTyping) typed(keyCode, unicodeChar) ?: press(keyCode, repeatCount)
        else press(keyCode, repeatCount)
        if (mapped != Mapped.Pass) taken += keyCode
        return mapped
    }

    private fun typed(keyCode: Int, unicodeChar: Int): Mapped? = when (keyCode) {
        KeyEvent.KEYCODE_DEL -> Mapped.Type('\b')
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Mapped.Type('\n')
        else -> {
            val ch = unicodeChar.toChar()
            if (unicodeChar > 0 && !Character.isISOControl(ch) && keyCode !in NOT_TEXT) Mapped.Type(ch) else null
        }
    }

    private fun press(keyCode: Int, repeatCount: Int): Mapped {
        val button = buttonOf(keyCode) ?: return Mapped.Pass
        if (repeatCount > 0) return if (button.isDirection) Mapped.Press(button, repeat = true) else Mapped.Consumed
        return Mapped.Press(button, repeat = false)
    }

    companion object {
        /** Keys that type a character but mean a move or a button here. */
        private val NOT_TEXT = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_TAB,
        )

        fun buttonOf(keyCode: Int): Button? = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> Button.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Button.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> Button.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Button.RIGHT
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Button.A
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> Button.B
            KeyEvent.KEYCODE_BUTTON_X -> Button.X
            KeyEvent.KEYCODE_BUTTON_Y -> Button.Y
            KeyEvent.KEYCODE_BUTTON_L1 -> Button.L1
            KeyEvent.KEYCODE_BUTTON_R1 -> Button.R1
            KeyEvent.KEYCODE_BUTTON_THUMBL -> Button.L3
            KeyEvent.KEYCODE_BUTTON_THUMBR -> Button.R3
            KeyEvent.KEYCODE_BUTTON_SELECT -> Button.SELECT
            KeyEvent.KEYCODE_BUTTON_START -> Button.START
            else -> null
        }
    }
}
