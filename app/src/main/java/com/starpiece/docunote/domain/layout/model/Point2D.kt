package com.starpiece.docunote.domain.layout.model

/**
 * 2D 좌표 (Platform-independent)
 *
 * Clean Architecture 원칙:
 * - Domain Layer는 플랫폼 독립적이어야 함
 * - android.graphics.PointF 대체용 도메인 타입
 *
 * 용도:
 * - 화면 픽셀 좌표 표현
 * - PositionCalculator 반환 타입
 *
 * 변환:
 * - toAndroidPointF(): android.graphics.PointF로 변환 (Presentation Layer)
 * - from(android.graphics.PointF): Point2D로 변환 (Presentation Layer)
 *
 * 사용 예:
 * ```kotlin
 * // Domain Layer
 * val position: Point2D = positionCalculator.getParagraphScreenPosition(bounds, viewport)
 *
 * // Presentation Layer에서 Android 타입으로 변환
 * val androidPoint: PointF = position.toAndroidPointF()
 * ```
 *
 * @property x X 좌표 (픽셀)
 * @property y Y 좌표 (픽셀)
 */
data class Point2D(
    val x: Float,
    val y: Float
) {
    companion object {
        /**
         * 원점 (0, 0)
         */
        val ORIGIN = Point2D(0f, 0f)

        /**
         * android.graphics.PointF에서 변환
         *
         * Presentation Layer에서 사용
         *
         * @param point android.graphics.PointF
         * @return Point2D
         */
        fun from(point: android.graphics.PointF): Point2D {
            return Point2D(point.x, point.y)
        }
    }

    /**
     * android.graphics.PointF로 변환
     *
     * Presentation Layer에서 사용
     *
     * @return android.graphics.PointF
     */
    fun toAndroidPointF(): android.graphics.PointF {
        return android.graphics.PointF(x, y)
    }

    /**
     * 두 점 사이의 거리 계산
     *
     * @param other 다른 점
     * @return 거리 (픽셀)
     */
    fun distanceTo(other: Point2D): Float {
        val dx = x - other.x
        val dy = y - other.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * 점 이동
     *
     * @param dx X 방향 이동량
     * @param dy Y 방향 이동량
     * @return 이동된 점
     */
    fun offset(dx: Float, dy: Float): Point2D {
        return Point2D(x + dx, y + dy)
    }
}
