package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.requirePage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment

/**
 * Editor v0.3 spec §4 ~ §10 알고리즘의 표준 구현체.
 *
 * # 본 Stage (DOCUNOTE-155 Stage 3 + Stage 4) 영역
 *
 * spec §4 (사용자 입력 → 모델 변경 명령) 본문 구체화 (Stage 3):
 *   - §4.1 [executeInsertText] — cursor 위치에 [EditorCommand.InsertText.text] 삽입.
 *   - §4.2 [executeDeleteBackward] / [executeDeleteForward] — Backspace / Delete (I-FP5 강제).
 *   - §4.4 [executeApplyTextFormat] — selection 안 Run 분할 + format 적용.
 *   - §4.5 [executeApplyParagraphFormat] — paragraph format 단일 교체.
 *
 * spec §5 (overlay 추가 + 격상 트리거) 본문 구체화 (Stage 4):
 *   - §5 [executeAddOverlay] — PermanentPage 단순 추가 vs EphemeralPage 격상 트리거 분기.
 *     EphemeralPage 대상 시 [LayoutEngine.promote] 호출 (atomic 6-step transaction) +
 *     [PromotionFailureException] catch.
 *
 * # 본 Stage 영역 외 (TODO throw — 후속 Stage 5 / 6 / 7 / 8 영역)
 *
 *   - [EditorCommand.MoveCursor] / [EditorCommand.ExtendSelection] — Stage 5 (cursor 이동)
 *   - [EditorCommand.InsertNewPageAfter] / [EditorCommand.InsertParagraphBreak] — Stage 6
 *   - [EditorCommand.RollbackToSnapshot] — Stage 7 (IME composing rollback)
 *   - [EditorCommand.Undo] / [EditorCommand.Redo] — Stage 8 (UndoStack)
 *   - [queryCaretScreenPosition] / [querySelectionBounds] / [resolveCursorAtPoint] — Stage 5
 *
 * # AC2 — 격상 트리거 detection (I-FP3 강제 — Stage 4 핵심)
 *
 * 사용자가 EphemeralPage 위에 overlay (Stroke / Shape / Image) 를 추가하면 LayoutEngine 의
 * 격상 atomic transaction 이 발동되어 EphemeralPage 가 PermanentPage 로 교체되며 PageId 가
 * 그대로 승계됩니다 (I-FP3). cursor / selection 의 [Cursor.pageId] 가 EphemeralPage 의
 * PageId 였더라도 격상 후 동일 PageId 를 가진 PermanentPage 가 그 자리를 차지하므로 외부
 * 참조의 재매핑이 불필요합니다. paragraph 인스턴스도 격상 시 그대로 보존되므로 cursor 의
 * [Cursor.paragraphId] / [Cursor.charOffset] 도 유효합니다.
 *
 * 격상 atomic transaction 이 invariant 위반 (I-P3 ElementId 충돌 등) 으로 실패하면
 * [PromotionFailureException] 이 throw 되며, 본 구현체는 이를 catch 하여 Document 를 무변동
 * 상태로 보존하고 [OverlayAddResult.PromotionFailed] outcome 으로 ViewModel 에 보고합니다.
 *
 * # AC3 — cross-PermanentPage Backspace 차단 (I-FP5 강제)
 *
 * cursor 가 owner PermanentPage 의 첫 paragraph 의 charOffset == 0 인 상태에서 Backspace 는
 * [BackspaceImpact.NoOp] 으로 결정되며 Document 무변동 + [ExecutionOutcome.BackspaceNoOp]
 * 으로 ViewModel 에 보고. cross-PermanentPage 의 paragraph 병합은 명시 사용자 정책으로만
 * 허용 (Editor spec v0.3 §4.2.5).
 *
 * # immutable copy-on-write 정책
 *
 * Document / PermanentPage / TextFlow / Paragraph / Run 은 모두 `class` (data class 아님 —
 * UDQ-5 옵션 A) 이므로 자동 `.copy()` 가 없습니다. 본 클래스는 명시 생성자 호출로
 * immutable copy-on-write 패턴을 구현합니다 — 변경되지 않은 element 인스턴스는 그대로
 * 보존되어 구조적 sharing 이 유지됩니다.
 *
 * # Domain Layer 순수성
 *
 * 본 클래스 + 모든 시그니처 / 구현 타입은 Domain Layer 위치 — `android.*` / `androidx.*`
 * 의존 0. IME / 하드웨어 키보드 통합은 [InputHandler] 인터페이스로 위임 (Presentation
 * Layer 가 구현).
 *
 * @property layoutEngine reflow / 격상 / Split / Merge / EphemeralPage 자동 생성·소멸 책임.
 * @property cursorPolicy Editor 의 동작 정책 — buffering window / cross-PermanentPage selection
 *                        허용 여부.
 *
 * @see EditorEngine
 * @see CursorPolicy
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §4</a>
 */
