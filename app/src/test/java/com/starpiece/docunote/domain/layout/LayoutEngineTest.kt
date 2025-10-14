package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import org.junit.Before
import org.junit.Test

/**
 * LayoutEngine 단위 테스트
 *
 * P0 Critical - 레이아웃 계산 정확성 검증
 *
 * 검증 항목:
 * 1. Paragraph bounds 계산 정확성
 * 2. 여러 Paragraph 상대 위치 (수직 스택)
 * 3. 첫 Paragraph 오프셋 적용
 * 4. Section margin 반영
 *
 * 허용 오차:
 * - EMU 변환: CoordinateSystem 정확도에 의존
 */
class LayoutEngineTest {

    private lateinit var layoutEngine: LayoutEngineImpl
    private lateinit var document: Document

    @Before
    fun setUp() {
        layoutEngine = LayoutEngineImpl()
        document = createSimpleDocument()
    }

    // ========================================================================
    // Test 1: 기본 레이아웃 계산
    // ========================================================================

    @Test
    fun `calculateLayout should compute paragraph bounds correctly`() {
        // Given: 1개 Paragraph 문서
        document = createSimpleDocument()

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 유효한 bounds 반환
        val paragraph = document.sections[0].paragraphs[0]
        val bounds = layoutEngine.getParagraphBounds(paragraph)

        assertThat(bounds.isEmpty()).isFalse()
        assertThat(bounds.left).isAtLeast(0)
        assertThat(bounds.top).isAtLeast(0)
        assertThat(bounds.width).isGreaterThan(0)
        assertThat(bounds.height).isGreaterThan(0)

        // 레이아웃이 유효하다고 표시되어야 함
        assertThat(layoutEngine.isLayoutValid()).isTrue()
    }

    // ========================================================================
    // Test 2: 여러 Paragraph 상대 위치
    // ========================================================================

    @Test
    fun `calculateLayout should stack paragraphs vertically`() {
        // Given: 3개 Paragraph 문서
        document = createDocumentWithMultipleParagraphs(3)

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: Paragraph들이 수직으로 스택
        val paragraphs = document.sections[0].paragraphs
        val bounds1 = layoutEngine.getParagraphBounds(paragraphs[0])
        val bounds2 = layoutEngine.getParagraphBounds(paragraphs[1])
        val bounds3 = layoutEngine.getParagraphBounds(paragraphs[2])

        // 두 번째 Paragraph의 top이 첫 번째의 bottom 이상
        assertThat(bounds2.top).isAtLeast(bounds1.bottom)
        // 세 번째 Paragraph의 top이 두 번째의 bottom 이상
        assertThat(bounds3.top).isAtLeast(bounds2.bottom)
    }

    // ========================================================================
    // Test 3: 첫 Paragraph 오프셋 적용
    // ========================================================================

    @Test
    fun `calculateLayout should apply offset to first paragraph`() {
        // Given: 문서
        document = createSimpleDocument()

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: 첫 Paragraph의 top이 오프셋만큼 떨어져 있음
        val paragraph = document.sections[0].paragraphs[0]
        val bounds = layoutEngine.getParagraphBounds(paragraph)
        val section = document.sections[0]

        // 예상 최소 top: marginTop + FIRST_PARAGRAPH_OFFSET_PT
        val expectedMinTop = section.pageSettings.marginTop +
            CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)

        assertThat(bounds.top).isAtLeast(expectedMinTop)
    }

    // ========================================================================
    // Test 4: Section margin 반영
    // ========================================================================

    @Test
    fun `calculateLayout should respect section margins`() {
        // Given: 커스텀 margin을 가진 Section
        document = Document()
        val section = Section()
        section.pageSettings = section.pageSettings.copy(
            marginLeft = 360_000,   // 1cm
            marginRight = 360_000,  // 1cm
            marginTop = 720_000,    // 2cm
            marginBottom = 720_000, // 2cm
            pageWidth = 7_620_000   // 21cm (A4)
        )

        document.addSection(section)
        val paragraph = Paragraph()
        val run = Run(text = "Test")
        paragraph.addElement(run)
        section.addParagraph(paragraph)

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // Then: margin 반영
        val bounds = layoutEngine.getParagraphBounds(paragraph)

        assertThat(bounds.left).isEqualTo(section.pageSettings.marginLeft)
        assertThat(bounds.right).isEqualTo(
            section.pageSettings.pageWidth - section.pageSettings.marginRight
        )
    }

    // ========================================================================
    // Bonus Tests: 추가 검증
    // ========================================================================

    @Test
    fun `invalidate should mark layout as invalid`() {
        // Given: 레이아웃 계산 완료
        document = createSimpleDocument()
        layoutEngine.calculateLayout(document)
        assertThat(layoutEngine.isLayoutValid()).isTrue()

        // When: Paragraph 무효화
        val paragraph = document.sections[0].paragraphs[0]
        layoutEngine.invalidate(paragraph)

        // Then: 레이아웃 무효화됨
        assertThat(layoutEngine.isLayoutValid()).isFalse()
    }

    @Test
    fun `getDocumentHeight should return total document height`() {
        // Given: 5개 Paragraph 문서
        document = createDocumentWithMultipleParagraphs(5)

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(document)

        val documentHeight = layoutEngine.getDocumentHeight()

        // Then: 마지막 Paragraph의 bottom과 일치 (또는 그 이상)
        val lastParagraph = document.sections[0].paragraphs.last()
        val lastBounds = layoutEngine.getParagraphBounds(lastParagraph)

        assertThat(documentHeight).isEqualTo(lastBounds.bottom)
        assertThat(documentHeight).isGreaterThan(0)
    }

    @Test
    fun `getDocumentHeight should return 0 for empty document`() {
        // Given: 빈 문서
        val emptyDoc = Document()

        // When: 레이아웃 계산
        layoutEngine.calculateLayout(emptyDoc)

        // Then: 높이 0
        val height = layoutEngine.getDocumentHeight()
        assertThat(height).isEqualTo(0)
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * 단순 문서 생성 (1 Section, 1 Paragraph)
     */
    private fun createSimpleDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Hello World")

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        return document
    }

    /**
     * 여러 Paragraph를 가진 문서 생성
     */
    private fun createDocumentWithMultipleParagraphs(count: Int): Document {
        val document = Document()
        val section = Section()

        repeat(count) { index ->
            val paragraph = Paragraph()
            val run = Run(text = "Paragraph $index content")
            paragraph.addElement(run)
            section.addParagraph(paragraph)
        }

        document.addSection(section)
        return document
    }
}
