package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.domain.handwriting.model.StrokePoint
import com.starpiece.typen.presentation.gesture.FingerPenTouch
import com.starpiece.typen.presentation.logging.AndroidLogger
import com.starpiece.typen.presentation.rendering.PageLocalHit

/**
 * 획 그리기 — 펜 · 필압 펜 · 형광펜.
 *
 * 획은 첫 점의 페이지가 소유하고, 모든 점은 그 페이지 기준 page-local EMU 로 자르지 않고 쌓는다(ADR-0010). 페이지 밖 · 문서 밖을 지나는
 * 구간도 남아 획 모양이 이어지고, 표시만 소유 페이지 사각형으로 잘린다. 소유 페이지를 찾지 못한 프레임만 건너뛴다.
 *
 * 손가락도 첫 down 부터 바로 그린다. 판정이 tap · long-press 로 나면 그리던 획을 거둔다.
 *
 * @param config 확정할 획의 펜 종류 · 색 · 굵기.
 */
internal class PenInputHandler(
    private val mapping: ScreenPageMapping,
    private val handwriting: HandwritingViewModel,
    private val config: PenConfig
) : DrawingHandler {
    override val log = DrawingLogText(
        path = "runStrokePath",
        gate = "runStrokePath penType=${config.penType}",
        yielded = "mid-stroke",
        cancelled = "cancelLiveStroke"
    )

    /** 그리는 중인 획 — [start] 마다 새로 만든다. */
    private class Drawing(val owner: PageId, var lastPressure: Float)

    private lateinit var drawing: Drawing

    override fun start(hit: PageLocalHit, sample: DrawingSample, undecided: Boolean) {
        val pressure = strokePressure(sample)
        drawing = Drawing(owner = hit.pageId, lastPressure = pressure)
        handwriting.startLiveStroke(
            ownerPageId = hit.pageId,
            point = StrokePoint(x = hit.point.x, y = hit.point.y, pressure = pressure)
        )
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "runStrokePath startLiveStroke: pageId=${hit.pageId.raw}, pageLocalEMU=(${hit.point.x}, ${hit.point.y})"
            )
        }
    }

    override fun move(sample: DrawingSample) {
        drawing.lastPressure = strokePressure(sample)
        appendPoint(sample)
    }

    /**
     * 확정. 판정이 점이면 손 뗀 자리를 마지막 점으로 더한다 — 멈춰 있는 동안 프레임이 없었으면 점이 하나뿐이라 확정에서 버려진다. 필압은
     * 직전 점의 것을 쓴다(손 뗌 프레임의 필압은 0 일 수 있다).
     */
    override fun release(sample: DrawingSample, verdict: FingerPenTouch.Verdict?) {
        if (verdict == FingerPenTouch.Verdict.DOT) appendPoint(sample)
        handwriting.endLiveStroke(penType = config.penType, color = config.color, baseWidth = config.baseWidth)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "runStrokePath endLiveStroke: ownerPageId=${drawing.owner.raw}, penType=${config.penType}"
            )
        }
    }

    override fun longPress(): LongPressEnd {
        withdraw()
        return LongPressEnd.HandToEngine
    }

    override fun withdraw() = handwriting.withdrawLiveStroke()

    /** 그리던 획을 거둔다. 그리는 중이 아니면 아무 일도 하지 않는다. */
    override fun cancel() = handwriting.cancelLiveStroke()

    private fun appendPoint(sample: DrawingSample) {
        val local = mapping.ownerLocalAt(sample.pos, drawing.owner) ?: return
        handwriting.continueLiveStroke(StrokePoint(x = local.x, y = local.y, pressure = drawing.lastPressure))
    }

    private fun strokePressure(sample: DrawingSample): Float = sample.pressure.coerceIn(0.0f, 1.0f)
}
