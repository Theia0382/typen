package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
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
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
 * 입력 코루틴 취소 정리 — 제스처 도중 `pointerInput` key(여기서는 펜 설정)가 바뀌어 입력 코루틴이 다시 시작되면, 진행 중이던
 * 획 · 도형 · element 변형이 남지 않는다. 정리는 진행 중인 것만 되돌리며 손을 떼어 확정한 결과는 건드리지 않는다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 Compose 테스트 주입기로 누른 채 끈 뒤, 펜 설정 상태를 바꿔 key 를
 * 바꾼다. 문서는 A5 한 장(여백 0), dpi 72 — 1 px = 12,700 EMU. 도형은 px (100,100)~(200,200), 80 px 끌기 = offsetX
 * 1,016,000 EMU.
 *
 * | 테스트 | 기대 |
 * |---|---|
 * | 손가락-펜 획 도중 key 변경 | 획 취소 1 · 확정 0 |
 * | 손가락-펜 지우개 끌기 도중 key 변경 | 그 전까지 커서 내림 0, 뒤에 커서 내림 · 획 시작 0 |
 * | 손가락-펜 지우개 시작 창 안(이동 2 px)에서 key 변경 | 그 전 지우기 0, 뒤에도 · 손 뗌 뒤에도 지우기 0(미룬 지우기를 버림) |
 * | 도형 그리기 도중 key 변경 | 도형 취소 1 · 확정 0 |
 * | element 본체 끌기 도중 key 변경 | 기하가 끌기 전(IDENTITY), mode SELECTED, 확정 dispatch 0 |
 * | element 본체 끌어 손을 뗌 (대조) | 확정 dispatch 1, 기하는 끈 위치로 남는다(정리 구간이 되돌리지 않는다) |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class GestureCoroutineCancelCleanupTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val controllerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDownScope() {
        controllerScope.cancel()
    }

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f
    private val pageId = PageId.generate()
    private val penA = PenConfig(penType = PenType.PEN, baseWidth = Pt(2f))
    private val penB = PenConfig(penType = PenType.PEN, baseWidth = Pt(3f))

    private val shape = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(1_270_000L), Emu(1_270_000L), Emu(2_540_000L), Emu(2_540_000L)),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(1_270_000L), Emu(1_270_000L)), PointEMU(Emu(2_540_000L), Emu(2_540_000L)))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    @Test
    fun `손가락-펜 획 도중 입력 코루틴이 다시 시작되면 그리던 획을 거둔다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val pen = mutableStateOf(penA)
        compose(document(), pen, fingerAsPen = true, hw = hw)

        touch { down(Offset(200f, 200f)); moveTo(Offset(200f, 260f)) }
        verify(exactly = 1) { hw.startLiveStroke(any(), any()) }
        pen.value = penB
        composeTestRule.waitForIdle()
        touch { up() }

        verify(exactly = 1) { hw.cancelLiveStroke() }
        verify(exactly = 0) { hw.endLiveStroke(any(), any(), any()) }
    }

    @Test
    fun `손가락-펜 지우개 끌기 도중 입력 코루틴이 다시 시작되면 지우개 커서를 내린다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val pen = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f)))
        compose(document(), pen, fingerAsPen = true, hw = hw)

        touch { down(Offset(200f, 200f)); moveTo(Offset(200f, 260f)) }
        // 끌기 중(페이지 안 · 손 뗌 전)에는 커서를 올리기만 하고 내리지 않는다.
        verify(atLeast = 1) { hw.updateEraserCursor(any(), any(), any()) }
        verify(exactly = 0) { hw.clearEraserCursor() }
        pen.value = PenConfig(penType = PenType.ERASER, baseWidth = Pt(20f))
        composeTestRule.waitForIdle()

        // 손을 떼기 전 — 내림은 입력 코루틴 취소에서만 올 수 있다.
        verify(atLeast = 1) { hw.clearEraserCursor() }
        verify(exactly = 0) { hw.startLiveStroke(any(), any()) }
        // 입력 코루틴 취소로 끝나도 문지르기 끝을 한 번 알려 그때까지 지운 획을 한 단위로 확정한다.
        verify(atLeast = 1) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 1) { hw.endErasing() }
        touch { up() }
    }

    @Test
    fun `손가락-펜 지우개로 시작 창 안에서 입력 코루틴이 다시 시작되면 미룬 지우기를 버린다`() {
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val pen = mutableStateOf(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f)))
        compose(document(), pen, fingerAsPen = true, hw = hw)

        touch { down(Offset(200f, 200f)); moveTo(Offset(200f, 202f)) }
        // 지우개 경로에 닿았고(커서), 시작 창 안이라 아직 지우지 않았다.
        verify(atLeast = 1) { hw.updateEraserCursor(any(), any(), any()) }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        pen.value = PenConfig(penType = PenType.ERASER, baseWidth = Pt(20f))
        composeTestRule.waitForIdle()

        // 코루틴 취소 정리 — 커서를 내리고, 미룬 지우기는 재생하지 않는다.
        verify(atLeast = 1) { hw.clearEraserCursor() }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        touch { up() }
        verify(exactly = 0) { hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
    }

    @Test
    fun `도형 그리기 도중 입력 코루틴이 다시 시작되면 그리던 도형을 거둔다`() {
        val sv = mockk<ShapeViewModel>(relaxed = true)
        val pen = mutableStateOf(penA)
        compose(document(), pen, inputMode = InputMode.ShapeDrawing, sv = sv)

        touch { down(Offset(200f, 200f)); moveTo(Offset(260f, 260f)) }
        verify(exactly = 1) { sv.startDrawing(any(), any()) }
        pen.value = penB
        composeTestRule.waitForIdle()
        touch { up() }

        verify(exactly = 1) { sv.cancelDrawing() }
        verify(exactly = 0) { sv.commitShape() }
    }

    @Test
    fun `element 끌기 도중 입력 코루틴이 다시 시작되면 기하를 끌기 전으로 되돌린다`() {
        val pen = mutableStateOf(penA)
        val h = elementHarness(pen)

        touch { down(Offset(150f, 150f)); moveTo(Offset(190f, 150f)); moveTo(Offset(230f, 150f)) }
        assertThat(h.shapes.mode.value).isEqualTo(ElementTransformMode.MOVING)
        assertThat(h.shapes.selectedElement.value?.transform).isEqualTo(ElementTransform(offsetX = Emu(1_016_000L)))
        pen.value = penB
        composeTestRule.waitForIdle()
        touch { up() }

        assertThat(h.shapes.selectedElement.value?.transform).isEqualTo(ElementTransform.IDENTITY)
        assertThat(h.shapes.mode.value).isEqualTo(ElementTransformMode.SELECTED)
        assertThat(h.overlayCommits).isEmpty()
    }

    @Test
    fun `대조 - element 를 끌어 손을 떼면 확정하고 정리 구간이 되돌리지 않는다`() {
        val h = elementHarness(mutableStateOf(penA))

        touch { down(Offset(150f, 150f)); moveTo(Offset(190f, 150f)); moveTo(Offset(230f, 150f)); up() }

        assertThat(h.overlayCommits).hasSize(1)
        assertThat(h.shapes.selectedElement.value?.transform).isEqualTo(ElementTransform(offsetX = Emu(1_016_000L)))
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private class ElementHarness(
        val shapes: ElementTransformController<ShapeElement>,
        val overlayCommits: List<EditorCommand>
    )

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeTestRule.onNodeWithTag(tag).performTouchInput(block)
        composeTestRule.waitForIdle()
    }

    private fun document(overlays: List<PageElement> = emptyList()): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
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

    private fun elementHarness(pen: MutableState<PenConfig>): ElementHarness {
        val document = document(listOf(shape))
        val editorViewModel = editorViewModel(document)
        val commits = mutableListOf<EditorCommand>()
        every { editorViewModel.dispatch(any()) } answers {
            val command = firstArg<EditorCommand>()
            if (command is EditorCommand.ReplaceOverlay || command is EditorCommand.RelocateOverlay) commits += command
        }
        val shapes = ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope)
        val images = ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope)
        val controllers = ElementControllerSet(
            shapes,
            images,
            hitTestOverlay = { _, point, isCandidate ->
                listOf<PageElement>(shape).lastOrNull { element ->
                    isCandidate(element) &&
                        point.x.value in element.bounds.left.value..element.bounds.right.value &&
                        point.y.value in element.bounds.top.value..element.bounds.bottom.value
                }
            }
        )
        compose(document, pen, editorViewModel = editorViewModel, elementControllers = controllers)
        return ElementHarness(shapes, commits)
    }

    private fun editorViewModel(document: Document): EditorViewModel {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        val firstParagraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id
        every { editorViewModel.selection } returns MutableStateFlow(Selection.collapsed(Cursor(firstParagraphId, 0)))
        return editorViewModel
    }

    private fun compose(
        document: Document,
        pen: MutableState<PenConfig>,
        inputMode: InputMode = InputMode.TextInput,
        fingerAsPen: Boolean = false,
        hw: HandwritingViewModel = mockk(relaxed = true),
        sv: ShapeViewModel? = null,
        editorViewModel: EditorViewModel = editorViewModel(document),
        elementControllers: ElementControllerSet? = null
    ) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = inputMode,
                    fingerAsPenEnabled = fingerAsPen,
                    penConfig = pen.value,
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = hw,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    shapeViewModel = sv,
                    elementControllers = elementControllers,
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.waitForIdle()
    }
}
