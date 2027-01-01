package com.starpiece.typen.typography.adapter.android

import android.graphics.Typeface
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.document.layout.domain.engine.LineBreaker

/**
 * [AndroidTextMeasurement] 가 [PaintPoolRole.MEASUREMENT] 풀만 받고, 그 풀의 정준 DPI 로만
 * 측정하는지를 봉인하는 가드 (D1=A · P1 · P13).
 *
 * # 왜 LEGACY 로 정준 DPI 를 관측할 수 있는가
 *
 * Robolectric LEGACY 의 `ShadowPaint.nGetRunAdvance = end − start` (글자당 1px, REALISTIC
 * 기본) 는 보통 환경 함정이지만, 이 결정론(글자당 정확히 1px)을 거꾸로 이용하면 EMU 변환에
 * 쓰인 DPI 를 리터럴로 직접 관측할 수 있다 — "abcde"(5글자) 는 항상 5px 이므로, 반환 EMU 가
 * 63,500(= 5 × 12,700, 정준 72f 의 emuPerPixel) 이면 그 값이 정준 DPI 에서 나왔다는 뜻이다.
 */
@RunWith(RobolectricTestRunner::class)
class AndroidTextMeasurementCanonicalDpiTest : BaseTest() {

    private fun fontResolver(): FontResolver = mockk<FontResolver>(relaxed = true).apply {
        every { resolve(any(), bold = false) } returns Typeface.DEFAULT
        every { resolve(any(), bold = true) } returns Typeface.DEFAULT_BOLD
    }

    /**
     * [AndroidTextMeasurement] 의 [AndroidTextMeasurement.init] 은 [PaintPoolRole.RASTER]
     * 풀을 거부한다 — 측정은 항상 정준 DPI 풀에서만 이뤄져야 한다.
     */
    @Test(expected = IllegalArgumentException::class)
    fun `AndroidTextMeasurement rejects a raster pool`() {
        AndroidTextMeasurement(PaintPool.raster(160f, fontResolver()))
    }

    @Test
    fun `AndroidTextMeasurement measures at the canonical dpi regardless of media`() {
        val measurement = AndroidTextMeasurement(PaintPool.measurement(fontResolver()))

        val widthEmu = measurement.measureTextWidth(TextFormat(), "abcde")

        assertWithMessage(
            "정준 DPI(72f) 측정 — LEGACY 5글자 × 12,700 EMU/글자(=914,400/72) 여야 한다"
        ).that(widthEmu.value).isEqualTo(63_500L)
    }

    /**
     * 같은 조립에서 `getTextHeight` 는 0 — LEGACY `fontMetrics` 가 0 을 반환하므로
     * [LineBreaker] 의 fallback 경로가 이 변경으로 깨지지 않았음을 확인한다
     * (인접 안전 대조 leg).
     */
    @Test
    fun `getTextHeight stays zero in LEGACY, LineBreaker fallback path unaffected`() {
        val measurement = AndroidTextMeasurement(PaintPool.measurement(fontResolver()))

        assertThat(measurement.getTextHeight(TextFormat()).value).isEqualTo(0L)
    }
}
