package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionFormat
import com.starpiece.docunote.domain.editor.precedingTextSelection

/**
 * 선택 대체 — 비-collapsed 선택 위의 입력(삽입 · 문단 나눔 · Backspace · Delete)과 커서 앞 N자 대체가
 * 함께 쓰는 "선택 범위를 지우고 그 접합점에서 본 동작을 잇는" 경로 (editor Spec §4.1.4 · §4.2.4).
 *
 * 본 동작의 종류는 [SelectionReplacementPlan] 이 정한다. 선택 삭제는 [SelectionEditing.deleteSelection],
 * 삽입 · 문단 나눔은 [TextEditing] 이 실행한다.
 *
 * @property logger 대체 뒤 강등 승격 관측 채널.
 */
internal class SelectionReplacer(
    private val selectionEditing: SelectionEditing,
    private val textEditing: TextEditing,
    private val logger: Logger
) {

    /**
     * [replace] 의 결과 — [applied] 는 선택 삭제가 성공해 본 동작까지 이었는가(Undo push 의
     * debounce 강등 판정에 쓴다). 선택 삭제가 강등되면 [result] 는 그 강등 결과이고 [applied] 는 false.
     */
    data class Replaced(val result: EditorResult, val applied: Boolean)

    /**
     * editor Spec §4.1.4 — 비-collapsed [selection] 을 [SelectionEditing.deleteSelection] 으로 완전 실행(reflow
     * 포함)해 지우고, 성공하면 그 위에서 [plan] 의 본 동작을 잇는다. 삭제가 강등되면(`NoOp`) 본 동작
     * 전체를 그 결과로 강등한다.
     *
     * base 서식([SelectionFormat.insertionBase])은 **삭제 전** [document] 에서 캡처한다 — 삭제 후 접합
     * 문단에서 캡처하면 head 좌측 조각(선택 앞 문자)의 서식이 된다.
     */
    fun replace(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        plan: SelectionReplacementPlan
    ): Replaced {
        val inheritedFormat = SelectionFormat.insertionBase(document, selection)
        val deletion = selectionEditing.deleteSelection(document, cursor, selection)
        if (deletion.outcome != ExecutionOutcome.Success) return Replaced(deletion, applied = false)
        return Replaced(continueAfterReplacement(deletion, inheritedFormat, plan), applied = true)
    }

    /**
     * editor Spec §4.1.4 — 선택 삭제 결과 [deletion] 위에서 [plan] 의 본 동작을 잇는다.
     *
     * | plan | 본 동작 | 서식 |
     * |---|---|---|
     * | [SelectionReplacementPlan.Insert] | 접합점에 삽입 | `plan.overrideFormat ?: inheritedFormat` |
     * | [SelectionReplacementPlan.InsertFormula] | 접합점에 수식 삽입(인라인은 수식 Run, 블록은 블록 수식 문단) | `plan.format` |
     * | [SelectionReplacementPlan.InsertFragment] | 접합점에 흐름 조각 넣기 | 텍스트 `plan.overrideFormat ?: inheritedFormat` · 수식은 조각의 서식 |
     * | [SelectionReplacementPlan.ParagraphBreak] | 접합점에서 문단 분리 | `seedFormat = inheritedFormat` |
     * | [SelectionReplacementPlan.DeleteOnly] | 없음(항등) | — |
     *
     * 본 동작이 [ExecutionOutcome.Success] 가 아닌 경우(접합점 문단 미해상 — 구조상 도달 불가)는
     * [ExecutionOutcome.Success] 로 승격하고 경고 로그를 남긴다 — document 는 이미 선택 삭제로
     * 변경됐으므로 [ExecutionOutcome.Success] 가 정직한 outcome 이다.
     */
    private fun continueAfterReplacement(
        deletion: EditorResult,
        inheritedFormat: TextFormat?,
        plan: SelectionReplacementPlan
    ): EditorResult {
        val continued = when (plan) {
            is SelectionReplacementPlan.Insert -> textEditing.insertText(
                deletion.document,
                deletion.cursor,
                plan.text,
                plan.overrideFormat ?: inheritedFormat
            )
            is SelectionReplacementPlan.InsertFormula -> textEditing.insertFormula(
                deletion.document,
                deletion.cursor,
                plan.piece,
                plan.format
            )
            is SelectionReplacementPlan.InsertFragment -> textEditing.insertFragment(
                deletion.document,
                deletion.cursor,
                plan.fragment,
                plan.overrideFormat ?: inheritedFormat
            )
            SelectionReplacementPlan.ParagraphBreak -> textEditing.insertParagraphBreak(
                deletion.document,
                deletion.cursor,
                seedFormat = inheritedFormat
            )
            SelectionReplacementPlan.DeleteOnly -> deletion
        }
        if (continued.outcome == ExecutionOutcome.Success) return continued
        logger.warning(
            EDITOR_ENGINE_LOG_TAG,
            "selection replacement: continuation degraded (${continued.outcome}) " +
                "— document already mutated, outcome promoted"
        )
        return continued.copy(outcome = ExecutionOutcome.Success)
    }

    /**
     * [EditorCommand.ReplaceTextBeforeCursor] — 커서 바로 앞 `removedCount` 자를 `text` 로 대체한다.
     *
     * 커서 앞 범위를 [precedingTextSelection] 으로 선택으로 만든 뒤, 그 선택 위의
     * [EditorCommand.InsertText] 와 똑같이 선택 대체 경로([replace] +
     * [SelectionReplacementPlan.Insert])를 탄다 — 지우기 **전** 범위 첫 글자의 서식
     * ([SelectionFormat.insertionBase])을 잡고 범위를 지운 뒤 `overrideFormat ?: 그 서식` 으로 넣는다
     * (editor Spec §4.1.4). 대체 서식 산식 · 빈 문단 carrier 정리 · reflow 를 따로 두지 않는다.
     *
     * 사전조건(선택 collapsed · `text` 비어 있지 않음 · 범위가 커서 문단 안)을 어기면 모델을 바꾸지
     * 않는 `NoOp` 이다. 선택 삭제가 강등되면 그 outcome 을 싣되 커서 · 선택은 입력 그대로 돌린다 —
     * 내부에서 만든 범위 선택이 밖으로 새지 않는다.
     */
    fun replaceTextBeforeCursor(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand.ReplaceTextBeforeCursor
    ): EditorResult {
        val span = precedingTextSelection(cursor, command.removedCount)
        if (!selection.isCollapsed || command.text.isEmpty() || span == null) {
            return noOpResult(
                document,
                cursor,
                selection,
                "ReplaceTextBeforeCursor precondition unmet " +
                    "(collapsed=${selection.isCollapsed}, removedCount=${command.removedCount}, " +
                    "textEmpty=${command.text.isEmpty()}, charOffset=${cursor.charOffset})"
            )
        }
        val replaced = replace(
            document,
            cursor,
            span,
            SelectionReplacementPlan.Insert(command.text, command.overrideFormat)
        )
        return if (replaced.applied) replaced.result else replaced.result.copy(cursor = cursor, selection = selection)
    }
}
