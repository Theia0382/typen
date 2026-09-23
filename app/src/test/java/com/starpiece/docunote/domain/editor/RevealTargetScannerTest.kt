package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test

/**
 * 단위 테스트 — [computeRevealTarget].
 *
 * 문서 fixture 를 이 파일 안에서 직접 구성한다(다른 fixture 객체를 재사용하지 않는다 —
 * `EditorEngineFixtures` / `LayoutEngineV2Fixtures` 는 각자의 소비자 시나리오에 맞춰 조립된
 * 것이라, identity diff 전용 리터럴 기대값에는 이 파일이 직접 손으로 구성한 최소 fixture가
 * 더 정확하다). 예외는 leg f — 실 [LayoutEngineImpl] 재계산을 경유해야 하므로
 * [LayoutEngineV2Fixtures.overflowDocument] 를 그대로 쓴다.
 */
class RevealTargetScannerTest {

    // =================================================================================
    // 공용 fixture builder
    // =================================================================================

    private fun paragraph(text: String, id: ParagraphId = ParagraphId.generate()): Paragraph =
        Paragraph(
            id = id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
        )

    private fun permanentPage(
        id: PageId = PageId.generate(),
        pageSettings: PageSettings = PageSettings.DEFAULT,
        overlays: List<PageElement> = emptyList(),
        paragraphs: List<Paragraph>,
        ephemeralPageIds: List<PageId> = emptyList()
    ): PermanentPage = PermanentPage(
        id = id,
        pageSettings = pageSettings,
        overlays = overlays,
        flow = TextFlow(paragraphs = paragraphs),
        ephemeralPageIds = ephemeralPageIds
    )

    private fun document(pages: List<Page>): Document =
        Document(id = DocumentId.generate(), pages = pages, metadata = null)

