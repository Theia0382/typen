package com.starpiece.docunote.domain.layout

import android.graphics.Paint
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import android.graphics.Typeface
import com.starpiece.docunote.presentation.layout.CachedFontMetrics
import com.starpiece.docunote.presentation.layout.FontMetricKey
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.layout.PaintPoolRole
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * FontMetricCache 기능 테스트
 *
 * 테스트 범위:
 * 1. FontMetricKey - equals/hashCode 동작
 * 2. CachedFontMetrics - from/toPaintFontMetrics 변환 정확성
 * 3. PaintPool.getFontMetrics() - 캐시 동작
 * 4. 통계 카운터 정확성
 *
 */
@RunWith(RobolectricTestRunner::class)
class PaintPoolFontMetricCacheTest : BaseTest() {
    private lateinit var paintPool: PaintPool

    @Before
    fun setup() {
        //  : FontResolver mockk 주입 — 실제 폰트 로드 회피
        val fontResolver = mockk<FontResolver>(relaxed = true).apply {
            every { resolve(any(), bold = false) } returns Typeface.DEFAULT
            every { resolve(any(), bold = true) } returns Typeface.DEFAULT_BOLD
        }
        val screenDensity = 1.0f
        val dpi = CoordinateSystem.DEFAULT_DPI * screenDensity
        paintPool = PaintPool(PaintPoolRole.RASTER, dpi, fontResolver, maxPoolSize = 5, maxTypefaceCache = 10, maxFontMetricCache = 50)
    }

    // ===== Section 1: FontMetricKey Tests =====

