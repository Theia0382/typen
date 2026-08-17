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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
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
import com.starpiece.docunote.domain.layout.PositionCalculator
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
import kotlinx.coroutines.Dispatchers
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
 * 선택 element context menu 가드의 **전제 봉인** — seam(어떤 구동 경로로 메뉴를 띄울 수 있는가) ·
 * 진입 transform 의 non-identity · `graphicsLayer` 조상의 `anchorBounds` 합성 여부
 * (DOCUNOTE-248 Stage 1 전제 프로브 승계판).
 *
 * 세 판정은 서로 독립이며 각각 별도 `@Test` 로 채록한다 (하나가 축퇴해도 나머지 판정을 가리지 않는다).
 *
 * # seam — 확정 경로는 S-b(`EditorCanvas` 직접 emit) 다
 *
 * `EditorCanvas` 의 공개 파라미터 `selectedElementContextMenuRequest` 로 신호를 직접 주입하면
 * 프로덕션 popup 렌더 블록(anchor 산출 → forward 2회 → Popup)이 실제로 구동된다(아래 S-b 테스트가
 * 봉인). 층1 확정 가드([SelectedElementContextMenuOriginGuardTest])는 이 경로를 승계한다.
 *
 * **프로덕션 long-press 경로(S-a)는 이 하네스에서 검증되지 않았다** — [EditorCanvas] 의 입력
 * 레이어(`EditorInputLayer`)는 `handwritingViewModel != null && cursor != null &&
 * editorViewModel != null` 일 때만 컴포즈되고 그것이 이 Composable 안의 유일한 `pointerInput`
 * 이므로, 그 셋을 채우지 않은 하네스에서는 long-press 이벤트가 제스처 엔진에 도달할 수 없다.
 * 즉 이 파일이 남기는 것은 "S-a 가 실패한다" 가 아니라 **"S-a 는 이 하네스 구성으로는 구동 자체가
 * 불가하므로 미실시"** 라는 사실이며, 프로덕션 long-press → 메뉴 표출의 판별면은 AC4 실기기
 * 세션(①③)이다. (S-a 를 실제로 구동하려면 handwriting/cursor/elementControllers + 실 hit-test
 * 결선을 갖춘 별개 하네스가 필요하다.)
 *
 * # non-identity 측정의 하네스 국소성
 *
 * 아래 non-identity 실측은 **이 파일의 `@Config`(qualifiers 무지정) · 뷰포트 2000x1400px · A4
 * Portrait 구성에 국소적인 값**이다. 다른 하네스의 전제로 승계할 수 없으므로, 층1 가드는 자기
 * `@Config`(1280dp 정사각 land-mdpi · 커스텀 페이지) 안에서 non-identity 를 **자급 측정**한다.
 * 이 파일의 역할은 "이 프레임워크·프로젝트 조합에서 진입 fit 이 identity 가 아닐 수 있다" 는 사실의
 * 존재 증명이다.
 *
 * # 프로덕션 접촉 0
 *
 * production 코드는 어떤 방식으로도 수정하지 않는다 — [EditorCanvas] 와 [ShapeViewModel] 의 기존
 * public 계약만 소비한다.
 *
 * @see SelectedElementContextMenuPopupPlumbingProbeTest popup sub-window 배치 plumbing 규약 가드
 * @see SelectedElementContextMenuOriginGuardTest 층1 확정 가드 — 이 파일이 봉인한 seam·전제의 소비자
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
    // seam — S-b (EditorCanvas 직접 emit): 확정 구동 경로
    // ==========================================================================================

    /**
     * S-b — 제스처를 우회하고 `EditorCanvas` 의 공개 파라미터 `selectedElementContextMenuRequest` 로
     * 신호를 직접 emit 하며, `ShapeViewModel.selectShape` 로 선택 상태(id 대조 게이트 충족)를 함께
     * 구성한다. 이것이 **확정 seam** 이다 — 층1 실노드 가드는 이 emit 경로(합성 부모 하네스 위에서
     * [EditorCanvas] 의 popup 렌더 블록 — anchor 헬퍼 → `pageLocalEmuToScreenPx` forward 2회 →
     * [SelectedElementContextMenu] Popup)를 그대로 승계한다.
     *
     * 판정 — popup 이 실제로 렌더되어 메인 window 와 별개의 sub-window(`PopupLayout` view)로
     * 등록되는지를 잰다(경로 B — plumbing 가드가 확정한 유일 신뢰 측정 경로).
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

        val request = ContextMenuRequest(elementId = shape.id)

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
                " ($POPUP_LAYOUT_VIEW_SIMPLE_NAME view 를 windowManager 에서 찾지 못함) — seam 불성립"
        ).that(layoutParams).isNotNull()
    }

    // ==========================================================================================
    // 진입 transform non-identity 실측 (이 하네스 국소값)
    // ==========================================================================================

    /**
     * 진입(centered fit-whole) transform 이 `scale = 1 ∧ offset = (0,0)` 인 identity 가 아님을
     * 실측한다 — P2 판별이 non-identity 상태를 요구하므로 그 상태가 이 프로젝트의 진입 경로에서
     * 실제로 만들어진다는 존재 증명이다. [EditorCanvasTestTags.FIRST_PAGE_ANCHOR] 의 local span 대
     * root span 비(= scale) 와 [EditorCanvasTestTags.CONTENT_ANCHOR] /
     * [EditorCanvasTestTags.GRAPHICS_LAYER_BOX] 의 `localToRoot(Offset.Zero)` 차(= 병진 항)를 잰다.
     *
     * 이 값은 **이 파일의 하네스 구성에 국소적**이다(클래스 KDoc "non-identity 측정의 하네스 국소성")
     * — 층1 가드는 자기 하네스에서 다시 자급 측정한다.
     */
    @Test
    fun `진입 fit-whole transform 이 non-identity 다 (scale 또는 병진)`() {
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
            "non-identity 판정 실패 — 진입 transform 이 identity 다 (scale=$scale, 병진=$translationTerm)." +
                " P2 판별(§4.7.4)이 non-identity 상태를 요구하는데 이 하네스 조건(root ${viewportWidth}x" +
                "$viewportHeight, A4 Portrait)에서 identity 로 진입했다"
        ).that(isIdentity).isFalse()
    }

    // ==========================================================================================
    // P2 판별 가능성 — graphicsLayer 조상의 anchorBounds 합성 여부 (구성 A/B)
    // ==========================================================================================

    /**
     * Popup 의 `anchorBounds` 가 **조상 `graphicsLayer` 변환을 합성하는지** 판별한다 — 이 사실이
     * 성립하면 "Popup 이 layer 안으로 옮겨지면 `anchorBounds` 가 달라진다" 가 되어, P2 전제를 절대
     * 좌표 오라클(층1 L1-b/L1-c)로 봉인할 수 있다.
     *
     * 관측 수단은 테스트 로컬 [PopupPositionProvider] 다 — `anchorBounds.topLeft` 를 그대로 echo 하며
     * 캡처하므로 프로덕션 provider 의 배치 정책과 무관하게 프레임워크가 넘기는 값 자체를 잰다.
     *
     * - 구성 A(합성 후보) — `Box(outer){ Box(graphicsLayer(scaleX=2, translationX=100)){ Popup } }`
     * - 구성 B(대조군) — `Box(outer){ Popup }` (`graphicsLayer` 조상 없음)
     *
     * 두 구성의 outer Box 는 root 원점 `(0,0)` 이고 inner Box 의 layout 원점도 `(0,0)` 이므로,
     * 합성이 일어나면 A 의 캡처값 x 는 주입 `translationX` 리터럴(100)과 정확히 같고 B 는 `(0,0)` 이다
     * — 두 기대값은 주입값에서 직접 나오며 프로덕션 산식을 참조하지 않는다.
     *
     * `ComposeContentTestRule` 은 테스트당 `setContent` 1회만 허용하므로 A/B 를 별도 `@Test` 로
     * 분리하고, 각 테스트가 자기 구성의 기대 리터럴을 단독으로 단언한다.
     */
    @Test
    fun `P2 판별 A — graphicsLayer 조상 안 Popup 의 anchorBounds 는 layer translation 을 합성한다`() {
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
        // 판별 단언 — 조상 graphicsLayer 의 translationX(주입값 100f)가 anchorBounds 에 합성된다.
        //   기대값은 주입 리터럴에서 직접 나온다(outer Box 는 root (0,0), inner Box 의 layout 원점도
        //   (0,0) 이므로 합성되면 x 는 정확히 translationX 다). 이 단언이 RED 면 Robolectric 이 조상
        //   layer 를 합성하지 않는다는 뜻이고, 그 경우 P2 를 실노드 가드로 봉인할 수 없다.
        assertWithMessage(
            "구성 A 판별 실패 — anchorBounds.topLeft 가 주입 translationX(100) 를 반영하지 않는다" +
                " (실측 = ${captured.last()})"
        ).that(captured.last()).isEqualTo(IntOffset(100, 0))
    }

    /** 구성 B(대조군) — `graphicsLayer` 조상 없이 동일 outer 위치에서 Popup 을 emit. */
    @Test
    fun `P2 판별 B — graphicsLayer 조상 없는 Popup 의 anchorBounds 는 부모 원점 그대로다`() {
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
        // 판별 단언 — graphicsLayer 조상이 없으면 anchorBounds.topLeft 는 부모 원점 (0,0) 그대로다.
        //   구성 A 의 (100, 0) 과 이 (0, 0) 의 차이가 "조상 layer 가 합성된다" 는 판별의 실체다.
        assertWithMessage(
            "구성 B 판별 실패 — graphicsLayer 조상이 없는데 anchorBounds.topLeft 가 (0,0) 이 아니다" +
                " (실측 = ${captured.last()})"
        ).that(captured.last()).isEqualTo(IntOffset(0, 0))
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

    /** 경로 B(WindowManager.LayoutParams 직독 — plumbing 가드 확정 경로) — index 번째 popup view. */
    private fun pathBLayoutParams(index: Int): IntOffset? {
        val shadowWm = Shadows.shadowOf(composeTestRule.activity.windowManager) as ShadowWindowManagerImpl
        val popupViews = shadowWm.views.filter { it.javaClass.simpleName == POPUP_LAYOUT_VIEW_SIMPLE_NAME }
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
