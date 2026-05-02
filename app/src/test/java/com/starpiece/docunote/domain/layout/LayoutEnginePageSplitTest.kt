package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import org.junit.Before
import org.junit.Test

/**
 * LayoutEngine 페이지 분할 통합 테스트
 *
 * DOCUNOTE-115 Stage 8: MockLineBreaker를 사용하여
 * 줄 단위 페이지 분할(Stage 4)의 정확성을 검증한다.
 *
 * 검증 항목:
 * 1. 여러 짧은 Paragraph → 페이지 넘침 시 새 페이지 생성
 * 2. 긴 Paragraph (여러 줄) → 페이지 경계에서 줄 단위 분할
 * 3. ParagraphInPage.startLine/endLine 값 검증
 * 4. 빈 문서 → 최소 1페이지
 *
 * MockLineBreaker 설정:
 * - charWidthEMU: 100_000
 * - lineHeightEMU: 200_000
 *
 * PageSettings 설정:
 * - 페이지 높이를 작게 설정하여 적은 줄 수로도 페이지 분할 발생
 * - contentAreaHeight = pageHeight - marginTop - marginBottom
 */
class LayoutEnginePageSplitTest : BaseTest() {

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
        // DOCUNOTE-149 Stage 2 (D6): textRenderer → textMeasurement
        layoutEngine = LayoutEngineImpl(
            textMeasurement = null,
            defaultDpi = 160f,
            lineBreaker = lineBreaker
        )
    }

    // ========================================================================
    // Test 1: 짧은 Paragraph들이 페이지를 넘기는 경우
    // ========================================================================

    @Test
    fun `short paragraphs filling page should create new page`() {
        // Given: 페이지 높이를 작게 설정하여 몇 줄만으로 넘침 유발
        // contentAreaHeight = 1_000_000 - 200_000 - 200_000 = 600_000
        // lineHeightEMU = 200_000 → content area에 3줄 가능
        // 첫 Paragraph에 FIRST_PARAGRAPH_OFFSET_PT (30pt = 381_000 EMU) 추가
        // 실제 사용 가능 공간 = 600_000 - 381_000 = 219_000 → 1줄만 가능
        //
        // 4개의 1줄 Paragraph → 페이지 분할 발생해야 함
        val document = createDocumentWithSettings(
            texts = listOf("AA", "BB", "CC", "DD"),
            pageHeight = 1_000_000,
            marginTop = 200_000,
            marginBottom = 200_000,
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 2개 이상의 페이지 생성
        val pages = layoutEngine.getPages()
        assertThat(pages.size).isAtLeast(2)

        // 모든 Paragraph가 페이지에 할당됨
        val allParagraphsInPages = pages.flatMap { it.paragraphs }
        val distinctParagraphIds = allParagraphsInPages.map { it.paragraph.id }.toSet()
        val originalParagraphIds = document.sections[0].paragraphs.map { it.id }.toSet()
        assertThat(distinctParagraphIds).isEqualTo(originalParagraphIds)
    }

    @Test
    fun `single paragraph fitting in page should not split`() {
        // Given: 충분히 큰 페이지에 짧은 Paragraph 1개
        // contentAreaHeight = 16_838_000 - 1_440_000 * 2 = 13_958_000
        // 1줄 (200_000 EMU) << 13_958_000
        val document = createDocumentWithSettings(
            texts = listOf("Hello"),
            pageHeight = 16_838_000,
            marginTop = 1_440_000,
            marginBottom = 1_440_000,
            pageWidth = 11_906_000,
            marginLeft = 1_440_000,
            marginRight = 1_440_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 1페이지
        val pages = layoutEngine.getPages()
        assertThat(pages).hasSize(1)

        // ParagraphInPage: 전체 Paragraph (startLine=0, endLine=1)
        val pip = pages[0].paragraphs[0]
        assertThat(pip.startLine).isEqualTo(0)
        assertThat(pip.endLine).isEqualTo(1)
    }

    // ========================================================================
    // Test 2: 긴 Paragraph가 페이지 경계에서 줄 단위 분할
    // ========================================================================

    @Test
    fun `long paragraph should split across pages at line boundaries`() {
        // Given: 작은 페이지에 긴 Paragraph
        // contentAreaHeight = 1_200_000 - 100_000 - 100_000 = 1_000_000
        // lineHeightEMU = 200_000 → content area에 5줄
        // FIRST_PARAGRAPH_OFFSET_PT = 30pt = 381_000 EMU
        // 첫 페이지: 실제 공간 = 1_000_000 - 381_000 = 619_000 → 3줄 가능
        //
        // contentWidth = 2_000_000 - 100_000 * 2 = 1_800_000
        // 줄당 18문자, "A" * 100 = 100문자 → 약 6줄
        //
        // 6줄: 첫 페이지에 3줄, 두번째 페이지에 나머지 줄
        val document = createDocumentWithSettings(
            texts = listOf("A".repeat(100)),
            pageHeight = 1_200_000,
            marginTop = 100_000,
            marginBottom = 100_000,
            pageWidth = 2_000_000,
            marginLeft = 100_000,
            marginRight = 100_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 페이지 2개 이상 (줄 단위 분할)
        val pages = layoutEngine.getPages()
        assertThat(pages.size).isAtLeast(2)

        // 같은 Paragraph가 여러 페이지에 분할되어 나타나야 함
        val paragraphId = document.sections[0].paragraphs[0].id
        val pipsForParagraph = pages.flatMap { it.paragraphs }
            .filter { it.paragraph.id == paragraphId }

        assertThat(pipsForParagraph.size).isAtLeast(2)

        // 첫 ParagraphInPage는 startLine = 0
        assertThat(pipsForParagraph[0].startLine).isEqualTo(0)

        // 두 번째 ParagraphInPage의 startLine은 첫 번째의 endLine과 같아야 함
        assertThat(pipsForParagraph[1].startLine).isEqualTo(pipsForParagraph[0].endLine)

        // 마지막 ParagraphInPage의 endLine은 전체 줄 수
        val totalLineCount = layoutEngine.getLineLayout(paragraphId)!!.lineCount
        assertThat(pipsForParagraph.last().endLine).isEqualTo(totalLineCount)
    }

    // ========================================================================
    // Test 3: ParagraphInPage startLine/endLine 검증
    // ========================================================================

    @Test
    fun `paragraph in page should have valid line range`() {
        // Given: 2개 Paragraph, 각각 다른 줄 수
        // contentWidth = 1_000_000, 줄당 10문자
        // Para1: "AAAA" (4자) → 1줄
        // Para2: "BBBBBBBBBB" (10자) → 1줄
        val document = createDocumentWithSettings(
            texts = listOf("AAAA", "BBBBBBBBBB"),
            pageHeight = 16_838_000,
            marginTop = 1_440_000,
            marginBottom = 1_440_000,
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 각 ParagraphInPage의 line range 검증
        val pages = layoutEngine.getPages()
        assertThat(pages).isNotEmpty()

        for (page in pages) {
            for (pip in page.paragraphs) {
                // startLine >= 0
                assertThat(pip.startLine).isAtLeast(0)
                // endLine > startLine
                assertThat(pip.endLine).isGreaterThan(pip.startLine)

                // endLine <= 전체 줄 수
                val lineLayout = layoutEngine.getLineLayout(pip.paragraph.id)
                if (lineLayout != null) {
                    assertThat(pip.endLine).isAtMost(lineLayout.lineCount)
                }
            }
        }
    }

    @Test
    fun `page count should reflect paragraph sizes`() {
        // Given: 많은 줄이 필요한 여러 Paragraph
        // contentAreaHeight = 1_000_000 - 100_000 * 2 = 800_000
        // lineHeightEMU = 200_000 → content area에 4줄
        // FIRST_PARAGRAPH_OFFSET는 첫 페이지에만 적용
        //
        // 10개의 Paragraph, 각각 1줄 → 총 10줄
        // 첫 페이지: offset 적용으로 약 2줄, 이후 페이지: 4줄씩
        // 총 페이지: ceil((10-2)/4) + 1 = 3~4 페이지
        val document = createDocumentWithSettings(
            texts = (1..10).map { "P$it" },
            pageHeight = 1_000_000,
            marginTop = 100_000,
            marginBottom = 100_000,
            pageWidth = 2_000_000,
            marginLeft = 100_000,
            marginRight = 100_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 2페이지 이상
        val pageCount = layoutEngine.getPageCount()
        assertThat(pageCount).isAtLeast(2)

        // 모든 Paragraph가 어느 페이지에든 존재
        val pages = layoutEngine.getPages()
        val allParagraphIds = pages.flatMap { it.paragraphs }.map { it.paragraph.id }.toSet()
        val expectedIds = document.sections[0].paragraphs.map { it.id }.toSet()
        assertThat(allParagraphIds).isEqualTo(expectedIds)
    }

    // ========================================================================
    // Test 4: 빈 문서
    // ========================================================================

    @Test
    fun `empty document should produce at least one page`() {
        // Given: Section은 있지만 Paragraph 없는 문서
        val document = Document()
        val section = Section()
        document.addSection(section)

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 최소 1페이지 (빈 페이지)
        val pages = layoutEngine.getPages()
        assertThat(pages).hasSize(1)
        assertThat(pages[0].paragraphs).isEmpty()
    }

    @Test
    fun `document with single empty paragraph should fit one page`() {
        // Given: 빈 Paragraph 1개
        val document = createDocumentWithSettings(
            texts = listOf(""),
            pageHeight = 16_838_000,
            marginTop = 1_440_000,
            marginBottom = 1_440_000,
            pageWidth = 11_906_000,
            marginLeft = 1_440_000,
            marginRight = 1_440_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 1페이지
        val pages = layoutEngine.getPages()
        assertThat(pages).hasSize(1)
        assertThat(pages[0].paragraphs).hasSize(1)
    }

    // ========================================================================
    // Test 5: getPageForY 페이지 찾기
    // ========================================================================

    @Test
    fun `getPageForY should return correct page`() {
        // Given: 여러 페이지를 생성하는 문서
        val document = createDocumentWithSettings(
            texts = (1..20).map { "Paragraph $it" },
            pageHeight = 1_000_000,
            marginTop = 100_000,
            marginBottom = 100_000,
            pageWidth = 3_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )
        layoutEngine.calculateLayout(document)

        val pages = layoutEngine.getPages()
        assertThat(pages.size).isAtLeast(2)

        // When/Then: 첫 페이지 영역의 Y → 첫 페이지
        val page1 = layoutEngine.getPageForY(pages[0].pageOffsetY + 1)
        assertThat(page1).isNotNull()
        assertThat(page1!!.pageNumber).isEqualTo(1)

        // When/Then: 두 번째 페이지 영역의 Y → 두 번째 페이지
        val page2 = layoutEngine.getPageForY(pages[1].pageOffsetY + 1)
        assertThat(page2).isNotNull()
        assertThat(page2!!.pageNumber).isEqualTo(2)
    }

    // ========================================================================
    // Test 6: 여러 Paragraph 혼합 페이지 분할
    // ========================================================================

    @Test
    fun `mixed paragraph lengths should distribute across pages correctly`() {
        // Given: 짧은/긴 Paragraph 혼합
        // contentWidth = 1_000_000, 줄당 10문자
        // P1: "AAAA" → 1줄
        // P2: "B".repeat(50) → 5줄
        // P3: "CC" → 1줄
        // P4: "D".repeat(30) → 3줄
        // 총 10줄, pageHeight 작게 설정하면 여러 페이지
        val document = createDocumentWithSettings(
            texts = listOf(
                "AAAA",
                "B".repeat(50),
                "CC",
                "D".repeat(30)
            ),
            pageHeight = 1_000_000,
            marginTop = 100_000,
            marginBottom = 100_000,
            pageWidth = 2_000_000,
            marginLeft = 500_000,
            marginRight = 500_000
        )

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 여러 페이지
        val pages = layoutEngine.getPages()
        assertThat(pages.size).isAtLeast(2)

        // 모든 Paragraph가 할당됨
        val allParagraphIds = pages.flatMap { it.paragraphs }.map { it.paragraph.id }.toSet()
        val expectedIds = document.sections[0].paragraphs.map { it.id }.toSet()
        assertThat(allParagraphIds).isEqualTo(expectedIds)

        // 전체 document height > 0
        assertThat(layoutEngine.getDocumentHeight()).isGreaterThan(0)
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * 커스텀 PageSettings로 문서 생성
     */
    private fun createDocumentWithSettings(
        texts: List<String>,
        pageWidth: Int,
        marginLeft: Int,
        marginRight: Int,
        pageHeight: Int,
        marginTop: Int,
        marginBottom: Int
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
}
