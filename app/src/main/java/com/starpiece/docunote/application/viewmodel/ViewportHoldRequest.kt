package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.domain.layout.ViewportHoldAnchor

/**
 * 페이지 명령(삭제 · LAYOUT 적용)이 성공한 직후, 화면이 [anchor] 자리를 다시 화면 중앙에 두도록
 * 하향하는 단발 요청 — 그 프레임의 커서 추종은 건너뛴다.
 *
 * [sequence] 는 [EditorViewModel] 이 매 요청마다 1씩 증가시켜 부여한다 — 같은 [anchor] 를 내는
 * 연속 명령이 `StateFlow` · `LaunchedEffect(key)` 의 값 동치로 삼켜지지 않게 한다([RevealRequest]
 * 와 같은 이유).
 *
 * @property sequence 요청 일련번호 (1부터 증가, conflation 회피용).
 * @property anchor 명령 직전 화면 중앙이 가리키던 자리.
 *
 * @see EditorViewModel.viewportHoldRequest
 * @see EditorViewModel.onViewportHoldHandled
 */
data class ViewportHoldRequest(val sequence: Long, val anchor: ViewportHoldAnchor)
