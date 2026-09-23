package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.flowSegmentsBetween
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.layout.model.CursorAffinity

/**
 * "표시 페이지가 담는 텍스트 전체" 또는 "선택이 걸친 시각 페이지 전 구간" 을 [Selection] 으로
 * 산출하는 순수 함수 모음 — 전체 선택([EditorCommand.SelectPageText])의 범위 SSoT.
 *
 * `SelectionText` / `SelectionOrdering` 과 같은 위치·가시성(`internal object`) — Domain Layer
 * 순수성 유지(`android.*` 의존 0), [Document] 모델만 읽습니다. 표시 페이지의 정체(어느
 * [PageId] 가 화면에 보이는 페이지인가) 는 호출자([EditorEngineImpl])가
 * `LayoutEngine.resolveCaretPosition` 으로 산출해 [rangeOf] 에 넘깁니다 — [spannedRange] 는
 * [Document] 와 [Selection] 만으로 닫혀 `LayoutEngine` 의존이 없습니다.
 *
 * editor Spec §24.8.
 */
internal object PageTextSelection {

    /**
     * 선택 인지 표시 페이지(페이지 삭제 대상)·전체 선택 범위·`CollapseSelection` 착지가
     * 공유하는 기준점 — editor Spec §24.5·§24.8.
     *
     * [selection] 이 collapsed 면 [cursor] 그대로(affinity 포함 보존). 아니면
     * [orderSelectionByDocumentPosition] 으로 Document 순서 정렬한 start 를 `affinity =
     * Downstream` 으로 정규화해 반환한다 — cursor(= focus)가 아니라 시작점을 기준으로 삼는
     * 이유는 focus 가 페이지 경계 tuple 에 놓일 수 있어 그 표시 페이지가 다음 페이지로
     * 귀속될 수 있기 때문이다(시작 tuple 은 항상 그 페이지 자신으로 귀속된다). Downstream
     * 정규화는 하이라이트 시작(반개구간 첫 글자)이 그려지는 페이지와 표시 페이지
     * 판정이 갈리지 않게 한다(ADR-0093 "하이라이트된 장 = 파괴되는 장").
     */
    fun anchorPoint(document: Document, cursor: Cursor, selection: Selection): Cursor =
        if (selection.isCollapsed) {
            cursor
        } else {
            orderSelectionByDocumentPosition(document, selection).start.copy(affinity = CursorAffinity.Downstream)
        }

    /**
     * 선택 중 페이지 단위 비파괴 명령(LAYOUT 표시·적용·새 [PermanentPage] 삽입의 anchor)의
     * 대상 — [anchorPoint] 가 가리키는 문단의 소유 [PermanentPage].
     *
     * [selection] 이 collapsed 면 [cursor] 소유 페이지, 흐름을 걸친 선택이면 언제나 선택
     * 시작점(Document 순서 정렬 start) 소유 페이지다 — focus 가 어느 흐름에 있든 대상은
     * 하나로 고정된다. [anchorPoint] 자체가 [Document] 와 [Selection] 만으로 닫혀 있으므로
     * `LayoutEngine` 을 부르지 않는다.
     *
     * @see <a href="/Docs/Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지">ADR-0135</a>
     */
    fun anchorOwner(document: Document, cursor: Cursor, selection: Selection): PermanentPage? =
        document.findOwningPermanentPage(anchorPoint(document, cursor, selection).paragraphId)?.first

