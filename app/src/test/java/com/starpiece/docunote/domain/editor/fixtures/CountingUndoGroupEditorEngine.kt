package com.starpiece.docunote.domain.editor.fixtures

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment

/**
 * 실 [EditorEngine] 구현체를 감싸는 delegating counting decorator — 모든 호출을 실 impl 로
 * 위임하고 [beginUndoGroup]/[commitUndoGroup] 발화 횟수만 관측한다. 위임 spy 이므로 실
 * 산출 경로를 그대로 통과시키며, undo group 계측을 재구현(replica)하지 않는다.
 *
 * `ImeInputCoordinator` 회귀 하니스 3파일(`ImeInputCoordinatorTest` /
 * `ImeInputCoordinatorEchoSuppressionTest` / `ImeInputCoordinatorResyncTest`)이 공유하는
 * fixture 다.
 */
class CountingUndoGroupEditorEngine(private val delegate: EditorEngine) : EditorEngine {

    var beginCount: Int = 0
        private set

    var commitCount: Int = 0
        private set

    override fun execute(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand
    ): EditorResult = delegate.execute(document, cursor, selection, command)

    override fun undo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult = delegate.undo(currentDocument, currentCursor, currentSelection)

    override fun redo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult = delegate.redo(currentDocument, currentCursor, currentSelection)

    override fun queryCaretScreenPosition(document: Document, cursor: Cursor): CaretPosition? =
        delegate.queryCaretScreenPosition(document, cursor)

    override fun querySelectionBounds(
        document: Document,
        selection: Selection
    ): List<SelectionFragment> = delegate.querySelectionBounds(document, selection)

    override fun extractSelectedText(document: Document, selection: Selection): String =
        delegate.extractSelectedText(document, selection)

    override fun resolveCursorAtPoint(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): Cursor? = delegate.resolveCursorAtPoint(document, pageId, pointPageLocal)

    override fun resolveDisplayPageId(document: Document, cursor: Cursor, selection: Selection): PageId? =
        delegate.resolveDisplayPageId(document, cursor, selection)

    override fun rebindLayoutEngine(layoutEngine: LayoutEngine) =
        delegate.rebindLayoutEngine(layoutEngine)

    override fun beginUndoGroup() {
        beginCount++
        delegate.beginUndoGroup()
    }

    override fun commitUndoGroup() {
        commitCount++
        delegate.commitUndoGroup()
    }

    override fun cancelUndoGroup(): DocumentSnapshot? = delegate.cancelUndoGroup()

    override val isUndoGroupActive: Boolean get() = delegate.isUndoGroupActive

    override val canUndo: Boolean get() = delegate.canUndo

    override val canRedo: Boolean get() = delegate.canRedo
}
