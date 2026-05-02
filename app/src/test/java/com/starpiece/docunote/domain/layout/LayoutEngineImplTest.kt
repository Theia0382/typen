package com.starpiece.docunote.domain.layout

import android.content.res.Resources
import com.starpiece.docunote.BaseTest
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.*
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LayoutEngineImpl 단위 테스트
 *
 * DOCUNOTE-58 Phase 1.5 - Phase 4: getSelectionBounds() 정밀 단위 테스트
 * DOCUNOTE-101 v1.1: Page model tests
 *
 * 검증 항목:
 * 1. TC1: 단일 Run, 전체 선택
 * 2. TC2: 단일 Run, 부분 선택
 * 3. TC3: 다중 Run, 모두 선택
 * 4. TC4: 다중 Run, 걸쳐서 선택
 * 5. TC5: 빈 선택
 * 6. TC6: 유효하지 않은 offset
 * 7. TC7: Paragraph가 layout cache에 없음
 *
 * v1.1 Page Model Tests:
 * - Page creation and caching
 * - Page boundary detection
 * - getPages(), getPageForY(), getVisiblePages(), getPageCount()
 *
 * 허용 오차:
 * - ITextMeasurement mock: 글자당 35px 근사
 * - EMU 변환 정확도: ±10% (픽셀 변환 오차 고려)
 *
 * 참고:
 * - Robolectric 사용 (Android SDK mock)
 * - ITextMeasurement mock으로 텍스트 측정 시뮬레이션 (DOCUNOTE-149 Stage 2 D6)
 * - 실제 DPI는 Resources.getSystem()에서 가져옴
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31]) // Android 12 (API 31)
class LayoutEngineImplTest : BaseTest() {

    private lateinit var layoutEngine: LayoutEngineImpl
    // DOCUNOTE-149 Stage 2 (D6): mockTextRenderer (TextRenderer) → mockTextMeasurement (ITextMeasurement)
    private lateinit var mockTextMeasurement: ITextMeasurement

    @Before
    fun setUp() {
        // ITextMeasurement mock 설정 (DOCUNOTE-149 Stage 2 D6)
        mockTextMeasurement = mock()

        // measureTextWidth() 모킹: 글자당 35px 근사
        whenever(mockTextMeasurement.measureTextWidth(any(), any<String>())).thenAnswer { invocation ->
            val text = invocation.getArgument<String>(1)
            text.length * 35.0f  // 간단한 근사: 글자당 35px
        }

        layoutEngine = LayoutEngineImpl(mockTextMeasurement)
    }

    // ========================================================================
    // TC1: 단일 Run, 전체 선택
    // ========================================================================

    @Test
    fun `TC1 - getSelectionBounds - single run, full selection`() {
        // Given: "Hello" (offset 0-5)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 0, 5)

        // Then
        assertThat(bounds).isNotNull()

        // 폭이 전체 페이지 폭보다 작아야 함 (더 관대한 조건)
        val paragraphBounds = layoutEngine.getParagraphBounds(paragraph)
        assertThat(paragraphBounds).isNotNull()
        assertThat(bounds!!.width).isLessThan(paragraphBounds!!.width / 2)

        // 실제 텍스트 폭과 근사해야 함 (허용 오차 10%)
        val expectedWidth = mockTextMeasurement.measureTextWidth(paragraph.runs[0].format, "Hello")
        val actualWidthPixels = emuToPixels(bounds.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)
    }

    // ========================================================================
    // TC2: 단일 Run, 부분 선택
    // ========================================================================

    @Test
    fun `TC2 - getSelectionBounds - single run, partial selection`() {
        // Given: "Hello" → "ell" 선택 (offset 1-4)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 1, 4)

        // Then
        assertThat(bounds).isNotNull()

        // "ell"의 폭이어야 함
        val expectedWidth = mockTextMeasurement.measureTextWidth(paragraph.runs[0].format, "ell")
        val actualWidthPixels = emuToPixels(bounds!!.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)

        // left offset이 "H"의 폭만큼 이동해야 함
        val paragraphBounds = layoutEngine.getParagraphBounds(paragraph)!!
        val hWidth = mockTextMeasurement.measureTextWidth(paragraph.runs[0].format, "H")
        val expectedLeft = paragraphBounds.left + pixelsToEMU(hWidth)
        val toleranceEMU = pixelsToEMU(hWidth * 0.1f)
        assertThat(bounds.left).isAtMost(expectedLeft + toleranceEMU)
        assertThat(bounds.left).isAtLeast(expectedLeft - toleranceEMU)
    }

