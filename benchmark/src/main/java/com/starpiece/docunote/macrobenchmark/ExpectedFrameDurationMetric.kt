package com.starpiece.docunote.macrobenchmark

import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.TraceMetric
import androidx.benchmark.traceprocessor.TraceProcessor
import kotlin.math.ceil

/**
 * 측정 중 화면 주기 — 대상 앱 프레임의 기대 길이(Perfetto FrameTimeline `expected_frame_timeline_slice` 의 `dur`) P95(ms)를
 * 회차마다 [NAME] 으로 낸다.
 *
 * `frameOverrunMs` 의 데드라인은 그 순간의 화면 주기라, 패널이 120 Hz 아래로 내려간 프레임에서는 overrun ≤ 0 이 120 Hz
 * 달성을 뜻하지 않는다. 그래서 프레임 판정의 전제(측정 중 120 Hz 유지)를 같은 trace 에서 잰다. 120 Hz 면 약 8.33,
 * 60 Hz 프레임이 5 % 넘게 섞이면 P95 가 16.67 로 올라간다. 판정 구간은 보고 도구(`tools/frame_report.py`)가 정한다.
 * 대상 앱 프레임이 trace 에 없으면 측정값을 내지 않는다(보고 도구가 "프레임 없음"으로 본다).
 */
@OptIn(ExperimentalMetricApi::class)
internal class ExpectedFrameDurationMetric : TraceMetric() {
    override fun getMeasurements(
        captureInfo: Metric.CaptureInfo,
        traceSession: TraceProcessor.Session,
    ): List<Metric.Measurement> {
        val durationsMs = traceSession.query(
            """
            SELECT s.dur AS dur FROM expected_frame_timeline_slice s
            JOIN process p USING (upid)
            WHERE p.name LIKE '${captureInfo.targetPackageName}%'
            """.trimIndent()
        ).map { it.long("dur") / NS_PER_MS }.sorted().toList()
        if (durationsMs.isEmpty()) return emptyList()
        return listOf(Metric.Measurement(NAME, percentile95(durationsMs)))
    }

    companion object {
        const val NAME = "expectedFrameDurationMs"
        private const val NS_PER_MS = 1_000_000.0

        /** 정렬된 값의 P95 — 최근접 순위(nearest-rank): ⌈0.95 · n⌉ 번째 값. */
        internal fun percentile95(sorted: List<Double>): Double = sorted[ceil(0.95 * sorted.size).toInt() - 1]
    }
}
