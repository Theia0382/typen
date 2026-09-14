package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 단위 테스트 — [orderSelectionByDocumentPosition] / [orderSelectionByDocumentPositionOrNull]
 * (`SelectionOrdering.kt`).
 *
 * `EditorEngineImpl.querySelectionBounds` 안에 있던 본문이 top-level 함수로 승격된 대상 —
 * 동작 자체는 변경 없음(`EditorEngineImplCursorTest.kt` 의 기존 가드가 그 회귀를 봉인).
 * null 전파 변형은 미해상 끝점에서 `null`, 양 끝점 해상 시 비-null 변형과 동일 결과를 낸다.
 */
class SelectionOrderingTest {

    @Test
    fun `anchor before focus in same paragraph stays in order`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val anchor = Cursor(builder.paragraphIds[0], 0)
        val focus = Cursor(builder.paragraphIds[0], 5)
        val selection = Selection(anchor = anchor, focus = focus)

        val ordered = orderSelectionByDocumentPosition(builder.document, selection)

        assertEquals(anchor, ordered.start)
        assertEquals(focus, ordered.end)
    }

    @Test
    fun `anchor after focus in same paragraph is swapped`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val anchor = Cursor(builder.paragraphIds[0], 5)
        val focus = Cursor(builder.paragraphIds[0], 0)
        val selection = Selection(anchor = anchor, focus = focus)

        val ordered = orderSelectionByDocumentPosition(builder.document, selection)

        assertEquals(focus, ordered.start)
        assertEquals(anchor, ordered.end)
    }

    @Test
    fun `anchor in later paragraph and focus in earlier paragraph is swapped`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First", "Second", "Third"))
        val anchor = Cursor(builder.paragraphIds[2], 1)
        val focus = Cursor(builder.paragraphIds[0], 2)
        val selection = Selection(anchor = anchor, focus = focus)

        val ordered = orderSelectionByDocumentPosition(builder.document, selection)

        assertEquals(focus, ordered.start)
        assertEquals(anchor, ordered.end)
    }

    @Test
    fun `anchor in earlier paragraph and focus in later paragraph stays in order`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First", "Second", "Third"))
        val anchor = Cursor(builder.paragraphIds[0], 2)
        val focus = Cursor(builder.paragraphIds[2], 1)
        val selection = Selection(anchor = anchor, focus = focus)

        val ordered = orderSelectionByDocumentPosition(builder.document, selection)

        assertEquals(anchor, ordered.start)
        assertEquals(focus, ordered.end)
    }

    @Test
    fun `cross-PermanentPage selection orders by page order`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page one text", "Page two text")
        val anchor = Cursor(builder.paragraphIds[1], 3)
        val focus = Cursor(builder.paragraphIds[0], 0)
        val selection = Selection(anchor = anchor, focus = focus)

        val ordered = orderSelectionByDocumentPosition(builder.document, selection)

        assertEquals(focus, ordered.start)
        assertEquals(anchor, ordered.end)
    }

    @Test
    fun `unresolvable focus paragraph falls back to anchor-first ordering`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val anchor = Cursor(builder.paragraphIds[0], 3)
        val danglingFocus = Cursor(ParagraphId.generate(), 0)
        val selection = Selection(anchor = anchor, focus = danglingFocus)

        val ordered = orderSelectionByDocumentPosition(builder.document, selection)

        assertEquals(anchor, ordered.start)
        assertEquals(danglingFocus, ordered.end)
    }

    @Test
    fun `unresolvable anchor paragraph falls back to anchor-first ordering`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val danglingAnchor = Cursor(ParagraphId.generate(), 0)
        val focus = Cursor(builder.paragraphIds[0], 3)
        val selection = Selection(anchor = danglingAnchor, focus = focus)

        val ordered = orderSelectionByDocumentPosition(builder.document, selection)

        assertEquals(danglingAnchor, ordered.start)
        assertEquals(focus, ordered.end)
    }

    @Test
    fun `OrNull variant returns null when focus paragraph is unresolvable`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val anchor = Cursor(builder.paragraphIds[0], 3)
        val danglingFocus = Cursor(ParagraphId.generate(), 0)
        val selection = Selection(anchor = anchor, focus = danglingFocus)

        assertNull(orderSelectionByDocumentPositionOrNull(builder.document, selection))
    }

    @Test
    fun `OrNull variant returns null when anchor paragraph is unresolvable`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val danglingAnchor = Cursor(ParagraphId.generate(), 0)
        val focus = Cursor(builder.paragraphIds[0], 3)
        val selection = Selection(anchor = danglingAnchor, focus = focus)

        assertNull(orderSelectionByDocumentPositionOrNull(builder.document, selection))
    }

    @Test
    fun `OrNull variant swaps reversed cross-paragraph endpoints like the non-null variant`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First", "Second", "Third"))
        val anchor = Cursor(builder.paragraphIds[2], 1)
        val focus = Cursor(builder.paragraphIds[0], 2)
        val selection = Selection(anchor = anchor, focus = focus)

        val ordered = orderSelectionByDocumentPositionOrNull(builder.document, selection)

        assertEquals(OrderedSelection(start = focus, end = anchor), ordered)
        assertEquals(orderSelectionByDocumentPosition(builder.document, selection), ordered)
    }
}
