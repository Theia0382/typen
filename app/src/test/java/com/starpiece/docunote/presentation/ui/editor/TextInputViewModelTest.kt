package com.starpiece.docunote.presentation.ui.editor

import app.cash.turbine.test
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.presentation.events.CursorEvent
import com.starpiece.docunote.presentation.events.DocumentEvent
import com.starpiece.docunote.presentation.events.EditorEvent
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * TextInputViewModel 단위 테스트 (DOCUNOTE-64 Stage 3, DOCUNOTE-88 Stage 11, DOCUNOTE-73 Stage 3)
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
 * - SharedFlow 이벤트 검증 (DOCUNOTE-73 Stage 3)
 * - setComposingText() 상태 업데이트 (DOCUNOTE-88 Stage 11)
 * - composingText StateFlow 검증 (DOCUNOTE-88 Stage 11)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TextInputViewModelTest : BaseTest() {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var testScope: TestScope
    private lateinit var testDispatcher: TestDispatcher
    private lateinit var textInputViewModel: TextInputViewModel

    @Before
    fun setUp() {
        // Mock dependencies
        textEditorEngine = mock()
        layoutEngine = mock()

        // Test coroutine scope with Main dispatcher replacement
        testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        testScope = TestScope(testDispatcher)

        // Create TextInputViewModel with new constructor signature
        textInputViewModel = TextInputViewModel(
            textEditorEngine = textEditorEngine,
            layoutEngine = layoutEngine
        )

        // Mock document
        val document = createMockDocument()
        whenever(textEditorEngine.getDocument()).thenReturn(document)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * 테스트 1: insertText() - 일반 텍스트 삽입 성공
     */
    @Test
    fun `test insertText with normal text success`() = testScope.runTest {
        textInputViewModel.events.test {
            // When
            textInputViewModel.insertText("Hello")
            testScheduler.advanceUntilIdle()

            // Then
            verify(textEditorEngine).insertText("Hello")
            verify(layoutEngine).calculateLayout(any())

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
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
        textInputViewModel.events.test {
            // When
            textInputViewModel.insertText("\n")
            testScheduler.advanceUntilIdle()

            // Then
            verify(textEditorEngine).createNewParagraph()
            verify(layoutEngine).calculateLayout(any())

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 6: deleteText() - BACKWARD 방향 삭제 성공
     */
    @Test
    fun `test deleteText with BACKWARD direction success`() = testScope.runTest {
        textInputViewModel.events.test {
            // When
            textInputViewModel.deleteText(DeleteDirection.BACKWARD)
            testScheduler.advanceUntilIdle()

            // Then
            verify(textEditorEngine).deleteText(DeleteDirection.BACKWARD)
            verify(layoutEngine).calculateLayout(any())

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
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
        textInputViewModel.events.test {
            // When
            textInputViewModel.deleteForward()
            testScheduler.advanceUntilIdle()

            // Then
            verify(textEditorEngine).deleteText(DeleteDirection.FORWARD)
            verify(layoutEngine).calculateLayout(any())

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 9: createNewParagraph() - 새 단락 생성 성공
     */
    @Test
    fun `test createNewParagraph success`() = testScope.runTest {
        textInputViewModel.events.test {
            // When
            textInputViewModel.createNewParagraph()
            testScheduler.advanceUntilIdle()

            // Then
            verify(textEditorEngine).createNewParagraph()
            verify(layoutEngine).calculateLayout(any())

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 10: 여러 텍스트 입력 연속 처리
     */
    @Test
    fun `test multiple insertText calls in sequence`() = testScope.runTest {
        textInputViewModel.events.test {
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
            // "l" is inserted twice, so verify 2 times
            verify(textEditorEngine, times(2)).insertText("l")
            verify(textEditorEngine).insertText("o")
            // calculateLayout is called 5 times (once per insertText)
            verify(layoutEngine, times(5)).calculateLayout(any())

            // 5개의 DocumentChanged 이벤트 검증
            repeat(5) {
                val event = awaitItem()
                assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event #${it + 1}" }
            }
        }
    }

    /**
     * 테스트 11: 텍스트 입력 후 삭제
     */
    @Test
    fun `test insertText followed by deleteText`() = testScope.runTest {
        textInputViewModel.events.test {
            // When
            textInputViewModel.insertText("Test")
            textInputViewModel.deleteText()
            testScheduler.advanceUntilIdle()

            // Then
            verify(textEditorEngine).insertText("Test")
            verify(textEditorEngine).deleteText(DeleteDirection.BACKWARD)
            // calculateLayout is called twice (insertText + deleteText)
            verify(layoutEngine, times(2)).calculateLayout(any())

            // 2개의 DocumentChanged 이벤트 검증
            repeat(2) {
                val event = awaitItem()
                assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event #${it + 1}" }
            }
        }
    }

    /**
     * 테스트 12: 단락 생성 후 텍스트 입력
     */
    @Test
    fun `test createNewParagraph followed by insertText`() = testScope.runTest {
        textInputViewModel.events.test {
            // When
            textInputViewModel.createNewParagraph()
            textInputViewModel.insertText("New line")
            testScheduler.advanceUntilIdle()

            // Then
            verify(textEditorEngine).createNewParagraph()
            verify(textEditorEngine).insertText("New line")
            // calculateLayout is called twice (createNewParagraph + insertText)
            verify(layoutEngine, times(2)).calculateLayout(any())

            // 2개의 DocumentChanged 이벤트 검증
            repeat(2) {
                val event = awaitItem()
                assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event #${it + 1}" }
            }
        }
    }

    /**
     * 테스트 13: setComposingText() - Composing 텍스트 상태 업데이트 (DOCUNOTE-88 Stage 11)
     */
    @Test
    fun `test setComposingText updates state`() = testScope.runTest {
        textInputViewModel.events.test {
            // When
            textInputViewModel.setComposingText("가")
            testScheduler.advanceUntilIdle()

            // Then
            val state = textInputViewModel.inputState.value
            assert(state.composingText == "가") { "Expected composingText to be '가', but was '${state.composingText}'" }

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 14: setComposingText() - 빈 문자열로 Composing 텍스트 초기화 (DOCUNOTE-88 Stage 11)
     */
    @Test
    fun `test setComposingText with empty string clears composing text`() = testScope.runTest {
        textInputViewModel.events.test {
            // Given
            textInputViewModel.setComposingText("가")
            testScheduler.advanceUntilIdle()
            awaitItem() // 첫 번째 이벤트 소비

            // When
            textInputViewModel.setComposingText("")
            testScheduler.advanceUntilIdle()

            // Then
            val state = textInputViewModel.inputState.value
            assert(state.composingText == "") { "Expected composingText to be empty, but was '${state.composingText}'" }

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 15: setComposingText() - 한글 조합 시퀀스 (DOCUNOTE-88 Stage 11)
     */
    @Test
    fun `test setComposingText with korean composition sequence`() = testScope.runTest {
        textInputViewModel.events.test {
            // When - 한글 조합 과정: ㄱ → 가 → 갑
            textInputViewModel.setComposingText("ㄱ")
            testScheduler.advanceUntilIdle()
            val state1 = textInputViewModel.inputState.value
            assert(state1.composingText == "ㄱ") { "Expected composingText to be 'ㄱ'" }
            awaitItem() // 이벤트 1

            textInputViewModel.setComposingText("가")
            testScheduler.advanceUntilIdle()
            val state2 = textInputViewModel.inputState.value
            assert(state2.composingText == "가") { "Expected composingText to be '가'" }
            awaitItem() // 이벤트 2

            textInputViewModel.setComposingText("갑")
            testScheduler.advanceUntilIdle()
            val state3 = textInputViewModel.inputState.value
            assert(state3.composingText == "갑") { "Expected composingText to be '갑'" }

            // Then
            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 16: setComposingText() - 일본어 히라가나 조합 (DOCUNOTE-88 Stage 11)
     */
    @Test
    fun `test setComposingText with japanese hiragana composition`() = testScope.runTest {
        textInputViewModel.events.test {
            // When - 일본어 조합 과정: k → ki → きゃ
            textInputViewModel.setComposingText("k")
            testScheduler.advanceUntilIdle()
            val state1 = textInputViewModel.inputState.value
            assert(state1.composingText == "k") { "Expected composingText to be 'k'" }
            awaitItem() // 이벤트 1

            textInputViewModel.setComposingText("ki")
            testScheduler.advanceUntilIdle()
            val state2 = textInputViewModel.inputState.value
            assert(state2.composingText == "ki") { "Expected composingText to be 'ki'" }

            // Then
            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 17: setComposingText() - 중국어 Pinyin 조합 (DOCUNOTE-88 Stage 11)
     */
    @Test
    fun `test setComposingText with chinese pinyin composition`() = testScope.runTest {
        textInputViewModel.events.test {
            // When - 중국어 조합 과정: n → ni → 你
            textInputViewModel.setComposingText("n")
            testScheduler.advanceUntilIdle()
            val state1 = textInputViewModel.inputState.value
            assert(state1.composingText == "n") { "Expected composingText to be 'n'" }
            awaitItem() // 이벤트 1

            textInputViewModel.setComposingText("ni")
            testScheduler.advanceUntilIdle()
            val state2 = textInputViewModel.inputState.value
            assert(state2.composingText == "ni") { "Expected composingText to be 'ni'" }

            // Then
            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 18: commitComposingText() - 조합 텍스트를 Document에 커밋 (DOCUNOTE-88 Stage 14)
     */
    @Test
    fun `test commitComposingText inserts composing text to document`() = testScope.runTest {
        textInputViewModel.events.test {
            // Given - composing text 설정
            textInputViewModel.setComposingText("가나")
            testScheduler.advanceUntilIdle()
            awaitItem() // setComposingText 이벤트

            // When - composing text 커밋
            textInputViewModel.commitComposingText()
            testScheduler.advanceUntilIdle()

            // Then - Document에 삽입되고 composingText 초기화
            verify(textEditorEngine).insertText("가나")
            verify(layoutEngine).calculateLayout(any()) // commitComposingText에서 1번 호출

            val state = textInputViewModel.inputState.value
            assert(state.composingText == "") { "Expected composingText to be empty after commit, but was '${state.composingText}'" }

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 19: commitComposingText() - 빈 composing text 처리 (DOCUNOTE-88 Stage 14)
     */
    @Test
    fun `test commitComposingText with empty composing text does nothing`() = testScope.runTest {
        textInputViewModel.events.test {
            // Given - composing text가 비어있음
            textInputViewModel.setComposingText("")
            testScheduler.advanceUntilIdle()
            awaitItem() // setComposingText("")도 이벤트 발행

            // When - composing text 커밋 시도
            textInputViewModel.commitComposingText()
            testScheduler.advanceUntilIdle()

            // Then - 아무 동작 안 함 (빈 텍스트는 Document에 삽입하지 않음)
            verify(textEditorEngine, times(0)).insertText("")

            // commitComposingText는 빈 텍스트일 때 이벤트 발행 안 함
            expectNoEvents()
        }
    }

    /**
     * 테스트 20: Edge Case - Backspace로 composition 취소 시 처리 (DOCUNOTE-88 Stage 14)
     *
     * 시나리오:
     * 1. "가나" 입력 중
     * 2. Backspace 여러 번 → composition 취소됨 (TextField에 텍스트 남음)
     * 3. commitComposingText() 호출 시 남은 텍스트 커밋
     */
    @Test
    fun `test commitComposingText after backspace cancellation`() = testScope.runTest {
        textInputViewModel.events.test {
            // Given - "가" 입력 후 Backspace로 composition 일부 취소 (실제로는 "가"만 남음)
            textInputViewModel.setComposingText("가")
            testScheduler.advanceUntilIdle()
            awaitItem() // setComposingText 이벤트

            // When - composition 취소 후 commitComposingText() 호출
            textInputViewModel.commitComposingText()
            testScheduler.advanceUntilIdle()

            // Then - "가"가 Document에 커밋됨
            verify(textEditorEngine).insertText("가")
            verify(layoutEngine).calculateLayout(any()) // commitComposingText에서 1번 호출

            val state = textInputViewModel.inputState.value
            assert(state.composingText == "") { "Expected composingText to be empty after commit" }

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
    }

    /**
     * 테스트 21: Edge Case - 빠른 타이핑 처리 (DOCUNOTE-88 Stage 14)
     *
     * 시나리오:
     * - 사용자가 매우 빠르게 "가나다라마" 입력
     * - 모든 조합 텍스트가 정확히 처리되어야 함
     */
    @Test
    fun `test fast typing multiple korean characters`() = testScope.runTest {
        textInputViewModel.events.test {
            // When - 빠른 타이핑 시뮬레이션
            textInputViewModel.setComposingText("가")
            textInputViewModel.setComposingText("가나")
            textInputViewModel.commitComposingText()
            testScheduler.advanceUntilIdle()

            // 2개 setComposingText + 1개 commitComposingText = 3개 이벤트
            repeat(3) { awaitItem() }

            textInputViewModel.setComposingText("다")
            textInputViewModel.setComposingText("다라")
            textInputViewModel.commitComposingText()
            testScheduler.advanceUntilIdle()

            repeat(3) { awaitItem() }

            textInputViewModel.setComposingText("마")
            textInputViewModel.commitComposingText()
            testScheduler.advanceUntilIdle()

            repeat(2) { awaitItem() }

            // Then - 모든 텍스트가 정확히 Document에 삽입됨
            verify(textEditorEngine).insertText("가나")
            verify(textEditorEngine).insertText("다라")
            verify(textEditorEngine).insertText("마")

            val state = textInputViewModel.inputState.value
            assert(state.composingText == "") { "Expected composingText to be empty after all commits" }
        }
    }

    /**
     * 테스트 22: Edge Case - 커서 이동 중 composing text 커밋 (DOCUNOTE-88 Stage 14)
     *
     * 시나리오:
     * - "가나" 입력 중 커서를 다른 위치로 이동
     * - 이동 전에 composing text가 커밋되어야 함
     */
    @Test
    fun `test composing text committed before cursor movement`() = testScope.runTest {
        textInputViewModel.events.test {
            // Given - "가나" 입력 중
            textInputViewModel.setComposingText("가나")
            testScheduler.advanceUntilIdle()
            awaitItem() // setComposingText 이벤트

            // When - 커서 이동 시뮬레이션 (commitComposingText 호출)
            textInputViewModel.commitComposingText()
            testScheduler.advanceUntilIdle()

            // Then - "가나"가 Document에 커밋됨
            verify(textEditorEngine).insertText("가나")

            val state = textInputViewModel.inputState.value
            assert(state.composingText == "") { "Expected composingText to be empty after cursor movement" }

            val event = awaitItem()
            assert(event is DocumentEvent.DocumentChanged) { "Expected DocumentChanged event" }
        }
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
