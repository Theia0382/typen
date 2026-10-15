package com.starpiece.docunote.presentation.rendering

import android.content.Context
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.fixtures.CanonicalDpiStackFixtures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * 측정 스택이 산출한 line 폭(EMU)과 래스터 풀의 실제 glyph advance 사이 드리프트 δ 를
 * 봉인하는 가드 (D3=A · G3).
 *
 * # 왜 세그먼트 단위 `drawText` 를 유지하면서 δ 를 봉인하는가
 *
 * [com.starpiece.docunote.presentation.rendering.TextRendererImpl] 의 프레임 경로는 세그먼트
 * 단위 `drawText` 를 그대로 유지한다(D3=A) — 캔버스 scale 트릭이나 glyph 단위 재배치는 채택하지
 * 않는다. 대신 측정↔래스터 사이 남는 잔차를 리터럴 상한으로 봉인해, 그 잔차가 결정론을 깨는
 * 수준(수십 px)이 아니라 서브픽셀 수준임을 증명한다.
 *
 * # leg① — 렌더 δ
 *
 * 측정 스택([CanonicalDpiStackFixtures.measurementStack])으로 얻은 [line.width][com.starpiece.docunote.domain.layout.model.LineInfo.width]
 * (EMU) 를 래스터 DPI 로 환산한 px 와, 래스터 풀([CanonicalDpiStackFixtures.rasterPool])의
 * `getRunAdvance` 세그먼트 합(px) 을 줄마다 비교한다. 단독 글리프 문단(`'1'`·`'J'`·`'가'`)은
 * `|δ| ≤ 0.5px`, 한글 혼합 문단은 `|δ| ≤ 0.03px × 그 줄의 글리프 수`(도출식 상한 — 항별 절사
 * 오차의 합) 를 상한으로 삼는다.
 *
 * 정준 DPI 도입 전에는 측정 DPI(72, `measureText` 경유)와 래스터 DPI(280) 가 서로 독립적인
 * hinted 절사를 겪어 선형 관계가 아니었고, 줄마다 수십 px 의 δ 가 나 이 가드는 RED 였다
 * (guard-first 관측). 측정을 `getRunAdvance` 로, 두 풀을 LINEAR 플래그로 통일한 지금은
 * 양쪽이 같은 선형 산식을 공유해 δ 가 서브픽셀 수준이다.
 *
 * # 부정 대조
 *
 * `PaintPool` 을 거치지 않은 원시 `Paint`(hinted, LINEAR 미설정, 같은 typeface·textSize)로
 * 같은 비교를 하면 `|δ| ≥ 20px` 인 줄이 반드시 있어야 한다 — 오라클이 실제로 플래그 차이를
 * 감지함을 증명하는 대조군이며, 이 부정 대조는 정준화 뒤에도 계속 GREEN 이어야 한다(원시
 * `Paint` 는 풀을 거치지 않으므로 LINEAR 플래그가 붙지 않는다).
 *
 * # leg② — 커닝 경계
 *
 * 단독 글리프 문단의 모든 줄에서 `line.width <= contentWidthEmu + 6,301 EMU × 그 줄의 세그먼트
 * 수` 를 단언한다 — [D3=A 확정 문면](세그먼트 마지막 글리프의 커닝 경계 잔차) 의 상한이다.
 * 이 도출은 측정이 선형 advance 일 때만 성립한다(`measureText` 의 Java 층 절사 잔차가 섞이면
 * 성립하지 않는다) 라 guard-first 시점에는 관측만 했고, 정준화 뒤 단언으로 승격했다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextRasterDriftGuardTest : BaseTest() {

    private fun fontResolver(): FontResolver =
        FontResolver(ApplicationProvider.getApplicationContext<Context>().assets)

    private fun runAdvance(paint: Paint, text: String): Float {
        if (text.isEmpty()) return 0f
        return paint.getRunAdvance(text, 0, text.length, 0, text.length, /* isRtl = */ false, text.length)
    }

    @Test
    fun rasterAdvanceDriftsFromMeasuredLineWidth() {
        val fontResolver = fontResolver()
        val document = CanonicalDpiStackFixtures.canonicalDpiDocument()
        val parent = document.pages.first() as PermanentPage

        val measurementEngine = CanonicalDpiStackFixtures.measurementStack(fontResolver)
        val contentWidthEmu = measurementEngine.computeContentArea(parent.pageSettings).width
        val rasterPool = CanonicalDpiStackFixtures.rasterPool(RASTER_DPI, fontResolver)

        data class Violation(
            val paraIndex: Int,
            val lineIndex: Int,
            val deltaPx: Float,
            val thresholdPx: Float,
            val glyphCount: Int
        )

        data class KerningViolation(
            val paraIndex: Int,
            val lineIndex: Int,
            val widthEmu: Long,
            val boundEmu: Long,
            val segmentCount: Int
        )

        val violations = mutableListOf<Violation>()
        val kerningViolations = mutableListOf<KerningViolation>()
        var singleGlyphLineCount = 0

        parent.flow.paragraphs.forEachIndexed { paraIndex, paragraph ->
            val lineLayout = measurementEngine.getLineLayout(document, paragraph.id, contentWidthEmu)
            assertWithMessage("paraIndex=$paraIndex 의 line layout 이 null 이다").that(lineLayout).isNotNull()
            val distinctChars = paragraph.runs.single().text.toSet().size
            val isSingleGlyph = distinctChars == 1

            lineLayout!!.lines.forEachIndexed { lineIndex, line ->
                val rasterPaint = rasterPool.acquirePaint(TextFormat())
                val rasterAdvancePx = line.segments.sumOf { segment ->
                    runAdvance(rasterPaint, segment.text).toDouble()
                }.toFloat()
                val measuredPx = CoordinateSystem.emuToPixel(line.width, RASTER_DPI)
                val deltaPx = rasterAdvancePx - measuredPx
                val glyphCount = line.segments.sumOf { it.length }
                val thresholdPx = if (isSingleGlyph) {
                    SINGLE_GLYPH_DELTA_THRESHOLD_PX
                } else {
                    MIXED_DELTA_PER_GLYPH_PX * glyphCount
                }
                if (abs(deltaPx) > thresholdPx) {
                    violations += Violation(paraIndex, lineIndex, deltaPx, thresholdPx, glyphCount)
                }

                if (isSingleGlyph) {
                    singleGlyphLineCount++
                    val kerningBoundEmu = contentWidthEmu + KERNING_BOUND_EMU_PER_SEGMENT * line.segments.size
                    if (line.width > kerningBoundEmu) {
                        kerningViolations += KerningViolation(
                            paraIndex, lineIndex, line.width, kerningBoundEmu, line.segments.size
                        )
                    }
                }
            }
        }

        assertWithMessage(
            "G3 leg① 래스터 드리프트 δ 상한 위반 (측정 풀 정준 ${MEASUREMENT_DPI}dpi 선형 advance 의 " +
                "line 폭을 ${RASTER_DPI}dpi 로 환산한 px 대 래스터 풀 getRunAdvance 세그먼트 합): $violations"
        ).that(violations).isEmpty()

        // leg② — 단독 글리프 문단의 line 이 하나도 없으면 커닝 경계 단언이 공허해진다.
        assertWithMessage(
            "leg② 전제 — 단독 글리프 문단의 line 이 최소 1개는 있어야 커닝 경계 단언이 의미를 가진다"
        ).that(singleGlyphLineCount).isGreaterThan(0)
        assertWithMessage(
            "G3 leg② 커닝 경계 상한 위반 (line.width > contentWidthEmu + " +
                "$KERNING_BOUND_EMU_PER_SEGMENT EMU × 세그먼트 수): $kerningViolations"
        ).that(kerningViolations).isEmpty()
    }

    @Test
    fun negativeControlRawHintedPaintShowsLargeDrift() {
        val fontResolver = fontResolver()
        val document = CanonicalDpiStackFixtures.canonicalDpiDocument()
        val parent = document.pages.first() as PermanentPage
        val jParagraph = parent.flow.paragraphs[CanonicalDpiStackFixtures.J_PARAGRAPH_CYCLE_OFFSET]
        assertWithMessage("'J' 단독 글리프 문단 픽스처 전제가 깨졌다")
            .that(jParagraph.runs.single().text.toSet()).containsExactly('J')

        val measurementEngine = CanonicalDpiStackFixtures.measurementStack(fontResolver)
        val contentWidthEmu = measurementEngine.computeContentArea(parent.pageSettings).width
        val lineLayout = measurementEngine.getLineLayout(document, jParagraph.id, contentWidthEmu)
        assertWithMessage("'J' 문단의 line layout 이 null 이다").that(lineLayout).isNotNull()

        // PaintPool 을 거치지 않은 원시 Paint — hinted, LINEAR 미설정. typeface·textSize 만
        // PaintPool.configurePaint 와 같은 산식으로 맞춘다(플래그 유무만 다르게 하려는 의도).
        val format = TextFormat()
        val negativePaint = Paint().apply {
            isAntiAlias = true
            typeface = fontResolver.resolve(format.fontFamily, format.bold)
            textSize = format.getFontSizeInPoints() * (RASTER_DPI / CoordinateSystem.POINTS_PER_INCH)
        }

        val maxAbsDeltaPx = lineLayout!!.lines.maxOf { line ->
            val rasterAdvancePx = line.segments.sumOf { segment ->
                runAdvance(negativePaint, segment.text).toDouble()
            }.toFloat()
            val measuredPx = CoordinateSystem.emuToPixel(line.width, RASTER_DPI)
            abs(rasterAdvancePx - measuredPx)
        }

        assertWithMessage(
            "부정 대조(원시 hinted Paint) 는 최소 한 줄에서 큰 δ 를 내야 오라클이 플래그 차이를 " +
                "실제로 감지함을 증명한다 (실측 최대 |δ| = ${maxAbsDeltaPx}px)"
        ).that(maxAbsDeltaPx).isAtLeast(NEGATIVE_CONTROL_MIN_DELTA_PX)
    }

    private companion object {
        /** 측정 풀의 정준 DPI — 실패 메시지 표기용 (측정 풀 자체는 [com.starpiece.docunote.presentation.layout.PaintPool.measurement] 가 고정). */
        private const val MEASUREMENT_DPI = 72f
        private const val RASTER_DPI = 280f
        private const val SINGLE_GLYPH_DELTA_THRESHOLD_PX = 0.5f
        private const val MIXED_DELTA_PER_GLYPH_PX = 0.03f
        private const val NEGATIVE_CONTROL_MIN_DELTA_PX = 20f

        /** 단독 글리프 줄의 커닝 경계 상한(세그먼트당 EMU) — `line.width` 는 `contentWidthEmu + 이 값 × 세그먼트 수` 를 넘지 않아야 한다. */
        private const val KERNING_BOUND_EMU_PER_SEGMENT = 6_301L
    }
}
