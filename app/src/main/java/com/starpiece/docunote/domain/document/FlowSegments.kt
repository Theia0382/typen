package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.textLength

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
internal data class FlowSegment(
    val owner: PermanentPage,
    val startParaIndex: Int,
    val startCharOffset: Int,
    val endParaIndex: Int,
    val endCharOffset: Int
)

/**
 * [startParagraphId]/[startCharOffset] 부터 [endParagraphId]/[endCharOffset] 까지의 논리 범위를,
 * 그 범위가 걸치는 흐름(PermanentPage)마다 하나씩의 [FlowSegment] 로 분해한다.
 *
 * 선택 범위를 흐름별 구간으로 나누는 규칙의 유일한 정의다(ADR-0134 2항) — 선택 하이라이트
 * 산출(LayoutEngine)과 편집 소비자(추출·범위 삭제·서식 적용)가 모두 이 분해를 공유한다.
 * 정렬은 하지 않는다 — 호출자가 Document 순서로 정렬한 두 점을 넘긴다.
 *
 * # 반환이 `null` 인 경우
 *
 * - 두 문단 중 하나라도 어느 [PermanentPage] 에도 속하지 않으면(owner 미해상) `null`.
 * - 시작점의 owner 가 [Document.pages] 순서상 끝점의 owner 보다 뒤면(owner 역순) `null`.
 * - 같은 owner 안에서 `(startParaIndex, startCharOffset) > (endParaIndex, endCharOffset)` 이면
 *   (문단 index 역순, 또는 같은 문단 안 char offset 역순) `null`.
 *
 * 위 세 경우를 제외하면 항상 non-null List 를 돌려준다(원소가 없는 빈 List 는 없다 — 시작
 * owner 는 언제나 최소 1개 구간을 만든다).
 *
 * # 구간 분해 규칙
 *
 * 두 owner 가 같으면 구간 1개 — `(startParaIndex, startCharOffset)` ~ `(endParaIndex,
 * endCharOffset)` 그대로.
 *
 * 두 owner 가 다르면 [Document.pages] 순서로 시작 owner 부터 끝 owner 까지의 각 [PermanentPage]
 * 마다 구간을 만든다:
 * - 시작 owner: `(startParaIndex, startCharOffset)` 부터 그 owner 의 마지막 문단 끝까지.
 * - 사이 owner: 그 owner 의 첫 문단(index 0, offset 0) 부터 마지막 문단 끝까지 — 흐름 전체.
 * - 끝 owner: 그 owner 의 첫 문단(index 0, offset 0) 부터 `(endParaIndex, endCharOffset)` 까지.
 *
 * `flow.paragraphs` 가 빈(문단 0개) owner 는 이 순회에서 건너뛴다 — 그런 owner 는 시작/끝 문단
 * 자체가 없어 위 세 유형 어느 것도 정의할 수 없다.
 *
 * @return owner 별 [FlowSegment] 목록([Document.pages] 순서), 또는 위 조건에 해당하면 `null`.
 */
internal fun Document.flowSegmentsBetween(
    startParagraphId: ParagraphId,
    startCharOffset: Int,
    endParagraphId: ParagraphId,
    endCharOffset: Int
): List<FlowSegment>? {
    val (startOwner, startParaIndex) = findOwningPermanentPage(startParagraphId) ?: return null
    val (endOwner, endParaIndex) = findOwningPermanentPage(endParagraphId) ?: return null

    if (startOwner.id == endOwner.id) {
        val reversed = startParaIndex > endParaIndex ||
            (startParaIndex == endParaIndex && startCharOffset > endCharOffset)
        if (reversed) return null
        return listOf(
            FlowSegment(
                owner = startOwner,
                startParaIndex = startParaIndex,
                startCharOffset = startCharOffset,
                endParaIndex = endParaIndex,
                endCharOffset = endCharOffset
            )
        )
    }

    val permanentPages = pages.filterIsInstance<PermanentPage>()
    val startOwnerIndex = permanentPages.indexOfFirst { it.id == startOwner.id }
    val endOwnerIndex = permanentPages.indexOfFirst { it.id == endOwner.id }
    if (startOwnerIndex < 0 || endOwnerIndex < 0 || startOwnerIndex > endOwnerIndex) return null

    val segments = mutableListOf<FlowSegment>()
    for (idx in startOwnerIndex..endOwnerIndex) {
        val owner = permanentPages[idx]
        val paragraphs = owner.flow.paragraphs
        if (paragraphs.isEmpty()) continue

        val segStartParaIndex = if (idx == startOwnerIndex) startParaIndex else 0
        val segStartCharOffset = if (idx == startOwnerIndex) startCharOffset else 0
        val segEndParaIndex = if (idx == endOwnerIndex) endParaIndex else paragraphs.lastIndex
        val segEndCharOffset =
            if (idx == endOwnerIndex) endCharOffset else paragraphs[paragraphs.lastIndex].textLength()

        segments += FlowSegment(
            owner = owner,
            startParaIndex = segStartParaIndex,
            startCharOffset = segStartCharOffset,
            endParaIndex = segEndParaIndex,
            endCharOffset = segEndCharOffset
        )
    }
    return segments
}
