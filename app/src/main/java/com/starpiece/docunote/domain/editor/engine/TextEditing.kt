package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.model.isBlockFormula
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.editor.BackspaceImpact
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.INSERT_TEXT_EMPTY_REASON
import com.starpiece.docunote.domain.editor.REPLACE_FORMULA_NOT_FORMULA_REASON
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.CursorAffinity

/**
 * 텍스트 편집 실행부 — 삽입(줄바꿈 포함) · Backspace · Delete · 문단 나눔 (editor Spec §4.1 · §4.2).
 *
 * 모든 결과는 새 Document / Cursor / Selection 인스턴스로 돌려준다. 문서를 바꾼 뒤에는 그 시점의
 * [LayoutEngine] 에 reflow · EphemeralPage 자동 생성 · 소멸을 맡긴다(`applyTextFlowChange`).
 *
 * # 흐름(PermanentPage) 경계 차단 (I-FP5)
 *
 * 커서가 owner PermanentPage 의 첫 문단 offset 0 에 있을 때의 Backspace, 마지막 문단 끝에 있을 때의
 * Delete 는 다른 PermanentPage 의 문단과 병합하지 않는다 — Document 무변동 +
 * [ExecutionOutcome.BackspaceNoOp] 으로 보고한다. 흐름을 넘는 문단 병합은 명시 사용자 정책으로만
 * 허용한다(editor Spec §4.2.3).
 *
 * @property layoutEngine 호출 시점의 엔진 공급자 — 편집 엔진의 재바인딩을 따르도록 필드에 담지 않는다.
 * @property logger 강등 · 삽입 착지 관측 채널.
 */
