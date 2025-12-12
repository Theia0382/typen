package com.starpiece.docunote.application.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.common.input.KeyInput
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.editor.model.Selection
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import com.starpiece.docunote.domain.editor.model.Selection as SelectionInfo
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 텍스트 편집 ViewModel (MVP Phase 1)
 *
 * UI와 TextEditorEngine 사이의 중개자 역할을 합니다.
 * MVVM 패턴의 ViewModel로서 편집 상태를 관리하고 UI 이벤트를 처리합니다.
 *
 * MVP Phase 1:
 * - 기본 텍스트 입력/삭제
 * - 커서 관리
 * - 간단한 서식 적용
 * - 정렬 변경
 *
 * Phase 2 추가:
 * - 선택 영역 관리
 * - Undo/Redo
 * - 복사/붙여넣기
 *
 * 사용 예시:
 * ```kotlin
 * class EditorActivity : AppCompatActivity() {
 *     private val viewModel: TextEditorViewModel by viewModels()
 *
 *     override fun onCreate(savedInstanceState: Bundle?) {
 *         super.onCreate(savedInstanceState)
 *
 *         // 렌더링 트리거 관찰
 *         lifecycleScope.launch {
 *             viewModel.renderTrigger.collect {
 *                 editorView.invalidate() // 화면 다시 그리기
 *             }
 *         }
 *
 *         // 커서 위치 관찰
 *         lifecycleScope.launch {
 *             viewModel.cursorPosition.collect { position ->
 *                 // 커서 표시 업데이트
 *             }
 *         }
 *     }
 * }
 * ```
 *
 * @property document 편집 대상 문서
 * @property textEditorEngine 텍스트 편집 엔진
 * @property cursorManager 커서 관리자
 * @property selectionManager 선택 영역 관리자 (Phase 2+)
 */
