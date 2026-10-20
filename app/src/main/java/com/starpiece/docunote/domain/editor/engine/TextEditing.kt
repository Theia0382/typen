package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.formulaRunAt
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
import com.starpiece.docunote.domain.editor.BLOCK_FORMULA_BOUNDARY_REASON
import com.starpiece.docunote.domain.editor.BackspaceImpact
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.INSERT_TEXT_EMPTY_REASON
import com.starpiece.docunote.domain.editor.REMOVE_FORMULA_NOT_FORMULA_REASON
import com.starpiece.docunote.domain.editor.REPLACE_FORMULA_NOT_FORMULA_REASON
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.fragment.FragmentParagraph
import com.starpiece.docunote.domain.editor.fragment.FragmentPiece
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
 * # 블록 수식 문단 (editor Spec §36)
 *
 * 블록 수식 문단(수식 Run 하나만 담은 문단 — I-PA4)에는 다른 내용을 넣지 않는다. 그 안의 입력은 이웃 새 문단으로 보내고
 * ([routeOutOfBlockFormula]), 문단 병합은 [BlockFormulaParagraphs.joinOf] 의 처분을 따른다 — 잇지 않는 경계에서는 문서를
 * 그대로 두고 커서만 옮긴 [ExecutionOutcome.BackspaceNoOp] 이다. 블록 수식 문단에서 갈라져 나왔거나 수식을 잃은 문단은
 * 이웃 서식([BlockFormulaParagraphs.neighborFormat])을 받는다.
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

        // 블록 수식 문단 안에서 친 글자는 이웃 새 문단으로 간다(editor Spec §36) — 옮긴 커서는 블록 문단 밖이라 한 번에 끝난다.
        routeOutOfBlockFormula(document, cursor)?.let { (routedDocument, routedCursor) ->
            return insertText(routedDocument, routedCursor, text, overrideFormat)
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

    /**
     * 커서 자리에 인라인 수식 Run 하나 — [insertFormula] 의 인라인 갈래. 커서가 블록 수식 문단 안이면 이웃 새 문단에 넣는다
     * ([routeOutOfBlockFormula]).
     */
    private fun insertInlineFormula(
        document: Document,
        cursor: Cursor,
        piece: FormulaPiece,
        format: TextFormat
    ): EditorResult {
        routeOutOfBlockFormula(document, cursor)?.let { (routedDocument, routedCursor) ->
            return insertInlineFormula(routedDocument, routedCursor, piece, format)
        }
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
     * [cursor] 가 블록 수식 문단 안이면, 그 문단 앞(수식 앞 — offset 0) · 뒤(수식 뒤 — offset 1)에 빈 새 문단을 넣은 문서와
     * 그 새 문단 머리 커서를 돌려준다 — 블록 수식 문단에는 수식만 둔다(I-PA4 · editor Spec §36).
     *
     * 새 문단은 carrier 하나(서식 = [carrierFormat], 없으면 블록 수식 Run 의 서식 — 승계 기준 F)이고, 문단 서식은 이웃 서식
     * ([BlockFormulaParagraphs.neighborFormat])이다. reflow 는 하지 않는다 — 이어서 넣는 쪽이 한다. 블록 수식 문단이 아니거나
     * 커서 문단을 찾지 못하면 null.
     */
    private fun routeOutOfBlockFormula(
        document: Document,
        cursor: Cursor,
        carrierFormat: TextFormat? = null
    ): Pair<Document, Cursor>? {
        val (ownerPermanentPage, paragraphIndex) = document.findOwningPermanentPage(cursor.paragraphId) ?: return null
        val block = ownerPermanentPage.flow.paragraphs[paragraphIndex]
        if (!block.isBlockFormula()) return null

        val insertIndex = if (cursor.charOffset == 0) paragraphIndex else paragraphIndex + 1
        val carrier = Run(id = RunId.generate(), text = "", format = carrierFormat ?: block.runs.single().format, formula = null)
        val paragraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
            add(insertIndex, Paragraph(id = ParagraphId.generate(), format = block.format, runs = listOf(carrier)))
        }
        paragraphs[insertIndex] = paragraphs[insertIndex].withFormat(BlockFormulaParagraphs.neighborFormat(paragraphs, insertIndex))
        val routedPage = ownerPermanentPage.copied(flow = TextFlow(paragraphs = paragraphs.toList()))
        return document.replacingPage(ownerPermanentPage.id, routedPage) to Cursor(paragraphs[insertIndex].id, 0)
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
     * 커서 자리에 흐름 조각을 넣는다 — [EditorCommand.InsertFragment] (editor Spec §37).
     *
     * 결과 문단 배치는 "조각 문단마다 한 줄인 평문 붙여넣기" 와 같고, 블록 수식 문단은 언제나 혼자 한 문단이다. 텍스트 조각은
     * 모두 [textFormat] ?: 접합점 착지 서식 하나로 넣는다 — 붙여 넣은 수식 뒤 텍스트가 그 수식 Run 서식을 잇는 착지 규칙
     * ([ParagraphRunEdits.insert] 의 수식 착지)에 끌려가지 않게 한다. 수식은 조각에 실린 자기 서식이다(ADR-0294). 명령은
     * 조판하지 않는다(ADR-0282).
     *
     * 단계 합성으로 실행한다 — 텍스트는 [insertText], 인라인 수식은 [insertInlineFormula], 줄 사이는 [insertParagraphBreak],
     * 블록은 [insertBlockFormula]. 블록과 이웃 줄의 경계는 이렇게 잇는다:
     * - 첫 조각 문단이 블록: 커서 자리에 [insertBlockFormula] 규칙대로 넣는다 — 커서 왼쪽 · 오른쪽 중 빈 쪽은 남기지 않는다
     * - 줄 → 블록: 그 줄을 끝내는 문단 나눔 뒤, 나뉜 오른쪽 문단 머리에 블록을 넣는다(오른쪽이 비면 그 문단이 블록이 된다)
     * - 블록 → 블록: 앞 블록 뒤에 넣는다 — 넣는 자리 뒤 텍스트는 이어진 블록들의 마지막 블록 바로 다음 문단으로 그대로 남는다
     * - 블록 → 줄: 블록이 나눈 오른쪽 문단(넣는 자리 뒤 텍스트)이 있으면 그 머리에서 잇고, 없으면 블록 뒤에 빈 새 문단(carrier
     *   서식 = 텍스트 서식)을 두고 잇는다
     *
     * 단계마다 reflow 한다([insertTextWithLineBreaks] 와 같다). 조각이 빈 줄 하나뿐이면 문서를 바꾸지 않는 NoOp 이다.
     *
     * @param textFormat 텍스트 조각의 서식 — 대기 서식 소비분 또는 선택 대체의 지우기 전 범위 첫 글자 서식. null 이면 접합점 착지 서식
     */
    fun insertFragment(
        document: Document,
        cursor: Cursor,
        fragment: FlowFragment,
        textFormat: TextFormat?
    ): EditorResult {
        val paragraphs = fragment.paragraphs
        val only = paragraphs.singleOrNull()
        if (only is FragmentParagraph.Inline && only.pieces.isEmpty()) {
            return noOpResult(document, cursor, Selection.collapsed(cursor), INSERT_FRAGMENT_EMPTY_REASON)
        }

        val (startDocument, startCursor) = routeOutOfBlockFormula(document, cursor) ?: (document to cursor)
        val (ownerPermanentPage, paragraphIndex) = startDocument.findOwningPermanentPage(startCursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "InsertFragment"
            )
        val landingFormat = ownerPermanentPage.flow.paragraphs[paragraphIndex].findRunAtOffset(startCursor.charOffset)?.format
        val format = textFormat ?: landingFormat ?: TextFormat.DOCUMENT_DEFAULT

        var result = EditorResult(startDocument, startCursor, Selection.collapsed(startCursor), ExecutionOutcome.Success)
        // 이어진 블록들이 넣는 자리 뒤 텍스트를 마지막 블록 바로 다음 문단으로 남겼는가 — 블록 → 줄 경계가 그 문단 머리에서 잇는다.
        // 이어진 블록의 둘째부터는 앞 블록 뒤에 들어가 그 문단을 밀어낼 뿐이므로 첫 블록의 판정을 잇는다.
        var blockLeftRight = false
        paragraphs.forEachIndexed { index, paragraph ->
            val previous = paragraphs.getOrNull(index - 1)
            when (paragraph) {
                is FragmentParagraph.Inline -> {
                    when (previous) {
                        is FragmentParagraph.Inline -> result = insertParagraphBreak(result.document, result.cursor, seedFormat = format)
                        is FragmentParagraph.BlockFormula -> result = stepOutOfBlock(result, blockLeftRight, format)
                        null -> Unit
                    }
                    paragraph.pieces.forEach { piece ->
                        result = when (piece) {
                            is FragmentPiece.Text -> insertText(result.document, result.cursor, piece.text, format)
                            is FragmentPiece.Formula ->
                                insertInlineFormula(result.document, result.cursor, piece.formula, piece.format)
                        }
                    }
                }
                is FragmentParagraph.BlockFormula -> {
                    if (previous is FragmentParagraph.Inline) {
                        result = insertParagraphBreak(result.document, result.cursor, seedFormat = format)
                    }
                    if (previous !is FragmentParagraph.BlockFormula) {
                        blockLeftRight = leavesRightText(result.document, result.cursor)
                    }
                    result = insertBlockFormula(result.document, result.cursor, paragraph.formula, paragraph.format)
                }
            }
        }
        return result.copy(selection = Selection.collapsed(result.cursor), outcome = ExecutionOutcome.Success)
    }

    /**
     * [cursor] 자리에 블록을 넣으면 커서 뒤 텍스트가 블록 바로 다음 문단으로 남는가 — 커서 문단이 블록 수식 문단이 아니고 커서가
     * 문단 끝 앞이다([insertBlockFormula] 의 `c == 0` · 가운데 갈래).
     */
    private fun leavesRightText(document: Document, cursor: Cursor): Boolean {
        val (ownerPermanentPage, paragraphIndex) = document.findOwningPermanentPage(cursor.paragraphId) ?: return false
        val paragraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]
        return !paragraph.isBlockFormula() && cursor.charOffset < paragraph.textLength()
    }

    /**
     * 블록 수식 문단 offset 1 의 [current] 에서 다음 줄을 이을 자리로 — [blockLeftRight] 면 블록 바로 다음 문단 머리, 아니면 블록
     * 뒤에 빈 새 문단(carrier 서식 [carrierFormat])을 두고 그 머리. 새 문단은 이어서 넣을 것이 없어도 결과에 남으므로 여기서
     * reflow 한다.
     */
    private fun stepOutOfBlock(current: EditorResult, blockLeftRight: Boolean, carrierFormat: TextFormat): EditorResult {
        val document = current.document
        if (blockLeftRight) {
            val (ownerPermanentPage, paragraphIndex) = document.findOwningPermanentPage(current.cursor.paragraphId)
                ?: return current
            val next = ownerPermanentPage.flow.paragraphs.getOrNull(paragraphIndex + 1) ?: return current
            val nextCursor = Cursor(next.id, 0)
            return current.copy(cursor = nextCursor, selection = Selection.collapsed(nextCursor))
        }
        val (routedDocument, routedCursor) = routeOutOfBlockFormula(document, current.cursor, carrierFormat) ?: return current
        val ownerPermanentPage = routedDocument.findOwningPermanentPage(routedCursor.paragraphId)?.first ?: return current
        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = routedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(routedCursor.paragraphId)
        )
        return EditorResult(reflowedDocument, routedCursor, Selection.collapsed(routedCursor), ExecutionOutcome.Success)
    }

    /**
     * [paragraphId] 의 [charOffset] 자리 수식 Run 의 수식 조각을 [piece] 로 바꾼다 — [EditorCommand.ReplaceFormula].
     *
     * 그 자리가 수식 Run 이 아니면 NoOp(문서 무변경). 표시 형식이 같으면 조각만 바꾸고 Run id · 서식 · 커서 · 선택은 그대로다.
     * 표시 형식이 다르면 전환한다 — 그 수식을 지운 자리([removeFormula])에 원 Run 서식으로 새 표시 형식 수식을 넣는다
     * ([insertFormula]). 인라인 → 블록은 넣는 자리 표대로 문단을 나누고, 블록 → 인라인은 빈 문단(이웃 서식)이 된 그 문단에
     * 인라인 수식 하나가 든다. 전환 뒤 커서는 새 수식 뒤, 선택은 collapsed 다(editor Spec §35.1).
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
        val paragraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]
        val formulaRun = paragraph.formulaRunAt(charOffset)
            ?: return noOpResult(document, cursor, selection, REPLACE_FORMULA_NOT_FORMULA_REASON)
        val updatedParagraph = ParagraphRunEdits.replaceFormula(paragraph, charOffset, piece)
            ?: return convertFormula(document, cursor, selection, paragraphId, charOffset, piece, formulaRun.format)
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

    /** [replaceFormula] 의 표시 형식 전환 갈래 — 지운 자리에 [format] 으로 [piece] 를 넣는다. */
    private fun convertFormula(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        paragraphId: ParagraphId,
        charOffset: Int,
        piece: FormulaPiece,
        format: TextFormat
    ): EditorResult {
        val removed = removeFormula(document, cursor, selection, paragraphId, charOffset)
        if (removed.outcome !is ExecutionOutcome.Success) return removed
        return insertFormula(removed.document, removed.cursor, piece, format)
    }

    /**
     * [paragraphId] 의 [charOffset] 자리 수식 1 자를 지운다 — [EditorCommand.RemoveFormula].
     *
     * 결과는 그 수식 뒤에 커서를 두고 Backspace 한 것과 같다 — 인라인은 1 자가 빠지고, 블록 수식이면 문단이 빈 문단(이웃 서식)이
     * 된다(editor Spec §36.5). 커서는 지운 자리 · Downstream, 선택은 collapsed. 그 자리가 수식이 아니면 NoOp.
     */
    fun removeFormula(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        paragraphId: ParagraphId,
        charOffset: Int
    ): EditorResult {
        val (ownerPermanentPage, paragraphIndex) = document.findOwningPermanentPage(paragraphId)
            ?: return noOpResult(document, cursor, selection, REMOVE_FORMULA_NOT_FORMULA_REASON)
        ownerPermanentPage.flow.paragraphs[paragraphIndex].formulaRunAt(charOffset)
            ?: return noOpResult(document, cursor, selection, REMOVE_FORMULA_NOT_FORMULA_REASON)
        // 수식 뒤 커서의 Backspace 와 같은 문단 안 한 글자 삭제 — 삭제 · 이웃 서식 · 뒤 커서를 그 경로와 공유한다.
        return deleteWithinParagraph(
            document,
            Cursor(paragraphId, charOffset + 1),
            BackspaceImpact.WithinParagraph(ownerPermanentPage.id, paragraphId)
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
     *   - [BackspaceImpact.MergeWithPreviousParagraph] → 직전 paragraph 와 병합 ([mergeWithPreviousParagraph] — 블록 수식
     *     문단이 끼면 [BlockFormulaParagraphs.joinOf] 처분, 잇지 않으면 커서만 옮긴 BackspaceNoOp).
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
     * 2. cursor 가 paragraph 끝 + 같은 PermanentPage 의 다음 paragraph 존재 → 다음 paragraph 와 병합(블록 수식 문단이
     *    끼면 [BlockFormulaParagraphs.joinOf] 처분 — 잇지 않으면 커서만 다음 문단 머리로 옮긴 BackspaceNoOp).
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
            val updatedParagraph = deleteCharAt(ownerPermanentPage.flow.paragraphs, paragraphIndex, cursor.charOffset)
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

        // Case B: paragraph 끝 + 같은 PermanentPage 안 다음 paragraph 존재 → 다음 paragraph 와 병합. 블록 수식 문단이 끼면
        // 처분은 BlockFormulaParagraphs.joinOf 를 따른다(editor Spec §36).
        if (!isLastParagraphInPage) {
            val nextParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex + 1]
            val (keptParagraph, newCursor) = when (BlockFormulaParagraphs.joinOf(currentParagraph, nextParagraph)) {
                BlockJoin.MERGE -> ParagraphRunEdits.mergeContent(currentParagraph, nextParagraph) to cursor
                BlockJoin.KEEP_HEAD -> currentParagraph to cursor
                BlockJoin.KEEP_TAIL -> nextParagraph to Cursor(paragraphId = nextParagraph.id, charOffset = 0)
                BlockJoin.SEPARATE -> return blockFormulaBoundaryStep(document, Cursor(nextParagraph.id, 0))
            }
            val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
                set(paragraphIndex, keptParagraph)
                removeAt(paragraphIndex + 1)
            }
            val updatedPermanentPage = ownerPermanentPage.copied(flow = TextFlow(paragraphs = newParagraphs.toList()))
            val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)
            val reflowedDocument = layoutEngine().applyTextFlowChange(
                document = updatedDocument,
                changedPermanentPageIds = setOf(ownerPermanentPage.id),
                invalidatedParagraphIds = setOf(currentParagraph.id, nextParagraph.id)
            )
            // cursor 는 병합 · 블록 문단 유지면 currentParagraph.id 의 paragraphLength 위치 보존, 앞 빈 문단을 지우고
            // 다음 블록 문단을 남기면 그 블록 문단의 수식 앞.
            return EditorResult(
                document = reflowedDocument,
                cursor = newCursor,
                selection = Selection.collapsed(newCursor),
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
     * [paragraphs] 의 [index] 문단에서 [charOffset] 글자 하나를 지운 문단 — 지운 글자가 블록 수식이면(문단이 블록 수식 문단이
     * 아니게 된다) 문단 서식을 이웃 서식([BlockFormulaParagraphs.neighborFormat])으로 바꾼다(editor Spec §36).
     */
    private fun deleteCharAt(paragraphs: List<Paragraph>, index: Int, charOffset: Int): Paragraph {
        val original = paragraphs[index]
        val deleted = ParagraphRunEdits.deleteCharAt(original, charOffset)
        return if (original.isBlockFormula()) {
            deleted.withFormat(BlockFormulaParagraphs.neighborFormat(paragraphs, index))
        } else {
            deleted
        }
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

        val updatedParagraph = deleteCharAt(ownerPermanentPage.flow.paragraphs, paragraphIndex, cursor.charOffset - 1)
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
     *
     * 블록 수식 문단이 끼면 [BlockFormulaParagraphs.joinOf] 처분을 따른다(editor Spec §36): 직전이 블록이고 현재가 빈 문단이면
     * 현재를 지우고 커서는 수식 뒤, 직전이 빈 문단이고 현재가 블록이면 직전을 지우고 커서는 수식 앞(블록 문단의 id · 서식
     * 유지), 그 밖에는 잇지 않고 커서만 직전 paragraph 의 끝으로 옮긴 [ExecutionOutcome.BackspaceNoOp].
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
        // 블록 수식 문단이 끼면 처분은 BlockFormulaParagraphs.joinOf 를 따른다(editor Spec §36).
        val (keptParagraph, newCursor) = when (BlockFormulaParagraphs.joinOf(previousParagraph, currentParagraph)) {
            BlockJoin.MERGE -> ParagraphRunEdits.mergeContent(previousParagraph, currentParagraph) to
                Cursor(paragraphId = previousParagraph.id, charOffset = previousLength)
            BlockJoin.KEEP_HEAD -> previousParagraph to Cursor(paragraphId = previousParagraph.id, charOffset = previousLength)
            BlockJoin.KEEP_TAIL -> currentParagraph to Cursor(paragraphId = currentParagraph.id, charOffset = 0)
            BlockJoin.SEPARATE -> return blockFormulaBoundaryStep(document, Cursor(previousParagraph.id, previousLength))
        }

        val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
            set(previousIndex, keptParagraph)
            removeAt(previousIndex + 1)
        }
        val updatedPermanentPage = ownerPermanentPage.copied(flow = TextFlow(paragraphs = newParagraphs.toList()))
        val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine().applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(previousParagraph.id, currentParagraph.id)
        )

        // cursor 는 병합 · 앞 블록 문단 유지면 previousParagraph.id 의 previousLength 위치, 앞 빈 문단을 지우고 현재
        // 블록 문단을 남기면 그 블록 문단의 수식 앞.
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * 블록 수식 문단 경계의 Backspace · Delete 가 문단을 잇지 않을 때의 결과 — 문서는 그대로(같은 인스턴스), 커서만 [caret]
     * (병합하려던 이웃 쪽 경계)으로 옮긴다. 문서를 바꾸지 않았으므로 [ExecutionOutcome.BackspaceNoOp] 이고 Undo 를 쌓지 않는다
     * (editor Spec §36).
     */
    private fun blockFormulaBoundaryStep(document: Document, caret: Cursor): EditorResult = EditorResult(
        document = document,
        cursor = caret,
        selection = Selection.collapsed(caret),
        outcome = ExecutionOutcome.BackspaceNoOp(reason = BLOCK_FORMULA_BOUNDARY_REASON)
    )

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
     *    원본 값을 보존한다 — 원본이 블록 수식 문단이면 빈 쪽(수식 앞이면 leftPart, 수식 뒤면
     *    rightPart)만 이웃 서식([BlockFormulaParagraphs.neighborFormat])을 받는다(editor Spec §36).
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
     *   분할이거나 이미 같은 서식이면 무변경. 원본이 블록 수식 문단이고 rightPart 가 블록 쪽(수식 앞
     *   분할)이면 시드하지 않는다 — 블록 수식 문단의 Run 은 수식 하나뿐이다(I-PA4).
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
        val blockSplit = originalParagraph.isBlockFormula()
        val rightFormat = seedFormat ?: inheritedFormat
        val rightPart = when {
            // 블록 수식 문단의 수식 앞에서 나누면 오른쪽이 블록 쪽이다 — 그 Run 열은 수식 Run 하나 그대로 둔다(I-PA4).
            blockSplit && splitRightPart.runs.isNotEmpty() -> splitRightPart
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
        if (blockSplit) {
            // 블록 수식 문단에서 갈라져 나온 빈 쪽(수식 앞이면 왼쪽, 수식 뒤면 오른쪽)은 이웃 서식을 받는다 — 블록 문단의
            // 가운데 정렬이 이어 쓰는 본문으로 번지지 않게(editor Spec §36).
            val emptyIndex = if (cursor.charOffset == 0) paragraphIndex else paragraphIndex + 1
            updatedParagraphs[emptyIndex] = updatedParagraphs[emptyIndex].withFormat(
                BlockFormulaParagraphs.neighborFormat(updatedParagraphs, emptyIndex)
            )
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

/** [TextEditing.insertFragment] 가 빈 줄 하나뿐인 조각에 싣는 NoOp 사유. */
private const val INSERT_FRAGMENT_EMPTY_REASON = "InsertFragment with a single empty line"
