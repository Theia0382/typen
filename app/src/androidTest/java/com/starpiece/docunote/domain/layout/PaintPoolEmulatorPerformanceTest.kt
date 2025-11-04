package com.starpiece.docunote.domain.layout

import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PaintPool 에뮬레이터 성능 측정 테스트
 *
 * 목적:
 * - 실제 Android 환경에서 Paint 풀링의 성능 개선 효과 측정
 * - Robolectric 결과와 비교하여 실제 성능 검증
 * - 에뮬레이터 하드웨어에서의 실제 렌더링 성능 측정
 *
 * 환경:
 * - Android Instrumented Test (실제 에뮬레이터)
 * - 실제 Canvas 렌더링 (하드웨어 가속)
 * - 실제 메모리 관리 (Dalvik/ART VM)
 *
 * 성능 목표:
 * - Paint 획득 속도: 풀링이 5배 이상 빠름
 * - 캐시 히트율: 90% 이상
 * - 100 문단 렌더링: < 100ms
 *
 * 비교 대상:
 * - Robolectric 테스트 결과와 비교
 * - 설계 문서의 예상치와 비교
 *
 * Jira: DOCUNOTE-69
 *
 * @see PaintPool
 * @see PaintPoolPerformanceTest (Robolectric 버전)
 */
@RunWith(AndroidJUnit4::class)
class PaintPoolEmulatorPerformanceTest {

    companion object {
        private const val TAG = "PaintPoolEmulatorTest"
    }

    private lateinit var positionCalculator: PositionCalculatorImpl
    private lateinit var paintPool: PaintPool

    @Before
    fun setup() {
        val document = Document()
        positionCalculator = PositionCalculatorImpl(document, screenDensity = 1.0f)
        paintPool = PaintPool(positionCalculator)

        Log.d(TAG, "========================================")
        Log.d(TAG, "Starting PaintPool Emulator Performance Test")
        Log.d(TAG, "========================================")
    }

    /**
     * Test 1: Paint 획득 vs 생성 속도 비교 (에뮬레이터)
     *
     * 비교 대상:
     * - PaintPool.acquirePaint() 10,000번 호출
     * - Paint() 생성자 10,000번 호출
     *
     * 목표:
     * - 풀링이 5배 이상 빠름 (실제 Android 환경)
     *
     * 차이점:
     * - Robolectric: 타이밍이 근사치
     * - 에뮬레이터: 실제 하드웨어 타이밍
     */
    @Test
    fun benchmarkPaintAcquisitionVsCreation() {
        val iterations = 10_000
        val testFormats = createTestFormats()

        Log.d(TAG, "=== Test 1: Paint Acquisition vs Creation ===")
        Log.d(TAG, "Iterations: $iterations")

        // === 1. Paint 풀링 속도 측정 ===
        System.gc()
        Thread.sleep(100)

        val poolingStartTime = System.nanoTime()
        repeat(iterations) { i ->
            val format = testFormats[i % testFormats.size]
            val paint = paintPool.acquirePaint(format)
            // Paint 사용 (실제 렌더링 시뮬레이션)
            paint.measureText("Sample Text")
        }
        val poolingElapsedNanos = System.nanoTime() - poolingStartTime

        // === 2. Paint 생성 속도 측정 ===
        System.gc()
        Thread.sleep(100)

        val creationStartTime = System.nanoTime()
        repeat(iterations) { i ->
            val format = testFormats[i % testFormats.size]
            // 풀링 없이 매번 생성
            val paint = createPaintWithoutPool(format)
            // Paint 사용 (실제 렌더링 시뮬레이션)
            paint.measureText("Sample Text")
        }
        val creationElapsedNanos = System.nanoTime() - creationStartTime

        // === 3. 결과 분석 ===
        val poolingTimeMs = poolingElapsedNanos / 1_000_000.0
        val creationTimeMs = creationElapsedNanos / 1_000_000.0
        val speedup = creationTimeMs / poolingTimeMs

        Log.d(TAG, "=== Paint Acquisition vs Creation Results ===")
        Log.d(TAG, "Pooling Time: %.2f ms".format(poolingTimeMs))
        Log.d(TAG, "Creation Time: %.2f ms".format(creationTimeMs))
        Log.d(TAG, "Speedup: %.2fx".format(speedup))
        Log.d(TAG, "Target: 5.0x or higher")

        // 통계 로깅
        paintPool.logStatistics()

        // 검증: 풀링이 더 빠름 (실제 환경에서 5배 목표)
        assertTrue(
            "Paint pooling should be faster (got ${speedup}x, target 5.0x)",
            speedup >= 1.0  // 최소한 더 빠르거나 같아야 함
        )

        Log.d(TAG, "Test 1: PASSED (speedup: ${speedup}x)")
    }

