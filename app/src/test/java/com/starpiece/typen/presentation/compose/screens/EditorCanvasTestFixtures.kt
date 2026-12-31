package com.starpiece.typen.presentation.compose.screens

import android.content.ContentResolver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import com.starpiece.typen.FakeImageIntake
import com.starpiece.typen.core.document.testing.TestImageLodEncoder
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ImageViewModel
import com.starpiece.typen.application.viewmodel.RevealRequest
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.application.viewmodel.ViewportHoldRequest
import com.starpiece.typen.application.viewmodel.element.ContextMenuRequest
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.typen.core.document.OverlayReorder
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.body.MediaBody
import com.starpiece.typen.core.document.body.MediaBodyKey
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.layout.LayoutEngine
import com.starpiece.typen.core.layout.LayoutEngineImpl
import com.starpiece.typen.core.layout.PageFlowAxis
import com.starpiece.typen.core.layout.ViewportAnchor
import com.starpiece.typen.core.layout.ViewportHoldAnchor
import com.starpiece.typen.core.layout.cache.LayoutCacheConfig
import com.starpiece.typen.core.layout.testing.MockSingleLineBreaker
import com.starpiece.typen.core.layout.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.ImageRenderer
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.RenderingPipeline
import com.starpiece.typen.core.rendering.ShapeRenderer
import com.starpiece.typen.core.rendering.ViewportCalculator
import com.starpiece.typen.core.rendering.image.cache.ScreenOriginalBitmaps
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.domain.image.ImageEngineImpl
import com.starpiece.typen.domain.preferences.DefaultPageFlowAxisPolicy
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import com.starpiece.typen.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.typen.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.typen.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.application.viewmodel.element.LassoKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.core.layout.DefaultElementPagePlacement
import com.starpiece.typen.core.layout.DefaultElementPageTranslation
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 편집 캔버스([EditorCanvas]) 호스팅 테스트의 인자 생성기 — 프로덕션 시그니처는 묶음 인자 15개에 기본값이 `modifier` 하나뿐이라,
 * 테스트가 재지 않는 협력자는 여기서 채운다.
 *
 * 세션의 ViewModel 4종은 테스트가 넘기지 않으면 실물을 직접 만든다(테스트용 DI 없이 — 각 ViewModel 단위 테스트가 생성자로 만드는
 * 형태). 협력자 기본값은 호스팅 테스트가 이전부터 넘기던 대역 — 렌더러는 relaxed mock, 원본 비트맵은 [NoOpScreenOriginalBitmaps],
 * 레이아웃 엔진은 고정 측정의 실 [LayoutEngineImpl] 이다.
 */
internal object EditorCanvasTestFixtures {

