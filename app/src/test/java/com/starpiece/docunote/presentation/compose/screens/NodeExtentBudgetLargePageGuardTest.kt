package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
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
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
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
 * 콘텐츠 캔버스 노드 extent 예산 가드 — 대형 단일 페이지 축 (G-A ⓔ·ⓕ 형상).
 *
 * # 픽스처
 *
 * 정사각 단일 페이지 두 종 — case (i) 손편집·구세대 대역 2,777mm(99,972,000 EMU, 구 UI 강제 상한 —
 * 현행 UI 강제 범위 [100, 1,500]mm 밖, D15 로 로드 가능) · case (ii) 150,000,000 EMU(손편집 범위 밖, UI 강제 범위
 * 초과 — §26.4 무강제로 도메인은 허용). 호스트는 `requiredSize(2000px×2000px)`(mdpi) — root 초과
 * 허용 선례([EditorCanvasRealHostingPlacementTest.kt:201-205]).
 *
 * # case (ii) 의 EMU 검증 리스크 확인 (실행 확인 결과)
 *
 * 150,000,000 EMU 는 [com.starpiece.docunote.domain.layout.CoordinateValidator.MAX_EMU_COORDINATE]
 * (100,000,000)를 넘는다. 이 하네스는 [PositionCalculator] 를 relaxed mockk 로 주입하므로(
 * [EditorCanvasRealHostingPlacementTest] 와 동형 — `layoutEngine`/`cursor`/`editorViewModel`
 * 전부 null 이라 [PositionCalculatorImpl.documentToScreenPixel] 실 구현이 이 하네스 경로에서
 * 호출되지 않는다), 실측 결과 `requireValidEMU` 도달 **없음** — 예외는 항상
 * `Can't represent … in Constraints`(Compose `Constraints` 축쌍 위반) 하나뿐이었다. 따라서
 * 픽스처를 99,000,000 EMU 대역으로 낮추는 후퇴 조치는 불필요하다(§2.11 T5 후퇴 경로 불발동).
 *
 * # 절벽 직전 대조 — 16,000px 정사각(91,440,000 EMU)
 *
 * `paddedWidth = 16,000 + 2×(2000/0.25) = 32,000`(15 bit, `15+15=30≤31`) → pre-fix GREEN. case (i)
 * 는 `paddedWidth = 17,493 + 16,000 = 33,493`(16 bit, `16+16=32>31`) → RED — 단 하나의 bucket
 * 차이(<32,767 vs <65,535)로 갈리는 절벽이다.
 *
 * # pre-fix 예외 문자열 pin 의 근거 소재
 *
 * case (ii) 두 leg(mdpi·280dpi)는 절사 착지 후에는 `requireValidEMU` 초과 예외가 더 이상
 * 재현되지 않는다(절사가 노드 치수를 예산 이내로 눌러 EMU 검증 도달 경로 자체가 사라진다).
 * 이 지점 이하 leg 는 그래서 `runCatching` 으로 예외 부재만 단언한다 — pre-fix 시점의 정확한
 * 예외 문자열 pin 은 Stage 15 Worklog §2⑵ 의 실측 기록이 소유한다(이 파일은 그 기록을 재현하지
 * 않는다).
 *
 * @see EditorCanvasRealHostingPlacementTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "mdpi")
class NodeExtentBudgetLargePageGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** case (i) — 손편집·구세대 대역 2,777mm(99,972,000 EMU, 현행 UI 강제 범위 [100, 1,500]mm 밖) 정사각 @mdpi(17,493px) → padded 33,493(16+16) RED. */
    @Test
    fun `case i 2777mm 정사각 mdpi RED`() {
        val document = buildSquareDocument(CASE_I_EMU)
        hostLargePage(document, hostWidthPx = HOST_PX_MDPI, hostHeightPx = HOST_PX_MDPI)
        composeTestRule.assertDensityIs(1.0f)
        // 이 지점 이하 절사 도입 후 전용 — 절사 미도입 pre-fix HEAD(Stage 16 이전)는 hostLargePage 가 이미 던진다.
        val glBox = measureGraphicsLayerBox()
        assertThat(glBox.width).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        assertThat(glBox.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        val contentAnchor = measureContentAnchor()
        assertWithMessage("case (i) — CONTENT_ANCHOR 가 원 페이지 폭(17,493px, 예산 미만·절사 미발동)과 다르다")
            .that(contentAnchor.width).isEqualTo(CASE_I_PAGE_PX_MDPI)
        assertThat(contentAnchor.height).isEqualTo(CASE_I_PAGE_PX_MDPI)
        val firstPageAnchor = measureFirstPageAnchor()
        assertWithMessage("case (i) — 이 대역은 ②③ 이 예산 미만이라 원값이 같아야 한다(절사의 노드별 독립성) — FIRST_PAGE_ANCHOR 와 CONTENT_ANCHOR 가 다르다")
            .that(firstPageAnchor).isEqualTo(contentAnchor)
    }

    /** 절벽 직전 대조 — 16,000px 정사각(91,440,000 EMU) @mdpi → padded 32,000(15+15) pre-fix GREEN. */
    @Test
    fun `절벽 직전 대조 16000px 정사각 mdpi 안전`() {
        val document = buildSquareDocument(CONTRAST_EMU)
        hostLargePage(document, hostWidthPx = HOST_PX_MDPI, hostHeightPx = HOST_PX_MDPI)
        composeTestRule.assertDensityIs(1.0f)
        val glBox = measureGraphicsLayerBox()
        assertWithMessage("절벽 직전 대조 leg — GRAPHICS_LAYER_BOX 가 padded 32,000(절사 미발동 원값)과 다르다")
            .that(glBox.width).isEqualTo(32_000)
        assertThat(glBox.height).isEqualTo(32_000)
        val contentAnchor = measureContentAnchor()
        assertWithMessage("절벽 직전 대조 leg — CONTENT_ANCHOR 가 원 페이지 폭(16,000px, 예산 미만·절사 미발동)과 다르다")
            .that(contentAnchor.width).isEqualTo(CONTRAST_PAGE_PX_MDPI)
        assertThat(contentAnchor.height).isEqualTo(CONTRAST_PAGE_PX_MDPI)
        val firstPageAnchor = measureFirstPageAnchor()
        assertWithMessage("절벽 직전 대조 leg — 이 대역은 ②③ 이 예산 미만이라 원값이 같아야 한다(절사의 노드별 독립성) — FIRST_PAGE_ANCHOR 와 CONTENT_ANCHOR 가 다르다")
            .that(firstPageAnchor).isEqualTo(contentAnchor)
    }

    /** case (ii) — 150,000,000 EMU 정사각 @mdpi(26,247px) → padded 42,247(① RED). */
    @Test
    fun `case ii 150000000 EMU 정사각 mdpi RED`() {
        val document = buildSquareDocument(CASE_II_EMU)
        val outcome = runCatching {
            hostLargePage(document, hostWidthPx = HOST_PX_MDPI, hostHeightPx = HOST_PX_MDPI)
        }
        assertWithMessage(
            "150,000,000 EMU 픽스처가 requireValidEMU(MAX_EMU_COORDINATE DEBUG 상한)에 도달했다 — " +
                "하네스가 실 PositionCalculator 로 바뀌었거나 도달 경로가 생겼다. 이 leg 의 RED 귀속은 " +
                "노드 예산이 아니다 (원인=${outcome.exceptionOrNull()})"
        ).that(outcome.exceptionOrNull()).isNull()
        composeTestRule.assertDensityIs(1.0f)
        // 이 지점 이하 절사 도입 후 전용 — 이 leg 의 ②(26,247px)는 예산 미만이라 원값 그대로다 —
        //   ②③ 절사의 필요성은 280dpi case (ii) leg 가 잰다(45,932px → 16+16).
        val glBox = measureGraphicsLayerBox()
        assertThat(glBox.width).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        assertThat(glBox.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        val contentAnchor = measureContentAnchor()
        assertWithMessage("case (ii) @mdpi — CONTENT_ANCHOR 가 원값(26,247px, 예산 미만)과 다르다(② 는 절사 불필요 축)")
            .that(contentAnchor.width).isEqualTo(CASE_II_PAGE_PX_MDPI)
        assertThat(contentAnchor.height).isEqualTo(CASE_II_PAGE_PX_MDPI)
        val firstPageAnchor = measureFirstPageAnchor()
        assertWithMessage("case (ii) @mdpi — 이 대역은 ②③ 이 예산 미만이라 원값이 같아야 한다(절사의 노드별 독립성) — FIRST_PAGE_ANCHOR 와 CONTENT_ANCHOR 가 다르다")
            .that(firstPageAnchor).isEqualTo(contentAnchor)
    }

    /** 280dpi leg case (i) — 30,613px, viewport 1280dp=2240px → padded 48,533 RED. */
    @Test
    @Config(qualifiers = "280dpi")
    fun `280dpi leg case i RED`() {
        val document = buildSquareDocument(CASE_I_EMU)
        hostLargePageDp(document, hostSizeDp = HOST_DP_280DPI)
        composeTestRule.assertDensityIs(1.75f)
        val glBox = measureGraphicsLayerBox()
        assertThat(glBox.width).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        assertThat(glBox.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
    }

    /**
     * 280dpi leg case (ii) — 45,932px(150,000,000 EMU @280dpi) 정사각. raw 값 자체가 이미
     * `16+16=32>31` 이라(padded 계산에 쓰이는 viewport 유도 padding 이 붙기 **전**, 첫 프레임의
     * `viewportSize=(0,0)` 에서도) pre-fix RED — 실측 예외 문자열 `Can't represent a width of
     * 45932 and height of 45932 in Constraints`(padded 값이 아니라 raw 값이다). ①만 절사한
     * 구현이면 `CONTENT_ANCHOR`(45,932 정사각) 측정 자체가 여전히 이 raw 값으로 throw 하므로,
     * 이 leg 의 post-fix GREEN 이 곧 ②③ 절사의 필요성 오라클이다(부록 B).
     */
    @Test
    @Config(qualifiers = "280dpi")
    fun `280dpi leg case ii ②③ 절사 필요성 오라클`() {
        val document = buildSquareDocument(CASE_II_EMU)
        val outcome = runCatching {
            hostLargePageDp(document, hostSizeDp = HOST_DP_280DPI)
        }
        assertWithMessage(
            "150,000,000 EMU 픽스처가 requireValidEMU(MAX_EMU_COORDINATE DEBUG 상한)에 도달했다 — " +
                "하네스가 실 PositionCalculator 로 바뀌었거나 도달 경로가 생겼다. 이 leg 의 RED 귀속은 " +
                "노드 예산이 아니다 (원인=${outcome.exceptionOrNull()})"
        ).that(outcome.exceptionOrNull()).isNull()
        composeTestRule.assertDensityIs(1.75f)
        // 이 지점 이하 절사 도입 후 전용 — ①②③ 모두 32,766 로 절사돼야 이 leg 가 GREEN 이다.
        //   ②(CONTENT_ANCHOR)를 절사하지 않으면 45,932 정사각 측정 자체가 16+16=32>31 로 독립
        //   throw 한다 — 이 leg 가 곧 그 필요성의 자동 증거다.
        val glBox = measureGraphicsLayerBox()
        assertThat(glBox.width).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        assertThat(glBox.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        val contentAnchor = measureContentAnchor()
        assertWithMessage("280dpi case (ii) — CONTENT_ANCHOR 가 예산(32,766)으로 절사되지 않았다(② 절사 누락 회귀)")
            .that(contentAnchor.width).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        assertThat(contentAnchor.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL)
        val firstPageAnchor = measureFirstPageAnchor()
        assertWithMessage("280dpi case (ii) — FIRST_PAGE_ANCHOR 가 CONTENT_ANCHOR 와 같은 절사값이 아니다")
            .that(firstPageAnchor).isEqualTo(contentAnchor)
    }

    // ============================================================
    // 픽스처 · 하네스(파일 로컬 — 클래스 KDoc 참조)
    // ============================================================

    private fun buildSquareDocument(sideEmu: Long): Document {
        val run = Run(id = RunId.generate(), text = "big", format = TextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = sideEmu, heightEmu = sideEmu),
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /** 실 px 고정 호스트(mdpi — 밀도 1.0 이라 px==dp) — [EditorCanvasRealHostingPlacementTest] 동형. */
    private fun hostLargePage(document: Document, hostWidthPx: Float, hostHeightPx: Float) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(width = hostWidthPx.dp, height = hostHeightPx.dp)) {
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
                    modifier = Modifier.requiredSize(width = hostWidthPx.dp, height = hostHeightPx.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /** dp 지정 호스트(280dpi leg — 밀도 1.75 라 dp×1.75 가 실 px). */
    private fun hostLargePageDp(document: Document, hostSizeDp: Float) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(width = hostSizeDp.dp, height = hostSizeDp.dp)) {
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
                    modifier = Modifier.requiredSize(width = hostSizeDp.dp, height = hostSizeDp.dp)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun measureGraphicsLayerBox(): IntSize =
        composeTestRule.onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX).fetchSemanticsNode().layoutInfo.coordinates.size

    private fun measureContentAnchor(): IntSize =
        composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR).fetchSemanticsNode().layoutInfo.coordinates.size

    private fun measureFirstPageAnchor(): IntSize =
        composeTestRule.onNodeWithTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR).fetchSemanticsNode().layoutInfo.coordinates.size

    private companion object {
        /** 손편집·구세대 대역 2,777mm 정사각 EMU(구 UI 강제 상한 — 현행 UI 강제 범위 [100, 1,500]mm 밖, D15 로 로드 가능) — 2,777 × 36,000. */
        const val CASE_I_EMU: Long = 99_972_000L

        /** 절벽 직전 대조 — 16,000px 정사각(mdpi) EMU. */
        const val CONTRAST_EMU: Long = 91_440_000L

        /** 손편집 범위 밖(UI 강제 범위 초과, §26.4 무강제) 150,000,000 EMU 정사각. */
        const val CASE_II_EMU: Long = 150_000_000L

        const val HOST_PX_MDPI: Float = 2_000f
        const val HOST_DP_280DPI: Float = 1_280f

        /** CASE_I_EMU @mdpi(160dpi) 독립 손계산(부록 B) — round(99,972,000 × 160 / 914,400). */
        const val CASE_I_PAGE_PX_MDPI: Int = 17_493

        /** CASE_II_EMU @mdpi(160dpi) 독립 손계산(부록 B). */
        const val CASE_II_PAGE_PX_MDPI: Int = 26_247

        /** CONTRAST_EMU @mdpi(160dpi) 독립 손계산(부록 B) — 91,440,000 / 914,400 = 100인치 × 160dpi = 16,000 정확. */
        const val CONTRAST_PAGE_PX_MDPI: Int = 16_000

        /** 균일 예산 상수(`ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX`)의 리터럴 값 — 프로덕션 심볼 미참조(리터럴 pin). */
        const val MAX_NODE_EXTENT_PX_LITERAL: Int = 32_766
    }
}
