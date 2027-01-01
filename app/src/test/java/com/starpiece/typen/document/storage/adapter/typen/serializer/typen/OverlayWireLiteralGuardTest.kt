package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.DeserializationException
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.storage.adapter.typen.testing.Typen27TestWriter
import com.starpiece.typen.document.storage.adapter.typen.testing.deserialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * overlay element 의 `document.json` 바이트가 wire 2.7 그대로인지 — 손으로 쓴 리터럴 JSON 과 같고, 읽어 다시 쓰면 같은 바이트다.
 *
 * 획 · 이미지 element 는 원본 대신 원본 키를 가지므로 wire 는 Data 의 overlay 직렬화기가 쓴다. 이 직렬화기가 갈래 이름을
 * 앞에 두지 않거나, 필드 순서 · 숫자 표기 · 기본값 쓰기를 바꾸거나, 획 점을 원점 기준 상대 좌표로 쓰면 이전 앱 · 다른
 * 기기에서 같은 파일이 다르게 읽힌다. 리터럴은 형식 Spec §6.6 의 필드 순서(획: id · bounds · zOrder · penType · color ·
 * baseWidth · points, 점: x · y · pressure · timestamp)대로 손으로 썼다.
 */
class OverlayWireLiteralGuardTest {

    private fun penStroke(): StrokeElement = testStroke(
        id = ElementId("stroke-pen"),
        bounds = RectEMU(left = Emu(100), top = Emu(200), right = Emu(1100), bottom = Emu(700)),
        zOrder = 1,
        penType = PenType.PEN,
        color = -16777216,
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = Emu(100), y = Emu(200), pressure = 0.5f, timestamp = 10L),
            StrokePoint(x = Emu(1100), y = Emu(700), pressure = 0.25f, timestamp = 18L),
        ),
    )

    private fun pressureStroke(): StrokeElement = testStroke(
        id = ElementId("stroke-pressure"),
        bounds = RectEMU(left = Emu(3_000_000_000), top = Emu(40), right = Emu(3_000_000_900), bottom = Emu(90)),
        zOrder = 1,
        penType = PenType.PRESSURE_PEN,
        color = 255,
        baseWidth = 1.5f,
        points = listOf(
            StrokePoint(x = Emu(3_000_000_000), y = Emu(90), pressure = 1.0f, timestamp = 0L),
            StrokePoint(x = Emu(3_000_000_450), y = Emu(40), pressure = 0.125f, timestamp = 8L),
            StrokePoint(x = Emu(3_000_000_900), y = Emu(65), pressure = 0.0f, timestamp = 16L),
        ),
    )

    private val penStrokeLiteral =
        """{"type":"stroke","id":"stroke-pen",""" +
            """"bounds":{"left":100,"top":200,"right":1100,"bottom":700},"zOrder":1,""" +
            """"penType":"PEN","color":-16777216,"baseWidth":2.0,""" +
            """"points":[{"x":100,"y":200,"pressure":0.5,"timestamp":10},""" +
            """{"x":1100,"y":700,"pressure":0.25,"timestamp":18}]}"""

    private val pressureStrokeLiteral =
        """{"type":"stroke","id":"stroke-pressure",""" +
            """"bounds":{"left":3000000000,"top":40,"right":3000000900,"bottom":90},"zOrder":1,""" +
            """"penType":"PRESSURE_PEN","color":255,"baseWidth":1.5,""" +
            """"points":[{"x":3000000000,"y":90,"pressure":1.0,"timestamp":0},""" +
            """{"x":3000000450,"y":40,"pressure":0.125,"timestamp":8},""" +
            """{"x":3000000900,"y":65,"pressure":0.0,"timestamp":16}]}"""

    private val imageLiteral =
        """{"type":"image","id":"image-wire",""" +
            """"bounds":{"left":0,"top":0,"right":5000,"bottom":4000},"zOrder":0,""" +
            """"referenceKey":"media/img-wire.png","mimeType":"image/png",""" +
            """"transform":{"offsetX":0,"offsetY":0,"rotation":0.0,"scaleX":1.0,"scaleY":1.0},""" +
            """"style":{"border":null,"crop":null}}"""

    private fun rectangle(): ShapeElement = ShapeElement(
        id = ElementId("shape-wire"),
        bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(500)),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(500)))),
    )

    private val rectangleLiteral =
        """{"type":"shape","id":"shape-wire",""" +
            """"bounds":{"left":0,"top":0,"right":1000,"bottom":500},"zOrder":0,""" +
            """"shapeType":"RECTANGLE","geometry":{"vertices":[{"x":0,"y":0},{"x":1000,"y":500}],"controlPoints":[]},""" +
            """"style":{"lineStyle":{"color":-16777216,"width":2.0,"dashPattern":"SOLID","capStyle":"ROUND","joinStyle":"ROUND"},""" +
            """"fillStyle":{"type":"NONE","color":-1,"alpha":255}},""" +
            """"transform":{"offsetX":0,"offsetY":0,"rotation":0.0,"scaleX":1.0,"scaleY":1.0}}"""

    @Test
    fun `도형은 자기 필드 그대로 갈래 이름을 앞에 두고 쓴다`() {
        assertThat(testOverlayWriteJson().encodeToString(PageElementSerializer, rectangle())).isEqualTo(rectangleLiteral)
    }

    @Test
    fun `펜 획은 절대 점 그대로 갈래 이름을 앞에 두고 쓴다`() {
        assertThat(testOverlayWriteJson().encodeToString(PageElementSerializer, penStroke())).isEqualTo(penStrokeLiteral)
    }

    @Test
    fun `원점이 큰 필압 획도 절대 점 그대로 쓴다`() {
        assertThat(testOverlayWriteJson().encodeToString(PageElementSerializer, pressureStroke()))
            .isEqualTo(pressureStrokeLiteral)
    }

    private fun documentWith(overlays: List<PageElement>): Document {
        val empty = Document.createEmpty()
        val page = empty.pages.first() as PermanentPage
        val withOverlays = PermanentPage(
            id = page.id,
            pageSettings = page.pageSettings,
            overlays = overlays,
            flow = page.flow,
            ephemeralPageIds = page.ephemeralPageIds
        )
        return Document(id = empty.id, pages = listOf(withOverlays), metadata = empty.metadata)
    }

    private fun documentJson(container: ByteArray): String {
        ZipInputStream(ByteArrayInputStream(container)).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                if (entry.name == TypenFormat.DOCUMENT_ENTRY_NAME) return input.readBytes().toString(Charsets.UTF_8)
            }
        }
        error("document.json 이 없다")
    }

    private val serializer = testTypenSerializer()

    /** 2.7 컨테이너 — 이 가드는 wire 2.x 형상(2.x reader 가 읽는 것)을 본다. 앱의 3.x 판 쓰기 형상은 `v3` 패키지의 테스트 몫. */
    private fun write(document: Document): ByteArray = Typen27TestWriter.write(document, TestBodies.store)

    @Test
    fun `문서의 overlays 배열은 각 element 리터럴을 순서대로 담고 읽어 다시 쓰면 같은 바이트다`() {
        val image = testImage(
            id = ElementId("image-wire"),
            bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(5000), bottom = Emu(4000)),
            zOrder = 0,
            media = testMedia("media/img-wire.png"),
            mimeType = "image/png",
        )
        val first = write(documentWith(listOf(image, rectangle(), penStroke(), pressureStroke())))

        assertThat(documentJson(first))
            .contains(""""overlays":[$imageLiteral,$rectangleLiteral,$penStrokeLiteral,$pressureStrokeLiteral]""")

        val reopened = serializer.deserialize(ByteArrayInputStream(first))
        val second = Typen27TestWriter.write(reopened.document, reopened.bodies)

        assertThat(documentJson(second)).isEqualTo(documentJson(first))
    }

    @Test
    fun `읽은 획의 원본은 원점 기준 상대 점이고 다시 쓰면 절대 점이 돌아온다`() {
        val decoded = testOverlayReadJson().decodeFromString(PageElementSerializer, pressureStrokeLiteral) as StrokeElement

        assertThat(decoded.origin.x).isEqualTo(Emu(3_000_000_000L))
        assertThat(TestBodies.store.peek(decoded.body)!!.points.map { it.x.value to it.y.value })
            .containsExactly(0L to 50L, 450L to 0L, 900L to 25L).inOrder()
        assertThat(testOverlayWriteJson().encodeToString(PageElementSerializer, decoded)).isEqualTo(pressureStrokeLiteral)
    }

    @Test
    fun `원점 기준 좌표가 Int 를 넘는 획은 손상 문서로 거부한다`() {
        // 상대 x = 2147483648 - 0 = Int.MAX_VALUE + 1 — LOD 좌표로 담을 수 없다.
        val tooWide = """{"type":"stroke","id":"stroke-wide",""" +
            """"bounds":{"left":0,"top":0,"right":2147483648,"bottom":10},"zOrder":1,""" +
            """"penType":"PEN","color":0,"baseWidth":1.0,""" +
            """"points":[{"x":0,"y":0,"pressure":0.5,"timestamp":0},{"x":2147483648,"y":10,"pressure":0.5,"timestamp":8}]}"""

        assertThrows(DeserializationException::class.java) {
            testOverlayReadJson().decodeFromString(PageElementSerializer, tooWide)
        }
    }

    @Test
    fun `대조 - 원점 기준 좌표가 Int 최댓값이면 읽힌다`() {
        val atLimit = """{"type":"stroke","id":"stroke-limit",""" +
            """"bounds":{"left":0,"top":0,"right":2147483647,"bottom":10},"zOrder":1,""" +
            """"penType":"PEN","color":0,"baseWidth":1.0,""" +
            """"points":[{"x":0,"y":0,"pressure":0.5,"timestamp":0},{"x":2147483647,"y":10,"pressure":0.5,"timestamp":8}]}"""

        val decoded = testOverlayReadJson().decodeFromString(PageElementSerializer, atLimit) as StrokeElement

        assertThat(decoded.lod.x(1)).isEqualTo(Emu((Int.MAX_VALUE).toLong()))
    }

    @Test
    fun `원점 기준 좌표 계산이 Long 을 넘는 획은 손상 문서로 거부한다`() {
        val overflow = """{"type":"stroke","id":"stroke-overflow",""" +
            """"bounds":{"left":1,"top":0,"right":2,"bottom":10},"zOrder":1,""" +
            """"penType":"PEN","color":0,"baseWidth":1.0,""" +
            """"points":[{"x":-9223372036854775808,"y":0,"pressure":0.5,"timestamp":0}]}"""

        assertThrows(DeserializationException::class.java) {
            testOverlayReadJson().decodeFromString(PageElementSerializer, overflow)
        }
    }

    @Test
    fun `갈래 객체의 모르는 키는 무시하고 읽는다`() {
        val strokeWithUnknown = """{"type":"stroke","id":"stroke-future","futureField":{"a":1},""" +
            """"bounds":{"left":10,"top":20,"right":30,"bottom":40},"zOrder":1,""" +
            """"penType":"PEN","color":0,"baseWidth":1.0,""" +
            """"points":[{"x":10,"y":20,"pressure":0.5,"timestamp":0,"tilt":3}]}"""
        val imageWithUnknown = """{"type":"image","id":"image-future","futureField":true,""" +
            """"bounds":{"left":0,"top":0,"right":5000,"bottom":4000},"zOrder":0,""" +
            """"referenceKey":"media/img-future.png","mimeType":"image/png",""" +
            """"transform":{"offsetX":0,"offsetY":0,"rotation":0.0,"scaleX":1.0,"scaleY":1.0},""" +
            """"style":{"border":null,"crop":null}}"""
        val read = testOverlayReadJson(mapOf("media/img-future.png" to byteArrayOf(1, 2, 3, 4)))

        val stroke = read.decodeFromString(PageElementSerializer, strokeWithUnknown) as StrokeElement
        val image = read.decodeFromString(PageElementSerializer, imageWithUnknown) as ImageElement

        assertThat(TestBodies.store.peek(stroke.body)!!.points.single())
            .isEqualTo(StrokePoint(x = Emu(0), y = Emu(0), pressure = 0.5f, timestamp = 0L))
        assertThat(image.body.raw).isEqualTo("media/img-future.png")
    }

    @Test
    fun `모르는 갈래는 조용히 버리지 않고 실패한다`() {
        val unknown = """{"type":"chart","id":"chart-1","bounds":{"left":0,"top":0,"right":10,"bottom":10},"zOrder":0}"""

        assertThrows(kotlinx.serialization.SerializationException::class.java) {
            testOverlayReadJson().decodeFromString(PageElementSerializer, unknown)
        }
    }
}