    /** 고정 측정 실 레이아웃 엔진 — 한 줄 50 000 EMU. */
    fun layoutEngine(): LayoutEngine = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /**
     * 편집 세션 — 넘기지 않은 ViewModel 은 [document] 를 첫 문서로 갖는 실물로 만든다. element 제어는 두 ViewModel 의 조작
     * controller 와 [layoutEngine] 의 hit 판정(편집 ViewModel 의 현재 문서)으로 조립한다.
     */
    fun session(
        document: Document,
        renderingPipeline: RenderingPipeline,
        viewportCalculatorFor: (PageFlowAxis) -> ViewportCalculator,
        inputCoordinateResolverFor: (PageFlowAxis) -> InputCoordinateResolver,
        editorViewModel: EditorViewModel? = null,
        handwritingViewModel: HandwritingViewModel? = null,
        shapeViewModel: ShapeViewModel? = null,
        imageViewModel: ImageViewModel? = null,
        elementControllers: ElementControllerSet? = null,
        lassoController: LassoSelectionController? = null,
        layoutEngine: LayoutEngine? = null,
        shapeRenderer: ShapeRenderer? = null,
        imageRenderer: ImageRenderer? = null,
        screenOriginalBitmaps: ScreenOriginalBitmaps? = null,
    ): EditorCanvasSession {
        val engine = layoutEngine ?: layoutEngine()
        val editor = editorViewModel ?: EditorViewModel(
            editorEngine = EditorEngineImpl(layoutEngine = engine, pageTranslation = DefaultElementPageTranslation()),
            // 편집 ViewModel 의 첫 문서는 첫 페이지가 PermanentPage 여야 한다 — 페이지가 아직 없는 문서(비동기 로드 전)는 빈 문서로
            initialDocument = document.takeIf { firstParagraphCursor(it) != null } ?: Document.createEmpty()
        )
        val shapes = shapeViewModel ?: ShapeViewModel(shapeEngine = ShapeEngineImpl(), editorViewModel = editor, placement = DefaultElementPagePlacement(), cropGeometry = DefaultImageCropGeometry(), pageTranslation = DefaultElementPageTranslation())
        val images = imageViewModel ?: ImageViewModel(
            imageEngine = ImageEngineImpl(),
            editorViewModel = editor,
            contentResolver = mockk<ContentResolver>(relaxed = true),
            imageIntake = FakeImageIntake(),
            imageLodEncoder = TestImageLodEncoder,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )
        val controllers = elementControllers ?: ElementControllerSet(
            shapeController = shapes.transformController,
            imageController = images.transformController,
            hitTestOverlay = { pageId, point, isCandidate ->
                engine.hitTestOverlay(editor.document.value, pageId, point, isCandidate)
            },
            onSelectShape = { shapes.selectShape(it) },
            onSelectImage = { images.selectImage(it) },
            onDeselectShape = { shapes.deselectShape() },
            onDeselectImage = { images.deselectImage() }
        )
        return EditorCanvasSession(
            editorViewModel = editor,
            handwritingViewModel = handwritingViewModel ?: HandwritingViewModel(editor),
            shapeViewModel = shapes,
            imageViewModel = images,
            elementControllers = controllers,
            lassoController = lassoController ?: LassoSelectionController(
                editorViewModel = editor,
                elementControllers = controllers,
                hitTestLasso = { pageId, lasso, isCandidate ->
                    engine.hitTestLasso(editor.document.value, pageId, lasso, isCandidate, { stroke -> stroke.pointSource(editor.bodies) })
                },
                pageRect = { pageId -> editor.document.value.findPage(pageId)?.pageSettings?.pageSize?.toRectEMU() },
                scope = CoroutineScope(Dispatchers.Unconfined),
                placement = DefaultElementPagePlacement()
            ),
            collaborators = EditorCanvasCollaborators(
                renderingPipeline = renderingPipeline,
                layoutEngine = engine,
                strokeRenderer = mockk(relaxed = true),
                shapeRenderer = shapeRenderer ?: mockk(relaxed = true),
                imageRenderer = imageRenderer ?: mockk(relaxed = true),
                screenOriginalBitmaps = screenOriginalBitmaps ?: NoOpScreenOriginalBitmaps(),
                viewportCalculatorFor = viewportCalculatorFor,
                inputCoordinateResolverFor = inputCoordinateResolverFor,
            ),
        )
    }

    /** [document] 첫 페이지(PermanentPage)의 첫 문단 시작 커서 — 없으면 null. */
    fun firstParagraphCursor(document: Document): Cursor? =
        (document.pages.firstOrNull() as? PermanentPage)?.flow?.paragraphs?.firstOrNull()?.let { Cursor(paragraphId = it.id, charOffset = 0) }

    /**
     * 문서에 없는 문단을 가리키는 커서 — 캐럿 위치가 해석되지 않아(레이아웃 엔진이 null 을 돌려준다) 캐럿 소비자(캐럿 layer ·
     * 캐럿 추종 키)가 좌표 resolver 를 부르지 않는다. 다른 소비자의 resolver 호출만 재는 테스트가 쓴다.
     */
    fun unplacedCursor(): Cursor = Cursor(paragraphId = ParagraphId.generate(), charOffset = 0)

