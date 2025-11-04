package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.Rectangle2D

/**
 * Viewport 상태 스냅샷 (불변 객체)
 *
 * PositionCalculator의 Stateless 변환을 위해 도입.
 * 호출 시점의 정확한 viewport 상태를 캡처하여 전달합니다.
 *
 * Clean Architecture 원칙:
 * - android.graphics.Rect 대신 Rectangle2D 사용
 * - Domain Layer는 플랫폼 독립적
 * - Rectangle2D는 불변 객체 (방어적 복사 불필요)
 *
 * @property viewport 가시 영역 (픽셀 좌표, Float 기반)
 * @property dpi 화면 DPI
 * @property capturedAt 캡처 시각 (디버깅용)
 */
data class ViewportState(
    val viewport: Rectangle2D,
    val dpi: Float,
    val capturedAt: Long = System.currentTimeMillis()
) {
    init {
        require(dpi > 0) { "DPI must be positive: $dpi" }
        require(!viewport.isEmpty()) { "Viewport must not be empty" }
    }
}
