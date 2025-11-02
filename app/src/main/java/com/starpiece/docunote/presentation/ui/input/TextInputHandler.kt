package com.starpiece.docunote.presentation.ui.input

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.starpiece.docunote.presentation.ui.editor.TextInputViewModel
import com.starpiece.docunote.presentation.ui.editor.CursorViewModel

/**
 * 텍스트 입력 핸들러
 *
 * Phase 2 개선:
 * - Context, ViewGroup 의존성 제거
 * - TextInputViewProvider 인터페이스 사용
 *
 * Phase 3 Stage 4:
 * - EditorViewModel 의존성 제거 (ISP 준수)
 * - TextInputViewModel + CursorViewModel 직접 주입
 * - 필요한 메서드만 사용 (인터페이스 분리)
 *
 * InvisibleIMEEditText를 사용하여 소프트 키보드 입력을 처리합니다.
 *
 * 책임:
 * - 텍스트 입력/삭제 처리 (TextInputViewModel)
 * - 커서 이동 처리 (CursorViewModel)
 *
 * @param textInputViewModel 텍스트 입력 ViewModel
 * @param cursorViewModel 커서 이동 ViewModel
 * @param viewProvider 텍스트 입력 View 제공자
 */
class TextInputHandler(
    private val textInputViewModel: TextInputViewModel,
    private val cursorViewModel: CursorViewModel,
    private val viewProvider: TextInputViewProvider
) : InputHandler {

    override val mode = InputMode.TextInput

    private var imeEditText: View? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // 텍스트 모드에서는 터치 이벤트를 MainEditorView가 처리
        // (커서 이동, 더블탭 키보드 표시 등)
        return false  // MainEditorView로 전달
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // InvisibleIMEEditText가 처리하므로 false 반환
        return false
    }

    override fun activate() {
        setupIMEEditText()
    }

    override fun deactivate() {
        imeEditText?.let { view ->
            (view as? InvisibleIMEEditText)?.cleanup()
            viewProvider.removeInputView(view)
            imeEditText = null
        }
    }

    private fun setupIMEEditText() {
        // IME 콜백 정의
        val callbacks = object : InvisibleIMEEditText.IMECallbacks {
            // TextInputViewModel 메서드 사용
            override fun onTextCommitted(text: String) = textInputViewModel.insertText(text)
            override fun onComposingText(text: String) = textInputViewModel.setComposingText(text)
            override fun onBackspace() = textInputViewModel.deleteText()
            override fun onForwardDelete() = textInputViewModel.deleteForward()
            override fun onEnter() = textInputViewModel.createNewParagraph()

            // CursorViewModel 메서드 사용
            override fun onArrowKey(direction: InvisibleIMEEditText.ArrowDirection) {
                when (direction) {
                    InvisibleIMEEditText.ArrowDirection.LEFT -> cursorViewModel.moveCursorLeft()
                    InvisibleIMEEditText.ArrowDirection.RIGHT -> cursorViewModel.moveCursorRight()
                    InvisibleIMEEditText.ArrowDirection.UP -> cursorViewModel.moveCursorUp()
                    InvisibleIMEEditText.ArrowDirection.DOWN -> cursorViewModel.moveCursorDown()
                }
            }
        }

        // viewProvider를 통해 View 생성 및 추가
        val view = viewProvider.createInputView(callbacks)
        viewProvider.addInputView(view)
        imeEditText = view

        // Focus 요청
        view.post { view.requestFocus() }
    }
}
