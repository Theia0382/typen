package com.starpiece.typen.presentation.formula

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Constraints
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaRequest
import com.starpiece.typen.core.document.formula.FormulaTypesetResult
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.formula.FormulaFontAssets
import com.starpiece.typen.core.formula.TypstFormulaTypesetter
import com.starpiece.typen.core.formula.rendering.FormulaGlyphFonts
import com.starpiece.typen.core.formula.rendering.FormulaRendererImpl
import com.starpiece.typen.core.layout.GraphicsLayerSpec
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.compose.screens.applyContentTransform
import com.starpiece.typen.presentation.export.PdfFormat
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import com.starpiece.typen.core.layout.ScreenDensity
import com.starpiece.typen.core.formula.engine.FormulaRecordDecoder
import com.starpiece.typen.core.formula.engine.TypstNativeBinding

/**
 * 수식 엔진 · 수식 렌더러의 실기기 계측 하니스 — 판정할 파일과 시간을 남긴다.
 *
 * 산출은 앱 외부 파일 디렉터리 `Android/data/com.starpiece.typen/files/formula-harness/` 에 쓴다 — `adb pull` 로 가져가
 * 판정한다(선명도 · PDF 기록 종류 · 화면과 PDF 의 같은 그림). 시간 판정은 단언으로도 둔다.
 *
 * - `t1_typesetTiming_appPath` — 앱 경로(자산 폰트 · 라이브러리 적재 · JNI · 레코드 해독)의 첫 호출 시간과 서로 다른 수식 400 개의
 *   p50 · p95 · p99 → `timing.txt` · 로그 태그 `FormulaHarness`. 라이브러리 적재가 첫 호출에 들도록 이 클래스에서 가장 먼저 돈다.
 * - `t2_renderCapture_layerScales` — 편집 화면과 같은 경로(Compose Canvas 의 `nativeCanvas`, 편집 화면과 같은 dpi 산출, 명시 변환
 *   layer 의 배율)로 수식 묶음을 그려 배율 1 · 2 · 4 마다 노드를 캡처 → `capture-x1.png` · `x2` · `x4`. 배율은 다시 그리지 않고
 *   layer 에 건다 — 편집 화면 확대와 같다. 배율마다 노드 안에 들어가는 수식만 그린다.
 * - `t3_pdfRecord` — 같은 묶음 · 같은 배치(EMU)를 PDF 한 쪽에 PDF 매체 dpi 로 그려 `formula.pdf`.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FormulaDeviceHarnessTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val outDir: File = File(context.getExternalFilesDir(null), "formula-harness").apply { mkdirs() }
    private val renderer = FormulaRendererImpl(FormulaGlyphFonts(context.assets))

    /** 수식 묶음 — 분수 · 근호 · 적분 · 행렬 괄호 · 첨자 · 한글 · 소스 지정 색 · 블록 합 · 도형 함수 선 · 긴 식. */
    private val samples = listOf(
        "frac(a + b, c - d)" to FormulaDisplay.INLINE,
        "sqrt(x^2 + y^2)" to FormulaDisplay.INLINE,
        "integral_0^1 f(x) dif x" to FormulaDisplay.INLINE,
        "mat(1, 2; 3, 4)" to FormulaDisplay.INLINE,
        "x_1^2 + e^(i pi)" to FormulaDisplay.INLINE,
        "\"한글\" + x" to FormulaDisplay.INLINE,
        "#text(fill: red)[\$x\$] + y" to FormulaDisplay.INLINE,
        "sum_(i=1)^n i^2" to FormulaDisplay.BLOCK,
        "a #line(length: 1.5em) b" to FormulaDisplay.INLINE,
        "(a + b)^2 = a^2 + 2 a b + b^2" to FormulaDisplay.INLINE,
    )

    /** 글자 크기 — 11pt(반 포인트 22). */
    private val halfPoints = 22

    private val runColor = Color.BLACK

    /** 왼쪽 여백 · 수식 사이 간격(EMU) — 매체와 무관한 배치. */
    private val marginEmu = CoordinateSystem.EMU_PER_INCH.toLong() / 4
    private val gapEmu = CoordinateSystem.EMU_PER_INCH.toLong() / 8

    private fun typesetter() = TypstFormulaTypesetter(FormulaFontAssets(context.assets), AndroidLogger, timeoutMillis = TypstFormulaTypesetter.DEFAULT_TIMEOUT_MILLIS, engine = TypstNativeBinding(), decoder = FormulaRecordDecoder())

    private fun layouts(): List<FormulaLayout> {
        val t = typesetter()
        return samples.map { (source, display) ->
            val result = t.typeset(FormulaRequest(source, display, halfPoints))
            assertThat(result).isInstanceOf(FormulaTypesetResult.Success::class.java)
            (result as FormulaTypesetResult.Success).layout
        }
    }

    /** 수식마다 (원점 x, baseline y) EMU — 위에서 아래로 쌓는다. */
    private fun placements(layouts: List<FormulaLayout>): List<Pair<Long, Long>> {
        var top = marginEmu
        return layouts.map { l ->
            val baseline = top + l.ascent
            top = baseline + l.descent + gapEmu
            marginEmu to baseline
        }
    }

    @Test
    fun t1_typesetTiming_appPath() {
        val t = typesetter()
        val started = System.nanoTime()
        val first = t.typeset(FormulaRequest("x^2 + y^2 = z^2", FormulaDisplay.INLINE, halfPoints))
        val firstMs = (System.nanoTime() - started) / 1e6
        assertThat(first).isInstanceOf(FormulaTypesetResult.Success::class.java)

        val bases = listOf("x^%d + y_%d", "frac(a_%d, b + %d)", "sum_(i=%d)^n i^%d", "sqrt(x + %d) / %d", "mat(%d, 2; 3, %d)")
        val millis = (0 until 400).map { i ->
            val source = bases[i % bases.size].format(i * 7 + 3, i)
            val display = if (i % 5 == 0) FormulaDisplay.BLOCK else FormulaDisplay.INLINE
            val s = System.nanoTime()
            val r = t.typeset(FormulaRequest(source, display, halfPoints))
            val ms = (System.nanoTime() - s) / 1e6
            assertThat(r).isInstanceOf(FormulaTypesetResult.Success::class.java)
            ms
        }.sorted()
        fun pct(q: Double) = millis[((millis.size - 1) * q).toInt()]
        val report = "first_call_ms=%.3f\np50_ms=%.3f\np95_ms=%.3f\np99_ms=%.3f\nmax_ms=%.3f\nn=%d\n"
            .format(firstMs, pct(0.50), pct(0.95), pct(0.99), millis.last(), millis.size)
        File(outDir, "timing.txt").writeText(report)
        Log.i(TAG, report.replace('\n', ' '))

        assertThat(firstMs).isAtMost(500.0)
        assertThat(pct(0.95)).isAtMost(20.0)
    }

    @Test
    fun t2_renderCapture_layerScales() {
        val layouts = layouts()
        val places = placements(layouts)
        var scale by mutableFloatStateOf(1f)
        val boxPx = 1200

        compose.setContent {
            val density = LocalDensity.current
            val dpi = remember(density) { ScreenDensity(density.density).dpi }
            val media = remember(dpi) { RenderMediaContext(RenderTarget.Screen, dpi, MemoryBodyStore()) }
            val layer = rememberGraphicsLayer()
            val boxDp = with(density) { boxPx.toDp() }
            Box(Modifier.size(boxDp).background(androidx.compose.ui.graphics.Color.White).testTag(NODE)) {
                Box(
                    Modifier.layout { measurable, _ ->
                        val placeable = measurable.measure(Constraints.fixed(boxPx, boxPx))
                        layout(placeable.width, placeable.height) {
                            layer.applyContentTransform(
                                GraphicsLayerSpec(scale, 0f, 0f, boxPx.toFloat(), boxPx.toFloat(), 0f, 0f, 0f, 0f)
                            )
                            placeable.placeWithLayer(0, 0, layer)
                        }
                    }
                ) {
                    Canvas(Modifier.size(boxDp)) {
                        drawIntoCanvas { canvas ->
                            layouts.forEachIndexed { i, l ->
                                val (x, baseline) = places[i]
                                val bottomPx = CoordinateSystem.emuToPixel(baseline + l.descent, dpi) * scale
                                val rightPx = CoordinateSystem.emuToPixel(x + l.advance, dpi) * scale
                                if (bottomPx <= boxPx && rightPx <= boxPx) {
                                    renderer.render(
                                        canvas.nativeCanvas, l,
                                        CoordinateSystem.emuToPixel(x, dpi), CoordinateSystem.emuToPixel(baseline, dpi),
                                        runColor, media,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        for (s in listOf(1f, 2f, 4f)) {
            scale = s
            compose.waitForIdle()
            val bitmap = compose.onNodeWithTag(NODE).captureToImage().asAndroidBitmap()
            val file = File(outDir, "capture-x${s.toInt()}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Log.i(TAG, "captured ${file.name} ${bitmap.width}x${bitmap.height}")
            assertThat(file.length()).isGreaterThan(0L)
        }
    }

    @Test
    fun t3_pdfRecord() {
        val layouts = layouts()
        val places = placements(layouts)
        val dpi = PdfFormat.RASTER_DPI
        val media = RenderMediaContext(RenderTarget.Pdf, dpi, MemoryBodyStore())
        val document = PdfDocument()
        // A4 — 595 × 842 pt (PDF 매체 dpi 72 에서 1pt = 1px)
        val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        layouts.forEachIndexed { i, l ->
            val (x, baseline) = places[i]
            renderer.render(
                page.canvas, l, CoordinateSystem.emuToPixel(x, dpi), CoordinateSystem.emuToPixel(baseline, dpi), runColor, media,
            )
        }
        document.finishPage(page)
        val file = File(outDir, "formula.pdf")
        file.outputStream().use { document.writeTo(it) }
        document.close()
        Log.i(TAG, "wrote ${file.absolutePath} ${file.length()} bytes")
        assertThat(file.length()).isGreaterThan(0L)
    }

    private companion object {
        const val TAG = "FormulaHarness"
        const val NODE = "formula-harness"
    }
}
