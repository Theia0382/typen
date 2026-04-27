package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageOrientation
import com.starpiece.docunote.domain.document.model.ParagraphElement
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.handwriting.model.EraserMode
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineCap
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineJoin
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.util.Base64

/**
 * [DnoteDocumentSerializer]의 wire format(@SerialName) 안정화 검증 테스트.
 *
 * DOCUNOTE-128 Stage 1 Step 1.4 — Planning §4 시나리오 구현.
 *
 * 검증 범위:
 * - **§4.1 ParagraphElement discriminator**: 4종 하위 타입(Run/DrawingElement/ShapeElement/ImageElement)
 *   직렬화 결과 JSON 의 `"type"` 키 값이 소문자 짧은 이름 (run/drawing/shape/image) 인지 직접 확인.
 * - **§4.2 Enum SerialName**: 12종 enum 의 대표 상수가 SerialName 으로 정확하게 직렬화되는지 확인.
 * - **§4.3 라운드트립 일관성**: ParagraphElement 다형적 직렬화/역직렬화 후 객체 동등성 보존 확인.
 * - **§4.4 classDiscriminator 명시화**: [DnoteDocumentSerializer.createDefaultJson] 의 Json
 *   인스턴스가 `"type"` 키를 discriminator 로 사용하는지 확인.
 *
 * 검증 도구:
 * - JSON 직접 파싱: [Json.parseToJsonElement] + [JsonObject] tree 탐색
 * - Enum 직렬화: [Json.encodeToString] 결과의 raw 문자열 비교
 *
 * 회귀 안전망:
 * - 본 테스트가 통과하면 forward compat: ParagraphElement / 12종 Enum 의 wire format 이 고정됨.
 * - 추후 enum 상수 이름이 변경되어도 SerialName 만 유지되면 wire format 호환성 보존.
 */
class DnoteDocumentSerializerSerialNameTest {

    /**
     * 테스트용 Json 인스턴스.
     *
     * 프로덕션 [DnoteDocumentSerializer.createDefaultJson] 과 동일한 설정을 사용하여
     * wire format 검증의 일관성을 확보합니다.
     */
    private val json: Json = DnoteDocumentSerializer.createDefaultJson()

    // ============================================================
    // §4.1 ParagraphElement discriminator (소문자 짧은 이름)
    // ============================================================

    @Test
    fun `Run은 type=run 으로 직렬화된다`() {
        val element: ParagraphElement = Run(text = "hello")

        val output = json.encodeToString(ParagraphElement.serializer(), element)
        val tree = Json.parseToJsonElement(output).jsonObject

        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("run")
    }

    @Test
    fun `DrawingElement는 type=drawing 으로 직렬화된다`() {
        val element: ParagraphElement = DrawingElement().apply {
            addStroke(
                Stroke().apply {
                    addPoint(StrokePoint(x = 0, y = 0, pressure = 0.5f))
                    addPoint(StrokePoint(x = 1000, y = 1000, pressure = 0.5f))
                }
            )
        }

        val output = json.encodeToString(ParagraphElement.serializer(), element)
        val tree = Json.parseToJsonElement(output).jsonObject

        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("drawing")
    }

