package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 단위 테스트 — [PageTextSelection] (`anchorPoint` / `rangeOf` / `isFullySelected`,
 * editor Spec §24.8).
 *
 * `rangeOf` 의 끝점 정규형(editor Spec §24.8 끝점 정규형 — 문단 break 제외)과 상한 밖 입력 가드를 ⓐ~ⓜ 케이스로
 * 실측한다.
 */
class PageTextSelectionTest {

    private fun paragraphOf(text: String): Paragraph =
        Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat())))

    private fun emptyParagraph(): Paragraph =
        Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = emptyList())

    private fun permanentPageOf(paragraphs: List<Paragraph>, childIds: List<PageId> = emptyList()): PermanentPage =
        PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = childIds
        )

    private fun ephemeralPageOf(range: FlowRange, id: PageId = PageId.generate()): EphemeralPage =
        EphemeralPage(id = id, pageSettings = PageSettings(), overlays = emptyList(), flowRange = range)

    private fun documentOf(vararg pages: Page): Document = Document(id = DocumentId.generate(), pages = pages.toList(), metadata = null)

    // =================================================================================
    // rangeOf — ⓐ~ⓜ
    // =================================================================================

    @Test
    fun `rangeOf a - childless PermanentPage covers whole flow`() {
        val paragraphs = listOf(paragraphOf("AAA"), paragraphOf("BBB"), paragraphOf("CC"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)

        val range = PageTextSelection.rangeOf(document, page.id)

        assertEquals(Selection(Cursor(paragraphs[0].id, 0), Cursor(paragraphs[2].id, 2)), range)
    }

    @Test
    fun `rangeOf b - first child starting at a paragraph boundary excludes the break`() {
        val paragraphs = listOf(paragraphOf("AAA"), paragraphOf("BBB"), paragraphOf("CCC"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(2, 0, 3, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        val range = PageTextSelection.rangeOf(document, page.id)

        assertEquals(Selection(Cursor(paragraphs[0].id, 0), Cursor(paragraphs[1].id, 3)), range)
    }

    @Test
    fun `rangeOf c - first child starting mid-paragraph keeps the char offset`() {
        val paragraphs = listOf(paragraphOf("AAA"), paragraphOf("BBBBBBBBBB"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(1, 5, 2, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        val range = PageTextSelection.rangeOf(document, page.id)

        assertEquals(Selection(Cursor(paragraphs[0].id, 0), Cursor(paragraphs[1].id, 5)), range)
    }

    @Test
    fun `rangeOf d - EphemeralPage band ending at a paragraph boundary excludes the break`() {
        val paragraphs = listOf(paragraphOf("A0"), paragraphOf("A1"), paragraphOf("A2"), paragraphOf("A3"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(2, 0, 4, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        val range = PageTextSelection.rangeOf(document, childId)

        assertEquals(Selection(Cursor(paragraphs[2].id, 0), Cursor(paragraphs[3].id, 2)), range)
    }

    @Test
    fun `rangeOf e - EphemeralPage band fully inside a single paragraph keeps both offsets`() {
        val paragraphs = listOf(paragraphOf("X0"), paragraphOf("X1"), paragraphOf("0123456789"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(2, 3, 2, 9), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        val range = PageTextSelection.rangeOf(document, childId)

        assertEquals(Selection(Cursor(paragraphs[2].id, 3), Cursor(paragraphs[2].id, 9)), range)
    }

    @Test
    fun `rangeOf f - last band ending at flow end excludes the trailing sentinel`() {
        val paragraphs = listOf(paragraphOf("P0"), paragraphOf("P1"), paragraphOf("P2"), paragraphOf("P3"), paragraphOf("P4Last"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(3, 0, 5, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        val range = PageTextSelection.rangeOf(document, childId)

        assertEquals(Selection(Cursor(paragraphs[3].id, 0), Cursor(paragraphs[4].id, 6)), range)
    }

    @Test
    fun `rangeOf g - lone empty paragraph page has no selectable text`() {
        val page = permanentPageOf(listOf(emptyParagraph()))
        val document = documentOf(page)

        assertNull(PageTextSelection.rangeOf(document, page.id))
    }

    @Test
    fun `rangeOf h - empty EphemeralPage band has no selectable text`() {
        val paragraphs = listOf(paragraphOf("A0"), paragraphOf("A1"), paragraphOf("A2"), paragraphOf("A3"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(2, 0, 2, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        assertNull(PageTextSelection.rangeOf(document, childId))
    }

    @Test
    fun `rangeOf i - unresolvable pageId returns null`() {
        val page = permanentPageOf(listOf(paragraphOf("A")))
        val document = documentOf(page)

        assertNull(PageTextSelection.rangeOf(document, PageId.generate()))
    }

    @Test
    fun `rangeOf i2 - orphan EphemeralPage returns null`() {
        val orphanChild = ephemeralPageOf(FlowRange(0, 0, 1, 0))
        val page = permanentPageOf(listOf(paragraphOf("A0")))
        val document = documentOf(page, orphanChild)

        assertNull(PageTextSelection.rangeOf(document, orphanChild.id))
    }

    @Test
    fun `rangeOf j - start char offset beyond paragraph length returns null`() {
        val paragraphs = listOf(paragraphOf("Hi"), paragraphOf("Rest"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(0, 99, 1, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        assertNull(PageTextSelection.rangeOf(document, childId))
    }

    @Test
    fun `rangeOf k - first child flowRange starting at the flow head has no selectable text`() {
        // 부모가 전부 넘쳐 표시 밴드가 빈 PermanentPage — 첫 자식 flowRange 시작이 (0,0).
        val paragraphs = listOf(paragraphOf("A0"), paragraphOf("A1"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(0, 0, 2, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        assertNull(PageTextSelection.rangeOf(document, page.id))
    }

    @Test
    fun `rangeOf l - EphemeralPage band with an out-of-range endParaIndex returns null`() {
        // I-EP4 위반(endParaIndex 가 owner flow 크기 밖) — 문단 경계형 접기 갈래가 상한 검사
        // 없이 인덱싱하면 IndexOutOfBoundsException 으로 샌다.
        val paragraphs = listOf(paragraphOf("A0"), paragraphOf("A1"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(0, 0, paragraphs.size + 2, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        assertNull(PageTextSelection.rangeOf(document, childId))
    }

    @Test
    fun `rangeOf m - PermanentPage with first child startParaIndex beyond flow size returns null`() {
        // I-EP4 위반 — 첫 자식 flowRange.startParaIndex 가 owner flow 크기를 넘는 형상
        // (세대 발산 · seam mismatch 형상)도 같은 접기 갈래를 거친다.
        val paragraphs = listOf(paragraphOf("A0"), paragraphOf("A1"))
        val childId = PageId.generate()
        val child = ephemeralPageOf(FlowRange(paragraphs.size + 3, 0, paragraphs.size + 3, 0), childId)
        val page = permanentPageOf(paragraphs, childIds = listOf(childId))
        val document = documentOf(page, child)

        assertNull(PageTextSelection.rangeOf(document, page.id))
    }

    // =================================================================================
    // spannedRange (ADR-0136) — F3p: 흐름 A(문단 A0·A1, A1 을 담는 자식 EphemeralPage EA)
    // + 흐름 B(문단 B0·B1, 자식 없음).
    // =================================================================================

    private data class F3p(
        val document: Document,
        val a0: Paragraph,
        val a1: Paragraph,
        val b0: Paragraph,
        val b1: Paragraph
    )

    private fun f3pDocument(): F3p {
        val a0 = paragraphOf("Hello")
        val a1 = paragraphOf("Alpha")
        val b0 = paragraphOf("World")
        val b1 = paragraphOf("Beta")
        val childId = PageId.generate()
        val pageA = permanentPageOf(listOf(a0, a1), childIds = listOf(childId))
        val child = ephemeralPageOf(FlowRange(1, 0, 2, 0), childId)
        val pageB = permanentPageOf(listOf(b0, b1))
        val document = documentOf(pageA, child, pageB)
        return F3p(document, a0, a1, b0, b1)
    }

    @Test
    fun `spannedRange returns null for a collapsed selection`() {
        val f3p = f3pDocument()
        val cursor = Cursor(f3p.a0.id, 2)

        assertNull(PageTextSelection.spannedRange(f3p.document, Selection.collapsed(cursor)))
    }

    @Test
    fun `spannedRange returns null when the selection overlaps only one visual page`() {
        val f3p = f3pDocument()
        val selection = Selection(Cursor(f3p.a0.id, 0), Cursor(f3p.a0.id, 3))

        assertNull(PageTextSelection.spannedRange(f3p.document, selection))
    }

    @Test
    fun `spannedRange spans the first and last overlapping visual page across two flows`() {
        val f3p = f3pDocument()
        val selection = Selection(Cursor(f3p.a1.id, 2), Cursor(f3p.b0.id, 3))

        val range = PageTextSelection.spannedRange(f3p.document, selection)

        assertEquals(Selection(Cursor(f3p.a1.id, 0), Cursor(f3p.b1.id, 4)), range)
    }

    @Test
    fun `spannedRange normalizes a backward selection to the same span as its forward counterpart`() {
        val f3p = f3pDocument()
        val selection = Selection(Cursor(f3p.b0.id, 3), Cursor(f3p.a1.id, 2))

        val range = PageTextSelection.spannedRange(f3p.document, selection)

        assertEquals(Selection(Cursor(f3p.a1.id, 0), Cursor(f3p.b1.id, 4)), range)
    }

    @Test
    fun `spannedRange excludes a page whose normalized end exactly equals the selection start`() {
        val f3p = f3pDocument()
        // (a0,5) 는 PA(흐름 A owner 자신) 의 정규형 끝과 정확히 같다 — PA 는 걸치지 않는다.
        val selection = Selection(Cursor(f3p.a0.id, 5), Cursor(f3p.b0.id, 2))

        val range = PageTextSelection.spannedRange(f3p.document, selection)

        assertEquals(Selection(Cursor(f3p.a1.id, 0), Cursor(f3p.b1.id, 4)), range)
    }

    @Test
    fun `spannedRange within a single flow spans two visual pages of the same owner`() {
        val f3p = f3pDocument()
        val selection = Selection(Cursor(f3p.a0.id, 2), Cursor(f3p.a1.id, 3))

        val range = PageTextSelection.spannedRange(f3p.document, selection)

        assertEquals(Selection(Cursor(f3p.a0.id, 0), Cursor(f3p.a1.id, 5)), range)
    }

    @Test
    fun `spannedRange returns null for a selection that only covers a flow boundary`() {
        val f3p = f3pDocument()
        val selection = Selection(Cursor(f3p.a1.id, 5), Cursor(f3p.b0.id, 0))

        assertNull(PageTextSelection.spannedRange(f3p.document, selection))
    }

    @Test
    fun `spannedRange spans three visual pages with a middle page from PA through PB`() {
        val f3p = f3pDocument()
        // PA·EA·PB 세 장 모두 1자 이상 걸친다 — 첫 PA 시작 ~ 끝 PB 끝(가운데 EA 는 범위 안).
        val selection = Selection(Cursor(f3p.a0.id, 2), Cursor(f3p.b0.id, 3))

        val range = PageTextSelection.spannedRange(f3p.document, selection)

        assertEquals(Selection(Cursor(f3p.a0.id, 0), Cursor(f3p.b1.id, 4)), range)
    }

    @Test
    fun `spannedRange returns null for a selection that only covers an auto-split page boundary within one flow`() {
        val f3p = f3pDocument()
        // PA 끝(a0,5) ~ EA 시작(a1,0) — 같은 흐름 자동 분할 경계의 문단 break 만 덮는다. 경계 종류가
        // 흐름 경계일 때와 같은 처분(0 장 → null)이다.
        val selection = Selection(Cursor(f3p.a0.id, 5), Cursor(f3p.a1.id, 0))

        assertNull(PageTextSelection.spannedRange(f3p.document, selection))
    }

    // =================================================================================
    // anchorPoint
    // =================================================================================

    @Test
    fun `anchorPoint returns cursor when selection is collapsed`() {
        val paragraphs = listOf(paragraphOf("Hello"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val cursor = Cursor(paragraphs[0].id, 2)

        val point = PageTextSelection.anchorPoint(document, cursor, Selection.collapsed(cursor))

        assertEquals(cursor, point)
    }

    @Test
    fun `anchorPoint returns document-order start for a forward selection`() {
        val paragraphs = listOf(paragraphOf("Hello"), paragraphOf("World"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val anchor = Cursor(paragraphs[0].id, 1)
        val focus = Cursor(paragraphs[1].id, 2)

        val point = PageTextSelection.anchorPoint(document, focus, Selection(anchor, focus))

        assertEquals(anchor, point)
    }

    @Test
    fun `anchorPoint returns document-order start for a backward selection`() {
        val paragraphs = listOf(paragraphOf("Hello"), paragraphOf("World"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val anchor = Cursor(paragraphs[1].id, 2)
        val focus = Cursor(paragraphs[0].id, 1)

        val point = PageTextSelection.anchorPoint(document, anchor, Selection(anchor, focus))

        assertEquals(focus, point)
    }

    /**
     * collapsed 면 [affinity] 도 보존한다(하이라이트 정규화가 소비 시점의 caret 축까지
     * 바꾸지 않는다).
     */
    @Test
    fun `anchorPoint preserves the cursor's own affinity when selection is collapsed`() {
        val paragraphs = listOf(paragraphOf("Hello"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val cursor = Cursor(paragraphs[0].id, 2, CursorAffinity.Upstream)

        val point = PageTextSelection.anchorPoint(document, cursor, Selection.collapsed(cursor))

        assertEquals(cursor, point)
        assertEquals(CursorAffinity.Upstream, point.affinity)
    }

    /**
     * 비-collapsed 면 정렬 start 를 Downstream 으로 정규화한다. start 자신이 Upstream
     * 이어도 결과는 Downstream — 하이라이트 시작(반개구간 첫 글자)과 표시 페이지 판정이 갈리지
     * 않게 하는 처분이다(ADR-0093).
     */
    @Test
    fun `anchorPoint normalizes the document-order start to Downstream even when it carries Upstream`() {
        val paragraphs = listOf(paragraphOf("Hello"), paragraphOf("World"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val anchor = Cursor(paragraphs[0].id, 1, CursorAffinity.Upstream)
        val focus = Cursor(paragraphs[1].id, 2)

        val point = PageTextSelection.anchorPoint(document, focus, Selection(anchor, focus))

        assertEquals(Cursor(paragraphs[0].id, 1, CursorAffinity.Downstream), point)
    }

    // =================================================================================
    // anchorOwner
    // =================================================================================

    @Test
    fun `anchorOwner returns cursor's owner when selection is collapsed`() {
        val paragraphs = listOf(paragraphOf("Hello"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val cursor = Cursor(paragraphs[0].id, 2)

        val owner = PageTextSelection.anchorOwner(document, cursor, Selection.collapsed(cursor))

        assertEquals(page.id, owner?.id)
    }

    @Test
    fun `anchorOwner returns the first flow's owner for a forward cross-flow selection`() {
        val pageA = permanentPageOf(listOf(paragraphOf("Hello")))
        val pageB = permanentPageOf(listOf(paragraphOf("World")))
        val document = documentOf(pageA, pageB)
        val anchor = Cursor(pageA.flow.paragraphs[0].id, 1)
        val focus = Cursor(pageB.flow.paragraphs[0].id, 2)

        val owner = PageTextSelection.anchorOwner(document, focus, Selection(anchor, focus))

        assertEquals(pageA.id, owner?.id)
    }

    @Test
    fun `anchorOwner returns the first flow's owner for a backward cross-flow selection`() {
        val pageA = permanentPageOf(listOf(paragraphOf("Hello")))
        val pageB = permanentPageOf(listOf(paragraphOf("World")))
        val document = documentOf(pageA, pageB)
        val anchor = Cursor(pageB.flow.paragraphs[0].id, 2)
        val focus = Cursor(pageA.flow.paragraphs[0].id, 1)

        val owner = PageTextSelection.anchorOwner(document, anchor, Selection(anchor, focus))

        assertEquals(
            "backward 선택의 시작점은 focus 다 — anchorOwner 는 anchor 가 아니라 focus 소유 페이지를 돌린다",
            pageA.id,
            owner?.id
        )
    }

    @Test
    fun `anchorOwner returns null when the anchor point's paragraph is unresolvable`() {
        val page = permanentPageOf(listOf(paragraphOf("Hello")))
        val document = documentOf(page)
        val danglingCursor = Cursor(ParagraphId.generate(), 0)

        val owner = PageTextSelection.anchorOwner(document, danglingCursor, Selection.collapsed(danglingCursor))

        assertEquals(null, owner)
    }

    // =================================================================================
    // isFullySelected
    // =================================================================================

    @Test
    fun `isFullySelected is true for a forward selection matching the range`() {
        val paragraphs = listOf(paragraphOf("Hello"), paragraphOf("World"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val range = PageTextSelection.rangeOf(document, page.id)!!

        assertTrue(PageTextSelection.isFullySelected(document, range, range))
    }

    @Test
    fun `isFullySelected is true for a backward selection matching the range`() {
        val paragraphs = listOf(paragraphOf("Hello"), paragraphOf("World"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val range = PageTextSelection.rangeOf(document, page.id)!!
        val backward = Selection(anchor = range.focus, focus = range.anchor)

        assertTrue(PageTextSelection.isFullySelected(document, backward, range))
    }

    @Test
    fun `isFullySelected is false for a partial selection`() {
        val paragraphs = listOf(paragraphOf("Hello"), paragraphOf("World"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val range = PageTextSelection.rangeOf(document, page.id)!!
        val partial = Selection(anchor = range.anchor, focus = Cursor(paragraphs[0].id, 2))

        assertFalse(PageTextSelection.isFullySelected(document, partial, range))
    }

    /**
     * 논리 위치 전용 비교 — [samePositionAs] 로 판정하므로 focus 가 upstream 이어도(같은 논리
     * 위치) 여전히 전부 선택으로 판정한다(예: 줄 끝 upstream 커서로 전체 선택 완료).
     */
    @Test
    fun `isFullySelected is true when the focus carries Upstream affinity but the same logical position (samePositionAs)`() {
        val paragraphs = listOf(paragraphOf("Hello"), paragraphOf("World"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val range = PageTextSelection.rangeOf(document, page.id)!!
        val upstreamFocus =
            Selection(anchor = range.anchor, focus = range.focus.copy(affinity = CursorAffinity.Upstream))

        assertTrue(PageTextSelection.isFullySelected(document, upstreamFocus, range))
    }

    @Test
    fun `isFullySelected is false for a collapsed selection`() {
        val paragraphs = listOf(paragraphOf("Hello"), paragraphOf("World"))
        val page = permanentPageOf(paragraphs)
        val document = documentOf(page)
        val range = PageTextSelection.rangeOf(document, page.id)!!
        val collapsed = Selection.collapsed(range.anchor)

        assertFalse(PageTextSelection.isFullySelected(document, collapsed, range))
    }
}
