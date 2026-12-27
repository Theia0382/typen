package com.starpiece.typen.presentation.layout

import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.document.model.FontFamily
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.typography.FontResolver
import com.starpiece.typen.core.typography.PaintPool
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 정준 DPI advance 카나리아 — 실기기에서 `CanonicalDpiAdvanceLiterals`(단위 테스트 소스셋)와
 * 같은 값을 재현하는지 확인한다 (D1=A · D2=C · P13 · P14).
 *
 * # 카나리아다 — 게이트가 아니다
 *
 * 이 값들은 특정 실기기(API 36)의 FreeType/HarfBuzz 관측치다. **다른 기기·다른 API 레벨에서
 * RED 가 나올 수 있다** — 그 자체는 결함이 아니다. 실패 시 처분은 원인을 문서화한 뒤 이 파일의
 * 리터럴을 새 기기값으로 갱신하는 것이지, 구현을 되돌리거나 병합을 막는 것이 아니다(카나리아 —
 * 조기 경보용이며 차단 게이트가 아니다).
 *
 * # 왜 리터럴을 여기 다시 적는가 (androidTest 는 test 소스셋을 공유하지 못한다)
 *
 * `app/src/test`(단위 테스트)와 `app/src/androidTest`(instrumented)는 서로 다른 소스셋이라
 * 클래스를 공유할 수 없다 — `CanonicalDpiAdvanceLiterals` 를 여기서 import 할 수 없으므로,
 * 같은 값을 이 파일 안에 독립된 사본으로 갖는다. 두 사본이 갈리면 `CanonicalDpiAdvanceLiterals`
 * KDoc 의 "기기값" 이 어느 쪽인지 불분명해지므로, 갱신 시 두 파일을 함께 고친다.
 *
 * # 범위 축소 — spike 대비
 *
 * 원 spike(8 플래그 조합 × CSV/PNG 파일 출력 + ink 폭 스캔, 판정 없음)를 이 카나리아로
 * 대체한다 — advance 측정에 무관한 조합(`SUBPIXEL`·`HINTING_OFF` 계열)과 파일 I/O·ink 스캔을
 * 제거하고, 실제로 쓰이는 `DEFAULT`(기본)·`LINEAR`(측정/래스터 풀이 쓰는 플래그) 2등급 ×
 * 3 DPI(72/160/280) × 3 글리프('J'·'1'·'가') 만 리터럴로 단언한다.
 */
@RunWith(AndroidJUnit4::class)
class CanonicalDpiAdvanceCanaryTest {