    /** 메뉴 신호 없는 element 메뉴(항목 = 삭제 하나). */
    fun noElementMenu(): ElementMenuBinding = ElementMenuBinding(
        request = null,
        actions = listOf(SelectedElementMenuAction.Delete),
        isActionEnabled = { true },
        onDelete = {},
        onCrop = {},
        onReorder = {},
        onDismiss = {},
        onCut = {},
        onCopy = {},
    )

    /** 붙여넣기 메뉴 없는 올가미 메뉴(실행 · 닫기 무동작). */
    fun noLassoMenu(): LassoMenuBinding = LassoMenuBinding(
        onBundleAction = {},
        onBundleDismiss = {},
        pasteMenuAt = null,
        onPaste = {},
        onPasteDismiss = {},
        onLongPress = { _, _ -> },
    )

    /** 메뉴 신호 없는 텍스트 메뉴. */
    fun noTextMenu(): TextMenuBinding = TextMenuBinding(
        request = null,
        actions = emptyList(),
        isActionEnabled = { true },
        onAction = {},
        onDismiss = {},
    )

    /** 무동작 입력 콜백(넘긴 것만 결선). */
    fun inputCallbacks(
        onTapDispatched: () -> Unit = {},
        onTapOutsidePage: () -> Unit = {},
        onSelectionChanging: () -> Unit = {},
        onTextSelectionDispatching: () -> Unit = {},
        onTextSelectionDispatched: () -> Unit = {},
    ): CanvasInputCallbacks =
        CanvasInputCallbacks(onTapDispatched, onTapOutsidePage, onSelectionChanging, onTextSelectionDispatching, onTextSelectionDispatched, onFormulaTapped = {})

    /** 뷰포트 요청 없음 · 복원 앵커 없음. */
    fun noViewportRequests(): ViewportRequests = ViewportRequests(pageJump = null, reveal = null, hold = null, restoreAnchor = null)

    /** 무동작 뷰포트 콜백(넘긴 것만 결선). IME 축소량은 0. */
    fun viewportCallbacks(
        onPageJumpHandled: () -> Unit = {},
        onRevealHandled: () -> Unit = {},
        onViewportHoldHandled: () -> Unit = {},
        onViewportAnchorProviderChanged: ((() -> ViewportHoldAnchor?)?) -> Unit = {},
        onCurrentPageChanged: (PageId) -> Unit = {},
        onViewportAnchorCaptured: (ViewportAnchor?) -> Unit = {},
        onDocumentColorSnapshotProviderChanged: ((suspend () -> DocumentColorSnapshot?)?) -> Unit = {},
        imeShrinkPx: () -> Int = { 0 },
    ): ViewportCallbacks = ViewportCallbacks(
        onPageJumpHandled, onRevealHandled, onViewportHoldHandled, onViewportAnchorProviderChanged,
        onCurrentPageChanged, onViewportAnchorCaptured, onDocumentColorSnapshotProviderChanged, imeShrinkPx,
    )
}

/** 준비 신호가 오르지 않고 보존 · 디코드 요청을 버리는 원본 비트맵 대역. */
internal class NoOpScreenOriginalBitmaps : ScreenOriginalBitmaps {
    override val readyEpoch: StateFlow<Long> = MutableStateFlow(0L)
    override fun retain(keys: Set<MediaBodyKey>) = Unit
    override suspend fun awaitDecoded(bodies: Map<MediaBodyKey, MediaBody>, session: BodyLookup) = Unit
}

