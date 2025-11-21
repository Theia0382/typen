package com.starpiece.docunote.presentation.input

import android.graphics.PointF
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * 도형 그리기 핸들러 (Phase 3)
 *
 * 터치 드래그로 도형(선, 사각형, 원 등)을 그립니다.
 * 현재는 스켈레톤만 구현, Phase 3에서 완성 예정.
 *
 * Phase 3에서 필요한 의존성 (ShapeModule 구현 시 추가):
 * - ShapeViewModel 또는 ShapeEngine
 * - RenderingViewModel (도형 렌더링용)
 */
class ShapeDrawingHandler : InputHandler {

    override val mode = InputMode.ShapeDrawing

    private var startPoint: PointF? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Phase 3에서 구현:
        // ACTION_DOWN: startPoint 저장
        // ACTION_MOVE: 임시 도형 표시
        // ACTION_UP: shapeEngine.addShape(startPoint, endPoint)
        return false  // 아직 구현 안 됨
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // 도형 모드에서는 키 이벤트 무시
        return false
    }

    override fun activate() {
        // Phase 3: mainEditorView.shapeDrawingMode = true
    }

    override fun deactivate() {
        startPoint = null
        // Phase 3: mainEditorView.shapeDrawingMode = false
    }
}
