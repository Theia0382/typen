package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [DesignPreviewProfile]/[DesignPreviewDisplayProfile] 지원 매트릭스 값의 점별 파생을
 * 손계산 독립 리터럴로 검증한다. [DesignPreviewProfile.spToPx] 가 호출하는
 * `FontScaleConverterFactory` 는 android 런타임을 요구하지 않는 순수 JVM 코드이므로
 * Robolectric 러너 없이 실행 가능하다(밀도/폰트 스케일 실 렌더 경로 대조는
 * [DesignPreviewProfileFontScaleCrossCheckTest] 가 담당한다).
 */
class DesignPreviewProfileTest {

    @Test
    fun `밀도 지원 매트릭스가 실측 5단계와 정확히 일치한다`() {
        assertThat(DesignPreviewProfile.DISPLAY_PROFILES.map { it.densityDpi })
            .isEqualTo(listOf(240, 280, 320, 360, 420))
    }

    @Test
    fun `기본점은 280dpi 이고 기본 폰트 스케일은 1_0 이다`() {
        assertThat(DesignPreviewProfile.BASE.densityDpi).isEqualTo(280)
        assertThat(DesignPreviewProfile.BASE_FONT_SCALE).isEqualTo(1.0)
    }

    @Test
    fun `폰트 스케일 지원 매트릭스가 실측 9단계와 정확히 일치한다`() {
        assertThat(DesignPreviewProfile.FONT_SCALES)
            .isEqualTo(listOf(0.8, 0.9, 1.0, 1.08, 1.15, 1.3, 1.5, 1.7, 2.0))
    }

    // ========== 밀도별 파생 값 — floor 절삭 점별 손계산 (실측 표) ==========

    @Test
    fun `240dpi 점별 파생값이 손계산 리터럴과 일치한다`() {
        val p = profileOf(240)

        assertThat(p.scalePxPerDp).isEqualTo(1.5)
        assertThat(p.logicalWidthDp).isEqualTo(1973.0)
        assertThat(p.logicalHeightDp).isEqualTo(1232.0)
        assertThat(p.frameWidthPx).isEqualTo(2959.50)
        assertThat(p.frameHeightPx).isEqualTo(1848.00)
    }

    @Test
    fun `280dpi 점별 파생값이 기존 확정값과 검산으로 일치한다`() {
        val p = profileOf(280)

        assertThat(p.scalePxPerDp).isEqualTo(1.75)
        assertThat(p.logicalWidthDp).isEqualTo(1691.0)
        assertThat(p.logicalHeightDp).isEqualTo(1056.0)
        assertThat(p.frameWidthPx).isEqualTo(2959.25)
        assertThat(p.frameHeightPx).isEqualTo(1848.00)
    }

    @Test
    fun `320dpi 점별 파생값이 손계산 리터럴과 일치한다`() {
        val p = profileOf(320)

        assertThat(p.scalePxPerDp).isEqualTo(2.0)
        assertThat(p.logicalWidthDp).isEqualTo(1480.0)
        assertThat(p.logicalHeightDp).isEqualTo(924.0)
        assertThat(p.frameWidthPx).isEqualTo(2960.00)
        assertThat(p.frameHeightPx).isEqualTo(1848.00)
    }

    @Test
    fun `360dpi 점별 파생값이 손계산 리터럴과 일치한다`() {
        val p = profileOf(360)

        assertThat(p.scalePxPerDp).isEqualTo(2.25)
        assertThat(p.logicalWidthDp).isEqualTo(1315.0)
        assertThat(p.logicalHeightDp).isEqualTo(821.0)
        assertThat(p.frameWidthPx).isEqualTo(2958.75)
        assertThat(p.frameHeightPx).isEqualTo(1847.25)
    }

    @Test
    fun `420dpi 점별 파생값이 손계산 리터럴과 일치한다`() {
        val p = profileOf(420)

        assertThat(p.scalePxPerDp).isEqualTo(2.625)
        assertThat(p.logicalWidthDp).isEqualTo(1127.0)
        assertThat(p.logicalHeightDp).isEqualTo(704.0)
        assertThat(p.frameWidthPx).isEqualTo(2958.375)
        assertThat(p.frameHeightPx).isEqualTo(1848.00)
    }

    // ========== dpToPx / spToPx 산식 ==========

    @Test
    fun `dpToPx 는 fontScale 과 무관하게 밀도 배율만 곱한다`() {
        // M3 baseline medium corner 12dp, bodyLarge lineHeight 44sp 표기 — 배율 1.75 손계산.
        assertThat(DesignPreviewProfile.BASE.dpToPx(12.0)).isEqualTo(21.0)
        assertThat(DesignPreviewProfile.BASE.dpToPx(44.0)).isEqualTo(77.0)
    }

    @Test
    fun `spToPx 선형 구간(폰트 스케일 1_0)은 dpToPx 와 동일한 px 를 낸다`() {
        // 비선형 활성 경계(fontScale 1.03) 미만이라 sp × fontScale × s 의 순수 선형 산식이다.
        assertThat(DesignPreviewProfile.spToPx(16.0, 1.0, DesignPreviewProfile.BASE)).isEqualTo(28.0)
        assertThat(DesignPreviewProfile.spToPx(24.0, 1.0, DesignPreviewProfile.BASE)).isEqualTo(42.0)
    }

    @Test
    fun `spToPx 선형 구간은 밀도 무관 fontScale 배율만 반영한다`() {
        // 0.8 은 비선형 비활성 구간 — sp × 0.8 × s. 14sp × 0.8 × 1.5(240dpi) = 16.8
        assertThat(DesignPreviewProfile.spToPx(14.0, 0.8, profileOf(240))).isEqualTo(16.8)
    }

    @Test
    fun `spToPx 비선형 구간은 FontScaleConverter 테이블 값을 사상한다`() {
        // 비선형 조회 테이블 키(fontScale=1.3) — fromSp 24 → 26.4dp (실측 테이블), × s(420dpi=2.625)
        val actual = DesignPreviewProfile.spToPx(24.0, 1.3, profileOf(420))

        assertThat(actual).isWithin(0.01).of(26.4 * 2.625)
        // 비선형 채택의 실질 — 선형 근사(24×1.3×2.625=81.9)와 뚜렷이 다르다.
        assertThat(actual).isNotWithin(0.5).of(24.0 * 1.3 * 2.625)
    }

    private fun profileOf(densityDpi: Int): DesignPreviewDisplayProfile =
        DesignPreviewProfile.DISPLAY_PROFILES.single { it.densityDpi == densityDpi }
}
