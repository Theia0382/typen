package com.starpiece.typen.presentation.compose.screens.layers

import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.Page
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.layout.PageFlowAxis
import com.starpiece.typen.core.layout.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
import com.starpiece.typen.core.layout.DefaultElementPagePlacement
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry

/**
 * 진입 라우팅 가드 — 입력 계층은 엔진 진입 전이(`Idle` + `PointerDown`)가 낸 상태로 down 의 경로를 고른다.
 *
 * 엔진 진입 판정 자체(순서 · 조건)는 `RouteTransitionTest` · `ElementTouchOnlyRegressionTest` 가 엔진 단위로 잰다. 이 테스트는
 * 실 [EditorInputLayer] 가 그 상태대로 경로를 고르는지를 잰다 — 스타일러스 · 지우개 입력이 element 위에 내려도 element 를 잡지
 * 않고 그리기 · 지우기 경로로 가고(element 조작은 손가락 전용), 마우스는 처리하지 않되 누른 채 닿은 두 손가락은 viewport 조작으로
 * 받는다.
 *
 * # 주입 경로
 *
 * 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 Compose 호스트 view 에 도구 종류(`TOOL_TYPE_STYLUS` ·
 * `TOOL_TYPE_ERASER` · `TOOL_TYPE_MOUSE` · `TOOL_TYPE_FINGER`)를 정한 [MotionEvent] 를 직접 dispatch 한다(Compose 테스트 주입기는
 * 도구 종류를 정할 수 없다). 문서는 A5 한 장(여백 0), dpi 72 — 1 px = 12,700 EMU. 도형 하나가 px (200, 250) ~ (300, 350) 에
 * 있고, element 조작은 실 [ElementTransformController] 묶음이 맡는다(hit 은 그 사각형 판정).
 *
 * # 기대
 *
 * | 입력 | 기대 |
 * |---|---|
 * | 스타일러스 — 미선택 도형 위 (250,300) → (250,400) | 획 확정(`AddOverlay`) 1, 도형 선택 없음, `ReplaceOverlay` 0, 텍스트 선택 접기 1 |
 * | 스타일러스 — 같은 획 | 커서 · 선택 변경 직전 훅이 텍스트 선택 접기보다 먼저 한 번 |
 * | 스타일러스 — 선택된 도형 본체 위 (250,300) → (290,300) | 획 확정 1, `ReplaceOverlay` 0(도형이 움직이지 않는다), 선택 유지 |
 * | 지우개 끝 — 선택된 도형 본체 위 (250,300) → (290,300) | 지우기 1 회 이상, 획 시작 0, `ReplaceOverlay` 0, 텍스트 선택 접기 1 |
 * | 마우스 — 누름 · 끌기 · 뗌 | `dispatch` 0, 획 시작 0, 텍스트 선택 접기 0, 커서 · 선택 변경 직전 훅 0 |
 * | 마우스를 누른 채 손가락 둘이 닿아 벌림 | viewport 변형 1 회 이상, 배율 증가 |
 * | 손가락(손가락 펜 꺼짐) — 페이지 안 도형 밖 (100,300) 90 ms tap (대조) | `MoveCursor` 1, 획 시작 0 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class EntryRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f
    private lateinit var hostView: View

    private var transformState = TransformState.IDENTITY
    private val transforms = mutableListOf<TransformState>()

    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `스타일러스가 미선택 도형 위에 그으면 획이 남고 도형은 선택되지 않는다`() {
        val fixture = host(realHandwriting = true)

        stroke(MotionEvent.TOOL_TYPE_STYLUS, 0, from = 250f to 300f, to = 250f to 400f)

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        verify(exactly = 0) { fixture.editorViewModel.dispatch(match { it is EditorCommand.ReplaceOverlay }) }
        assertThat(fixture.controllers.shapeController.selectedId.value).isNull()
        verify(exactly = 1) { fixture.editorViewModel.collapseSelectionIfActive() }
    }

    @Test
    fun `스타일러스 획 시작은 텍스트 선택을 접기 전에 커서 선택 변경 직전 훅을 부른다`() {
        val events = mutableListOf<String>()
        val fixture = host(realHandwriting = false, onSelectionChanging = { events += "selectionChanging" })
        every { fixture.editorViewModel.collapseSelectionIfActive() } answers { events += "collapse" }

        stroke(MotionEvent.TOOL_TYPE_STYLUS, 0, from = 250f to 300f, to = 250f to 400f)

        assertThat(events).containsExactly("selectionChanging", "collapse").inOrder()
    }

    @Test
    fun `스타일러스가 선택된 도형 본체 위에서 끌어도 획이 남고 도형은 움직이지 않는다`() {
        val fixture = host(realHandwriting = true)
        fixture.controllers.shapeController.select(fixture.shape.id)

        stroke(MotionEvent.TOOL_TYPE_STYLUS, 0, from = 250f to 300f, to = 290f to 300f)

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        verify(exactly = 0) { fixture.editorViewModel.dispatch(match { it is EditorCommand.ReplaceOverlay }) }
        assertThat(fixture.controllers.shapeController.selectedId.value).isEqualTo(fixture.shape.id)
    }

    @Test
    fun `지우개 끝이 선택된 도형 본체 위에서 끌면 지우고 도형은 움직이지 않는다`() {
        val fixture = host(realHandwriting = false)
        fixture.controllers.shapeController.select(fixture.shape.id)

        stroke(MotionEvent.TOOL_TYPE_ERASER, 0, from = 250f to 300f, to = 290f to 300f)

        verify(atLeast = 1) { fixture.hw.eraseStrokeElementsAt(any(), any(), any(), any()) }
        verify(exactly = 0) { fixture.hw.startLiveStroke(any(), any()) }
        verify(exactly = 0) { fixture.editorViewModel.dispatch(match { it is EditorCommand.ReplaceOverlay }) }
        verify(exactly = 1) { fixture.editorViewModel.collapseSelectionIfActive() }
    }

    @Test
    fun `마우스 누름 끌기 뗌은 처리하지 않는다`() {
        var selectionChangingCalls = 0
        val fixture = host(realHandwriting = false, onSelectionChanging = { selectionChangingCalls++ })

        stroke(
            MotionEvent.TOOL_TYPE_MOUSE,
            MotionEvent.BUTTON_PRIMARY,
            from = 250f to 300f,
            to = 250f to 400f,
            source = InputDevice.SOURCE_MOUSE
        )

        verify(exactly = 0) { fixture.editorViewModel.dispatch(any()) }
        verify(exactly = 0) { fixture.hw.startLiveStroke(any(), any()) }
        verify(exactly = 0) { fixture.editorViewModel.collapseSelectionIfActive() }
        assertWithMessage("마우스 끌기가 커서 · 선택 변경 직전 훅을 불렀다").that(selectionChangingCalls).isEqualTo(0)
        assertWithMessage("마우스 끌기가 viewport 를 움직였다").that(transforms).isEmpty()
    }

    @Test
    fun `마우스를 누른 채 닿은 두 손가락은 viewport 조작으로 받는다`() {
        val fixture = host(realHandwriting = false)
        val mouse = Pointer(id = 0, tool = MotionEvent.TOOL_TYPE_MOUSE)
        val f1 = Pointer(id = 1, tool = MotionEvent.TOOL_TYPE_FINGER)
        val f2 = Pointer(id = 2, tool = MotionEvent.TOOL_TYPE_FINGER)

        multi(MotionEvent.ACTION_DOWN, listOf(mouse at (100f to 600f)))
        multi(pointerDown(1), listOf(mouse at (100f to 600f), f1 at (250f to 300f)))
        multi(pointerDown(2), listOf(mouse at (100f to 600f), f1 at (250f to 300f), f2 at (350f to 300f)))
        multi(MotionEvent.ACTION_MOVE, listOf(mouse at (100f to 600f), f1 at (200f to 300f), f2 at (400f to 300f)))
        multi(MotionEvent.ACTION_MOVE, listOf(mouse at (100f to 600f), f1 at (150f to 300f), f2 at (450f to 300f)))
        multi(pointerUp(2), listOf(mouse at (100f to 600f), f1 at (150f to 300f), f2 at (450f to 300f)))
        multi(pointerUp(1), listOf(mouse at (100f to 600f), f1 at (150f to 300f)))
        multi(MotionEvent.ACTION_UP, listOf(mouse at (100f to 600f)), buttonState = 0)

        assertWithMessage("마우스를 누른 채 벌린 두 손가락이 viewport 로 가지 않았다").that(transforms).isNotEmpty()
        assertThat(transformState.scale).isGreaterThan(1f)
        verify(exactly = 0) { fixture.hw.startLiveStroke(any(), any()) }
    }

    @Test
    fun `대조 - 손가락 펜 꺼짐의 손가락 tap 은 caret 을 놓는다`() {
        val fixture = host(realHandwriting = false)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 300f))
            advanceEventTime(90L)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { fixture.editorViewModel.dispatch(match { it is EditorCommand.MoveCursor }) }
        verify(exactly = 0) { fixture.hw.startLiveStroke(any(), any()) }
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private class Fixture(
        val hw: HandwritingViewModel,
        val editorViewModel: EditorViewModel,
        val controllers: ElementControllerSet,
        val shape: ShapeElement
    )

    private fun pxToEmu(px: Float): Long = Math.round(px * 12_700.0)

    private var nextDownTime = 1_000L

    /** [tool] 로 [from] 누름 → 중간점 → [to] → 뗌 — 누름 · 이동은 [buttonState] 를 싣고 뗌은 0. */
    private fun stroke(
        tool: Int,
        buttonState: Int,
        from: Pair<Float, Float>,
        to: Pair<Float, Float>,
        source: Int = InputDevice.SOURCE_STYLUS
    ) {
        val downTime = nextDownTime
        nextDownTime += 1_000L
        val mid = (from.first + to.first) / 2f to (from.second + to.second) / 2f
        dispatch(MotionEvent.ACTION_DOWN, downTime, downTime + 16L, from, tool, buttonState, source)
        dispatch(MotionEvent.ACTION_MOVE, downTime, downTime + 32L, mid, tool, buttonState, source)
        dispatch(MotionEvent.ACTION_MOVE, downTime, downTime + 48L, to, tool, buttonState, source)
        dispatch(MotionEvent.ACTION_UP, downTime, downTime + 64L, to, tool, 0, source)
    }

    private fun dispatch(
        action: Int,
        downTime: Long,
        eventTime: Long,
        at: Pair<Float, Float>,
        tool: Int,
        buttonState: Int,
        source: Int
    ) {
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = tool
        }
        val coords = MotionEvent.PointerCoords().apply {
            x = at.first
            y = at.second
            pressure = 0.5f
            size = 1f
        }
        val event = MotionEvent.obtain(
            downTime, eventTime, action, 1, arrayOf(properties), arrayOf(coords),
            0, buttonState, 1f, 1f, 0, 0, source, 0
        )
        composeTestRule.runOnUiThread { hostView.dispatchTouchEvent(event) }
        event.recycle()
        composeTestRule.waitForIdle()
    }

    private data class Pointer(val id: Int, val tool: Int)

    private data class Placed(val pointer: Pointer, val x: Float, val y: Float)

    private infix fun Pointer.at(xy: Pair<Float, Float>) = Placed(this, xy.first, xy.second)

    private fun pointerDown(index: Int) =
        MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    private fun pointerUp(index: Int) =
        MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    private var multiDownTime = 50_000L
    private var multiEventTime = 50_000L

    /** 여러 포인터를 한 [MotionEvent] 로 — 마우스 버튼은 뗌 전까지 누른 채([buttonState]). */
    private fun multi(action: Int, ps: List<Placed>, buttonState: Int = MotionEvent.BUTTON_PRIMARY) {
        multiEventTime += 16L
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
            multiDownTime, multiEventTime, action, ps.size, properties, coords,
            0, buttonState, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_MOUSE, 0
        )
        composeTestRule.runOnUiThread { hostView.dispatchTouchEvent(event) }
        event.recycle()
        composeTestRule.waitForIdle()
    }

    private fun host(realHandwriting: Boolean, onSelectionChanging: () -> Unit = {}): Fixture {
        val shape = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(pxToEmu(200f), pxToEmu(250f), pxToEmu(300f), pxToEmu(350f)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(pxToEmu(200f), pxToEmu(250f)), PointEMU(pxToEmu(300f), pxToEmu(350f)))
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = listOf(shape),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(page.flow.paragraphs.first().id, 0))).asStateFlow()
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        every { editorViewModel.lastOutcome } returns MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success).asStateFlow()
        val hw: HandwritingViewModel = if (realHandwriting) HandwritingViewModel(editorViewModel) else mockk(relaxed = true)
        val shapeController =
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        val imageController =
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        val controllers = ElementControllerSet(shapeController, imageController, hitTestOverlay = { _, point, _ ->
            shape.takeIf {
                point.x in pxToEmu(200f)..pxToEmu(300f) && point.y in pxToEmu(250f)..pxToEmu(350f)
            }
        })
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            hostView = LocalView.current
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(penType = PenType.PEN),
                    eraserTipConfig = PenConfig(penType = PenType.ERASER, baseWidth = 10f),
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
                    elementControllers = controllers,
                    onSelectionChanging = onSelectionChanging,
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.waitForIdle()
        return Fixture(hw, editorViewModel, controllers, shape)
    }
}
