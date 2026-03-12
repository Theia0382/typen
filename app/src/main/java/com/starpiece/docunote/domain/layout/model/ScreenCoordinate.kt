package com.starpiece.docunote.domain.layout.model

/**
 * 화면 좌표 (픽셀 단위)
 *
 * 화면 상의 픽셀 좌표를 표현합니다.
 * 렌더링 시 문서 요소의 화면 위치를 나타냅니다.
 *
 * @property x 화면 X 좌표 (픽셀)
 * @property y 화면 Y 좌표 (픽셀)
 *
 * 사용 예:
 * ```kotlin
 * // 렌더링 시
 * val screenCoord = positionCalculator.documentToScreenPixel(emu_x, emu_y)
 * canvas.drawText(text, screenCoord.x, screenCoord.y, paint)
 * ```
 */
data class ScreenCoordinate(
    val x: Float,
    val y: Float
) {
    /**
     * 좌표의 거리 계산 (유클리드 거리)
     *
     * @param other 비교할 다른 좌표
     * @return 거리 (픽셀 단위)
     */
    fun distanceTo(other: ScreenCoordinate): Float {
        val dx = x - other.x
        val dy = y - other.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * 화면 경계 내에 있는지 확인
     *
     * @param width 화면 너비
     * @param height 화면 높이
     * @return true if within bounds, false otherwise
     */
    fun isWithinBounds(width: Float, height: Float): Boolean {
        return x >= 0f && x <= width && y >= 0f && y <= height
    }
}
