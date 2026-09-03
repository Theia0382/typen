package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.bottomCenter
import com.starpiece.docunote.domain.layout.model.topCenter

/**
 * page 귀속 rect — 텍스트 selection fragment 의 line rect 또는 caret rect.
 *
 * @property pageId rect 가 속한 page.
 * @property rect page-local EMU 좌표계의 rect.
 */
internal data class PageAnchoredRect(val pageId: PageId, val rect: RectEMU)

/**
 * page 귀속 점 — [textContextMenuAnchors] 가 산출하는 상·하 anchor 각각.
 *
 * @property pageId 점이 속한 page.
 * @property point page-local EMU 좌표계의 점.
 */
internal data class PageAnchoredPoint(val pageId: PageId, val point: PointEMU)

/**
 * 텍스트 context menu 상·하 anchor 의 세로 gap(EMU) — 약 2mm.
 *
 * 선택 element context menu 의 [com.starpiece.docunote.domain.layout.model.HandlePosition.ROTATION_HANDLE_OFFSET]
 * (5mm)을 재사용하지 않는다 — 텍스트 selection/caret 에는 회전 핸들이 존재하지 않아 그 상수가
 * 표현하는 "회전 핸들과 겹치지 않는 최소 거리" 의 근거가 성립하지 않는다.
 */
internal const val TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU: Long = 72_000L

/**
 * 문서 순서 rect 목록으로부터 텍스트 context menu 의 (상단 anchor, 하단 anchor) 쌍을 산출한다.
 *
 * [rects] 는 호출부가 문서 순서(`Document.pages` 순 · line 순)로 공급한다 — 첫 원소가 최상단
 * fragment, 마지막 원소가 최하단 fragment 다. 반환된 상단 anchor 는 첫 원소의 rect 상단 중앙에서
 * [TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU] 만큼 위로, 하단 anchor 는 마지막 원소의 rect 하단 중앙에서
 * 같은 간격만큼 아래로 물러난 점이다 — 각 anchor 의 `pageId` 는 그 anchor 를 낳은 원소의
 * `pageId` 를 그대로 승계한다(상·하 anchor 가 서로 다른 page 에 속할 수 있음).
 *
 * 선택 fragment 경로(다중 rect, 선택 영역 전체)와 caret 경로(단일 rect, 영-길이 selection)가
 * 이 한 함수로 수렴한다(D2=C) — 두 경로 모두 "page 귀속 rect 목록" 이라는 같은 입력 모양으로
 * 정규화되므로 anchor 정의가 종류에 따라 갈리지 않는다.
 *
 * editor Spec §24.4 — "anchor 2공급 종류 단일 산식" 조항의 구현(anchor 정의 ·
 * [com.starpiece.docunote.presentation.compose.screens.components.AnchoredContextMenuPopup]
 * 3분할 중 1).
 *
 * @param rects 문서 순서의 page 귀속 rect 목록. 비어 있으면 메뉴를 표출할 anchor 가 없다는
 *   뜻이며 `null` 을 반환한다.
 * @return `(상단 anchor, 하단 anchor)` — 둘 다 page-local EMU. [rects] 가 비어 있으면 `null`.
 */
internal fun textContextMenuAnchors(rects: List<PageAnchoredRect>): Pair<PageAnchoredPoint, PageAnchoredPoint>? =
    rects.firstOrNull()?.let { first ->
        val last = rects.last()
        PageAnchoredPoint(first.pageId, first.rect.topCenter.offset(0L, -TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU)) to
            PageAnchoredPoint(last.pageId, last.rect.bottomCenter.offset(0L, TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU))
    }
