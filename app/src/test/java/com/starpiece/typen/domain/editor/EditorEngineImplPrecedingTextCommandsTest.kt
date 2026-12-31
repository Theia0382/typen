package com.starpiece.typen.domain.editor

import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 커서 앞 N자 명령 두 개 — [EditorCommand.ReplaceTextBeforeCursor] · [EditorCommand.ApplyTextFormatToPrecedingText]
 * — 와 범위 산출 [precedingTextSelection] 의 엔진 단위 테스트.
 *
 * 실 [EditorEngineImpl] + [StubLayoutEngine](reflow 가 입력 문서를 그대로 돌려줌)으로 돌리고, 오라클은
 * 결과 문단의 Run 목록 (text, format) 리터럴이다. 서식 리터럴은 테스트가 독립적으로 정한 값이며
 * 대상 코드의 서식 산식을 다시 계산하지 않는다.
 */
class EditorEngineImplPrecedingTextCommandsTest {

    private var now = 1_000L

    private fun engine(bufferWindowMs: Long = 0L) = EditorEngineImpl(
        layoutEngine = StubLayoutEngine(),
        undoStack = DefaultUndoStack(bufferWindowMs = bufferWindowMs, timeProvider = { now }),
        pageTranslation = DefaultElementPageTranslation()
    )

    private fun runsOf(document: Document): List<Pair<String, TextFormat>> =
        (document.pages.first() as PermanentPage).flow.paragraphs.first().runs.map { it.text to it.format }

    private fun rawRunsOf(document: Document): List<Run> =
        (document.pages.first() as PermanentPage).flow.paragraphs.first().runs

    private fun collapsedAt(paragraphId: ParagraphId, offset: Int): Pair<Cursor, Selection> {
        val cursor = Cursor(paragraphId, offset)
        return cursor to Selection.collapsed(cursor)
    }

    // ================================================================================
    // ReplaceTextBeforeCursor
    // ================================================================================

    /** E1 — 대체 서식은 대체 범위의 첫 글자 서식이다(마지막 글자 서식이 아니다). */
    @Test
    fun `E1 대체 텍스트는 대체 범위 첫 글자 서식을 잇는다`() {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("a" to BOLD, "b" to PLAIN))
        val (cursor, selection) = collapsedAt(built.paragraphIds.first(), 2)

        val result = engine().execute(
            built.document, cursor, selection,
            EditorCommand.ReplaceTextBeforeCursor(removedCount = 2, text = "xy", overrideFormat = null)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(listOf("xy" to BOLD), runsOf(result.document))
        assertEquals(2, result.cursor.charOffset)
        assertTrue(result.selection.isCollapsed)
    }

    /** E2 — overrideFormat 이 있으면 그 서식으로 넣는다. */
    @Test
    fun `E2 overrideFormat 이 있으면 그 서식으로 대체한다`() {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("a" to BOLD, "b" to PLAIN))
        val (cursor, selection) = collapsedAt(built.paragraphIds.first(), 2)

        val result = engine().execute(
            built.document, cursor, selection,
            EditorCommand.ReplaceTextBeforeCursor(removedCount = 1, text = "z", overrideFormat = ITALIC)
        )

