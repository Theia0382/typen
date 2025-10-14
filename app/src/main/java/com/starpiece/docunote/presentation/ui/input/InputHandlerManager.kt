package com.starpiece.docunote.presentation.ui.input

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import com.starpiece.docunote.presentation.ui.EditorViewModel

/**
 * 입력 모드 전환 및 이벤트 라우팅
 *
 * 현재 활성화된 InputHandler로 이벤트를 라우팅하고,
 * 모드 전환 시 핸들러를 활성화/비활성화합니다.
 */
class InputHandlerManager(
    private val context: Context,
    private val viewModel: EditorViewModel,
    private val rootLayout: ViewGroup
) {

    private val handlers = mutableMapOf<InputMode, InputHandler>()
    private var currentHandler: InputHandler? = null

    fun setup(positionCalculator: com.starpiece.docunote.domain.layout.PositionCalculator) {
        // Phase 1: 텍스트만
        registerHandler(TextInputHandler(context, viewModel, rootLayout))

        // Phase 2: 손글씨 추가 (완성)
        registerHandler(HandwritingInputHandler(
            viewModel = viewModel,
            strokeEngine = viewModel.strokeEngine,
            positionCalculator = positionCalculator
        ))

        // Phase 3: 도형 추가 예정
        registerHandler(ShapeDrawingHandler(viewModel))

        // 초기 모드: 텍스트
        switchMode(InputMode.TextInput)
    }

    private fun registerHandler(handler: InputHandler) {
        handlers[handler.mode] = handler
    }

    fun switchMode(newMode: InputMode) {
        val newHandler = handlers[newMode] ?: run {
            Log.e("InputHandlerManager", "Unknown mode: $newMode")
            return
        }

        // 이전 핸들러 비활성화
        currentHandler?.deactivate()

        // 새 핸들러 활성화
        newHandler.activate()
        currentHandler = newHandler

        Log.d("InputHandlerManager", "Mode switched to: ${newMode.displayName()}")
    }

    fun handleTouchEvent(event: MotionEvent): Boolean {
        return currentHandler?.onTouchEvent(event) ?: false
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        return currentHandler?.onKeyEvent(event) ?: false
    }

    fun cleanup() {
        currentHandler?.deactivate()
        currentHandler = null
    }
}
