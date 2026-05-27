package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/**
 * sealed [PageElement] (StrokeElement / ShapeElement / ImageElement) polymorphic 직렬화 검증 테스트.
 *
 * # DOCUNOTE-151 Stage 2 산출물 — Polymorphic discriminator 봉인
 *
 * 본 테스트는 `Page.overlays` 안에서 사용되는 sealed [PageElement] 의 wire format 정합을
 * 단위 수준에서 봉인합니다 (Stage 2 의 Acceptance Criteria #2 직접 검증).
 *
 * # 검증 범위
 *
 * - **§8.1 D2 — sealed @SerialName 매핑** (.dnote spec v2.2):
 *   [StrokeElement] → `"stroke"` / [ShapeElement] → `"shape"` / [ImageElement] → `"image"`.
 * - **§8.1 D3 — classDiscriminator 명시** (.dnote spec v2.2): `"type"` 키 사용.
 * - **byte 일치 round-trip**: 직렬화 → 역직렬화 → 직렬화 = 동일 byte (deterministic).
 * - **inline 필드 보존**: penType / color / baseWidth / shapeType / referenceKey / mimeType 등.
 *
 * # 비검증 영역
 *
 * - I-PE1 invariant 검증 (Domain Layer entity 책임 — 본 Stage 와 분리).
 * - bounds traversal 정합 (Stage 5 — Library Module 영역).
 *
 * # 테스트 구조
 *
 * 본 테스트는 [DnoteDocumentSerializer] 직접 호출 대신 [Json] 만으로 wire format 을 검증
 * 합니다 — sealed polymorphism 은 ZIP 외피와 무관한 *직렬화기 자체의 책임* 이므로,
 * Json instance 만으로 검증하여 ZIP I/O 비용 / Robolectric 무관하게 회귀 안전망을 보장합니다.
 *
 * @see DnoteDocumentSerializer.createDefaultJson
 * @see PageElement
 * @see StrokeElement
 * @see ShapeElement
 * @see ImageElement
 */
class PolymorphicPageElementSerializationTest {

    /**
     * 프로덕션 [DnoteDocumentSerializer.createDefaultJson] 과 동일한 [Json] 인스턴스를 사용.
     */
    private val json: Json = DnoteDocumentSerializer.createDefaultJson()

    // ============================================================
    // §8.1 sealed @SerialName 매핑 검증 — discriminator 직접 확인
    // ============================================================

    @Test
    fun `StrokeElement 는 type=stroke 으로 직렬화된다`() {
        val element: PageElement = createStrokeElement(id = "stroke-1")

        val output = json.encodeToString(PageElement.serializer(), element)
        val tree = Json.parseToJsonElement(output).jsonObject

        // D2 — @SerialName("stroke") 검증
        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("stroke")
    }

    @Test
    fun `ShapeElement 는 type=shape 으로 직렬화된다`() {
        val element: PageElement = createShapeElement(id = "shape-1")

        val output = json.encodeToString(PageElement.serializer(), element)
        val tree = Json.parseToJsonElement(output).jsonObject

        // D2 — @SerialName("shape") 검증
        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("shape")
    }

    @Test
    fun `ImageElement 는 type=image 으로 직렬화된다`() {
        val element: PageElement = createImageElement(id = "image-1")

        val output = json.encodeToString(PageElement.serializer(), element)
        val tree = Json.parseToJsonElement(output).jsonObject

        // D2 — @SerialName("image") 검증
        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("image")
    }

    // ============================================================
    // round-trip byte 일치 검증 (Acceptance Criteria #2)
    // ============================================================

    @Test
    fun `StrokeElement 는 라운드트립 후 byte 일치한다`() {
        val original: PageElement = createStrokeElement(id = "stroke-rt-1")

        val firstEncoding = json.encodeToString(PageElement.serializer(), original)
        val decoded = json.decodeFromString(PageElement.serializer(), firstEncoding)
        val secondEncoding = json.encodeToString(PageElement.serializer(), decoded)

        assertThat(secondEncoding).isEqualTo(firstEncoding)
        assertThat(decoded).isInstanceOf(StrokeElement::class.java)
    }

