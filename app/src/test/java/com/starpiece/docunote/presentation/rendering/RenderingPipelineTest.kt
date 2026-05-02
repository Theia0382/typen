package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.PageInfo
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.export.PdfRenderingStackFactory
import com.starpiece.docunote.presentation.layout.FontResolver
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [RenderingPipeline] 단위 테스트 (DOCUNOTE-99 Stage 7, Planning §5.1).
 *
 * # 본 테스트의 위치
 *
 * Stage 1~6 까지 `RenderingPipeline` 단위 테스트는 [com.starpiece.docunote] 의 `test-disabled/`
 * 디렉터리에 비활성화되어 있다 (DOCUNOTE-94 이전 컨텍스트). 본 파일은 DOCUNOTE-99 Stage 7
 * 의 `renderPage` 신규 진입점에 한정한 회귀 테스트를 `test/` 디렉터리에 신규 작성한다 —
 * 기존 disabled 파일 활성화 여부는 별도 이슈.
 *
 * # 검증 시나리오 (RP-PAGE-1 ~ RP-PAGE-4)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **RP-PAGE-1** | `renderPage(canvas, doc, 0, pages[0])` — 첫 페이지 | `canvas.translate(0, 0)` (pageOffsetY=0) + `clipRect(0,0,pageW,pageH)` |
 * | **RP-PAGE-2** | `renderPage(canvas, doc, 1, pages[1])` — 두 번째 페이지 | `canvas.translate(0, -pageOffsetYPx)` (pageOffsetY > 0) — 첫 페이지와 인자 다름 |
 * | **RP-PAGE-3** | clipRect 인자 정확성 | `clipRect(0f, 0f, pageWidthPx, pageHeightPx)` 호출 정확 |
 * | **RP-PAGE-4** | save / restore 순서 — 회귀 0 | `save → clipRect → translate → restore` 순서 검증 |
 *
 * # 격리 / 검증 전략
 *
 * - 실제 [PdfRenderingStackFactory] 사용 (DPI = 72f) — Planning §3.1.2 의 `actualDPI`
 *   재사용 검증.
 * - `mockk<Canvas>(relaxed = true)` 로 호출 인자를 캡처 (Robolectric 의 실 Canvas 는 호출
 *   기록을 노출하지 않음).
 * - [PageInfo] 는 직접 빌드 (LayoutEngine 의존 없이 인자 검증에 집중).
 *
 * # Robolectric 환경
 *
 * - `RobolectricTestRunner` + `@Config(sdk = [33])` — DevContainer 환경 기준
 * - 실제 [FontResolver] 사용 (assets 공유)
 *
 * @see RenderingPipeline.renderPage
 * @see com.starpiece.docunote.presentation.export.PdfExporterImpl
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class RenderingPipelineTest : BaseTest() {

    private lateinit var fontResolver: FontResolver
    private lateinit var factory: PdfRenderingStackFactory
    private lateinit var pipeline: RenderingPipeline
    private lateinit var document: Document

    /** 도메인 Logger 의 no-op 구현 (테스트 격리용) */
    private val noopLogger = object : Logger {
        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {}
    }

    /** A4 (EMU) — PageSettings 기본값 */
    private val pageWidthEmu = 7_560_000
    private val pageHeightEmu = 10_692_000

    /** A4 PDF point 기준 (DPI=72f) */
    private val pageWidthPt = 595 // 7_560_000 EMU / 12_700 = 595.275... → 595 (Int 변환은 PdfFormat 정책)
    private val pageHeightPt = 841 // 10_692_000 EMU / 12_700 = 841.889... → 841

    /**
     * RenderingPipeline.actualDPI 가 사용하는 DPI 값 (PDF 경로, DOCUNOTE-99 Stage 8 좌표 버그 fix 후).
     *
     * `PositionCalculatorImpl.getDPI() = screenDensity × 160f`.
     * PdfRenderingStackFactory 가 SSoT (`targetDPI = PDF_DPI = 72f`) 에서
     * `screenDensity = virtualScreenDensity = targetDPI / DEFAULT_DENSITY_DPI = 0.45f`
     * 를 derive 하여 PositionCalculator 에 주입하므로,
     * `actualDPI = 0.45 × 160 = 72f`.
     *
     * 본 값이 PaintPool DPI (72f) 와 일치 — DPI SSoT 회복 (Stage 8 fix 핵심 효과).
     *
     * RP-PAGE-1~4 의 모든 expected 가 본 상수에서 자동 파생되므로, 본 값 변경은
     * `emuToPixel(emu, 72f) = emuToPoint(emu)` 자연 정합으로 PDF 페이지 크기 595×841 과
     * 1:1 일치합니다 (Stage 8 fix 정확성 검증으로 전환).
     */
    private val expectedActualDpi = 72f

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fontResolver = FontResolver(context.assets)
        factory = PdfRenderingStackFactory(
            context = context,
            logger = noopLogger,
            fontResolver = fontResolver,
        )
        document = buildDocumentWithParagraphs(listOf("Page 1 content", "Page 2 content"))

        // 실제 PdfRenderingStack 생성 — DPI = 72f
        val stack = factory.create(
            document = document,
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
        )
        stack.layoutEngine.calculateLayout(document)
        pipeline = stack.pipeline
    }

    /**
     * RP-PAGE-1: 첫 페이지 (`pageIndex=0`, `pageOffsetY=0`) 렌더링 시
     * `canvas.translate(0, -0)` + `canvas.clipRect(0, 0, pageWidthPx, pageHeightPx)` 호출 검증.
     *
     * # 검증
     *
     * - DPI=72f → emuToPixel 결과 = point 단위
     * - pageOffsetY=0 이므로 translate y 인자 ≈ 0f (IEEE 754 -0.0 도 허용)
     *
     * # 매처 단순화 (IEEE 754 부호 회피)
     *
     * `eq(0f)` 는 `-0f` (Float negative zero) 를 매칭하지 못한다 (mockk 의 `Objects.equals` 정책).
     * 본 테스트는 페이지 1 의 translate 가 호출 됐다는 것만 검증하고, 정확한 인자 값 검증은
     * RP-PAGE-2 의 비교 검증으로 위임한다.
     */
    @Test
    fun rpPage1_firstPage_translatesToZero() {
        val mockCanvas = mockk<Canvas>(relaxed = true)
        val pageInfo = buildPageInfo(pageNumber = 1, pageOffsetY = 0)
        val getParagraphBounds: (Paragraph) -> RectEMU = { _ -> RectEMU(0, 0, 0, 0) }

        // 인자 캡처용 slot — Float negative zero 안전 비교
        val translateYSlot = mutableListOf<Float>()
        every { mockCanvas.translate(any(), capture(translateYSlot)) } returns Unit

        pipeline.renderPage(
            canvas = mockCanvas,
            document = document,
            pageIndex = 0,
            pageInfo = pageInfo,
            getParagraphBounds = getParagraphBounds,
        )

        // 첫 페이지의 첫 translate 호출 — pageOffsetYPx = 0 이므로 |y| ≈ 0
        // (renderDocumentOnly 내부에서 selection / paragraph 등 다른 translate 가 추가로 호출될 수 있음 →
        //  첫 호출만 검증)
        assertThat(translateYSlot).isNotEmpty()
        // -0f 와 0f 모두 abs() == 0 이므로 IEEE 754 부호 회피
        assertThat(kotlin.math.abs(translateYSlot.first())).isEqualTo(0f)

        // clipRect(0, 0, pageWidthPx, pageHeightPx) — DPI=72 이므로 pixel == point
        val expectedWidthPx = CoordinateSystem.emuToPixel(pageWidthEmu, expectedActualDpi)
        val expectedHeightPx = CoordinateSystem.emuToPixel(pageHeightEmu, expectedActualDpi)
        verify { mockCanvas.clipRect(0f, 0f, expectedWidthPx, expectedHeightPx) }
    }

    /**
     * RP-PAGE-2: 두 번째 페이지 (`pageIndex=1`, `pageOffsetY > 0`) 렌더링 시
     * `canvas.translate(0, -pageOffsetYPx)` 호출 — 첫 페이지와 인자 다름.
     *
     * # 검증 (DOCUNOTE-99 회귀 핵심)
     *
     * - 동일한 mock canvas 에 두 페이지 연속 렌더 → 첫 호출 (renderPage 의 translate) 의 인자가
     *   페이지마다 다름
     * - Stage 2~6 의 버그 (모든 PDF page 가 첫 페이지와 동일) 가 재발하면 두 페이지 모두
     *   첫 호출 인자가 |y|≈0 으로 동일해지므로 본 테스트가 즉시 실패한다.
     *
     * # 검증 전략
     *
     * - `every { mockCanvas.translate(any(), capture(slot)) } returns Unit` 으로 모든 호출 캡처
     * - 첫 호출 (renderPage 의 translate) 만 페이지별로 비교
     * - renderDocumentOnly 내부의 다른 translate 호출은 무시 (페이지마다 동일하게 호출되므로 회귀 무관)
     */
    @Test
    fun rpPage2_secondPage_translatesByPageOffset() {
        val mockCanvas = mockk<Canvas>(relaxed = true)
        val firstPageInfo = buildPageInfo(pageNumber = 1, pageOffsetY = 0)
        val secondPageInfo = buildPageInfo(pageNumber = 2, pageOffsetY = pageHeightEmu)
        val getParagraphBounds: (Paragraph) -> RectEMU = { _ -> RectEMU(0, 0, 0, 0) }

        // 첫 페이지 렌더 → 첫 translate y 인자 캡처
        val firstTranslateY = captureFirstTranslateY(mockCanvas) {
            pipeline.renderPage(
                canvas = mockCanvas,
                document = document,
                pageIndex = 0,
                pageInfo = firstPageInfo,
                getParagraphBounds = getParagraphBounds,
            )
        }

        // 두 번째 페이지 렌더 → 첫 translate y 인자 캡처
        val secondTranslateY = captureFirstTranslateY(mockCanvas) {
            pipeline.renderPage(
                canvas = mockCanvas,
                document = document,
                pageIndex = 1,
                pageInfo = secondPageInfo,
                getParagraphBounds = getParagraphBounds,
            )
        }

        // 첫 페이지: |y| ≈ 0 (pageOffsetY=0)
        assertThat(kotlin.math.abs(firstTranslateY)).isEqualTo(0f)
        // 두 번째 페이지: y < 0 (pageOffsetY > 0 → translate(0, -pageOffsetYPx) 음수)
        assertThat(secondTranslateY).isLessThan(0f)
        // 두 페이지의 translate 인자가 다름 — DOCUNOTE-99 회귀 핵심
        assertThat(firstTranslateY).isNotEqualTo(secondTranslateY)

        // 정확한 expected 값 비교
        val expectedSecondPageOffsetPx = CoordinateSystem.emuToPixel(pageHeightEmu, expectedActualDpi)
        // 두 번째 페이지 첫 translate y = -expectedSecondPageOffsetPx (오차 1px 이내)
        assertThat(kotlin.math.abs(secondTranslateY - (-expectedSecondPageOffsetPx))).isLessThan(1f)
    }

    /**
     * RP-PAGE-3: clipRect 인자 정확성 (D2, R5 — 페이지 경계 안전망).
     *
     * # 검증
     *
     * - `clipRect(0f, 0f, pageWidthPx, pageHeightPx)` — 캔버스 좌표계 기준 (translate 전)
     * - 손글씨 / 도형이 페이지 경계를 가로지를 때 다음 PDF page 누출 방지
     *
     * # 매처 전략 (-0.0f IEEE 754 회피)
     *
     * 모든 clipRect 호출 인자를 캡처 후 첫 호출의 인자를 검증.
     */
    @Test
    fun rpPage3_clipRectAppliedWithPageDimensions() {
        val mockCanvas = mockk<Canvas>(relaxed = true)
        val pageInfo = buildPageInfo(pageNumber = 2, pageOffsetY = pageHeightEmu)
        val getParagraphBounds: (Paragraph) -> RectEMU = { _ -> RectEMU(0, 0, 0, 0) }

        // clipRect 인자 캡처
        val leftSlot = mutableListOf<Float>()
        val topSlot = mutableListOf<Float>()
        val rightSlot = mutableListOf<Float>()
        val bottomSlot = mutableListOf<Float>()
        every {
            mockCanvas.clipRect(
                capture(leftSlot),
                capture(topSlot),
                capture(rightSlot),
                capture(bottomSlot),
            )
        } returns true

        pipeline.renderPage(
            canvas = mockCanvas,
            document = document,
            pageIndex = 1,
            pageInfo = pageInfo,
            getParagraphBounds = getParagraphBounds,
        )

        val expectedWidthPx = CoordinateSystem.emuToPixel(pageWidthEmu, expectedActualDpi)
        val expectedHeightPx = CoordinateSystem.emuToPixel(pageHeightEmu, expectedActualDpi)

        // 첫 clipRect 호출 (renderPage 가 호출) 의 인자 검증 — pageOffsetYPx 와 무관하게 (0,0..pageW,pageH)
        assertThat(leftSlot).isNotEmpty()
        assertThat(kotlin.math.abs(leftSlot.first())).isEqualTo(0f)
        assertThat(kotlin.math.abs(topSlot.first())).isEqualTo(0f)
        assertThat(rightSlot.first()).isEqualTo(expectedWidthPx)
        assertThat(bottomSlot.first()).isEqualTo(expectedHeightPx)
    }

    /**
     * RP-PAGE-4: save / clipRect / translate / restore 순서 검증 — 회귀 0.
     *
     * # 검증 (Planning §3.1.2 코드 골격)
     *
     * `canvas.save()` → `canvas.clipRect(...)` → `canvas.translate(...)` → ...
     * → `canvas.restore()` 순서가 정확.
     *
     * `clipRect` 가 `translate` 이전에 호출되어야 캔버스 좌표계 기준 영역으로 클리핑된다.
     */
    @Test
    fun rpPage4_saveClipTranslateRestoreOrder() {
        val mockCanvas = mockk<Canvas>(relaxed = true)
        val pageInfo = buildPageInfo(pageNumber = 1, pageOffsetY = 0)
        val getParagraphBounds: (Paragraph) -> RectEMU = { _ -> RectEMU(0, 0, 0, 0) }

        pipeline.renderPage(
            canvas = mockCanvas,
            document = document,
            pageIndex = 0,
            pageInfo = pageInfo,
            getParagraphBounds = getParagraphBounds,
        )

        // save → clipRect → translate → restore 순서 (renderDocumentOnly 내부의 save/restore 는 별개로 호출됨)
        verifyOrder {
            mockCanvas.save()
            mockCanvas.clipRect(any<Float>(), any<Float>(), any<Float>(), any<Float>())
            mockCanvas.translate(any(), any())
            mockCanvas.restore()
        }
    }

    // ========== Helper Functions ==========

    /**
     * [Canvas.translate] 의 첫 번째 호출의 y 인자 캡처.
     *
     * # 의도
     *
     * `renderPage` 가 호출하는 첫 translate 가 가장 외곽의 페이지 좌표 변환이다 — 이 호출의
     * y 인자만 검증하여 IEEE 754 negative zero (`-0.0f`) 와 mockk `eq(0f)` 매처 부작용을 회피한다.
     *
     * # 사용
     *
     * ```kotlin
     * val firstY = captureFirstTranslateY(mockCanvas) {
     *     pipeline.renderPage(...)
     * }
     * assertThat(firstY).isEqualTo(...)
     * ```
     */
    private fun captureFirstTranslateY(canvas: Canvas, block: () -> Unit): Float {
        val ySlot = mutableListOf<Float>()
        every { canvas.translate(any(), capture(ySlot)) } returns Unit
        block()
        check(ySlot.isNotEmpty()) { "Canvas.translate 가 한 번도 호출되지 않았습니다" }
        val first = ySlot.first()
        ySlot.clear()
        return first
    }

    /**
     * [PageInfo] 빌드 — A4 기본값 사용.
     */
    private fun buildPageInfo(pageNumber: Int, pageOffsetY: Int): PageInfo {
        // contentStartY / contentEndY 는 init 검증 통과를 위해 합리적 값 부여
        val marginEmu = 914_400 // 1 inch
        return PageInfo(
            pageNumber = pageNumber,
            pageOffsetY = pageOffsetY,
            pageHeight = pageHeightEmu,
            contentStartY = pageOffsetY + marginEmu,
            contentEndY = pageOffsetY + pageHeightEmu - marginEmu,
            paragraphs = emptyList(),
        )
    }

    /**
     * 텍스트 단락들을 가진 [Document] 빌드.
     */
    private fun buildDocumentWithParagraphs(texts: List<String>): Document {
        val format = SimpleTextFormat().toTextFormat()
        val document = Document()
        val section = Section()
        texts.forEach { text ->
            val paragraph = Paragraph()
            paragraph.addElement(Run(text = text, format = format))
            section.addParagraph(paragraph)
        }
        document.addSection(section)
        return document
    }
}
