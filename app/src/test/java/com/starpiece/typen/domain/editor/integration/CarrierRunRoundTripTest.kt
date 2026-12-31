package com.starpiece.typen.domain.editor.integration

import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.FontFamily
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.storage.testing.deserializeDocument
import com.starpiece.typen.core.storage.testing.serialize
import com.starpiece.typen.core.storage.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 빈 문단 문자 서식 carrier(zero-length Run)의 `.typen` 직렬화 round-trip 가드 (guard-first).
 *
 * G16 은 실 [EditorEngineImpl](+ [StubLayoutEngine])로 Enter 를 실행해 얻은 [Document] 를
 * ZIP round-trip 시켜 carrier 가 파일에 영속되는지 확인하고(엔진 산출물 경유 — carrier 시드
 * 로직이 아직 없는 pre-fix 상태에서는 RED), G17 은 손으로 구성한 carrier 형상(비어있지 않은
 * 문단 선두의 zero-length Run)이 이미 직렬화 가능함을 확인한다(기존 모델 능력 — GREEN 예상).
 *
 * @see com.starpiece.typen.domain.editor.EditorEngineImplFormatInheritanceTest
 */
class CarrierRunRoundTripTest : BaseTest() {

    private val serializer = testTypenSerializer()

    private val customFormat = TextFormat(
        fontFamily = FontFamily.SERIF,
        fontSize = 84,
        bold = true,
        underline = true,
        color = 0xFF446688.toInt()
    )

    @Test
    fun `G16 - 실 엔진의 Enter carrier 는 typen round-trip 후에도 보존된다`() {
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(listOf("Hello" to customFormat))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation())

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )
        assertEquals(ExecutionOutcome.Success, result.outcome)

        val out = ByteArrayOutputStream()
        serializer.serialize(result.document, out)
        val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

        val owner = restored.findOwningPermanentPage(builder.paragraphIds[0])!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        val rightPart = paragraphs[1]
        assertEquals(1, rightPart.runs.size)
        assertEquals("", rightPart.runs.single().text)
        assertEquals(customFormat, rightPart.runs.single().format)
    }

    @Test
    fun `G17 - 비어있지 않은 문단 선두 carrier 형상은 typen round-trip 후에도 보존된다`() {
        val carrierFormat = TextFormat(bold = true, fontSize = 96, color = 0xFF112233.toInt())
        val textFormat = TextFormat(fontSize = 60)
        val paragraphId = ParagraphId.generate()
        val carrierRunId = RunId.generate()
        val textRunId = RunId.generate()
        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = listOf(
                Run(id = carrierRunId, text = "", format = carrierFormat),
                Run(id = textRunId, text = "CD", format = textFormat)
            )
        )
        val pageId = PageId.generate()
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val original = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)
        val restored = serializer.deserializeDocument(ByteArrayInputStream(out.toByteArray()))

        val restoredPage = restored.pages.first { it.id == pageId } as PermanentPage
        val restoredParagraph = restoredPage.flow.paragraphs.single()
        assertEquals(2, restoredParagraph.runs.size)
        assertEquals("", restoredParagraph.runs[0].text)
        assertEquals(carrierFormat, restoredParagraph.runs[0].format)
        assertEquals("CD", restoredParagraph.runs[1].text)
        assertEquals(textFormat, restoredParagraph.runs[1].format)
    }
}
