package com.starpiece.typen.presentation.compose.screens.layers

import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.Page
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.PageMargins
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.domain.handwriting.model.PenType
import com.starpiece.typen.domain.handwriting.model.StrokePoint
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 다중 포인터 셈법 — 두 손가락 판정은 세는 Touch 포인터 수로 하고(추적 포인터가 스타일러스 · 지우개 입력으로 눌린 동안은 0),
 * 위치는 첫 down 포인터(추적 포인터)에서 읽는다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 Compose 호스트 view 에 [MotionEvent] 를 직접 dispatch 한다 —
 * Compose 테스트 주입기는 포인터마다 도구 종류를 정할 수 없어(모두 Touch) 스타일러스와 손가락을 한 이벤트에 섞지 못한다.
 * 문서는 A5 한 장(여백 0)이고 dpi 72 라 1 px = 12,700 EMU 다. viewport 는 실 [ViewportManagerImpl] 로 제한하고,
 * 변형 콜백이 준 상태를 다음 프레임의 현재 상태로 되먹인다.
 *
 * | 테스트 | 입력 | 기대 |
 * |---|---|---|
 * | 스타일러스 + 손바닥 | 스타일러스 획 중 손가락 하나가 닿아 머문다 | 획이 끝까지 그려져 확정, 취소 0, 점 좌표는 스타일러스 것 |
 * | 손가락 이동 + 스타일러스 합류 | 텍스트 모드 한 손가락 pan 중 스타일러스가 닿아 손가락과의 거리를 바꾸며 움직인다 | 배율 1 유지, 스타일러스 합류 뒤 손가락 이동에도 pan 콜백 |
 * | 스타일러스 + 두 손가락 | 스타일러스 획 중 손가락 둘이 닿아 벌어진다 | 손가락을 세지 않는다 — 획 취소 0 · 확정 1, viewport 변형 0, 점 x 는 스타일러스 것 |
 * | 지우개 끝 + 두 손가락 | 지우개 끝으로 지우는 중 손가락 둘 | 손가락을 세지 않는다 — 합류 뒤 지우개 끝 점 (100, 200) px 에서 지우기, viewport 변형 0 |
 * | 도형 도구 + 스타일러스 + 두 손가락 | 스타일러스로 도형을 긋는 중 손가락 둘 | 도형 취소 0 · 확정 1, viewport 변형 0 |
 * | 도형 도구 + 마우스 + 두 손가락 | 마우스로 도형을 200 ms 넘게 · slop 넘게 긋는 중 손가락 둘 | 손가락이었다면 시작 창이 닫힌 때지만 마우스는 언제나 양보한다 — 도형 취소 1 · 확정 0, viewport 변형 |
 * | 도형 도구 + 마우스 (대조) | 같은 긋기를 손가락 없이 뗀다 | 도형 취소 0 · 확정 1, viewport 변형 0 |
 * | 스타일러스로 회색을 누른 채 두 손가락 | 페이지 밖 회색에서 스타일러스가 눌린 채(그리기 시작 게이트 미통과) 손가락 둘이 벌어진다 | viewport 변형 0 — 스타일러스가 눌린 동안은 진행 조작이 없어도 손가락을 세지 않는다 |
 * | 첫 프레임 두 손가락 (손가락-펜 · 도형 도구) | 입력 계층이 처음 받는 프레임에 손가락 둘이 이미 눌려 있다 | viewport 변형, 그리기 시작 0 |
 *
 * 마지막 행의 입력은 `ACTION_DOWN` 없이 `ACTION_POINTER_DOWN`(포인터 둘)로 시작하는 합성 스트림이다 — `ACTION_DOWN` 은 포인터
 * 하나만 싣고 Compose 는 MotionEvent 하나를 포인터 이벤트 하나로 옮기므로, 정상 스트림에서는 입력 계층의 첫 프레임에 두 포인터가
 * 눌려 있을 수 없다. 이 합성 스트림이 첫 프레임 동시 두 손가락 처분(진입 라우팅보다 먼저 엔진 펌프)을 구동하는 유일한 입력이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class PointerKindTallyRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    private val transforms = mutableListOf<TransformState>()
    private var transformState = TransformState.IDENTITY
    private lateinit var hostView: View

    @Test
    fun `스타일러스 획 중 손바닥 하나는 획을 끊지 않고 위치에도 섞이지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val points = mutableListOf<StrokePoint>()
        every { hw.continueLiveStroke(capture(points)) } returns Unit
        host(hw, fingerAsPen = false)

        val stylus = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_STYLUS)
        val palm = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        down(stylus at (100f to 100f))
        // 손바닥이 닿는다 — 스타일러스는 pointer index 0 에 남는다(먼저 닿은 포인터). index 0 의 도구 종류가 바뀌면
        //   Compose 가 입력 장치 전환으로 보고 gesture 를 취소하므로(AndroidComposeView 의 장치 변경 판정), 실기기와 같은 순서로 둔다.
        pointerDown(listOf(stylus at (100f to 100f), palm at (300f to 500f)), actionIndex = 1)
        move(listOf(stylus at (100f to 150f), palm at (300f to 500f)))
        move(listOf(stylus at (100f to 200f), palm at (302f to 501f)))
        pointerUp(listOf(stylus at (100f to 200f), palm at (302f to 501f)), actionIndex = 0)
        up(palm at (302f to 501f))

        verify(exactly = 0) { hw.cancelLiveStroke() }
        verify(exactly = 1) { hw.endLiveStroke(any(), any(), any()) }
        assertWithMessage("획 점이 스타일러스 x(100 px = 1,270,000 EMU)만 가져야 한다 — 손바닥 위치가 섞였다")
            .that(points.map { it.x }.distinct()).containsExactly(1_270_000L)
        assertThat(points.map { it.y }).containsAtLeast(1_905_000L, 2_540_000L).inOrder()
    }

    @Test
    fun `스타일러스 획 중 두 손가락은 세지 않고 획이 이어진다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val points = mutableListOf<StrokePoint>()
        every { hw.continueLiveStroke(capture(points)) } returns Unit
        host(hw, fingerAsPen = false)

        val stylus = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_STYLUS)
        val f1 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 2, tool = MotionEvent.TOOL_TYPE_FINGER)
        down(stylus at (100f to 100f))
        move(listOf(stylus at (100f to 120f)))
        pointerDown(listOf(stylus at (100f to 120f), f1 at (250f to 300f)), actionIndex = 1)
        pointerDown(listOf(stylus at (100f to 120f), f1 at (250f to 300f), f2 at (350f to 300f)), actionIndex = 2)
        move(listOf(stylus at (100f to 150f), f1 at (200f to 300f), f2 at (400f to 300f)))
        move(listOf(stylus at (100f to 200f), f1 at (150f to 300f), f2 at (450f to 300f)))
        pointerUp(listOf(stylus at (100f to 200f), f1 at (150f to 300f), f2 at (450f to 300f)), actionIndex = 2)
        pointerUp(listOf(stylus at (100f to 200f), f1 at (150f to 300f)), actionIndex = 1)
        up(stylus at (100f to 200f))

        verify(exactly = 0) { hw.cancelLiveStroke() }
        verify(exactly = 1) { hw.endLiveStroke(any(), any(), any()) }
        assertWithMessage("스타일러스가 눌린 동안 손가락 둘이 viewport 를 움직였다").that(transforms).isEmpty()
        assertWithMessage("획 점이 스타일러스 x(100 px = 1,270,000 EMU)만 가져야 한다 — 손가락 위치가 섞였다")
            .that(points.map { it.x }.distinct()).containsExactly(1_270_000L)
        // 손가락 합류 뒤 스타일러스 점 — y 150 · 200 px = 1,905,000 · 2,540,000 EMU.
        assertThat(points.map { it.y }).containsAtLeast(1_905_000L, 2_540_000L).inOrder()
    }

    @Test
    fun `지우개 끝으로 지우는 중 두 손가락은 세지 않고 지우기가 이어진다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, fingerAsPen = false)

        val eraser = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_ERASER)
        val f1 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 2, tool = MotionEvent.TOOL_TYPE_FINGER)
        down(eraser at (100f to 100f))
        move(listOf(eraser at (100f to 120f)))
        pointerDown(listOf(eraser at (100f to 120f), f1 at (250f to 300f)), actionIndex = 1)
        pointerDown(listOf(eraser at (100f to 120f), f1 at (250f to 300f), f2 at (350f to 300f)), actionIndex = 2)
        move(listOf(eraser at (100f to 200f), f1 at (200f to 300f), f2 at (400f to 300f)))
        pointerUp(listOf(eraser at (100f to 200f), f1 at (200f to 300f), f2 at (400f to 300f)), actionIndex = 2)
        pointerUp(listOf(eraser at (100f to 200f), f1 at (200f to 300f)), actionIndex = 1)
        up(eraser at (100f to 200f))

        // 손가락 합류 뒤 지우개 끝 점 (100, 200) px = (1,270,000, 2,540,000) EMU 에서 지운다.
        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), 1_270_000L, 2_540_000L, any()) }
        assertWithMessage("지우개 끝이 눌린 동안 손가락 둘이 viewport 를 움직였다").that(transforms).isEmpty()
    }

    @Test
    fun `지우개 끝으로 지우다 손가락 둘을 댄 채 펜을 먼저 떼도 문지르기 끝을 한 번 알린다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, fingerAsPen = false)

        val eraser = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_ERASER)
        val f1 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 2, tool = MotionEvent.TOOL_TYPE_FINGER)
        down(eraser at (100f to 100f))
        move(listOf(eraser at (100f to 120f)))
        pointerDown(listOf(eraser at (100f to 120f), f1 at (250f to 300f)), actionIndex = 1)
        pointerDown(listOf(eraser at (100f to 120f), f1 at (250f to 300f), f2 at (350f to 300f)), actionIndex = 2)
        // 펜을 먼저 뗀다 — 손가락 둘은 남는다.
        pointerUp(listOf(eraser at (100f to 120f), f1 at (250f to 300f), f2 at (350f to 300f)), actionIndex = 0)
        move(listOf(f1 at (200f to 300f), f2 at (400f to 300f)))
        pointerUp(listOf(f1 at (200f to 300f), f2 at (400f to 300f)), actionIndex = 1)
        up(f1 at (200f to 300f))

        // 지운 프레임이 있었고, 끝 경로와 무관하게 문지르기 끝은 마지막 지움 뒤에 한 번이다.
        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 1) { hw.endErasing() }
        verifyOrder {
            hw.eraseStrokeElementsAt(any(), 1_270_000L, 1_524_000L, any())
            hw.endErasing()
        }
    }

    @Test
    fun `도형 도구에서 스타일러스로 긋는 중 두 손가락은 세지 않고 도형을 확정한다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(mockk(relaxed = true), fingerAsPen = false, inputMode = InputMode.ShapeDrawing, sv = sv)

        val stylus = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_STYLUS)
        val f1 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 2, tool = MotionEvent.TOOL_TYPE_FINGER)
        down(stylus at (100f to 100f))
        move(listOf(stylus at (100f to 150f)))
        pointerDown(listOf(stylus at (100f to 150f), f1 at (250f to 300f)), actionIndex = 1)
        pointerDown(listOf(stylus at (100f to 150f), f1 at (250f to 300f), f2 at (350f to 300f)), actionIndex = 2)
        move(listOf(stylus at (100f to 200f), f1 at (200f to 300f), f2 at (400f to 300f)))
        pointerUp(listOf(stylus at (100f to 200f), f1 at (200f to 300f), f2 at (400f to 300f)), actionIndex = 2)
        pointerUp(listOf(stylus at (100f to 200f), f1 at (200f to 300f)), actionIndex = 1)
        up(stylus at (100f to 200f))

        verify(exactly = 0) { sv.cancelDrawing() }
        verify(exactly = 1) { sv.commitShape() }
        assertWithMessage("스타일러스가 눌린 동안 손가락 둘이 viewport 를 움직였다").that(transforms).isEmpty()
    }

    @Test
    fun `도형 도구에서 마우스로 한참 그은 뒤 닿은 두 손가락에는 도형을 거두고 양보한다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(mockk(relaxed = true), fingerAsPen = false, inputMode = InputMode.ShapeDrawing, sv = sv)

        val mouse = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_MOUSE)
        val f1 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 2, tool = MotionEvent.TOOL_TYPE_FINGER)
        down(mouse at (100f to 100f))
        eventTime += 200L
        move(listOf(mouse at (100f to 200f)))
        verify(exactly = 1) { sv.startDrawing(any(), any()) }
        verify(exactly = 0) { sv.cancelDrawing() }
        pointerDown(listOf(mouse at (100f to 200f), f1 at (250f to 300f)), actionIndex = 1)
        pointerDown(listOf(mouse at (100f to 200f), f1 at (250f to 300f), f2 at (350f to 300f)), actionIndex = 2)
        move(listOf(mouse at (100f to 200f), f1 at (200f to 300f), f2 at (400f to 300f)))
        pointerUp(listOf(mouse at (100f to 200f), f1 at (200f to 300f), f2 at (400f to 300f)), actionIndex = 2)
        pointerUp(listOf(mouse at (100f to 200f), f1 at (200f to 300f)), actionIndex = 1)
        up(mouse at (100f to 200f))

        verify(exactly = 1) { sv.cancelDrawing() }
        verify(exactly = 0) { sv.commitShape() }
        assertWithMessage("두 손가락이 viewport 로 이어지지 않았다").that(transforms).isNotEmpty()
    }

    @Test
    fun `대조 - 도형 도구에서 마우스로 그어 떼면 도형을 확정한다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(mockk(relaxed = true), fingerAsPen = false, inputMode = InputMode.ShapeDrawing, sv = sv)

        val mouse = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_MOUSE)
        down(mouse at (100f to 100f))
        eventTime += 200L
        move(listOf(mouse at (100f to 200f)))
        up(mouse at (100f to 200f))

        verify(exactly = 0) { sv.cancelDrawing() }
        verify(exactly = 1) { sv.commitShape() }
        assertThat(transforms).isEmpty()
    }

    @Test
    fun `손가락-펜 첫 프레임에 이미 두 손가락이면 획을 시작하지 않고 viewport 로 간다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, fingerAsPen = true)

        firstFrameTwoFingers()

        verify(exactly = 0) { hw.startLiveStroke(any(), any()) }
        assertWithMessage("첫 프레임 두 손가락이 viewport 로 가지 않았다").that(transforms).isNotEmpty()
    }

    @Test
    fun `도형 도구 첫 프레임에 이미 두 손가락이면 도형을 시작하지 않고 viewport 로 간다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(mockk(relaxed = true), fingerAsPen = false, inputMode = InputMode.ShapeDrawing, sv = sv)

        firstFrameTwoFingers()

        verify(exactly = 0) { sv.startDrawing(any(), any()) }
        assertWithMessage("첫 프레임 두 손가락이 viewport 로 가지 않았다").that(transforms).isNotEmpty()
    }

    @Test
    fun `스타일러스로 페이지 밖 회색을 누른 채 닿은 두 손가락은 viewport 로 잇지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(hw, fingerAsPen = false)

        val stylus = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_STYLUS)
        val f1 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 2, tool = MotionEvent.TOOL_TYPE_FINGER)
        // 페이지(A5 폭 약 420 px) 오른쪽 회색 — 그리기 시작 게이트가 획을 시작하지 않는다.
        down(stylus at (500f to 300f))
        pointerDown(listOf(stylus at (500f to 300f), f1 at (250f to 300f)), actionIndex = 1)
        pointerDown(listOf(stylus at (500f to 300f), f1 at (250f to 300f), f2 at (350f to 300f)), actionIndex = 2)
        move(listOf(stylus at (500f to 300f), f1 at (200f to 300f), f2 at (400f to 300f)))
        move(listOf(stylus at (500f to 300f), f1 at (150f to 300f), f2 at (450f to 300f)))
        pointerUp(listOf(stylus at (500f to 300f), f1 at (150f to 300f), f2 at (450f to 300f)), actionIndex = 2)
        pointerUp(listOf(stylus at (500f to 300f), f1 at (150f to 300f)), actionIndex = 1)
        up(stylus at (500f to 300f))

        verify(exactly = 0) { hw.startLiveStroke(any(), any()) }
        assertWithMessage("스타일러스가 눌린 동안 손가락 둘이 viewport 를 움직였다").that(transforms).isEmpty()
    }

    @Test
    fun `손가락 pan 중 닿은 스타일러스는 두 손가락으로 세지 않는다`() {
        host(mockk(relaxed = true), fingerAsPen = false)

        val finger = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_FINGER)
        val stylus = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_STYLUS)
        down(finger at (200f to 900f))
        move(listOf(finger at (200f to 850f)))
        move(listOf(finger at (200f to 800f)))
        pointerDown(listOf(finger at (200f to 800f), stylus at (400f to 300f)), actionIndex = 1)
        // 스타일러스가 손가락과의 거리를 바꾸며 움직인다 — 두 포인터로 세면 배율이 1 이 아니게 된다.
        move(listOf(finger at (200f to 800f), stylus at (500f to 300f)))
        val beforeFingerMove = transforms.size
        move(listOf(finger at (200f to 750f), stylus at (500f to 300f)))
        pointerUp(listOf(finger at (200f to 750f), stylus at (500f to 300f)), actionIndex = 1)
        up(finger at (200f to 750f))

        assertWithMessage("스타일러스 합류 뒤에도 배율이 1 이어야 한다").that(transforms.map { it.scale }.distinct())
            .containsExactly(1.0f)
        assertWithMessage("스타일러스 합류 뒤 손가락 이동이 pan 으로 이어져야 한다")
            .that(transforms.size).isGreaterThan(beforeFingerMove)
    }

    // ========================================================================
    // helpers
    // ========================================================================

    /** `ACTION_DOWN` 없이 포인터 둘의 `ACTION_POINTER_DOWN` 으로 시작해 벌린 뒤 뗀다. */
    private fun firstFrameTwoFingers() {
        val f1 = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        pointerDown(listOf(f1 at (250f to 300f), f2 at (350f to 300f)), actionIndex = 1)
        move(listOf(f1 at (200f to 300f), f2 at (400f to 300f)))
        pointerUp(listOf(f1 at (200f to 300f), f2 at (400f to 300f)), actionIndex = 1)
        up(f1 at (200f to 300f))
    }

    private data class Pointer(val id: Int, val tool: Int)

    private data class Placed(val pointer: Pointer, val x: Float, val y: Float)

    private infix fun Pointer.at(xy: Pair<Float, Float>) = Placed(this, xy.first, xy.second)

    private var downTime = 1_000L
    private var eventTime = 1_000L

    private fun down(p: Placed) = dispatch(MotionEvent.ACTION_DOWN, listOf(p))

    private fun up(p: Placed) = dispatch(MotionEvent.ACTION_UP, listOf(p))

    private fun move(ps: List<Placed>) = dispatch(MotionEvent.ACTION_MOVE, ps)

    private fun pointerDown(ps: List<Placed>, actionIndex: Int) =
        dispatch(MotionEvent.ACTION_POINTER_DOWN or (actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), ps)

    private fun pointerUp(ps: List<Placed>, actionIndex: Int) =
        dispatch(MotionEvent.ACTION_POINTER_UP or (actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), ps)

    private fun dispatch(action: Int, ps: List<Placed>) {
        eventTime += 16L
        val properties = ps.map { p ->
            MotionEvent.PointerProperties().apply {
                id = p.pointer.id
                toolType = p.pointer.tool
            }
        }.toTypedArray()
        val coords = ps.map { p ->
            MotionEvent.PointerCoords().apply {
                x = p.x
                y = p.y
                pressure = 0.5f
                size = 1f
            }
        }.toTypedArray()
        val event = MotionEvent.obtain(
            downTime, eventTime, action, ps.size, properties, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_STYLUS, 0
        )
        composeTestRule.runOnUiThread { hostView.dispatchTouchEvent(event) }
        event.recycle()
        composeTestRule.waitForIdle()
    }

    private fun host(
        hw: HandwritingViewModel,
        fingerAsPen: Boolean,
        inputMode: InputMode = InputMode.TextInput,
        sv: ShapeViewModel? = null
    ) {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val firstParagraphId = page.flow.paragraphs.first().id
        every { editorViewModel.selection } returns MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))
        every { editorViewModel.document } returns MutableStateFlow(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            hostView = LocalView.current
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = inputMode,
                    fingerAsPenEnabled = fingerAsPen,
                    penConfig = PenConfig(penType = PenType.PEN),
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = hw,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { transformState },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onViewportTransform = {
                        transformState = it
                        transforms += it
                    },
                    viewportCalculator = viewportManager,
                    viewportSizeProvider = { IntSize(nodeWidthPx.toInt(), nodeHeightPx.toInt()) },
                    shapeViewModel = sv,
                    modifier = Modifier.testTag("inputLayer")
                )
            }
        }
        composeTestRule.waitForIdle()
    }
}
