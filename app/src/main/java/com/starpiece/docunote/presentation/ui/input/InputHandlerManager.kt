package com.starpiece.docunote.presentation.ui.input

import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import com.starpiece.docunote.presentation.ui.EditorViewModel

/**
 * 입력 모드 전환 및 이벤트 라우팅
 *
 * Phase 2 개선:
 * - Context, ViewGroup 의존성 제거
 * - TextInputViewProvider 인터페이스 사용
 * - ViewModel에서 소유
 *
 * 책임:
 * - Strategy Pattern 기반 입력 모드 전환
 * - 현재 활성 InputHandler로 이벤트 라우팅
 * - 핸들러 생명주기 관리 (activate/deactivate)
 *
 * @param viewModel EditorViewModel 참조 (각 핸들러에 전달)
 * @param viewProvider 텍스트 입력 View 제공자 (TextInputHandler용)
 */
class InputHandlerManager(
    private val viewModel: EditorViewModel,
    private val viewProvider: TextInputViewProvider
) {

    private val handlers = mutableMapOf<InputMode, InputHandler>()
    private var currentHandler: InputHandler? = null

    /**
     * InputHandlerManager 초기화
     *
     * 모든 InputHandler를 생성하고 등록합니다.
     * EditorViewModel 생성 직후 호출되어야 합니다.
     *
     * @param positionCalculator HandwritingInputHandler용 좌표 변환기
     */
    fun setup(positionCalculator: com.starpiece.docunote.domain.layout.PositionCalculator) {
        // TextInputHandler 등록 (viewProvider 사용)
        registerHandler(
            TextInputHandler(
                viewModel = viewModel,
                viewProvider = viewProvider
            )
        )

        // HandwritingInputHandler 등록
        registerHandler(
            HandwritingInputHandler(
                viewModel = viewModel,
                strokeEngine = viewModel.strokeEngine,
                positionCalculator = positionCalculator
            )
        )

        // ShapeDrawingHandler 등록 (Phase 3 예정)
        registerHandler(ShapeDrawingHandler(viewModel))

        // 초기 모드: 텍스트
        switchMode(InputMode.TextInput)
    }

    private fun registerHandler(handler: InputHandler) {
        handlers[handler.mode] = handler
    }

    /**
     * 입력 모드 전환
     *
     * 현재 핸들러를 비활성화하고 새 핸들러를 활성화합니다.
     * EditorViewModel.setInputMode()에서 호출됩니다.
     *
     * @param newMode 새로운 입력 모드
     */
    fun switchMode(newMode: InputMode) {
        val newHandler = handlers[newMode] ?: run {
            Log.e(TAG, "Unknown mode: $newMode")
            return
        }

        // 이전 핸들러 비활성화
        currentHandler?.deactivate()

        // 새 핸들러 활성화
        newHandler.activate()
        currentHandler = newHandler

        Log.d(TAG, "Mode switched to: ${newMode.displayName()}")
    }

    companion object {
        private const val TAG = "InputHandlerManager"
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
