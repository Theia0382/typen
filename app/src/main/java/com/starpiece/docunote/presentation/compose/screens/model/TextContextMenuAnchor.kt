package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.CoordinateSystem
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
data class PageAnchoredPoint(val pageId: PageId, val point: PointEMU)

/**
 * 텍스트 context menu 상·하 anchor 의 세로 gap(EMU) — 약 2mm.
 *
 * 선택 element context menu 의 [com.starpiece.docunote.domain.layout.model.HandlePosition.ROTATION_HANDLE_OFFSET]
 * (5mm)을 재사용하지 않는다 — 텍스트 selection/caret 에는 회전 핸들이 존재하지 않아 그 상수가
 * 표현하는 "회전 핸들과 겹치지 않는 최소 거리" 의 근거가 성립하지 않는다.
 */
internal const val TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU: Long = 72_000L

/**
 * 선택 핸들 위로 메뉴가 뒤집혀(flip) 놓일 때 핸들 시각 하단과 메뉴 상단 사이에 남기는 여유(dp).
 *
 * 핸들 시각 지름([SelectionHandleMetrics.HANDLE_SIZE_DP])에 더해지는 순수 여백이다 — 핸들의 물방울
 * 하단 곡선과 메뉴 카드 상단 모서리가 맞닿아 보이지 않게 하는 시각 여유이며, 핸들 hit 반경
 * ([SelectionHandleMetrics.HIT_RADIUS_DP])을 전부 비우는 값은 아니다.
 */
internal const val TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_MARGIN_DP: Int = 4

/**
 * 비-collapsed selection 메뉴의 **하단 anchor 에만** 더하는 핸들 여유(dp) — 핸들 시각 지름 + 여백.
 *
 * 선택 핸들은 마지막 rect 의 하단 모서리에서 아래로 [SelectionHandleMetrics.HANDLE_SIZE_DP] 만큼
 * 화면 dp 로 드리우므로(배율 무관), 하단 anchor 가 rect 하단에서 [TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU]
 * 만큼만 떨어져 있으면 메뉴가 뒤집혀 놓이는 배치에서 Popup window 가 핸들 위를 덮어 핸들 위 첫
 * down 을 Popup 이 소비한다. 이 값만큼 하단 anchor 를 더 내리면 뒤집힌 메뉴의 상단이 핸들 시각
 * 하단 아래에 놓인다. 상단 anchor 는 무관하다 — 핸들은 하이라이트 아래에만 드리우므로 위쪽
 * 배치와는 겹치지 않는다. caret 메뉴에는 핸들이 없으므로 이 여유를 더하지 않는다.
 *
 * 단위가 dp 인 이유: 핸들이 화면 dp 로 고정 크기라 여유도 화면 dp 로 고정이어야 어느 배율에서도
 * 겹치지 않는다. EMU 상수로 두면 배율에 비례해 줄어들거나 늘어나 축소 배율에서는 다시 겹치고
 * 확대 배율에서는 메뉴가 선택에서 멀어진다. page-local EMU 환산은
 * [textContextMenuBottomClearanceEmu] 가 표시 시점 배율로 수행한다.
 */
internal const val TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_DP: Int =
    SelectionHandleMetrics.HANDLE_SIZE_DP + TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_MARGIN_DP

/**
 * 화면 px 로 주어진 하단 anchor 여유를 표시 시점 배율의 page-local EMU 길이로 환산한다.
 *
 * 화면 px 길이 ÷ [scale] = content px 길이(zoom 을 벗겨낸 길이)이며, 그 값을
 * [CoordinateSystem.pixelToEMU] 로 EMU 화한다 — 점 좌표의 역변환이 아니라 **길이**의 환산이므로
 * viewport offset·transformOrigin 항은 개입하지 않는다. 결과 EMU 를 anchor 에 더해 같은 배율로
 * 다시 화면에 정변환하면 정확히 [clearanceScreenPx] 만큼 내려간 점이 되므로, 여유는 배율과 무관하게
 * 화면에서 일정하다.
 *
 * @param clearanceScreenPx 화면 px 여유(호출부가 [TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_DP] 를 자기
 *   `Density` 로 환산한 값).
 * @param scale 표시 시점 viewport 배율(> 0).
 * @param dpi 화면 DPI(`DpiConstants.densityToDpi`).
 * @return page-local EMU 길이(양수, 버림).
 * @throws IllegalArgumentException [scale] 이 0 이하이거나 [dpi] 가 유효 범위 밖이면.
 */
internal fun textContextMenuBottomClearanceEmu(clearanceScreenPx: Float, scale: Float, dpi: Float): Long {
    require(scale > 0f) { "scale must be positive: $scale" }
    return CoordinateSystem.pixelToEMU(clearanceScreenPx / scale, dpi)
}

/**
 * 문서 순서 rect 목록으로부터 텍스트 context menu 의 (상단 anchor, 하단 anchor) 쌍을 산출한다.
 *
 * [rects] 는 호출부가 문서 순서(`Document.pages` 순 · line 순)로 공급한다 — 첫 원소가 최상단
 * fragment, 마지막 원소가 최하단 fragment 다. 반환된 상단 anchor 는 첫 원소의 rect 상단 중앙에서
 * [TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU] 만큼 위로, 하단 anchor 는 마지막 원소의 rect 하단 중앙에서
 * 같은 간격에 [bottomClearanceEmu] 를 더한 만큼 아래로 물러난 점이다 — 각 anchor 의 `pageId` 는
 * 그 anchor 를 낳은 원소의 `pageId` 를 그대로 승계한다(상·하 anchor 가 서로 다른 page 에 속할 수
 * 있음). [bottomClearanceEmu] 는 하단 anchor 에만 작용한다 — 상단 anchor 산식은 이 인자와 무관하다.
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
 * @param bottomClearanceEmu 하단 anchor 에 추가로 더하는 page-local EMU 길이(≥ 0). 비-collapsed
 *   selection 메뉴는 호출부가 [TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_DP] 를
 *   [textContextMenuBottomClearanceEmu] 로 환산해 넘기고, caret 메뉴(핸들 없음)는 `0` 을 넘긴다.
 *   기본값을 두지 않는다 — 배선 누락이 컴파일을 통과해 핸들 겹침이 조용히 되살아나는 것을 막는다.
 * @return `(상단 anchor, 하단 anchor)` — 둘 다 page-local EMU. [rects] 가 비어 있으면 `null`.
 * @throws IllegalArgumentException [bottomClearanceEmu] 가 음수면.
 */
internal fun textContextMenuAnchors(
    rects: List<PageAnchoredRect>,
    bottomClearanceEmu: Long
): Pair<PageAnchoredPoint, PageAnchoredPoint>? {
    require(bottomClearanceEmu >= 0L) { "bottomClearanceEmu must be non-negative: $bottomClearanceEmu" }
    return rects.firstOrNull()?.let { first ->
        val last = rects.last()
        PageAnchoredPoint(first.pageId, first.rect.topCenter.offset(0L, -TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU)) to
            PageAnchoredPoint(
                last.pageId,
                last.rect.bottomCenter.offset(0L, TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU + bottomClearanceEmu)
            )
    }
}
