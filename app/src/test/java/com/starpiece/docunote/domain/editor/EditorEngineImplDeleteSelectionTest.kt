package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.editor.fixtures.DocumentBuilderResult
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [EditorEngineImpl] 의 [EditorCommand.DeleteSelection] 본문(editor Spec §4.2.4).
 *
 * # 검증 영역
 *
 * - **T1(선택 범위 삭제)** — 단일 문단 중간 / 시작(offset 0 → carrier 시드) / 끝, 2 · 3 문단, 문서 끝까지,
 *   선행 break 비소비 밴드 삭제 대조 케이스(구 `normalizeBandForDeletion` 의 선행 break 소비가
 *   `DeleteSelection` 경로에는 적용되지 않음을 봉인).
 * - **T2(선택 범위 삭제 — NoOp 강등)** — collapsed / 미해상 anchor / 동일 문단·미해상 / offset 상한 초과 →
 *   전부 `NoOp` 강등.
 * - **D(흐름 횡단 범위 삭제)** — 여러 PermanentPage(흐름)에 걸친 선택 삭제가 흐름별 구간으로
 *   나뉘어 각자 독립적으로 처리되고(페이지 구조 보존, 흐름 비접합), 흐름 경계만 덮어 실제
 *   삭제 구간이 없는 선택은 문서 무변동 `Success` 다.
 */
class EditorEngineImplDeleteSelectionTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // T1 — 성공 케이스
    // =================================================================================

    @Test
    fun `delete selection within single paragraph middle should splice and land at start`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("Heorld", paragraph.plainText())
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
        assertTrue(result.selection.isCollapsed)
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.selection.anchor)
        val flowChangeCall = stubLayoutEngine.applyTextFlowChangeCalls.single()
        assertEquals(setOf(builder.permanentPageIds[0]), flowChangeCall.changedPermanentPageIds)
        assertEquals(setOf(builder.paragraphIds[0]), flowChangeCall.invalidatedParagraphIds)
    }

    @Test
    fun `delete selection from paragraph start should leave carrier-seeded empty paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 0),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 5)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("", paragraph.plainText())
        assertEquals(Cursor(builder.paragraphIds[0], 0), result.cursor)
        assertTrue(result.selection.isCollapsed)
    }

    @Test
    fun `delete selection to paragraph end should truncate and land at start offset`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 5),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 11)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("Hello", paragraph.plainText())
        assertEquals(Cursor(builder.paragraphIds[0], 5), result.cursor)
    }

    @Test
    fun `delete selection across two paragraphs should join remainders and drop the middle break`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(1, paragraphs.size)
        assertEquals("Held", paragraphs.single().plainText())
        assertEquals(builder.paragraphIds[0], paragraphs.single().id)
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
        DocumentValidator.validate(result.document)
    }

    @Test
    fun `delete selection across three paragraphs should drop the middle paragraph entirely`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World", "Foo"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 2, 1)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(1, paragraphs.size)
        assertEquals("Heoo", paragraphs.single().plainText())
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
        DocumentValidator.validate(result.document)
    }

    @Test
    fun `delete selection to document end should leave head remainder only`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World", "Foo"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 3),
            focus = EditorEngineFixtures.cursorAt(builder, 2, 3)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(1, paragraphs.size)
        assertEquals("Hel", paragraphs.single().plainText())
        assertEquals(Cursor(builder.paragraphIds[0], 3), result.cursor)
    }

    /**
     * 선행 break 비소비 밴드 삭제 대조 케이스 — 구 정규화(`normalizeBandForDeletion`)가
     * 발화하던 조건(`startCharInPara == 0 ∧ startParaIndex > 0 ∧ 끝이 flow 마지막 문단`)과
     * 형태가 같은 선택이지만, `SelectionEditing.deleteSelection` 은 그 정규화를 거치지 않는다(DeletePage
     * 전용) — 남은 문단 수가 2(선행 개행 미소비)이고 1번째 문단 텍스트가 무변동임을 봉인해
     * `atFlowEnd` 분기 미도달을 못박는다.
     */
    @Test
    fun `band delete from second paragraph start to last paragraph end must not consume the preceding break`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World", "Foo"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 1, 0),
            focus = EditorEngineFixtures.cursorAt(builder, 2, 3)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        assertEquals("Hello", paragraphs[0].plainText())
        assertEquals(builder.paragraphIds[0], paragraphs[0].id)
        assertEquals("", paragraphs[1].plainText())
        assertEquals(Cursor(builder.paragraphIds[1], 0), result.cursor)
    }

    @Test
    fun `delete selection then undo should restore original text and collapsed cursor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, 0, 2)
        val selection = Selection(anchor = cursor0, focus = EditorEngineFixtures.cursorAt(builder, 0, 7))

        val deleted = engine.execute(builder.document, cursor0, selection, EditorCommand.DeleteSelection)
        assertTrue(engine.canUndo)
        val undone = engine.execute(deleted.document, deleted.cursor, deleted.selection, EditorCommand.Undo)

        assertEquals(ExecutionOutcome.Success, undone.outcome)
        assertSame(builder.document, undone.document)
        val paragraph = undone.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("Hello World", paragraph.plainText())
        assertTrue(undone.selection.isCollapsed)
        assertEquals(cursor0, undone.cursor)
        assertEquals(cursor0, undone.selection.anchor)
        assertFalse(engine.canUndo)
    }

    // =================================================================================
    // T2 — NoOp 강등 케이스
    // =================================================================================

    @Test
    fun `delete selection with collapsed selection should be NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(builder.document, cursor, selection, EditorCommand.DeleteSelection)

        assertEquals(
            ExecutionOutcome.NoOp("DeleteSelection with collapsed selection"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `delete selection with unresolvable anchor in a different paragraph should be NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingAnchor = Cursor(ParagraphId.generate(), 0)
        val focus = EditorEngineFixtures.cursorAt(builder, 0, 3)
        val selection = Selection(anchor = danglingAnchor, focus = focus)

        val result = engine.execute(builder.document, focus, selection, EditorCommand.DeleteSelection)

        assertTrue(result.outcome is ExecutionOutcome.NoOp)
        assertSame(builder.document, result.document)
        assertFalse(engine.canUndo)
    }

    /**
     * 정렬 helper 의 동일 문단 단축 갈래는 owner 해상 없이 non-null 을 돌린다. 여기서
     * anchor / focus 가 같은(존재하지 않는) paragraphId 를 가리키면 `orderSelectionEndpoints`
     * 는 성공 반환하지만 실행부의 명시 `findOwningPermanentPage` 검사가 NoOp 으로 강등한다 —
     * `!!` 였다면 이 케이스가 NPE 로 dispatch 코루틴에 샜을 경로다.
     */
    @Test
    fun `delete selection with same unresolvable paragraphId on both endpoints should be NoOp not NPE`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(danglingId, 0)
        val focus = Cursor(danglingId, 3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.DeleteSelection)

        assertTrue(result.outcome is ExecutionOutcome.NoOp)
        assertSame(builder.document, result.document)
        assertFalse(engine.canUndo)
    }

    // =================================================================================
    // D — 흐름 횡단 범위 삭제(F3: A["Hello","Alpha"] · M["Mid1","Mid2"] · E[] · B["World","Beta"])
    // =================================================================================

    private fun assertCrossFlowDeletion(result: EditorResult, builder: DocumentBuilderResult) {
        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val pageM = result.document.findOwningPermanentPage(builder.paragraphIds[2])!!.first
        val pageB = result.document.findOwningPermanentPage(builder.paragraphIds[4])!!.first

        assertEquals(listOf("He"), pageA.flow.paragraphs.map { it.plainText() })
        assertEquals(builder.paragraphIds[0], pageA.flow.paragraphs.single().id)

        assertEquals(listOf(""), pageM.flow.paragraphs.map { it.plainText() })
        assertEquals(builder.paragraphIds[2], pageM.flow.paragraphs.single().id)
        assertEquals(PageSize.A5, pageM.pageSettings.pageSize)
        val originalMOverlayId = (builder.document.pages[1] as PermanentPage).overlays.single().id
        assertEquals(listOf(originalMOverlayId), pageM.overlays.map { it.id })

        assertEquals(listOf("ld", "Beta"), pageB.flow.paragraphs.map { it.plainText() })
        assertEquals(builder.paragraphIds[4], pageB.flow.paragraphs[0].id)
        assertEquals(builder.paragraphIds[5], pageB.flow.paragraphs[1].id)

        // E(문단 0 흐름)는 구간이 없어 손대지 않는다 — 페이지 4장이 같은 순서로 전부 존치.
        assertEquals(builder.permanentPageIds, result.document.pages.map { it.id })
        assertTrue((result.document.pages[2] as PermanentPage).flow.paragraphs.isEmpty())

        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
        assertTrue(result.selection.isCollapsed)
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.selection.anchor)
    }

    @Test
    fun `D-1 delete selection across three flows should delete per-flow segments and preserve page structure`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertCrossFlowDeletion(result, builder)
    }

    @Test
    fun `D-2 delete selection across three flows backward should yield the same result as forward`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val focus = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, focus, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertCrossFlowDeletion(result, builder)
    }

    @Test
    fun `D-3 delete selection across three flows should call applyTextFlowChange once for the touched flows`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val call = stubLayoutEngine.applyTextFlowChangeCalls.single()
        assertEquals(
            setOf(builder.permanentPageIds[0], builder.permanentPageIds[1], builder.permanentPageIds[3]),
            call.changedPermanentPageIds
        )
        assertEquals(
            setOf(builder.paragraphIds[0], builder.paragraphIds[2], builder.paragraphIds[4]),
            call.invalidatedParagraphIds
        )
    }

    @Test
    fun `D-4 delete selection across three flows then undo should restore the original document instance`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val deleted = engine.execute(builder.document, anchor, selection, EditorCommand.DeleteSelection)
        assertEquals(ExecutionOutcome.Success, deleted.outcome)
        assertTrue(engine.canUndo)

        val undone = engine.execute(deleted.document, deleted.cursor, deleted.selection, EditorCommand.Undo)

        assertEquals(ExecutionOutcome.Success, undone.outcome)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `D-5 delete selection covering only a flow boundary should be a no-change success`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 1, 5) // (A1,5) — "Alpha" 끝
        val focus = EditorEngineFixtures.cursorAt(builder, 2, 0) // (Mid1,0)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertSame(builder.document, result.document)
        assertEquals(Cursor(builder.paragraphIds[1], 5), result.cursor)
        assertTrue(result.selection.isCollapsed)
        assertTrue(stubLayoutEngine.applyTextFlowChangeCalls.isEmpty())
        assertTrue(engine.canUndo)
    }

    @Test
    fun `delete selection with charOffset beyond paragraph length should be NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hi")
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val focus = Cursor(builder.paragraphIds[0], 99)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.DeleteSelection)

        assertEquals(
            ExecutionOutcome.NoOp("DeleteSelection offset out of paragraph range"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertFalse(engine.canUndo)
    }
}
