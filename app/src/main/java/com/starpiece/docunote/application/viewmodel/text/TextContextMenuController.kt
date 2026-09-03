package com.starpiece.docunote.application.viewmodel.text

import com.starpiece.docunote.domain.editor.ExecutionOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 텍스트 컨텍스트 메뉴 신호 채널 — [com.starpiece.docunote.application.viewmodel.EditorViewModel] 이
 * 소유하고, dispatch 결과([ExecutionOutcome])에서 신호를 파생한다.
 *
 * 파생 규칙: [ExecutionOutcome.WordSelected] → [TextContextMenuRequest.Selection],
 * [ExecutionOutcome.WordAbsentCaretPlaced] → [TextContextMenuRequest.Caret], 그 밖의 모든 outcome →
 * `null`(소거). 규칙이 이 한 갈래뿐이라 별도 트리거 없이 매 dispatch 마다 [applyOutcome] 1회 호출로
 * 신호 수명이 결정된다 — 텍스트 메뉴를 만든 dispatch 의 다음 dispatch 에서 그 신호가 소거된다.
 *
 * editor Spec §24.4(신호 파생 규칙) / §24.5(다음 dispatch 소거 트리거)의 구현.
 */
class TextContextMenuController {

    private val _request = MutableStateFlow<TextContextMenuRequest?>(null)

    /** 현재 표출할 텍스트 컨텍스트 메뉴 신호 — `null` 이면 메뉴를 그리지 않는다. */
    val request: StateFlow<TextContextMenuRequest?> = _request.asStateFlow()

    /** Popup 밖 tap / back / 메뉴 액션 실행 후 명시적으로 신호를 닫는다. */
    fun dismiss() {
        _request.value = null
    }

    /**
     * dispatch 결과를 신호로 변환 — [com.starpiece.docunote.application.viewmodel.EditorViewModel]
     * 의 결과 처리 착지점이 매 dispatch 마다 정확 1회 호출한다.
     */
    internal fun applyOutcome(outcome: ExecutionOutcome) {
        _request.value = when (outcome) {
            is ExecutionOutcome.WordSelected -> TextContextMenuRequest.Selection
            is ExecutionOutcome.WordAbsentCaretPlaced -> TextContextMenuRequest.Caret
            else -> null
        }
    }
}
