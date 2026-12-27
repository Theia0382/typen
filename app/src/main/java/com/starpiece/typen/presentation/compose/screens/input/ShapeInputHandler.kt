package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.gesture.FingerPenTouch
import com.starpiece.typen.presentation.rendering.PageLocalHit

/**
 * 도형 그리기 — 첫 점의 페이지가 도형을 소유하고, 끝점은 그 페이지 기준 page-local EMU 다.
 *
 * 끝점은 자르지 않고 넘긴다. 페이지 변과 선 잉크 돌출량에 맞춰 자르는 일은 [ShapeViewModel.updateDrawing] 이 하고, 막힌 변을 재려면 자르기
 * 전 포인터가 필요하다. 소유 페이지를 찾지 못한 프레임만 건너뛴다. 최소 크기 검증과 문서 반영은 [ShapeViewModel.commitShape] 가 한다.
 *
 * 취소해도 도형 도구는 골라진 채로 남는다. 손가락 판정은 없다 — 도형 도구에서 손가락은 언제나 그린다.
 */
internal class ShapeInputHandler(
    private val mapping: ScreenPageMapping,
    private val shape: ShapeViewModel
) : DrawingHandler {
    override val log = DrawingLogText(
        path = "runShapePath",
        gate = "runShapePath",
        yielded = "mid-drawing",
        cancelled = "cancelDrawing"
    )

    /** 그리는 중인 도형 — [start] 마다 새로 만든다. */
    private class Drawing(val owner: PageId)

    private lateinit var drawing: Drawing

    override fun start(hit: PageLocalHit, sample: DrawingSample, undecided: Boolean) {
        drawing = Drawing(owner = hit.pageId)
        shape.startDrawing(hit.pageId, hit.point)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "runShapePath startDrawing: ownerPageId=${hit.pageId.raw}, pageLocalEMU=(${hit.point.x}, ${hit.point.y})"
            )
        }
    }

    override fun move(sample: DrawingSample) {
        mapping.ownerLocalAt(sample.pos, drawing.owner)?.let { shape.updateDrawing(it) }
    }

    override fun release(sample: DrawingSample, verdict: FingerPenTouch.Verdict?) {
        shape.commitShape()
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(INPUT_LOG_TAG, "runShapePath commitShape: ownerPageId=${drawing.owner.raw}")
        }
    }

    /** 판정이 없어 불리지 않는다. 불리면 그리던 도형을 거두고 나머지를 엔진에 넘긴다. */
    override fun longPress(): LongPressEnd {
        withdraw()
        return LongPressEnd.HandToEngine
    }

    override fun withdraw() = cancel()

    /** 그리던 도형을 거둔다. 그리는 중이 아니면 아무 일도 하지 않는다. */
    override fun cancel() = shape.cancelDrawing()
}
