package com.starpiece.docunote.presentation.layout

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [screenLengthToPageLocalEmu] 순수 단위 가드. 기대값은 사전 손계산으로 확정한 리터럴이다 —
 * `pixelToEMU` 산식을 다시 세워 기대값을 만드는 것을 금지한다(replica 차단).
 *
 * | 케이스 | 입력 | 기대 |
 * |---|---|---|
 * | 배율 1 | `(29 px, scale 1, dpi 160)` | `165_735` |
 * | 배율 0.5(축소) | `(29 px, scale 0.5, dpi 160)` | `331_470` |
 * | density 무관 | `(58 px, scale 1, dpi 320)` | `165_735` |
 * | 배율 0 이하 | `scale = 0f` | `IllegalArgumentException` |
 *
 * @see screenLengthToPageLocalEmu
 */
class ScreenLengthEmuConversionsTest {

    /**
     * 화면 px 를 배율로 나눠 content px 로 만든 뒤 EMU 화한다(손계산: mdpi 1 px = 5,715 EMU).
     * - `(29 px, scale 1, dpi 160)` → `29 × 5,715 = 165_735`
     * - `(29 px, scale 0.5, dpi 160)` → `58 × 5,715 = 331_470` — 축소 배율에서 EMU 길이가 두 배로
     *   늘어나 화면에서는 같은 29 px 를 유지한다
     * - `(58 px, scale 1, dpi 320)` → xhdpi 에서 29 dp = 58 px, `58 × 2,857.5 = 165_735` — 같은 dp 는
     *   density 와 무관하게 같은 EMU 다
     */
    @Test
    fun `screen length emu scales inversely with zoom and is density invariant`() {
        assertThat(screenLengthToPageLocalEmu(screenPx = 29f, scale = 1f, dpi = 160f))
            .isEqualTo(165_735L)
        assertThat(screenLengthToPageLocalEmu(screenPx = 29f, scale = 0.5f, dpi = 160f))
            .isEqualTo(331_470L)
        assertThat(screenLengthToPageLocalEmu(screenPx = 58f, scale = 1f, dpi = 320f))
            .isEqualTo(165_735L)
    }

    /** 배율 0 이하는 인자 계약 위반. */
    @Test(expected = IllegalArgumentException::class)
    fun `non-positive scale is rejected`() {
        screenLengthToPageLocalEmu(screenPx = 29f, scale = 0f, dpi = 160f)
    }
}
