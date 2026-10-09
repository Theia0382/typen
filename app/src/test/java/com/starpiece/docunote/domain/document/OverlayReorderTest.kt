package com.starpiece.docunote.domain.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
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
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.testImage

/**
 * [List.canReorder] / [List.reordered] / [Document.enabledReorders] 단위 테스트.
 *
 * 리터럴 오라클: 도형 S1·S2(zOrder 0), 이미지 I1(zOrder 0), 손글씨 K1·K2(zOrder 1) 를 리스트
 * `[S1, K1, I1, S2, K2]`(합성 순서 `[S1, I1, S2, K1, K2]`)에 배치하고, 각 연산의 결과 리스트를
 * 독립적으로 산출한 기대값과 `containsExactly(...).inOrder()` 로 대조한다 — [reordered] 의
 * 구현이 재사용되지 않는다.
 */
class OverlayReorderTest {

    private val sampleBounds = RectEMU(left = 0, top = 0, right = 100_000, bottom = 100_000)

    private fun shape(id: String): ShapeElement = ShapeElement(
        id = ElementId(id),
        bounds = sampleBounds,
        zOrder = 0,
        shapeType = ShapeType.LINE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(sampleBounds.left, sampleBounds.top),
                PointEMU(sampleBounds.right, sampleBounds.bottom)
            )
        ),
        style = ShapeStyle.DEFAULT
    )

    private fun image(id: String): ImageElement = testImage(
        id = ElementId(id),
        bounds = sampleBounds,
        zOrder = 0,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png"
    )

    private fun stroke(id: String): StrokeElement = testStroke(
        id = ElementId(id),
        bounds = sampleBounds,
        zOrder = 1,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = 0, y = 0, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = 100_000, y = 100_000, pressure = 0.5f, timestamp = 1L)
        )
    )

    private val s1 = shape("S1")
    private val k1 = stroke("K1")
    private val i1 = image("I1")
    private val s2 = shape("S2")
    private val k2 = stroke("K2")

    /** 리스트 `[S1, K1, I1, S2, K2]` (합성 순서 `[S1, I1, S2, K1, K2]`). */
    private val list: List<PageElement> = listOf(s1, k1, i1, s2, k2)

    // =================================================================================
    // T-S4-1~5 — 리터럴 오라클
    // =================================================================================

    @Test
    fun `FORWARD S1 moves S1 past its next same-tier neighbor I1`() {
        val result = list.reordered(s1.id, OverlayReorder.FORWARD)

        assertThat(result).containsExactly(k1, i1, s1, s2, k2).inOrder()
        assertThat(result!!.inCompositionOrder()).containsExactly(i1, s1, s2, k1, k2).inOrder()
    }

    @Test
    fun `TO_FRONT S1 moves S1 past every same-tier neighbor`() {
        val result = list.reordered(s1.id, OverlayReorder.TO_FRONT)

        assertThat(result).containsExactly(k1, i1, s2, s1, k2).inOrder()
        assertThat(result!!.inCompositionOrder()).containsExactly(i1, s2, s1, k1, k2).inOrder()
    }

    @Test
    fun `BACKWARD S2 moves S2 before its previous same-tier neighbor I1`() {
        val result = list.reordered(s2.id, OverlayReorder.BACKWARD)

        assertThat(result).containsExactly(s1, k1, s2, i1, k2).inOrder()
        assertThat(result!!.inCompositionOrder()).containsExactly(s1, s2, i1, k1, k2).inOrder()
    }

    @Test
    fun `TO_BACK S2 moves S2 before every same-tier neighbor`() {
        val result = list.reordered(s2.id, OverlayReorder.TO_BACK)

        assertThat(result).containsExactly(s2, s1, k1, i1, k2).inOrder()
        assertThat(result!!.inCompositionOrder()).containsExactly(s2, s1, i1, k1, k2).inOrder()
    }

    @Test
    fun `FORWARD I1 moves I1 past S2, BACKWARD I1 moves I1 before S1`() {
        val forward = list.reordered(i1.id, OverlayReorder.FORWARD)
        assertThat(forward).containsExactly(s1, k1, s2, i1, k2).inOrder()

        val backward = list.reordered(i1.id, OverlayReorder.BACKWARD)
        assertThat(backward).containsExactly(i1, s1, k1, s2, k2).inOrder()
    }

    // =================================================================================
    // T-S4-6 — NoOp (경계) + enabledReorders
    // =================================================================================

    @Test
    fun `boundary reorders at the end of a tier subsequence are NoOp`() {
        // S2 는 GRAPHICS 부분열 [S1, I1, S2] 의 마지막 — 더 앞으로 갈 곳이 없다.
        assertThat(list.canReorder(s2.id, OverlayReorder.TO_FRONT)).isFalse()
        assertThat(list.canReorder(s2.id, OverlayReorder.FORWARD)).isFalse()
        assertThat(list.reordered(s2.id, OverlayReorder.TO_FRONT)).isNull()
        assertThat(list.reordered(s2.id, OverlayReorder.FORWARD)).isNull()

        // S1 은 부분열의 처음 — 더 뒤로 갈 곳이 없다.
        assertThat(list.canReorder(s1.id, OverlayReorder.TO_BACK)).isFalse()
        assertThat(list.canReorder(s1.id, OverlayReorder.BACKWARD)).isFalse()
        assertThat(list.reordered(s1.id, OverlayReorder.TO_BACK)).isNull()
        assertThat(list.reordered(s1.id, OverlayReorder.BACKWARD)).isNull()
    }

    @Test
    fun `reorder on an absent element id is NoOp for every operation`() {
        val absentId = ElementId("absent")

        OverlayReorder.entries.forEach { op ->
            assertThat(list.canReorder(absentId, op)).isFalse()
            assertThat(list.reordered(absentId, op)).isNull()
        }
    }

    @Test
    fun `a solo element in a one-element list is never reorderable`() {
        val solo = listOf<PageElement>(shape("SOLO"))

        OverlayReorder.entries.forEach { op ->
            assertThat(solo.canReorder(ElementId("SOLO"), op)).isFalse()
            assertThat(solo.reordered(ElementId("SOLO"), op)).isNull()
        }
    }

    @Test
    fun `a solo graphics element among handwriting is never reorderable`() {
        // 도형 1 개 + 손글씨 2 개 — 리스트 위치로는 앞뒤가 있지만 같은 겹침 층 부분열은 [SOLO] 뿐이다.
        val solo = shape("SOLO")
        val mixed = listOf<PageElement>(k1, solo, k2)

        OverlayReorder.entries.forEach { op ->
            assertThat(mixed.canReorder(solo.id, op)).isFalse()
            assertThat(mixed.reordered(solo.id, op)).isNull()
        }
        assertThat(documentWith(mixed).enabledReorders(solo.id)).isEmpty()
    }

    @Test
    fun `enabledReorders reflects each element position in its tier`() {
        val document = documentWith(list)

        assertThat(document.enabledReorders(s1.id))
            .containsExactly(OverlayReorder.TO_FRONT, OverlayReorder.FORWARD)
        assertThat(document.enabledReorders(s2.id))
            .containsExactly(OverlayReorder.BACKWARD, OverlayReorder.TO_BACK)
        assertThat(document.enabledReorders(i1.id))
            .containsExactly(*OverlayReorder.entries.toTypedArray())
    }

    @Test
    fun `enabledReorders is empty for a solo element and for an absent id`() {
        val soloDocument = documentWith(listOf(shape("SOLO")))
        assertThat(soloDocument.enabledReorders(ElementId("SOLO"))).isEmpty()

        val document = documentWith(list)
        assertThat(document.enabledReorders(ElementId("absent"))).isEmpty()
    }

    // =================================================================================
    // fixture
    // =================================================================================

    private fun documentWith(overlays: List<PageElement>): Document {
        val paragraph = Paragraph(
            id = ParagraphId("paragraph-001"),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId("run-001"), text = "Hello", format = TextFormat()))
        )
        val permanentPage = PermanentPage(
            id = PageId("page-permanent"),
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = overlays,
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf<Page>(permanentPage),
            metadata = null
        )
    }
}
