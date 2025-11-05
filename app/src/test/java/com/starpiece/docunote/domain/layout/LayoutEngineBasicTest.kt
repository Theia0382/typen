package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.*
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * LayoutEngineImpl 핵심 기능 테스트
 *
 * 테스트 범위:
 * - TC5.1 ~ TC5.5: calculateLayout() - 5개 TC
 * - TC6.1 ~ TC6.4: getParagraphBounds() - 4개 TC
 * - TC7.1 ~ TC7.3: getDocumentHeight() - 3개 TC
 * - TC8.1 ~ TC8.2: invalidate() - 2개 TC
 *
 * 참고: Domain 테스트 계획서 v2
 * 위치: /Worklogs/202511/05/114943-DOCUNOTE-67-design-architect-Domain테스트계획서v2.md
 * Section 3.2 (라인 1195-1477)
 *
 * 작성일: 2025-11-05
 * 이슈: DOCUNOTE-67 Phase 1 Task 1.2
 */
class LayoutEngineBasicTest {

    private lateinit var layoutEngine: LayoutEngineImpl

    @Before
    fun setUp() {
        layoutEngine = LayoutEngineImpl()
    }

    // ========================================================================
    // 3.2.1 calculateLayout() - 5개 TC
    // ========================================================================

    /**
     * TC5.1: 단일 Section, 단일 Paragraph
     *
     * 검증:
     * - layoutValid 플래그 true 설정
     * - Paragraph bounds 계산
     * - 좌우 여백 적용 (marginLeft ~ pageWidth - marginRight)
     */
    @Test
    fun `calculateLayout should calculate bounds for single paragraph`() {
        // Given: 1 Section, 1 Paragraph
        val document = createSimpleDocument("Hello")
        layoutEngine = LayoutEngineImpl()

        // When
        layoutEngine.calculateLayout(document)

        // Then
        assertTrue(layoutEngine.isLayoutValid())
        val paragraph = document.sections[0].paragraphs[0]
        val bounds = layoutEngine.getParagraphBounds(paragraph)
        assertNotNull(bounds)

        // 기본 PageSettings 값 사용
        val pageSettings = document.sections[0].pageSettings
        assertEquals(pageSettings.marginLeft, bounds.left)
        assertEquals(pageSettings.pageWidth - pageSettings.marginRight, bounds.right)
    }

    /**
     * TC5.2: 여러 Paragraph 수직 배치
     *
     * 검증:
     * - P2.top >= P1.bottom
     * - P3.top >= P2.bottom
     * - 수직 배치 순서 유지
     */
    @Test
    fun `calculateLayout should stack paragraphs vertically`() {
        // Given: 3 Paragraph
        val document = createDocumentWithParagraphs("P1", "P2", "P3")
        layoutEngine = LayoutEngineImpl()

        // When
        layoutEngine.calculateLayout(document)

        // Then: P2.top > P1.bottom, P3.top > P2.bottom
        val p1Bounds = layoutEngine.getParagraphBounds(document.sections[0].paragraphs[0])
        val p2Bounds = layoutEngine.getParagraphBounds(document.sections[0].paragraphs[1])
        val p3Bounds = layoutEngine.getParagraphBounds(document.sections[0].paragraphs[2])

        assertTrue(p2Bounds.top >= p1Bounds.bottom)
        assertTrue(p3Bounds.top >= p2Bounds.bottom)
    }

    /**
     * TC5.3: 여러 Section 처리
     *
     * 검증:
     * - Section2 Paragraph가 Section1 Paragraph 아래 배치
     * - Section 간 좌표 연속성
     */
    @Test
    fun `calculateLayout should handle multiple sections`() {
        // Given: 2 Section, 각 1 Paragraph
        val document = Document()
        val section1 = createSection("S1P1")
        val section2 = createSection("S2P1")
        document.addSection(section1)
        document.addSection(section2)
        layoutEngine = LayoutEngineImpl()

        // When
        layoutEngine.calculateLayout(document)

        // Then: Section2 Paragraph가 Section1 Paragraph 아래
        val s1p1Bounds = layoutEngine.getParagraphBounds(section1.paragraphs[0])
        val s2p1Bounds = layoutEngine.getParagraphBounds(section2.paragraphs[0])
        assertTrue(s2p1Bounds.top > s1p1Bounds.bottom)
    }

