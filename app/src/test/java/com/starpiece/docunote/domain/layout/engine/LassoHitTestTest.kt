package com.starpiece.docunote.domain.layout.engine

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.domain.document.body.StrokePoints
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StackingTier
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.FillStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.testCreateStroke
import com.starpiece.docunote.testImage
import com.starpiece.docunote.testMedia
import org.junit.Test

/**
 * [LassoHitTest] — 올가미에 보이는 잉크가 일부라도 걸친 element 를 고른다(ADR-0299).
 *
 * 올가미는 page-local (0, 0)-(10 000, 10 000) EMU 정사각형. 획은 PEN 1pt — 반폭 0.5pt = 6 350 EMU(필압 무관, 손 계산).
 * 기대값은 element id 리터럴이다. 대조 leg: 표시 사각형(bounds)으로는 걸치지만 보이는 형상은 멀리 있는 도형(사선 직선 ·
 * 채우기 없는 큰 사각형 · 큰 타원 · 돌려서 멀어진 막대)과 잉크 경계 사각형만 겹치는 획은 고르지 않는다 — 사각형으로
 * 판정했다면 골랐을 경우들이다.
 */
class LassoHitTestTest {

    private val pageId = PageId("lasso-page")
    private val lasso = listOf(PointEMU(0L, 0L), PointEMU(10_000L, 0L), PointEMU(10_000L, 10_000L), PointEMU(0L, 10_000L))

    private fun stroke(id: String, vararg points: Pair<Long, Long>): StrokeElement {
        val created = testCreateStroke(
            points = points.mapIndexed { i, (x, y) -> StrokePoint(x = x, y = y, pressure = 0.5f, timestamp = i.toLong()) },
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f
        )
        return StrokeElement(
            id = ElementId(id),
            bounds = created.bounds,
            zOrder = created.zOrder,
            penType = created.penType,
            color = created.color,
            baseWidth = created.baseWidth,
            body = created.body,
            lod = created.lod
        )
    }

    private fun shape(
        id: String,
        type: ShapeType,
        vararg vertices: Pair<Long, Long>,
        filled: Boolean = false,
        rotation: Float = 0f
    ): ShapeElement {
        val geometry = ShapeGeometry(vertices = vertices.map { (x, y) -> PointEMU(x, y) })
        return ShapeElement(
            id = ElementId(id),
            bounds = geometry.calculateBounds(),
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = type,
            geometry = geometry,
            style = if (filled) ShapeStyle(fillStyle = FillStyle(type = FillType.SOLID)) else ShapeStyle(),
            transform = ElementTransform(rotation = rotation)
        )
    }

    private fun image(id: String, bounds: RectEMU): ImageElement = testImage(
        id = ElementId(id),
        bounds = bounds,
        zOrder = StackingTier.GRAPHICS.zOrder,
        media = testMedia("media/lasso-$id.png"),
        mimeType = "image/png"
    )

    private fun select(
        overlays: List<PageElement>,
        points: List<PointEMU> = lasso,
        isCandidate: (PageElement) -> Boolean = { true }
    ): List<String> {
        val page = PermanentPage(
            id = pageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = overlays,
            flow = TextFlow(paragraphs = emptyList()),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(page), metadata = null)
        return LassoHitTest.select(document, pageId, points, isCandidate) { s ->
            StrokePoints.of(TestBodies.store.peek(s.body)!!, s.origin)
        }.map { it.id.raw }
    }

    @Test
    fun `stroke with a point inside is selected`() {
        assertThat(select(listOf(stroke("in", 2_000L to 2_000L, 3_000L to 3_000L)))).containsExactly("in")
    }

    @Test
    fun `fast stroke crossing the lasso without any point inside is selected`() {
        assertThat(select(listOf(stroke("cross", -5_000L to 5_000L, 15_000L to 5_000L)))).containsExactly("cross")
    }

    @Test
    fun `stroke whose ink edge reaches the lasso is selected and one just beyond is not`() {
        // 중심선이 올가미 오른쪽 변에서 6 000 — 반폭 6 350 이내라 잉크가 닿는다.
        val near = stroke("near", 16_000L to 4_000L, 16_000L to 6_000L)
        // 6 400 — 반폭 밖.
        val beyond = stroke("beyond", 16_400L to 4_000L, 16_400L to 6_000L)

        assertThat(select(listOf(near, beyond))).containsExactly("near")
    }

