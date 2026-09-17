package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.layout.model.CursorAffinity

/**
 * "표시 페이지가 담는 텍스트 전체" 를 [Selection] 으로 산출하는 순수 함수 모음 — 전체 선택
 * ([EditorCommand.SelectPageText])의 범위 SSoT.
 *
 * `SelectionText` / `SelectionOrdering` 과 같은 위치·가시성(`internal object`) — Domain Layer
 * 순수성 유지(`android.*` 의존 0), [Document] 모델만 읽습니다. 표시 페이지의 정체(어느
 * [PageId] 가 화면에 보이는 페이지인가) 는 호출자([EditorEngineImpl])가
 * `LayoutEngine.resolveCaretPosition` 으로 산출해 [rangeOf] 에 넘깁니다 — 본 object 는
 * `LayoutEngine` 의존 0.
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
     * 정규화는 하이라이트 시작(반개구간 첫 글자)이 그려지는 페이지와 표시 페이지 판정이
     * 갈리지 않게 한다(ADR-0093 "하이라이트된 장 = 파괴되는 장").
     */
    fun anchorPoint(document: Document, cursor: Cursor, selection: Selection): Cursor =
        if (selection.isCollapsed) {
            cursor
        } else {
            orderSelectionByDocumentPosition(document, selection).start.copy(affinity = CursorAffinity.Downstream)
        }

    /**
     * [pageId] 가 표시하는 텍스트 전체의 범위 — anchor = 시작, focus = 끝(정규형). 텍스트가
     * 없거나 해상 불가면 `null`.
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
    fun rangeOf(document: Document, pageId: PageId): Selection? {
        val page = document.findPage(pageId) ?: return null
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
                owner = document.findParentPermanentPage(pageId) ?: return null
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

        return Selection(
            anchor = Cursor(paragraphs[rawStartPara].id, rawStartChar),
            focus = Cursor(paragraphs[endPara].id, endChar)
        )
    }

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
