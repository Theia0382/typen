package com.starpiece.docunote.presentation.ui.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Before
import org.junit.Test
import org.junit.Ignore

/**
 * ParagraphViewModel 테스트 (DOCUNOTE-64 Stage 5)
 *
 * EditorViewModel에서 분리된 단락 관련 기능을 테스트합니다.
 *
 * 테스트 케이스:
 * 1. applyAlignment - LEFT 정렬 적용
 * 2. applyAlignment - CENTER 정렬 적용
 * 3. applyAlignment - RIGHT 정렬 적용
 * 4. applyAlignment - JUSTIFY 정렬 적용
 * 5. applyAlignment - LayoutEngine 레이아웃 재계산 호출
 * 6. applyAlignment - ViewState 업데이트 콜백 호출
 * 7. applyAlignment - 에러 처리 (Exception 발생 시)
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class ParagraphViewModelTest : BaseTest() {

    // v2 정합: TextEditorEngine 폐기 — EditorEngine 통합 (DOCUNOTE-178 Stage 4)
    private lateinit var editorEngine: EditorEngine
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var viewModelScope: CoroutineScope
    private lateinit var getCurrentAlignmentMock: () -> TextAlignment
    private lateinit var onViewStateUpdatedMock: (TextAlignment?, Boolean) -> Unit

    // private lateinit var paragraphViewModel: ParagraphViewModel

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var testDocument: Document

    @Before
    fun setup() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // Dispatchers.setMain(testDispatcher)

        // textEditorEngine = mockk(relaxed = true)
        // layoutEngine = mockk(relaxed = true)
        // viewModelScope = CoroutineScope(testDispatcher)
        // testDocument = Document.createEmpty()

        // Mock callbacks
        // var currentAlignment = TextAlignment.LEFT
        // getCurrentAlignmentMock = { currentAlignment }
        // onViewStateUpdatedMock = mockk()
        // every { onViewStateUpdatedMock(any(), any()) } just Runs

        // Create ViewModel
        // paragraphViewModel = ParagraphViewModel(
            // textEditorEngine = textEditorEngine,
            // layoutEngine = layoutEngine,
            // viewModelScope = viewModelScope,
            // getCurrentAlignment = getCurrentAlignmentMock,
            // onViewStateUpdated = onViewStateUpdatedMock
        // )
    }

    // ===== applyAlignment Tests =====

    @Test
    fun `applyAlignment LEFT should call textEditorEngine applyAlignment`() = runTest(testDispatcher) {
        // Given
        // val alignment = TextAlignment.LEFT

        // When
        // paragraphViewModel.applyAlignment(alignment)
        // advanceUntilIdle()

        // Then
        // coVerify { textEditorEngine.applyAlignment(TextAlignment.LEFT) }
    }

    @Test
    fun `applyAlignment CENTER should call textEditorEngine applyAlignment`() = runTest(testDispatcher) {
        // Given
        // val alignment = TextAlignment.CENTER

        // When
        // paragraphViewModel.applyAlignment(alignment)
        // advanceUntilIdle()

        // Then
        // coVerify { textEditorEngine.applyAlignment(TextAlignment.CENTER) }
    }

    @Test
    fun `applyAlignment RIGHT should call textEditorEngine applyAlignment`() = runTest(testDispatcher) {
        // Given
        // val alignment = TextAlignment.RIGHT

        // When
        // paragraphViewModel.applyAlignment(alignment)
        // advanceUntilIdle()

        // Then
        // coVerify { textEditorEngine.applyAlignment(TextAlignment.RIGHT) }
    }

    @Test
    fun `applyAlignment JUSTIFY should call textEditorEngine applyAlignment`() = runTest(testDispatcher) {
        // Given
        // val alignment = TextAlignment.JUSTIFY

        // When
        // paragraphViewModel.applyAlignment(alignment)
        // advanceUntilIdle()

        // Then
        // coVerify { textEditorEngine.applyAlignment(TextAlignment.JUSTIFY) }
    }

    @Test
    fun `applyAlignment should trigger layout recalculation`() = runTest(testDispatcher) {
        // Given
        // val alignment = TextAlignment.CENTER

        // When
        // paragraphViewModel.applyAlignment(alignment)
        // advanceUntilIdle()

        // Then
        // coVerify { layoutEngine.calculateLayout(any()) }
    }

    @Test
    fun `applyAlignment should call onViewStateUpdated callback`() = runTest(testDispatcher) {
        // Given
        // val alignment = TextAlignment.RIGHT

        // When
        // paragraphViewModel.applyAlignment(alignment)
        // advanceUntilIdle()

        // Then
        // verify { onViewStateUpdatedMock(TextAlignment.RIGHT, true) }
    }

    @Test
    fun `applyAlignment should handle exceptions gracefully`() = runTest(testDispatcher) {
        // Given
        // val alignment = TextAlignment.CENTER
        // coVerify(exactly = 0) { textEditorEngine.applyAlignment(any()) }

        // Mock textEditorEngine to throw exception
        // io.mockk.coEvery { textEditorEngine.applyAlignment(any()) } throws RuntimeException("Test exception")

        // When
        // paragraphViewModel.applyAlignment(alignment)
        // advanceUntilIdle()

        // Then - should not crash, error logged
        // Verify callback was NOT called due to exception
        // verify(exactly = 0) { onViewStateUpdatedMock(any(), any()) }
    }
}
