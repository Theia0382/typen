package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StackingTier
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [com.starpiece.docunote.domain.editor.engine.UndoHistory.undo] / [com.starpiece.docunote.domain.editor.engine.UndoHistory.redo] 가 [EditorResult.revealTarget]
 * 을 싣는 결선.
 *
 * [computeRevealTarget] 자신의 알고리즘 정확성은 [RevealTargetScannerTest] 가 전담한다(순수
 * 함수의 6단계·우선순위는 여기서 재검증하지 않는다). 본 파일은 `undo`/`redo` 본문이 그 함수를
 * **올바른 인자**로 호출해 결과를 [EditorResult] 에 정확히 싣는지, 그리고 [EditorCommand.RollbackToSnapshot]
 * (IME composing cancel 의 단일 진입점)이 그 신호를 **절대** 새지 않게 하는지를 검증한다.
 */
class EditorEngineImplUndoRevealTargetTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        engine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = undoStack
        )
    }

    // =================================================================================
    // undo / redo 가 revealTarget 을 싣는다
    // =================================================================================

    @Test
    fun `Undo carries a revealTarget for the actually changed character range`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)
        val pageId = builder.permanentPageIds.first()
        val paragraphId = builder.paragraphIds.first()

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText(" World"))
        assertThat(afterInsert.revealTarget).isNull() // InsertText 자체는 Undo/Redo 가 아니다.

        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )

        // "Hello World" → "Hello" — 공통 앞 "Hello"(5 자) 를 걷으면 사라진 조각은 " World" 뿐이고
        // after 쪽은 그 자리에서 접힌다(순수 삭제).
        assertThat(afterUndo.revealTarget).isNotNull()
        val area = afterUndo.revealTarget!!.area as RevealArea.ParagraphSpan
        assertThat(afterUndo.revealTarget!!.ownerPageId).isEqualTo(pageId)
        assertThat(area.startParagraphId).isEqualTo(paragraphId)
        assertThat(area.startCharOffset).isEqualTo(5)
        assertThat(area.endParagraphId).isEqualTo(paragraphId)
        assertThat(area.endCharOffset).isEqualTo(5)
        assertThat(area.removedRuns.map { it.text to it.format }).isEqualTo(listOf(" World" to TextFormat()))
    }

    @Test
    fun `Redo carries a revealTarget symmetric to the undone change`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)
        val pageId = builder.permanentPageIds.first()
        val paragraphId = builder.paragraphIds.first()

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText(" World"))
        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )

        val afterRedo = engine.execute(
            afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo
        )

        // "Hello" → "Hello World" — 공통 앞 "Hello" 를 걷으면 after 쪽에만 " World" 가 남는
        // 순수 삽입이라 removedRuns 는 비어 있다.
        assertThat(afterRedo.revealTarget).isNotNull()
        val area = afterRedo.revealTarget!!.area as RevealArea.ParagraphSpan
        assertThat(afterRedo.revealTarget!!.ownerPageId).isEqualTo(pageId)
        assertThat(area.startParagraphId).isEqualTo(paragraphId)
        assertThat(area.startCharOffset).isEqualTo(5)
        assertThat(area.endParagraphId).isEqualTo(paragraphId)
        assertThat(area.endCharOffset).isEqualTo(11)
        assertThat(area.removedRuns).isEmpty()
    }

    // =================================================================================
    // NoOp 갈래 (빈 stack) — revealTarget null
    // =================================================================================

    @Test
    fun `Undo on empty UndoStack carries no revealTarget`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val result = engine.execute(builder.document, cursor0, selection0, EditorCommand.Undo)

        assertThat(result.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
        assertThat(result.revealTarget).isNull()
    }

    @Test
    fun `Redo on empty RedoStack carries no revealTarget`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val result = engine.execute(builder.document, cursor0, selection0, EditorCommand.Redo)

        assertThat(result.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
        assertThat(result.revealTarget).isNull()
    }

    // =================================================================================
    // 정의역 한정 — RollbackToSnapshot(IME composing cancel) 은 revealTarget 을 절대 싣지 않는다
    // =================================================================================

    /**
     * 되돌림 형태(`layoutDocument(snapshot.document)` + `Success`)는 [com.starpiece.docunote.domain.editor.engine.UndoHistory.undo]
     * 와 동일하지만, [EditorCommand.RollbackToSnapshot] 은 문단 텍스트가 실제로 바뀌는
     * 시나리오(만약 이 경로가 `undo`였다면 비어있지 않은 [RevealTarget] 을 냈을 조건)에서도
     * `revealTarget == null` 이어야 한다 — vacuous 회피를 위해 diff 가 실제로 성립하는
     * 시나리오를 쓴다.
     */
    @Test
    fun `RollbackToSnapshot never carries a revealTarget even when the restore changes the paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)
        val snapshot = DocumentSnapshot(
            document = builder.document,
            cursor = cursor0,
            selection = selection0
        )

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("!"))

        val result = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection,
            EditorCommand.RollbackToSnapshot(snapshot)
        )

        // sanity — 이 복원이 실제로 문단을 바꾸었다(Document 무변동 no-op 이 아니다).
        assertThat(result.document).isNotSameInstanceAs(afterInsert.document)
        assertThat(result.revealTarget).isNull()
    }

    // =================================================================================
    // after 인자 판별 leg — after 인자가 snapshot.document(재계산 전) 임을 stub 주입으로 판별한다
    // =================================================================================

    /**
     * [com.starpiece.docunote.domain.editor.engine.UndoHistory.undo] 의 `revealTarget` 계산이 `after = snapshot.document`(재계산 전)
     * 를 쓰는지 `after = recalculatedDocument`(재계산 후)를 쓰는지는 일반 fixture 로는
     * 구별되지 않는다(두 인자 선택이 같은 diff 결과를 낸다). [StubLayoutEngine.layoutDocumentTransform]
     * 에 **항등이 아닌 변환**(PermanentPage 하나를 문서 맨 앞에 덧붙이는 변환)을 주입해
     * 두 구현을 실제로 갈라 보인다.
     *
     * - `after = recalculatedDocument` 라면 그 변환이 덧붙인 새 PermanentPage 가
     *   [computeRevealTarget] 우선순위 1("before 에 없는 PermanentPage → WholePage")에 걸려
     *   **그 덧붙인 페이지**를 대상으로 낸다.
     * - `after = snapshot.document`(계약대로)라면 그 변환은 diff 인자에 전혀 관여하지 않고
     *   **실제 변경 페이지**(InsertText 가 바꾼 페이지)를 낸다.
     *
     * 단언은 후자 — 전자가 나오면 이 leg 가 실패해 `after` 인자 계약(재계산 전 snapshot 문서)의 위반을 드러낸다.
     */
    @Test
    fun `Undo revealTarget after argument is the pre-recalculation snapshot document`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "A",
            page2ParagraphText = "B"
        )
        val page1Id = builder.permanentPageIds[0]
        val paragraph1Id = builder.paragraphIds[0]
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("X"))

        // layoutDocument 가 받는 어떤 문서 앞에도 새 PermanentPage 를 덧붙이는 비항등 변환 —
        // after=recalculatedDocument 였다면 이 새 페이지가 우선순위 1 에 걸려 즉시 반환된다.
        val injectedPageId = PageId.generate()
        stubLayoutEngine.layoutDocumentTransform = { document ->
            val injectedParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(Run(id = RunId.generate(), text = "Injected", format = TextFormat()))
            )
            val injectedPage = PermanentPage(
                id = injectedPageId,
                pageSettings = EditorEngineFixtures.defaultPageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(injectedParagraph)),
                ephemeralPageIds = emptyList()
            )
            Document(
                id = document.id,
                pages = listOf(injectedPage) + document.pages,
                metadata = document.metadata
            )
        }

        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )

        // after 인자 판별 — 계약대로면 injectedPageId 가 전혀 등장하지 않고, "AX" → "A" 의 실제
        // 변경 페이지(page1)에서 삭제된 "X" 하나로 접힌 ParagraphSpan 이 나온다.
        assertThat(afterUndo.revealTarget).isNotNull()
        val area = afterUndo.revealTarget!!.area as RevealArea.ParagraphSpan
        assertThat(afterUndo.revealTarget!!.ownerPageId).isEqualTo(page1Id)
        assertThat(area.startParagraphId).isEqualTo(paragraph1Id)
        assertThat(area.startCharOffset).isEqualTo(1)
        assertThat(area.endParagraphId).isEqualTo(paragraph1Id)
        assertThat(area.endCharOffset).isEqualTo(1)
        assertThat(area.removedRuns.map { it.text to it.format }).isEqualTo(listOf("X" to TextFormat()))
    }

    // =================================================================================
    // 되돌림 대조 — 합성 순서만 바뀐 overlay(ReorderOverlay 실 dispatch)
    // =================================================================================

    /**
     * [A, B, C] 세 도형(같은 겹침 층)에서 A 를 [OverlayReorder.TO_FRONT] 로 옮기면 overlay
     * id·인스턴스·소유 페이지는 그대로고 합성 순서만 바뀐다 — undo/redo 의 되돌림 대상은
     * 그 순서 변화를 설명하는 최소 element(A) 하나여야 한다.
     */
    @Test
    fun `Undo and Redo of a ReorderOverlay dispatch carry a revealTarget for the moved element`() {
        val pageId = PageId.generate()
        val aId = ElementId.generate()
        val bId = ElementId.generate()
        val cId = ElementId.generate()
        val a = EditorEngineFixtures.newShapeOverlay(elementId = aId)
        val b = EditorEngineFixtures.newShapeOverlay(elementId = bId)
        val c = EditorEngineFixtures.newShapeOverlay(elementId = cId)
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Body", format = TextFormat()))
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = listOf(a, b, c),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(permanentPage), metadata = null)
        val cursor = Cursor(paragraphId = paragraph.id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val afterReorder = engine.execute(
            document, cursor, selection, EditorCommand.ReorderOverlay(pageId, aId, OverlayReorder.TO_FRONT)
        )
        assertThat(afterReorder.outcome).isEqualTo(ExecutionOutcome.Success)

        val afterUndo = engine.execute(
            afterReorder.document, afterReorder.cursor, afterReorder.selection, EditorCommand.Undo
        )
        assertThat(afterUndo.revealTarget).isNotNull()
        assertThat(afterUndo.revealTarget!!.ownerPageId).isEqualTo(pageId)
        val undoArea = afterUndo.revealTarget!!.area as RevealArea.Overlays
        assertThat(undoArea.elements).hasSize(1)
        assertThat(undoArea.elements[0]).isSameInstanceAs(a)
        assertThat(undoArea.overflowChildIndex).isNull()

        val afterRedo = engine.execute(
            afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo
        )
        assertThat(afterRedo.revealTarget).isNotNull()
        assertThat(afterRedo.revealTarget!!.ownerPageId).isEqualTo(pageId)
        val redoArea = afterRedo.revealTarget!!.area as RevealArea.Overlays
        assertThat(redoArea.elements).hasSize(1)
        assertThat(redoArea.elements[0]).isSameInstanceAs(a)
        assertThat(redoArea.overflowChildIndex).isNull()
    }
    // =================================================================================
    // 페이지 설정 변경 우선 — 도형을 밀어 넣은 용지 변경의 Undo·Redo 는 페이지 전체
    // =================================================================================

    /**
     * A4 가로의 도형 (9,000,000, 1,000,000)-(10,000,000, 2,000,000) 을 A4 세로 적용이 페이지 안으로
     * 밀어 넣은 뒤 Undo → 대상은 그 페이지 전체, 이어 Redo → 같은 값. 요소 우선이면 밀려난 도형
     * (`Overlays`)이 대상이 된다.
     */
    @Test
    fun `Undo and Redo of a page size change that pushed a shape reveal the whole page`() {
        val (document, cursor, pageId) = documentWithShape(PageSize.A4.transposed(), 9_000_000L, 1_000_000L)

        val applied = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ApplyPageSettings(pageId, PageSettings(PageSize.A4, PageMargins.DEFAULT_40MM))
        )
        val undone = engine.execute(applied.document, applied.cursor, applied.selection, EditorCommand.Undo)
        assertThat(undone.revealTarget).isEqualTo(RevealTarget(pageId, RevealArea.WholePage))

        val redone = engine.execute(undone.document, undone.cursor, undone.selection, EditorCommand.Redo)
        assertThat(redone.revealTarget).isEqualTo(RevealTarget(pageId, RevealArea.WholePage))
    }

    /** 대조 — 페이지 설정이 그대로인 요소 이동의 Undo 는 요소 우선 그대로(`Overlays`). */
    @Test
    fun `Undo of an element move without page settings change still reveals the element`() {
        val (document, cursor, pageId) = documentWithShape(PageSize.A4, 1_000_000L, 1_000_000L)
        val shape = (document.findPage(pageId) as PermanentPage).overlays.single() as ShapeElement

        val moved = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ReplaceOverlay(pageId, shape.translated(500_000L, 0L))
        )
        val undone = engine.execute(moved.document, moved.cursor, moved.selection, EditorCommand.Undo)

        assertThat(undone.revealTarget!!.area).isInstanceOf(RevealArea.Overlays::class.java)
    }

    /** 대조 — 여백만 바꾼 용지 변경의 Undo 는 지금처럼 페이지 전체. */
    @Test
    fun `Undo of a margins only change reveals the whole page`() {
        val (document, cursor, pageId) = documentWithShape(PageSize.A4, 1_000_000L, 1_000_000L)

        val applied = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ApplyPageSettings(
                pageId,
                PageSettings(PageSize.A4, PageMargins(top = 720_000L, right = 720_000L, bottom = 720_000L, left = 720_000L))
            )
        )
        val undone = engine.execute(applied.document, applied.cursor, applied.selection, EditorCommand.Undo)

        assertThat(undone.revealTarget).isEqualTo(RevealTarget(pageId, RevealArea.WholePage))
    }

    /** 첫 PermanentPage 를 [pageSize] · 도형 1개(좌상단 ([left], [top]), 1,000,000 정사각형)로 바꾼 문서. */
    private fun documentWithShape(pageSize: PageSize, left: Long, top: Long): Triple<Document, Cursor, PageId> {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val page = builder.document.pages.first() as PermanentPage
        val right = left + 1_000_000L
        val bottom = top + 1_000_000L
        val shape = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left, top, right, bottom),
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(left, top), PointEMU(right, bottom)))
        )
        val replaced = PermanentPage(
            id = page.id,
            pageSettings = PageSettings(pageSize, PageMargins.DEFAULT_40MM),
            overlays = listOf(shape),
            flow = page.flow,
            ephemeralPageIds = page.ephemeralPageIds
        )
        val document = Document(
            id = builder.document.id,
            pages = listOf(replaced) + builder.document.pages.drop(1),
            metadata = builder.document.metadata
        )
        return Triple(document, EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0), page.id)
    }
}
