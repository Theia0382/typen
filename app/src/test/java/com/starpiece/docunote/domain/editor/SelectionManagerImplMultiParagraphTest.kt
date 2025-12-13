package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.model.Selection
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * SelectionManager 멀티 Paragraph 선택 테스트 (DOCUNOTE-35 Stage 5)
 *
 * 신규 메서드 테스트:
 * - getSelectionV2(): Single/Multi 선택 반환
 * - setSelectionMulti(): 멀티 선택 설정
 * - isMultiParagraphSelection(): 멀티 선택 여부
 * - getSelectedParagraphs(): 선택된 Paragraph 목록
 */
class SelectionManagerImplMultiParagraphTest {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var logger: Logger
    private lateinit var selectionManager: SelectionManagerImpl

    // 테스트 데이터
    private lateinit var section: Section
    private lateinit var paragraph1: Paragraph
    private lateinit var paragraph2: Paragraph
    private lateinit var paragraph3: Paragraph
    private lateinit var allParagraphs: List<Paragraph>

    @Before
    fun setUp() {
        textEditorEngine = mockk(relaxed = true)
        logger = mockk(relaxed = true)
        selectionManager = SelectionManagerImpl(textEditorEngine, null, logger)

        // 테스트용 Paragraph 생성
        section = Section()
        paragraph1 = Paragraph(id = "para1")
        paragraph2 = Paragraph(id = "para2")
        paragraph3 = Paragraph(id = "para3")

        // Run 추가
        paragraph1.addElement(Run(text = "Hello World"))
        paragraph2.addElement(Run(text = "Kotlin Test"))
        paragraph3.addElement(Run(text = "Android App"))

        // Section에 Paragraph 추가
        section.addParagraph(paragraph1)
        section.addParagraph(paragraph2)
        section.addParagraph(paragraph3)

        allParagraphs = listOf(paragraph1, paragraph2, paragraph3)
    }

    // ========== getSelectionV2() 테스트 ==========

    @Test
    fun testGetSelectionV2WithoutSelection() {
        // 선택 없음
        val selection = selectionManager.getSelectionV2()
        assertNull(selection)
    }

    @Test
    fun testGetSelectionV2WithSingleSelection() {
        // 단일 선택 설정
        val bounds = Rectangle2D(10f, 20f, 100f, 30f)
        selectionManager.transitionToRange(paragraph1, 0, 5, bounds)

        // getSelectionV2() 호출
        val selection = selectionManager.getSelectionV2()
        assertNotNull(selection)
        assertTrue(selection is Selection.Single)
        assertEquals(selection.startOffset, 0)
        assertEquals(selection.endOffset, 5)
        assertEquals(selection.paragraph, paragraph1)
    }

    @Test
    fun testGetSelectionV2WithMultiSelection() {
        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 5,
            endParagraph = paragraph2,
            endOffset = 6,
            documentParagraphs = allParagraphs
        )

