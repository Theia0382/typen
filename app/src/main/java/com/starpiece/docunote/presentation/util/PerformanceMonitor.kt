package com.starpiece.docunote.presentation.util

import android.util.Log

/**
 * FPS 측정 및 프레임 타임 통계를 제공하는 성능 모니터링 클래스.
 *
 * 렌더링 레이어(TextLayer, SelectionLayer, CursorLayer, InkLayer)에서
 * 프레임별 렌더링 시간을 기록하고, FPS 및 프레임 타임 통계를 계산합니다.
 *
 * **사용 예시**:
 * ```kotlin
 * val monitor = PerformanceMonitor("TextLayer")
 *
 * Canvas(modifier) {
 *     drawIntoCanvas { canvas ->
 *         monitor.recordFrame()
 *         // 렌더링 로직
 *     }
 * }
 *
 * val stats = monitor.getFrameTimeStats()
 * Log.d(TAG, "FPS: ${monitor.getFPS()}, P99: ${stats.p99 / 1_000_000}ms")
 * ```
 *
 * @param tag 로그 태그 (레이어 식별용)
 */
class PerformanceMonitor(private val tag: String = "PerformanceMonitor") {

    /**
     * 프레임 시간 기록 리스트 (나노초 단위).
     * 최대 1000개 프레임 저장 (메모리 관리).
     */
    private val frameTimes = mutableListOf<Long>()

    /**
     * 이전 프레임 타임스탬프 (나노초 단위).
     * 0L이면 아직 프레임 기록 없음.
     */
    private var lastFrameTime = 0L

    /**
     * 최대 프레임 타임 기록 개수.
     * 1000개 이상 저장 시 오래된 데이터 제거.
     */
    private val maxFrameCount = 1000

    /**
     * 현재 프레임을 기록합니다.
     *
     * drawIntoCanvas 블록 시작 시 호출하여 프레임 간 시간 차이를 기록합니다.
     * 첫 번째 프레임은 기준점 설정만 수행하고 기록하지 않습니다.
     *
     * **호출 위치**:
     * ```kotlin
     * Canvas(modifier) {
     *     drawIntoCanvas { canvas ->
     *         performanceMonitor.recordFrame()  // 프레임 시작 시점
     *         // 렌더링 로직
     *     }
     * }
     * ```
     */
    fun recordFrame() {
        val currentTime = System.nanoTime()

        if (lastFrameTime != 0L) {
            val frameTime = currentTime - lastFrameTime
            frameTimes.add(frameTime)

            // 메모리 관리: 1000개 이상 시 오래된 데이터 제거
            if (frameTimes.size > maxFrameCount) {
                frameTimes.removeAt(0)
            }
        }

        lastFrameTime = currentTime
    }

    /**
     * 현재 평균 FPS를 계산합니다.
     *
     * @return 평균 FPS (frames per second). 기록된 프레임이 없으면 0.0 반환.
     *
     * **계산 방식**:
     * - 평균 프레임 타임 = frameTimes의 평균값 (나노초)
     * - FPS = 1,000,000,000 / 평균 프레임 타임
     *
     * **예시**:
     * - 평균 프레임 타임 8.3ms → 120 FPS
     * - 평균 프레임 타임 16.6ms → 60 FPS
     */
    fun getFPS(): Double {
        if (frameTimes.isEmpty()) return 0.0
        val avgFrameTime = frameTimes.average()
        return 1_000_000_000.0 / avgFrameTime
    }

    /**
     * 프레임 타임 통계를 반환합니다.
     *
     * @return FrameTimeStats (min, max, avg, p99 포함)
     *
     * **통계 항목**:
     * - min: 최소 프레임 타임 (나노초)
     * - max: 최대 프레임 타임 (나노초)
     * - avg: 평균 프레임 타임 (나노초)
     * - p99: 99 백분위 프레임 타임 (나노초) - 최악의 1% 제외한 최대값
     *
     * **P99의 의미**:
     * - 전체 프레임의 99%가 이 값 이하
     * - 성능 목표: P99 < 16.6ms (60Hz 최소 보장)
     */
    fun getFrameTimeStats(): FrameTimeStats {
        if (frameTimes.isEmpty()) {
            return FrameTimeStats(0L, 0L, 0L, 0L)
        }

        val sortedFrameTimes = frameTimes.sorted()
        val p99Index = (sortedFrameTimes.size * 0.99).toInt().coerceAtMost(sortedFrameTimes.size - 1)

        return FrameTimeStats(
            min = sortedFrameTimes.first(),
            max = sortedFrameTimes.last(),
            avg = frameTimes.average().toLong(),
            p99 = sortedFrameTimes[p99Index]
        )
    }

    /**
     * 기록된 프레임 데이터를 초기화합니다.
     *
     * 새로운 측정 시작 전에 이전 데이터를 제거할 때 사용합니다.
     */
    fun reset() {
        frameTimes.clear()
        lastFrameTime = 0L
    }

    /**
     * 현재 성능 통계를 로그로 출력합니다 (DEBUG 빌드 전용).
     *
     * @param enableWarning true일 경우 120Hz 미달 시 경고 로그 출력
     */
    fun logStats(enableWarning: Boolean = true) {
        val fps = getFPS()
        val stats = getFrameTimeStats()

        Log.d(tag, "Current FPS: ${"%.2f".format(fps)}, " +
                "Avg: ${"%.2f".format(stats.avg / 1_000_000.0)}ms, " +
                "P99: ${"%.2f".format(stats.p99 / 1_000_000.0)}ms")

        if (enableWarning && fps < 120.0) {
            Log.w(tag, "FPS below target: ${"%.2f".format(fps)} < 120Hz")
        }
    }
}

/**
 * 프레임 타임 통계 데이터 클래스.
 *
 * @property min 최소 프레임 타임 (나노초)
 * @property max 최대 프레임 타임 (나노초)
 * @property avg 평균 프레임 타임 (나노초)
 * @property p99 99 백분위 프레임 타임 (나노초)
 */
data class FrameTimeStats(
    val min: Long,
    val max: Long,
    val avg: Long,
    val p99: Long
)
