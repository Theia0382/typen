package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.graphics.Color

/**
 * ERASER cursor 실시간 시각화 표준 상수.
 *
 * ERASER cursor 시각 정책 SSoT — 색상 / alpha / 외곽선 두께만 담당한다. 원의 **크기(반경)**
 * 는 이 객체가 정하지 않는다 — [com.starpiece.docunote.application.viewmodel.EraserCursorState.radiusEmu]
 * (실제 지우기 히트 반경)를 그대로 픽셀 환산해 쓴다(시각=히트 SSoT).
 *
 * DRAW 탭에서 PenType.ERASER 를 고른 상태에서(InputMode 무관 — 손글씨 라우팅은
 * [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] 의 PointerType·
 * finger-as-pen 술어가 정한다)
 * `InkPreviewLayer` 가 [com.starpiece.docunote.application.viewmodel.HandwritingViewModel.eraserCursor]
 * 를 구독해 사용자 stylus / finger drag position 에 원형 cursor 를 그린다
 * ([com.starpiece.docunote.presentation.compose.screens.layers.drawEraserCursorContent]).
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
 * @see com.starpiece.docunote.presentation.compose.screens.layers.drawEraserCursorContent
 */
object EraserCursorDefaults {
    /** ERASER cursor 색상 (Color.Gray). */
    val COLOR: Color = Color.Gray

    /** ERASER cursor alpha (0.0 ~ 1.0, 기본 0.5f). */
    const val ALPHA: Float = 0.5f

    /** ERASER cursor outline stroke width (px, 기본 2f). */
    const val OUTLINE_STROKE_WIDTH_PX: Float = 2f
}
