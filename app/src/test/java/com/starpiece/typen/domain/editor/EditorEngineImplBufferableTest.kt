package com.starpiece.typen.domain.editor

import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.TextAlignment
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.domain.editor.engine.traits
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 단위 테스트 — [EditorEngineImpl] 의 command 유형별 UndoStack bufferable 분기 검증.
 *
 * # 검증 영역
 *
 * - **InsertText** (bufferable=true): 연속 push 가 debounce 되어 단일 Undo entry 로 묶임.
 * - **DeleteBackward** (bufferable=true): 연속 push 가 debounce 되어 단일 Undo entry 로 묶임.
 * - **ApplyTextFormat** (bufferable=false): 연속 push 가 debounce 되지 않아 각각 별도 entry.
 * - **InsertParagraphBreak** (bufferable=false): debounce chain 을 끊고 별도 entry 생성.
 * - **ReplaceOverlay** (bufferable=false): 같은 element 에 연속 착지해도 각각 별도 entry(HEX
 *   즉시 commit 의 실제 시나리오 — 선택 도형에 연속 색 착지).
 * - **혼합 시나리오**: InsertText 연속 후 ApplyTextFormat 이 debounce chain 을 끊는지 검증.
 * - **선택 · 커서 명령 · DeleteSelection** (bufferable=false): 명령 속성
 *   ([com.starpiece.typen.domain.editor.engine.traits]) 의 값을 직접 단언.
 *
 * [DefaultUndoStack] 에 `bufferWindowMs = 800L` + mutable [timeProvider] 를 주입하여
 * 시간 기반 debounce 동작을 제어합니다. [StubLayoutEngine] 으로 LayoutEngine 의존성을 격리
 * 합니다.
 */
class EditorEngineImplBufferableTest {

