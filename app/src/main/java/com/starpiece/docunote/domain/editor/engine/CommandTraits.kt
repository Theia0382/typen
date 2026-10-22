package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.fragment.FlowFragment

/**
 * 비-collapsed 선택 위에서 명령이 선택 삭제 뒤 이어 할 본 동작 (editor Spec §4.1.4 · §4.2.4).
 *
 * 선택 대체는 선택 범위를 먼저 지우고(reflow 포함) 그 접합점에서 본 동작을 잇는다. 본 동작의 종류가
 * 이 sealed 값으로 닫혀 있어 대체 뒤 분기에 포괄 갈래가 없다.
 */
internal sealed interface SelectionReplacementPlan {

    /**
     * 대체 뒤 후속 타이핑 entry 흡수를 허용하는가 — `UndoStack.push` 의 `chainable` 항
     * (`bufferable && (!applied || chainsAfterReplacement)`). 본 동작이 텍스트를 더하는 둘(삽입 ·
     * 문단 나눔)만 허용한다 — "삽입 계열" 의 정의처는 editor Spec §4.1.4 다.
     */
    val chainsAfterReplacement: Boolean

    /**
     * 접합점에 수식 삽입 — 인라인이면 수식 Run, 블록이면 블록 수식 문단(editor Spec §36). 서식은 명령이 준 [format](수식
     * 조각의 조판 크기와 맞는 서식).
     *
     * 수식 삽입은 연속 입력 묶음 대상이 아니므로 대체 뒤 후속 타이핑 entry 흡수를 허용하지 않는다.
     */
    data class InsertFormula(val piece: FormulaPiece, val format: TextFormat) : SelectionReplacementPlan {
        override val chainsAfterReplacement: Boolean get() = false
    }

    /**
     * 접합점에 흐름 조각 넣기 — 텍스트 서식은 `overrideFormat ?: 지우기 전 범위 첫 글자의 서식`, 수식은 조각의 자기 서식.
     *
     * 붙여넣기는 연속 입력 묶음 대상이 아니므로 대체 뒤 후속 타이핑 entry 흡수를 허용하지 않는다.
     */
    data class InsertFragment(val fragment: FlowFragment, val overrideFormat: TextFormat?) : SelectionReplacementPlan {
        override val chainsAfterReplacement: Boolean get() = false
    }

    /** 접합점에 [text] 삽입 — 서식은 `overrideFormat ?: 지우기 전 범위 첫 글자의 서식`. */
    data class Insert(val text: String, val overrideFormat: TextFormat?) : SelectionReplacementPlan {
        override val chainsAfterReplacement: Boolean get() = true
    }

    /**
     * 접합점에서 문단 분리 — 새 문단 carrier 는 지우기 전 범위 첫 글자의 서식.
     *
     * [chainsAfterReplacement] 는 true 지만 문단 나눔은 연속 입력 묶음 대상이 아니라(`bufferable`
     * false) `chainable` 산식에서 먼저 단락된다 — 실효는 0 이고, 계약 문면과의 대칭으로 둔다.
     */
    data object ParagraphBreak : SelectionReplacementPlan {
        override val chainsAfterReplacement: Boolean get() = true
    }

    /**
     * 본 동작 없음(선택 삭제 그대로) — Backspace · Delete. 선택 삭제가 이미 "선택 범위 삭제" 라는
     * 완결된 동작이라, 그 위에 앞 · 뒤 한 글자를 더 지우면 사용자 의도(선택 삭제 하나)를 벗어난다.
     */
    data object DeleteOnly : SelectionReplacementPlan {
        override val chainsAfterReplacement: Boolean get() = false
    }
}

/**
 * 명령 한 건의 실행 속성 — 편집 엔진의 `execute` 가 선택 대체 프롤로그와 Undo 기록을 정할 때 읽는다.
 *
 * @property replacement 비-collapsed 선택 위에서 선택 대체를 할 때의 본 동작. `null` 이면 선택 대체
 *   대상이 아니다(선택이 있어도 명령 실행부로 그대로 간다).
 * @property recordsUndo false 면 결과와 무관하게 Undo 기록을 남기지 않는다(Undo · Redo · 롤백은 stack
 *   자체를 조작하고, 커서 · 선택만 바꾸는 명령은 Document 를 바꾸지 않는다). true 면 결과 outcome
 *   으로 판정한다([mutatesForUndo]).
 * @property bufferable 연속 입력 debounce 묶음 대상 — 짧은 시간 안의 연속 타이핑을 단일 Undo entry 로
 *   묶는다. 서식 · 구조 변경은 각각 별도 entry 다.
 */
