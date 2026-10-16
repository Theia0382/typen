package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.flowSegmentsBetween
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage

/**
 * 비-collapsed 선택이 덮는 **문단 서식 대상 범위** — 문단 서식 적용(`ApplyParagraphFormat`)과 툴바의
 * 문단 서식 표시 요약([SelectionFormat.summarizeParagraphs])이 함께 쓰는 단일 정의.
 *
 * anchor / focus 를 Document 순서로 정렬하고([orderSelectionEndpoints]) 흐름별 구간으로 나눈 뒤
 * ([flowSegmentsBetween] — 한 흐름 안이면 1개, 여러 PermanentPage(흐름)에 걸치면 흐름마다 1개 — 흐름끼리는
 * 잇지 않는다), 구간마다 시작 문단부터 끝 문단까지를 대상으로 한다 — **끝 char offset 이 0 이어도 끝 문단을
 * 포함한다**. 적용과 표시가 같은 함수를 부르므로 "버튼이 켜져 보이는 문단들" 과 "누르면 바뀌는 문단들" 이
 * 갈리지 않는다.
 */
internal sealed interface ParagraphFormatTargets {

    /**
     * 해상된 대상 — 흐름(owner)마다 그 흐름 안 대상 문단 index 구간.
     *
     * @property targets Document 순서의 흐름별 대상
     */
    data class Resolved(val targets: List<OwnerParagraphs>) : ParagraphFormatTargets

    /**
     * 끝점이 어느 PermanentPage 에도 해상되지 않았다.
     *
     * @property paragraphId 해상에 실패한 문단 — 정렬 실패면 selection 의 anchor 문단, 흐름 분해 실패면
     *   정렬된 시작 문단(적용 명령의 강등 로그가 이 식별자를 남긴다)
     */
    data class Unresolved(val paragraphId: ParagraphId) : ParagraphFormatTargets

    /**
     * 한 흐름 안의 대상 문단들.
     *
     * @property owner 흐름의 [PermanentPage]
     * @property paraIndices [owner] 의 `flow.paragraphs` 안 대상 문단 index 구간(양끝 포함)
     */
    data class OwnerParagraphs(val owner: PermanentPage, val paraIndices: IntRange)
}

/**
 * [selection](비-collapsed)의 문단 서식 대상 범위 — [ParagraphFormatTargets] 의 정의.
 *
 * collapsed 선택의 대상(커서 문단 1개)은 이 함수의 몫이 아니다 — 호출자가 커서 문단을 직접 쓴다.
 */
internal fun paragraphFormatTargets(document: Document, selection: Selection): ParagraphFormatTargets {
    val (orderedStart, orderedEnd) = orderSelectionEndpoints(document, selection)
        ?: return ParagraphFormatTargets.Unresolved(selection.anchor.paragraphId)
    val segments = document.flowSegmentsBetween(
        startParagraphId = orderedStart.paragraphId,
        startCharOffset = orderedStart.charOffset,
        endParagraphId = orderedEnd.paragraphId,
        endCharOffset = orderedEnd.charOffset
    ) ?: return ParagraphFormatTargets.Unresolved(orderedStart.paragraphId)
    return ParagraphFormatTargets.Resolved(
        segments.map { ParagraphFormatTargets.OwnerParagraphs(it.owner, it.startParaIndex..it.endParaIndex) }
    )
}
