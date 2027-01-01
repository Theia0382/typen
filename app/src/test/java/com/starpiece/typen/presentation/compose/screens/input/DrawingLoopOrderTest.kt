package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.gesture.FingerPenTouch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 그리기 루프([runDrawing])가 처리기를 부르는 순서 — 부른 이름을 적는 가짜 처리기를 실 포인터 입력에 붙인다. 각 처리기가 그 호출에서
 * 하는 일은 처리기 테스트와 실 입력 레이어 테스트가 잰다. 프레임을 소비했는지는 같은 노드에서 루프보다 뒤(Final pass)에 본다.
 *
 * 문서는 400 × 900 px 한 쪽(dpi 160)이고 노드는 600 × 1000 px 라, x 450 은 쪽의 오른쪽 회색이고 y 950 은 문서 밖이다. 시작 창은 100 ms,
 * long-press 는 400 ms 다. 주입한 이동 하나는 16 ms 를 진행한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class DrawingLoopOrderTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val calls = mutableListOf<String>()

    /** 프레임마다 그 이벤트의 모든 포인터가 소비됐는지. 첫 down 의 소비는 부르는 쪽의 일이라 늘 false 다. */
    private val consumed = mutableListOf<Boolean>()
    private var end: DrawPathEnd? = null
    private var restartKey by mutableStateOf(0)

    @Test
    fun `그려서 떼면 시작 - 이동 - 놓음 - 끝`() {
        host(RecordingHandler())
        touch {
            down(Offset(200f, 200f))
            moveTo(Offset(200f, 300f))
            up()
        }
        assertThat(calls).containsExactly("start", "move", "release(null)", "ended").inOrder()
        assertThat(end).isEqualTo(DrawPathEnd.Finished)
    }

    @Test
    fun `시스템 취소는 이동이나 놓음으로 처리하지 않고 거둔다`() {
        host(RecordingHandler())
        touch {
            down(Offset(200f, 200f))
            cancel()
        }
        assertThat(calls).containsExactly("start", "cancel", "ended").inOrder()
        assertThat(end).isEqualTo(DrawPathEnd.Finished)
    }

    @Test
    fun `시작 창 안의 두 번째 손가락은 거두지 않고 넘긴다`() {
        host(RecordingHandler())
        touch {
            down(0, Offset(200f, 200f))
            down(1, Offset(300f, 200f))
            up(1)
            up(0)
        }
        assertThat(calls).containsExactly("start", "yielding", "ended").inOrder()
        assertThat(end).isInstanceOf(DrawPathEnd.YieldToViewport::class.java)
    }

    @Test
    fun `이동으로 창이 닫히는 그리기는 두 번째 손가락을 무시하고 계속 그린다`() {
        host(RecordingHandler())
        touch {
            down(0, Offset(200f, 200f))
            moveTo(0, Offset(200f, 300f))
            down(1, Offset(300f, 200f))
            up(0)
        }
        assertThat(calls).containsExactly("start", "move", "move", "release(null)", "ended").inOrder()
    }

    @Test
    fun `이동으로 창이 닫히지 않는 그리기는 그린 뒤에도 창 시간 안이면 넘긴다`() {
        host(RecordingHandler(moveClosesWindow = false))
        touch {
            down(0, Offset(200f, 200f))
            moveTo(0, Offset(200f, 300f))
            down(1, Offset(300f, 200f))
            up(1)
            up(0)
        }
        assertThat(calls).containsExactly("start", "move", "yielding", "ended").inOrder()
    }

    @Test
    fun `입력 코루틴이 취소되면 거둔다`() {
        host(RecordingHandler())
        touch { down(Offset(200f, 200f)) }
        restart()
        assertThat(calls).containsExactly("start", "cancel", "ended").inOrder()
    }

    @Test
    fun `잉크로 정해진 프레임에 한 번만 알리고 그 프레임의 이동보다 먼저다`() {
        host(RecordingHandler(), judged = true)
        touch {
            down(Offset(200f, 200f))
            moveTo(Offset(200f, 201f))
            moveTo(Offset(200f, 300f))
            moveTo(Offset(200f, 400f))
            up()
        }
        assertThat(calls)
            .containsExactly("start", "move", "inkDecided", "move", "move", "release(INK)", "ended").inOrder()
    }

    @Test
    fun `tap 을 엔진에 넘기는 그리기는 놓음 없이 거두고 넘긴다`() {
        host(RecordingHandler(), judged = true)
        tap()
        assertThat(calls).containsExactly("start", "withdraw", "ended").inOrder()
        assertThat(end).isInstanceOf(DrawPathEnd.Tap::class.java)
    }

    @Test
    fun `tap 을 넘기지 않는 그리기는 tap 판정이 든 놓음을 받는다`() {
        host(RecordingHandler(tapGoesToEngine = false), judged = true)
        tap()
        assertThat(calls).containsExactly("start", "release(TAP)", "ended").inOrder()
        assertThat(end).isEqualTo(DrawPathEnd.Finished)
    }

    @Test
    fun `정지한 long-press 는 엔진에 넘긴다`() {
        host(RecordingHandler(), judged = true)
        holdPastLongPress()
        assertThat(calls).containsExactly("start", "longPress", "ended").inOrder()
        assertThat(end).isEqualTo(DrawPathEnd.LongPress)
    }

    @Test
    fun `나머지를 흡수하는 long-press 는 이어진 이동을 처리기에 주지 않는다`() {
        host(RecordingHandler(longPressEnd = LongPressEnd.AbsorbRest), judged = true)
        holdPastLongPress()
        assertThat(end).isNull()
        touch {
            moveTo(Offset(200f, 400f))
            up()
        }
        assertThat(calls).containsExactly("start", "longPress", "ended").inOrder()
        assertThat(end).isEqualTo(DrawPathEnd.Finished)
    }

    @Test
    fun `흡수하는 중에 입력 코루틴이 취소돼도 거두지 않는다`() {
        host(RecordingHandler(longPressEnd = LongPressEnd.AbsorbRest), judged = true)
        holdPastLongPress()
        restart()
        assertThat(calls).containsExactly("start", "longPress", "ended").inOrder()
    }

    @Test
    fun `쪽 옆 회색에서 시작하면 쪽 밖 tap 을 알린 뒤 추가 처분만 부른다`() {
        host(RecordingHandler())
        touch {
            down(Offset(450f, 200f))
            up()
        }
        assertThat(calls).containsExactly("onTapOutsidePage", "startedOutside").inOrder()
    }

    @Test
    fun `문서 밖에서 시작하면 쪽 밖 tap 은 알리지 않는다`() {
        host(RecordingHandler())
        touch {
            down(Offset(200f, 950f))
            up()
        }
        assertThat(calls).containsExactly("startedOutside")
    }

    @Test
    fun `처분을 미루는 그리기는 회색의 두 손가락을 처분 없이 넘긴다`() {
        host(RecordingHandler(outsideStart = OutsideStart.DeferForTwoFingers))
        touch {
            down(0, Offset(450f, 200f))
            down(1, Offset(500f, 200f))
            up(1)
            up(0)
        }
        assertThat(calls).isEmpty()
        assertThat(end).isInstanceOf(DrawPathEnd.YieldToViewport::class.java)
    }

    @Test
    fun `이동과 놓음은 소비한다`() {
        host(RecordingHandler())
        touch {
            down(Offset(200f, 200f))
            moveTo(Offset(200f, 300f))
            up()
        }
        assertThat(consumed).containsExactly(false, true, true).inOrder()
    }

    @Test
    fun `엔진에 넘기는 tap 의 손 뗌은 소비하지 않는다`() {
        host(RecordingHandler(), judged = true)
        tap()
        assertThat(consumed).containsExactly(false, false).inOrder()
    }

    @Test
    fun `엔진에 넘기는 두 번째 손가락 프레임은 소비하지 않는다`() {
        host(RecordingHandler())
        touch {
            down(0, Offset(200f, 200f))
            down(1, Offset(300f, 200f))
        }
        assertThat(consumed).containsExactly(false, false).inOrder()
    }

    @Test
    fun `처분을 미루는 동안은 소비하고 창이 닫힌 프레임은 소비하지 않는다`() {
        host(RecordingHandler(outsideStart = OutsideStart.DeferForTwoFingers))
        touch {
            down(Offset(450f, 200f))
            moveTo(Offset(451f, 200f))
            advanceEventTime(150L)
            moveTo(Offset(452f, 200f))
        }
        assertThat(calls).containsExactly("onTapOutsidePage", "startedOutside").inOrder()
        assertThat(consumed).containsExactly(false, true, false).inOrder()
    }

    private fun tap() = touch {
        down(Offset(200f, 200f))
        up()
    }

    private fun holdPastLongPress() {
        touch { down(Offset(200f, 200f)) }
        composeTestRule.mainClock.advanceTimeBy(LONG_PRESS_MILLIS + 50L)
        composeTestRule.waitForIdle()
    }

    private fun restart() {
        restartKey++
        composeTestRule.waitForIdle()
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeTestRule.onNodeWithTag(TAG).performTouchInput(block)
        composeTestRule.waitForIdle()
    }

    private fun host(handler: DrawingHandler, judged: Boolean = false) {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        val mapping = testMapping({ document }, ViewportManagerImpl(PageFlowAxis.VERTICAL), dpi = 160f)
        composeTestRule.setContent {
            val density = LocalDensity.current
            val modifier = with(density) { Modifier.size(600f.toDp(), 1000f.toDp()) }
            Box(
                modifier.testTag(TAG).pointerInput(restartKey) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        end = runDrawing(
                            firstDown = firstDown,
                            handler = handler,
                            mapping = mapping,
                            touchSlop = Px(TOUCH_SLOP_PX),
                            judge = if (judged) FingerPenJudge(firstDown, Px(TOUCH_SLOP_PX), LONG_PRESS_MILLIS) else null,
                            onTapOutsidePage = { calls += "onTapOutsidePage" }
                        )
                    }
                }.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            consumed += awaitPointerEvent(PointerEventPass.Final).changes.all { it.isConsumed }
                        }
                    }
                }
            )
        }
    }

    private inner class RecordingHandler(
        override val moveClosesWindow: Boolean = true,
        override val outsideStart: OutsideStart = OutsideStart.Settle,
        override val tapGoesToEngine: Boolean = true,
        private val longPressEnd: LongPressEnd = LongPressEnd.HandToEngine
    ) : DrawingHandler {
        override val log = DrawingLogText(path = "test", gate = "test", yielded = null, cancelled = null)

        override fun start(hit: PageLocalHit, sample: DrawingSample, undecided: Boolean) {
            calls += "start"
        }

        override fun move(sample: DrawingSample) {
            calls += "move"
        }

        override fun inkDecided(sample: DrawingSample) {
            calls += "inkDecided"
        }

        override fun release(sample: DrawingSample, verdict: FingerPenTouch.Verdict?) {
            calls += "release($verdict)"
        }

        override fun longPress(): LongPressEnd {
            calls += "longPress"
            return longPressEnd
        }

        override fun withdraw() {
            calls += "withdraw"
        }

        override fun yielding() {
            calls += "yielding"
        }

        override fun cancel() {
            calls += "cancel"
        }

        override fun startedOutside() {
            calls += "startedOutside"
        }

        override fun ended() {
            calls += "ended"
        }
    }

    private companion object {
        const val TAG = "drawing"
        const val TOUCH_SLOP_PX = 18f
        const val LONG_PRESS_MILLIS = 400L
    }
}
