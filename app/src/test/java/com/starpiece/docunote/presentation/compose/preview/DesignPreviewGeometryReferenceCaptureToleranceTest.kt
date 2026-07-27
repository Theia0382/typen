package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * [DesignPreviewGeometryReference.TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP] 가 실제로 ±1 물리 픽셀
 * (280dpi 배율 1.75px/dp) 규모를 나타내는지 pin 한다.
 *
 * 이 상수는 탭 밴드 실측 캡처(`capture-session/layout/fs{080..200}-crop.png`, 근거 crop 은
 * `docs/design-preview/evidence/tab-band-fs*.png` 로 커밋)의 물리적 판독 불확실성을 코드로
 * 명시한다 — 캡처 리터럴이
 * 소수점 둘째 자리까지 표기돼 있어도 그 표기 정밀도가 측정 정밀도는 아니라는 사실을, 향후
 * 재캡처 대조에서 0.01dp 급 tolerance 를 오용하지 않도록 이 pin 으로 봉인한다.
 */
class DesignPreviewGeometryReferenceCaptureToleranceTest {

    @Test
    fun `TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP 는 물리 1px 를 BASE 배율 1_75 로 dp 환산한 값이다`() {
        assertWithMessage("캡처 오차 상수가 BASE 프로파일의 1px 를 SSoT 로 파생하지 않는다")
            .that(DesignPreviewGeometryReference.TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP)
            .isWithin(1e-12)
            .of(1.0 / DesignPreviewProfile.BASE.scalePxPerDp)
    }

    @Test
    fun `TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP 는 0_01dp pin 대비 약 57배 규모다`() {
        val ratio = DesignPreviewGeometryReference.TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP / 0.01
        assertWithMessage("캡처 오차/0.01dp 비율이 기대 규모(약 57배)와 다르다 — 실측: $ratio")
            .that(ratio).isWithin(0.5).of(57.14)
    }

    /**
     * fs=0.8 지점의 물리 하한 미달(47.43dp vs 48.0dp)이 정확히 이 오차 상수 규모임을 확인한다 —
     * 측정 박스 오류가 아니라 판독 경계 안티에일리어싱으로 설명되는 규모라는 KDoc 주장을
     * 리터럴로 뒷받침한다.
     */
    @Test
    fun `fs=0_8 지점의 48dp 미달분이 캡처 오차 상수 규모와 일치한다`() {
        val measuredFs080 = 47.43
        val physicalFloor = DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP
        val shortfall = physicalFloor - measuredFs080

        assertThat(physicalFloor).isEqualTo(48.0)
        assertWithMessage("fs=0.8 미달분이 캡처 오차 상수와 다르다(실측: $shortfall)")
            .that(shortfall)
            .isWithin(0.01)
            .of(DesignPreviewGeometryReference.TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP)
    }
}
