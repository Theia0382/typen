package com.starpiece.docunote.presentation.ui.input

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import com.starpiece.docunote.presentation.ui.EditorViewModel

/**
 * 텍스트 입력 핸들러
 *
 * InvisibleIMEEditText를 사용하여 소프트 키보드 입력을 처리합니다.
 */
class TextInputHandler(
    private val context: Context,
    private val viewModel: EditorViewModel,
    private val rootLayout: ViewGroup
) : InputHandler {

    override val mode = InputMode.TextInput

    private var imeEditText: InvisibleIMEEditText? = null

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
        imeEditText?.cleanup()
        rootLayout.removeView(imeEditText)
        imeEditText = null
    }

    private fun setupIMEEditText() {
        imeEditText = InvisibleIMEEditText(context, object : InvisibleIMEEditText.IMECallbacks {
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
        })

        // View에 태그 설정 (EditorActivity에서 찾을 수 있도록)
        imeEditText?.tag = "InvisibleIMEEditText"

        // View 추가
        rootLayout.addView(imeEditText, ViewGroup.MarginLayoutParams(1, 1))
        imeEditText?.z = -100f
        imeEditText?.post { imeEditText?.requestFocus() }
    }
}
