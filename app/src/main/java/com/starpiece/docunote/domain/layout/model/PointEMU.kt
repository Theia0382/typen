package com.starpiece.docunote.domain.layout.model

import kotlinx.serialization.Serializable

/**
 * EMU 좌표계의 점
 *
 * ISO/IEC 29500 표준의 EMU (English Metric Unit) 좌표를 사용합니다.
 * 1 inch = 914,400 EMU
 *
 * Layout Module에 소속되어 RectEMU와 동일한 패키지에 배치됩니다.
 * Shape Module뿐 아니라 Image 등 다른 모듈에서도 재사용합니다.
 *
 * **좌표 타입**: `Long`
 * - multi-page 누적 좌표 + extreme zoom 안전 보장
 * - StrokePoint / RectEMU / CoordinateSystem 시그니처 SSoT 정합 (Long 통일)
 *
 * @property x X좌표 (EMU)
 * @property y Y좌표 (EMU)
 *
 * @see RectEMU
 */
@Serializable
data class PointEMU(
    val x: Long,
    val y: Long
) {
    /**
     * 다른 점과의 유클리드 거리 (EMU 단위)
     *
     * @param other 대상 점
     * @return 두 점 사이의 거리 (Double, EMU 단위)
     */
    fun distanceTo(other: PointEMU): Double {
        val dx = (other.x - x).toDouble()
        val dy = (other.y - y).toDouble()
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * 오프셋 적용하여 새 점 생성
     *
     * @param dx X축 이동량 (EMU)
     * @param dy Y축 이동량 (EMU)
     * @return 이동된 새 PointEMU
     */
    fun offset(dx: Long, dy: Long): PointEMU = PointEMU(x + dx, y + dy)

    /**
     * 두 점의 중간점 계산
     *
     * @param other 다른 점
     * @return 중간점 PointEMU
     */
    fun midpoint(other: PointEMU): PointEMU = PointEMU(
        (x + other.x) / 2,
        (y + other.y) / 2
    )

    /**
     * 닫힌 사각형 `[left,right]×[top,bottom]` 로의 축별 clamp — 화면 역변환의 page-local 사상
     * (`ViewportManagerImpl` 의 5단계 · 최근접 페이지 사상 · 뷰포트 앵커 복원)과 도형 그리기 끝점의 두 단계 clamp(owner
     * 사각형 · 선 잉크 돌출량 안쪽 사각형 — [com.starpiece.docunote.domain.layout.ElementPagePlacement.drawingEndpoint])가
     * 공유하는 단일 산출점.
     * 경계값은 안이다.
     *
     * @param rect clamp 대상 사각형 (page-local EMU).
     * @return 각 축을 [rect] 경계 안으로 자른 [PointEMU]. in-bound 입력은 항등.
     */
    fun clampTo(rect: RectEMU): PointEMU =
        PointEMU(x.coerceIn(rect.left, rect.right), y.coerceIn(rect.top, rect.bottom))

    companion object {
        /** 원점 (0, 0) */
        val ZERO = PointEMU(0L, 0L)
    }
}

// ========== RectEMU 상호운용 확장 ==========

/**
 * RectEMU의 중심점 반환
 */
val RectEMU.center: PointEMU
    get() = PointEMU(centerX, centerY)

/**
 * RectEMU의 좌상단 점 반환
 */
val RectEMU.topLeft: PointEMU
    get() = PointEMU(left, top)

/**
 * RectEMU의 우상단 점 반환
 */
val RectEMU.topRight: PointEMU
    get() = PointEMU(right, top)

/**
 * RectEMU의 좌하단 점 반환
 */
val RectEMU.bottomLeft: PointEMU
    get() = PointEMU(left, bottom)

/**
 * RectEMU의 우하단 점 반환
 */
val RectEMU.bottomRight: PointEMU
    get() = PointEMU(right, bottom)

/**
 * RectEMU의 상단 중간점 반환
 */
val RectEMU.topCenter: PointEMU
    get() = PointEMU(centerX, top)

/**
 * RectEMU의 하단 중간점 반환
 */
val RectEMU.bottomCenter: PointEMU
    get() = PointEMU(centerX, bottom)

/**
 * RectEMU의 좌측 중간점 반환
 */
val RectEMU.middleLeft: PointEMU
    get() = PointEMU(left, centerY)

/**
 * RectEMU의 우측 중간점 반환
 */
val RectEMU.middleRight: PointEMU
    get() = PointEMU(right, centerY)
