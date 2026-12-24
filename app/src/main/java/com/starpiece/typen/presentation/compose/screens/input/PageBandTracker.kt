package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.geometry.PointEMU

/**
 * 끄는 동안 포인터가 다른 페이지의 band 로 넘어간 순간을 알아낸다 — 단일 element 이동과 올가미 묶음 이동이 함께 쓴다.
 *
 * **판정 기준이 element 중심이 아니라 포인터인 이유**: 이동은 소유 페이지 사각형 안으로 제한되므로 페이지보다 작은 element 의 중심은
 * 페이지 경계를 넘을 수 없다 — 중심 기준이면 페이지 전환이 일어나지 않는다.
 *
 * **"바뀌는 순간" 인 이유**: 포인터 band 와 소유 페이지를 매 프레임 비교하지 않는다. 선택된 element 는 소유 페이지 밖으로 돌출한
 * 부분을 다시 잡을 수 있고, 그 비교는 포인터가 아무 경계도 넘지 않았는데 첫 프레임에 페이지를 옮긴다.
 *
 * @param start 잡은 지점의 band. 문서 밖으로 돌출한 핸들을 잡았으면 가까운 끝 페이지다. 빈 문서면 null.
 */
internal class PageBandTracker(private val mapping: ScreenPageMapping, start: PageId?) {
    private var band: PageId? = start

    /**
     * [pointerGlobal](content-global EMU) 의 band 로 기준을 갱신한다. band 가 직전 프레임과 달라졌고 [currentOwner] 와도 다르면 새
     * 소유 페이지와 원점 차 `origin(currentOwner) − origin(새 band)` 를 돌려준다. 그 밖(그대로 · 첫 관측 · 소유 페이지로 돌아옴 ·
     * 원점을 못 구함)은 null.
     */
    fun switchedTo(pointerGlobal: PointEMU, currentOwner: PageId?): Pair<PageId, PointEMU>? {
        val newBand = mapping.pageBandOf(pointerGlobal) ?: return null
        val previousBand = band
        band = newBand
        if (previousBand == null || newBand == previousBand) return null

        val oldOwner = currentOwner ?: return null
        if (newBand == oldOwner) return null
        val delta = mapping.originDelta(oldOwner, newBand) ?: return null
        return newBand to delta
    }
}
