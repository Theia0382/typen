package com.starpiece.docunote.presentation.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.PositionCalculator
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
 */
class TextEditorViewModel(
    private val document: Document,
    private val textEditorEngine: TextEditorEngine,
    private val cursorManager: CursorManager
) : ViewModel() {

    // 현재 커서 위치 (UI 표시용)
    private val _cursorPosition = MutableStateFlow<CursorPosition?>(null)
    val cursorPosition: StateFlow<CursorPosition?> = _cursorPosition.asStateFlow()

    // 현재 서식 (도구 모음 UI 업데이트용)
    private val _currentFormat = MutableStateFlow(SimpleTextFormat())
    val currentFormat: StateFlow<SimpleTextFormat> = _currentFormat.asStateFlow()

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
     * 키 이벤트 처리
     *
     * @param keyCode Android KeyEvent 코드
     * @return 처리 여부
     */
    fun handleKeyEvent(keyCode: Int): Boolean {
        return textEditorEngine.handleKeyEvent(keyCode).also { handled ->
            if (handled) {
                viewModelScope.launch {
                    updateCursorPosition()
                    triggerRender()
                }
            }
        }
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
     * @param screenX 화면 X 좌표 (픽셀)
     * @param screenY 화면 Y 좌표 (픽셀)
     * @param positionCalculator 좌표 변환기
     */
    fun setCursorByScreenTouch(
        screenX: Float,
        screenY: Float,
        positionCalculator: PositionCalculator
    ) {
        viewModelScope.launch {
            val position = positionCalculator.hitTest(screenX, screenY)
            textEditorEngine.setCursorPosition(position)
            updateCursorPosition()
            triggerRender()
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

    /**
     * ViewModel 정리
     *
     * 커서 깜빡임 애니메이션을 중지합니다.
     */
    override fun onCleared() {
        super.onCleared()
        cursorManager.release()
    }
}

/**
 * TextEditorViewModel Factory
 *
 * ViewModel 생성을 위한 Factory 클래스입니다.
 * 의존성 주입 없이 ViewModel을 생성할 때 사용합니다.
 *
 * 사용 예시:
 * ```kotlin
 * val factory = TextEditorViewModelFactory(document, textEditorEngine, cursorManager)
 * val viewModel: TextEditorViewModel by viewModels { factory }
 * ```
 */
class TextEditorViewModelFactory(
    private val document: Document,
    private val textEditorEngine: TextEditorEngine,
    private val cursorManager: CursorManager
) : androidx.lifecycle.ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TextEditorViewModel::class.java)) {
            return TextEditorViewModel(document, textEditorEngine, cursorManager) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
