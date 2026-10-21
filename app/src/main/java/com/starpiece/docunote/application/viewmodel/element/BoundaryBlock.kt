package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PageSides
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 조작이 페이지 벽에 막힌 상태 — 편집 화면 경계 막힘 하이라이트의 입력.
 *
 * 도형 · 이미지 조작([ElementTransformController.boundaryBlock]), 올가미 묶음 이동([LassoSelectionController.boundaryBlock]),
 * 도형 그리기 끝점(`ShapeViewModel.drawingBoundaryBlock`)이 막힌 동안 이 값을 내고, 막히지 않으면 null 이다. 막힌 변 판정은
 * `ElementPagePlacement` 가 하고(포인터를 그대로 따른 후보가 넘는 벽의 변), 이 값은 그 결과를 어느 페이지 위 어디에 그릴지와
 * 묶는다.
 *
 * @property pageId 막은 페이지 — 조작 중 owner 페이지(이동 중 페이지가 바뀌면 새 페이지).
 * @property sides 막힌 변 — 비어 있지 않다.
 * @property contactBounds 접촉 경계 — 지금 보이는 결과의 잉크 경계([pageId] page-local EMU). 막힌 변 위 접촉 구간은 이 경계를
 *   그 변 방향으로 투영해 페이지 변 길이로 자른 구간이다. 결과가 벽을 따라 미끄러지면 프레임마다 바뀐다.
 */
data class BoundaryBlock(val pageId: PageId, val sides: PageSides, val contactBounds: RectEMU)
