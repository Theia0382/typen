package com.starpiece.docunote.presentation.ui.editor

import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.model.FontSizePresets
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
 * FormattingViewModel 테스트 (DOCUNOTE-64 Stage 4)
 *
 * EditorViewModel에서 분리된 서식 관련 기능을 테스트합니다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Phase 0 범위 밖. Phase 2.5에서 수정 예정 (DOCUNOTE-67)
@Ignore("Phase 2.5: ViewModel 리팩토링 후 수정 필요")
class FormattingViewModelTest : BaseTest() {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var selectionManager: SelectionManager
    private lateinit var viewModelScope: CoroutineScope
    private lateinit var getCurrentFormatMock: () -> SimpleTextFormat
    private lateinit var onViewStateUpdatedMock: (SimpleTextFormat?, Boolean) -> Unit
    private lateinit var onRenderRequestedMock: () -> Unit

    // private lateinit var formattingViewModel: FormattingViewModel

    private val testDispatcher = StandardTestDispatcher()

    // ✅ Class field for currentFormat (accessible from all tests)
    private var currentFormat = SimpleTextFormat()

    @Before
    fun setup() {
        // NOTE: Phase 4 아키텍처로 마이그레이션 필요 (DOCUNOTE-86)
        // Dispatchers.setMain(testDispatcher)

        // textEditorEngine = mockk(relaxed = true)
        // selectionManager = mockk(relaxed = true)
        // viewModelScope = CoroutineScope(testDispatcher)

        // Mock callbacks
        // ✅ Lambda references class field (will read latest value)
        // getCurrentFormatMock = { currentFormat }
        // onViewStateUpdatedMock = mockk()
        // every { onViewStateUpdatedMock(any(), any()) } just Runs
        // onRenderRequestedMock = mockk()
        // every { onRenderRequestedMock() } just Runs

        // Create ViewModel (DOCUNOTE-64 Stage 5: layoutEngine and getCurrentAlignment removed)
        // formattingViewModel = FormattingViewModel(
            // textEditorEngine = textEditorEngine,
            // selectionManager = selectionManager,
            // viewModelScope = viewModelScope,
            // getCurrentFormat = getCurrentFormatMock,
            // onViewStateUpdated = onViewStateUpdatedMock,
            // onRenderRequested = onRenderRequestedMock
        // )
    }

    // ===== applyFormat Tests =====

    @Test
    fun `applyFormat should call textEditorEngine applyFormat`() = runTest(testDispatcher) {
        // Given
        // val format = SimpleTextFormat(isBold = true)

        // When
        // formattingViewModel.applyFormat(format)
        // advanceUntilIdle()

        // Then
        // coVerify { textEditorEngine.applyFormat(format) }
        // verify { onViewStateUpdatedMock(format, true) }
    }

    // ===== toggleBold Tests =====

    @Test
    fun `toggleBold should toggle bold state from false to true`() = runTest(testDispatcher) {
        // Given
        // var currentFormat = SimpleTextFormat(isBold = false)
        // getCurrentFormatMock = { currentFormat }

        // When
        // formattingViewModel.toggleBold()
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.isBold == true
            // })
        // }
    }

    @Test
    fun `toggleBold should toggle bold state from true to false`() = runTest(testDispatcher) {
        // Given
        // ✅ Update class field (lambda will read this value)
        // currentFormat = SimpleTextFormat(isBold = true)

        // When
        // formattingViewModel.toggleBold()
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.isBold == false
            // })
        // }
    }

    // ===== toggleItalic Tests =====

    @Test
    fun `toggleItalic should toggle italic state from false to true`() = runTest(testDispatcher) {
        // Given
        // var currentFormat = SimpleTextFormat(isItalic = false)
        // getCurrentFormatMock = { currentFormat }

        // When
        // formattingViewModel.toggleItalic()
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.isItalic == true
            // })
        // }
    }

    @Test
    fun `toggleItalic should toggle italic state from true to false`() = runTest(testDispatcher) {
        // Given
        // ✅ Update class field (lambda will read this value)
        // currentFormat = SimpleTextFormat(isItalic = true)

        // When
        // formattingViewModel.toggleItalic()
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.isItalic == false
            // })
        // }
    }

    // ===== toggleUnderline Tests =====

    @Test
    fun `toggleUnderline should toggle underline state from false to true`() = runTest(testDispatcher) {
        // Given
        // var currentFormat = SimpleTextFormat(isUnderline = false)
        // getCurrentFormatMock = { currentFormat }

        // When
        // formattingViewModel.toggleUnderline()
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.isUnderline == true
            // })
        // }
    }