    /**
     * TC5.4: 첫 Paragraph 추가 offset 적용
     *
     * 검증:
     * - 첫 Paragraph top = marginTop + FIRST_PARAGRAPH_OFFSET_PT
     * - 헤더 영역 확보
     */
    @Test
    fun `calculateLayout should apply FIRST_PARAGRAPH_OFFSET to first paragraph`() {
        // Given
        val document = createSimpleDocument("Hello")
        layoutEngine = LayoutEngineImpl()

        // When
        layoutEngine.calculateLayout(document)

        // Then: 첫 Paragraph top은 marginTop + offset
        val bounds = layoutEngine.getParagraphBounds(document.sections[0].paragraphs[0])
        val pageSettings = document.sections[0].pageSettings
        val expectedTop = pageSettings.marginTop +
            pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT.toDouble())
        assertEquals(expectedTop, bounds.top)
    }

    /**
     * TC5.5: layoutValid 플래그 설정
     *
     * 검증:
     * - 초기 layoutValid = false
     * - calculateLayout() 호출 후 layoutValid = true
     */
    @Test
    fun `calculateLayout should set layoutValid to true`() {
        // Given
        val document = createSimpleDocument("Hello")
        layoutEngine = LayoutEngineImpl()
        assertFalse(layoutEngine.isLayoutValid()) // 초기 false

        // When
        layoutEngine.calculateLayout(document)

        // Then
        assertTrue(layoutEngine.isLayoutValid())
    }

    // ========================================================================
    // 3.2.2 getParagraphBounds() - 4개 TC
    // ========================================================================

    /**
     * TC6.1: 정상 bounds 조회
     *
     * 검증:
     * - calculateLayout() 호출 후 bounds 반환
     * - bounds가 비어있지 않음
     */
    @Test
    fun `getParagraphBounds should return cached bounds after layout`() {
        // Given
        val document = createSimpleDocument("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getParagraphBounds(paragraph)

        // Then
        assertNotNull(bounds)
        assertFalse(bounds.isEmpty())
    }

    /**
     * TC6.2: 레이아웃 미계산 시 empty bounds
     *
     * 검증:
     * - calculateLayout() 호출 안 했을 때 empty rect 반환
     */
    @Test
    fun `getParagraphBounds should return empty rect when layout not calculated`() {
        // Given: calculateLayout() 호출 안 함
        val document = createSimpleDocument("Hello")
        layoutEngine = LayoutEngineImpl()
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getParagraphBounds(paragraph)

        // Then: empty rect
        assertTrue(bounds.isEmpty())
    }

    /**
     * TC6.3: 캐시 조회 성능
     *
     * 검증:
     * - 1000회 조회가 1ms 미만 (캐시 효과)
     */
    @Test
    fun `getParagraphBounds should be fast with caching`() {
        // Given
        val document = createSimpleDocument("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: 여러 번 조회
        val start = System.nanoTime()
        repeat(1000) {
            layoutEngine.getParagraphBounds(paragraph)
        }
        val elapsed = System.nanoTime() - start

        // Then: 캐시로 인해 매우 빠름 (< 1ms)
        assertTrue(elapsed < 1_000_000) // 1ms in nanoseconds
    }

    /**
     * TC6.4: Paragraph ID 기반 조회
     *
     * 검증:
     * - 같은 내용의 다른 Paragraph는 서로 다른 bounds 반환
     * - Paragraph ID가 캐시 키로 사용됨
     */
    @Test
    fun `getParagraphBounds should use paragraph ID as cache key`() {
        // Given: 같은 내용의 다른 Paragraph
        val document = Document()
        val section = Section()
        val p1 = Paragraph().apply { addElement(Run("Same")) }
        val p2 = Paragraph().apply { addElement(Run("Same")) }
        section.addParagraph(p1)
        section.addParagraph(p2)
        document.addSection(section)
        layoutEngine.calculateLayout(document)

        // When
        val bounds1 = layoutEngine.getParagraphBounds(p1)
        val bounds2 = layoutEngine.getParagraphBounds(p2)

        // Then: 서로 다른 bounds (ID가 다름, 수직 위치도 다름)
        assertNotEquals(bounds1.top, bounds2.top)
    }

    // ========================================================================
    // 3.2.3 getDocumentHeight() - 3개 TC
    // ========================================================================

    /**
     * TC7.1: 단일 Paragraph 높이
     *
     * 검증:
     * - calculateLayout() 후 문서 높이 > 0
     */
    @Test
    fun `getDocumentHeight should return document height after layout`() {
        // Given
        val document = createSimpleDocument("Hello")
        layoutEngine.calculateLayout(document)

        // When
        val height = layoutEngine.getDocumentHeight()

        // Then: 높이 > 0
        assertTrue(height > 0)
    }

    /**
     * TC7.2: 여러 Paragraph 높이 합산
     *
     * 검증:
     * - 전체 문서 높이 = 모든 Paragraph의 bottom 중 최댓값
     */
    @Test
    fun `getDocumentHeight should sum all paragraph heights`() {
        // Given: 3 Paragraph
        val document = createDocumentWithParagraphs("P1", "P2", "P3")
        layoutEngine.calculateLayout(document)

        // When
        val totalHeight = layoutEngine.getDocumentHeight()

        // Then: 세 Paragraph의 bottom 중 최댓값
        val p1Bounds = layoutEngine.getParagraphBounds(document.sections[0].paragraphs[0])
        val p2Bounds = layoutEngine.getParagraphBounds(document.sections[0].paragraphs[1])
        val p3Bounds = layoutEngine.getParagraphBounds(document.sections[0].paragraphs[2])

        val maxBottom = maxOf(p1Bounds.bottom, p2Bounds.bottom, p3Bounds.bottom)
        assertEquals(maxBottom, totalHeight)
    }

    /**
     * TC7.3: 레이아웃 미계산 시 0 반환
     *
     * 검증:
     * - calculateLayout() 호출 전 문서 높이 = 0
     */
    @Test
    fun `getDocumentHeight should return 0 when layout not calculated`() {
        // Given
        layoutEngine = LayoutEngineImpl()

        // When
        val height = layoutEngine.getDocumentHeight()

        // Then
        assertEquals(0, height)
    }

    // ========================================================================
    // 3.2.4 invalidate() - 2개 TC
    // ========================================================================

    /**
     * TC8.1: layoutValid 플래그 false로 변경
     *
     * 검증:
     * - calculateLayout() 후 layoutValid = true
     * - invalidate() 호출 후 layoutValid = false
     */
    @Test
    fun `invalidate should set layoutValid to false`() {
        // Given
        val document = createSimpleDocument("Hello")
        layoutEngine.calculateLayout(document)
        assertTrue(layoutEngine.isLayoutValid())

        // When
        val paragraph = document.sections[0].paragraphs[0]
        layoutEngine.invalidate(paragraph)

        // Then
        assertFalse(layoutEngine.isLayoutValid())
    }

    /**
     * TC8.2: 여러 번 호출 허용 (idempotent)
     *
     * 검증:
     * - invalidate() 여러 번 호출해도 에러 없음
     * - layoutValid는 false로 유지
     */
    @Test
    fun `invalidate should be idempotent`() {
        // Given
        val document = createSimpleDocument("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: 여러 번 invalidate
        layoutEngine.invalidate(paragraph)
        layoutEngine.invalidate(paragraph)
        layoutEngine.invalidate(paragraph)

        // Then: 에러 없이 실행, layoutValid는 false
        assertFalse(layoutEngine.isLayoutValid())
    }
}
