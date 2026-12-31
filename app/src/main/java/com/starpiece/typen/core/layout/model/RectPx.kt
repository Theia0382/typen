package com.starpiece.typen.core.layout.model

import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.document.geometry.RectEMU

/**
 * 2D 사각형 (Platform-independent)
 *
 * Clean Architecture 원칙:
 * - Domain Layer 는 플랫폼 독립적이어야 함
 * - android.graphics.RectF 대체용 도메인 타입
 * - **변환 책임은 `core/rendering`** (`AndroidGeometryConversions.kt`)
 *
 * 용도:
 * - 화면 픽셀 좌표 사각형 표현
 * - page-local → content px 위치 계산([fromPageLocal])의 반환 타입
 * - 선택 영역, Context Menu 위치 계산
 *
 * 변환 (`core/rendering` 책임):
 * - `RectPx.toAndroidRectF()` (extension): `AndroidGeometryConversions.kt`
 * - `RectF.toRectPx()` (extension): 동일 파일
 * - `Rect.toRectPx()` (extension): 동일 파일
 *
 * 사용 예:
 * ```kotlin
 * // Domain Layer (변환 없음)
 * val pxRect = RectPx(left = 0f, top = 0f, right = 160f, bottom = 80f)
 *
 * // core/rendering 을 쓰는 코드 (extension import 후 변환)
 * val androidRect: RectF = pxRect.toAndroidRectF()
 * ```
 *
 * @property left 왼쪽 X 좌표 (픽셀)
 * @property top 위쪽 Y 좌표 (픽셀)
 * @property right 오른쪽 X 좌표 (픽셀)
 * @property bottom 아래쪽 Y 좌표 (픽셀)
 */
data class RectPx(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    companion object {
        /**
         * 빈 사각형
         */
        val EMPTY = RectPx(0f, 0f, 0f, 0f)

        /**
         * page-local EMU 사각형을 content px 사각형으로 놓는다 — 네 변을 각각 [PointPx.fromPageLocal] 와 같은
         * 순서(변마다 [CoordinateSystem.emuToPixel] 한 번 뒤 원점 성분 덧셈 한 번)로 환산한다.
         *
         * 정의역은 [PointPx.fromPageLocal] 와 같다 — 음수 · page 밖 변을 그대로 받는다. 변의 순서는 입력을
         * 그대로 따르며 정렬하지 않는다.
         *
         * @param rect page-local EMU 사각형.
         * @param pageOrigin 그 page 의 content px 원점.
         * @param dpi 매체 래스터 DPI.
         * @return content px 사각형.
         */
        fun fromPageLocal(rect: RectEMU, pageOrigin: PointPx, dpi: Float): RectPx =
            RectPx(
                CoordinateSystem.emuToPixel(rect.left, dpi) + pageOrigin.x,
                CoordinateSystem.emuToPixel(rect.top, dpi) + pageOrigin.y,
                CoordinateSystem.emuToPixel(rect.right, dpi) + pageOrigin.x,
                CoordinateSystem.emuToPixel(rect.bottom, dpi) + pageOrigin.y
            )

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
    val center: PointPx
        get() = PointPx(centerX, centerY)

    /**
     * 빈 사각형인지 확인
     *
     * @return 너비 또는 높이가 0 이하이면 true
     */
    fun isEmpty(): Boolean = width <= 0f || height <= 0f

    // contains(Float,Float) / contains(PointPx) 폐기
    //   - 호출처 0 (dead method)
    //   - Hit test SSoT 는 RectEMU.contains (EMU 도메인) — RectPx 는 Pixel 표현 전용

    /**
     * 사각형 이동
     *
     * @param dx X 방향 이동량
     * @param dy Y 방향 이동량
     * @return 이동된 사각형
     */
    fun offset(dx: Float, dy: Float): RectPx {
        return RectPx(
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
    fun inset(dx: Float, dy: Float): RectPx {
        return RectPx(
            left + dx,
            top + dy,
            right - dx,
            bottom - dy
        )
    }

    /**
     * content px 사각형을 그 page 의 page-local px 사각형으로 놓는다 — [RectPx.fromPageLocal] 의 위치 몫의 역(원점 성분을
     * 빼는 방향). 단위 환산은 없다(둘 다 px).
     *
     * page 원점으로 평행 이동한 캔버스에 content px 로 구한 사각형을 그릴 때 쓴다(예: crop 미리보기 dim 의 바깥 사각형). 변마다
     * 원점 성분을 Float 뺄셈 한 번으로 빼며, 음수 · page 밖 변을 그대로 받고 변의 순서를 정렬하지 않는다.
     *
     * @param pageOrigin 그 page 의 content px 원점.
     * @return page-local px 사각형.
     */
    fun toPageLocal(pageOrigin: PointPx): RectPx =
        RectPx(
            left - pageOrigin.x,
            top - pageOrigin.y,
            right - pageOrigin.x,
            bottom - pageOrigin.y
        )
}
