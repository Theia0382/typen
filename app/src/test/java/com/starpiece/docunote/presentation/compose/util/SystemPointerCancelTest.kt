package com.starpiece.docunote.presentation.compose.util

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [isSystemPointerCancel] — 시스템 터치 취소의 판별.
 *
 * # 필드 legs
 *
 * 변화를 직접 만들어 판정식만 잰다. "합성 취소" 변화는 Compose 가 취소에서 만드는 것과 같은 필드다:
 * `pressed = false` · `previousPressed = true` · 위치 · 시각 불변 · `isInitiallyConsumed = true`.
 *
 * # 실노드 탐침 legs
 *
 * 단독 노드의 `pointerInput` 이 받는 이벤트마다 판정 결과를 기록하고, 테스트 터치 주입의 `cancel()` 이 실제로
 * "소비된 떨어짐" 으로 도착하는지 확인한다 — 편집 캔버스 · 팔레트 · 슬라이더의 취소 가드가 모두 이 주입을
 * 쓰므로, 그 가드들보다 먼저 주입 경로를 확정한다. 대조로 `up()` 은 거짓, 두 포인터 중 하나만 떼면 거짓이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SystemPointerCancelTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    // ── 필드 legs ────────────────────────────────────────────────────────────

    @Test
    fun `합성 취소 - 떨어짐이 이미 소비된 한 포인터는 시스템 취소다`() {
        val event = PointerEvent(listOf(syntheticCancel(id = 1L)))

        assertThat(event.isSystemPointerCancel()).isTrue()
    }

    @Test
    fun `실제 손 뗌 - 소비되지 않은 떨어짐은 시스템 취소가 아니다`() {
        val event = PointerEvent(listOf(realUp(id = 1L)))

        assertThat(event.isSystemPointerCancel()).isFalse()
    }

    @Test
    fun `아직 눌린 포인터가 있으면 시스템 취소가 아니다`() {
        val event = PointerEvent(listOf(syntheticCancel(id = 1L), stillPressed(id = 2L)))

        assertThat(event.isSystemPointerCancel()).isFalse()
    }

    @Test
    fun `포인터가 하나도 없으면 시스템 취소가 아니다`() {
        assertThat(PointerEvent(emptyList()).isSystemPointerCancel()).isFalse()
    }

    @Test
    fun `직전에 눌리지 않은 hover 포인터가 함께 실려도 합성 취소가 하나 있으면 시스템 취소다`() {
        val event = PointerEvent(listOf(hoverNotPressed(id = 2L), syntheticCancel(id = 1L)))

        assertThat(event.isSystemPointerCancel()).isTrue()
    }

    @Test
    fun `직전에 눌리지 않은 hover 포인터만 있으면 시스템 취소가 아니다`() {
        val event = PointerEvent(listOf(hoverNotPressed(id = 2L)))

        assertThat(event.isSystemPointerCancel()).isFalse()
    }

    // ── 실노드 탐침 legs ─────────────────────────────────────────────────────

    @Test
    fun `탐침 - 테스트 주입의 cancel 은 마지막 이벤트에서만 시스템 취소로 도착한다`() {
        val recorded = mutableListOf<Boolean>()
        setProbe(recorded)

        composeRule.onNodeWithTag(PROBE).performTouchInput {
            down(Offset(100f, 100f))
            moveBy(Offset(40f, 0f))
            cancel()
        }
        composeRule.waitForIdle()

        assertThat(recorded.size).isAtLeast(3)
        assertThat(recorded.last()).isTrue()
        assertThat(recorded.dropLast(1)).doesNotContain(true)
    }

    @Test
    fun `탐침 대조 - 테스트 주입의 up 은 시스템 취소가 아니다`() {
        val recorded = mutableListOf<Boolean>()
        setProbe(recorded)

        composeRule.onNodeWithTag(PROBE).performTouchInput {
            down(Offset(100f, 100f))
            moveBy(Offset(40f, 0f))
            up()
        }
        composeRule.waitForIdle()

        assertThat(recorded.size).isAtLeast(3)
        assertThat(recorded).doesNotContain(true)
    }

    @Test
    fun `탐침 대조 - 두 포인터 중 하나만 떼면 그 이벤트는 시스템 취소가 아니다`() {
        val recorded = mutableListOf<Boolean>()
        setProbe(recorded)

        composeRule.onNodeWithTag(PROBE).performTouchInput {
            down(0, Offset(100f, 100f))
            down(1, Offset(200f, 100f))
            up(1)
        }
        composeRule.waitForIdle()

        assertThat(recorded.size).isAtLeast(3)
        assertThat(recorded).doesNotContain(true)
    }

    // ── 헬퍼 ────────────────────────────────────────────────────────────────

    private fun setProbe(recorded: MutableList<Boolean>) {
        composeRule.setContent {
            Box(
                modifier = Modifier
                    .size(400.dp)
                    .testTag(PROBE)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                recorded += awaitPointerEvent().isSystemPointerCancel()
                            }
                        }
                    }
            )
        }
    }

    private fun syntheticCancel(id: Long) = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 100L,
        position = Offset(10f, 20f),
        pressed = false,
        previousUptimeMillis = 100L,
        previousPosition = Offset(10f, 20f),
        previousPressed = true,
        isInitiallyConsumed = true
    )

    private fun realUp(id: Long) = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 116L,
        position = Offset(14f, 20f),
        pressed = false,
        previousUptimeMillis = 100L,
        previousPosition = Offset(10f, 20f),
        previousPressed = true,
        isInitiallyConsumed = false
    )

    private fun stillPressed(id: Long) = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 116L,
        position = Offset(50f, 20f),
        pressed = true,
        previousUptimeMillis = 100L,
        previousPosition = Offset(50f, 20f),
        previousPressed = true,
        isInitiallyConsumed = false
    )

    private fun hoverNotPressed(id: Long) = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = 100L,
        position = Offset(70f, 20f),
        pressed = false,
        previousUptimeMillis = 100L,
        previousPosition = Offset(70f, 20f),
        previousPressed = false,
        isInitiallyConsumed = false
    )

    private companion object {
        const val PROBE = "systemPointerCancelProbe"
    }
}
