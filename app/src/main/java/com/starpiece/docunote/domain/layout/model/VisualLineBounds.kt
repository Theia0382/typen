package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * 수직 방향(위/아래) 시각 라인 탐색 방향 — layout-local 열거형.
 *
 * `domain/editor` 의 `MoveDirection` 을 `domain/layout` 이 import 하지 않기 위해 별도로 둔다
 * (의존 방향: editor → layout 단방향 유지).
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.resolveVerticalNeighbor
 */
enum class VerticalDirection { Up, Down }

/**
 * (paragraphId, charOffset) 이 놓인 시각 라인 (wrap 라인) 의 사실.
 *
 * [com.starpiece.docunote.domain.layout.LayoutEngine.locateVisualLine] 의 반환 타입 — 그 라인의
 * 시작 offset · 그 라인 위에 그려지는 마지막 caret offset · contentArea-local caret X 를 담는다.
 * 표시 페이지 식별자를 싣지 않는다 — 페이지 정체의 권위는 caret 질의
 * ([com.starpiece.docunote.domain.layout.LayoutEngine.resolveCaretPosition]) 하나다.
 *
 * `xInContent` 는 contentArea-local EMU 다 — 현행 렌더가 모든 문단·라인을 contentArea 왼쪽
 * 끝에서 시작하기 때문에 line 시작 기준 X 가 곧 contentArea-local X 다. 정렬(JUSTIFY 등)이나
 * 첫 줄 들여쓰기가 X 오프셋으로 렌더되는 기능이 도입되면 이 전제와 이 값을 소비하는 목표 X
 * 역매핑([com.starpiece.docunote.domain.layout.LayoutEngine.resolveVerticalNeighbor])을 함께
 * 재검토해야 한다.
 *
 * @property paragraphId 조회 대상 paragraph 식별자
 * @property lineIndex [ParagraphLineLayout.lines] 안 0-based 라인 인덱스 ([ParagraphLineLayout.findLineIndexForOffset] 결과)
 * @property lineStartCharOffset 이 라인의 시작 offset ([ParagraphLineLayout.lineStartCharOffset] 결과)
 * @property lineEndCaretOffset 이 라인 위에 그려지는 마지막 caret offset ([ParagraphLineLayout.caretOffsetAtLineEnd] 결과)
 * @property xInContent 입력 charOffset 의 caret X — contentArea-local EMU
 *
 * layout-engine Spec §17 등재 용어 "시각 라인 이웃" 과 짝을 이루는 VisualLine 접두 계열로,
 * 내용(라인 경계 + X)에 맞춰 Location(좌표·private `ParagraphLocation` 과 혼동 소지)에서
 * Bounds 로 개명했다.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.locateVisualLine
 */
data class VisualLineBounds(
    val paragraphId: ParagraphId,
    val lineIndex: Int,
    val lineStartCharOffset: Int,
    val lineEndCaretOffset: Int,
    val xInContent: Long
)
