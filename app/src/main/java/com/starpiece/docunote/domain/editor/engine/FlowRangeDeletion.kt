package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.LayoutEngine

// 흐름(owner PermanentPage 의 TextFlow) 안 char 범위 삭제 — 선택 범위 삭제와 페이지 삭제(EphemeralPage
// 대상)가 함께 쓰는 순수 코어와 그 입력 정규화 · 삭제 뒤 커서 재사상.

/**
 * [deleteFlowCharRange] 코어 입력 — owner flow 안 char-level `[start, end)` 범위를
 * owner-local paragraph 인덱스 좌표계로 표현한 정규화 완료 값 타입.
 *
 * [endParaIndex] == paragraphs.size 는 "flow 끝(접합 상대 없음)" 을 뜻한다. [FlowRange]
 * 와 필드 형상은 같지만 정규화 여부가 다르다 — [FlowRange] 는 [EphemeralPage] 의 wire
 * 표현(정규화 전)이고, 본 타입은 [deleteFlowCharRange] 가 그대로 소비할 수 있는(정규화
 * 완료) 코어 입력이다.
 */
internal data class FlowCharSpan(
    val startParaIndex: Int,
    val startCharInPara: Int,
    val endParaIndex: Int,
    val endCharInPara: Int
)

/**
 * [deleteFlowCharRange] 접합 지점 — 삭제 후 커서가 착지할 paragraph / charOffset.
 */
internal data class JoinPoint(val paragraphId: ParagraphId, val charOffset: Int)

/**
 * [deleteFlowCharRange] 결과 — 삭제 후 paragraph 리스트 / 접합점 / Tier-1 캐시 무효화 대상.
 *
 * @property newParagraphs 삭제·접합 완료된 paragraph 리스트 (owner flow 전체 교체용).
 * @property joinPoint 삭제 접합 지점 — 페이지 삭제(EphemeralPage 대상)가 커서 착지에 쓴다([remapCursorAfterFlowRangeDeletion]).
 * @property invalidatedParagraphIds runs 가 바뀐 단락 id 집합 — [LayoutEngine.applyTextFlowChange]
 *   에 명시 전달한다. `LineLayoutCache.Key` 의 `contentHash` 가 콘텐츠 변경을 자동으로
 *   반영해 무효화 없이도 (거의 항상) miss 로 재계산되므로, 이 명시 전달은 stale entry 의
 *   eager evict(LRU 위생)가 실질 역할이다.
 */
internal data class DeleteFlowRangeResult(
    val newParagraphs: List<Paragraph>,
    val joinPoint: JoinPoint,
    val invalidatedParagraphIds: Set<ParagraphId>
)

/**
 * [range] 를 [deleteFlowCharRange] 가 소비할 [FlowCharSpan] 으로 정규화한다 — DeletePage
 * 전용 정규화이며, 선택 범위 삭제 등 다른 호출자는 이 정규화를 거치지 않고 자신의
 * 좌표계에서 [FlowCharSpan] 을 직접 구성한다.
 *
 * 삭제 범위가 paragraph 경계에서 시작하면 그 경계 앞의 break 는 범위 밖이고, 범위 안의
 * break 는 뒤쪽 경계에서 소비된다. [range] 가 flow 끝까지인 케이스(뒤쪽에 소비할 break 가
 * 없음)에서 시작점이 paragraph 경계(`startCharInPara == 0`)이면, 순수 문자열 의미론대로
 * 처리할 경우 **빈 runs 의 잔여 paragraph 하나가 flow 말미에 남는다**. 빈 paragraph 는
 * `LineBreaker` 가 높이 있는 빈 줄 1개로 처리하므로, 삭제 전 정확히 포화 상태였던 owner
 * 는 그 빈 줄 때문에 다시 넘치고 Auto-Creation 이 [EphemeralPage] 를 즉시 재생성한다 —
 * 페이지 수가 줄지 않고, 같은 밴드를 다시 삭제해도 동일 상태로 수렴해 **영구히 지울 수
 * 없는 페이지**가 된다(참고: editor Spec §8.7.4).
 *
 * 따라서 이 조합(flow 끝 ∧ `startCharInPara == 0` ∧ `startParaIndex > 0`)에 한해 삭제
 * 시작점을 선행 paragraph 의 끝으로 정규화해 **선행 break 를 대신 소비**한다 —
 * `startParaIndex > 0` 일 때만 적용하며 (0 이면 flow 전체 삭제가 되어 결과 flow 가 비므로
 * 방어적으로 기존 처리를 유지한다. 자식 보유 페이지의 첫 자식 start 는 항상 `(0,0)` 초과라
 * 유효 Document 에서는 도달하지 않는다), 이때 head 잔여는 선행 paragraph 자신(내용
 * 무변경, id 보존)이고 접합점은 그 끝 offset 이다.
 *
 * @param paragraphs owner [PermanentPage.flow] 의 paragraph 리스트.
 * @param range [EphemeralPage.flowRange] 좌표계(owner paragraph 인덱스 기준)의 삭제 대상 범위.
 * @return [deleteFlowCharRange] 가 소비할 정규화된 [FlowCharSpan].
 */