/**
 * 편집 캔버스 호스팅 어댑터 — 테스트가 지금 재는 협력자 · 값만 이름 인자로 넘기고, 나머지는 [EditorCanvasTestFixtures] 의 기본으로
 * 채워 프로덕션 [EditorCanvas] 를 부른다. 협력자 인자의 null 은 "없음"이 아니라 픽스처 기본이다(프로덕션 캔버스는 협력자가 빠진
 * 조립을 받지 않는다).
 *
 * 세션 묶음은 넘긴 ViewModel · 컨트롤러 · 레이아웃 엔진 · 도형 렌더러 · 원본 비트맵이 바뀔 때만 다시 만든다 — 픽스처가 만든 실
 * ViewModel 이 재구성마다 새로 만들어지지 않게 하고, 테스트가 ViewModel 을 갈아 끼우면 캔버스가 새 것을 받게 한다. 렌더링
 * 파이프라인 · 이미지 렌더러는 호출 인자에서 즉석 생성되는 경우가 있어 키에 넣지 않는다(첫 구성의 것을 쓴다). viewport 산출점 ·
 * 좌표 resolver 함수는 최신 값을 따른다. 나머지 묶음은 넘긴 값으로 매 구성 다시 만든다.
 *
 * 테스트가 커서를 넘기지 않으면 첫 구성 문서의 첫 문단 시작 고정 커서(문서에 문단이 없으면 세션이 만든 빈 문서의 첫 문단)를,
 * 선택을 넘기지 않으면 그 커서의 collapsed 선택을 쓴다 — 기본 커서는 문서 변경을 따라가지 않아, 테스트가 재지 않는 커서 추종이
 * 뷰포트를 움직이지 않는다.
 */
