package com.starpiece.docunote.presentation.layout

import android.content.Context
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.presentation.layout.CanonicalDpiAdvanceLiterals.Grade
import com.starpiece.docunote.presentation.layout.CanonicalDpiAdvanceLiterals.Glyph
import com.starpiece.docunote.presentation.layout.CanonicalDpiAdvanceLiterals.Key
import com.starpiece.docunote.presentation.layout.CanonicalDpiAdvanceLiterals.TOLERANCE
import com.starpiece.docunote.presentation.layout.CanonicalDpiAdvanceLiterals.TextWidthsRow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [CanonicalDpiAdvanceLiterals] 원장을 NATIVE(Robolectric) 호스트에서 재현하는 쌍둥이 가드
 * (G6 — P14 · R-8/R-9).
 *
 * `LINEAR@72`(텍스트 크기 정확히 11.0px)는 FreeType 26.6 고정소수점 표현이 오차 없이
 * 맞아떨어지는 유일한 조합이라 순수 정수 산술이 되고, FreeType/HarfBuzz 세대와 무관하게
 * 항상 원장과 일치해야 한다(R3) — 이 행만 엄격 대조한다. 그 외 행(다른 DPI·`DEFAULT` 등급)은
 * hinting·서브픽셀 그리드 스냅이 관여해 호스트 세대마다 갈릴 수 있으므로,
 * [CanonicalDpiAdvanceLiterals.hostObserved] 에 등록된 값이 있으면 그 값과, 없으면 원장값과
 * 대조한다 — 불일치가 나오면 이 파일을 고치는 대신 `hostObserved` 에 관측값을 추가한다.
 *
 * NATIVE 호스트 관측: `DEFAULT@160` 의 'J' widths[0] 한 값만 원장과 갈린다 —
 * [CanonicalDpiAdvanceLiterals.hostObserved] 에 그 관측값이 있고, 나머지 17행(51값)과 그 행의
 * 나머지 2값은 전부 [CanonicalDpiAdvanceLiterals.DEVICE] 와 일치한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanonicalDpiAdvanceNativeTwinTest : BaseTest() {

    private fun fontResolver(): FontResolver =
        FontResolver(ApplicationProvider.getApplicationContext<Context>().assets)

    private fun buildPaint(grade: Grade, textSizePx: Float, resolver: FontResolver): Paint {
        val typeface = resolver.resolve(FontFamily.SANS_SERIF, bold = false)
        return Paint().apply {
            isAntiAlias = true
            this.typeface = typeface
            textSize = textSizePx
            isLinearText = grade == Grade.LINEAR
            isSubpixelText = false
            hinting = Paint.HINTING_ON
        }
    }

    private fun measureRow(paint: Paint, glyph: Glyph, maxWidthPx: Float): TextWidthsRow {
        val repeated10 = glyph.char.toString().repeat(10)
        val widths = FloatArray(10)
        paint.getTextWidths(repeated10, widths)

        val repeated200 = glyph.char.toString().repeat(200)
        val breakCount = paint.breakText(repeated200, 0, repeated200.length, true, maxWidthPx, null)

        return TextWidthsRow(first9 = widths[0], tenth = widths[9], breakTextCount = breakCount)
    }

    private fun assertRow(label: String, actual: TextWidthsRow, expected: TextWidthsRow) {
        assertWithMessage("$label widths[0] 불일치 — 실측 ${actual.first9} vs 기대 ${expected.first9}")
            .that(actual.first9.toDouble()).isWithin(TOLERANCE.toDouble()).of(expected.first9.toDouble())
        assertWithMessage("$label widths[9] 불일치 — 실측 ${actual.tenth} vs 기대 ${expected.tenth}")
            .that(actual.tenth.toDouble()).isWithin(TOLERANCE.toDouble()).of(expected.tenth.toDouble())
        assertWithMessage("$label breakText 글자 수 불일치 — 실측 ${actual.breakTextCount} vs 기대 ${expected.breakTextCount}")
            .that(actual.breakTextCount).isEqualTo(expected.breakTextCount)
    }

    /**
     * `LINEAR@72` 행 — 텍스트 크기가 정확히 11.0px 라 FreeType 26.6 고정소수점 표현에 오차가
     * 없고, 결과가 순수 정수 산술이 된다(R3). 이 조합만은 어떤 FreeType/HarfBuzz 세대에서도
     * 원장과 정확히 일치해야 하므로 `hostObserved` 우회 없이 [CanonicalDpiAdvanceLiterals.DEVICE]
     * 와 직접 대조한다.
     */
    @Test
    fun `LINEAR at canonical 72dpi matches the device ledger exactly`() {
        val resolver = fontResolver()
        val textSizePx = CanonicalDpiAdvanceLiterals.TEXT_SIZE_PX.getValue(72)
        val maxWidthPx = CanonicalDpiAdvanceLiterals.MAX_WIDTH_PX.getValue(72)
        val paint = buildPaint(Grade.LINEAR, textSizePx, resolver)

        for (glyph in Glyph.entries) {
            val expected = CanonicalDpiAdvanceLiterals.DEVICE.getValue(Key(Grade.LINEAR, 72, glyph))
            assertRow("${glyph.char} LINEAR@72", measureRow(paint, glyph, maxWidthPx), expected)
        }
    }

    /**
     * 나머지 5행(`LINEAR@160/280`, `DEFAULT@72/160/280`) — hinting·서브픽셀 그리드 스냅이
     * 관여해 FreeType 세대 무관을 보장하지 않는다(R3). `hostObserved` 에 등록된 값이 있으면
     * 그 값을, 없으면 원장값을 기대치로 쓴다.
     */
    @Test
    fun `other grade-dpi rows match the device ledger or a recorded host observation`() {
        val resolver = fontResolver()

        for (grade in Grade.entries) {
            for (dpi in listOf(72, 160, 280)) {
                if (grade == Grade.LINEAR && dpi == 72) continue // 엄격 대조는 위 테스트 소관
                val textSizePx = CanonicalDpiAdvanceLiterals.TEXT_SIZE_PX.getValue(dpi)
                val maxWidthPx = CanonicalDpiAdvanceLiterals.MAX_WIDTH_PX.getValue(dpi)
                val paint = buildPaint(grade, textSizePx, resolver)

                for (glyph in Glyph.entries) {
                    val key = Key(grade, dpi, glyph)
                    val expected = CanonicalDpiAdvanceLiterals.hostObserved[key]
                        ?: CanonicalDpiAdvanceLiterals.DEVICE.getValue(key)
                    assertRow("${glyph.char} $grade@$dpi", measureRow(paint, glyph, maxWidthPx), expected)
                }
            }
        }
    }

    /**
     * 풀 leg — [PaintPool.measurement] 와 [PaintPool.raster] 가 역할이 정한 플래그로 실제
     * advance 를 낸다는 것을 원장과 대조해 플래그→advance 결선을 봉인한다(P16). 측정 풀은
     * 항상 정준 72 이므로 `LINEAR@72` 행과 엄격 대조하고, 래스터 풀(280f)은 SUBPIXEL 이 추가로
     * 켜져 있지만 advance 측정에는 영향이 없다는 것을 `LINEAR@280` 행과의 일치로 확인한다.
     */
    @Test
    fun `pool leg wires role flags to advance for measurement and raster pools`() {
        val resolver = fontResolver()

        val measurementRow = measureRow(
            PaintPool.measurement(resolver).acquirePaint(TextFormat()),
            Glyph.J,
            CanonicalDpiAdvanceLiterals.MAX_WIDTH_PX.getValue(72)
        )
        assertRow(
            "measurement pool J",
            measurementRow,
            CanonicalDpiAdvanceLiterals.DEVICE.getValue(Key(Grade.LINEAR, 72, Glyph.J))
        )

        val rasterRow = measureRow(
            PaintPool.raster(280f, resolver).acquirePaint(TextFormat()),
            Glyph.J,
            CanonicalDpiAdvanceLiterals.MAX_WIDTH_PX.getValue(280)
        )
        val rasterExpected = CanonicalDpiAdvanceLiterals.hostObserved[Key(Grade.LINEAR, 280, Glyph.J)]
            ?: CanonicalDpiAdvanceLiterals.DEVICE.getValue(Key(Grade.LINEAR, 280, Glyph.J))
        assertRow("raster pool J", rasterRow, rasterExpected)
    }

    /**
     * `fontMetrics` ascent/descent 는 텍스트 크기(T)의 상수 배수다(원장 공통값) — 3 DPI 전부
     * 엄격 대조한다(폰트 테이블 스케일일 뿐 hinting 이 관여하지 않는다).
     */
    @Test
    fun `fontMetrics ascent and descent are constant multiples of text size across dpi`() {
        val resolver = fontResolver()

        for (dpi in listOf(72, 160, 280)) {
            val textSizePx = CanonicalDpiAdvanceLiterals.TEXT_SIZE_PX.getValue(dpi)
            val paint = buildPaint(Grade.LINEAR, textSizePx, resolver)
            val metrics = paint.fontMetrics

            assertWithMessage("ascent@$dpi 불일치")
                .that(metrics.ascent.toDouble())
                .isWithin(TOLERANCE.toDouble())
                .of((CanonicalDpiAdvanceLiterals.ASCENT_PER_T * textSizePx).toDouble())
            assertWithMessage("descent@$dpi 불일치")
                .that(metrics.descent.toDouble())
                .isWithin(TOLERANCE.toDouble())
                .of((CanonicalDpiAdvanceLiterals.DESCENT_PER_T * textSizePx).toDouble())
        }
    }

    /**
     * P13 근거 봉인 — `measureText`(Java 층 `Math.ceil` 이 추가로 올림)와 `getRunAdvance`
     * (비올림, [AndroidTextMeasurement.measureTextWidth] 가 실제로 쓰는 경로)의 차이를
     * `'1'@LINEAR·72` 에서 직접 관측한다.
     */
    @Test
    fun `measureText ceils while getRunAdvance does not, at LINEAR canonical 72dpi`() {
        val resolver = fontResolver()
        val textSizePx = CanonicalDpiAdvanceLiterals.TEXT_SIZE_PX.getValue(72)
        val paint = buildPaint(Grade.LINEAR, textSizePx, resolver)
        val text = "1"

        val measured = paint.measureText(text)
        val runAdvance = paint.getRunAdvance(text, 0, text.length, 0, text.length, false, text.length)

        assertWithMessage("measureText 올림값 불일치")
            .that(measured.toDouble())
            .isWithin(TOLERANCE.toDouble())
            .of(CanonicalDpiAdvanceLiterals.MEASURE_TEXT_ONE_LINEAR_72_CEIL.toDouble())
        assertWithMessage("getRunAdvance 비올림값 불일치")
            .that(runAdvance.toDouble())
            .isWithin(TOLERANCE.toDouble())
            .of(CanonicalDpiAdvanceLiterals.DEVICE.getValue(Key(Grade.LINEAR, 72, Glyph.ONE)).first9.toDouble())
    }
}
