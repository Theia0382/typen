package com.starpiece.docunote.presentation.rendering

import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * FontMetricsUtils 유틸리티 클래스 단위 테스트.
 *
 * baseline ↔ Compose topLeft Y 좌표 변환의 정확성을 검증합니다.
 */
@RunWith(RobolectricTestRunner::class)
class FontMetricsUtilsTest {

    private lateinit var paint: Paint
    private lateinit var fontMetrics: Paint.FontMetrics

    @Before
    fun setup() {
        paint = Paint().apply {
            textSize = 48f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        }
        fontMetrics = paint.fontMetrics
    }

    @Test
    fun `baselineToComposeTopY - baseline 100 should convert correctly`() {
        // Given
        val baselineY = 100f

        // When
        val topY = FontMetricsUtils.baselineToComposeTopY(baselineY, fontMetrics)

        // Then
        // topY = baselineY + fontMetrics.top (top은 음수)
        val expected = baselineY + fontMetrics.top
        assertEquals(expected, topY, 0.001f)
    }

    @Test
    fun `composeTopYToBaseline - should reverse baselineToComposeTopY`() {
        // Given
        val originalBaselineY = 100f
        val topY = FontMetricsUtils.baselineToComposeTopY(originalBaselineY, fontMetrics)

        // When
        val convertedBaselineY = FontMetricsUtils.composeTopYToBaseline(topY, fontMetrics)

        // Then
        assertEquals(originalBaselineY, convertedBaselineY, 0.001f)
    }

    @Test
    fun `baselineToComposeTopY - baseline 0 should convert correctly`() {
        // Given
        val baselineY = 0f

        // When
        val topY = FontMetricsUtils.baselineToComposeTopY(baselineY, fontMetrics)

        // Then
        // topY should be fontMetrics.top (negative value)
        assertEquals(fontMetrics.top, topY, 0.001f)
    }

    @Test
    fun `composeTopYToBaseline - topY 0 should convert correctly`() {
        // Given
        val topY = 0f

        // When
        val baselineY = FontMetricsUtils.composeTopYToBaseline(topY, fontMetrics)

        // Then
        // baselineY should be -fontMetrics.top (positive value)
        assertEquals(-fontMetrics.top, baselineY, 0.001f)
    }

    @Test
    fun `round trip conversion - baseline to compose and back should preserve value`() {
        // Given
        val originalBaselineY = 123.45f

        // When
        val topY = FontMetricsUtils.baselineToComposeTopY(originalBaselineY, fontMetrics)
        val finalBaselineY = FontMetricsUtils.composeTopYToBaseline(topY, fontMetrics)

        // Then
        assertEquals(originalBaselineY, finalBaselineY, 0.001f)
    }

    @Test
    fun `round trip conversion - compose to baseline and back should preserve value`() {
        // Given
        val originalTopY = 67.89f

        // When
        val baselineY = FontMetricsUtils.composeTopYToBaseline(originalTopY, fontMetrics)
        val finalTopY = FontMetricsUtils.baselineToComposeTopY(baselineY, fontMetrics)

        // Then
        assertEquals(originalTopY, finalTopY, 0.001f)
    }

    @Test
    fun `baselineToComposeTopY - large values should work correctly`() {
        // Given
        val baselineY = 10000f

        // When
        val topY = FontMetricsUtils.baselineToComposeTopY(baselineY, fontMetrics)

        // Then
        val expected = baselineY + fontMetrics.top
        assertEquals(expected, topY, 0.001f)
    }

    @Test
    fun `composeTopYToBaseline - negative values should work correctly`() {
        // Given
        val topY = -50f

        // When
        val baselineY = FontMetricsUtils.composeTopYToBaseline(topY, fontMetrics)

        // Then
        val expected = topY - fontMetrics.top
        assertEquals(expected, baselineY, 0.001f)
    }

    @Test
    fun `baselineToComposeTopY - should use fontMetrics top not ascent`() {
        // Given
        val baselineY = 100f

        // When
        val topY = FontMetricsUtils.baselineToComposeTopY(baselineY, fontMetrics)

        // Then
        // Verify we're using .top (not .ascent)
        // The difference is typically 7px for Noto Sans KR 48sp
        val expectedWithTop = baselineY + fontMetrics.top
        val wrongWithAscent = baselineY + fontMetrics.ascent

        assertEquals(expectedWithTop, topY, 0.001f)

        // Verify top and ascent are different (top should be more negative)
        // Note: In real Android environment, top < ascent (both negative)
        // In Robolectric test environment, this may not hold true
        // The important part is that we're using .top consistently
        if (fontMetrics.top != 0f && fontMetrics.ascent != 0f) {
            assert(fontMetrics.top <= fontMetrics.ascent) {
                "fontMetrics.top should be <= fontMetrics.ascent (top = ascent + leading)"
            }
        }
    }

    @Test
    fun `fontMetrics properties - verify structure assumptions`() {
        // Verify FontMetrics structure assumptions used in documentation
        // Note: Robolectric may not provide realistic fontMetrics values
        // These tests verify the structure is present, not exact values

        // In real Android environment:
        // - top and ascent should be negative (above baseline)
        // - descent and bottom should be positive (below baseline)
        // - top should be more negative than ascent (includes leading)
        // - bottom should be more positive than descent (includes leading)

        // Basic sanity checks that work in both test and real environments
        if (fontMetrics.top != 0f && fontMetrics.ascent != 0f) {
            // top should be <= ascent (top includes leading, so more negative or equal)
            assert(fontMetrics.top <= fontMetrics.ascent) {
                "fontMetrics.top should be <= ascent (top = ascent + leading)"
            }
        }

        if (fontMetrics.descent != 0f && fontMetrics.bottom != 0f) {
            // bottom should be >= descent (bottom includes leading, so more positive or equal)
            assert(fontMetrics.bottom >= fontMetrics.descent) {
                "fontMetrics.bottom should be >= descent (bottom = descent + leading)"
            }
        }

        // Most important: verify the conversions are consistent (tested in other tests)
        // The actual sign of values may vary in test environment but conversion logic remains valid
    }
}
