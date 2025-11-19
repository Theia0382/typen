package com.starpiece.docunote.presentation.utils

import android.view.KeyEvent
import com.starpiece.docunote.domain.common.input.KeyCode
import com.starpiece.docunote.domain.common.input.KeyInput

/**
 * Converts Android [KeyEvent] to domain [KeyInput].
 *
 * This is the boundary between Android Framework (presentation layer)
 * and domain layer. The domain layer only knows about [KeyInput].
 */
fun KeyEvent.toKeyInput(): KeyInput {
    val keyCode = when (this.keyCode) {
        KeyEvent.KEYCODE_ENTER -> KeyCode.ENTER
        KeyEvent.KEYCODE_DEL -> KeyCode.BACKSPACE
        KeyEvent.KEYCODE_FORWARD_DEL -> KeyCode.DELETE
        KeyEvent.KEYCODE_DPAD_LEFT -> KeyCode.ARROW_LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> KeyCode.ARROW_RIGHT
        KeyEvent.KEYCODE_DPAD_UP -> KeyCode.ARROW_UP
        KeyEvent.KEYCODE_DPAD_DOWN -> KeyCode.ARROW_DOWN
        KeyEvent.KEYCODE_TAB -> KeyCode.TAB
        KeyEvent.KEYCODE_ESCAPE -> KeyCode.ESCAPE
        KeyEvent.KEYCODE_SPACE -> KeyCode.SPACE
        else -> KeyCode.UNKNOWN
    }

    return KeyInput(
        keyCode = keyCode,
        unicodeChar = if (this.unicodeChar != 0) this.unicodeChar.toChar() else null,
        isShiftPressed = this.isShiftPressed,
        isCtrlPressed = this.isCtrlPressed,
        isAltPressed = this.isAltPressed
    )
}
