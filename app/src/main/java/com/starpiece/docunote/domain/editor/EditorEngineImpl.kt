package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.engine.CommandTraits
import com.starpiece.docunote.domain.editor.engine.CursorNavigation
import com.starpiece.docunote.domain.editor.engine.EDITOR_ENGINE_LOG_TAG
import com.starpiece.docunote.domain.editor.engine.Formatting
import com.starpiece.docunote.domain.editor.engine.OverlayEditing
import com.starpiece.docunote.domain.editor.engine.PageStructureEditing
import com.starpiece.docunote.domain.editor.engine.ParagraphRunEdits
import com.starpiece.docunote.domain.editor.engine.SelectionEditing
import com.starpiece.docunote.domain.editor.engine.SelectionReplacer
import com.starpiece.docunote.domain.editor.engine.TextEditing
import com.starpiece.docunote.domain.editor.engine.UndoHistory
import com.starpiece.docunote.domain.editor.engine.deleteFlowCharRange
import com.starpiece.docunote.domain.editor.engine.mutatesForUndo
import com.starpiece.docunote.domain.editor.engine.noOpResult
import com.starpiece.docunote.domain.editor.engine.traits
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment

/**
 * Editor Spec §4 ~ §10 알고리즘의 표준 구현체 — 명령 실행 진입([execute])과 Undo 기록을 맡고, 명령
 * 본문은 `domain/editor/engine` 의 협력 객체에 위임한다.
 *
 * # 진입과 Undo 기록
 *
 * [execute] 는 명령 속성([traits])을 읽어 선택 대체 프롤로그([SelectionReplacer])를 거치거나 명령
 * 실행부로 dispatch 하고, 결과가 Document 를 바꿨으면 Undo entry 를 하나 남긴다. 선택 대체 대상 ·
 * Undo 기록 대상 · 연속 입력 묶음 여부는 [traits] 가 단일 소유한다.
 *
 * # 협력 객체 색인
 *
 * | 협력 객체 | 맡는 명령 · 질의 | editor Spec |
 * |---|---|---|
 * | [TextEditing] | InsertText · DeleteBackward · DeleteForward · InsertParagraphBreak | §4.1 · §4.2 |
 * | [SelectionReplacer] | 비-collapsed 선택 위 입력의 선택 대체 · ReplaceTextBeforeCursor | §4.1.4 · §4.2.4 |
 * | [SelectionEditing] | SelectWordAt · SelectTextUnitAt · AlignSelectionFocus · CollapseSelection · DeleteSelection · SelectPageText · [extractSelectedText] · [canSelectPageText] | §24 |
 * | [CursorNavigation] | MoveCursor · ExtendSelection · 좌표 → 커서 | §23 · §6 |
 * | [Formatting] | ApplyTextFormat · ApplyTextFormatToPrecedingText · ApplyParagraphFormat · ApplyPageSettings | §4.3 · §8.6 |
 * | [OverlayEditing] | AddOverlay · RemoveOverlay · ReplaceOverlay · RelocateOverlay · ReorderOverlay | §5 · §28 |
 * | [PageStructureEditing] | InsertNewPageAfter · DeletePage | §8.1 · §8.7 |
 * | [UndoHistory] | Undo · Redo · RollbackToSnapshot | §10 · §11.1 |
 *
 * 문단 Run 수술 · 흐름 범위 삭제 · 결과 조립 같은 공용 산식은 협력 객체가 함께 쓰는 무상태 단위다
 * ([ParagraphRunEdits] · [deleteFlowCharRange] · [noOpResult] 등).
 *
 * # Domain Layer 순수성
 *
 * 본 클래스와 협력 객체의 모든 시그니처 / 구현 타입은 Domain Layer 위치 — `android.*` /
 * `androidx.*` 의존 0. IME composing 은 Compose BasicTextField 의 onValueChange path 가 처리.
 *
 * # 협력자 재바인딩
 *
 * 본 클래스의 가변 상태는 [layoutEngine] 참조 하나뿐입니다 — 세션 상태 (goal X 등) 는 여전히
 * 갖지 않으며 (ADR-0062), [execute] 는 (입력, 현재 협력자) 로 결정됩니다. 참조는
 * [rebindLayoutEngine] 에서만 바뀌고, 그 호출은 재-layout 채택 (`EditorViewModel.adoptRelayout`)
 * 에서만 일어납니다. 협력 객체는 엔진을 공급자 [currentLayoutEngine] 로만 읽고 그 결과를 필드에
 * 담지 않으므로, 재바인딩 뒤의 모든 명령이 새 엔진을 씁니다. 모든 메서드는 Main 스레드
 * (`viewModelScope` · composition) 에서만 호출되고, 그 위에서 [execute] 본문에 suspend 지점이 없어
 * 명령 실행이 재바인딩과 인터리브하지 않으므로 동기화를 두지 않습니다 — 전제는 `EditorViewModel`
 * 의 suspend 진입점 0 이며, 그것이 깨지면 이 계약도 함께 재검토합니다.
 *
 * @property layoutEngine reflow / 격상 / EphemeralPage 자동 생성·소멸 책임.
 *                        재-layout 채택 시 [rebindLayoutEngine] 으로 교체됩니다.
 * @property undoStack Undo / Redo snapshot LIFO 보관소. mutation 발생 직전의 [DocumentSnapshot]
 *                     이 자동 push 됩니다. default [DefaultUndoStack].
 * @property logger 협력 객체가 함께 쓰는 관측 채널 (예: [OverlayEditing.add] 의 stale pageId 폴백
 *                  경고 · 강등 경고). default [NoOpLogger] — logger 를 넘기지 않는 조립은 관측 없이
 *                  동작한다.
 *
 * @see EditorEngine
 * @see UndoStack
 * @see <a href="/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a>
 * @see <a href="/Specs/editor/docunote-editor-spec">Editor Spec §4</a>
 */