        assertEquals(listOf("a" to BOLD, "z" to ITALIC), runsOf(result.document))
        assertEquals(2, result.cursor.charOffset)
    }

    /** E3 — 사전조건 네 갈래를 어기면 모델을 바꾸지 않는 NoOp 이다. */
    @Test
    fun `E3 사전조건 위반은 NoOp 이고 문서는 그대로다`() {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("ab" to PLAIN))
        val paragraphId = built.paragraphIds.first()
        val (cursor, collapsed) = collapsedAt(paragraphId, 2)
        val ranged = Selection(anchor = Cursor(paragraphId, 0), focus = cursor)

        val cases = listOf(
            "removedCount > charOffset" to Pair(collapsed, EditorCommand.ReplaceTextBeforeCursor(3, "x", null)),
            "removedCount = 0" to Pair(collapsed, EditorCommand.ReplaceTextBeforeCursor(0, "x", null)),
            "text 빈 문자열" to Pair(collapsed, EditorCommand.ReplaceTextBeforeCursor(1, "", null)),
            "선택 비-collapsed" to Pair(ranged, EditorCommand.ReplaceTextBeforeCursor(1, "x", null)),
        )
        for ((label, case) in cases) {
            val (selection, command) = case
            val result = engine().execute(built.document, cursor, selection, command)
            assertTrue("$label — outcome 이 NoOp 이어야 한다: ${result.outcome}", result.outcome is ExecutionOutcome.NoOp)
            assertSame("$label — 문서 인스턴스가 그대로여야 한다", built.document, result.document)
            assertEquals("$label — 커서가 그대로여야 한다", cursor, result.cursor)
            assertEquals("$label — 선택이 그대로여야 한다", selection, result.selection)
        }
    }

    /** E4 — 문단 유일 글자 전체 대체도 그 글자 서식을 잇고 빈 Run(carrier)을 남기지 않는다. */
    @Test
    fun `E4 문단 유일 글자 대체는 서식을 잇고 빈 Run 을 남기지 않는다`() {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("ㄱ" to BOLD))
        val (cursor, selection) = collapsedAt(built.paragraphIds.first(), 1)

        val result = engine().execute(
            built.document, cursor, selection,
            EditorCommand.ReplaceTextBeforeCursor(removedCount = 1, text = "가", overrideFormat = null)
        )

        assertEquals(listOf("가" to BOLD), runsOf(result.document))
        assertTrue("빈 Run 이 남으면 안 된다", rawRunsOf(result.document).none { it.text.isEmpty() })
    }

    /**
     * E5 — 선택 위 첫 글자 입력(선택 대체 entry) 뒤 대체 명령은 묶음 창 안이면 그 entry 에 흡수된다.
     *
     * 대체 명령의 연속 입력 묶음 대상 여부(명령 속성 `traits().bufferable`)를 판별한다 — 묶음 창이 0 이면 흡수가 일어나지
     * 않아 판별할 수 없으므로 창 800ms 에 시간을 주입한다. 대조 leg 는 둘째 명령을 창이 지난 뒤
     * 보내 Undo 1회가 선택 대체 직후 상태로 가는 것을 본다.
     */
    @Test
    fun `E5 선택 대체 뒤 대체 명령은 묶음 창 안에서 같은 되돌리기 단위에 흡수된다`() {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("abc" to PLAIN))
        val paragraphId = built.paragraphIds.first()

        fun runScenario(secondCommandDelayMs: Long): String {
            now = 1_000L
            val engine = engine(bufferWindowMs = 800L)
            val selectBc = Selection(anchor = Cursor(paragraphId, 1), focus = Cursor(paragraphId, 3))
            val first = engine.execute(built.document, Cursor(paragraphId, 3), selectBc, EditorCommand.InsertText("ㄱ"))
            assertEquals(listOf("aㄱ" to PLAIN), runsOf(first.document))

            now += secondCommandDelayMs
            val second = engine.execute(
                first.document, first.cursor, first.selection,
                EditorCommand.ReplaceTextBeforeCursor(removedCount = 1, text = "가", overrideFormat = null)
            )
            assertEquals(listOf("a가" to PLAIN), runsOf(second.document))

            val undone = engine.execute(second.document, second.cursor, second.selection, EditorCommand.Undo)
            return runsOf(undone.document).joinToString("") { it.first }
        }

        assertEquals("창 안: Undo 1회가 선택 대체 전 문서로 간다", "abc", runScenario(secondCommandDelayMs = 100L))
        assertEquals("창 밖(대조): Undo 1회가 선택 대체 직후 상태로 간다", "aㄱ", runScenario(secondCommandDelayMs = 5_000L))
    }

    // ================================================================================
    // ApplyTextFormatToPrecedingText
    // ================================================================================

    /** E6 — 커서 앞 N자에만 서식을 입히고, 텍스트 · 커서 · 선택은 그대로다. */
    @Test
    fun `E6 커서 앞 N자에 서식을 입히고 커서와 선택은 그대로다`() {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("abc" to PLAIN))
        val (cursor, selection) = collapsedAt(built.paragraphIds.first(), 3)

        val result = engine().execute(
            built.document, cursor, selection,
            EditorCommand.ApplyTextFormatToPrecedingText(length = 1, patch = TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(listOf("ab" to PLAIN, "c" to PLAIN_BOLD), runsOf(result.document))
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    /** E7 — 사전조건(범위가 비어 있지 않고 커서 문단 안 · 선택 collapsed)을 어기면 NoOp 이다. */
    @Test
    fun `E7 커서 앞 서식 적용의 사전조건 위반은 NoOp 이다`() {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("abc" to PLAIN))
        val paragraphId = built.paragraphIds.first()
        val (cursor, collapsed) = collapsedAt(paragraphId, 3)
        val ranged = Selection(anchor = Cursor(paragraphId, 0), focus = cursor)

        val cases = listOf(
            "length > charOffset" to Pair(collapsed, EditorCommand.ApplyTextFormatToPrecedingText(4, TextFormatPatch(bold = true))),
            "length = 0" to Pair(collapsed, EditorCommand.ApplyTextFormatToPrecedingText(0, TextFormatPatch(bold = true))),
            "선택 비-collapsed" to Pair(ranged, EditorCommand.ApplyTextFormatToPrecedingText(1, TextFormatPatch(bold = true))),
        )
        for ((label, case) in cases) {
            val (selection, command) = case
            val result = engine().execute(built.document, cursor, selection, command)
            assertTrue("$label — outcome 이 NoOp 이어야 한다: ${result.outcome}", result.outcome is ExecutionOutcome.NoOp)
            assertSame("$label — 문서 인스턴스가 그대로여야 한다", built.document, result.document)
        }
    }

    // ================================================================================
    // precedingTextSelection
    // ================================================================================

    /** E8 — 범위 산출 경계: 0 · charOffset · charOffset+1. */
    @Test
    fun `E8 precedingTextSelection 경계`() {
        val paragraphId = ParagraphId("p-e8")
        val cursor = Cursor(paragraphId, 3)

        assertNull("length 0 은 null", precedingTextSelection(cursor, 0))
        assertEquals(
            "length == charOffset 는 문단 선두부터 커서까지",
            Selection(anchor = Cursor(paragraphId, 0), focus = cursor),
            precedingTextSelection(cursor, 3)
        )
        assertNull("length > charOffset 는 null", precedingTextSelection(cursor, 4))
    }

    private companion object {
        private val PLAIN = TextFormat(fontSize = 60)
        private val PLAIN_BOLD = TextFormat(fontSize = 60, bold = true)
        private val BOLD = TextFormat(bold = true, fontSize = 96)
        private val ITALIC = TextFormat(italic = true, fontSize = 88, color = 0xFF224466.toInt())
    }
}
