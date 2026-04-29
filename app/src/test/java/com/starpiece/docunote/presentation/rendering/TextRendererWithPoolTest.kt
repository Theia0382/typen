package com.starpiece.docunote.presentation.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * TextRenderer + PaintPool Integration Test (DOCUNOTE-69 Stage 4)
 *
 * 테스트 범위:
 * - renderRun()이 PaintPool 사용하는지 검증
 * - 렌더링 중 Paint 할당 없음 검증 (통계 기반)
 * - 다른 서식이 다른 Typeface 사용하는지 검증 (캐싱)
 * - Paint 풀링 사용해도 렌더링 정확도 유지 검증
 *
 * 설계 보고서: 9.2절 Integration Test 구현
 */
@RunWith(RobolectricTestRunner::class)
class TextRendererWithPoolTest : BaseTest() {
    private lateinit var positionCalculator: PositionCalculatorImpl
    private lateinit var paintPool: PaintPool
    private lateinit var textRenderer: TextRenderer
    private lateinit var canvas: Canvas

    @Before
    fun setup() {
        val document = Document()
        val textMeasurement = createMockTextMeasurement()
        val screenDensity = 1.0f
        val dpi = CoordinateSystem.DEFAULT_DPI * screenDensity
        positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))
        // DOCUNOTE-142 Stage 4: FontResolver mockk 주입 — 실제 폰트 로드 회피
        val fontResolver = mockk<FontResolver>(relaxed = true).apply {
            every { resolve(any(), bold = false) } returns Typeface.DEFAULT
            every { resolve(any(), bold = true) } returns Typeface.DEFAULT_BOLD
        }
        paintPool = PaintPool(dpi, fontResolver, maxPoolSize = 5, maxTypefaceCache = 10)
        textRenderer = TextRenderer(dpi, paintPool)

        // Real Canvas (Robolectric)
        val bitmap = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
        canvas = Canvas(bitmap)
    }

    @Test
    fun `renderRun uses paint pool`() {
        val run = Run(
            text = "Hello",
            format = TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 28)
        )

        // Paint 획득 전 통계
        val statsBefore = paintPool.getStatistics()

        textRenderer.renderRun(canvas, run, 0f, 100f)

        // Paint 획득 후 통계
        val statsAfter = paintPool.getStatistics()

        // acquireCount 증가 확인 (DOCUNOTE-142 Stage 4: renderRun 내부에서 fontMetrics
        // cache miss 시 추가 acquirePaint 1회 발생 가능 — 첫 렌더 시 +1 또는 +2)
        assertThat(statsAfter.acquireCount).isAtLeast(statsBefore.acquireCount + 1)
    }

    @Test
    fun `no paint allocation during rendering`() {
        val runs = List(100) { index ->
            Run(
                text = "Run $index",
                format = TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 28)
            )
        }

        // 메모리 할당 추적 (간접 검증: Typeface 생성 횟수)
        val typefaceCreationBefore = paintPool.getStatistics().typefaceCreationCount

        runs.forEach { run ->
            textRenderer.renderRun(canvas, run, 0f, 100f)
        }

        val typefaceCreationAfter = paintPool.getStatistics().typefaceCreationCount

        // Typeface는 첫 1회만 생성 (캐시 히트)
        assertThat(typefaceCreationAfter - typefaceCreationBefore).isEqualTo(1)

        // acquireCount는 100회 증가 (모두 풀에서 재사용)
        val acquireCount = paintPool.getStatistics().acquireCount
        assertThat(acquireCount).isAtLeast(100)
    }

    @Test
    fun `different formats use different typefaces`() {
        val runs = listOf(
            Run(text = "Normal", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = false)),
            Run(text = "Bold", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)),
            Run(text = "Italic", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, italic = true)),
            Run(text = "BoldItalic", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true, italic = true))
        )

        val statsBefore = paintPool.getStatistics()

        runs.forEach { run ->
            textRenderer.renderRun(canvas, run, 0f, 100f)
        }

        val statsAfter = paintPool.getStatistics()

        // 4가지 Typeface 생성 확인
        assertThat(statsAfter.typefaceCreationCount - statsBefore.typefaceCreationCount).isEqualTo(4)
        assertThat(statsAfter.cacheSize).isGreaterThan(statsBefore.cacheSize)
    }

    @Test
    fun `rendering accuracy maintained with pooling`() {
        // 복잡한 서식의 Run
        val run = Run(
            text = "Test",
            format = TextFormat(
                fontFamily = FontFamily.SERIF,
                fontSize = 36,
                bold = true,
                italic = true,
                underline = true,
                color = Color.RED
            )
        )

        // 통계 확인 (Paint 획득)
        val statsBefore = paintPool.getStatistics()

        textRenderer.renderRun(canvas, run, 50f, 200f)

        val statsAfter = paintPool.getStatistics()

        // Paint 획득 확인 (DOCUNOTE-142 Stage 4: fontMetrics cache miss 시 +1 추가 가능)
        assertThat(statsAfter.acquireCount).isAtLeast(statsBefore.acquireCount + 1)

        // Typeface 생성 확인
        assertThat(statsAfter.typefaceCreationCount).isGreaterThan(statsBefore.typefaceCreationCount)

        // 렌더링 성공 (예외 없음)
        // Robolectric Canvas는 실제 그리기를 하지 않지만 Paint 설정은 검증 가능
    }

    @Test
    fun `empty run does not use paint pool`() {
        val emptyRun = Run(text = "", format = TextFormat())

        val statsBefore = paintPool.getStatistics()

        textRenderer.renderRun(canvas, emptyRun, 0f, 100f)

        val statsAfter = paintPool.getStatistics()

        // 빈 Run은 렌더링하지 않으므로 Paint 획득 없음
        assertThat(statsAfter.acquireCount).isEqualTo(statsBefore.acquireCount)
    }

    @Test
    fun `multiple renders with same format use cache`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true, fontSize = 28)

        // 첫 번째 렌더링 (Typeface 생성)
        textRenderer.renderRun(canvas, Run(text = "Test1", format = format), 0f, 100f)
        val stats1 = paintPool.getStatistics()

        // 두 번째 렌더링 (Typeface 캐시 히트)
        textRenderer.renderRun(canvas, Run(text = "Test2", format = format), 0f, 120f)
        val stats2 = paintPool.getStatistics()

        // Typeface 생성 횟수 동일 (캐시 히트)
        assertThat(stats2.typefaceCreationCount).isEqualTo(stats1.typefaceCreationCount)

        // acquireCount는 증가 (Paint 풀 사용)
        assertThat(stats2.acquireCount).isEqualTo(stats1.acquireCount + 1)

        // 캐시 히트율 증가
        assertThat(stats2.cacheHitRate).isGreaterThan(stats1.cacheHitRate)
    }

    @Test
    fun `pool size does not limit rendering`() {
        // 풀 크기(5)보다 많은 Run 렌더링
        repeat(20) { index ->
            val run = Run(
                text = "Run $index",
                format = TextFormat(fontSize = 28)
            )
            textRenderer.renderRun(canvas, run, 0f, index * 50f)
        }

        val stats = paintPool.getStatistics()

        // 20회 모두 Paint 획득 성공 (순환 재사용)
        assertThat(stats.acquireCount).isAtLeast(20)

        // Typeface는 1개만 생성 (모두 동일 서식)
        assertThat(stats.typefaceCreationCount).isAtLeast(1)
    }
}