    private fun stroke(id: ElementId, bounds: RectEMU): StrokeElement = StrokeElement(
        id = id,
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

    /**
     * `bounds` 고정 + `transform` 인자로 이동을 모델링하는 도형 fixture — 프로덕션 이동 경로
     * ([com.starpiece.docunote.application.viewmodel.element.ShapeElementRebuilder] 이 `bounds`
     * 를 바꾸지 않고 `transform` 을 누적하는 것)와 동형이다. `stroke(id, 다른 bounds)` 로 "이동"을
     * 흉내내던 구 fixture 는 [StrokeElement] 에 `transform` 필드가 없어 프로덕션에 없는 변이였다.
     */
    private fun shapeAt(id: ElementId, bounds: RectEMU, transform: ElementTransform = ElementTransform.IDENTITY): ShapeElement =
        ShapeElement(
            id = id,
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))
            ),
            style = ShapeStyle.DEFAULT,
            transform = transform
        )

    // =================================================================================
    // (a) 텍스트 1문단 변경 → ParagraphSpan
    // =================================================================================

    @Test
    fun `a - single paragraph text change yields ParagraphSpan for that paragraph`() {
        val pageId = PageId.generate()
        val p1Id = ParagraphId.generate()
        val p2Id = ParagraphId.generate()
        val beforeP1 = paragraph("Hello", id = p1Id)
        val p2 = paragraph("World", id = p2Id) // 두 버전에서 동일 인스턴스로 재사용 — 무변경 대조.
        val beforePage = permanentPage(id = pageId, paragraphs = listOf(beforeP1, p2))
        val beforeDoc = document(listOf(beforePage))

        val afterP1 = paragraph("Hello!", id = p1Id) // 같은 id, 새 인스턴스 — 실 변경.
        val afterPage = permanentPage(id = pageId, paragraphs = listOf(afterP1, p2))
        val afterDoc = document(listOf(afterPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        // removedRuns — before 측(beforeP1, "Hello") runs 인스턴스 그대로(참조 동일성). 비붕괴
        // 갈래에서도 실리지만(정의의 일관성), 붕괴 폴백 소비 갈래 밖이라 여기서는 값 자체만 봉인.
        assertThat(result).isEqualTo(
            RevealTarget(
                ownerPageId = pageId,
                area = RevealArea.ParagraphSpan(
                    startParagraphId = p1Id,
                    startCharOffset = 0,
                    endParagraphId = p1Id,
                    endCharOffset = 6,
                    removedRuns = beforeP1.runs
                )
            )
        )
    }

    // =================================================================================
    // L-R1 — removedRuns 는 변경 문단들의 before 측 run 인스턴스를 문서 순서로 싣는다
    //   (단일 문단이 0 자로 붕괴하는 되돌림 · 문단째 지워지는 순수 삭제 · 여러 문단·여러 run 의 순서).
    // =================================================================================

    @Test
    fun `L-R1 removedRuns carries before-side run instances for a paragraph that collapses to empty`() {
        val pageId = PageId.generate()
        val p1Id = ParagraphId.generate()
        val p2Id = ParagraphId.generate()
        val beforeP1 = paragraph("X", id = p1Id) // 되돌리기 직전 — 글자가 있었다.
        val afterP1 = paragraph("", id = p1Id) // 되돌림 결과 — 0 자로 붕괴.
        val p2 = paragraph("World", id = p2Id) // 두 버전에서 동일 인스턴스 — 무변경 대조.
        val beforePage = permanentPage(id = pageId, paragraphs = listOf(beforeP1, p2))
        val beforeDoc = document(listOf(beforePage))
        val afterPage = permanentPage(id = pageId, paragraphs = listOf(afterP1, p2))
        val afterDoc = document(listOf(afterPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.removedRuns).hasSize(1)
        assertThat(area.removedRuns[0]).isSameInstanceAs(beforeP1.runs[0])
    }

    @Test
    fun `L-R1 removedRuns carries before-side run instances of the deleted paragraph for a pure deletion`() {
        val pageId = PageId.generate()
        val p1Id = ParagraphId.generate()
        val p2Id = ParagraphId.generate()
        val beforeP1 = paragraph("Deleted", id = p1Id)
        val p2 = paragraph("Kept", id = p2Id) // 두 버전에서 동일 인스턴스 — 무변경 대조.
        val beforePage = permanentPage(id = pageId, paragraphs = listOf(beforeP1, p2))
        val beforeDoc = document(listOf(beforePage))
        // 순수 삭제 — p1 이 after 에 전혀 남아있지 않다(합류 지점은 p2).
        val afterPage = permanentPage(id = pageId, paragraphs = listOf(p2))
        val afterDoc = document(listOf(afterPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.removedRuns).hasSize(1)
        assertThat(area.removedRuns[0]).isSameInstanceAs(beforeP1.runs[0])
    }

    /**
     * L-R1 순서 leg — 앞의 두 leg 은 run 이 1개라 "문서 순서" 를 판별하지 못한다. 연속한 두 문단
     * (첫 문단은 run 2개)이 함께 지워지는 순수 삭제에서 [RevealArea.ParagraphSpan.removedRuns] 가
     * before 문서의 문단 순서 × 문단 안 run 순서 그대로 `[p1.r0, p1.r1, p2.r0]` 이고, 원소마다 before
     * 인스턴스와 참조 동일인지 본다. 기대값은 fixture 인스턴스 자체다(다시 조립하지 않는다).
     */
    @Test
    fun `L-R1 removedRuns keeps document order across multiple deleted paragraphs and their runs`() {
        val pageId = PageId.generate()
        val p1Run0 = Run(id = RunId.generate(), text = "Ab", format = TextFormat())
        val p1Run1 = Run(id = RunId.generate(), text = "Cd", format = TextFormat())
        val beforeP1 = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(p1Run0, p1Run1))
        val beforeP2 = paragraph("Ef")
        val kept = paragraph("Kept") // 두 버전에서 동일 인스턴스 — 합류 지점이자 무변경 대조.
        val beforePage = permanentPage(id = pageId, paragraphs = listOf(beforeP1, beforeP2, kept))
        val beforeDoc = document(listOf(beforePage))
        val afterPage = permanentPage(id = pageId, paragraphs = listOf(kept))
        val afterDoc = document(listOf(afterPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.removedRuns).hasSize(3)
        assertThat(area.removedRuns[0]).isSameInstanceAs(p1Run0)
        assertThat(area.removedRuns[1]).isSameInstanceAs(p1Run1)
        assertThat(area.removedRuns[2]).isSameInstanceAs(beforeP2.runs[0])
    }

    // =================================================================================
    // (b) overlay 추가·삭제·이동(transform) → Overlays(변경 element 목록, after 인스턴스 보존)
    // =================================================================================

    /**
     * L-B2 — moved 는 `bounds` 고정 + `transform` 만 다른 [ShapeElement](실제 이동 경로와 동형),
     * deleted/added 는 [stroke]. 산출 `area.elements` 는 살아있는 대상(moved/added)은 **after**
     * 인스턴스를, 삭제된 대상(deleted)은 **before** 인스턴스를 참조 동일성(`isSameInstanceAs`)으로
     * 싣는다 — [PageElement] 는 `equals` override 가 없어 참조 동일성이 곧 값 동치다. 순서는
     * `(beforeMap.keys + afterMap.keys)` 순 — moved → deleted → added.
     */
    @Test
    fun `b - overlay add, delete and move(transform) together yield element list with after instances for surviving ids`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))

        val movedId = ElementId.generate()
        val deletedId = ElementId.generate()
        val addedId = ElementId.generate()

        val movedBounds = RectEMU(0L, 0L, 100L, 100L)
        val movedBefore = shapeAt(movedId, movedBounds) // transform 항등(무변화 상태).
        val deletedBefore = stroke(deletedId, RectEMU(200L, 200L, 300L, 300L))
        val beforePage = permanentPage(
            id = pageId,
            overlays = listOf(movedBefore, deletedBefore),
            paragraphs = paragraphs
        )
        val beforeDoc = document(listOf(beforePage))

        // 같은 id · 같은 bounds, transform 만 다르다 — 실제 이동 경로(ShapeElementRebuilder)와 동형.
        val movedAfter = shapeAt(movedId, movedBounds, transform = ElementTransform(offsetY = 50L))
        val addedAfter = stroke(addedId, RectEMU(400L, 0L, 500L, 100L)) // 신설.
        val afterPage = permanentPage(
            id = pageId,
            overlays = listOf(movedAfter, addedAfter), // deletedBefore 삭제됨.
            paragraphs = paragraphs
        )
        val afterDoc = document(listOf(afterPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(pageId)
        val area = result.area
        assertThat(area).isInstanceOf(RevealArea.Overlays::class.java)
        val elements = (area as RevealArea.Overlays).elements
        assertThat(elements).hasSize(3)
        assertThat(elements[0]).isSameInstanceAs(movedAfter)
        assertThat(elements[1]).isSameInstanceAs(deletedBefore)
        assertThat(elements[2]).isSameInstanceAs(addedAfter)
    }

    // =================================================================================
    // L-X1~L-X3 · L-X9 — 문서 전역 identity 로 판정하는 overlay 우선 탐색(페이지 횡단 이동).
    //   구조(페이지 신설·삭제) 항목은 이 갈래 밖이다(L-X7·L-X8 은 EditorEngineImplUndoRevealCrossPageTest 소관).
    // =================================================================================

    /**
     * `RelocateOverlay` 앞 → 뒤 페이지 이동을 되돌리는 entry 의 동형(R-C4) — 같은 id 도형이
     * before 는 page1(transform 변형 상태), after 는 page2(항등, 복원된 상태)에 있다. 도착
     * 페이지(page2)가 첫 대상으로 잡혀야 한다.
     */
    @Test
    fun `L-X1 overlay moved forward-to-back yields arrival at the destination page`() {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate()
        val page1Paragraphs = listOf(paragraph("One"))
        val page2Paragraphs = listOf(paragraph("Two"))
        val elementId = ElementId.generate()
        val bounds = RectEMU(0L, 0L, 100L, 100L)
        val s1 = shapeAt(elementId, bounds, transform = ElementTransform(offsetY = 50L))
        val s0 = shapeAt(elementId, bounds)

        val beforePage1 = permanentPage(id = page1Id, overlays = listOf(s1), paragraphs = page1Paragraphs)
        val beforePage2 = permanentPage(id = page2Id, overlays = emptyList(), paragraphs = page2Paragraphs)
        val beforeDoc = document(listOf(beforePage1, beforePage2))

        val afterPage1 = permanentPage(id = page1Id, overlays = emptyList(), paragraphs = page1Paragraphs)
        val afterPage2 = permanentPage(id = page2Id, overlays = listOf(s0), paragraphs = page2Paragraphs)
        val afterDoc = document(listOf(afterPage1, afterPage2))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(page2Id)
        val elements = (result.area as RevealArea.Overlays).elements
        assertThat(elements).hasSize(1)
        assertThat(elements[0]).isSameInstanceAs(s0)
    }

    /**
     * L-X1 의 역방향 — 인접 안전 대조(이미 문서 순서 첫 페이지가 도착 페이지라 결과가 같다).
     */
    @Test
    fun `L-X2 overlay moved back-to-forward yields arrival at the earlier page`() {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate()
        val page1Paragraphs = listOf(paragraph("One"))
        val page2Paragraphs = listOf(paragraph("Two"))
        val elementId = ElementId.generate()
        val bounds = RectEMU(0L, 0L, 100L, 100L)
        val s0 = shapeAt(elementId, bounds)
        val s1 = shapeAt(elementId, bounds, transform = ElementTransform(offsetY = 50L))

        val beforePage1 = permanentPage(id = page1Id, overlays = emptyList(), paragraphs = page1Paragraphs)
        val beforePage2 = permanentPage(id = page2Id, overlays = listOf(s0), paragraphs = page2Paragraphs)
        val beforeDoc = document(listOf(beforePage1, beforePage2))

        val afterPage1 = permanentPage(id = page1Id, overlays = listOf(s1), paragraphs = page1Paragraphs)
        val afterPage2 = permanentPage(id = page2Id, overlays = emptyList(), paragraphs = page2Paragraphs)
        val afterDoc = document(listOf(afterPage1, afterPage2))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(page1Id)
        val elements = (result.area as RevealArea.Overlays).elements
        assertThat(elements).hasSize(1)
        assertThat(elements[0]).isSameInstanceAs(s1)
    }

    /**
     * 한 entry 가 page1 에서 두 가지를 함께 바꾼다 — element `e` 는 page2 로 옮겨 가고(departure),
     * element `T` 는 page1 에 남아 인스턴스만 바뀐다(같은 페이지 변경). page1 이 문서 순서 첫
     * 페이지라 그 자리에서 바로 대상이 잡혀야 하고, 그 목록에는 `T` 만 실려야 한다 — 옮겨 간
     * `e` 는 도착 페이지(page2)의 몫이지만 page1 이 먼저 반환되어 별도로 보고되지 않는다.
     */
    @Test
    fun `L-X3 mixed entry reports only the same-page change at the first page, not the departed element`() {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate()
        val page1Paragraphs = listOf(paragraph("One"))
        val page2Paragraphs = listOf(paragraph("Two"))
        val movedId = ElementId.generate()
        val tId = ElementId.generate()
        val movedBounds = RectEMU(0L, 0L, 100L, 100L)
        val tBounds = RectEMU(200L, 200L, 300L, 300L)
        val s1Moved = shapeAt(movedId, movedBounds)
        val tBefore = shapeAt(tId, tBounds)
        val s0Moved = shapeAt(movedId, movedBounds)
        val tAfter = shapeAt(tId, tBounds, transform = ElementTransform(offsetY = 10L))

        val beforePage1 = permanentPage(id = page1Id, overlays = listOf(s1Moved, tBefore), paragraphs = page1Paragraphs)
        val beforePage2 = permanentPage(id = page2Id, overlays = emptyList(), paragraphs = page2Paragraphs)
        val beforeDoc = document(listOf(beforePage1, beforePage2))

        val afterPage1 = permanentPage(id = page1Id, overlays = listOf(tAfter), paragraphs = page1Paragraphs)
        val afterPage2 = permanentPage(id = page2Id, overlays = listOf(s0Moved), paragraphs = page2Paragraphs)
        val afterDoc = document(listOf(afterPage1, afterPage2))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(page1Id)
        val elements = (result.area as RevealArea.Overlays).elements
        assertThat(elements).hasSize(1)
        assertThat(elements[0]).isSameInstanceAs(tAfter)
    }

    /**
     * `MergeAdjacentPages` Undo 의 동형 — 구조 변경(pageB 신설) entry 에서, pageA 에서 사라진
     * 요소 `b1` 이 전역적으로 pageB 로 옮겨 갔을 뿐(소멸이 아님)이라 pageA 의 overlay 변경으로
     * 잘못 보고돼선 안 된다. 대상은 신설된 pageB 전체다.
     */
    @Test
    fun `L-X9 structural entry excludes an overlay that migrated to a newly restored page`() {
        val pageAId = PageId.generate()
        val pageBId = PageId.generate()
        val pageAParagraphs = listOf(paragraph("A"))
        val pageBParagraphs = listOf(paragraph("B"))
        val a1 = stroke(ElementId.generate(), RectEMU(0L, 0L, 10L, 10L))
        val b1 = stroke(ElementId.generate(), RectEMU(20L, 20L, 30L, 30L))

        val beforePageA = permanentPage(id = pageAId, overlays = listOf(a1, b1), paragraphs = pageAParagraphs)
        val beforeDoc = document(listOf(beforePageA))

        val afterPageA = permanentPage(id = pageAId, overlays = listOf(a1), paragraphs = pageAParagraphs)
        val afterPageB = permanentPage(id = pageBId, overlays = listOf(b1), paragraphs = pageBParagraphs)
        val afterDoc = document(listOf(afterPageA, afterPageB))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isEqualTo(RevealTarget(ownerPageId = pageBId, area = RevealArea.WholePage))
    }

    // =================================================================================
    // (c) pageSettings 변경 → WholePage
    // =================================================================================

    @Test
    fun `c - pageSettings change yields WholePage`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val beforeSettings = PageSettings.DEFAULT
        val afterSettings = beforeSettings.copy(margins = beforeSettings.margins.copy(top = 2_000_000L))
        // sanity: 실질적으로 다른 값 (data class 값 동치가 diff 조건이므로).
        assertThat(afterSettings).isNotEqualTo(beforeSettings)

        val beforePage = permanentPage(id = pageId, pageSettings = beforeSettings, paragraphs = paragraphs)
        val afterPage = permanentPage(id = pageId, pageSettings = afterSettings, paragraphs = paragraphs)
        val beforeDoc = document(listOf(beforePage))
        val afterDoc = document(listOf(afterPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isEqualTo(RevealTarget(ownerPageId = pageId, area = RevealArea.WholePage))
    }

    // =================================================================================
    // (d) 페이지 추가 → WholePage
    // =================================================================================

    @Test
    fun `d - page added by this restore yields WholePage for the new page`() {
        val existingId = PageId.generate()
        val existingParagraphs = listOf(paragraph("Existing"))
        val existingPage = permanentPage(id = existingId, paragraphs = existingParagraphs)
        val beforeDoc = document(listOf(existingPage))

        val newPageId = PageId.generate()
        val newPage = permanentPage(id = newPageId, paragraphs = listOf(paragraph("New")))
        // existingPage 는 두 버전에서 동일 인스턴스 — 무변경 대조.
        val afterDoc = document(listOf(existingPage, newPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isEqualTo(RevealTarget(ownerPageId = newPageId, area = RevealArea.WholePage))
    }

    // =================================================================================
    // (e) 페이지 삭제 → 슬롯 위치 페이지의 WholePage
    // =================================================================================

    @Test
    fun `e - page deleted by this restore yields WholePage for the page at that slot`() {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate() // 이 되돌림이 지운 페이지 (슬롯 index 1).
        val page3Id = PageId.generate()
        val page1 = permanentPage(id = page1Id, paragraphs = listOf(paragraph("One")))
        val page2 = permanentPage(id = page2Id, paragraphs = listOf(paragraph("Two")))
        val page3 = permanentPage(id = page3Id, paragraphs = listOf(paragraph("Three")))
        val beforeDoc = document(listOf(page1, page2, page3))

        // page1 / page3 는 인스턴스 보존(무변경), page2 만 사라졌다 — 그 슬롯(index 1)의
        // after 페이지는 page3.
        val afterDoc = document(listOf(page1, page3))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isEqualTo(RevealTarget(ownerPageId = page3Id, area = RevealArea.WholePage))
    }

    @Test
    fun `e - deleting the last page maps to the last surviving slot (coerceAtMost)`() {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate() // 마지막 페이지 — 이 되돌림이 지운다.
        val page1 = permanentPage(id = page1Id, paragraphs = listOf(paragraph("One")))
        val page2 = permanentPage(id = page2Id, paragraphs = listOf(paragraph("Two")))
        val beforeDoc = document(listOf(page1, page2))

        val afterDoc = document(listOf(page1)) // page1 인스턴스 보존.

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        // 슬롯 index 1 은 after 에서 lastIndex(0) 로 coerce.
        assertThat(result).isEqualTo(RevealTarget(ownerPageId = page1Id, area = RevealArea.WholePage))
    }

    // =================================================================================
    // (f) 실 LayoutEngineImpl.layoutDocument 를 통과시킨 문서 vs 원본 → null
    //     (거짓 양성 차단의 본체 — 우선순위 3 "래퍼만 다르면 건너뛴다"를 실 재계산으로 봉인)
    // =================================================================================

    @Test
    fun `f - real LayoutEngineImpl reflow of an unchanged document yields null`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default()
        )
        val reconstructed = layoutEngine.layoutDocument(original)

        // sanity — 재계산이 실제로 새 PermanentPage 인스턴스를 만들었음을 실측한다(그렇지
        // 않으면 beforePage === afterPage 로 우선순위 3 을 거치지도 않고 스킵되어 leg 가
        // vacuous 해진다).
        val originalPage = original.pages.first { it.id == parentId } as PermanentPage
        val reconstructedPage = reconstructed.pages.first { it.id == parentId } as PermanentPage
        assertThat(reconstructedPage).isNotSameInstanceAs(originalPage)
        assertThat(reconstructedPage.ephemeralPageIds).isNotEmpty() // 자식 chain 이 실제로 형성됨.

        val result = computeRevealTarget(before = original, after = reconstructed)

        assertThat(result).isNull()
    }

    @Test
    fun `f - reversed direction (full-recalc generation as before) also yields null`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default()
        )
        val reconstructed = layoutEngine.layoutDocument(original)

        // 프로덕션 undo 의 실제 인자 방향 — before 가 직전 복원의 전체 재계산 산출이고,
        // after 가 편집 당시의 국소 reflow 산출이라 세대가 어긋난다. 위 leg 와 방향만 반대이며,
        // 알고리즘이 after 쪽 페이지를 훑는 구조라 방향 대칭성은 단언 없이는 자명하지 않다.
        val originalPage = original.pages.first { it.id == parentId } as PermanentPage
        val reconstructedPage = reconstructed.pages.first { it.id == parentId } as PermanentPage
        assertThat(reconstructedPage).isNotSameInstanceAs(originalPage)

        val result = computeRevealTarget(before = reconstructed, after = original)

        assertThat(result).isNull()
    }

    // =================================================================================
    // (g) 무변동 → null
    // =================================================================================

    @Test
    fun `g - identical document (same instance) yields null`() {
        val pageId = PageId.generate()
        val page = permanentPage(id = pageId, paragraphs = listOf(paragraph("Unchanged")))
        val doc = document(listOf(page))

        val result = computeRevealTarget(before = doc, after = doc)

        assertThat(result).isNull()
    }

    @Test
    fun `g - no PermanentPage differs (only ephemeral-only detail varies) yields null`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Same"))
        val overlays = listOf(stroke(ElementId.generate(), RectEMU(0L, 0L, 10L, 10L)))
        val settings = PageSettings.DEFAULT
        // 두 PermanentPage 인스턴스는 다르지만 overlays/flow/pageSettings 모두 값·인스턴스가
        // 동일하게 재구성된 경우 — 어떤 우선순위도 걸리지 않아야 한다.
        val flow = TextFlow(paragraphs = paragraphs)
        val beforePage = PermanentPage(
            id = pageId, pageSettings = settings, overlays = overlays, flow = flow, ephemeralPageIds = emptyList()
        )
        val afterPage = PermanentPage(
            id = pageId, pageSettings = settings, overlays = overlays, flow = flow, ephemeralPageIds = emptyList()
        )
        assertThat(afterPage).isNotSameInstanceAs(beforePage)

        val result = computeRevealTarget(before = document(listOf(beforePage)), after = document(listOf(afterPage)))

        assertThat(result).isNull()
    }

    // =================================================================================
    // (h) 반환 ownerPageId 는 언제나 PermanentPage id
    // =================================================================================

    @Test
    fun `h - ownerPageId always refers to the owning PermanentPage even when an EphemeralPage is present`() {
        val parentId = PageId.generate()
        val childId = PageId.generate()
        val paragraphs = listOf(paragraph("Parent body"))
        val child = EphemeralPage(
            id = childId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 1, endCharInPara = 0)
        )

        val beforeParent = permanentPage(
            id = parentId,
            paragraphs = paragraphs,
            ephemeralPageIds = listOf(childId)
        )
        val beforeDoc = document(listOf(beforeParent, child))

        val newStrokeId = ElementId.generate()
        val afterParent = permanentPage(
            id = parentId,
            overlays = listOf(stroke(newStrokeId, RectEMU(0L, 0L, 10L, 10L))),
            paragraphs = paragraphs,
            ephemeralPageIds = listOf(childId)
        )
        // child 는 두 버전에서 동일 인스턴스 — 무변경 대조.
        val afterDoc = document(listOf(afterParent, child))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(parentId)
        assertThat(result.ownerPageId).isNotEqualTo(childId)
    }
}
