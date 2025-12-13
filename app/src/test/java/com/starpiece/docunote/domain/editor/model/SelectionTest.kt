package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Run
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Selection sealed interface 단위 테스트
 *
 * 설계 문서: DOCUNOTE-35 멀티 Paragraph 선택 영역 구현
 *
 * 테스트 범위:
 * - Selection.Single: 단일 Paragraph 선택
 *   - 정상 케이스: 유효한 선택 영역 생성
 *   - 엣지 케이스: 빈 선택, 역방향 선택, 범위 초과
 *   - 메서드 동작: getSelectedText(), contains(), normalize()
 * - Selection.Multi: 멀티 Paragraph 선택
 *   - 정상 케이스: 여러 Paragraph 선택
 *   - getSelectedParagraphs(): 선택된 Paragraph 목록
 *   - getSelectedText(): 모든 Paragraph 텍스트 연결
 */
class SelectionTest : BaseTest() {

    private lateinit var paragraph: Paragraph
    private lateinit var paragraph2: Paragraph
    private lateinit var paragraph3: Paragraph

    @Before
    fun setup() {
        paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello World"))

        paragraph2 = Paragraph()
        paragraph2.addElement(Run(text = "Second Paragraph"))

        paragraph3 = Paragraph()
        paragraph3.addElement(Run(text = "Third Paragraph"))
    }

    // ========== Selection.Single Tests ==========

    @Test
    fun `create valid single selection`() {
        // Given
        val startOffset = 0
        val endOffset = 5

        // When
        val selection = Selection.Single(paragraph, startOffset, endOffset)

        // Then
        assertEquals(paragraph, selection.paragraph)
        assertEquals(startOffset, selection.startOffset)
        assertEquals(endOffset, selection.endOffset)
        assertEquals("Hello", selection.getSelectedText())
        assertEquals(5, selection.length)
        assertFalse(selection.isEmpty)
    }

    @Test
    fun `empty single selection`() {
        // Given
        val offset = 3

        // When
        val selection = Selection.Single(paragraph, offset, offset)

        // Then
        assertTrue(selection.isEmpty)
        assertEquals("", selection.getSelectedText())
        assertEquals(0, selection.length)
    }

