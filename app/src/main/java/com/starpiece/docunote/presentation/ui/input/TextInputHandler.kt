package com.starpiece.docunote.presentation.ui.input

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.starpiece.docunote.presentation.ui.EditorViewModel

/**
 * 텍스트 입력 핸들러
 *
 * Phase 2 개선:
 * - Context, ViewGroup 의존성 제거
 * - TextInputViewProvider 인터페이스 사용
 *
 * InvisibleIMEEditText를 사용하여 소프트 키보드 입력을 처리합니다.
 *
 * @param viewModel EditorViewModel 참조
 * @param viewProvider 텍스트 입력 View 제공자
 */
class TextInputHandler(
    private val viewModel: EditorViewModel,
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
            override fun onTextCommitted(text: String) = viewModel.insertText(text)
            override fun onComposingText(text: String) = viewModel.setComposingText(text)
            override fun onBackspace() = viewModel.deleteText()
            override fun onForwardDelete() = viewModel.deleteForward()
            override fun onEnter() = viewModel.createNewParagraph()
            override fun onArrowKey(direction: InvisibleIMEEditText.ArrowDirection) {
                when (direction) {
                    InvisibleIMEEditText.ArrowDirection.LEFT -> viewModel.moveCursorLeft()
                    InvisibleIMEEditText.ArrowDirection.RIGHT -> viewModel.moveCursorRight()
                    InvisibleIMEEditText.ArrowDirection.UP -> viewModel.moveCursorUp()
                    InvisibleIMEEditText.ArrowDirection.DOWN -> viewModel.moveCursorDown()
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
