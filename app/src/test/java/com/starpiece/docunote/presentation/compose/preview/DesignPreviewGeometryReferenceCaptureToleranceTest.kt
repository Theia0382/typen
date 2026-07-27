package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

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

    /**
     * fs=0.8 지점의 물리 하한 미달(vs 48.0dp)이 정확히 이 오차 상수 규모임을 확인한다 —
     * 측정 박스 오류가 아니라 판독 경계 안티에일리어싱으로 설명되는 규모라는 KDoc 주장을
     * 뒷받침한다. `measuredFs080` 은 [DesignPreviewGeometryReference.TAB_BAND_ABSOLUTE_CAPTURE_DP]
     * 원천 값을 그대로 참조한다 — 손전사 리터럴이면 그 원천 곡선이 재캡처로 갱신돼도 이 테스트가
     * 조용히 stale 남는다.
     */
    @Test
    fun `fs=0_8 지점의 48dp 미달분이 캡처 오차 상수 규모와 일치한다`() {
        val measuredFs080 = DesignPreviewGeometryReference.TAB_BAND_ABSOLUTE_CAPTURE_DP.getValue(80)
        val physicalFloor = DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP
        val shortfall = physicalFloor - measuredFs080

        assertThat(physicalFloor).isEqualTo(48.0)
        assertWithMessage("fs=0.8 미달분이 캡처 오차 상수와 다르다(실측: $shortfall)")
            .that(shortfall)
            .isWithin(0.01)
            .of(DesignPreviewGeometryReference.TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP)
    }

    /**
     * [DesignPreviewGeometryReference.TAB_BAND_ABSOLUTE_CAPTURE_DP] KDoc·`TAB_BAND_HEIGHT_BY_LINE_COUNT`
     * KDoc "재판독 근거" 절이 인용하는 실기기 근거 crop 9장이 실제로 커밋돼 있는지 fail-loud 로
     * 확인한다 — 근거 파일이 삭제·이동돼도 아무 게이트가 알아채지 못하던 경로를 닫는다.
     */
    @Test
    fun `탭 밴드 재판독 근거 crop 9장이 evidence 디렉터리에 실재한다`() {
        val repoRoot = DesignPreviewFontEmbed.findRepoRoot()
        val evidenceDir = File(repoRoot, "docs/design-preview/evidence")
        check(evidenceDir.isDirectory) { "근거 crop 디렉터리를 찾지 못했다: ${evidenceDir.path}" }

        val fsTokens = listOf(80, 90, 100, 108, 115, 130, 150, 170, 200)
        val missing = fsTokens.filterNot { File(evidenceDir, "tab-band-fs%03d.png".format(it)).isFile }

        assertWithMessage("탭 밴드 재판독 근거 crop 이 누락됐다 — fs 토큰: $missing")
            .that(missing).isEmpty()
    }
}
