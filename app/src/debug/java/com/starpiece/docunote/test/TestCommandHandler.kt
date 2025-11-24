package com.starpiece.docunote.test

import android.util.Log
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.FormattingViewModel
import com.starpiece.docunote.application.viewmodel.TextInputViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.application.viewmodel.RenderingViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 테스트 명령 핸들러 (DOCUNOTE-74 Stage 8-4 Step 3)
 *
 * EditorActivity에서 초기화되며, TestCommandReceiver로부터 받은 명령을
 * Specialized ViewModels를 통해 실행합니다.
 *
 * Singleton 패턴으로 구현되어 앱 전체에서 하나의 인스턴스만 존재합니다.
 *
 * EditorViewModel 의존성 제거 (Stage 8-4):
 * - 6개 Specialized ViewModels 직접 주입
 * - TextEditorEngine 직접 주입
 * - 각 명령어별로 적절한 ViewModel 호출
 *
 * 초기화:
 * ```kotlin
 * // EditorActivity.onCreate()
 * TestCommandHandler.initialize(
 *     textEditorEngine = editorDeps.textEditorEngine,
 *     cursorViewModel = cursorViewModel,
 *     textInputViewModel = textInputViewModel,
 *     formattingViewModel = formattingViewModel,
 *     paragraphViewModel = paragraphViewModel,
 *     renderingViewModel = renderingViewModel
 * )
 * ```
 *
 * 정리:
 * ```kotlin
 * // EditorActivity.onDestroy()
 * TestCommandHandler.cleanup()
 * ```
 */
