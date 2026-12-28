package com.starpiece.typen.core.storage.serializer

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.formula.FormulaCurveCommand
import com.starpiece.typen.core.document.formula.FormulaDigests
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFillRule
import com.starpiece.typen.core.document.formula.FormulaFont
import com.starpiece.typen.core.document.formula.FormulaGeometry
import com.starpiece.typen.core.document.formula.FormulaItem
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.formula.FormulaPaint
import com.starpiece.typen.core.document.formula.FormulaStroke
import com.starpiece.typen.core.document.formula.FormulaTransform
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.shape.LineCap
import com.starpiece.typen.core.document.shape.LineJoin
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 수식 Run 의 wire(형식 4.1 — Run 의 선택 키 `formula`)와 수식 조각의 유효 판정.
 *
 * 기대 JSON 은 손으로 적은 리터럴이다 — 같은 직렬화기의 왕복만으로는 wire 형상이 바뀌어도 통과하므로, 인코딩 결과를
 * 리터럴과 문자열로 비교한다. 그룹의 `clip` 은 곡선 타입으로 선언된 필드라(갈래 값이 아님) 갈래 키 `type` 없이 쓰인다.
 */
class RunFormulaWireTest {

    private val json = TypenDocumentSerializer.createDefaultJson()

    private val format = TextFormat(fontSize = 22)
    private val formatJson =
        """{"fontFamily":"SANS_SERIF","fontSize":22,"bold":false,"italic":false,"underline":false,"strikethrough":false,"color":-16777216}"""

    /** 대체 문자 그 자체 — 인코더는 U+FFFC 를 이스케이프하지 않고 글자로 쓴다. */
    private val fc = Run.FORMULA_CHAR.toString()

    private val fontDigest = "f0f0"
    private val sourceDigestOfXSquared = "5b029881cc5d477a4a820b1c0e64e624919e22ac8d02cfec5da7281c503d08f6"

    private fun key(
        sourceDigest: String = sourceDigestOfXSquared,
        display: FormulaDisplay = FormulaDisplay.INLINE,
        size: Int = 22,
        font: String = fontDigest,
        engine: String = "typst 0.15.1",
    ) = FormulaLayoutKey(sourceDigest, display, size, font, engine)

    /** 그리기 항목 갈래 · 칠 · 선 · 변환 · clip 을 모두 담은 작은 결과. */
    private fun layout(key: FormulaLayoutKey = key()) = FormulaLayout(
        advance = 1000,
        ascent = 800,
        descent = 200,
        items = listOf(
            FormulaItem.Glyphs(FormulaFont.MATH, 139700, listOf(12, 34), listOf(0, 500), listOf(0, -10), FormulaPaint.RunColor),
            FormulaItem.Shape(10, -300, FormulaGeometry.Rect(980, 40), FormulaPaint.Solid(-16776961), FormulaFillRule.NON_ZERO, null),
            FormulaItem.Group(
                transform = FormulaTransform(1.0, 0.0, 0.25, 1.0, 5, -5),
                clip = FormulaGeometry.Curve(
                    listOf(
                        FormulaCurveCommand.MoveTo(0, 0),
                        FormulaCurveCommand.LineTo(10, 0),
                        FormulaCurveCommand.CubicTo(1, 2, 3, 4, 5, 6),
                        FormulaCurveCommand.Close,
                    )
                ),
                items = listOf(
                    FormulaItem.Shape(
                        0, 0, FormulaGeometry.Line(100, 0), null, FormulaFillRule.EVEN_ODD,
                        FormulaStroke(FormulaPaint.RunColor, 30, LineCap.BUTT, LineJoin.MITER, 4.0, listOf(10, 20), 5),
                    )
                ),
            ),
        ),
        key = key,
    )

    private val layoutJson =
        """{"advance":1000,"ascent":800,"descent":200,"items":[""" +
            """{"type":"glyphs","font":"MATH","size":139700,"glyphIds":[12,34],"xs":[0,500],"ys":[0,-10],"paint":{"type":"run"}},""" +
            """{"type":"shape","x":10,"y":-300,"geometry":{"type":"rect","width":980,"height":40},"fill":{"type":"solid","argb":-16776961},"fillRule":"NON_ZERO","stroke":null},""" +
            """{"type":"group","transform":{"sx":1.0,"ky":0.0,"kx":0.25,"sy":1.0,"tx":5,"ty":-5},""" +
            """"clip":{"commands":[{"type":"moveTo","x":0,"y":0},{"type":"lineTo","x":10,"y":0},""" +
            """{"type":"cubicTo","x1":1,"y1":2,"x2":3,"y2":4,"x3":5,"y3":6},{"type":"close"}]},""" +
            """"items":[{"type":"shape","x":0,"y":0,"geometry":{"type":"line","dx":100,"dy":0},"fill":null,"fillRule":"EVEN_ODD",""" +
            """"stroke":{"paint":{"type":"run"},"thickness":30,"cap":"BUTT","join":"MITER","miterLimit":4.0,"dash":[10,20],"dashPhase":5}}]}],""" +
            """"key":{"sourceDigest":"$sourceDigestOfXSquared","display":"INLINE","fontSizeHalfPoints":22,"fontDigest":"f0f0","engineVersion":"typst 0.15.1"}}"""

    private fun formulaRun(piece: FormulaPiece, id: String = "run-f") =
        Run(id = RunId(id), text = "\uFFFC", format = format, formula = piece)

    @Test
    fun `텍스트 Run 은 formula 키 없이 4_0 과 같은 형상으로 쓰인다`() {
        val run = Run(id = RunId("run-t"), text = "abc", format = format, formula = null)

        assertThat(json.encodeToString(Run.serializer(), run))
            .isEqualTo("""{"id":"run-t","text":"abc","format":$formatJson}""")
    }

