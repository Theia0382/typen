package com.starpiece.typen.document.layout.domain.testing

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.ElementPagePlacement
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.WallSlide
import com.starpiece.typen.document.PageBoundaryMetric
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement

/*
 * 레이아웃 엔진의 `internal` 중간 결과를 테스트에 읽기 전용으로 내준다 — 편집 엔진 · 줄바꿈 구현을 함께 돌리는 가드가 관측할 때
 * 쓴다. 제품 선언을 테스트 때문에 공개하지 않는다.
 */

/** 엔진이 캐시한 페이지 경계 — 아직 계산하지 않았으면 null. */
fun LayoutEngineImpl.cachedBoundaryMetric(pageId: PageId): PageBoundaryMetric? = metrics.getBoundaryMetric(pageId)

/** 벽 따라 미끄러짐의 이동 한도를 걸기 전 결과 — 인자는 [ElementPagePlacement.wallSlideDelta] 와 같다. */
fun wallSlideBeforeMoveLimit(
    dx: Long,
    dy: Long,
    reference: RectEMU,
    page: RectEMU,
    boundsAt: (Long, Long) -> RectEMU,
    previous: WallSlide?
): WallSlide = DefaultElementPagePlacement().wallSlideRule(Emu(dx), Emu(dy), reference, page, { x, y -> boundsAt(x.value, y.value) }, previous)
