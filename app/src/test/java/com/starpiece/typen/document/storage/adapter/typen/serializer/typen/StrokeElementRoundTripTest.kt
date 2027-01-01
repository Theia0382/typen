package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.RectEMU
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.model.domain.testing.absolutePoints

/**
 * [StrokeElement] (PageElement sealed 자식 1/3) 도메인 모델 round-trip 단위 테스트
 *
 *
 * # 본 테스트의 위치
 *
 * 도메인 모델 후, [StrokeElement] 의 다음 정합이 wire format 수준에서 보장됨을
 * 봉인합니다:
 *
 * - **4 brush 종류 round-trip**: PEN / PRESSURE_PEN / HIGHLIGHTER / ERASER 직렬화 + 역직렬화
 * 후 [PenType] / color / baseWidth 보존.
 * - **StrokePoint 필드 보존**: x / y / pressure / timestamp 보존.
 * - **PageElement 갈래 이름**: overlay 직렬화기가 쓰는 `"type": "stroke"` 직접 wire 검증.
 * - **legacy .typen forward compat (Loose)**: legacy 알려지지 않은 fields 가 ignored.
 *
 * # 비중복 영역 (다른 테스트 책임)
 *
 * - sealed [PageElement] discriminator 자체 → [PolymorphicPageElementSerializationTest].
 * - end-to-end ZIP 외피 round-trip → [TypenV2RoundtripTest].
 * - DocumentValidator 자동 호출 → [DocumentValidatorAutoInvocationTest].
 *
 * 본 테스트는 도메인 모델 회귀 안전망 (R2: stroke 직렬화 정합 손상) 을 봉인하기
 * 위한 *focused* 테스트입니다 — 위 테스트들이 이미 cover 하는 영역을 보강하지 않으며,
 * 각 brush 종류의 round-trip 정합만 단순 명료하게 검증합니다.
 *
 * @see StrokeElement
 * @see PenType
 * @see StrokePoint
 * @see TypenDocumentSerializer
 */
class StrokeElementRoundTripTest : BaseTest() {

 private val serializer = testTypenSerializer()

 // ============================================================
 // 4 brush 종류 별 round-trip — PEN / PRESSURE_PEN / HIGHLIGHTER / ERASER
 // ============================================================

 @Test
 fun `PEN StrokeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val original = makeStrokeElement(
 penType = PenType.PEN,
 color = 0xFF000000.toInt(),
 baseWidth = 2.0f,
 pointCount = 5
 )
 val restored = roundTripStroke(original)

 assertStrokeElementEqual(restored, original)
 }

 @Test
 fun `PRESSURE_PEN StrokeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val original = makeStrokeElement(
 penType = PenType.PRESSURE_PEN,
 color = 0xFF0000FF.toInt(),
 baseWidth = 3.0f,
 pointCount = 8,
 varyPressure = true
 )
 val restored = roundTripStroke(original)

 assertStrokeElementEqual(restored, original)

