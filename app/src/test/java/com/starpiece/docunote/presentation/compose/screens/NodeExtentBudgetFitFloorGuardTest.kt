package com.starpiece.docunote.presentation.compose.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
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
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import com.starpiece.docunote.testing.compose.assertDensityIs
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 콘텐츠 캔버스 노드 extent 예산 가드 — fit-floor(줌아웃, [TransformState.MIN_SCALE]) 진입 축
 * (G-A ⓓ 형상).
 *
 * # 픽스처 — 부록 B "fit-floor 페이지 2000×6000px"
 *
 * 단일 페이지 2000×6000px(EMU = px × 5,715, dpi=160 기준) — [MIN_SCALE] 진입을 강제하도록 세로가
 * 긴 커스텀 페이지다([ViewportClipFitFloorVerticalGuardTest] 의 tall fixture 와 동형이나 그 클래스
 * 오라클을 참조하지 않는다 — 이 가드는 노드 extent 예산만 잰다). viewport 는 Robolectric qualifiers
 * `w1280dp-h1280dp-land-mdpi` 가 주는 1280×1280 을 그대로 쓴다(`createAndroidComposeRule`,
 * [ViewportClipFitFloorVerticalGuardTest.kt:152-193] 하네스와 동형 호스팅 형태 — 코드는 공유하지
 * 않고 각자 세운다).
 *
 * rawFit = `min(1280×0.92/2000, 1280×0.92/6000) = min(0.5888, 0.19627) = 0.19627 < MIN_SCALE(0.25)`
 * → 진입 scale = 0.25(바닥 고정). padded 여백 = viewport ÷ 최소 배율 = 1280/0.25 = 5120(배율과 무관 — 이 진입 배율의
 * 가시 치수와도 같다). `paddedWidthPx = 2000 + 2×5120 = 12,240`(15 bit). N 페이지의 `paddedHeightPx = 6000N + 10,240`.
 *
 * # N=10/N=9 절벽 — 폭 축 15 bit 고정 시 높이 예산 65,534 (부록 A/B)
 *
 * `paddedWidthPx=12,240` 은 `<32,767` 구간(15 bit)이라, 남는 16 bit 예산(`<65,535`)의 상한은
 * `65,534`다. N=9: `54,000+10,240=64,240 < 65,534` → 유효(GREEN). N=10: `60,000+10,240=70,240
 * > 65,534` → `15+18=33>31` 무효(RED) — off-by-one 절벽을 정확히 가른다. 이 절벽 판별은 pre-fix
 * 실측(Stage 15 Worklog §4)의 몫이며, post-fix 에서는 두 leg 모두 노드 예산(32,766)으로 절사되어
 * 단언이 동일하다(N=10/N=9 자체는 자연 상한만 가르고, 노드 예산 절사 여부는 두 leg 가 같다).
 *
 * # 동적 전이 leg — padded 가 viewport 크기 재평가마다 다시 계산돼야 함을 잰다
 *
 * padded 의 여백은 배율과 무관해 사용자 줌아웃은 padded 를 바꾸지 않는다 — padded 를 다시 계산시키는 실경로는
 * viewport 크기 변화다. 이 leg 는 세로가 더 짧은 전용
 * 픽스처(2000×5000px, N=4 페이지 — N=10/N=9 절벽 leg 의 6000px 픽스처와 별개)를 먼저 널찍한
 * 호스트(3000×7000px, `rawFit = min(3000×0.92/2000, 7000×0.92/5000) = min(1.38, 1.288) =
 * 1.288 → cap DEFAULT_SCALE(1.0)` → scale=1.0)에서 1 차 측정한 뒤, 호스트 크기를 1280×1280 으로
 * **재조정**(`mutableStateOf` 로 구동 — [EditorCanvas] 자신은 이 결선의 관찰 대상이 아니라 호스트
 * 크기 변화가 outer Box `.onSizeChanged` 를 거쳐 `viewportSize` 상태를 갱신하고,
 * `userHasTransformed` 가 여전히 false(제스처 미발생 — [EditorInputLayer] 는 VM 전부 null 이라
 * 애초에 미장착)라 재-center [androidx.compose.runtime.LaunchedEffect] 가 새 fit scale(`rawFit =
 * min(1280×0.92/2000, 1280×0.92/5000) = min(0.5888, 0.23552) = 0.23552 < MIN_SCALE` → 0.25)로
 * 재수렴한다)해 **같은 문서가 다른 viewport 에서 다른 padded 값을 낸다**는 것을 재측정으로 확인한다
 * — 산식 재유도가 아니라 같은 하네스 두 측정의 차분 오라클이다. padded 의 여백은 viewport ÷ 최소 배율 0.25 를
 * 올림한 값(배율과 무관)이라, 두 측정의 차이는 viewport 크기 변화(3000×7000 → 1280×1280)에서 온다.
 *
 * 세로가 더 짧은 전용 픽스처를 쓰는 이유는 절사 발동 축을 **토글**시키기 위해서다 — N=10/N=9
 * 픽스처(6000px)로는 1 차·2 차 padded 높이가 74,000/70,240 으로 둘 다 노드 예산을 넘어 두 측정이
 * 항상 같은 절사값(32,766)이 되고, 그러면 이 leg 는 "재평가가 실제로 일어나는지"를 전혀 증명하지
 * 못한다. N=4·5000px 픽스처는 1 차 padded = 4×5,000+2×28,000=76,000(예산 초과 → 32,766 절사) ·
 * 2 차 padded = 4×5,000+2×5,120=30,240(예산 미만 → 원값 30,240)으로 높이 축이 **절사 발동 →
 * 미발동**으로 토글되어, 절사가 매 재평가마다 다시 계산된다는 성질을 높이 축 자체가 증거한다
 * (폭 축은 두 측정 모두 예산 미만이라 참고 대조로만 남긴다 — 1 차 2,000+2×12,000=26,000 · 2 차 12,240,
 * 둘 다 페이지 세로 치수와 무관하고 2 차는 N=10/N=9 leg 와 값이 같다).
 *
 * @see ViewportClipFitFloorVerticalGuardTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class NodeExtentBudgetFitFloorGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /** N=10 — paddedHeight 70,240 > 65,534(15 bit 폭 고정 시 높이 예산) → pre-fix RED. */
    @Test
    fun `N=10 페이지 paddedHeight 70240 RED`() {
        composeTestRule.assertDensityIs(1.0f)
        // 전제 — rawFit < MIN_SCALE(진입 scale 이 정확히 MIN_SCALE 로 바닥 고정된다는 전제).
        val rawFit = minOf(
            VIEWPORT_PX * TransformState.MARGIN_FACTOR / PAGE_WIDTH_PX,
            VIEWPORT_PX * TransformState.MARGIN_FACTOR / PAGE_HEIGHT_PX
        )
        assertWithMessage(
            "전제 — rawFit($rawFit) 이 MIN_SCALE(${TransformState.MIN_SCALE}) 이상이다 — 이 leg 는" +
                " 진입 scale 이 정확히 MIN_SCALE 로 바닥 고정된다는 전제 위에 서 있다"
        ).that(rawFit.toDouble()).isLessThan(TransformState.MIN_SCALE.toDouble())

        val document = buildDocument(pageCount = 10)
        hostFitFloor(document)
        // 이 지점 이하 절사 도입 후 전용 — 절사 미도입 pre-fix HEAD(Stage 16 이전)는 hostFitFloor 가 이미 던진다.
        val glBox = measureGraphicsLayerBox()
        assertWithMessage("N=10 leg — GRAPHICS_LAYER_BOX 폭이 절사 미발동 padded 폭(12,240)과 다르다")
            .that(glBox.width).isEqualTo(12_240)
        assertWithMessage("N=10 leg — GRAPHICS_LAYER_BOX 높이가 예산(32,766)으로 절사되지 않았다")
            .that(glBox.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)

        // AC-P2 보조 — CONTENT_ANCHOR 의 layer 변환(localToRoot) 확인. 이 항은 layer 변환 자체가
        //   노드 크기(절사 여부)에 무의존임을 보조로 확인한다(원값 60,000px × MIN_SCALE(0.25) =
        //   15,000 세로 차분).
        val contentAnchorCoordinates = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates
        val deltaY = contentAnchorCoordinates.localToRoot(Offset(0f, 60_000f)).y -
            contentAnchorCoordinates.localToRoot(Offset.Zero).y
        assertWithMessage(
            "AC-P2 보조 — CONTENT_ANCHOR 의 localToRoot 세로 차분이 원값(cum 60,000px) × MIN_SCALE(0.25) " +
                "= 15,000 과 다르다"
        ).that(deltaY.toDouble()).isWithin(NODE_SIZE_TOLERANCE_PX).of(15_000.0)
    }

    /**
     * N=9 — paddedHeight 64,240 < 65,534(**자연** Constraints 18bit 상한 이내) → pre-fix GREEN
     * (N=10 과의 자연 절벽 대조군). 그러나 64,240 은 [ContentCanvasNodeExtentBudget] 의 훨씬 작은
     * 균일 노드 예산(32,766) 은 넘으므로, post-fix 에서는 N=10 leg 와 마찬가지로 높이가 절사된다
     * (폭 12,240 은 예산 미만이라 절사 미발동 — 절사가 축별로 독립임을 이 leg 가 보인다).
     */
    @Test
    fun `N=9 페이지 paddedHeight 64240 안전 대조`() {
        composeTestRule.assertDensityIs(1.0f)
        // 전제 ⑴ — rawFit < MIN_SCALE(N=10 leg 와 동형 전제, 진입 scale 이 MIN_SCALE 로 바닥 고정).
        val rawFit = minOf(
            VIEWPORT_PX * TransformState.MARGIN_FACTOR / PAGE_WIDTH_PX,
            VIEWPORT_PX * TransformState.MARGIN_FACTOR / PAGE_HEIGHT_PX
        )
        assertWithMessage(
            "전제 — rawFit($rawFit) 이 MIN_SCALE(${TransformState.MIN_SCALE}) 이상이다 — 이 leg 는" +
                " 진입 scale 이 정확히 MIN_SCALE 로 바닥 고정된다는 전제 위에 서 있다"
        ).that(rawFit.toDouble()).isLessThan(TransformState.MIN_SCALE.toDouble())

        val document = buildDocument(pageCount = 9)
        hostFitFloor(document)
        val glBox = measureGraphicsLayerBox()
        // paddedWidth = 2000+2×5,120=12,240(예산 미만, 절사 미발동 — 아래 폭 단언은 절사값이 아닌
        //   원값 자체다). paddedHeight raw = 9×6,000+10,240=64,240 — 노드 예산(32,766)을 넘으므로
        //   절사 발동(다음 단언).
        // 전제 ⑵ — raw padded 높이 손계산 리터럴이 노드 예산을 넘는다(N=10 leg 와 동형 전제).
        assertWithMessage(
            "전제 — raw padded 높이 손계산 리터럴(9×6,000 + 2×(1,280/0.25) = 64,240)이 노드 예산" +
                "(32,766) 이하다 — 이 leg 는 절사가 발동돼야 한다는 전제 위에 서 있다"
        ).that(64_240.0).isGreaterThan(MAX_NODE_EXTENT_PX_LITERAL.toDouble())
        assertWithMessage("N=9 대조 leg — GRAPHICS_LAYER_BOX 폭이 12,240 과 다르다(fit-floor 미성립 의심)")
            .that(glBox.width).isEqualTo(12_240)
        assertWithMessage("N=9 대조 leg — GRAPHICS_LAYER_BOX 높이가 노드 예산(32,766)으로 절사되지 않았다")
            .that(glBox.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
    }

    /**
     * 페이지 수 불변 오라클 — fit-floor 는 [TransformState.segmentCenterOffset] 가 첫 페이지
     * 높이([PAGE_HEIGHT_PX], **cumulative 아님**)로 세로 중앙을 잡으므로, N=1 과 N=10 처럼 페이지
     * 수가 달라도 (scale, offsetY) 가 같아야 한다 — cumulative 높이 차이는 오직 pan 밴드 폭(`
     * constrainTransform` 의 `[minOffsetY,maxOffsetY]`)에만 영향을 주고, 이 fixture 는 초기
     * centered offsetY(2,360)가 두 문서의 pan 밴드에 모두 포함돼 클램프로도 갈라지지 않는다(전제
     * — 순수 [ViewportManagerImpl.computeInitialTransform] 호출로 먼저 고정). 같은 문서를
     * [mutableStateOf] 로 N=1→N=10 전환해 [EditorCanvasTestTags.CONTENT_ANCHOR] 의 root 좌표가
     * 흔들리지 않음을 재측정 차분으로 확인한다 — 절대 위치 리터럴을 손계산하지 않는다(같은 하네스
     * 두 측정의 등식 오라클).
     */
    @Test
    fun `페이지 수 불변 — N=1과 N=10의 CONTENT_ANCHOR 위치가 같다`() {
        composeTestRule.assertDensityIs(1.0f)
        val documentN1 = buildDocument(pageCount = 1)
        val documentN10 = buildDocument(pageCount = 10)

        // 전제 — 순수 도메인 호출로 (scale, offsetY) 가 N=1 과 N=10 에서 같음을 먼저 고정한다.
        val probeViewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val probeViewportSize = IntSize(VIEWPORT_PX.toInt(), VIEWPORT_PX.toInt())
        val transformN1 = probeViewportManager.computeInitialTransform(
            documentN1,
            probeViewportSize,
            CoordinateSystem.DEFAULT_DPI
        )
        val transformN10 = probeViewportManager.computeInitialTransform(
            documentN10,
            probeViewportSize,
            CoordinateSystem.DEFAULT_DPI
        )
        assertWithMessage(
            "전제 — N=1 과 N=10 의 초기 (scale, offsetY) 가 다르다(scale=${transformN1.scale}/" +
                "${transformN10.scale}, offsetY=${transformN1.offsetY}/${transformN10.offsetY}) — " +
                "페이지 수 불변 오라클의 전제가 깨졌다"
        ).that(transformN1.scale to transformN1.offsetY).isEqualTo(transformN10.scale to transformN10.offsetY)

        val documentState = mutableStateOf(documentN1)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val document by documentState
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { VIEWPORT_PX.toDp() },
                    height = with(density) { VIEWPORT_PX.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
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
                        width = with(density) { VIEWPORT_PX.toDp() },
                        height = with(density) { VIEWPORT_PX.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        val rootPositionN1 = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)

        documentState.value = documentN10
        composeTestRule.waitForIdle()

        val rootPositionN10 = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)

        assertWithMessage(
            "페이지 수 불변 오라클 — N=1 과 N=10 에서 CONTENT_ANCHOR 의 root 좌표(Offset.Zero 사상)가 " +
                "다르다($rootPositionN1 vs $rootPositionN10) — 문서 전환만으로 fit-floor 배치가 " +
                "흔들리면 안 된다"
        ).that(rootPositionN10).isEqualTo(rootPositionN1)
    }

    /**
     * 동적 전이 leg — 안전 scale 1.0 진입(호스트 3000×7000px, GREEN 확인) 후 호스트를
     * 1280×1280px 로 재조정하면 재-center 효과가 fit scale 을 0.25 로 재수렴시켜, 세로가 짧은
     * 전용 픽스처(2000×5000px, N=4)의 높이 축이 절사 발동(1차, 76,000→32,766) → 미발동(2차,
     * 30,240→원값)으로 토글된다(클래스 KDoc "동적 전이 leg" 참조 — N=10/N=9 절벽 leg 의 6000px
     * 픽스처는 이 토글이 성립하지 않아 이 leg 전용으로 별도 픽스처를 쓴다).
     */
    @Test
    fun `동적 전이 leg scale 1에서 MIN_SCALE 로`() {
        val document = buildDocument(pageCount = DYNAMIC_LEG_PAGE_COUNT, pageHeightPx = DYNAMIC_LEG_PAGE_HEIGHT_PX)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        val hostSizeState = mutableStateOf(IntSize(3_000, 7_000))

        composeTestRule.setContent {
            val density = LocalDensity.current
            val hostSize by hostSizeState
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { hostSize.width.toFloat().toDp() },
                    height = with(density) { hostSize.height.toFloat().toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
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
                        width = with(density) { hostSize.width.toFloat().toDp() },
                        height = with(density) { hostSize.height.toFloat().toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        // density 전제 — setContent 이전에는 density 를 읽을 수 없으므로 첫 waitForIdle 직후에
        //   둔다(클래스 KDoc "전제 규율" 참조 — 이 leg 만의 예외).
        composeTestRule.assertDensityIs(1.0f)

        // 1차 측정 — viewport 3000×7000 · scale 1.0 진입. 여백 = (3000/0.25, 7000/0.25) = (12,000, 28,000).
        //   paddedWidth = 2000+2×12,000=26,000(예산 미만, 절사 미발동).
        //   paddedHeight raw = 4×5,000+2×28,000=76,000 — 노드 예산(32,766)을 넘으므로 절사 발동.
        val firstMeasurement = measureGraphicsLayerBox()
        assertWithMessage(
            "동적 전이 leg — 1차(viewport 3000×7000 진입) 측정 폭이 26,000 과 다르다(전제 파손 — 이 leg 는 " +
                "1차 측정을 2차 측정의 대조군으로 쓴다)"
        ).that(firstMeasurement.width).isEqualTo(26_000)
        assertWithMessage("동적 전이 leg — 1차 측정 높이가 노드 예산(32,766)으로 절사되지 않았다")
            .that(firstMeasurement.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)

        // 전이 — 호스트를 1280×1280 으로 재조정. userHasTransformed 가 여전히 false 라(EditorInputLayer
        //   는 VM 전부 null 이라 애초에 미장착 — 제스처 발생 경로 자체가 없다) 재-center 효과가
        //   재발화해 fit scale 을 0.25 로 재수렴시킨다(클래스 KDoc "동적 전이 leg" 참조).
        hostSizeState.value = IntSize(1_280, 1_280)
        composeTestRule.waitForIdle()

        // 12,240 × 30,240 = 15+15 bit, pre-fix 도 던지지 않는다(재평가 증거는 절사 토글).
        //   여백 = (1280/0.25, 1280/0.25) = (5,120, 5,120).
        //   paddedWidth = 2000+2×5,120=12,240(예산 미만, 절사 미발동 — N=10/N=9 leg 와 같은 값).
        //   paddedHeight raw = 4×5,000+2×5,120=30,240 — 노드 예산(32,766) **미만** 이라 절사가
        //   미발동으로 토글된다(1차의 절사 발동과 대비 — 재평가가 실제로 일어난다는 증거).
        val secondMeasurement = measureGraphicsLayerBox()
        assertWithMessage("동적 전이 leg — 2차(scale=0.25 전이) 측정 폭이 12,240 과 다르다")
            .that(secondMeasurement.width).isEqualTo(12_240)
        assertWithMessage(
            "동적 전이 leg — 2차 측정 높이가 원값(30,240, 절사 미발동)과 다르다(높이 축 절사 토글이 " +
                "재평가의 증거)"
        ).that(secondMeasurement.height).isEqualTo(30_240)
    }

    // ============================================================
    // 하네스 — 각 leg 공유(파일 로컬, 클래스 KDoc "동적 전이 leg" 참조)
    // ============================================================

    /**
     * @param pageHeightPx 페이지 세로 px(기본 [PAGE_HEIGHT_PX], N=10/N=9 절벽 leg 전용) — 동적
     *   전이 leg 는 절사 발동/미발동 토글을 위해 [DYNAMIC_LEG_PAGE_HEIGHT_PX] 로 오버라이드한다
     *   (클래스 KDoc "동적 전이 leg" 참조).
     */
    private fun buildDocument(pageCount: Int, pageHeightPx: Float = PAGE_HEIGHT_PX): Document {
        val pages = (1..pageCount).map { idx ->
            val run = Run(id = RunId.generate(), text = "page$idx", format = TextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(
                    pageSize = PageSize(
                        widthEmu = PAGE_WIDTH_PX.toLong() * PageNavigationGuardHarness.EMU_PER_PX,
                        heightEmu = pageHeightPx.toLong() * PageNavigationGuardHarness.EMU_PER_PX
                    ),
                    margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
                ),
                overlays = emptyList(),
                flow = TextFlow(listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    /**
     * [document] 를 viewport 1280×1280(Robolectric qualifiers `w1280dp-h1280dp` 가 주는 mdpi 실
     * px)에 호스팅한다 — `IllegalArgumentException` 이 던져지면 (예산 초과 leg) 그대로 전파한다
     * (클래스 KDoc "N=10/N=9 절벽" 참조, `runCatching` 불필요 — `NodeExtentBudgetLongDocumentGuardTest`
     * 클래스 KDoc "pre-fix 관측 형태" 의 실측과 동형).
     */
    private fun hostFitFloor(document: Document) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { VIEWPORT_PX.toDp() },
                    height = with(density) { VIEWPORT_PX.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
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
                        width = with(density) { VIEWPORT_PX.toDp() },
                        height = with(density) { VIEWPORT_PX.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun measureGraphicsLayerBox(): IntSize =
        composeTestRule.onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX).fetchSemanticsNode().layoutInfo.coordinates.size

    private companion object {
        /** viewport 실 px — qualifiers `w1280dp-h1280dp` 가 주는 mdpi 실 px(밀도 1.0 이라 dp==px). */
        const val VIEWPORT_PX: Float = 1_280f

        const val PAGE_WIDTH_PX: Float = 2_000f
        const val PAGE_HEIGHT_PX: Float = 6_000f

        /** 동적 전이 leg 전용 픽스처 — N=10/N=9 절벽 leg 와 별개(클래스 KDoc "동적 전이 leg" 참조). */
        const val DYNAMIC_LEG_PAGE_COUNT: Int = 4
        const val DYNAMIC_LEG_PAGE_HEIGHT_PX: Float = 5_000f

        /** 균일 예산 상수(`ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX`)의 리터럴 값 — 프로덕션 심볼 미참조(리터럴 pin). */
        const val MAX_NODE_EXTENT_PX_LITERAL: Int = 32_766

        /** 노드 px 측정 허용오차 — [com.starpiece.docunote.testing.compose.CLIP_EQUATION_TOLERANCE_PX] 와 동형. */
        const val NODE_SIZE_TOLERANCE_PX: Double = 1.5
    }
}