class TextEditorViewModel(
    private val document: Document,
    private val textEditorEngine: TextEditorEngine,
    private val cursorManager: CursorManager,
    private val selectionManager: SelectionManager
) : ViewModel() {

    // 현재 커서 위치 (UI 표시용)
    private val _cursorPosition = MutableStateFlow<CursorPosition?>(null)
    val cursorPosition: StateFlow<CursorPosition?> = _cursorPosition.asStateFlow()

    // 현재 서식 (도구 모음 UI 업데이트용)
    private val _currentFormat = MutableStateFlow(SimpleTextFormat())
    val currentFormat: StateFlow<SimpleTextFormat> = _currentFormat.asStateFlow()

    // 선택 영역 상태 (Phase 2+, UI 표시용)
    private val _selectionState = MutableStateFlow<Selection?>(null)
    val selectionState: StateFlow<Selection?> = _selectionState.asStateFlow()

    // 렌더링 필요 트리거
    private val _renderTrigger = MutableSharedFlow<Unit>()
    val renderTrigger: SharedFlow<Unit> = _renderTrigger.asSharedFlow()

    init {
        // 커서 깜빡임 시작
        cursorManager.showCursor()

        // 커서 깜빡임 시 렌더링 트리거
        cursorManager.setRenderCallback {
            viewModelScope.launch {
                _renderTrigger.emit(Unit)
            }
        }

        // 초기 커서 위치 설정
        updateCursorPosition()
    }

    /**
     * 텍스트 입력
     *
     * @param text 삽입할 텍스트
     */
    fun insertText(text: String) {
        viewModelScope.launch {
            textEditorEngine.insertText(text)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 텍스트 삭제
     *
     * @param direction 삭제 방향 (기본값: BACKWARD)
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD) {
        viewModelScope.launch {
            textEditorEngine.deleteText(direction)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * Platform-independent 키 이벤트 처리
     *
     * @param keyInput 도메인 레벨 키 입력 (no Android Framework dependencies)
     * @return 처리 여부
     */
    fun handleKeyInput(keyInput: KeyInput): Boolean {
        return textEditorEngine.handleKeyInput(keyInput).also { handled ->
            if (handled) {
                viewModelScope.launch {
                    updateCursorPosition()
                    triggerRender()
                }
            }
        }
    }

    /**
     * Legacy key event handler (deprecated)
     *
     * @deprecated Use [handleKeyInput] instead
     * @param keyCode Android KeyEvent code
     * @return false (no direct handling possible)
     */
    @Deprecated("Use handleKeyInput(KeyInput) instead")
    fun handleKeyEvent(keyCode: Int): Boolean {
        return false  // No direct mapping from Android keyCode to domain KeyCode
    }

    /**
     * 커서 이동
     *
     * MVP: LEFT/RIGHT만 지원
     * Phase 2: UP/DOWN 추가
     *
     * @param direction 이동 방향
     */
    fun moveCursor(direction: CursorDirection) {
        viewModelScope.launch {
            textEditorEngine.moveCursor(direction)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 화면 터치로 커서 위치 설정
     *
     * Phase 3: Stateless hitTest() 사용 - ViewportState를 파라미터로 전달받음
     *
     * @param screenX 화면 X 좌표 (픽셀)
     * @param screenY 화면 Y 좌표 (픽셀)
     * @param positionCalculator 좌표 변환기
     * @param viewportState 현재 viewport 상태
     */
    fun setCursorByScreenTouch(
        screenX: Float,
        screenY: Float,
        positionCalculator: PositionCalculator,
        viewportState: com.starpiece.docunote.domain.layout.ViewportState
    ) {
        viewModelScope.launch {
            val result = positionCalculator.hitTest(screenX, screenY, viewportState)

            when (result) {
                is com.starpiece.docunote.domain.layout.HitTestResult.Success -> {
                    val position = com.starpiece.docunote.domain.layout.model.DocumentPosition(
                        section = result.section,
                        paragraph = result.paragraph,
                        run = result.run,
                        offset = result.localOffset
                    )
                    textEditorEngine.setCursorPosition(position)
                    updateCursorPosition()
                    triggerRender()
                }
                is com.starpiece.docunote.domain.layout.HitTestResult.OutOfBounds -> {
                    // 문서 밖 클릭 - 무시
                }
                is com.starpiece.docunote.domain.layout.HitTestResult.NoParagraphFound -> {
                    // Fallback: 첫 Paragraph로 이동
                    result.section?.paragraphs?.firstOrNull()?.let { firstParagraph ->
                        val position = com.starpiece.docunote.domain.layout.model.DocumentPosition(
                            section = result.section,
                            paragraph = firstParagraph,
                            run = firstParagraph.runs.filterIsInstance<com.starpiece.docunote.domain.document.model.Run>().firstOrNull(),
                            offset = 0
                        )
                        textEditorEngine.setCursorPosition(position)
                        updateCursorPosition()
                        triggerRender()
                    }
                }
                is com.starpiece.docunote.domain.layout.HitTestResult.NoRunFound -> {
                    // Fallback: Paragraph 끝으로 이동
                    val paragraphLength = result.paragraph.runs.sumOf { it.text.length }
                    val position = com.starpiece.docunote.domain.layout.model.DocumentPosition(
                        section = result.paragraph.let { p ->
                            textEditorEngine.getDocument().sections.find { it.paragraphs.contains(p) }
                        } ?: textEditorEngine.getDocument().sections.first(),
                        paragraph = result.paragraph,
                        run = result.paragraph.runs.filterIsInstance<com.starpiece.docunote.domain.document.model.Run>().lastOrNull(),
                        offset = paragraphLength
                    )
                    textEditorEngine.setCursorPosition(position)
                    updateCursorPosition()
                    triggerRender()
                }
            }
        }
    }

    /**
     * 서식 적용
     *
     * MVP: 다음 입력에만 적용 (선택 영역 없음)
     * Phase 2: 선택 영역에 적용
     *
     * @param format 적용할 서식
     */
    fun applyFormat(format: SimpleTextFormat) {
        viewModelScope.launch {
            textEditorEngine.applyFormat(format)
            _currentFormat.value = format
            // MVP: 다음 입력에만 적용되므로 렌더링 불필요
        }
    }

    /**
     * Bold 토글
     *
     * 현재 서식의 Bold를 토글합니다.
     */
    fun toggleBold() {
        val newFormat = _currentFormat.value.copy(isBold = !_currentFormat.value.isBold)
        applyFormat(newFormat)
    }

    /**
     * Italic 토글
     *
     * 현재 서식의 Italic를 토글합니다.
     */
    fun toggleItalic() {
        val newFormat = _currentFormat.value.copy(isItalic = !_currentFormat.value.isItalic)
        applyFormat(newFormat)
    }

    /**
     * 정렬 변경
     *
     * MVP: 현재 커서가 있는 Paragraph의 정렬 변경
     * Phase 2: 선택된 여러 Paragraph에 적용
     *
     * @param alignment 정렬 방식
     */
    fun applyAlignment(alignment: TextAlignment) {
        viewModelScope.launch {
            textEditorEngine.applyAlignment(alignment)
            triggerRender()
        }
    }

    /**
     * 새 단락 생성 (Enter 키 처리)
     */
    fun createNewParagraph() {
        viewModelScope.launch {
            textEditorEngine.createNewParagraph()
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 현재 커서 위치 업데이트
     *
     * TextEditorEngine에서 커서 위치를 가져와서
     * StateFlow와 CursorManager를 업데이트합니다.
     */
    private fun updateCursorPosition() {
        val position = textEditorEngine.getCursorPosition()
        _cursorPosition.value = position
        cursorManager.updatePosition(position)
    }

    /**
     * 렌더링 트리거
     *
     * UI에 화면을 다시 그리도록 신호를 보냅니다.
     */
    private suspend fun triggerRender() {
        _renderTrigger.emit(Unit)
    }

    // ===== Phase 2: 선택 영역 관련 메서드 =====

    /**
     * 드래그로 선택 영역 설정 시작
     *
     * 사용자가 길게 누르기를 시작할 때 호출됩니다.
     * 초기 선택 영역을 빈 상태로 설정합니다.
     *
     * Phase 3: Stateless hitTest() 사용
     *
     * @param screenX 터치 시작 X 좌표 (픽셀)
     * @param screenY 터치 시작 Y 좌표 (픽셀)
     * @param positionCalculator 좌표 변환기
     * @param viewportState 현재 viewport 상태
     */
    fun startSelection(
        screenX: Float,
        screenY: Float,
        positionCalculator: PositionCalculator,
        viewportState: com.starpiece.docunote.domain.layout.ViewportState
    ) {
        viewModelScope.launch {
            val result = positionCalculator.hitTest(screenX, screenY, viewportState)

            when (result) {
                is com.starpiece.docunote.domain.layout.HitTestResult.Success -> {
                    // 초기 선택 영역 설정 (빈 선택, startOffset == endOffset)
                    // Phase 6: State Machine API 사용
                    // DOCUNOTE-90 Stage 25: setSelection() deprecated, 추후 transitionToRange()로 교체 예정
                    @Suppress("DEPRECATION")
                    selectionManager.setSelection(
                        paragraph = result.paragraph,
                        startOffset = result.localOffset,
                        endOffset = result.localOffset
                    )

                    // Phase 6: State Machine이 자동 관리
                    // Note: getSelection()은 deprecated이지만 내부적으로 State Machine 사용
                    @Suppress("DEPRECATION")
                    _selectionState.value = selectionManager.getSelection()
                    triggerRender()

                    Log.d(TAG, "startSelection() - offset=${result.localOffset}")
                }
                else -> {
                    Log.w(TAG, "startSelection() failed: $result")
                    // 선택 시작 실패 - 무시
                }
            }
        }
    }

    /**
     * 드래그 중 선택 영역 업데이트 (DOCUNOTE-35 Stage 7)
     *
     * 사용자가 드래그하는 동안 호출됩니다.
     * 선택 영역의 endOffset을 업데이트하며, Paragraph 경계를 넘으면 멀티 선택으로 전환합니다.
     *
     * Phase 3: Stateless hitTest() 사용
     * DOCUNOTE-35 Stage 7: Paragraph 경계 감지 → 멀티 선택 전환
     *
     * 로직:
     * 1. 현재 선택 정보 확인 (startParagraph, startOffset)
     * 2. hitTest로 현재 드래그 위치의 Paragraph 결정
     * 3. 동일 Paragraph인 경우: 단일 선택 업데이트
     * 4. 다른 Paragraph인 경우: 멀티 선택으로 전환 (SelectionManagerImpl.setSelectionMulti)
     *
     * @param screenX 현재 터치 X 좌표 (픽셀)
     * @param screenY 현재 터치 Y 좌표 (픽셀)
     * @param positionCalculator 좌표 변환기
     * @param viewportState 현재 viewport 상태
     */
    fun updateSelection(
        screenX: Float,
        screenY: Float,
        positionCalculator: PositionCalculator,
        viewportState: com.starpiece.docunote.domain.layout.ViewportState
    ) {
        viewModelScope.launch {
            // Phase 6: State Machine 사용 (deprecated wrapper를 통해)
            @Suppress("DEPRECATION")
            val currentSelection = selectionManager.getSelection() as? com.starpiece.docunote.domain.editor.model.Selection.Single ?: return@launch
            val result = positionCalculator.hitTest(screenX, screenY, viewportState)

            when (result) {
                is com.starpiece.docunote.domain.layout.HitTestResult.Success -> {
                    val startParagraph = currentSelection.paragraph
                    val endParagraph = result.paragraph
                    val startOffset = currentSelection.startOffset
                    val endOffset = result.localOffset

                    // DOCUNOTE-35 Stage 7: Paragraph 경계 감지
                    if (endParagraph != startParagraph) {
                        // 다른 Paragraph로 드래그 → 멀티 선택으로 전환
                        val allParagraphs = document.getAllParagraphs()

                        // SelectionManagerImpl 인스턴스 확인
                        if (selectionManager is com.starpiece.docunote.domain.editor.SelectionManagerImpl) {
                            selectionManager.setSelectionMulti(
                                startParagraph = startParagraph,
                                startOffset = startOffset,
                                endParagraph = endParagraph,
                                endOffset = endOffset,
                                documentParagraphs = allParagraphs
                            )

                            // Phase 6: State Machine이 자동 관리
                            @Suppress("DEPRECATION")
                            _selectionState.value = selectionManager.getSelection()
                            triggerRender()

                            Log.d(TAG, "updateSelection() - Multi-paragraph selection: " +
                                    "para1=${startParagraph.id}[${startOffset}] → para2=${endParagraph.id}[${endOffset}]")
                        } else {
                            Log.w(TAG, "updateSelection() - selectionManager is not SelectionManagerImpl, cannot enable multi-selection")
                        }
                    } else {
                        // 동일 Paragraph 내 드래그 → 단일 선택 유지
                        @Suppress("DEPRECATION")
                        selectionManager.setSelection(
                            paragraph = startParagraph,
                            startOffset = startOffset,
                            endOffset = endOffset
                        )

                        // Phase 6: State Machine이 자동 관리
                        @Suppress("DEPRECATION")
                        _selectionState.value = selectionManager.getSelection()
                        triggerRender()

                        Log.d(TAG, "updateSelection() - Single-paragraph selection: endOffset=${endOffset}")
                    }
                }
                else -> {
                    Log.w(TAG, "updateSelection() failed: $result")
                    // 선택 업데이트 실패 - 기존 선택 유지
                }
            }
        }
    }

    /**
     * 선택 영역 해제
     *
     * 선택 영역을 제거하고 일반 편집 모드로 돌아갑니다.
     *
     * Phase 6: State Machine API 사용 (transitionToNone)
     */
    fun clearSelection() {
        viewModelScope.launch {
            // Phase 6: State Machine API 사용 (deprecated wrapper를 통해)
            @Suppress("DEPRECATION")
            selectionManager.clearSelection()
            _selectionState.value = null
            triggerRender()

            Log.d(TAG, "clearSelection()")
        }
    }

    /**
     * 선택 영역 삭제
     *
     * 선택된 텍스트를 삭제하고 커서를 선택 시작 위치로 이동합니다.
     */
    fun deleteSelection() {
        viewModelScope.launch {
            if (selectionManager.deleteSelection()) {
                _selectionState.value = null
                updateCursorPosition()
                triggerRender()

                Log.d(TAG, "deleteSelection() - selection deleted")
            }
        }
    }

    /**
     * 선택 영역 복사
     *
     * 선택된 텍스트를 반환합니다.
     * Android 클립보드에 복사하는 것은 UI 레이어에서 처리합니다.
     *
     * @return 복사된 텍스트 또는 null (선택 영역이 없음)
     */
    fun copySelection(): String? {
        val text = selectionManager.copySelection()
        Log.d(TAG, "copySelection() - text='$text'")
        return text
    }

    /**
     * 선택 영역에 붙여넣기
     *
     * 선택된 텍스트를 삭제하고 새 텍스트를 삽입합니다.
     * 선택 영역이 없으면 현재 커서 위치에 삽입합니다.
     *
     * @param text 붙여넣을 텍스트
     */
    fun pasteAtSelection(text: String) {
        viewModelScope.launch {
            selectionManager.pasteAtSelection(text)
            _selectionState.value = null  // 붙여넣기 후 선택 해제
            updateCursorPosition()
            triggerRender()

            Log.d(TAG, "pasteAtSelection() - text='$text'")
        }
    }

    /**
     * 선택 영역에 서식 적용
     *
     * 선택된 텍스트의 서식을 변경합니다.
     * Run 분할/병합이 발생할 수 있습니다.
     *
     * @param format 적용할 서식
     */
    fun applyFormatToSelection(format: SimpleTextFormat) {
        viewModelScope.launch {
            val textFormat = simpleFormatToTextFormat(format)
            if (selectionManager.applyFormatToSelection(textFormat)) {
                triggerRender()

                Log.d(TAG, "applyFormatToSelection() - format=$textFormat")
            }
        }
    }

    /**
     * SimpleTextFormat을 TextFormat으로 변환
     *
     * ViewModel의 SimpleTextFormat을 Domain의 TextFormat으로 변환합니다.
     *
     * DOCUNOTE-39: fontSize가 Float 타입으로 변경됨, FontSizePresets.toHalfPoints() 사용
     *
     * @param simple UI 레이어의 간단한 서식
     * @return Domain 레이어의 완전한 서식
     */
    private fun simpleFormatToTextFormat(simple: SimpleTextFormat): TextFormat {
        // DOCUNOTE-39: Float 포인트를 half-points로 변환
        val fontSizeHalfPoints = FontSizePresets.toHalfPoints(simple.fontSize)

        return TextFormat(
            bold = simple.isBold,
            italic = simple.isItalic,
            fontSize = fontSizeHalfPoints,
            fontFamily = simple.fontFamily
        )
    }

    /**
     * ViewModel 정리
     *
     * 커서 깜빡임 애니메이션을 중지합니다.
     */
    override fun onCleared() {
        super.onCleared()
        cursorManager.release()
    }

    companion object {
        private const val TAG = "TextEditorViewModel"
    }
}

/**
 * TextEditorViewModel Factory
 *
 * ViewModel 생성을 위한 Factory 클래스입니다.
 * 의존성 주입 없이 ViewModel을 생성할 때 사용합니다.
 *
 * Phase 2: SelectionManager 추가
 *
 * 사용 예시:
 * ```kotlin
 * val factory = TextEditorViewModelFactory(document, textEditorEngine, cursorManager, selectionManager)
 * val viewModel: TextEditorViewModel by viewModels { factory }
 * ```
 */
class TextEditorViewModelFactory(
    private val document: Document,
    private val textEditorEngine: TextEditorEngine,
    private val cursorManager: CursorManager,
    private val selectionManager: SelectionManager
) : androidx.lifecycle.ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TextEditorViewModel::class.java)) {
            return TextEditorViewModel(document, textEditorEngine, cursorManager, selectionManager) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