internal class TextEditing(
    private val layoutEngine: () -> LayoutEngine,
    private val logger: Logger
) {

    /**
     * spec §4.1 — cursor 위치에 [text] 삽입.
     *
     * 1. 빈 [text] → no-op 반환 ([ExecutionOutcome.NoOp]).
     * 2. Domain Layer SSoT —
     *    [text] 안 `'\n'` 포함 시 [insertTextWithLineBreaks] 위임 (Domain Layer SSoT
     *    `\n` → paragraph break 분기).
     * 3. cursor.paragraphId owner PermanentPage 검색.
     * 4. paragraph 안 Run 컬렉션에 charOffset 위치에서 [text] 삽입 ([ParagraphRunEdits.insert]).
     * 5. 새 PermanentPage / 새 Document 생성 (immutable copy-on-write).
     * 6. [LayoutEngine.applyTextFlowChange] 호출 — reflow / EphemeralPage 자동 생성·소멸.
     * 7. cursor 를 `text.length` 만큼 전진.
     *
     * @param overrideFormat non-null 이면 cursor 위치의 기존 Run.format 대신 이 format 으로
     *        새 Run 을 생성합니다 (Pending Format 소비). null 이면 착지 Run 의 format 을 따릅니다.
     */
    fun insertText(
        document: Document,
        cursor: Cursor,
        text: String,
        overrideFormat: TextFormat? = null
    ): EditorResult {
        if (text.isEmpty()) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                reason = INSERT_TEXT_EMPTY_REASON
            )
        }

        // Domain Layer SSoT: newline 감지 시 paragraph split 자동 수행.
        // text 안 '\n' 포함 시 split + 순차 dispatch 위임. 미포함 시 본 path 보존 (재귀 무한 loop
        // 회피 정합 — 분기 가드 정합).
        if ('\n' in text) {
            return insertTextWithLineBreaks(document, cursor, text, overrideFormat)
        }

        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "InsertText"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val originalParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]

        val updatedParagraph = ParagraphRunEdits.insert(originalParagraph, cursor.charOffset, text, overrideFormat)
        val landed = updatedParagraph.findRunAtOffset(cursor.charOffset + 1)?.format
        logger.debug(
            EDITOR_ENGINE_LOG_TAG,
            "insertText landed: case=${if (overrideFormat != null) "override" else "inherit"} " +
                "len=${text.length} bold=${landed?.bold} italic=${landed?.italic} underline=${landed?.underline}"
        )
        val updatedPermanentPage = ownerPermanentPage.replacingParagraph(paragraphIndex, updatedParagraph)
        val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(cursor.paragraphId)
        )

        // ADR-0106 — 꽉 찬 비말단 줄 끝에 문자를 입력한 직후 caret 은 upstream(방금 친 글자 바로
        // 뒤)에 그린다. 엔진은 라인 격자를 모르므로 무조건 Upstream 을 싣고, 그 offset 이
        // 실제 wrap 경계가 아니면 소비 질의의 정규화가 Downstream 과 같은 결과로 되돌린다.
        //
        // 외부 선례와 반대 방향인 이유: CodeMirror 는 입력 직후 assoc 를 0 으로 리셋해 축을
        // 버린다. 그 편집기는 줄 끝이 공백 접힘·소프트 랩 옵션에 따라 "글자가 없는 자리" 일 수
        // 있어 앞 줄 끝을 고집할 근거가 약하지만, 우리 격자는 char-fill 이라 모든 wrap 경계가
        // 의미 있는 글자 바로 뒤다 — 방금 친 글자가 보이는 자리에 caret 을 두는 것이 사용자
        // 관측과 일치한다.
        val newCursor = cursor.copy(charOffset = cursor.charOffset + text.length, affinity = CursorAffinity.Upstream)
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * cursor 위치에 수식 하나를 넣는다 — [EditorCommand.InsertFormula].
     *
     * [piece] 는 조판이 끝난 조각이고 엔진을 부르지 않는다(ADR-0282). 인라인이면 커서 자리에 수식 Run 하나를, 블록이면 커서
     * 자리에 블록 수식 문단을 넣는다([insertBlockFormula]). 넣은 뒤 [insertText] 와 같은 reflow 경로를 타고, 커서는 수식 뒤 ·
     * Upstream 이다.
     *
     * @param format 넣을 수식 Run 의 서식
     */
    fun insertFormula(
        document: Document,
        cursor: Cursor,
        piece: FormulaPiece,
        format: TextFormat
    ): EditorResult = when (piece.display) {
        FormulaDisplay.INLINE -> insertInlineFormula(document, cursor, piece, format)
        FormulaDisplay.BLOCK -> insertBlockFormula(document, cursor, piece, format)
    }

    /** 커서 자리에 인라인 수식 Run 하나 — [insertFormula] 의 인라인 갈래. */
    private fun insertInlineFormula(
        document: Document,
        cursor: Cursor,
        piece: FormulaPiece,
        format: TextFormat
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "InsertFormula"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val formulaRun = Run(id = RunId.generate(), text = Run.FORMULA_CHAR.toString(), format = format, formula = piece)
        val updatedParagraph = ParagraphRunEdits.insertFormula(
            ownerPermanentPage.flow.paragraphs[paragraphIndex], cursor.charOffset, formulaRun
        )
        val updatedPermanentPage = ownerPermanentPage.replacingParagraph(paragraphIndex, updatedParagraph)
        val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(cursor.paragraphId)
        )
        val newCursor = cursor.copy(charOffset = cursor.charOffset + 1, affinity = CursorAffinity.Upstream)
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * 커서 자리에 블록 수식 문단을 넣는다 — [insertFormula] 의 블록 갈래(editor Spec §36).
     *
     * 커서 문단 `P` · offset `c` · 길이 `L` 에 대해 위에서부터 첫 일치:
     *
     * | 조건 | 결과(`P` 자리) |
     * |---|---|
     * | `P` 가 블록 수식 문단, `c == 0` | `[새 블록, P]` |
     * | `P` 가 블록 수식 문단, `c == 1` | `[P, 새 블록]` |
     * | `L == 0` | `P` 가 블록 수식 문단이 된다(id 유지) |
     * | `c == 0` | `[새 블록, P]` |
     * | `c == L` | `[P, 새 블록]` |
     * | 그 밖 | `P` 를 `c` 에서 나눠 그 사이에 새 블록 |
     *
     * 블록 수식 문단의 서식은 [BlockFormulaParagraphs.blockFormat] (`P` 의 서식에서 정렬 가운데 · 첫 줄 들여쓰기 0). 커서는
     * 블록 수식 문단의 수식 뒤(offset 1) · Upstream 이다.
     */
    private fun insertBlockFormula(
        document: Document,
        cursor: Cursor,
        piece: FormulaPiece,
        format: TextFormat
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "InsertFormula"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val host = ownerPermanentPage.flow.paragraphs[paragraphIndex]
        val offset = cursor.charOffset
        val length = host.textLength()
        val formulaRun = Run(id = RunId.generate(), text = Run.FORMULA_CHAR.toString(), format = format, formula = piece)
        val becomesBlock = length == 0 && !host.isBlockFormula()
        val block = Paragraph(
            id = if (becomesBlock) host.id else ParagraphId.generate(),
            format = BlockFormulaParagraphs.blockFormat(host.format),
            runs = listOf(formulaRun)
        )

        val replacement: List<Paragraph> = when {
            becomesBlock -> listOf(block)
            offset == 0 -> listOf(block, host)
            host.isBlockFormula() || offset == length -> listOf(host, block)
            else -> {
                val (left, right) = ParagraphRunEdits.splitAt(host, offset)
                listOf(left, block, right)
            }
        }

        val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
            removeAt(paragraphIndex)
            addAll(paragraphIndex, replacement)
        }
        val updatedPermanentPage = ownerPermanentPage.copied(flow = TextFlow(paragraphs = newParagraphs.toList()))
        val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = replacement.map { it.id }.toSet()
        )
        val newCursor = Cursor(paragraphId = block.id, charOffset = 1, affinity = CursorAffinity.Upstream)
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * [paragraphId] 의 [charOffset] 자리 수식 Run 의 수식 조각을 [piece] 로 바꾼다 — [EditorCommand.ReplaceFormula].
     *
     * 커서 · 선택은 그대로다. 그 자리가 수식 Run 이 아니거나 그 수식과 [piece] 의 표시 형식이 다르면 NoOp(문서 무변경) —
     * 인라인 ↔ 블록 전환은 문단 구조를 바꾸므로 이 명령이 하지 않는다.
     */
    fun replaceFormula(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        paragraphId: ParagraphId,
        charOffset: Int,
        piece: FormulaPiece
    ): EditorResult {
        val (ownerPermanentPage, paragraphIndex) = document.findOwningPermanentPage(paragraphId)
            ?: return noOpResult(document, cursor, selection, REPLACE_FORMULA_NOT_FORMULA_REASON)
        val updatedParagraph =
            ParagraphRunEdits.replaceFormula(ownerPermanentPage.flow.paragraphs[paragraphIndex], charOffset, piece)
                ?: return noOpResult(document, cursor, selection, REPLACE_FORMULA_NOT_FORMULA_REASON)
        val updatedPermanentPage = ownerPermanentPage.replacingParagraph(paragraphIndex, updatedParagraph)
        val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)
        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(paragraphId)
        )
        return EditorResult(
            document = reflowedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * `\n` 포함 [text] 의 split + 순차 dispatch.
     *
     * # 배경
     *
     * 텍스트 안 `'\n'` 을 문단 분리로 바꾸는 책임은 Domain Layer 의 이 경로가 단독으로 가진다.
     * 외부 진입점 (Soft IME `commitText("\n")` / 외장 키보드 `onPreviewKeyEvent` Enter / paste)
     * 무관 단일 진입점 정합 — SRP / SSoT / DIP / DRY.
     *
     * # 알고리즘
     *
     * 1. [text].split('\n') 산출 — N+1 segments (N = `'\n'` count).
     * 2. 각 segment 순차 dispatch:
     *    - `segment.isNotEmpty()` → [insertText] 재귀 호출 (segment 안 `'\n'` 0 — 분기
     *      가드로 무한 loop 회피).
     *    - 마지막 segment 가 아니라면 [insertParagraphBreak] 호출 (paragraph break).
     * 3. 각 단계 atomic — Document / cursor 갱신 후 다음 단계 입력으로 전달.
     *
     * # overrideFormat 전파 정책 (삽입 시작점 한정 + carrier 승계)
     *
     * Pending Format 은 "다음 입력에 적용할 서식"의 transient state 이므로 [overrideFormat] 은
     * 삽입 시작점에만 적용된다 — 첫 segment 가 비어있지 않으면 그 segment 의 [insertText]
     * 가 소비하고, 첫 segment 가 비어있으면(override 가 소비될 삽입이 없음) 첫
     * [insertParagraphBreak] 호출의 `seedFormat` 으로 대신 전달한다. 이후 segment 의
     * 서식은 override 가 아니라 [insertParagraphBreak] 의 분할 산식이 결정한다 — 매
     * break 가 분리 지점의 실효 서식(직전 Run 또는 기존 carrier)을 다음 문단의 carrier 로
     * 시드하므로, override 없이도 분리 지점 서식이 자연히 다음 segment 로 이어진다.
     * 예: "Hello\nWorld" + overrideFormat=Bold → "Hello" (Bold) + Break(seed=직전 Run=Bold) +
     * "World" (Bold 승계). "\nHello" + overrideFormat=Bold → Break(seed=Bold) + "Hello" (Bold
     * carrier 착지).
     *
     * # 예시
     *
     * - `text == "\n"` → split == ["", ""] → InsertParagraphBreak 단독 (segment 0 empty skip;
     *   index<size-1 → break, seedFormat=overrideFormat; segment 1 empty skip; index==size-1 →
     *   no break).
     * - `text == "Hello\nWorld"` → InsertText("Hello", override) + InsertParagraphBreak(seed=null,
     *   분할 산식이 "Hello" 의 format 을 승계) + InsertText("World", override=null).
     * - `text == "\nHello"` → InsertParagraphBreak(seed=override) + InsertText("Hello",
     *   override=null — carrier 가 override 서식으로 착지).
     * - `text == "Hello\n"` → InsertText("Hello") + InsertParagraphBreak(seed=null).
     * - `text == "\n\n"` → InsertParagraphBreak(seed=overrideFormat) +
     *   InsertParagraphBreak(seed=null — carrier 승계 연쇄).
     * - `text == "A\nB\nC"` → InsertText("A") + Break(seed=null) + InsertText("B") +
     *   Break(seed=null) + InsertText("C").
     *
     * # outcome 정책
     *
     * 모든 sub-step 의 outcome 가운데 마지막 non-NoOp outcome 으로 합성. 모든 step 이 NoOp 인
     * 케이스는 본 helper 진입 자체가 `'\n' in text` 조건을 통과한 경우뿐인데, 이 경우 split
     * 결과 segments.size >= 2 이므로 최소 1 회의 [insertParagraphBreak] 가 dispatch 되어
     * mutation 이 발생합니다 — 따라서 결과 outcome 은 [ExecutionOutcome.Success] 로 단일화.
     *
     * @param document 현재 [Document].
     * @param cursor 현재 [Cursor].
     * @param text 삽입 text — 호출자는 `'\n' in text` 가 true 임을 보장 (분기 가드 정합).
     * @param overrideFormat Pending Format 소비용 명시 format. 삽입 시작점(첫 segment 또는
     *        첫 break 의 carrier 시드)에만 적용.
     * @return 최종 [EditorResult] — 모든 sub-step 누적 결과.
     */
    private fun insertTextWithLineBreaks(
        document: Document,
        cursor: Cursor,
        text: String,
        overrideFormat: TextFormat? = null
    ): EditorResult {
        val segments = text.split('\n')
        var currentDocument = document
        var currentCursor = cursor
        var currentSelection = Selection.collapsed(cursor)
        var lastOutcome: ExecutionOutcome = ExecutionOutcome.Success

        segments.forEachIndexed { index, segment ->
            // 1. segment 가 non-empty 면 InsertText 처리 (재귀 — '\n' 미포함 보장).
            if (segment.isNotEmpty()) {
                // overrideFormat 은 첫 segment (index == 0) 에만 적용.
                val segmentOverrideFormat = if (index == 0) overrideFormat else null
                val insertResult = insertText(
                    currentDocument, currentCursor, segment, segmentOverrideFormat
                )
                currentDocument = insertResult.document
                currentCursor = insertResult.cursor
                currentSelection = insertResult.selection
                lastOutcome = insertResult.outcome
            }
            // 2. 마지막 segment 가 아니면 InsertParagraphBreak 처리.
            if (index < segments.size - 1) {
                // 첫 segment 가 비어 overrideFormat 이 삽입으로 소비되지 못한 경우에 한해
                // 첫 break 의 carrier 시드로 대신 전달한다 (ADR-0041 / editor Spec §20.3 —
                // override 전달 시 그 값 우선).
                val breakSeedFormat = if (index == 0 && segments[0].isEmpty()) overrideFormat else null
                val breakResult =
                    insertParagraphBreak(currentDocument, currentCursor, breakSeedFormat)
                currentDocument = breakResult.document
                currentCursor = breakResult.cursor
                currentSelection = breakResult.selection
                lastOutcome = breakResult.outcome
            }
        }

        return EditorResult(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection,
            outcome = lastOutcome
        )
    }

    /**
     * spec §4.2 — Backspace 처리.
     *
     * [resolveBackspaceImpactRange] 의 결과 [BackspaceImpact] 분기:
     *   - [BackspaceImpact.WithinParagraph] → paragraph 안 char 삭제 ([deleteWithinParagraph]).
     *   - [BackspaceImpact.MergeWithPreviousParagraph] → 직전 paragraph 와 병합 ([mergeWithPreviousParagraph]).
     *   - [BackspaceImpact.NoOp] → I-FP5 강제 no-op (Document 무변동 + BackspaceNoOp outcome).
     *   - [BackspaceImpact.None] → cursor 가 유효 paragraph 에 매핑되지 않음 → [degradeCursorUnresolvable]
     *     로 NoOp 강등 (ADR-0031 규정 4 전반부).
     */
    fun deleteBackward(document: Document, cursor: Cursor): EditorResult {
        val impact = resolveBackspaceImpactRange(document, cursor)
        return when (impact) {
            is BackspaceImpact.WithinParagraph ->
                deleteWithinParagraph(document, cursor, impact)
            is BackspaceImpact.MergeWithPreviousParagraph ->
                mergeWithPreviousParagraph(document, cursor, impact)
            BackspaceImpact.NoOp -> EditorResult(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                outcome = ExecutionOutcome.BackspaceNoOp(
                    reason = "first-char-of-permanent-page (I-FP5 enforced)"
                )
            )
            BackspaceImpact.None ->
                degradeCursorUnresolvable(
                    logger = logger,
                    document = document,
                    cursor = cursor,
                    selection = Selection.collapsed(cursor),
                    unresolvedParagraphId = cursor.paragraphId,
                    commandName = "DeleteBackward"
                )
        }
    }

    /**
     * spec §4.2 — Delete (정방향 삭제) 처리. [deleteBackward] 의 대칭.
     *
     * 1. cursor 가 paragraph 끝 + 마지막 paragraph + 마지막 PermanentPage → no-op.
     * 2. cursor 가 paragraph 끝 + 같은 PermanentPage 의 다음 paragraph 존재 → 다음 paragraph 와 병합.
     * 3. cursor 가 paragraph 끝 + PermanentPage 의 마지막 paragraph + 다음 PermanentPage 존재 → no-op
     *    (I-FP5 강제 — cross-PermanentPage 병합 차단, Backspace 와 대칭).
     * 4. cursor 가 paragraph 중간 → paragraph 안 char 삭제.
     */
    fun deleteForward(document: Document, cursor: Cursor): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "DeleteForward"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val currentParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]
        val paragraphLength = currentParagraph.runs.sumOf { it.text.length }

        // Case A: paragraph 중간 — 단순 char 삭제.
        if (cursor.charOffset < paragraphLength) {
            val updatedParagraph = ParagraphRunEdits.deleteCharAt(currentParagraph, cursor.charOffset)
            val updatedPermanentPage = ownerPermanentPage.replacingParagraph(paragraphIndex, updatedParagraph)
            val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)
            val reflowedDocument = layoutEngine().applyTextFlowChange(
                document = updatedDocument,
                changedPermanentPageIds = setOf(ownerPermanentPage.id),
                invalidatedParagraphIds = setOf(cursor.paragraphId)
            )
            return EditorResult(
                document = reflowedDocument,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                outcome = ExecutionOutcome.Success
            )
        }

        // cursor 가 paragraph 끝 (charOffset == paragraphLength).
        val isLastParagraphInPage = paragraphIndex == ownerPermanentPage.flow.paragraphs.lastIndex

        // Case B: paragraph 끝 + 같은 PermanentPage 안 다음 paragraph 존재 → 다음 paragraph 와 병합.
        if (!isLastParagraphInPage) {
            val nextParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex + 1]
            val mergedParagraph = ParagraphRunEdits.mergeContent(currentParagraph, nextParagraph)
            val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
                set(paragraphIndex, mergedParagraph)
                removeAt(paragraphIndex + 1)
            }
            val updatedPermanentPage = ownerPermanentPage.copied(flow = TextFlow(paragraphs = newParagraphs.toList()))
            val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)
            val reflowedDocument = layoutEngine().applyTextFlowChange(
                document = updatedDocument,
                changedPermanentPageIds = setOf(ownerPermanentPage.id),
                invalidatedParagraphIds = setOf(currentParagraph.id, nextParagraph.id)
            )
            // cursor 는 mergedParagraph (currentParagraph.id) 의 paragraphLength 위치 보존.
            return EditorResult(
                document = reflowedDocument,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                outcome = ExecutionOutcome.Success
            )
        }

        // Case C: paragraph 끝 + PermanentPage 의 마지막 paragraph → I-FP5 강제 no-op.
        // (Backspace 의 NoOp 과 대칭 — cross-PermanentPage 병합은 명시 사용자 정책으로만 허용)
        return EditorResult(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            outcome = ExecutionOutcome.BackspaceNoOp(
                reason = "last-char-of-permanent-page (I-FP5 enforced for DeleteForward)"
            )
        )
    }

    /**
     * Backspace 의 영향 범위 결정 — cursor 의 owner PermanentPage 안으로 한정 (I-FP5 강제).
     *
     * # 분기
     *
     * - cursor.charOffset > 0 → [BackspaceImpact.WithinParagraph]
     * - cursor.charOffset == 0 + paragraphIndex > 0 → [BackspaceImpact.MergeWithPreviousParagraph]
     * - cursor.charOffset == 0 + paragraphIndex == 0 → [BackspaceImpact.NoOp] (PermanentPage
     *   첫 char — I-FP5 강제)
     * - cursor.paragraphId 가 어떤 PermanentPage 에도 속하지 않음 → [BackspaceImpact.None]
     */
    private fun resolveBackspaceImpactRange(
        document: Document,
        cursor: Cursor
    ): BackspaceImpact {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return BackspaceImpact.None
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second

        if (cursor.charOffset > 0) {
            return BackspaceImpact.WithinParagraph(
                pageId = ownerPermanentPage.id,
                paragraphId = cursor.paragraphId
            )
        }

        // cursor.charOffset == 0
        if (paragraphIndex > 0) {
            val previousParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex - 1]
            return BackspaceImpact.MergeWithPreviousParagraph(
                pageId = ownerPermanentPage.id,
                previousParagraphId = previousParagraph.id,
                currentParagraphId = cursor.paragraphId
            )
        }

        // cursor 가 owner PermanentPage 의 첫 paragraph 의 charOffset == 0 — I-FP5 강제 no-op.
        // cross-PermanentPage 의 paragraph 병합은 명시 사용자 정책으로만 허용 (spec §4.2.2).
        return BackspaceImpact.NoOp
    }

    /**
     * paragraph 안 char 삭제 — cursor.charOffset - 1 위치 char 삭제.
     */
    fun deleteWithinParagraph(
        document: Document,
        cursor: Cursor,
        impact: BackspaceImpact.WithinParagraph
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(impact.paragraphId)
            ?: return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = impact.paragraphId,
                commandName = "DeleteBackward"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val originalParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]

        val updatedParagraph = ParagraphRunEdits.deleteCharAt(originalParagraph, cursor.charOffset - 1)
        val updatedPermanentPage = ownerPermanentPage.replacingParagraph(paragraphIndex, updatedParagraph)
        val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(impact.paragraphId)
        )

        // 삭제 뒤 caret 은 항상 그 자리의 downstream 자리다(ADR-0106) — 삭제는 wrap 경계를
        // 만드는 입력이 아니라 없애는 입력이라 Upstream 을 실을 근거가 없다.
        val newCursor = cursor.copy(charOffset = cursor.charOffset - 1, affinity = CursorAffinity.Downstream)
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * 직전 paragraph 와 현재 paragraph 병합 — paragraph break 삭제 + Run 컬렉션 합산.
     *
     * 병합 후 cursor 는 직전 paragraph 의 끝 (= 직전 paragraph 의 paragraphLength) 으로 이동.
     */
    fun mergeWithPreviousParagraph(
        document: Document,
        cursor: Cursor,
        impact: BackspaceImpact.MergeWithPreviousParagraph
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(impact.previousParagraphId)
            ?: return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = impact.previousParagraphId,
                commandName = "DeleteBackward"
            )
        val ownerPermanentPage = ownerLookup.first
        val previousIndex = ownerLookup.second
        val previousParagraph = ownerPermanentPage.flow.paragraphs[previousIndex]
        val currentParagraph = ownerPermanentPage.flow.paragraphs[previousIndex + 1]

        require(currentParagraph.id == impact.currentParagraphId) {
            "Adjacent paragraph mismatch: expected ${impact.currentParagraphId.raw}, " +
                "found ${currentParagraph.id.raw}"
        }

        val previousLength = previousParagraph.runs.sumOf { it.text.length }
        val mergedParagraph = ParagraphRunEdits.mergeContent(previousParagraph, currentParagraph)

        val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
            set(previousIndex, mergedParagraph)
            removeAt(previousIndex + 1)
        }
        val updatedPermanentPage = ownerPermanentPage.copied(flow = TextFlow(paragraphs = newParagraphs.toList()))
        val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(previousParagraph.id, currentParagraph.id)
        )

        // cursor 는 병합된 paragraph (previousParagraph.id 보존) 의 previousLength 위치로 이동.
        val newCursor = Cursor(
            paragraphId = previousParagraph.id,
            charOffset = previousLength
        )
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * spec §4.1 변형 — Enter 키 시나리오. cursor 위치에서 paragraph 를 두 paragraph 로 split.
     *
     * # 알고리즘
     *
     * 1. cursor.paragraphId 의 owner [PermanentPage] 를 lookup
     *    ([com.starpiece.docunote.domain.document.findOwningPermanentPage]).
     * 2. cursor 가 가리키는 paragraph 를 [ParagraphRunEdits.splitAt] 로 두 paragraph 로 분할.
     *    leftPart 는 원본 [ParagraphId] 승계, rightPart 는 새 [ParagraphId] 발급.
     *    [com.starpiece.docunote.domain.document.model.ParagraphFormat] 은 양쪽 paragraph 모두
     *    원본 값을 보존.
     * 3. owner [PermanentPage] 의 `flow.paragraphs` 안 paragraphIndex 위치를 leftPart 로 교체 +
     *    paragraphIndex + 1 위치에 rightPart 삽입 (immutable copy-on-write).
     * 4. [LayoutEngine.applyTextFlowChange] 호출 — `invalidatedParagraphIds` 에 leftPart 의
     *    [ParagraphId] (원본 보존) 와 rightPart 의 [ParagraphId] (신규) 두 개 모두 포함.
     * 5. cursor 를 rightPart 의 charOffset 0 으로 이동. [Cursor] 는 페이지 정체를 보유하지
     *    않으므로 별도 재해석 없이 (rightPart.id, 0) 로 직접 조립한다 — 표시 페이지가 필요한
     *    소비자는 [LayoutEngine.resolveCaretPosition] 을 소비 시점에 호출한다.
     *
     * # 빈 문단 문자 서식 carrier 시드
     *
     * split 조립 직후, reflow 이전에 좌우 빈 part 에 문자 서식 carrier(zero-length [Run])를
     * 시드한다. 승계 기준은 분할 전 원본 paragraph 에 대한
     * `originalParagraph.[com.starpiece.docunote.domain.document.findRunAtOffset]([cursor].charOffset)`
     * 이다 (경계 정책 — offset 이 정확히 Run 경계면 직전 Run, `charOffset == 0` 이면 첫 Run).
     *
     * - **leftPart** (charOffset == 0 으로 비는 경우): `runs.isEmpty()` 이고 원본 승계값이
     *   non-null 이면 그 값으로 carrier 를 시드한다 — [seedFormat] 은 적용하지 않는다
     *   (override 는 커서를 따라가는 rightPart 전용 의도이고 leftPart 는 커서가 떠나는 쪽이다).
     * - **rightPart** (charOffset == paragraphLength 로 비는 경우, 또는 Run 경계 중간 분할로
     *   비어있지 않게 남는 경우): 유효 서식 = `[seedFormat] ?: 원본 승계값`. `runs.isEmpty()`
     *   이면 그 값으로 carrier 를 시드한다. `runs`가 비어있지 않더라도 그 선두 Run 의 format 이
     *   유효 서식과 다르면(Run 경계 중간 Enter) 선두에 carrier 를 조건부로 시드한다 — Run 내부
     *   분할이거나 이미 같은 서식이면 무변경.
     * - 원본 paragraph 가 빈 runs (승계 원천 없음, legacy)면 시드를 생략한다.
     *
     * @param seedFormat non-null 이면 rightPart 시드에 원본 승계값보다 우선 적용한다
     *   ([insertTextWithLineBreaks] 가 첫 segment 가 빈 override 소비 실패분을 전달하는
     *   전용 경로 — 공개 명령 경로는 항상 null).
     *
     * # invariant 정합
     *
     * - **I-PA2** ([Paragraph.runs] 안 [com.starpiece.docunote.domain.document.model.RunId] 유일):
     *   leftPart / rightPart 모두 [ParagraphRunEdits.splitAt] 가 boundary 에서 split 시 새
     *   RunId 발급 (Run 가로지름 시), 그 외에는 원본 RunId 보존 — 결과 paragraph 안에서 RunId
     *   유일성 보장. carrier 시드가 발급하는 RunId 도 [RunId.generate] 로 신규 발급되어 유일성을
     *   해치지 않는다.
     * - **I-D7** ([ParagraphId] Document 안 유일): rightPart 는 [ParagraphId.generate] 로 신규
     *   발급 (Document 차원에서 유일). leftPart 는 원본 [ParagraphId] 승계 — 호출 직전 Document
     *   에 1 회만 등장하던 paragraph 가 split 후에도 1 회만 등장 (I-TF4 / I-D7 정합).
     */
    fun insertParagraphBreak(
        document: Document,
        cursor: Cursor,
        seedFormat: TextFormat? = null
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "InsertParagraphBreak"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val originalParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]

        val (splitLeftPart, splitRightPart) =
            ParagraphRunEdits.splitAt(originalParagraph, cursor.charOffset)
        val inheritedFormat = originalParagraph.findRunAtOffset(cursor.charOffset)?.format
        val leftPart = if (splitLeftPart.runs.isEmpty() && inheritedFormat != null) {
            Paragraph(
                id = splitLeftPart.id,
                format = splitLeftPart.format,
                runs = listOf(Run(id = RunId.generate(), text = "", format = inheritedFormat, formula = null))
            )
        } else {
            splitLeftPart
        }
        val rightFormat = seedFormat ?: inheritedFormat
        val rightPart = when {
            rightFormat == null -> splitRightPart
            splitRightPart.runs.isEmpty() -> Paragraph(
                id = splitRightPart.id,
                format = splitRightPart.format,
                runs = listOf(Run(id = RunId.generate(), text = "", format = rightFormat, formula = null))
            )
            splitRightPart.runs.first().format != rightFormat -> Paragraph(
                id = splitRightPart.id,
                format = splitRightPart.format,
                runs = listOf(Run(id = RunId.generate(), text = "", format = rightFormat, formula = null)) +
                    splitRightPart.runs
            )
            else -> splitRightPart
        }

        val updatedParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
            set(paragraphIndex, leftPart)
            add(paragraphIndex + 1, rightPart)
        }
        val updatedPermanentPage = ownerPermanentPage.copied(flow = TextFlow(paragraphs = updatedParagraphs.toList()))
        val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(leftPart.id, rightPart.id)
        )

        // cursor 는 rightPart 의 charOffset 0 으로 이동 — Cursor 는 페이지 정체를 보유하지
        // 않으므로 표시 페이지 재해석 없이 직접 조립한다. 문단 머리(offset 0)는 어느 격자에서도
        // wrap 경계가 아니므로 시각 축은 기본값 Downstream 이다.
        val newCursor = Cursor(
            paragraphId = rightPart.id,
            charOffset = 0
        )
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }
}
