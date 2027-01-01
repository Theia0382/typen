package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * 손가락 그리기(손가락-펜 손글씨 · 지우개 · 도형 도구)의 두 번째 손가락 — 시작 창(첫 down 뒤
 * [com.starpiece.typen.presentation.gesture.DrawingYieldWindow.WINDOW_MILLIS] 이하 ∧ 그리는 손가락이 slop 을 넘지 않음) 안에
 * 닿으면 진행 그리기를 거두고 같은 gesture 를 viewport 확대 · 이동으로 잇는다(그리기 경로가 진행 상태와 그 프레임을 엔진에 넘기고,
 * 엔진의 2-finger 승격이 그리기 취소와 viewport 변형을 함께 낸다). 창이 닫힌 뒤 닿은 손가락은 그리기 경로가 무시해 그리기가
 * 이어진다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 Compose 테스트 주입기로 두 손가락을 넣는다. viewport 는 실
 * [ViewportManagerImpl] 로 제한하고, 변형 콜백이 준 상태를 다음 프레임의 현재 상태로 되먹인다 — 되먹이지 않으면 콜백마다
 * 그 프레임의 배율만 남아 누적 배율을 잴 수 없다. 문서는 A5 한 장(여백 0), dpi 72.
 *
 * # 오라클
 *
 * pinch 입력: 첫 손가락 (250,300) → (252,300), 둘째 손가락 (350,300), 이어 두 손가락이 벌어져 마지막 (150,310) ·
 * (450,310). 누적 배율 = 마지막 손가락 간 거리 ÷ 둘째 손가락이 닿은 프레임의 거리 = (450 − 150) ÷ (350 − 252) =
 * 300 ÷ 98 = 3.0612245 (마지막 프레임은 두 손가락 y 가 같아 거리 = x 차). 입력 기하에서 낸 리터럴이다.
 *
 * | 테스트 | 기대 |
 * |---|---|
 * | 텍스트 모드 (대조) | 누적 배율 3.0612245 |
 * | 손가락-펜 | 누적 배율 3.0612245, 진행 획 취소 1 · 확정 0 |
 * | 손가락-펜 + 지우개 도구 | 변형 콜백, 라이브 상태 · 지우개 커서 정리, 지우기 0(시작 창 동안 미룬 지우기를 버림) |
 * | 도형 도구 | 변형 콜백, 진행 도형 취소 1 · 확정 0 |
 * | 손가락-펜 / 도형 도구 · 이동 없이 연달아 닿은 두 손가락 | 변형 콜백, 그리기 확정 0 |
 *
 * 위 행은 모두 시작 창 안이다(`pinch()` 의 둘째 손가락은 경과 16 ms · 이동 2 px, 연달아 닿은 두 손가락은 경과 0 ms ·
 * 이동 0 — 테스트 주입기의 down 은 시각을 진행하지 않는다).
 * 아래 행은 창 밖이다 — 1 px = 12,700 EMU 라 (250, 500) px 는 (3,175,000, 6,350,000) EMU.
 *
 * | 테스트 | 입력 | 기대 |
 * |---|---|---|
 * | 손가락-펜 · 100 px 그린 뒤 두 번째 손가락 | 이동이 slop 을 넘은 뒤 | 획 취소 0 · 확정 1, 변형 0, 합류 뒤 점 (3,175,000, 6,350,000) |
 * | 손가락-펜 · 150 ms 머문 뒤 두 번째 손가락 | 이동 없이 시간만 창 밖 | 획 취소 0 · 확정 1, 변형 0 |
 * | 손가락-펜 · 20 px 나갔다 제자리로 온 뒤 두 번째 손가락 | 창 시간 안 · 거리 0, 그러나 한 번 slop 을 넘음 | 획 취소 0 · 확정 1, 변형 0 (창은 다시 열리지 않는다) |
 * | 도형 도구 · 100 px 그린 뒤 두 번째 손가락 | 같은 입력 | 도형 취소 0 · 확정 1, 변형 0 |
 * | 손가락-펜 지우개 · 100 px 문지른 뒤 두 번째 손가락 | 같은 입력 | 합류 뒤 점에서 지우기, 변형 0 |
 *
 * 손가락 지우개의 지우기 지연 — 손가락 판정(손가락 펜 켬)이 나기 전까지 지우기를 쌓았다가 판정이 잉크(slop 을 넘음)로 난
 * 프레임 · 점(조금 길게 누른 뒤 손 뗌)으로 난 손 뗌에서 입력 순서대로 지우고, tap 이면 버린다. 커서(C) · 지우기(E) · 숨김(clear) ·
 * 거둠(withdraw) 호출을 한 목록에 y 인자와 함께 기록해 순서로 잰다.
 *
 * | 테스트 | 입력 | 기대 |
 * |---|---|---|
 * | 창 안 탭 | down (250,300) → up (경과 0 ms — tap) | 첫 clear 앞 [C:3,810,000, withdraw] — 지우지 않고 커서를 거둔다 |
 * | slop 을 넘는 이동 | down (250,300) → (250,302) → (250,400) → up | 첫 clear 앞 [C:3,810,000, C:3,835,400, E:3,810,000, E:3,835,400, E:5,080,000, C:5,080,000] |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class DrawPathTwoFingerYieldTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    private val transforms = mutableListOf<TransformState>()
    private var transformState = TransformState.IDENTITY

    @Test
    fun `텍스트 모드 두 손가락 pinch 는 누적 배율 3_0612245 에 이른다`() {
        host(InputMode.TextInput, fingerAsPen = false)

        pinch()

        assertThat(transforms).isNotEmpty()
        assertThat(transforms.last().scale.toDouble()).isWithin(1e-4).of(PINCH_SCALE)
    }

    @Test
    fun `손가락-펜에서 두 번째 손가락은 진행 획을 거두고 같은 gesture 를 pinch 로 잇는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(InputMode.TextInput, fingerAsPen = true, hw = hw)

        pinch()

        assertWithMessage("두 번째 손가락 뒤 viewport 가 움직이지 않았다").that(transforms).isNotEmpty()
        assertThat(transforms.last().scale.toDouble()).isWithin(1e-4).of(PINCH_SCALE)
        verify(exactly = 1) { hw.startLiveStroke(any(), any()) }
        verify(exactly = 1) { hw.cancelLiveStroke() }
        verify(exactly = 0) { hw.endLiveStroke(any(), any(), any()) }
    }

    @Test
    fun `손가락-펜 지우개에서 두 번째 손가락은 지우개 커서를 거두고 pinch 로 잇는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(InputMode.TextInput, fingerAsPen = true, hw = hw, penConfig = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f)))

        pinch()

        assertWithMessage("두 번째 손가락 뒤 viewport 가 움직이지 않았다").that(transforms).isNotEmpty()
        verify(atLeast = 1) { hw.clearEraserCursor() }
        verify(atLeast = 1) { hw.cancelLiveStroke() }
        verify(exactly = 0) { hw.startLiveStroke(any(), any()) }
        // 지우개 경로에 닿았고(커서), 시작 창 안 두 번째 손가락이라 미룬 지우기를 버려 아무것도 지우지 않는다.
        verify(atLeast = 1) { hw.updateEraserCursor(any(), any(), any()) }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        // 양보로 끝난 지우개 경로도 문지르기 끝을 한 번 알린다(지운 획 없음).
        verify(exactly = 1) { hw.endErasing() }
    }

    @Test
    fun `손가락-펜 지우개로 시작 창 안에서 톡 치면 지우지 않고 커서를 거둔다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val events = recordEraser(hw)
        host(InputMode.TextInput, fingerAsPen = true, hw = hw, penConfig = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f)))

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            up(0)
        }
        composeTestRule.waitForIdle()

        // 손가락 펜 켬의 짧은 tap 은 지우기가 아니라 tap 이다 — 미룬 지우기를 버리고 커서를 거둔다(소멸 아님).
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        assertThat(events.takeWhile { it != "clear" }).containsExactly("C:3810000", "withdraw").inOrder()
    }

    @Test
    fun `손가락-펜 지우개는 slop 을 넘는 첫 프레임에 미룬 지우기를 입력 순서대로 재생한다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val events = recordEraser(hw)
        host(InputMode.TextInput, fingerAsPen = true, hw = hw, penConfig = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f)))
        assertWithMessage("전제 — 2 px 이동은 slop 안 · 100 px 이동은 slop 밖이어야 한다").that(touchSlop).isGreaterThan(2f)
        assertThat(touchSlop).isLessThan(100f)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(250f, 302f))
            moveTo(0, Offset(250f, 400f))
            up(0)
        }
        composeTestRule.waitForIdle()

        assertThat(events.takeWhile { it != "clear" }).containsExactly(
            "C:3810000", "C:3835400", "E:3810000", "E:3835400", "E:5080000", "C:5080000"
        ).inOrder()
    }

    @Test
    fun `도형 도구에서 두 번째 손가락은 진행 도형을 거두고 pinch 로 잇는다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(InputMode.ShapeDrawing, fingerAsPen = false, sv = sv)

        pinch()

        assertWithMessage("두 번째 손가락 뒤 viewport 가 움직이지 않았다").that(transforms).isNotEmpty()
        assertThat(transforms.last().scale.toDouble()).isWithin(1e-4).of(PINCH_SCALE)
        verify(exactly = 1) { sv.startDrawing(any(), any()) }
        verify(exactly = 1) { sv.cancelDrawing() }
        verify(exactly = 0) { sv.commitShape() }
    }

    @Test
    fun `손가락-펜에서 이동 없이 연달아 닿은 두 손가락도 viewport 로 넘어가고 획을 확정하지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(InputMode.TextInput, fingerAsPen = true, hw = hw)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            down(1, Offset(350f, 300f))
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("두 번째 손가락 뒤 viewport 변형이 실행되지 않았다").that(transforms).isNotEmpty()
        verify(exactly = 1) { hw.cancelLiveStroke() }
        verify(exactly = 0) { hw.endLiveStroke(any(), any(), any()) }
    }

    @Test
    fun `도형 도구에서 이동 없이 연달아 닿은 두 손가락도 viewport 로 넘어가고 도형을 확정하지 않는다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(InputMode.ShapeDrawing, fingerAsPen = false, sv = sv)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            down(1, Offset(350f, 300f))
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("두 번째 손가락 뒤 viewport 변형이 실행되지 않았다").that(transforms).isNotEmpty()
        verify(exactly = 1) { sv.cancelDrawing() }
        verify(exactly = 0) { sv.commitShape() }
    }

    @Test
    fun `손가락-펜에서 획을 그린 뒤 닿은 두 번째 손가락은 무시하고 획이 이어진다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val points = mutableListOf<StrokePoint>()
        every { hw.continueLiveStroke(capture(points)) } returns Unit
        host(InputMode.TextInput, fingerAsPen = true, hw = hw)

        afterWindowByMove()

        verify(exactly = 0) { hw.cancelLiveStroke() }
        verify(exactly = 1) { hw.endLiveStroke(any(), any(), any()) }
        assertWithMessage("창이 닫힌 뒤 두 번째 손가락이 viewport 를 움직였다").that(transforms).isEmpty()
        assertThat(points.map { it.x.value to it.y.value }).contains(3_175_000L to 6_350_000L)
    }

    @Test
    fun `손가락-펜에서 머문 채 창 시간이 지난 뒤 닿은 두 번째 손가락은 무시한다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(InputMode.TextInput, fingerAsPen = true, hw = hw)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            advanceEventTime(150L)
            down(1, Offset(350f, 300f))
            moveTo(0, Offset(250f, 320f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { hw.cancelLiveStroke() }
        verify(exactly = 1) { hw.endLiveStroke(any(), any(), any()) }
        assertWithMessage("창 시간이 지난 뒤 두 번째 손가락이 viewport 를 움직였다").that(transforms).isEmpty()
    }

    @Test
    fun `손가락-펜에서 한 번 닫힌 창은 제자리로 돌아와도 다시 열리지 않는다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(InputMode.TextInput, fingerAsPen = true, hw = hw)
        assertWithMessage("전제 — 20 px 이동이 slop 을 넘어야 한다").that(touchSlop).isLessThan(20f)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(250f, 320f))
            moveTo(0, Offset(250f, 300f))
            down(1, Offset(350f, 300f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { hw.cancelLiveStroke() }
        verify(exactly = 1) { hw.endLiveStroke(any(), any(), any()) }
        assertWithMessage("한 번 닫힌 창이 다시 열려 두 번째 손가락이 viewport 를 움직였다").that(transforms).isEmpty()
    }

    @Test
    fun `도형 도구에서 도형을 그린 뒤 닿은 두 번째 손가락은 무시하고 도형을 확정한다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        host(InputMode.ShapeDrawing, fingerAsPen = false, sv = sv)

        afterWindowByMove()

        verify(exactly = 0) { sv.cancelDrawing() }
        verify(exactly = 1) { sv.commitShape() }
        assertWithMessage("창이 닫힌 뒤 두 번째 손가락이 viewport 를 움직였다").that(transforms).isEmpty()
    }

    @Test
    fun `손가락-펜 지우개에서 문지른 뒤 닿은 두 번째 손가락은 무시하고 지우기가 이어진다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        host(InputMode.TextInput, fingerAsPen = true, hw = hw, penConfig = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f)))

        afterWindowByMove()

        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), Emu(3_175_000L), Emu(6_350_000L), any()) }
        assertWithMessage("창이 닫힌 뒤 두 번째 손가락이 viewport 를 움직였다").that(transforms).isEmpty()
    }

    // ========================================================================
    // helpers
    // ========================================================================

    /** 지우기(E) · 커서(C) · 숨김(clear) · 거둠(withdraw) 호출을 y 인자(EMU)와 함께 한 목록에 기록한다. */
    private fun recordEraser(hw: HandwritingViewModel): MutableList<String> {
        val events = mutableListOf<String>()
        every { hw.eraseStrokeElementsAt(any(), any(), any(), any()) } answers { events += "E:${thirdArg<Long>()}"; Unit }
        every { hw.updateEraserCursor(any(), any(), any()) } answers { events += "C:${secondArg<PointEMU>().y}"; Unit }
        every { hw.clearEraserCursor() } answers { events += "clear"; Unit }
        every { hw.withdrawEraserCursor() } answers { events += "withdraw"; Unit }
        return events
    }

    /** 첫 손가락으로 100 px 그린 뒤(slop 초과 — 창 닫힘) 두 번째 손가락을 대고, 첫 손가락을 (250, 500) 까지 더 끈다. */
    private fun afterWindowByMove() {
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(250f, 400f))
            down(1, Offset(350f, 300f))
            moveTo(0, Offset(250f, 500f))
            moveTo(1, Offset(450f, 300f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()
    }

    private var touchSlop = 0f

    private fun pinch() {
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(252f, 300f))
            down(1, Offset(350f, 300f))
            moveTo(0, Offset(230f, 300f))
            moveTo(1, Offset(370f, 300f))
            moveTo(0, Offset(200f, 300f))
            moveTo(1, Offset(400f, 300f))
            moveTo(0, Offset(150f, 310f))
            moveTo(1, Offset(450f, 310f))
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()
    }

    private fun host(
        inputMode: InputMode,
        fingerAsPen: Boolean,
        hw: HandwritingViewModel = mockk(relaxed = true),
        sv: ShapeViewModel? = null,
        penConfig: PenConfig = PenConfig(penType = PenType.PEN)
    ) {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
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
            touchSlop = LocalViewConfiguration.current.touchSlop
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = inputMode,
                    fingerAsPenEnabled = fingerAsPen,
                    penConfig = penConfig,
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
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private companion object {
        /** (450 − 150) ÷ (350 − 252) = 300 ÷ 98. */
        const val PINCH_SCALE = 300.0 / 98.0
    }
}
