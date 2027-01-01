package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.domain.editor.fixtures.DocumentBuilderResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — 여러 PermanentPage(흐름)에 걸친 selection 위 [EditorCommand.ApplyTextFormat] /
 * [EditorCommand.ApplyParagraphFormat] 본문 (참고: editor Spec §4.3).
 *
 * F3 시나리오(흐름 4개: A `["Hello","Alpha"]` · M `["Mid1","Mid2"]`(overlay 1 + PageSettings A5) ·
 * E `[]`(빈 흐름) · B `["World","Beta"]`)에 대해, selection 이 걸치는 구간마다
 * [com.starpiece.typen.document.model.Document.flowSegmentsBetween] 이 분해한 흐름별 구간에
 * 독립적으로 patch 가 적용되고, 영향받은 흐름 전체(A·M·B — E 는 문단 0 개라 구간 없음)가
 * 한 번의 reflow 로 갱신됨을 검증한다. 흐름끼리는 잇지 않는다(흐름 격리 — 범위 삭제와 같은
 * 원칙, ADR-0134 4항).
 */
class EditorEngineImplCrossFlowFormatTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())
    }

    private fun assertCrossFlowBold(result: EditorResult, builder: DocumentBuilderResult) {
        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val pageM = result.document.findOwningPermanentPage(builder.paragraphIds[2])!!.first
        val pageB = result.document.findOwningPermanentPage(builder.paragraphIds[4])!!.first

        val a0 = pageA.flow.paragraphs[0]
        assertEquals(2, a0.runs.size)
        assertEquals("He", a0.runs[0].text)
        assertFalse(a0.runs[0].format.bold)
        assertEquals("llo", a0.runs[1].text)
        assertTrue(a0.runs[1].format.bold)

        val a1 = pageA.flow.paragraphs[1]
        assertEquals(1, a1.runs.size)
        assertEquals("Alpha", a1.runs[0].text)
        assertTrue(a1.runs[0].format.bold)

        val mid1 = pageM.flow.paragraphs[0]
        assertEquals(1, mid1.runs.size)
        assertEquals("Mid1", mid1.runs[0].text)
        assertTrue(mid1.runs[0].format.bold)

        val mid2 = pageM.flow.paragraphs[1]
        assertEquals(1, mid2.runs.size)
        assertEquals("Mid2", mid2.runs[0].text)
        assertTrue(mid2.runs[0].format.bold)

        val b0 = pageB.flow.paragraphs[0]
        assertEquals(2, b0.runs.size)
        assertEquals("Wor", b0.runs[0].text)
        assertTrue(b0.runs[0].format.bold)
        assertEquals("ld", b0.runs[1].text)
        assertFalse(b0.runs[1].format.bold)

        val b1 = pageB.flow.paragraphs[1]
        assertEquals(1, b1.runs.size)
        assertEquals("Beta", b1.runs[0].text)
        assertFalse(b1.runs[0].format.bold)

        assertEquals(4, result.document.pages.size)
    }

    @Test
    fun `F-1 applyTextFormat across three flows should bold per-flow segments`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertCrossFlowBold(result, builder)
    }

    @Test
    fun `F-2 applyTextFormat across three flows backward should yield the same result as forward`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val focus = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertCrossFlowBold(result, builder)
    }

    @Test
    fun `F-3 applyTextFormat across three flows then undo should restore the original document instance`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val formatted = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )
        assertEquals(ExecutionOutcome.Success, formatted.outcome)
        assertTrue(engine.canUndo)

        val undone = engine.execute(formatted.document, formatted.cursor, formatted.selection, EditorCommand.Undo)

        assertEquals(ExecutionOutcome.Success, undone.outcome)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `F-4 applyParagraphFormat across three flows with cursor at focus should center every touched paragraph`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(alignment = TextAlignment.CENTER))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(focus, result.cursor)

        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val pageM = result.document.findOwningPermanentPage(builder.paragraphIds[2])!!.first
        val pageB = result.document.findOwningPermanentPage(builder.paragraphIds[4])!!.first

        assertEquals(TextAlignment.CENTER, pageA.flow.paragraphs[0].format.alignment) // A0
        assertEquals(TextAlignment.CENTER, pageA.flow.paragraphs[1].format.alignment) // A1
        assertEquals(TextAlignment.CENTER, pageM.flow.paragraphs[0].format.alignment) // Mid1
        assertEquals(TextAlignment.CENTER, pageM.flow.paragraphs[1].format.alignment) // Mid2
        assertEquals(TextAlignment.CENTER, pageB.flow.paragraphs[0].format.alignment) // B0
        assertEquals(TextAlignment.LEFT, pageB.flow.paragraphs[1].format.alignment) // B1 — 선택 밖, 불변
    }

    @Test
    fun `F-5 applyParagraphFormat across three flows backward with cursor at focus should yield the same result`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val focus = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(alignment = TextAlignment.CENTER))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(focus, result.cursor)

        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val pageM = result.document.findOwningPermanentPage(builder.paragraphIds[2])!!.first
        val pageB = result.document.findOwningPermanentPage(builder.paragraphIds[4])!!.first

        assertEquals(TextAlignment.CENTER, pageA.flow.paragraphs[0].format.alignment) // A0
        assertEquals(TextAlignment.CENTER, pageA.flow.paragraphs[1].format.alignment) // A1
        assertEquals(TextAlignment.CENTER, pageM.flow.paragraphs[0].format.alignment) // Mid1
        assertEquals(TextAlignment.CENTER, pageM.flow.paragraphs[1].format.alignment) // Mid2
        assertEquals(TextAlignment.CENTER, pageB.flow.paragraphs[0].format.alignment) // B0
        assertEquals(TextAlignment.LEFT, pageB.flow.paragraphs[1].format.alignment) // B1 — 선택 밖, 불변
    }

    @Test
    fun `F-6 applyTextFormat across three flows should reflow the touched flows in a single applyTextFlowChange`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val call = stubLayoutEngine.applyTextFlowChangeCalls.single()
        // E(문단 0 흐름)는 구간이 없어 changed 에 들지 않는다.
        assertEquals(
            setOf(builder.permanentPageIds[0], builder.permanentPageIds[1], builder.permanentPageIds[3]),
            call.changedPermanentPageIds
        )
        // 서식이 바뀐 문단 A0·A1·Mid1·Mid2·B0 — 선택 밖 B1 은 제외.
        assertEquals(
            setOf(
                builder.paragraphIds[0], builder.paragraphIds[1], builder.paragraphIds[2],
                builder.paragraphIds[3], builder.paragraphIds[4]
            ),
            call.invalidatedParagraphIds
        )
    }

    @Test
    fun `F-7 applyParagraphFormat across three flows should reflow the touched flows in a single applyTextFlowChange`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(alignment = TextAlignment.CENTER))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val call = stubLayoutEngine.applyTextFlowChangeCalls.single()
        assertEquals(
            setOf(builder.permanentPageIds[0], builder.permanentPageIds[1], builder.permanentPageIds[3]),
            call.changedPermanentPageIds
        )
        assertEquals(
            setOf(
                builder.paragraphIds[0], builder.paragraphIds[1], builder.paragraphIds[2],
                builder.paragraphIds[3], builder.paragraphIds[4]
            ),
            call.invalidatedParagraphIds
        )
    }
}
