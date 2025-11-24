package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.Selection as SelectionModel
import com.starpiece.docunote.domain.layout.model.Rectangle2D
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
 *
 * DOCUNOTE-90 Stage 25: setSelection() deprecated, 테스트에서는 계속 사용
 */
@Suppress("DEPRECATION")
class SelectionManagerImplTest : BaseTest() {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var selectionManager: SelectionManagerImpl
    private lateinit var paragraph: Paragraph
    private lateinit var section: Section

    @Before
    fun setup() {
        // 명시적 stub으로 TextEditorEngine mock 생성 (relaxUnitFun = true)
        textEditorEngine = mockk<TextEditorEngine>(relaxUnitFun = true)
        val logger = mockk<Logger>(relaxUnitFun = true)
        selectionManager = SelectionManagerImpl(textEditorEngine, logger = logger)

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

    // ========== State Machine Transitions Tests (15개 TC) ==========
    // 참고: DOCUNOTE-67 Section 3.3 - SelectionManagerImpl 테스트 확장

    // ========== 3.3.1 State Machine Transitions - 12개 TC ==========

    /**
     * TC9.1: None → Range (정상 전이)
     */
    @Test
    fun `transitionToRange should transition from None to Range`() {
        // Given: None 상태 (초기 상태)
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)

        // When
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)

