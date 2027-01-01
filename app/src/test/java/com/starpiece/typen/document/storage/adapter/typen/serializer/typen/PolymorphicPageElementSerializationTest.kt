package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.absolutePoints
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter

/**
 * sealed [PageElement] (StrokeElement / ShapeElement / ImageElement) polymorphic 직렬화 검증 테스트.
 *
 * # 산출물 — Polymorphic discriminator 봉인
 *
 * 본 테스트는 `Page.overlays` 안에서 사용되는 sealed [PageElement] 의 wire format 정합을
 * 단위 수준에서 봉인합니다 (Acceptance Criteria #2 직접 검증).
 *
 * # 검증 범위
 *
 * - **갈래 이름 매핑** (.typen 형식 Spec §6.6.1 · §8.1 — overlay 직렬화기):
 * [StrokeElement] → `"stroke"` / [ShapeElement] → `"shape"` / [ImageElement] → `"image"`.
 * - **classDiscriminator 명시** (.typen 형식 Spec §8.1): `"type"` 키 사용.
 * - **byte 일치 round-trip**: 직렬화 → 역직렬화 → 직렬화 = 동일 byte (deterministic).
 * - **inline 필드 보존**: penType / color / baseWidth / shapeType / referenceKey / mimeType 등.
 *
 * # 비검증 영역
 *
 * - I-PE1 invariant 검증 (Domain Layer entity 책임 — 본 Stage 와 분리).
 * - bounds traversal 정합 .
 *
 * # 테스트 구조
 *
 * 본 테스트는 [TypenDocumentSerializer] 직접 호출 대신 [Json] 만으로 wire format 을 검증
 * 합니다 — overlay element 의 갈래 직렬화(overlay 직렬화기)는 ZIP 외피와 무관한 *직렬화기 자체의 책임* 이므로,
 * Json instance 만으로 검증하여 ZIP I/O 비용 / Robolectric 무관하게 회귀 안전망을 보장합니다.
 *
 * @see TypenDocumentSerializer.createDefaultJson
 * @see PageElement
 * @see StrokeElement
 * @see ShapeElement
 * @see ImageElement
 */
class PolymorphicPageElementSerializationTest {

 /**
 * 2.7 테스트 writer 의 `document.json` 쓰기와 같은 [Json] — [TypenDocumentSerializer.createDefaultJson] 설정에 overlay
 * 직렬화기를 결선한 [Typen27TestWriter.documentWriteJson](획 · 이미지 원본은 테스트 공용 저장소에서 찾는다).
 */
 private val json: Json = testOverlayWriteJson()

 /**
 * 프로덕션 `document.json` 읽기와 같은 [Json] — 이 클래스가 만드는 이미지 element 의 참조 키마다 media 항목
 * 바이트를 둔 컨테이너로 결선한 [TypenDocumentSerializer.documentReadJson]. 이미지 element 는 바이트 없이
 * 만들 수 없으므로 decode 에는 컨테이너 항목이 필요하다.
 */
 private val readJson: Json = testOverlayReadJson(
 entries = listOf(
 "media/image-image-1.png",
 "media/image-image-rt-1.png",
 "media/image-elem-image.png",
 "media/image-abc-123.png",
 ).associateWith { byteArrayOf(1, 2, 3, 4) }
 )

 // ============================================================
 // 갈래 이름 매핑 검증 — "type" 직접 확인
 // ============================================================

 @Test
 fun `StrokeElement 는 type=stroke 으로 직렬화된다`() {
 val element: PageElement = createStrokeElement(id = "stroke-1")

 val output = json.encodeToString(PageElementSerializer, element)
 val tree = Json.parseToJsonElement(output).jsonObject

 // 갈래 이름 "stroke" 검증
 assertThat(tree.containsKey("type")).isTrue()
 assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("stroke")
 }

 @Test
 fun `ShapeElement 는 type=shape 으로 직렬화된다`() {
 val element: PageElement = createShapeElement(id = "shape-1")

 val output = json.encodeToString(PageElementSerializer, element)
 val tree = Json.parseToJsonElement(output).jsonObject

 // 갈래 이름 "shape" 검증
 assertThat(tree.containsKey("type")).isTrue()
 assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("shape")
 }