    private lateinit var fontResolver: FontResolver

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fontResolver = FontResolver(context.assets)
    }

    private enum class Grade { DEFAULT, LINEAR }
    private enum class Glyph(val char: Char) { J('J'), ONE('1'), GA('가') }

    private data class TextWidthsRow(val first9: Float, val tenth: Float, val breakTextCount: Int)

    private fun uniform(value: Float, breakTextCount: Int) = TextWidthsRow(value, value, breakTextCount)

    /** 정준 DPI 72 기준 텍스트 크기(px) = 11pt × dpi/72. */
    private val textSizePx = mapOf(72 to 11.0f, 160 to 24.4444f, 280 to 42.7778f)

    /** `breakText` 대조에 쓰는 200자 반복의 최대 폭(px). */
    private val maxWidthPx = mapOf(72 to 368.5039f, 160 to 818.8976f, 280 to 1433.0709f)

    /** 기기값 원장(API 36) — `CanonicalDpiAdvanceLiterals.DEVICE` 와 동일한 값의 독립 사본. */
    private val device: Map<Triple<Grade, Int, Glyph>, TextWidthsRow> = mapOf(
        Triple(Grade.LINEAR, 72, Glyph.J) to TextWidthsRow(5.3867f, 5.8828f, 68),
        Triple(Grade.LINEAR, 72, Glyph.ONE) to uniform(6.1016f, 60),
        Triple(Grade.LINEAR, 72, Glyph.GA) to uniform(10.1172f, 36),

        Triple(Grade.LINEAR, 160, Glyph.J) to TextWidthsRow(11.9688f, 13.0703f, 68),
        Triple(Grade.LINEAR, 160, Glyph.ONE) to uniform(13.5625f, 60),
        Triple(Grade.LINEAR, 160, Glyph.GA) to uniform(22.4805f, 36),

        Triple(Grade.LINEAR, 280, Glyph.J) to TextWidthsRow(20.9531f, 22.8789f, 68),
        Triple(Grade.LINEAR, 280, Glyph.ONE) to uniform(23.7344f, 60),
        Triple(Grade.LINEAR, 280, Glyph.GA) to uniform(39.3438f, 36),

        Triple(Grade.DEFAULT, 72, Glyph.J) to TextWidthsRow(5.5039f, 6.0000f, 66),
        Triple(Grade.DEFAULT, 72, Glyph.ONE) to uniform(6.0000f, 61),
        Triple(Grade.DEFAULT, 72, Glyph.GA) to uniform(10.0000f, 36),

        Triple(Grade.DEFAULT, 160, Glyph.J) to TextWidthsRow(11.9219f, 13.0000f, 68),
        Triple(Grade.DEFAULT, 160, Glyph.ONE) to uniform(13.0000f, 62),
        Triple(Grade.DEFAULT, 160, Glyph.GA) to uniform(22.0000f, 37),

        Triple(Grade.DEFAULT, 280, Glyph.J) to TextWidthsRow(20.1094f, 22.0000f, 71),
        Triple(Grade.DEFAULT, 280, Glyph.ONE) to uniform(23.0000f, 62),
        Triple(Grade.DEFAULT, 280, Glyph.GA) to uniform(39.0000f, 36)
    )

    /** measureText("1")@LINEAR·72 의 올림값(P13 근거 — getRunAdvance 는 6.1016, 비올림). */
    private val measureTextOneLinear72Ceil = 7.0f

    private val tolerance = 1f / 256f

    private fun buildPaint(grade: Grade, sizePx: Float): Paint {
        val typeface = fontResolver.resolve(FontFamily.SANS_SERIF, bold = false)
        return Paint().apply {
            isAntiAlias = true
            this.typeface = typeface
            textSize = sizePx
            isLinearText = grade == Grade.LINEAR
            isSubpixelText = false
            hinting = Paint.HINTING_ON
        }
    }

    private fun measureRow(paint: Paint, glyph: Glyph, maxWidth: Float): TextWidthsRow {
        val repeated10 = glyph.char.toString().repeat(10)
        val widths = FloatArray(10)
        paint.getTextWidths(repeated10, widths)

        val repeated200 = glyph.char.toString().repeat(200)
        val breakCount = paint.breakText(repeated200, 0, repeated200.length, true, maxWidth, null)

        return TextWidthsRow(first9 = widths[0], tenth = widths[9], breakTextCount = breakCount)
    }

    private fun assertRow(label: String, actual: TextWidthsRow, expected: TextWidthsRow) {
        assertWithMessage("$label widths[0] — 실측 ${actual.first9} vs 기기값 ${expected.first9}")
            .that(actual.first9.toDouble()).isWithin(tolerance.toDouble()).of(expected.first9.toDouble())
        assertWithMessage("$label widths[9] — 실측 ${actual.tenth} vs 기기값 ${expected.tenth}")
            .that(actual.tenth.toDouble()).isWithin(tolerance.toDouble()).of(expected.tenth.toDouble())
        assertWithMessage("$label breakText — 실측 ${actual.breakTextCount} vs 기기값 ${expected.breakTextCount}")
            .that(actual.breakTextCount).isEqualTo(expected.breakTextCount)
    }

    /** 2등급 × 3 DPI × 3 글리프 = 18 행 전체를 기기값 원장과 대조한다. */
    @Test
    fun canonicalDpiAdvance_matchesDeviceLedgerAcrossGradesAndDpi() {
        for (grade in Grade.entries) {
            for (dpi in listOf(72, 160, 280)) {
                val paint = buildPaint(grade, textSizePx.getValue(dpi))
                for (glyph in Glyph.entries) {
                    val expected = device.getValue(Triple(grade, dpi, glyph))
                    assertRow("${glyph.char} $grade@$dpi", measureRow(paint, glyph, maxWidthPx.getValue(dpi)), expected)
                }
            }
        }
    }

    /**
     * 풀 leg — [PaintPool.measurement] 는 항상 `LINEAR@72`, [PaintPool.raster] 는 매체 DPI 로
     * SUBPIXEL 을 더 켜지만 advance 측정에는 무영향임을 기기값과의 일치로 확인한다(P16).
     */
    @Test
    fun poolLeg_measurementAndRasterPoolsMatchDeviceLedger() {
        val measurementRow = measureRow(
            PaintPool.measurement(fontResolver).acquirePaint(TextFormat()),
            Glyph.J,
            maxWidthPx.getValue(72)
        )
        assertRow("measurement pool J", measurementRow, device.getValue(Triple(Grade.LINEAR, 72, Glyph.J)))

        val rasterRow = measureRow(
            PaintPool.raster(280f, fontResolver).acquirePaint(TextFormat()),
            Glyph.J,
            maxWidthPx.getValue(280)
        )
        assertRow("raster pool J", rasterRow, device.getValue(Triple(Grade.LINEAR, 280, Glyph.J)))
    }

    /**
     * P13 근거 — `measureText` 의 Java 층 추가 올림과 `getRunAdvance` 의 비올림 차이를
     * `'1'@LINEAR·72` 에서 직접 관측한다.
     */
    @Test
    fun measureTextCeilsWhileGetRunAdvanceDoesNot_atLinearCanonical72dpi() {
        val paint = buildPaint(Grade.LINEAR, textSizePx.getValue(72))
        val text = "1"

        val measured = paint.measureText(text)
        val runAdvance = paint.getRunAdvance(text, 0, text.length, 0, text.length, false, text.length)

        assertWithMessage("measureText 올림값 불일치")
            .that(measured.toDouble()).isWithin(tolerance.toDouble()).of(measureTextOneLinear72Ceil.toDouble())
        assertWithMessage("getRunAdvance 비올림값 불일치")
            .that(runAdvance.toDouble())
            .isWithin(tolerance.toDouble())
            .of(device.getValue(Triple(Grade.LINEAR, 72, Glyph.ONE)).first9.toDouble())
    }
}
