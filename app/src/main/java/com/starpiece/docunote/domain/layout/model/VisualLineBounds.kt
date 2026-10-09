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
 * @property lineEndCaretOffset 이 라인 위에 그려지는 마지막 caret offset
 *   ([ParagraphLineLayout.lineEndCaretOffset] 결과)
 * @property xInContent 입력 charOffset 의 caret X — contentArea-local EMU
 * @property lineEndAffinity [lineEndCaretOffset] 의 시각 축 — [ParagraphLineLayout.affinityForLine]
 *   `(lineIndex, lineEndCaretOffset)` 의 압축값이다: 이 라인이 비말단이며 0자 줄이 아니면
 *   [CursorAffinity.Upstream], 말단이거나 0자 줄이면 [CursorAffinity.Downstream]
 *   ([ParagraphLineLayout.upstreamLineIndexOrNull] 이 0자 줄을 후보에서 건너뛴다). End 명령이
 *   (offset, affinity) 쌍으로 caret 을 조립하는 통로다. 기본값 없음 — 조립 지점은 항상
 *   명시한다.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.locateVisualLine
 */
data class VisualLineBounds(
    val paragraphId: ParagraphId,
    val lineIndex: Int,
    val lineStartCharOffset: Int,
    val lineEndCaretOffset: Int,
    val xInContent: Long,
    val lineEndAffinity: CursorAffinity
)
