package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Selection 클래스 단위 테스트
 *
 * 설계 문서: DOCUNOTE-33 Section 6.1
 *
 * 테스트 범위:
 * - 정상 케이스: 유효한 선택 영역 생성
 * - 엣지 케이스: 빈 선택, 역방향 선택, 범위 초과
 * - 메서드 동작: getSelectedText(), contains(), normalize()
 */
class SelectionTest {

    private lateinit var paragraph: Paragraph

    @Before
    fun setup() {
        paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello World"))
    }

    @Test
    fun `create valid selection`() {
        // Given
        val startOffset = 0
        val endOffset = 5

        // When
        val selection = Selection(paragraph, startOffset, endOffset)

        // Then
        assertEquals(paragraph, selection.paragraph)
        assertEquals(startOffset, selection.startOffset)
        assertEquals(endOffset, selection.endOffset)
        assertEquals("Hello", selection.getSelectedText())
        assertEquals(5, selection.length())
        assertFalse(selection.isEmpty())
    }

    @Test
    fun `empty selection`() {
        // Given
        val offset = 3

        // When
        val selection = Selection(paragraph, offset, offset)

        // Then
        assertTrue(selection.isEmpty())
        assertEquals("", selection.getSelectedText())
        assertEquals(0, selection.length())
    }

    @Test
    fun `getSelectedText returns correct substring`() {
        // Given
        val selection = Selection(paragraph, 6, 11)

        // When
        val text = selection.getSelectedText()

        // Then
        assertEquals("World", text)
    }

    /**
     * Note: Selection 생성자는 startOffset > endOffset을 허용하지 않습니다.
     * 역방향 선택의 정규화는 SelectionManager.setSelection()에서 처리됩니다.
     * SelectionManagerImplTest를 참조하세요.
     */

    @Test(expected = IllegalArgumentException::class)
    fun `invalid offset throws exception - negative startOffset`() {
        // When/Then: startOffset < 0 → 예외
        Selection(paragraph, -1, 5)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid offset throws exception - endOffset exceeds length`() {
        // When/Then: endOffset > paragraph.getTextLength() → 예외
        Selection(paragraph, 0, 100)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid offset throws exception - endOffset less than startOffset in constructor`() {
        // When/Then: endOffset < startOffset → 예외
        // Note: normalize()는 수동 호출이므로 생성자에서는 검증해야 함
        Selection(paragraph, 5, 2)
    }

    @Test
    fun `contains offset - within range`() {
        // Given
        val selection = Selection(paragraph, 2, 7)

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
        val selection = Selection(paragraph, 0, paragraph.getTextLength())

        // When/Then
        assertTrue(selection.contains(0))  // start
        assertTrue(selection.contains(5))  // middle
        assertFalse(selection.contains(paragraph.getTextLength())) // end (exclusive)
    }

    @Test
    fun `length returns correct value`() {
        // Given
        val selection1 = Selection(paragraph, 0, 5)
        val selection2 = Selection(paragraph, 6, 11)
        val selection3 = Selection(paragraph, 3, 3)

        // When/Then
        assertEquals(5, selection1.length())
        assertEquals(5, selection2.length())
        assertEquals(0, selection3.length())
    }


    @Test
    fun `multiple runs selection`() {
        // Given: 여러 Run에 걸친 선택
        val multiRunParagraph = Paragraph()
        multiRunParagraph.addElement(Run(text = "Hello "))  // 0-6
        multiRunParagraph.addElement(Run(text = "World"))   // 6-11

        // When: 두 Run에 걸친 선택
        val selection = Selection(multiRunParagraph, 3, 8)

        // Then: Paragraph offset 기반이므로 Run 경계 무관하게 동작
        assertEquals("lo Wo", selection.getSelectedText())
        assertEquals(5, selection.length())
    }

    @Test
    fun `normalize on already normalized selection`() {
        // Given: 이미 정규화된 선택
        val selection = Selection(paragraph, 2, 7)

        // When
        val normalized = selection.normalize()

        // Then: 변경 없음
        assertEquals(selection.startOffset, normalized.startOffset)
        assertEquals(selection.endOffset, normalized.endOffset)
        assertEquals(selection, normalized) // data class equality
    }
}