internal fun normalizeBandForDeletion(paragraphs: List<Paragraph>, range: FlowRange): FlowCharSpan {
    val atFlowEnd = range.endParaIndex == paragraphs.size
    val consumePrecedingBreak =
        atFlowEnd && range.startCharInPara == 0 && range.startParaIndex > 0
    return if (consumePrecedingBreak) {
        val precedingIndex = range.startParaIndex - 1
        FlowCharSpan(
            startParaIndex = precedingIndex,
            startCharInPara = paragraphs[precedingIndex].runs.sumOf { it.text.length },
            endParaIndex = range.endParaIndex,
            endCharInPara = range.endCharInPara
        )
    } else {
        FlowCharSpan(
            startParaIndex = range.startParaIndex,
            startCharInPara = range.startCharInPara,
            endParaIndex = range.endParaIndex,
            endCharInPara = range.endCharInPara
        )
    }
}

/**
 * [paragraphs] 안에서 [span] (char-level `[start, end)`, owner-local paragraph 인덱스
 * 좌표계) 에 해당하는 콘텐츠를 삭제하고, 삭제 범위 앞뒤로 남은 잔여를 단일 paragraph 로
 * 접합한다.
 *
 * 정규화 없는 순수 코어다 — 호출자가 이미 정규화한 좌표([span])를 그대로 소비한다.
 * DeletePage 전용 선행 break 소비 정규화는 [normalizeBandForDeletion] 이 호출 전에
 * 담당한다.
 *
 * # 조립
 *
 * [ParagraphRunEdits.splitAt] 을 시작 paragraph(`span.startParaIndex`)에
 * `span.startCharInPara` 로, 끝 paragraph(`span.endParaIndex`)에 `span.endCharInPara`
 * 로 각 1회 적용해 head 잔여(좌측 보존)와 tail 잔여(우측 보존)를 추출하고, 중간 paragraph
 * 전량을 드롭한 뒤 head 잔여와 tail 잔여를 [ParagraphRunEdits.mergeContent] 로 접합한다. 접합
 * paragraph 의 id / format 은 head 의 값을 승계한다 (신규 run 수술 0 — 기성 helper
 * 재사용, [ParagraphRunEdits.splitAt] 이 이미 leftPart 에서 원본 id 를 보존한다).
 *
 * # 경계 케이스
 *
 * 1. `startCharInPara > 0 ∧ endCharInPara > 0` — 양측 mid-paragraph split.
 * 2. `startCharInPara == 0` — head 잔여가 빈 runs (시작 paragraph 전체가 삭제 범위에 포함).
 * 3. `endCharInPara == 0 ∧ endParaIndex < paragraphs.size` — 끝 경계 paragraph 전체가
 *    tail 로 접합.
 * 4. `endParaIndex == paragraphs.size` (flow 끝) — 접합 상대 없음, head 잔여만 남는다.
 *
 * `startParaIndex == endParaIndex` (단일 paragraph 안에서만 삭제 — 그 paragraph 가 단일
 * 페이지에 fit 하지 못해 char range 로 slice 된 경우) 도 별도 분기 없이 위 조립으로
 * 자연히 처리된다 — 두 split 이 동일 원본 paragraph 위에서 각각 독립 수행되기 때문이다.
 *
 * # 캐시 무효화
 *
 * 삭제 효과는 항상 접합 paragraph(head 의 id 승계) 한 곳으로 수렴한다 — 그 앞의
 * paragraph 들은 무변경, 그 뒤(중간 + 끝 경계 paragraph)는 리스트에서 완전히 제거되므로
 * 무효화 대상이 아니다. 따라서 [DeleteFlowRangeResult.invalidatedParagraphIds] 는 항상
 * 접합 paragraph id 단일 원소 집합이다 — `LineLayoutCache.Key` 의 `contentHash` 로 이미
 * 자동 miss 되므로 이 값의 실질 역할은 stale entry 의 eager evict(LRU 위생)다(선행 break
 * 소비 경로에서는 그 paragraph 의 runs 가 실제로는 무변경이라 더 무해하다).
 *
 * @param paragraphs owner [PermanentPage.flow] 의 paragraph 리스트.
 * @param span 삭제 대상 owner-local char-level 범위 — 정규화 완료([normalizeBandForDeletion] 참고).
 * @return [DeleteFlowRangeResult].
 */
