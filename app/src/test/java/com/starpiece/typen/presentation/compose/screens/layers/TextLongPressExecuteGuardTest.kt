package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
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
import com.starpiece.typen.core.document.model.PageElement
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
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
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
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.core.layout.DefaultElementPagePlacement
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry

/**
 * `TextLongPress` 어댑터 결선 — 실 [EditorInputLayer] pointerInput pump 를
 * long-press timeout 까지 가상시간으로 흘려, 트리거 → `SelectWordAt` dispatch → IME 동기 콜백
 * 순서를 관측한다. element 선택 중 본문 long-press(page 안이면 element 를 해제하고 그 자리의 단어를 선택한다)는
 * [ElementControllerSet] 을 실제 [ElementTransformController] 로 주입해 element 해제 → 단어 선택 순서(page 안)와
 * 무동작 대조군(page 밖)을 함께 종단 검증한다.
 *
 * # 하네스 성립 근거
 *
 * [BlinkIdiomVirtualTimeProbeTest] 가 `LaunchedEffect { delay(...) }` 관용구의 가상시간 구동을
 * 이미 봉인했다 — `Modifier.pointerInput` 코루틴의 `withTimeoutOrNull` 도 같은 composition
 * 코루틴 스코프(같은 `mainClock` 기반 dispatcher)에서 실행되므로 동일 메커니즘이 적용된다.
 * 미도래 예약 코루틴은 `waitForIdle()` 을 막지 않으며(위 가드가 확인), `mainClock.advanceTimeBy`
 * 만이 timeout 을 결정론적으로 발화시킨다. [ElementCreationAttributionTest] 의 실 hosting
 * 하네스(`IDENTITY` transform, 실 [ViewportManagerImpl])를 재사용한다.
 *
 * # pre-fix RED
 *
 * `TextLongPress` 분기가 비어 있던 상태(결선 이전)에서는 `editorViewModel.dispatch` 가 0 회
 * 호출되어 `hit 안쪽` 케이스의 `verify(exactly = 1)` 이 실패했다(관측: `Verification failed:
 * call 1 of 1: EditorViewModel(#1).dispatch(...)) was not called`) — 결선 본문을 제거한 상태에서
 * 재실행해 dispatch 0 회 RED 를 실측하고, 복원 후 GREEN 전환을 확인했다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class TextLongPressExecuteGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    // element 선택 중 long-press 두 테스트의 ElementTransformController stateIn 용 — select/deselect 는 MutableStateFlow 동기
    // 대입이라 이 스코프의 dispatcher 선택은 결과에 영향 없다(Unconfined 로 충분).
    private val controllerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDownScope() {
        controllerScope.cancel()
    }

    private val dpi = 72f
    private val tag = "inputLayer"
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f

    // page0(A5, dpi=72 에서 높이 약 595px) 안쪽 점 — 그 page 로 hit.
    private val insideX = 300f
    private val insideY = 300f

    // 노드 안(0~1200px) · page 영역(0~약 595px, 폭 0~약 420px) 밖 — 어떤 page 로도 hit 되지
    // 않음. 노드 밖(예: 5000f)은 Compose 히트테스트가 pointerInput 자체로 라우팅하지 않아
    // resolveHit 의 Empty 분기를 관측하지 못한다.
    private val outsideX = 300f
    private val outsideY = 900f

    private val longPressTimeoutMillis =
        android.view.ViewConfiguration.getLongPressTimeout().toLong()

    private fun a5PageDoc(overlays: List<PageElement> = emptyList()): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
    }

    /**
     * element 선택 중 long-press 두 테스트용 — bounds 는 self-hit/handle miss 성립에 유효하다(down 점(3_810_000 EMU)에서
     * 충분히 떨어진 값을 쓴다). hitTestOverlay 가 미스텁 null 이라 무관해지는 것은 step4(first-select)
     * 하나뿐이다.
     */
    private fun shapeAt(left: Long, top: Long, right: Long, bottom: Long): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left, top, right, bottom),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(left, top), PointEMU(right, bottom))
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    @Test
    fun `long-press inside a page dispatches SelectWordAt exactly once with IME sync order and no tap callback`() {
        val document = a5PageDoc()
        val expectedPageId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        // 글리프 폭 퇴화(Robolectric 실 측정) 등으로 실제로는 WordAbsentCaretPlaced 귀결이 흔하다
        // — 여기서는 그 인접 안전 leg(arm 미진입, G24 ⓐ)를 명시 고정한다. WordSelected leg 는
        // 별도 테스트(G24)가 담당한다.
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.WordAbsentCaretPlaced).asStateFlow()
        val events = mutableListOf<String>()
        every { editorViewModel.dispatch(any()) } answers {
            events.add("dispatch")
        }
        var onTapDispatchedCalls = 0
        var dragActiveCalls = 0

        hostAndLongPress(
            document = document,
            editorViewModel = editorViewModel,
            onTapDispatched = { onTapDispatchedCalls++ },
            onTextSelectionDispatching = { events.add("dispatching") },
            onTextSelectionDispatched = { events.add("dispatched") },
            onSelectionDragActiveChanged = { dragActiveCalls++ },
            downX = insideX,
            downY = insideY
        )

        // IDENTITY transform · dpi 72 · margin 0 · page top 0 이므로 (300px, 300px) 의 기대
        // page-local EMU 는 CoordinateSystem 산식 재유도 없이 독립 리터럴로 고정한다
        // (300 / 72 * 914400 = 3_810_000).
        val expectedPoint = PointEMU(3_810_000L, 3_810_000L)
        verify(exactly = 1) {
            editorViewModel.dispatch(
                match {
                    it is EditorCommand.SelectWordAt &&
                        it.pageId == expectedPageId &&
                        it.pointPageLocal == expectedPoint
                }
            )
        }
        assertThat(onTapDispatchedCalls).isEqualTo(0)
        assertThat(events).containsExactly("dispatching", "dispatch", "dispatched").inOrder()
        // G24 ⓐ — WordAbsentCaretPlaced 는 arm 에 진입하지 않으므로 드래그 신호가 0 회다.
        assertThat(dragActiveCalls).isEqualTo(0)
    }

    /**
     * G24 — `lastOutcome = WordSelected` leg. long-press 로 단어가 실제로 선택되면 손을 떼지
     * 않고 이어지는 드래그 arm 에 진입해(`TextInputHandler.longPress`), 이어지는 move 가
     * `ExtendSelection` 을 1회 dispatch 한다(target = movePx − grabOffset, grabOffset = downPx
     * − screenPx(단어 끝 focusRef)). `up()` 은 arm 이 남아 있어 이 leg 에 필수다.
     */
    @Test
    fun `long-press with WordSelected outcome enters drag arm and dispatches ExtendSelection on move (G24)`() {
        val document = a5PageDoc()
        val expectedPageId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.WordSelected).asStateFlow()
        // 이 하네스는 dispatch 를 실제로 selection 에 반영하지 않으므로 이 flow 값은 프레임
        // 내내 불변이다 — 외부 소거의 값 비교는 값이 바뀔 때만 트리거되므로 collapsed 여부와
        // 무관하게 이 leg 에서는 트리거되지 않는다.
        val selectionFlow = MutableStateFlow(Selection.collapsed(stableCursor()))
        every { editorViewModel.selection } returns selectionFlow.asStateFlow()
        val dragActiveEvents = mutableListOf<Boolean>()

        // endFocusRef 를 화면 px (200, 300) 에 두는 page-local EMU(dpi 72 · IDENTITY ·
        // margins 0 · page top 0 → EMU = px * 12700). grabOffset = down(300,300) −
        // focusRef(200,300) = (100, 0).
        val endFocusRefEmu = PointEMU(200L * 12_700L, 300L * 12_700L)
        val anchors = SelectionHandleAnchors(
            start = PageAnchoredPoint(expectedPageId, endFocusRefEmu),
            end = PageAnchoredPoint(expectedPageId, endFocusRefEmu),
            startFocusRef = PageAnchoredPoint(expectedPageId, endFocusRefEmu),
            endFocusRef = PageAnchoredPoint(expectedPageId, endFocusRefEmu)
        )

        hostAndLongPress(
            document = document,
            editorViewModel = editorViewModel,
            onTapDispatched = {},
            onTextSelectionDispatching = {},
            onTextSelectionDispatched = {},
            selectionHandleAnchorsProvider = { anchors },
            onSelectionDragActiveChanged = { dragActiveEvents.add(it) },
            downX = insideX,
            downY = insideY,
            afterTimeout = {
                moveTo(Offset(insideX + 10f, insideY))
                up()
            }
        )

        // target = move(310,300) − grabOffset(100,0) = (210,300) → EMU (210*12700, 300*12700).
        val expectedTarget = PointEMU(210L * 12_700L, 300L * 12_700L)
        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(
                    com.starpiece.typen.domain.editor.CursorTarget.Coordinate(expectedPageId, expectedTarget)
                )
            )
        }
        // 핸들 grab 이 아니라 long-press 유지 드래그 진입이므로 AlignSelectionFocus 는 0 회.
        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.AlignSelectionFocus }) }
        assertThat(dragActiveEvents).containsExactly(true, false).inOrder()
    }

    private fun stableCursor() = com.starpiece.typen.domain.editor.Cursor(
        paragraphId = com.starpiece.typen.core.document.model.ParagraphId.generate(),
        charOffset = 0
    )

    @Test
    fun `long-press outside any page dispatches nothing`() {
        val document = a5PageDoc()

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)

        hostAndLongPress(
            document = document,
            editorViewModel = editorViewModel,
            onTapDispatched = {},
            onTextSelectionDispatching = {},
            onTextSelectionDispatched = {},
            downX = outsideX,
            downY = outsideY
        )

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    /**
     * 단어가 선택됐다는(선택이 접히지 않았다는) 단언은 relaxed mock EditorViewModel 하네스에서 dispatch 가 selection 을
     * 바꾸지 않아 관측 불가(vacuous)이므로 생략한다 — 실기기 검증 몫이다.
     */
    @Test
    fun `long-press inside a page with selected element deselects then dispatches SelectWordAt in order`() {
        val shape = shapeAt(0, 0, 100_000, 100_000)
        val document = a5PageDoc(overlays = listOf(shape))
        val expectedPageId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.WordAbsentCaretPlaced).asStateFlow()
        val events = mutableListOf<String>()
        every { editorViewModel.dispatch(any()) } answers { events.add("dispatch") }
        var onTapDispatchedCalls = 0

        val sc = ElementTransformController(
            editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope
        )
        val ic = ElementTransformController(
            editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope
        )
        sc.select(shape.id)
        val elementControllers = ElementControllerSet(
            sc,
            ic,
            hitTestOverlay = { _, _, _ -> null },
            onDeselectShape = { events.add("deselect"); sc.deselect() },
            onDeselectImage = { ic.deselect() }
        )

        // shape bounds(0,0~100000,100000) 는 down 점(3810000,3810000 EMU) 과 멀어 self-hit/handle
        // 모두 miss — resolveHit 은 element miss + 선택 존재로 TextWithElementSelected(step5).
        hostAndLongPress(
            document = document,
            editorViewModel = editorViewModel,
            onTapDispatched = { onTapDispatchedCalls++ },
            onTextSelectionDispatching = { events.add("dispatching") },
            onTextSelectionDispatched = { events.add("dispatched") },
            downX = insideX,
            downY = insideY,
            elementControllers = elementControllers
        )

        val expectedPoint = PointEMU(3_810_000L, 3_810_000L)
        verify(exactly = 1) {
            editorViewModel.dispatch(
                match {
                    it is EditorCommand.SelectWordAt &&
                        it.pageId == expectedPageId &&
                        it.pointPageLocal == expectedPoint
                }
            )
        }
        // ElementDeselect 분기가 Deselect(=deselectAll + 커서 배치) 로
        // 라우팅되지 않음을 봉인. 단어 선택 뒤 선택이 다시 접히지 않는지는 EditorScreen 소관이라 이 하네스 밖이다.
        verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() }
        assertThat(sc.selectedId.value).isNull()
        assertThat(onTapDispatchedCalls).isEqualTo(0)
        assertThat(events).containsExactly("deselect", "dispatching", "dispatch", "dispatched").inOrder()
    }

    @Test
    fun `long-press outside any page with selected element neither deselects nor dispatches`() {
        val shape = shapeAt(0, 0, 100_000, 100_000)
        val document = a5PageDoc(overlays = listOf(shape))

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()

        val sc = ElementTransformController(
            editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope
        )
        val ic = ElementTransformController(
            editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), controllerScope
        )
        sc.select(shape.id)
        var deselectShapeCalls = 0
        var deselectImageCalls = 0
        val elementControllers = ElementControllerSet(
            sc,
            ic,
            hitTestOverlay = { _, _, _ -> null },
            onDeselectShape = { deselectShapeCalls++; sc.deselect() },
            onDeselectImage = { deselectImageCalls++; ic.deselect() }
        )

        // page 밖(outsideY) — resolveHit step2 page miss 이므로 element 해제 · 단어 선택 대상이 아니다.
        hostAndLongPress(
            document = document,
            editorViewModel = editorViewModel,
            onTapDispatched = {},
            onTextSelectionDispatching = {},
            onTextSelectionDispatched = {},
            downX = outsideX,
            downY = outsideY,
            elementControllers = elementControllers
        )

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(deselectShapeCalls).isEqualTo(0)
        assertThat(deselectImageCalls).isEqualTo(0)
        assertThat(sc.selectedId.value).isEqualTo(shape.id)
    }

    private fun hostAndLongPress(
        document: Document,
        editorViewModel: EditorViewModel,
        onTapDispatched: () -> Unit,
        onTextSelectionDispatching: () -> Unit,
        onTextSelectionDispatched: () -> Unit,
        downX: Float,
        downY: Float,
        elementControllers: ElementControllerSet? = null,
        selectionHandleAnchorsProvider: () -> SelectionHandleAnchors? = { null },
        onSelectionDragActiveChanged: (Boolean) -> Unit = {},
        afterTimeout: (androidx.compose.ui.test.TouchInjectionScope.() -> Unit)? = null
    ) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val handwritingViewModel = mockk<HandwritingViewModel>(relaxed = true)
        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp = with(density) { nodeWidthPx.toDp() }
            val hDp = with(density) { nodeHeightPx.toDp() }
            Box(Modifier.size(wDp, hDp)) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.TextInput,
                    fingerAsPenEnabled = false,
                    penConfig = PenConfig(),
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = handwritingViewModel,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    onTapDispatched = onTapDispatched,
                    onTextSelectionDispatching = onTextSelectionDispatching,
                    onTextSelectionDispatched = onTextSelectionDispatched,
                    selectionHandleAnchorsProvider = selectionHandleAnchorsProvider,
                    onSelectionDragActiveChanged = onSelectionDragActiveChanged,
                    elementControllers = elementControllers,
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(Offset(downX, downY))
        }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()
        if (afterTimeout != null) {
            composeTestRule.onNodeWithTag(tag).performTouchInput(afterTimeout)
            composeTestRule.waitForIdle()
        }
    }
}