    @Test
    fun `ShapeElement 는 라운드트립 후 byte 일치한다`() {
        val original: PageElement = createShapeElement(id = "shape-rt-1")

        val firstEncoding = json.encodeToString(PageElement.serializer(), original)
        val decoded = json.decodeFromString(PageElement.serializer(), firstEncoding)
        val secondEncoding = json.encodeToString(PageElement.serializer(), decoded)

        assertThat(secondEncoding).isEqualTo(firstEncoding)
        assertThat(decoded).isInstanceOf(ShapeElement::class.java)
    }

    @Test
    fun `ImageElement 는 라운드트립 후 byte 일치한다`() {
        val original: PageElement = createImageElement(id = "image-rt-1")

        val firstEncoding = json.encodeToString(PageElement.serializer(), original)
        val decoded = json.decodeFromString(PageElement.serializer(), firstEncoding)
        val secondEncoding = json.encodeToString(PageElement.serializer(), decoded)

        assertThat(secondEncoding).isEqualTo(firstEncoding)
        assertThat(decoded).isInstanceOf(ImageElement::class.java)
    }

    // ============================================================
    // inline 필드 보존 검증 — 라운드트립 후 모델 동등성
    // ============================================================

    @Test
    fun `StrokeElement 의 모든 inline 필드는 라운드트립 후 보존된다`() {
        val originalPoints = listOf(
            StrokePoint(x = 100L, y = 200L, pressure = 0.5f, timestamp = 1000L),
            StrokePoint(x = 300L, y = 400L, pressure = 0.75f, timestamp = 2000L)
        )
        val original = StrokeElement(
            id = ElementId("stroke-fields-1"),
            bounds = RectEMU(left = 0, top = 0, right = 1000, bottom = 1000),
            zOrder = 5,
            penType = PenType.PRESSURE_PEN,
            color = 0xFFFF0000.toInt(), // 빨강
            baseWidth = 2.5f,
            points = originalPoints
        )

        val encoded = json.encodeToString(PageElement.serializer(), original as PageElement)
        val decoded = json.decodeFromString(PageElement.serializer(), encoded) as StrokeElement

        // 모든 inline 필드 동등성 검증
        assertThat(decoded.id).isEqualTo(ElementId("stroke-fields-1"))
        assertThat(decoded.bounds).isEqualTo(RectEMU(0, 0, 1000, 1000))
        assertThat(decoded.zOrder).isEqualTo(5)
        assertThat(decoded.penType).isEqualTo(PenType.PRESSURE_PEN)
        assertThat(decoded.color).isEqualTo(0xFFFF0000.toInt())
        assertThat(decoded.baseWidth).isEqualTo(2.5f)
        assertThat(decoded.points).hasSize(2)
        assertThat(decoded.points[0].x).isEqualTo(100)
        assertThat(decoded.points[1].pressure).isEqualTo(0.75f)
    }

