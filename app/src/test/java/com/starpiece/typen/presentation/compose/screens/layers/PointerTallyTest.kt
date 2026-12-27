package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.input.countedTouchCount
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [countedTouchCount] — 두 손가락 판정이 세는 Touch 포인터 수. 추적 포인터(id 0)가 스타일러스 · 지우개 종류로 눌려 있으면 0,
 * 그 밖은 눌린 Touch 포인터 수다.
 *
 * | 추적 포인터 | 함께 눌린 포인터 | 기대 |
 * |---|---|---|
 * | 마우스 눌림 | Touch 2 | 2 (마우스 추적 중 손가락은 센다) |
 * | 스타일러스 눌림 | Touch 2 | 0 |
 * | 지우개 눌림 | Touch 2 | 0 |
 * | 스타일러스 떨어짐 | Touch 2 | 2 (떨어진 뒤 남은 손가락은 센다) |
 * | Touch | 스타일러스 눌림 + Touch 1 | 2 (Touch 추적 — 스타일러스는 Touch 가 아니라 세지 않음) |
 * | 프레임에 없음 | Touch 2 | 2 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PointerTallyTest : BaseTest() {

    private val tracked = PointerId(0L)

    @Test
    fun `마우스가 눌린 동안 손가락은 센다`() {
        assertThat(frame(change(0, PointerType.Mouse), touch(1), touch(2)).countedTouchCount(tracked)).isEqualTo(2)
    }

    @Test
    fun `스타일러스가 눌린 동안 손가락은 세지 않는다`() {
        assertThat(frame(change(0, PointerType.Stylus), touch(1), touch(2)).countedTouchCount(tracked)).isEqualTo(0)
    }

    @Test
    fun `지우개가 눌린 동안 손가락은 세지 않는다`() {
        assertThat(frame(change(0, PointerType.Eraser), touch(1), touch(2)).countedTouchCount(tracked)).isEqualTo(0)
    }

    @Test
    fun `스타일러스가 떨어진 프레임의 손가락은 센다`() {
        assertThat(
            frame(change(0, PointerType.Stylus, pressed = false), touch(1), touch(2)).countedTouchCount(tracked)
        ).isEqualTo(2)
    }

    @Test
    fun `손가락 추적 중 닿은 스타일러스는 세지 않고 손가락만 센다`() {
        assertThat(
            frame(change(0, PointerType.Touch), change(1, PointerType.Stylus), touch(2)).countedTouchCount(tracked)
        ).isEqualTo(2)
    }

    @Test
    fun `추적 포인터가 프레임에 없으면 눌린 손가락 수 그대로다`() {
        assertThat(frame(touch(1), touch(2)).countedTouchCount(tracked)).isEqualTo(2)
    }

    private fun frame(vararg changes: PointerInputChange) = PointerEvent(changes.toList())

    private fun touch(id: Long) = change(id, PointerType.Touch)

    private fun change(id: Long, type: PointerType, pressed: Boolean = true) = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 116L,
        position = Offset(10f * (id + 1), 20f),
        pressed = pressed,
        previousUptimeMillis = 100L,
        previousPosition = Offset(10f * (id + 1), 20f),
        previousPressed = true,
        isInitiallyConsumed = false,
        type = type
    )
}