@Composable
internal fun TestEditorCanvas(
    document: Document,
    inputMode: InputMode,
    imeSessionActive: Boolean = true,
    renderingPipeline: RenderingPipeline,
    viewportCalculatorFor: (PageFlowAxis) -> ViewportCalculator,
    inputCoordinateResolverFor: (PageFlowAxis) -> InputCoordinateResolver,
    pageFlowAxis: PageFlowAxis = DefaultPageFlowAxisPolicy.INITIAL,
    handwritingViewModel: HandwritingViewModel? = null,
    cursor: Cursor? = null,
    editorViewModel: EditorViewModel? = null,
    layoutEngine: LayoutEngine? = null,
    onTapDispatched: () -> Unit = {},
    onTapOutsidePage: () -> Unit = {},
    fingerAsPenEnabled: Boolean = false,
    penConfig: PenConfig = PenConfig.default(),
    eraserTipConfig: PenConfig = PenConfig.default().withPenType(PenType.ERASER),
    shapeViewModel: ShapeViewModel? = null,
    imageViewModel: ImageViewModel? = null,
    elementControllers: ElementControllerSet? = null,
    lassoController: LassoSelectionController? = null,
    selectedElementContextMenuRequest: ContextMenuRequest? = null,
    selectedElementMenuActions: List<SelectedElementMenuAction> = listOf(SelectedElementMenuAction.Delete),
    isSelectedElementActionEnabled: (SelectedElementMenuAction) -> Boolean = { true },
    onSelectedElementDelete: () -> Unit = {},
    onSelectedElementCrop: () -> Unit = {},
    onSelectedElementReorder: (OverlayReorder) -> Unit = {},
    onSelectedElementDismiss: () -> Unit = {},
    selection: Selection? = null,
    composingRange: Selection? = null,
    textContextMenuRequest: TextContextMenuRequest? = null,
    textContextMenuActions: List<TextContextMenuAction> = emptyList(),
    isTextContextMenuActionEnabled: (TextContextMenuAction) -> Boolean = { true },
    onTextContextMenuAction: (TextContextMenuAction) -> Unit = {},
    onTextContextMenuDismiss: () -> Unit = {},
    onTextSelectionDispatching: () -> Unit = {},
    onTextSelectionDispatched: () -> Unit = {},
    pageJumpRequest: PageId? = null,
    onPageJumpHandled: () -> Unit = {},
    revealRequest: RevealRequest? = null,
    onRevealHandled: () -> Unit = {},
    viewportHoldRequest: ViewportHoldRequest? = null,
    onViewportHoldHandled: () -> Unit = {},
    onViewportAnchorProviderChanged: ((() -> ViewportHoldAnchor?)?) -> Unit = {},
    onCurrentPageChanged: (PageId) -> Unit = {},
    shapeRenderer: ShapeRenderer? = null,
    imageRenderer: ImageRenderer? = null,
    screenOriginalBitmaps: ScreenOriginalBitmaps? = null,
    imeShrinkPx: () -> Int = { 0 },
    restoreAnchor: ViewportAnchor? = null,
    onViewportAnchorCaptured: (ViewportAnchor?) -> Unit = {},
    onDocumentColorSnapshotProviderChanged: ((suspend () -> DocumentColorSnapshot?)?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val currentViewportCalculatorFor by rememberUpdatedState(viewportCalculatorFor)
    val currentInputCoordinateResolverFor by rememberUpdatedState(inputCoordinateResolverFor)
    val session = remember(
        editorViewModel, handwritingViewModel, shapeViewModel, imageViewModel, elementControllers, lassoController, layoutEngine,
        shapeRenderer, screenOriginalBitmaps
    ) {
        EditorCanvasTestFixtures.session(
            document = document,
            renderingPipeline = renderingPipeline,
            viewportCalculatorFor = { axis -> currentViewportCalculatorFor(axis) },
            inputCoordinateResolverFor = { axis -> currentInputCoordinateResolverFor(axis) },
            editorViewModel = editorViewModel,
            handwritingViewModel = handwritingViewModel,
            shapeViewModel = shapeViewModel,
            imageViewModel = imageViewModel,
            elementControllers = elementControllers,
            lassoController = lassoController,
            layoutEngine = layoutEngine,
            shapeRenderer = shapeRenderer,
            imageRenderer = imageRenderer,
            screenOriginalBitmaps = screenOriginalBitmaps,
        )
    }
    val defaultCursor = remember {
        EditorCanvasTestFixtures.firstParagraphCursor(document)
            ?: EditorCanvasTestFixtures.firstParagraphCursor(session.editorViewModel.document.value)!!
    }
    val effectiveCursor = cursor ?: defaultCursor
    EditorCanvas(
        session = session,
        document = document,
        cursor = effectiveCursor,
        selection = selection ?: Selection.collapsed(effectiveCursor),
        composingRange = composingRange,
        inputMode = inputMode,
        imeSessionActive = imeSessionActive,
        pageFlowAxis = pageFlowAxis,
        rotationSnapEnabled = true,
        pen = CanvasPenState(fingerAsPenEnabled, penConfig, eraserTipConfig, LassoKind.entries.toSet()),
        elementMenu = ElementMenuBinding(
            request = selectedElementContextMenuRequest,
            actions = selectedElementMenuActions,
            isActionEnabled = isSelectedElementActionEnabled,
            onDelete = onSelectedElementDelete,
            onCrop = onSelectedElementCrop,
            onReorder = onSelectedElementReorder,
            onDismiss = onSelectedElementDismiss,
            onCut = {},
            onCopy = {},
        ),
        lassoMenu = EditorCanvasTestFixtures.noLassoMenu(),
        textMenu = TextMenuBinding(
            request = textContextMenuRequest,
            actions = textContextMenuActions,
            isActionEnabled = isTextContextMenuActionEnabled,
            onAction = onTextContextMenuAction,
            onDismiss = onTextContextMenuDismiss,
        ),
        input = EditorCanvasTestFixtures.inputCallbacks(
            onTapDispatched = onTapDispatched,
            onTapOutsidePage = onTapOutsidePage,
            onTextSelectionDispatching = onTextSelectionDispatching,
            onTextSelectionDispatched = onTextSelectionDispatched,
        ),
        viewportRequests = ViewportRequests(
            pageJump = pageJumpRequest,
            reveal = revealRequest,
            hold = viewportHoldRequest,
            restoreAnchor = restoreAnchor,
        ),
        viewportCallbacks = EditorCanvasTestFixtures.viewportCallbacks(
            onPageJumpHandled = onPageJumpHandled,
            onRevealHandled = onRevealHandled,
            onViewportHoldHandled = onViewportHoldHandled,
            onViewportAnchorProviderChanged = onViewportAnchorProviderChanged,
            onCurrentPageChanged = onCurrentPageChanged,
            onViewportAnchorCaptured = onViewportAnchorCaptured,
            onDocumentColorSnapshotProviderChanged = onDocumentColorSnapshotProviderChanged,
            imeShrinkPx = imeShrinkPx,
        ),
        modifier = modifier,
    )
}