internal data class CommandTraits(
    val replacement: SelectionReplacementPlan?,
    val recordsUndo: Boolean,
    val bufferable: Boolean
)

/**
 * 명령 → 실행 속성. `EditorCommand` 35종을 `else` 없이 모두 열거한다 — 새 명령은 이 `when` 에서 세
 * 속성을 정하지 않으면 컴파일되지 않는다.
 *
 * # 선택 대체 대상
 *
 * 비-collapsed 선택 위의 [EditorCommand.InsertText](text 가 빈 문자열이 아닐 때) ·
 * [EditorCommand.DeleteBackward] · [EditorCommand.DeleteForward] · [EditorCommand.InsertParagraphBreak] ·
 * [EditorCommand.InsertFormula] · [EditorCommand.InsertFragment] 여섯뿐이다. 빈 [EditorCommand.InsertText] 는 대상이 아니다 — 대체하면 "문서는 바뀌었는데 Undo push 0"
 * 구멍이 생기므로 빈 텍스트 삽입의 NoOp 계약을 그대로 둔다. [EditorCommand.ReplaceTextBeforeCursor]
 * 는 실행부 안에서 커서 앞 범위를 선택으로 만들어 같은 대체 경로를 타지만, 사전조건이 collapsed
 * 선택이라 최상위 대체 대상은 아니다.
 *
 * # 연속 입력 묶음 (debounce)
 *
 * - **bufferable = true**: [EditorCommand.InsertText] · [EditorCommand.DeleteBackward] ·
 *   [EditorCommand.DeleteForward] · [EditorCommand.ReplaceTextBeforeCursor] — 연속 타이핑을 단일 Undo
 *   entry 로 묶는다. 단, 선택 대체가 실제로 적용된 dispatch 는 원 명령의 성향과 무관하게 `bufferable`
 *   false 로 push 되어 앞뒤 타이핑 chain 을 끊는다(editor Spec §10.2.2). [EditorCommand.ReplaceTextBeforeCursor]
 *   는 dispatch 시점의 선택이 collapsed 라 이 강등을 받지 않고 직전 타이핑 · 선택 대체 entry 에 흡수된다
 * - **bufferable = false**: 서식 · 구조 변경 명령 — 각각 별도 Undo entry
 *
 * # Undo 기록
 *
 * - **recordsUndo = false**: [EditorCommand.Undo] · [EditorCommand.Redo] ·
 *   [EditorCommand.RollbackToSnapshot](stack 자체를 조작 — push 하면 무한 loop · 부정합), 커서 · 선택만
 *   바꾸는 [EditorCommand.MoveCursor] · [EditorCommand.ExtendSelection] · [EditorCommand.SelectWordAt] ·
 *   [EditorCommand.SelectTextUnitAt] · [EditorCommand.AlignSelectionFocus] ·
 *   [EditorCommand.CollapseSelection] · [EditorCommand.SelectPageText](Document 무변동 — Undo 대상이
 *   아닌 사용자 동작)
 * - **recordsUndo = true**: 그 밖의 25종 — Document 를 바꿀 수 있는 명령. 실제 기록은 결과 outcome 이
 *   [mutatesForUndo] 일 때만이다
 */
