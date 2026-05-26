package com.starpiece.docunote.domain.layout.model

/**
 * 2D 사각형 (Platform-independent)
 *
 * Clean Architecture 원칙 (DOCUNOTE-149 Stage 1, D7 + D9):
 * - Domain Layer 는 플랫폼 독립적이어야 함
 * - android.graphics.RectF 대체용 도메인 타입
 * - **변환 책임은 Presentation Layer** (`presentation/layout/AndroidGeometryConversions.kt`)
 *
 * 용도:
 * - 화면 픽셀 좌표 사각형 표현
 * - PositionCalculator 반환 타입
 * - 선택 영역, Context Menu 위치 계산
 *
 * 변환 (Presentation Layer 책임):
 * - `Rectangle2D.toAndroidRectF()` (extension): `presentation/layout/AndroidGeometryConversions.kt`
 * - `RectF.toRectangle2D()` (extension): 동일 파일
 * - `Rect.toRectangle2D()` (extension): 동일 파일
 *
 * 사용 예:
 * ```kotlin
 * // Domain Layer (변환 없음)
 * val screenRect: Rectangle2D = positionCalculator.documentToScreenRect(emuRect)
 *
 * // Presentation Layer (extension import 후 변환)
 * import com.starpiece.docunote.presentation.layout.toAndroidRectF
 * val androidRect: RectF = screenRect.toAndroidRectF()
 * ```
 *
 * @property left 왼쪽 X 좌표 (픽셀)
 * @property top 위쪽 Y 좌표 (픽셀)
 * @property right 오른쪽 X 좌표 (픽셀)
 * @property bottom 아래쪽 Y 좌표 (픽셀)
 */
data class Rectangle2D(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    companion object {
        /**
         * 빈 사각형
         */
        val EMPTY = Rectangle2D(0f, 0f, 0f, 0f)

        // DOCUNOTE-149 Stage 1 (D9): from(android.graphics.RectF) 제거 — Presentation extension 으로 이관
        // DOCUNOTE-149 Stage 1 (D9): from(android.graphics.Rect) 제거 — Presentation extension 으로 이관
    }

    /**
     * 너비
     */
    val width: Float
        get() = right - left

    /**
     * 높이
     */
    val height: Float
        get() = bottom - top

    /**
     * 중심점 X 좌표
     */
    val centerX: Float
        get() = (left + right) / 2f

    /**
     * 중심점 Y 좌표
     */
    val centerY: Float
        get() = (top + bottom) / 2f

    /**
     * 중심점
     */
    val center: Point2D
        get() = Point2D(centerX, centerY)

    /**
     * 빈 사각형인지 확인
     *
     * @return 너비 또는 높이가 0 이하이면 true
     */
    fun isEmpty(): Boolean = width <= 0f || height <= 0f

    // DOCUNOTE-163 Phase 4 Stage 11 (UDQ-163-4 = B): contains(Float,Float) / contains(Point2D) 폐기
    //   - 호출처 0 (dead method) — main + active test 전수 grep 결과 0 site
    //   - Hit test SSoT 는 RectEMU.contains (EMU 도메인) — Rectangle2D 는 Pixel 표현 전용 (Renderer/Compose layer)
    //   - 폐기로 SSoT 명료화 (RectEMU = hit test, Rectangle2D = pixel 표현)

    // DOCUNOTE-149 Stage 1 (D9): toAndroidRectF() 제거 — Presentation extension 으로 이관

    /**
     * 사각형 이동
     *
     * @param dx X 방향 이동량
     * @param dy Y 방향 이동량
     * @return 이동된 사각형
     */
    fun offset(dx: Float, dy: Float): Rectangle2D {
        return Rectangle2D(
            left + dx,
            top + dy,
            right + dx,
            bottom + dy
        )
    }

    /**
     * 사각형 확장/축소
     *
     * @param dx 좌우 확장량 (양수면 확장, 음수면 축소)
     * @param dy 상하 확장량 (양수면 확장, 음수면 축소)
     * @return 확장/축소된 사각형
     */
    fun inset(dx: Float, dy: Float): Rectangle2D {
        return Rectangle2D(
            left + dx,
            top + dy,
            right - dx,
            bottom - dy
        )
    }
}
