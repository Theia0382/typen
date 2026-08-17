package com.starpiece.docunote.presentation.compose.screens.components

import android.graphics.Canvas
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.element.ElementTransformController
import com.starpiece.docunote.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.docunote.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.math.hypot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * DOCUNOTE-248 Stage 1 프로브 2 — 실호스트 seam 성립 여부 + 진입 transform non-identity 실측 +
 * P2("Popup = outer Box 직계") 판별 가능성을 확인한다.
 *
 * 세 판정은 서로 독립이며 각각 별도 `@Test` 로 채록한다 (하나가 축퇴해도 나머지 판정을 가린다).
 *
 * # 프로덕션 접촉 0
 *
 * production 코드는 어떤 방식으로도 수정하지 않는다 — [EditorCanvas] / [ElementControllerSet] /
 * [ElementTransformController] 의 기존 public 계약만 소비한다.
 *
 * @see SelectedElementContextMenuPopupPlumbingProbeTest 프로브 1 — popup sub-window 배치 plumbing
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SelectedElementContextMenuSeamAndTransformProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private class NoOpRenderingPipeline : RenderingPipeline {
        override fun renderPage(
            canvas: Canvas,
            document: Document,
            page: Page,
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun renderDocument(
            document: Document,
            mediaContext: RenderMediaContext,
            onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
            onPageEnd: (page: Page, pageIndex: Int) -> Unit
        ) { /* no-op */ }

        override fun renderViewport(
            canvas: Canvas,
            document: Document,
            viewportPages: List<PageViewport>,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<ElementId>
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    private val viewportWidth = 2000
    private val viewportHeight = 1400

    // ==========================================================================================
    // 절차 2 — seam (S-a 1순위: 실 long-press 경로 — 실측 불성립, 음성 소견을 그대로 채록)
    // ==========================================================================================

    /**
     * S-a — 프로덕션 long-press 경로(`EditorCanvas` 실 pointerInput → `DefaultGestureEngine` →
     * `executeElementContextMenu`) 를 그대로 구동해, 페이지 전체를 덮는 shape 위 단일 포인터
     * long-press 가 [ElementTransformController.contextMenuRequest] 를 emit 하는지 시도한다.
     *
     * # 실측 결론 — 이 하네스에서 S-a 는 불성립한다 (원인: 아래)
     *
     * [androidx.compose.ui.test.longClick] 은 down 이후 `advanceEventTime(durationMillis)` 로
     * 합성 이벤트의 타임스탬프만 진행시키고 중간 move 이벤트를 주입하지 않는다. 반면 production
     * 의 long-press 검출은 `kotlinx.coroutines.withTimeoutOrNull(longPressTimeoutMillis)` 로
     * 실 coroutine delay 를 사용한다(`EditorInputLayer.kt` — SingleTouch 잔류 구간 절대
     * deadline). Robolectric 의 (paused) main looper 는 `Handler.postDelayed` 콜백을 자동으로
     * 흘리지 않으므로, 이 하네스의 `waitForIdle()`/이벤트 주입은 그 `delay` 를 실제로 경과시키지
     * 못한다 — 실측 결과 down 시점의 hit 판정조차 반영되지 않았다(`selectedElement`/`mode` 가
     * long-press 전후로 IDLE·null 그대로 — 아래 디버그 로그 채록). 이는 이벤트 라우팅 실패가
     * 아니라 **coroutine 시간 진행 메커니즘의 하네스 한계**로 판단된다.
     *
     * 이 negative 소견 자체가 Stage 1 의 판정 결과다 — Planning §4.7.3 프로브 2 실패 판정은
     * "S-a **와** S-b 가 모두 실패" 할 때만 발화하므로, 아래 [S-b 직접 emit 경로가 popup 렌더
     * 파이프라인을 실제로 구동한다] 가 성립하면 프로브 2 seam 판정은 **성공**(S-b 확정)이다.
     */
    @Test
    fun `S-a 실 long-press 는 이 하네스에서 seam 이 불성립한다 (음성 소견 — S-b 로 대체 확정)`() {
        val editorViewModel: EditorViewModel = mockk(relaxed = true)
        val shape = shapeCoveringPage()
        val document = documentWithShape(shape)
        val documentFlow = MutableStateFlow(document)
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        every { editorViewModel.documentVersion } returns MutableStateFlow(0L).asStateFlow()

        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default()
        )
        val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val shapeController = ElementTransformController(
            editorViewModel, ShapeElementRebuilder(), ShapeElement::class, controllerScope
        )
        val imageController = ElementTransformController(
            editorViewModel, ImageElementRebuilder(), ImageElement::class, controllerScope
        )
        val elementControllers = ElementControllerSet(
            shapeController,
            imageController,
            hitTestOverlay = { pid, point -> layoutEngine.hitTestOverlay(documentFlow.value, pid, point) }
        )

        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = editorViewModel,
                    layoutEngine = null,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = elementControllers,
                    shapeRenderer = null,
                    imageRenderer = null,
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        assertWithMessage(
            "seam 전제 (i) — long-press 전에 이미 context menu 신호가 non-null 이다 (fixture 오염)"
        ).that(shapeController.contextMenuRequest.value).isNull()

        val anchorNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR)
        anchorNode.performTouchInput {
            longClick(center)
        }
        composeTestRule.waitForIdle()

        println(
            "PROBE2_SA_DEBUG selectedShape=${shapeController.selectedElement.value?.id?.raw}" +
                " mode=${shapeController.mode.value} contextMenuRequest=${shapeController.contextMenuRequest.value}"
        )

        // 실측 결론(음성) — down 판정조차 이 하네스에서 반영되지 않는다. 이 단언이 GREEN 인 것
        // 자체가 "S-a 이 이 하네스에서 불성립한다" 는 Stage 1 의 채록된 소견이다 (KDoc 참조).
        assertWithMessage(
            "S-a 재실측 편차 — 이번 실행에서는 selectedElement 가 채워졌다. 하네스 조건이" +
                " 바뀌어 S-a 가 성립하게 됐을 수 있다 — 이 경우 Stage 1 결론(불성립)을 Worklog 에서" +
                " 재검토해야 한다(§4.7.3 사후 조정 금지 규율 — 값을 조용히 좇지 않는다)"
        ).that(shapeController.selectedElement.value).isNull()
        assertWithMessage("S-a 재실측 편차 — contextMenuRequest 가 채워졌다 (위와 동일 재검토 필요)")
            .that(shapeController.contextMenuRequest.value).isNull()
    }

    // ==========================================================================================
    // 절차 2 — seam (S-b 2순위: EditorCanvas 직접 emit — 확정 seam)
    // ==========================================================================================

    /**
     * S-b — Planning §4.7.2 절차 2 (2순위) 그대로: 제스처를 우회하고 `EditorCanvas` 의 공개
     * 파라미터 `selectedElementContextMenuRequest` 로 신호를 직접 emit 하며, [selectShape] 로
     * `ShapeViewModel` 의 선택 상태(id 대조 게이트 충족)를 함께 구성한다.
     *
     * S-a 가 이 하네스에서 불성립함을 실측했으므로(위), 이 테스트가 **확정 seam** 이다 — 성공
     * 시 Stage 4 층1 실노드 가드는 이 emit 경로(합성 하네스 위에서 [EditorCanvas] 의 popup 렌더
     * 블록 — `pageLocalEmuToScreenPx` forward + [SelectedElementContextMenu] Popup)를 그대로
     * 승계한다(§4.7.3 폴백 사다리 2단 — "합성 부모 실노드" 의 실체).
     *
     * 판정 — popup 이 실제로 렌더되어 [EditorCanvasTestTags.FIRST_PAGE_ANCHOR] 와 별개의 window
     * 에 `PopupLayout` view 로 등록되는지(경로 B, 프로브 1 확정 경로)를 잰다.
     */
    @Test
    fun `S-b EditorCanvas 직접 emit 이 popup 렌더 파이프라인을 실제로 구동한다`() {
        val editorViewModel: EditorViewModel = mockk(relaxed = true)
        val shapeEngine: ShapeEngine = mockk(relaxed = true)
        val shape = shapeCoveringPage()
        val document = documentWithShape(shape)
        val documentFlow = MutableStateFlow(document)
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        every { editorViewModel.documentVersion } returns MutableStateFlow(0L).asStateFlow()

        // ShapeViewModel.viewModelScope 는 Dispatchers.Main 이 설정돼 있어야 한다(AndroidX
        // ViewModel 표준 요구) — 이 테스트 메서드 범위로만 국소 설정하고 종료 시 원복한다.
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val shapeViewModel: ShapeViewModel
        try {
            shapeViewModel = ShapeViewModel(
                shapeEngine = shapeEngine,
                editorViewModel = editorViewModel
            )
            shapeViewModel.selectShape(shape.id)
        } finally {
            Dispatchers.resetMain()
        }

        val anchorEmu = PointEMU(shape.bounds.centerX, shape.bounds.top)
        val request = ContextMenuRequest(
            elementId = shape.id,
            anchor = anchorEmu
        )

        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = editorViewModel,
                    layoutEngine = null,
                    shapeViewModel = shapeViewModel,
                    imageViewModel = null,
                    elementControllers = null,
                    selectedElementContextMenuRequest = request,
                    shapeRenderer = null,
                    imageRenderer = null,
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        val layoutParams = pathBLayoutParams(0)
        println("PROBE2_SB_RESULT layoutParams=$layoutParams")

        assertWithMessage(
            "S-b 판정 — 직접 emit 한 ContextMenuRequest 가 popup 렌더로 이어지지 않았다" +
                " (PopupLayout view 를 windowManager 에서 찾지 못함) — seam 전면 불성립 후보"
        ).that(layoutParams).isNotNull()
    }

    // ==========================================================================================
    // 절차 3 — non-identity 실측
    // ==========================================================================================

    /**
     * 절차 3 — 진입(centered fit-whole) transform 이 scale=1 ∧ offset=(0,0) 인 identity 가 아님을
     * 실측한다. [EditorCanvasTestTags.FIRST_PAGE_ANCHOR] 의 local span 대 root span 비(=scale) 와,
     * [EditorCanvasTestTags.CONTENT_ANCHOR] / [EditorCanvasTestTags.GRAPHICS_LAYER_BOX] 의
     * `localToRoot(Offset.Zero)` 차(=병진 항)를 각각 잰다.
     */
    @Test
    fun `절차3 진입 fit-whole transform 이 non-identity 다 (scale 또는 병진)`() {
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val document = documentWithShape(shapeCoveringPage())

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = null,
                    layoutEngine = null,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        val firstPageNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR)
            .fetchSemanticsNode()
        val coords = firstPageNode.layoutInfo.coordinates
        val localWidth = coords.size.width.toFloat()
        val rootTopLeft = coords.localToRoot(Offset.Zero)
        val rootBottomRight = coords.localToRoot(Offset(localWidth, coords.size.height.toFloat()))
        val rootWidth = rootBottomRight.x - rootTopLeft.x
        val scale = if (localWidth != 0f) rootWidth / localWidth else Float.NaN

        val contentAnchorRoot = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        val graphicsLayerBoxRoot =
            composeTestRule.onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
                .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        val translationTerm = hypot(
            (contentAnchorRoot.x - graphicsLayerBoxRoot.x).toDouble(),
            (contentAnchorRoot.y - graphicsLayerBoxRoot.y).toDouble()
        )

        val isIdentity = kotlin.math.abs(scale - 1f) < 0.001f && translationTerm < 0.5
        assertWithMessage(
            "절차 3 판정 — 진입 transform 이 identity 다 (scale=$scale, 병진=$translationTerm)." +
                " P2 판별(§4.7.4)이 non-identity 상태를 요구하는데 이 하네스 조건(root ${viewportWidth}x" +
                "$viewportHeight, A4 Portrait)에서 identity 로 진입했다"
        ).that(isIdentity).isFalse()
    }

    // ==========================================================================================
    // 절차 4 — P2 판별 가능성 (합성 A/B)
    // ==========================================================================================

    /**
     * 절차 4 — Robolectric 의 window 배치 경로(경로 B — 확정 경로, 프로브 1 KDoc 참조)가 조상
     * `graphicsLayer` 변환을 Popup 의 `anchorBounds` 에 합성하는지 판별한다.
     *
     * pre-fix [SelectedElementContextMenu] 의 내부 provider 는 `anchorBounds` 를 소비하지 않으므로
     * (프로브 1 이 실측 확인) 이 판별에 쓸 수 없다 — 테스트 로컬 [PopupPositionProvider](Planning
     * §4.7.2 절차 5-b 사전 승인)로 `anchorBounds.topLeft` 를 그대로 echo 해 캡처한다.
     *
     * 구성 A(합성) — `Box(outer){ Box(graphicsLayer(scaleX=2, translationX=100)){ Popup } }`.
     * 구성 B(비합성) — `Box(outer){ Popup }` (graphicsLayer 조상 없음).
     * 두 구성의 Popup 이 동일한 위치에 emit 되도록 anchor 자체는 두 구성에서 동일하게 둔다 — 차이가
     * 있다면 오직 조상 graphicsLayer 의 합성 여부에서 기인한다.
     *
     * 구성 A(아래) 는 `graphicsLayer` 조상 안에서 Popup 을 emit 한다. 구성 B(비합성, 별도
     * `@Test`) 와 동일한 outer 위치·anchor 산식을 두고, `anchorBounds.topLeft` 캡처값과 경로 B
     * (WindowManager.LayoutParams) 실측값을 리터럴로 남긴다 — [ComposeUiTest] 는 테스트당 단일
     * `setContent` 만 허용하므로 A/B 를 별도 `@Test` 로 분리한다(상호 대조는 두 테스트의 실측
     * 리터럴을 Stage Worklog 에서 대조).
     */
    @Test
    fun `절차4-A P2 판별 — graphicsLayer 조상 안 Popup 의 anchorBounds`() {
        val captured = mutableListOf<IntOffset>()
        composeTestRule.setContent {
            Box(Modifier.testTag("P2_OUTER_A")) {
                Box(
                    Modifier
                        .testTag("P2_INNER_A")
                        .graphicsLayer(scaleX = 2f, scaleY = 2f, translationX = 100f)
                ) {
                    Popup(popupPositionProvider = capturingProvider { captured += it }) {
                        Box(Modifier.requiredSize(10.dp))
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        val layoutParams = pathBLayoutParams(0)

        assertWithMessage("구성 A — 캡처된 anchorBounds.topLeft 가 없다").that(captured).isNotEmpty()
        println("PROBE2_P2_RESULT_A captured=${captured.last()} layoutParams=$layoutParams")
        assertWithMessage(
            "구성 A — popup view 를 windowManager 에서 찾지 못해 경로 B 측정이 불가하다"
        ).that(layoutParams).isNotNull()
    }

    /** 절차 4 — 구성 B(비합성): `graphicsLayer` 조상 없이 동일 위치에서 Popup 을 emit. */
    @Test
    fun `절차4-B P2 판별 — graphicsLayer 조상 없는 Popup 의 anchorBounds`() {
        val captured = mutableListOf<IntOffset>()
        composeTestRule.setContent {
            Box(Modifier.testTag("P2_OUTER_B")) {
                Popup(popupPositionProvider = capturingProvider { captured += it }) {
                    Box(Modifier.requiredSize(10.dp))
                }
            }
        }
        composeTestRule.waitForIdle()
        val layoutParams = pathBLayoutParams(0)

        assertWithMessage("구성 B — 캡처된 anchorBounds.topLeft 가 없다").that(captured).isNotEmpty()
        println("PROBE2_P2_RESULT_B captured=${captured.last()} layoutParams=$layoutParams")
        assertWithMessage(
            "구성 B — popup view 를 windowManager 에서 찾지 못해 경로 B 측정이 불가하다"
        ).that(layoutParams).isNotNull()
    }

    private fun capturingProvider(onCapture: (IntOffset) -> Unit): PopupPositionProvider =
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                onCapture(anchorBounds.topLeft)
                return anchorBounds.topLeft
            }
        }

    /** 경로 B(WindowManager.LayoutParams 직독, 프로브 1 확정 경로) — index 번째 PopupLayout view. */
    private fun pathBLayoutParams(index: Int): IntOffset? {
        val shadowWm = Shadows.shadowOf(composeTestRule.activity.windowManager) as ShadowWindowManagerImpl
        val popupViews = shadowWm.views.filter { it.javaClass.simpleName == "PopupLayout" }
        val view = popupViews.getOrNull(index) ?: return null
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return null
        return IntOffset(params.x, params.y)
    }

    // ==========================================================================================
    // Fixtures
    // ==========================================================================================

    /** A4 세로 페이지 전체를 (여백 제외) 덮는 shape — 터치 타겟팅 불확실성 제거용. */
    private fun shapeCoveringPage(): ShapeElement {
        val margins = PageMargins.DEFAULT_40MM
        val pageSize = PageSize.A4
        val bounds = RectEMU(
            left = margins.left + 10_000L,
            top = margins.top + 10_000L,
            right = pageSize.widthEmu - margins.right - 10_000L,
            bottom = pageSize.heightEmu - margins.bottom - 10_000L
        )
        return ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(bounds.left, bounds.top),
                    PointEMU(bounds.right, bounds.bottom)
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
    }

    private fun documentWithShape(shape: ShapeElement): Document {
        val run = Run(id = RunId.generate(), text = "", format = TextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM),
            overlays = listOf(shape),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }
}
