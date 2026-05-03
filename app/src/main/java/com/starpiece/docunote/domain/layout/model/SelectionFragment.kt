package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.PageId

/**
 * Selection 영역 단편 — LayoutEngine spec v0.3 §10.2 의 `resolveSelectionBounds` 결과 element.
 *
 * 한 Page 안에서 selection 의 시각적 영역들을 표현한다. selection 이 여러 Page 에 걸친 경우
 * `resolveSelectionBounds` 가 Page 별로 [SelectionFragment] 1 개씩 반환한다.
 * 한 Page 안에서도 selection 이 여러 line 에 걸친 경우 [rects] 가 line 별 사각형 list 가 된다.
 *
 * 본 타입은 본 Iteration 2 (DOCUNOTE-152) 에서 시그니처만 노출되며, 실 산출 책임은 후속
 * 이슈 (DOCUNOTE-153 cursor / Hit Test) 가 수행한다.
 *
 * @property pageId selection 단편이 속한 Page 의 식별자
 * @property rects selection 사각형 list (Page-local EMU 좌표, line 별 1 개). 빈 list 는
 *                해당 Page 안 selection 영역이 비어 있음 (Page 전체가 selection 시작/끝 사이의
 *                중간 PermanentPage 인 경우 전체 fit 영역 1 개 사각형으로 채움) 을 의미하지 않으며,
 *                실 호출자는 명시적으로 list size > 0 보장.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.resolveSelectionBounds
 */
data class SelectionFragment(
    val pageId: PageId,
    val rects: List<RectEMU>
)
