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
 * `xInContent` 는 contentArea-local EMU 의 **시각 열**이다 — 줄의 가로 배치(정렬 오프셋 · 첫 줄
 * 들여쓰기 · 양쪽 정렬 간격, [com.starpiece.docunote.domain.layout.model.LineInfo.startX] 등)를 포함한
 * caret X 와 같은 값이라, 이 값을 목표 X 로 받는 역매핑
 * ([com.starpiece.docunote.domain.layout.LayoutEngine.resolveVerticalNeighbor])은 정렬이 다른 줄
 * 사이에서도 화면상 같은 세로 열로 이동한다.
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