 @Test
 fun `ImageElement 는 type=image 으로 직렬화된다`() {
 val element: PageElement = createImageElement(id = "image-1")

 val output = json.encodeToString(PageElementSerializer, element)
 val tree = Json.parseToJsonElement(output).jsonObject

 // 갈래 이름 "image" 검증
 assertThat(tree.containsKey("type")).isTrue()
 assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("image")
 }

 // ============================================================
 // round-trip byte 일치 검증 (Acceptance Criteria #2)
 // ============================================================

 @Test
 fun `StrokeElement 는 라운드트립 후 byte 일치한다`() {
 val original: PageElement = createStrokeElement(id = "stroke-rt-1")

 val firstEncoding = json.encodeToString(PageElementSerializer, original)
 val decoded = readJson.decodeFromString(PageElementSerializer, firstEncoding)
 val secondEncoding = json.encodeToString(PageElementSerializer, decoded)

 assertThat(secondEncoding).isEqualTo(firstEncoding)
 assertThat(decoded).isInstanceOf(StrokeElement::class.java)
 }

 @Test
 fun `ShapeElement 는 라운드트립 후 byte 일치한다`() {
 val original: PageElement = createShapeElement(id = "shape-rt-1")

 val firstEncoding = json.encodeToString(PageElementSerializer, original)
 val decoded = readJson.decodeFromString(PageElementSerializer, firstEncoding)
 val secondEncoding = json.encodeToString(PageElementSerializer, decoded)

 assertThat(secondEncoding).isEqualTo(firstEncoding)
 assertThat(decoded).isInstanceOf(ShapeElement::class.java)
 }

 @Test
 fun `ImageElement 는 라운드트립 후 byte 일치한다`() {
 val original: PageElement = createImageElement(id = "image-rt-1")

 val firstEncoding = json.encodeToString(PageElementSerializer, original)
 val decoded = readJson.decodeFromString(PageElementSerializer, firstEncoding)
 val secondEncoding = json.encodeToString(PageElementSerializer, decoded)

 assertThat(secondEncoding).isEqualTo(firstEncoding)
 assertThat(decoded).isInstanceOf(ImageElement::class.java)
 }

 // ============================================================
 // inline 필드 보존 검증 — 라운드트립 후 모델 동등성
 // ============================================================

 @Test
 fun `StrokeElement 의 모든 inline 필드는 라운드트립 후 보존된다`() {
 val originalPoints = listOf(
 StrokePoint(x = Emu(100L), y = Emu(200L), pressure = 0.5f, timestamp = 1000L),
 StrokePoint(x = Emu(300L), y = Emu(400L), pressure = 0.75f, timestamp = 2000L)
 )
 val original = testStroke(
 id = ElementId("stroke-fields-1"),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(1000)),
 zOrder = 5,
 penType = PenType.PRESSURE_PEN,
 color = 0xFFFF0000.toInt(), // 빨강
 baseWidth = 2.5f,
 points = originalPoints
 )

 val encoded = json.encodeToString(PageElementSerializer, original as PageElement)
 val decoded = readJson.decodeFromString(PageElementSerializer, encoded) as StrokeElement