    private var currentTimeMs: Long = 0L
    private val bufferWindowMs = 800L

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        currentTimeMs = 0L
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack(
            bufferWindowMs = bufferWindowMs,
            timeProvider = { currentTimeMs }
        )
        engine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = undoStack,
            pageTranslation = DefaultElementPageTranslation()
        )
    }

    // =================================================================================
    // InsertText 연속 (bufferable=true) — debounce 로 단일 Undo entry
    // =================================================================================

    @Test
    fun `consecutive InsertText within buffer window should create single Undo entry`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)

        // 1st InsertText at t=1000.
        currentTimeMs = 1000L
        val after1 = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))
        assertEquals(ExecutionOutcome.Success, after1.outcome)
        assertTrue("UndoStack should have entry after first InsertText", undoStack.canUndo)

        // 2nd InsertText at t=1500 (+500ms < 800ms window) — debounce skip.
        currentTimeMs = 1500L
        val after2 = engine.execute(after1.document, after1.cursor, after1.selection, EditorCommand.InsertText("B"))
        assertEquals(ExecutionOutcome.Success, after2.outcome)

        // Undo 1 회 — 첫 InsertText 직전 상태로 복원 (debounce 에 의해 단일 entry).
        val afterUndo = engine.execute(after2.document, after2.cursor, after2.selection, EditorCommand.Undo)
        assertSame(
            "Single Undo should restore to initial document (debounce merged two InsertTexts)",
            builder.document,
            afterUndo.document
        )
        assertEquals(cursor0, afterUndo.cursor)

        // 추가 Undo 불가 (단일 entry 였으므로).
        assertFalse("No more Undo entries after single debounced entry", undoStack.canUndo)
    }

    // =================================================================================
    // DeleteBackward 연속 (bufferable=true) — debounce 로 단일 Undo entry
    // =================================================================================

    @Test
    fun `consecutive DeleteBackward within buffer window should create single Undo entry`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("ABC")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection0 = Selection.collapsed(cursor0)

        // 1st DeleteBackward at t=1000 — "ABC" → "AB".
        currentTimeMs = 1000L
        val after1 = engine.execute(builder.document, cursor0, selection0, EditorCommand.DeleteBackward)
        assertEquals(ExecutionOutcome.Success, after1.outcome)

        // 2nd DeleteBackward at t=1400 (+400ms < 800ms) — "AB" → "A".
        currentTimeMs = 1400L
        val after2 = engine.execute(after1.document, after1.cursor, after1.selection, EditorCommand.DeleteBackward)
        assertEquals(ExecutionOutcome.Success, after2.outcome)

        // Single Undo restores to "ABC" (두 DeleteBackward 가 단일 entry 로 debounce).
        val afterUndo = engine.execute(after2.document, after2.cursor, after2.selection, EditorCommand.Undo)
        assertSame(
            "Single Undo should restore to initial document (debounce merged two DeleteBackwards)",
            builder.document,
            afterUndo.document
        )

        assertFalse("No more Undo entries", undoStack.canUndo)
    }

    // =================================================================================
    // ApplyTextFormat 연속 (bufferable=false) — 각각 별도 Undo entry
    // =================================================================================

    @Test
    fun `consecutive ApplyTextFormat should create separate Undo entries even within buffer window`() {
        // 2-char selection: "Hello" 에서 [0, 2) range selection 구성.
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val rangeSelection = Selection(anchor, focus)

        // 1st ApplyTextFormat (Bold) at t=1000.
        currentTimeMs = 1000L
        val after1 = engine.execute(
            builder.document, anchor, rangeSelection,
            EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )
        assertEquals(ExecutionOutcome.Success, after1.outcome)

        // 2nd ApplyTextFormat (Italic) at t=1100 (+100ms < 800ms window).
        // bufferable=false → debounce 무시, 별도 entry.
        currentTimeMs = 1100L
        val after2 = engine.execute(
            after1.document, after1.cursor, after1.selection,
            EditorCommand.ApplyTextFormat(TextFormatPatch(italic = true))
        )
        assertEquals(ExecutionOutcome.Success, after2.outcome)

        // Undo 1 — Italic 적용 전으로 복원 (Bold 만 적용된 상태).
        val afterUndo1 = engine.execute(
            after2.document, after2.cursor, after2.selection, EditorCommand.Undo
        )
        assertSame(
            "First Undo should restore to state before Italic (Bold only)",
            after1.document,
            afterUndo1.document
        )

        // Undo 2 — Bold 적용 전으로 복원 (원본).
        val afterUndo2 = engine.execute(
            afterUndo1.document, afterUndo1.cursor, afterUndo1.selection, EditorCommand.Undo
        )
        assertSame(
            "Second Undo should restore to original document",
            builder.document,
            afterUndo2.document
        )

        assertFalse("No more Undo entries after two undos", undoStack.canUndo)
    }

    // =================================================================================
    // ReplaceOverlay 연속 (bufferable=false) — 같은 element 착지가 이어져도 별도 Undo entry
    // =================================================================================

    /**
     * T42(b) — INSERT 선택 도형에 HEX 로 색을 연속 착지하는 실 시나리오
     * ([com.starpiece.typen.application.viewmodel.ShapeViewModel.updateSelectedStyle] →
     * [com.starpiece.typen.application.viewmodel.element.ElementTransformController.replace]
     * 의 같은 선택 element 연속 착지)를 도메인 층에서 직접 pin 한다. `ReplaceOverlay` 는
     * bufferable=false 이므로 buffer window 안에서 연속해도 debounce 로 묶이지 않고, 착지값
     * 하나마다 별도 Undo entry 가 생겨 Undo 1 회에 직전 착지값으로, 2 회에 원래 색으로 각각
     * 복귀한다 — group·debounce 를 신설해 여러 착지를 하나로 묶지 않고, 이 쪼개짐을 그대로
     * 둔다(주 표면인 HOME 텍스트 색은 collapsed selection 에서 NoOp 처리돼 Undo entry 자체가
     * 생기지 않으므로 실사용 영향은 INSERT 선택 도형 한정이다).
     */
    @Test
    fun `같은 element에 연속 ReplaceOverlay하면 각 착지값이 별도 Undo entry가 된다`() {
        val pageId = PageId.generate()
        val paragraphId = ParagraphId.generate()
        val elementId = ElementId.generate()
        val bounds = RectEMU(left = 100, top = 100, right = 300, bottom = 300)
        val geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(x = bounds.left, y = bounds.top),
                PointEMU(x = bounds.right, y = bounds.bottom)
            )
        )
        val originalColor = ShapeStyle.DEFAULT.lineStyle.color
        val originalShape = ShapeElement(
            id = elementId,
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = geometry
        )
        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Hello", format = TextFormat()))
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = listOf(originalShape),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(permanentPage), metadata = null)
        val cursor0 = Cursor(paragraphId = paragraphId, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val colorA = 0xFF1976D2.toInt()
        val colorB = 0xFFEF5350.toInt()
        fun shapeWithColor(color: Int) = ShapeElement(
            id = elementId, bounds = bounds, zOrder = 0,
            shapeType = ShapeType.RECTANGLE, geometry = geometry,
            style = ShapeStyle.DEFAULT.withLineColor(color)
        )
        fun colorOf(doc: Document): Int =
            (doc.pages.first() as PermanentPage).overlays
                .filterIsInstance<ShapeElement>().first { it.id == elementId }.style.lineStyle.color

        // 1st ReplaceOverlay (원색 → A) at t=1000.
        currentTimeMs = 1000L
        val afterA = engine.execute(
            document, cursor0, selection0,
            EditorCommand.ReplaceOverlay(pageId = pageId, element = shapeWithColor(colorA))
        )
        assertEquals(ExecutionOutcome.Success, afterA.outcome)
        assertEquals(colorA, colorOf(afterA.document))

        // 2nd ReplaceOverlay (A → B) at t=1100 (+100ms < 800ms window) — bufferable=false.
        currentTimeMs = 1100L
        val afterB = engine.execute(
            afterA.document, afterA.cursor, afterA.selection,
            EditorCommand.ReplaceOverlay(pageId = pageId, element = shapeWithColor(colorB))
        )
        assertEquals(ExecutionOutcome.Success, afterB.outcome)
        assertEquals(colorB, colorOf(afterB.document))

        // Undo 1 — B → A.
        val afterUndo1 = engine.execute(afterB.document, afterB.cursor, afterB.selection, EditorCommand.Undo)
        assertEquals("First Undo should restore the previously landed color (B -> A)", colorA, colorOf(afterUndo1.document))

        // Undo 2 — A → 원색.
        val afterUndo2 = engine.execute(
            afterUndo1.document, afterUndo1.cursor, afterUndo1.selection, EditorCommand.Undo
        )
        assertSame(
            "Second Undo should restore the original document instance (A -> original color)",
            document,
            afterUndo2.document
        )
        assertEquals(originalColor, colorOf(afterUndo2.document))

        assertFalse("No more Undo entries after two undos", undoStack.canUndo)
    }

    // =================================================================================
    // ApplyParagraphFormat (bufferable=false) — 별도 Undo entry, debounce chain 중단
    // =================================================================================

    @Test
    fun `ApplyParagraphFormat after InsertText should break debounce chain`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)

        // InsertText at t=1000.
        currentTimeMs = 1000L
        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)

        // ApplyParagraphFormat (CENTER) at t=1200 (+200ms < 800ms) — bufferable=false → debounce 끊김.
        currentTimeMs = 1200L
        val afterFormat = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection,
            EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(alignment = TextAlignment.CENTER))
        )
        assertEquals(ExecutionOutcome.Success, afterFormat.outcome)

        // Undo 1 — ApplyParagraphFormat 전으로 복원.
        val afterUndo1 = engine.execute(
            afterFormat.document, afterFormat.cursor, afterFormat.selection, EditorCommand.Undo
        )
        assertSame(
            "First Undo should restore to state before ApplyParagraphFormat",
            afterInsert.document,
            afterUndo1.document
        )

        // Undo 2 — InsertText 전으로 복원 (원본).
        val afterUndo2 = engine.execute(
            afterUndo1.document, afterUndo1.cursor, afterUndo1.selection, EditorCommand.Undo
        )
        assertSame(
            "Second Undo should restore to original document",
            builder.document,
            afterUndo2.document
        )

        assertFalse("No more Undo entries", undoStack.canUndo)
    }

    // =================================================================================
    // InsertParagraphBreak (bufferable=false) — 별도 Undo entry, debounce chain 중단
    // =================================================================================

    @Test
    fun `InsertParagraphBreak after InsertText should break debounce chain`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)

        // InsertText at t=1000.
        currentTimeMs = 1000L
        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)

        // InsertParagraphBreak at t=1200 (+200ms < 800ms) — bufferable=false → debounce 끊김.
        currentTimeMs = 1200L
        val afterBreak = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection,
            EditorCommand.InsertParagraphBreak
        )
        assertEquals(ExecutionOutcome.Success, afterBreak.outcome)

        // Undo 1 — InsertParagraphBreak 전으로 복원.
        val afterUndo1 = engine.execute(
            afterBreak.document, afterBreak.cursor, afterBreak.selection, EditorCommand.Undo
        )
        assertSame(
            "First Undo should restore to state before InsertParagraphBreak",
            afterInsert.document,
            afterUndo1.document
        )

        // Undo 2 — InsertText 전으로 복원 (원본).
        val afterUndo2 = engine.execute(
            afterUndo1.document, afterUndo1.cursor, afterUndo1.selection, EditorCommand.Undo
        )
        assertSame(
            "Second Undo should restore to original document",
            builder.document,
            afterUndo2.document
        )

        assertFalse("No more Undo entries", undoStack.canUndo)
    }

    // =================================================================================
    // 혼합 시나리오: InsertText → ApplyTextFormat → debounce chain 중단 검증
    // =================================================================================

    @Test
    fun `ApplyTextFormat after InsertText should break debounce chain and create separate entries`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)

        // InsertText "A" at t=1000.
        currentTimeMs = 1000L
        val afterInsert = engine.execute(
            builder.document, cursor0, selection0, EditorCommand.InsertText("A")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)

        // ApplyTextFormat (Bold on full text) at t=1200 (+200ms < 800ms) — bufferable=false.
        val boldAnchor = Cursor(
            paragraphId = afterInsert.cursor.paragraphId,
            charOffset = 0
        )
        val boldFocus = afterInsert.cursor // charOffset = 6 ("HelloA")
        val boldSelection = Selection(boldAnchor, boldFocus)

        currentTimeMs = 1200L
        val afterBold = engine.execute(
            afterInsert.document, boldAnchor, boldSelection,
            EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )
        assertEquals(ExecutionOutcome.Success, afterBold.outcome)

        // Undo 1 — Bold 전으로 복원. InsertText 와 별도 entry.
        val afterUndo1 = engine.execute(
            afterBold.document, afterBold.cursor, afterBold.selection, EditorCommand.Undo
        )
        assertSame(
            "First Undo should restore to state before Bold (InsertText result preserved)",
            afterInsert.document,
            afterUndo1.document
        )

        // Undo 2 — InsertText 전으로 복원 (원본).
        val afterUndo2 = engine.execute(
            afterUndo1.document, afterUndo1.cursor, afterUndo1.selection, EditorCommand.Undo
        )
        assertSame(
            "Second Undo should restore to original document",
            builder.document,
            afterUndo2.document
        )

        assertFalse("No more Undo entries", undoStack.canUndo)
    }

    // =================================================================================
    // InsertText 연속 후 시간 경과 시 별도 entry
    // =================================================================================

    @Test
    fun `InsertText with interval exceeding buffer window should create separate entries`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)

        // 1st InsertText at t=1000.
        currentTimeMs = 1000L
        val after1 = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))

        // 2nd InsertText at t=1900 (+900ms > 800ms window) — 별도 entry.
        currentTimeMs = 1900L
        val after2 = engine.execute(after1.document, after1.cursor, after1.selection, EditorCommand.InsertText("B"))

        // Undo 1 — 2nd InsertText 전으로 복원.
        val afterUndo1 = engine.execute(after2.document, after2.cursor, after2.selection, EditorCommand.Undo)
        assertSame(
            "First Undo should restore to state after first InsertText",
            after1.document,
            afterUndo1.document
        )

        // Undo 2 — 1st InsertText 전으로 복원 (원본).
        val afterUndo2 = engine.execute(
            afterUndo1.document, afterUndo1.cursor, afterUndo1.selection, EditorCommand.Undo
        )
        assertSame(
            "Second Undo should restore to original document",
            builder.document,
            afterUndo2.document
        )

        assertFalse("No more Undo entries", undoStack.canUndo)
    }

    // =================================================================================
    // 선택 · 커서 명령의 연속 입력 묶음 속성 (bufferable=false) — Undo 기록 대상이 아니라 push 경로에서
    // 읽히지 않는 방어 값이다. DeleteSelection 은 기록 대상이고 실제로 false 로 읽힌다
    // =================================================================================

    @Test
    fun `traits bufferable is false for SelectWordAt`() {
        val command = EditorCommand.SelectWordAt(PageId.generate(), PointEMU(0, 0))

        val result = command.traits().bufferable

        assertFalse("SelectWordAt must not be debounce-buffered", result)
    }

    @Test
    fun `traits bufferable is false for CollapseSelection`() {
        val result = EditorCommand.CollapseSelection.traits().bufferable

        assertFalse("CollapseSelection must not be debounce-buffered", result)
    }

    @Test
    fun `traits bufferable is false for DeleteSelection`() {
        val result = EditorCommand.DeleteSelection.traits().bufferable

        assertFalse("DeleteSelection must not be debounce-buffered", result)
    }

    @Test
    fun `traits bufferable is false for SelectPageText`() {
        val result = EditorCommand.SelectPageText.traits().bufferable

        assertFalse("SelectPageText must not be debounce-buffered", result)
    }

    // =================================================================================
    // AlignSelectionFocus (bufferable=false, Undo 기록 대상이 아니라 읽히지 않는 방어 값)
    // =================================================================================

    @Test
    fun `traits bufferable is false for AlignSelectionFocus`() {
        val command = EditorCommand.AlignSelectionFocus(SelectionEdge.Start)

        val result = command.traits().bufferable

        assertFalse("AlignSelectionFocus must not be debounce-buffered", result)
    }

    // =================================================================================
    // SelectTextUnitAt (bufferable=false, Undo 기록 대상이 아니라 읽히지 않는 방어 값)
    // =================================================================================

    @Test
    fun `traits bufferable is false for SelectTextUnitAt`() {
        val command = EditorCommand.SelectTextUnitAt(PageId.generate(), PointEMU(0, 0), TextSelectionUnit.Sentence)

        val result = command.traits().bufferable

        assertFalse("SelectTextUnitAt must not be debounce-buffered", result)
    }
}