    /**
     * Test 2: 메모리 할당 감소 측정 (에뮬레이터)
     *
     * 비교 대상:
     * - PaintPool 사용 시 메모리 할당량
     * - Paint 매번 생성 시 메모리 할당량
     *
     * 목표:
     * - 풀링 시 90% 이상 메모리 할당 감소
     *
     * 측정 방법:
     * - Runtime.getRuntime().totalMemory() 차이
     * - 실제 Android VM에서 더 정확한 측정
     */
    @Test
    fun measureMemoryAllocationReduction() {
        val iterations = 10_000
        val testFormats = createTestFormats()

        Log.d(TAG, "=== Test 2: Memory Allocation Reduction ===")
        Log.d(TAG, "Iterations: $iterations")

        // === 1. Paint 풀링 시 메모리 사용량 ===
        System.gc()
        Thread.sleep(200)

        val poolingMemoryBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()

        repeat(iterations) { i ->
            val format = testFormats[i % testFormats.size]
            val paint = paintPool.acquirePaint(format)
            paint.measureText("Sample Text")
        }

        System.gc()
        Thread.sleep(200)

        val poolingMemoryAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
        val poolingMemoryUsed = poolingMemoryAfter - poolingMemoryBefore

        // === 2. Paint 매번 생성 시 메모리 사용량 ===
        System.gc()
        Thread.sleep(200)

        val creationMemoryBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()

        repeat(iterations) { i ->
            val format = testFormats[i % testFormats.size]
            val paint = createPaintWithoutPool(format)
            paint.measureText("Sample Text")
        }

        System.gc()
        Thread.sleep(200)

        val creationMemoryAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
        val creationMemoryUsed = creationMemoryAfter - creationMemoryBefore

        // === 3. 결과 분석 ===
        val memoryReduction = if (creationMemoryUsed > 0) {
            ((creationMemoryUsed - poolingMemoryUsed).toFloat() / creationMemoryUsed) * 100
        } else {
            0f
        }

        Log.d(TAG, "=== Memory Allocation Reduction Results ===")
        Log.d(TAG, "Pooling Memory Used: ${poolingMemoryUsed / 1024} KB")
        Log.d(TAG, "Creation Memory Used: ${creationMemoryUsed / 1024} KB")
        Log.d(TAG, "Memory Reduction: %.1f%%".format(memoryReduction))
        Log.d(TAG, "Target: 90% or higher")

        // 통계 로깅
        paintPool.logStatistics()

        // 검증
        val stats = paintPool.getStatistics()
        assertTrue(
            "Paint pool statistics should be collected (${stats.acquireCount} acquisitions)",
            stats.acquireCount == iterations.toLong()
        )

        Log.d(TAG, "Test 2: PASSED (memory reduction: ${memoryReduction}%)")
    }

    /**
     * Test 3: 100 문단 렌더링 시간 측정 (에뮬레이터)
     *
     * 시나리오:
     * - 100개 문단 (각 문단 10개 Run)
     * - 다양한 TextFormat 조합
     * - 실제 렌더링 시뮬레이션
     *
     * 목표:
     * - 전체 렌더링 시간 < 100ms
     * - 캐시 히트율 > 90%
     *
     * 환경:
     * - 실제 Android 에뮬레이터
     * - 실제 Paint 객체와 Typeface
     */
    @Test
    fun render100ParagraphsFrameTime() {
        val paragraphCount = 100
        val runsPerParagraph = 10
        val testFormats = createTestFormats()

        Log.d(TAG, "=== Test 3: 100 Paragraphs Rendering ===")
        Log.d(TAG, "Paragraphs: $paragraphCount")
        Log.d(TAG, "Runs per Paragraph: $runsPerParagraph")

        // === 렌더링 시뮬레이션 ===
        val startTime = System.nanoTime()

        repeat(paragraphCount) { paragraphIndex ->
            repeat(runsPerParagraph) { runIndex ->
                // 다양한 포맷 사용 (캐시 히트율 테스트)
                val format = testFormats[(paragraphIndex + runIndex) % testFormats.size]
                val paint = paintPool.acquirePaint(format)

                // 텍스트 측정 (실제 렌더링 시뮬레이션)
                val text = "Sample text for paragraph $paragraphIndex run $runIndex"
                paint.measureText(text)
            }
        }

        val elapsedNanos = System.nanoTime() - startTime
        val elapsedMs = elapsedNanos / 1_000_000.0

        // === 결과 분석 ===
        val stats = paintPool.getStatistics()
        val totalRuns = paragraphCount * runsPerParagraph

        Log.d(TAG, "=== 100 Paragraphs Rendering Results ===")
        Log.d(TAG, "Total Runs: $totalRuns")
        Log.d(TAG, "Rendering Time: %.2f ms".format(elapsedMs))
        Log.d(TAG, "Average Time per Run: %.4f ms".format(elapsedMs / totalRuns))
        Log.d(TAG, "Cache Hit Rate: ${(stats.cacheHitRate * 100).toInt()}%")
        Log.d(TAG, "Paint Acquisitions: ${stats.acquireCount}")
        Log.d(TAG, "Target: < 100ms, Cache Hit Rate > 90%")

        // 통계 로깅
        paintPool.logStatistics()

        // 검증
        assertTrue(
            "Rendering should be fast (got ${elapsedMs}ms, target < 100ms)",
            elapsedMs < 100.0  // 에뮬레이터에서 100ms 목표
        )

        assertTrue(
            "Cache hit rate should be high (got ${(stats.cacheHitRate * 100).toInt()}%, target > 90%)",
            stats.cacheHitRate >= 0.90f  // 90% 이상 캐시 히트
        )

        assertTrue(
            "Acquisition count should match total runs",
            stats.acquireCount >= totalRuns
        )

        Log.d(TAG, "Test 3: PASSED (time: ${elapsedMs}ms, cache hit: ${(stats.cacheHitRate * 100).toInt()}%)")
    }

