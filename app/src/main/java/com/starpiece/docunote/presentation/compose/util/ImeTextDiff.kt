package com.starpiece.docunote.presentation.compose.util

import com.starpiece.docunote.domain.editor.EditorCommand

/**
 * BasicTextField onValueChange 의 oldText / newText 비교 → [EditorCommand] 산출.
 *
 * # 정책
 * - suffix-stripping diff 알고리즘으로 변경 영역을 산출한다.
 * - 한글 IME composing 을 자동 흡수한다 (Compose framework 의 onValueChange 가
 *   composing/commit 시점마다 newValue.text 를 dispatch — 본 helper 는 text 단순 diff 만 수행).
 * - 별도 helper 파일 `ImeTextDiff.kt` 로 분리 (Composable 안 inline 대신 단일 책임 helper) +
 *   단위 테스트 분리.
 *
 * # suffix-stripping diff 알고리즘
 * 1. oldText / newText 의 공통 prefix 길이 산출.
 * 2. prefix 영역을 제외한 remainder 의 공통 suffix 길이 산출.
 * 3. 남은 영역의 길이 비교:
 *    - newText 영역 > 0 + oldText 영역 = 0 → [InsertText].
 *    - oldText 영역 > 0 + newText 영역 = 0 → [DeleteBackward] (count = oldDiff.length).
 *    - oldText 영역 > 0 + newText 영역 > 0 → [Replace] — 커서 앞 대체 명령 하나로 매핑.
 *    - 둘 다 0 → [NoChange] (oldText == newText 의 빠른 종결).
 *
 * # 한글 IME composing 처리
 * - Compose framework 의 BasicTextField 는 IME composing 도중 매 onValueChange 에서
 *   `newValue.composition` 이 non-null 인 상태로 newValue.text 를 dispatch.
 * - 본 helper 는 newValue.text 단순 diff 만 수행 — composing interim 도 [InsertText] /
 *   [DeleteBackward] / [Replace] 로 매핑된다. 조합 갱신(자모 → 음절, 예: "ㄱ" → "가")은 [Replace] 이고,
 *   대체된 글자의 서식을 잇는 커서 앞 대체 명령([EditorCommand.ReplaceTextBeforeCursor]) 하나가 된다.
 * - 한글 IME 의 commit 시점은 composition end + onValueChange final — 본 helper 의 매핑은
 *   동일 path (text 변경 자체가 매번 dispatch).
 *
 * # invariant
 * - I-DIFF1: `computeImeTextDiff(s, s) == NoChange` — 항등 변환 시 NoChange.
 * - I-DIFF3: `computeImeTextDiff(old, new).toEditorCommands()` 는 0 ~ N 개의 [EditorCommand] 를
 *   산출한다 — 삽입은 [EditorCommand.InsertText] 1개, 삭제는 단일 char 삭제 × count, 대체는
 *   [EditorCommand.ReplaceTextBeforeCursor] 1개(삽입 문자열이 비어 있는 안전망 갈래만
 *   [EditorCommand.DeleteBackward] × removedCount).
 *
 * # 위치 정보의 소유
 * - 변경 영역의 위치 정보(공통 prefix/suffix 길이)의 소유자는 [computeImeEditSpan] 이고,
 *   [computeImeTextDiff] 는 그 결과를 [ImeEditSpan.toImeTextDiff] 로 사상(mapping)한 얇은
 *   파생일 뿐이다 — suffix-stripping 알고리즘 자체는 [computeImeEditSpan] 한 곳에만 있다.
 *
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor spec §2.3.2</a>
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
     * cursor 위치 정합 추적은 미수행 — 단순히 DeleteBackward [count] 회 매핑한다.
     * 정밀 cursor 정합 (DeleteBackward vs DeleteForward) 은 현재 미지원이며, 단순 path 만
     * 제공한다 (KISS).
     *
     * @property count 삭제된 char 수 (oldDiff.length).
     */
    data class DeleteBackward(val count: Int) : ImeTextDiff

    /**
     * Delete (forward) — oldText 가 newText 의 supersequence 이며, 삭제된 영역이 cursor 직후인
     * 케이스.
     *
     * 단순 path — [computeImeTextDiff] 는 cursor 위치 정합을 추적하지 않으므로 [DeleteBackward]
     * 만 산출한다. [DeleteForward] 정밀 매핑은 현재 미산출이나 sealed 자식으로서 확장성을
     * 위해 보존한다.
     *
     * @property count 삭제된 char 수.
     */
    data class DeleteForward(val count: Int) : ImeTextDiff

    /**
     * 텍스트 치환 — oldDiff / newDiff 가 모두 비어 있지 않은 케이스 (e.g. "abc" → "axc").
     *
     * [toEditorCommands] 가 커서 앞 대체 명령([EditorCommand.ReplaceTextBeforeCursor]) 하나로 매핑한다 —
     * 지우기와 넣기를 한 명령으로 보내야 대체된 글자의 서식이 새 글자로 이어지고, 대기 서식이 삭제
     * 해제 규칙에 걸리지 않는다.
     *
     * @property removedCount 삭제될 char 수 (oldDiff.length).
     * @property insertedText 삽입될 문자열 (newDiff).
     */
    data class Replace(val removedCount: Int, val insertedText: String) : ImeTextDiff

    /** oldText == newText 의 빠른 종결. */
    data object NoChange : ImeTextDiff
}

