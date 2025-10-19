package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.Selection as SelectionModel
import io.mockk.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * SelectionManagerImpl 단위 테스트
 *
 * 설계 문서: DOCUNOTE-33 Section 6.1
 *
 * 테스트 범위:
 * - setSelection(), clearSelection() 동작
 * - deleteSelection() - TextEditorEngine.deleteRange() 호출
 * - copySelection() - 텍스트 추출
 * - pasteAtSelection() - 삭제 후 삽입
 * - applyFormatToSelection() - TextEditorEngine.applyFormatToRange() 호출
 */
class SelectionManagerImplTest {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var selectionManager: SelectionManager
    private lateinit var paragraph: Paragraph
    private lateinit var section: Section

    @Before
    fun setup() {
        textEditorEngine = mockk<TextEditorEngine>(relaxed = true)
        selectionManager = SelectionManagerImpl(textEditorEngine)

        // Paragraph 설정
        paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello World"))

        // Section 설정
        section = Section()
        paragraph.parentSection = section
    }

    @Test
    fun `setSelection creates valid selection`() {
        // When
        selectionManager.setSelection(paragraph, 0, 5)

        // Then
        val selection = selectionManager.getSelection()
        assertNotNull(selection)
        assertEquals(paragraph, selection?.paragraph)
        assertEquals(0, selection?.startOffset)
        assertEquals(5, selection?.endOffset)
        assertEquals("Hello", selection?.getSelectedText())
    }

    @Test
    fun `setSelection normalizes reverse selection`() {
        // When: 역방향 선택
        selectionManager.setSelection(paragraph, 5, 0)

        // Then: 자동 정규화
        val selection = selectionManager.getSelection()
        assertEquals(0, selection?.startOffset)
        assertEquals(5, selection?.endOffset)
    }

    @Test
    fun `clearSelection removes selection`() {
        // Given
        selectionManager.setSelection(paragraph, 0, 5)
        assertNotNull(selectionManager.getSelection())

        // When
        selectionManager.clearSelection()

        // Then
        assertNull(selectionManager.getSelection())
        assertFalse(selectionManager.hasSelection())
    }

    @Test
    fun `hasSelection returns true for non-empty selection`() {
        // Given
        selectionManager.setSelection(paragraph, 0, 5)

        // When/Then
        assertTrue(selectionManager.hasSelection())
    }

    @Test
    fun `hasSelection returns false for empty selection`() {
        // Given: 빈 선택 (startOffset == endOffset)
        selectionManager.setSelection(paragraph, 3, 3)

        // When/Then
        assertFalse(selectionManager.hasSelection())
    }

    @Test
    fun `hasSelection returns false when no selection`() {
        // Given: 선택 없음
        selectionManager.clearSelection()

        // When/Then
        assertFalse(selectionManager.hasSelection())
    }

    @Test
    fun `deleteSelection calls TextEditorEngine deleteRange`() {
        // Given
        selectionManager.setSelection(paragraph, 0, 5)

        // When
        val result = selectionManager.deleteSelection()

        // Then
        assertTrue(result)
        verify(exactly = 1) {
            textEditorEngine.deleteRange(paragraph, 0, 5)
        }
        assertNull(selectionManager.getSelection()) // 선택 해제
    }

    @Test
    fun `deleteSelection moves cursor to start position`() {
        // Given
        selectionManager.setSelection(paragraph, 0, 5)

        // When
        selectionManager.deleteSelection()

        // Then
        verify(exactly = 1) {
            textEditorEngine.setCursorPosition(
                match { it.paragraph == paragraph && it.offset == 0 }
            )
        }
    }

    @Test
    fun `deleteSelection returns false when no selection`() {
        // Given: 선택 없음
        selectionManager.clearSelection()

        // When
        val result = selectionManager.deleteSelection()

        // Then
        assertFalse(result)
        verify(exactly = 0) {
            textEditorEngine.deleteRange(any(), any(), any())
        }
    }

