package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.element.LassoKind
import com.starpiece.typen.application.viewmodel.element.LassoPathState
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.gesture.FingerPenTouch
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.document.Emu

/**
 * 올가미 — 경로를 그려 고르기와, 고른 묶음의 끌기 · 메뉴.
 *
 * 경로는 첫 점의 페이지가 소유하고, 점은 그 페이지 기준 page-local EMU 로 자르지 않고 쌓는다. 페이지 밖으로 이어 그릴 수 있다. 잉크를
 * 남기지 않으므로 이동은 시작 창을 닫지 않는다.
 *
 * 작은 올가미는 탭과 같다 — 고르지 않고 선택을 모두 푼다. 화면 px 경로 길이가 touch slop 이하이거나, 손가락 판정이 tap · 점이면 작은
 * 올가미다. 페이지 밖에서 시작해도 선택을 모두 푼다.
 *
 * @param kinds 손을 뗄 때 읽는 종류 필터.
 * @param touchSlop 작은 올가미의 경로 길이 한도(화면 px).
 * @param onLongPress 손가락의 정지 long-press — 소유 페이지와 첫 점(page-local EMU).
 * @param onSelectionChanging 묶음을 잡기 직전 — 편집형 칸의 편집을 확정한다. 경로를 그리기 전의 확정은 진입 분기가 한다.
 */
internal class LassoInputHandler(
    private val mapping: ScreenPageMapping,
    private val lasso: LassoSelectionController,
    private val kinds: () -> Set<LassoKind>,
    private val touchSlop: Px,
    private val onLongPress: (PageId, PointEMU) -> Unit,
    private val onSelectionChanging: () -> Unit
) : DrawingHandler {
    override val log = DrawingLogText(path = "runLassoPath", gate = "runLassoPath", yielded = null, cancelled = null)
    override val moveClosesWindow: Boolean get() = false
    override val outsideStart: OutsideStart get() = OutsideStart.DeferForTwoFingers
    override val tapGoesToEngine: Boolean get() = false

    /**
     * 그리는 중인 경로 — [start] 마다 새로 만든다.
     *
     * @property lastPos 직전 프레임의 화면 px 위치.
     * @property lengthPx 화면 px 경로 길이.
     */
    private class Drawing(val owner: PageId, val first: PointEMU, var lastPos: PointPx) {
        val points = mutableListOf(first)
        var lengthPx = Px(0f)
    }

    private lateinit var drawing: Drawing

    override fun start(hit: PageLocalHit, sample: DrawingSample, undecided: Boolean) {
        drawing = Drawing(owner = hit.pageId, first = hit.point, lastPos = sample.pos)
        showPath()
    }

    override fun move(sample: DrawingSample) {
        mapping.ownerLocalAt(sample.pos, drawing.owner)?.let {
            drawing.points += it
            showPath()
        }
        drawing.lengthPx += sample.pos.distanceTo(drawing.lastPos)
        drawing.lastPos = sample.pos
    }

    override fun release(sample: DrawingSample, verdict: FingerPenTouch.Verdict?) {
        cancel()
        val small = verdict == FingerPenTouch.Verdict.TAP || verdict == FingerPenTouch.Verdict.DOT || drawing.lengthPx.value <= touchSlop.value
        if (small) {
            lasso.selectNothing()
            return
        }
        val outcome = lasso.selectByLasso(drawing.owner, drawing.points, kinds())
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "runLassoPath select: owner=${drawing.owner.raw} points=${drawing.points.size} " +
                    "lengthPx=${drawing.lengthPx} outcome=$outcome"
            )
        }
    }

    /** 메뉴를 요청한다. 손을 뗄 때까지의 나머지 끌기는 아무것도 하지 않는다. */
    override fun longPress(): LongPressEnd {
        cancel()
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(INPUT_LOG_TAG, "runLassoPath long-press: owner=${drawing.owner.raw} point=${drawing.first}")
        }
        onLongPress(drawing.owner, drawing.first)
        return LongPressEnd.AbsorbRest
    }

    override fun withdraw() = cancel()

    /** 그리던 경로를 거둔다. 아무것도 고르지 않고 선택도 그대로다. */
    override fun cancel() = lasso.updateLassoPath(null)

    override fun startedOutside() = lasso.selectNothing()

    /** 묶음 잡기 — 이동을 시작한다. 잡은 지점은 단일 element 와 같은 content-global EMU 다. */
    fun grabBundle(hit: HitTarget.Bundle): ManipulationTarget {
        onSelectionChanging()
        val grabGlobal = mapping.contentGlobalOf(hit.grabBase.pageId, hit.grabBase.point)
        val band = PageBandTracker(mapping, start = mapping.pageBandOf(grabGlobal))
        lasso.beginMove()
        return BundleDrag(mapping, lasso, grabGlobal, band)
    }

    /** 묶음 위 손가락의 손 뗌 · long-press — 메뉴를 (다시) 띄운다. */
    fun requestMenu() = lasso.requestMenu()

    private fun showPath() = lasso.updateLassoPath(LassoPathState(drawing.owner, drawing.points.toList()))
}

/** 묶음을 끄는 중 — 잡은 지점부터의 누적 변위로 옮기고, 포인터가 다른 페이지로 넘어간 순간 소유 페이지를 옮긴다. */
private class BundleDrag(
    private val mapping: ScreenPageMapping,
    private val lasso: LassoSelectionController,
    private val grabHit: PointEMU,
    private val band: PageBandTracker
) : ManipulationTarget {
    override fun dragTo(pos: PointPx, rotationSnap: Boolean) {
        val curHit = mapping.contentGlobalAt(pos) ?: return
        lasso.moveBy(curHit.x - grabHit.x, curHit.y - grabHit.y)
        band.switchedTo(curHit, lasso.movePreview.value?.ownerPageId)?.let { (newOwner, delta) ->
            lasso.rebaseOwner(newOwner, delta.x, delta.y)
        }
    }

    override fun release() = lasso.finishMove()

    override fun cancel() = lasso.cancelMove()
}
