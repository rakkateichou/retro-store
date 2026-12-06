package com.santiifm.milou.store.input

import android.view.InputDevice
import android.view.KeyEvent as AndroidKeyEvent

/** What a key does on a focused text field: [PASS] leaves it to the field (typing, keyboards). */
internal enum class FieldKey { PASS, UP, DOWN, LEFT, RIGHT, SHOW_KEYBOARD, LEAVE }

/**
 * Milou r: the controller's keys on a focused text field.
 *
 * Compose lets the D-pad out of a text field only for devices that report SOURCE_DPAD. The Thor's Odin Controller
 * doesn't: its buttons come as KEYBOARD|GAMEPAD (0x501), and its hat D-pad and left stick as DPAD keys that Android
 * makes up with source JOYSTICK. The field then took every direction as a caret move, and A as a no-op, so there
 * was no way out with the controller. Keyboards (the IME's own key events, Megingiard's virtual keyboard
 * KEYBOARD|DPAD 0x301) have neither bit and keep editing.
 */
internal object GamepadTextFieldKeys {
    fun fromController(source: Int): Boolean =
        (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK

    fun action(keyCode: Int, source: Int, leaveOnB: Boolean): FieldKey =
        if (!fromController(source)) FieldKey.PASS else when (keyCode) {
            AndroidKeyEvent.KEYCODE_DPAD_UP -> FieldKey.UP
            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> FieldKey.DOWN
            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> FieldKey.LEFT
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> FieldKey.RIGHT
            // A, and the DPAD_CENTER that A and Start fall back to.
            AndroidKeyEvent.KEYCODE_BUTTON_A, AndroidKeyEvent.KEYCODE_DPAD_CENTER -> FieldKey.SHOW_KEYBOARD
            AndroidKeyEvent.KEYCODE_BUTTON_B -> if (leaveOnB) FieldKey.LEAVE else FieldKey.PASS
            else -> FieldKey.PASS // DEL/SPACE (X/Y's fallbacks), BACK, ENTER...
        }
}
