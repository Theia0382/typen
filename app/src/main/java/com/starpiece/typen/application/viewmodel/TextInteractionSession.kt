package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import kotlinx.coroutines.flow.StateFlow

/**
 * 포인터 입력이 편집 세션에 요구하는 것 — 커서 배치 · 지점 선택 · 선택 드래그와, 그리기 시작 때의 선택 접기에 필요한 멤버만 담는다.
 *
 * 구현은 [EditorViewModel] 이다. 문서와 선택을 바꾸는 모든 편집은 [dispatch] 를 지난다.
 */
interface TextInteractionSession {

    /** 현재 선택(커서 포함). */
    val selection: StateFlow<Selection>

    /** 가장 최근 [dispatch] 의 결과. [dispatch] 가 돌아온 직후의 값은 그 명령의 결과다. */
    val lastOutcome: StateFlow<ExecutionOutcome>

    /**
     * 편집 명령을 실행한다.
     *
     * @param command 실행할 명령.
     */
    fun dispatch(command: EditorCommand)

    /** 펼쳐진 텍스트 선택이 있으면 접고, 텍스트 컨텍스트 메뉴 신호를 함께 거둔다. */
    fun collapseSelectionIfActive()
}
