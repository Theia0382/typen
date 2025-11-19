package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.common.input.KeyCode
import com.starpiece.docunote.domain.common.input.KeyInput
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.DeleteDirection

/**
 * 키보드 및 IME 입력 처리기
 *
 * Android 입력 시스템(KeyEvent, IME)과 TextEditorEngine 사이의 어댑터 역할을 합니다.
 * UI Layer의 입력 이벤트를 편집 로직으로 변환합니다.
 *
 * MVP Phase 1:
 * - 기본 키 입력 (문자, 특수 키)
 * - IME 입력 (한글, 영어)
 *
 * Phase 2 추가:
 * - Ctrl+C/V/X (복사/붙여넣기/잘라내기)
 * - Shift+화살표 (텍스트 선택)
 * - Ctrl+Z/Y (Undo/Redo)
 *
 * 사용 예시:
 * ```kotlin
 * val inputHandler = InputHandler(textEditorEngine)
 *
 * override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
 *     if (inputHandler.handleKeyEvent(event)) {
 *         return true
 *     }
 *     return super.onKeyDown(keyCode, event)
 * }
 * ```
 *
 * @property textEditorEngine 텍스트 편집 엔진
 */
class InputHandler(
    private val textEditorEngine: TextEditorEngine
) {

    // IME 조합 중인 텍스트 (한글 입력 시: "ㄱ", "가", "갈" 등)
    private var imeComposingText: String = ""

    /**
     * Platform-independent key input 처리
     *
     * Domain layer에서 platform-independent [KeyInput]을 처리합니다.
     * Android KeyEvent → KeyInput 변환은 presentation layer에서 수행합니다.
     *
     * MVP Phase 1:
     * - 특수 키: Enter, Backspace, Delete, 화살표
     * - 일반 문자: unicodeChar 추출하여 삽입
     *
     * Phase 2 추가:
     * - Ctrl+C/V/X: 복사/붙여넣기/잘라내기
     * - Ctrl+Z/Y: Undo/Redo
     * - Shift+화살표: 텍스트 선택
     *
     * @param keyInput Domain-level key input (no Android Framework dependencies)
     * @return true: 처리됨, false: 처리 안 됨
     */
    fun handleKeyInput(keyInput: KeyInput): Boolean {
        // 1. 특수 키 처리 (TextEditorEngine에 위임)
        if (textEditorEngine.handleKeyInput(keyInput)) {
            return true
        }

        // 2. 일반 문자 입력
        val unicodeChar = keyInput.unicodeChar
        if (unicodeChar != null && !Character.isISOControl(unicodeChar.code)) {
            handleCharacterInput(unicodeChar)
            return true
        }

        return false
    }

    /**
     * Legacy key event handler (deprecated)
     *
     * @deprecated Use [handleKeyInput] instead
     * @param event Android KeyEvent
     * @return false (no handling without KeyInput)
     */
    @Deprecated("Use handleKeyInput(KeyInput) instead")
    fun handleKeyEvent(event: Any): Boolean {
        return false  // Cannot handle without platform-independent conversion
    }

    /**
     * 단일 문자 입력
     *
     * 키보드로 입력된 단일 문자를 Document에 삽입합니다.
     *
     * @param char 입력할 문자
     */
    fun handleCharacterInput(char: Char) {
        textEditorEngine.insertText(char.toString())
    }

    /**
     * IME 입력 (한글, 중국어 등)
     *
     * Android InputConnection.commitText() 호출 시
     * IME에서 확정된 텍스트를 삽입합니다.
     *
     * MVP: 기본 구현
     * Phase 2: 조합 중인 텍스트 미리보기 지원
     *
     * @param text IME에서 확정된 텍스트
     *
     * 사용 예시:
     * ```kotlin
     * override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
     *     text?.let { inputHandler.handleIMEInput(it.toString()) }
     *     return true
     * }
     * ```
     */
    fun handleIMEInput(text: String) {
        // IME 조합 완료 → 확정된 텍스트 삽입
        imeComposingText = ""
        textEditorEngine.insertText(text)
    }

    /**
     * IME 조합 중인 텍스트 업데이트
     *
     * Android InputConnection.setComposingText() 호출 시
     * 조합 중인 텍스트 상태를 업데이트합니다.
     *
     * MVP 간소화: 조합 텍스트 표시 미구현 (확정된 텍스트만 삽입)
     * Phase 2: 조합 중인 텍스트 미리보기 표시 (회색 텍스트)
     *
     * @param composing 조합 중인 텍스트 (예: "ㄱ", "가", "갈")
     *
     * 사용 예시:
     * ```kotlin
     * override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
     *     text?.let { inputHandler.handleIMEComposing(it.toString()) }
     *     return true
     * }
     * ```
     */
    fun handleIMEComposing(composing: String) {
        imeComposingText = composing
        // MVP: 아무 동작 안 함 (확정 시에만 삽입)
        // Phase 2: 미리보기 표시 (회색 텍스트)
        //   - 기존 조합 텍스트 삭제
        //   - 새 조합 텍스트 임시 표시
    }

    /**
     * Backspace 키 처리
     *
     * 커서 앞의 문자를 삭제합니다.
     */
    fun handleBackspace() {
        textEditorEngine.deleteText(DeleteDirection.BACKWARD)
    }

    /**
     * Delete 키 처리
     *
     * 커서 뒤의 문자를 삭제합니다.
     */
    fun handleDelete() {
        textEditorEngine.deleteText(DeleteDirection.FORWARD)
    }

    /**
     * Enter 키 처리
     *
     * 새 단락을 생성합니다.
     */
    fun handleEnter() {
        textEditorEngine.createNewParagraph()
    }

    /**
     * 화살표 키 처리
     *
     * MVP: LEFT/RIGHT만 지원
     * Phase 2: UP/DOWN 추가
     *
     * @param direction 이동 방향
     */
    fun handleArrowKeys(direction: CursorDirection) {
        textEditorEngine.moveCursor(direction)
    }

    /**
     * 현재 IME 조합 중인 텍스트 가져오기
     *
     * Phase 2: 조합 텍스트 미리보기 표시 시 사용
     *
     * @return 조합 중인 텍스트 (없으면 빈 문자열)
     */
    fun getComposingText(): String {
        return imeComposingText
    }

    /**
     * IME 조합 취소
     *
     * Android InputConnection.finishComposingText() 호출 시
     * 조합 중인 텍스트를 확정 없이 종료합니다.
     */
    fun finishComposing() {
        imeComposingText = ""
        // Phase 2: 조합 텍스트 미리보기 제거
    }
}
