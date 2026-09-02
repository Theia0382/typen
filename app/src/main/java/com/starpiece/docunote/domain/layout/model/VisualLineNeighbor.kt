package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * 수직 이동(Up/Down)이 착지하는 시각 라인 — goal X 역매핑 + wrap 경계 caret 상한 적용 결과.
 *
 * [com.starpiece.docunote.domain.layout.LayoutEngine.resolveVerticalNeighbor] 의 반환 타입.
 * 착지 X 를 싣지 않는다 — goal X 는 입력값이 그대로 보존되는 것이지 착지 X 로 갱신되지 않는다.
 * 표시 페이지 식별자도 싣지 않는다 — 페이지 정체는 소비 시점에
 * [com.starpiece.docunote.domain.layout.LayoutEngine.resolveCaretPosition] 이 산출한다.
 *
 * @property paragraphId 착지한 시각 라인이 속한 paragraph 식별자
 * @property lineIndex 착지한 문단 격자 안 0-based 라인 인덱스
 * @property charOffset 착지 offset — `[lineStartCharOffset, caretOffsetAtLineEnd]` 안으로 clamp 됨
 *
 * layout-engine Spec §17 등재 용어 "시각 라인 이웃" 과 1:1 정합하도록, 짝 타입 `VisualLineBounds`
 * 와 통일된 VisualLine 접두로 개명했다.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.resolveVerticalNeighbor
 */
data class VisualLineNeighbor(
    val paragraphId: ParagraphId,
    val lineIndex: Int,
    val charOffset: Int
)