    @Test
    fun `ShapeElement는 type=shape 으로 직렬화된다`() {
        val element: ParagraphElement = ShapeElement(
            shapeType = ShapeType.LINE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(0, 0), PointEMU(1_000_000, 1_000_000))
            ),
            bounds = RectEMU(0, 0, 1_000_000, 1_000_000)
        )

        val output = json.encodeToString(ParagraphElement.serializer(), element)
        val tree = Json.parseToJsonElement(output).jsonObject

        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("shape")
    }

    @Test
    fun `ImageElement는 type=image 으로 직렬화된다`() {
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val element: ParagraphElement = ImageElement(
            imageData = Base64.getEncoder().encodeToString(pngBytes),
            mimeType = "image/png",
            originalWidth = 100,
            originalHeight = 100,
            bounds = RectEMU(0, 0, 1_000_000, 1_000_000)
        )

        val output = json.encodeToString(ParagraphElement.serializer(), element)
        val tree = Json.parseToJsonElement(output).jsonObject

        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("image")
    }

    // ============================================================
    // §4.2 Enum SerialName 검증
    // ============================================================

    @Test
    fun `PenType은 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(PenType.serializer(), PenType.PEN))
            .isEqualTo("\"PEN\"")
        assertThat(json.encodeToString(PenType.serializer(), PenType.PRESSURE_PEN))
            .isEqualTo("\"PRESSURE_PEN\"")
        assertThat(json.encodeToString(PenType.serializer(), PenType.HIGHLIGHTER))
            .isEqualTo("\"HIGHLIGHTER\"")
        assertThat(json.encodeToString(PenType.serializer(), PenType.ERASER))
            .isEqualTo("\"ERASER\"")
    }

    @Test
    fun `EraserMode는 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(EraserMode.serializer(), EraserMode.STROKE_GROUP))
            .isEqualTo("\"STROKE_GROUP\"")
        assertThat(json.encodeToString(EraserMode.serializer(), EraserMode.PARTIAL))
            .isEqualTo("\"PARTIAL\"")
    }

    @Test
    fun `TextAlignment는 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(TextAlignment.serializer(), TextAlignment.LEFT))
            .isEqualTo("\"LEFT\"")
        assertThat(json.encodeToString(TextAlignment.serializer(), TextAlignment.JUSTIFY))
            .isEqualTo("\"JUSTIFY\"")
    }

    @Test
    fun `PageOrientation은 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(PageOrientation.serializer(), PageOrientation.PORTRAIT))
            .isEqualTo("\"PORTRAIT\"")
        assertThat(json.encodeToString(PageOrientation.serializer(), PageOrientation.LANDSCAPE))
            .isEqualTo("\"LANDSCAPE\"")
    }

    @Test
    fun `MarginPreset은 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(MarginPreset.serializer(), MarginPreset.NORMAL))
            .isEqualTo("\"NORMAL\"")
        assertThat(json.encodeToString(MarginPreset.serializer(), MarginPreset.CUSTOM))
            .isEqualTo("\"CUSTOM\"")
    }

    @Test
    fun `PageSizePreset은 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(PageSizePreset.serializer(), PageSizePreset.A4))
            .isEqualTo("\"A4\"")
        assertThat(json.encodeToString(PageSizePreset.serializer(), PageSizePreset.LETTER))
            .isEqualTo("\"LETTER\"")
    }

    @Test
    fun `HandlePosition은 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(HandlePosition.serializer(), HandlePosition.TOP_LEFT))
            .isEqualTo("\"TOP_LEFT\"")
        assertThat(json.encodeToString(HandlePosition.serializer(), HandlePosition.ROTATION))
            .isEqualTo("\"ROTATION\"")
        assertThat(json.encodeToString(HandlePosition.serializer(), HandlePosition.LINE_END))
            .isEqualTo("\"LINE_END\"")
    }

    @Test
    fun `ShapeType은 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(ShapeType.serializer(), ShapeType.LINE))
            .isEqualTo("\"LINE\"")
        assertThat(json.encodeToString(ShapeType.serializer(), ShapeType.TEXT_BOX))
            .isEqualTo("\"TEXT_BOX\"")
    }

    @Test
    fun `LineCap는 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(LineCap.serializer(), LineCap.BUTT))
            .isEqualTo("\"BUTT\"")
        assertThat(json.encodeToString(LineCap.serializer(), LineCap.SQUARE))
            .isEqualTo("\"SQUARE\"")
    }

    @Test
    fun `LineJoin은 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(LineJoin.serializer(), LineJoin.MITER))
            .isEqualTo("\"MITER\"")
        assertThat(json.encodeToString(LineJoin.serializer(), LineJoin.BEVEL))
            .isEqualTo("\"BEVEL\"")
    }

    @Test
    fun `LineDash는 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(LineDash.serializer(), LineDash.SOLID))
            .isEqualTo("\"SOLID\"")
        assertThat(json.encodeToString(LineDash.serializer(), LineDash.DASH_DOT))
            .isEqualTo("\"DASH_DOT\"")
    }

    @Test
    fun `FillType은 SerialName 그대로 직렬화된다`() {
        assertThat(json.encodeToString(FillType.serializer(), FillType.NONE))
            .isEqualTo("\"NONE\"")
        assertThat(json.encodeToString(FillType.serializer(), FillType.SOLID))
            .isEqualTo("\"SOLID\"")
    }

    // ============================================================
    // §4.3 라운드트립 일관성 (ParagraphElement 4종)
    // ============================================================

    @Test
    fun `Run은 라운드트립 후 동등성을 유지한다`() {
        val original: ParagraphElement = Run(text = "hello")

        val encoded = json.encodeToString(ParagraphElement.serializer(), original)
        val restored = json.decodeFromString(ParagraphElement.serializer(), encoded)

        assertThat(restored).isEqualTo(original)
    }

    @Test
    fun `DrawingElement는 라운드트립 후 동등성을 유지한다`() {
        val original: ParagraphElement = DrawingElement().apply {
            addStroke(
                Stroke().apply {
                    addPoint(StrokePoint(x = 0, y = 0, pressure = 0.5f))
                    addPoint(StrokePoint(x = 100_000, y = 100_000, pressure = 0.7f))
                }
            )
        }

        val encoded = json.encodeToString(ParagraphElement.serializer(), original)
        val restored = json.decodeFromString(ParagraphElement.serializer(), encoded)

        assertThat(restored).isEqualTo(original)
    }

    @Test
    fun `ShapeElement는 라운드트립 후 동등성을 유지한다`() {
        val original: ParagraphElement = ShapeElement(
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(0, 0), PointEMU(500_000, 500_000))
            ),
            bounds = RectEMU(0, 0, 500_000, 500_000)
        )

        val encoded = json.encodeToString(ParagraphElement.serializer(), original)
        val restored = json.decodeFromString(ParagraphElement.serializer(), encoded)

        assertThat(restored).isEqualTo(original)
    }

    @Test
    fun `ImageElement는 라운드트립 후 동등성을 유지한다`() {
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val original: ParagraphElement = ImageElement(
            imageData = Base64.getEncoder().encodeToString(pngBytes),
            mimeType = "image/png",
            originalWidth = 100,
            originalHeight = 100,
            bounds = RectEMU(0, 0, 1_000_000, 1_000_000)
        )

        val encoded = json.encodeToString(ParagraphElement.serializer(), original)
        val restored = json.decodeFromString(ParagraphElement.serializer(), encoded)

        assertThat(restored).isEqualTo(original)
    }

    // ============================================================
    // §4.4 classDiscriminator 명시화 검증
    // ============================================================

    @Test
    fun `createDefaultJson 은 type 을 classDiscriminator 로 사용한다`() {
        val element: ParagraphElement = Run(text = "x")
        val output = json.encodeToString(ParagraphElement.serializer(), element)
        val tree = Json.parseToJsonElement(output).jsonObject

        assertThat(tree.containsKey("type")).isTrue()
        assertThat(tree["type"]?.jsonPrimitive?.content).isEqualTo("run")
    }
}
