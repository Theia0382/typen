package com.starpiece.docunote.presentation.util

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Test

/**
 * [normalizeClipboardLineBreaks] 단위 테스트(T13) + 잘라내기 → 붙여넣기 왕복의 원문 복원(T13b).
 *
 * # T13 — 순수 개행 정규화
 *
 * | ID | 입력 | 기대 출력 |
 * |---|---|---|
 * | CN-1 | `"a\r\nb"` | `"a\nb"` |
 * | CN-2 | `"a\rb"` | `"a\nb"` |
 * | CN-3 | `"a\nb"` | `"a\nb"`(무변화) |
 * | CN-4 | `"a\r\n\r\nb"` | `"a\n\nb"`(연속 CRLF 이중 치환 없음 — `\r\n` 을 `\r` 보다 먼저 치환) |
 * | CN-5 | `""` | `""` |
 *
 * # T13b — 왕복 원문 복원
 *
 * [SelectionText.extract]([EditorEngineImpl.extractSelectedText] 위임)로 추출한 텍스트를
 * [normalizeClipboardLineBreaks] 로 정규화한 뒤 같은 위치에 [EditorCommand.DeleteSelection] →
 * [EditorCommand.InsertText] 로 되붙이면, `extractSelectedText`(문단 `\n` join)와
 * `TextEditing.insertTextWithLineBreaks`(`split('\n')`)가 순수 대칭이라 결과 plainText 가 원문과
 * 리터럴 동일해야 한다.
 *
 * 이 왕복 경로에서 [normalizeClipboardLineBreaks] 는 항등 연산이다 — `extractSelectedText` 는
 * 문단을 `\n` 으로만 join 하므로 CR 이 산출될 수 없다. 정규화 함수 자체의 실질 거동(CRLF/CR
 * 치환)은 CN-1~CN-5 가 소유하며, 이 테스트는 왕복 대칭성만 측정한다.
 */
class ClipboardTextNormalizerTest {

    // =================================================================================
    // T13 — normalizeClipboardLineBreaks
    // =================================================================================

    @Test
    fun `CN-1 crlf is normalized to lf`() {
        assertThat(normalizeClipboardLineBreaks("a\r\nb")).isEqualTo("a\nb")
    }

    @Test
    fun `CN-2 lone cr is normalized to lf`() {
        assertThat(normalizeClipboardLineBreaks("a\rb")).isEqualTo("a\nb")
    }

    @Test
    fun `CN-3 lf only text is unchanged`() {
        assertThat(normalizeClipboardLineBreaks("a\nb")).isEqualTo("a\nb")
    }

    @Test
    fun `CN-4 consecutive crlf is not double-substituted into extra blank lines`() {
        assertThat(normalizeClipboardLineBreaks("a\r\n\r\nb")).isEqualTo("a\n\nb")
    }

    @Test
    fun `CN-5 empty text is unchanged`() {
        assertThat(normalizeClipboardLineBreaks("")).isEqualTo("")
    }

    // =================================================================================
    // T13b — 잘라내기 → 붙여넣기 왕복의 원문 복원
    // =================================================================================

    @Test
    fun `T13b cut then paste round trip restores the original multi-paragraph text`() {
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World", "Foo"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 0),
            focus = EditorEngineFixtures.cursorAt(builder, 2, 3)
        )

        val extracted = engine.extractSelectedText(builder.document, selection)
        val clipboardText = normalizeClipboardLineBreaks(extracted)
        val deleted = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteSelection)
        val restored = engine.execute(
            deleted.document,
            deleted.cursor,
            deleted.selection,
            EditorCommand.InsertText(clipboardText)
        )

        assertThat(restored.outcome).isEqualTo(ExecutionOutcome.Success)
        val paragraphs = restored.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertThat(paragraphs.map { it.plainText() }).containsExactly("Hello", "World", "Foo").inOrder()
    }
}
