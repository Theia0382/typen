package com.starpiece.typen.presentation.compose.screens.layers

import android.view.KeyEvent
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import com.starpiece.typen.presentation.compose.screens.input.rotationSnapActive

/**
 * [rotationSnapActive] — 회전 스냅 설정이 켜져 있고 그 프레임 포인터 이벤트에서 Shift 를 누르지 않았을 때만 스냅한다.
 *
 * modifier 는 Android `MotionEvent.metaState` 비트(`KeyEvent.META_*`)로 만든다 — Compose 의 Android 구현이 그 비트를 그대로 싣는다.
 */
class RotationSnapActiveTest {

    private val shift = PointerKeyboardModifiers(KeyEvent.META_SHIFT_ON)
    private val ctrl = PointerKeyboardModifiers(KeyEvent.META_CTRL_ON)

    @Test
    fun `setting on without an event snaps`() {
        assertThat(rotationSnapActive(true, null)).isTrue()
    }

    @Test
    fun `holding shift suspends the snap`() {
        assertThat(rotationSnapActive(true, shift)).isFalse()
    }

    @Test
    fun `other modifiers do not suspend the snap`() {
        assertThat(rotationSnapActive(true, ctrl)).isTrue()
    }

    @Test
    fun `setting off never snaps whatever shift is`() {
        assertThat(rotationSnapActive(false, null)).isFalse()
        assertThat(rotationSnapActive(false, shift)).isFalse()
    }
}