    /**
     * [rangeOf] 의 페이지 정규형 산식 본체 — owner + owner-local `(문단 index, char offset)`
     * tuple 로 반환한다. [rangeOf] 는 이 결과를 [Selection] 으로 옮겨 싣기만 한다([spannedRange]
     * 도 같은 산식을 owner-local 좌표째로 소비한다 — 산식 사본 0).
     *
     * - [PermanentPage]: `(0,0)` ~ 첫 자식 [EphemeralPage] 의 `flowRange` 시작 tuple(자식이
     *   없으면 flow 끝 `(size,0)`) — 자식 chain 순서 = 흐름 순서(I-PP4 인접 결합)이므로
     *   `ephemeralPageIds.first()` 가 첫 자식이다.
     * - [EphemeralPage]: 자기 `flowRange`. owner 는 [findParentPermanentPage].
     *
     * **끝점 정규형** — 문단 break 를 범위에 포함하지 않는다: raw 끝 tuple 이 `(Q,0)` 이고
     * `Q` 가 시작 문단 index 보다 크면(문단 경계형 — flow 끝 sentinel `(size,0)` 도 이 규칙에
     * 포섭된다, 시작 index 는 항상 `size` 미만이므로) `(Q−1, len(Q−1))` 로 접는다. 그 외
     * (문단 내부형 `c>0`, 또는 빈 범위 `Q<=시작 문단 ∧ c=0`) 는 그대로 두되 문단 길이로
     * clamp 한다.
     *
     * 정규화 후 시작 tuple ≥ 끝 tuple 이면(빈 페이지 · 빈 범위) `null`. 인덱스 · offset 이
     * 문단 범위 상한을 벗어나는 입력(I-EP4 위반)도 `null`.
     */
    private fun localRangeOf(document: Document, page: Page): LocalRange? {
        val owner: PermanentPage
        val rawStartPara: Int
        val rawStartChar: Int
        val rawEndPara: Int
        val rawEndChar: Int
        when (page) {
            is PermanentPage -> {
                owner = page
                rawStartPara = 0
                rawStartChar = 0
                val firstChildId = page.ephemeralPageIds.firstOrNull()
                if (firstChildId == null) {
                    rawEndPara = page.flow.paragraphs.size
                    rawEndChar = 0
                } else {
                    val firstChild = document.findPage(firstChildId) as? EphemeralPage ?: return null
                    rawEndPara = firstChild.flowRange.startParaIndex
                    rawEndChar = firstChild.flowRange.startCharInPara
                }
            }
            is EphemeralPage -> {
                owner = document.findParentPermanentPage(page.id) ?: return null
                rawStartPara = page.flowRange.startParaIndex
                rawStartChar = page.flowRange.startCharInPara
                rawEndPara = page.flowRange.endParaIndex
                rawEndChar = page.flowRange.endCharInPara
            }
        }

        val paragraphs = owner.flow.paragraphs
        if (rawStartPara !in paragraphs.indices) return null
        val startLength = paragraphs[rawStartPara].textLength()
        if (rawStartChar > startLength) return null

        val endPara: Int
        val endChar: Int
        if (rawEndChar == 0 && rawEndPara > rawStartPara) {
            val foldedEndPara = rawEndPara - 1
            if (foldedEndPara !in paragraphs.indices) return null
            endPara = foldedEndPara
            endChar = paragraphs[endPara].textLength()
        } else {
            if (rawEndPara !in paragraphs.indices) return null
            endPara = rawEndPara
            endChar = minOf(rawEndChar, paragraphs[rawEndPara].textLength())
        }

        if (rawStartPara > endPara || (rawStartPara == endPara && rawStartChar >= endChar)) return null

        return LocalRange(owner, rawStartPara, rawStartChar, endPara, endChar)
    }

    /**
     * [pageId] 가 표시하는 텍스트 전체의 범위 — anchor = 시작, focus = 끝(정규형). 텍스트가
     * 없거나 해상 불가면 `null`. 정규형 산식은 [localRangeOf].
     */
    fun rangeOf(document: Document, pageId: PageId): Selection? {
        val page = document.findPage(pageId) ?: return null
        val local = localRangeOf(document, page) ?: return null
        val paragraphs = local.owner.flow.paragraphs
        return Selection(
            anchor = Cursor(paragraphs[local.startParaIndex].id, local.startCharOffset),
            focus = Cursor(paragraphs[local.endParaIndex].id, local.endCharOffset)
        )
    }

