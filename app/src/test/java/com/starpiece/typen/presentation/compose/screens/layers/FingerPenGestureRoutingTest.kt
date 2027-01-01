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
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.SelectionEdge
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.Pt

/**
 * 손가락 펜 켬의 손가락 판정 — 실 [EditorInputLayer] 에서 잉크는 down 에서 바로 그리고, slop 이내 150 ms 이하 손 뗌은 tap,
 * slop 이내 정지가 기기 long-press 시간에 이르면 long-press, slop 이내 그보다 길게 누른 손 뗌은 점, slop 을 넘으면 잉크다.
 * tap · long-press 는 그리던 획 · 지우개 커서를 거두고(놓음이 아니다) 엔진의 손가락 규칙으로 넘어간다. 텍스트 선택 핸들 ·
 * 선택된 element 위 down 은 판정 없이 엔진 경로다.
 *
 * # 주입 경로
 *
 * 600 × 1200 px 노드에 [EditorInputLayer] 를 호스팅하고 Compose 테스트 주입기로 손가락을 넣는다. 문서는 A5 한 장(여백 0),
 * dpi 72, IDENTITY 변형 — 1 px = 12,700 EMU. 이벤트 시각은 `advanceEventTime` 으로, long-press deadline 은
 * `mainClock.advanceTimeBy` 로 진행한다. touch slop · long-press 시간은 호스트가 읽은 `LocalViewConfiguration` 값이다.
 *
 * # 오라클
 *
 * | 입력 (손가락 펜 켬, 펜) | 기대 |
 * |---|---|
 * | 텍스트 위 down → 90 ms → up | `MoveCursor` 1, 획 시작 1 · 거둠 1 · 확정 0 |
 * | 위 tap 두 번(같은 자리, 사슬 창 안) | 둘째 tap 이 `SelectTextUnitAt` 1 |
 * | down → long-press 시간 정지 | `SelectWordAt` 1, 거둠 1 · 확정 0 |
 * | 위 long-press(단어 선택 성립) 뒤 손을 떼지 않고 (300,300) → (310,300) | `ExtendSelection` 1 — 목표 (210,300) px
 *   = (2,667,000, 3,810,000) EMU (끝 focusRef (200,300) px, 잡은 오프셋 (100,0) px) |
 * | down → 100 · 200 · 300 ms 에 1 px 떨림 → 첫 down 기준 long-press 시간 | 300 ms 프레임 뒤 `SelectWordAt` 0, deadline 에서 1 |
 * | down → 200 ms → up (실 HandwritingViewModel) | `AddOverlay` 1 — 정지 중 프레임 없이도 점이 남는다 |
 * | down → slop 밖 100 px 이동 → up (실 HandwritingViewModel) | `AddOverlay` 1 (대조) |
 * | 꺼짐 · 텍스트 위 90 ms tap | `MoveCursor` 1 (대조) |
 *
 * | 입력 (손가락 펜 켬) | 기대 |
 * |---|---|
 * | 텍스트 선택 끝 핸들 위 down → 30 px 끌기 | `AlignSelectionFocus(End)` 1, 획 시작 0, 선택 접기 0 |
 * | 선택된 도형 본체 위 down → 40 px 끌기 → up | `ReplaceOverlay` 1, 획 시작 0 |
 * | 미선택 도형 위 90 ms tap | 그 도형 선택, 획 시작 1 · 거둠 1 |
 * | 미선택 도형 위 100 px 끌기 | 획 확정 1, 선택 없음 (대조 — 그림 위 주석) |
 *
 * | 입력 (손가락 펜 켬, 지우개) | 기대 |
 * |---|---|
 * | down → 90 ms → up | `MoveCursor` 1, 지우기 0, 커서 거둠 1 |
 * | down → 150 ms 에 2 px(시작 창은 닫힘, 판정 대기) | 그 시점 지우기 0 |
 * | down → 200 ms → up | 지우기 1(점 — 콕 찍어 지우기) |
 * | down → long-press 시간 정지 | `SelectWordAt` 1, 지우기 0 |
 * | down → 100 px 이동 → up | 지우기 ≥ 1 (대조) |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class FingerPenGestureRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    private var touchSlop = 0f
    private var longPressMillis = 0L
    private var tapDispatched = 0

    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    @After
    fun tearDown() {
        scope.cancel()
    }

    // ========================================================================
    // 펜
    // ========================================================================

    @Test
    fun `손가락 펜 텍스트 위 빠른 tap 은 잉크를 거두고 caret 을 놓는다`() {
        val fixture = host(fingerAsPen = true)

        quickTap(250f, 300f)

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
        verify(exactly = 1) { fixture.hw.startLiveStroke(any(), any()) }
        verify(exactly = 1) { fixture.hw.withdrawLiveStroke() }
        verify(exactly = 0) { fixture.hw.endLiveStroke(any(), any(), any()) }
        assertThat(tapDispatched).isEqualTo(1)
    }

    @Test
    fun `손가락 펜 빠른 tap 두 번은 tap 사슬을 이어 단위 선택을 낸다`() {
        val fixture = host(fingerAsPen = true)

        quickTap(250f, 300f)
        composeTestRule.mainClock.advanceTimeBy(100L)
        quickTap(250f, 300f)

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.SelectTextUnitAt }) }
    }

    @Test
    fun `손가락 펜 정지 hold 가 long-press 시간에 이르면 잉크를 거두고 단어를 고른다`() {
        val fixture = host(fingerAsPen = true)

        composeTestRule.onNodeWithTag(tag).performTouchInput { down(0, Offset(250f, 300f)) }
        composeTestRule.mainClock.advanceTimeBy(longPressMillis + 50L)
        composeTestRule.waitForIdle()

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        verify(exactly = 1) { fixture.hw.withdrawLiveStroke() }
        verify(exactly = 0) { fixture.hw.endLiveStroke(any(), any(), any()) }

        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `손가락 펜 long-press 로 단어를 고른 뒤 손을 떼지 않고 끌면 선택을 늘린다`() {
        val document = a5Document()
        val pageId = document.pages.first().id
        val editorViewModel = editorViewModelFor(document)
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.WordSelected).asStateFlow()
        // 끝 focusRef 를 (200,300) px 에 둔다 — 핸들 원은 down 지점(300,300)에서 100 px 떨어져 hit 는 텍스트다.
        val focusRef = PageAnchoredPoint(pageId, PointEMU(Emu(2_540_000L), Emu(3_810_000L)))
        val fixture = host(
            fingerAsPen = true,
            document = document,
            editorViewModel = editorViewModel,
            selectionHandleAnchors = SelectionHandleAnchors(focusRef, focusRef, focusRef, focusRef)
        )

        composeTestRule.onNodeWithTag(tag).performTouchInput { down(0, Offset(300f, 300f)) }
        composeTestRule.mainClock.advanceTimeBy(longPressMillis + 50L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveTo(0, Offset(310f, 300f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId, PointEMU(Emu(2_667_000L), Emu(3_810_000L))))
            )
        }
        verify(exactly = 1) { fixture.hw.withdrawLiveStroke() }
        verify(exactly = 0) { fixture.hw.endLiveStroke(any(), any(), any()) }
    }

    @Test
    fun `손가락 펜 정지 hold 의 slop 이내 떨림은 long-press deadline 을 늦추지 않는다`() {
        val fixture = host(fingerAsPen = true)
        assertWithMessage("전제 — long-press 시간이 300 ms 보다 길어야 한다").that(longPressMillis).isGreaterThan(300L)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            advanceEventTime(100L)
            moveTo(0, Offset(251f, 300f))
            advanceEventTime(100L)
            moveTo(0, Offset(250f, 300f))
            advanceEventTime(100L)
            moveTo(0, Offset(251f, 300f))
        }
        composeTestRule.waitForIdle()
        verify(exactly = 0) { fixture.editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }

        // 첫 down 기준 long-press 시간 — 마지막 떨림(300 ms) 뒤 남은 시간만 지나면 발화한다.
        composeTestRule.mainClock.advanceTimeBy(longPressMillis - 300L + 50L)
        composeTestRule.waitForIdle()

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `손가락 펜으로 조금 눌렀다 떼면 이동이 없어도 점이 남는다`() {
        val editorViewModel = editorViewModelFor(a5Document())
        val hw = HandwritingViewModel(editorViewModel)
        host(fingerAsPen = true, hw = hw, editorViewModel = editorViewModel)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            advanceEventTime(200L)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
    }

    @Test
    fun `손가락 펜으로 slop 밖까지 그으면 획이 남는다`() {
        val editorViewModel = editorViewModelFor(a5Document())
        val hw = HandwritingViewModel(editorViewModel)
        host(fingerAsPen = true, hw = hw, editorViewModel = editorViewModel)
        assertWithMessage("전제 — 100 px 이동이 slop 을 넘어야 한다").that(touchSlop).isLessThan(100f)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(250f, 400f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
    }

    @Test
    fun `손가락 펜 꺼짐의 빠른 tap 은 caret 을 놓는다`() {
        val fixture = host(fingerAsPen = false)

        quickTap(250f, 300f)

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
        verify(exactly = 0) { fixture.hw.startLiveStroke(any(), any()) }
    }

    // ========================================================================
    // 직행 — 텍스트 선택 핸들 · 선택된 element
    // ========================================================================

    @Test
    fun `손가락 펜 텍스트 선택 핸들 끌기는 잉크 없이 선택을 늘린다`() {
        val document = a5Document()
        val pageId = document.pages.first().id
        val editorViewModel = editorViewModelFor(document)
        every { editorViewModel.selection } returns MutableStateFlow(
            Selection(anchor = Cursor(document.firstParagraphId(), 0), focus = Cursor(document.firstParagraphId(), 5))
        ).asStateFlow()
        val fixture = host(
            fingerAsPen = true,
            document = document,
            editorViewModel = editorViewModel,
            selectionHandleAnchors = endHandleAnchors(pageId)
        )

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(300f, 300f))
            moveBy(0, Offset(30f, 0f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.AlignSelectionFocus(SelectionEdge.End)) }
        verify(exactly = 0) { fixture.hw.startLiveStroke(any(), any()) }
        verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() }
    }

    @Test
    fun `손가락 펜 선택된 도형 본체 끌기는 잉크 없이 도형을 옮긴다`() {
        val shape = shapeAt(pxToEmu(200f), pxToEmu(250f), pxToEmu(300f), pxToEmu(350f))
        val document = a5Document(listOf(shape))
        val editorViewModel = editorViewModelFor(document)
        val controllers = controllers(editorViewModel, shape)
        controllers.shapeController.select(shape.id)
        val fixture = host(fingerAsPen = true, document = document, editorViewModel = editorViewModel, controllers = controllers)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveBy(0, Offset(40f, 0f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { editorViewModel.dispatch(match { it is EditorCommand.ReplaceOverlay }) }
        verify(exactly = 0) { fixture.hw.startLiveStroke(any(), any()) }
    }

    @Test
    fun `손가락 펜 미선택 도형 위 빠른 tap 은 잉크를 거두고 도형을 고른다`() {
        val shape = shapeAt(pxToEmu(200f), pxToEmu(250f), pxToEmu(300f), pxToEmu(350f))
        val document = a5Document(listOf(shape))
        val editorViewModel = editorViewModelFor(document)
        val controllers = controllers(editorViewModel, shape)
        val fixture = host(fingerAsPen = true, document = document, editorViewModel = editorViewModel, controllers = controllers)

        quickTap(250f, 300f)

        assertThat(controllers.shapeController.selectedId.value).isEqualTo(shape.id)
        verify(exactly = 1) { fixture.hw.startLiveStroke(any(), any()) }
        verify(exactly = 1) { fixture.hw.withdrawLiveStroke() }
    }

    @Test
    fun `손가락 펜 미선택 도형 위 끌기는 잉크다`() {
        val shape = shapeAt(pxToEmu(200f), pxToEmu(250f), pxToEmu(300f), pxToEmu(350f))
        val document = a5Document(listOf(shape))
        val editorViewModel = editorViewModelFor(document)
        val controllers = controllers(editorViewModel, shape)
        val fixture = host(fingerAsPen = true, document = document, editorViewModel = editorViewModel, controllers = controllers)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(250f, 400f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { fixture.hw.endLiveStroke(any(), any(), any()) }
        assertThat(controllers.shapeController.selectedId.value).isNull()
    }

    // ========================================================================
    // 지우개
    // ========================================================================

    @Test
    fun `손가락 펜 지우개 빠른 tap 은 지우지 않고 caret 을 놓는다`() {
        val fixture = host(fingerAsPen = true, penConfig = eraser())

        quickTap(250f, 300f)

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
        verify(exactly = 0) { fixture.hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 1) { fixture.hw.withdrawEraserCursor() }
        // tap 으로 끝나도 문지르기 끝은 한 번 알린다 — 지운 획이 없어 확정할 것이 없다.
        verify(exactly = 1) { fixture.hw.endErasing() }
    }

    @Test
    fun `손가락 펜 지우개는 시작 창이 닫혀도 판정 전에는 지우지 않는다`() {
        val fixture = host(fingerAsPen = true, penConfig = eraser())
        assertWithMessage("전제 — 2 px 이동은 slop 안이어야 한다").that(touchSlop).isGreaterThan(2f)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            advanceEventTime(150L)
            moveTo(0, Offset(250f, 302f))
        }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { fixture.hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `손가락 펜 지우개로 조금 눌렀다 떼면 그 자리를 지운다`() {
        val fixture = host(fingerAsPen = true, penConfig = eraser())

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            advanceEventTime(200L)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { fixture.hw.eraseStrokeElementsAt(any(), Emu(3_175_000L), Emu(3_810_000L), any()) }
        verify(exactly = 1) { fixture.hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 0) { fixture.editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
        // 손 뗌에서 재생한 지움 뒤에 문지르기 끝을 한 번 알린다 — 재생한 지움도 같은 한 단위다.
        verify(exactly = 1) { fixture.hw.endErasing() }
        verifyOrder {
            fixture.hw.eraseStrokeElementsAt(any(), Emu(3_175_000L), Emu(3_810_000L), any())
            fixture.hw.endErasing()
        }
    }

    @Test
    fun `손가락 펜 지우개 정지 hold 는 지우지 않고 단어를 고른다`() {
        val fixture = host(fingerAsPen = true, penConfig = eraser())

        composeTestRule.onNodeWithTag(tag).performTouchInput { down(0, Offset(250f, 300f)) }
        composeTestRule.mainClock.advanceTimeBy(longPressMillis + 50L)
        composeTestRule.waitForIdle()

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        verify(exactly = 0) { fixture.hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 1) { fixture.hw.withdrawEraserCursor() }
        // long-press 로 끝난 지우개 경로도 문지르기 끝을 한 번 알린다(지운 획 없음).
        verify(exactly = 1) { fixture.hw.endErasing() }
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `손가락 펜 지우개로 slop 밖까지 문지르면 지운다`() {
        val fixture = host(fingerAsPen = true, penConfig = eraser())

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(250f, 400f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(atLeast = 1) { fixture.hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 0) { fixture.editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
        verify(exactly = 1) { fixture.hw.endErasing() }
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private class Fixture(val hw: HandwritingViewModel, val editorViewModel: EditorViewModel)

    /** 90 ms 짜리 제자리 tap. */
    private fun quickTap(x: Float, y: Float) {
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(x, y))
            advanceEventTime(90L)
            up(0)
        }
        composeTestRule.waitForIdle()
    }

    private fun eraser() = PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f))

    private fun pxToEmu(px: Float): Long = Math.round(px * 12_700.0)

    private fun a5Document(overlays: List<PageElement> = emptyList()): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
    }

    private fun Document.firstParagraphId() = (pages.first() as PermanentPage).flow.paragraphs.first().id

    private fun editorViewModelFor(document: Document): EditorViewModel {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(document.firstParagraphId(), 0))).asStateFlow()
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        every { editorViewModel.lastOutcome } returns MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success).asStateFlow()
        return editorViewModel
    }

    private fun shapeAt(left: Long, top: Long, right: Long, bottom: Long): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(left), Emu(top), Emu(right), Emu(bottom)),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(left), Emu(top)), PointEMU(Emu(right), Emu(bottom)))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    private fun controllers(editorViewModel: EditorViewModel, shape: ShapeElement): ElementControllerSet {
        val shapeController =
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        val imageController =
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        return ElementControllerSet(shapeController, imageController, hitTestOverlay = { _, point, _ ->
            shape.takeIf {
                point.x.value in pxToEmu(200f)..pxToEmu(300f) && point.y.value in pxToEmu(250f)..pxToEmu(350f)
            }
        })
    }

    // 끝 핸들 원 중심 (300,300) — 시각 anchor (287.5, 287.5), focusRef (280, 290). start 는 멀리.
    private fun endHandleAnchors(pageId: PageId): SelectionHandleAnchors = SelectionHandleAnchors(
        start = PageAnchoredPoint(pageId, PointEMU(Emu(0L), Emu(0L))),
        end = PageAnchoredPoint(pageId, PointEMU(Emu(pxToEmu(287.5f)), Emu(pxToEmu(287.5f)))),
        startFocusRef = PageAnchoredPoint(pageId, PointEMU(Emu(0L), Emu(0L))),
        endFocusRef = PageAnchoredPoint(pageId, PointEMU(Emu(pxToEmu(280f)), Emu(pxToEmu(290f))))
    )

    private fun host(
        fingerAsPen: Boolean,
        penConfig: PenConfig = PenConfig(penType = PenType.PEN),
        document: Document = a5Document(),
        hw: HandwritingViewModel = mockk(relaxed = true),
        editorViewModel: EditorViewModel = editorViewModelFor(document),
        controllers: ElementControllerSet? = null,
        selectionHandleAnchors: SelectionHandleAnchors? = null
    ): Fixture {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            touchSlop = LocalViewConfiguration.current.touchSlop
            longPressMillis = LocalViewConfiguration.current.longPressTimeoutMillis
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = fingerAsPen,
                    penConfig = penConfig,
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = hw,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onTapDispatched = { tapDispatched++ },
                    selectionHandleAnchorsProvider = { selectionHandleAnchors },
                    elementControllers = controllers,
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.waitForIdle()
        return Fixture(hw, editorViewModel)
    }
}
