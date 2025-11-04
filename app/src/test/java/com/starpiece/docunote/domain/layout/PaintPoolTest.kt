package com.starpiece.docunote.domain.layout

import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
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
        positionCalculator = PositionCalculatorImpl(document, screenDensity = 1.0f)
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

        assertThat(paint.typeface).isNotNull()
        assertThat(paint.typeface.style and android.graphics.Typeface.BOLD).isNotEqualTo(0)
        assertThat(paint.typeface.style and android.graphics.Typeface.ITALIC).isEqualTo(0)
        assertThat(paint.color).isEqualTo(android.graphics.Color.BLACK)
        assertThat(paint.isAntiAlias).isTrue()
        assertThat(paint.isUnderlineText).isFalse()
    }

    @Test
    fun `typeface cache hit on same font combination`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        // 첫 번째 호출: 캐시 미스
        paintPool.acquirePaint(format)
        val stats1 = paintPool.getStatistics()
        assertThat(stats1.typefaceCacheMisses).isEqualTo(1)
        assertThat(stats1.typefaceCacheHits).isEqualTo(0)

        // 두 번째 호출: 캐시 히트
        paintPool.acquirePaint(format)
        val stats2 = paintPool.getStatistics()
        assertThat(stats2.typefaceCacheMisses).isEqualTo(1)
        assertThat(stats2.typefaceCacheHits).isEqualTo(1)
        assertThat(stats2.cacheHitRate).isEqualTo(0.5f)
    }

    @Test
    fun `typeface cache miss on new font combination`() {
        val format1 = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)
        val format2 = TextFormat(fontFamily = FontFamily.SERIF, bold = true)

        paintPool.acquirePaint(format1)
        paintPool.acquirePaint(format2)

        val stats = paintPool.getStatistics()
        assertThat(stats.typefaceCacheMisses).isEqualTo(2)
        assertThat(stats.typefaceCreationCount).isEqualTo(2)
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
        assertThat(paints[5]).isSameInstanceAs(paints[0])
        assertThat(paints[6]).isSameInstanceAs(paints[1])
    }

    @Test
    fun `statistics reflect cache hit rate`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        // 10회 호출 (첫 1회는 미스, 나머지 9회는 히트)
        repeat(10) {
            paintPool.acquirePaint(format)
        }

        val stats = paintPool.getStatistics()
        assertThat(stats.acquireCount).isEqualTo(10)
        assertThat(stats.typefaceCacheMisses).isEqualTo(1)
        assertThat(stats.typefaceCacheHits).isEqualTo(9)
        assertThat(stats.cacheHitRate).isEqualTo(0.9f)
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
            assertThat(paint).isNotNull()
        }

        val stats = paintPool.getStatistics()
        assertThat(stats.typefaceCreationCount).isEqualTo(4)
        assertThat(stats.cacheSize).isEqualTo(4)
    }

    @Test
    fun `clearCache removes all typefaces`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        paintPool.acquirePaint(format)
        assertThat(paintPool.getStatistics().cacheSize).isEqualTo(1)

        paintPool.clearCache()
        assertThat(paintPool.getStatistics().cacheSize).isEqualTo(0)
    }
}
