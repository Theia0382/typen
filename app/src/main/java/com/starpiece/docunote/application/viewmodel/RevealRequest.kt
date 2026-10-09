package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.domain.editor.RevealTarget

/**
 * Undo / Redo 복원 결과가 산출한 [RevealTarget] 을 뷰포트 추종·강조 소비자에게 하향하는
 * 단발 요청.
 *
 * [sequence] 는 [EditorViewModel] 이 매 요청마다 1씩 증가시켜 부여한다 — `StateFlow` 는 값
 * 동치로 conflate 하고 `LaunchedEffect(key)` 도 값 동치로 재시작을 판정하므로, 연속된 두
 * Undo/Redo 가 같은 [RevealTarget] 값을 내면 [sequence] 없이는 두 번째 요청이 첫 번째와
 * 값 동치가 되어 소비자에 도달하지 못한 채 삼켜진다. [sequence] 를 포함하면 대상값이 같아도
 * [RevealRequest] 전체 값이 달라져 매 요청이 반드시 재발화한다.
 *
 * @property sequence 요청 일련번호 (1부터 증가, conflation 회피용).
 * @property target 뷰포트 추종·강조가 향할 되돌림 대상.
 *
 * @see EditorViewModel.revealRequest
 * @see EditorViewModel.onRevealHandled
 */
data class RevealRequest(val sequence: Long, val target: RevealTarget)
