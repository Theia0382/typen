package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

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

    private fun stroke(id: ElementId, bounds: RectEMU, zOrder: Int = 0): StrokeElement = testStroke(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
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
     * ([com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder] 이 `bounds`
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
    fun `a - single paragraph text change yields ParagraphSpan for the actually changed character range`() {
        val pageId = PageId.generate()
        val p1Id = ParagraphId.generate()
        val p2Id = ParagraphId.generate()
        val beforeP1 = paragraph("Hello", id = p1Id)
        val p2 = paragraph("World", id = p2Id) // 두 버전에서 동일 인스턴스로 재사용 — 무변경 대조.
        val beforePage = permanentPage(id = pageId, paragraphs = listOf(beforeP1, p2))
        val beforeDoc = document(listOf(beforePage))

        val afterP1 = paragraph("Hello!", id = p1Id) // 같은 id, 새 인스턴스 — "!" 만 덧붙는 삽입.
        val afterPage = permanentPage(id = pageId, paragraphs = listOf(afterP1, p2))
        val afterDoc = document(listOf(afterPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        // 공통 앞 "Hello" (5 자) 를 걷어내면 after 쪽에만 "!" 가 남는다 — 순수 삽입이라
        // removedRuns 는 비어 있다.
        assertThat(result).isEqualTo(
            RevealTarget(
                ownerPageId = pageId,
                area = RevealArea.ParagraphSpan(
                    startParagraphId = p1Id,
                    startCharOffset = 5,
                    endParagraphId = p1Id,
                    endCharOffset = 6,
                    removedRuns = emptyList()
                )
            )
        )
    }

    // =================================================================================
    // L-R1 — removedRuns 는 사라진 조각이다. run 이 통째로 사라지면 그 before 측 run 인스턴스를
    //   문서 순서로 싣는다(단일 문단이 0 자로 붕괴하는 되돌림 · 문단째 지워지는 순수 삭제 · 여러
    //   문단·여러 run 의 순서).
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
    // L-T2~L-T14 — 텍스트 입도: 변경 문단 구간을 문단 구분자 포함 한 열로 보고 (문자, 서식)
    //   공통 앞·뒤를 걷어 실제로 바뀐 문자 범위 하나를 낸다. 모든 fixture 는 특별히 명시하지
    //   않는 한 단일 run 문단 + TextFormat() — removedRuns 비교는 (text, format) 값으로 한다
    //   (부분 조각은 새 Run 인스턴스라 참조 동일성 비교가 불가 — L-T9·L-T12 만 인스턴스를 본다).
    // =================================================================================

    /** 삽입의 Undo — 공통 앞 "He"·공통 뒤 "llo" 를 걷으면 가운데 "XYZ" 만 남는다. */
    @Test
    fun `L-T2 undoing a mid-word insertion narrows to the inserted fragment`() {
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val beforeP = paragraph("HeXYZllo", id = pId)
        val afterP = paragraph("Hello", id = pId)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeP))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterP))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(pId)
        assertThat(area.startCharOffset).isEqualTo(2)
        assertThat(area.endParagraphId).isEqualTo(pId)
        assertThat(area.endCharOffset).isEqualTo(2)
        assertThat(area.removedRuns.map { it.text to it.format }).isEqualTo(listOf("XYZ" to TextFormat()))
    }

    /**
     * 텍스트는 그대로("Hello World"), run 경계만 바뀌어 뒷부분이 bold 가 된다 — 문자 비교가
     * 서식까지 토큰에 담으므로 "World" 위치에서 공통 앞이 멈춘다.
     */
    @Test
    fun `L-T3 a run split that only changes formatting narrows to the reformatted run`() {
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val defaultFmt = TextFormat()
        val boldFmt = TextFormat(bold = true)
        val beforeP = Paragraph(
            id = pId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Hello World", format = defaultFmt))
        )
        val afterP = Paragraph(
            id = pId,
            format = ParagraphFormat(),
            runs = listOf(
                Run(id = RunId.generate(), text = "Hello ", format = defaultFmt),
                Run(id = RunId.generate(), text = "World", format = boldFmt)
            )
        )
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeP))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterP))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(pId)
        assertThat(area.startCharOffset).isEqualTo(6)
        assertThat(area.endParagraphId).isEqualTo(pId)
        assertThat(area.endCharOffset).isEqualTo(11)
        assertThat(area.removedRuns.map { it.text to it.format }).isEqualTo(listOf("World" to defaultFmt))
    }

    /**
     * 문단 중간에 여러 문단을 붙여넣는 편집(Redo) — X 의 꼬리 "cd" 는 새 문단 N2 로 옮겨 가
     * 공통 뒤로 걷힌다. 문단 id 기준 첫·끝 문단만 부분 절단하는 방식은 이 경우 절단면을 못
     * 찾아 기각했다(한 열 비교만이 시작·끝을 서로 다른 새 문단에 정확히 건다).
     */
    @Test
    fun `L-T4 pasting multiple paragraphs mid-word narrows to the pasted span across new paragraphs`() {
        val pageId = PageId.generate()
        val xId = ParagraphId.generate()
        val n1Id = ParagraphId.generate()
        val n2Id = ParagraphId.generate()
        val beforeX = paragraph("abcd", id = xId)
        val afterX = paragraph("abP1", id = xId)
        val n1 = paragraph("P2", id = n1Id)
        val n2 = paragraph("P3cd", id = n2Id)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeX))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterX, n1, n2))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(xId)
        assertThat(area.startCharOffset).isEqualTo(2)
        assertThat(area.endParagraphId).isEqualTo(n2Id)
        assertThat(area.endCharOffset).isEqualTo(2)
        assertThat(area.removedRuns).isEmpty()
    }

    /** L-T4 의 역방향(Undo) — 사라진 조각이 세 문단에 걸쳐 run 경계로 잘린다. */
    @Test
    fun `L-T5 undoing a multi-paragraph paste narrows to a point and the removed fragments span all three paragraphs`() {
        val pageId = PageId.generate()
        val xId = ParagraphId.generate()
        val n1Id = ParagraphId.generate()
        val n2Id = ParagraphId.generate()
        val beforeX = paragraph("abP1", id = xId)
        val n1 = paragraph("P2", id = n1Id)
        val n2 = paragraph("P3cd", id = n2Id)
        val afterX = paragraph("abcd", id = xId)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeX, n1, n2))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterX))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(xId)
        assertThat(area.startCharOffset).isEqualTo(2)
        assertThat(area.endParagraphId).isEqualTo(xId)
        assertThat(area.endCharOffset).isEqualTo(2)
        assertThat(area.removedRuns.map { it.text to it.format }).isEqualTo(
            listOf("P1" to TextFormat(), "P2" to TextFormat(), "P3" to TextFormat())
        )
    }

    /**
     * L-T12 — L-T5 와 같은 셋업으로 사라진 조각의 인스턴스 정체성을 본다. N1 의 run 은
     * 통째로 덮이므로 **원 인스턴스**, X 의 run 은 "P1" 만 덮여 원 run 의 id·서식을 승계한
     * **새** Run 이다.
     */
    @Test
    fun `L-T12 removed fragments keep the original run instance when fully covered and a new run when partially covered`() {
        val pageId = PageId.generate()
        val xId = ParagraphId.generate()
        val n1Id = ParagraphId.generate()
        val n2Id = ParagraphId.generate()
        val beforeX = paragraph("abP1", id = xId)
        val n1 = paragraph("P2", id = n1Id)
        val n2 = paragraph("P3cd", id = n2Id)
        val afterX = paragraph("abcd", id = xId)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeX, n1, n2))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterX))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.removedRuns).hasSize(3)
        assertThat(area.removedRuns[1]).isSameInstanceAs(n1.runs[0]) // 통째 덮임 — 원 인스턴스.
        assertThat(area.removedRuns[0].id).isEqualTo(beforeX.runs[0].id) // 부분 조각 — id 승계.
        assertThat(area.removedRuns[0].text).isEqualTo("P1")
        assertThat(area.removedRuns[0].format).isEqualTo(beforeX.runs[0].format)
    }

    /** 같은 id·같은 내용, 인스턴스만 다른 문단 — 내용 동치 편집이라 강조 대상이 없다. */
    @Test
    fun `L-T6 a new instance with identical content yields no target`() {
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val beforeP = paragraph("abc", id = pId)
        val afterP = paragraph("abc", id = pId) // 새 인스턴스, 내용 동일.
        assertThat(afterP).isNotSameInstanceAs(beforeP)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeP))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterP))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNull()
    }

    /**
     * 문단 분할(Redo) — 글자는 하나도 바뀌지 않고 구분만 생긴다. 분할·병합에 별도 확장 규칙을
     * 두지 않으므로 한 열 비교가 그대로 낸 범위(분할 지점 ~ 새 문단 시작)를 쓴다 — 그 범위
     * 자체가 0 자라 표시 단계에서 분할 지점 한 줄의 붕괴 폴백을 태운다.
     */
    @Test
    fun `L-T7 splitting a paragraph with no character change narrows to the split point`() {
        val pageId = PageId.generate()
        val xId = ParagraphId.generate()
        val yId = ParagraphId.generate()
        val beforeX = paragraph("abcdef", id = xId)
        val afterX = paragraph("abc", id = xId)
        val y = paragraph("def", id = yId)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeX))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterX, y))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(xId)
        assertThat(area.startCharOffset).isEqualTo(3)
        assertThat(area.endParagraphId).isEqualTo(yId)
        assertThat(area.endCharOffset).isEqualTo(0)
        assertThat(area.removedRuns).isEmpty()
    }

    /** L-T7 의 역(병합 Undo) — 범위가 한 문단 안 한 점으로 접힌다. */
    @Test
    fun `L-T8 merging two paragraphs with no character change narrows to a point`() {
        val pageId = PageId.generate()
        val xId = ParagraphId.generate()
        val yId = ParagraphId.generate()
        val beforeX = paragraph("abc", id = xId)
        val y = paragraph("def", id = yId)
        val afterX = paragraph("abcdef", id = xId)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeX, y))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterX))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(xId)
        assertThat(area.startCharOffset).isEqualTo(3)
        assertThat(area.endParagraphId).isEqualTo(xId)
        assertThat(area.endCharOffset).isEqualTo(3)
        assertThat(area.removedRuns).isEmpty()
    }

    /**
     * 문단 통째 삭제(Redo) — after 쪽 변경 구간이 문단을 하나도 남기지 않는 순수 삭제다.
     * 자리는 공통 앞 바로 다음 after 문단(C), 사라진 조각은 B 의 run 전체를 **원 인스턴스**로
     * 싣는다(문자 열 비교를 거치지 않아 잘릴 일이 없다).
     */
    @Test
    fun `L-T9 deleting a whole paragraph narrows to the join point and keeps the original run instance`() {
        val pageId = PageId.generate()
        val aId = ParagraphId.generate()
        val cId = ParagraphId.generate()
        val a = paragraph("aaa", id = aId)
        val beforeB = paragraph("bbb")
        val c = paragraph("ccc", id = cId)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(a, beforeB, c))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(a, c))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(cId)
        assertThat(area.startCharOffset).isEqualTo(0)
        assertThat(area.endParagraphId).isEqualTo(cId)
        assertThat(area.endCharOffset).isEqualTo(0)
        assertThat(area.removedRuns).hasSize(1)
        assertThat(area.removedRuns[0]).isSameInstanceAs(beforeB.runs[0])
    }

    /**
     * 떨어진 두 곳(문단 시작 뒤·끝 앞)에 삽입한 편집을 한 entry 로 흡수 — 공통 앞·뒤 트리밍은
     * 바깥쪽에서만 걷으므로 가운데 무변경 텍스트("bcde")까지 강조 범위에 덮인다(수용).
     */
    @Test
    fun `L-T10 two separated edits absorbed into one entry over-covers the unchanged middle text`() {
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val beforeP = paragraph("abcdef", id = pId)
        val afterP = paragraph("aXbcdeYf", id = pId)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeP))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterP))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(pId)
        assertThat(area.startCharOffset).isEqualTo(1)
        assertThat(area.endParagraphId).isEqualTo(pId)
        assertThat(area.endCharOffset).isEqualTo(7)
        assertThat(area.removedRuns.map { it.text to it.format }).isEqualTo(listOf("bcde" to TextFormat()))
    }

    /** 서로게이트 쌍(이모지) 가운데를 자르지 않는다(범위 경계는 코드 포인트 경계). */
    @Test
    fun `L-T11 a surrogate pair emoji change snaps to code point boundaries`() {
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val beforeP = paragraph("a😀b", id = pId) // a😀b
        val afterP = paragraph("a😁b", id = pId) // a😁b
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeP))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterP))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(pId)
        assertThat(area.startCharOffset).isEqualTo(1)
        assertThat(area.endParagraphId).isEqualTo(pId)
        assertThat(area.endCharOffset).isEqualTo(3)
        assertThat(area.removedRuns.map { it.text to it.format }).isEqualTo(listOf("😀" to TextFormat()))
    }

    /**
     * 문단 통째 삭제(B)와 다른 문단 수정(D→D′)이 한 entry 에 섞인다 — 문단 단위 정렬이 B 의
     * 슬롯(C 앞)부터 D′ 의 변경까지를 한 구간으로 묶는다(사이 C 는 무변경이지만 과대 강조를
     * 수용한다 — L-T10 과 같은 종류의 수용).
     */
    @Test
    fun `L-T13 a deleted paragraph and a modified paragraph in one entry share a single range`() {
        val pageId = PageId.generate()
        val cId = ParagraphId.generate()
        val dId = ParagraphId.generate()
        val a = paragraph("a")
        val beforeB = paragraph("bbb")
        val c = paragraph("ccc", id = cId)
        val beforeD = paragraph("ddd", id = dId)
        val afterD = paragraph("dXdd", id = dId)
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(a, beforeB, c, beforeD))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(a, c, afterD))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(cId)
        assertThat(area.startCharOffset).isEqualTo(0)
        assertThat(area.endParagraphId).isEqualTo(dId)
        assertThat(area.endCharOffset).isEqualTo(2)
    }

    /**
     * 문단 p2·p3 이 A 에서 새 PermanentPage NEW 로 옮겨 갈 뿐(같은 인스턴스) — A 는 무변경으로
     * 건너뛰고(페이지만 바뀐 문단은 텍스트 변경이 아니다), 구조 변경(NEW 신설) 규칙이 그대로 NEW
     * 페이지 전체를 대상으로 낸다.
     */
    @Test
    fun `L-P33 paragraphs that only moved to a newly created page are excluded from the owning page's diff`() {
        val aId = PageId.generate()
        val newId = PageId.generate()
        val p1 = paragraph("p1")
        val p2 = paragraph("p2")
        val p3 = paragraph("p3")
        val beforeA = permanentPage(id = aId, paragraphs = listOf(p1, p2, p3))
        val beforeDoc = document(listOf(beforeA))

        val afterA = permanentPage(id = aId, paragraphs = listOf(p1)) // p2·p3 이 NEW 로 이동.
        val newPage = permanentPage(id = newId, paragraphs = listOf(p2, p3)) // 같은 인스턴스.
        val afterDoc = document(listOf(afterA, newPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isEqualTo(RevealTarget(ownerPageId = newId, area = RevealArea.WholePage))
    }

    /**
     * 회귀 leg — 빈 문단의 서식 carrier 만 바뀐다(단락 서식은 동일). 0 자 문단의 내용 비교에
     * carrier 를 포함하지 않으면 두 문단이 내용 동치로 보여 null 이 된다.
     */
    @Test
    fun `L-P45 an empty paragraph whose character-format carrier changes still yields a collapsed target`() {
        val pageId = PageId.generate()
        val xId = ParagraphId.generate()
        val beforeX = Paragraph(
            id = xId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat(fontSize = 22)))
        )
        val afterX = Paragraph(
            id = xId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat(fontSize = 60)))
        )
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeX))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterX))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        // 범위(0 자로 접힌 자리)만 회귀 대상 — removedRuns 는 이 leg 의 판별 축이 아니다.
        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(result.ownerPageId).isEqualTo(pageId)
        assertThat(area.startParagraphId).isEqualTo(xId)
        assertThat(area.startCharOffset).isEqualTo(0)
        assertThat(area.endParagraphId).isEqualTo(xId)
        assertThat(area.endCharOffset).isEqualTo(0)
    }

    /**
     * 회귀 leg — 단락 서식만 바뀌고 글자·run 서식은 그대로다. 문자 열 비교만으로는 공통 앞·뒤가
     * 전부 걷혀 0 폭으로 붕괴한다 — 단락 서식이 다른 같은 id 문단을 범위에 통째로 합치는 단계가
     * 문단 전체로 넓혀야 한다.
     */
    @Test
    fun `L-T14 a paragraph-format-only change widens the range to the whole paragraph`() {
        val pageId = PageId.generate()
        val xId = ParagraphId.generate()
        val beforeX = Paragraph(
            id = xId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "abc", format = TextFormat()))
        )
        val afterX = Paragraph(
            id = xId,
            format = ParagraphFormat(firstLineIndent = Emu(100_000L)),
            runs = listOf(Run(id = RunId.generate(), text = "abc", format = TextFormat()))
        )
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeX))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterX))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        // 범위(문단 전체로 넓혀짐)만 회귀 대상 — removedRuns 는 이 leg 의 판별 축이 아니다.
        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(result.ownerPageId).isEqualTo(pageId)
        assertThat(area.startParagraphId).isEqualTo(xId)
        assertThat(area.startCharOffset).isEqualTo(0)
        assertThat(area.endParagraphId).isEqualTo(xId)
        assertThat(area.endCharOffset).isEqualTo(3)
    }

    /**
     * 마지막 문단을 통째로 지운 편집(뒤에 남는 문단이 없는 순수 삭제) — 자리는 남은 마지막
     * 문단 A 의 **끝**(삭제 지점)이고, 사라진 조각은 B 의 run 전체(원 인스턴스)다. 시작으로
     * 잡으면 긴 A 에서 강조가 삭제 지점과 떨어진 첫 줄에 뜬다.
     */
    @Test
    fun `L-T15 deleting the trailing paragraph narrows to the end of the last remaining paragraph`() {
        val pageId = PageId.generate()
        val aId = ParagraphId.generate()
        val a = paragraph("aaa", id = aId)
        val beforeB = paragraph("bbb")
        val beforeDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(a, beforeB))))
        val afterDoc = document(listOf(permanentPage(id = pageId, paragraphs = listOf(a))))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        val area = result!!.area as RevealArea.ParagraphSpan
        assertThat(area.startParagraphId).isEqualTo(aId)
        assertThat(area.startCharOffset).isEqualTo(3)
        assertThat(area.endParagraphId).isEqualTo(aId)
        assertThat(area.endCharOffset).isEqualTo(3)
        assertThat(area.removedRuns).hasSize(1)
        assertThat(area.removedRuns[0]).isSameInstanceAs(beforeB.runs[0])
    }

    /**
     * 단락 서식만 바뀐 편집(비지 않은 문단)과 빈 문단의 서식 carrier 만 바뀐 편집은 사라진
     * 글자가 없다 — 두 경우 모두 사라진 조각은 빈 목록이다(범위는 L-T14·L-P45 가 본다).
     */
    @Test
    fun `L-T14b format-only changes carry no removed fragments`() {
        val pageId = PageId.generate()
        val xId = ParagraphId.generate()
        val yId = ParagraphId.generate()
        val beforeX = Paragraph(
            id = xId, format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "abc", format = TextFormat()))
        )
        val afterX = Paragraph(
            id = xId, format = ParagraphFormat(firstLineIndent = Emu(100_000L)),
            runs = listOf(Run(id = RunId.generate(), text = "abc", format = TextFormat()))
        )
        val beforeY = Paragraph(
            id = yId, format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat(fontSize = 22)))
        )
        val afterY = Paragraph(
            id = yId, format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat(fontSize = 60)))
        )

        val formatOnly = computeRevealTarget(
            before = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeX)))),
            after = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterX))))
        )
        val carrierOnly = computeRevealTarget(
            before = document(listOf(permanentPage(id = pageId, paragraphs = listOf(beforeY)))),
            after = document(listOf(permanentPage(id = pageId, paragraphs = listOf(afterY))))
        )

        assertThat((formatOnly!!.area as RevealArea.ParagraphSpan).removedRuns).isEmpty()
        assertThat((carrierOnly!!.area as RevealArea.ParagraphSpan).removedRuns).isEmpty()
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

        val movedBounds = RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L))
        val movedBefore = shapeAt(movedId, movedBounds) // transform 항등(무변화 상태).
        val deletedBefore = stroke(deletedId, RectEMU(Emu(200L), Emu(200L), Emu(300L), Emu(300L)))
        val beforePage = permanentPage(
            id = pageId,
            overlays = listOf(movedBefore, deletedBefore),
            paragraphs = paragraphs
        )
        val beforeDoc = document(listOf(beforePage))

        // 같은 id · 같은 bounds, transform 만 다르다 — 실제 이동 경로(ShapeElementRebuilder)와 동형.
        val movedAfter = shapeAt(movedId, movedBounds, transform = ElementTransform(offsetY = Emu(50L)))
        val addedAfter = stroke(addedId, RectEMU(Emu(400L), Emu(0L), Emu(500L), Emu(100L))) // 신설.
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
     * `RelocateOverlay` 앞 → 뒤 페이지 이동을 되돌리는 entry 의 동형 — 같은 id 도형이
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
        val bounds = RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L))
        val s1 = shapeAt(elementId, bounds, transform = ElementTransform(offsetY = Emu(50L)))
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
        val bounds = RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L))
        val s0 = shapeAt(elementId, bounds)
        val s1 = shapeAt(elementId, bounds, transform = ElementTransform(offsetY = Emu(50L)))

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
        val movedBounds = RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L))
        val tBounds = RectEMU(Emu(200L), Emu(200L), Emu(300L), Emu(300L))
        val s1Moved = shapeAt(movedId, movedBounds)
        val tBefore = shapeAt(tId, tBounds)
        val s0Moved = shapeAt(movedId, movedBounds)
        val tAfter = shapeAt(tId, tBounds, transform = ElementTransform(offsetY = Emu(10L)))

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
     * 구조 변경(pageB 신설) entry 에서, pageA 에서 사라진
     * 요소 `b1` 이 전역적으로 pageB 로 옮겨 갔을 뿐(소멸이 아님)이라 pageA 의 overlay 변경으로
     * 잘못 보고돼선 안 된다. 대상은 신설된 pageB 전체다.
     */
    @Test
    fun `L-X9 structural entry excludes an overlay that migrated to a newly restored page`() {
        val pageAId = PageId.generate()
        val pageBId = PageId.generate()
        val pageAParagraphs = listOf(paragraph("A"))
        val pageBParagraphs = listOf(paragraph("B"))
        val a1 = stroke(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(10L), Emu(10L)))
        val b1 = stroke(ElementId.generate(), RectEMU(Emu(20L), Emu(20L), Emu(30L), Emu(30L)))

        val beforePageA = permanentPage(id = pageAId, overlays = listOf(a1, b1), paragraphs = pageAParagraphs)
        val beforeDoc = document(listOf(beforePageA))

        val afterPageA = permanentPage(id = pageAId, overlays = listOf(a1), paragraphs = pageAParagraphs)
        val afterPageB = permanentPage(id = pageBId, overlays = listOf(b1), paragraphs = pageBParagraphs)
        val afterDoc = document(listOf(afterPageA, afterPageB))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isEqualTo(RevealTarget(ownerPageId = pageBId, area = RevealArea.WholePage))
    }

    /**
     * 되돌림이 건드리지 않은 앞 페이지(두 문서가 **같은 인스턴스**로 공유)에 overlay 가 있고,
     * 실제 변경은 뒤 페이지의 텍스트다. 같은 인스턴스 페이지의 overlay 는 들고 나지 못하므로
     * 변경 후보가 아니다 — 대상은 뒤 페이지의 문자 범위("Hello" → "Hello!" 의 "!")여야 한다.
     * overlay 우선 탐색이 같은 인스턴스 페이지를 건너뛰지 않으면, 전역 색인에 없는 그 페이지의
     * overlay 가 전부 "신설" 로 오판되어 앞 페이지의 overlay 가 대상으로 잡힌다.
     */
    @Test
    fun `L-X10 an untouched earlier page carrying overlays is not reported when a later page's text changes`() {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate()
        val p2Id = ParagraphId.generate()
        val untouchedStroke = stroke(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(10L), Emu(10L)))
        val page1 = permanentPage(id = page1Id, overlays = listOf(untouchedStroke), paragraphs = listOf(paragraph("One")))

        val beforePage2 = permanentPage(id = page2Id, paragraphs = listOf(paragraph("Hello", id = p2Id)))
        val afterPage2 = permanentPage(id = page2Id, paragraphs = listOf(paragraph("Hello!", id = p2Id)))
        val beforeDoc = document(listOf(page1, beforePage2))
        val afterDoc = document(listOf(page1, afterPage2))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isEqualTo(
            RevealTarget(
                ownerPageId = page2Id,
                area = RevealArea.ParagraphSpan(
                    startParagraphId = p2Id,
                    startCharOffset = 5,
                    endParagraphId = p2Id,
                    endCharOffset = 6,
                    removedRuns = emptyList()
                )
            )
        )
    }

    /**
     * L-X10 의 overlay 판 — 같은 인스턴스로 공유된 앞 페이지에 overlay 가 있고, 뒤 페이지에
     * 도형 하나가 새로 생긴다. 대상은 뒤 페이지의 새 도형 하나다.
     */
    @Test
    fun `L-X11 an untouched earlier page carrying overlays is not reported when a later page gains an overlay`() {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate()
        val untouchedStroke = stroke(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(10L), Emu(10L)))
        val page1 = permanentPage(id = page1Id, overlays = listOf(untouchedStroke), paragraphs = listOf(paragraph("One")))
        val page2Paragraphs = listOf(paragraph("Two"))
        val added = shapeAt(ElementId.generate(), RectEMU(Emu(100L), Emu(100L), Emu(200L), Emu(200L)))

        val beforePage2 = permanentPage(id = page2Id, overlays = emptyList(), paragraphs = page2Paragraphs)
        val afterPage2 = permanentPage(id = page2Id, overlays = listOf(added), paragraphs = page2Paragraphs)
        val beforeDoc = document(listOf(page1, beforePage2))
        val afterDoc = document(listOf(page1, afterPage2))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(page2Id)
        val elements = (result.area as RevealArea.Overlays).elements
        assertThat(elements).hasSize(1)
        assertThat(elements[0]).isSameInstanceAs(added)
    }

    // =================================================================================
    // (c) pageSettings 변경 → WholePage
    // =================================================================================

    @Test
    fun `c - pageSettings change yields WholePage`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val beforeSettings = PageSettings.DEFAULT
        val afterSettings = beforeSettings.copy(margins = beforeSettings.margins.copy(top = Emu(2_000_000L)))
        // sanity: 실질적으로 다른 값 (data class 값 동치가 diff 조건이므로).
        assertThat(afterSettings).isNotEqualTo(beforeSettings)

        val beforePage = permanentPage(id = pageId, pageSettings = beforeSettings, paragraphs = paragraphs)
        val afterPage = permanentPage(id = pageId, pageSettings = afterSettings, paragraphs = paragraphs)
        val beforeDoc = document(listOf(beforePage))
        val afterDoc = document(listOf(afterPage))

        val result = computeRevealTarget(before = beforeDoc, after = afterDoc)

        assertThat(result).isEqualTo(RevealTarget(ownerPageId = pageId, area = RevealArea.WholePage))
    }

    /**
     * 페이지 설정 변경 우선 — 같은 PermanentPage 에서 용지가 A4 가로 → 세로로 바뀌면서 도형이 페이지
     * 안으로 −2,440,000 평행 이동한 항목(용지 변경이 같은 명령에서 도형을 옮기는 경로)도, 요소 변경보다
     * 페이지 설정 변경이 먼저 대상이 되어 페이지 전체다. 요소 우선이면 `Overlays([도형])`.
     */
    @Test
    fun `c2 - pageSettings change wins over overlays moved by the same item`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val shapeId = ElementId.generate()
        val bounds = RectEMU(Emu(9_000_000L), Emu(1_000_000L), Emu(10_000_000L), Emu(2_000_000L))
        val landscape = PageSettings(PageSize.A4.transposed(), PageSettings.DEFAULT.margins)
        val portrait = PageSettings(PageSize.A4, PageSettings.DEFAULT.margins)
        val beforePage = permanentPage(
            id = pageId, pageSettings = landscape, overlays = listOf(shapeAt(shapeId, bounds)), paragraphs = paragraphs
        )
        val afterPage = permanentPage(
            id = pageId,
            pageSettings = portrait,
            overlays = listOf(shapeAt(shapeId, bounds, ElementTransform(offsetX = Emu(-2_440_000L)))),
            paragraphs = paragraphs
        )

        val result = computeRevealTarget(before = document(listOf(beforePage)), after = document(listOf(afterPage)))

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
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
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
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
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
        val overlays = listOf(stroke(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(10L), Emu(10L))))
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
            overlays = listOf(stroke(newStrokeId, RectEMU(Emu(0L), Emu(0L), Emu(10L), Emu(10L)))),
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

    // =================================================================================
    // (i) 합성 순서만 바뀐 overlay — id·인스턴스·소유 페이지가 모두 같고 리스트 배열 순서만
    //     다른 경우. identity 판정은 공집합이라 순서 대조로 좁혀야 대상이 나온다.
    // =================================================================================

    @Test
    fun `i - composition order change only yields the moved element (rotation raising one element to the top)`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val a = shapeAt(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L)))
        val b = shapeAt(ElementId.generate(), RectEMU(Emu(200L), Emu(0L), Emu(300L), Emu(100L)))
        val c = shapeAt(ElementId.generate(), RectEMU(Emu(400L), Emu(0L), Emu(500L), Emu(100L)))
        val d = shapeAt(ElementId.generate(), RectEMU(Emu(600L), Emu(0L), Emu(700L), Emu(100L)))
        val beforePage = permanentPage(id = pageId, overlays = listOf(a, b, c, d), paragraphs = paragraphs)
        val afterPage = permanentPage(id = pageId, overlays = listOf(b, c, d, a), paragraphs = paragraphs)

        val result = computeRevealTarget(before = document(listOf(beforePage)), after = document(listOf(afterPage)))

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(pageId)
        val area = result.area as RevealArea.Overlays
        assertThat(area.elements).hasSize(1)
        assertThat(area.elements[0]).isSameInstanceAs(a)
        assertThat(area.overflowChildIndex).isNull()
    }

    @Test
    fun `i - composition order change only yields the moved element (rotation lowering one element to the bottom)`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val a = shapeAt(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L)))
        val b = shapeAt(ElementId.generate(), RectEMU(Emu(200L), Emu(0L), Emu(300L), Emu(100L)))
        val c = shapeAt(ElementId.generate(), RectEMU(Emu(400L), Emu(0L), Emu(500L), Emu(100L)))
        val d = shapeAt(ElementId.generate(), RectEMU(Emu(600L), Emu(0L), Emu(700L), Emu(100L)))
        val beforePage = permanentPage(id = pageId, overlays = listOf(b, c, d, a), paragraphs = paragraphs)
        val afterPage = permanentPage(id = pageId, overlays = listOf(a, b, c, d), paragraphs = paragraphs)

        val result = computeRevealTarget(before = document(listOf(beforePage)), after = document(listOf(afterPage)))

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(pageId)
        val area = result.area as RevealArea.Overlays
        assertThat(area.elements).hasSize(1)
        assertThat(area.elements[0]).isSameInstanceAs(a)
        assertThat(area.overflowChildIndex).isNull()
    }

    @Test
    fun `i - composition order change of an adjacent pair yields both elements in the restored order`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val a = shapeAt(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L)))
        val b = shapeAt(ElementId.generate(), RectEMU(Emu(200L), Emu(0L), Emu(300L), Emu(100L)))
        val beforePage = permanentPage(id = pageId, overlays = listOf(a, b), paragraphs = paragraphs)
        val afterPage = permanentPage(id = pageId, overlays = listOf(b, a), paragraphs = paragraphs)

        val result = computeRevealTarget(before = document(listOf(beforePage)), after = document(listOf(afterPage)))

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(pageId)
        val area = result.area as RevealArea.Overlays
        assertThat(area.elements).hasSize(2)
        assertThat(area.elements[0]).isSameInstanceAs(b)
        assertThat(area.elements[1]).isSameInstanceAs(a)
        assertThat(area.overflowChildIndex).isNull()
    }

    @Test
    fun `L-S7-1 different-tier list position change (composition order unchanged) yields null`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val s = shapeAt(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L))) // GRAPHICS(0)
        val k = stroke(ElementId.generate(), RectEMU(Emu(200L), Emu(0L), Emu(300L), Emu(100L)), zOrder = 1) // HANDWRITING(1)
        val beforePage = permanentPage(id = pageId, overlays = listOf(s, k), paragraphs = paragraphs)
        // 배열 순서만 뒤집혔을 뿐, 합성 순서(zOrder 오름차순)는 두 경우 모두 [s, k] — 화면·순서
        // 조정 모두 무변화.
        val afterPage = permanentPage(id = pageId, overlays = listOf(k, s), paragraphs = paragraphs)

        val result = computeRevealTarget(before = document(listOf(beforePage)), after = document(listOf(afterPage)))

        assertThat(result).isNull()
    }

    /**
     * 페이지 구조 변경이 없는 entry(요소 우선 탐색 경로)에서 문서 순서상 앞 페이지의 `x` 가 뒤
     * 페이지로 옮겨 가고, 앞 페이지에는 `y` 가 그대로 남는다. 앞 페이지는 identity 판정이
     * 공집합이라 순서 대조까지 내려오는데, 한쪽에만 있는 `x` 를 비교에 넣으면 불일치 창이 생겨
     * 앞 페이지가 거짓 대상이 된다 — 양쪽 공통 id 로만 비교해야 도착 페이지의 `x` 가 대상이다.
     * (L-X1 은 출발 페이지가 비어 이 제한의 판별력이 약하고, L-X9 는 구조 변경 경로다.)
     */
    @Test
    fun `L-S7-4 an element departing an earlier page that keeps other overlays yields arrival at the destination page`() {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate()
        val page1Paragraphs = listOf(paragraph("One"))
        val page2Paragraphs = listOf(paragraph("Two"))
        val x = shapeAt(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L)))
        val y = shapeAt(ElementId.generate(), RectEMU(Emu(200L), Emu(0L), Emu(300L), Emu(100L)))

        val beforePage1 = permanentPage(id = page1Id, overlays = listOf(x, y), paragraphs = page1Paragraphs)
        val beforePage2 = permanentPage(id = page2Id, overlays = emptyList(), paragraphs = page2Paragraphs)
        val afterPage1 = permanentPage(id = page1Id, overlays = listOf(y), paragraphs = page1Paragraphs)
        val afterPage2 = permanentPage(id = page2Id, overlays = listOf(x), paragraphs = page2Paragraphs)

        val result = computeRevealTarget(
            before = document(listOf(beforePage1, beforePage2)),
            after = document(listOf(afterPage1, afterPage2))
        )

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(page2Id)
        val area = result.area as RevealArea.Overlays
        assertThat(area.elements).hasSize(1)
        assertThat(area.elements[0]).isSameInstanceAs(x)
        assertThat(area.overflowChildIndex).isNull()
    }

    /**
     * 불일치 창이 합성 순서의 안쪽(`i > 0`, `j` < 마지막)에 있는 회전. 손글씨 `k` 는 raw 리스트
     * 맨 앞에 있지만 합성 순서로는 맨 위라 창 밖이다. before 합성 [a, b, c, d, k] → after 합성
     * [a, c, d, b, k] — `b` 하나가 도형 층 맨 위로 올라간 회전이다.
     */
    @Test
    fun `L-S7-5 an interior rotation beneath a handwriting element yields only the moved element`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val a = shapeAt(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L)))
        val b = shapeAt(ElementId.generate(), RectEMU(Emu(200L), Emu(0L), Emu(300L), Emu(100L)))
        val c = shapeAt(ElementId.generate(), RectEMU(Emu(400L), Emu(0L), Emu(500L), Emu(100L)))
        val d = shapeAt(ElementId.generate(), RectEMU(Emu(600L), Emu(0L), Emu(700L), Emu(100L)))
        val k = stroke(ElementId.generate(), RectEMU(Emu(0L), Emu(200L), Emu(100L), Emu(300L)), zOrder = 1)
        val beforePage = permanentPage(id = pageId, overlays = listOf(k, a, b, c, d), paragraphs = paragraphs)
        val afterPage = permanentPage(id = pageId, overlays = listOf(k, a, c, d, b), paragraphs = paragraphs)

        val result = computeRevealTarget(before = document(listOf(beforePage)), after = document(listOf(afterPage)))

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(pageId)
        val area = result.area as RevealArea.Overlays
        assertThat(area.elements).hasSize(1)
        assertThat(area.elements[0]).isSameInstanceAs(b)
        assertThat(area.overflowChildIndex).isNull()
    }

    /**
     * 한 원소의 회전으로 설명되지 않는 순서 변화는 불일치 창 전체를 복원 후 합성 순서로 낸다.
     * before [a, b, c, d, e] → after [a, d, c, b, e] — 창은 인덱스 1..3, 결과 [d, c, b].
     */
    @Test
    fun `L-S7-6 a reorder that is not a single rotation yields the whole mismatch window in restored order`() {
        val pageId = PageId.generate()
        val paragraphs = listOf(paragraph("Body"))
        val a = shapeAt(ElementId.generate(), RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L)))
        val b = shapeAt(ElementId.generate(), RectEMU(Emu(200L), Emu(0L), Emu(300L), Emu(100L)))
        val c = shapeAt(ElementId.generate(), RectEMU(Emu(400L), Emu(0L), Emu(500L), Emu(100L)))
        val d = shapeAt(ElementId.generate(), RectEMU(Emu(600L), Emu(0L), Emu(700L), Emu(100L)))
        val e = shapeAt(ElementId.generate(), RectEMU(Emu(800L), Emu(0L), Emu(900L), Emu(100L)))
        val beforePage = permanentPage(id = pageId, overlays = listOf(a, b, c, d, e), paragraphs = paragraphs)
        val afterPage = permanentPage(id = pageId, overlays = listOf(a, d, c, b, e), paragraphs = paragraphs)

        val result = computeRevealTarget(before = document(listOf(beforePage)), after = document(listOf(afterPage)))

        assertThat(result).isNotNull()
        assertThat(result!!.ownerPageId).isEqualTo(pageId)
        val area = result.area as RevealArea.Overlays
        assertThat(area.elements).hasSize(3)
        assertThat(area.elements[0]).isSameInstanceAs(d)
        assertThat(area.elements[1]).isSameInstanceAs(c)
        assertThat(area.elements[2]).isSameInstanceAs(b)
        assertThat(area.overflowChildIndex).isNull()
    }
}
