package com.starpiece.docunote.presentation.input

import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel

/**
 * 입력 모드 전환 및 이벤트 라우팅
 *
 * Phase 2 개선:
 * - Context, ViewGroup 의존성 제거
 * - TextInputViewProvider 인터페이스 사용
 * - ViewModel에서 소유
 *
 * Phase 3 Stage 3:
 * - RenderingViewModel 추가 주입
 * - HandwritingInputHandler가 RenderingViewModel 사용 (ISP 준수)
 *
 * Phase 3 Stage 4:
 * - EditorViewModel 의존성 제거 (TextInputHandler용)
 * - TextInputViewModel + CursorViewModel 직접 주입 (ISP 준수)
 * - TextInputHandler가 필요한 2개 ViewModel만 받도록 개선
 *
 * 책임:
 * - Strategy Pattern 기반 입력 모드 전환
 * - 현재 활성 InputHandler로 이벤트 라우팅
 * - 핸들러 생명주기 관리 (activate/deactivate)
 *
 * @param renderingViewModel RenderingViewModel 참조 (HandwritingInputHandler용)
 * @param textInputViewModel TextInputViewModel 참조 (TextInputHandler용)
 * @param cursorViewModel CursorViewModel 참조 (TextInputHandler용)
 * @param viewModel EditorViewModel 참조 (ShapeDrawingHandler용, 임시 유지)
 * @param viewProvider 텍스트 입력 View 제공자 (TextInputHandler용)
 */
class InputHandlerManager(
    private val renderingViewModel: RenderingViewModel,
    private val textInputViewModel: com.starpiece.docunote.presentation.ui.editor.TextInputViewModel,
    private val cursorViewModel: com.starpiece.docunote.presentation.ui.editor.CursorViewModel,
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
     * Phase 3 Stage 4:
     * - TextInputHandler에 TextInputViewModel + CursorViewModel 직접 주입 (ISP 준수)
     *
     * @param positionCalculator HandwritingInputHandler용 좌표 변환기
     */
    fun setup(positionCalculator: com.starpiece.docunote.domain.layout.PositionCalculator) {
        // TextInputHandler 등록 (Phase 3 Stage 4: 2개 ViewModel 직접 주입)
        registerHandler(
            TextInputHandler(
                textInputViewModel = textInputViewModel,
                cursorViewModel = cursorViewModel,
                viewProvider = viewProvider
            )
        )

        // HandwritingInputHandler 등록 (Phase 3 Stage 3: RenderingViewModel 직접 주입)
        registerHandler(
            HandwritingInputHandler(
                renderingViewModel = renderingViewModel,
                strokeEngine = renderingViewModel.strokeEngine,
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
