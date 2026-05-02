package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Before
import org.junit.Test

/**
 * LayoutEngine Word Wrap 통합 테스트
 *
 * DOCUNOTE-115 Stage 8: MockLineBreaker를 사용하여
 * LayoutEngineImpl의 줄 바꿈 통합 기능을 검증한다.
 *
 * 검증 항목:
 * 1. 짧은 텍스트 (1줄) - 줄 바꿈 없음
 * 2. 긴 텍스트 (contentWidth 초과) - 줄 바꿈 발생
 * 3. 여러 Run 혼합 Paragraph - 올바른 줄 바꿈
 * 4. lineLayout 캐시 정합성
 * 5. Paragraph 높이가 줄 수에 비례
 *
 * MockLineBreaker 설정:
 * - charWidthEMU: 100_000 (문자당 10만 EMU)
 * - lineHeightEMU: 200_000 (줄당 20만 EMU)
 *
 * PageSettings:
 * - contentWidth = pageWidth - marginLeft - marginRight
 * - 기본 A4: contentWidth = 11_906_000 - 1_440_000 * 2 = 9_026_000 EMU
 * - 테스트용 축소: 페이지/마진을 조정하여 예측 가능한 줄 수 확보
 */
class LayoutEngineWordWrapTest : BaseTest() {

    // charWidthEMU = 100_000 → contentWidth 1_000_000이면 줄당 10문자
    private val charWidthEMU = 100_000
    private val lineHeightEMU = 200_000

    private lateinit var lineBreaker: MockLineBreaker
    private lateinit var layoutEngine: LayoutEngineImpl

    @Before
    fun setUp() {
        lineBreaker = MockLineBreaker(
            charWidthEMU = charWidthEMU,
            lineHeightEMU = lineHeightEMU
        )
        // DOCUNOTE-149 Stage 2 (D6): textRenderer → textMeasurement (테스트에서는 null, lineBreaker 만 사용)
        layoutEngine = LayoutEngineImpl(
            textMeasurement = null,
            defaultDpi = 160f,
            lineBreaker = lineBreaker
        )
    }

    // ========================================================================
    // Test 1: 짧은 텍스트 - 줄 바꿈 없음
    // ========================================================================

