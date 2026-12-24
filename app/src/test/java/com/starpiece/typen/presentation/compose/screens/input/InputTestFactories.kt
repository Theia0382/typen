package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.IntSize
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.TextInteractionSession
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.LassoKind
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.ParagraphId
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.FormulaTarget
import com.starpiece.typen.domain.editor.LayoutBasis
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.presentation.rendering.InputCoordinateResolver
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow

/** 화면 변환 layer 의 pivot 이 (0, 0) 인 좌표 변환. [transformState] 를 주지 않으면 확대 · 이동이 없다. */
internal fun testMapping(
    documentProvider: () -> Document,
    resolver: InputCoordinateResolver,
    dpi: Float,
    transformState: () -> TransformState = { TransformState.IDENTITY }
): ScreenPageMapping = ScreenPageMapping(
    documentProvider = documentProvider,
    resolver = resolver,
    transformStateProvider = transformState,
    originXProvider = { 0f },
    originYProvider = { 0f },
    dpi = dpi
)

/** element 핸들 규격만 정한 hit 크기 — 텍스트 선택 핸들은 잡히지 않는다. */
internal fun testHitMetrics(
    elementHandleHitRadiusPx: Float,
    elementRotationHandleOffsetPx: Float,
    selectionHandleSizePx: Float = 0f,
    selectionHandleHitRadiusPx: Float = 0f
): HitMetricsPx = HitMetricsPx(
    elementHandleHitRadiusPx = elementHandleHitRadiusPx,
    elementRotationHandleOffsetPx = elementRotationHandleOffsetPx,
    selectionHandleSizePx = selectionHandleSizePx,
    selectionHandleHitRadiusPx = selectionHandleHitRadiusPx
)

/** 아무 일도 하지 않는 콜백 묶음. 관측할 것만 바꿔 쓴다. */
internal fun testTextInputCallbacks(
    onSelectionChanging: () -> Unit = {},
    onTapDispatched: () -> Unit = {},
    onTextSelectionDispatching: () -> Unit = {},
    onTextSelectionDispatched: () -> Unit = {},
    onTapOutsidePage: () -> Unit = {},
    formulaAt: (PageId, PointEMU, LayoutBasis?) -> FormulaTarget? = { _, _, _ -> null },
    onFormulaTapped: (FormulaTarget) -> Unit = {},
    imeSessionActive: () -> Boolean = { true },
    onDragActiveChanged: (Boolean) -> Unit = {}
): TextInputCallbacks = TextInputCallbacks(
    onSelectionChanging = onSelectionChanging,
    onTapDispatched = onTapDispatched,
    onTextSelectionDispatching = onTextSelectionDispatching,
    onTextSelectionDispatched = onTextSelectionDispatched,
    onTapOutsidePage = onTapOutsidePage,
    formulaAt = formulaAt,
    onFormulaTapped = onFormulaTapped,
    imeSessionActive = imeSessionActive,
    onDragActiveChanged = onDragActiveChanged
)

/** 화면을 옮기지 않는 텍스트 처리기 — viewport 가 측정되지 않아 가장자리 자동 스크롤이 돌지 않는다. */
internal fun testTextInputHandler(
    mapping: ScreenPageMapping,
    editing: TextInteractionSession,
    callbacks: TextInputCallbacks = testTextInputCallbacks(),
    anchors: () -> SelectionHandleAnchors? = { null }
): TextInputHandler = TextInputHandler(
    mapping = mapping,
    editing = editing,
    callbacks = callbacks,
    anchorsProvider = anchors,
    viewport = InputViewportWriter(
        mapping = mapping,
        transformStateProvider = { TransformState.IDENTITY },
        viewportCalculator = null,
        viewportSizeProvider = { IntSize.Zero },
        onViewportTransform = {}
    ),
    edgeBandPx = 0f,
    density = 1f
)

/** 손가락이 [pos] 에서 떨어진 순간. */
internal fun touchUpAt(pos: PointPx): PointerSample = PointerSample(pos, uptimeMillis = 0L, type = PointerType.Touch)

/**
 * element 하나를 잡고 끈다 — 실 [ElementInputHandler] 와 실 좌표 변환을 쓴다. 변환 layer 의 확대 · 이동은 없다.
 *
 * 문서는 부를 때마다 받는다 — 실제 입력처럼 프레임마다 그때의 문서를 읽는다.
 */
internal class ElementDragDriver(
    controllers: ElementControllerSet,
    resolver: InputCoordinateResolver,
    dpi: Float
) {
    private lateinit var document: Document
    private var drag: ElementDrag? = null
    private val handler = ElementInputHandler(testMapping({ document }, resolver, dpi), controllers, onSelectionChanging = {})

    /** 잡은 순간의 회전 중심(content-global EMU). */
    val rotationCenter: PointEMU? get() = drag?.rotationCenter

    fun grab(hit: HitTarget.Element, document: Document) {
        this.document = document
        drag = handler.grab(hit)
    }

    fun dragTo(pos: PointPx, document: Document, rotationSnap: Boolean = true) {
        this.document = document
        drag?.dragTo(pos, rotationSnap)
    }
}

/** 좌표 변환을 쓰지 않는 조작(controller 찾기 · 컨텍스트 메뉴)만 시험하는 element 처리기. */
internal fun testElementInputHandler(controllers: ElementControllerSet): ElementInputHandler = ElementInputHandler(
    mapping = testMapping({ error("좌표 변환을 쓰지 않는 조작이다") }, ViewportManagerImpl(PageFlowAxis.VERTICAL), dpi = 160f),
    controllers = controllers,
    onSelectionChanging = {}
)

/** 콜백을 관측하지 않는 배치 처리기 — 누르기 · 끌기의 점만 본다. */
internal fun testPlacementHandler(mapping: ScreenPageMapping): PlacementInputHandler =
    PlacementInputHandler(mapping, onGhost = { _, _ -> }, onGhostClear = {}, onCommit = { _, _ -> })

/** 명령을 받기만 하는 편집 대상 — 접힌 선택이고, 마지막 명령의 결과는 늘 [outcome] 이다. */
internal fun recordingEditor(outcome: ExecutionOutcome): EditorViewModel = mockk(relaxed = true) {
    every { selection } returns MutableStateFlow(Selection.collapsed(Cursor(ParagraphId.generate(), 0)))
    every { lastOutcome } returns MutableStateFlow(outcome)
}

/** 네 기준점이 모두 [pageId] 의 [point] 인 핸들 — 핸들이 떠 있기만 하면 되는 테스트용. */
internal fun handleAnchorsAt(pageId: PageId, point: PointEMU): SelectionHandleAnchors {
    val at = PageAnchoredPoint(pageId, point)
    return SelectionHandleAnchors(start = at, end = at, startFocusRef = at, endFocusRef = at)
}

/** 종류를 모두 고르는 올가미 처리기. */
internal fun testLassoHandler(
    mapping: ScreenPageMapping,
    lasso: LassoSelectionController,
    touchSlop: Float = 18f,
    onLongPress: (PageId, PointEMU) -> Unit = { _, _ -> }
): LassoInputHandler = LassoInputHandler(
    mapping = mapping,
    lasso = lasso,
    kinds = { LassoKind.entries.toSet() },
    touchSlop = touchSlop,
    onLongPress = onLongPress,
    onSelectionChanging = {}
)

/** 첫 down 에서 [elapsedMillis] 지난 프레임. */
internal fun drawingSample(x: Float, y: Float, pressure: Float = 1f, elapsedMillis: Long = 0L): DrawingSample =
    DrawingSample(PointPx(x, y), pressure, elapsedMillis, movedPx = 0f)