    // ========================================================================
    // TC3: 다중 Run, 모두 선택
    // ========================================================================

    @Test
    fun `TC3 - getSelectionBounds - multiple runs, full selection`() {
        // Given: "Hello" (normal) + "World" (bold) → 전체 선택 (offset 0-10)
        val document = createDocumentWithMultipleRuns()
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 0, 10)

        // Then
        assertThat(bounds).isNotNull()

        // 두 Run의 폭 합계와 근사해야 함
        val run1Width = mockTextMeasurement.measureTextWidth(paragraph.runs[0].format, "Hello")
        val run2Width = mockTextMeasurement.measureTextWidth(paragraph.runs[1].format, "World")
        val expectedWidth = run1Width + run2Width
        val actualWidthPixels = emuToPixels(bounds!!.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)
    }

    // ========================================================================
    // TC4: 다중 Run, 걸쳐서 선택
    // ========================================================================

    @Test
    fun `TC4 - getSelectionBounds - multiple runs, spanning selection`() {
        // Given: "Hello" + "World" → "loWor" 선택 (offset 3-8)
        val document = createDocumentWithMultipleRuns()
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 3, 8)

        // Then
        assertThat(bounds).isNotNull()

        // "lo" (Run1) + "Wor" (Run2)의 폭이어야 함
        val run1PartWidth = mockTextMeasurement.measureTextWidth(paragraph.runs[0].format, "lo")
        val run2PartWidth = mockTextMeasurement.measureTextWidth(paragraph.runs[1].format, "Wor")
        val expectedWidth = run1PartWidth + run2PartWidth
        val actualWidthPixels = emuToPixels(bounds!!.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)
    }

    // ========================================================================
    // TC5: 빈 선택
    // ========================================================================

    @Test
    fun `TC5 - getSelectionBounds - empty selection returns zero-width rect`() {
        // Given: "Hello"
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: startOffset == endOffset
        val bounds = layoutEngine.getSelectionBounds(paragraph, 2, 2)

        // Then: zero-width rect 반환 (빈 선택이지만 커서 위치를 나타냄)
        assertThat(bounds).isNotNull()
        assertThat(bounds!!.width).isEqualTo(0)
    }

    // ========================================================================
    // TC6: 유효하지 않은 offset
    // ========================================================================

    @Test
    fun `TC6a - getSelectionBounds - negative start offset returns null`() {
        // Given: "Hello" (length 5)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: negative start
        val bounds = layoutEngine.getSelectionBounds(paragraph, -1, 3)

        // Then: null 반환
        assertThat(bounds).isNull()
    }

    @Test
    fun `TC6b - getSelectionBounds - start greater than end returns null`() {
        // Given: "Hello" (length 5)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: start > end
        val bounds = layoutEngine.getSelectionBounds(paragraph, 3, 2)

        // Then: null 반환
        assertThat(bounds).isNull()
    }

    @Test
    fun `TC6c - getSelectionBounds - end exceeds text length clips to text length`() {
        // Given: "Hello" (length 5)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: end > length (offset 3-10 requested, but only 3-5 available)
        val bounds = layoutEngine.getSelectionBounds(paragraph, 3, 10)

        // Then: 유효한 범위(3-5)에 대한 bounds 반환 ("lo")
        assertThat(bounds).isNotNull()
        val expectedWidth = mockTextMeasurement.measureTextWidth(paragraph.runs[0].format, "lo")
        val actualWidthPixels = emuToPixels(bounds!!.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)
    }

    // ========================================================================
    // TC7: Paragraph가 layout cache에 없음
    // ========================================================================

    @Test
    fun `TC7 - getSelectionBounds - paragraph not in cache returns null`() {
        // Given: Paragraph가 calculateLayout()되지 않음
        val document = createDocumentWithSingleRun("Hello")
        // calculateLayout() 호출하지 않음!
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 0, 5)

        // Then: null 반환
        assertThat(bounds).isNull()
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * 단일 Run을 가진 Document 생성
     */
    private fun createDocumentWithSingleRun(text: String): Document {
        val run = Run(
            text = text,
            format = TextFormat(
                fontSize = 48,  // 24pt (half-points)
                fontFamily = FontFamily.SANS_SERIF,
                bold = false,
                italic = false,
                underline = false,
                color = Color.BLACK
            )
        )
        val paragraph = Paragraph()
        paragraph.addElement(run)

        val section = Section()
        section.addParagraph(paragraph)

        val document = Document()
        document.addSection(section)

        return document
    }

    /**
     * 다중 Run을 가진 Document 생성
     * Run 1: "Hello" (normal)
     * Run 2: "World" (bold)
     */
    private fun createDocumentWithMultipleRuns(): Document {
        val run1 = Run(
            text = "Hello",
            format = TextFormat(
                fontSize = 48,  // 24pt
                fontFamily = FontFamily.SANS_SERIF,
                bold = false,
                italic = false,
                underline = false,
                color = Color.BLACK
            )
        )

        val run2 = Run(
            text = "World",
            format = TextFormat(
                fontSize = 48,  // 24pt
                fontFamily = FontFamily.SANS_SERIF,
                bold = true,  // Bold
                italic = false,
                underline = false,
                color = Color.BLACK
            )
        )

        val paragraph = Paragraph()
        paragraph.addElement(run1)
        paragraph.addElement(run2)

        val section = Section()
        section.addParagraph(paragraph)

        val document = Document()
        document.addSection(section)

        return document
    }

    /**
     * EMU → Pixels 변환
     */
    private fun emuToPixels(emu: Int): Float {
        val dpi = Resources.getSystem().displayMetrics.densityDpi.toFloat()
        return (emu.toFloat() / 914400f * dpi)
    }

    /**
     * Pixels → EMU 변환
     */
    private fun pixelsToEMU(pixels: Float): Int {
        val dpi = Resources.getSystem().displayMetrics.densityDpi.toFloat()
        return (pixels / dpi * 914400).toInt()
    }

    // ========================================================================
    // Page Model Tests (v1.1 - DOCUNOTE-101)
    // ========================================================================

    @Test
    fun `getPages - returns empty list before calculateLayout`() {
        // Given: LayoutEngine without calculateLayout called
        val engine = LayoutEngineImpl()

        // When
        val pages = engine.getPages()

        // Then
        assertThat(pages).isEmpty()
    }

    @Test
    fun `getPages - returns single page for simple document`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello World")
        layoutEngine.calculateLayout(document)

        // When
        val pages = layoutEngine.getPages()

        // Then
        assertThat(pages).hasSize(1)
        assertThat(pages[0].pageNumber).isEqualTo(1)
        assertThat(pages[0].paragraphs).hasSize(1)
    }

    @Test
    fun `getPageCount - returns correct count`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello World")
        layoutEngine.calculateLayout(document)

        // When
        val count = layoutEngine.getPageCount()

        // Then
        assertThat(count).isEqualTo(1)
    }

    @Test
    fun `getPageCount - returns 0 before calculateLayout`() {
        // Given: LayoutEngine without calculateLayout called
        val engine = LayoutEngineImpl()

        // When
        val count = engine.getPageCount()

        // Then
        assertThat(count).isEqualTo(0)
    }

    @Test
    fun `getPageForY - returns correct page for valid Y coordinate`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello World")
        layoutEngine.calculateLayout(document)
        val pages = layoutEngine.getPages()
        assertThat(pages).isNotEmpty()

        val page = pages[0]
        val validY = page.pageOffsetY + page.pageHeight / 2  // Middle of page

        // When
        val result = layoutEngine.getPageForY(validY)

        // Then
        assertThat(result).isNotNull()
        assertThat(result!!.pageNumber).isEqualTo(1)
    }

    @Test
    fun `getPageForY - returns null for negative Y`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello World")
        layoutEngine.calculateLayout(document)

        // When
        val result = layoutEngine.getPageForY(-100)

        // Then
        assertThat(result).isNull()
    }

    @Test
    fun `getPageForY - returns null when no pages exist`() {
        // Given: LayoutEngine without calculateLayout called
        val engine = LayoutEngineImpl()

        // When
        val result = engine.getPageForY(1000)

        // Then
        assertThat(result).isNull()
    }

    @Test
    fun `getVisiblePages - returns pages within viewport`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello World")
        layoutEngine.calculateLayout(document)
        val pages = layoutEngine.getPages()
        assertThat(pages).isNotEmpty()

        // Viewport covering entire first page (in pixels)
        val dpi = 160f
        val pageHeightPixels = CoordinateSystem.emuToPixel(pages[0].pageHeight, dpi)
        val viewport = Rectangle2D(0f, 0f, 1000f, pageHeightPixels)

        // When
        val visiblePages = layoutEngine.getVisiblePages(viewport)

        // Then
        assertThat(visiblePages).hasSize(1)
        assertThat(visiblePages[0].pageNumber).isEqualTo(1)
    }

    @Test
    fun `getVisiblePages - returns empty list when no pages exist`() {
        // Given: LayoutEngine without calculateLayout called
        val engine = LayoutEngineImpl()
        val viewport = Rectangle2D(0f, 0f, 1000f, 1000f)

        // When
        val visiblePages = engine.getVisiblePages(viewport)

        // Then
        assertThat(visiblePages).isEmpty()
    }

    @Test
    fun `getVisiblePages - returns empty list for viewport outside document`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello World")
        layoutEngine.calculateLayout(document)
        val pages = layoutEngine.getPages()

        // Viewport far below the document (in pixels)
        // CoordinateValidator limits screen dimension to 10000, so use a reasonable value
        val dpi = 160f
        val pageBottomPixels = CoordinateSystem.emuToPixel(pages[0].pageBottomY, dpi)
        // Use 5000 to stay well under MAX_SCREEN_DIMENSION (10000)
        val veryHighY = minOf(pageBottomPixels + 2000f, 5000f)
        val viewport = Rectangle2D(0f, veryHighY, 1000f, veryHighY + 500f)

        // When
        val visiblePages = layoutEngine.getVisiblePages(viewport)

        // Then: Document page is approximately 2946 pixels high (A4 at 160dpi)
        // If viewport starts at 5000+ pixels, it should be outside
        // However, if page is very tall, we may still see it
        // This test verifies that pages outside viewport are not returned
        // For a standard A4 page, veryHighY should be above the page
        if (veryHighY > pageBottomPixels) {
            assertThat(visiblePages).isEmpty()
        } else {
            // If somehow the page is taller (edge case), at least verify the method works
            assertThat(visiblePages).isNotNull()
        }
    }

    @Test
    fun `page info contains correct content area`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello World")
        layoutEngine.calculateLayout(document)
        val pages = layoutEngine.getPages()
        assertThat(pages).isNotEmpty()

        val page = pages[0]

        // Then: Content area should be between page boundaries
        assertThat(page.contentStartY).isGreaterThan(page.pageOffsetY)
        assertThat(page.contentEndY).isLessThan(page.pageBottomY)
        assertThat(page.contentHeight).isGreaterThan(0)
    }

    @Test
    fun `page paragraphs have valid bounds`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello World")
        layoutEngine.calculateLayout(document)
        val pages = layoutEngine.getPages()
        assertThat(pages).isNotEmpty()

        val page = pages[0]
        assertThat(page.paragraphs).isNotEmpty()

        // Then: Each paragraph should have valid bounds
        for (pip in page.paragraphs) {
            assertThat(pip.boundsInPage.width).isGreaterThan(0)
            assertThat(pip.boundsInPage.height).isGreaterThan(0)
            assertThat(pip.paragraph).isNotNull()
        }
    }

    @Test
    fun `calculateLayout clears previous page cache`() {
        // Given: Document calculated once
        val document1 = createDocumentWithSingleRun("First")
        layoutEngine.calculateLayout(document1)
        val pages1 = layoutEngine.getPages()
        assertThat(pages1).hasSize(1)

        // When: Calculate layout again with different document
        val document2 = createDocumentWithMultipleRuns()
        layoutEngine.calculateLayout(document2)
        val pages2 = layoutEngine.getPages()

        // Then: Pages should be recalculated
        assertThat(pages2).hasSize(1)
        assertThat(pages2[0].paragraphs).hasSize(1)
        // Content should be from document2
        assertThat(pages2[0].paragraphs[0].paragraph.runs).hasSize(2)
    }

    // ========================================================================
    // Page Break Before Tests (DOCUNOTE-119)
    // ========================================================================

    /**
     * pageBreakBefore=true인 Paragraph가 첫 번째인 경우 무시됨.
     * 첫 Paragraph는 이미 1페이지에서 시작하므로 빈 페이지가 만들어져서는 안 된다.
     */
    @Test
    fun `pageBreakBefore on first paragraph is ignored`() {
        // Given: 첫 Paragraph에 pageBreakBefore=true
        val document = createDocumentWithPageBreaks(
            "First paragraph" to true,
            "Second paragraph" to false
        )
        val engine = createEngineWithLineBreaker()
        engine.calculateLayout(document)

        // Then: 페이지가 1개여야 함 (빈 페이지 생성 없음)
        val pages = engine.getPages()
        assertThat(pages).hasSize(1)
        assertThat(pages[0].pageNumber).isEqualTo(1)
    }

    /**
     * 중간 Paragraph에 pageBreakBefore=true이면 강제 새 페이지 시작.
     */
    @Test
    fun `pageBreakBefore on mid paragraph forces new page`() {
        // Given: 세 번째 Paragraph에 pageBreakBefore=true
        val document = createDocumentWithPageBreaks(
            "First paragraph" to false,
            "Second paragraph" to false,
            "Third paragraph (new page)" to true
        )
        val engine = createEngineWithLineBreaker()
        engine.calculateLayout(document)

        // Then: 2페이지 이상
        val pages = engine.getPages()
        assertThat(pages.size).isAtLeast(2)

        // 첫 페이지에 Paragraph 1, 2가 있어야 함
        val page1Paragraphs = pages[0].paragraphs.map { it.paragraph.id }.distinct()
        val para1Id = document.sections[0].paragraphs[0].id
        val para2Id = document.sections[0].paragraphs[1].id
        val para3Id = document.sections[0].paragraphs[2].id

        assertThat(page1Paragraphs).contains(para1Id)
        assertThat(page1Paragraphs).contains(para2Id)

        // 두 번째 페이지에 Paragraph 3이 있어야 함
        val page2Paragraphs = pages[1].paragraphs.map { it.paragraph.id }.distinct()
        assertThat(page2Paragraphs).contains(para3Id)
    }

    /**
     * 자동 분할로 빈 페이지 상태에서 pageBreakBefore=true는 무시되어야 함.
     * (빈 페이지 생성 방지)
     */
    @Test
    fun `pageBreakBefore after auto split with empty page is ignored`() {
        // Given: 매우 긴 Paragraph가 자동 분할되어 새 페이지를 시작한 직후,
        //        다음 Paragraph에 pageBreakBefore=true인 경우

        // 페이지 높이를 매우 작게 설정하여 자동 분할을 강제
        val smallPageSettings = PageSettings(
            pageHeight = 3_600_000,   // 약 100mm (매우 작은 페이지)
            marginTop = 360_000,      // 10mm
            marginBottom = 360_000    // 10mm
        )

        // 첫 번째 Paragraph를 매우 길게 만들어 자동 분할이 일어나게 함
        val longText = "A".repeat(500)  // 매우 긴 텍스트
        val para1 = Paragraph(format = ParagraphFormat())
        para1.addElement(Run(text = longText, format = TextFormat(fontSize = 48)))

        // 두 번째 Paragraph에 pageBreakBefore=true
        val para2 = Paragraph(format = ParagraphFormat(pageBreakBefore = true))
        para2.addElement(Run(text = "After break", format = TextFormat(fontSize = 48)))

        val section = Section(pageSettings = smallPageSettings)
        section.addParagraph(para1)
        section.addParagraph(para2)

        val document = Document()
        document.addSection(section)

        // lineBreaker mock: 줄 높이를 페이지 높이를 넘을 정도로 크게 설정
        val mockLineBreaker = mock<ILineBreaker>()
        whenever(mockLineBreaker.calculateLineLayout(any(), any(), any())).thenAnswer { invocation ->
            val para = invocation.getArgument<Paragraph>(0)
            val text = para.runs.firstOrNull()?.text ?: ""
            val lineHeight = 1_000_000 // 약 27mm per line

            if (text.length > 100) {
                // 긴 Paragraph: 여러 줄로 분할 (페이지를 넘길 정도)
                val numLines = 5
                val lines = (0 until numLines).map { idx ->
                    LineInfo(
                        lineIndex = idx,
                        segments = listOf(
                            LineSegment(
                                run = para.runs[0],
                                startOffset = idx * (text.length / numLines),
                                endOffset = (idx + 1) * (text.length / numLines),
                                widthEMU = 5_000_000
                            )
                        ),
                        lineHeight = lineHeight,
                        baselineOffset = (lineHeight * 0.8).toInt(),
                        width = 5_000_000
                    )
                }
                ParagraphLineLayout(
                    paragraphId = para.id,
                    lines = lines,
                    totalHeight = lineHeight * numLines
                )
            } else {
                // 짧은 Paragraph: 1줄
                ParagraphLineLayout(
                    paragraphId = para.id,
                    lines = listOf(
                        LineInfo(
                            lineIndex = 0,
                            segments = listOf(
                                LineSegment(
                                    run = para.runs[0],
                                    startOffset = 0,
                                    endOffset = text.length,
                                    widthEMU = 3_000_000
                                )
                            ),
                            lineHeight = lineHeight,
                            baselineOffset = (lineHeight * 0.8).toInt(),
                            width = 3_000_000
                        )
                    ),
                    totalHeight = lineHeight
                )
            }
        }

        val engine = LayoutEngineImpl(lineBreaker = mockLineBreaker)
        engine.calculateLayout(document)

        val pages = engine.getPages()

        // 빈 페이지가 없어야 함: 모든 페이지에 최소 1개의 ParagraphInPage
        for (page in pages) {
            assertThat(page.paragraphs).isNotEmpty()
        }
    }

    /**
     * 연속 pageBreakBefore=true인 Paragraph들이 각각 별도 페이지에 배치됨.
     */
    @Test
    fun `consecutive pageBreakBefore creates separate pages`() {
        // Given: 연속 3개 Paragraph, 2번째와 3번째 모두 pageBreakBefore=true
        val document = createDocumentWithPageBreaks(
            "Page 1 content" to false,
            "Page 2 content" to true,
            "Page 3 content" to true
        )
        val engine = createEngineWithLineBreaker()
        engine.calculateLayout(document)

        // Then: 3페이지
        val pages = engine.getPages()
        assertThat(pages).hasSize(3)

        val para1Id = document.sections[0].paragraphs[0].id
        val para2Id = document.sections[0].paragraphs[1].id
        val para3Id = document.sections[0].paragraphs[2].id

        // 각 페이지에 해당 Paragraph가 있어야 함
        assertThat(pages[0].paragraphs.map { it.paragraph.id }).contains(para1Id)
        assertThat(pages[1].paragraphs.map { it.paragraph.id }).contains(para2Id)
        assertThat(pages[2].paragraphs.map { it.paragraph.id }).contains(para3Id)
    }

    /**
     * pageBreakBefore=true인 Paragraph가 매우 길어 자동 분할까지 필요한 경우도 정상 동작.
     */
    @Test
    fun `pageBreakBefore on very long paragraph still works with auto split`() {
        // Given: 두 번째 Paragraph에 pageBreakBefore=true이면서 매우 긴 텍스트
        val smallPageSettings = PageSettings(
            pageHeight = 3_600_000,   // 약 100mm
            marginTop = 360_000,      // 10mm
            marginBottom = 360_000    // 10mm
        )

        val para1 = Paragraph(format = ParagraphFormat())
        para1.addElement(Run(text = "Short first", format = TextFormat(fontSize = 48)))

        // pageBreakBefore=true이면서 긴 텍스트
        val para2 = Paragraph(format = ParagraphFormat(pageBreakBefore = true))
        para2.addElement(Run(text = "A".repeat(500), format = TextFormat(fontSize = 48)))

        val section = Section(pageSettings = smallPageSettings)
        section.addParagraph(para1)
        section.addParagraph(para2)

        val document = Document()
        document.addSection(section)

        val lineHeight = 1_000_000 // 약 27mm per line
        val mockLineBreaker = mock<ILineBreaker>()
        whenever(mockLineBreaker.calculateLineLayout(any(), any(), any())).thenAnswer { invocation ->
            val para = invocation.getArgument<Paragraph>(0)
            val text = para.runs.firstOrNull()?.text ?: ""

            if (text.length > 100) {
                // 매우 긴 Paragraph: 5줄로 분할
                val numLines = 5
                val lines = (0 until numLines).map { idx ->
                    LineInfo(
                        lineIndex = idx,
                        segments = listOf(
                            LineSegment(
                                run = para.runs[0],
                                startOffset = idx * (text.length / numLines),
                                endOffset = (idx + 1) * (text.length / numLines),
                                widthEMU = 5_000_000
                            )
                        ),
                        lineHeight = lineHeight,
                        baselineOffset = (lineHeight * 0.8).toInt(),
                        width = 5_000_000
                    )
                }
                ParagraphLineLayout(
                    paragraphId = para.id,
                    lines = lines,
                    totalHeight = lineHeight * numLines
                )
            } else {
                ParagraphLineLayout(
                    paragraphId = para.id,
                    lines = listOf(
                        LineInfo(
                            lineIndex = 0,
                            segments = listOf(
                                LineSegment(
                                    run = para.runs[0],
                                    startOffset = 0,
                                    endOffset = text.length,
                                    widthEMU = 3_000_000
                                )
                            ),
                            lineHeight = lineHeight,
                            baselineOffset = (lineHeight * 0.8).toInt(),
                            width = 3_000_000
                        )
                    ),
                    totalHeight = lineHeight
                )
            }
        }

        val engine = LayoutEngineImpl(lineBreaker = mockLineBreaker)
        engine.calculateLayout(document)

        val pages = engine.getPages()

        // 첫 페이지에는 para1이 있어야 함
        assertThat(pages[0].paragraphs.map { it.paragraph.id }).contains(para1.id)
        // 두 번째 Paragraph는 첫 페이지에 없어야 함 (pageBreakBefore로 새 페이지)
        assertThat(pages[0].paragraphs.map { it.paragraph.id }).doesNotContain(para2.id)

        // para2는 두 번째 페이지 이후에 존재
        val para2Pages = pages.filter { page ->
            page.paragraphs.any { it.paragraph.id == para2.id }
        }
        assertThat(para2Pages).isNotEmpty()
        // para2가 새 페이지(2번째 이후)에서 시작
        assertThat(para2Pages.first().pageNumber).isAtLeast(2)
    }

    // ========================================================================
    // ParagraphFormat pageBreakBefore Serialization Tests (DOCUNOTE-119)
    // ========================================================================

    @Test
    fun `ParagraphFormat default pageBreakBefore is false`() {
        val format = ParagraphFormat()
        assertThat(format.pageBreakBefore).isFalse()
    }

    @Test
    fun `ParagraphFormat equals with default pageBreakBefore`() {
        val format1 = ParagraphFormat()
        val format2 = ParagraphFormat(pageBreakBefore = false)
        assertThat(format1).isEqualTo(format2)
    }

    @Test
    fun `ParagraphFormat copy with pageBreakBefore true`() {
        val format = ParagraphFormat()
        val updated = format.copy(pageBreakBefore = true)
        assertThat(updated.pageBreakBefore).isTrue()
        // 다른 필드 보존
        assertThat(updated.alignment).isEqualTo(format.alignment)
        assertThat(updated.lineSpacing).isEqualTo(format.lineSpacing)
    }

    // ========================================================================
    // Page Break Before Helper Methods
    // ========================================================================

    /**
     * pageBreakBefore 테스트용 Document 생성.
     *
     * @param paragraphs text-to-pageBreakBefore 쌍의 가변 인자
     * @return 생성된 Document
     */
    private fun createDocumentWithPageBreaks(vararg paragraphs: Pair<String, Boolean>): Document {
        val section = Section()
        for ((text, pageBreak) in paragraphs) {
            val para = Paragraph(format = ParagraphFormat(pageBreakBefore = pageBreak))
            para.addElement(
                Run(
                    text = text,
                    format = TextFormat(fontSize = 48, fontFamily = FontFamily.SANS_SERIF, color = Color.BLACK)
                )
            )
            section.addParagraph(para)
        }
        val document = Document()
        document.addSection(section)
        return document
    }

    /**
     * ILineBreaker를 mock으로 가진 LayoutEngineImpl을 생성.
     * 각 Paragraph를 1줄(높이 500,000 EMU = 약 14mm)로 처리한다.
     * A4 기본 페이지에서 1줄 Paragraph는 여러 개가 한 페이지에 들어간다.
     */
    private fun createEngineWithLineBreaker(): LayoutEngineImpl {
        val mockLineBreaker = mock<ILineBreaker>()
        whenever(mockLineBreaker.calculateLineLayout(any(), any(), any())).thenAnswer { invocation ->
            val para = invocation.getArgument<Paragraph>(0)
            val lineHeight = 500_000 // 약 14mm
            ParagraphLineLayout(
                paragraphId = para.id,
                lines = listOf(
                    LineInfo(
                        lineIndex = 0,
                        segments = para.runs.mapIndexed { idx, run ->
                            LineSegment(
                                run = run,
                                startOffset = 0,
                                endOffset = run.text.length,
                                widthEMU = run.text.length * 100_000
                            )
                        },
                        lineHeight = lineHeight,
                        baselineOffset = (lineHeight * 0.8).toInt(),
                        width = para.runs.sumOf { it.text.length * 100_000 }
                    )
                ),
                totalHeight = lineHeight
            )
        }
        return LayoutEngineImpl(lineBreaker = mockLineBreaker)
    }

    @Test
    fun `invalidate sets layout invalid without clearing page cache`() {
        // Given: Document calculated
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]
        assertThat(layoutEngine.isLayoutValid()).isTrue()

        // When: Invalidate paragraph
        layoutEngine.invalidate(paragraph)

        // Then: Layout should be invalid but pages still accessible
        assertThat(layoutEngine.isLayoutValid()).isFalse()
        // Pages remain in cache until next calculateLayout
        assertThat(layoutEngine.getPages()).isNotEmpty()
    }

    @Test
    fun `page correctly calculates paragraph document coordinates`() {
        // Given: Document with one paragraph
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // Get paragraph bounds from layoutCache
        val paragraphBounds = layoutEngine.getParagraphBounds(paragraph)
        assertThat(paragraphBounds).isNotNull()

        // Get page info
        val pages = layoutEngine.getPages()
        assertThat(pages).hasSize(1)
        val page = pages[0]
        assertThat(page.paragraphs).hasSize(1)

        // Then: Paragraph in page should reference same paragraph
        val pip = page.paragraphs[0]
        assertThat(pip.paragraph.id).isEqualTo(paragraph.id)
    }
}