/**
 * suffix-stripping diff 알고리즘의 산출물 — [oldText] 와 [newText] 사이 공통 prefix/suffix
 * 길이와 그 사이 변경 영역(제거된 문자열 · 삽입된 문자열)을 위치 정보째 보존한다.
 *
 * [computeImeTextDiff] 는 [prefixLength]/[suffixLength] 를 계산한 뒤 길이만 남기고 폐기하지만,
 * [ImeBufferGuards] 의 매핑 건전성 판정은 그 위치 정보 자체(접미가 0 인가 — 버퍼 끝 편집인가)를
 * 요구하므로 [ImeEditSpan] 이 그것을 보존한 채 반환한다.
 *
 * @property prefixLength [oldText] 와 [newText] 의 공통 prefix 길이.
 * @property removedText prefix/suffix 를 제외하고 남은 [oldText] 쪽 영역 (oldDiff) — 제거된
 *   문자열.
 * @property insertedText prefix/suffix 를 제외하고 남은 [newText] 쪽 영역 (newDiff) — 삽입된
 *   문자열.
 * @property suffixLength [oldText] 와 [newText] 의 (prefix 를 제외한 remainder 사이) 공통
 *   suffix 길이. 0 이 아니면 변경이 버퍼 끝이 아닌 중간에서 일어났다는 뜻이다.
 */
data class ImeEditSpan(
    val prefixLength: Int,
    val removedText: String,
    val insertedText: String,
    val suffixLength: Int,
)

/**
 * suffix-stripping diff 알고리즘 — [oldText] 와 [newText] 의 공통 prefix / suffix 를 제거한
 * 후 남은 영역을 위치 정보째 [ImeEditSpan] 으로 산출한다.
 *
 * suffix-stripping 알고리즘 자체의 유일한 소유자다 — [computeImeTextDiff] 는 이 함수의 결과를
 * [ImeEditSpan.toImeTextDiff] 로 사상한 파생일 뿐이며 알고리즘을 재구현하지 않는다.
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
 * # 빠른 종결
 * - `oldText == newText` 인 경우 prefix/suffix 산출 전에 즉시
 *   `ImeEditSpan(prefixLength = oldText.length, removedText = "", insertedText = "",
 *   suffixLength = 0)` 를 반환한다.
 *
 * @param oldText 변경 전 텍스트.
 * @param newText 변경 후 텍스트.
 * @return [ImeEditSpan] 산출 결과.
 */
fun computeImeEditSpan(oldText: String, newText: String): ImeEditSpan {
    if (oldText == newText) {
        return ImeEditSpan(
            prefixLength = oldText.length,
            removedText = "",
            insertedText = "",
            suffixLength = 0,
        )
    }

    val prefixLen = oldText.commonPrefixWith(newText).length
    val oldRemainder = oldText.substring(prefixLen)
    val newRemainder = newText.substring(prefixLen)
    val suffixLen = oldRemainder.commonSuffixWith(newRemainder).length

    val oldDiff = oldRemainder.dropLast(suffixLen)
    val newDiff = newRemainder.dropLast(suffixLen)

    return ImeEditSpan(
        prefixLength = prefixLen,
        removedText = oldDiff,
        insertedText = newDiff,
        suffixLength = suffixLen,
    )
}

