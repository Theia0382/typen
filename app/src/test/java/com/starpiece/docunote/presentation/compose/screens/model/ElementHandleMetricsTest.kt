package com.starpiece.docunote.presentation.compose.screens.model

import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [ElementHandleMetrics] dp 규격의 관계 불변식과 [elementHandleChrome] 배율 역보정 항등식을
 * 봉인하는 순수 단위 가드. 두 함수·상수 모두 신규라 이전 판정과 대조할 pre-fix 값이 없다 — 이
 * 가드는 첫 도입 시점부터 성립해야 하는 관계를 고정한다.
 *
 * | 축 | 단언 |
 * |---|---|
 * | dp 관계 불변식 | `ROTATION_HANDLE_OFFSET_DP >= HIT_RADIUS_DP + HANDLE_RADIUS_DP`(40 ≥ 32) |
 * | 파생 메뉴 gap | `MENU_TOP_GAP_DP == 52f`, `MENU_BOTTOM_GAP_DP == 12f` |
 * | 배율 역보정 항등식 | `elementHandleChrome(density, scale, dpi).handleRadiusPx × scale == 8f`(scale 0.25 · 4) |
 * | 배율 역보정 항등식(EMU) | `rotationHandleOffsetEmu × scale == 228_600L`(scale 0.25 · 4) |
 *
 * @see ElementHandleMetrics
 * @see elementHandleChrome
 */
class ElementHandleMetricsTest {

    /**
     * 회전 핸들 오프셋이 hit 반경과 핸들 시각 반지름의 합보다 작아지면 정중앙 tap 이 반경 안에
     * 들어와 회전 핸들이 아니라 다른 핸들로 판정될 수 있다 — 값이 아니라 이 관계를 고정한다.
     */
    @Test
    fun `rotation offset covers hit radius plus handle radius`() {
        assertThat(ElementHandleMetrics.ROTATION_HANDLE_OFFSET_DP)
            .isAtLeast(ElementHandleMetrics.HIT_RADIUS_DP + ElementHandleMetrics.HANDLE_RADIUS_DP)
    }

    /** 파생 메뉴 gap 리터럴 — 상단은 회전 핸들 원 전체 + 여백, 하단은 핸들 반지름 + 여백. */
    @Test
    fun `derived menu gaps match hand-computed literals`() {
        assertThat(ElementHandleMetrics.MENU_TOP_GAP_DP).isEqualTo(52f)
        assertThat(ElementHandleMetrics.MENU_BOTTOM_GAP_DP).isEqualTo(12f)
    }

    /**
     * 반지름·테두리 두께는 `dp / scale` 로 역보정되므로, 해상된 content px 에 같은 [scale] 을 다시
     * 곱하면 원래 dp 값(density 1 이므로 dp == px)으로 돌아온다 — 배율이 몇이든 화면에서는 항상
     * 같은 dp 크기로 보인다는 항등식.
     */
    @Test
    fun `handle radius round-trips through scale at extreme zoom levels`() {
        val zoomedOut = elementHandleChrome(density = Density(1f), scale = 0.25f, dpi = 160f)
        val zoomedIn = elementHandleChrome(density = Density(1f), scale = 4f, dpi = 160f)

        assertThat(zoomedOut.handleRadiusPx * 0.25f).isEqualTo(8f)
        assertThat(zoomedIn.handleRadiusPx * 4f).isEqualTo(8f)
    }

    /**
     * 회전 핸들 오프셋은 좌표(EMU)로 해상되므로 px 항등식과 같은 형태를 EMU 로 재확인한다 —
     * `40 dp` 를 화면 px 로 낸 뒤 [scale] 로 나눠 EMU 화하므로, 그 결과에 같은 [scale] 을 다시
     * 곱하면 배율 무관 고정값 `228_600` 으로 돌아온다(mdpi, 절사 잔여 0).
     */
    @Test
    fun `rotation handle offset emu round-trips through scale at extreme zoom levels`() {
        val zoomedOut = elementHandleChrome(density = Density(1f), scale = 0.25f, dpi = 160f)
        val zoomedIn = elementHandleChrome(density = Density(1f), scale = 4f, dpi = 160f)

        assertThat(zoomedOut.rotationHandleOffsetEmu).isEqualTo(914_400L)
        assertThat((zoomedOut.rotationHandleOffsetEmu * 0.25).toLong()).isEqualTo(228_600L)

        assertThat(zoomedIn.rotationHandleOffsetEmu).isEqualTo(57_150L)
        assertThat((zoomedIn.rotationHandleOffsetEmu * 4.0).toLong()).isEqualTo(228_600L)
    }
}
