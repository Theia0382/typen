package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.graphics.Color

/**
 * ERASER cursor 실시간 시각화 표준 상수.
 *
 * ERASER cursor 시각 정책 SSoT.
 *
 * DrawTab → InputMode.HandwritingInput + PenType.ERASER 활성화 시
 * InkPreviewLayer 가 사용자 stylus / finger drag position 을 추적해
 * 원형 cursor 를 시각화한다.
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
 */
object EraserCursorDefaults {
    /** ERASER cursor 색상 (Color.Gray). */
    val COLOR: Color = Color.Gray

    /** ERASER cursor alpha (0.0 ~ 1.0, 기본 0.5f). */
    const val ALPHA: Float = 0.5f

    /** ERASER cursor outline stroke width (px, 기본 2f). */
    const val OUTLINE_STROKE_WIDTH_PX: Float = 2f
}