    @Test
    fun `getSelectedText returns correct substring`() {
        // Given
        val selection = Selection.Single(paragraph, 6, 11)

        // When
        val text = selection.getSelectedText()

        // Then
        assertEquals("World", text)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid offset throws exception - negative startOffset`() {
        // When/Then: startOffset < 0 → 예외
        Selection.Single(paragraph, -1, 5)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid offset throws exception - endOffset exceeds length`() {
        // When/Then: endOffset > paragraph.getTextLength() → 예외
        Selection.Single(paragraph, 0, 100)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid offset throws exception - endOffset less than startOffset in constructor`() {
        // When/Then: endOffset < startOffset → 예외
        Selection.Single(paragraph, 5, 2)
    }

    @Test
    fun `contains offset - within range`() {
        // Given
        val selection = Selection.Single(paragraph, 2, 7)

        // When/Then
        assertTrue(selection.contains(2))  // inclusive
        assertTrue(selection.contains(5))  // within range
        assertFalse(selection.contains(7)) // exclusive
        assertFalse(selection.contains(10)) // out of range
        assertFalse(selection.contains(0)) // before range
    }

    @Test
    fun `contains offset - edge cases`() {
        // Given
        val selection = Selection.Single(paragraph, 0, paragraph.getTextLength())

        // When/Then
        assertTrue(selection.contains(0))  // start
        assertTrue(selection.contains(5))  // middle
        assertFalse(selection.contains(paragraph.getTextLength())) // end (exclusive)
    }

    @Test
    fun `length returns correct value`() {
        // Given
        val selection1 = Selection.Single(paragraph, 0, 5)
        val selection2 = Selection.Single(paragraph, 6, 11)
        val selection3 = Selection.Single(paragraph, 3, 3)

        // When/Then
        assertEquals(5, selection1.length)
        assertEquals(5, selection2.length)
        assertEquals(0, selection3.length)
    }

    @Test
    fun `multiple runs selection`() {
        // Given: 여러 Run에 걸친 선택
        val multiRunParagraph = Paragraph()
        multiRunParagraph.addElement(Run(text = "Hello "))  // 0-6
        multiRunParagraph.addElement(Run(text = "World"))   // 6-11

        // When: 두 Run에 걸친 선택
        val selection = Selection.Single(multiRunParagraph, 3, 8)

        // Then: Paragraph offset 기반이므로 Run 경계 무관하게 동작
        assertEquals("lo Wo", selection.getSelectedText())
        assertEquals(5, selection.length)
    }

    @Test
    fun `normalize on already normalized selection`() {
        // Given: 이미 정규화된 선택
        val selection = Selection.Single(paragraph, 2, 7)

        // When
        val normalized = selection.normalize()

        // Then: 변경 없음
        assertEquals(selection.startOffset, normalized.startOffset)
        assertEquals(selection.endOffset, normalized.endOffset)
        assertEquals(selection, normalized) // data class equality
    }

    // ========== Selection.Multi Tests ==========

    @Test
    fun `create valid multi selection`() {
        // Given
        val paragraphs = listOf(paragraph, paragraph2, paragraph3)

        // When
        val selection = Selection.Multi(
            startParagraph = paragraph,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 6,
            documentParagraphs = paragraphs
        )

        // Then
        assertEquals(paragraph, selection.startParagraph)
        assertEquals(0, selection.startOffset)
        assertEquals(paragraph2, selection.endParagraph)
        assertEquals(6, selection.endOffset)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `multi selection requires different paragraphs`() {
        // When/Then: startParagraph == endParagraph → 예외
        // Use Selection.Single instead
        Selection.Multi(
            startParagraph = paragraph,
            startOffset = 0,
            endParagraph = paragraph,
            endOffset = 5,
            documentParagraphs = listOf(paragraph)
        )
    }

    @Test
    fun `multi selection getSelectedParagraphs`() {
        // Given
        val paragraphs = listOf(paragraph, paragraph2, paragraph3)
        val selection = Selection.Multi(
            startParagraph = paragraph,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 6,
            documentParagraphs = paragraphs
        )

        // When
        val selected = selection.getSelectedParagraphs()

        // Then: paragraph와 paragraph2 모두 포함
        assertEquals(2, selected.size)
        assertEquals(paragraph, selected[0])
        assertEquals(paragraph2, selected[1])
    }

    @Test
    fun `multi selection getSelectedText from first paragraph partial`() {
        // Given
        val paragraphs = listOf(paragraph, paragraph2, paragraph3)
        // paragraph = "Hello World" (11 chars)
        // paragraph2 = "Second Paragraph" (16 chars)
        val selection = Selection.Multi(
            startParagraph = paragraph,
            startOffset = 6,   // startOffset=6: "World" (chars 6-11)
            endParagraph = paragraph2,
            endOffset = 7,     // endOffset=7: "Second " (chars 0-7)
            documentParagraphs = paragraphs
        )

        // When
        val text = selection.getSelectedText()

        // Then
        // "World" (from first paragraph offset 6-11) + "\n" + "Second " (from second paragraph offset 0-7)
        assertEquals("World\nSecond ", text)
    }

    @Test
    fun `multi selection getSelectedText all paragraphs`() {
        // Given
        val paragraphs = listOf(paragraph, paragraph2, paragraph3)
        val selection = Selection.Multi(
            startParagraph = paragraph,
            startOffset = 0,
            endParagraph = paragraph3,
            endOffset = 5,
            documentParagraphs = paragraphs
        )

        // When
        val text = selection.getSelectedText()

        // Then
        // "Hello World" (full first) + "\n" + "Second Paragraph" (full second) + "\n" + "Third" (partial third)
        assertEquals("Hello World\nSecond Paragraph\nThird", text)
    }

    @Test
    fun `multi selection getSelectedParagraphs with reverse order`() {
        // Given: paragraphs가 역순 배치 (paragraph3, paragraph2, paragraph)
        val paragraphs = listOf(paragraph3, paragraph2, paragraph)
        val selection = Selection.Multi(
            startParagraph = paragraph,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 6,
            documentParagraphs = paragraphs
        )

        // When
        val selected = selection.getSelectedParagraphs()

        // Then: 문서 순서대로 반환 (paragraph2 먼저, 그 다음 paragraph)
        assertEquals(2, selected.size)
        assertEquals(paragraph2, selected[0])
        assertEquals(paragraph, selected[1])
    }

    @Test
    fun `multi selection getSelectedParagraphs not found`() {
        // Given: documentParagraphs에 없는 Paragraph로 선택
        val otherParagraph = Paragraph()
        otherParagraph.addElement(Run(text = "Other"))

        val selection = Selection.Multi(
            startParagraph = paragraph,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 6,
            documentParagraphs = listOf(otherParagraph, paragraph3)  // paragraph 없음
        )

        // When
        val selected = selection.getSelectedParagraphs()

        // Then: 빈 리스트 반환
        assertTrue(selected.isEmpty())
    }
}
