package com.starpiece.docunote.application.viewmodel.text

import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 텍스트 컨텍스트 메뉴 신호 채널 — [com.starpiece.docunote.application.viewmodel.EditorViewModel] 이
 * 소유하고, dispatch 결과의 selection 과 outcome 에서 신호를 무상태로 파생한다.
 *
 * 파생 규칙(우선순위 순): ① selection 이 비-collapsed 면 [TextContextMenuRequest.Selection] — 신호
 * 수명이 selection 수명과 같아, 선택이 살아 있는 동안 다른 어떤 outcome 이 와도 메뉴가 유지된다.
 * ② selection 이 collapsed 이고 outcome 이 [ExecutionOutcome.WordAbsentCaretPlaced] 또는
 * [ExecutionOutcome.TextUnitAbsentCaretPlaced] 면 [TextContextMenuRequest.Caret] — 1회성.
 * ③ 그 밖(collapsed ∧ Caret 아님) → `null`(소거). ①·②는
 * [com.starpiece.docunote.domain.editor.EditorEngine] 의 반환 형상에서 서로소다 — 두 caret 배치
 * outcome 은 항상 collapsed selection 을 함께 반환하므로 우선순위는 형식적 안전장치일 뿐이다.
 *
 * editor Spec §24.4 / §24.5(신호 파생 규칙 / 소거 트리거)의 구현, ADR-0116.
 */
class TextContextMenuController {

    private val _request = MutableStateFlow<TextContextMenuRequest?>(null)

    /** 현재 표출할 텍스트 컨텍스트 메뉴 신호 — `null` 이면 메뉴를 그리지 않는다. */
    val request: StateFlow<TextContextMenuRequest?> = _request.asStateFlow()

    /**
     * Caret 1회성 신호만 닫는다 — 현 신호가 [TextContextMenuRequest.Caret] 일 때만 `null` 로
     * 만든다. Selection 신호는 selection 의 파생이라 이 메서드로 닫을 수 없다 — selection 자체를
     * collapse 해 다음 [applyOutcome] 호출이 재파생하게 해야 한다.
     *
     * @return 실제로 Caret 신호를 닫았으면 `true` — 신호가 이미 `null` 이거나 Selection 이면
     *   `false`(호출자 관측성 채록용).
     */
    internal fun dismissCaret(): Boolean = _request.compareAndSet(TextContextMenuRequest.Caret, null)

    /**
     * dispatch 결과를 신호로 변환 — [com.starpiece.docunote.application.viewmodel.EditorViewModel]
     * 의 결과 처리 착지점이 selection 대입 직후 매 dispatch 마다 정확 1회, 외부 문서 설치가
     * 1회 호출한다.
     *
     * @param outcome 방금 dispatch 의 [ExecutionOutcome].
     * @param selection 방금 dispatch 직후의 [Selection] — outcome 과 같은 결과에서 나온 값이어야
     *   한다(호출자 규율 — 다른 값을 넘기면 파생이 실제 selection 과 어긋난다).
     */
    internal fun applyOutcome(outcome: ExecutionOutcome, selection: Selection) {
        _request.value = when {
            !selection.isCollapsed -> TextContextMenuRequest.Selection
            outcome is ExecutionOutcome.WordAbsentCaretPlaced ||
                outcome is ExecutionOutcome.TextUnitAbsentCaretPlaced -> TextContextMenuRequest.Caret
            else -> null
        }
    }
}