internal fun deleteFlowCharRange(
    paragraphs: List<Paragraph>,
    span: FlowCharSpan
): DeleteFlowRangeResult {
    val atFlowEnd = span.endParaIndex == paragraphs.size
    val startParaIndex = span.startParaIndex
    val startCharInPara = span.startCharInPara

    val startParagraph = paragraphs[startParaIndex]
    val (headRemainder, _) = ParagraphRunEdits.splitAt(startParagraph, startCharInPara)

    val rawJoined: Paragraph
    if (atFlowEnd) {
        // 케이스 4 — flow 끝. 접합 상대 없음, 중간~끝 paragraph 전량 드롭.
        rawJoined = headRemainder
    } else {
        val endParagraph = paragraphs[span.endParaIndex]
        val (_, tailRemainder) = ParagraphRunEdits.splitAt(endParagraph, span.endCharInPara)
        rawJoined = ParagraphRunEdits.mergeContent(headRemainder, tailRemainder)
    }

    // 접합 결과 문단이 완전히 비면(atFlowEnd 의 접합 상대 없는 분기 / 접합 분기 양쪽
    // 공통) 삭제 시작점의 실효 서식으로 carrier 를 시드한다 — 이후 같은 위치의 재입력이
    // 삭제된 텍스트의 선두 서식을 승계하도록 한다. legacy(무 carrier) 형상에서
    // startParagraph 에 해당 offset 의 Run 이 없으면 시드를 생략한다.
    val joined = if (rawJoined.runs.isEmpty()) {
        val inheritedFormat = startParagraph.findRunAtOffset(startCharInPara)?.format
        if (inheritedFormat != null) {
            Paragraph(
                id = rawJoined.id,
                format = rawJoined.format,
                runs = listOf(Run(RunId.generate(), "", inheritedFormat, formula = null))
            )
        } else {
            rawJoined
        }
    } else {
        rawJoined
    }

    val newParagraphs = if (atFlowEnd) {
        paragraphs.subList(0, startParaIndex) + joined
    } else {
        paragraphs.subList(0, startParaIndex) +
            joined +
            paragraphs.subList(span.endParaIndex + 1, paragraphs.size)
    }

    return DeleteFlowRangeResult(
        newParagraphs = newParagraphs,
        joinPoint = JoinPoint(paragraphId = joined.id, charOffset = startCharInPara),
        invalidatedParagraphIds = setOf(joined.id)
    )
}

/**
 * 페이지 삭제(EphemeralPage 대상) 뒤 커서 — 삭제 전 [cursor] 를 [deleteFlowCharRange] 결과의
 * 문단 좌표로 옮긴다.
 *
 * [deleteFlowCharRange] 는 [span] 시작 문단 앞의 문단과 끝 문단 뒤의 문단을 id 그대로 두고,
 * 시작 문단의 head 잔여와 끝 문단의 tail 잔여를 head 의 id 로 접합한다. 따라서 커서 위치
 * `(p, c)`(owner flow 문단 인덱스 · 문단 안 offset)에 따라:
 *
 * - 커서 문단이 owner flow 밖이거나 `(p, c)` 가 [span] 시작보다 앞 → 그대로.
 * - `(p, c)` 가 [span] 안 또는 끝 경계 → [joinPoint] (지워진 범위의 커서는 삭제 자리로).
 * - `p` 가 끝 문단이고 `c` 가 끝 offset 뒤 → 접합 문단의 `joinPoint.charOffset + (c − 끝 offset)`
 *   (tail 잔여가 head 뒤에 붙는다). affinity 는 승계한다.
 * - `p` 가 끝 문단 뒤 → 그대로.
 *
 * [span] 이 flow 끝까지면(`endParaIndex == ownerParagraphs.size` — 선행 break 소비 정규화 포함)
 * 끝 문단 · 그 뒤 갈래에 도달하지 않는다.
 *
 * @param cursor 삭제 전 커서.
 * @param ownerParagraphs 삭제 전 owner flow 의 문단 리스트.
 * @param span [deleteFlowCharRange] 에 넘긴 정규화 범위.
 * @param joinPoint [deleteFlowCharRange] 의 접합 지점.
 * @return 삭제 후 문서 기준 커서.
 */
internal fun remapCursorAfterFlowRangeDeletion(
    cursor: Cursor,
    ownerParagraphs: List<Paragraph>,
    span: FlowCharSpan,
    joinPoint: JoinPoint
): Cursor {
    val joinCursor = Cursor(paragraphId = joinPoint.paragraphId, charOffset = joinPoint.charOffset)
    val p = ownerParagraphs.indexOfFirst { it.id == cursor.paragraphId }
    if (p < 0) return cursor
    val c = cursor.charOffset
    val beforeStart = p < span.startParaIndex || (p == span.startParaIndex && c < span.startCharInPara)
    if (beforeStart) return cursor
    val withinOrAtEnd = p < span.endParaIndex || (p == span.endParaIndex && c <= span.endCharInPara)
    if (withinOrAtEnd) return joinCursor
    if (p == span.endParaIndex) {
        return cursor.copy(
            paragraphId = joinPoint.paragraphId,
            charOffset = joinPoint.charOffset + (c - span.endCharInPara)
        )
    }
    return cursor
}