/**
 * [ImeEditSpan] → [ImeTextDiff] 사상.
 *
 * # 매핑
 * | removedText | insertedText | 결과                              |
 * | :----------: | :----------: | :-------------------------------- |
 * | empty        | empty        | [ImeTextDiff.NoChange]            |
 * | empty        | non          | [ImeTextDiff.InsertText]          |
 * | non          | empty        | [ImeTextDiff.DeleteBackward]      |
 * | non          | non          | [ImeTextDiff.Replace]             |
 *
 * [prefixLength]/[suffixLength] 위치 정보는 이 사상에서 폐기된다 — [ImeTextDiff] 는 위치를
 * 표현하지 않는다.
 *
 * @return [ImeTextDiff] 산출 결과.
 */
fun ImeEditSpan.toImeTextDiff(): ImeTextDiff = when {
    removedText.isEmpty() && insertedText.isEmpty() -> ImeTextDiff.NoChange
    removedText.isEmpty() && insertedText.isNotEmpty() -> ImeTextDiff.InsertText(insertedText)
    removedText.isNotEmpty() && insertedText.isEmpty() -> ImeTextDiff.DeleteBackward(removedText.length)
    else -> ImeTextDiff.Replace(removedCount = removedText.length, insertedText = insertedText)
}

/**
 * suffix-stripping diff 알고리즘 — [oldText] 와 [newText] 의 공통 prefix / suffix 를 제거한
 * 후 남은 영역으로 [ImeTextDiff] 산출.
 *
 * 알고리즘은 [computeImeEditSpan] 이 소유한다 — 본 함수는 그 결과를
 * [ImeEditSpan.toImeTextDiff] 로 사상하는 얇은 파생이다 (시그니처·계약은 무변경).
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
fun computeImeTextDiff(oldText: String, newText: String): ImeTextDiff =
    computeImeEditSpan(oldText, newText).toImeTextDiff()

/**
 * [ImeTextDiff] → [EditorCommand] 리스트 매핑.
 *
 * # 매핑 표
 * | ImeTextDiff                       | EditorCommand 리스트                                              |
 * | :-------------------------------- | :--------------------------------------------------------------- |
 * | [ImeTextDiff.InsertText]          | `[InsertText(text)]`                                              |
 * | [ImeTextDiff.DeleteBackward]      | `[DeleteBackward, DeleteBackward, ... ] × count`                  |
 * | [ImeTextDiff.DeleteForward]       | `[DeleteForward, DeleteForward, ... ] × count`                    |
 * | [ImeTextDiff.Replace]             | `[ReplaceTextBeforeCursor(removedCount, insertedText, null)]`     |
 * | [ImeTextDiff.Replace] (삽입 빈 문자열 — 안전망) | `[DeleteBackward × removedCount]`                 |
 * | [ImeTextDiff.NoChange]            | `[]` (empty list — dispatch 0 정합)                              |
 *
 * # count > 1 의 DeleteBackward batch
 * 단순 List(count) { DeleteBackward } repeat 은 비효율이나 현재는 단순 path 를 사용한다 (KISS).
 * batch 정밀도 (`DeleteBackward(count)` parameterized 또는 `DeleteRange` sealed 자식) 는 현재
 * 미지원이다. 단순 path 의 근거:
 * - count 가 매우 크지 않은 경우 (일반 IME backspace 는 1, 한글 음절 분해는 1~3) — UI
 *   체감 성능에 영향 0.
 * - EditorCommand.DeleteBackward 는 data object — 매 dispatch 마다 새 인스턴스 생성 비용 0.
 *
 * # NoChange 처리
 * `ImeTextDiff.NoChange.toEditorCommands() == emptyList()` — dispatch 0 정합. 호출 측에서
 * `forEach` 호출 시 자연스럽게 no-op.
 *
 * @return 본 [ImeTextDiff] 가 매핑된 [EditorCommand] 리스트 (dispatch 순서 그대로).
 */
fun ImeTextDiff.toEditorCommands(): List<EditorCommand> = when (this) {
    is ImeTextDiff.InsertText -> listOf(EditorCommand.InsertText(text))
    is ImeTextDiff.DeleteBackward -> List(count) { EditorCommand.DeleteBackward }
    is ImeTextDiff.DeleteForward -> List(count) { EditorCommand.DeleteForward }
    is ImeTextDiff.Replace ->
        if (insertedText.isNotEmpty()) {
            listOf(EditorCommand.ReplaceTextBeforeCursor(removedCount, insertedText, overrideFormat = null))
        } else {
            List(removedCount) { EditorCommand.DeleteBackward }
        }
    ImeTextDiff.NoChange -> emptyList()
}
