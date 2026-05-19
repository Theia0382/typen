package com.starpiece.docunote.presentation.compose.util

import com.starpiece.docunote.domain.editor.EditorCommand

/**
 * BasicTextField onValueChange 의 oldText / newText 비교 → [EditorCommand] 산출 — DOCUNOTE-158
 * Iteration 6 Stage 2.
 *
 * # 결정 적용
 * - **D_ITER6-10 = A** — suffix-stripping diff 알고리즘.
 * - **D_ITER6-2 = A + D_ITER6-7 = A** — 한글 IME composing 자동 흡수 (Compose framework 의
 *   onValueChange 가 composing/commit 시점마다 newValue.text 를 dispatch — 본 helper 는
 *   text 단순 diff 만 수행).
 * - **UDQ_ITER6-3 = A** — 별도 helper 파일 `ImeTextDiff.kt` 로 분리 (Composable 안 inline
 *   대신 단일 책임 helper) + 단위 테스트 분리 정합.
 *
 * # suffix-stripping diff 알고리즘
 * 1. oldText / newText 의 공통 prefix 길이 산출.
 * 2. prefix 영역을 제외한 remainder 의 공통 suffix 길이 산출.
 * 3. 남은 영역의 길이 비교:
 *    - newText 영역 > 0 + oldText 영역 = 0 → [InsertText].
 *    - oldText 영역 > 0 + newText 영역 = 0 → [DeleteBackward] (count = oldDiff.length).
 *    - oldText 영역 > 0 + newText 영역 > 0 → [Replace] — 본 Stage 2 영역에서는 단순 path
 *      (DeleteBackward count + InsertText 결합) 매핑 정합.
 *    - 둘 다 0 → [NoChange] (oldText == newText 의 빠른 종결).
 *
 * # 한글 IME composing 처리
 * - Compose framework 의 BasicTextField 는 IME composing 도중 매 onValueChange 에서
 *   `newValue.composition` 이 non-null 인 상태로 newValue.text 를 dispatch.
 * - 본 helper 는 newValue.text 단순 diff 만 수행 — composing interim 도 [InsertText] /
 *   [DeleteBackward] / [Replace] 로 매핑됨 (정밀 한글 IME composition 처리는 후속 Iteration
 *   영역).
 * - 한글 IME 의 commit 시점은 composition end + onValueChange final — 본 helper 의 매핑은
 *   동일 path (text 변경 자체가 매번 dispatch).
 *
 * # invariant
 * - I-DIFF1: `computeImeTextDiff(s, s) == NoChange` — 항등 변환 시 NoChange.
 * - I-DIFF2: `computeImeTextDiff(old, new).toEditorCommands()` 는 항상 0 ~ N 개의 단일 char
 *   영향 EditorCommand sealed 자식만 산출 (Replace 는 내부적으로 DeleteBackward + InsertText
 *   2개 산출).
 *
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.5">Editor spec v0.5 §4.1 / §4.2</a>
 */
sealed interface ImeTextDiff {

    /**
     * 텍스트 삽입 — newText 가 oldText 의 supersequence (prefix + 삽입 + suffix) 인 케이스.
     *
     * @property text 삽입된 문자열 (oldDiff 가 비어 있고 newDiff 가 비어 있지 않을 때).
     */
    data class InsertText(val text: String) : ImeTextDiff

    /**
     * Backspace — oldText 가 newText 의 supersequence 이며, 삭제된 영역이 cursor 직전인 케이스.
     *
     * Stage 2 영역에서는 cursor 위치 정합 추적 미수행 — 단순히 DeleteBackward [count] 회 매핑.
     * 정밀 cursor 정합 (DeleteBackward vs DeleteForward) 은 후속 Iteration 영역 (이번 Stage
     * 의 단순 path 정합 — KISS).
     *
     * @property count 삭제된 char 수 (oldDiff.length).
     */
    data class DeleteBackward(val count: Int) : ImeTextDiff

    /**
     * Delete (forward) — oldText 가 newText 의 supersequence 이며, 삭제된 영역이 cursor 직후인
     * 케이스.
     *
     * 본 Stage 2 영역의 단순 path 정합 — [computeImeTextDiff] 는 cursor 위치 정합을 추적하지
     * 않으므로 [DeleteBackward] 만 산출. [DeleteForward] 는 후속 Iteration 의 정밀 매핑 영역
     * 에서 산출 가능성 보존 (sealed 자식 확장성).
     *
     * @property count 삭제된 char 수.
     */
    data class DeleteForward(val count: Int) : ImeTextDiff

    /**
     * 텍스트 치환 — oldDiff / newDiff 가 모두 비어 있지 않은 케이스 (e.g. "abc" → "axc").
     *
     * 본 Stage 2 영역의 단순 path 정합으로 [DeleteBackward] + [InsertText] 결합 매핑.
     * 정밀 단일 ReplaceText sealed 자식은 후속 Iteration 영역.
     *
     * @property removedCount 삭제될 char 수 (oldDiff.length).
     * @property insertedText 삽입될 문자열 (newDiff).
     */
    data class Replace(val removedCount: Int, val insertedText: String) : ImeTextDiff

    /** oldText == newText 의 빠른 종결. */
    data object NoChange : ImeTextDiff
}

