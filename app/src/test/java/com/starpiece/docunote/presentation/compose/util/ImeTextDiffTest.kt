package com.starpiece.docunote.presentation.compose.util

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.editor.EditorCommand
import org.junit.Test

/**
 * [computeImeTextDiff] / [ImeTextDiff.toEditorCommands] 단위 테스트.
 *
 * # 검증 영역
 * 1. suffix-stripping diff 알고리즘의 4 분기 (NoChange / InsertText / DeleteBackward / Replace).
 * 2. ImeTextDiff → EditorCommand 매핑 (sealed 자식별).
 * 3. 한글 IME edge case — empty → "ㄱ" / "ㄱ" → "가" / "가" → "" 등.
 * 4. invariant — I-DIFF1 (항등) / I-DIFF3 (sealed 자식별 산출 명령).
 */
class ImeTextDiffTest {

    // ================================================================================
    // computeImeTextDiff — 4 분기
    // ================================================================================

    @Test
    fun `oldText 와 newText 가 동일하면 NoChange 반환`() {
        assertThat(computeImeTextDiff("", "")).isEqualTo(ImeTextDiff.NoChange)
        assertThat(computeImeTextDiff("abc", "abc")).isEqualTo(ImeTextDiff.NoChange)
        assertThat(computeImeTextDiff("한글", "한글")).isEqualTo(ImeTextDiff.NoChange)
    }

