package com.starpiece.docunote.presentation.compose.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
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
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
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
 * → 진입 scale = 0.25(바닥 고정). `visibleWidthPx = visibleHeightPx = 1280/0.25 = 5120`.
 * `paddedWidthPx = 2000 + 2×5120 = 12,240`(15 bit). N 페이지의 `paddedHeightPx = 6000N + 10,240`.
 *
 * # N=10/N=9 절벽 — 폭 축 15 bit 고정 시 높이 예산 65,534 (부록 A/B)
 *
 * `paddedWidthPx=12,240` 은 `<32,767` 구간(15 bit)이라, 남는 16 bit 예산(`<65,535`)의 상한은
 * `65,534`다. N=9: `54,000+10,240=64,240 < 65,534` → 유효(GREEN). N=10: `60,000+10,240=70,240
 * > 65,534` → `15+18=33>31` 무효(RED) — off-by-one 절벽을 정확히 가른다.
 *
 * # 동적 전이 leg — padded 가 scale 재평가마다 다시 계산돼야 함을 잰다
 *
 * ⓓ 의 실경로는 진입 fit-floor 가 아니라 **사용자 줌아웃**이다. 이 leg 는 같은 10 페이지 문서를
 * 먼저 널찍한 호스트(3000×7000px, `rawFit = min(3000×0.92/2000, 7000×0.92/6000) =
 * min(1.38, 1.0733) = 1.0733 → cap DEFAULT_SCALE(1.0)` → scale=1.0)에서 1 차 측정한 뒤, 호스트
 * 크기를 1280×1280 으로 **재조정**(`mutableStateOf` 로 구동 — [EditorCanvas] 자신은 이 결선의
 * 관찰 대상이 아니라 호스트 크기 변화가 outer Box `.onSizeChanged` 를 거쳐 `viewportSize` 상태를
 * 갱신하고, `userHasTransformed` 가 여전히 false(제스처 미발생 — [EditorInputLayer] 는 VM 전부
 * null 이라 애초에 미장착)라 재-center [androidx.compose.runtime.LaunchedEffect] 가 새 fit
 * scale(0.25)로 재수렴한다)해 **같은 문서가 다른 scale 에서 다른 padded 값을 낸다**는 것을
 * 재측정으로 확인한다 — 산식 재유도가 아니라 같은 하네스 두 측정의 차분 오라클이다.
 *
 * 폭 축은 두 측정에서 서로 다른 값(1 차 8,000 · 2 차 12,240, 둘 다 예산 미만)으로 나와 재계산이
 * 실제로 일어남을 보인다. 높이 축은 cum(60,000, 10 페이지)이 두 측정 모두에서 이미 노드 예산
 * (32,766)을 넘으므로 — 1 차 padded 74,000, 2 차 padded 70,240, 둘 다 초과 — 두 측정 모두
 * 32,766 으로 절사되어 값 자체는 같다(절사가 매 재컴포지션마다 다시 평가된다는 성질은 폭 축의
 * 변화가 증거한다).
 *
 * @see ViewportClipFitFloorVerticalGuardTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class NodeExtentBudgetFitFloorGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /** N=10 — paddedHeight 70,240 > 65,534(15 bit 폭 고정 시 높이 예산) → pre-fix RED. */
    @Test
    fun `N=10 페이지 paddedHeight 70240 RED`() {
        val document = buildDocument(pageCount = 10)
        hostFitFloor(document)
        // 이 지점 이하 절사 도입 후 전용 — 절사 미도입 현재 HEAD 는 hostFitFloor 가 이미 던진다.
        val glBox = measureGraphicsLayerBox()
        assertWithMessage("N=10 leg — GRAPHICS_LAYER_BOX 폭이 절사 미발동 padded 폭(12,240)과 다르다")
            .that(glBox.width).isEqualTo(12_240)
        assertWithMessage("N=10 leg — GRAPHICS_LAYER_BOX 높이가 예산(32,766)으로 절사되지 않았다")
            .that(glBox.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
    }

    /**
     * N=9 — paddedHeight 64,240 < 65,534(**자연** Constraints 18bit 상한 이내) → pre-fix GREEN
     * (N=10 과의 자연 절벽 대조군). 그러나 64,240 은 [ContentCanvasNodeExtentBudget] 의 훨씬 작은
     * 균일 노드 예산(32,766) 은 넘으므로, post-fix 에서는 N=10 leg 와 마찬가지로 높이가 절사된다
     * (폭 12,240 은 예산 미만이라 절사 미발동 — 절사가 축별로 독립임을 이 leg 가 보인다).
     */
    @Test
    fun `N=9 페이지 paddedHeight 64240 안전 대조`() {
        val document = buildDocument(pageCount = 9)
        hostFitFloor(document)
        val glBox = measureGraphicsLayerBox()
        assertWithMessage("N=9 대조 leg — GRAPHICS_LAYER_BOX 폭이 12,240 과 다르다(fit-floor 미성립 의심)")
            .that(glBox.width).isEqualTo(12_240)
        assertWithMessage("N=9 대조 leg — GRAPHICS_LAYER_BOX 높이가 노드 예산(32,766)으로 절사되지 않았다")
            .that(glBox.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
    }

    /**
     * 동적 전이 leg — 안전 scale 1.0 진입(호스트 3000×7000px, GREEN 확인) 후 호스트를
     * 1280×1280px 로 재조정하면 재-center 효과가 fit scale 을 0.25 로 재수렴시켜 같은 문서가
     * paddedHeight 70,240(RED, N=10 leg 와 동일 padded 목표값)로 전이한다.
     */
    @Test
    fun `동적 전이 leg scale 1에서 MIN_SCALE 로`() {
        val document = buildDocument(pageCount = 10)
        val viewportManager = ViewportManagerImpl()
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
                        width = with(density) { hostSize.width.toFloat().toDp() },
                        height = with(density) { hostSize.height.toFloat().toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        // 1차 측정 — scale 1.0 진입. paddedWidth = 2000+2×3000=8,000(예산 미만, 절사 미발동).
        //   paddedHeight raw = 60,000+2×7000=74,000 — 노드 예산(32,766)을 넘으므로 절사 발동.
        val firstMeasurement = measureGraphicsLayerBox()
        assertWithMessage(
            "동적 전이 leg — 1차(scale=1.0 진입) 측정 폭이 8,000 과 다르다(전제 파손 — 이 leg 는 " +
                "1차 측정을 2차 측정의 대조군으로 쓴다)"
        ).that(firstMeasurement.width).isEqualTo(8_000)
        assertWithMessage("동적 전이 leg — 1차 측정 높이가 노드 예산(32,766)으로 절사되지 않았다")
            .that(firstMeasurement.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)

        // 전이 — 호스트를 1280×1280 으로 재조정. userHasTransformed 가 여전히 false 라(EditorInputLayer
        //   는 VM 전부 null 이라 애초에 미장착 — 제스처 발생 경로 자체가 없다) 재-center 효과가
        //   재발화해 fit scale 을 0.25 로 재수렴시킨다(클래스 KDoc "동적 전이 leg" 참조).
        hostSizeState.value = IntSize(1_280, 1_280)
        composeTestRule.waitForIdle()

        // 이 지점 이하 절사 도입 후 전용 — 절사 미도입 현재 HEAD 는 위 두 번째 waitForIdle 이 이미 던진다.
        val secondMeasurement = measureGraphicsLayerBox()
        assertWithMessage("동적 전이 leg — 2차(scale=0.25 전이) 측정 폭이 12,240 과 다르다")
            .that(secondMeasurement.width).isEqualTo(12_240)
        assertWithMessage("동적 전이 leg — 2차 측정 높이가 예산(32,766)으로 절사되지 않았다")
            .that(secondMeasurement.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
    }

    // ============================================================
    // 하네스 — 각 leg 공유(파일 로컬, 클래스 KDoc "동적 전이 leg" 참조)
    // ============================================================

    private fun buildDocument(pageCount: Int): Document {
        val pages = (1..pageCount).map { idx ->
            val run = Run(id = RunId.generate(), text = "page$idx", format = TextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(
                    pageSize = PageSize(widthEmu = PAGE_WIDTH_PX.toLong() * EMU_PER_PX, heightEmu = PAGE_HEIGHT_PX.toLong() * EMU_PER_PX),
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
        val viewportManager = ViewportManagerImpl()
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

        /** dpi=160(mdpi) 기준 1px = 914,400/160 EMU. */
        const val EMU_PER_PX: Long = 5_715L

        /** 균일 예산 상수(신설 예정 `ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX`)의 리터럴 값 — 프로덕션 심볼 미참조(리터럴 pin). */
        const val MAX_NODE_EXTENT_PX_LITERAL: Int = 32_766
    }
}