internal fun EditorCommand.traits(): CommandTraits = when (this) {
    // 연속 입력 — 선택 대체 대상 + debounce 묶음.
    is EditorCommand.InsertText -> CommandTraits(
        replacement = if (text.isNotEmpty()) SelectionReplacementPlan.Insert(text, overrideFormat) else null,
        recordsUndo = true,
        bufferable = true
    )
    EditorCommand.DeleteBackward,
    EditorCommand.DeleteForward ->
        CommandTraits(replacement = SelectionReplacementPlan.DeleteOnly, recordsUndo = true, bufferable = true)
    is EditorCommand.ReplaceTextBeforeCursor ->
        CommandTraits(replacement = null, recordsUndo = true, bufferable = true)

    // 구조 변경 — 선택 대체 대상, 별도 Undo entry.
    EditorCommand.InsertParagraphBreak ->
        CommandTraits(replacement = SelectionReplacementPlan.ParagraphBreak, recordsUndo = true, bufferable = false)
    // 수식 삽입 — 선택 대체 대상, 별도 Undo entry. 인라인 · 블록 모두 선택을 지운 접합점에 넣는다(블록은 그 자리 문단을
    // 나눠 블록 수식 문단으로 — editor Spec §36).
    is EditorCommand.InsertFormula -> CommandTraits(
        replacement = SelectionReplacementPlan.InsertFormula(piece, format),
        recordsUndo = true,
        bufferable = false
    )
    // 붙여넣기(흐름 조각) — 선택 대체 대상, 별도 Undo entry. 텍스트 · 수식 · 문단 나눔을 한 transaction 으로 넣는다(editor Spec §37).
    is EditorCommand.InsertFragment -> CommandTraits(
        replacement = SelectionReplacementPlan.InsertFragment(fragment, overrideFormat),
        recordsUndo = true,
        bufferable = false
    )

    // 서식 · overlay · 페이지 · 선택 삭제 — 별도 Undo entry.
    is EditorCommand.ApplyTextFormat,
    is EditorCommand.ApplyTextFormatToPrecedingText,
    is EditorCommand.ReplaceFormula,
    is EditorCommand.RemoveFormula,
    is EditorCommand.ApplyParagraphFormat,
    is EditorCommand.ApplyPageSettings,
    is EditorCommand.AddOverlay,
    is EditorCommand.RemoveOverlay,
    is EditorCommand.ReplaceOverlay,
    is EditorCommand.RelocateOverlay,
    is EditorCommand.AddOverlays,
    is EditorCommand.RemoveOverlays,
    is EditorCommand.ReplaceOverlays,
    is EditorCommand.RelocateOverlays,
    is EditorCommand.ReorderOverlay,
    is EditorCommand.InsertNewPageAfter,
    is EditorCommand.DeletePage,
    EditorCommand.DeleteSelection ->
        CommandTraits(replacement = null, recordsUndo = true, bufferable = false)

    // 커서 · 선택만 바꾸는 명령 — Document 무변동, Undo 기록 없음.
    is EditorCommand.MoveCursor,
    is EditorCommand.ExtendSelection,
    is EditorCommand.SelectWordAt,
    is EditorCommand.SelectTextUnitAt,
    is EditorCommand.AlignSelectionFocus,
    EditorCommand.CollapseSelection,
    EditorCommand.SelectPageText ->
        CommandTraits(replacement = null, recordsUndo = false, bufferable = false)

    // stack 자체를 조작하는 명령 — Undo 기록 없음.
    EditorCommand.Undo,
    EditorCommand.Redo,
    is EditorCommand.RollbackToSnapshot ->
        CommandTraits(replacement = null, recordsUndo = false, bufferable = false)
}

/**
 * Undo 기록의 outcome 측 판정 — [CommandTraits.recordsUndo] 가 true 인 명령의 결과가 Document 를
 * 바꿨는가. `ExecutionOutcome` 10종을 `else` 없이 모두 열거한다.
 *
 * - **true**: [ExecutionOutcome.Success] · [ExecutionOutcome.OverlayAdded] — overlay 추가는 격상
 *   성공 · 단순 추가 · 격상 실패를 모두 [ExecutionOutcome.OverlayAdded] 로 감싸며, 이 판정은 outcome
 *   클래스로만 가른다(격상 실패도 기록 대상 — 그 갈래는 Document 를 바꾸지 않는다)
 * - **false**: [ExecutionOutcome.NoOp](빈 텍스트 · 미해상 target 등) · [ExecutionOutcome.BackspaceNoOp]
 *   (흐름 경계 Backspace · Delete 차단 · 블록 수식 문단 경계의 커서만 이동) · [ExecutionOutcome.PromotionFailed] ·
 *   [ExecutionOutcome.DeletePageFailed](atomic 실패 — Document 무변동) · [ExecutionOutcome.WordSelected] ·
 *   [ExecutionOutcome.WordAbsentCaretPlaced] · [ExecutionOutcome.TextUnitSelected] ·
 *   [ExecutionOutcome.TextUnitAbsentCaretPlaced](커서 · 선택만 변경)
 */
internal fun ExecutionOutcome.mutatesForUndo(): Boolean = when (this) {
    ExecutionOutcome.Success -> true
    is ExecutionOutcome.OverlayAdded -> true
    is ExecutionOutcome.NoOp,
    is ExecutionOutcome.BackspaceNoOp,
    is ExecutionOutcome.PromotionFailed,
    is ExecutionOutcome.DeletePageFailed,
    ExecutionOutcome.WordSelected,
    ExecutionOutcome.WordAbsentCaretPlaced,
    is ExecutionOutcome.TextUnitSelected,
    is ExecutionOutcome.TextUnitAbsentCaretPlaced -> false
}
