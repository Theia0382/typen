package com.starpiece.docunote.presentation.compose.screens.components

import android.graphics.Canvas
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.R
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWindowManagerImpl
import kotlinx.coroutines.Dispatchers

/**
 * DOCUNOTE-248 Stage 4 — 층1 실노드 원점·영역 가드 확정판 + P2("Popup = outer Box 직계") 봉인.
 *
 * Stage 1 프로브 판정은 이렇게 갈렸다: 프로브 1(plumbing)은 **성공**(확정 측정 경로 =
 * `WindowManager.LayoutParams` 직독 — 경로 B 단독, 경로 A 는 이 환경에서 상시 `(0,0)` 이라 채택
 * 불가), 프로브 2 는 **S-a(프로덕션 long-press 실노드 경로) 미실시 · S-b(`EditorCanvas` 직접
 * emit) 성립** 이고 non-identity·`graphicsLayer` 합성 판별도 성립했다(조상 `graphicsLayer` 의
 * translation 이 Popup 의 `anchorBounds` 에 합성됨을 실측). 즉 seam 은 S-b 확정이므로 이 클래스는
 * 폴백 사다리 **2단 처방(합성 부모 실노드 가드)** 을 승계한다 — 실제 `EditorScreenHost` 전체 조립이
 * 아니라, 인셋 가드 선례의 캔버스 rect(`(130, 104)`~`(1020, 1250)dp`)를 부모 offset 으로 등가
 * 재현한 하네스 위에서 [EditorCanvas] 를 S-b 로 구동한다. 프로덕션 long-press 경로 자체의 실노드
 * 검증은 이 하네스가 담당하지 않으며 AC4 실기기 세션(①③)이 판별면이다.
 *
 * # 하네스 — 인셋 가드 선례의 캔버스 rect 를 부모 offset 으로 등가 구성
 *
 * root `1280dp x 1280dp`, density 1.0 (`@Config` qualifiers) 는 [EditorInsetSingleCountGuardTest]
 * 와 동일 전제다. 이 하네스에는 실제 `Scaffold`/`AppBar`/썸네일 패널/`ToolbarPanel` 이 없으므로,
 * `EditorInsetSingleCountGuardTest` 가 실측 봉인한 캔버스 rect `(130, 104)`~`(1020, 1250)dp`
 * (좌 = 10(인셋) + 120(패널), 상 = 40(인셋) + 64(AppBar), 우 = 1280 − 20(인셋) − 240(패널), 하 =
 * 1280 − 30(인셋))를 `Box(Modifier.offset(x, y).requiredSize(890.dp, 1146.dp))` 로 직접
 * 재현한다 — 실값 봉인 자체는 그 클래스가 전담하고(§4.7.3 폴백 2단 KDoc), 이 클래스는 그 좌표를
 * 상수로 그대로 소비한다(replica 아님 — 독립 리터럴 봉인).
 *
 * # 커스텀 페이지 — 가로 clamp 발화를 위한 기하 설계
 *
 * 기본 A4 는 이 캔버스 비율(890×1146)에서 **세로**가 binding axis 가 되어(§ `TransformState.
 * computeFitScale`) 가로 margin 이 커진다 — L1-b/L1-c 의 가로 clamp 를 신뢰성 있게 발화시키려면
 * **가로**가 binding axis 여야 한다. `PAGE_WIDTH_EMU`(1000px 상당) / `PAGE_HEIGHT_EMU`(200px
 * 상당)의 커스텀 페이지는 `widthFit = 890*0.92/1000 ≈ 0.819` 가 `heightFit = 1146*0.92/200 ≈
 * 5.27` 보다 작아 가로가 항상 binding 이 된다(marginFactor·binding-axis 산식은
 * [com.starpiece.docunote.domain.layout.PageSurfaceGeometry] SSoT — 여기서는 그 산식이
 * 성립시키는 **binding axis 선택**만 이용하고, 최종 clamp 판정은 실노드 측정으로 확인한다).
 * L1-b/L1-c 의 element 중심은 페이지 렌더 영역 **경계 밖**(`FAR_LEFT_CENTER_EMU`/
 * `FAR_RIGHT_CENTER_EMU`, 코드 근거는 그 상수 KDoc)으로 멀찍이 두어, 실측된 popup 폭(단일 삭제
 * 버튼, 실측 약 60px 내외)의 절반과 무관하게 H-clamp 가 결정론적으로 발화하게 한다 — 페이지
 * 경계 바로 근접(margin ≈35.6px)에 두면 popup 폭의 절반(≈30px)에 못 미쳐 clamp 가 발화하지
 * 않을 수 있음을 실측으로 확인했다(사후 조정 규율에 따라 이 조정은 하네스 구성값 재유도이지
 * 프로덕션 산식 역산이 아니다).
 *
 * # 세로 경계 미발화 (설계상 비대칭 — 명시)
 *
 * 캔버스 높이(`CANVAS_HEIGHT_DP` = 1146dp)는 popup 높이(수십~수백 dp)보다 훨씬 커서 V1(위쪽
 * 1순위) 또는 V2(flip)가 항상 적합하다 — `R.top`/`R.bottom` 을 이 실노드 하네스에서 발화시킬
 * 수 없다(V3 fallback 은 상·하 모두 부족을 요구). 세로 경계 항의 봉인은
 * `AnchorPositionProviderPlacementGuardTest` 의 층2 케이스 2·3·7 이 전담하고, 이 클래스는
 * 세로에 대해 원점 Δ(L1-a)만 잰다.
 *
 * # RED 재현 절차와 관측값 (실측 — 각 형식이 무엇을 판별하는가)
 *
 * 세 형식은 서로 다른 결함을 판별한다. 아래 두 되돌림을 실제로 실행해 관측한 값이며
 * (`EditorInsetSingleCountGuardTest` 의 되돌림 선례 형식), 이 대응이 각 형식의 존재 이유다.
 *
 * **(가) 원점 항 되돌림** — `AnchorPositionProvider.calculatePosition` 의
 * `val origin = anchorBounds.topLeft` 를 `IntOffset.Zero` 로 1행 되돌림:
 *
 * - **L1-a** FAIL — `실측 Δ=(0, 0), 기대 Δ=(20, −20)`. **원점 항의 유일한 판별면이다.**
 * - L1-b / L1-c 는 GREEN 을 유지한다 — 두 형식의 anchor 는 캔버스 far-outside 라 clamp 가 발화하고,
 *   clamp 결과는 `R` 만으로 결정되어 원점 가산 유무에 무감하다. 즉 L1-b/L1-c 가 재는 것은 원점이
 *   아니라 **경계(`R` 자체)** 다.
 *
 * **(나) P2 위반 되돌림** — Popup 호출을 layer 를 가진 별도 부모 안으로 옮김
 * (`Box(Modifier.fillMaxSize().graphicsLayer(translationX = 100f)) { SelectedElementContextMenu(...) }`
 * 로 감싸기 — Popup 이 `GRAPHICS_LAYER_BOX` 안으로 이동하는 것과 동형의, `anchorBounds` 가 outer
 * Box 의 rect 가 아니게 되는 변경):
 *
 * - **L1-b** FAIL — `실측 x=230, 기대 130`(원점이 `+100` 이동한 rect 로 clamp).
 * - **L1-c / P2** FAIL — `실측 right=1120 (x=1061, width=59), 기대 1020`.
 * - L1-a 는 GREEN 을 유지한다 — 최외곽 조상에 가한 순수 병진은 그 아래 어떤 아핀을 거쳐도 그대로
 *   Δ 로 전파되므로 Δ 형식은 P2 를 판별하지 못한다. **P2 의 판별면은 L1-b/L1-c 의 절대 변이다.**
 *
 * pre-fix 시점의 초안 관측(원점 재기준 도입 이전 코드, 구 시그니처 `SelectedElementContextMenu`
 * 직접 호출 하네스)도 같은 값이었다 — `actual Δ=(0, 0)`, `expected-if-fixed (20, −20)`. 위 되돌림
 * (가)는 그 관측을 이 확정 하네스에서 그대로 재현한다(초안은 임무를 마쳐 제거됐다).
 *
 * # 절대 리터럴의 사후 조정 규율
 *
 * L1-b/L1-c 의 절대 리터럴(130 / 1020)이 실측과 어긋나면, 위 하네스 구성 상수(캔버스 rect 4 변)
 * 에서 재유도만 허용하고 프로덕션 배치 산식(`AnchorPositionProvider`)에서 역산한 값으로 대체하지
 * 않는다(replica 전락 차단 — Planning §4.7.1 사후 조정 규율).
 *
 * @see EditorInsetSingleCountGuardTest 캔버스 rect 4 변의 실값 봉인 (본 클래스가 상수로 인용)
 * @see SelectedElementContextMenuPopupPlumbingProbeTest 측정 경로(B) 단독 채택의 근거 — plumbing 규약 가드
 * @see SelectedElementContextMenuSeamAndTransformProbeTest seam(S-b)·non-identity·layer 합성 전제의 봉인
 * @see AnchorPositionProviderPlacementGuardTest 층2 — provider 순수 분기 가드(사다리·clamp 정책 전량)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class SelectedElementContextMenuOriginGuardTest : BaseTest() {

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

    // ==========================================================================================
    // 교차 단언 1 — VIEWPORT_BOX 캔버스 rect 절대 리터럴 (하네스 자기 검증)
    // ==========================================================================================

    @Test
    fun `교차 단언1 — VIEWPORT_BOX 캔버스 rect 가 절대 리터럴과 일치한다`() {
        val document = Document.createEmpty()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(
                Modifier
                    .offset(x = BASE_START_DP, y = BASE_TOP_DP)
                    .requiredSize(width = CANVAS_WIDTH_DP, height = CANVAS_HEIGHT_DP)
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
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeTestRule.waitForIdle()

        val bounds = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
            .getUnclippedBoundsInRoot()
        assertWithMessage("VIEWPORT_BOX 좌변 — 기대 130dp(=10 인셋+120 패널)")
            .that(bounds.left.value.toDouble()).isWithin(TOLERANCE_DP).of(130.0)
        assertWithMessage("VIEWPORT_BOX 상변 — 기대 104dp(=40 인셋+64 AppBar)")
            .that(bounds.top.value.toDouble()).isWithin(TOLERANCE_DP).of(104.0)
        assertWithMessage("VIEWPORT_BOX 우변 — 기대 1020dp(=1280-20 인셋-240 패널)")
            .that(bounds.right.value.toDouble()).isWithin(TOLERANCE_DP).of(1020.0)
        assertWithMessage("VIEWPORT_BOX 하변 — 기대 1250dp(=1280-30 인셋)")
            .that(bounds.bottom.value.toDouble()).isWithin(TOLERANCE_DP).of(1250.0)
    }

    // ==========================================================================================
    // L1-a — Δ-추종 (원점 항 1:1 추종) + 교차 단언 2·3
    // ==========================================================================================

    /**
     * L1-a 확정판 — 부모(=VIEWPORT_BOX) window offset 만 `(+20dp, -20dp)` 변주하고 문서·element·
     * 캔버스 크기는 고정한다. 원점 항이 소비되면 popup 의 window 좌표(경로 B)가 정확히 그 Δ 만큼
     * 추종해야 한다. 동일 `setContent` 안에서 `mutableStateOf` 로 offset 만 갱신한다 — 두 번째
     * `setContent` 호출은 [androidx.compose.ui.test.junit4.ComposeContentTestRule] 제약상 테스트당
     * 1 회로 금지된다.
     *
     * 교차 단언 2(캔버스 크기 동일)·3(FIRST_PAGE_ANCHOR 국소 위치·스팬 동일 — anchor 의 S3 값
     * 불변)을 같은 두 시나리오에서 함께 관측한다.
     */
    @Test
    fun `L1-a Δ-추종 — 부모 offset 변주에 popup window 좌표가 정확히 추종한다 (교차 단언 2·3 포함)`() {
        val shape = pointShape(centerXEmu = PAGE_WIDTH_EMU / 2, centerYEmu = PAGE_HEIGHT_EMU / 2)
        val document = customPageDocument(shape)

        var offsetStart by mutableStateOf(BASE_START_DP)
        var offsetTop by mutableStateOf(BASE_TOP_DP)

        val editorViewModel: EditorViewModel = mockk(relaxed = true)
        val documentFlow = MutableStateFlow(document)
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        every { editorViewModel.documentVersion } returns MutableStateFlow(0L).asStateFlow()
        val shapeEngine: ShapeEngine = mockk(relaxed = true)
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val shapeViewModel: ShapeViewModel
        try {
            shapeViewModel = ShapeViewModel(shapeEngine = shapeEngine, editorViewModel = editorViewModel)
            shapeViewModel.selectShape(shape.id)
        } finally {
            Dispatchers.resetMain()
        }
        val request = ContextMenuRequest(elementId = shape.id)
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(
                Modifier
                    .offset(x = offsetStart, y = offsetTop)
                    .requiredSize(width = CANVAS_WIDTH_DP, height = CANVAS_HEIGHT_DP)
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
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        fun measure(): L1AMeasurement {
            val viewportBoxNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
                .fetchSemanticsNode()
            val firstPageNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR)
                .fetchSemanticsNode()
            val viewportBoxRoot = viewportBoxNode.layoutInfo.coordinates.localToRoot(Offset.Zero)
            val firstPageRoot = firstPageNode.layoutInfo.coordinates.localToRoot(Offset.Zero)
            val popup = popupWindowOffset()
            assertWithMessage("popup 이 렌더되지 않았다 (offset=$offsetStart,$offsetTop)")
                .that(popup).isNotNull()
            return L1AMeasurement(
                popup = popup!!,
                viewportBoxSize = viewportBoxNode.size,
                firstPageLocal = firstPageRoot - viewportBoxRoot,
                firstPageSpan = firstPageNode.size
            )
        }

        val scenario1 = measure()

        offsetStart = SCEN2_START_DP
        offsetTop = SCEN2_TOP_DP
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()

        val scenario2 = measure()

        // L1-a 본체 — window 좌표 Δ 정확 추종.
        val deltaX = scenario2.popup.x - scenario1.popup.x
        val deltaY = scenario2.popup.y - scenario1.popup.y
        assertWithMessage(
            "L1-a Δ-추종 실패 — 실측 Δ=($deltaX, $deltaY), 기대 Δ=(20, -20)." +
                " Stage 1.3-a pre-fix 관측(actual Δ=(0,0), 동일 하네스 계보 — Stage 1 Worklog 참조)의" +
                " 확정판 반전 지점"
        ).that(IntOffset(deltaX, deltaY)).isEqualTo(IntOffset(20, -20))

        // 교차 단언 2 — 두 시나리오 캔버스 크기 동일.
        assertWithMessage("교차 단언 2 — 시나리오 간 VIEWPORT_BOX 크기 불일치")
            .that(scenario2.viewportBoxSize).isEqualTo(scenario1.viewportBoxSize)

        // 교차 단언 3 — FIRST_PAGE_ANCHOR 국소 위치·스팬 동일 (anchor 의 S3 값 불변 봉인).
        val localDelta = hypot(
            (scenario2.firstPageLocal.x - scenario1.firstPageLocal.x).toDouble(),
            (scenario2.firstPageLocal.y - scenario1.firstPageLocal.y).toDouble()
        )
        assertWithMessage(
            "교차 단언 3 — FIRST_PAGE_ANCHOR 국소 위치가 시나리오 간 달라졌다(불일치 시 Δ 가" +
                " 원점 미소비인지 anchor 이동인지 구별 불가) — 차이=$localDelta"
        ).that(localDelta).isLessThan(TOLERANCE_PX)
        assertWithMessage("교차 단언 3 — FIRST_PAGE_ANCHOR 스팬 불일치")
            .that(scenario2.firstPageSpan).isEqualTo(scenario1.firstPageSpan)
    }

    // ==========================================================================================
    // L1-b / L1-c — 절대 좌·우변 (H-clamp 발화, 가로항 절대 봉인)
    // ==========================================================================================

    @Test
    fun `L1-b 절대 좌변 — 좌측 가장자리 element 의 popup 좌변이 캔버스 좌변과 일치한다`() {
        val shape = pointShape(centerXEmu = FAR_LEFT_CENTER_EMU, centerYEmu = PAGE_HEIGHT_EMU / 2)
        val document = customPageDocument(shape)
        hostOnce(document, shapeId = shape.id, requestElementId = shape.id)

        val popup = popupWindowOffset()
        assertWithMessage("L1-b — popup 이 렌더되지 않았다").that(popup).isNotNull()
        assertWithMessage("L1-b 좌변 불일치 — 실측 x=${popup!!.x}, 기대 130 (H-좌 clamp = VIEWPORT_BOX.left)")
            .that(popup.x).isEqualTo(130)
    }

    /**
     * L1-c 절대 우변 + §4.7.4 **P2 봉인** 겸용.
     *
     * # 왜 이 한 테스트가 P2 봉인인가 (판별력 근거)
     *
     * P2 는 "Popup 이 outer Box(`VIEWPORT_BOX`) 의 직계이며 `graphicsLayer` 영역 밖" 이라는 전제다.
     * 이 전제의 판별면은 **`anchorBounds` 의 절대 위치·크기**다 — Popup 의 부모 프레임이 바뀌면
     * provider 가 받는 `anchorBounds` 가 캔버스 rect 가 아니게 되어 H-우 clamp 경계(`R.right`)가
     * 캔버스 우변(1020)에서 벗어난다. 클래스 KDoc 의 되돌림 **(나)** 에서 실측 RED 를 확인했다
     * (`right=1120`).
     *
     * "부모 origin 을 Δ 만큼 옮기면 popup 도 Δ 만큼 움직인다" 는 형식(L1-a)은 P2 판별에 쓸 수 없다 —
     * 최외곽 조상에 가한 순수 병진은 그 아래 어떤 아핀 변환을 거쳐도 그대로 Δ 로 전파되므로
     * (`T_Δ ∘ M` 의 상은 `M(p) + Δ`) Popup 이 layer 안에 있어도 동일하게 GREEN 이다(되돌림 (나)에서
     * L1-a GREEN 유지를 실측). 그래서 P2 는 Δ 형식이 아니라 이 절대 변 단언으로 봉인한다.
     *
     * # 구성 3항
     *
     * 1. **non-identity 전제** — 진입 fit transform 이 identity 가 아님을 **이 하네스 안에서 자급
     *    측정**한다(프로브 2 의 실측은 그 하네스 config 국소값이라 전제로 승계하지 않는다). identity
     *    상태에서는 layer 안/밖이 좌표상 구별되지 않아 P2 판별 자체가 성립하지 않는다.
     * 2. **반사실 분리** — 두 후보 부모(`VIEWPORT_BOX` / `GRAPHICS_LAYER_BOX`)가 provider 에게 서로
     *    다른 `anchorBounds` 를 준다는 사실을 단언한다(크기·원점 양쪽). 두 값이 같으면 3 의 오라클이
     *    두 부모를 구별하지 못하는 vacuous 가드가 되므로, 이 단언이 오라클의 **판별 가능성 자체**를
     *    봉인한다. 비교면은 semantics bounds 가 아니라 `layoutInfo.coordinates` 다 —
     *    `GRAPHICS_LAYER_BOX` 의 semantics bounds 는 (clip 무관) semantics 코디네이터가 wrapContentSize
     *    바깥이라 보고 크기가 부모 constraints 로 coerce 되어 캔버스 rect 와 같게 보이지만
     *    (실측 `boundsInRoot` 양쪽 `(130, 104)~(1020, 1250)`), 그 coordinates 는 padded 크기와
     *    layer 병진을 담아 실제로 다르다(실측: 크기 `3174x2999` vs `890x1146`, root 원점
     *    `(-724.3, -550.8)` vs `(130, 104)`).
     * 3. **절대 우변** — far-outside 우측 anchor 로 H-우 clamp 를 발화시켜 popup 우변이 캔버스 우변
     *    절대 리터럴(1020)과 일치함을 단언한다. 우변은 `R.left + R.width` 둘 다에 의존하므로 원점
     *    항과 영역(size) 항을 동시에 판별한다.
     *
     * # 우변 측정 대상
     *
     * `popup.x + W` 의 `W` 는 popup **컨테이너**(Popup 창의 layout root — provider 가 소비하는
     * `popupContentSize` 와 동일 노드) 폭이다. 병합된 항목 노드(“삭제” TextButton) 폭이 아니므로
     * 항목 수·`Surface` padding 구성에 무관하다.
     */
    @Test
    fun `L1-c 절대 우변 및 P2 봉인 — popup 우변이 캔버스 우변과 일치한다 (non-identity)`() {
        val shape = pointShape(centerXEmu = FAR_RIGHT_CENTER_EMU, centerYEmu = PAGE_HEIGHT_EMU / 2)
        val document = customPageDocument(shape)
        hostOnce(document, shapeId = shape.id, requestElementId = shape.id)

        // 1. non-identity 전제 — 이 하네스 자급 측정.
        val firstPageNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR)
            .fetchSemanticsNode()
        val localW = firstPageNode.size.width.toFloat()
        val localH = firstPageNode.size.height.toFloat()
        val rootTL = firstPageNode.layoutInfo.coordinates.localToRoot(Offset.Zero)
        val rootBR = firstPageNode.layoutInfo.coordinates.localToRoot(Offset(localW, localH))
        val scale = if (localW != 0f) (rootBR.x - rootTL.x) / localW else Float.NaN
        val contentAnchorRoot = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        val graphicsLayerBoxNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
            .fetchSemanticsNode()
        val graphicsLayerBoxRoot = graphicsLayerBoxNode.layoutInfo.coordinates.localToRoot(Offset.Zero)
        val translationTerm = hypot(
            (contentAnchorRoot.x - graphicsLayerBoxRoot.x).toDouble(),
            (contentAnchorRoot.y - graphicsLayerBoxRoot.y).toDouble()
        )
        val isIdentity = abs(scale - 1f) < 0.001f && translationTerm < 0.5
        assertWithMessage(
            "P2 봉인 전제 실패 — 진입 transform 이 identity 다(scale=$scale, 병진=$translationTerm)." +
                " P2 판별은 non-identity 상태를 요구한다"
        ).that(isIdentity).isFalse()

        // 2. 반사실 분리 — 두 후보 부모가 provider 에게 서로 다른 anchorBounds 를 준다.
        //    anchorBounds 는 부모 layout coordinates 의 window 위치 + 그 코디네이터의 크기에서
        //    나오므로, 비교 대상은 semantics 노드의 (clip 된) bounds 가 아니라 `layoutInfo.
        //    coordinates` 다 — GRAPHICS_LAYER_BOX 의 semantics bounds 는 (clip 무관) semantics
        //    코디네이터가 wrapContentSize 바깥이라 보고 크기가 부모 constraints 로 coerce 되어
        //    VIEWPORT_BOX 와 같게 보이지만, 그 coordinates 는 padded 크기·layer 병진을 담는다.
        val viewportCoords = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
            .fetchSemanticsNode().layoutInfo.coordinates
        val layerCoords = graphicsLayerBoxNode.layoutInfo.coordinates
        assertWithMessage(
            "반사실 분리 실패 — GRAPHICS_LAYER_BOX 의 coordinates 크기(${layerCoords.size})가" +
                " VIEWPORT_BOX 의 것(${viewportCoords.size})과 같다. 두 후보 부모가 같은 anchorBounds" +
                " 를 주므로 아래 절대 우변 단언은 P2 를 판별하지 못한다(vacuous)"
        ).that(layerCoords.size).isNotEqualTo(viewportCoords.size)
        val candidateOriginGap = hypot(
            (layerCoords.localToRoot(Offset.Zero).x - viewportCoords.localToRoot(Offset.Zero).x).toDouble(),
            (layerCoords.localToRoot(Offset.Zero).y - viewportCoords.localToRoot(Offset.Zero).y).toDouble()
        )
        assertWithMessage(
            "반사실 분리 실패 — 두 후보 부모의 window 원점이 사실상 같다(차이=$candidateOriginGap)." +
                " 원점 항에서도 P2 를 판별하지 못한다"
        ).that(candidateOriginGap).isGreaterThan(TOLERANCE_PX)

        // 3. 절대 우변 — H-우 clamp = VIEWPORT_BOX.right.
        val popup = popupWindowOffset()
        assertWithMessage("L1-c — popup 이 렌더되지 않았다").that(popup).isNotNull()
        val width = popupContentSizePx().width
        val right = popup!!.x + width
        assertWithMessage(
            "L1-c 우변 불일치 — 실측 right=$right (x=${popup.x}, popup 컨테이너 width=$width)," +
                " 기대 1020 (H-우 clamp = VIEWPORT_BOX.right — 원점 항과 영역 항을 동시에 판별한다)"
        ).that(right).isEqualTo(1020)
    }

    // ==========================================================================================
    // 교차 단언 4 — id 불일치 게이트
    // ==========================================================================================

    @Test
    fun `교차 단언4 — id 불일치 시 popup 이 표시되지 않는다`() {
        val shape = pointShape(centerXEmu = PAGE_WIDTH_EMU / 2, centerYEmu = PAGE_HEIGHT_EMU / 2)
        val document = customPageDocument(shape)
        val mismatchedId = ElementId.generate()
        hostOnce(document, shapeId = shape.id, requestElementId = mismatchedId)

        val popup = popupWindowOffset()
        assertWithMessage("id 불일치인데도 popup 이 렌더됐다 (미스매치 게이트 미작동)").that(popup).isNull()
    }


    // ==========================================================================================
    // Helpers — 하네스 조립
    // ==========================================================================================

    /** L1-b/L1-c/교차 단언4 — 단일 시나리오 hosting. */
    private fun hostOnce(
        document: Document,
        shapeId: ElementId,
        requestElementId: ElementId,
        offsetStartDp: Dp = BASE_START_DP,
        offsetTopDp: Dp = BASE_TOP_DP
    ) {
        val editorViewModel: EditorViewModel = mockk(relaxed = true)
        val documentFlow = MutableStateFlow(document)
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        every { editorViewModel.documentVersion } returns MutableStateFlow(0L).asStateFlow()
        val shapeEngine: ShapeEngine = mockk(relaxed = true)
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val shapeViewModel: ShapeViewModel
        try {
            shapeViewModel = ShapeViewModel(shapeEngine = shapeEngine, editorViewModel = editorViewModel)
            shapeViewModel.selectShape(shapeId)
        } finally {
            Dispatchers.resetMain()
        }
        val request = ContextMenuRequest(elementId = requestElementId)
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(
                Modifier
                    .offset(x = offsetStartDp, y = offsetTopDp)
                    .requiredSize(width = CANVAS_WIDTH_DP, height = CANVAS_HEIGHT_DP)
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
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()
    }

    /** L1-a 두 시나리오 측정치 묶음 — popup window 좌표 + 교차 단언 2·3 재료. */
    private data class L1AMeasurement(
        val popup: IntOffset,
        val viewportBoxSize: IntSize,
        val firstPageLocal: Offset,
        val firstPageSpan: IntSize
    )

    private fun popupWindowOffset(): IntOffset? {
        val shadowWm = Shadows.shadowOf(composeTestRule.activity.windowManager) as ShadowWindowManagerImpl
        val view = shadowWm.views.firstOrNull { it.javaClass.simpleName == POPUP_LAYOUT_VIEW_SIMPLE_NAME }
            ?: return null
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return null
        return IntOffset(params.x, params.y)
    }

    /**
     * Popup **컨테이너**(Popup 창의 layout root) 크기 — provider 가 소비하는 `popupContentSize` 와
     * 동일 노드다. 항목 노드("삭제" TextButton)에서 시작해 그 root coordinates 로 올라가므로,
     * 항목 수·`Surface` padding 구성에 무관하다.
     */
    private fun popupContentSizePx(): IntSize {
        val label = composeTestRule.activity.getString(R.string.menu_delete)
        val node = composeTestRule.onNodeWithText(label).fetchSemanticsNode()
        return node.layoutInfo.coordinates.findRootCoordinates().size
    }

    // ==========================================================================================
    // Fixtures
    // ==========================================================================================

    private fun pointShape(centerXEmu: Long, centerYEmu: Long): ShapeElement {
        val half = SHAPE_HALF_WIDTH_EMU
        val bounds = RectEMU(
            left = centerXEmu - half,
            top = centerYEmu - half,
            right = centerXEmu + half,
            bottom = centerYEmu + half
        )
        return ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
    }

    private fun customPageDocument(shape: ShapeElement): Document {
        val run = Run(id = RunId.generate(), text = "", format = TextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = PAGE_WIDTH_EMU, heightEmu = PAGE_HEIGHT_EMU),
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = listOf(shape),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private companion object {
        /** 인셋 가드 선례 캔버스 rect — 시나리오1 원점 (좌 130dp = 10 인셋+120 패널 / 상 104dp = 40 인셋+64 AppBar). */
        private val BASE_START_DP = 130.dp
        private val BASE_TOP_DP = 104.dp

        /** 시나리오2 원점 — Δ=(+20dp, −20dp) (L1-a·P2 Δ-추종 가드). */
        private val SCEN2_START_DP = 150.dp
        private val SCEN2_TOP_DP = 84.dp

        /** 캔버스 rect 크기 — 890 = 1020−130 (가로), 1146 = 1250−104 (세로). */
        private val CANVAS_WIDTH_DP = 890.dp
        private val CANVAS_HEIGHT_DP = 1146.dp

        /** 커스텀 페이지 — 1000px × 200px 상당 (DEFAULT_DPI=160 → 1 px = 5715 EMU). 가로 binding axis 강제. */
        private const val PAGE_WIDTH_EMU = 5_715_000L
        private const val PAGE_HEIGHT_EMU = 1_143_000L

        /** shape half-width — 20,000 EMU(≈3.5px) 폭의 점형 shape. */
        private const val SHAPE_HALF_WIDTH_EMU = 10_000L

        /**
         * L1-b/L1-c 의 element 중심 — 페이지 렌더 영역 **바깥** far-outside 좌표(가로 3,000,000 EMU
         * ≈ 525px 만큼 페이지 경계를 벗어난 지점). H-clamp 발화는 popup 폭(측정 결과 최소 삭제
         * 버튼 하나만으로도 실측 약 60px 내외 — 페이지 경계 바로 근처(margin ≈35.6px)에 두면 폭의
         * 절반(≈30px)에 못 미쳐 clamp 가 발화하지 않을 수 있다)에 무관하게 결정론적으로 성립해야
         * 하므로, 로컬 anchor 를 canvas 경계 밖으로 멀찍이 밀어 clamp 조건을
         * (`anchorX - width/2 < R.left` 또는 `> R.right - width`) 어떤 popup 폭에서도 만족시킨다.
         * `RectEMU`/forward 변환 모두 페이지 경계 clamp 가 없으므로(§ 코드 근거) 이 좌표는 안전하게
         * 산출된다.
         */
        private const val FAR_LEFT_CENTER_EMU = -3_000_000L
        private const val FAR_RIGHT_CENTER_EMU = PAGE_WIDTH_EMU + 3_000_000L

        private const val TOLERANCE_DP = 1.0
        private const val TOLERANCE_PX = 2.0

        /** [androidx.compose.ui.window.PopupLayout] 의 `recalculateWindowPosition` 프레임당 1회 스로틀 대비. */
        private const val FRAME_ADVANCE_MS = 32L
    }
}
