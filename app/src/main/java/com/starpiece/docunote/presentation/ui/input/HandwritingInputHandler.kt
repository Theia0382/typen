package com.starpiece.docunote.presentation.ui.input

import android.graphics.PointF
import android.view.KeyEvent
import android.view.MotionEvent
import com.starpiece.docunote.presentation.ui.EditorViewModel

/**
 * 손글씨 입력 핸들러 (Phase 2)
 *
 * 스타일러스 입력을 받아 벡터 스트로크로 변환합니다.
 * 현재는 스켈레톤만 구현, Phase 2에서 완성 예정.
 */
class HandwritingInputHandler(
    private val viewModel: EditorViewModel
) : InputHandler {

    override val mode = InputMode.HandwritingInput

    private val currentStroke = mutableListOf<PointF>()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Phase 2에서 구현:
        // ACTION_DOWN: currentStroke 초기화
        // ACTION_MOVE: 포인트 추가, 임시 렌더링
        // ACTION_UP: viewModel.addHandwritingStroke(currentStroke)
        return false  // 아직 구현 안 됨
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // 손글씨 모드에서는 키 이벤트 무시
        return false
    }

    override fun activate() {
        // Phase 2: mainEditorView.handwritingMode = true
        // Phase 2: mainEditorView.cursorVisible = false
    }

    override fun deactivate() {
        currentStroke.clear()
        // Phase 2: mainEditorView.handwritingMode = false
    }
}
