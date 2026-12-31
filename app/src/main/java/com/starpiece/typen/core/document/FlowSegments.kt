package com.starpiece.typen.core.document

import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage

/**
 * 두 문단 사이 범위가 한 PermanentPage(TextFlow) 안에서 걸치는 구간 1개 — [Document.flowSegmentsBetween]
 * 의 반환 원소.
 *
 * [owner] 의 `flow.paragraphs` 인덱스 기준으로 [startParaIndex]/[startCharOffset] 이 시작점(포함),
 * [endParaIndex]/[endCharOffset] 이 끝점을 가리킨다 — 끝 문단 인덱스는 포함이고 끝 char offset
 * 은 그 문단 안에서 exclusive(다음 char 부터는 구간 밖)다. `startParaIndex == endParaIndex &&
 * startCharOffset == endCharOffset` 이면 이 구간은 빈 범위다.
 *
 * charOffset 은 문단 실제 길이 대비 범위 검사 없이 그대로 실린다 — 범위 밖 offset 의 처분(삭제
 * 무동작 · 추출 clamp · 화면 좌표 clamp)은 이 구간을 소비하는 쪽의 정책이다.
 *
 * @property owner 이 구간이 속한 [PermanentPage].
 * @property startParaIndex 시작 문단의 [owner] 안 0-based index(포함).
 * @property startCharOffset 시작 문단 안 char offset(포함).
 * @property endParaIndex 끝 문단의 [owner] 안 0-based index(포함).
 * @property endCharOffset 끝 문단 안 char offset(exclusive).
 */
data class FlowSegment(
    val owner: PermanentPage,
    val startParaIndex: Int,
    val startCharOffset: Int,
    val endParaIndex: Int,
    val endCharOffset: Int
)
