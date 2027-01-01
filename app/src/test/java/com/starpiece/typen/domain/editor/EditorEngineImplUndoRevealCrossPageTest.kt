package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.presentation.compose.screens.RevealResolution
import com.starpiece.typen.presentation.compose.screens.resolveRevealGeometry
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 단위 테스트 — [computeRevealTarget] 이 EphemeralPage 격상·강등을 가로지르는 [com.starpiece.typen.domain.editor.engine.UndoHistory.undo]
 * / [com.starpiece.typen.domain.editor.engine.UndoHistory.redo] 사슬 위에서 올바른 대상을 산출하는지, 그리고 페이지 신설·삭제(구조
 * 변경) entry 에서는 overlay 우선 탐색이 개입하지 않고 현행 페이지 순서 규칙(페이지 전체 강조)이
 * 유지되는지를 검증한다.
 *
 * [RevealTargetScannerTest] 가 [computeRevealTarget] 자체를 합성 fixture 로 전담하는 것과 달리,
 * 본 파일은 실 [LayoutEngineImpl] 로 격상([com.starpiece.typen.document.LayoutEngine.promote])·
 * reflow 를 실제로 구동해 그 산출물을 [EditorEngineImpl] 에 흘려 넣는다 — 합성 fixture 로는 만들
 * 수 없는 EphemeralPage ↔ PermanentPage 세대 전환(자식 chain 형성·PageId 승계)이 정확성의 근거다.
 */
class EditorEngineImplUndoRevealCrossPageTest {

