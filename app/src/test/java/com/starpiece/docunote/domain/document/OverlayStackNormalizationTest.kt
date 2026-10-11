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
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.testImage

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

    private fun image(zOrder: Int, idHint: String): ImageElement = testImage(
        id = ElementId(idHint),
        bounds = sampleBounds,
        zOrder = zOrder,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png"
    )

    private fun stroke(zOrder: Int, idHint: String): StrokeElement = testStroke(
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

    // ===== T-S3-6: 구 손글씨 재생성 — id/bounds/penType/color/baseWidth 보존, 원본 키 · LOD 참조 공유 =====

    @Test
    fun `정규화가 필요한 StrokeElement 는 zOrder 만 바뀌고 나머지 필드와 원본 키 · LOD 참조는 보존된다`() {
        val original = stroke(zOrder = 0, idHint = "K")
        val originalPage = page("p1", listOf(original))

        val restored = originalPage.normalizedStacking().overlays.first() as StrokeElement

        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.bounds).isEqualTo(original.bounds)
        assertThat(restored.penType).isEqualTo(original.penType)
        assertThat(restored.color).isEqualTo(original.color)
        assertThat(restored.baseWidth).isEqualTo(original.baseWidth)
        assertThat(restored.zOrder).isEqualTo(1)
        assertThat(restored.body).isSameInstanceAs(original.body)
        assertThat(restored.lod).isSameInstanceAs(original.lod)
    }

    // T-S3-6 대조 — 도형·이미지의 재생성도 zOrder 외 필드(기본값이 아닌 transform·style·
    // geometry 포함)를 하나도 기본값으로 되돌리지 않는다.
    @Test
    fun `정규화가 필요한 ShapeElement 와 ImageElement 는 zOrder 외 필드가 기본값이 아닌 채로 보존된다`() {
        val shapeGeometry = ShapeGeometry(
            vertices = listOf(PointEMU(10_000, 20_000), PointEMU(90_000, 80_000))
        )
        val shape = ShapeElement(
            id = ElementId("S"),
            bounds = RectEMU(left = 10_000, top = 20_000, right = 90_000, bottom = 80_000),
            zOrder = 5,
            shapeType = ShapeType.RECTANGLE,
            geometry = shapeGeometry,
            style = ShapeStyle(lineStyle = LineStyle(color = 0xFF112233.toInt(), width = 4.0f)),
            transform = ElementTransform(offsetX = 1_000L, offsetY = 2_000L, rotation = 30f, scaleX = 1.5f, scaleY = 0.5f)
        )
        val image = testImage(
            id = ElementId("I"),
            bounds = RectEMU(left = 0, top = 0, right = 50_000, bottom = 40_000),
            zOrder = 3,
            media = testMedia("media/img-keep.jpg"),
            mimeType = "image/jpeg",
            transform = ElementTransform(offsetX = -500L, rotation = 90f),
            style = ImageStyle(
                border = LineStyle(color = 0xFF00FF00.toInt(), width = 3.0f),
                crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.8f, bottom = 0.9f)
            )
        )

        val result = page("p1", listOf(shape, image)).normalizedStacking()

        // 옛 zOrder 오름차순 = [I(3), S(5)] 로 재배열된 뒤 둘 다 도형·이미지 층 값 0
        assertThat(result.overlays.map { it.id.raw }).containsExactly("I", "S").inOrder()
        val restoredImage = result.overlays[0] as ImageElement
        val restoredShape = result.overlays[1] as ShapeElement

        assertThat(restoredShape).isNotSameInstanceAs(shape)
        assertThat(restoredShape.zOrder).isEqualTo(0)
        assertThat(restoredShape.bounds).isEqualTo(RectEMU(left = 10_000, top = 20_000, right = 90_000, bottom = 80_000))
        assertThat(restoredShape.shapeType).isEqualTo(ShapeType.RECTANGLE)
        assertThat(restoredShape.geometry).isEqualTo(
            ShapeGeometry(vertices = listOf(PointEMU(10_000, 20_000), PointEMU(90_000, 80_000)))
        )
        assertThat(restoredShape.style).isEqualTo(
            ShapeStyle(lineStyle = LineStyle(color = 0xFF112233.toInt(), width = 4.0f))
        )
        assertThat(restoredShape.transform).isEqualTo(
            ElementTransform(offsetX = 1_000L, offsetY = 2_000L, rotation = 30f, scaleX = 1.5f, scaleY = 0.5f)
        )

        assertThat(restoredImage).isNotSameInstanceAs(image)
        assertThat(restoredImage.zOrder).isEqualTo(0)
        assertThat(restoredImage.bounds).isEqualTo(RectEMU(left = 0, top = 0, right = 50_000, bottom = 40_000))
        assertThat(restoredImage.body.raw).isEqualTo("media/img-keep.jpg")
        assertThat(restoredImage.body).isSameInstanceAs(image.body)
        assertThat(restoredImage.mimeType).isEqualTo("image/jpeg")
        assertThat(restoredImage.transform).isEqualTo(ElementTransform(offsetX = -500L, rotation = 90f))
        assertThat(restoredImage.style).isEqualTo(
            ImageStyle(
                border = LineStyle(color = 0xFF00FF00.toInt(), width = 3.0f),
                crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.8f, bottom = 0.9f)
            )
        )
    }

    // ===== T-S3-7 (domain 고정점): 순서 연산 결과 리터럴 — 이미 정규형이면 순서·값 불변 =====
    // 저장 → 불러오기 경로의 같은 리터럴은 DnoteStackNormalizationGuardTest 의 T-S3-7 이 소유한다.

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