    @Test
    fun `deleteSelection returns false for empty selection`() {
        // Given: 빈 선택
        selectionManager.setSelection(paragraph, 3, 3)

        // When
        val result = selectionManager.deleteSelection()

        // Then
        assertFalse(result)
        verify(exactly = 0) {
            textEditorEngine.deleteRange(any(), any(), any())
        }
    }

    @Test
    fun `copySelection returns selected text`() {
        // Given
        selectionManager.setSelection(paragraph, 6, 11)

        // When
        val copied = selectionManager.copySelection()

        // Then
        assertEquals("World", copied)
    }

    @Test
    fun `copySelection returns null when no selection`() {
        // Given
        selectionManager.clearSelection()

        // When
        val copied = selectionManager.copySelection()

        // Then
        assertNull(copied)
    }

    @Test
    fun `copySelection returns null for empty selection`() {
        // Given
        selectionManager.setSelection(paragraph, 3, 3)

        // When
        val copied = selectionManager.copySelection()

        // Then
        assertNull(copied)
    }

    @Test
    fun `pasteAtSelection deletes selection then inserts`() {
        // Given
        selectionManager.setSelection(paragraph, 0, 5)

        // When
        selectionManager.pasteAtSelection("Hi")

        // Then
        // 1. deleteRange 호출
        verify(exactly = 1) {
            textEditorEngine.deleteRange(paragraph, 0, 5)
        }
        // 2. insertText 호출
        verify(exactly = 1) {
            textEditorEngine.insertText("Hi")
        }
    }

    @Test
    fun `pasteAtSelection without selection just inserts at cursor`() {
        // Given: 선택 없음
        selectionManager.clearSelection()

        // When
        selectionManager.pasteAtSelection("Hello")

        // Then
        verify(exactly = 0) {
            textEditorEngine.deleteRange(any(), any(), any())
        }
        verify(exactly = 1) {
            textEditorEngine.insertText("Hello")
        }
    }

    @Test
    fun `applyFormatToSelection calls TextEditorEngine applyFormatToRange`() {
        // Given
        selectionManager.setSelection(paragraph, 0, 5)
        val format = TextFormat(bold = true)

        // When
        val result = selectionManager.applyFormatToSelection(format)

        // Then
        assertTrue(result)
        verify(exactly = 1) {
            textEditorEngine.applyFormatToRange(paragraph, 0, 5, format)
        }
    }

    @Test
    fun `applyFormatToSelection returns false when no selection`() {
        // Given
        selectionManager.clearSelection()
        val format = TextFormat(bold = true)

        // When
        val result = selectionManager.applyFormatToSelection(format)

        // Then
        assertFalse(result)
        verify(exactly = 0) {
            textEditorEngine.applyFormatToRange(any(), any(), any(), any())
        }
    }

    @Test
    fun `applyFormatToSelection returns false for empty selection`() {
        // Given
        selectionManager.setSelection(paragraph, 3, 3)
        val format = TextFormat(bold = true)

        // When
        val result = selectionManager.applyFormatToSelection(format)

        // Then
        assertFalse(result)
        verify(exactly = 0) {
            textEditorEngine.applyFormatToRange(any(), any(), any(), any())
        }
    }

    @Test
    fun `multiple operations on same selection`() {
        // Given
        selectionManager.setSelection(paragraph, 0, 5)

        // When: 복사 → 서식 적용
        val copied = selectionManager.copySelection()
        val format = TextFormat(italic = true)
        val formatResult = selectionManager.applyFormatToSelection(format)

        // Then
        assertEquals("Hello", copied)
        assertTrue(formatResult)
        verify(exactly = 1) {
            textEditorEngine.applyFormatToRange(paragraph, 0, 5, format)
        }
    }

    @Test
    fun `selection persists across operations`() {
        // Given
        selectionManager.setSelection(paragraph, 0, 5)

        // When: 여러 연산 수행 (삭제는 선택 해제)
        selectionManager.copySelection()
        val selection1 = selectionManager.getSelection()

        selectionManager.applyFormatToSelection(TextFormat(bold = true))
        val selection2 = selectionManager.getSelection()

        // Then: 삭제 전까지 선택 유지
        assertNotNull(selection1)
        assertNotNull(selection2)
        assertEquals(selection1, selection2)
    }
}
