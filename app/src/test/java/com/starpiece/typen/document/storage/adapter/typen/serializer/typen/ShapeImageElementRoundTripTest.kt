package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.LineDash
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.model.domain.testing.mediaBytes

/**
 * [ShapeElement] (PageElement sealed 자식 2/3) + [ImageElement] (PageElement sealed 자식 3/3)
 * 의 도메인 모델 round-trip 단위 테스트
 *
 * # 본 테스트의 위치
 *
 * 도메인 모델 후, [ShapeElement] / [ImageElement] 의 다음 정합이 wire format
 * 수준에서 보장됨을 봉인합니다:
 *
 * - **5 ShapeType round-trip**: LINE / RECTANGLE / ELLIPSE / POLYGON / ARROW 직렬화 +
 * 역직렬화 후 [ShapeType] / [ShapeGeometry] / [ShapeStyle] / [ElementTransform] 보존.
 * - **ImageElement 필드 보존**: 원본 키(`body.raw` — wire `referenceKey`) / mimeType / bounds / zOrder /
 * transform / style 보존.
 * - **ImageElement style 양방향 Loose 호환 + wire 형상**: style 키 부재 (v2.5 이하 형)
 * JSON → [ImageStyle.DEFAULT] 적용 (backward), style 안 미지 키 흡수 (forward,
 * `ignoreUnknownKeys`), 신규 저장 wire 에 style 키 항상 존재 + border/crop null 명시
 * (`encodeDefaults` + `explicitNulls` 기본값).
 * - **PageElement 갈래 이름**: overlay 직렬화기가 쓰는 `"type": "shape"` / `"type": "image"` 직접 wire 검증.
 * - **Page.overlays 안 ShapeElement / ImageElement 공존**: zOrder 순서 보존.
 * - **legacy .typen forward compat (Loose)**: legacy 알려지지 않은 fields 가 ignored.
 *
 * # 비중복 영역 (다른 테스트 책임)
 *
 * - sealed [PageElement] discriminator 자체 → [PolymorphicPageElementSerializationTest].
 * - end-to-end ZIP 외피 round-trip → [TypenV2RoundtripTest].
 * - DocumentValidator 자동 호출 → [DocumentValidatorAutoInvocationTest].
 * - [com.starpiece.typen.document.model.StrokeElement] round-trip →
 * [StrokeElementRoundTripTest] (산출물).
 *
 * 본 테스트는 도메인 모델 회귀 안전망 (R2: shape / image 직렬화 정합 손상) 을
 * 봉인하기 위한 *focused* 테스트입니다.
 *
 * @see ShapeElement
 * @see ImageElement
 * @see TypenDocumentSerializer
 */
class ShapeImageElementRoundTripTest : BaseTest() {

 private val serializer = testTypenSerializer()
 /** 2.7 테스트 writer 의 `document.json` 쓰기와 같은 [Json] ([Typen27TestWriter.documentWriteJson]). */
 private val json: Json = testOverlayWriteJson()

 /**
 * 프로덕션 `document.json` 읽기와 같은 [Json] — JSON 문자열만으로 이미지 element 를 decode 하는 leg 의 참조
 * 키마다 media 항목 바이트를 둔 컨테이너로 결선한다([TypenDocumentSerializer.documentReadJson]). 이미지
 * element 는 바이트 없이 만들 수 없으므로 decode 에는 컨테이너 항목이 필요하다.
 */
 private val readJson: Json = testOverlayReadJson(
 entries = listOf(
 "media/img-test.png",
 "media/img-malformed-crop.png",
 "media/img-backward.png",
 "media/img-forward.png",
 "media/img-v30-crop.png",
 ).associateWith { byteArrayOf(1, 2, 3, 4) }
 )

 // ============================================================
 // ShapeElement — 5 ShapeType round-trip (LINE / RECTANGLE / ELLIPSE / POLYGON / ARROW)
 // ============================================================

 @Test
 fun `LINE ShapeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val original = makeRectShapeElement(
 shapeType = ShapeType.LINE,
 startEMU = PointEMU(Emu(1000), Emu(2000)),
 endEMU = PointEMU(Emu(3000), Emu(4000))
 )
 val restored = roundTripShape(original)

 assertShapeElementEqual(restored, original)
 }

 @Test
 fun `RECTANGLE ShapeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val original = makeRectShapeElement(
 shapeType = ShapeType.RECTANGLE,
 startEMU = PointEMU(Emu(0), Emu(0)),
 endEMU = PointEMU(Emu(5000), Emu(3000))
 )
 val restored = roundTripShape(original)