class EditorEngineImpl(
    private val layoutEngine: LayoutEngine,
    private val cursorPolicy: CursorPolicy = CursorPolicy.default()
) : EditorEngine {

    override fun execute(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand
    ): EditorResult = when (command) {
        is EditorCommand.InsertText -> executeInsertText(document, cursor, command.text)
        EditorCommand.DeleteBackward -> executeDeleteBackward(document, cursor)
        EditorCommand.DeleteForward -> executeDeleteForward(document, cursor)
        is EditorCommand.ApplyTextFormat -> executeApplyTextFormat(document, cursor, selection, command.patch)
        is EditorCommand.ApplyParagraphFormat -> executeApplyParagraphFormat(document, cursor, selection, command.patch)
        is EditorCommand.AddOverlay -> executeAddOverlay(
            document = document,
            cursor = cursor,
            selection = selection,
            targetPageId = command.pageId,
            newOverlay = command.element
        )

        // ==================== 본 Stage 외 — Stage 5 / 6 / 7 / 8 영역 ====================
        is EditorCommand.MoveCursor ->
            TODO("DOCUNOTE-155 Stage 5 — cursor 이동 (MoveCursor)")
        is EditorCommand.ExtendSelection ->
            TODO("DOCUNOTE-155 Stage 5 — selection 확장 (ExtendSelection)")
        is EditorCommand.InsertNewPageAfter ->
            TODO("DOCUNOTE-155 Stage 6 — 새 PermanentPage 추가 (InsertNewPageAfter)")
        EditorCommand.InsertParagraphBreak ->
            TODO("DOCUNOTE-155 Stage 6 — paragraph 분할 (InsertParagraphBreak)")
        EditorCommand.Undo ->
            TODO("DOCUNOTE-155 Stage 8 — UndoStack 위임 (Undo)")
        EditorCommand.Redo ->
            TODO("DOCUNOTE-155 Stage 8 — UndoStack 위임 (Redo)")
        is EditorCommand.RollbackToSnapshot ->
            TODO("DOCUNOTE-155 Stage 7 — IME composing rollback (RollbackToSnapshot)")
    }

    override fun undo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult {
        TODO("DOCUNOTE-155 Stage 8 — UndoStack 위임 (undo)")
    }

    override fun redo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult {
        TODO("DOCUNOTE-155 Stage 8 — UndoStack 위임 (redo)")
    }

    override fun queryCaretScreenPosition(document: Document, cursor: Cursor): CaretPosition? {
        TODO("DOCUNOTE-155 Stage 5 — LayoutEngine.resolveCaretPosition 위임")
    }

    override fun querySelectionBounds(
        document: Document,
        selection: Selection
    ): List<SelectionFragment> {
        TODO("DOCUNOTE-155 Stage 5 — LayoutEngine.resolveSelectionBounds 위임")
    }

    override fun resolveCursorAtPoint(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): Cursor? {
        TODO("DOCUNOTE-155 Stage 5 — LayoutEngine.hitTestText 위임")
    }

    // =================================================================================
    // §4.1 — InsertText
    // =================================================================================

    /**
     * spec §4.1 — cursor 위치에 [text] 삽입.
     *
     * 1. 빈 [text] → no-op 반환 ([ExecutionOutcome.NoOp]).
     * 2. cursor.paragraphId owner PermanentPage 검색.
     * 3. paragraph 안 Run 컬렉션에 charOffset 위치에서 [text] 삽입 ([insertIntoParagraph]).
     * 4. 새 PermanentPage / 새 Document 생성 (immutable copy-on-write).
     * 5. [LayoutEngine.applyTextFlowChange] 호출 — reflow / EphemeralPage 자동 생성·소멸.
     * 6. cursor 를 `text.length` 만큼 전진.
     */
    private fun executeInsertText(
        document: Document,
        cursor: Cursor,
        text: String
    ): EditorResult {
        if (text.isEmpty()) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                outcome = ExecutionOutcome.NoOp("InsertText with empty text")
            )
        }

        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: error("Cursor's paragraph ${cursor.paragraphId.raw} not found in any PermanentPage")
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val originalParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]

        val updatedParagraph = insertIntoParagraph(originalParagraph, cursor.charOffset, text)
        val updatedPermanentPage = replaceParagraph(ownerPermanentPage, paragraphIndex, updatedParagraph)
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(cursor.paragraphId)
        )

        val newCursor = cursor.copy(charOffset = cursor.charOffset + text.length)
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * paragraph 안 [charOffset] 위치에 [text] 를 삽입한 새 [Paragraph] 반환.
     *
     * # 알고리즘
     *
     * 1. paragraph 가 빈 runs (`isEmpty()`) → 새 Run 1 개로 생성된 paragraph 반환
     *    (default [TextFormat] 사용 — 첫 입력 시 기본 서식).
     * 2. charOffset 이 속한 Run 검색 — Run 의 누적 char offset 으로 식별.
     * 3. 식별된 Run 안 local offset 위치에 [text] 삽입 — Run.format 보존.
     * 4. charOffset 이 정확히 Run 경계라면 직전 Run 에 append (cursor.format 정책 단순화 —
     *    경계 직전 Run 의 format 으로 자연 흡수).
     */
    private fun insertIntoParagraph(
        paragraph: Paragraph,
        charOffset: Int,
        text: String
    ): Paragraph {
        // Case 1: paragraph 가 빈 runs — 첫 입력 시 새 Run 으로 생성.
        if (paragraph.runs.isEmpty()) {
            require(charOffset == 0) {
                "charOffset must be 0 for empty paragraph, was $charOffset"
            }
            val newRun = Run(
                id = RunId.generate(),
                text = text,
                format = TextFormat()
            )
            return Paragraph(
                id = paragraph.id,
                format = paragraph.format,
                runs = listOf(newRun)
            )
        }

        // Case 2: charOffset 이 속한 Run 검색 후 그 Run 안에 텍스트 삽입.
        // Run 경계 (cumulativeOffset == charOffset) 일 때는 직전 Run 에 append (단순화 정책).
        var cumulativeOffset = 0
        val updatedRuns = mutableListOf<Run>()
        var inserted = false

        for ((runIndex, currentRun) in paragraph.runs.withIndex()) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (!inserted && charOffset in runStart..runEnd) {
                val isLastRun = runIndex == paragraph.runs.size - 1
                val isAtEndBoundary = charOffset == runEnd
                // 경계 케이스: 마지막 Run 이 아니라면 다음 Run 의 시작에서 처리됨 (skip).
                // 마지막 Run 의 끝이라면 본 Run 에 append.
                if (!isAtEndBoundary || isLastRun) {
                    val localOffset = charOffset - runStart
                    val updatedText = currentRun.text.substring(0, localOffset) +
                        text +
                        currentRun.text.substring(localOffset)
                    val updatedRun = Run(
                        id = currentRun.id,
                        text = updatedText,
                        format = currentRun.format
                    )
                    updatedRuns.add(updatedRun)
                    inserted = true
                } else {
                    updatedRuns.add(currentRun)
                }
            } else {
                updatedRuns.add(currentRun)
            }

            cumulativeOffset = runEnd
        }

        require(inserted) {
            "charOffset $charOffset out of paragraph range [0, $cumulativeOffset]"
        }

        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = updatedRuns.toList()
        )
    }

    // =================================================================================
    // §4.2 — DeleteBackward / DeleteForward (I-FP5 강제 — AC3 핵심)
    // =================================================================================

    /**
     * spec §4.2 — Backspace 처리.
     *
     * [resolveBackspaceImpactRange] 의 결과 [BackspaceImpact] 분기:
     *   - [BackspaceImpact.WithinParagraph] → paragraph 안 char 삭제 ([deleteWithinParagraph]).
     *   - [BackspaceImpact.MergeWithPreviousParagraph] → 직전 paragraph 와 병합 ([mergeWithPreviousParagraph]).
     *   - [BackspaceImpact.NoOp] → I-FP5 강제 no-op (Document 무변동 + BackspaceNoOp outcome).
     *   - [BackspaceImpact.None] → cursor 가 유효 paragraph 에 매핑되지 않음 (illegal state).
     */
    private fun executeDeleteBackward(document: Document, cursor: Cursor): EditorResult {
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
                error("Cursor's paragraph ${cursor.paragraphId.raw} not mapped to any PermanentPage")
        }
    }

    /**
     * spec §4.2 — Delete (정방향 삭제) 처리. [executeDeleteBackward] 의 대칭.
     *
     * 1. cursor 가 paragraph 끝 + 마지막 paragraph + 마지막 PermanentPage → no-op.
     * 2. cursor 가 paragraph 끝 + 같은 PermanentPage 의 다음 paragraph 존재 → 다음 paragraph 와 병합.
     * 3. cursor 가 paragraph 끝 + PermanentPage 의 마지막 paragraph + 다음 PermanentPage 존재 → no-op
     *    (I-FP5 강제 — cross-PermanentPage 병합 차단, Backspace 와 대칭).
     * 4. cursor 가 paragraph 중간 → paragraph 안 char 삭제.
     */
    private fun executeDeleteForward(document: Document, cursor: Cursor): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: error("Cursor's paragraph ${cursor.paragraphId.raw} not mapped to any PermanentPage")
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val currentParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]
        val paragraphLength = currentParagraph.runs.sumOf { it.text.length }

        // Case A: paragraph 중간 — 단순 char 삭제.
        if (cursor.charOffset < paragraphLength) {
            val updatedParagraph = deleteCharAtOffset(currentParagraph, cursor.charOffset)
            val updatedPermanentPage = replaceParagraph(ownerPermanentPage, paragraphIndex, updatedParagraph)
            val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)
            val reflowedDocument = layoutEngine.applyTextFlowChange(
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
            val mergedParagraph = mergeParagraphContent(currentParagraph, nextParagraph)
            val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
                set(paragraphIndex, mergedParagraph)
                removeAt(paragraphIndex + 1)
            }
            val updatedPermanentPage = PermanentPage(
                id = ownerPermanentPage.id,
                pageSettings = ownerPermanentPage.pageSettings,
                overlays = ownerPermanentPage.overlays,
                flow = TextFlow(paragraphs = newParagraphs.toList()),
                ephemeralPageIds = ownerPermanentPage.ephemeralPageIds
            )
            val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)
            val reflowedDocument = layoutEngine.applyTextFlowChange(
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
        // cross-PermanentPage 의 paragraph 병합은 명시 사용자 정책으로만 허용 (spec §4.2.5).
        return BackspaceImpact.NoOp
    }

    /**
     * paragraph 안 char 삭제 — cursor.charOffset - 1 위치 char 삭제.
     */
    private fun deleteWithinParagraph(
        document: Document,
        cursor: Cursor,
        impact: BackspaceImpact.WithinParagraph
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(impact.paragraphId)
            ?: error("Paragraph ${impact.paragraphId.raw} not mapped to any PermanentPage")
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val originalParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]

        val updatedParagraph = deleteCharAtOffset(originalParagraph, cursor.charOffset - 1)
        val updatedPermanentPage = replaceParagraph(ownerPermanentPage, paragraphIndex, updatedParagraph)
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(impact.paragraphId)
        )

        val newCursor = cursor.copy(charOffset = cursor.charOffset - 1)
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
    private fun mergeWithPreviousParagraph(
        document: Document,
        cursor: Cursor,
        impact: BackspaceImpact.MergeWithPreviousParagraph
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(impact.previousParagraphId)
            ?: error("PreviousParagraph ${impact.previousParagraphId.raw} not mapped to any PermanentPage")
        val ownerPermanentPage = ownerLookup.first
        val previousIndex = ownerLookup.second
        val previousParagraph = ownerPermanentPage.flow.paragraphs[previousIndex]
        val currentParagraph = ownerPermanentPage.flow.paragraphs[previousIndex + 1]

        require(currentParagraph.id == impact.currentParagraphId) {
            "Adjacent paragraph mismatch: expected ${impact.currentParagraphId.raw}, " +
                "found ${currentParagraph.id.raw}"
        }

        val previousLength = previousParagraph.runs.sumOf { it.text.length }
        val mergedParagraph = mergeParagraphContent(previousParagraph, currentParagraph)

        val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
            set(previousIndex, mergedParagraph)
            removeAt(previousIndex + 1)
        }
        val updatedPermanentPage = PermanentPage(
            id = ownerPermanentPage.id,
            pageSettings = ownerPermanentPage.pageSettings,
            overlays = ownerPermanentPage.overlays,
            flow = TextFlow(paragraphs = newParagraphs.toList()),
            ephemeralPageIds = ownerPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(previousParagraph.id, currentParagraph.id)
        )

        // cursor 는 병합된 paragraph (previousParagraph.id 보존) 의 previousLength 위치로 이동.
        val newCursor = Cursor(
            pageId = cursor.pageId,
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
     * paragraph 안 [absoluteCharOffset] 위치 1 char 삭제 — Run 단위 분할 + 빈 Run 제거.
     */
    private fun deleteCharAtOffset(paragraph: Paragraph, absoluteCharOffset: Int): Paragraph {
        var cumulativeOffset = 0
        val updatedRuns = mutableListOf<Run>()
        var deleted = false

        for (currentRun in paragraph.runs) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (!deleted && absoluteCharOffset in runStart until runEnd) {
                val localOffset = absoluteCharOffset - runStart
                val updatedText = currentRun.text.substring(0, localOffset) +
                    currentRun.text.substring(localOffset + 1)
                if (updatedText.isNotEmpty()) {
                    updatedRuns.add(
                        Run(
                            id = currentRun.id,
                            text = updatedText,
                            format = currentRun.format
                        )
                    )
                }
                // updatedText 가 비면 Run 제거 (빈 Run 도 보존하는 정책이라면 add).
                deleted = true
            } else {
                updatedRuns.add(currentRun)
            }

            cumulativeOffset = runEnd
        }

        require(deleted) {
            "absoluteCharOffset $absoluteCharOffset out of paragraph range [0, $cumulativeOffset)"
        }

        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = updatedRuns.toList()
        )
    }

    /**
     * 두 paragraph 의 Run 컬렉션을 단순 concat — paragraph break 가 삭제된 효과.
     *
     * 결과 paragraph 의 id / format 은 [head] 의 값을 보존합니다 (병합 시 head paragraph
     * 가 살아남는 정책 — Backspace / DeleteForward 양쪽에서 동일).
     */
    private fun mergeParagraphContent(head: Paragraph, tail: Paragraph): Paragraph {
        return Paragraph(
            id = head.id,
            format = head.format,
            runs = head.runs + tail.runs
        )
    }

    // =================================================================================
    // §4.4 — ApplyTextFormat (selection 안 Run 분할 + format 적용)
    // =================================================================================

    /**
     * spec §4.4 — selection 범위에 [TextFormatPatch] 적용.
     *
     * # 정책
     *
     * - selection 이 collapsed 면 cursor 위치에 cursor.format 만 갱신 (모델 변경 0). 본 구현
     *   은 단순화를 위해 [ExecutionOutcome.NoOp] 으로 보고 (cursor 의 format 은 별도 state
     *   로 ViewModel 에서 보존, 후속 정책 변경 시 정밀화).
     * - selection 이 cross-PermanentPage 면 [IllegalArgumentException] throw (spec §6.3).
     *   cross-PermanentPage 차단 정책은 [CursorPolicy.crossPermanentSelectionAllowed] 가
     *   false (default) 일 때 강제됩니다.
     * - selection 이 단일 PermanentPage 안 + 동일 paragraph 면 그 paragraph 안 selection
     *   범위의 Run 들을 split / merge 하며 patch 적용.
     * - selection 이 단일 PermanentPage 안 + 다른 paragraph 면 시작 paragraph (start) /
     *   끝 paragraph (end) / 중간 paragraph 들 모두에 patch 적용 (각 paragraph 안 영향
     *   범위 별).
     */
    private fun executeApplyTextFormat(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        patch: TextFormatPatch
    ): EditorResult {
        if (selection.isCollapsed) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "ApplyTextFormat with collapsed selection (cursor.format pending — Stage 5 영역)"
                )
            )
        }

        // §6.3 — cross-PermanentPage selection 차단.
        if (!cursorPolicy.crossPermanentSelectionAllowed && !selection.isWithinSinglePermanentPage(document)) {
            throw IllegalArgumentException(
                "Cross-PermanentPage selection is not allowed for ApplyTextFormat (Editor spec v0.3 §6.3)"
            )
        }

        val (orderedStart, orderedEnd) = orderSelectionEndpoints(document, selection)
        val ownerLookup = document.findOwningPermanentPage(orderedStart.paragraphId)
            ?: error("Selection start paragraph ${orderedStart.paragraphId.raw} not mapped to any PermanentPage")
        val ownerPermanentPage = ownerLookup.first

        val newParagraphs = ownerPermanentPage.flow.paragraphs.map { paragraph ->
            val isStartParagraph = paragraph.id == orderedStart.paragraphId
            val isEndParagraph = paragraph.id == orderedEnd.paragraphId
            val paragraphLength = paragraph.runs.sumOf { it.text.length }

            when {
                // selection 이 단일 paragraph 안 — start ~ end 범위만 patch.
                isStartParagraph && isEndParagraph ->
                    applyTextFormatToRange(paragraph, orderedStart.charOffset, orderedEnd.charOffset, patch)
                // start paragraph — start.charOffset ~ paragraphLength 범위 patch.
                isStartParagraph ->
                    applyTextFormatToRange(paragraph, orderedStart.charOffset, paragraphLength, patch)
                // end paragraph — 0 ~ end.charOffset 범위 patch.
                isEndParagraph ->
                    applyTextFormatToRange(paragraph, 0, orderedEnd.charOffset, patch)
                // 중간 paragraph — 전체 범위 patch (start ~ end paragraph 사이).
                isParagraphBetween(ownerPermanentPage, paragraph.id, orderedStart.paragraphId, orderedEnd.paragraphId) ->
                    applyTextFormatToRange(paragraph, 0, paragraphLength, patch)
                // selection 영역 외 paragraph — 변경 없음.
                else -> paragraph
            }
        }

        val updatedPermanentPage = PermanentPage(
            id = ownerPermanentPage.id,
            pageSettings = ownerPermanentPage.pageSettings,
            overlays = ownerPermanentPage.overlays,
            flow = TextFlow(paragraphs = newParagraphs),
            ephemeralPageIds = ownerPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val invalidatedParagraphIds = newParagraphs
            .asSequence()
            .filter { it !== ownerPermanentPage.flow.paragraphs.first { p -> p.id == it.id } }
            .map { it.id }
            .toSet()

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = invalidatedParagraphIds
        )

        return EditorResult(
            document = reflowedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * paragraph 안 [startOffset, endOffset) 범위에 [patch] 적용 — Run 분할 + format 변경 +
     * 인접 동일 format Run 병합.
     */
    private fun applyTextFormatToRange(
        paragraph: Paragraph,
        startOffset: Int,
        endOffset: Int,
        patch: TextFormatPatch
    ): Paragraph {
        require(startOffset <= endOffset) {
            "startOffset ($startOffset) must be <= endOffset ($endOffset)"
        }
        if (startOffset == endOffset) return paragraph

        var cumulativeOffset = 0
        val splitRuns = mutableListOf<Run>()

        for (currentRun in paragraph.runs) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (runEnd <= startOffset || runStart >= endOffset) {
                // Run 이 적용 범위 밖 — 변경 없음.
                splitRuns.add(currentRun)
            } else {
                // Run 이 적용 범위와 겹침 — 최대 3 분할 (before / target / after).
                val localStart = (startOffset - runStart).coerceAtLeast(0)
                val localEnd = (endOffset - runStart).coerceAtMost(currentRun.text.length)

                if (localStart > 0) {
                    splitRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = currentRun.text.substring(0, localStart),
                            format = currentRun.format
                        )
                    )
                }
                splitRuns.add(
                    Run(
                        id = currentRun.id,
                        text = currentRun.text.substring(localStart, localEnd),
                        format = applyTextFormatPatch(currentRun.format, patch)
                    )
                )
                if (localEnd < currentRun.text.length) {
                    splitRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = currentRun.text.substring(localEnd),
                            format = currentRun.format
                        )
                    )
                }
            }

            cumulativeOffset = runEnd
        }

        // 인접 동일 format Run 병합.
        val mergedRuns = mergeAdjacentSameFormatRuns(splitRuns)

        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = mergedRuns
        )
    }

    /**
     * 인접 Run 의 format 이 정확히 동일하면 텍스트 concat + 단일 Run 으로 병합 (spec §4.4).
     *
     * 병합된 Run 의 id 는 head Run 의 id 를 보존합니다.
     */
    private fun mergeAdjacentSameFormatRuns(runs: List<Run>): List<Run> {
        if (runs.size < 2) return runs.toList()

        val merged = mutableListOf<Run>()
        var pendingRun = runs[0]

        for (i in 1 until runs.size) {
            val nextRun = runs[i]
            if (pendingRun.format == nextRun.format) {
                pendingRun = Run(
                    id = pendingRun.id,
                    text = pendingRun.text + nextRun.text,
                    format = pendingRun.format
                )
            } else {
                merged.add(pendingRun)
                pendingRun = nextRun
            }
        }
        merged.add(pendingRun)
        return merged.toList()
    }

    // =================================================================================
    // §4.5 — ApplyParagraphFormat (paragraph 단위 format 단일 교체)
    // =================================================================================

    /**
     * spec §4.5 — cursor 또는 selection 의 owner paragraph 들에 [ParagraphFormatPatch] 적용.
     *
     * Run 분할 / 병합은 발생하지 않습니다 (paragraph-level 속성이므로 Run 영향 0).
     * cross-PermanentPage selection 차단 정책은 [CursorPolicy.crossPermanentSelectionAllowed]
     * 가 false 일 때 강제됩니다.
     */
    private fun executeApplyParagraphFormat(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        patch: ParagraphFormatPatch
    ): EditorResult {
        // selection 이 collapsed 면 cursor 의 owner paragraph 1 개에만 적용.
        // selection 이 cross-PermanentPage 면 차단 (cursorPolicy 기준).
        if (!selection.isCollapsed &&
            !cursorPolicy.crossPermanentSelectionAllowed &&
            !selection.isWithinSinglePermanentPage(document)
        ) {
            throw IllegalArgumentException(
                "Cross-PermanentPage selection is not allowed for ApplyParagraphFormat (Editor spec v0.3 §6.3)"
            )
        }

        val targetParagraphIds: Set<ParagraphId> = if (selection.isCollapsed) {
            setOf(cursor.paragraphId)
        } else {
            collectParagraphsInSelection(document, selection)
        }

        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: error("Cursor's paragraph ${cursor.paragraphId.raw} not mapped to any PermanentPage")
        val ownerPermanentPage = ownerLookup.first

        val newParagraphs = ownerPermanentPage.flow.paragraphs.map { paragraph ->
            if (paragraph.id in targetParagraphIds) {
                Paragraph(
                    id = paragraph.id,
                    format = applyParagraphFormatPatch(paragraph.format, patch),
                    runs = paragraph.runs
                )
            } else {
                paragraph
            }
        }

        val updatedPermanentPage = PermanentPage(
            id = ownerPermanentPage.id,
            pageSettings = ownerPermanentPage.pageSettings,
            overlays = ownerPermanentPage.overlays,
            flow = TextFlow(paragraphs = newParagraphs),
            ephemeralPageIds = ownerPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = targetParagraphIds
        )

        return EditorResult(
            document = reflowedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    // =================================================================================
    // §5 — AddOverlay (PermanentPage 단순 추가 vs EphemeralPage 격상 트리거 — AC2 핵심)
    // =================================================================================

    /**
     * spec §5 — [targetPageId] 가 가리키는 [Page] 에 [newOverlay] 추가.
     *
     * # 분기
     *
     * 1. [targetPageId] 가 [PermanentPage] 를 가리키면 → [addOverlayToPermanentPage] 로
     *    overlays 에 단순 append (격상 트리거 0).
     * 2. [targetPageId] 가 [EphemeralPage] 를 가리키면 → [promoteEphemeralPageAndAddOverlay]
     *    로 [LayoutEngine.promote] atomic 6-step transaction 호출 (격상 트리거 발동).
     *    PageId 가 승계되어 cursor / selection 재매핑 불필요 (I-FP3).
     *
     * # 격상 실패 처리
     *
     * [LayoutEngine.promote] 가 [PromotionFailureException] throw 시 본 구현체가 catch 하여
     * Document 를 무변동 상태로 보존 + [OverlayAddResult.PromotionFailed] outcome 으로 ViewModel
     * 에 보고. cursor / selection 도 무변동.
     *
     * @param targetPageId overlay 추가 대상 [PageId].
     * @param newOverlay 추가할 [PageElement] (StrokeElement / ShapeElement / ImageElement 모두
     *                   동일 path).
     */
    private fun executeAddOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        newOverlay: PageElement
    ): EditorResult {
        val targetPage: Page = document.requirePage(targetPageId)
        return when (targetPage) {
            is PermanentPage -> addOverlayToPermanentPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetPermanentPage = targetPage,
                newOverlay = newOverlay
            )
            is EphemeralPage -> promoteEphemeralPageAndAddOverlay(
                document = document,
                cursor = cursor,
                selection = selection,
                targetEphemeralPage = targetPage,
                newOverlay = newOverlay
            )
        }
    }

    /**
     * [PermanentPage] 에 [newOverlay] 단순 append — 격상 트리거 0.
     *
     * # 정책
     *
     * `overlays` 는 텍스트 흐름 (TextFlow) 과 무관하므로 [LayoutEngine.applyTextFlowChange]
     * 호출 불필요 (paragraph layout / cascading reflow 영향 0). 새 [PermanentPage] 인스턴스
     * 는 immutable copy-on-write 로 생성되며 [PermanentPage.id] / [PermanentPage.flow] /
     * [PermanentPage.ephemeralPageIds] / [PermanentPage.pageSettings] 는 모두 보존됩니다.
     *
     * # cursor / selection 영향
     *
     * overlay 추가는 텍스트 흐름과 무관하므로 cursor / selection 모두 그대로 보존됩니다.
     */
    private fun addOverlayToPermanentPage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPermanentPage: PermanentPage,
        newOverlay: PageElement
    ): EditorResult {
        val updatedOverlays = targetPermanentPage.overlays + newOverlay
        val updatedPermanentPage = PermanentPage(
            id = targetPermanentPage.id,
            pageSettings = targetPermanentPage.pageSettings,
            overlays = updatedOverlays,
            flow = targetPermanentPage.flow,
            ephemeralPageIds = targetPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, targetPermanentPage.id, updatedPermanentPage)

        return EditorResult(
            document = updatedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent)
        )
    }

    /**
     * [EphemeralPage] 격상 트리거 발동 — [LayoutEngine.promote] atomic 6-step transaction 호출.
     *
     * # 격상 결과 — PageId 승계 (I-FP3)
     *
     * 격상 후 PermanentPage 의 [PageId] 는 격상 전 [EphemeralPage.id] 와 동일하므로 cursor
     * 의 [Cursor.pageId] 가 격상 전 EphemeralPage 의 PageId 였다면 격상 후에도 그대로 유효
     * (재매핑 불필요). paragraph 인스턴스도 격상 시 보존되므로 [Cursor.paragraphId] /
     * [Cursor.charOffset] 도 그대로 유효합니다.
     *
     * # 격상 실패 처리
     *
     * [LayoutEngine.promote] 가 [PromotionFailureException] throw 시 본 helper 가 catch 하여
     * Document 무변동 + [OverlayAddResult.PromotionFailed] outcome 으로 보고. cursor / selection
     * 도 무변동. 부분 성공 상태는 atomic transaction 성격상 불가능 — 모든 stage 변경이 폐기됨.
     *
     * # cascading reflow
     *
     * [LayoutEngine.promote] 본문이 atomic transaction 의 마지막 step 으로 cascading reflow
     * (`applyTextFlowChange`) 를 직접 수행하므로 본 helper 에서 추가 reflow 호출 불필요.
     */
    private fun promoteEphemeralPageAndAddOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetEphemeralPage: EphemeralPage,
        newOverlay: PageElement
    ): EditorResult {
        val promotedDocument: Document = try {
            layoutEngine.promote(
                document = document,
                ephemeralPageId = targetEphemeralPage.id,
                newOverlay = newOverlay
            )
        } catch (promotionFailure: PromotionFailureException) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.OverlayAdded(
                    OverlayAddResult.PromotionFailed(cause = promotionFailure)
                )
            )
        }

        return EditorResult(
            document = promotedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.OverlayAdded(
                OverlayAddResult.PromotedAndAdded(promotedPageId = targetEphemeralPage.id)
            )
        )
    }

    // =================================================================================
    // helper — Document / PermanentPage / Paragraph 의 immutable copy-on-write.
    // =================================================================================

    /**
     * Document 안 [pageId] 에 해당하는 [Page] 를 [newPage] 로 교체한 새 [Document] 반환.
     */
    private fun replacePage(document: Document, pageId: PageId, newPage: Page): Document {
        val newPages = document.pages.map { if (it.id == pageId) newPage else it }
        return Document(
            id = document.id,
            pages = newPages,
            metadata = document.metadata
        )
    }

    /**
     * PermanentPage 안 [paragraphIndex] 위치의 [Paragraph] 를 [newParagraph] 로 교체한
     * 새 [PermanentPage] 반환.
     */
    private fun replaceParagraph(
        permanentPage: PermanentPage,
        paragraphIndex: Int,
        newParagraph: Paragraph
    ): PermanentPage {
        val newParagraphs = permanentPage.flow.paragraphs.toMutableList().apply {
            set(paragraphIndex, newParagraph)
        }
        return PermanentPage(
            id = permanentPage.id,
            pageSettings = permanentPage.pageSettings,
            overlays = permanentPage.overlays,
            flow = TextFlow(paragraphs = newParagraphs.toList()),
            ephemeralPageIds = permanentPage.ephemeralPageIds
        )
    }

    /**
     * [TextFormat] 에 [TextFormatPatch] 적용 — nullable field 만 교체.
     */
    private fun applyTextFormatPatch(format: TextFormat, patch: TextFormatPatch): TextFormat =
        format.copy(
            fontFamily = patch.fontFamily ?: format.fontFamily,
            fontSize = patch.fontSize ?: format.fontSize,
            bold = patch.bold ?: format.bold,
            italic = patch.italic ?: format.italic,
            underline = patch.underline ?: format.underline,
            strikethrough = patch.strikethrough ?: format.strikethrough,
            color = patch.color ?: format.color
        )

    /**
     * [ParagraphFormat] 에 [ParagraphFormatPatch] 적용 — nullable field 만 교체.
     *
     * indent field 는 patch 가 [Long] 이지만 ParagraphFormat 은 [Int] — narrow conversion.
     */
    private fun applyParagraphFormatPatch(
        format: ParagraphFormat,
        patch: ParagraphFormatPatch
    ): ParagraphFormat = format.copy(
        alignment = patch.alignment ?: format.alignment,
        leftIndent = patch.leftIndent?.toInt() ?: format.leftIndent,
        rightIndent = patch.rightIndent?.toInt() ?: format.rightIndent,
        firstLineIndent = patch.firstLineIndent?.toInt() ?: format.firstLineIndent,
        lineSpacing = patch.lineSpacing ?: format.lineSpacing
    )

    /**
     * selection 이 단일 PermanentPage 안인지 검증 (spec §6.3 cross-PermanentPage 차단).
     */
    private fun Selection.isWithinSinglePermanentPage(document: Document): Boolean {
        val anchorOwner = document.findOwningPermanentPage(anchor.paragraphId)?.first
        val focusOwner = document.findOwningPermanentPage(focus.paragraphId)?.first
        return anchorOwner != null && focusOwner != null && anchorOwner.id == focusOwner.id
    }

    /**
     * selection 의 anchor / focus 를 Document 의 paragraph 순서로 정렬 — 작은 쪽이 start.
     *
     * 동일 paragraph 면 charOffset 비교, 다른 paragraph 면 owner PermanentPage 의 paragraph
     * index 비교.
     */
    private fun orderSelectionEndpoints(
        document: Document,
        selection: Selection
    ): Pair<Cursor, Cursor> {
        if (selection.anchor.paragraphId == selection.focus.paragraphId) {
            return if (selection.anchor.charOffset <= selection.focus.charOffset) {
                selection.anchor to selection.focus
            } else {
                selection.focus to selection.anchor
            }
        }

        val anchorLookup = document.findOwningPermanentPage(selection.anchor.paragraphId)
            ?: error("Anchor paragraph ${selection.anchor.paragraphId.raw} not mapped to any PermanentPage")
        val focusLookup = document.findOwningPermanentPage(selection.focus.paragraphId)
            ?: error("Focus paragraph ${selection.focus.paragraphId.raw} not mapped to any PermanentPage")

        // cross-PermanentPage 의 경우 호출자가 사전 차단 — 본 helper 도달 시점에는 단일 PermanentPage 가정.
        return if (anchorLookup.second <= focusLookup.second) {
            selection.anchor to selection.focus
        } else {
            selection.focus to selection.anchor
        }
    }

    /**
     * paragraphId 가 [startParagraphId] / [endParagraphId] 사이의 paragraph 인지 검사.
     *
     * 동일 [PermanentPage] 안 paragraph index 비교 — start < pid < end 인 paragraph 만 true.
     */
    private fun isParagraphBetween(
        permanentPage: PermanentPage,
        paragraphId: ParagraphId,
        startParagraphId: ParagraphId,
        endParagraphId: ParagraphId
    ): Boolean {
        val paragraphs = permanentPage.flow.paragraphs
        val targetIndex = paragraphs.indexOfFirst { it.id == paragraphId }
        val startIndex = paragraphs.indexOfFirst { it.id == startParagraphId }
        val endIndex = paragraphs.indexOfFirst { it.id == endParagraphId }
        if (targetIndex < 0 || startIndex < 0 || endIndex < 0) return false
        val (lo, hi) = if (startIndex <= endIndex) startIndex to endIndex else endIndex to startIndex
        return targetIndex in (lo + 1) until hi
    }

    /**
     * selection 안 모든 paragraph 의 [ParagraphId] 수집 (start ~ end 사이 inclusive).
     */
    private fun collectParagraphsInSelection(
        document: Document,
        selection: Selection
    ): Set<ParagraphId> {
        val (start, end) = orderSelectionEndpoints(document, selection)
        if (start.paragraphId == end.paragraphId) return setOf(start.paragraphId)

        val ownerLookup = document.findOwningPermanentPage(start.paragraphId)
            ?: return setOf(start.paragraphId, end.paragraphId)
        val paragraphs = ownerLookup.first.flow.paragraphs
        val startIndex = paragraphs.indexOfFirst { it.id == start.paragraphId }
        val endIndex = paragraphs.indexOfFirst { it.id == end.paragraphId }
        if (startIndex < 0 || endIndex < 0) return setOf(start.paragraphId, end.paragraphId)

        val (lo, hi) = if (startIndex <= endIndex) startIndex to endIndex else endIndex to startIndex
        return paragraphs.subList(lo, hi + 1).map { it.id }.toSet()
    }
}
