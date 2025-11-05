package com.starpiece.docunote.domain.layout

import android.graphics.Paint
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.presentation.layout.PaintPool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PaintPoolTest : BaseTest() {
    private lateinit var positionCalculator: PositionCalculatorImpl
    private lateinit var paintPool: PaintPool

    @Before
    fun setup() {
        val document = Document()
        val textMeasurement = createMockTextMeasurement()
        positionCalculator = PositionCalculatorImpl(document, screenDensity = 1.0f, textMeasurement)
        paintPool = PaintPool(positionCalculator, maxPoolSize = 5, maxTypefaceCache = 10)
    }

    @Test
    fun `acquirePaint returns configured Paint`() {
        val format = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            bold = true,
            italic = false,
            underline = false,
            color = android.graphics.Color.BLACK
        )

        val paint = paintPool.acquirePaint(format)

        assertNotNull(paint.typeface)
        assertNotEquals(0, paint.typeface.style and android.graphics.Typeface.BOLD)
        assertEquals(0, paint.typeface.style and android.graphics.Typeface.ITALIC)
        assertEquals(android.graphics.Color.BLACK, paint.color)
        assertTrue(paint.isAntiAlias)
        assertFalse(paint.isUnderlineText)
    }

    @Test
    fun `typeface cache hit on same font combination`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        // 첫 번째 호출: 캐시 미스
        paintPool.acquirePaint(format)
        val stats1 = paintPool.getStatistics()
        assertEquals(1, stats1.typefaceCacheMisses)
        assertEquals(0, stats1.typefaceCacheHits)

        // 두 번째 호출: 캐시 히트
        paintPool.acquirePaint(format)
        val stats2 = paintPool.getStatistics()
        assertEquals(1, stats2.typefaceCacheMisses)
        assertEquals(1, stats2.typefaceCacheHits)
        assertEquals(0.5f, stats2.cacheHitRate)
    }

    @Test
    fun `typeface cache miss on new font combination`() {
        val format1 = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)
        val format2 = TextFormat(fontFamily = FontFamily.SERIF, bold = true)

        paintPool.acquirePaint(format1)
        paintPool.acquirePaint(format2)

        val stats = paintPool.getStatistics()
        assertEquals(2, stats.typefaceCacheMisses)
        assertEquals(2, stats.typefaceCreationCount)
    }

    @Test
    fun `paint pool cycles through pool array`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF)
        val paints = mutableListOf<Paint>()

        // 풀 크기(5)보다 많이 획득
        repeat(10) {
            paints.add(paintPool.acquirePaint(format))
        }

        // 6번째 Paint는 1번째와 동일 인스턴스 (순환 재사용)
        assertSame(paints[0], paints[5])
        assertSame(paints[1], paints[6])
    }

    @Test
    fun `statistics reflect cache hit rate`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        // 10회 호출 (첫 1회는 미스, 나머지 9회는 히트)
        repeat(10) {
            paintPool.acquirePaint(format)
        }

        val stats = paintPool.getStatistics()
        assertEquals(10, stats.acquireCount)
        assertEquals(1, stats.typefaceCacheMisses)
        assertEquals(9, stats.typefaceCacheHits)
        assertEquals(0.9f, stats.cacheHitRate)
    }

    @Test
    fun `multiple acquires with different formats`() {
        val formats = listOf(
            TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true, italic = false),
            TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = false, italic = true),
            TextFormat(fontFamily = FontFamily.SERIF, bold = true, italic = false),
            TextFormat(fontFamily = FontFamily.MONOSPACE, bold = false, italic = false)
        )

        formats.forEach { format ->
            val paint = paintPool.acquirePaint(format)
            assertNotNull(paint)
        }

        val stats = paintPool.getStatistics()
        assertEquals(4, stats.typefaceCreationCount)
        assertEquals(4, stats.cacheSize)
    }

    @Test
    fun `clearCache removes all typefaces`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        paintPool.acquirePaint(format)
        assertEquals(1, paintPool.getStatistics().cacheSize)

        paintPool.clearCache()
        assertEquals(0, paintPool.getStatistics().cacheSize)
    }
}