    @Test
    fun `short text should produce single line`() {
        // Given: contentWidth에 들어가는 짧은 텍스트
        // pageWidth = 3_000_000, margin = 500_000 → contentWidth = 2_000_000
        // charWidthEMU = 100_000 → 줄당 20문자
        // "Hello" = 5문자 → 1줄
        val document = createDocumentWithSettings(
            texts = listOf("Hello"),
            pageWidth = 3_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 1줄 레이아웃
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(1)
        assertThat(lineLayout.totalHeight).isEqualTo(lineHeightEMU)
    }

    @Test
    fun `empty text should produce single empty line`() {
        // Given: 빈 텍스트
        val document = createDocumentWithSettings(
            texts = listOf(""),
            pageWidth = 3_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 빈 줄 1개
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(1)
        assertThat(lineLayout.lines[0].segments).isEmpty()
    }

    // ========================================================================
    // Test 2: 긴 텍스트 - 줄 바꿈 발생
    // ========================================================================

    @Test
    fun `long text should wrap to multiple lines`() {
        // Given: contentWidth = 1_000_000, 줄당 10문자
        // "ABCDEFGHIJKLMNOPQRSTUVWXYZ" = 26문자 → 3줄 (10+10+6)
        val document = createDocumentWithSettings(
            texts = listOf("ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 3줄 레이아웃
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(3)
        assertThat(lineLayout.totalHeight).isEqualTo(lineHeightEMU * 3)
    }

    @Test
    fun `text exactly fitting content width should be single line`() {
        // Given: contentWidth = 1_000_000, 줄당 10문자
        // "1234567890" = 정확히 10문자 → 1줄
        val document = createDocumentWithSettings(
            texts = listOf("1234567890"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 1줄
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(1)
    }

    @Test
    fun `text exceeding content width by one char should wrap to two lines`() {
        // Given: contentWidth = 1_000_000, 줄당 10문자
        // "12345678901" = 11문자 → 2줄 (10+1)
        val document = createDocumentWithSettings(
            texts = listOf("12345678901"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 2줄
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(2)
        assertThat(lineLayout.totalHeight).isEqualTo(lineHeightEMU * 2)
    }

    // ========================================================================
    // Test 3: 여러 Run 혼합 Paragraph
    // ========================================================================

    @Test
    fun `multiple runs should be combined for line breaking`() {
        // Given: contentWidth = 1_000_000, 줄당 10문자
        // Run1 = "ABCDE" (5자), Run2 = "FGHIJ" (5자) → 합쳐서 10자 → 1줄
        val document = createDocumentWithMultipleRuns(
            runTexts = listOf("ABCDE", "FGHIJ"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 1줄
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(1)
    }

    @Test
    fun `multiple runs exceeding content width should wrap correctly`() {
        // Given: contentWidth = 1_000_000, 줄당 10문자
        // Run1 = "ABCDE" (5자), Run2 = "FGHIJKLMNO" (10자) → 합쳐서 15자 → 2줄
        val document = createDocumentWithMultipleRuns(
            runTexts = listOf("ABCDE", "FGHIJKLMNO"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 2줄
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(2)
    }

    @Test
    fun `three runs spanning three lines should produce correct layout`() {
        // Given: contentWidth = 1_000_000, 줄당 10문자
        // Run1 = "AAAAAAAAAA" (10자) → 줄 1
        // Run2 = "BBBBBBBBBB" (10자) → 줄 2
        // Run3 = "CCCC" (4자) → 줄 3
        val document = createDocumentWithMultipleRuns(
            runTexts = listOf("AAAAAAAAAA", "BBBBBBBBBB", "CCCC"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 3줄
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(3)
        assertThat(lineLayout.totalHeight).isEqualTo(lineHeightEMU * 3)
    }

    // ========================================================================
    // Test 4: lineLayout 캐시 정합성
    // ========================================================================

    @Test
    fun `line layout should be cached after calculateLayout`() {
        // Given: 문서
        val document = createDocumentWithSettings(
            texts = listOf("Hello World"),
            pageWidth = 3_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 모든 Paragraph의 lineLayout이 캐시에 존재
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)
        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.paragraphId).isEqualTo(paragraph.id)
    }

    @Test
    fun `invalidate should clear line layout cache for paragraph`() {
        // Given: 레이아웃 계산 완료
        val document = createDocumentWithSettings(
            texts = listOf("Hello"),
            pageWidth = 3_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )
        layoutEngine.calculateLayout(document)

        val paragraph = document.sections[0].paragraphs[0]
        assertThat(layoutEngine.getLineLayout(paragraph.id)).isNotNull()

        // When: 무효화
        layoutEngine.invalidate(paragraph)

        // Then: 캐시 제거됨
        assertThat(layoutEngine.getLineLayout(paragraph.id)).isNull()
    }

    @Test
    fun `recalculate after invalidation should restore line layout`() {
        // Given: 레이아웃 계산 완료 후 무효화
        val document = createDocumentWithSettings(
            texts = listOf("Hello World"),
            pageWidth = 3_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )
        layoutEngine.calculateLayout(document)

        val paragraph = document.sections[0].paragraphs[0]
        layoutEngine.invalidate(paragraph)
        assertThat(layoutEngine.getLineLayout(paragraph.id)).isNull()

        // When: 재계산
        layoutEngine.calculateLayout(document)

        // Then: 캐시 복원
        assertThat(layoutEngine.getLineLayout(paragraph.id)).isNotNull()
    }

    // ========================================================================
    // Test 5: Paragraph 높이가 줄 수에 비례
    // ========================================================================

    @Test
    fun `paragraph bounds height should match total line height`() {
        // Given: contentWidth = 1_000_000, 줄당 10문자
        // "ABCDEFGHIJKLMNOP" = 16문자 → 2줄 → totalHeight = 2 * lineHeightEMU
        val document = createDocumentWithSettings(
            texts = listOf("ABCDEFGHIJKLMNOP"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: bounds 높이 == totalHeight
        val paragraph = document.sections[0].paragraphs[0]
        val bounds = layoutEngine.getParagraphBounds(paragraph)
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(bounds.height).isEqualTo(lineLayout!!.totalHeight)
        assertThat(bounds.height).isEqualTo(lineHeightEMU * 2)
    }

    @Test
    fun `multi-paragraph document should have correct stacking with word wrap`() {
        // Given: contentWidth = 1_000_000
        // Paragraph 1: "AAAAA" (5자) → 1줄, height = 200_000
        // Paragraph 2: "BBBBBBBBBBBBBBB" (15자) → 2줄, height = 400_000
        val document = createDocumentWithSettings(
            texts = listOf("AAAAA", "BBBBBBBBBBBBBBB"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then:
        val paragraphs = document.sections[0].paragraphs
        val bounds1 = layoutEngine.getParagraphBounds(paragraphs[0])
        val bounds2 = layoutEngine.getParagraphBounds(paragraphs[1])

        // Paragraph 1 높이 = 1줄
        assertThat(bounds1.height).isEqualTo(lineHeightEMU)

        // Paragraph 2 높이 = 2줄
        assertThat(bounds2.height).isEqualTo(lineHeightEMU * 2)

        // Paragraph 2의 top >= Paragraph 1의 bottom
        assertThat(bounds2.top).isAtLeast(bounds1.bottom)
    }

    // ========================================================================
    // Test 6: 빈 문서
    // ========================================================================

    @Test
    fun `empty document should have no layout`() {
        // Given: 빈 문서
        val document = Document()

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 문서 높이 0, 유효 상태
        assertThat(layoutEngine.getDocumentHeight()).isEqualTo(0)
        assertThat(layoutEngine.isLayoutValid()).isTrue()
    }

    @Test
    fun `document with empty paragraph should have default line height`() {
        // Given: 빈 Paragraph를 가진 문서
        val document = createDocumentWithSettings(
            texts = listOf(""),
            pageWidth = 3_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 빈 줄 높이 (MockLineBreaker의 lineHeightEMU)
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(1)
        assertThat(lineLayout.totalHeight).isEqualTo(lineHeightEMU)
    }

    // ========================================================================
    // Test 7: 매우 긴 단일 줄
    // ========================================================================

    @Test
    fun `very long text should produce many lines`() {
        // Given: contentWidth = 1_000_000, 줄당 10문자
        // 100문자 → 10줄
        val longText = "A".repeat(100)
        val document = createDocumentWithSettings(
            texts = listOf(longText),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 10줄
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = layoutEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(10)
        assertThat(lineLayout.totalHeight).isEqualTo(lineHeightEMU * 10)
    }

    // ========================================================================
    // Test 8: LayoutEngine without lineBreaker (fallback)
    // ========================================================================

    @Test
    fun `layout without lineBreaker should use fallback single line`() {
        // Given: lineBreaker 없이 생성 (DOCUNOTE-149 Stage 2 D6: textRenderer → textMeasurement)
        val noLineBreakerEngine = LayoutEngineImpl(
            textMeasurement = null,
            defaultDpi = 160f,
            lineBreaker = null
        )
        val document = createDocumentWithSettings(
            texts = listOf("ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        noLineBreakerEngine.calculateLayout(document)

        // Then: lineLayout은 여전히 캐시됨 (createSingleLineLayout fallback)
        val paragraph = document.sections[0].paragraphs[0]
        val lineLayout = noLineBreakerEngine.getLineLayout(paragraph.id)

        assertThat(lineLayout).isNotNull()
        assertThat(lineLayout!!.lineCount).isEqualTo(1) // fallback: 항상 1줄
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * 커스텀 PageSettings로 문서 생성
     *
     * @param texts 각 Paragraph의 텍스트
     * @param pageWidth 페이지 너비 (EMU)
     * @param marginLeft 왼쪽 여백 (EMU)
     * @param marginRight 오른쪽 여백 (EMU)
     * @param pageHeight 페이지 높이 (EMU, 기본값: 기본 A4)
     * @param marginTop 상단 여백 (EMU, 기본값: 1_440_000)
     * @param marginBottom 하단 여백 (EMU, 기본값: 1_440_000)
     */
    private fun createDocumentWithSettings(
        texts: List<String>,
        pageWidth: Int = 11_906_000,
        marginLeft: Int = 1_440_000,
        marginRight: Int = 1_440_000,
        pageHeight: Int = 16_838_000,
        marginTop: Int = 1_440_000,
        marginBottom: Int = 1_440_000
    ): Document {
        val document = Document()
        val section = Section()
        section.pageSettings = PageSettings(
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            marginLeft = marginLeft,
            marginRight = marginRight,
            marginTop = marginTop,
            marginBottom = marginBottom
        )

        for (text in texts) {
            val paragraph = Paragraph()
            paragraph.addElement(Run(text = text))
            section.addParagraph(paragraph)
        }

        document.addSection(section)
        return document
    }

    /**
     * 여러 Run을 가진 단일 Paragraph 문서 생성
     */
    private fun createDocumentWithMultipleRuns(
        runTexts: List<String>,
        pageWidth: Int = 11_906_000,
        marginLeft: Int = 1_440_000,
        marginRight: Int = 1_440_000,
        pageHeight: Int = 16_838_000,
        marginTop: Int = 1_440_000,
        marginBottom: Int = 1_440_000
    ): Document {
        val document = Document()
        val section = Section()
        section.pageSettings = PageSettings(
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            marginLeft = marginLeft,
            marginRight = marginRight,
            marginTop = marginTop,
            marginBottom = marginBottom
        )

        val paragraph = Paragraph()
        for (text in runTexts) {
            paragraph.addElement(Run(text = text))
        }
        section.addParagraph(paragraph)

        document.addSection(section)
        return document
    }
}