/**
 * suffix-stripping diff 알고리즘 — [oldText] 와 [newText] 의 공통 prefix / suffix 를 제거한
 * 후 남은 영역으로 [ImeTextDiff] 산출.
 *
 * # 알고리즘
 * ```
 * prefix = commonPrefix(old, new)
 * oldRemainder = old.substring(prefix.length)
 * newRemainder = new.substring(prefix.length)
 * suffix = commonSuffix(oldRemainder, newRemainder)
 * oldDiff = oldRemainder.dropLast(suffix.length)
 * newDiff = newRemainder.dropLast(suffix.length)
 * ```
 *
 * # 매핑
 * | oldDiff | newDiff | 결과                              |
 * | :-----: | :-----: | :-------------------------------- |
 * | empty   | empty   | [ImeTextDiff.NoChange]            |
 * | empty   | non     | [ImeTextDiff.InsertText]          |
 * | non     | empty   | [ImeTextDiff.DeleteBackward]      |
 * | non     | non     | [ImeTextDiff.Replace]             |
 *
 * # 빠른 종결
 * - `oldText == newText` 인 경우 prefix 산출 전에 즉시 [ImeTextDiff.NoChange] 반환.
 *
 * # 한글 IME edge case
 * - empty → "ㄱ" — InsertText("ㄱ") (Compose framework 의 onValueChange 시점이 commit /
 *   interim 정합).
 * - "ㄱ" → "가" — Replace(removedCount = 1, insertedText = "가") (composing interim — 동일
 *   visual position 의 char 가 자모 → 음절 변환).
 * - "가" → "" — DeleteBackward(1) (Backspace 의 단일 char 삭제).
 *
 * @param oldText 변경 전 텍스트.
 * @param newText 변경 후 텍스트.
 * @return [ImeTextDiff] 산출 결과.
 */
fun computeImeTextDiff(oldText: String, newText: String): ImeTextDiff {
    if (oldText == newText) return ImeTextDiff.NoChange

    val prefixLen = oldText.commonPrefixWith(newText).length
    val oldRemainder = oldText.substring(prefixLen)
    val newRemainder = newText.substring(prefixLen)
    val suffixLen = oldRemainder.commonSuffixWith(newRemainder).length

    val oldDiff = oldRemainder.dropLast(suffixLen)
    val newDiff = newRemainder.dropLast(suffixLen)

    return when {
        oldDiff.isEmpty() && newDiff.isEmpty() -> ImeTextDiff.NoChange
        oldDiff.isEmpty() && newDiff.isNotEmpty() -> ImeTextDiff.InsertText(newDiff)
        oldDiff.isNotEmpty() && newDiff.isEmpty() -> ImeTextDiff.DeleteBackward(oldDiff.length)
        else -> ImeTextDiff.Replace(removedCount = oldDiff.length, insertedText = newDiff)
    }
}

/**
 * [ImeTextDiff] → [EditorCommand] 리스트 매핑 — DOCUNOTE-158 Iteration 6 Stage 2.
 *
 * # 매핑 표
 * | ImeTextDiff                       | EditorCommand 리스트                                              |
 * | :-------------------------------- | :--------------------------------------------------------------- |
 * | [ImeTextDiff.InsertText]          | `[InsertText(text)]`                                              |
 * | [ImeTextDiff.DeleteBackward]      | `[DeleteBackward, DeleteBackward, ... ] × count`                  |
 * | [ImeTextDiff.DeleteForward]       | `[DeleteForward, DeleteForward, ... ] × count`                    |
 * | [ImeTextDiff.Replace]             | `[DeleteBackward × removedCount, InsertText(insertedText)]`       |
 * | [ImeTextDiff.NoChange]            | `[]` (empty list — dispatch 0 정합)                              |
 *
 * # count > 1 의 DeleteBackward batch (R3 — Stage 2 Spec)
 * 단순 List(count) { DeleteBackward } repeat 은 비효율 — Stage 2 영역에서는 단순 path (KISS),
 * 후속 Iteration 에서 batch 정밀도 (`DeleteBackward(count)` parameterized 또는 `DeleteRange`
 * sealed 자식) 영역. 본 Stage 2 의 단순 path 는 다음을 정합:
 * - count 가 매우 크지 않은 경우 (일반 IME backspace 는 1, 한글 음절 분해는 1~3) — UI
 *   체감 성능에 영향 0.
 * - EditorCommand.DeleteBackward 는 data object — 매 dispatch 마다 새 인스턴스 생성 비용 0.
 *
 * # NoChange 처리 (R4)
 * `ImeTextDiff.NoChange.toEditorCommands() == emptyList()` — dispatch 0 정합. 호출 측에서
 * `forEach` 호출 시 자연스럽게 no-op.
 *
 * @return 본 [ImeTextDiff] 가 매핑된 [EditorCommand] 리스트 (순서 보존 — DeleteBackward 이후
 *   InsertText 의 Replace path 정합).
 */
fun ImeTextDiff.toEditorCommands(): List<EditorCommand> = when (this) {
    is ImeTextDiff.InsertText -> listOf(EditorCommand.InsertText(text))
    is ImeTextDiff.DeleteBackward -> List(count) { EditorCommand.DeleteBackward }
    is ImeTextDiff.DeleteForward -> List(count) { EditorCommand.DeleteForward }
    is ImeTextDiff.Replace -> buildList {
        repeat(removedCount) { add(EditorCommand.DeleteBackward) }
        if (insertedText.isNotEmpty()) {
            add(EditorCommand.InsertText(insertedText))
        }
    }
    ImeTextDiff.NoChange -> emptyList()
}