        // getSelectionV2() 호출
        val selection = selectionManager.getSelectionV2()
        assertNotNull(selection)
        assertTrue(selection is Selection.Multi)
        assertEquals(selection.startParagraph, paragraph1)
        assertEquals(selection.endParagraph, paragraph2)
        assertEquals(selection.startOffset, 5)
        assertEquals(selection.endOffset, 6)
    }

    // ========== setSelectionMulti() 테스트 ==========

    @Test
    fun testSetSelectionMulti() {
        // 멀티 선택 설정 전 Paragraph 텍스트 검증
        assertEquals("Hello World", paragraph1.getText(), "paragraph1 should have correct text")
        assertEquals("Kotlin Test", paragraph2.getText(), "paragraph2 should have correct text")
        assertEquals("Android App", paragraph3.getText(), "paragraph3 should have correct text")

        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 2,
            endParagraph = paragraph3,
            endOffset = 4,
            documentParagraphs = allParagraphs
        )

        // 멀티 선택 활성화 확인
        assertTrue(selectionManager.isMultiParagraphSelection())

        // getSelectionV2() 반환값 확인
        val selection = selectionManager.getSelectionV2()
        assertTrue(selection is Selection.Multi)
        assertEquals(selection.startOffset, 2)
        assertEquals(selection.endOffset, 4)
    }

    @Test
    fun testSetSelectionMultiValidation() {
        // 같은 Paragraph로 멀티 선택 설정 시 오류
        val exception = try {
            selectionManager.setSelectionMulti(
                startParagraph = paragraph1,
                startOffset = 0,
                endParagraph = paragraph1,  // 같은 Paragraph
                endOffset = 5,
                documentParagraphs = allParagraphs
            )
            null
        } catch (e: Exception) {
            e
        }

        assertNotNull(exception, "Multi selection requires different paragraphs")
    }

    @Test
    fun testSetSelectionMultiNegativeOffsets() {
        // 음수 offset 검증
        val exception = try {
            selectionManager.setSelectionMulti(
                startParagraph = paragraph1,
                startOffset = -1,  // 음수
                endParagraph = paragraph2,
                endOffset = 5,
                documentParagraphs = allParagraphs
            )
            null
        } catch (e: Exception) {
            e
        }

        assertNotNull(exception, "startOffset must be non-negative")
    }

    // ========== isMultiParagraphSelection() 테스트 ==========

    @Test
    fun testIsMultiParagraphSelectionWithoutSelection() {
        assertFalse(selectionManager.isMultiParagraphSelection())
    }

    @Test
    fun testIsMultiParagraphSelectionWithSingleSelection() {
        // 단일 선택 설정
        val bounds = Rectangle2D(10f, 20f, 100f, 30f)
        selectionManager.transitionToRange(paragraph1, 0, 5, bounds)

        assertFalse(selectionManager.isMultiParagraphSelection())
    }

    @Test
    fun testIsMultiParagraphSelectionWithMultiSelection() {
        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 5,
            documentParagraphs = allParagraphs
        )

        assertTrue(selectionManager.isMultiParagraphSelection())
    }

    @Test
    fun testIsMultiParagraphSelectionAfterClear() {
        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 5,
            documentParagraphs = allParagraphs
        )

        // 선택 해제
        selectionManager.clearSelection()

        assertFalse(selectionManager.isMultiParagraphSelection())
    }

    // ========== getSelectedParagraphs() 테스트 ==========

    @Test
    fun testGetSelectedParagraphsWithoutSelection() {
        val paragraphs = selectionManager.getSelectedParagraphs()
        assertTrue(paragraphs.isEmpty())
    }

    @Test
    fun testGetSelectedParagraphsWithSingleSelection() {
        // 단일 선택 설정
        val bounds = Rectangle2D(10f, 20f, 100f, 30f)
        selectionManager.transitionToRange(paragraph2, 0, 5, bounds)

        val paragraphs = selectionManager.getSelectedParagraphs()
        assertEquals(paragraphs.size, 1)
        assertEquals(paragraphs[0], paragraph2)
    }

    @Test
    fun testGetSelectedParagraphsWithMultiSelection() {
        // 멀티 선택: paragraph1 → paragraph3
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph3,
            endOffset = 5,
            documentParagraphs = allParagraphs
        )

        val paragraphs = selectionManager.getSelectedParagraphs()
        assertEquals(paragraphs.size, 3)
        assertEquals(paragraphs[0], paragraph1)
        assertEquals(paragraphs[1], paragraph2)
        assertEquals(paragraphs[2], paragraph3)
    }

    @Test
    fun testGetSelectedParagraphsWithMultiSelectionPartial() {
        // 멀티 선택: paragraph1 → paragraph2
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 5,
            endParagraph = paragraph2,
            endOffset = 6,
            documentParagraphs = allParagraphs
        )

        val paragraphs = selectionManager.getSelectedParagraphs()
        assertEquals(paragraphs.size, 2)
        assertEquals(paragraphs[0], paragraph1)
        assertEquals(paragraphs[1], paragraph2)
    }

    // ========== 통합 테스트 ==========

    @Test
    fun testMultiSelectionClear() {
        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 5,
            documentParagraphs = allParagraphs
        )

        assertTrue(selectionManager.isMultiParagraphSelection())
        assertTrue(selectionManager.hasSelection())

        // 선택 해제
        selectionManager.clearSelection()

        assertFalse(selectionManager.isMultiParagraphSelection())
        assertFalse(selectionManager.hasSelection())
        assertNull(selectionManager.getSelectionV2())
    }

    @Test
    fun testSwitchFromSingleToMultiSelection() {
        // 단일 선택 설정
        val bounds = Rectangle2D(10f, 20f, 100f, 30f)
        selectionManager.transitionToRange(paragraph1, 0, 5, bounds)

        assertFalse(selectionManager.isMultiParagraphSelection())
        val singleSelection = selectionManager.getSelectionV2()
        assertTrue(singleSelection is Selection.Single)

        // 멀티 선택으로 전환
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 5,
            documentParagraphs = allParagraphs
        )

        assertTrue(selectionManager.isMultiParagraphSelection())
        val multiSelection = selectionManager.getSelectionV2()
        assertTrue(multiSelection is Selection.Multi)
    }

    @Test
    fun testSelectionStateAfterMultiSelection() {
        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 2,
            endParagraph = paragraph2,
            endOffset = 8,
            documentParagraphs = allParagraphs
        )

        // State Machine Range 상태 확인
        val state = selectionManager.selectionState.value
        assertTrue(state is SelectionState.Range)
        assertEquals((state as SelectionState.Range).start, 2)
        assertEquals(state.end, 8)
    }

    @Test
    fun testMultiSelectionSelectedText() {
        // 멀티 선택 설정
        // paragraph1: "Hello World" (11자), paragraph2: "Kotlin Test" (11자)
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 6,  // "World" 부터
            endParagraph = paragraph2,
            endOffset = 6,    // "Kotli" 까지
            documentParagraphs = allParagraphs
        )

        val selection = selectionManager.getSelectionV2()
        assertTrue(selection is Selection.Multi)

        // 선택된 텍스트 확인
        val selectedText = selection.getSelectedText()
        // 텍스트가 비어있지 않은지 확인
        assertTrue(selectedText.isNotEmpty(), "Selected text should not be empty")
    }

    // ========== DOCUNOTE-35 Stage 6: 멀티 Paragraph 편집 연산 테스트 ==========

    // ========== copyMultiSelection() 테스트 ==========

    @Test
    fun testCopyMultiSelectionWithoutSelection() {
        val copied = selectionManager.copyMultiSelection()
        assertNull(copied)
    }

    @Test
    fun testCopyMultiSelectionSimple() {
        // paragraph1: "Hello World" (11자), paragraph2: "Kotlin Test" (11자)
        // 선택: paragraph1[6] ~ paragraph2[6]
        // 기대: "World\nKotli"
        assertEquals("Hello World", paragraph1.getText(), "paragraph1 text should be 'Hello World'")
        assertEquals("Kotlin Test", paragraph2.getText(), "paragraph2 text should be 'Kotlin Test'")

        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 6,  // "World" 이후부터
            endParagraph = paragraph2,
            endOffset = 6,    // "Kotli"까지
            documentParagraphs = allParagraphs
        )

        val copied = selectionManager.copyMultiSelection()
        assertNotNull(copied)
        assertTrue(copied.contains("World"), "Should contain 'World'")
        assertTrue(copied.contains("Kotli"), "Should contain 'Kotli'")
        assertTrue(copied.contains("\n"), "Should contain newline")
    }

    @Test
    fun testCopyMultiSelectionFull() {
        // paragraph1 전체 + paragraph2 전체
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 11,  // 전체
            documentParagraphs = allParagraphs
        )

        val copied = selectionManager.copyMultiSelection()
        assertNotNull(copied)
        assertEquals(copied, "Hello World\nKotlin Test")
    }

    @Test
    fun testCopyMultiSelectionMultipleParagraphs() {
        // paragraph1[6] ~ paragraph3[3]
        // 기대: "World\nKotlin Test\nAnd"
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 6,
            endParagraph = paragraph3,
            endOffset = 3,
            documentParagraphs = allParagraphs
        )

        val copied = selectionManager.copyMultiSelection()
        assertNotNull(copied)
        assertTrue(copied.contains("World"), "Should contain 'World'")
        assertTrue(copied.contains("Kotlin Test"), "Should contain full paragraph2")
        assertTrue(copied.contains("And"), "Should contain 'And'")
    }

    // ========== getSelectedTextV2() 테스트 ==========

    @Test
    fun testGetSelectedTextV2WithoutSelection() {
        val text = selectionManager.getSelectedTextV2()
        assertNull(text)
    }

    @Test
    fun testGetSelectedTextV2WithSingleSelection() {
        // 단일 선택
        val bounds = Rectangle2D(10f, 20f, 100f, 30f)
        selectionManager.transitionToRange(paragraph1, 0, 5, bounds)

        val text = selectionManager.getSelectedTextV2()
        assertNotNull(text)
        assertEquals(text, "Hello")
    }

    @Test
    fun testGetSelectedTextV2WithMultiSelection() {
        // 멀티 선택
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 6,
            endParagraph = paragraph2,
            endOffset = 6,
            documentParagraphs = allParagraphs
        )

        val text = selectionManager.getSelectedTextV2()
        assertNotNull(text)
        assertTrue(text.contains("World"), "Should contain 'World'")
        assertTrue(text.contains("Kotli"), "Should contain 'Kotli'")
    }

    // ========== applyFormatToMultiSelection() 테스트 ==========

    @Test
    fun testApplyFormatToMultiSelectionWithoutSelection() {
        val format = com.starpiece.docunote.domain.document.model.TextFormat(bold = true)
        val success = selectionManager.applyFormatToMultiSelection(format)
        assertFalse(success)
    }

    @Test
    fun testApplyFormatToMultiSelectionSimple() {
        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 11,
            documentParagraphs = allParagraphs
        )

        // 서식 적용
        val format = com.starpiece.docunote.domain.document.model.TextFormat(bold = true)
        val success = selectionManager.applyFormatToMultiSelection(format)
        assertTrue(success)

        // TextEditorEngine에 applyFormatToRange 호출 확인
        verify(exactly = 2) { textEditorEngine.applyFormatToRange(any(), any(), any(), any()) }
    }

    @Test
    fun testApplyFormatToMultiSelectionMultipleParagraphs() {
        // 멀티 선택: 3개 Paragraph
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 5,
            endParagraph = paragraph3,
            endOffset = 5,
            documentParagraphs = allParagraphs
        )

        val format = com.starpiece.docunote.domain.document.model.TextFormat(italic = true)
        val success = selectionManager.applyFormatToMultiSelection(format)
        assertTrue(success)

        // 3개 Paragraph에 각각 적용
        verify(exactly = 3) { textEditorEngine.applyFormatToRange(any(), any(), any(), any()) }
    }

    // ========== deleteMultiSelection() 테스트 ==========

    @Test
    fun testDeleteMultiSelectionWithoutSelection() {
        val success = selectionManager.deleteMultiSelection()
        assertFalse(success)
    }

    @Test
    fun testDeleteMultiSelectionSimple() {
        // 삭제 전 상태
        assertEquals(paragraph1.getText(), "Hello World")
        assertEquals(paragraph2.getText(), "Kotlin Test")

        // 멀티 선택: paragraph1[5] ~ paragraph2[6]
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 5,   // " "부터
            endParagraph = paragraph2,
            endOffset = 6,     // "Kotli"까지
            documentParagraphs = allParagraphs
        )

        val success = selectionManager.deleteMultiSelection()
        assertTrue(success)

        // TextEditorEngine의 메서드가 호출되었는지 확인
        verify { textEditorEngine.deleteRange(paragraph1, 5, 11) }  // "Hello" 남음
        verify { textEditorEngine.deleteRange(paragraph2, 0, 6) }   // "n Test" 남음
    }

    @Test
    fun testDeleteMultiSelectionClears() {
        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 5,
            documentParagraphs = allParagraphs
        )

        assertTrue(selectionManager.isMultiParagraphSelection())

        // 삭제
        selectionManager.deleteMultiSelection()

        // 선택 해제되었는지 확인
        assertFalse(selectionManager.isMultiParagraphSelection())
        assertFalse(selectionManager.hasSelection())
    }

    @Test
    fun testDeleteMultiSelectionMoveCursor() {
        // 멀티 선택 설정
        selectionManager.setSelectionMulti(
            startParagraph = paragraph1,
            startOffset = 3,
            endParagraph = paragraph2,
            endOffset = 5,
            documentParagraphs = allParagraphs
        )

        // 삭제
        selectionManager.deleteMultiSelection()

        // 커서 위치 이동 확인
        verify { textEditorEngine.setCursorPosition(any()) }
    }
}
