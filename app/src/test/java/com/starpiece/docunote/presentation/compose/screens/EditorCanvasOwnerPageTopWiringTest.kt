package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage

/**
 * 배선 봉인 — element 레이어(ShapeLayer/ImageLayer)에 하향할 `ownerPageOriginContentPx` 를 산출하는
 * **실 [EditorCanvas] remember-블록** 을 실 호스팅으로 구동해, 그 블록이 owner 를 해석하고
 * [InputCoordinateResolver.pageOriginContentPx] 로 원점을 산출하는 경로를 봉인한다.
 *
 * remember-블록의 owner 해석은 두 분기다:
 * `effectiveOwnerPageId = ephemeralOwnerPageId ?: selectedElement?.let { findOwnerPageId(it) }`.
 * 본 테스트는 **양 분기** 를 각각 구동한다:
 * - **committed 분기(`?:` 우항)**: `ephemeralOwnerPageId = null` → 선택 element 의 committed
 *   owner 를 [Document.findOwnerPageId] 로 해석. 선택 element 를 비-첫-page(P1, A5)에 두어
 *   owner≠band 를 만든다.
 * - **ephemeral 분기(`?:` 좌항)**: `ephemeralOwnerPageId` 를 committed owner 와 **다른** band 로
 *   주입(mid-drag cross-page 재귀속 상태)해 override 가 committed 해석을 앞서는지 봉인한다.
 *
 * # 무엇을 봉인하는가 (기존 가드와의 차이)
 *
 * [com.starpiece.docunote.presentation.compose.screens.layers.ElementLayerOwnerPageTopRenderTest]
 * 는 `drawShapeLayerContent` / `drawImageLayerContent` 에 `ownerPageOriginContentPx` 를 **직접
 * 주입** 해 draw translate 를 검증한다 — remember-블록(effective owner 해석 → pageOriginContentPx
 * 산출)을 **우회** 한다. 같은 파일의 배선 가드는 resolver 를 **고립** 호출한다.
 * [EditorCanvasRealHostingPlacementTest] 는 선택 도형 · 이미지가 없어 element 레이어의 owner 해석을
 * **미구동** 한다.
 *
 * 본 테스트는 그 세 seam 사이의 **합성 경로** 를 봉인한다: 실 EditorCanvas 를 선택 상태를 쥔
 * shapeViewModel/imageViewModel + renderer 로 호스팅하고, remember-블록이 **선택 element /
 * ephemeral override 로부터** owner 를 해석해 resolver 를 그 owner 로 호출하도록 구동한다.
 *
 * # 관측 범위 (무엇을 관측하고, 무엇을 하류 가드가 봉인하는가)
 *
 * 본 테스트가 단언하는 것은 remember-블록이 산출해 파라미터에 대입하는 값의 **원천** — resolver
 * 호출 (pageId, 반환값) 이다. 이 원천 → `ownerPageOriginContentPx =` 변수 결선 → ShapeLayer/ImageLayer
 * 파라미터 → draw translate 의 **하류 seam** 은
 * [com.starpiece.docunote.presentation.compose.screens.layers.ElementLayerOwnerPageTopRenderTest]
 * (param→draw translate) 와 [EditorCanvasRealHostingPlacementTest] (레이어 배치) 가 각각 봉인한다.
 * 즉 원천(remember-블록 우회) gap 을 본 테스트가, 하류(param→draw) 를 별 가드가 담당하는 seam 분해다.
 *
 * # 오라클 설계 (Compose oracle 원칙)
 *
 * - **실 산출 경로 구동(직접 주입 우회 금지)**: [RecordingInputCoordinateResolver] 로 실
 *   [ViewportManagerImpl] 을 감싸 EditorCanvas 가 실제 호출한 [InputCoordinateResolver.pageOriginContentPx]
 *   의 (pageId, 반환값) 를 캡처한다. 테스트가 translate 를 스스로 넣지 않는다 — code-under-test
 *   가 산출한 값을 캡처한다.
 * - **독립 리터럴**: 기대 원점을 owner(두 번째 page) 앞 첫 page(A4) 높이·문서 최대 폭(A4)·owner
 *   page 폭(A5) 로부터 [CoordinateSystem.emuToPixel] **단일 변환** 으로 산출하고 페이지 사이 간격(54,000 / 5,715 =
 *   9.448819 px)을 더한 [ownerP1OriginPx]
 *   로 고정한다 — 누적 loop 재유도 없음, resolver 재호출로 기대값 유도 없음.
 * - **code-produced 단언만**: (1) 캡처된 call 이 기대 owner page 로 존재하고 (2) 그 반환값이
 *   [ownerP1OriginPx] (비-`PointPx.ORIGIN`) 임을 단언한다 — 첫-page fallback(원점=0,0) 배제.
 *   ephemeral 분기는 committed owner page 로의 호출이 **없음** 을 함께 단언해 좌항 우선(override
 *   precedence)을 봉인한다. fixture 상수 간 비교(항진) 는 쓰지 않는다.
 *
 * # pre-fix RED
 *
 * owner 원점 주입 이전에는 EditorCanvas 에 이 remember-블록이 없어 resolver 가 선택
 * element / ephemeral override 의 owner 로 호출되지 않았다(주입값 0 / 미결선). 그 상태에서는
 * 캡처가 0 건이므로 "owner 로 [ownerP1OriginPx] 호출" 단언이 구조적으로 실패(RED)한다.
 *
 * # 환경
 *
 * landscape viewport + A4(첫 page)·A5(두 번째 page) 2-page 문서. 기대 원점 Y 는 owner page 앞선
 * page 들의 **전체 page 높이**([PageSize.heightEmu]) 누적을 content pixel 로 변환한 값에 이웃한 page 사이
 * 간격(1.5mm = 54,000 EMU, dpi 160 에서 9.448819 px × 앞 page 수)을 더한 값이며 페이지 마진과 무관하다
 * ([ViewportManagerImpl] 이 여백을 빼지 않고 page 높이를 누적하기 때문). 기대 원점
 * X 는 문서 최대 폭(A4) 중심축 정렬 반-차([CoordinateSystem.emuToPixel] 로 두 폭을 독립 변환한
 * 값의 차의 절반)다. 두 번째 page 앞엔 A4 한 장뿐이므로 [ownerP1OriginPx] 는 단일 변환·단일 반-차로
 * 리터럴이 성립한다. 마진 0 fixture 는 배선 가드 fixture 와의 동형 유지를 위한 것이지 리터럴
 * 성립의 근거가 아니다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorCanvasOwnerPageTopWiringTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = CoordinateSystem.DEFAULT_DPI

    /**
     * owner(두 번째 page) 원점 Y 독립 리터럴 = 앞선 첫 page(A4) 높이의 content pixel + 페이지 사이 간격
     * (54,000 / 5,715 = 9.448819 px, = 1880.3150). 누적 loop 재유도 없이 단일 page 높이 변환([CoordinateSystem.emuToPixel])에
     * 간격 리터럴을 더해 산출한다. Robolectric
     * 기본 density(1.0) → EditorCanvas 내부 dpi = 160 = [CoordinateSystem.DEFAULT_DPI] 이므로
     * production 이 산출하는 반환값과 동일 좌표계다.
     */
    private val ownerP1TopPx = CoordinateSystem.emuToPixel(PageSize.A4.heightEmu, dpi) + 9.448819f

    /**
     * owner(두 번째 page, A5) 원점 X 독립 리터럴 — [A4, A5] fixture(둘 다 세로) 의 문서 최대 폭
     * (A4) 중심축 정렬. 손 산출(160dpi): A4 폭 1322.8346px, A5 폭 932.28345px,
     * (1322.8346 − 932.28345) / 2 = 195.27557px.
     */
    private val ownerP1LeftPx = 195.27557f

    /** owner(두 번째 page) 의 원점([ownerP1LeftPx], [ownerP1TopPx]) — 배선 가드 공통 리터럴. */
    private val ownerP1OriginPx = PointPx(ownerP1LeftPx, ownerP1TopPx)

    private val viewportWidth = 2000
    private val viewportHeight = 1400

    // ==================== committed 분기 (`?:` 우항 — findOwnerPageId) ====================

    @Test
    fun editorCanvas_injectsCommittedOwnerPageTop_forShapeSelectedOnNonFirstPage() {
        val shape = shapeAt(0, 0, 1000, 1000)
        val document = twoPageDocOwnerOnPage1(shape)
        val committedOwner = document.pages[1].id

        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL))
        val shapeViewModel = mockk<ShapeViewModel>(relaxed = true) {
            every { shapeMode } returns MutableStateFlow(ElementTransformMode.SELECTED)
            every { selectedShapeElement } returns MutableStateFlow(shape)
            every { shapeEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(null)
            every { liveShapeState } returns MutableStateFlow(null)
            every { shapeBoundaryBlock } returns MutableStateFlow(null)
            every { drawingBoundaryBlock } returns MutableStateFlow(null)
        }

        hostShapeLayer(document, recording, shapeViewModel)

        assertResolverOwnerCall(recording, expectedOwnerId = committedOwner, expectedOriginPx = ownerP1OriginPx)
    }

    @Test
    fun editorCanvas_injectsCommittedOwnerPageTop_forImageSelectedOnNonFirstPage() {
        val image = imageAt(0, 0, 1000, 1000)
        val document = twoPageDocOwnerOnPage1(image)
        val committedOwner = document.pages[1].id

        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL))
        val imageViewModel = mockk<ImageViewModel>(relaxed = true) {
            every { imageMode } returns MutableStateFlow(ElementTransformMode.SELECTED)
            every { selectedImageElement } returns MutableStateFlow(image)
            every { imageEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(null)
            // 배치 모드 아님 — relaxed mock 은 StateFlow 값의 타입을 만들지 못하므로 명시한다.
            every { pendingPlacement } returns MutableStateFlow(null)
            every { placementGhost } returns MutableStateFlow(null)
            every { imageBoundaryBlock } returns MutableStateFlow(null)
        }

        hostImageLayer(document, recording, imageViewModel)

        assertResolverOwnerCall(recording, expectedOwnerId = committedOwner, expectedOriginPx = ownerP1OriginPx)
    }

    // ==================== ephemeral 분기 (`?:` 좌항 — override precedence) ====================

    @Test
    fun editorCanvas_injectsEphemeralOwnerPageTop_overCommittedOwner_forShape() {
        // 선택 element 는 P0 에 committed(pageTop=0) — ephemeralOwnerPageId=P1(비-P0) override.
        // 좌항이 우항을 앞서면 resolver 는 P1 로만 호출되고 P0 호출은 없다.
        val shape = shapeAt(0, 0, 1000, 1000)
        val document = twoPageDocOwnerOnPage0(shape)
        val committedOwner = document.pages[0].id
        val ephemeralOwner = document.pages[1].id

        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL))
        val shapeViewModel = mockk<ShapeViewModel>(relaxed = true) {
            every { shapeMode } returns MutableStateFlow(ElementTransformMode.MOVING)
            every { selectedShapeElement } returns MutableStateFlow(shape)
            every { shapeEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(ephemeralOwner)
            every { liveShapeState } returns MutableStateFlow(null)
            every { shapeBoundaryBlock } returns MutableStateFlow(null)
            every { drawingBoundaryBlock } returns MutableStateFlow(null)
        }

        hostShapeLayer(document, recording, shapeViewModel)

        assertResolverOwnerCall(
            recording,
            expectedOwnerId = ephemeralOwner,
            expectedOriginPx = ownerP1OriginPx,
            forbiddenOwnerId = committedOwner
        )
    }

    @Test
    fun editorCanvas_injectsEphemeralOwnerPageTop_overCommittedOwner_forImage() {
        val image = imageAt(0, 0, 1000, 1000)
        val document = twoPageDocOwnerOnPage0(image)
        val committedOwner = document.pages[0].id
        val ephemeralOwner = document.pages[1].id

        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL))
        val imageViewModel = mockk<ImageViewModel>(relaxed = true) {
            every { imageMode } returns MutableStateFlow(ElementTransformMode.MOVING)
            every { selectedImageElement } returns MutableStateFlow(image)
            every { imageEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(ephemeralOwner)
            // 배치 모드 아님 — relaxed mock 은 StateFlow 값의 타입을 만들지 못하므로 명시한다.
            every { pendingPlacement } returns MutableStateFlow(null)
            every { placementGhost } returns MutableStateFlow(null)
            every { imageBoundaryBlock } returns MutableStateFlow(null)
        }

        hostImageLayer(document, recording, imageViewModel)

        assertResolverOwnerCall(
            recording,
            expectedOwnerId = ephemeralOwner,
            expectedOriginPx = ownerP1OriginPx,
            forbiddenOwnerId = committedOwner
        )
    }

    // ==================== liveShape 배선 (원천 관측 + skip 정합) ====================

    /**
     * liveShape 프리뷰의 owner 원점 산출점([EditorCanvas] 의 liveShape remember-블록)이
     * [LiveShapeState.ownerPageId](그리기 시작 시점 각인값)로 resolver 를 호출함을 봉인한다 —
     * 선택 도형 owner 항([shapeOwnerPageOriginContentPx])과 별도 산출점임을 배선 차원에서
     * 교차 확인한다(선택 element 는 없음 — liveShape 단독 경로).
     *
     * 관측면은 **배선(원천) 축**이다 — 이 Robolectric 호스팅에서는 Compose draw 단계가 구동되지
     * 않아 [ShapeRenderer] 호출이 한 번도 일어나지 않음을 실측 확인했다(양성 대조 시도 결과
     * `renderLiveShape … was not called`). 따라서 renderer 호출 유무를 이 파일의 오라클로 삼지
     * 않는다 — 하류 draw 축(translate 주입·skip)은 순수 draw 함수를 직접 구동하는
     * [com.starpiece.docunote.presentation.compose.screens.layers.ElementLayerOwnerPageTopRenderTest]
     * 가 담당한다(seam 분할).
     */
    @Test
    fun editorCanvas_injectsLiveShapeOwnerPageTop_forOwnerOnNonFirstPage() {
        val document = twoPageDocNoOverlays()
        val liveShapeOwner = document.pages[1].id
        val liveState = liveShapeAt(liveShapeOwner)

        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL))
        val shapeViewModel = mockk<ShapeViewModel>(relaxed = true) {
            every { shapeMode } returns MutableStateFlow(ElementTransformMode.IDLE)
            every { selectedShapeElement } returns MutableStateFlow(null)
            every { shapeEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(null)
            every { liveShapeState } returns MutableStateFlow(liveState)
            every { shapeBoundaryBlock } returns MutableStateFlow(null)
            every { drawingBoundaryBlock } returns MutableStateFlow(null)
        }

        hostShapeLayer(document, recording, shapeViewModel)

        assertResolverOwnerCall(recording, expectedOwnerId = liveShapeOwner, expectedOriginPx = ownerP1OriginPx)
    }

    /**
     * skip 정합(배선 축) — [LiveShapeState.ownerPageId] 가 document 에 없는 page 를 가리키면
     * EditorCanvas 의 liveShape remember-블록이 산출하는 원점이 **`null` 로 전파**되어
     * [ShapeLayer] 의 liveShape 진입 조건(`origin != null`)이 성립하지 않는다.
     *
     * 오라클은 그 **null 전파 자체**다 — resolver 가 그 owner 로 호출됐고(해석은 시도됨) 반환이
     * `null` 임을 캡처로 단언한다. `renderLiveShape` 호출 0 을 오라클로 쓰지 않는 이유는 위
     * 양성 케이스 KDoc 과 같다(이 하네스는 draw 단계를 구동하지 않아 `exactly = 0` 이 항진이다 —
     * vacuous 오라클 차단). 진입 조건이 실제로 skip 되는지는
     * [com.starpiece.docunote.presentation.compose.screens.layers.ElementLayerOwnerPageTopRenderTest]
     * 의 `shapeLayer_liveShapeOwnerOriginNull_skipsPreview` 가 실 draw 함수 구동으로 봉인한다.
     */
    @Test
    fun editorCanvas_liveShapeOwnerOriginNull_propagatesNullToLayer() {
        val document = twoPageDocNoOverlays()
        val unknownOwner = PageId.generate() // document 에 없는 page — resolver 가 null 반환.
        val liveState = liveShapeAt(unknownOwner)

        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL))
        val shapeViewModel = mockk<ShapeViewModel>(relaxed = true) {
            every { shapeMode } returns MutableStateFlow(ElementTransformMode.IDLE)
            every { selectedShapeElement } returns MutableStateFlow(null)
            every { shapeEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(null)
            every { liveShapeState } returns MutableStateFlow(liveState)
            every { shapeBoundaryBlock } returns MutableStateFlow(null)
            every { drawingBoundaryBlock } returns MutableStateFlow(null)
        }

        hostShapeLayer(document, recording, shapeViewModel)

        val ownerCall = recording.originCalls.firstOrNull { it.pageId == unknownOwner }
        assertThat(ownerCall).isNotNull()
        assertThat(ownerCall!!.result).isNull()
    }

    // ==================== 공통 호스팅 / 단언 ====================

    /**
     * 실 EditorCanvas 를 비-null shapeViewModel + renderer 로 호스팅해 remember-블록을 구동한다.
     *
     * 본 파일의 오라클은 [RecordingInputCoordinateResolver] 캡처(배선 원천)이며 renderer 는
     * EditorCanvas 진입 조건을 만족시키는 구조 인자다 — 이 하네스는 Compose draw 단계를 구동하지
     * 않으므로 renderer 호출 유무를 관측면으로 쓰지 않는다(실측 근거는 liveShape 케이스 KDoc).
     */
    private fun hostShapeLayer(
        document: Document,
        recording: RecordingInputCoordinateResolver,
        shapeViewModel: ShapeViewModel,
        shapeRenderer: ShapeRenderer = mockk<ShapeRenderer>(relaxed = true)
    ): ShapeRenderer {
        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                TestEditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { recording.delegate },
                    inputCoordinateResolverFor = { recording },
                    shapeViewModel = shapeViewModel,
                    shapeRenderer = shapeRenderer,
                    // 캐럿 없음 — 캐럿 추종 키의 caret 페이지 원점 호출이 owner 호출 기록에 섞이지 않게 한다.
                    cursor = EditorCanvasTestFixtures.unplacedCursor(),
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()
        return shapeRenderer
    }

    /** 실 EditorCanvas 를 비-null imageViewModel + renderer 로 호스팅해 remember-블록을 구동한다. */
    private fun hostImageLayer(
        document: Document,
        recording: RecordingInputCoordinateResolver,
        imageViewModel: ImageViewModel
    ) {
        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                TestEditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { recording.delegate },
                    inputCoordinateResolverFor = { recording },
                    imageViewModel = imageViewModel,
                    imageRenderer = mockk<ImageRenderer>(relaxed = true),
                    // 캐럿 없음 — 캐럿 추종 키의 caret 페이지 원점 호출이 owner 호출 기록에 섞이지 않게 한다.
                    cursor = EditorCanvasTestFixtures.unplacedCursor(),
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /**
     * EditorCanvas 가 실제로 호출한 [InputCoordinateResolver.pageOriginContentPx] 캡처가
     * [expectedOwnerId] page 로 [expectedOriginPx] 를 산출했음을 봉인한다(레이어 주입값의 원천).
     *
     * - [expectedOwnerId] 로의 호출이 존재(remember-블록이 그 owner 를 해석)한다.
     * - 그 반환값이 독립 리터럴 [expectedOriginPx](비-`PointPx.ORIGIN`)와 일치 — 올바른 좌표계/
     *   누적이며 첫-page fallback(원점=0,0)이 아니다.
     * - [forbiddenOwnerId] 지정 시(ephemeral 분기) 그 page 로의 호출이 **없음** 을 단언해
     *   좌항(ephemeralOwnerPageId) 이 우항(committed findOwnerPageId) 을 앞섬을 봉인한다.
     */
    private fun assertResolverOwnerCall(
        recording: RecordingInputCoordinateResolver,
        expectedOwnerId: PageId,
        expectedOriginPx: PointPx,
        forbiddenOwnerId: PageId? = null
    ) {
        val ownerCall = recording.originCalls.firstOrNull { it.pageId == expectedOwnerId }
        assertThat(ownerCall).isNotNull()
        assertThat(ownerCall!!.result).isEqualTo(expectedOriginPx)
        if (forbiddenOwnerId != null) {
            assertThat(recording.originCalls.any { it.pageId == forbiddenOwnerId }).isFalse()
        }
    }

    // ==================== 지원 타입 / fixture ====================

    /** 실 [ViewportManagerImpl] 을 감싸 [InputCoordinateResolver.pageOriginContentPx] 호출을 캡처하는
     *  데코레이터(실 산출 위임). */
    private class RecordingInputCoordinateResolver(
        val delegate: ViewportManagerImpl
    ) : InputCoordinateResolver by delegate {

        data class OriginCall(val pageId: PageId, val result: PointPx?)

        val originCalls = mutableListOf<OriginCall>()

        override fun pageOriginContentPx(document: Document, pageId: PageId, dpi: Float): PointPx? {
            val result = delegate.pageOriginContentPx(document, pageId, dpi)
            originCalls.add(OriginCall(pageId, result))
            return result
        }
    }

    /** owner element 를 page-index 1(A5) 에 둔 A4·A5 2-page 문서 — committed owner=P1(비-P0). */
    private fun twoPageDocOwnerOnPage1(owner: PageElement): Document {
        val page0 = page(PageId.generate(), PageSize.A4, emptyList())
        val page1 = page(PageId.generate(), PageSize.A5, listOf(owner))
        return Document(id = DocumentId.generate(), pages = listOf(page0, page1), metadata = null)
    }

    /**
     * owner element 를 page-index 0(A4) 에 둔 A4·A5 2-page 문서 — committed owner=P0(pageTop=0).
     * ephemeral override 를 P1 으로 주입해 좌항 우선을 봉인하는 데 쓴다.
     */
    private fun twoPageDocOwnerOnPage0(owner: PageElement): Document {
        val page0 = page(PageId.generate(), PageSize.A4, listOf(owner))
        val page1 = page(PageId.generate(), PageSize.A5, emptyList())
        return Document(id = DocumentId.generate(), pages = listOf(page0, page1), metadata = null)
    }

    /** overlay 없는 A4(P0)·A5(P1) 2-page 문서 — liveShape 배선 가드용(선택 element 무관). */
    private fun twoPageDocNoOverlays(): Document {
        val page0 = page(PageId.generate(), PageSize.A4, emptyList())
        val page1 = page(PageId.generate(), PageSize.A5, emptyList())
        return Document(id = DocumentId.generate(), pages = listOf(page0, page1), metadata = null)
    }

    /** 지정 owner page 로 각인된 [LiveShapeState] fixture (RECTANGLE, 임의 좌표). */
    private fun liveShapeAt(ownerPageId: PageId): LiveShapeState =
        LiveShapeState(
            shapeType = ShapeType.RECTANGLE,
            start = PointEMU(0L, 0L),
            end = PointEMU(1000L, 1000L),
            style = ShapeStyle.DEFAULT,
            ownerPageId = ownerPageId
        )

    private fun page(pageId: PageId, size: PageSize, overlays: List<PageElement>): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = size,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    private fun shapeAt(left: Int, top: Int, right: Int, bottom: Int): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(left.toLong(), top.toLong()),
                    PointEMU(right.toLong(), bottom.toLong())
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )
}
