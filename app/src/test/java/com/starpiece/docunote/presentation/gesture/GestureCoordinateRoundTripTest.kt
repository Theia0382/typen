package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 제스처 좌표 파이프라인 px ↔ EMU round-trip 회귀 가드.
 *
 * # 배경
 *
 * 통합 제스처 엔진은 화면 px([Point2D])와 문서 EMU([PointEMU]) 두 좌표 공간을 가른다. element
 * grab base 는 down 시점에 화면 px → page-local EMU 로 1회 baking 된다. 렌더 forward 와 입력
 * inverse(`screenToContent`)는 viewport 중앙 screen pivot(`screen = (c − offset)·scale +
 * P·(1 − scale)`)을 공유하지만, 본 테스트가 고정하는 **순수 px ↔ EMU 변환 자체**
 * ([CoordinateSystem.pixelToEMU]/`emuToPixel`)는 DPI 환산만으로 pivot/scale/pan 과 무관하다.
 * 입력 단일화 후에도 이 변환 round-trip 이 깨지지 않아야 zoom 후 element tap 이 정확히 선택된다.
 *
 * 본 테스트는 그 좌표 변환의 **순수 스칼라/2D 정합**(DPI 환산 단위 변환)을 단위 수준에서
 * 고정한다. viewport 변환(pivot/zoom/pan)을 합성한 end-to-end 정합은 Instrumented 검증 영역이며,
 * 본 단위 테스트는 그 기반인 단위 변환 자체의 가역성을 보장한다.
 *
 * # 검증 영역
 *
 * - **px → EMU → px 가역성**: [CoordinateSystem.pixelToEMU] 후 [CoordinateSystem.emuToPixel]
 *   가 원본 px 를 sub-pixel 오차 내로 복원 (Long 절삭 오차 < 1px).
 * - **2D 점(Point2D ↔ PointEMU) 성분별 가역성**: grab base baking 이 사용하는 x/y 성분 변환이
 *   각각 가역.
 * - **DPI 버킷 전수**: 앱이 다루는 DPI(160/240/320/480/640) 전체에서 가역.
 * - **원점(0,0) 불변**: pivot=(0,0) 기준선에서 원점은 정확히 원점으로 사상.
 */
class GestureCoordinateRoundTripTest {

    /** 앱이 다루는 표준 DPI 버킷 (mdpi ~ xxxhdpi). */
    private val dpiBuckets = listOf(160f, 240f, 320f, 480f, 640f)

    /**
     * px → EMU → px 가역 — Long 절삭 오차는 1px 미만이어야 한다.
     *
     * `pixelToEMU` 가 EMU 를 Long 으로 절삭하므로 완전 가역은 아니다. 절삭 오차의 상한은
     * (EMU/px) 1단위 = px 환산 < 1.0px 이다. 따라서 복원 px 는 원본 px 의 [0, 1px) 아래로
     * 들어와야 한다(절삭은 항상 작은 쪽으로).
     */
    @Test
    fun `px to EMU to px round-trip recovers within sub-pixel tolerance`() {
        val pixels = listOf(0f, 1f, 12.5f, 100f, 287.34f, 1024f, 4096.75f)
        for (dpi in dpiBuckets) {
            for (px in pixels) {
                val emu = CoordinateSystem.pixelToEMU(px, dpi)
                val recovered = CoordinateSystem.emuToPixel(emu, dpi)
                // 절삭으로 recovered <= px, 오차 < 1px.
                val delta = px - recovered
                assertEquals(
                    "px=$px dpi=$dpi round-trip 오차가 sub-pixel 을 벗어남 (recovered=$recovered)",
                    0f,
                    delta,
                    1f
                )
            }
        }
    }

    /**
     * 2D 점(Point2D ↔ PointEMU) 성분별 가역 — grab base baking 좌표 공간 정합.
     *
     * 화면 px [Point2D] 의 x/y 를 각각 EMU 로 변환해 [PointEMU](grab base 표현)를 만들고, 다시
     * px 로 복원한 [Point2D] 가 sub-pixel 오차 내로 원본과 일치.
     */
    @Test
    fun `Point2D to PointEMU to Point2D round-trip recovers components`() {
        val dpi = CoordinateSystem.DEFAULT_DPI
        val screenPoints = listOf(
            Point2D(0f, 0f),
            Point2D(100f, 200f),
            Point2D(355.5f, 642.25f),
            Point2D(1920f, 1080f)
        )
        for (p in screenPoints) {
            val emuPoint = PointEMU(
                CoordinateSystem.pixelToEMU(p.x, dpi),
                CoordinateSystem.pixelToEMU(p.y, dpi)
            )
            val recovered = Point2D(
                CoordinateSystem.emuToPixel(emuPoint.x, dpi),
                CoordinateSystem.emuToPixel(emuPoint.y, dpi)
            )
            assertEquals("x 성분 round-trip 오차", p.x, recovered.x, 1f)
            assertEquals("y 성분 round-trip 오차", p.y, recovered.y, 1f)
        }
    }

    /**
     * 원점 불변 — (0px) 는 (0 EMU), 다시 (0px) 로 정확 사상. 순수 DPI 환산 변환의 고정점이 원점
     * 임을 보장한다 (zoom 후 element tap 정합의 기반).
     *
     * viewport 중앙 screen pivot forward `screen = (c − offset)·scale + P·(1 − scale)` 의 pivot
     * 항은 scale=1 에서 0 이 되고, 본 테스트는 그와 무관한 px ↔ EMU 환산만 검증하므로 pivot 모델
     * 전환과 무관하게 불변이다.
     */
    @Test
    fun `origin maps to origin exactly across all DPI`() {
        for (dpi in dpiBuckets) {
            val emu = CoordinateSystem.pixelToEMU(0f, dpi)
            assertEquals("(0px) → 0 EMU (dpi=$dpi)", 0L, emu)
            val recovered = CoordinateSystem.emuToPixel(0L, dpi)
            assertEquals("(0 EMU) → 0px (dpi=$dpi)", 0f, recovered, 0f)
        }
    }
}