    @Test
    fun `empty 에서 'a' 추가는 InsertText('a')`() {
        val diff = computeImeTextDiff("", "a")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("a"))
    }

    @Test
    fun `'abc' 끝에 'd' 추가는 InsertText('d')`() {
        val diff = computeImeTextDiff("abc", "abcd")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("d"))
    }

    @Test
    fun `'abc' 의 중간에 'X' 삽입은 InsertText('X')`() {
        val diff = computeImeTextDiff("abc", "aXbc")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("X"))
    }

    @Test
    fun `'abc' 의 앞에 'Z' 삽입은 InsertText('Z')`() {
        val diff = computeImeTextDiff("abc", "Zabc")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("Z"))
    }

    @Test
    fun `'abcd' 끝의 'd' 삭제는 DeleteBackward(1)`() {
        val diff = computeImeTextDiff("abcd", "abc")
        assertThat(diff).isEqualTo(ImeTextDiff.DeleteBackward(1))
    }

    @Test
    fun `'abc' 전체 삭제는 DeleteBackward(3)`() {
        val diff = computeImeTextDiff("abc", "")
        assertThat(diff).isEqualTo(ImeTextDiff.DeleteBackward(3))
    }

    @Test
    fun `'abc' 의 중간 'b' 삭제는 DeleteBackward(1)`() {
        val diff = computeImeTextDiff("abc", "ac")
        assertThat(diff).isEqualTo(ImeTextDiff.DeleteBackward(1))
    }

    @Test
    fun `'abc' 의 'b' 를 'X' 로 치환은 Replace(1, 'X')`() {
        val diff = computeImeTextDiff("abc", "aXc")
        assertThat(diff).isEqualTo(ImeTextDiff.Replace(removedCount = 1, insertedText = "X"))
    }

    @Test
    fun `'abc' 의 'bc' 를 'XYZ' 로 치환은 Replace(2, 'XYZ')`() {
        val diff = computeImeTextDiff("abc", "aXYZ")
        assertThat(diff).isEqualTo(ImeTextDiff.Replace(removedCount = 2, insertedText = "XYZ"))
    }

    // ================================================================================
    // 한글 IME edge case
    // ================================================================================

    @Test
    fun `empty 에서 'ㄱ' (자모 단독) 추가는 InsertText('ㄱ')`() {
        val diff = computeImeTextDiff("", "ㄱ")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("ㄱ"))
    }

    @Test
    fun `'ㄱ' 에서 '가' (자모를 음절로) 변환은 Replace(1, '가')`() {
        // 한글 IME composing interim — 자모 → 음절 결합 시점
        val diff = computeImeTextDiff("ㄱ", "가")
        assertThat(diff).isEqualTo(ImeTextDiff.Replace(removedCount = 1, insertedText = "가"))
    }

    @Test
    fun `'가' 에서 '간' (받침 추가) 변환은 Replace(1, '간')`() {
        // 한글 IME composing interim — 음절에 종성 추가
        val diff = computeImeTextDiff("가", "간")
        assertThat(diff).isEqualTo(ImeTextDiff.Replace(removedCount = 1, insertedText = "간"))
    }

    @Test
    fun `'안녕' 에서 '안녕하' 추가는 InsertText('하')`() {
        val diff = computeImeTextDiff("안녕", "안녕하")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("하"))
    }

    @Test
    fun `'안녕하세요' 에서 '안녕' (3 char 삭제) 은 DeleteBackward(3)`() {
        val diff = computeImeTextDiff("안녕하세요", "안녕")
        assertThat(diff).isEqualTo(ImeTextDiff.DeleteBackward(3))
    }

    // ================================================================================
    // ImeTextDiff.toEditorCommands — 매핑 검증
    // ================================================================================

    @Test
    fun `NoChange 의 toEditorCommands 는 empty list`() {
        val commands = ImeTextDiff.NoChange.toEditorCommands()
        assertThat(commands).isEmpty()
    }

    @Test
    fun `InsertText 의 toEditorCommands 는 EditorCommand_InsertText 1 개`() {
        val commands = ImeTextDiff.InsertText("hello").toEditorCommands()
        assertThat(commands).containsExactly(EditorCommand.InsertText("hello"))
    }

    @Test
    fun `DeleteBackward(3) 의 toEditorCommands 는 DeleteBackward 3 개`() {
        val commands = ImeTextDiff.DeleteBackward(3).toEditorCommands()
        assertThat(commands).hasSize(3)
        assertThat(commands).containsExactly(
            EditorCommand.DeleteBackward,
            EditorCommand.DeleteBackward,
            EditorCommand.DeleteBackward
        )
    }

    @Test
    fun `DeleteBackward(0) 의 toEditorCommands 는 empty list`() {
        val commands = ImeTextDiff.DeleteBackward(0).toEditorCommands()
        assertThat(commands).isEmpty()
    }

    @Test
    fun `DeleteForward(2) 의 toEditorCommands 는 DeleteForward 2 개`() {
        val commands = ImeTextDiff.DeleteForward(2).toEditorCommands()
        assertThat(commands).containsExactly(
            EditorCommand.DeleteForward,
            EditorCommand.DeleteForward
        )
    }

    @Test
    fun `Replace(2, 'X') 의 toEditorCommands 는 커서 앞 대체 명령 1 개`() {
        val commands = ImeTextDiff.Replace(removedCount = 2, insertedText = "X").toEditorCommands()
        assertThat(commands).containsExactly(
            EditorCommand.ReplaceTextBeforeCursor(removedCount = 2, text = "X", overrideFormat = null)
        )
    }

    @Test
    fun `Replace 의 insertedText 가 empty 이면 DeleteBackward 만 산출`() {
        // 본 케이스는 computeImeTextDiff 자체에서는 발생 0 (insertedText empty 이면 DeleteBackward
        // 분기로 매핑) — 안전망 검증 (직접 sealed 자식 생성 시).
        val commands = ImeTextDiff.Replace(removedCount = 2, insertedText = "").toEditorCommands()
        assertThat(commands).containsExactly(
            EditorCommand.DeleteBackward,
            EditorCommand.DeleteBackward
        )
    }

    // ================================================================================
    // 통합 — computeImeTextDiff + toEditorCommands 결합 검증
    // ================================================================================

    @Test
    fun `통합 - empty 에서 'a' 추가는 InsertText('a') dispatch`() {
        val commands = computeImeTextDiff("", "a").toEditorCommands()
        assertThat(commands).containsExactly(EditorCommand.InsertText("a"))
    }

    @Test
    fun `통합 - 'abc' 에서 ''로 전체 삭제는 DeleteBackward 3 개 dispatch`() {
        val commands = computeImeTextDiff("abc", "").toEditorCommands()
        assertThat(commands).hasSize(3)
        commands.forEach { cmd ->
            assertThat(cmd).isEqualTo(EditorCommand.DeleteBackward)
        }
    }

    @Test
    fun `통합 - 'abc' 에서 'aXc' 치환은 커서 앞 대체 명령 1 개 dispatch`() {
        val commands = computeImeTextDiff("abc", "aXc").toEditorCommands()
        assertThat(commands).containsExactly(
            EditorCommand.ReplaceTextBeforeCursor(removedCount = 1, text = "X", overrideFormat = null)
        )
    }

    @Test
    fun `통합 - 동일 텍스트는 dispatch 0`() {
        val commands = computeImeTextDiff("hello", "hello").toEditorCommands()
        assertThat(commands).isEmpty()
    }

    // ================================================================================
    // invariant — I-DIFF1 (항등) / I-DIFF3 (sealed 자식별 산출 명령)
    // ================================================================================

    @Test
    fun `I-DIFF1 - 다양한 입력에서 항등 변환 시 NoChange`() {
        val inputs = listOf("", "a", "abc", "한글", "Hello, World!", "1234567890", "  ")
        inputs.forEach { input ->
            assertThat(computeImeTextDiff(input, input)).isEqualTo(ImeTextDiff.NoChange)
        }
    }

    @Test
    fun `I-DIFF3 - ImeTextDiff sealed 자식별 산출 명령`() {
        val cases: List<Pair<ImeTextDiff, List<EditorCommand>>> = listOf(
            ImeTextDiff.NoChange to emptyList(),
            ImeTextDiff.InsertText("x") to listOf(EditorCommand.InsertText("x")),
            ImeTextDiff.DeleteBackward(1) to listOf(EditorCommand.DeleteBackward),
            ImeTextDiff.DeleteForward(1) to listOf(EditorCommand.DeleteForward),
            ImeTextDiff.Replace(1, "y") to
                listOf(EditorCommand.ReplaceTextBeforeCursor(removedCount = 1, text = "y", overrideFormat = null)),
            ImeTextDiff.Replace(2, "") to listOf(EditorCommand.DeleteBackward, EditorCommand.DeleteBackward),
        )
        cases.forEach { (diff, expected) ->
            assertThat(diff.toEditorCommands()).containsExactlyElementsIn(expected).inOrder()
        }
    }

    // ================================================================================
    // DT-1~3 — 개행 삽입 diff (P3: 개행 정규화는 도메인 소유, 본 helper 는 InsertText("\n")
    // 을 그대로 산출할 뿐 EditorCommand.InsertParagraphBreak 로 분해하지 않는다)
    // ================================================================================

    @Test
    fun `DT-1 - empty 에서 개행 추가는 InsertText 개행`() {
        val diff = computeImeTextDiff("", "\n")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("\n"))

        val commands = diff.toEditorCommands()
        assertThat(commands).containsExactly(EditorCommand.InsertText("\n"))
        assertThat(commands).doesNotContain(EditorCommand.InsertParagraphBreak)
    }

    @Test
    fun `DT-2 - 안녕 끝에 개행 추가는 InsertText 개행`() {
        val diff = computeImeTextDiff("안녕", "안녕\n")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("\n"))

        val commands = diff.toEditorCommands()
        assertThat(commands).containsExactly(EditorCommand.InsertText("\n"))
        assertThat(commands).doesNotContain(EditorCommand.InsertParagraphBreak)
    }

    @Test
    fun `DT-3 - 기존 개행을 포함한 버퍼에 문자 삽입은 개행 재구성 없이 InsertText 만`() {
        // oldText 자체가 이미 개행을 포함한다 (혼합 케이스) — 삽입 지점은 그 개행 뒤.
        val diff = computeImeTextDiff("a\nb", "a\nXb")
        assertThat(diff).isEqualTo(ImeTextDiff.InsertText("X"))

        val commands = diff.toEditorCommands()
        assertThat(commands).containsExactly(EditorCommand.InsertText("X"))
        assertThat(commands).doesNotContain(EditorCommand.InsertParagraphBreak)
    }
}
