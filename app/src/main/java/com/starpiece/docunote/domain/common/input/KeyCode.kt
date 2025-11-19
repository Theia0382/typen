package com.starpiece.docunote.domain.common.input

/**
 * Platform-independent key codes.
 *
 * Replaces android.view.KeyEvent in domain layer by providing
 * only the key codes that Docunote actually uses.
 */
enum class KeyCode {
    ENTER,
    BACKSPACE,
    DELETE,
    ARROW_LEFT,
    ARROW_RIGHT,
    ARROW_UP,
    ARROW_DOWN,
    TAB,
    ESCAPE,
    SPACE,
    UNKNOWN
}
