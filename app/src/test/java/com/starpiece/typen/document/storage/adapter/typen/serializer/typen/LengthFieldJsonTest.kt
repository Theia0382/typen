package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.StrokeWire3
import org.junit.Test

/**
 * 길이 값 타입([Emu] · [Pt])을 단 저장 필드와 그 값 타입을 성분으로 가진 점 · 사각형이 `document.json` 에 원시 수 그대로 쓰이고 읽힌다 — 필드 이름 · 수의 꼴이
 * 원시 `Long` · `Float` 필드일 때와 같다.
 *
 * 문서 직렬화 Json([TypenDocumentSerializer.createDefaultJson])으로 쓴 문자열을 손으로 적은 JSON 조각과 대조하고, 손으로 적은
 * 조각을 읽어 값 타입 필드가 그 수를 담는지 본다. 기대값은 산식이 아니라 리터럴이다.
 */
class LengthFieldJsonTest {

    private val json = TypenDocumentSerializer.createDefaultJson()

    @Test
    fun `PageSize writes and reads integer EMU under the same keys`() {
        val encoded = json.encodeToString(PageSize.serializer(), PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)))

        assertThat(encoded).isEqualTo("""{"widthEmu":7560000,"heightEmu":10692000}""")
        assertThat(json.decodeFromString(PageSize.serializer(), """{"widthEmu":5328000,"heightEmu":7560000}"""))
            .isEqualTo(PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L)))
    }

    @Test
    fun `PageMargins writes and reads integer EMU under the same keys`() {
        val encoded = json.encodeToString(
            PageMargins.serializer(),
            PageMargins(left = Emu(457_200L), top = Emu(1_440_000L), right = Emu(1_371_600L), bottom = Emu(0L))
        )

        assertThat(encoded).isEqualTo("""{"left":457200,"top":1440000,"right":1371600,"bottom":0}""")
        assertThat(json.decodeFromString(PageMargins.serializer(), """{"left":1,"top":2,"right":3,"bottom":4}"""))
            .isEqualTo(PageMargins(left = Emu(1L), top = Emu(2L), right = Emu(3L), bottom = Emu(4L)))
    }

    @Test
    fun `ParagraphFormat indents and spacing are integer EMU`() {
        val encoded = json.encodeToString(
            ParagraphFormat.serializer(),
            ParagraphFormat(
                leftIndent = Emu(12_700L),
                rightIndent = Emu(25_400L),
                firstLineIndent = Emu(-38_100L),
                spaceBefore = Emu(50_800L),
                spaceAfter = Emu(63_500L)
            )
        )

        assertThat(encoded).contains(""""leftIndent":12700,"rightIndent":25400,"firstLineIndent":-38100,""")
        assertThat(encoded).contains(""""spaceBefore":50800,"spaceAfter":63500""")
        val decoded = json.decodeFromString(
            ParagraphFormat.serializer(),
            """{"leftIndent":100,"rightIndent":200,"firstLineIndent":-300,"spaceBefore":400,"spaceAfter":500}"""
        )
        assertThat(decoded.leftIndent.value).isEqualTo(100L)
        assertThat(decoded.rightIndent.value).isEqualTo(200L)
        assertThat(decoded.firstLineIndent.value).isEqualTo(-300L)
        assertThat(decoded.spaceBefore.value).isEqualTo(400L)
        assertThat(decoded.spaceAfter.value).isEqualTo(500L)
    }

    @Test
    fun `ElementTransform offsets are integer EMU`() {
        val encoded = json.encodeToString(ElementTransform.serializer(), ElementTransform(offsetX = Emu(12_700L), offsetY = Emu(-25_400L)))

        assertThat(encoded).isEqualTo("""{"offsetX":12700,"offsetY":-25400,"rotation":0.0,"scaleX":1.0,"scaleY":1.0}""")
        assertThat(json.decodeFromString(ElementTransform.serializer(), """{"offsetX":-1,"offsetY":2}"""))
            .isEqualTo(ElementTransform(offsetX = Emu(-1L), offsetY = Emu(2L)))
    }

    @Test
    fun `RectEMU bounds write and read integer EMU under the edge keys`() {
        val encoded = json.encodeToString(RectEMU.serializer(), RectEMU(Emu(-12_700L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L)))

        assertThat(encoded).isEqualTo("""{"left":-12700,"top":0,"right":7560000,"bottom":10692000}""")
        assertThat(json.decodeFromString(RectEMU.serializer(), """{"left":1,"top":-2,"right":3,"bottom":4}"""))
            .isEqualTo(RectEMU(Emu(1L), Emu(-2L), Emu(3L), Emu(4L)))
    }

    @Test
    fun `PointEMU writes and reads integer EMU under the x and y keys`() {
        val encoded = json.encodeToString(PointEMU.serializer(), PointEMU(Emu(25_400L), Emu(-38_100L)))

        assertThat(encoded).isEqualTo("""{"x":25400,"y":-38100}""")
        assertThat(json.decodeFromString(PointEMU.serializer(), """{"x":-5,"y":6}""")).isEqualTo(PointEMU(Emu(-5L), Emu(6L)))
    }

    @Test
    fun `StrokePoint of the 2 x wire keeps integer EMU coordinates`() {
        val encoded = json.encodeToString(StrokePoint.serializer(), StrokePoint(x = Emu(12_700L), y = Emu(-25_400L), pressure = 0.5f, timestamp = 123L))

        assertThat(encoded).isEqualTo("""{"x":12700,"y":-25400,"pressure":0.5,"timestamp":123}""")
        assertThat(json.decodeFromString(StrokePoint.serializer(), """{"x":7,"y":-8,"pressure":1.0,"timestamp":9}"""))
            .isEqualTo(StrokePoint(x = Emu(7L), y = Emu(-8L), pressure = 1.0f, timestamp = 9L))
    }

    @Test
    fun `LineStyle width is a float point number`() {
        val encoded = json.encodeToString(LineStyle.serializer(), LineStyle(width = Pt(0.1f)))

        assertThat(encoded).contains(""""width":0.1,""")
        assertThat(json.decodeFromString(LineStyle.serializer(), """{"width":2.5}""").width.value).isEqualTo(2.5f)
    }

    @Test
    fun `stroke wire baseWidth is a float point number in both wire generations`() {
        val wire2 = StrokeWire(
            id = ElementId("s"),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1L), Emu(1L)),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = Pt(2.5f),
            points = emptyList()
        )
        val wire3 = StrokeWire3(
            id = ElementId("s"),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1L), Emu(1L)),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0,
            baseWidth = Pt(0.1f),
            body = "pages/p/stroke-s.bin"
        )

        assertThat(json.encodeToString(StrokeWire.serializer(), wire2)).contains(""""baseWidth":2.5,""")
        assertThat(json.encodeToString(StrokeWire3.serializer(), wire3)).contains(""""baseWidth":0.1,""")
    }
}
