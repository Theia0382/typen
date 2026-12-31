package com.starpiece.typen.presentation.compose.screens.model

import com.starpiece.typen.core.document.OverlayReorder

/**
 * 선택 element (도형 / 이미지) context menu 가 노출하는 액션 모델.
 *
 * 선택된 element 위 long-press 로 떠오르는 context menu 의 항목을 표현한다. 잘라내기 ([Cut]) · 복사 ([Copy]) ·
 * 삭제 ([Delete]) 는 도형 / 이미지 공통 항목이며(잘라내기 · 복사는 element 클립보드 경로 — 앱 안 문서 사이에 붙인다), 자르기
 * ([Crop]) 는 이미지 전용 보조 진입 항목이다 (호출부가 이미지 선택 시에만 목록에 포함). [BringToFront] / [BringForward] /
 * [SendBackward] / [SendToBack] 은 겹침 층 순서 조정 4항목으로, 도형 / 이미지 공통이며 대상의 [OverlayReorder] 로 매핑된다
 * ([toOverlayReorder]). 복제 (duplicate — 클립보드를 거치지 않는 즉시 사본) · 스타일 (style) 은 본 메뉴에 포함하지 않는다.
 *
 * 텍스트 selection 용 메뉴 액션과는 별개의 모델로, 양자는 서로 다른 도메인 (선택 element vs
 * 텍스트 selection) 을 다루므로 재활용하지 않는다 (SRP — 단일 책임).
 */
enum class SelectedElementMenuAction {

    /** 잘라내기 — element 클립보드에 넣은 뒤(복사 성공 뒤) 삭제와 같은 경로로 지운다. */
    Cut,

    /** 복사 — element 클립보드에 넣는다. */
    Copy,

    /**
     * 이미지 crop 편집 진입 — CROPPING mode 로 전환 (이미지 전용 보조 진입).
     *
     * 기본 진입은 INSERT 탭 패널의 crop 토글이며, 본 항목은 long-press context menu 를 통한 보조
     * 경로다. 호출부는 이미지 선택 context menu 에만 본 항목을 포함한다 (도형에는 노출하지 않음).
     */
    Crop,

    /**
     * "맨 앞으로" — 대상을 같은 겹침 층의 맨 위(합성 순서상 층 안 마지막)로 올린다
     * ([OverlayReorder.TO_FRONT]).
     */
    BringToFront,

    /**
     * "앞으로" — 대상을 같은 겹침 층 안에서 바로 위 이웃 위로 한 칸 올린다 ([OverlayReorder.FORWARD]).
     */
    BringForward,

    /**
     * "뒤로" — 대상을 같은 겹침 층 안에서 바로 아래 이웃 아래로 한 칸 내린다 ([OverlayReorder.BACKWARD]).
     */
    SendBackward,

    /**
     * "맨 뒤로" — 대상을 같은 겹침 층의 맨 아래(합성 순서상 층 안 처음)로 내린다
     * ([OverlayReorder.TO_BACK]).
     */
    SendToBack,

    /** 선택 element 삭제 — owner page 의 overlay 에서 제거 + 선택 해제. */
    Delete
}

/**
 * 이 액션이 겹침 층 순서 조정 4항목([BringToFront]/[BringForward]/[SendBackward]/[SendToBack])
 * 중 하나면 대응하는 [OverlayReorder] 를, [Cut]/[Copy]/[Crop]/[Delete] 는 순서 연산이 아니므로 `null` 을
 * 반환한다.
 *
 * @return 순서 항목의 대응 [OverlayReorder], 그 밖은 `null`.
 */
fun SelectedElementMenuAction.toOverlayReorder(): OverlayReorder? = when (this) {
    SelectedElementMenuAction.BringToFront -> OverlayReorder.TO_FRONT
    SelectedElementMenuAction.BringForward -> OverlayReorder.FORWARD
    SelectedElementMenuAction.SendBackward -> OverlayReorder.BACKWARD
    SelectedElementMenuAction.SendToBack -> OverlayReorder.TO_BACK
    SelectedElementMenuAction.Cut, SelectedElementMenuAction.Copy,
    SelectedElementMenuAction.Crop, SelectedElementMenuAction.Delete -> null
}

/**
 * 이 액션이 지금 실행 가능한지 판정한다 — [Cut]/[Copy]/[Crop]/[Delete] 는 항상 활성이고, 순서 항목은
 * [Document.enabledReorders] 소속 여부로 결정된다.
 *
 * 순서 항목의 활성 판정과 명령의 NoOp 조건이 서로 다른 판정을 갖지 않도록, [Document.enabledReorders] 는
 * 호출부(`ElementTransformController.enabledReorders` → VM 전달)가 [OverlayReorder] 관련
 * 도메인 질의를 그대로 넘긴 값이다. 선택이 없으면 `null`, 조작 중(자르기 세션 포함)이면 빈
 * 집합이라 두 경우 모두 순서 항목은 전부 비활성이다.
 *
 * @param enabledReorders 선택 element 가 지금 받을 수 있는 [OverlayReorder] 집합. `null` 은
 *   선택 없음을 뜻하며 순서 항목 전부 비활성.
 * @return 이 액션의 tap 이 실동작으로 이어질 수 있으면 true.
 */
fun SelectedElementMenuAction.isEnabledFor(enabledReorders: Set<OverlayReorder>?): Boolean {
    val reorder = toOverlayReorder() ?: return true
    return enabledReorders != null && reorder in enabledReorders
}

/**
 * [target] 종류에 대응하는 선택 element context menu 노출 항목을 산출한다.
 *
 * [SelectedElementDeleteTarget.IMAGE] 는 잘라내기 · 복사 + 자르기 + 순서 4항목 + 삭제, [SelectedElementDeleteTarget.SHAPE]
 * 는 잘라내기 · 복사 + 순서 4항목 + 삭제(자르기는 이미지 전용), [SelectedElementDeleteTarget.NONE] 은 삭제 1항목이다.
 * NONE 은 활성 메뉴 신호가 없는 상태라 메뉴가 표출되지 않아 이 목록은 화면에 쓰이지 않는다 —
 * 호출부가 신호 유무와 무관하게 매 합성마다 이 함수로 목록을 산출하므로 전 target 에 값을 둔다.
 *
 * @param target 활성 context menu 신호의 element type SSoT([resolveSelectedElementDeleteTarget]).
 * @return 노출할 [SelectedElementMenuAction] 목록 (렌더 순서 = 메뉴 노드 순서).
 */
fun selectedElementMenuActionsFor(
    target: SelectedElementDeleteTarget
): List<SelectedElementMenuAction> = when (target) {
    SelectedElementDeleteTarget.IMAGE ->
        listOf(
            SelectedElementMenuAction.Cut,
            SelectedElementMenuAction.Copy,
            SelectedElementMenuAction.Crop,
            SelectedElementMenuAction.BringToFront,
            SelectedElementMenuAction.BringForward,
            SelectedElementMenuAction.SendBackward,
            SelectedElementMenuAction.SendToBack,
            SelectedElementMenuAction.Delete
        )
    SelectedElementDeleteTarget.SHAPE ->
        listOf(
            SelectedElementMenuAction.Cut,
            SelectedElementMenuAction.Copy,
            SelectedElementMenuAction.BringToFront,
            SelectedElementMenuAction.BringForward,
            SelectedElementMenuAction.SendBackward,
            SelectedElementMenuAction.SendToBack,
            SelectedElementMenuAction.Delete
        )
    SelectedElementDeleteTarget.NONE -> listOf(SelectedElementMenuAction.Delete)
}
