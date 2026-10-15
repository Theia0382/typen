package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.editor.fixtures.caretOf
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 빈 문단 문자 서식 carrier 불변식 — 엔진 단위 가드 (guard-first).
 *
 * # 검증 영역
 *
 * `EditorEngine` 이 생성하거나 비우는 문단(Enter split / 내부 개행 split / 새 페이지 삽입 /
 * 마지막 글자 삭제 / EphemeralPage 삭제 flow 접합)이 문자 서식 carrier(zero-length Run)를
 * 유지하고, 그 문자 서식이 승계 기준 `Paragraph.findRunAtOffset` 경계 정책과 일치하는지를
 * 독립 리터럴 기대값으로 단정한다. 삽입 시 이질 carrier 를 정리하는 규칙(editor Spec §20.4,
 * ADR-0041)과 범위 `ApplyTextFormat` 이 선두 carrier 를 범위 안으로 포함하는 규칙(editor Spec
 * §20.4, ADR-0041)도 함께 봉인한다.
 *
 * 오라클은 전부 독립 리터럴이며, 산출값을 산출 코드와 같은 산식으로 재유도하지 않는다.
 *
 * @see com.starpiece.docunote.domain.document.findRunAtOffset
 * @see com.starpiece.docunote.data.serializer.dnote.CarrierRunRoundTripTest
 * @see <a href="/Decisions/ADR-0041-빈문단문자서식carrier불변식">ADR-0041</a>
 */
class EditorEngineImplFormatInheritanceTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    companion object {
        private val CUSTOM_A = TextFormat(bold = true, italic = true, fontSize = 80, color = 0xFF335577.toInt())
        private val CUSTOM_B = TextFormat(
            fontFamily = FontFamily.SERIF,
            fontSize = 40,
            underline = true,
            color = 0xFF778899.toInt()
        )
        private val BOLD_48 = TextFormat(bold = true, fontSize = 96)
        private val ITALIC_FMT = TextFormat(italic = true, fontSize = 88, color = 0xFF224466.toInt())
        private val PLAIN_FMT = TextFormat(fontSize = 60)
        private val FMT_X = TextFormat(fontFamily = FontFamily.SERIF, fontSize = 70, underline = true)
        private val FMT_Y = TextFormat(fontFamily = FontFamily.MONOSPACE, fontSize = 50, strikethrough = true)
    }

    // =================================================================================
    // G1~G9 — InsertParagraphBreak / InsertText("\n") 의 carrier 승계
    // =================================================================================

    @Test
    fun `G1 - 문단 끝 Enter 는 rightPart 에 직전 Run 서식의 carrier 를 시드한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("Hello" to CUSTOM_A))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val rightPart = paragraphs[1]
        assertEquals(1, rightPart.runs.size)
        assertEquals("", rightPart.runs.single().text)
        assertEquals(CUSTOM_A, rightPart.runs.single().format)

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = rightPart.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = rightPart.id, charOffset = 0)),
            command = EditorCommand.InsertText("x")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(rightPart.id)!!
        val afterParagraph = afterOwner.first.flow.paragraphs.single { it.id == rightPart.id }
        assertEquals("x", afterParagraph.runs.single().text)
        assertEquals(CUSTOM_A, afterParagraph.runs.single().format)
    }

    @Test
    fun `G2 - 빈 carrier 문단 Enter 는 양쪽 carrier 서식을 유지한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("" to CUSTOM_A))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val leftPart = paragraphs[0]
        val rightPart = paragraphs[1]
        assertEquals(1, leftPart.runs.size)
        assertEquals(CUSTOM_A, leftPart.runs.single().format)
        assertEquals(1, rightPart.runs.size)
        assertEquals("", rightPart.runs.single().text)
        assertEquals(CUSTOM_A, rightPart.runs.single().format)

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = rightPart.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = rightPart.id, charOffset = 0)),
            command = EditorCommand.InsertText("y")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(rightPart.id)!!
        val afterParagraph = afterOwner.first.flow.paragraphs.single { it.id == rightPart.id }
        assertEquals(CUSTOM_A, afterParagraph.runs.single().format)
    }

    @Test
    fun `G3 - 연속 Enter 2회는 carrier 서식을 연쇄 승계한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("Hello" to CUSTOM_A))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val afterFirstEnter = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )
        assertEquals(ExecutionOutcome.Success, afterFirstEnter.outcome)
        val firstRightPart = afterFirstEnter.document
            .findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs[1]
        val secondCursor = Cursor(paragraphId = firstRightPart.id, charOffset = 0)

        val afterSecondEnter = engine.execute(
            document = afterFirstEnter.document,
            cursor = secondCursor,
            selection = Selection.collapsed(secondCursor),
            command = EditorCommand.InsertParagraphBreak
        )
        assertEquals(ExecutionOutcome.Success, afterSecondEnter.outcome)
        val secondOwner = afterSecondEnter.document.findOwningPermanentPage(firstRightPart.id)!!
        val finalRightPart = secondOwner.first.flow.paragraphs.last()
        assertEquals(1, finalRightPart.runs.size)
        assertEquals("", finalRightPart.runs.single().text)
        assertEquals(CUSTOM_A, finalRightPart.runs.single().format)

        val afterInsert = engine.execute(
            document = afterSecondEnter.document,
            cursor = Cursor(paragraphId = finalRightPart.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = finalRightPart.id, charOffset = 0)),
            command = EditorCommand.InsertText("z")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(finalRightPart.id)!!
        val afterParagraph = afterOwner.first.flow.paragraphs.single { it.id == finalRightPart.id }
        assertEquals(CUSTOM_A, afterParagraph.runs.single().format)
    }

    @Test
    fun `G4 - charOffset 0 Enter 는 leftPart 에 우측 첫 Run 서식의 carrier 를 시드한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            listOf("AB" to BOLD_48, "CD" to PLAIN_FMT)
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val leftPart = paragraphs[0]
        val rightPart = paragraphs[1]
        assertEquals(1, leftPart.runs.size)
        assertEquals("", leftPart.runs.single().text)
        assertEquals(
            "leftPart carrier 는 우측 첫 Run(BOLD_48) 서식을 승계해야 한다 — 마지막 Run(PLAIN_FMT) 이 아니다",
            BOLD_48,
            leftPart.runs.single().format
        )
        assertEquals(2, rightPart.runs.size)
        assertEquals("AB", rightPart.runs[0].text)
        assertEquals(BOLD_48, rightPart.runs[0].format)
        assertEquals("CD", rightPart.runs[1].text)
        assertEquals(PLAIN_FMT, rightPart.runs[1].format)
    }

    @Test
    fun `G5 - Run 경계 중간 Enter 는 rightPart 선두에 직전 Run 서식의 carrier 를 조건부 시드한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            listOf("AB" to BOLD_48, "CD" to PLAIN_FMT)
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val rightPart = paragraphs[1]
        assertEquals(2, rightPart.runs.size)
        assertEquals("", rightPart.runs[0].text)
        assertEquals(BOLD_48, rightPart.runs[0].format)
        assertEquals("CD", rightPart.runs[1].text)
        assertEquals(PLAIN_FMT, rightPart.runs[1].format)

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = rightPart.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = rightPart.id, charOffset = 0)),
            command = EditorCommand.InsertText("x")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(rightPart.id)!!
        val afterParagraph = afterOwner.first.flow.paragraphs.single { it.id == rightPart.id }
        assertEquals(BOLD_48, afterParagraph.runs.first().format)
    }

    @Test
    fun `G6 - Run 내부 Enter 는 carrier 를 시드하지 않고 서식을 보존한다 (통제)`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("HelloWorld" to CUSTOM_A))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val leftPart = paragraphs[0]
        val rightPart = paragraphs[1]
        assertEquals(1, leftPart.runs.size)
        assertEquals("Hello", leftPart.runs.single().text)
        assertEquals(CUSTOM_A, leftPart.runs.single().format)
        assertEquals(1, rightPart.runs.size)
        assertEquals("World", rightPart.runs.single().text)
        assertEquals(CUSTOM_A, rightPart.runs.single().format)
    }

    @Test
    fun `G7 - InsertText 개행은 HW Enter 와 동일한 carrier 승계를 만든다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("Hello" to CUSTOM_A))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("\n")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val rightPart = paragraphs[1]
        assertEquals(1, rightPart.runs.size)
        assertEquals("", rightPart.runs.single().text)
        assertEquals(CUSTOM_A, rightPart.runs.single().format)

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = rightPart.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = rightPart.id, charOffset = 0)),
            command = EditorCommand.InsertText("z")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(rightPart.id)!!
        val afterParagraph = afterOwner.first.flow.paragraphs.single { it.id == rightPart.id }
        assertEquals(CUSTOM_A, afterParagraph.runs.single().format)
    }

    @Test
    fun `G8a - override 를 동반한 개행 단독은 새 문단 입력을 override 서식으로 착지시킨다`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("\n", overrideFormat = BOLD_48)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val rightPart = paragraphs[1]

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = rightPart.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = rightPart.id, charOffset = 0)),
            command = EditorCommand.InsertText("z")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(rightPart.id)!!
        val afterParagraph = afterOwner.first.flow.paragraphs.single { it.id == rightPart.id }
        assertEquals(BOLD_48, afterParagraph.runs.single().format)
    }

    @Test
    fun `G8b - 개행 다음 혼합 텍스트는 override 서식을 두번째 문단으로 전파한다`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("\nHello", overrideFormat = BOLD_48)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val secondParagraph = paragraphs[1]
        assertEquals("Hello", secondParagraph.runs.joinToString("") { it.text })
        assertEquals(BOLD_48, secondParagraph.runs.single().format)
    }

    @Test
    fun `G9 - InsertText 내부 개행은 다음 segment 를 직전 서식으로 승계한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("X" to CUSTOM_A))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("A\nB")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        assertEquals("XA", paragraphs[0].runs.joinToString("") { it.text })
        assertEquals(CUSTOM_A, paragraphs[0].runs.single().format)
        assertEquals("B", paragraphs[1].runs.joinToString("") { it.text })
        assertEquals(CUSTOM_A, paragraphs[1].runs.single().format)
    }

    // =================================================================================
    // G10 — DeleteBackward 의 carrier 잔류 (사용자 Backspace 로 문단의 마지막 글자를 지운 뒤 재입력)
    // =================================================================================

    @Test
    fun `G10a - 단독 Run 문단 DeleteBackward 는 carrier 를 잔류시켜 재입력을 승계한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("X" to CUSTOM_A))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraph = owner.first.flow.paragraphs.single()
        assertEquals(1, paragraph.runs.size)
        assertEquals("", paragraph.runs.single().text)
        assertEquals(CUSTOM_A, paragraph.runs.single().format)

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = builder.paragraphIds[0], charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = builder.paragraphIds[0], charOffset = 0)),
            command = EditorCommand.InsertText("Y")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        assertEquals(CUSTOM_A, afterOwner.first.flow.paragraphs.single().runs.single().format)
    }

    @Test
    fun `G10b - 선두 carrier 보유 문단의 마지막 글자 삭제는 기존 carrier 를 그대로 생존시킨다 (통제)`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            listOf("" to BOLD_48, "a" to CUSTOM_A)
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraph = owner.first.flow.paragraphs.single()
        assertEquals(1, paragraph.runs.size)
        assertEquals("", paragraph.runs.single().text)
        assertEquals(BOLD_48, paragraph.runs.single().format)
    }

    // =================================================================================
    // G11a / G11b — DeletePage(EphemeralPage) 의 flow 범위 접합 (atFlowEnd / 접합 두 분기)
    // =================================================================================

    private fun caretAt(pageId: PageId): CaretPosition = CaretPosition(
        pageId = pageId,
        rect = RectEMU(left = 0, top = 0, right = 0, bottom = 0),
        baselineOffsetEmu = 0L
    )

    @Test
    fun `G11a - DeletePage 의 atFlowEnd 분기에서 joined 가 비면 carrier 를 시드한다`() {
        val goldFormat = CUSTOM_A
        val paragraphId = ParagraphId.generate()
        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Hello", format = goldFormat))
        )
        val ephemeralId = PageId.generate()
        val parentId = PageId.generate()
        val parent = PermanentPage(
            id = parentId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeral = EphemeralPage(
            id = ephemeralId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 1, endCharInPara = 0)
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(parent, ephemeral), metadata = null)
        val cursor = Cursor(paragraphId = paragraphId, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubCaretPosition = caretAt(ephemeralId)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(stubLayoutEngine.caretOf(document, cursor)!!.pageId)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.pages.first { it.id == parentId } as PermanentPage
        assertEquals(1, owner.flow.paragraphs.size)
        val joined = owner.flow.paragraphs.single()
        assertEquals(paragraphId, joined.id)
        assertEquals(1, joined.runs.size)
        assertEquals("", joined.runs.single().text)
        assertEquals(goldFormat, joined.runs.single().format)

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = joined.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = joined.id, charOffset = 0)),
            command = EditorCommand.InsertText("X")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(joined.id)!!
        val afterParagraph = afterOwner.first.flow.paragraphs.single { it.id == joined.id }
        assertEquals(goldFormat, afterParagraph.runs.first().format)
    }

    @Test
    fun `G11b - DeletePage 의 접합 분기에서 joined 가 비면 carrier 를 시드한다`() {
        val midFormat = CUSTOM_B
        val paragraphAId = ParagraphId.generate()
        val paragraphMidId = ParagraphId.generate()
        val paragraphTailId = ParagraphId.generate()
        val paragraphEmptyId = ParagraphId.generate()
        val paragraphZId = ParagraphId.generate()

        val paragraphA = Paragraph(
            id = paragraphAId,
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "A", CUSTOM_A))
        )
        val paragraphMid = Paragraph(
            id = paragraphMidId,
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "Mid", midFormat))
        )
        val paragraphTail = Paragraph(
            id = paragraphTailId,
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "XX", CUSTOM_A))
        )
        val paragraphEmpty = Paragraph(id = paragraphEmptyId, format = ParagraphFormat(), runs = emptyList())
        val paragraphZ = Paragraph(
            id = paragraphZId,
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "Z", CUSTOM_A))
        )

        val ephemeralId = PageId.generate()
        val parentId = PageId.generate()
        val parent = PermanentPage(
            id = parentId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(paragraphA, paragraphMid, paragraphTail, paragraphEmpty, paragraphZ)
            ),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeral = EphemeralPage(
            id = ephemeralId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 3, endCharInPara = 0)
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(parent, ephemeral), metadata = null)
        val cursor = Cursor(paragraphId = paragraphAId, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubCaretPosition = caretAt(ephemeralId)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(stubLayoutEngine.caretOf(document, cursor)!!.pageId)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.pages.first { it.id == parentId } as PermanentPage
        assertEquals(3, owner.flow.paragraphs.size)
        val joined = owner.flow.paragraphs[1]
        assertEquals(paragraphMidId, joined.id)
        assertEquals(1, joined.runs.size)
        assertEquals("", joined.runs.single().text)
        assertEquals(midFormat, joined.runs.single().format)

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = joined.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = joined.id, charOffset = 0)),
            command = EditorCommand.InsertText("Y")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(joined.id)!!
        val afterParagraph = afterOwner.first.flow.paragraphs.single { it.id == joined.id }
        assertEquals(midFormat, afterParagraph.runs.first().format)
    }

    // =================================================================================
    // G12 — InsertNewPageAfter 의 새 첫 문단 carrier (커서 문단의 F)
    // =================================================================================

    @Test
    fun `G12 - InsertNewPageAfter 는 새 첫 문단에 커서 문단의 F 를 carrier 로 시드한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("Hi" to CUSTOM_A))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = builder.permanentPageIds[0])
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val newPermanentPage = result.document.pages[1] as PermanentPage
        val newParagraph = newPermanentPage.flow.paragraphs.single()
        assertEquals(1, newParagraph.runs.size)
        assertEquals("", newParagraph.runs.single().text)
        assertEquals(CUSTOM_A, newParagraph.runs.single().format)

        val afterInsert = engine.execute(
            document = result.document,
            cursor = Cursor(paragraphId = newParagraph.id, charOffset = 0),
            selection = Selection.collapsed(Cursor(paragraphId = newParagraph.id, charOffset = 0)),
            command = EditorCommand.InsertText("N")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        val afterOwner = afterInsert.document.findOwningPermanentPage(newParagraph.id)!!
        assertEquals(CUSTOM_A, afterOwner.first.flow.paragraphs.single().runs.single().format)
    }

    // =================================================================================
    // G13 — Enter 후 Undo 1회의 분할 · carrier 동시 원복 (R2)
    // =================================================================================

    @Test
    fun `G13 - Enter 후 Undo 1회는 분할과 carrier 를 함께 원복한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("Hello" to CUSTOM_A))
        val originalDocument = builder.document
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)
        val localUndoStack = DefaultUndoStack(bufferWindowMs = 0L)
        val localEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = localUndoStack)

        val afterEnter = localEngine.execute(
            document = originalDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )
        assertEquals(ExecutionOutcome.Success, afterEnter.outcome)
        val owner = afterEnter.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val rightPart = owner.first.flow.paragraphs[1]
        assertEquals(1, rightPart.runs.size)
        assertEquals("", rightPart.runs.single().text)
        assertEquals(CUSTOM_A, rightPart.runs.single().format)

        val afterUndo = localEngine.execute(
            document = afterEnter.document,
            cursor = afterEnter.cursor,
            selection = afterEnter.selection,
            command = EditorCommand.Undo
        )
        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        assertSame(
            "Undo must restore the exact pre-Enter Document instance",
            originalDocument,
            afterUndo.document
        )
        val restoredOwner = afterUndo.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val restoredParagraphs = restoredOwner.first.flow.paragraphs
        assertEquals(
            "restored paragraphs count must revert from the post-Enter 2 back to the pre-Enter 1",
            1,
            restoredParagraphs.size
        )
        val restoredParagraph = restoredParagraphs.single()
        assertEquals("Hello", restoredParagraph.runs.single().text)
        assertEquals(CUSTOM_A, restoredParagraph.runs.single().format)
        assertEquals(cursor, afterUndo.cursor)
        assertEquals(selection, afterUndo.selection)
    }

    // =================================================================================
    // G14 — ParagraphFormat 원본 리터럴 보존 (통제, 비회귀)
    // =================================================================================

    @Test
    fun `G14 - ParagraphFormat 은 split 양쪽에 원본 리터럴로 보존된다`() {
        val originalParagraphFormat = ParagraphFormat(alignment = TextAlignment.CENTER, lineSpacing = 1.5f)
        val paragraphId = ParagraphId.generate()
        val paragraph = Paragraph(
            id = paragraphId,
            format = originalParagraphFormat,
            runs = listOf(Run(id = RunId.generate(), text = "HelloWorld", format = CUSTOM_A))
        )
        val pageId = PageId.generate()
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val cursor = Cursor(paragraphId = paragraphId, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(paragraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        assertEquals(
            "leftPart.format must equal the original ParagraphFormat literal",
            ParagraphFormat(alignment = TextAlignment.CENTER, lineSpacing = 1.5f),
            paragraphs[0].format
        )
        assertEquals(
            "rightPart.format must equal the original ParagraphFormat literal",
            ParagraphFormat(alignment = TextAlignment.CENTER, lineSpacing = 1.5f),
            paragraphs[1].format
        )
    }

    // =================================================================================
    // 문단 병합 정규화 3분기 — ParagraphRunEdits.mergeContent (DeleteBackward 병합 경유)
    // =================================================================================

    private fun singlePagePairDocument(head: Paragraph, tail: Paragraph): Document {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(head, tail)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    @Test
    fun `G15i - 병합 정규화는 빈 carrier 와 비어있지 않은 문단에서 carrier 를 제거하고 텍스트 서식을 보존한다`() {
        val headId = ParagraphId.generate()
        val tailId = ParagraphId.generate()
        val head = Paragraph(id = headId, format = ParagraphFormat(), runs = listOf(Run(RunId.generate(), "", FMT_Y)))
        val tail = Paragraph(
            id = tailId,
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "World", FMT_X))
        )
        val document = singlePagePairDocument(head, tail)
        val cursor = Cursor(paragraphId = tailId, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(headId)!!
        val merged = owner.first.flow.paragraphs.single()
        assertEquals(1, merged.runs.size)
        assertEquals("World", merged.runs.single().text)
        assertEquals(FMT_X, merged.runs.single().format)
    }

    @Test
    fun `G15ii - 병합 정규화는 carrier 대 carrier 에서 head carrier 1개를 보존한다`() {
        val headId = ParagraphId.generate()
        val tailId = ParagraphId.generate()
        val headRunId = RunId.generate()
        val head = Paragraph(id = headId, format = ParagraphFormat(), runs = listOf(Run(headRunId, "", FMT_X)))
        val tail = Paragraph(id = tailId, format = ParagraphFormat(), runs = listOf(Run(RunId.generate(), "", FMT_Y)))
        val document = singlePagePairDocument(head, tail)
        val cursor = Cursor(paragraphId = tailId, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(headId)!!
        val merged = owner.first.flow.paragraphs.single()
        assertEquals(1, merged.runs.size)
        assertEquals("", merged.runs.single().text)
        assertEquals(FMT_X, merged.runs.single().format)
        assertEquals(headRunId, merged.runs.single().id)
    }

    @Test
    fun `G15iii - legacy 무 carrier 문단끼리의 병합은 빈 runs 를 그대로 유지한다 (통제)`() {
        val headId = ParagraphId.generate()
        val tailId = ParagraphId.generate()
        val head = Paragraph(id = headId, format = ParagraphFormat(), runs = emptyList())
        val tail = Paragraph(id = tailId, format = ParagraphFormat(), runs = emptyList())
        val document = singlePagePairDocument(head, tail)
        val cursor = Cursor(paragraphId = tailId, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(headId)!!
        val merged = owner.first.flow.paragraphs.single()
        assertTrue("legacy 무 carrier 병합은 빈 runs 를 유지해야 한다", merged.runs.isEmpty())
    }

    // =================================================================================
    // G21~G23 — 삽입 시 이질 carrier 정리 규칙 (editor Spec §20.4, ADR-0041)
    // =================================================================================

    @Test
    fun `G21 - Case 2A 삽입은 override 이질 carrier 를 정리한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("" to BOLD_48))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("q", overrideFormat = ITALIC_FMT)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraph = owner.first.flow.paragraphs.single()
        assertEquals(1, paragraph.runs.size)
        assertTrue("no run may remain empty after insertion", paragraph.runs.none { it.text.isEmpty() })
        assertEquals("q", paragraph.runs.single().text)
        assertEquals(ITALIC_FMT, paragraph.runs.single().format)
    }

    /**
     * cursor(3) 은 문단 끝(마지막 Run "abc" 의 끝)이다 — 경계에서 직전 Run 과 다음 Run 이
     * 같은 자리(문단 끝에는 다음 Run 이 없음)이므로 착지 판정 변경과 무관하게 항상 성립한다.
     */
    @Test
    fun `G22 - Case 2B 삽입은 선두 carrier 를 문단 다른 위치 삽입 시 정리한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            listOf("" to BOLD_48, "abc" to PLAIN_FMT)
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("Z")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraph = owner.first.flow.paragraphs.single()
        assertTrue("no run may remain empty after insertion", paragraph.runs.none { it.text.isEmpty() })
        assertEquals(1, paragraph.runs.size)
        assertEquals("abcZ", paragraph.runs.single().text)
        assertEquals(PLAIN_FMT, paragraph.runs.single().format)
    }

    /**
     * `overrideFormat = FMT_X` 로 dispatch 되므로 본 케이스는 Case 2A(override 경로) — 문단
     * 중간 carrier fixture 는 override 삽입 전용이며 Case 2B(무 override) 착지 정책과는
     * 무관하다.
     */
    @Test
    fun `G23 - carrier 정리는 병합보다 먼저 적용된다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            listOf("AB" to FMT_X, "" to FMT_Y, "CD" to FMT_X)
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("Q", overrideFormat = FMT_X)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraph = owner.first.flow.paragraphs.single()
        assertEquals(1, paragraph.runs.size)
        assertEquals("ABQCD", paragraph.runs.single().text)
        assertEquals(FMT_X, paragraph.runs.single().format)
    }

    // =================================================================================
    // G24 — 범위 ApplyTextFormat 과 선두 carrier (editor Spec §20.4, ADR-0041)
    // =================================================================================

    @Test
    fun `G24 - 범위 ApplyTextFormat 은 선두 carrier 를 범위 안으로 포함한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            listOf("" to PLAIN_FMT, "abc" to PLAIN_FMT)
        )
        val startCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val endCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection(anchor = startCursor, focus = endCursor)

        val result = engine.execute(
            document = builder.document,
            cursor = startCursor,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraph = owner.first.flow.paragraphs.single()
        assertEquals(1, paragraph.runs.size)
        assertEquals("abc", paragraph.runs.single().text)
        val expectedPatched = TextFormat(fontSize = 60, bold = true)
        assertEquals(
            "carrier 위치의 patch 결과는 원본(PLAIN_FMT) 에 bold 만 얹은 전 필드 리터럴이어야 한다",
            expectedPatched,
            paragraph.runs.single().format
        )
        assertEquals(
            "findRunAtOffset(0) must resolve to the patched format",
            expectedPatched,
            paragraph.findRunAtOffset(0)!!.format
        )
    }

    @Test
    fun `G24b - 다중 문단 선택 중간의 carrier 전용 빈 문단도 patch 대상에 포함된다`() {
        val paragraphAId = ParagraphId.generate()
        val paragraphMidId = ParagraphId.generate()
        val paragraphCId = ParagraphId.generate()

        val paragraphA = Paragraph(
            id = paragraphAId,
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "AB", FMT_X))
        )
        val paragraphMid = Paragraph(
            id = paragraphMidId,
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "", FMT_Y))
        )
        val paragraphC = Paragraph(
            id = paragraphCId,
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "CD", FMT_X))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraphA, paragraphMid, paragraphC)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val startCursor = Cursor(paragraphId = paragraphAId, charOffset = 0)
        val endCursor = Cursor(paragraphId = paragraphCId, charOffset = 2)
        val selection = Selection(anchor = startCursor, focus = endCursor)

        val result = engine.execute(
            document = document,
            cursor = startCursor,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(paragraphMidId)!!
        val midParagraph = owner.first.flow.paragraphs.single { it.id == paragraphMidId }
        assertEquals(1, midParagraph.runs.size)
        assertEquals("", midParagraph.runs.single().text)
        assertEquals(
            "다중 문단 선택 안 carrier 전용 빈 문단도 원본(FMT_Y) 에 bold 를 얹은 전 필드 리터럴로 patch 되어야 한다",
            TextFormat(fontFamily = FontFamily.MONOSPACE, fontSize = 50, strikethrough = true, bold = true),
            midParagraph.runs.single().format
        )
    }

    @Test
    fun `G24c - carrier 전용 빈 문단에서 collapsed ApplyTextFormat 은 carrier 를 갱신하지 않는다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("" to PLAIN_FMT))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertTrue(
            "collapsed selection 의 ApplyTextFormat 은 NoOp 이어야 한다 — carrier 는 pendingFormat 경로로만 갱신된다",
            result.outcome is ExecutionOutcome.NoOp
        )
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraph = owner.first.flow.paragraphs.single()
        assertEquals(1, paragraph.runs.size)
        assertEquals("", paragraph.runs.single().text)
        assertEquals(
            "collapsed ApplyTextFormat 이후에도 carrier 서식은 원본 리터럴 그대로여야 한다",
            PLAIN_FMT,
            paragraph.runs.single().format
        )
    }

    // =================================================================================
    // G12b — InsertNewPageAfter 는 anchor 가 아니라 cursor 문단의 F 를 승계한다
    // =================================================================================

    @Test
    fun `G12b - InsertNewPageAfter 는 anchor 페이지와 무관하게 cursor 문단의 F 를 carrier 로 시드한다`() {
        val anchorParagraphId = ParagraphId.generate()
        val cursorParagraphId = ParagraphId.generate()
        val anchorPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = anchorParagraphId,
                        format = ParagraphFormat(),
                        runs = listOf(Run(RunId.generate(), "Hi", CUSTOM_A))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val cursorPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = cursorParagraphId,
                        format = ParagraphFormat(),
                        runs = listOf(Run(RunId.generate(), "Yo", CUSTOM_B))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(anchorPage, cursorPage), metadata = null)
        val cursor = Cursor(paragraphId = cursorParagraphId, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = anchorPage.id)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val newPermanentPage = result.document.pages[1] as PermanentPage
        val newParagraph = newPermanentPage.flow.paragraphs.single()
        assertEquals(1, newParagraph.runs.size)
        assertEquals("", newParagraph.runs.single().text)
        assertEquals(
            "새 페이지 carrier 는 anchor 문단(CUSTOM_A) 이 아니라 cursor 문단(CUSTOM_B) 의 서식을 승계해야 한다",
            CUSTOM_B,
            newParagraph.runs.single().format
        )
    }

    // =================================================================================
    // G12c — 비-collapsed 선택 위 InsertNewPageAfter 는 선택 시작점의 삽입 base 를 승계한다
    // =================================================================================

    @Test
    fun `G12c - 비-collapsed 선택 위 InsertNewPageAfter 는 focus 가 아니라 선택 시작점의 삽입 base 를 carrier 로 시드한다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            listOf("Hello" to PLAIN_FMT, "World" to BOLD_48)
        )
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 8)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = builder.permanentPageIds[0])
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val newPermanentPage = result.document.pages[1] as PermanentPage
        val newParagraph = newPermanentPage.flow.paragraphs.single()
        assertEquals(1, newParagraph.runs.size)
        assertEquals("", newParagraph.runs.single().text)
        assertEquals(
            "carrier 는 focus(offset 8, World, BOLD_48) 가 아니라 선택 시작점(offset 2, Hello, " +
                "PLAIN_FMT) 의 삽입 base 를 승계해야 한다",
            PLAIN_FMT,
            newParagraph.runs.single().format
        )
    }

    /**
     * 흐름 횡단 forward 선택(PA "Hello"@2 → PB "World"@3, 커서 = focus) 위 새 페이지 삽입 — 위치는
     * anchor 로 실은 PA 뒤이고, 첫 문단 서식은 anchor 와 별개로 선택 시작점의 삽입 base(PA 평문)에서
     * 온다(ADR-0137). focus 가 있는 PB 의 굵은 서식은 원천이 아니다.
     */
    @Test
    fun `G12d - 흐름 횡단 forward 선택 위 InsertNewPageAfter 는 끝 흐름 focus 가 아니라 시작 흐름 선택 시작점의 삽입 base 를 carrier 로 시드한다`() {
        val paraA = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Hello", format = PLAIN_FMT))
        )
        val paraB = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "World", format = BOLD_48))
        )
        val pageA = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paraA)),
            ephemeralPageIds = emptyList()
        )
        val pageB = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paraB)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB), metadata = null)
        val anchor = Cursor(paraA.id, 2)
        val focus = Cursor(paraB.id, 3)

        val result = engine.execute(
            document = document,
            cursor = focus,
            selection = Selection(anchor = anchor, focus = focus),
            command = EditorCommand.InsertNewPageAfter(anchorPageId = pageA.id)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(3, result.document.pages.size)
        assertEquals(pageA.id, result.document.pages[0].id)
        assertEquals(pageB.id, result.document.pages[2].id)
        val newParagraph = (result.document.pages[1] as PermanentPage).flow.paragraphs.single()
        assertEquals("", newParagraph.runs.single().text)
        assertEquals(
            "carrier 는 focus(PB \"World\"@3, BOLD_48) 가 아니라 선택 시작점(PA \"Hello\"@2, PLAIN_FMT) 의 " +
                "삽입 base 를 승계해야 한다",
            PLAIN_FMT,
            newParagraph.runs.single().format
        )
    }
}
