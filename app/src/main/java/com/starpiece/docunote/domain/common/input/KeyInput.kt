package com.starpiece.docunote.domain.common.input

/**
 * Platform-independent key input event.
 *
 * Encapsulates keyboard input information without Android Framework dependencies.
 * This replaces android.view.KeyEvent in the domain layer.
 *
 * @param keyCode The key code
 * @param unicodeChar The character produced by this key (null if not a character key)
 * @param isShiftPressed Whether shift key is pressed
 * @param isCtrlPressed Whether control key is pressed
 * @param isAltPressed Whether alt key is pressed
 */
data class KeyInput(
    val keyCode: KeyCode,
    val unicodeChar: Char? = null,
    val isShiftPressed: Boolean = false,
    val isCtrlPressed: Boolean = false,
    val isAltPressed: Boolean = false
)
