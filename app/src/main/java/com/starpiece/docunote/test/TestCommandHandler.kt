package com.starpiece.docunote.test

import android.util.Log
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.presentation.ui.EditorViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 테스트 명령 핸들러
 *
 * EditorActivity에서 초기화되며, TestCommandReceiver로부터 받은 명령을
 * ViewModel을 통해 실행합니다.
 *
 * Singleton 패턴으로 구현되어 앱 전체에서 하나의 인스턴스만 존재합니다.
 *
 * 초기화:
 * ```kotlin
 * // EditorActivity.onCreate()
 * TestCommandHandler.initialize(viewModel)
 * ```
 *
 * 정리:
 * ```kotlin
 * // EditorActivity.onDestroy()
 * TestCommandHandler.cleanup()
 * ```
 */
class TestCommandHandler private constructor(
    private val viewModel: EditorViewModel
) {
    companion object {
        private const val TAG = "TEST_COMMAND"

        @Volatile
        private var INSTANCE: TestCommandHandler? = null

        /**
         * 전역 인스턴스 접근
         */
        val instance: TestCommandHandler?
            get() = INSTANCE

        /**
         * 초기화 (EditorActivity.onCreate()에서 호출)
         */
        fun initialize(viewModel: EditorViewModel) {
            if (INSTANCE == null) {
                synchronized(this) {
                    if (INSTANCE == null) {
                        INSTANCE = TestCommandHandler(viewModel)
                        Log.d(TAG, "TestCommandHandler initialized")
                    }
                }
            }
        }

        /**
         * 정리 (EditorActivity.onDestroy()에서 호출)
         */
        fun cleanup() {
            synchronized(this) {
                INSTANCE = null
                Log.d(TAG, "TestCommandHandler cleaned up")
            }
        }
    }

    // Coroutine Scope (Main Thread)
    private val scope = CoroutineScope(Dispatchers.Main)

    /**
     * 텍스트 입력
     */
    fun insertText(text: String) {
        scope.launch {
            viewModel.insertText(text)
            Log.d(TAG, "insertText: '$text'")
        }
    }

    /**
     * Bold 토글
     */
    fun applyBold() {
        scope.launch {
            viewModel.toggleBold()
            Log.d(TAG, "toggleBold")
        }
    }

    /**
     * Italic 토글
     */
    fun applyItalic() {
        scope.launch {
            viewModel.toggleItalic()
            Log.d(TAG, "toggleItalic")
        }
    }

    /**
     * 폰트 크기 변경
     *
     * @param size "SMALL", "NORMAL", "LARGE"
     */
    fun setFontSize(size: String) {
        scope.launch {
            val fontSize = when (size.uppercase()) {
                "SMALL" -> FontSize.SMALL
                "NORMAL" -> FontSize.NORMAL
                "LARGE" -> FontSize.LARGE
                else -> {
                    Log.e(TAG, "Invalid font size: $size (use SMALL, NORMAL, LARGE)")
                    return@launch
                }
            }
            viewModel.setFontSize(fontSize)
            Log.d(TAG, "setFontSize: $fontSize")
        }
    }

    /**
     * 커서 왼쪽 이동
     */
    fun moveCursorLeft() {
        scope.launch {
            viewModel.moveCursorLeft()
            Log.d(TAG, "moveCursorLeft")
        }
    }

    /**
     * 커서 오른쪽 이동
     */
    fun moveCursorRight() {
        scope.launch {
            viewModel.moveCursorRight()
            Log.d(TAG, "moveCursorRight")
        }
    }

    /**
     * 커서 위로 이동
     */
    fun moveCursorUp() {
        scope.launch {
            viewModel.moveCursorUp()
            Log.d(TAG, "moveCursorUp")
        }
    }

    /**
     * 커서 아래로 이동
     */
    fun moveCursorDown() {
        scope.launch {
            viewModel.moveCursorDown()
            Log.d(TAG, "moveCursorDown")
        }
    }

    /**
     * 새 단락 생성 (Enter)
     */
    fun createParagraph() {
        scope.launch {
            viewModel.createNewParagraph()
            Log.d(TAG, "createNewParagraph")
        }
    }

    /**
     * 텍스트 삭제 (Backspace)
     */
    fun deleteBackward() {
        scope.launch {
            viewModel.deleteText()
            Log.d(TAG, "deleteBackward")
        }
    }

    /**
     * 텍스트 삭제 (Delete)
     */
    fun deleteForward() {
        scope.launch {
            viewModel.deleteForward()
            Log.d(TAG, "deleteForward")
        }
    }

    /**
     * 정렬 변경
     *
     * @param alignment "LEFT", "CENTER", "RIGHT", "JUSTIFY"
     */
    fun setAlignment(alignment: String) {
        scope.launch {
            val textAlignment = when (alignment.uppercase()) {
                "LEFT" -> TextAlignment.LEFT
                "CENTER" -> TextAlignment.CENTER
                "RIGHT" -> TextAlignment.RIGHT
                "JUSTIFY" -> TextAlignment.JUSTIFY
                else -> {
                    Log.e(TAG, "Invalid alignment: $alignment (use LEFT, CENTER, RIGHT, JUSTIFY)")
                    return@launch
                }
            }
            viewModel.applyAlignment(textAlignment)
            Log.d(TAG, "setAlignment: $textAlignment")
        }
    }

    /**
     * 현재 상태 조회
     *
     * Document 구조, Run 정보, 커서 위치 등을 문자열로 반환합니다.
     */
    fun getState(): String {
        return buildString {
            val document = viewModel.textEditorEngine.getDocument()
            val cursorPos = viewModel.textEditorEngine.getCursorPosition()
            val viewState = viewModel.viewState.value

            appendLine("========== Document State ==========")
            appendLine("Sections: ${document.sections.size}")

            document.sections.forEachIndexed { sectionIndex, section ->
                appendLine("  Section $sectionIndex:")
                appendLine("    Paragraphs: ${section.paragraphs.size}")

                section.paragraphs.forEachIndexed { paraIndex, paragraph ->
                    appendLine("    Paragraph $paraIndex:")
                    appendLine("      Alignment: ${paragraph.format.alignment}")
                    appendLine("      Runs: ${paragraph.runs.size}")

                    paragraph.runs.forEachIndexed { runIndex, run ->
                        appendLine("      Run $runIndex:")
                        appendLine("        Text: '${run.text}'")
                        appendLine("        Bold: ${run.format.bold}")
                        appendLine("        Italic: ${run.format.italic}")
                        appendLine("        FontSize: ${run.format.fontSize}")
                    }
                }
            }

            appendLine("========== Cursor Position ==========")
            appendLine("Section: ${document.sections.indexOf(cursorPos.section)}")
            appendLine("Paragraph: ${cursorPos.section.paragraphs.indexOf(cursorPos.paragraph)}")
            // Phase 1.5: Paragraph offset으로 변경 (Run은 내부 구현)
            appendLine("Offset (Paragraph): ${cursorPos.offset}")

            // 디버그용: Run 정보 표시 (내부 매핑 결과)
            val (run, runOffset) = cursorPos.paragraph.mapToRun(cursorPos.offset)
            appendLine("  -> Run: ${run?.let { cursorPos.paragraph.runs.indexOf(it) } ?: -1}")
            appendLine("  -> Offset (Run): $runOffset")

            appendLine("========== View State ==========")
            appendLine("Current Format:")
            appendLine("  Bold: ${viewState.currentFormat.isBold}")
            appendLine("  Italic: ${viewState.currentFormat.isItalic}")
            appendLine("  FontSize: ${viewState.currentFormat.fontSize}")
            appendLine("Current Alignment: ${viewState.currentAlignment}")
            appendLine("Composing Text: '${viewState.composingText}'")
            appendLine("Render Version: ${viewState.renderVersion}")

            appendLine("========== Total Text ==========")
            val totalText = document.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }
            appendLine("'$totalText'")
            appendLine("Length: ${totalText.length} characters")
        }
    }
}