    /**
     * [selection] 이 텍스트를 걸친 시각 페이지가 2장 이상이면(흐름 무관) 그 전 구간(첫 걸친
     * 페이지의 시작 ~ 마지막 걸친 페이지의 끝)을, 아니면 `null` 을 돌려준다 — 전체 선택
     * ([EditorCommand.SelectPageText])이 표시 페이지 하나 대신 걸친 페이지 전체로 확장되는
     * 기준(ADR-0136). 걸친 페이지가 1장 이하인 선택(한 장 안 선택 · 페이지 경계만 덮은 선택)은
     * `null` 이다.
     *
     * [selection] 이 collapsed 이거나 정렬·흐름 구간 분해([Document.flowSegmentsBetween])가
     * 미해상이면 `null` — 호출자([EditorEngineImpl.resolveSelectAllRange])가 표시 페이지 단위로
     * 낙하한다.
     *
     * 걸침 판정은 각 흐름 구간의 owner 가 가진 시각 페이지(owner 자신 + `ephemeralPageIds`
     * 순, 각 페이지의 정규형 범위는 [localRangeOf])마다 구간 `[s, e)` 와 페이지 범위 `[ps, pe)`
     * 가 owner-local `(문단, char)` 사전식으로 겹치는지(`s < pe ∧ ps < e`)를 본다 — 새 정렬
     * 산식은 0 이다.
     */
    fun spannedRange(document: Document, selection: Selection): Selection? {
        if (selection.isCollapsed) return null
        val ordered = orderSelectionByDocumentPositionOrNull(document, selection) ?: return null
        val segments = document.flowSegmentsBetween(
            ordered.start.paragraphId, ordered.start.charOffset,
            ordered.end.paragraphId, ordered.end.charOffset
        ) ?: return null

        val spannedPageIds = mutableListOf<PageId>()
        for (segment in segments) {
            val visualPageIds = listOf(segment.owner.id) + segment.owner.ephemeralPageIds
            for (visualPageId in visualPageIds) {
                val visualPage = document.findPage(visualPageId) ?: continue
                val local = localRangeOf(document, visualPage) ?: continue
                val overlaps =
                    isBefore(segment.startParaIndex, segment.startCharOffset, local.endParaIndex, local.endCharOffset) &&
                        isBefore(local.startParaIndex, local.startCharOffset, segment.endParaIndex, segment.endCharOffset)
                if (overlaps) spannedPageIds += visualPageId
            }
        }

        if (spannedPageIds.size < 2) return null
        val first = rangeOf(document, spannedPageIds.first()) ?: return null
        val last = rangeOf(document, spannedPageIds.last()) ?: return null
        return Selection(anchor = first.anchor, focus = last.focus)
    }

    /** owner-local `(문단 index, char offset)` 사전식 순서 비교 — `(paraA,charA) < (paraB,charB)`. */
    private fun isBefore(paraA: Int, charA: Int, paraB: Int, charB: Int): Boolean =
        paraA < paraB || (paraA == paraB && charA < charB)

    /**
     * [localRangeOf] 반환값 — [rangeOf] 와 [spannedRange] 가 공유하는 owner-local 정규형 범위.
     */
    private data class LocalRange(
        val owner: PermanentPage,
        val startParaIndex: Int,
        val startCharOffset: Int,
        val endParaIndex: Int,
        val endCharOffset: Int
    )

    /**
     * [selection] 을 Document 순서로 정렬한 `(start, end)` 가 [range] 의 `(anchor, focus)` 와
     * 값 동일한가 — anchor/focus 방향 무관.
     *
     * [range] 는 [rangeOf] 산출물(anchor = 시작, focus = 끝, 정규화된 값)을 가정합니다.
     *
     * 비교는 [Cursor.samePositionAs] 로 affinity 무감이다 — [selection] 의 끝점이 어느
     * affinity 로 도달했든(예: 줄 끝 upstream 커서로 전체 선택) 논리 위치만 같으면 전부
     * 선택된 것으로 판정한다.
     */
    fun isFullySelected(document: Document, selection: Selection, range: Selection): Boolean {
        val ordered = orderSelectionByDocumentPosition(document, selection)
        return ordered.start.samePositionAs(range.anchor) && ordered.end.samePositionAs(range.focus)
    }
}