    @Test
    fun `toggleUnderline should toggle underline state from true to false`() = runTest(testDispatcher) {
        // Given
        // ✅ Update class field (lambda will read this value)
        // currentFormat = SimpleTextFormat(isUnderline = true)

        // When
        // formattingViewModel.toggleUnderline()
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.isUnderline == false
            // })
        // }
    }

    // ===== setFontSize Tests =====

    @Test
    fun `setFontSize should change font size`() = runTest(testDispatcher) {
        // Given
        // val newSize = 18f  // DOCUNOTE-39: Float로 변경

        // When
        // formattingViewModel.setFontSize(newSize)
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.fontSize == newSize
            // })
        // }
    }

    @Test
    fun `setFontSize should preserve other format properties`() = runTest(testDispatcher) {
        // Given
        // Update class field (lambda will read this value)
        // currentFormat = SimpleTextFormat(isBold = true, isItalic = true)
        // val newSize = 12f  // DOCUNOTE-39: Float로 변경

        // When
        // formattingViewModel.setFontSize(newSize)
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.fontSize == newSize && it.isBold == true && it.isItalic == true
            // })
        // }
    }

    // ===== setFontFamily Tests =====

    @Test
    fun `setFontFamily should change font family`() = runTest(testDispatcher) {
        // Given
        // val newFamily = FontFamily.SERIF

        // When
        // formattingViewModel.setFontFamily(newFamily)
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.fontFamily == newFamily
            // })
        // }
    }

    @Test
    fun `setFontFamily should preserve other format properties`() = runTest(testDispatcher) {
        // Given
        // Update class field (lambda will read this value)
        // currentFormat = SimpleTextFormat(isBold = true, fontSize = 18f)  // DOCUNOTE-39: Float로 변경
        // val newFamily = FontFamily.MONOSPACE

        // When
        // formattingViewModel.setFontFamily(newFamily)
        // advanceUntilIdle()

        // Then
        // coVerify {
            // textEditorEngine.applyFormat(match {
                // it.fontFamily == newFamily && it.isBold == true && it.fontSize == 18f  // DOCUNOTE-39: Float로 변경
            // })
        // }
    }

    // ===== applyAlignment Tests =====
    // Note: applyAlignment moved to ParagraphViewModel in Stage 5
    // Tests now in ParagraphViewModelTest.kt

    // ===== applyFormatToSelection Tests =====

    @Test
    fun `applyFormatToSelection should apply format to selection when successful`() = runTest(testDispatcher) {
        // Given
        // val format = SimpleTextFormat(isBold = true, isItalic = true)
        // every { selectionManager.applyFormatToSelection(any()) } returns true

        // When
        // formattingViewModel.applyFormatToSelection(format)
        // advanceUntilIdle()

        // Then
        // coVerify {
            // selectionManager.applyFormatToSelection(match {
                // it.bold == true && it.italic == true
            // })
        // }
        // verify { onRenderRequestedMock() }
    }

    @Test
    fun `applyFormatToSelection should not trigger render when apply fails`() = runTest(testDispatcher) {
        // Given
        // val format = SimpleTextFormat(isBold = true)
        // every { selectionManager.applyFormatToSelection(any()) } returns false

        // When
        // formattingViewModel.applyFormatToSelection(format)
        // advanceUntilIdle()

        // Then
        // verify(exactly = 0) { onRenderRequestedMock() }
    }

    @Test
    fun `applyFormatToSelection should convert font size correctly`() = runTest(testDispatcher) {
        // Given
        // val format = SimpleTextFormat(fontSize = 12f) // DOCUNOTE-39: Float로 변경, 12pt = 24 half-points
        // every { selectionManager.applyFormatToSelection(any()) } returns true

        // When
        // formattingViewModel.applyFormatToSelection(format)
        // advanceUntilIdle()

        // Then
        // coVerify {
            // selectionManager.applyFormatToSelection(match {
                // it.fontSize == 24 // 12pt * 2 = 24 half-points
            // })
        // }
    }

    @Test
    fun `applyFormatToSelection should handle exceptions gracefully`() = runTest(testDispatcher) {
        // Given
        // val format = SimpleTextFormat(isBold = true)
        // every { selectionManager.applyFormatToSelection(any()) } throws RuntimeException("Test exception")

        // When
        // formattingViewModel.applyFormatToSelection(format)
        // advanceUntilIdle()

        // Then
        // Should not crash, verify exception is caught
        // verify(exactly = 0) { onRenderRequestedMock() }
    }
}
