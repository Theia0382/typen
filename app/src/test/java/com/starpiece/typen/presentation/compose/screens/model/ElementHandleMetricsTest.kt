package com.starpiece.typen.presentation.compose.screens.model

import androidx.compose.ui.unit.Density
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import com.starpiece.typen.document.Px

/**
 * [ElementHandleMetrics] dp 규격의 관계 불변식과 [elementHandleChrome] 배율 역보정 항등식을
 * 봉인하는 순수 단위 가드. 두 함수·상수 모두 신규라 이전 판정과 대조할 pre-fix 값이 없다 — 이
 * 가드는 첫 도입 시점부터 성립해야 하는 관계를 고정한다.
 *
 * | 축 | 단언 |
 * |---|---|
 * | dp 관계 불변식 | `ROTATION_HANDLE_OFFSET_DP >= HIT_RADIUS_DP + HANDLE_RADIUS_DP`(40 ≥ 32) |
 * | 파생 메뉴 gap | `MENU_TOP_GAP_DP == 53f`, `MENU_BOTTOM_GAP_DP == 13f` |
 * | 시각 원 전체 비움 | `상단 gap − 오프셋 − 시각 바깥 반지름 9 ≥ 여백 4`, `하단 gap − 9 ≥ 4` |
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

    /**
     * 파생 메뉴 gap 리터럴 — 상단은 회전 핸들 원 **시각 전체**(오프셋 + 시각 바깥 반지름) + 여백,
     * 하단은 시각 바깥 반지름 + 여백.
     *
     * 리터럴 53 / 13 은 수기 산출값이다 — 시각 바깥 반지름은 path 반지름 8 dp 가 아니라 여기에
     * 테두리 2 dp 의 **바깥 절반** 1 dp 를 더한 9 dp 다(stroke 는 path 를 가운데 두고 안팎으로
     * 반씩 얹힌다). 따라서 상단 = 40 + 9 + 4 = 53, 하단 = 9 + 4 = 13 이다. 직전 값 52 / 12 는
     * 이 바깥 절반을 빠뜨려 실기기에서 눈에 보이는 여백이 의도한 4 dp 가 아니라 3 dp 였다
     * (DOCUNOTE-259 실기기 검증 DV4 — 세 배율 실측 2.83 / 3.06 / 3.58 dp). 산식을 정정한 결과의
     * 재산정이며, 테스트를 실측에 맞춰 느슨하게 만든 것이 아니다.
     */
    @Test
    fun `derived menu gaps match hand-computed literals`() {
        assertThat(ElementHandleMetrics.MENU_TOP_GAP_DP).isEqualTo(53f)
        assertThat(ElementHandleMetrics.MENU_BOTTOM_GAP_DP).isEqualTo(13f)
    }

    /**
     * 메뉴 gap 이 회전 핸들 원의 **보이는** 범위 전체를 비우고도 순수 여백이 남는다는 관계 —
     * 리터럴 동일성(위 leg)과 달리 "무엇을 비워야 하는가" 라는 의미를 고정한다.
     *
     * 기대 쪽 두 수 `9f`(시각 바깥 반지름) · `4f`(순수 여백)는 **수기 리터럴**이다 —
     * `HANDLE_RADIUS_DP + HANDLE_STROKE_WIDTH_DP / 2` · `MENU_GAP_MARGIN_DP` 로 재조립하면 검사
     * 대상 산식의 복제가 되어 판별력을 잃는다. 이 leg 은 직전 값(52 / 12)에서는 남는 양이 3 dp 라
     * RED 이며, 실제로 그 상태에서 RED 를 관측한 뒤 산식을 고쳤다.
     */
    @Test
    fun `menu gaps clear the full visible handle circle`() {
        val visibleOuterRadiusDp = 9f

        assertThat(
            ElementHandleMetrics.MENU_TOP_GAP_DP -
                ElementHandleMetrics.ROTATION_HANDLE_OFFSET_DP - visibleOuterRadiusDp
        ).isAtLeast(4f)
        assertThat(ElementHandleMetrics.MENU_BOTTOM_GAP_DP - visibleOuterRadiusDp).isAtLeast(4f)
    }

    /**
     * crop 변 중점 막대 길이는 마크 뒤 원의 지름(14 dp × 2 = 28 dp)이고 꼭짓점 팔(16 dp)과 별개다. 배율 2 에서 해상하면
     * content px 로 28 / 2 = 14 · 16 / 2 = 8(수기 산출).
     */
    @Test
    fun `crop edge mark spans the backdrop diameter and resolves separately from corner arms`() {
        assertThat(ElementHandleMetrics.CROP_EDGE_MARK_LENGTH_DP).isEqualTo(28f)

        val chrome = elementCropChrome(density = Density(1f), scale = 2f)

        assertThat(chrome.edgeMarkLengthPx).isEqualTo(Px(14f))
        assertThat(chrome.markLengthPx).isEqualTo(Px(8f))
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

        assertThat(zoomedOut.handleRadiusPx * 0.25f).isEqualTo(Px(8f))
        assertThat(zoomedIn.handleRadiusPx * 4f).isEqualTo(Px(8f))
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

        assertThat(zoomedOut.rotationHandleOffsetEmu.value).isEqualTo(914_400L)
        assertThat((zoomedOut.rotationHandleOffsetEmu.value * 0.25).toLong()).isEqualTo(228_600L)

        assertThat(zoomedIn.rotationHandleOffsetEmu.value).isEqualTo(57_150L)
        assertThat((zoomedIn.rotationHandleOffsetEmu.value * 4.0).toLong()).isEqualTo(228_600L)
    }
}
