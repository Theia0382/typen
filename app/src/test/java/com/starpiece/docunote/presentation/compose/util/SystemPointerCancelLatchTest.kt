package com.starpiece.docunote.presentation.compose.util

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [SystemPointerCancelLatch] — 끝 콜백이 시스템 터치 취소로 온 것인지의 판별.
 *
 * 래치의 관찰자만 붙인 단독 노드에 실제 터치 주입(`down` · `moveBy` · `up` · `cancel`)을 보내고, 컨트롤의 끝
 * 콜백 자리인 [SystemPointerCancelLatch.takeCancelled] 를 테스트가 **고른 시점**에 부른다. 컨트롤의 끝 콜백이
 * 관찰자의 취소 관찰보다 먼저 오는지 늦게 오는지는 실행 환경의 디스패처에 달려 있어, 슬라이더 실노드 테스트는
 * 그 환경에서 나오는 한 순서만 지난다 — 여기서는 두 순서를 각각 고정한다.
 *
 * 오라클은 각 시점의 판별 결과(참 = 커밋을 건너뜀) 리터럴이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SystemPointerCancelLatchTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val latch = SystemPointerCancelLatch()

    // ── 시스템 취소 — 배달 순서 두 갈래 ─────────────────────────────────────────

    @Test
    fun `끝 콜백이 관찰자의 취소 관찰보다 늦게 오면 남겨 둔 표시로 한 번만 취소다`() {
        setLatchTarget()

        drag()
        composeRule.onNodeWithTag(TARGET).performTouchInput { cancel() }
        composeRule.waitForIdle()

        assertWithMessage("관찰자가 본 취소 뒤의 끝 콜백").that(takeCancelled()).isTrue()
        assertWithMessage("표시는 끝 콜백 한 번에 비워진다").that(takeCancelled()).isFalse()
    }

    @Test
    fun `끝 콜백이 관찰자의 취소 관찰보다 먼저 오면 진행 중 제스처 안의 끝이라 취소고 뒤이은 관찰은 표시를 남기지 않는다`() {
        setLatchTarget()

        drag()
        // 관찰자가 아직 취소도 손 뗌도 보지 않은 때의 끝 콜백 — 자식 노드부터 배달된 취소의 순서.
        assertWithMessage("진행 중 제스처 안의 끝 콜백").that(takeCancelled()).isTrue()

        composeRule.onNodeWithTag(TARGET).performTouchInput { cancel() }
        composeRule.waitForIdle()

        assertWithMessage("이미 취소로 처리된 제스처의 관찰이 다음 끝 콜백을 삼켰다")
            .that(takeCancelled()).isFalse()
    }

    // ── 대조 — 커밋하는 끝 ───────────────────────────────────────────────────

    @Test
    fun `실제 손 뗌 뒤의 끝 콜백은 취소가 아니다`() {
        setLatchTarget()

        drag()
        composeRule.onNodeWithTag(TARGET).performTouchInput { up() }
        composeRule.waitForIdle()

        assertWithMessage("손 뗌 뒤의 끝 콜백").that(takeCancelled()).isFalse()
    }

    @Test
    fun `포인터 제스처 없이 오는 끝 콜백은 취소가 아니다`() {
        setLatchTarget()

        assertWithMessage("포인터 없는 끝 콜백").that(takeCancelled()).isFalse()
    }

    // ── 남는 경로 — 누르기만 한 제스처의 취소 ─────────────────────────────────────

    @Test
    fun `누르기만 한 제스처의 취소 표시는 다음 누름이 지운다`() {
        setLatchTarget()

        composeRule.onNodeWithTag(TARGET).performTouchInput {
            down(center)
            cancel()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TARGET).performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertWithMessage("다음 누름 · 손 뗌 뒤의 끝 콜백").that(takeCancelled()).isFalse()
    }

    @Test
    fun `누르기만 한 제스처가 취소되면 다음 누름 전의 끝 콜백 한 번은 취소로 읽힌다`() {
        setLatchTarget()

        composeRule.onNodeWithTag(TARGET).performTouchInput {
            down(center)
            cancel()
        }
        composeRule.waitForIdle()

        assertWithMessage("다음 누름 전의 끝 콜백(포인터 없는 끝)").that(takeCancelled()).isTrue()
        assertWithMessage("표시는 한 번에 비워진다").that(takeCancelled()).isFalse()
    }

    private fun setLatchTarget() {
        composeRule.setContent {
            Box(latch.modifier.size(200.dp).testTag(TARGET))
        }
        composeRule.waitForIdle()
    }

    /** 누른 뒤 손을 떼지 않고 끈다. */
    private fun drag() {
        composeRule.onNodeWithTag(TARGET).performTouchInput {
            down(center)
            moveBy(Offset(40f, 0f))
        }
        composeRule.waitForIdle()
    }

    private fun takeCancelled(): Boolean = composeRule.runOnIdle { latch.takeCancelled() }

    private companion object {
        const val TARGET = "latchTarget"
    }
}
