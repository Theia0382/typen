package com.starpiece.docunote.domain.layout

import android.graphics.Rect

/**
 * Viewport 상태 스냅샷 (불변 객체)
 *
 * PositionCalculator의 Stateless 변환을 위해 도입.
 * 호출 시점의 정확한 viewport 상태를 캡처하여 전달합니다.
 *
 * **중요**: Rect는 mutable 객체이므로 생성 시 방어적 복사가 필요합니다.
 * ViewportState 생성 시 Rect(originalRect)로 복사본을 전달하세요.
 *
 * @property viewport 가시 영역 (픽셀 좌표) - 방어적 복사된 Rect
 * @property dpi 화면 DPI
 * @property capturedAt 캡처 시각 (디버깅용)
 */
data class ViewportState(
    val viewport: Rect,
    val dpi: Float,
    val capturedAt: Long = System.currentTimeMillis()
) {
    init {
        require(dpi > 0) { "DPI must be positive: $dpi" }
        require(!viewport.isEmpty) { "Viewport must not be empty" }
    }
}