class EditorEngineImpl(
    private var layoutEngine: LayoutEngine,
    private val undoStack: UndoStack = DefaultUndoStack(),
    private val logger: Logger = NoOpLogger
) : EditorEngine {

    /**
     * 협력 객체가 엔진을 읽는 유일한 경로 — 호출될 때마다 [layoutEngine] 의 현재 값을 돌려준다.
     * 협력 객체는 이 공급자의 결과를 필드에 담지 않으므로 [rebindLayoutEngine] 뒤의 모든 명령이 새
     * 엔진을 쓴다.
     */
    private val currentLayoutEngine: () -> LayoutEngine = { layoutEngine }
    private val textEditing = TextEditing(currentLayoutEngine, logger)
    private val selectionEditing = SelectionEditing(currentLayoutEngine, logger)
    private val selectionReplacer = SelectionReplacer(selectionEditing, textEditing, logger)
    private val cursorNavigation = CursorNavigation(currentLayoutEngine, logger, selectionEditing)
    private val formatting = Formatting(currentLayoutEngine, logger)
    private val overlayEditing = OverlayEditing(currentLayoutEngine, logger)
    private val pageStructure = PageStructureEditing(currentLayoutEngine, logger)
    private val history = UndoHistory(undoStack, currentLayoutEngine)

    /**
     * editor Spec §4.1.4 / §4.2.4 — 명령 속성([traits])을 읽어 선택 대체 프롤로그를 거친 뒤 command 를
     * dispatch 하고, 결과에 따라 Undo entry 를 하나 남긴다.
     *
     * 비-collapsed selection 위에서 속성의 [CommandTraits.replacement] 가 있으면 [SelectionReplacer.replace] 이
     * 먼저 선택 범위를 삭제([SelectionEditing.deleteSelection] 완전 실행 — reflow 포함)하고 그 결과 위에서 본
     * 동작을 잇는다. 그 외에는 [executeCommand] 로 그대로 위임한다.
     *
     * UndoStack push 는 최종 결과의 outcome 으로 1 회만 일어난다 — 선택 대체가 적용된 dispatch 는
     * 삭제 + 본 동작을 합쳐 단일 Undo entry 를 만든다(선택 대체 자체가 별도 entry 를 만들지 않는다).
     * `UndoStack.push` 의 `bufferable` 인자는 선택이 실제로 대체됐으면 원 command 의 debounce 성향과
     * 무관하게 false 다 — 직전 타이핑 entry 로의 흡수를 끊는다(참고: editor Spec §10.2.2).
     */
    override fun execute(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand
    ): EditorResult {
        val previousSnapshot = DocumentSnapshot(
            document = document,
            cursor = cursor,
            selection = selection
        )
        val traits = command.traits()
        val plan = traits.replacement?.takeUnless { selection.isCollapsed }
        val replaced = plan?.let { selectionReplacer.replace(document, cursor, selection, it) }
        val result = replaced?.result ?: executeCommand(document, cursor, selection, command)

        if (traits.recordsUndo && result.outcome.mutatesForUndo()) {
            val applied = replaced?.applied == true
            undoStack.push(
                previousSnapshot,
                bufferable = traits.bufferable && !applied,
                chainable = traits.bufferable && (!applied || plan?.chainsAfterReplacement == true)
            )
        }

        return result
    }

    /**
     * [execute] dispatch 본체 — command 유형별 실행부로 분기.
     *
     * 선택 대체가 적용되지 않은 경우(collapsed selection, 또는 [CommandTraits.replacement] 가 없는
     * command)에만 도달한다.
     */
    private fun executeCommand(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand
    ): EditorResult = when (command) {
        is EditorCommand.InsertText -> textEditing.insertText(
            document, cursor, command.text, command.overrideFormat
        )
        EditorCommand.DeleteBackward -> textEditing.deleteBackward(document, cursor)
        EditorCommand.DeleteForward -> textEditing.deleteForward(document, cursor)
        is EditorCommand.ReplaceTextBeforeCursor ->
            selectionReplacer.replaceTextBeforeCursor(document, cursor, selection, command)
        is EditorCommand.ApplyTextFormat ->
            formatting.applyTextFormat(document, cursor, selection, command.patch)
        is EditorCommand.ApplyTextFormatToPrecedingText ->
            formatting.applyTextFormatToPrecedingText(document, cursor, selection, command)
        is EditorCommand.ApplyParagraphFormat ->
            formatting.applyParagraphFormat(document, cursor, selection, command.patch)
        is EditorCommand.ApplyPageSettings ->
            formatting.applyPageSettings(
                document = document,
                cursor = cursor,
                selection = selection,
                pageId = command.pageId,
                pageSettings = command.pageSettings
            )
        is EditorCommand.AddOverlay -> overlayEditing.add(
            document = document,
            cursor = cursor,
            selection = selection,
            target = command.target,
            newOverlay = command.element
        )
        is EditorCommand.RemoveOverlay -> overlayEditing.remove(
            document = document,
            cursor = cursor,
            selection = selection,
            targetPageId = command.pageId,
            targetElementId = command.elementId
        )
        is EditorCommand.ReplaceOverlay -> overlayEditing.replace(
            document = document,
            cursor = cursor,
            selection = selection,
            targetPageId = command.pageId,
            newElement = command.element
        )
        is EditorCommand.RelocateOverlay -> overlayEditing.relocate(
            document = document,
            cursor = cursor,
            selection = selection,
            fromPageId = command.fromPageId,
            toPageId = command.toPageId,
            element = command.element
        )
        is EditorCommand.ReorderOverlay -> overlayEditing.reorder(
            document = document,
            cursor = cursor,
            selection = selection,
            targetPageId = command.pageId,
            targetElementId = command.elementId,
            reorder = command.reorder
        )
        is EditorCommand.MoveCursor -> cursorNavigation.moveCursor(document, cursor, selection, command.target)
        is EditorCommand.ExtendSelection ->
            cursorNavigation.extendSelection(document, cursor, selection, command.target)

        is EditorCommand.SelectWordAt ->
            selectionEditing.selectTextUnit(
                document, cursor, selection, command.pageId, command.pointPageLocal, TextSelectionUnit.Word
            )
        is EditorCommand.SelectTextUnitAt ->
            selectionEditing.selectTextUnit(
                document, cursor, selection, command.pageId, command.pointPageLocal, command.unit
            )
        is EditorCommand.AlignSelectionFocus ->
            selectionEditing.alignSelectionFocus(document, cursor, selection, command.edge)
        EditorCommand.CollapseSelection ->
            selectionEditing.collapseSelection(document, cursor, selection)
        EditorCommand.DeleteSelection ->
            selectionEditing.deleteSelection(document, cursor, selection)
        EditorCommand.SelectPageText ->
            selectionEditing.selectPageText(document, cursor, selection)

        is EditorCommand.InsertNewPageAfter ->
            pageStructure.insertNewPageAfter(document, cursor, selection, command.anchorPageId)
        EditorCommand.InsertParagraphBreak ->
            textEditing.insertParagraphBreak(document, cursor)

        is EditorCommand.DeletePage ->
            pageStructure.deletePage(document, cursor, selection, command.pageId)

        is EditorCommand.RollbackToSnapshot ->
            history.rollbackTo(command.snapshot)

        EditorCommand.Undo -> history.undo(document, cursor, selection)
        EditorCommand.Redo -> history.redo(document, cursor, selection)
    }

    /** spec §10 — [UndoHistory.undo] 위임. */
    override fun undo(currentDocument: Document, currentCursor: Cursor, currentSelection: Selection): EditorResult =
        history.undo(currentDocument, currentCursor, currentSelection)

    /** spec §10 — [UndoHistory.redo] 위임. */
    override fun redo(currentDocument: Document, currentCursor: Cursor, currentSelection: Selection): EditorResult =
        history.redo(currentDocument, currentCursor, currentSelection)

    /** editor Spec §24.2 — [SelectionEditing.extractSelectedText] 위임. */
    override fun extractSelectedText(document: Document, selection: Selection): String =
        selectionEditing.extractSelectedText(document, selection)

    /** editor Spec §24.8 — [SelectionEditing.canSelectPageText] 위임. */
    override fun canSelectPageText(document: Document, cursor: Cursor, selection: Selection): Boolean =
        selectionEditing.canSelectPageText(document, cursor, selection)

    /** editor Spec §24.8 — [SelectionEditing.resolveDisplayPageId] 위임. */
    override fun resolveDisplayPageId(document: Document, cursor: Cursor, selection: Selection): PageId? =
        selectionEditing.resolveDisplayPageId(document, cursor, selection)

    /** spec §11 — [CursorNavigation.resolveCursorAtPoint] 위임. */
    override fun resolveCursorAtPoint(document: Document, pageId: PageId, pointPageLocal: PointEMU): Cursor? =
        cursorNavigation.resolveCursorAtPoint(document, pageId, pointPageLocal)

    /**
     * spec §3.3 / §10 / §13.1 — caret 화면 좌표 query.
     *
     * **식별자 기반 lookup 계약**: cursor 의 [Cursor.paragraphId] · [Cursor.charOffset] ·
     * [Cursor.affinity] 만으로 LayoutEngine 에 query 합니다. [Cursor] 는 페이지 정체를 보유하지
     * 않으며 query 결과의 [CaretPosition.pageId] 가 표시 페이지의 유일 권위입니다 (ADR-0031,
     * ADR-0037).
     *
     * 프로덕션 호출 0 — 재바인딩 가드 테스트(`EditorEngineImplRebindLayoutEngineGuardTest` 등)가
     * 이 계약의 소비자다. 프로덕션 caret 경로는 `EditorCanvas` → `LayoutEngine.resolveCaretPosition`
     * 로 직결되며 이 함수를 거치지 않는다.
     *
     * @return [LayoutEngine.resolveCaretPosition] 결과. paragraph 가 Document 에서 제거된 경우 null.
     */
    override fun queryCaretScreenPosition(document: Document, cursor: Cursor): CaretPosition? =
        layoutEngine.resolveCaretPosition(
            document = document,
            paragraphId = cursor.paragraphId,
            charOffset = cursor.charOffset,
            affinity = cursor.affinity
        )

    /**
     * spec §10 / §13.1 — selection 영역 query.
     *
     * **identifier-based lookup**: selection 의 anchor / focus [Cursor.paragraphId]
     * 와 [Cursor.charOffset] 만으로 LayoutEngine 에 query 합니다. anchor 와 focus 의 정렬은
     * Document 안 paragraph 순서를 기준으로 [orderSelectionByDocumentPosition] 으로 사전 결정.
     *
     * @return collapsed selection 이면 emptyList, 그 외에는 [LayoutEngine.resolveSelectionBounds]
     *         결과 (line / page 단위 [SelectionFragment] list).
     */
    override fun querySelectionBounds(
        document: Document,
        selection: Selection
    ): List<SelectionFragment> {
        if (selection.isCollapsed) return emptyList()
        val ordered = orderSelectionByDocumentPosition(document, selection)
        return layoutEngine.resolveSelectionBounds(
            document = document,
            startParagraphId = ordered.start.paragraphId,
            startCharOffset = ordered.start.charOffset,
            endParagraphId = ordered.end.paragraphId,
            endCharOffset = ordered.end.charOffset
        )
    }

    // =================================================================================
    // Composing group 위임 — UndoStack 의 group API 를 EditorEngine 표면에 노출
    // =================================================================================

    /**
     * [UndoStack.beginGroup] 으로 위임 — IME composing group 시작.
     */
    override fun beginUndoGroup() = undoStack.beginGroup()

    /**
     * [UndoStack.commitGroup] 으로 위임 — IME composing group 확정.
     */
    override fun commitUndoGroup() = undoStack.commitGroup()

    /**
     * [UndoStack.cancelGroup] 으로 위임 — IME composing group 취소 + 첫 snapshot 반환.
     */
    override fun cancelUndoGroup(): DocumentSnapshot? = undoStack.cancelGroup()

    /**
     * [UndoStack.isGroupActive] 으로 위임 — composing group 활성 여부.
     */
    override val isUndoGroupActive: Boolean get() = undoStack.isGroupActive

    /**
     * [UndoStack.canUndo] 로 위임 — Undo 스택 비어 있지 않으면 true.
     */
    override val canUndo: Boolean get() = undoStack.canUndo

    /**
     * [UndoStack.canRedo] 로 위임 — Redo 스택 비어 있지 않으면 true.
     */
    override val canRedo: Boolean get() = undoStack.canRedo

    /**
     * 재-layout 채택 시 [layoutEngine] 참조를 [layoutEngine] 파라미터로 교체한다 (클래스 KDoc
     * "협력자 재바인딩" 절 참조). 동일 인스턴스 재바인딩도 그대로 대입한다 — 분기를 두지 않는
     * 이유는 "재바인딩이 일어났는가" 의 로그 판정을 흐리지 않기 위해서다.
     */
    override fun rebindLayoutEngine(layoutEngine: LayoutEngine) {
        val previous = this.layoutEngine
        this.layoutEngine = layoutEngine
        logger.debug(
            EDITOR_ENGINE_LOG_TAG,
            "LayoutEngine rebound: from=${identityHex(previous)} to=${identityHex(layoutEngine)}"
        )
    }
}
