package com.starpiece.docunote.domain.editor.fixtures

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.UndoGroupOwner
import com.starpiece.docunote.domain.layout.LayoutEngine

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

    override fun extractSelectedFragment(document: Document, selection: Selection): com.starpiece.docunote.domain.editor.fragment.FlowFragment? =
        delegate.extractSelectedFragment(document, selection)

    override fun rebindLayoutEngine(layoutEngine: LayoutEngine) =
        delegate.rebindLayoutEngine(layoutEngine)

    override fun beginUndoGroup(owner: UndoGroupOwner) {
        beginCount++
        delegate.beginUndoGroup(owner)
    }

    override fun commitUndoGroup(owner: UndoGroupOwner) {
        commitCount++
        delegate.commitUndoGroup(owner)
    }

    override fun cancelUndoGroup(owner: UndoGroupOwner): DocumentSnapshot? = delegate.cancelUndoGroup(owner)

    override val isUndoGroupActive: Boolean get() = delegate.isUndoGroupActive

    override val activeUndoGroupOwner: UndoGroupOwner? get() = delegate.activeUndoGroupOwner

    override val canUndo: Boolean get() = delegate.canUndo

    override val canRedo: Boolean get() = delegate.canRedo
}
