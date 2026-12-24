package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.domain.layout.model.PointPx

/**
 * 이미지 배치 모드의 고스트 끌기.
 *
 * @param onGhost 고스트 갱신 — (고스트 페이지, 그 페이지 기준 page-local 중심점).
 * @param onGhostClear 고스트만 거둔다. 배치 모드는 유지된다.
 * @param onCommit 배치 확정 — 떼는 순간의 (고스트 페이지, 중심점).
 */
internal class PlacementInputHandler(
    private val mapping: ScreenPageMapping,
    private val onGhost: (PageId, PointEMU) -> Unit,
    private val onGhostClear: () -> Unit,
    private val onCommit: (PageId, PointEMU) -> Unit
) {
    /** 누르기 — 페이지 사각형 안이면 고스트를 띄우고, 밖이면 이 gesture 전체를 비활성으로 둔다. */
    fun start(pos: PointPx, session: PlacementGestureSession) {
        session.start(startPoint(pos))?.let { onGhost(it.pageId, it.point) }
    }

    fun move(pos: PointPx, session: PlacementGestureSession) {
        val point = if (session.active) movePoint(pos) else null
        session.move(point)?.let { onGhost(it.pageId, it.point) }
    }

    fun end(session: PlacementGestureSession) {
        session.end()?.let { onCommit(it.pageId, it.point) }
    }

    /** 고스트만 거둔다. 비활성이면 아무 일도 하지 않으므로 여러 번 불러도 된다. */
    fun cancel(session: PlacementGestureSession) {
        if (session.cancel()) onGhostClear()
    }

    /**
     * 배치 누르기의 시작 점 — 누른 곳이 페이지 사각형 안이면 그 페이지와 page-local 점, 밖이면 null.
     *
     * 문서 밖인지는 [ScreenPageMapping.pageLocalAt] 의 null 이, 페이지 사이 간격 · 교차축 회색은
     * [ScreenPageMapping.isOutsidePageRect] 가 가린다 — 그리기 시작 게이트와 같은 판정이다.
     */
    fun startPoint(pos: PointPx): PlacementPoint? {
        val hit = mapping.pageLocalAt(pos) ?: return null
        return if (mapping.isOutsidePageRect(pos, hit)) null else PlacementPoint(hit.pageId, hit.point)
    }

    /**
     * 배치 끌기의 점 — 포인터가 놓인 주축 band 의 페이지(문서 주축 범위 밖이면 가까운 끝 페이지)와 그
     * 페이지 기준 무절단 page-local 점. 빈 문서거나 그 페이지를 찾지 못하면 null(그 프레임을 건너뛴다).
     *
     * 페이지는 element 이동이 쓰는 [ScreenPageMapping.pageBandOf] 로 고른다 — "문서 밖 포인터는 가까운 끝 페이지" 규칙
     * (ADR-0172)을 두 곳에 두지 않는다. 점은 자르지 않고 낸다 — 교차축 회색이나 문서 밖에서도 벗어난 축만 배치 산식이 페이지 변에
     * 붙이고 다른 축은 포인터를 따른다.
     */
    fun movePoint(pos: PointPx): PlacementPoint? {
        val pointerGlobal = mapping.contentGlobalAt(pos) ?: return null
        val pageId = mapping.pageBandOf(pointerGlobal) ?: return null
        val point = mapping.ownerLocalAt(pos, pageId) ?: return null
        return PlacementPoint(pageId, point)
    }
}
