package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [EditorEngineImpl] 의 overlay 다건 명령 4종([EditorCommand.AddOverlays] · [EditorCommand.RemoveOverlays] ·
 * [EditorCommand.ReplaceOverlays] · [EditorCommand.RelocateOverlays]) — 올가미 묶음 붙여넣기 · 삭제 · 이동 · 페이지 전환.
 *
 * # 검증 축
 *
 * 1. **정상 갈래** — 결과 overlays 순서(같은 겹침 층 안 순서 = 리스트 순서)와 outcome.
 * 2. **전부 아니면 무** — 조건을 하나라도 어기면 NoOp 이고 Document 가 입력 인스턴스 그대로다([assertSame]).
 * 3. **Undo 한 단위** — 다건 명령 1회가 Undo 항목 1개다: Undo 한 번으로 실행 전 Document 인스턴스로 돌아가고, 바로
 *    다음 Undo 는 스택이 비어 NoOp 이다(Stub 의 `layoutDocument` 는 항등이라 복원 문서가 snapshot 인스턴스 그대로). Redo
 *    한 번은 명령 결과 Document 인스턴스로 되돌린다. NoOp 은 Undo 항목을 남기지 않는다.
 * 4. **격상** — EphemeralPage 대상은 `promote` 1회(overlay 인자 `null` — 순수 구조 격상) 뒤 묶음을 순서대로 덧붙인다.
 *    격상이 실패하면 입력 Document 그대로다 — 재배치는 원천에서도 빼지 않는다.
 *
 * 오라클은 fixture element 인스턴스 · 고정 id 리터럴이다(산식 재유도 없음).
 */
class EditorEngineImplOverlayBatchTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    private val a = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("a"))
    private val b = EditorEngineFixtures.newStrokeOverlay(elementId = ElementId("b"))
    private val c = EditorEngineFixtures.newImageOverlay(elementId = ElementId("c"))

    // ── AddOverlays ─────────────────────────────────────────────────────────────

    @Test
    fun `AddOverlays appends elements in order to PermanentPage and one Undo removes them all`() {
        val s = scenario(sourceOverlays = listOf(a))
        val x = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("x"))
        val y = EditorEngineFixtures.newStrokeOverlay(elementId = ElementId("y"))

        val added = s.run(EditorCommand.AddOverlays(EditorCommand.AddOverlay.Target.Page(s.targetPageId), listOf(x, y)))

        assertEquals(ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent), added.outcome)
        assertEquals(listOf("x", "y"), added.document.overlayIds(s.targetPageId))
        assertUndoRestoresOnce(s, added)
    }

    @Test
    fun `AddOverlays to EphemeralPage promotes once with null overlay then appends in order`() {
        val s = scenario(sourceOverlays = emptyList())
        val x = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("x"))
        val y = EditorEngineFixtures.newImageOverlay(elementId = ElementId("y"))

        val added = s.run(EditorCommand.AddOverlays(EditorCommand.AddOverlay.Target.Page(s.ephemeralPageId), listOf(x, y)))

        assertEquals(
            ExecutionOutcome.OverlayAdded(OverlayAddResult.PromotedAndAdded(promotedPageId = s.ephemeralPageId)),
            added.outcome
        )
        assertEquals(1, stubLayoutEngine.promoteCalls.size)
        assertNull("다건은 순수 구조 격상", stubLayoutEngine.promoteCalls.single().newOverlay)
        assertTrue(added.document.findPage(s.ephemeralPageId) is PermanentPage)
        assertEquals(listOf("x", "y"), added.document.overlayIds(s.ephemeralPageId))
    }

    @Test
    fun `AddOverlays to EphemeralPage with promotion failure keeps the input document`() {
        val s = scenario(sourceOverlays = emptyList())
        stubLayoutEngine.shouldFailPromotion = true
        val x = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("x"))

        val result = s.run(EditorCommand.AddOverlays(EditorCommand.AddOverlay.Target.Page(s.ephemeralPageId), listOf(x)))

        assertTrue((result.outcome as ExecutionOutcome.OverlayAdded).result is OverlayAddResult.PromotionFailed)
        assertSame(s.document, result.document)
    }

    @Test
    fun `AddOverlays is NoOp when an id already exists anywhere in the document`() {
        val s = scenario(sourceOverlays = listOf(a))
        val clash = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("a"))
        val x = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("x"))

        val result = s.run(EditorCommand.AddOverlays(EditorCommand.AddOverlay.Target.Page(s.targetPageId), listOf(x, clash)))

        assertTrue(result.outcome is ExecutionOutcome.NoOp)
        assertSame(s.document, result.document)
    }

    @Test
    fun `AddOverlays is NoOp for empty list or duplicated ids in the list`() {
        val s = scenario(sourceOverlays = emptyList())
        val x = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("x"))
        val xAgain = EditorEngineFixtures.newStrokeOverlay(elementId = ElementId("x"))

        val empty = s.run(EditorCommand.AddOverlays(EditorCommand.AddOverlay.Target.Page(s.targetPageId), emptyList()))
        val dup = s.run(EditorCommand.AddOverlays(EditorCommand.AddOverlay.Target.Page(s.targetPageId), listOf(x, xAgain)))

        assertTrue(empty.outcome is ExecutionOutcome.NoOp)
        assertSame(s.document, empty.document)
        assertTrue(dup.outcome is ExecutionOutcome.NoOp)
        assertSame(s.document, dup.document)
        assertNoUndoEntry(s)
    }

    // ── RemoveOverlays ──────────────────────────────────────────────────────────

    @Test
    fun `RemoveOverlays removes all given ids and one Undo restores them`() {
        val s = scenario(sourceOverlays = listOf(a, b, c))

        val removed = s.run(EditorCommand.RemoveOverlays(s.sourcePageId, setOf(ElementId("a"), ElementId("c"))))

        assertEquals(ExecutionOutcome.Success, removed.outcome)
        assertEquals(listOf("b"), removed.document.overlayIds(s.sourcePageId))
        assertUndoRestoresOnce(s, removed)
    }

    @Test
    fun `RemoveOverlays is NoOp when one id is not on the page`() {
        val s = scenario(sourceOverlays = listOf(a, b))

        val result = s.run(EditorCommand.RemoveOverlays(s.sourcePageId, setOf(ElementId("a"), ElementId("missing"))))

        assertTrue(result.outcome is ExecutionOutcome.NoOp)
        assertSame(s.document, result.document)
        assertNoUndoEntry(s)
    }

    @Test
    fun `RemoveOverlays is NoOp for an empty set and for an EphemeralPage`() {
        val s = scenario(sourceOverlays = listOf(a))

        val empty = s.run(EditorCommand.RemoveOverlays(s.sourcePageId, emptySet()))
        val ephemeral = s.run(EditorCommand.RemoveOverlays(s.ephemeralPageId, setOf(ElementId("a"))))

        assertTrue(empty.outcome is ExecutionOutcome.NoOp)
        assertSame(s.document, empty.document)
        assertTrue(ephemeral.outcome is ExecutionOutcome.NoOp)
        assertSame(s.document, ephemeral.document)
    }

    // ── ReplaceOverlays ─────────────────────────────────────────────────────────

    @Test
    fun `ReplaceOverlays swaps in place keeping list positions and one Undo restores`() {
        val s = scenario(sourceOverlays = listOf(a, b, c))
        val movedC = EditorEngineFixtures.newImageOverlay(elementId = ElementId("c"), bounds = RectEMU(610, 110, 810, 410))
        val movedA = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("a"), bounds = RectEMU(310, 110, 510, 310))

        val replaced = s.run(EditorCommand.ReplaceOverlays(s.sourcePageId, listOf(movedC, movedA)))

        assertEquals(ExecutionOutcome.Success, replaced.outcome)
        val overlays = (replaced.document.findPage(s.sourcePageId) as PermanentPage).overlays
        assertEquals(listOf("a", "b", "c"), overlays.map { it.id.raw })
        assertSame(movedA, overlays[0])
        assertSame(b, overlays[1])
        assertSame(movedC, overlays[2])
        assertUndoRestoresOnce(s, replaced)
    }

    @Test
    fun `ReplaceOverlays is NoOp when one id is not on the page or ids repeat`() {
        val s = scenario(sourceOverlays = listOf(a, b))
        val stranger = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("stranger"))
        val aAgain = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("a"))

        val missing = s.run(EditorCommand.ReplaceOverlays(s.sourcePageId, listOf(a, stranger)))
        val dup = s.run(EditorCommand.ReplaceOverlays(s.sourcePageId, listOf(a, aAgain)))

        assertTrue(missing.outcome is ExecutionOutcome.NoOp)
        assertSame(s.document, missing.document)
        assertTrue(dup.outcome is ExecutionOutcome.NoOp)
        assertSame(s.document, dup.document)
    }

    // ── RelocateOverlays ────────────────────────────────────────────────────────

    @Test
    fun `RelocateOverlays moves elements to target end in given order and one Undo restores`() {
        val s = scenario(sourceOverlays = listOf(a, b, c), targetOverlays = listOf(EditorEngineFixtures.newShapeOverlay(elementId = ElementId("t"))))

        val moved = s.run(EditorCommand.RelocateOverlays(s.sourcePageId, s.targetPageId, listOf(c, a)))

        assertEquals(ExecutionOutcome.Success, moved.outcome)
        assertEquals(listOf("b"), moved.document.overlayIds(s.sourcePageId))
        assertEquals(listOf("t", "c", "a"), moved.document.overlayIds(s.targetPageId))
        assertUndoRestoresOnce(s, moved)
    }

    @Test
    fun `RelocateOverlays to EphemeralPage promotes once and appends the bundle`() {
        val s = scenario(sourceOverlays = listOf(a, b))

        val moved = s.run(EditorCommand.RelocateOverlays(s.sourcePageId, s.ephemeralPageId, listOf(a, b)))

        assertEquals(
            ExecutionOutcome.OverlayAdded(OverlayAddResult.PromotedAndAdded(promotedPageId = s.ephemeralPageId)),
            moved.outcome
        )
        assertEquals(1, stubLayoutEngine.promoteCalls.size)
        assertNull(stubLayoutEngine.promoteCalls.single().newOverlay)
        assertEquals(emptyList<String>(), moved.document.overlayIds(s.sourcePageId))
        assertEquals(listOf("a", "b"), moved.document.overlayIds(s.ephemeralPageId))
    }

    @Test
    fun `RelocateOverlays to EphemeralPage with promotion failure keeps the bundle on its source`() {
        val s = scenario(sourceOverlays = listOf(a, b))
        stubLayoutEngine.shouldFailPromotion = true

        val result = s.run(EditorCommand.RelocateOverlays(s.sourcePageId, s.ephemeralPageId, listOf(a, b)))

        assertTrue((result.outcome as ExecutionOutcome.OverlayAdded).result is OverlayAddResult.PromotionFailed)
        assertSame("원천에서 빼지도 않은 입력 Document", s.document, result.document)
        assertEquals(listOf("a", "b"), result.document.overlayIds(s.sourcePageId))
    }

    @Test
    fun `RelocateOverlays is NoOp for missing source id, missing target, same page or empty list`() {
        val s = scenario(sourceOverlays = listOf(a, b))
        val stranger = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("stranger"))

        val results = listOf(
            s.run(EditorCommand.RelocateOverlays(s.sourcePageId, s.targetPageId, listOf(a, stranger))),
            s.run(EditorCommand.RelocateOverlays(s.sourcePageId, PageId("page-gone"), listOf(a))),
            s.run(EditorCommand.RelocateOverlays(s.sourcePageId, s.sourcePageId, listOf(a))),
            s.run(EditorCommand.RelocateOverlays(s.sourcePageId, s.targetPageId, emptyList()))
        )

        results.forEach { result ->
            assertTrue(result.outcome is ExecutionOutcome.NoOp)
            assertSame(s.document, result.document)
        }
        assertEquals(0, stubLayoutEngine.promoteCalls.size)
        assertNoUndoEntry(s)
    }

    // ── helpers ─────────────────────────────────────────────────────────────────

    /**
     * 다건 명령 1회 = Undo 항목 1개 — Undo 한 번에 실행 전 Document 인스턴스, 다음 Undo 는 NoOp(스택 빔), Redo 한 번에 명령
     * 결과 Document 인스턴스.
     */
    private fun assertUndoRestoresOnce(s: Scenario, afterCommand: EditorResult) {
        val undone = engine.execute(afterCommand.document, afterCommand.cursor, afterCommand.selection, EditorCommand.Undo)
        assertEquals(ExecutionOutcome.Success, undone.outcome)
        assertSame("Undo 1회로 실행 전 Document", s.document, undone.document)
        val again = engine.execute(undone.document, undone.cursor, undone.selection, EditorCommand.Undo)
        assertTrue("다건 명령은 Undo 항목 하나", again.outcome is ExecutionOutcome.NoOp)
        val redone = engine.execute(undone.document, undone.cursor, undone.selection, EditorCommand.Redo)
        assertEquals(ExecutionOutcome.Success, redone.outcome)
        assertSame("Redo 1회로 명령 결과 Document", afterCommand.document, redone.document)
    }

    /** NoOp 은 Undo 항목을 남기지 않는다 — 바로 Undo 하면 스택이 비어 NoOp. */
    private fun assertNoUndoEntry(s: Scenario) {
        val undo = engine.execute(s.document, s.cursor, s.selection, EditorCommand.Undo)
        assertTrue("NoOp 은 Undo 항목 0", undo.outcome is ExecutionOutcome.NoOp)
    }

    private fun Document.overlayIds(pageId: PageId): List<String> =
        (findPage(pageId) as PermanentPage).overlays.map { it.id.raw }

    private fun Scenario.run(command: EditorCommand): EditorResult =
        engine.execute(document = document, cursor = cursor, selection = selection, command = command)

    /** source PermanentPage(EphemeralPage 부모) + target PermanentPage + EphemeralPage — `EditorEngineImplRelocateOverlayTest` 와 같은 골격. */
    private fun scenario(sourceOverlays: List<PageElement>, targetOverlays: List<PageElement> = emptyList()): Scenario {
        val sourcePageId = PageId("page-source")
        val targetPageId = PageId("page-target")
        val ephemeralPageId = PageId("page-ephemeral")
        val paragraphId = ParagraphId("paragraph-001")
        val sourcePage = PermanentPage(
            id = sourcePageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = sourceOverlays,
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(paragraphId, ParagraphFormat(), listOf(Run(RunId("run-001"), "Hello", TextFormat())))
                )
            ),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val targetPage = PermanentPage(
            id = targetPageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = targetOverlays,
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(ParagraphId("paragraph-002"), ParagraphFormat(), listOf(Run(RunId("run-002"), "World", TextFormat())))
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 1, endCharInPara = 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf<Page>(sourcePage, targetPage, ephemeralPage),
            metadata = null
        )
        val cursor = Cursor(paragraphId = paragraphId, charOffset = 2)
        return Scenario(document, sourcePageId, targetPageId, ephemeralPageId, cursor, Selection.collapsed(cursor))
    }

    private data class Scenario(
        val document: Document,
        val sourcePageId: PageId,
        val targetPageId: PageId,
        val ephemeralPageId: PageId,
        val cursor: Cursor,
        val selection: Selection
    )
}