    private lateinit var layoutEngine: LayoutEngineImpl
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        engine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
    }

    private fun newStrokeOverlay(): StrokeElement {
        val bounds = RectEMU(left = Emu(100L), top = Emu(100L), right = Emu(200L), bottom = Emu(200L))
        return testStroke(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f,
            points = listOf(
                StrokePoint(x = bounds.left, y = bounds.top, pressure = 1f, timestamp = 0L),
                StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 1f, timestamp = 1L)
            )
        )
    }

    // =================================================================================
    // L-X4 / L-X5 — 격상 promotion 을 가로지르는 AddOverlay 의 Undo(강등)·Redo(재격상)
    // =================================================================================

    @Test
    fun `L-X4 undo of an overlay that promoted an overflow page demotes it and reveals the vanished element at the parent`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val laid = layoutEngine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        val e1Id = parent.ephemeralPageIds[0]
        val cursor0 = Cursor(paragraphId = parent.flow.paragraphs.first().id, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val stroke = newStrokeOverlay()
        val afterAdd = engine.execute(
            laid, cursor0, selection0,
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(e1Id), element = stroke)
        )
        // 전제 — 격상이 실제로 일어나 e1Id 가 PermanentPage 가 됐다(그렇지 않으면 이 leg 는 vacuous).
        assertThat(afterAdd.document.pages.first { it.id == e1Id }).isInstanceOf(PermanentPage::class.java)

        val afterUndo = engine.execute(afterAdd.document, afterAdd.cursor, afterAdd.selection, EditorCommand.Undo)

        assertThat(afterUndo.revealTarget).isNotNull()
        assertThat(afterUndo.revealTarget!!.ownerPageId).isEqualTo(parentId)
        val area = afterUndo.revealTarget!!.area
        assertThat(area).isInstanceOf(RevealArea.Overlays::class.java)
        val elements = (area as RevealArea.Overlays).elements
        assertThat(elements).hasSize(1)
        assertThat(elements[0]).isSameInstanceAs(stroke)
    }

    @Test
    fun `L-X5 redo re-promotes the overflow page and reveals the arrived element at the promoted page`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val laid = layoutEngine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        val e1Id = parent.ephemeralPageIds[0]
        val cursor0 = Cursor(paragraphId = parent.flow.paragraphs.first().id, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val stroke = newStrokeOverlay()
        val afterAdd = engine.execute(
            laid, cursor0, selection0,
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(e1Id), element = stroke)
        )
        val afterUndo = engine.execute(afterAdd.document, afterAdd.cursor, afterAdd.selection, EditorCommand.Undo)

        val afterRedo = engine.execute(afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo)

        assertThat(afterRedo.revealTarget).isNotNull()
        assertThat(afterRedo.revealTarget!!.ownerPageId).isEqualTo(e1Id)
        val area = afterRedo.revealTarget!!.area
        assertThat(area).isInstanceOf(RevealArea.Overlays::class.java)
        val elements = (area as RevealArea.Overlays).elements
        assertThat(elements).hasSize(1)
        assertThat(elements[0]).isSameInstanceAs(stroke)
    }

    // =================================================================================
    // L-X4b — L-X4 의 Undo 대상은 overflowChildIndex 로 표시 자리를 운반한다.
    // =================================================================================

    @Test
    fun `L-X4b undo target carries the overflow child slot as overflowChildIndex`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val laid = layoutEngine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        val e1Id = parent.ephemeralPageIds[0]
        val cursor0 = Cursor(paragraphId = parent.flow.paragraphs.first().id, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val afterAdd = engine.execute(
            laid, cursor0, selection0,
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(e1Id), element = newStrokeOverlay())
        )
        val afterUndo = engine.execute(afterAdd.document, afterAdd.cursor, afterAdd.selection, EditorCommand.Undo)

        val area = afterUndo.revealTarget!!.area as RevealArea.Overlays
        assertThat(area.overflowChildIndex).isEqualTo(0)
    }

    // =================================================================================
    // L-C3 — 산출(domain) → 해상(presentation) 경계를 실제로 건너 — overflowChildIndex 가
    //   재계산 후 문서에서 올바른 표시 page(격상 전 EphemeralPage id — 순번이 재계산 뒤 같은
    //   자식 chain 을 그대로 가리킨다)로 해상되는지 확인한다.
    // =================================================================================

    @Test
    fun `L-C3 resolveRevealGeometry resolves the undo target to the pre-promotion child page`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val laid = layoutEngine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        val e1Id = parent.ephemeralPageIds[0]
        val cursor0 = Cursor(paragraphId = parent.flow.paragraphs.first().id, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val afterAdd = engine.execute(
            laid, cursor0, selection0,
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(e1Id), element = newStrokeOverlay())
        )
        val afterUndo = engine.execute(afterAdd.document, afterAdd.cursor, afterAdd.selection, EditorCommand.Undo)

        val geometry = resolveRevealGeometry(afterUndo.revealTarget!!, afterUndo.document, layoutEngine)

        assertThat(geometry).isNotNull()
        assertThat(geometry!!.bandPageId).isEqualTo(e1Id)
        assertThat(geometry.bandRect).isEqualTo(RectEMU(left = Emu(100L), top = Emu(100L), right = Emu(200L), bottom = Emu(200L)))
        assertThat(geometry.resolution).isEqualTo(RevealResolution.OVERLAY)
    }

    // =================================================================================
    // L-X6 — Permanent 페이지에서 overflow 자식(EphemeralPage, 격상 유발)으로 옮기는
    //   RelocateOverlay 의 Undo(도착 전 자리로 복원, 인접 안전 대조) · Redo(재격상, RED)
    // =================================================================================

    @Test
    fun `L-X6 undo of a relocate into an overflow child restores the element at the origin permanent page`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val laid = layoutEngine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        val e1Id = parent.ephemeralPageIds[0]
        val cursor0 = Cursor(paragraphId = parent.flow.paragraphs.first().id, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val elementId = ElementId.generate()
        val bounds = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(100L), bottom = Emu(100L))
        val s0 = testStroke(
            id = elementId, bounds = bounds, zOrder = 0, penType = PenType.PEN,
            color = 0xFF000000.toInt(), baseWidth = 1f,
            points = listOf(
                StrokePoint(x = bounds.left, y = bounds.top, pressure = 1f, timestamp = 0L),
                StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 1f, timestamp = 1L)
            )
        )
        val afterAddP = engine.execute(
            laid, cursor0, selection0,
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(parentId), element = s0)
        )

        val s1 = testStroke(
            id = elementId, bounds = bounds, zOrder = 0, penType = PenType.PEN,
            color = 0xFF000000.toInt(), baseWidth = 1f,
            points = listOf(
                StrokePoint(x = bounds.left, y = bounds.top, pressure = 1f, timestamp = 0L),
                StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 1f, timestamp = 1L)
            )
        )
        val afterRelocate = engine.execute(
            afterAddP.document, afterAddP.cursor, afterAddP.selection,
            EditorCommand.RelocateOverlay(fromPageId = parentId, toPageId = e1Id, element = s1)
        )
        // 전제 — relocate 대상이 EphemeralPage 였으므로 격상이 일어났다.
        assertThat(afterRelocate.document.pages.first { it.id == e1Id }).isInstanceOf(PermanentPage::class.java)

        val afterUndo = engine.execute(
            afterRelocate.document, afterRelocate.cursor, afterRelocate.selection, EditorCommand.Undo
        )

        assertThat(afterUndo.revealTarget).isEqualTo(
            RevealTarget(ownerPageId = parentId, area = RevealArea.Overlays(listOf(s0)))
        )
    }

    @Test
    fun `L-X6 redo re-relocates the element into the promoted overflow child`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val laid = layoutEngine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        val e1Id = parent.ephemeralPageIds[0]
        val cursor0 = Cursor(paragraphId = parent.flow.paragraphs.first().id, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val elementId = ElementId.generate()
        val bounds = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(100L), bottom = Emu(100L))
        val s0 = testStroke(
            id = elementId, bounds = bounds, zOrder = 0, penType = PenType.PEN,
            color = 0xFF000000.toInt(), baseWidth = 1f,
            points = listOf(
                StrokePoint(x = bounds.left, y = bounds.top, pressure = 1f, timestamp = 0L),
                StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 1f, timestamp = 1L)
            )
        )
        val afterAddP = engine.execute(
            laid, cursor0, selection0,
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(parentId), element = s0)
        )
        val s1 = testStroke(
            id = elementId, bounds = bounds, zOrder = 0, penType = PenType.PEN,
            color = 0xFF000000.toInt(), baseWidth = 1f,
            points = listOf(
                StrokePoint(x = bounds.left, y = bounds.top, pressure = 1f, timestamp = 0L),
                StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 1f, timestamp = 1L)
            )
        )
        val afterRelocate = engine.execute(
            afterAddP.document, afterAddP.cursor, afterAddP.selection,
            EditorCommand.RelocateOverlay(fromPageId = parentId, toPageId = e1Id, element = s1)
        )
        val afterUndo = engine.execute(
            afterRelocate.document, afterRelocate.cursor, afterRelocate.selection, EditorCommand.Undo
        )

        val afterRedo = engine.execute(afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo)

        assertThat(afterRedo.revealTarget).isNotNull()
        assertThat(afterRedo.revealTarget!!.ownerPageId).isEqualTo(e1Id)
        val area = afterRedo.revealTarget!!.area
        assertThat(area).isInstanceOf(RevealArea.Overlays::class.java)
        val elements = (area as RevealArea.Overlays).elements
        assertThat(elements).hasSize(1)
        assertThat(elements[0]).isSameInstanceAs(s1)
    }

    // =================================================================================
    // L-X7 — 자식 없는 PermanentPage 삭제(구조 변경) — overlay 우선 탐색이 개입하지 않고
    //   페이지 전체 강조가 유지된다(회귀 leg — 범위 조건 누락 구현은 이 leg 를 RED 로 만든다).
    // =================================================================================

    @Test
    fun `L-X7 delete of a childless page with an overlay still reveals the whole page, not its overlay`() {
        val settings = LayoutEngineV2Fixtures.smallPageSettings()
        val qPara = LayoutEngineV2Fixtures.paragraph(text = "Q")
        val dPara = LayoutEngineV2Fixtures.paragraph(text = "D")
        val rPara = LayoutEngineV2Fixtures.paragraph(text = "R")
        val qPage = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(qPara))
        val dPage = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(dPara))
        val rPage = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(rPara))
        val original = LayoutEngineV2Fixtures.document(pages = listOf(qPage, dPage, rPage))
        val laid = layoutEngine.layoutDocument(original)

        val cursorD = Cursor(paragraphId = dPara.id, charOffset = 0)
        val selectionD = Selection.collapsed(cursorD)
        val afterAdd = engine.execute(
            laid, cursorD, selectionD,
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(dPage.id), element = newStrokeOverlay())
        )
        val afterDelete = engine.execute(afterAdd.document, cursorD, selectionD, EditorCommand.DeletePage(dPage.id))

        val afterUndo = engine.execute(afterDelete.document, afterDelete.cursor, afterDelete.selection, EditorCommand.Undo)
        assertThat(afterUndo.revealTarget).isEqualTo(RevealTarget(ownerPageId = dPage.id, area = RevealArea.WholePage))

        val afterRedo = engine.execute(afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo)
        assertThat(afterRedo.revealTarget).isEqualTo(RevealTarget(ownerPageId = rPage.id, area = RevealArea.WholePage))
    }

    // =================================================================================
    // L-X8 — 자식을 가진 PermanentPage 삭제(첫 자식 격상 승계, 구조 변경) — 삭제·재삭제 모두
    //   페이지 전체 강조.
    // =================================================================================

    @Test
    fun `L-X8 delete of a page with children promotes the first child and still reveals the whole page`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val laid = layoutEngine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        val e1Id = parent.ephemeralPageIds[0]
        val cursor0 = Cursor(paragraphId = parent.flow.paragraphs.first().id, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        // 삭제될 페이지에 overlay 를 올려 둔다 — 구조 변경 판정을 빠뜨린 구현은 Undo 에서 이 overlay 를
        // "신설" 로 보아 `(parentId, Overlays)` 를 내므로, 이 준비가 있어야 leg 가 판별력을 갖는다.
        val afterAdd = engine.execute(
            laid, cursor0, selection0,
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(parentId), element = newStrokeOverlay())
        )
        val afterDelete = engine.execute(afterAdd.document, cursor0, selection0, EditorCommand.DeletePage(parentId))
        // 전제 — 첫 자식이 실제로 격상되어 원 parentId 자리를 승계했다.
        assertThat(afterDelete.document.pages.first { it.id == e1Id }).isInstanceOf(PermanentPage::class.java)

        val afterUndo = engine.execute(afterDelete.document, afterDelete.cursor, afterDelete.selection, EditorCommand.Undo)
        assertThat(afterUndo.revealTarget).isEqualTo(RevealTarget(ownerPageId = parentId, area = RevealArea.WholePage))

        val afterRedo = engine.execute(afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo)
        assertThat(afterRedo.revealTarget).isEqualTo(RevealTarget(ownerPageId = e1Id, area = RevealArea.WholePage))
    }

    // =================================================================================
    // L-X12 — 되돌림이 건드리지 않은 앞 페이지의 overlay 는 대상이 아니다(실 재계산 사슬).
    //   되돌림 전후 두 문서는 무변경 페이지를 같은 인스턴스로 공유한다 — 그 페이지의 overlay 가
    //   변경 후보로 새지 않고, 대상은 실제로 텍스트가 바뀐 뒤 페이지여야 한다.
    // =================================================================================

    @Test
    fun `L-X12 undo and redo of a text edit on a later page ignore the overlay on an untouched earlier page`() {
        val settings = LayoutEngineV2Fixtures.smallPageSettings()
        val qPara = LayoutEngineV2Fixtures.paragraph(text = "Q")
        val rPara = LayoutEngineV2Fixtures.paragraph(text = "R")
        val qPage = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(qPara))
        val rPage = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(rPara))
        val laid = layoutEngine.layoutDocument(LayoutEngineV2Fixtures.document(pages = listOf(qPage, rPage)))

        val cursorQ = Cursor(paragraphId = qPara.id, charOffset = 0)
        val afterAdd = engine.execute(
            laid, cursorQ, Selection.collapsed(cursorQ),
            EditorCommand.AddOverlay(target = EditorCommand.AddOverlay.Target.Page(qPage.id), element = newStrokeOverlay())
        )
        val cursorR = Cursor(paragraphId = rPara.id, charOffset = 1)
        val afterInsert = engine.execute(afterAdd.document, cursorR, Selection.collapsed(cursorR), EditorCommand.InsertText("X"))
        // 전제 — 앞 페이지는 삽입 전후 같은 인스턴스다(그렇지 않으면 이 leg 는 판별 대상 경로를 타지 않는다).
        assertThat(afterInsert.document.pages.first { it.id == qPage.id })
            .isSameInstanceAs(afterAdd.document.pages.first { it.id == qPage.id })

        val afterUndo = engine.execute(afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo)
        assertThat(afterUndo.revealTarget).isNotNull()
        assertThat(afterUndo.revealTarget!!.ownerPageId).isEqualTo(rPage.id)
        val undoArea = afterUndo.revealTarget!!.area as RevealArea.ParagraphSpan
        assertThat(listOf(undoArea.startParagraphId, undoArea.endParagraphId)).containsExactly(rPara.id, rPara.id)
        assertThat(listOf(undoArea.startCharOffset, undoArea.endCharOffset)).containsExactly(1, 1).inOrder()
        assertThat(undoArea.removedRuns.map { it.text }).containsExactly("X")

        val afterRedo = engine.execute(afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo)
        assertThat(afterRedo.revealTarget).isNotNull()
        assertThat(afterRedo.revealTarget!!.ownerPageId).isEqualTo(rPage.id)
        val redoArea = afterRedo.revealTarget!!.area as RevealArea.ParagraphSpan
        assertThat(listOf(redoArea.startCharOffset, redoArea.endCharOffset)).containsExactly(1, 2).inOrder()
        assertThat(redoArea.removedRuns).isEmpty()
    }
}
