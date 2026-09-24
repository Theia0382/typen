package com.starpiece.docunote.domain.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.ImageElement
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
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test

/**
 * [Document.normalizedStacking] / [PermanentPage.normalizedStacking] 단위 테스트 — 이미
 * 정규형인 문서·page·element 는 같은 인스턴스를 그대로 반환하고, 정규화가 필요한 element
 * 만 재생성됨을 독립 리터럴로 검증한다.
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class OverlayStackNormalizationTest {

    private val sampleBounds = RectEMU(left = 0, top = 0, right = 100_000, bottom = 100_000)

    private fun shape(zOrder: Int, idHint: String): ShapeElement = ShapeElement(
        id = ElementId(idHint),
        bounds = sampleBounds,
        zOrder = zOrder,
        shapeType = ShapeType.LINE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(sampleBounds.left, sampleBounds.top),
                PointEMU(sampleBounds.right, sampleBounds.bottom)
            )
        ),
        style = ShapeStyle.DEFAULT
    )

    private fun image(zOrder: Int, idHint: String): ImageElement = ImageElement(
        id = ElementId(idHint),
        bounds = sampleBounds,
        zOrder = zOrder,
        referenceKey = "media/img-test.png",
        mimeType = "image/png"
    )

    private fun stroke(zOrder: Int, idHint: String): StrokeElement = StrokeElement(
        id = ElementId(idHint),
        bounds = sampleBounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = 0, y = 0, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = 100_000, y = 100_000, pressure = 0.5f, timestamp = 1L)
        )
    )

    private fun page(id: String, overlays: List<com.starpiece.docunote.domain.document.model.PageElement>): PermanentPage =
        PermanentPage(
            id = PageId(id),
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = ParagraphId.generate(),
                        format = ParagraphFormat(),
                        runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat()))
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )

    // ===== T-S3-5: Document / PermanentPage identity 보존 =====

    @Test
    fun `이미 정규형인 문서의 normalizedStacking 은 같은 인스턴스를 반환한다`() {
        val doc = Document(
            id = DocumentId.generate(),
            pages = listOf(page("p1", listOf(shape(0, "S"), stroke(1, "K")))),
            metadata = null
        )

        assertThat(doc.normalizedStacking()).isSameInstanceAs(doc)
    }

    @Test
    fun `바뀌지 않은 PermanentPage 와 그 안 element 는 인스턴스가 보존된다`() {
        val normalizedShape = shape(0, "S")
        val unnormalizedStroke = stroke(0, "K") // HANDWRITING 목표값은 1 — 재생성 대상
        val page1 = page("p1", listOf(normalizedShape, unnormalizedStroke))
        val page2 = page("p2", listOf(shape(0, "S2"))) // 이미 정규형 — page 전체 보존
        val doc = Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)

        val result = doc.normalizedStacking()

        assertThat(result).isNotSameInstanceAs(doc)
        assertThat(result.pages[1]).isSameInstanceAs(page2)

        val resultPage1 = result.pages[0] as PermanentPage
        assertThat(resultPage1).isNotSameInstanceAs(page1)
        assertThat(resultPage1.overlays[0]).isSameInstanceAs(normalizedShape)
        assertThat(resultPage1.overlays[1]).isNotSameInstanceAs(unnormalizedStroke)
    }

    @Test
    fun `EphemeralPage 는 건드리지 않고 인스턴스를 보존한다`() {
        val ephemeral = EphemeralPage(
            id = PageId("eph1"),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 0, 0)
        )
        val permanent = page("p1", listOf(stroke(0, "K"))) // 정규화 필요 — 다른 page 도 함께 있는지 확인
        val doc = Document(id = DocumentId.generate(), pages = listOf(permanent, ephemeral), metadata = null)

        val result = doc.normalizedStacking()

        assertThat(result.pages[1]).isSameInstanceAs(ephemeral)
    }

    @Test
    fun `normalizedStacking 은 멱등이다`() {
        val doc = Document(
            id = DocumentId.generate(),
            pages = listOf(page("p1", listOf(stroke(0, "K"), shape(5, "S")))),
            metadata = null
        )

        val once = doc.normalizedStacking()
        val twice = once.normalizedStacking()

        assertThat(twice).isSameInstanceAs(once)
    }

    // ===== T-S3-6: 구 손글씨 재생성 — id/bounds/penType/color/baseWidth 보존, points 참조 공유 =====

    @Test
    fun `정규화가 필요한 StrokeElement 는 zOrder 만 바뀌고 나머지 필드와 points 참조는 보존된다`() {
        val original = stroke(zOrder = 0, idHint = "K")
        val originalPage = page("p1", listOf(original))

        val restored = originalPage.normalizedStacking().overlays.first() as StrokeElement

        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.bounds).isEqualTo(original.bounds)
        assertThat(restored.penType).isEqualTo(original.penType)
        assertThat(restored.color).isEqualTo(original.color)
        assertThat(restored.baseWidth).isEqualTo(original.baseWidth)
        assertThat(restored.zOrder).isEqualTo(1)
        assertThat(restored.points === original.points).isTrue()
    }

    // ===== T-S3-7: 순서 연산 결과 리터럴 — 이미 정규형이면 순서·값 불변 =====

    @Test
    fun `순서 연산 결과처럼 이미 정규형인 5 원소 overlays 는 순서와 값이 그대로다`() {
        val k1 = stroke(zOrder = 1, idHint = "K1")
        val i0 = image(zOrder = 0, idHint = "I0")
        val s0 = shape(zOrder = 0, idHint = "S0")
        val s2 = shape(zOrder = 0, idHint = "S2")
        val k2 = stroke(zOrder = 1, idHint = "K2")
        val original = page("p1", listOf(k1, i0, s0, s2, k2))

        val result = original.normalizedStacking()

        assertThat(result).isSameInstanceAs(original)
        assertThat(result.overlays.map { it.id.raw }).containsExactly("K1", "I0", "S0", "S2", "K2").inOrder()
        assertThat(result.overlays.map { it.zOrder }).containsExactly(1, 0, 0, 0, 1).inOrder()
    }
}
