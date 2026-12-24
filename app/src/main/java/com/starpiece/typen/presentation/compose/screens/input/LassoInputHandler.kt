package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.presentation.gesture.HitTarget

/**
 * 올가미로 고른 묶음의 조작 — 끌기와 메뉴.
 *
 * @param onSelectionChanging 묶음을 잡기 직전 — 편집형 칸의 편집을 확정한다.
 */
internal class LassoInputHandler(
    private val mapping: ScreenPageMapping,
    private val lasso: LassoSelectionController,
    private val onSelectionChanging: () -> Unit
) {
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