 assertShapeElementEqual(restored, original)
 }

 @Test
 fun `ELLIPSE ShapeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val original = makeRectShapeElement(
 shapeType = ShapeType.ELLIPSE,
 startEMU = PointEMU(Emu(500), Emu(500)),
 endEMU = PointEMU(Emu(2500), Emu(2500))
 )
 val restored = roundTripShape(original)

 assertShapeElementEqual(restored, original)
 }

 @Test
 fun `POLYGON ShapeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val polygonGeometry = ShapeGeometry(
 vertices = listOf(
 PointEMU(Emu(0), Emu(0)),
 PointEMU(Emu(2000), Emu(0)),
 PointEMU(Emu(2000), Emu(2000)),
 PointEMU(Emu(1000), Emu(3000)),
 PointEMU(Emu(0), Emu(2000))
 )
 )
 val bounds = polygonGeometry.calculateBounds()
 val original = ShapeElement(
 id = ElementId.generate(),
 bounds = bounds,
 zOrder = 0, // 정규형(StackingTier.GRAPHICS) — round-trip 이 항등(L-S3-1 성질)
 shapeType = ShapeType.POLYGON,
 geometry = polygonGeometry,
 style = ShapeStyle.DEFAULT,
 transform = ElementTransform.IDENTITY
 )
 val restored = roundTripShape(original)

 assertShapeElementEqual(restored, original)
 assertThat(restored.geometry.vertices).hasSize(5)
 }

 @Test
 fun `ARROW ShapeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val original = makeRectShapeElement(
 shapeType = ShapeType.ARROW,
 startEMU = PointEMU(Emu(100), Emu(200)),
 endEMU = PointEMU(Emu(900), Emu(800))
 )
 val restored = roundTripShape(original)

 assertShapeElementEqual(restored, original)
 }

 // ============================================================
 // ShapeElement — style + transform 보존
 // ============================================================

 @Test
 fun `ShapeElement 의 style 과 transform 이 round-trip 후 보존된다`() {
 val customStyle = ShapeStyle.DEFAULT
 .withLineColor(0xFFFF0000.toInt())
 .withLineWidth(Pt(5.5f))
 .withFillColor(0x80FFFF00.toInt())
 val customTransform = ElementTransform(
 offsetX = Emu(100L),
 offsetY = Emu(200L),
 scaleX = 1.5f,
 scaleY = 1.5f,
 rotation = 45.0f
 )
 val geometry = ShapeType.RECTANGLE.createGeometry(
 start = PointEMU(Emu(0), Emu(0)),
 end = PointEMU(Emu(2000), Emu(1000))
 )
 val original = ShapeElement(
 id = ElementId.generate(),
 bounds = geometry.calculateBounds(),
 zOrder = 10,
 shapeType = ShapeType.RECTANGLE,
 geometry = geometry,
 style = customStyle,
 transform = customTransform
 )

 val restored = roundTripShape(original)

 assertThat(restored.style.lineStyle.color).isEqualTo(customStyle.lineStyle.color)
 assertThat(restored.style.lineStyle.width).isEqualTo(customStyle.lineStyle.width)
 assertThat(restored.style.fillStyle.color).isEqualTo(customStyle.fillStyle.color)
 assertThat(restored.transform.offsetX).isEqualTo(customTransform.offsetX)
 assertThat(restored.transform.offsetY).isEqualTo(customTransform.offsetY)
 assertThat(restored.transform.scaleX).isEqualTo(customTransform.scaleX)
 assertThat(restored.transform.scaleY).isEqualTo(customTransform.scaleY)
 assertThat(restored.transform.rotation).isEqualTo(customTransform.rotation)
 }

 // ============================================================
 // ShapeElement — wire format discriminator
 // ============================================================

 @Test
 fun `ShapeElement 의 PageElement polymorphic discriminator 는 shape 으로 영속화된다`() {
 val element: PageElement = makeRectShapeElement(
 shapeType = ShapeType.RECTANGLE,
 startEMU = PointEMU(Emu(0), Emu(0)),
 endEMU = PointEMU(Emu(1000), Emu(1000))
 )
 val output = json.encodeToString(PageElementSerializer, element)
 val tree = Json.parseToJsonElement(output).jsonObject

 assertThat(tree.containsKey("type")).isTrue()
 assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("shape")
 }

 // ============================================================
 // ImageElement — 4 필드 보존 (원본 키 raw = wire referenceKey / mimeType / bounds / transform)
 // ============================================================

 @Test
 fun `ImageElement 의 ZIP round-trip 후 referenceKey 와 mimeType 이 보존된다`() {
 val original = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(5000), bottom = Emu(4000)),
 zOrder = 0, // 정규형(StackingTier.GRAPHICS) — round-trip 이 항등(L-S3-1 성질)
 media = testMedia("media/img-test-uuid-001.png"),
 mimeType = "image/png"
 )

 val restored = roundTripImage(original)

 assertImageElementEqual(restored, original)
 assertThat(restored.body.raw).isEqualTo("media/img-test-uuid-001.png")
 assertThat(restored.mimeType).isEqualTo("image/png")
 }

 @Test
 fun `ImageElement 의 transform 이 round-trip 후 보존된다`() {
 val customTransform = ElementTransform(
 offsetX = Emu(500L),
 offsetY = Emu(-300L),
 scaleX = 2.0f,
 scaleY = 0.5f,
 rotation = 90.0f
 )
 val original = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(100), top = Emu(200), right = Emu(1100), bottom = Emu(800)),
 zOrder = 7,
 media = testMedia("media/img-rotated.jpg"),
 mimeType = "image/jpeg",
 transform = customTransform
 )

 val restored = roundTripImage(original)

 assertThat(restored.transform.offsetX).isEqualTo(customTransform.offsetX)
 assertThat(restored.transform.offsetY).isEqualTo(customTransform.offsetY)
 assertThat(restored.transform.scaleX).isEqualTo(customTransform.scaleX)
 assertThat(restored.transform.scaleY).isEqualTo(customTransform.scaleY)
 assertThat(restored.transform.rotation).isEqualTo(customTransform.rotation)
 }

 @Test
 fun `ImageElement 의 PageElement polymorphic discriminator 는 image 로 영속화된다`() {
 val element: PageElement = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(1000)),
 zOrder = 0,
 media = testMedia("media/img-discriminator.webp"),
 mimeType = "image/webp"
 )
 val output = json.encodeToString(PageElementSerializer, element)
 val tree = Json.parseToJsonElement(output).jsonObject

 assertThat(tree.containsKey("type")).isTrue()
 assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("image")
 }

 // ============================================================
 // Page.overlays 안 ShapeElement + ImageElement 공존 — zOrder 순서 보존
 // ============================================================

 @Test
 fun `Page overlays 안 ShapeElement 와 ImageElement 가 zOrder 순서로 보존된다`() {
 val shape0 = makeRectShapeElement(
 shapeType = ShapeType.RECTANGLE,
 startEMU = PointEMU(Emu(0), Emu(0)),
 endEMU = PointEMU(Emu(1000), Emu(1000)),
 zOrderOverride = 0
 )
 val image1 = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(100), top = Emu(100), right = Emu(600), bottom = Emu(500)),
 zOrder = 1,
 media = testMedia("media/img-mid.png", byteArrayOf(0x4D, 0x49, 0x44)),
 mimeType = "image/png"
 )
 val shape2 = makeRectShapeElement(
 shapeType = ShapeType.ELLIPSE,
 startEMU = PointEMU(Emu(500), Emu(500)),
 endEMU = PointEMU(Emu(1500), Emu(1500)),
 zOrderOverride = 2
 )
 val image3 = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(1000), top = Emu(1000), right = Emu(2000), bottom = Emu(1800)),
 zOrder = 3,
 media = testMedia("media/img-top.jpg", byteArrayOf(0x54, 0x4F, 0x50, 0x21)),
 mimeType = "image/jpeg"
 )

 val document = wrapInDocument(listOf(shape0, image1, shape2, image3))

 // 이미지 원본 바이트(본문 저장소)가 media 항목으로 쓰이고, 읽을 때 같은 바이트가 새 저장소에 원본 키로 고정된다.
 val baos = ByteArrayOutputStream()
 serializer.serialize(document, baos)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(baos.toByteArray()))

 val restoredPage = restored.pages.first() as PermanentPage
 assertThat(restoredPage.overlays).hasSize(4)

 assertThat(restoredPage.overlays[0]).isInstanceOf(ShapeElement::class.java)
 assertThat(restoredPage.overlays[1]).isInstanceOf(ImageElement::class.java)
 assertThat(restoredPage.overlays[2]).isInstanceOf(ShapeElement::class.java)
 assertThat(restoredPage.overlays[3]).isInstanceOf(ImageElement::class.java)

 assertThat(restoredPage.overlays.map { it.zOrder }).containsExactly(0, 0, 0, 0).inOrder()
 assertThat((restoredPage.overlays[1] as ImageElement).mediaBytes.contentEquals(MediaBytes(byteArrayOf(0x4D, 0x49, 0x44)))).isTrue()
 assertThat((restoredPage.overlays[3] as ImageElement).mediaBytes.contentEquals(MediaBytes(byteArrayOf(0x54, 0x4F, 0x50, 0x21)))).isTrue()
 }

 // ============================================================
 // forward compat — legacy unknown 필드는 ignored (Loose, ignoreUnknownKeys)
 // ============================================================

 @Test
 fun `ShapeElement JSON 에 unknown 필드가 추가되어도 deserialize 에 실패하지 않는다`() {
 val jsonWithUnknownField = """
 {
 "type": "shape",
 "id": "${ElementId.generate().raw}",
 "bounds": {"left": 0, "top": 0, "right": 1000, "bottom": 1000},
 "zOrder": 0,
 "shapeType": "RECTANGLE",
 "geometry": {
 "vertices": [
 {"x": 0, "y": 0},
 {"x": 1000, "y": 1000}
 ],
 "controlPoints": []
 },
 "style": {
 "lineStyle": {
 "color": -16777216,
 "width": 2.0,
 "dashPattern": "SOLID",
 "capStyle": "ROUND",
 "joinStyle": "ROUND"
 },
 "fillStyle": {"type": "NONE", "color": -1, "alpha": 255}
 },
 "transform": {
 "offsetX": 0, "offsetY": 0,
 "scaleX": 1.0, "scaleY": 1.0,
 "rotation": 0.0
 },
 "v1LegacyParentParagraph": "ignored-by-v2-reader",
 "v1LegacyId": "ignored-by-v2-reader",
 "futureFieldV3": 42
 }
 """.trimIndent()

 val restored: PageElement = readJson.decodeFromString(PageElementSerializer, jsonWithUnknownField)
 assertThat(restored).isInstanceOf(ShapeElement::class.java)

 val shape = restored as ShapeElement
 assertThat(shape.shapeType).isEqualTo(ShapeType.RECTANGLE)
 }

 @Test
 fun `ImageElement JSON 에 legacy 필드가 포함되어도 deserialize 에 실패하지 않는다`() {
 val jsonWithV1Fields = """
 {
 "type": "image",
 "id": "${ElementId.generate().raw}",
 "bounds": {"left": 0, "top": 0, "right": 1000, "bottom": 800},
 "zOrder": 0,
 "referenceKey": "media/img-test.png",
 "mimeType": "image/png",
 "transform": {
 "offsetX": 0, "offsetY": 0,
 "scaleX": 1.0, "scaleY": 1.0,
 "rotation": 0.0
 },
 "imageData": "base64-encoded-data-v1-only-ignored",
 "originalWidth": 800,
 "originalHeight": 600
 }
 """.trimIndent()

 val restored: PageElement = readJson.decodeFromString(PageElementSerializer, jsonWithV1Fields)
 assertThat(restored).isInstanceOf(ImageElement::class.java)

 val image = restored as ImageElement
 assertThat(image.body.raw).isEqualTo("media/img-test.png")
 assertThat(image.mimeType).isEqualTo("image/png")
 }

 // ============================================================
 // ImageElement style — round-trip 보존 (border 설정 / 미설정, crop null / non-null)
 // ============================================================

 @Test
 fun `ImageElement 의 기본 style (border null + crop null) 이 ZIP round-trip 후 보존된다`() {
 val original = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(3000), bottom = Emu(2000)),
 zOrder = 0, // 정규형(StackingTier.GRAPHICS) — round-trip 이 항등(L-S3-1 성질)
 media = testMedia("media/img-default-style.png"),
 mimeType = "image/png"
 )

 val restored = roundTripImage(original)

 assertImageElementEqual(restored, original)
 assertThat(restored.style).isEqualTo(ImageStyle.DEFAULT)
 }

 @Test
 fun `ImageElement 의 border 설정 style 이 ZIP round-trip 후 보존된다`() {
 val borderStyle = ImageStyle(
 border = LineStyle(
 color = 0xFF2196F3.toInt(),
 width = Pt(3.0f),
 dashPattern = LineDash.DASH
 ),
 crop = null
 )
 val original = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(500), top = Emu(500), right = Emu(4500), bottom = Emu(3500)),
 zOrder = 0, // 정규형(StackingTier.GRAPHICS) — round-trip 이 항등(L-S3-1 성질)
 media = testMedia("media/img-bordered.png"),
 mimeType = "image/png",
 style = borderStyle
 )

 val restored = roundTripImage(original)

 assertImageElementEqual(restored, original)
 assertThat(restored.style.border).isEqualTo(borderStyle.border)
 assertThat(restored.style.crop).isNull()
 }

 @Test
 fun `ImageElement 의 crop non-null style 이 ZIP round-trip 후 보존된다`() {
 //
 // crop 편집(application 생산자)이 유통하는 non-null crop 이 ImageCrop 4 필드
 // (left / top / right / bottom Float) 로 wire 를 왕복해도 값이 보존됨을 봉인한다.
 val cropStyle = ImageStyle(
 border = LineStyle(width = Pt(1.5f)),
 crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.9f, bottom = 0.8f)
 )
 val original = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(2000), bottom = Emu(1500)),
 zOrder = 0,
 media = testMedia("media/img-cropped.webp"),
 mimeType = "image/webp",
 style = cropStyle
 )

 val restored = roundTripImage(original)

 assertImageElementEqual(restored, original)
 assertThat(restored.style.crop).isEqualTo(ImageCrop(0.1f, 0.2f, 0.9f, 0.8f))
 }

 @Test
 fun `ImageCrop 평행사변형 오프셋이 ZIP round-trip 후 보존된다`() {
 // 4.0 — crop rect 를 source 분율 공간의 평행사변형(TL · TR · BL)으로 담는다. 두 오프셋이 wire 를 왕복해도 값이 보존된다.
 // TL (0.3, 0.1) · TR (0.9, 0.2) · BL (0.25, 0.7) · BR (0.85, 0.8) — 모두 [0,1]² 안.
 val crop = ImageCrop(
 left = 0.3f, top = 0.1f, right = 0.9f, bottom = 0.7f,
 topRightDy = 0.1f, bottomLeftDx = -0.05f
 )
 val original = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(2000), bottom = Emu(1500)),
 zOrder = 0,
 media = testMedia("media/img-tilted.webp"),
 mimeType = "image/webp",
 style = ImageStyle(crop = crop)
 )

 val restored = roundTripImage(original)

 assertImageElementEqual(restored, original)
 assertThat(restored.style.crop).isEqualTo(
 ImageCrop(0.3f, 0.1f, 0.9f, 0.7f, topRightDy = 0.1f, bottomLeftDx = -0.05f)
 )
 }

 @Test
 fun `오프셋 키 없는 3_0 형 crop JSON 은 오프셋 0 으로 디코딩된다`() {
 // 3.0 문서의 crop 은 네 값만 담는다 — 오프셋 키 부재는 기본값 0(source 축에 나란한 사각형, 3.0 의미 그대로)으로 읽힌다.
 val v30CropJson = """
 {
 "type": "image",
 "id": "${ElementId.generate().raw}",
 "bounds": {"left": 0, "top": 0, "right": 1000, "bottom": 800},
 "zOrder": 0,
 "referenceKey": "media/img-v30-crop.png",
 "mimeType": "image/png",
 "transform": {
 "offsetX": 0, "offsetY": 0,
 "scaleX": 1.0, "scaleY": 1.0,
 "rotation": 0.0
 },
 "style": {
 "border": null,
 "crop": {"left": 0.1, "top": 0.2, "right": 0.9, "bottom": 0.8}
 }
 }
 """.trimIndent()

 val image = readJson.decodeFromString(PageElementSerializer, v30CropJson) as ImageElement

 assertThat(image.style.crop).isEqualTo(
 ImageCrop(left = 0.1f, top = 0.2f, right = 0.9f, bottom = 0.8f, topRightDy = 0f, bottomLeftDx = 0f)
 )
 }

 @Test
 fun `신규 저장 crop wire 에 오프셋 두 키가 0 이어도 명시 출력된다`() {
 val element: PageElement = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(1000)),
 zOrder = 0,
 media = testMedia("media/img-wire-crop.png"),
 mimeType = "image/png",
 style = ImageStyle(crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.9f, bottom = 0.8f))
 )

 val crop = Json.parseToJsonElement(json.encodeToString(PageElementSerializer, element))
 .jsonObject["style"]!!.jsonObject["crop"]!!.jsonObject

 assertThat(crop.keys).containsExactly("left", "top", "right", "bottom", "topRightDy", "bottomLeftDx")
 assertThat(crop["topRightDy"]!!.jsonPrimitive.content).isEqualTo("0.0")
 assertThat(crop["bottomLeftDx"]!!.jsonPrimitive.content).isEqualTo("0.0")
 }

 @Test
 fun `scale≠1 + rotation + crop non-null + baked offset ImageElement 가 ZIP round-trip 후 전 필드 보존된다`() {
 // crop rect 중심(bounds.center) pivot 규약에서 crop 편집은 crop rect 중심 이동분을
 // transform.offset 에 baking 한다. 따라서 committed 이미지의 offset 은 baked 값으로 직렬화되며,
 // scale≠1(legacy) · rotation · crop 이 한 element 에 삼중 결합한다. 이 결합 전체가 wire 를 왕복해도
 // transform 4 성분(offsetX/offsetY/scale/rotation)과 style.crop 이 손실 없이 보존되어야, pivot 규약
 // 전환 이후에도 저장 파일 round-trip 이 위치·크기·회전·crop 을 그대로 복원한다(backward-compat).
 val bakedTransform = ElementTransform(
 offsetX = Emu(12_345L),   // crop rect 중심 이동 δ 가 baking 된 병진(비-0).
 offsetY = Emu(-6_789L),
 scaleX = 1.3f,       // legacy scale≠1 — 잔존 필드로 계속 유효.
 scaleY = 0.7f,
 rotation = 30.0f
 )
 val original = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(91_440), top = Emu(91_440), right = Emu(548_640), bottom = Emu(365_760)),
 zOrder = 0,
 media = testMedia("media/img-scaled-cropped.webp"),
 mimeType = "image/webp",
 transform = bakedTransform,
 style = ImageStyle(
 border = null,
 crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.5f, bottom = 0.6f)
 )
 )

 val restored = roundTripImage(original)

 assertImageElementEqual(restored, original)
 // 명시 확인 — baked offset · legacy scale · rotation · crop 전 성분 보존.
 assertThat(restored.transform.offsetX.value).isEqualTo(12_345L)
 assertThat(restored.transform.offsetY.value).isEqualTo(-6_789L)
 assertThat(restored.transform.scaleX).isEqualTo(1.3f)
 assertThat(restored.transform.scaleY).isEqualTo(0.7f)
 assertThat(restored.transform.rotation).isEqualTo(30.0f)
 assertThat(restored.style.crop).isEqualTo(ImageCrop(0.1f, 0.2f, 0.5f, 0.6f))
 }

 @Test
 fun `malformed crop JSON 을 decode 해도 throw 없이 값을 그대로 흡수한다`() {
 // R7 — ImageCrop init 은 non-throwing 계약. 구버전/외부 .typen 이 의미 계약
 // (0 <= left < right <= 1, 0 <= top < bottom <= 1) 을 위반한 crop 을 담아도
 // 역직렬화가 실패하지 않고 값을 그대로 흡수해야 Loose forward 호환이 보존된다.
 // clamp / 정규화 / fold 는 생산자(application, 편집 커밋) 전용이며 decode-side
 // 는 무검증임을 고정한다. 향후 ImageCrop init 에 require() 가 유입되면 이 테스트가
 // RED 로 backward-compat 파손을 포착한다.
 val malformedCropJson = """
 {
 "type": "image",
 "id": "${ElementId.generate().raw}",
 "bounds": {"left": 0, "top": 0, "right": 1000, "bottom": 800},
 "zOrder": 0,
 "referenceKey": "media/img-malformed-crop.png",
 "mimeType": "image/png",
 "transform": {
 "offsetX": 0, "offsetY": 0,
 "scaleX": 1.0, "scaleY": 1.0,
 "rotation": 0.0
 },
 "style": {
 "border": null,
 "crop": {"left": 0.9, "top": -0.5, "right": 0.1, "bottom": 1.5}
 }
 }
 """.trimIndent()

 val restored: PageElement =
 readJson.decodeFromString(PageElementSerializer, malformedCropJson)
 assertThat(restored).isInstanceOf(ImageElement::class.java)

 // 계약 위반 값 (left > right, top / bottom 이 [0, 1] 밖) 이 throw 없이 그대로 흡수된다.
 val image = restored as ImageElement
 assertThat(image.style.crop)
 .isEqualTo(ImageCrop(left = 0.9f, top = -0.5f, right = 0.1f, bottom = 1.5f))
 }

 // ============================================================
 // ImageElement style — 양방향 Loose 호환 (backward / forward)
 // ============================================================

 @Test
 fun `style 키 없는 v2_5 이하 형 ImageElement JSON 은 ImageStyle_DEFAULT 로 디코딩된다`() {
 // backward — 현행 reader ← v2.5 이하 파일 (v2.6 세대에 도입된 backward 계약). style 키 부재 시 필드 기본값
 // ImageStyle.DEFAULT 가 적용된다 (유일한 load-bearing 장치 = 필드 기본값 선언).
 val v25StyleAbsentJson = """
 {
 "type": "image",
 "id": "${ElementId.generate().raw}",
 "bounds": {"left": 0, "top": 0, "right": 1000, "bottom": 800},
 "zOrder": 0,
 "referenceKey": "media/img-backward.png",
 "mimeType": "image/png",
 "transform": {
 "offsetX": 0, "offsetY": 0,
 "scaleX": 1.0, "scaleY": 1.0,
 "rotation": 0.0
 }
 }
 """.trimIndent()

 val restored: PageElement = readJson.decodeFromString(PageElementSerializer, v25StyleAbsentJson)
 assertThat(restored).isInstanceOf(ImageElement::class.java)

 val image = restored as ImageElement
 assertThat(image.style).isEqualTo(ImageStyle.DEFAULT)
 }

 @Test
 fun `ImageElement style 안에 unknown 필드가 추가되어도 deserialize 에 실패하지 않는다`() {
 // forward — 미지 키 흡수 메커니즘 검증 (ignoreUnknownKeys). 단일 코드베이스에서
 // 구버전 reader 자체는 모사 불가하므로 "미지 키 흡수" 검증으로 한정한다.
 val jsonWithUnknownStyleFields = """
 {
 "type": "image",
 "id": "${ElementId.generate().raw}",
 "bounds": {"left": 0, "top": 0, "right": 1000, "bottom": 800},
 "zOrder": 0,
 "referenceKey": "media/img-forward.png",
 "mimeType": "image/png",
 "transform": {
 "offsetX": 0, "offsetY": 0,
 "scaleX": 1.0, "scaleY": 1.0,
 "rotation": 0.0
 },
 "style": {
 "border": null,
 "crop": null,
 "alphaFutureV3": 128,
 "futureNested": {"x": 1, "y": 2}
 }
 }
 """.trimIndent()

 val restored: PageElement =
 readJson.decodeFromString(PageElementSerializer, jsonWithUnknownStyleFields)
 assertThat(restored).isInstanceOf(ImageElement::class.java)

 val image = restored as ImageElement
 assertThat(image.style).isEqualTo(ImageStyle.DEFAULT)
 }

 // ============================================================
 // ImageElement style — 신규 저장 wire 형상 (encodeDefaults + explicitNulls)
 // ============================================================

 @Test
 fun `신규 저장 ImageElement wire 에 style 키가 항상 존재하고 border 와 crop 의 null 이 명시 출력된다`() {
 val element: PageElement = testImage(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(1000)),
 zOrder = 0,
 media = testMedia("media/img-wire-shape.png"),
 mimeType = "image/png"
 )

 val output = json.encodeToString(PageElementSerializer, element)
 val tree = Json.parseToJsonElement(output).jsonObject

 // style 키 항상 존재 (encodeDefaults = true)
 assertThat(output).contains("\"style\"")
 assertThat(tree.containsKey("style")).isTrue()

 // border / crop 의 null 명시 출력 (explicitNulls 기본값 true)
 val style = tree["style"]!!.jsonObject
 assertThat(style.containsKey("border")).isTrue()
 assertThat(style["border"]).isEqualTo(JsonNull)
 assertThat(style.containsKey("crop")).isTrue()
 assertThat(style["crop"]).isEqualTo(JsonNull)
 }

 // ============================================================
 // private helpers
 // ============================================================

 private fun makeRectShapeElement(
 shapeType: ShapeType,
 startEMU: PointEMU,
 endEMU: PointEMU,
 zOrderOverride: Int = 0
 ): ShapeElement {
 val geometry = shapeType.createGeometry(startEMU, endEMU)
 val rawBounds = geometry.calculateBounds()
 // I-PE1 invariant 보장 (단일 점 / 동일 좌표 보호). epsilon SSoT: RectEMU.EPSILON.
 val bounds = RectEMU(
 left = rawBounds.left,
 top = rawBounds.top,
 right = if (rawBounds.right > rawBounds.left) rawBounds.right else rawBounds.left + RectEMU.EPSILON,
 bottom = if (rawBounds.bottom > rawBounds.top) rawBounds.bottom else rawBounds.top + RectEMU.EPSILON
 )
 return ShapeElement(
 id = ElementId.generate(),
 bounds = bounds,
 zOrder = zOrderOverride,
 shapeType = shapeType,
 geometry = geometry,
 style = ShapeStyle.DEFAULT,
 transform = ElementTransform.IDENTITY
 )
 }

 private fun roundTripShape(original: ShapeElement): ShapeElement {
 val document = wrapInDocument(listOf(original))

 val baos = ByteArrayOutputStream()
 serializer.serialize(document, baos)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(baos.toByteArray()))

 val restoredPage = restored.pages.first() as PermanentPage
 return restoredPage.overlays.first() as ShapeElement
 }

 private fun roundTripImage(original: ImageElement): ImageElement {
 // original 의 원본(테스트 공용 저장소)이 media 항목으로 쓰이고, 읽을 때 그 읽기의 본문 저장소에 원본으로 고정된다.
 val document = wrapInDocument(listOf(original))

 val baos = ByteArrayOutputStream()
 serializer.serialize(document, baos)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(baos.toByteArray()))

 val restoredPage = restored.pages.first() as PermanentPage
 return restoredPage.overlays.first() as ImageElement
 }

 private fun wrapInDocument(overlays: List<PageElement>): Document {
 val initialRun = Run(
 id = RunId.generate(),
 text = "",
 format = TextFormat()
 )
 val initialParagraph = Paragraph(
 id = ParagraphId.generate(),
 format = ParagraphFormat(),
 runs = listOf(initialRun)
 )
 val initialFlow = TextFlow(paragraphs = listOf(initialParagraph))
 val firstPage = PermanentPage(
 id = PageId.generate(),
 pageSettings = PageSettings.DEFAULT,
 overlays = overlays,
 flow = initialFlow,
 ephemeralPageIds = emptyList()
 )
 return Document(
 id = DocumentId.generate(),
 pages = listOf(firstPage),
 metadata = null
 )
 }

 private fun assertShapeElementEqual(
 actual: ShapeElement,
 expected: ShapeElement
 ) {
 assertThat(actual.id.raw).isEqualTo(expected.id.raw)
 assertThat(actual.bounds).isEqualTo(expected.bounds)
 assertThat(actual.zOrder).isEqualTo(expected.zOrder)
 assertThat(actual.shapeType).isEqualTo(expected.shapeType)
 assertThat(actual.geometry.vertices.size).isEqualTo(expected.geometry.vertices.size)
 for (i in expected.geometry.vertices.indices) {
 val e = expected.geometry.vertices[i]
 val a = actual.geometry.vertices[i]
 assertThat(a.x).isEqualTo(e.x)
 assertThat(a.y).isEqualTo(e.y)
 }
 }

 private fun assertImageElementEqual(
 actual: ImageElement,
 expected: ImageElement
 ) {
 assertThat(actual.id.raw).isEqualTo(expected.id.raw)
 assertThat(actual.bounds).isEqualTo(expected.bounds)
 assertThat(actual.zOrder).isEqualTo(expected.zOrder)
 assertThat(actual.body.raw).isEqualTo(expected.body.raw)
 assertThat(actual.mediaBytes.contentEquals(expected.mediaBytes)).isTrue()
 assertThat(actual.mimeType).isEqualTo(expected.mimeType)
 assertThat(actual.transform).isEqualTo(expected.transform)
 assertThat(actual.style).isEqualTo(expected.style)
 }
}
