package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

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
     * uiautomator `TabRow` 컨테이너 bounds 직독 세대에서는 9토큰 중 어느 값도 물리 하한
     * (48.0dp) 미만으로 관측되지 않는다는 구조적 불변식을 확인한다 — 색 전이
     * 픽셀 판독의 안티에일리어싱으로 fs=0.8 이 47.43dp(물리 하한 미달)로 읽히던 텍스트 탭
     * 시절과 다른 세대다. `TAB_BAND_GROWTH_DELTA_DP` 의 `maxOf(0.0, …)` 클램프가 방어적으로
     * 유지되므로, 이 세대의 데이터셋에서 클램프가 **발동하지 않는다**(전 토큰 절대값 ≥
     * 물리 하한)는 사실이 조용히 뒤집히지 않도록 pin 한다.
     *
     * 두 단언은 서로 다른 성질을 본다. (1) **클램프 미발동** — 절대 캡처 전 토큰이 물리 하한
     * 이상이라는 것이 곧 `maxOf(0.0, …)` 가 개입하지 않았다는 술어 자체다(클램프는 `절대값 <
     * 하한` 일 때만 발동한다). (2) **델타 파생 충실도** — `hByLc[0] + Δ(fs)` 왕복이 절대 캡처를
     * 양자화 오차(0.005dp) 안에서 복원하는지. (2)는 (1)에 함의되지 않는다: 파생의 기준값이나
     * 반올림 자리수가 바뀌면 절대 캡처가 하한 이상이어도 왕복이 어긋난다.
     *
     * 종전 이 자리에 있던 `Δ ≥ 0` 단언은 `maxOf(0.0, …)` 의 정의상 어떤 데이터셋에서도 참인
     * tautology 라 삭제했다 — 클램프 미발동을 봉인하는 것처럼 읽히지만 아무 것도 검출하지 못한다.
     */
    @Test
    fun `uiautomator 직독 세대의 절대 캡처 9토큰이 전부 물리 하한(48dp) 이상이고 델타 왕복이 클램프 없이 복원된다`() {
        val physicalFloor = DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP
        assertThat(physicalFloor).isEqualTo(48.0)

        DesignPreviewGeometryReference.TAB_BAND_ABSOLUTE_CAPTURE_DP.forEach { (fsToken, absoluteDp) ->
            assertWithMessage("fs=$fsToken 절대 캡처($absoluteDp)가 물리 하한(48.0dp) 미만이다 — 클램프 재발동")
                .that(absoluteDp)
                .isAtLeast(physicalFloor)

            // 소수 둘째 자리 양자화(0.005) 안에서의 왕복 복원 — 클램프가 발동했다면 그 토큰의
            // Δ 가 0 으로 들어올려져 왕복값(48.0)이 절대 캡처(<48.0)를 초과해 깨진다.
            val delta = DesignPreviewGeometryReference.TAB_BAND_GROWTH_DELTA_DP.getValue(fsToken)
            assertWithMessage("fs=$fsToken 델타 왕복(48.0 + $delta)이 절대 캡처($absoluteDp)를 복원하지 못한다 — 클램프 개입")
                .that(physicalFloor + delta)
                .isWithin(0.005)
                .of(absoluteDp)
        }
    }

    /**
     * [DesignPreviewGeometryReference.TAB_BAND_ABSOLUTE_CAPTURE_DP] KDoc·`TAB_BAND_HEIGHT_BY_LINE_COUNT`
     * KDoc "측정 규약" 절이 인용하는 uiautomator 판독 근거 crop 9장이 실제로 커밋돼 있는지,
     * 그리고 그 crop 의 세로 크기가 커밋된 캡처값과 정합하는지 fail-loud 로 확인한다 — 근거
     * 파일이 삭제·이동·무관한 이미지로 교체돼도 아무 게이트가 알아채지 못하던 경로를 닫는다.
     *
     * crop 규약은 "밴드 top ~ bottom + 하단 여유 [CROP_BOTTOM_MARGIN_PX]" 이므로 파일 높이는
     * `round(절대 캡처 dp × 1.75) + 4` 여야 한다. 이 대조는 dp 맵을 **커밋된 이미지 바이트**에
     * 묶는다 — 맵 리터럴을 손으로 잘못 옮기면(예: 50.29 → 50.28 은 아니어도 53.14 → 54.14 급
     * 오타) 근거 이미지 높이와 어긋나 여기서 걸린다.
     */
    @Test
    fun `탭 밴드 측정 근거 crop 9장이 실재하고 세로 크기가 커밋된 캡처값과 정합한다`() {
        val repoRoot = DesignPreviewFontEmbed.findRepoRoot()
        val evidenceDir = File(repoRoot, "docs/design-preview/evidence")
        check(evidenceDir.isDirectory) { "근거 crop 디렉터리를 찾지 못했다: ${evidenceDir.path}" }

        val fsTokens = listOf(80, 90, 100, 108, 115, 130, 150, 170, 200)
        val missing = fsTokens.filterNot { File(evidenceDir, "tab-band-fs%03d.png".format(it)).isFile }

        assertWithMessage("탭 밴드 재판독 근거 crop 이 누락됐다 — fs 토큰: $missing")
            .that(missing).isEmpty()

        val scale = DesignPreviewProfile.BASE.scalePxPerDp
        fsTokens.forEach { fsToken ->
            val absoluteDp = DesignPreviewGeometryReference.TAB_BAND_ABSOLUTE_CAPTURE_DP.getValue(fsToken)
            val expectedBandPx = Math.round(absoluteDp * scale).toInt()
            val cropHeightPx = pngHeightPx(File(evidenceDir, "tab-band-fs%03d.png".format(fsToken)))

            assertWithMessage(
                "fs=$fsToken 근거 crop 높이(${cropHeightPx}px)가 커밋된 캡처값(${absoluteDp}dp → " +
                    "${expectedBandPx}px + 여유 ${CROP_BOTTOM_MARGIN_PX}px)과 어긋난다"
            ).that(cropHeightPx).isEqualTo(expectedBandPx + CROP_BOTTOM_MARGIN_PX)
        }
    }

    /** PNG IHDR 의 height 필드(px)를 읽는다 — 시그니처 8B + 길이 4B + `IHDR` 4B + width 4B 뒤 4B. */
    private fun pngHeightPx(file: File): Int {
        val header = ByteArray(24)
        file.inputStream().use { stream ->
            var read = 0
            while (read < header.size) {
                val n = stream.read(header, read, header.size - read)
                check(n > 0) { "PNG 헤더를 다 읽지 못했다: ${file.path}" }
                read += n
            }
        }
        return ByteBuffer.wrap(header, 20, 4).int
    }

    private companion object {
        /** 근거 crop 채취 시 밴드 하단에 둔 여유(px) — 밴드 경계가 crop 안에서 보이도록 한 규약. */
        const val CROP_BOTTOM_MARGIN_PX = 4
    }
}
