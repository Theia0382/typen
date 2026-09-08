package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 단위 테스트 — [SelectionFormat.insertionBase] (editor Spec §4.1.4, P4/P23).
 *
 * # 검증 영역(T11)
 *
 * - collapsed 선택 = F(커서 문단, charOffset) — 경계에서는 직전 Run.
 * - 비-collapsed 선택 = 전방 경계 — 경계에서는 다음 Run, zero-length carrier 는 건너뜀,
 *   그 offset 이후 실 문자가 없으면 F 로 폴백.
 * - 문단 미해상 → null.
 */
class SelectionFormatTest {

    @Test
    fun `collapsed selection at a run boundary should return the previous run's format`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("Bold" to TextFormat(bold = true), "Plain" to TextFormat(bold = false))
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 4)

        val base = SelectionFormat.insertionBase(builder.document, Selection.collapsed(cursor))

        assertEquals(TextFormat(bold = true), base)
    }

    @Test
    fun `collapsed selection inside a run should return that run's format`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("Bold" to TextFormat(bold = true), "Plain" to TextFormat(bold = false))
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 6)

        val base = SelectionFormat.insertionBase(builder.document, Selection.collapsed(cursor))

        assertEquals(TextFormat(bold = false), base)
    }

    @Test
    fun `non collapsed selection starting exactly at a run boundary should return the following run's format`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("Plain" to TextFormat(bold = false), "Bold" to TextFormat(bold = true))
        )
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 5),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 8)
        )

        val base = SelectionFormat.insertionBase(builder.document, selection)

        assertEquals(
            "the selection's first actual character belongs to the following run, not the preceding one",
            TextFormat(bold = true),
            base
        )
    }

    @Test
    fun `non collapsed selection starting inside a run should return that run's format`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("Plain" to TextFormat(bold = false), "Bold" to TextFormat(bold = true))
        )
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 4)
        )

        val base = SelectionFormat.insertionBase(builder.document, selection)

        assertEquals(TextFormat(bold = false), base)
    }

    @Test
    fun `non collapsed selection starting at a leading zero length carrier should skip the carrier`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("" to TextFormat(bold = false), "Hi" to TextFormat(bold = true))
        )
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 0),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 2)
        )

        val base = SelectionFormat.insertionBase(builder.document, selection)

        assertEquals(TextFormat(bold = true), base)
    }

    @Test
    fun `non collapsed selection starting at the end of its paragraph should fall back to the boundary run's format`() {
        val pageId = PageId.generate()
        val firstParagraphId = ParagraphId.generate()
        val secondParagraphId = ParagraphId.generate()
        val firstParagraph = Paragraph(
            id = firstParagraphId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Hi", format = TextFormat(bold = true)))
        )
        val secondParagraph = Paragraph(
            id = secondParagraphId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "World", format = TextFormat(bold = false)))
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(firstParagraph, secondParagraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(permanentPage), metadata = null)
        val selection = Selection(
            anchor = Cursor(firstParagraphId, 2),
            focus = Cursor(secondParagraphId, 3)
        )

        val base = SelectionFormat.insertionBase(document, selection)

        assertEquals(
            "no character follows the start point in its own paragraph — falls back to the boundary run",
            TextFormat(bold = true),
            base
        )
    }

    @Test
    fun `collapsed selection with an unresolvable paragraph should return null`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingCursor = Cursor(ParagraphId.generate(), 0)

        val base = SelectionFormat.insertionBase(builder.document, Selection.collapsed(danglingCursor))

        assertNull(base)
    }

    @Test
    fun `non collapsed selection with an unresolvable start paragraph should return null`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingAnchor = Cursor(ParagraphId.generate(), 0)
        val focus = EditorEngineFixtures.cursorAt(builder, 0, 3)
        val selection = Selection(anchor = danglingAnchor, focus = focus)

        val base = SelectionFormat.insertionBase(builder.document, selection)

        assertNull(base)
    }
}
