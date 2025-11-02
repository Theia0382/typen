package com.starpiece.docunote.presentation.ui

import com.starpiece.docunote.presentation.ui.editor.CursorViewModel
import com.starpiece.docunote.presentation.ui.editor.TextInputViewModel
import com.starpiece.docunote.presentation.ui.input.InputMode

/**
 * EditorPresenter (MVP Pattern)
 *
 * EditorActivity의 비즈니스 로직을 담당합니다.
 * Android 프레임워크에 의존하지 않으므로 순수 JUnit 테스트 가능합니다.
 *
 * 책임:
 * - 사용자 액션을 ViewModel 호출로 변환
 * - ViewModel 상태 변화를 View 업데이트로 변환
 * - 비즈니스 로직 (예: Undo 가능 여부 체크)
 *
 * Phase 1: 기본 텍스트 입력 처리
 * Phase 2: Undo/Redo, 저장, 모드 전환 로직 추가
 * Phase 3: EditorViewModel 분해 (DOCUNOTE-64 Stage 5)
 *   - EditorViewModel 대신 specialized ViewModels 사용
 *   - TextInputViewModel: 텍스트 입력/삭제/단락 생성
 *   - CursorViewModel: 커서 이동
 *
 * MVP Pattern 장점:
 * - Activity 로직의 80%를 테스트 가능하게 만들기
 * - 비즈니스 로직과 UI 로직 완전 분리
 * - Android 프레임워크 의존성 없음 (순수 Kotlin)
 * - Phase 2/3 확장 시 Presenter만 수정하면 됨
 *
 * 사용 예시:
 * ```kotlin
 * class EditorActivity : AppCompatActivity(), EditorView {
 *     private lateinit var presenter: EditorPresenter
 *
 *     override fun onCreate(savedInstanceState: Bundle?) {
 *         super.onCreate(savedInstanceState)
 *         presenter = EditorPresenter(
 *             view = this,
 *             textInputViewModel = textInputViewModel,
 *             cursorViewModel = cursorViewModel
 *         )
 *
 *         // 사용자 입력 처리
 *         imeEditText.addTextChangedListener { text ->
 *             presenter.handleTextInput(text.toString())
 *         }
 *     }
 * }
 * ```
 *
 * @property view EditorView 인터페이스 (Activity가 구현)
 * @property textInputViewModel 텍스트 입력 관리 ViewModel
 * @property cursorViewModel 커서 관리 ViewModel
 */
class EditorPresenter(
    private val view: EditorView,
    private val textInputViewModel: TextInputViewModel,
    private val cursorViewModel: CursorViewModel
) {

    /**
     * 텍스트 입력 처리
     *
     * 사용자가 텍스트를 입력하면 TextInputViewModel에 전달하고 화면을 갱신합니다.
     *
     * Phase 3: TextInputViewModel 사용
     *
     * @param text 입력된 텍스트
     */
    fun handleTextInput(text: String) {
        textInputViewModel.insertText(text)
        view.renderDocument()
    }

    /**
     * 텍스트 삭제 (Backspace)
     *
     * Backspace 키가 눌리면 현재 커서 앞의 문자를 삭제합니다.
     *
     * Phase 3: TextInputViewModel 사용
     */
    fun handleBackspace() {
        textInputViewModel.deleteText()
        view.renderDocument()
    }

    /**
     * 앞 문자 삭제 (Delete)
     *
     * Delete 키가 눌리면 현재 커서 뒤의 문자를 삭제합니다.
     *
     * Phase 3: TextInputViewModel 사용
     */
    fun handleForwardDelete() {
        textInputViewModel.deleteForward()
        view.renderDocument()
    }

    /**
     * Enter 키 (새 단락 생성)
     *
     * Enter 키가 눌리면 새로운 단락을 생성하고 커서를 이동합니다.
     *
     * Phase 3: TextInputViewModel 사용
     */
    fun handleEnter() {
        textInputViewModel.createNewParagraph()
        view.renderDocument()
    }

    /**
     * 커서 왼쪽 이동
     *
     * 왼쪽 화살표 키가 눌리면 커서를 왼쪽으로 한 문자 이동합니다.
     *
     * Phase 3: CursorViewModel 사용
     */
    fun handleCursorLeft() {
        cursorViewModel.moveCursorLeft()
        view.renderDocument()
    }

    /**
     * 커서 오른쪽 이동
     *
     * 오른쪽 화살표 키가 눌리면 커서를 오른쪽으로 한 문자 이동합니다.
     *
     * Phase 3: CursorViewModel 사용
     */
    fun handleCursorRight() {
        cursorViewModel.moveCursorRight()
        view.renderDocument()
    }

    /**
     * 커서 위로 이동
     *
     * 위쪽 화살표 키가 눌리면 커서를 위로 한 줄 이동합니다.
     *
     * Phase 3: CursorViewModel 사용
     */
    fun handleCursorUp() {
        cursorViewModel.moveCursorUp()
        view.renderDocument()
    }

    /**
     * 커서 아래로 이동
     *
     * 아래쪽 화살표 키가 눌리면 커서를 아래로 한 줄 이동합니다.
     *
     * Phase 3: CursorViewModel 사용
     */
    fun handleCursorDown() {
        cursorViewModel.moveCursorDown()
        view.renderDocument()
    }

    /**
     * 입력 모드 전환 (Phase 2)
     *
     * 입력 모드를 전환하고 키보드 표시 상태를 변경합니다.
     * - TextInput: 키보드 표시
     * - HandwritingInput: 키보드 숨김
     * - ShapeDrawing: 키보드 숨김
     *
     * @param newMode 새 입력 모드
     */
    fun handleModeSwitch(newMode: InputMode) {
        // Phase 2에서 구현:
        // viewModel.setInputMode(newMode)
        when (newMode) {
            InputMode.TextInput -> view.showKeyboard()
            InputMode.HandwritingInput, InputMode.ShapeDrawing -> view.hideKeyboard()
        }
    }

    /**
     * Undo (Phase 2)
     *
     * Undo 가능 여부를 확인하고 실행합니다.
     * Undo 후 Undo/Redo 버튼 상태를 업데이트합니다.
     */
    fun handleUndo() {
        // Phase 2에서 구현:
        // if (viewModel.canUndo()) {
        //     viewModel.undo()
        //     view.renderDocument()
        //     view.updateUndoRedoButtons(viewModel.canUndo(), viewModel.canRedo())
        // }
    }

    /**
     * Redo (Phase 2)
     *
     * Redo 가능 여부를 확인하고 실행합니다.
     * Redo 후 Undo/Redo 버튼 상태를 업데이트합니다.
     */
    fun handleRedo() {
        // Phase 2에서 구현:
        // if (viewModel.canRedo()) {
        //     viewModel.redo()
        //     view.renderDocument()
        //     view.updateUndoRedoButtons(viewModel.canUndo(), viewModel.canRedo())
        // }
    }

    /**
     * 저장 (Phase 2)
     *
     * 문서를 저장하고 저장 중 인디케이터를 표시합니다.
     * 저장 완료 또는 실패 시 상태를 업데이트합니다.
     */
    fun handleSave() {
        // Phase 2에서 구현:
        // view.showSaving()
        // viewModel.save(
        //     onSuccess = { /* view update */ },
        //     onError = { error -> view.showError(error.message ?: "저장 실패") }
        // )
    }
}