        // Then: Range 상태
        val state = selectionManager.selectionState.value
        assertTrue(state is com.starpiece.docunote.ui.selection.SelectionState.Range)
        assertEquals(0, (state as com.starpiece.docunote.ui.selection.SelectionState.Range).start)
        assertEquals(5, state.end)
    }

    /**
     * TC9.2: transitionToRange - start == end auto-routing to None
     */
    @Test
    fun `transitionToRange should auto-route to None when start equals end`() {
        // Given: None 상태
        val bounds = Rectangle2D(0f, 0f, 0f, 20f)

        // When: start == end (Defense in Depth)
        selectionManager.transitionToRange(paragraph, 3, 3, bounds)

        // Then: None 상태로 자동 라우팅
        val state = selectionManager.selectionState.value
        assertTrue(state is com.starpiece.docunote.ui.selection.SelectionState.None)
    }

    /**
     * TC9.3: transitionToRange - start > end 예외
     */
    @Test(expected = IllegalArgumentException::class)
    fun `transitionToRange should throw exception when start greater than end`() {
        // Given
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)

        // When/Then: IllegalArgumentException
        selectionManager.transitionToRange(paragraph, 5, 3, bounds)
    }

    /**
     * TC9.4: Range → Hidden (Handle Drag 시작)
     */
    @Test
    fun `transitionToHidden should preserve range when transitioning from Range`() {
        // Given: Range 상태
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)

        // When
        selectionManager.transitionToHidden()

        // Then: Hidden 상태, previousRange 보존
        val state = selectionManager.selectionState.value
        assertTrue(state is com.starpiece.docunote.ui.selection.SelectionState.Hidden)
        val previousRange = (state as com.starpiece.docunote.ui.selection.SelectionState.Hidden).previousRange
        assertEquals(0, previousRange.start)
        assertEquals(5, previousRange.end)
    }

    /**
     * TC9.5: Hidden → Range (Handle Drag 완료, start != end)
     */
    @Test
    fun `transitionFromHidden should transition to Range when finalStart not equals finalEnd`() {
        // Given: Hidden 상태
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)
        selectionManager.transitionToHidden()

        // When: Handle drag 완료, 새 범위 (6, 11)
        val newBounds = Rectangle2D(60f, 0f, 110f, 20f)
        selectionManager.transitionFromHidden(paragraph, 6, 11, newBounds)

        // Then: Range 상태로 전이
        val state = selectionManager.selectionState.value
        assertTrue(state is com.starpiece.docunote.ui.selection.SelectionState.Range)
        assertEquals(6, (state as com.starpiece.docunote.ui.selection.SelectionState.Range).start)
        assertEquals(11, state.end)
    }

    /**
     * TC9.6: Hidden → None (Handle Drag 완료, start == end)
     */
    @Test
    fun `transitionFromHidden should transition to None when finalStart equals finalEnd`() {
        // Given: Hidden 상태
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)
        selectionManager.transitionToHidden()

        // When: Handle drag 완료, 빈 선택 (3, 3)
        selectionManager.transitionFromHidden(paragraph, 3, 3, Rectangle2D.EMPTY)

        // Then: None 상태로 전이
        val state = selectionManager.selectionState.value
        assertTrue(state is com.starpiece.docunote.ui.selection.SelectionState.None)
    }

    /**
     * TC9.7: Range → None (Tap outside)
     */
    @Test
    fun `transitionToNone should transition from Range to None on tap outside`() {
        // Given: Range 상태
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)

        // When: Tap outside
        selectionManager.transitionToNone("Tap outside")

        // Then: None 상태
        val state = selectionManager.selectionState.value
        assertTrue(state is com.starpiece.docunote.ui.selection.SelectionState.None)
    }

    /**
     * TC9.8: Hidden → None (Text Change)
     */
    @Test
    fun `transitionToNone should transition from Hidden to None on text change`() {
        // Given: Hidden 상태
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)
        selectionManager.transitionToHidden()

        // When: Text Change
        selectionManager.transitionToNone("Text Change")

        // Then: None 상태
        val state = selectionManager.selectionState.value
        assertTrue(state is com.starpiece.docunote.ui.selection.SelectionState.None)
    }

    /**
     * TC9.9: None → None (중복 전이, no-op)
     */
    @Test
    fun `transitionToNone should be no-op when already in None state`() {
        // Given: None 상태 (초기 상태)
        val initialState = selectionManager.selectionState.value
        assertTrue(initialState is com.starpiece.docunote.ui.selection.SelectionState.None)

        // When: transitionToNone 호출
        selectionManager.transitionToNone("Redundant call")

        // Then: 여전히 None 상태, 상태 변화 없음
        val finalState = selectionManager.selectionState.value
        assertTrue(finalState is com.starpiece.docunote.ui.selection.SelectionState.None)
        assertEquals(initialState, finalState)
    }

    /**
     * TC9.10: Invalid transition warning (None → Hidden)
     */
    @Test
    fun `transitionToHidden should warn and ignore when transitioning from None`() {
        // Given: None 상태 (초기 상태)
        val initialState = selectionManager.selectionState.value
        assertTrue(initialState is com.starpiece.docunote.ui.selection.SelectionState.None)

        // When: transitionToHidden 호출 (invalid transition)
        selectionManager.transitionToHidden()

        // Then: 여전히 None 상태 (전이 무시됨)
        val finalState = selectionManager.selectionState.value
        assertTrue(finalState is com.starpiece.docunote.ui.selection.SelectionState.None)
    }

    /**
     * TC9.11: Paragraph 컨텍스트 저장 확인
     */
    @Test
    fun `transitionToRange should save paragraph context`() {
        // Given: None 상태
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)

        // When: Range 전이
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)

        // Then: currentParagraph 저장 확인 (getSelection을 통해 검증)
        val selection = selectionManager.getSelection()
        assertNotNull(selection)
        assertEquals(paragraph, selection?.paragraph)
    }

    /**
     * TC9.12: Paragraph 컨텍스트 정리 확인 (None 전이 시)
     */
    @Test
    fun `transitionToNone should clear paragraph context`() {
        // Given: Range 상태
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)
        assertNotNull(selectionManager.getSelection())

        // When: None 전이
        selectionManager.transitionToNone("Clear selection")

        // Then: currentParagraph 정리 확인
        val selection = selectionManager.getSelection()
        assertNull(selection)
    }

    // ========== 3.3.2 State Query Methods - 3개 TC ==========

    /**
     * TC10.1: shouldShowContextMenu
     */
    @Test
    fun `shouldShowContextMenu should return true only for Range state`() {
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)

        // None 상태
        assertFalse(selectionManager.shouldShowContextMenu())

        // Range 상태
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)
        assertTrue(selectionManager.shouldShowContextMenu())

        // Hidden 상태
        selectionManager.transitionToHidden()
        assertFalse(selectionManager.shouldShowContextMenu())

        // None 상태 (다시 전이)
        selectionManager.transitionToNone()
        assertFalse(selectionManager.shouldShowContextMenu())
    }

    /**
     * TC10.2: shouldShowSelectionHandles
     */
    @Test
    fun `shouldShowSelectionHandles should return true for Range and Hidden states`() {
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)

        // None 상태
        assertFalse(selectionManager.shouldShowSelectionHandles())

        // Range 상태
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)
        assertTrue(selectionManager.shouldShowSelectionHandles())

        // Hidden 상태 (임시로 handles 숨김이지만 메서드는 true 반환 - UI 책임)
        selectionManager.transitionToHidden()
        assertTrue(selectionManager.shouldShowSelectionHandles())

        // None 상태 (다시 전이)
        selectionManager.transitionToNone()
        assertFalse(selectionManager.shouldShowSelectionHandles())
    }

    /**
     * TC10.3: getActiveRange
     */
    @Test
    fun `getActiveRange should return Range info for Range and Hidden states`() {
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)

        // None 상태
        assertNull(selectionManager.getActiveRange())

        // Range 상태
        selectionManager.transitionToRange(paragraph, 0, 5, bounds)
        val range1 = selectionManager.getActiveRange()
        assertNotNull(range1)
        assertEquals(0, range1!!.start)
        assertEquals(5, range1.end)

        // Hidden 상태 (previousRange 반환)
        selectionManager.transitionToHidden()
        val range2 = selectionManager.getActiveRange()
        assertNotNull(range2)
        assertEquals(0, range2!!.start)
        assertEquals(5, range2.end)

        // None 상태 (다시 전이)
        selectionManager.transitionToNone()
        assertNull(selectionManager.getActiveRange())
    }
}
