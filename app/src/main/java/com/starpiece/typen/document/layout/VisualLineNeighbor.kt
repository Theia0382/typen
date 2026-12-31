package com.starpiece.typen.document.layout

import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.CursorAffinity

/**
 * 수직 이동(Up/Down)이 착지하는 시각 라인 — goal X 역매핑 + wrap 경계 caret 상한 적용 결과.
 *
 * [com.starpiece.typen.document.LayoutEngine.resolveVerticalNeighbor] 의 반환 타입.
 * 착지 X 를 싣지 않는다 — goal X 는 입력값이 그대로 보존되는 것이지 착지 X 로 갱신되지 않는다.
 * 표시 페이지 식별자도 싣지 않는다 — 페이지 정체는 소비 시점에
 * [com.starpiece.typen.document.LayoutEngine.resolveCaretPosition] 이 산출한다.
 * [charOffset] 은 그 권위가 고르는 표시 페이지와 정합하도록 산출 시점에 보정된다 — 후보 라인의
 * 표시 페이지 밖으로 귀속될 offset 은 같은 라인 안에서 밀린다.
 *
 * @property paragraphId 착지한 시각 라인이 속한 paragraph 식별자
 * @property lineIndex 착지한 문단 격자 안 0-based 라인 인덱스
 * @property charOffset 착지 offset — `[lineStartCharOffset, lineEndCaretOffset]` 안으로 clamp 됨
 * @property affinity [charOffset] 의 시각 축 — reconcile 후 재압축된 값. 기본값 없음 — 조립
 *   지점은 항상 명시한다.
 *
 * @see com.starpiece.typen.document.LayoutEngine.resolveVerticalNeighbor
 */
data class VisualLineNeighbor(
    val paragraphId: ParagraphId,
    val lineIndex: Int,
    val charOffset: Int,
    val affinity: CursorAffinity
)
