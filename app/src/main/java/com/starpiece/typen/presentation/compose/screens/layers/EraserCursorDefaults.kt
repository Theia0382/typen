package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.graphics.Color
import com.starpiece.typen.document.Px

/**
 * ERASER cursor 실시간 시각화 표준 상수.
 *
 * ERASER cursor 시각 정책 SSoT — 색상 / alpha / 외곽선 두께만 담당한다. 원의 **크기(반경)**
 * 는 이 객체가 정하지 않는다 — [com.starpiece.typen.application.viewmodel.EraserCursorState.radiusEmu]
 * (실제 지우기 히트 반경)를 그대로 픽셀 환산해 쓴다(시각=히트 SSoT).
 *
 * DRAW 탭에서 PenType.ERASER 를 고른 상태에서(지우개로 문지르는 입력인지는 제스처 엔진의 진입
 * 전이([com.starpiece.typen.presentation.gesture.DefaultGestureEngine])가 입력 모드 · 포인터 종류 · 손가락 펜
 * 설정으로 정한다)
 * `InkPreviewLayer` 가 [com.starpiece.typen.application.viewmodel.HandwritingViewModel.eraserCursor]
 * 를 구독해 사용자 stylus / finger drag position 에 원형 cursor 를 그린다
 * ([com.starpiece.typen.presentation.compose.screens.layers.drawEraserCursorContent]).
 *
 * @see com.starpiece.typen.presentation.compose.screens.layers.InkPreviewLayer
 * @see com.starpiece.typen.presentation.compose.screens.layers.drawEraserCursorContent
 */
object EraserCursorDefaults {
    /** ERASER cursor 색상 (Color.Gray). */
    val COLOR: Color = Color.Gray

    /** ERASER cursor alpha (0.0 ~ 1.0, 기본 0.5f). */
    const val ALPHA: Float = 0.5f

    /** ERASER cursor outline stroke width (px, 기본 2f). */
    val OUTLINE_STROKE_WIDTH_PX: Px = Px(2f)
}
