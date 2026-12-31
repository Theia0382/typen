package com.starpiece.typen.core.layout.model

import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.document.geometry.PointEMU

/**
 * 2D 좌표 (Platform-independent)
 *
 * Clean Architecture 원칙:
 * - Domain Layer 는 플랫폼 독립적이어야 함
 * - android.graphics.PointF 대체용 도메인 타입
 * - **변환 책임은 `core/rendering`** (`AndroidGeometryConversions.kt`)
 *
 * 픽셀 좌표 SSoT — 단일 타입으로 page-local → content px 위치 계산의 반환 / Transform 변환 결과를 모두 표현한다.
 *
 * 용도:
 * - 화면 픽셀 좌표 표현
 * - page-local → content px 위치 계산([fromPageLocal])의 반환 타입
 *
 * 변환 (`core/rendering` 책임):
 * - `PointPx.toAndroidPointF()` (extension): `AndroidGeometryConversions.kt`
 * - `PointF.toPointPx()` (extension): 동일 파일
 *
 * 사용 예:
 * ```kotlin
 * // Domain Layer (변환 없음)
 * val position = PointPx(x = 160f, y = 80f)
 *
 * // core/rendering 을 쓰는 코드 (extension import 후 변환)
 * val androidPoint: PointF = position.toAndroidPointF()
 * ```
 *
 * @property x X 좌표 (픽셀)
 * @property y Y 좌표 (픽셀)
 */
data class PointPx(
    val x: Float,
    val y: Float
) {
    companion object {
        /**
         * 원점 (0, 0)
         */
        val ORIGIN = PointPx(0f, 0f)

        /**
         * page-local EMU 점을 그 page 의 content px 원점 위의 점으로 놓는다 — page-local → content px
         * **위치 계산**의 단일 권위다.
         *
         * 축마다 [CoordinateSystem.emuToPixel] 로 page-local px 를 낸 뒤 [pageOrigin] 의 같은 축 성분을
         * Float 덧셈 한 번으로 더한다. 연산 순서가 고정이라 같은 입력은 언제나 같은 비트를 낸다.
         *
         * **정의역**: page-local EMU 는 음수일 수 있고 page 크기를 넘을 수 있다 — element 는 owner page
         * 왼쪽·위로 돌출하고 손글씨 획은 page 밖으로 이어 그려진다. 이 함수는 그런 값을 자르거나 거부하지
         * 않고 그대로 환산한다.
         *
         * **이 함수가 맡지 않는 것**: 원점 자체의 산출(가시 page 는
         * `PageViewport.pageOriginContentPx`, 비가시 page 포함은
         * `InputCoordinateResolver.pageOriginContentPx`),
         * page 원점으로 이미 평행 이동한 캔버스 안의 page-local 스칼라 환산과 길이 환산(둘 다
         * [CoordinateSystem.emuToPixel] 직접 호출), content px ↔ screen px 의 뷰포트 변환
         * ([com.starpiece.typen.core.layout.TransformState]).
         *
         * @param point page-local EMU 점(음수 · page 밖 허용).
         * @param pageOrigin 그 page 의 content px 원점.
         * @param dpi 매체 래스터 DPI([CoordinateSystem.emuToPixel] 가 유효 범위를 검증한다).
         * @return content px 점.
         */
        fun fromPageLocal(point: PointEMU, pageOrigin: PointPx, dpi: Float): PointPx =
            PointPx(
                CoordinateSystem.emuToPixel(point.x, dpi) + pageOrigin.x,
                CoordinateSystem.emuToPixel(point.y, dpi) + pageOrigin.y
            )

    }

    /**
     * 두 점 사이의 거리 계산
     *
     * @param other 다른 점
     * @return 거리 (픽셀)
     */
    fun distanceTo(other: PointPx): Float {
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
    fun offset(dx: Float, dy: Float): PointPx {
        return PointPx(x + dx, y + dy)
    }

    /**
     * 두 점의 차분 (점 − 점) — 증분 벡터.
     *
     * 프레임 간 pan 증분(`current - previous`) 등 점-점 차이를 표현하는 결과도
     * 동일한 `PointPx` 픽셀 타입으로 담는다. `offset(dx, dy)` 가 점+스칼라(이동)인 것과 대비된다.
     *
     * @param other 빼는 점
     * @return 증분 벡터 (this − other)
     */
    operator fun minus(other: PointPx): PointPx {
        return PointPx(x - other.x, y - other.y)
    }
}
