package com.starpiece.docunote.presentation.ui.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.junit.Ignore

/**
 * TextInputViewModel 단위 테스트 (DOCUNOTE-64 Stage 3)
 *
 * 텍스트 입력/삭제 관련 기능을 테스트합니다.
 *
 * 테스트 범위:
 * - insertText() 성공/경계 조건
 * - deleteText() 성공/경계 조건
 * - deleteForward() 성공
 * - createNewParagraph() 성공
 * - 빈 텍스트 처리
 * - 특수문자 처리
 * - 멀티바이트 문자 처리
 * - 줄바꿈 문자 처리
 * - 콜백 호출 검증
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class TextInputViewModelTest : BaseTest() {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var testScope: TestScope
    private lateinit var textInputViewModel: TextInputViewModel

    private var cursorPositionUpdatedCount = 0
    private var viewStateUpdatedCount = 0

    @Before
    fun setUp() {
        // Mock dependencies
        textEditorEngine = mock()
        layoutEngine = mock()

        // Test coroutine scope
        val testDispatcher = StandardTestDispatcher()
        testScope = TestScope(testDispatcher)

        // Reset callback counters
        cursorPositionUpdatedCount = 0
        viewStateUpdatedCount = 0

        // Create TextInputViewModel
        textInputViewModel = TextInputViewModel(
            textEditorEngine = textEditorEngine,
            layoutEngine = layoutEngine,
            viewModelScope = testScope,
            onCursorPositionUpdated = { cursorPositionUpdatedCount++ },
            onViewStateUpdated = { viewStateUpdatedCount++ },
            onComposingTextUpdated = { } // Phase 3 Stage 4: composing text callback
        )

        // Mock document
        val document = createMockDocument()
        whenever(textEditorEngine.getDocument()).thenReturn(document)
    }

    /**
     * 테스트 1: insertText() - 일반 텍스트 삽입 성공
     */
    @Test
    fun `test insertText with normal text success`() = testScope.runTest {
        // When
        textInputViewModel.insertText("Hello")
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).insertText("Hello")
        verify(layoutEngine).calculateLayout(any())
        assert(cursorPositionUpdatedCount == 1) { "Expected cursorPositionUpdated to be called once" }
        assert(viewStateUpdatedCount == 1) { "Expected viewStateUpdated to be called once" }
    }

    /**
     * 테스트 2: insertText() - 빈 텍스트 처리
     */
    @Test
    fun `test insertText with empty text`() = testScope.runTest {
        // When
        textInputViewModel.insertText("")
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).insertText("")
        verify(layoutEngine).calculateLayout(any())
    }

    /**
     * 테스트 3: insertText() - 특수문자 처리
     */
    @Test
    fun `test insertText with special characters`() = testScope.runTest {
        // When
        textInputViewModel.insertText("!@#$%^&*()")
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).insertText("!@#$%^&*()")
        verify(layoutEngine).calculateLayout(any())
    }

    /**
     * 테스트 4: insertText() - 멀티바이트 문자 처리 (한글)
     */
    @Test
    fun `test insertText with multibyte characters`() = testScope.runTest {
        // When
        textInputViewModel.insertText("안녕하세요")
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).insertText("안녕하세요")
        verify(layoutEngine).calculateLayout(any())
    }

    /**
     * 테스트 5: insertText() - 줄바꿈 문자 처리 (createNewParagraph 호출)
     */
    @Test
    fun `test insertText with newline character calls createNewParagraph`() = testScope.runTest {
        // When
        textInputViewModel.insertText("\n")
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).createNewParagraph()
        verify(layoutEngine).calculateLayout(any())
        assert(cursorPositionUpdatedCount == 1) { "Expected cursorPositionUpdated to be called once" }
        assert(viewStateUpdatedCount == 1) { "Expected viewStateUpdated to be called once" }
    }

    /**
     * 테스트 6: deleteText() - BACKWARD 방향 삭제 성공
     */
    @Test
    fun `test deleteText with BACKWARD direction success`() = testScope.runTest {
        // When
        textInputViewModel.deleteText(DeleteDirection.BACKWARD)
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).deleteText(DeleteDirection.BACKWARD)
        verify(layoutEngine).calculateLayout(any())
        assert(cursorPositionUpdatedCount == 1) { "Expected cursorPositionUpdated to be called once" }
        assert(viewStateUpdatedCount == 1) { "Expected viewStateUpdated to be called once" }
    }

    /**
     * 테스트 7: deleteText() - 기본값(BACKWARD) 사용
     */
    @Test
    fun `test deleteText with default direction`() = testScope.runTest {
        // When
        textInputViewModel.deleteText()
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).deleteText(DeleteDirection.BACKWARD)
        verify(layoutEngine).calculateLayout(any())
    }

    /**
     * 테스트 8: deleteForward() - FORWARD 방향 삭제 성공
     */
    @Test
    fun `test deleteForward success`() = testScope.runTest {
        // When
        textInputViewModel.deleteForward()
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).deleteText(DeleteDirection.FORWARD)
        verify(layoutEngine).calculateLayout(any())
        assert(cursorPositionUpdatedCount == 1) { "Expected cursorPositionUpdated to be called once" }
        assert(viewStateUpdatedCount == 1) { "Expected viewStateUpdated to be called once" }
    }

    /**
     * 테스트 9: createNewParagraph() - 새 단락 생성 성공
     */
    @Test
    fun `test createNewParagraph success`() = testScope.runTest {
        // When
        textInputViewModel.createNewParagraph()
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).createNewParagraph()
        verify(layoutEngine).calculateLayout(any())
        assert(cursorPositionUpdatedCount == 1) { "Expected cursorPositionUpdated to be called once" }
        assert(viewStateUpdatedCount == 1) { "Expected viewStateUpdated to be called once" }
    }

    /**
     * 테스트 10: 여러 텍스트 입력 연속 처리
     */
    @Test
    fun `test multiple insertText calls in sequence`() = testScope.runTest {
        // When
        textInputViewModel.insertText("H")
        textInputViewModel.insertText("e")
        textInputViewModel.insertText("l")
        textInputViewModel.insertText("l")
        textInputViewModel.insertText("o")
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).insertText("H")
        verify(textEditorEngine).insertText("e")
        // ✅ "l" is inserted twice (lines 222, 223), so verify 2 times
        verify(textEditorEngine, times(2)).insertText("l")
        verify(textEditorEngine).insertText("o")
        // ✅ calculateLayout is called 5 times (once per insertText)
        verify(layoutEngine, times(5)).calculateLayout(any())
        assert(cursorPositionUpdatedCount == 5) { "Expected cursorPositionUpdated to be called 5 times" }
        assert(viewStateUpdatedCount == 5) { "Expected viewStateUpdated to be called 5 times" }
    }

    /**
     * 테스트 11: 텍스트 입력 후 삭제
     */
    @Test
    fun `test insertText followed by deleteText`() = testScope.runTest {
        // When
        textInputViewModel.insertText("Test")
        textInputViewModel.deleteText()
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).insertText("Test")
        verify(textEditorEngine).deleteText(DeleteDirection.BACKWARD)
        // ✅ calculateLayout is called twice (insertText + deleteText)
        verify(layoutEngine, times(2)).calculateLayout(any())
        assert(cursorPositionUpdatedCount == 2) { "Expected cursorPositionUpdated to be called twice" }
        assert(viewStateUpdatedCount == 2) { "Expected viewStateUpdated to be called twice" }
    }

    /**
     * 테스트 12: 단락 생성 후 텍스트 입력
     */
    @Test
    fun `test createNewParagraph followed by insertText`() = testScope.runTest {
        // When
        textInputViewModel.createNewParagraph()
        textInputViewModel.insertText("New line")
        testScheduler.advanceUntilIdle()

        // Then
        verify(textEditorEngine).createNewParagraph()
        verify(textEditorEngine).insertText("New line")
        // ✅ calculateLayout is called twice (createNewParagraph + insertText)
        verify(layoutEngine, times(2)).calculateLayout(any())
        assert(cursorPositionUpdatedCount == 2) { "Expected cursorPositionUpdated to be called twice" }
        assert(viewStateUpdatedCount == 2) { "Expected viewStateUpdated to be called twice" }
    }

    /**
     * Mock Document 생성 헬퍼
     */
    private fun createMockDocument(): Document {
        val run = Run(
            text = "Sample text",
            format = com.starpiece.docunote.domain.document.model.TextFormat()
        )
        val paragraph = Paragraph()
        paragraph.addElement(run)
        val section = Section()
        section.addParagraph(paragraph)
        val document = Document()
        document.addSection(section)
        return document
    }
}