    @Test
    fun `수식 Run 은 formula 키에 소스 · 표시 형식 · 결과 전 필드를 싣는다`() {
        val run = formulaRun(FormulaPiece("x^2", FormulaDisplay.INLINE, layout()))

        assertThat(json.encodeToString(Run.serializer(), run)).isEqualTo(
            """{"id":"run-f","text":"$fc","format":$formatJson,""" +
                """"formula":{"source":"x^2","display":"INLINE","layout":$layoutJson}}"""
        )
    }

    @Test
    fun `수식 Run 리터럴 JSON 을 읽으면 결과 전 필드가 그대로다`() {
        val decoded = json.decodeFromString(
            Run.serializer(),
            """{"id":"run-f","text":"$fc","format":$formatJson,""" +
                """"formula":{"source":"x^2","display":"INLINE","layout":$layoutJson}}"""
        )

        assertThat(decoded.formula).isEqualTo(FormulaPiece("x^2", FormulaDisplay.INLINE, layout()))
        assertThat(decoded.text).isEqualTo("\uFFFC")
        assertThat(decoded.format).isEqualTo(format)
    }

    @Test
    fun `결과 없는 수식 조각은 layout null 로 쓰이고 읽힌다`() {
        val run = formulaRun(FormulaPiece("x^2", FormulaDisplay.INLINE, null))
        val expected = """{"id":"run-f","text":"$fc","format":$formatJson,"formula":{"source":"x^2","display":"INLINE","layout":null}}"""

        assertThat(json.encodeToString(Run.serializer(), run)).isEqualTo(expected)
        assertThat(json.decodeFromString(Run.serializer(), expected).formula)
            .isEqualTo(FormulaPiece("x^2", FormulaDisplay.INLINE, null))
    }

    @Test
    fun `formula 키가 없는 구 문서 Run 은 텍스트 Run 으로 읽힌다`() {
        val decoded = json.decodeFromString(Run.serializer(), """{"id":"run-old","text":"abc","format":$formatJson}""")

        assertThat(decoded.formula).isNull()
        assertThat(decoded.text).isEqualTo("abc")
    }

    @Test
    fun `텍스트 Run 안의 U+FFFC 는 왕복 뒤에도 수식이 아니다`() {
        val run = Run(id = RunId("run-p"), text = "a\uFFFCb", format = format, formula = null)

        val roundTripped = json.decodeFromString(Run.serializer(), json.encodeToString(Run.serializer(), run))

        assertThat(roundTripped.isFormula).isFalse()
        assertThat(roundTripped.text).isEqualTo("a\uFFFCb")
    }

    @Test
    fun `수식 Run 의 텍스트가 U+FFFC 1 자가 아니면 I-R3 위반이다`() {
        val piece = FormulaPiece("x", FormulaDisplay.INLINE, null)

        val constructed = assertThrows(DomainInvariantViolation::class.java) {
            Run(id = RunId("bad"), text = "ab", format = format, formula = piece)
        }
        assertThat(constructed.invariantId).isEqualTo("I-R3")

        val decoded = assertThrows(DomainInvariantViolation::class.java) {
            json.decodeFromString(
                Run.serializer(),
                """{"id":"bad","text":"","format":$formatJson,"formula":{"source":"x","display":"INLINE","layout":null}}"""
            )
        }
        assertThat(decoded.invariantId).isEqualTo("I-R3")
    }

    @Test
    fun `소스 digest 는 UTF-8 SHA-256 소문자 16 진이다`() {
        assertThat(FormulaDigests.sourceDigest("x^2")).isEqualTo(sourceDigestOfXSquared)
    }

    @Test
    fun `엔진 판만 다른 결과는 유효하다`() {
        val piece = FormulaPiece("x^2", FormulaDisplay.INLINE, layout(key(engine = "typst 9.9.9")))

        assertThat(piece.validLayout(22) { fontDigest }).isNotNull()
    }

    @Test
    fun `소스 · 표시 형식 · 크기 · 폰트 digest 가 어긋난 결과는 무효다`() {
        val stale = listOf(
            FormulaPiece("x^3", FormulaDisplay.INLINE, layout()),
            FormulaPiece("x^2", FormulaDisplay.BLOCK, layout()),
        )
        stale.forEach { assertThat(it.validLayout(22) { fontDigest }).isNull() }

        val piece = FormulaPiece("x^2", FormulaDisplay.INLINE, layout())
        assertThat(piece.validLayout(24) { fontDigest }).isNull()
        assertThat(piece.validLayout(22) { "other" }).isNull()
        assertThat(piece.validLayout(22) { fontDigest }).isNotNull()
    }

    @Test
    fun `결과가 없으면 폰트 digest 를 읽지 않는다`() {
        var asked = 0
        val piece = FormulaPiece("x^2", FormulaDisplay.INLINE, null)

        assertThat(piece.validLayout(22) { asked++; fontDigest }).isNull()
        assertThat(asked).isEqualTo(0)
    }

    @Test
    fun `수식 Run 은 통째로만 자를 수 있고 서식 교체는 수식 조각을 잇는다`() {
        val run = formulaRun(FormulaPiece("x^2", FormulaDisplay.INLINE, null))

        assertThat(run.slice(0, 1, RunId("copy")).formula).isEqualTo(run.formula)
        assertThrows(IllegalArgumentException::class.java) { run.slice(0, 0) }
        assertThat(run.withFormat(TextFormat(fontSize = 30)).formula).isEqualTo(run.formula)
    }
}