    @Test
    fun `ShapeElement 의 모든 inline 필드는 라운드트립 후 보존된다`() {
        val original = ShapeElement(
            id = ElementId("shape-fields-1"),
            bounds = RectEMU(left = 100, top = 100, right = 1100, bottom = 1100),
            zOrder = 3,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(0, 0),
                    PointEMU(1000, 0),
                    PointEMU(1000, 1000),
                    PointEMU(0, 1000)
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

        val encoded = json.encodeToString(PageElement.serializer(), original as PageElement)
        val decoded = json.decodeFromString(PageElement.serializer(), encoded) as ShapeElement

        assertThat(decoded.id).isEqualTo(ElementId("shape-fields-1"))
        assertThat(decoded.bounds).isEqualTo(RectEMU(100, 100, 1100, 1100))
        assertThat(decoded.zOrder).isEqualTo(3)
        assertThat(decoded.shapeType).isEqualTo(ShapeType.RECTANGLE)
        assertThat(decoded.geometry.vertices).hasSize(4)
        assertThat(decoded.style).isEqualTo(ShapeStyle.DEFAULT)
        assertThat(decoded.transform).isEqualTo(ElementTransform.IDENTITY)
    }

    @Test
    fun `ImageElement 의 모든 inline 필드는 라운드트립 후 보존된다`() {
        val original = ImageElement(
            id = ElementId("image-fields-1"),
            bounds = RectEMU(left = 0, top = 0, right = 5000, bottom = 5000),
            zOrder = 2,
            referenceKey = "media/image-abc-123.png",
            mimeType = "image/png",
            transform = ElementTransform(
                offsetX = 100L,
                offsetY = 200L,
                rotation = 45f,
                scaleX = 1.5f,
                scaleY = 1.5f
            )
        )

        val encoded = json.encodeToString(PageElement.serializer(), original as PageElement)
        val decoded = json.decodeFromString(PageElement.serializer(), encoded) as ImageElement

        assertThat(decoded.id).isEqualTo(ElementId("image-fields-1"))
        assertThat(decoded.bounds).isEqualTo(RectEMU(0, 0, 5000, 5000))
        assertThat(decoded.zOrder).isEqualTo(2)
        assertThat(decoded.referenceKey).isEqualTo("media/image-abc-123.png")
        assertThat(decoded.mimeType).isEqualTo("image/png")
        assertThat(decoded.transform.offsetX).isEqualTo(100L)
        assertThat(decoded.transform.rotation).isEqualTo(45f)
        assertThat(decoded.transform.scaleX).isEqualTo(1.5f)
    }

    // ============================================================
    // PageElement 다형 List 직렬화 — 실 사용 시나리오
    // ============================================================

    @Test
    fun `PageElement 다형 List 는 라운드트립 후 byte 일치한다`() {
        // Page.overlays 의 실제 사용 패턴 — 3 자식 혼재
        val originalList: List<PageElement> = listOf(
            createStrokeElement(id = "elem-stroke"),
            createShapeElement(id = "elem-shape"),
            createImageElement(id = "elem-image")
        )

        // ListSerializer 자동 적용
        val firstEncoding = json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(PageElement.serializer()),
            originalList
        )
        val decoded = json.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(PageElement.serializer()),
            firstEncoding
        )
        val secondEncoding = json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(PageElement.serializer()),
            decoded
        )

        assertThat(secondEncoding).isEqualTo(firstEncoding)
        assertThat(decoded).hasSize(3)
        assertThat(decoded[0]).isInstanceOf(StrokeElement::class.java)
        assertThat(decoded[1]).isInstanceOf(ShapeElement::class.java)
        assertThat(decoded[2]).isInstanceOf(ImageElement::class.java)
    }

    // ============================================================
    // private helpers
    // ============================================================

    private fun createStrokeElement(id: String): StrokeElement = StrokeElement(
        id = ElementId(id),
        bounds = RectEMU(left = 0, top = 0, right = 1000, bottom = 1000),
        zOrder = 0,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 1.0f,
        points = listOf(
            StrokePoint(x = 0L, y = 0L, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = 1000L, y = 1000L, pressure = 0.5f, timestamp = 100L)
        )
    )

    private fun createShapeElement(id: String): ShapeElement = ShapeElement(
        id = ElementId(id),
        bounds = RectEMU(left = 0, top = 0, right = 500, bottom = 500),
        zOrder = 1,
        shapeType = ShapeType.LINE,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(0, 0), PointEMU(500, 500))
        ),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    private fun createImageElement(id: String): ImageElement = ImageElement(
        id = ElementId(id),
        bounds = RectEMU(left = 0, top = 0, right = 2000, bottom = 2000),
        zOrder = 2,
        referenceKey = "media/image-${id}.png",
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY
    )
}
