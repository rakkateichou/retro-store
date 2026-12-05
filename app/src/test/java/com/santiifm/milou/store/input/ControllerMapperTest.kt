package com.santiifm.milou.store.input

import android.view.KeyEvent
import com.santiifm.milou.store.input.ControllerMapper.Mapped
import com.santiifm.milou.store.state.Button
import org.junit.Assert.assertEquals
import org.junit.Test

class ControllerMapperTest {
    private val mapper = ControllerMapper()

    private fun down(keyCode: Int, source: Int, typing: Boolean = false, repeat: Int = 0, ch: Char = 0.toChar()) =
        mapper.onKey(KeyEvent.ACTION_DOWN, keyCode, source, repeat, ch.code, typing)

    private fun up(keyCode: Int, source: Int) = mapper.onKey(KeyEvent.ACTION_UP, keyCode, source, 0, 0, false)

    @Test
    fun `the Odin's A (KEYBOARD or GAMEPAD) is A, also while search takes text`() {
        assertEquals(Mapped.Press(Button.A, repeat = false), down(KeyEvent.KEYCODE_BUTTON_A, ODIN_BUTTONS))
        assertEquals(Mapped.Consumed, up(KeyEvent.KEYCODE_BUTTON_A, ODIN_BUTTONS))
        assertEquals(Mapped.Press(Button.A, repeat = false), down(KeyEvent.KEYCODE_BUTTON_A, ODIN_BUTTONS, typing = true, ch = 'a'))
    }

    @Test
    fun `the Odin's hat comes as DPAD keys from the JOYSTICK, and moves even while search takes text`() {
        assertEquals(Mapped.Press(Button.UP, repeat = false), down(KeyEvent.KEYCODE_DPAD_UP, JOYSTICK))
        assertEquals(Mapped.Press(Button.LEFT, repeat = false), down(KeyEvent.KEYCODE_DPAD_LEFT, JOYSTICK, typing = true))
    }

    @Test
    fun `a held D-pad's repeats are moves, a held A's are swallowed`() {
        assertEquals(Mapped.Press(Button.RIGHT, repeat = true), down(KeyEvent.KEYCODE_DPAD_RIGHT, JOYSTICK, repeat = 3))
        assertEquals(Mapped.Consumed, down(KeyEvent.KEYCODE_BUTTON_A, ODIN_BUTTONS, repeat = 1))
    }

    @Test
    fun `Megingiard's letters (KEYBOARD or DPAD) type while search takes text`() {
        assertEquals(Mapped.Type('z'), down(KeyEvent.KEYCODE_Z, MEGINGIARD, typing = true, ch = 'z'))
        assertEquals(Mapped.Consumed, up(KeyEvent.KEYCODE_Z, MEGINGIARD))
        assertEquals(Mapped.Type('Z'), down(KeyEvent.KEYCODE_Z, MEGINGIARD, typing = true, ch = 'Z'))
        assertEquals(Mapped.Type(' '), down(KeyEvent.KEYCODE_SPACE, MEGINGIARD, typing = true, ch = ' '))
        assertEquals(Mapped.Type('\b'), down(KeyEvent.KEYCODE_DEL, MEGINGIARD, typing = true))
        assertEquals(Mapped.Type('\n'), down(KeyEvent.KEYCODE_ENTER, MEGINGIARD, typing = true, ch = '\n'))
    }

    @Test
    fun `Megingiard's arrows still move while search takes text`() {
        assertEquals(Mapped.Press(Button.DOWN, repeat = false), down(KeyEvent.KEYCODE_DPAD_DOWN, MEGINGIARD, typing = true))
    }

    @Test
    fun `letters are not the store's when nothing takes text`() {
        assertEquals(Mapped.Pass, down(KeyEvent.KEYCODE_Z, MEGINGIARD, ch = 'z'))
        assertEquals(Mapped.Pass, up(KeyEvent.KEYCODE_Z, MEGINGIARD))
    }

    @Test
    fun `Back is B`() {
        assertEquals(Mapped.Press(Button.B, repeat = false), down(KeyEvent.KEYCODE_BACK, KEYBOARD))
        assertEquals(Mapped.Consumed, up(KeyEvent.KEYCODE_BACK, KEYBOARD))
        assertEquals(Mapped.Press(Button.B, repeat = false), down(KeyEvent.KEYCODE_BUTTON_B, ODIN_BUTTONS))
    }

    @Test
    fun `an up whose down went elsewhere passes on`() {
        assertEquals(Mapped.Pass, up(KeyEvent.KEYCODE_BUTTON_A, ODIN_BUTTONS))
        assertEquals(Mapped.Pass, down(KeyEvent.KEYCODE_VOLUME_UP, KEYBOARD))
        assertEquals(Mapped.Pass, up(KeyEvent.KEYCODE_VOLUME_UP, KEYBOARD))
    }

    companion object {
        /** InputDevice.SOURCE_KEYBOARD | SOURCE_GAMEPAD: the Odin's buttons. */
        const val ODIN_BUTTONS = 0x501
        /** InputDevice.SOURCE_JOYSTICK: the hat and stick's made-up DPAD keys. */
        const val JOYSTICK = 0x01000010
        /** InputDevice.SOURCE_KEYBOARD | SOURCE_DPAD: Megingiard's virtual keyboard. */
        const val MEGINGIARD = 0x301
        const val KEYBOARD = 0x101
    }
}