    @Test
    fun `FontMetricKey equals works for same parameters`() {
        val key1 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 28
        )
        val key2 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 28
        )

        assertEquals(key1, key2)
    }

    @Test
    fun `FontMetricKey hashCode consistent for same parameters`() {
        val key1 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 28
        )
        val key2 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 28
        )

        assertEquals(key1.hashCode(), key2.hashCode())
    }

    @Test
    fun `FontMetricKey different fontSize produces different keys`() {
        val key1 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 28
        )
        val key2 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 36
        )

        assertNotEquals(key1, key2)
    }

    @Test
    fun `FontMetricKey different fontFamily produces different keys`() {
        val key1 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 28
        )
        val key2 = FontMetricKey(
            fontFamily = FontFamily.SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 28
        )

        assertNotEquals(key1, key2)
    }

    @Test
    fun `FontMetricKey different style produces different keys`() {
        val key1 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = true,
            isItalic = false,
            fontSize = 28
        )
        val key2 = FontMetricKey(
            fontFamily = FontFamily.SANS_SERIF,
            isBold = false,
            isItalic = true,
            fontSize = 28
        )

        assertNotEquals(key1, key2)
    }

    // ===== Section 2: CachedFontMetrics Tests =====

    @Test
    fun `CachedFontMetrics from() creates accurate copy`() {
        val original = Paint.FontMetrics().apply {
            top = -10.0f
            ascent = -8.0f
            descent = 2.0f
            bottom = 3.0f
            leading = 0.5f
        }

        val cached = CachedFontMetrics.from(original)

        assertEquals(original.top, cached.top, 0.001f)
        assertEquals(original.ascent, cached.ascent, 0.001f)
        assertEquals(original.descent, cached.descent, 0.001f)
        assertEquals(original.bottom, cached.bottom, 0.001f)
        assertEquals(original.leading, cached.leading, 0.001f)
    }

    @Test
    fun `CachedFontMetrics toPaintFontMetrics() creates accurate copy`() {
        val cached = CachedFontMetrics(
            top = -10.0f,
            ascent = -8.0f,
            descent = 2.0f,
            bottom = 3.0f,
            leading = 0.5f
        )

        val paintMetrics = cached.toPaintFontMetrics()

        assertEquals(cached.top, paintMetrics.top, 0.001f)
        assertEquals(cached.ascent, paintMetrics.ascent, 0.001f)
        assertEquals(cached.descent, paintMetrics.descent, 0.001f)
        assertEquals(cached.bottom, paintMetrics.bottom, 0.001f)
        assertEquals(cached.leading, paintMetrics.leading, 0.001f)
    }

    @Test
    fun `CachedFontMetrics roundtrip conversion preserves values`() {
        val original = Paint.FontMetrics().apply {
            top = -10.0f
            ascent = -8.0f
            descent = 2.0f
            bottom = 3.0f
            leading = 0.5f
        }

        val cached = CachedFontMetrics.from(original)
        val restored = cached.toPaintFontMetrics()

        assertEquals(original.top, restored.top, 0.001f)
        assertEquals(original.ascent, restored.ascent, 0.001f)
        assertEquals(original.descent, restored.descent, 0.001f)
        assertEquals(original.bottom, restored.bottom, 0.001f)
        assertEquals(original.leading, restored.leading, 0.001f)
    }

    @Test
    fun `CachedFontMetrics data class equality`() {
        val cached1 = CachedFontMetrics(
            top = -10.0f,
            ascent = -8.0f,
            descent = 2.0f,
            bottom = 3.0f,
            leading = 0.5f
        )
        val cached2 = CachedFontMetrics(
            top = -10.0f,
            ascent = -8.0f,
            descent = 2.0f,
            bottom = 3.0f,
            leading = 0.5f
        )

        assertEquals(cached1, cached2)
        assertEquals(cached1.hashCode(), cached2.hashCode())
    }

    // ===== Section 3: PaintPool.getFontMetrics() Cache Tests =====

    @Test
    fun `getFontMetrics() cache miss creates new metrics`() {
        val format = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            bold = true
        )

        // 첫 호출: 캐시 미스
        val metrics = paintPool.getFontMetrics(format)
        val stats = paintPool.getStatistics()

        assertNotNull(metrics)
        assertEquals(1, stats.fontMetricCacheMisses)
        assertEquals(1, stats.fontMetricCacheCreations)
        assertEquals(0, stats.fontMetricCacheHits)
    }

    @Test
    fun `getFontMetrics() cache hit returns cached metrics`() {
        val format = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            bold = true
        )

        // 첫 호출: 캐시 미스
        paintPool.getFontMetrics(format)
        val stats1 = paintPool.getStatistics()
        assertEquals(1, stats1.fontMetricCacheMisses)
        assertEquals(0, stats1.fontMetricCacheHits)

        // 두 번째 호출: 캐시 히트
        paintPool.getFontMetrics(format)
        val stats2 = paintPool.getStatistics()
        assertEquals(1, stats2.fontMetricCacheMisses)
        assertEquals(1, stats2.fontMetricCacheHits)
        assertEquals(0.5f, stats2.fontMetricCacheHitRate, 0.001f)
    }

    @Test
    fun `getFontMetrics() different format creates different cache entries`() {
        val format1 = TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 28)
        val format2 = TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 36)

        paintPool.getFontMetrics(format1)
        paintPool.getFontMetrics(format2)

        // 서로 다른 format → 캐시 미스 2회, 2개 항목 생성
        val stats = paintPool.getStatistics()
        assertEquals(2, stats.fontMetricCacheMisses)
        assertEquals(2, stats.fontMetricCacheCreations)
        assertEquals(2, stats.fontMetricCacheSize)
    }

    @Test
    fun `getFontMetrics() same format returns identical values`() {
        val format = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            bold = true
        )

        val metrics1 = paintPool.getFontMetrics(format)
        val metrics2 = paintPool.getFontMetrics(format)
        val metrics3 = paintPool.getFontMetrics(format)

        // 동일한 format → 동일한 값 (캐시에서 가져옴)
        assertEquals(metrics1.top, metrics2.top, 0.001f)
        assertEquals(metrics1.ascent, metrics2.ascent, 0.001f)
        assertEquals(metrics1.descent, metrics2.descent, 0.001f)
        assertEquals(metrics1.bottom, metrics2.bottom, 0.001f)
        assertEquals(metrics1.leading, metrics2.leading, 0.001f)

        assertEquals(metrics2.top, metrics3.top, 0.001f)
        assertEquals(metrics2.ascent, metrics3.ascent, 0.001f)
    }

    @Test
    fun `getFontMetrics() multiple formats cache correctly`() {
        val formats = listOf(
            TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 28, bold = true),
            TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 28, bold = false),
            TextFormat(fontFamily = FontFamily.SERIF, fontSize = 28, bold = true),
            TextFormat(fontFamily = FontFamily.MONOSPACE, fontSize = 36, bold = false)
        )

        // 각 format 1회씩 호출 (모두 미스)
        formats.forEach { format ->
            paintPool.getFontMetrics(format)
        }

        val stats1 = paintPool.getStatistics()
        assertEquals(4, stats1.fontMetricCacheMisses)
        assertEquals(4, stats1.fontMetricCacheCreations)
        assertEquals(0, stats1.fontMetricCacheHits)

        // 동일한 format 다시 호출 (모두 히트)
        formats.forEach { format ->
            paintPool.getFontMetrics(format)
        }

        val stats2 = paintPool.getStatistics()
        assertEquals(4, stats2.fontMetricCacheMisses)
        assertEquals(4, stats2.fontMetricCacheCreations)
        assertEquals(4, stats2.fontMetricCacheHits)
        assertEquals(0.5f, stats2.fontMetricCacheHitRate, 0.001f)
    }

    // ===== Section 4: Statistics Tests =====

    @Test
    fun `statistics reflect fontMetric cache hit rate`() {
        val format = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            bold = true
        )

        // 10회 호출 (첫 1회는 미스, 나머지 9회는 히트)
        repeat(10) {
            paintPool.getFontMetrics(format)
        }

        val stats = paintPool.getStatistics()
        assertEquals(1, stats.fontMetricCacheMisses)
        assertEquals(9, stats.fontMetricCacheHits)
        assertEquals(1, stats.fontMetricCacheCreations)
        assertEquals(0.9f, stats.fontMetricCacheHitRate, 0.001f)
    }

    @Test
    fun `clearCache removes fontMetric cache`() {
        val format = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            bold = true
        )

        paintPool.getFontMetrics(format)
        assertEquals(1, paintPool.getStatistics().fontMetricCacheSize)

        paintPool.clearCache()
        assertEquals(0, paintPool.getStatistics().fontMetricCacheSize)

        // 캐시 제거 후 다시 호출하면 미스
        paintPool.getFontMetrics(format)
        val stats = paintPool.getStatistics()
        assertEquals(2, stats.fontMetricCacheMisses)  // 첫 번째 + 캐시 제거 후
    }

    // ===== Section 5: Integration Tests =====

    @Test
    fun `getFontMetrics() caches multiple fontSize values`() {
        val baseFontSizes = listOf(20, 24, 28, 32, 36, 48, 56, 72)
        val formats = baseFontSizes.map { fontSize ->
            TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = fontSize)
        }

        // 각 format 1회씩 호출 (모두 캐시 미스)
        formats.forEach { format ->
            paintPool.getFontMetrics(format)
        }

        val stats1 = paintPool.getStatistics()
        assertEquals(8, stats1.fontMetricCacheMisses)
        assertEquals(8, stats1.fontMetricCacheCreations)
        assertEquals(8, stats1.fontMetricCacheSize)

        // 동일한 format 다시 호출 (모두 캐시 히트)
        formats.forEach { format ->
            paintPool.getFontMetrics(format)
        }

        val stats2 = paintPool.getStatistics()
        assertEquals(8, stats2.fontMetricCacheMisses)
        assertEquals(8, stats2.fontMetricCacheHits)
        assertEquals(0.5f, stats2.fontMetricCacheHitRate, 0.001f)
    }

    @Test
    fun `getFontMetrics() ignores underline and strikethrough`() {
        val format1 = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            underline = true,
            strikethrough = false
        )
        val format2 = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            underline = false,
            strikethrough = true
        )

        val metrics1 = paintPool.getFontMetrics(format1)
        val metrics2 = paintPool.getFontMetrics(format2)

        // underline, strikethrough는 FontMetrics에 영향 없음
        // 두 번째 호출이 캐시 히트되어야 함
        val stats = paintPool.getStatistics()
        assertEquals(1, stats.fontMetricCacheMisses)
        assertEquals(1, stats.fontMetricCacheHits)

        // 값도 동일해야 함
        assertEquals(metrics1.ascent, metrics2.ascent, 0.001f)
        assertEquals(metrics1.descent, metrics2.descent, 0.001f)
    }

    @Test
    fun `getFontMetrics() ignores color`() {
        val format1 = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            color = android.graphics.Color.BLACK
        )
        val format2 = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            color = android.graphics.Color.RED
        )

        val metrics1 = paintPool.getFontMetrics(format1)
        val metrics2 = paintPool.getFontMetrics(format2)

        // color는 FontMetrics에 영향 없음
        // 두 번째 호출이 캐시 히트되어야 함
        val stats = paintPool.getStatistics()
        assertEquals(1, stats.fontMetricCacheMisses)
        assertEquals(1, stats.fontMetricCacheHits)

        // 값도 동일해야 함
        assertEquals(metrics1.ascent, metrics2.ascent, 0.001f)
        assertEquals(metrics1.descent, metrics2.descent, 0.001f)
    }
}
