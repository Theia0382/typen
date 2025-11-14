package com.starpiece.docunote.presentation.viewmodel

import android.util.Log
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.presentation.viewstate.TextInputViewState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 텍스트 입력 ViewModel (DOCUNOTE-64 Stage 3)
 *
 * EditorViewModel에서 텍스트 입력/삭제 관련 책임을 분리한 클래스입니다.
 * 텍스트 삽입, 삭제, 단락 생성 기능을 담당합니다.
 *
 * 책임:
 * - 텍스트 삽입 (insertText)
 * - Composing 텍스트 처리 (setComposingText) - 한글 입력 중 조합 표시
 * - 텍스트 삭제 (deleteText, deleteForward)
 * - 새 단락 생성 (createNewParagraph)
 * - 레이아웃 재계산 및 렌더링 트리거
 *
 * Phase 3 Stage 4:
 * - setComposingText 추가 (한글 입력 중 조합 텍스트 표시)
 *
 * 분리된 함수:
 * - insertText(text)
 * - setComposingText(text) - Phase 3 Stage 4 추가
 * - deleteText(direction)
 * - deleteForward()
 * - createNewParagraph()
 *
 * @property textEditorEngine 텍스트 편집 엔진
 * @property layoutEngine 레이아웃 엔진
 * @property viewModelScope ViewModel의 코루틴 스코프
 * @property onCursorPositionUpdated 커서 위치 업데이트 콜백
 * @property onViewStateUpdated ViewState 업데이트 콜백 (renderVersion, documentModified)
 * @property onComposingTextUpdated Composing 텍스트 업데이트 콜백 (한글 조합 중)
 */
class TextInputViewModel(
    private val textEditorEngine: TextEditorEngine,
    private val layoutEngine: LayoutEngine,
    private val viewModelScope: CoroutineScope,
    private val onCursorPositionUpdated: () -> Unit,
    private val onViewStateUpdated: () -> Unit,
    private val onComposingTextUpdated: (String) -> Unit
) {
    companion object {
        private const val TAG = "TextInputViewModel"
    }

    // Phase 3 Stage 8-3: StateFlow 추가
    private val _inputState = MutableStateFlow(TextInputViewState())
    val inputState: StateFlow<TextInputViewState> = _inputState.asStateFlow()

    /**
     * Composing 텍스트 설정 (한글 입력 중 조합 표시)
     *
     * Phase 3 Stage 4 추가:
     * - IME에서 한글 조합 중일 때 호출됩니다.
     * - 예: "ㄱ" → "가" → "갑" 조합 과정을 실시간으로 화면에 표시
     * - ViewState의 composingText를 업데이트하여 렌더링
     *
     * @param text 조합 중인 텍스트 (빈 문자열이면 조합 종료)
     */
    fun setComposingText(text: String) {
        Log.d(TAG, "setComposingText() called with: '$text'")
        _inputState.value = _inputState.value.copy(composingText = text)
        onComposingTextUpdated(text)
        // DOCUNOTE-88 Stage 61: cursorPosition 업데이트 (ComposingText 렌더링 위해 필요)
        onCursorPositionUpdated()
    }

    /**
     * Composing 텍스트를 Document에 커밋
     *
     * DOCUNOTE-88 Stage 14: Edge Cases 처리
     * - 커서 이동 또는 focus 변경 시 조합 중인 텍스트를 문서에 확정
     * - composingText를 Document에 삽입하고 ""로 초기화
     * - 레이아웃 재계산 및 렌더링 트리거
     */
    fun commitComposingText() {
        viewModelScope.launch {
            val text = _inputState.value.composingText
            if (text.isNotEmpty()) {
                Log.d(TAG, "commitComposingText() called with: '$text'")
                textEditorEngine.insertText(text)
                onCursorPositionUpdated()
                layoutEngine.calculateLayout(textEditorEngine.getDocument())
                onViewStateUpdated()

                _inputState.value = _inputState.value.copy(composingText = "")
                onComposingTextUpdated("")
            }
        }
    }

    /**
     * 텍스트 입력
     *
     * Phase 1.5 개선:
     * - 줄바꿈 문자('\n') 감지 시 createNewParagraph() 호출
     * - 멀티라인 EditText에서 Enter 키가 '\n'으로 입력되는 경우 처리
     *
     * @param text 삽입할 텍스트
     */
    fun insertText(text: String) {
        viewModelScope.launch {
            Log.d(TAG, "insertText() called with: '$text'")

            // 줄바꿈 문자 감지 (멀티라인 EditText에서 Enter 키 입력)
            if (text == "\n") {
                Log.d(TAG, "Newline detected, calling createNewParagraph()")
                createNewParagraph()
                return@launch
            }

            // 일반 텍스트 입력
            textEditorEngine.insertText(text)
            onCursorPositionUpdated()

            val doc = textEditorEngine.getDocument()
            val totalText = doc.sections.flatMap { it.paragraphs }
                .flatMap { it.runs }
                .joinToString("") { it.text }
            val paragraphCount = doc.sections.sumOf { it.paragraphs.size }

            Log.d(TAG, "After insertText: Paragraphs=$paragraphCount, TotalText='$totalText'")

            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            onViewStateUpdated()
        }
    }

    /**
     * 텍스트 삭제 (Backspace)
     *
     * @param direction 삭제 방향 (기본값: BACKWARD)
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD) {
        viewModelScope.launch {
            textEditorEngine.deleteText(direction)
            onCursorPositionUpdated()
            // StateFlow 업데이트는 참조 동일성 문제로 제거
            // _document.value = textEditorEngine.getDocument()
            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            onViewStateUpdated()
        }
    }

    /**
     * 커서 뒤 텍스트 삭제 (Delete 키)
     *
     * DeleteDirection.FORWARD를 사용하여 커서 뒤의 문자를 삭제합니다.
     */
    fun deleteForward() {
        viewModelScope.launch {
            Log.d(TAG, "deleteForward() called")
            textEditorEngine.deleteText(DeleteDirection.FORWARD)
            onCursorPositionUpdated()
            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            onViewStateUpdated()
        }
    }

    /**
     * 새 단락 생성 (Enter 키 처리)
     */
    fun createNewParagraph() {
        viewModelScope.launch {
            Log.d(TAG, "createNewParagraph() called")

            textEditorEngine.createNewParagraph()
            onCursorPositionUpdated()

            val doc = textEditorEngine.getDocument()
            val paragraphCount = doc.sections.sumOf { it.paragraphs.size }
            Log.d(TAG, "After createNewParagraph: Paragraphs=$paragraphCount")

            layoutEngine.calculateLayout(textEditorEngine.getDocument())
            onViewStateUpdated()
        }
    }
}