class TestCommandHandler private constructor(
    private val textEditorEngine: com.starpiece.docunote.domain.editor.TextEditorEngine,
    private val cursorViewModel: CursorViewModel,
    private val textInputViewModel: TextInputViewModel,
    private val formattingViewModel: FormattingViewModel,
    private val paragraphViewModel: ParagraphViewModel,
    private val renderingViewModel: RenderingViewModel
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
         *
         * Stage 8-4 Step 3: 6개 Specialized ViewModel + TextEditorEngine 주입
         */
        fun initialize(
            textEditorEngine: com.starpiece.docunote.domain.editor.TextEditorEngine,
            cursorViewModel: CursorViewModel,
            textInputViewModel: TextInputViewModel,
            formattingViewModel: FormattingViewModel,
            paragraphViewModel: ParagraphViewModel,
            renderingViewModel: RenderingViewModel
        ) {
            if (INSTANCE == null) {
                synchronized(this) {
                    if (INSTANCE == null) {
                        INSTANCE = TestCommandHandler(
                            textEditorEngine = textEditorEngine,
                            cursorViewModel = cursorViewModel,
                            textInputViewModel = textInputViewModel,
                            formattingViewModel = formattingViewModel,
                            paragraphViewModel = paragraphViewModel,
                            renderingViewModel = renderingViewModel
                        )
                        Log.d(TAG, "TestCommandHandler initialized with 6 specialized ViewModels")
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
     * 텍스트 입력 (TextInputViewModel)
     */
    fun insertText(text: String) {
        scope.launch {
            textInputViewModel.insertText(text)
            Log.d(TAG, "insertText: '$text'")
        }
    }

    /**
     * Bold 토글 (FormattingViewModel)
     */
    fun applyBold() {
        scope.launch {
            formattingViewModel.toggleBold()
            Log.d(TAG, "toggleBold")
        }
    }

    /**
     * Italic 토글 (FormattingViewModel)
     */
    fun applyItalic() {
        scope.launch {
            formattingViewModel.toggleItalic()
            Log.d(TAG, "toggleItalic")
        }
    }

    /**
     * 폰트 크기 변경 (FormattingViewModel) (DOCUNOTE-39)
     *
     * @param size "SMALL", "NORMAL", "LARGE" 또는 직접 숫자 (예: "16")
     */
    fun setFontSize(size: String) {
        scope.launch {
            // DOCUNOTE-39: Float 타입으로 변경
            val fontSize = when (size.uppercase()) {
                "SMALL" -> 12f
                "NORMAL" -> 14f
                "LARGE" -> 18f
                else -> {
                    // 숫자로 파싱 시도
                    size.toFloatOrNull()?.let {
                        if (FontSizePresets.isValid(it)) it else null
                    } ?: run {
                        Log.e(TAG, "Invalid font size: $size (use SMALL, NORMAL, LARGE or number 1-96)")
                        return@launch
                    }
                }
            }
            formattingViewModel.setFontSize(fontSize)
            Log.d(TAG, "setFontSize: $fontSize pt")
        }
    }

    /**
     * 커서 왼쪽 이동 (CursorViewModel)
     */
    fun moveCursorLeft() {
        scope.launch {
            cursorViewModel.moveCursorLeft()
            Log.d(TAG, "moveCursorLeft")
        }
    }

    /**
     * 커서 오른쪽 이동 (CursorViewModel)
     */
    fun moveCursorRight() {
        scope.launch {
            cursorViewModel.moveCursorRight()
            Log.d(TAG, "moveCursorRight")
        }
    }

    /**
     * 커서 위로 이동 (CursorViewModel)
     */
    fun moveCursorUp() {
        scope.launch {
            cursorViewModel.moveCursorUp()
            Log.d(TAG, "moveCursorUp")
        }
    }

    /**
     * 커서 아래로 이동 (CursorViewModel)
     */
    fun moveCursorDown() {
        scope.launch {
            cursorViewModel.moveCursorDown()
            Log.d(TAG, "moveCursorDown")
        }
    }

    /**
     * 새 단락 생성 (Enter) (TextInputViewModel)
     */
    fun createParagraph() {
        scope.launch {
            textInputViewModel.createNewParagraph()
            Log.d(TAG, "createNewParagraph")
        }
    }

    /**
     * 텍스트 삭제 (Backspace) (TextInputViewModel)
     */
    fun deleteBackward() {
        scope.launch {
            textInputViewModel.deleteText()
            Log.d(TAG, "deleteBackward")
        }
    }

    /**
     * 텍스트 삭제 (Delete) (TextInputViewModel)
     */
    fun deleteForward() {
        scope.launch {
            textInputViewModel.deleteForward()
            Log.d(TAG, "deleteForward")
        }
    }

    /**
     * 정렬 변경 (ParagraphViewModel)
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
            paragraphViewModel.applyAlignment(textAlignment)
            Log.d(TAG, "setAlignment: $textAlignment")
        }
    }

    /**
     * 현재 상태 조회 (TextEditorEngine)
     *
     * Document 구조, Run 정보, 커서 위치 등을 문자열로 반환합니다.
     */
    fun getState(): String {
        return buildString {
            val document = textEditorEngine.getDocument()
            val cursorPos = textEditorEngine.getCursorPosition()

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

            appendLine("========== Total Text ==========")
            val totalText = document.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }
            appendLine("'$totalText'")
            appendLine("Length: ${totalText.length} characters")
        }
    }

    /**
     * 입력 모드 전환
     *
     * 제약사항:
     * - TestCommandHandler는 ViewModel만 접근 가능
     * - InputMode는 이제 UI 레이어에서 관리 (EditorScreen의 로컬 상태)
     * - ViewModel에서 inputMode 제거됨 (State Hoisting)
     *
     * 대안:
     * - ADB input tap으로 DRAW 탭 버튼 클릭
     * - 또는 EditorActivity에 public 메서드 추가
     */
    fun setInputMode(mode: String) {
        Log.w(TAG, "setInputMode: Not implemented")
        Log.w(TAG, "  Limitation: InputMode is now managed in UI layer (EditorScreen)")
        Log.w(TAG, "  Alternative: Use ADB input tap <X> <Y> to click DRAW tab button")
        Log.w(TAG, "  Requested mode: $mode")
    }

    /**
     * 펜 설정 변경 (RenderingViewModel)
     *
     * @param penType "NORMAL", "PRESSURE", "HIGHLIGHTER"
     * @param color 색상 (16진수, 예: "#FF0000")
     * @param width 굵기 (Float, 예: "2.0")
     */
    fun setPenConfig(penType: String, color: String, width: String) {
        scope.launch {
            val type = when (penType.uppercase()) {
                "NORMAL" -> com.starpiece.docunote.domain.handwriting.model.PenType.PEN
                "PRESSURE" -> com.starpiece.docunote.domain.handwriting.model.PenType.PRESSURE_PEN
                "HIGHLIGHTER" -> com.starpiece.docunote.domain.handwriting.model.PenType.HIGHLIGHTER
                else -> {
                    Log.e(TAG, "Invalid pen type: $penType (use NORMAL, PRESSURE, HIGHLIGHTER)")
                    return@launch
                }
            }

            val colorInt = try {
                android.graphics.Color.parseColor(color)
            } catch (e: Exception) {
                Log.e(TAG, "Invalid color: $color (use HEX format like #FF0000)")
                0xFF000000.toInt()
            }

            val widthFloat = width.toFloatOrNull() ?: run {
                Log.e(TAG, "Invalid width: $width (use float like 2.0)")
                2.0f
            }

            val config = com.starpiece.docunote.domain.handwriting.model.PenConfig(
                penType = type,
                color = colorInt,
                baseWidth = widthFloat
            )

            renderingViewModel.setPenConfig(config)
            Log.d(TAG, "setPenConfig: type=$penType, color=$color, width=$widthFloat")
        }
    }

    /**
     * 손글씨 스트로크 그리기
     *
     * 제약사항:
     * - ViewModel을 통한 간접 구현 (Activity/View 접근 불가)
     * - 실제 터치 이벤트 시뮬레이션은 제한적
     *
     * 대안:
     * - StrokeEngine을 통해 직접 Stroke 추가
     * - 경로 데이터를 파싱하여 StrokePoint 리스트 생성
     *
     * @param path 좌표 경로 (예: "100,200;150,250;200,300")
     */
    fun drawStroke(path: String) {
        scope.launch {
            Log.w(TAG, "drawStroke: Direct stroke simulation not implemented")
            Log.w(TAG, "  Path: $path")
            Log.w(TAG, "  Limitation: ViewModel cannot access Activity/View for touch events")
            Log.w(TAG, "  Alternative: Use manual touch or ADB input swipe for testing")
        }
    }

    /**
     * 손글씨 상태 조회 (TextEditorEngine)
     *
     * Document의 DrawingElement와 Stroke 정보를 로그로 출력합니다.
     */
    fun getHandwritingState(): String {
        return buildString {
            val document = textEditorEngine.getDocument()

            appendLine("========== Handwriting State ==========")

            var totalDrawingElements = 0
            var totalStrokes = 0

            document.sections.forEachIndexed { sectionIdx, section ->
                section.paragraphs.forEachIndexed { paraIdx, paragraph ->
                    val drawingElements = paragraph.elements.filterIsInstance<com.starpiece.docunote.domain.document.model.DrawingElement>()

                    if (drawingElements.isNotEmpty()) {
                        appendLine("Section $sectionIdx, Paragraph $paraIdx:")

                        drawingElements.forEachIndexed { elemIdx, element ->
                            appendLine("  DrawingElement $elemIdx:")
                            appendLine("    Strokes: ${element.strokes.size}")
                            appendLine("    Bounds: ${element.bounds}")

                            element.strokes.forEachIndexed { strokeIdx, stroke ->
                                appendLine("      Stroke $strokeIdx:")
                                appendLine("        Points: ${stroke.points.size}")
                                appendLine("        PenType: ${stroke.penType}")
                                appendLine("        Color: #${Integer.toHexString(stroke.color)}")
                                appendLine("        BaseWidth: ${stroke.baseWidth}pt")
                            }

                            totalStrokes += element.strokes.size
                        }

                        totalDrawingElements += drawingElements.size
                    }
                }
            }

            appendLine("========== Summary ==========")
            appendLine("Total DrawingElements: $totalDrawingElements")
            appendLine("Total Strokes: $totalStrokes")
        }
    }

    /**
     * DRAW 탭 전환
     *
     * 제약사항:
     * - TestCommandHandler는 ViewModel만 접근 가능
     * - ToolbarPanel은 Activity의 View이므로 직접 접근 불가
     *
     * 대안:
     * - ADB input tap으로 DRAW 탭 버튼 클릭
     * - 또는 EditorActivity에 public 메서드 추가
     */
    fun switchToDrawTab() {
        Log.w(TAG, "switchToDrawTab: Not implemented")
        Log.w(TAG, "  Limitation: TestCommandHandler cannot access ToolbarPanel (View layer)")
        Log.w(TAG, "  Alternative: Use ADB input tap <X> <Y> to click DRAW tab button")
        Log.w(TAG, "  Workaround: Manually switch to DRAW tab before testing")
    }

    /**
     * 스타일러스 전용 모드 설정 (RenderingViewModel)
     *
     * @param enabled true: 스타일러스만 인식, false: 터치도 인식 (테스트용)
     */
    fun setStylusOnlyMode(enabled: Boolean) {
        scope.launch {
            renderingViewModel.setStylusOnlyMode(enabled)
            Log.d(TAG, "setStylusOnlyMode: $enabled")
        }
    }
}
