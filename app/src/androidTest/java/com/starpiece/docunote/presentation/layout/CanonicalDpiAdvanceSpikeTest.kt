package com.starpiece.docunote.presentation.layout

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.FontFamily
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * DOCUNOTE-270 Planning 전 spike — 기본 Paint 플래그에서 글리프 advance 가 정수 px 로
 * 반올림되는지, `LINEAR_TEXT_FLAG` / `SUBPIXEL_TEXT_FLAG` / `HINTING_OFF` 각 레버가
 * `measureText` / `breakText` / `getTextWidths` / `fontMetrics` 에 미치는 효과를 실기기에서
 * 채록한다 (Investigation §8 R-1 (a)(b)(c), R-2 시각 프록시).
 *
 * 본 테스트는 판정을 내리지 않는다 — logcat 태그 "DpiSpike" 로 CSV 1행/조합 + ink 폭 요약을
 * 출력하고, 같은 내용을 앱 외부 파일 디렉토리에 CSV/PNG 로 저장한다. 해석은 별도 조사에서
 * 수행한다.
 */
@RunWith(AndroidJUnit4::class)
class CanonicalDpiAdvanceSpikeTest {

    private lateinit var fontResolver: FontResolver
    private lateinit var externalDir: File

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fontResolver = FontResolver(context.assets)
        externalDir = context.getExternalFilesDir(null)
            ?: error("externalFilesDir 없음 — spike 채록 파일을 저장할 수 없다")
    }

    private data class FlagCombo(
        val name: String,
        val linear: Boolean,
        val subpixel: Boolean,
        val hintingOff: Boolean
    )

    private data class TextSizeSpec(
        val label: String,
        val refDpi: Float,
        val px: Float,
        val maxWidthPx: Float
    )

    private data class StringSpec(val label: String, val char: Char)

    private val flagCombos = listOf(
        FlagCombo("DEFAULT", linear = false, subpixel = false, hintingOff = false),
        FlagCombo("LINEAR", linear = true, subpixel = false, hintingOff = false),
        FlagCombo("SUBPIXEL", linear = false, subpixel = true, hintingOff = false),
        FlagCombo("LINEAR_SUBPIXEL", linear = true, subpixel = true, hintingOff = false),
        FlagCombo("HINTING_OFF", linear = false, subpixel = false, hintingOff = true),
        FlagCombo("HINTING_OFF_LINEAR", linear = true, subpixel = false, hintingOff = true),
        FlagCombo("HINTING_OFF_SUBPIXEL", linear = false, subpixel = true, hintingOff = true),
        FlagCombo("HINTING_OFF_LINEAR_SUBPIXEL", linear = true, subpixel = true, hintingOff = true)
    )

    private val textSizes = listOf(
        TextSizeSpec("11pt@72dpi", 72f, 11.0f, 368.5039f),
        TextSizeSpec("11pt@160dpi", 160f, 24.4444f, 818.8976f),
        TextSizeSpec("11pt@280dpi", 280f, 42.7778f, 1433.0709f)
    )

    private val strings = listOf(
        StringSpec("J", 'J'),
        StringSpec("1", '1'),
        StringSpec("가", '가')
    )

    /** PaintPool.paintPool 생성 시 설정과 동일 — isAntiAlias=true 만 공통 base. */
    private fun buildPaint(combo: FlagCombo, spec: TextSizeSpec): Paint {
        val typeface = fontResolver.resolve(FontFamily.SANS_SERIF, bold = false)
        return Paint().apply {
            isAntiAlias = true
            this.typeface = typeface
            textSize = spec.px
            color = Color.BLACK
            isUnderlineText = false
            isStrikeThruText = false
            textSkewX = 0f
            isLinearText = combo.linear
            isSubpixelText = combo.subpixel
            hinting = if (combo.hintingOff) Paint.HINTING_OFF else Paint.HINTING_ON
        }
    }

    private fun fmt(value: Float): String = String.format(Locale.US, "%.4f", value)

    @Test
    fun dpiSpike_recordsAdvanceQuantizationMatrix() {
        val csvRows = mutableListOf<String>()
        val header = listOf(
            "flagCombo", "linear", "subpixel", "hintingOff",
            "textSizeLabel", "refDpi", "textSizePx", "charLabel", "maxWidthPx",
            "advanceSingle", "advanceAvg200", "textWidths10", "breakTextCount",
            "ascent", "descent", "top", "bottom", "leading",
            "isLinearTextEcho", "isSubpixelTextEcho", "hintingEcho"
        ).joinToString(",")
        csvRows += header
        Log.i(TAG, header)

        for (combo in flagCombos) {
            for (spec in textSizes) {
                for (str in strings) {
                    val paint = buildPaint(combo, spec)

                    // (a) 단일 글리프 advance
                    val single = str.char.toString()
                    val advanceSingle = paint.measureText(single)

                    // (b) 반복 200자 평균 advance
                    val repeated200 = single.repeat(200)
                    val advanceAvg200 = paint.measureText(repeated200) / 200f

                    // (c) getTextWidths 반복 10자
                    val repeated10 = single.repeat(10)
                    val widths10 = FloatArray(10)
                    paint.getTextWidths(repeated10, widths10)
                    val widths10Str = widths10.joinToString("|") { fmt(it) }

                    // (d) breakText — AndroidTextMeasurement.breakText 와 동일 시그니처
                    val breakCount = paint.breakText(
                        repeated200, 0, repeated200.length, true, spec.maxWidthPx, null
                    )

                    // (e) fontMetrics
                    val fm = paint.fontMetrics

                    // (f) 플래그 echo
                    val hintingEcho = if (paint.hinting == Paint.HINTING_OFF) "OFF" else "ON"

                    val row = listOf(
                        combo.name, combo.linear, combo.subpixel, combo.hintingOff,
                        spec.label, spec.refDpi, spec.px, str.label, spec.maxWidthPx,
                        fmt(advanceSingle), fmt(advanceAvg200), widths10Str, breakCount,
                        fmt(fm.ascent), fmt(fm.descent), fmt(fm.top), fmt(fm.bottom), fmt(fm.leading),
                        paint.isLinearText, paint.isSubpixelText, hintingEcho
                    ).joinToString(",")

                    csvRows += row
                    Log.i(TAG, row)
                }
            }
        }

        assertThat(csvRows.size).isEqualTo(1 + flagCombos.size * textSizes.size * strings.size)

        val csvFile = File(externalDir, "dpi_spike.csv")
        FileOutputStream(csvFile).use { out ->
            csvRows.forEach { out.write((it + "\n").toByteArray()) }
        }
        Log.i(TAG, "CSV_FILE_WRITTEN,${csvFile.absolutePath},rows=${csvRows.size}")

        // --- R-2 시각 프록시: ink 폭 실측 (42.7778px, DEFAULT vs LINEAR_SUBPIXEL, J×10 / 가×10) ---
        val inkCombos = listOf(flagCombos[0], flagCombos[3]) // DEFAULT, LINEAR_SUBPIXEL
        val inkStrings = listOf("JJJJJJJJJJ" to "J", "가가가가가가가가가가" to "가")
        val inkSummaries = mutableListOf<String>()
        val inkFiles = mutableListOf<String>()

        for (combo in inkCombos) {
            val spec = textSizes[2] // 42.7778px (280dpi 대응)
            for ((text, label) in inkStrings) {
                val paint = buildPaint(combo, spec)
                val width = 1000
                val height = 150
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawText(text, 20f, 100f, paint)

                var minX = -1
                var maxX = -1
                for (x in 0 until width) {
                    for (y in 0 until height) {
                        if (Color.alpha(bitmap.getPixel(x, y)) > 0) {
                            if (minX == -1) minX = x
                            maxX = x
                        }
                    }
                }
                val inkWidth = if (minX >= 0) (maxX - minX + 1) else -1

                val fileName = "dpi_spike_ink_${combo.name}_$label.png"
                val pngFile = File(externalDir, fileName)
                FileOutputStream(pngFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                inkFiles += pngFile.absolutePath

                val summary = "INK,${combo.name},$label,minX=$minX,maxX=$maxX,inkWidthPx=$inkWidth,file=$fileName"
                inkSummaries += summary
                Log.i(TAG, summary)
            }
        }

        assertThat(inkFiles.size).isEqualTo(4)
    }

    companion object {
        private const val TAG = "DpiSpike"
    }
}
