package com.starpiece.docunote.macrobenchmark

import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.TraceMetric
import androidx.benchmark.traceprocessor.TraceProcessor

/**
 * 정지 유휴 시나리오의 프레임 수 — 대상 앱의 Perfetto FrameTimeline 실제 프레임 슬라이스(`actual_frame_timeline_slice`)
 * 수를 회차마다 `frameCount` 로 낸다.
 *
 * `FrameTimingMetric` 은 측정 창에 프레임이 하나도 없으면 예외로 측정을 멈춘다("At least one result is necessary,
 * 0 found"). 무효화가 없는 정지 유휴는 프레임 0 이 정상 결과라, 그 시나리오만 이 지표로 프레임 수를 0 까지 기록한다.
 * 이름을 `FrameTimingMetric` 의 프레임 수와 같게 두어 보고 도구(`tools/frame_report.py`)가 같은 키로 읽는다.
 */
@OptIn(ExperimentalMetricApi::class)
internal class IdleFrameCountMetric : TraceMetric() {
    override fun getMeasurements(
        captureInfo: Metric.CaptureInfo,
        traceSession: TraceProcessor.Session,
    ): List<Metric.Measurement> {
        val count = traceSession.query(
            """
            SELECT COUNT(*) AS n FROM actual_frame_timeline_slice s
            JOIN process p USING (upid)
            WHERE p.name LIKE '${captureInfo.targetPackageName}%'
            """.trimIndent()
        ).first().long("n")
        return listOf(Metric.Measurement(NAME, count.toDouble()))
    }

    companion object {
        const val NAME = "frameCount"
    }
}
