package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.graphics.Color

/**
 * ERASER cursor 실시간 시각화 표준 상수.
 *
 * Pre-144 InkLayer.kt 의 ERASER cursor 시각 정책 SSoT 영역.
 *
 * # 영역
 * - DrawTab → InputMode.HandwritingInput + PenType.ERASER 활성화 시
 *   InkPreviewLayer 가 사용자 stylus / finger drag position 을 추적해
 *   원형 cursor 를 시각화한다.
 * - Pre-144 InkLayer.kt:91 정합:
 *   `drawCircle(Color.Gray.copy(alpha=0.5f), radius=eraserRadiusPx, center=eraserPosition, style=Stroke(2f))`
 *
 * # DOCUNOTE-158 Iteration 10 Stage 0 신설
 * - **D_ITER10-1 = A** + **UDQ_ITER10-3 = A** + **UDQ_ITER10-11 = A** 정합.
 * - hardcoded 값 제거 (DRY / SSoT — 사용자 정정 정합).
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
 */
object EraserCursorDefaults {
    /** ERASER cursor 색상 (Pre-144 정합 — Color.Gray). */
    val COLOR: Color = Color.Gray

    /** ERASER cursor alpha (0.0 ~ 1.0 — Pre-144 정합 — 0.5f). */
    const val ALPHA: Float = 0.5f

    /** ERASER cursor outline stroke width (px — Pre-144 정합 — 2f). */
    const val OUTLINE_STROKE_WIDTH_PX: Float = 2f
}
