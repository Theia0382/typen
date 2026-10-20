package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.flowSegmentsBetween
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.document.isFormulaCharAt
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.FormulaTarget
import com.starpiece.docunote.domain.editor.LayoutBasis
import com.starpiece.docunote.domain.editor.PageTextSelection
import com.starpiece.docunote.domain.editor.SELECT_WORD_AT_UNRESOLVABLE_REASON
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.editor.SelectionFragment
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.TextBoundaryResolver
import com.starpiece.docunote.domain.editor.TextUnitRange
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import com.starpiece.docunote.domain.editor.orderSelectionByDocumentPosition
import com.starpiece.docunote.domain.editor.orderSelectionEndpoints
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * 텍스트 선택 표면 실행부 — 지점 기반 단어 · 문장 · 문단 선택, 끝점 정렬, 접기, 선택 범위 삭제, 전체
 * 선택과 그 활성 술어, 선택 텍스트 추출 (editor Spec §24 · §4.2.4).
 *
 * @property layoutEngine 호출 시점의 엔진 공급자 — 편집 엔진의 재바인딩을 따르도록 필드에 담지 않는다.
 * @property logger 강등 관측 채널.
 */
internal class SelectionEditing(
    private val layoutEngine: () -> LayoutEngine,
    private val logger: Logger
) {

    /**
     * editor Spec §24.10 / §24.1(단어 공용 게이트) — 지점 기반 텍스트 단위 선택.
     * [EditorCommand.SelectWordAt] (long-press,
     * `unit = Word`) 과 [EditorCommand.SelectTextUnitAt] (더블탭 `Sentence` · 트리플탭
     * `Paragraph`) 의 공용 실행부다.
     *
     * [pointPageLocal] 을 [LayoutEngine.hitTestText] 로 hit test 한 후, 그 위치가 실제 글자
     * box 안이면([isPointOnGlyphAt] — 세 단위가 공유하는 게이트, ADR-0116) [TextBoundaryResolver]
     * 로 [unit] 에 대응하는 범위(단어 / 문장 / 문단)를 산출해 selection 을 그 범위로 설정한다. 수식 위 hit 는 수식
     * 폭의 절반 기준으로 수식 앞 / 뒤에 붙으므로, hit offset 직전 글자가 수식이고 지점이 그 수식 box 안이면 그 수식
     * 글자를 기준으로 판정한다. `Word` 단위는 수식 위에서 그 수식 하나를 고른다(1 자 원자 — ADR-0281).
     * hit test 실패(적중 게이트 밖(텍스트 extent 밖 여백) / page 미발견 / 빈 슬라이스) 또는
     * hit 된 paragraph 가 Document 에서 발견되지 않으면 입력을 그대로 보존한
     * [ExecutionOutcome.NoOp] 을 반환한다. 범위가 없으면(공백 · 구두점 · 빈 문단 · 글자 box
     * 밖) cursor 만 그 지점에 배치하고 selection 을 collapse 한다 — outcome 은 [unit] 이
     * [TextSelectionUnit.Word] 면 [ExecutionOutcome.WordSelected] /
     * [ExecutionOutcome.WordAbsentCaretPlaced], 그 외(`Sentence`/`Paragraph`)면
     * [ExecutionOutcome.TextUnitSelected] / [ExecutionOutcome.TextUnitAbsentCaretPlaced] 로
     * 갈린다(어휘 보존, ADR-0116).
     *
     * [basis] 가 있으면 지점을 그 문서(조작 때 화면에 그려져 있던 문서)의 레이아웃으로 해석하고, 글자 box · 범위 판정도
     * 그 해석 문서로 한다 — 해석 규칙은 [resolveTextHit] 하나. 결과 선택은 지금 [document] 에 둔다(해석 문서와 지금
     * 문서에서 그 문단의 글자가 같으므로 범위가 같은 글자를 가리킨다).
     */
    fun selectTextUnit(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        pageId: PageId,
        pointPageLocal: PointEMU,
        unit: TextSelectionUnit,
        basis: LayoutBasis? = null
    ): EditorResult {
        val resolution = resolveTextHit(layoutEngine(), document, basis, pageId, pointPageLocal)
        val hitDocument = resolution.document
        logger.debug(
            EDITOR_ENGINE_LOG_TAG,
            "TextUnitAtPoint page=${pageId.raw.take(8)} pt=(${pointPageLocal.x},${pointPageLocal.y}) unit=$unit " +
                "hit=${resolution.hit?.let { "(p=${it.paragraphId.raw.take(8)},off=${it.charOffset})" } ?: "null"} " +
                "basis=${resolution.kind.name.lowercase()}"
        )
        val hit = resolution.hit
            ?: return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = SELECT_WORD_AT_UNRESOLVABLE_REASON
            )
        val paragraph = hitDocument.findParagraph(hit.paragraphId)
            ?: return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = SELECT_WORD_AT_UNRESOLVABLE_REASON
            )
        val hitCursor = Cursor(hit.paragraphId, hit.charOffset, hit.affinity)
        val glyphOffset = glyphOffsetUnderPoint(hitDocument, paragraph, pageId, hit.charOffset, pointPageLocal)
        val range = if (glyphOffset != null) {
            when (unit) {
                TextSelectionUnit.Word ->
                    // 수식은 1 자 원자라 그 수식 하나가 단어다(ADR-0281) — 단어 경계 탐색은 U+FFFC 를 단어로 보지 않는다
                    if (paragraph.isFormulaCharAt(glyphOffset)) {
                        TextUnitRange(glyphOffset, glyphOffset + 1)
                    } else {
                        TextBoundaryResolver.wordRangeAt(paragraph.plainText(), glyphOffset)
                    }
                TextSelectionUnit.Sentence ->
                    TextBoundaryResolver.sentenceRangeAt(paragraph.plainText(), glyphOffset)
                TextSelectionUnit.Paragraph ->
                    TextBoundaryResolver.paragraphRange(paragraph.plainText())
            }
        } else {
            null
        }
        if (range == null) {
            return EditorResult(
                document = document,
                cursor = hitCursor,
                selection = Selection.collapsed(hitCursor),
                outcome = textUnitAbsentOutcome(unit)
            )
        }
        val anchor = Cursor(hit.paragraphId, range.start)
        val focus = Cursor(hit.paragraphId, range.endExclusive)
        return EditorResult(
            document = document,
            cursor = focus,
            selection = Selection(anchor = anchor, focus = focus),
            outcome = textUnitSelectedOutcome(unit)
        )
    }

    /** [unit] 에 대응하는 "범위 선택됨" outcome — [TextSelectionUnit.Word] 는 어휘 보존. */
    private fun textUnitSelectedOutcome(unit: TextSelectionUnit): ExecutionOutcome =
        when (unit) {
            TextSelectionUnit.Word -> ExecutionOutcome.WordSelected
            TextSelectionUnit.Sentence, TextSelectionUnit.Paragraph ->
                ExecutionOutcome.TextUnitSelected(unit)
        }

    /** [unit] 에 대응하는 "범위 부재, caret 배치" outcome — [TextSelectionUnit.Word] 는 어휘 보존. */
    private fun textUnitAbsentOutcome(unit: TextSelectionUnit): ExecutionOutcome =
        when (unit) {
            TextSelectionUnit.Word -> ExecutionOutcome.WordAbsentCaretPlaced
            TextSelectionUnit.Sentence, TextSelectionUnit.Paragraph ->
                ExecutionOutcome.TextUnitAbsentCaretPlaced(unit)
        }

    /**
     * editor Spec §24.9 — [EditorCommand.AlignSelectionFocus] 실행부.
     *
     * [selection] 을 Document 순서로 정렬(`orderSelectionByDocumentPosition`)해 [edge] 가
     * 가리키는 끝(시작 / 끝)을 얻는다. 그 끝이 이미 [Selection.focus] 면 정렬할 것이 없어
     * `NoOp`. 아니면 anchor / focus 를 그대로 맞바꾼다 — 각 `Cursor` 인스턴스(affinity 포함)를
     * 재계산 없이 교환할 뿐이다. Document 는 무변동이며 cursor 는 새 focus 로 갱신된다.
     */
    fun alignSelectionFocus(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        edge: SelectionEdge
    ): EditorResult {
        if (selection.isCollapsed) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "AlignSelectionFocus selection collapsed"
            )
        }
        val ordered = orderSelectionByDocumentPosition(document, selection)
        val target = if (edge == SelectionEdge.Start) ordered.start else ordered.end
        if (selection.focus.samePositionAs(target)) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "AlignSelectionFocus already focus"
            )
        }
        val newFocus = selection.anchor
        val newAnchor = selection.focus
        return EditorResult(
            document = document,
            cursor = newFocus,
            selection = Selection(anchor = newAnchor, focus = newFocus),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * 지점 [pointPageLocal] 아래 수식 — 그 지점 아래 글자([glyphOffsetUnderPoint])가 수식이면 그 자리, 아니면 null
     * ([EditorEngine.formulaAt]).
     *
     * [basis] 가 있으면 그 문서(조작 때 화면에 그려져 있던 문서)의 레이아웃으로 해석한다 — 해석 규칙은 [resolveTextHit] 하나.
     * 단위 선택이 수식 하나를 고르는 지점과 같은 지점에서 값을 낸다(산식 공유).
     */
    fun formulaAt(document: Document, pageId: PageId, pointPageLocal: PointEMU, basis: LayoutBasis?): FormulaTarget? {
        val resolution = resolveTextHit(layoutEngine(), document, basis, pageId, pointPageLocal)
        val hit = resolution.hit ?: return null
        val paragraph = resolution.document.findParagraph(hit.paragraphId) ?: return null
        val glyphOffset = glyphOffsetUnderPoint(resolution.document, paragraph, pageId, hit.charOffset, pointPageLocal)
            ?: return null
        return if (paragraph.isFormulaCharAt(glyphOffset)) FormulaTarget(hit.paragraphId, glyphOffset) else null
    }

    /**
     * 지점 아래 글자의 offset — hit offset [hitOffset] 의 글자, 또는 수식 hit 가 절반 기준으로 수식 뒤(k + 1)에 붙은 경우의 그
     * 수식 글자(k). 어느 글자 box 에도 들지 않으면 null(글자 밖). 단위 선택 · 지점 아래 수식이 함께 쓰는 산식이다.
     */
    private fun glyphOffsetUnderPoint(
        document: Document,
        paragraph: Paragraph,
        pageId: PageId,
        hitOffset: Int,
        pointPageLocal: PointEMU
    ): Int? = when {
        isPointOnGlyphAt(document, pageId, paragraph.id, hitOffset, pointPageLocal) -> hitOffset
        hitOffset > 0 &&
            paragraph.isFormulaCharAt(hitOffset - 1) &&
            isPointOnGlyphAt(document, pageId, paragraph.id, hitOffset - 1, pointPageLocal) -> hitOffset - 1
        else -> null
    }

    /**
     * [hit] 의 charOffset 이 가리키는 글자의 실제 selection box 안에 [pointPageLocal] 이 있는지
     * 판정 — "본문 빈 공간" 위 long-press 를 caret 배치로 귀결시키는 술어다.
     *
     * `[charOffset, charOffset + 1)` 구간의 [LayoutEngine.resolveSelectionBounds] 로
     * 그 글자의 box 를 얻고, 같은 [pageId] fragment 의 rect 중 하나라도 점을 포함하면 글자
     * 위로 판정한다. 마지막 줄 아래(Y 밖) · 줄 끝 오른쪽(빈 range → rect 없음) · wrap 줄 끝
     * (다음 글자가 다음 줄) · 빈 문단 · 들여쓰기 왼쪽 여백이 모두 이 검사 하나로 걸러진다.
     */
    private fun isPointOnGlyphAt(
        document: Document,
        pageId: PageId,
        paragraphId: ParagraphId,
        charOffset: Int,
        pointPageLocal: PointEMU
    ): Boolean {
        val fragments = layoutEngine().resolveSelectionBounds(
            document = document,
            startParagraphId = paragraphId,
            startCharOffset = charOffset,
            endParagraphId = paragraphId,
            endCharOffset = charOffset + 1
        )
        val rects = fragments.filter { it.pageId == pageId }.flatMap { it.rects }
        return rects.any { it.contains(pointPageLocal.x, pointPageLocal.y) }
    }

    /**
     * editor Spec §24.5 — selection 을 Document 순서 시작점으로 collapse(cursor 도 그 지점).
     * 기준점은 [PageTextSelection.anchorPoint] — 전체 선택과 같은 함수이므로 collapse
     * 전후 [resolveDisplayPageId] 가 불변이다. Document 무변동.
     *
     * 이미 collapsed 인 selection 에 호출되면 [ExecutionOutcome.NoOp] 를 반환한다(변경 없음).
     *
     * [CursorNavigation.moveCursor] 의 [CursorTarget.Coordinate] 미해상 arm 이 비-collapsed 입력에 한해
     * 이 함수에 위임한다.
     */
    fun collapseSelection(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult {
        if (selection.isCollapsed) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "CollapseSelection selection already collapsed"
            )
        }
        val landing = PageTextSelection.anchorPoint(document, cursor, selection)
        return EditorResult(
            document = document,
            cursor = landing,
            selection = Selection.collapsed(landing),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * editor Spec §4.2.4 — 현재 selection 범위 삭제.
     *
     * collapsed selection · 어느 끝점이든 미해상 · offset 상한 초과는 [ExecutionOutcome.NoOp]
     * 로 강등한다. 선택이 하나의 흐름(PermanentPage) 안이면 그 구간만 지우고, 여러 흐름에
     * 걸쳐 있으면 [com.starpiece.docunote.domain.document.flowSegmentsBetween] 이 분해한
     * 구간마다 독립적으로 [deleteFlowCharRange] 를 적용한다 — 흐름끼리는 잇지 않고 페이지
     * 구조를 그대로 보존하며, reflow 는 바뀐 흐름 전부를 한 번의
     * [LayoutEngine.applyTextFlowChange] 로 요청한다(흐름 격리, ADR-0134 3항). 흐름 경계만
     * 덮어 실제 삭제 구간이 없는 선택은 입력 문서 인스턴스를 그대로 돌리는
     * [ExecutionOutcome.Success] 다(ADR-0134 6항). 성공 시 커서는 시작 흐름 구간 삭제의
     * 접합점([DeleteFlowRangeResult.joinPoint])에 놓이고 selection 은 그 지점에서 collapse 된다 — 대개 정렬된 시작점이고,
     * 블록 수식 문단 때문에 앞 빈 잔여를 지우거나 잇지 않으면 블록 수식 문단이 아닌 쪽의 이음 자리다(editor Spec §36).
     * 시작 흐름의 구간이 비어 버려지면(시작점이 그 흐름 끝) 정렬된 시작점이다.
     *
     * 끝점 해상은 [orderSelectionEndpoints] 의 non-null 반환에 기대지 않고 본 함수가 각각
     * [findOwningPermanentPage] 로 명시 검사한다 — 정렬 helper 의 동일 문단 단축 갈래는 owner
     * 해상을 하지 않고도 non-null 을 돌리므로, 그 값을 그대로 `!!` 하면 파괴 연산이 dispatch
     * 코루틴으로 NPE 를 새게 한다.
     */
    fun deleteSelection(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult {
        if (selection.isCollapsed) {
            return noOpResult(document, cursor, selection, "DeleteSelection with collapsed selection")
        }
        val ordered = orderSelectionEndpoints(document, selection)
            ?: return degradeCursorUnresolvable(logger, document, cursor, selection, selection.anchor.paragraphId, "DeleteSelection")
        val (start, end) = ordered
        val (startOwner, startIndex) = document.findOwningPermanentPage(start.paragraphId)
            ?: return degradeCursorUnresolvable(logger, document, cursor, selection, start.paragraphId, "DeleteSelection")
        val (endOwner, endIndex) = document.findOwningPermanentPage(end.paragraphId)
            ?: return degradeCursorUnresolvable(logger, document, cursor, selection, end.paragraphId, "DeleteSelection")
        val startLength = startOwner.flow.paragraphs[startIndex].textLength()
        val endLength = endOwner.flow.paragraphs[endIndex].textLength()
        if (start.charOffset !in 0..startLength || end.charOffset !in 0..endLength) {
            return noOpResult(document, cursor, selection, "DeleteSelection offset out of paragraph range")
        }
        val segments = document.flowSegmentsBetween(
            startParagraphId = start.paragraphId,
            startCharOffset = start.charOffset,
            endParagraphId = end.paragraphId,
            endCharOffset = end.charOffset
        ) ?: return degradeCursorUnresolvable(logger, document, cursor, selection, start.paragraphId, "DeleteSelection")

        val nonEmptySegments = segments.filterNot {
            it.startParaIndex == it.endParaIndex && it.startCharOffset == it.endCharOffset
        }
        val startCursor = Cursor(start.paragraphId, start.charOffset)
        if (nonEmptySegments.isEmpty()) {
            // 흐름 경계만 덮은 선택(구간이 전부 비어 있음) — 실 삭제가 없으므로 입력
            // document 인스턴스를 그대로 돌린다.
            return EditorResult(
                document = document,
                cursor = startCursor,
                selection = Selection.collapsed(startCursor),
                outcome = ExecutionOutcome.Success
            )
        }

        var newCursor = startCursor
        var updatedDocument = document
        val changedOwnerIds = mutableSetOf<PageId>()
        val invalidatedParagraphIds = mutableSetOf<ParagraphId>()
        for (segment in nonEmptySegments) {
            val deletion = deleteFlowCharRange(
                segment.owner.flow.paragraphs,
                FlowCharSpan(segment.startParaIndex, segment.startCharOffset, segment.endParaIndex, segment.endCharOffset)
            )
            val updatedOwner = segment.owner.copied(flow = TextFlow(paragraphs = deletion.newParagraphs))
            updatedDocument = updatedDocument.replacingPage(segment.owner.id, updatedOwner)
            changedOwnerIds += segment.owner.id
            invalidatedParagraphIds += deletion.invalidatedParagraphIds
            if (segment === segments.first()) {
                newCursor = Cursor(deletion.joinPoint.paragraphId, deletion.joinPoint.charOffset)
            }
        }

        val reflowed = layoutEngine().applyTextFlowChange(
            updatedDocument,
            changedPermanentPageIds = changedOwnerIds,
            invalidatedParagraphIds = invalidatedParagraphIds
        )
        return EditorResult(
            document = reflowed,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * 선택 인지 표시 페이지. collapsed 면 커서, 아니면 Document 순서 시작점
     * ([PageTextSelection.anchorPoint])의 표시 페이지를 [LayoutEngine.resolveCaretPosition] 으로
     * 해상한다(editor Spec §24.8). 전체 선택([resolveSelectAllRange])과 그 활성 술어
     * [canSelectPageText] 가 쓰는 합성 지점이다 — 페이지 삭제는 이 질의를 쓰지 않고 명령이 실은
     * 페이지를 대상으로 삼는다(editor Spec §8.7.1).
     */
    fun resolveDisplayPageId(document: Document, cursor: Cursor, selection: Selection): PageId? {
        val point = PageTextSelection.anchorPoint(document, cursor, selection)
        return layoutEngine().resolveCaretPosition(document, point.paragraphId, point.charOffset, point.affinity)
            ?.pageId
    }

    /**
     * editor Spec §24.8 — anchor point(collapsed 면 [cursor], 아니면 정렬 start)의 표시 페이지
     * 텍스트 범위. 해상 실패 · 텍스트 없음이면 `null`. [resolveSelectAllRange] 의 낙하 갈래로만
     * 쓰인다.
     */
    private fun resolvePageTextRange(document: Document, cursor: Cursor, selection: Selection): Selection? =
        resolveDisplayPageId(document, cursor, selection)?.let { PageTextSelection.rangeOf(document, it) }

    /**
     * editor Spec §24.8 — 전체 선택([EditorCommand.SelectPageText]) 대상 범위. [selection] 이
     * 텍스트를 걸친 시각 페이지가 2장 이상이면(흐름 무관) 그 전 구간([PageTextSelection.spannedRange]),
     * 아니면 표시 페이지 하나([resolvePageTextRange]) — ADR-0136.
     *
     * [selectPageText] 와 [canSelectPageText] 의 유일 합성 지점이다 — 같은 합성을 다른
     * 곳에서 다시 조립하지 않는다.
     */
    private fun resolveSelectAllRange(document: Document, cursor: Cursor, selection: Selection): Selection? =
        PageTextSelection.spannedRange(document, selection) ?: resolvePageTextRange(document, cursor, selection)

    /**
     * editor Spec §24.8 — 전체 선택 본문.
     *
     * 대상 범위에 선택할 텍스트가 없거나(범위 해상 실패) 이미 전부 선택돼 있으면
     * [ExecutionOutcome.NoOp] — document / cursor / selection 모두 입력 그대로 보존한다.
     * 성공 시 selection 은 산출된 범위(anchor = 시작, focus = 끝) 그대로이고 커서는 focus 에
     * 놓인다([selectTextUnit] / [CursorNavigation.extendSelection] 과 같은 처분).
     */
    fun selectPageText(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult {
        val range = resolveSelectAllRange(document, cursor, selection)
            ?: return noOpResult(document, cursor, selection, "SelectPageText no selectable text on display page")
        if (PageTextSelection.isFullySelected(document, selection, range)) {
            return noOpResult(document, cursor, selection, "SelectPageText already fully selected")
        }
        return EditorResult(
            document = document,
            cursor = range.focus,
            selection = range,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * editor Spec §24.8 — [EditorCommand.SelectPageText] 활성 술어. [resolveSelectAllRange] 로
     * 산출한 범위가 존재하고 아직 전부 선택돼 있지 않으면 true.
     */
    fun canSelectPageText(document: Document, cursor: Cursor, selection: Selection): Boolean =
        resolveSelectAllRange(document, cursor, selection)?.let { !PageTextSelection.isFullySelected(document, selection, it) }
            ?: false

    /**
     * editor Spec §24.2 / §13.1 — selection 범위의 흐름 조각 추출.
     *
     * collapsed 면 즉시 null. 아니면 [orderSelectionByDocumentPosition] 으로 anchor/focus 를
     * Document 순서로 정렬한 후 [SelectionFragment.extract] 순수 함수에 위임한다.
     */
    fun extractSelectedFragment(document: Document, selection: Selection): FlowFragment? {
        if (selection.isCollapsed) return null
        val ordered = orderSelectionByDocumentPosition(document, selection)
        return SelectionFragment.extract(document, ordered.start, ordered.end)
    }
}