 // PRESSURE_PEN 필압 변동 — 4 자릿수 정밀도 보존 (Float byte-level 동등성).
 assertThat(restored.absolutePoints.map { it.pressure })
 .isEqualTo(original.absolutePoints.map { it.pressure })
 }

 @Test
 fun `HIGHLIGHTER StrokeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val original = makeStrokeElement(
 penType = PenType.HIGHLIGHTER,
 color = 0x80FFFF00.toInt(), // 반투명 노랑
 baseWidth = 10.0f,
 pointCount = 4
 )
 val restored = roundTripStroke(original)

 assertStrokeElementEqual(restored, original)
 }

 @Test
 fun `ERASER StrokeElement 의 ZIP round-trip 후 entity 동등성이 보장된다`() {
 val original = makeStrokeElement(
 penType = PenType.ERASER,
 color = 0xFF000000.toInt(),
 baseWidth = 15.0f,
 pointCount = 3
 )
 val restored = roundTripStroke(original)

 assertStrokeElementEqual(restored, original)
 }

 // ============================================================
 // StrokePoint 필드 보존 — x / y / pressure / timestamp 4 필드
 // ============================================================

 @Test
 fun `StrokePoint 의 4 필드 (x, y, pressure, timestamp) 가 모두 보존된다`() {
 // 명시적 timestamp 로 round-trip 검증 — 시각 정보 누락 회귀 방지.
 val knownPoints = listOf(
 StrokePoint(x = Emu(1000), y = Emu(2000), pressure = 0.25f, timestamp = 1700000000000L),
 StrokePoint(x = Emu(1100), y = Emu(2100), pressure = 0.50f, timestamp = 1700000000016L),
 StrokePoint(x = Emu(1200), y = Emu(2200), pressure = 0.75f, timestamp = 1700000000032L),
 StrokePoint(x = Emu(1300), y = Emu(2300), pressure = 1.00f, timestamp = 1700000000048L)
 )
 val original = testStroke(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(1000), top = Emu(2000), right = Emu(1300), bottom = Emu(2300)),
 zOrder = 0,
 penType = PenType.PRESSURE_PEN,
 color = 0xFF000000.toInt(),
 baseWidth = 2.0f,
 points = knownPoints
 )

 val restored = roundTripStroke(original)

 assertThat(restored.absolutePoints).hasSize(knownPoints.size)
 for (i in knownPoints.indices) {
 val expected = knownPoints[i]
 val actual = restored.absolutePoints[i]
 assertThat(actual.x).isEqualTo(expected.x)
 assertThat(actual.y).isEqualTo(expected.y)
 assertThat(actual.pressure).isEqualTo(expected.pressure)
 assertThat(actual.timestamp).isEqualTo(expected.timestamp)
 }
 }

 // ============================================================
 // wire format 갈래 이름 — overlay 직렬화기의 "stroke" 직접 검증 (Json only)
 // ============================================================

 @Test
 fun `StrokeElement 의 PageElement polymorphic discriminator 는 stroke 으로 영속화된다`() {
 val element: PageElement = makeStrokeElement(
 penType = PenType.PEN,
 color = 0xFF000000.toInt(),
 baseWidth = 2.0f,
 pointCount = 2
 )
 val output = testOverlayWriteJson().encodeToString(PageElementSerializer, element)
 val tree = Json.parseToJsonElement(output).jsonObject

 assertThat(tree.containsKey("type")).isTrue()
 assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("stroke")
 }

 // ============================================================
 // 다중 brush 종류가 같은 Page.overlays 안에 공존 — 순서 / 종류 보존
 // ============================================================

 @Test
 fun `Page overlays 안 4 종류 brush 가 zOrder 순서로 보존된다`() {
 val pen = makeStrokeElement(PenType.PEN, 0xFF000000.toInt(), 2.0f, 3, idHint = "pen-0").let {
 testStroke(it.id, it.bounds, zOrder = 0, it.penType, it.color, it.baseWidth.value, it.absolutePoints)
 }
 val pressurePen = makeStrokeElement(PenType.PRESSURE_PEN, 0xFF0000FF.toInt(), 3.0f, 3, idHint = "pp-1").let {
 testStroke(it.id, it.bounds, zOrder = 1, it.penType, it.color, it.baseWidth.value, it.absolutePoints)
 }
 val highlighter = makeStrokeElement(PenType.HIGHLIGHTER, 0x80FFFF00.toInt(), 10.0f, 3, idHint = "hl-2").let {
 testStroke(it.id, it.bounds, zOrder = 2, it.penType, it.color, it.baseWidth.value, it.absolutePoints)
 }
 val eraser = makeStrokeElement(PenType.ERASER, 0xFF000000.toInt(), 15.0f, 3, idHint = "er-3").let {
 testStroke(it.id, it.bounds, zOrder = 3, it.penType, it.color, it.baseWidth.value, it.absolutePoints)
 }

 val document = wrapInDocument(listOf(pen, pressurePen, highlighter, eraser))

 val baos = ByteArrayOutputStream()
 serializer.serialize(document, baos)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(baos.toByteArray()))

 val restoredPage = restored.pages.first() as PermanentPage
 assertThat(restoredPage.overlays).hasSize(4)

 val restoredStrokes = restoredPage.overlays.map { it as StrokeElement }
 assertThat(restoredStrokes[0].penType).isEqualTo(PenType.PEN)
 assertThat(restoredStrokes[1].penType).isEqualTo(PenType.PRESSURE_PEN)
 assertThat(restoredStrokes[2].penType).isEqualTo(PenType.HIGHLIGHTER)
 assertThat(restoredStrokes[3].penType).isEqualTo(PenType.ERASER)

 assertThat(restoredStrokes.map { it.zOrder }).containsExactly(1, 1, 1, 1).inOrder()
 }

 // ============================================================
 // forward compat — legacy unknown 필드는 ignored (Loose, ignoreUnknownKeys)
 // ============================================================

 @Test
 fun `StrokeElement JSON 에 unknown 필드가 추가되어도 deserialize 에 실패하지 않는다`() {
 // reader 가 미래 추가될 unknown field 를 만나도 Loose 정책에 따라 흡수해야 함.
 // (Json.ignoreUnknownKeys = true)
 val jsonWithUnknownField = """
 {
 "type": "stroke",
 "id": "${ElementId.generate().raw}",
 "bounds": {"left": 0, "top": 0, "right": 100, "bottom": 100},
 "zOrder": 0,
 "penType": "PEN",
 "color": ${0xFF000000.toInt()},
 "baseWidth": 2.0,
 "points": [
 {"x": 10, "y": 20, "pressure": 0.5, "timestamp": 1700000000000},
 {"x": 30, "y": 40, "pressure": 0.7, "timestamp": 1700000000016}
 ],
 "unknownFutureField": "v3-only-field",
 "anotherFuture": 42
 }
 """.trimIndent()

 // Loose 정책 — decode 에 실패하지 않아야 함.
 val restored: PageElement = testOverlayReadJson().decodeFromString(PageElementSerializer, jsonWithUnknownField)
 assertThat(restored).isInstanceOf(StrokeElement::class.java)

 val stroke = restored as StrokeElement
 assertThat(stroke.penType).isEqualTo(PenType.PEN)
 assertThat(stroke.absolutePoints).hasSize(2)
 }

 // ============================================================
 // private helpers
 // ============================================================

 private fun makeStrokeElement(
 penType: PenType,
 color: Int,
 baseWidth: Float,
 pointCount: Int,
 varyPressure: Boolean = false,
 idHint: String = "stroke"
 ): StrokeElement {
 val points = (0 until pointCount).map { i ->
 StrokePoint(
 x = Emu(1000L + i * 100L),
 y = Emu(2000L + i * 100L),
 pressure = if (varyPressure) (0.1f + 0.1f * i).coerceAtMost(1.0f) else 0.5f,
 timestamp = 1700000000000L + i * 16L
 )
 }
 val xs = points.map { it.x.value }
 val ys = points.map { it.y.value }
 return testStroke(
 id = ElementId(idHint + "-" + java.util.UUID.randomUUID().toString().take(8)),
 bounds = RectEMU(
 left = Emu(xs.min()),
 top = Emu(ys.min()),
 right = Emu(xs.max()),
 bottom = Emu(ys.max())
 ),
 zOrder = 1, // 정규형(StackingTier.HANDWRITING) — 이 헬퍼의 round-trip 은 항등(L-S3-1 성질)
 penType = penType,
 color = color,
 baseWidth = baseWidth,
 points = points
 )
 }

 private fun roundTripStroke(original: StrokeElement): StrokeElement {
 val document = wrapInDocument(listOf(original))

 val baos = ByteArrayOutputStream()
 serializer.serialize(document, baos)
 val restored = serializer.deserializeDocument(ByteArrayInputStream(baos.toByteArray()))

 val restoredPage = restored.pages.first() as PermanentPage
 return restoredPage.overlays.first() as StrokeElement
 }

 private fun wrapInDocument(strokes: List<StrokeElement>): Document {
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
 overlays = strokes,
 flow = initialFlow,
 ephemeralPageIds = emptyList()
 )
 return Document(
 id = DocumentId.generate(),
 pages = listOf(firstPage),
 metadata = null
 )
 }

 private fun assertStrokeElementEqual(
 actual: StrokeElement,
 expected: StrokeElement
 ) {
 assertThat(actual.id.raw).isEqualTo(expected.id.raw)
 assertThat(actual.bounds).isEqualTo(expected.bounds)
 assertThat(actual.zOrder).isEqualTo(expected.zOrder)
 assertThat(actual.penType).isEqualTo(expected.penType)
 assertThat(actual.color).isEqualTo(expected.color)
 assertThat(actual.baseWidth).isEqualTo(expected.baseWidth)
 assertThat(actual.absolutePoints.size).isEqualTo(expected.absolutePoints.size)
 for (i in expected.absolutePoints.indices) {
 val e = expected.absolutePoints[i]
 val a = actual.absolutePoints[i]
 assertThat(a.x).isEqualTo(e.x)
 assertThat(a.y).isEqualTo(e.y)
 assertThat(a.pressure).isEqualTo(e.pressure)
 assertThat(a.timestamp).isEqualTo(e.timestamp)
 }
 }
}
