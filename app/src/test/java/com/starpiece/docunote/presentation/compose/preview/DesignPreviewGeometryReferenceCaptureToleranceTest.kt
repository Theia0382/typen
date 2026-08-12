package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * [DesignPreviewGeometryReference.TAB_BAND_CAPTURE_PIXEL_TOLERANCE_DP] 가 실제로 ±1 물리 픽셀
 * (280dpi 배율 1.75px/dp) 규모를 나타내는지 pin 한다.
 *
 * 이 상수는 탭 밴드 실측 캡처(uiautomator `TabRow` 컨테이너 bounds 직독, 근거 crop 은
 * `docs/design-preview/evidence/tab-band-fs*.png` 로 커밋)의 물리적 판독 불확실성 하한을
 * 코드로 명시한다 — 향후 재캡처 대조에서 0.01dp 급 tolerance 를 오용하지 않도록 이 pin 으로
 * 봉인한다.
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
     * uiautomator `TabRow` 컨테이너 bounds 직독 세대에서는 fs 0.8~1.3 구간 9토큰 중 어느
     * 값도 물리 하한(48.0dp) 미만으로 관측되지 않는다는 구조적 불변식을 확인한다 — 색 전이
     * 픽셀 판독의 안티에일리어싱으로 fs=0.8 이 47.43dp(물리 하한 미달)로 읽히던 텍스트 탭
     * 시절과 다른 세대다. `TAB_BAND_GROWTH_DELTA_DP` 의 `maxOf(0.0, …)` 클램프가 방어적으로
     * 유지되므로, 이 세대의 데이터셋에서 클램프가 **발동하지 않는다**(전 토큰 절대값 ≥
     * 물리 하한)는 사실이 조용히 뒤집히지 않도록 pin 한다.
     */
    @Test
    fun `uiautomator 직독 세대의 절대 캡처 9토큰이 전부 물리 하한(48dp) 이상이다`() {
        val physicalFloor = DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP
        assertThat(physicalFloor).isEqualTo(48.0)

        DesignPreviewGeometryReference.TAB_BAND_ABSOLUTE_CAPTURE_DP.forEach { (fsToken, absoluteDp) ->
            assertWithMessage("fs=$fsToken 절대 캡처($absoluteDp)가 물리 하한(48.0dp) 미만이다 — 클램프 재발동")
                .that(absoluteDp)
                .isAtLeast(physicalFloor)
        }
        assertWithMessage("탭 밴드 성장 델타 9토큰 전부가 클램프 미발동(양수 또는 0)이다")
            .that(DesignPreviewGeometryReference.TAB_BAND_GROWTH_DELTA_DP.values.all { it >= 0.0 })
            .isTrue()
    }

    /**
     * [DesignPreviewGeometryReference.TAB_BAND_ABSOLUTE_CAPTURE_DP] KDoc·`TAB_BAND_HEIGHT_BY_LINE_COUNT`
     * KDoc "측정 규약" 절이 인용하는 uiautomator 판독 근거 crop 9장이 실제로 커밋돼 있는지
     * fail-loud 로 확인한다 — 근거 파일이 삭제·이동돼도 아무 게이트가 알아채지 못하던 경로를
     * 닫는다.
     */
    @Test
    fun `탭 밴드 측정 근거 crop 9장이 evidence 디렉터리에 실재한다`() {
        val repoRoot = DesignPreviewFontEmbed.findRepoRoot()
        val evidenceDir = File(repoRoot, "docs/design-preview/evidence")
        check(evidenceDir.isDirectory) { "근거 crop 디렉터리를 찾지 못했다: ${evidenceDir.path}" }

        val fsTokens = listOf(80, 90, 100, 108, 115, 130, 150, 170, 200)
        val missing = fsTokens.filterNot { File(evidenceDir, "tab-band-fs%03d.png".format(it)).isFile }

        assertWithMessage("탭 밴드 재판독 근거 crop 이 누락됐다 — fs 토큰: $missing")
            .that(missing).isEmpty()
    }
}
