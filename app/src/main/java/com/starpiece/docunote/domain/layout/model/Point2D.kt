package com.starpiece.docunote.domain.layout.model

/**
 * 2D 좌표 (Platform-independent)
 *
 * Clean Architecture 원칙 (D9):
 * - Domain Layer 는 플랫폼 독립적이어야 함
 * - android.graphics.PointF 대체용 도메인 타입
 * - **변환 책임은 Presentation Layer** (`presentation/layout/AndroidGeometryConversions.kt`)
 *
 * 픽셀 좌표 SSoT — 단일 타입으로 `PositionCalculator` 의 화면 픽셀 반환 / Transform 변환 결과를 모두 표현한다.
 *
 * 용도:
 * - 화면 픽셀 좌표 표현
 * - PositionCalculator 반환 타입
 *
 * 변환 (Presentation Layer 책임):
 * - `Point2D.toAndroidPointF()` (extension): `presentation/layout/AndroidGeometryConversions.kt`
 * - `PointF.toPoint2D()` (extension): 동일 파일
 *
 * 사용 예:
 * ```kotlin
 * // Domain Layer (변환 없음)
 * val position: Point2D = positionCalculator.getParagraphScreenPosition(bounds, viewport)
 *
 * // Presentation Layer (extension import 후 변환)
 * import com.starpiece.docunote.presentation.layout.toAndroidPointF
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

        // from(android.graphics.PointF) — Presentation extension 으로 이관 완료
    }

    // toAndroidPointF() — Presentation extension 으로 이관 완료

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

    /**
     * 두 점의 차분 (점 − 점) — 증분 벡터.
     *
     * 프레임 간 pan 증분(`current - previous`) 등 점-점 차이를 표현하는 결과도
     * 동일한 `Point2D` 픽셀 타입으로 담는다. `offset(dx, dy)` 가 점+스칼라(이동)인 것과 대비된다.
     *
     * @param other 빼는 점
     * @return 증분 벡터 (this − other)
     */
    operator fun minus(other: Point2D): Point2D {
        return Point2D(x - other.x, y - other.y)
    }
}