    @Test
    fun `stroke passing the lasso corner diagonally is selected only within the half width`() {
        // 두 획 모두 잉크 경계 사각형은 올가미와 겹친다. 모서리 (10 000, 10 000) 에서 중심선까지
        // x + y = 28 000 은 8 000 / √2 ≈ 5 657 (반폭 6 350 이내), x + y = 30 000 은 10 000 / √2 ≈ 7 071 (밖).
        val corner = stroke("corner", 12_000L to 16_000L, 16_000L to 12_000L)
        val past = stroke("past", 13_000L to 17_000L, 17_000L to 13_000L)

        assertThat(select(listOf(corner, past))).containsExactly("corner")
    }

    @Test
    fun `unfilled rectangle around the lasso is not selected but a filled one is`() {
        val frame = shape("frame", ShapeType.RECTANGLE, -50_000L to -50_000L, 60_000L to 60_000L)
        val solid = shape("solid", ShapeType.RECTANGLE, -50_000L to -50_000L, 60_000L to 60_000L, filled = true)

        assertThat(select(listOf(frame))).isEmpty()
        assertThat(select(listOf(solid))).containsExactly("solid")
    }

    @Test
    fun `diagonal line whose bounding box covers the lasso but whose stroke is far is not selected`() {
        // x + y = −40 000 — 올가미 모서리 (0, 0) 에서 약 28 284 EMU.
        val diagonal = shape("diagonal", ShapeType.LINE, -60_000L to 20_000L, 20_000L to -60_000L)
        val through = shape("through", ShapeType.LINE, -30_000L to 40_000L, 40_000L to -30_000L)

        assertThat(select(listOf(diagonal, through))).containsExactly("through")
    }

    @Test
    fun `unfilled ellipse is selected only where its outline meets the lasso`() {
        // 중심 (5 000, 5 000) 반지름 6 000 — 원이 올가미 네 변을 가로지른다.
        val crossing = shape("crossing", ShapeType.ELLIPSE, -1_000L to -1_000L, 11_000L to 11_000L)
        // 반지름 50 000 — 올가미가 원 안에만 있다.
        val around = shape("around", ShapeType.ELLIPSE, -45_000L to -45_000L, 55_000L to 55_000L)

        assertThat(select(listOf(crossing, around))).containsExactly("crossing")
    }

    @Test
    fun `rotation about the bounds center decides which bar reaches the lasso`() {
        // 중심 (50 000, 5 000) 의 가로 막대(x 5 000 ~ 95 000)를 90° 돌리면 세로 막대(x 49 000 ~ 51 000)가 되어 올가미에서
        // 39 000 떨어진다 — 돌리기 전 bounds 만 올가미에 걸친다.
        val turnedAway = shape("away", ShapeType.RECTANGLE, 5_000L to 4_000L, 95_000L to 6_000L, rotation = 90f)
        // 같은 중심의 세로 막대(y −40 000 ~ 50 000)를 90° 돌리면 가로 막대(x 5 000 ~ 95 000)가 되어 왼쪽 끝이 올가미 안이다.
        val turnedIn = shape("in", ShapeType.RECTANGLE, 49_000L to -40_000L, 51_000L to 50_000L, rotation = 90f)

        assertThat(select(listOf(turnedAway, turnedIn))).containsExactly("in")
    }

    @Test
    fun `image is an area so a lasso inside it selects it and a far image is not`() {
        val under = image("under", RectEMU(-20_000L, -20_000L, 30_000L, 30_000L))
        val far = image("far", RectEMU(40_000L, 40_000L, 50_000L, 50_000L))

        assertThat(select(listOf(under, far))).containsExactly("under")
    }

    @Test
    fun `candidate predicate excludes kinds and result follows composition order`() {
        val ink = stroke("ink", 2_000L to 2_000L, 3_000L to 3_000L)
        val box = shape("box", ShapeType.RECTANGLE, 4_000L to 4_000L, 6_000L to 6_000L)

        // overlays 순서는 획 → 도형이지만 합성 순서(도형 층 < 손글씨 층)로 돌려준다.
        assertThat(select(listOf(ink, box))).containsExactly("box", "ink").inOrder()
        assertThat(select(listOf(ink, box), isCandidate = { it !is StrokeElement })).containsExactly("box")
    }

    @Test
    fun `fewer than three lasso points or an EphemeralPage select nothing`() {
        val ink = stroke("ink", 2_000L to 2_000L, 3_000L to 3_000L)
        assertThat(select(listOf(ink), points = lasso.take(2))).isEmpty()

        val ephemeral = EphemeralPage(
            id = pageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 0, endCharInPara = 0)
        )
        val document = Document(id = DocumentId.generate(), pages = listOf<Page>(ephemeral), metadata = null)
        assertThat(LassoHitTest.select(document, pageId, lasso, { true }) { error("no strokes") }).isEmpty()
    }
}