 // 모든 inline 필드 동등성 검증
 assertThat(decoded.id).isEqualTo(ElementId("stroke-fields-1"))
 assertThat(decoded.bounds).isEqualTo(RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)))
 assertThat(decoded.zOrder).isEqualTo(5)
 assertThat(decoded.penType).isEqualTo(PenType.PRESSURE_PEN)
 assertThat(decoded.color).isEqualTo(0xFFFF0000.toInt())
 assertThat(decoded.baseWidth.value).isEqualTo(2.5f)
 assertThat(decoded.absolutePoints).hasSize(2)
 assertThat(decoded.absolutePoints[0].x).isEqualTo(Emu(100))
 assertThat(decoded.absolutePoints[1].pressure).isEqualTo(0.75f)
 }

 @Test
 fun `ShapeElement 의 모든 inline 필드는 라운드트립 후 보존된다`() {
 val original = ShapeElement(
 id = ElementId("shape-fields-1"),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(1000)),
 zOrder = 3,
 shapeType = ShapeType.RECTANGLE,
 geometry = ShapeGeometry(
 vertices = listOf(
 PointEMU(Emu(0), Emu(0)),
 PointEMU(Emu(1000), Emu(0)),
 PointEMU(Emu(1000), Emu(1000)),
 PointEMU(Emu(0), Emu(1000))
 )
 ),
 style = ShapeStyle.DEFAULT,
 transform = ElementTransform.IDENTITY
 )

 val encoded = json.encodeToString(PageElementSerializer, original as PageElement)
 val decoded = readJson.decodeFromString(PageElementSerializer, encoded) as ShapeElement

 assertThat(decoded.id).isEqualTo(ElementId("shape-fields-1"))
 assertThat(decoded.bounds).isEqualTo(RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)))
 assertThat(decoded.zOrder).isEqualTo(3)
 assertThat(decoded.shapeType).isEqualTo(ShapeType.RECTANGLE)
 assertThat(decoded.geometry.vertices).hasSize(4)
 assertThat(decoded.style).isEqualTo(ShapeStyle.DEFAULT)
 assertThat(decoded.transform).isEqualTo(ElementTransform.IDENTITY)
 }

 @Test
 fun `ImageElement 의 모든 inline 필드는 라운드트립 후 보존된다`() {
 val original = testImage(
 id = ElementId("image-fields-1"),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(5000), bottom = Emu(5000)),
 zOrder = 2,
 media = testMedia("media/image-abc-123.png"),
 mimeType = "image/png",
 transform = ElementTransform(
 offsetX = Emu(100L),
 offsetY = Emu(200L),
 rotation = 45f,
 scaleX = 1.5f,
 scaleY = 1.5f
 )
 )

 val encoded = json.encodeToString(PageElementSerializer, original as PageElement)
 val decoded = readJson.decodeFromString(PageElementSerializer, encoded) as ImageElement

 assertThat(decoded.id).isEqualTo(ElementId("image-fields-1"))
 assertThat(decoded.bounds).isEqualTo(RectEMU(Emu(0), Emu(0), Emu(5000), Emu(5000)))
 assertThat(decoded.zOrder).isEqualTo(2)
 assertThat(decoded.body.raw).isEqualTo("media/image-abc-123.png")
 assertThat(decoded.mimeType).isEqualTo("image/png")
 assertThat(decoded.transform.offsetX.value).isEqualTo(100L)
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
 kotlinx.serialization.builtins.ListSerializer(PageElementSerializer),
 originalList
 )
 val decoded = readJson.decodeFromString(
 kotlinx.serialization.builtins.ListSerializer(PageElementSerializer),
 firstEncoding
 )
 val secondEncoding = json.encodeToString(
 kotlinx.serialization.builtins.ListSerializer(PageElementSerializer),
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

 private fun createStrokeElement(id: String): StrokeElement = testStroke(
 id = ElementId(id),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(1000)),
 zOrder = 0,
 penType = PenType.PEN,
 color = 0xFF000000.toInt(),
 baseWidth = 1.0f,
 points = listOf(
 StrokePoint(x = Emu(0L), y = Emu(0L), pressure = 0.5f, timestamp = 0L),
 StrokePoint(x = Emu(1000L), y = Emu(1000L), pressure = 0.5f, timestamp = 100L)
 )
 )

 private fun createShapeElement(id: String): ShapeElement = ShapeElement(
 id = ElementId(id),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(500), bottom = Emu(500)),
 zOrder = 1,
 shapeType = ShapeType.LINE,
 geometry = ShapeGeometry(
 vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(500), Emu(500)))
 ),
 style = ShapeStyle.DEFAULT,
 transform = ElementTransform.IDENTITY
 )

 private fun createImageElement(id: String): ImageElement = testImage(
 id = ElementId(id),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(2000), bottom = Emu(2000)),
 zOrder = 2,
 media = testMedia("media/image-${id}.png"),
 mimeType = "image/png",
 transform = ElementTransform.IDENTITY
 )
}