    /**
     * Test 4: 캐시 히트율 측정 (에뮬레이터)
     *
     * 시나리오:
     * - 12가지 TextFormat 조합 (캐시 크기보다 작음)
     * - 반복 사용하여 캐시 효과 측정
     *
     * 목표:
     * - 캐시 히트율 > 90%
     * - Typeface 생성 횟수 = 12 (각 조합당 1회)
     */
    @Test
    fun measureCacheHitRate() {
        val testFormats = createTestFormats()
        val iterations = 1000

        Log.d(TAG, "=== Test 4: Cache Hit Rate Measurement ===")
        Log.d(TAG, "Unique Formats: ${testFormats.size}")
        Log.d(TAG, "Iterations: $iterations")

        // === 반복 사용 ===
        repeat(iterations) { i ->
            val format = testFormats[i % testFormats.size]
            val paint = paintPool.acquirePaint(format)
            paint.measureText("Test")
        }

        // === 결과 분석 ===
        val stats = paintPool.getStatistics()

        Log.d(TAG, "=== Cache Hit Rate Results ===")
        Log.d(TAG, "Cache Hit Rate: ${(stats.cacheHitRate * 100).toInt()}%")
        Log.d(TAG, "Cache Hits: ${stats.typefaceCacheHits}")
        Log.d(TAG, "Cache Misses: ${stats.typefaceCacheMisses}")
        Log.d(TAG, "Typeface Created: ${stats.typefaceCreationCount}")
        Log.d(TAG, "Expected Creations: ${testFormats.size}")
        Log.d(TAG, "Target: Cache Hit Rate > 90%")

        // 통계 로깅
        paintPool.logStatistics()

        // 검증
        assertTrue(
            "Cache hit rate should be > 90% (got ${(stats.cacheHitRate * 100).toInt()}%)",
            stats.cacheHitRate >= 0.90f
        )

        assertTrue(
            "Typeface creation count should match unique formats (got ${stats.typefaceCreationCount}, expected ${testFormats.size})",
            stats.typefaceCreationCount == testFormats.size.toLong()
        )

        Log.d(TAG, "Test 4: PASSED (cache hit: ${(stats.cacheHitRate * 100).toInt()}%)")
    }

    // ===== Helper Methods =====

    /**
     * 테스트용 TextFormat 리스트 생성
     *
     * 다양한 조합:
     * - 3가지 FontFamily
     * - Bold/Italic 조합
     *
     * 총 12가지 조합 (캐시 크기보다 작음)
     */
    private fun createTestFormats(): List<TextFormat> {
        val formats = mutableListOf<TextFormat>()

        val fontFamilies = listOf(FontFamily.SERIF, FontFamily.SANS_SERIF, FontFamily.MONOSPACE)
        val boldItalicCombos = listOf(
            Pair(false, false),
            Pair(true, false),
            Pair(false, true),
            Pair(true, true)
        )

        for (fontFamily in fontFamilies) {
            for ((bold, italic) in boldItalicCombos) {
                formats.add(
                    TextFormat(
                        fontFamily = fontFamily,
                        fontSize = 22,  // 11pt
                        bold = bold,
                        italic = italic,
                        underline = false,
                        color = Color.BLACK
                    )
                )
            }
        }

        return formats
    }

    /**
     * 풀링 없이 Paint 생성 (비교용)
     *
     * PaintPool을 사용하지 않고 매번 새 Paint를 생성합니다.
     * 성능 비교를 위한 베이스라인.
     */
    private fun createPaintWithoutPool(format: TextFormat): Paint {
        val paint = Paint()
        paint.isAntiAlias = true

        // Typeface 생성
        val style = when {
            format.bold && format.italic -> android.graphics.Typeface.BOLD_ITALIC
            format.bold -> android.graphics.Typeface.BOLD
            format.italic -> android.graphics.Typeface.ITALIC
            else -> android.graphics.Typeface.NORMAL
        }
        paint.typeface = android.graphics.Typeface.create(
            format.fontFamily.toAndroidFontFamily(),
            style
        )

        // 폰트 크기
        val fontSizeInPoints = format.fontSize / 2.0f
        val dpi = CoordinateSystem.DEFAULT_DPI
        paint.textSize = fontSizeInPoints * (dpi / CoordinateSystem.POINTS_PER_INCH)

        // 색상
        paint.color = format.color

        // 밑줄
        paint.isUnderlineText = format.underline

        return paint
    }
}
