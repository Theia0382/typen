package com.starpiece.typen.renderbaseline

import com.starpiece.typen.core.document.FormulaLayoutFill
import com.starpiece.typen.core.document.body.ImageLod
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.starpiece.typen.core.document.formula.FormulaTypesetter
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.geometry.bottomLeft
import com.starpiece.typen.core.document.geometry.bottomRight
import com.starpiece.typen.core.document.geometry.topLeft
import com.starpiece.typen.core.document.geometry.topRight
import com.starpiece.typen.core.document.image.ImageCrop
import com.starpiece.typen.core.document.image.ImageStyle
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.FontFamily
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.StackingTier
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.model.TextAlignment
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.shape.FillStyle
import com.starpiece.typen.core.document.shape.FillType
import com.starpiece.typen.core.document.shape.LineCap
import com.starpiece.typen.core.document.shape.LineDash
import com.starpiece.typen.core.document.shape.LineJoin
import com.starpiece.typen.core.document.shape.LineStyle
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.stroke.StrokePoint
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.core.document.testing.TestImageLodEncoder
import com.starpiece.typen.core.document.testing.TestMedia
import com.starpiece.typen.core.document.testing.testCreateStroke
import com.starpiece.typen.core.document.testing.testImage
import com.starpiece.typen.core.document.testing.testMedia
import com.starpiece.typen.data.serializer.typen.TypenDocumentSerializer
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * 기준 문서를 조립해 [target] 에 쓴다. 기준 문서를 다시 쓰는 실행([RenderBaselineUpdate.DOCUMENT])만 부른다 — 비교의 정본은
 * 이 코드가 아니라 저장소에 커밋한 파일이다.
 *
 * 쪽 구성 — 1 쪽(A4 세로): 글자 · 문단 서식과 수식, 썸네일에도 모든 종류가 나오도록 도형 · 이미지 · 획 하나씩. 텍스트가 넘쳐
 * 2 쪽이 생긴다. 3 쪽(A5 가로): 도형. 4 쪽(160 mm 정사각형): 이미지와 획.
 *
 * 글자는 내장 폰트에 있는 것만 쓴다 — 없는 글자는 호스트의 대체 폰트로 그려져 기기와 달라진다. 문단의 왼쪽 · 오른쪽
 * 들여쓰기는 레이아웃이 읽지 않는 값이라 싣지 않는다.
 *
 * @param typesetter 수식을 조판할 실제 엔진 — 결과를 문서에 담아 두면 비교는 엔진 없이 그린다
 * @param fonts [typesetter] 와 같은 폰트의 정체
 */
internal fun writeRenderBaselineDocument(target: File, typesetter: FormulaTypesetter, fonts: FormulaFontIdentity) {
    val photo = testMedia("media/img-render-baseline.png", File(RenderBaselineFiles.source, "photo.png").readBytes())
    val photoLod = ImageLod.Encoded(MediaBytes(File(RenderBaselineFiles.source, "photo-lod.webp").readBytes()), 128, 96)
    val document = Document(
        id = DocumentId.generate(),
        pages = listOf(textPage(photo, photoLod), shapePage(), imageAndStrokePage(photo, photoLod)),
        metadata = null,
    )
    val filled = FormulaLayoutFill.fillInvalid(document, typesetter, fonts)
    target.outputStream().use { TypenDocumentSerializer(TestImageLodEncoder).serialize(filled, TestBodies.store, it) }
}

private const val MM = 36_000L

private const val BLACK = 0xFF000000.toInt()
private const val RED = 0xFFD32F2F.toInt()
private const val BLUE = 0xFF1565C0.toInt()
private const val GREEN = 0xFF2E7D32.toInt()
private const val ORANGE = 0xFFFFA726.toInt()
private const val HIGHLIGHT = 0xFFFFEB3B.toInt()

// ── 1 쪽: 텍스트 ─────────────────────────────────────────────────────────────

private fun textPage(photo: TestMedia, photoLod: ImageLod): PermanentPage {
    val body = TextFormat(fontSize = 22)
    val paragraphs = buildList {
        add(paragraph(text("렌더 기준 문서 Render baseline 2026", TextFormat(fontSize = 40, bold = true))))
        for (family in FontFamily.entries) {
            val base = body.copy(fontFamily = family)
            add(
                paragraph(
                    text("보통 Regular 0123 ", base),
                    text("굵게 Bold ", base.copy(bold = true)),
                    text("기울임 Italic ", base.copy(italic = true)),
                    text("밑줄 Underline ", base.copy(underline = true, color = BLUE)),
                    text("취소선 Strike ", base.copy(strikethrough = true, color = RED)),
                    text("모두 All", base.copy(bold = true, italic = true, underline = true, strikethrough = true, color = GREEN)),
                )
            )
        }
        add(paragraph(text("작은 글자 8 pt ", body.copy(fontSize = 16)), text("큰 글자 28 pt", body.copy(fontSize = 56))))
        for (alignment in TextAlignment.entries) {
            add(paragraph(text("$alignment — $LONG_TEXT", body), format = ParagraphFormat(alignment = alignment, spaceAfter = 2 * MM)))
        }
        add(
            paragraph(
                text(LONG_TEXT, body),
                format = ParagraphFormat(firstLineIndent = 8 * MM, lineSpacing = 1.5f, spaceBefore = 3 * MM),
            )
        )
        add(paragraph(text(LONG_TEXT, body), format = ParagraphFormat(firstLineIndent = -8 * MM, lineSpacing = 2f)))
        add(
            paragraph(
                text("원의 넓이는 ", body), formula("pi r^2", FormulaDisplay.INLINE, body),
                text(" 이고 빗변은 ", body), formula("sqrt(a^2 + b^2)", FormulaDisplay.INLINE, body.copy(color = BLUE)),
                text(" 이다. 분수 ", body), formula("frac(1, 1 + frac(1, x))", FormulaDisplay.INLINE, body),
                text(" 와 한글 수식 ", body), formula("\"속력\" = frac(\"거리\", \"시간\")", FormulaDisplay.INLINE, body),
                text(".", body),
            )
        )
        add(
            paragraph(
                formula("sum_(k=1)^n k = frac(n(n+1), 2)", FormulaDisplay.BLOCK, body.copy(fontSize = 28)),
                format = ParagraphFormat(alignment = TextAlignment.CENTER),
            )
        )
        add(
            paragraph(
                formula("mat(1, 2; 3, 4) vec(x, y) = integral_0^1 #text(red)[\$f(t)\$] dif t", FormulaDisplay.BLOCK, body),
                format = ParagraphFormat(alignment = TextAlignment.CENTER),
            )
        )
        repeat(10) { add(paragraph(text("${it + 1}. $LONG_TEXT", body), format = ParagraphFormat(spaceAfter = 2 * MM))) }
    }
    return PermanentPage(
        id = PageId.generate(),
        pageSettings = PageSettings(PageSize.A4, PageMargins(20 * MM, 20 * MM, 20 * MM, 20 * MM)),
        overlays = listOf(
            shape(ShapeType.ELLIPSE, box(120, 55, 60, 30), LineStyle(color = RED, width = 3f), FillStyle(FillType.SOLID, ORANGE, 90)),
            image(photo, photoLod, box(150, 235, 40, 30), rotation = 8f),
            wave(PenType.PRESSURE_PEN, BLUE, width = 3f, left = 30, top = 250, length = 90, amplitude = 6),
        ),
        flow = TextFlow(paragraphs),
    )
}

private const val LONG_TEXT =
    "문단은 폭에 맞춰 줄이 나뉘고 넘치면 다음 쪽으로 이어진다. Each paragraph wraps to the content width and flows to the next page."

// ── 3 쪽: 도형 ───────────────────────────────────────────────────────────────

private fun shapePage(): PermanentPage {
    val solid = { color: Int, alpha: Int -> FillStyle(FillType.SOLID, color, alpha) }
    val none = FillStyle(FillType.NONE)
    return PermanentPage(
        id = PageId.generate(),
        pageSettings = PageSettings(PageSize.A5.transposed(), PageMargins(15 * MM, 15 * MM, 15 * MM, 15 * MM)),
        overlays = listOf(
            shape(ShapeType.RECTANGLE, box(15, 26, 45, 28), LineStyle(BLACK, 4f, LineDash.SOLID, LineCap.BUTT, LineJoin.MITER), solid(ORANGE, 255)),
            shape(ShapeType.RECTANGLE, box(45, 38, 45, 28), LineStyle(BLUE, 5f, LineDash.DASH, LineCap.SQUARE, LineJoin.BEVEL), solid(GREEN, 110), 17.3f),
            shape(ShapeType.ELLIPSE, box(105, 20, 50, 32), LineStyle(RED, 3f, LineDash.DOT), none),
            shape(ShapeType.ELLIPSE, box(140, 33, 55, 28), LineStyle(BLACK, 2f, LineDash.DASH_DOT), solid(BLUE, 80), -32f),
            shape(ShapeType.LINE, box(15, 80, 60, 18), LineStyle(GREEN, 6f, LineDash.DASH, LineCap.BUTT), none),
            shape(ShapeType.LINE, box(82, 76, 38, 22), LineStyle(RED, 6f, LineDash.DOT, LineCap.ROUND), none, 25f),
            shape(ShapeType.ARROW, box(135, 78, 55, 18), LineStyle(BLACK, 4f), none),
            shape(ShapeType.ARROW, box(15, 110, 45, 22), LineStyle(BLUE, 3f, LineDash.DASH), none, 40f),
            shape(ShapeType.POLYGON, box(75, 110, 45, 28), LineStyle(BLACK, 5f, LineDash.SOLID, LineCap.ROUND, LineJoin.MITER), solid(ORANGE, 160)),
            shape(ShapeType.TEXT_BOX, box(135, 110, 55, 26), LineStyle(RED, 1f), none),
        ),
        flow = TextFlow(listOf(paragraph(text("도형 Shapes", TextFormat(fontSize = 24))))),
    )
}

// ── 4 쪽: 이미지 · 획 ────────────────────────────────────────────────────────

private fun imageAndStrokePage(photo: TestMedia, photoLod: ImageLod): PermanentPage = PermanentPage(
    id = PageId.generate(),
    pageSettings = PageSettings(PageSize(160 * MM, 160 * MM), PageMargins(12 * MM, 12 * MM, 12 * MM, 12 * MM)),
    overlays = listOf(
        image(photo, photoLod, box(12, 26, 48, 36)),
        image(photo, photoLod, box(72, 28, 48, 36), rotation = 23.7f, style = ImageStyle(border = LineStyle(RED, 3f, LineDash.DASH))),
        // 기운 crop — 네 꼭짓점 (0.2, 0.15) · (0.8, 0.25) · (0.1, 0.75) · (0.7, 0.85)가 모두 원본 안
        image(
            photo, photoLod, box(20, 88, 60, 40),
            style = ImageStyle(crop = ImageCrop(left = 0.2f, top = 0.15f, right = 0.8f, bottom = 0.75f, topRightDy = 0.1f, bottomLeftDx = -0.1f)),
        ),
        shape(ShapeType.RECTANGLE, box(60, 95, 50, 40), LineStyle(BLUE, 3f), FillStyle(FillType.SOLID, ORANGE, 130)),
        image(photo, photoLod, box(95, 110, 50, 30), style = ImageStyle(border = LineStyle(BLACK, 2f), crop = ImageCrop(0.25f, 0.25f, 0.75f, 0.75f))),
        wave(PenType.PRESSURE_PEN, BLACK, width = 4f, left = 15, top = 44, length = 125, amplitude = 9),
        wave(PenType.PEN, RED, width = 3f, left = 15, top = 76, length = 125, amplitude = 7),
        wave(PenType.HIGHLIGHTER, HIGHLIGHT, width = 14f, left = 15, top = 105, length = 125, amplitude = 5),
        wave(PenType.PRESSURE_PEN, GREEN, width = 8f, left = 25, top = 140, length = 60, amplitude = 6),
    ),
    flow = TextFlow(listOf(paragraph(text("이미지 · 획 Images and strokes", TextFormat(fontSize = 24))))),
)

// ── 조각 ────────────────────────────────────────────────────────────────────

private fun paragraph(vararg runs: Run, format: ParagraphFormat = ParagraphFormat()) =
    Paragraph(ParagraphId.generate(), format, runs.toList())

private fun text(text: String, format: TextFormat) = Run(RunId.generate(), text, format, formula = null)

private fun formula(source: String, display: FormulaDisplay, format: TextFormat) =
    Run(RunId.generate(), Run.FORMULA_CHAR.toString(), format, FormulaPiece(source, display, layout = null))

/** 왼쪽 위와 크기를 mm 로 준 사각형. */
private fun box(left: Long, top: Long, width: Long, height: Long) =
    RectEMU(left * MM, top * MM, (left + width) * MM, (top + height) * MM)

private fun shape(type: ShapeType, bounds: RectEMU, line: LineStyle, fill: FillStyle, rotation: Float = 0f): PageElement = ShapeElement(
    id = ElementId.generate(),
    bounds = bounds,
    zOrder = StackingTier.GRAPHICS.zOrder,
    shapeType = type,
    geometry = when (type) {
        ShapeType.LINE, ShapeType.RECTANGLE, ShapeType.ELLIPSE, ShapeType.ARROW, ShapeType.TEXT_BOX ->
            type.createGeometry(bounds.topLeft, bounds.bottomRight)
        // 오목한 다섯 꼭짓점 — 연결 모양이 안 · 밖 모서리에서 함께 보인다
        ShapeType.POLYGON -> ShapeGeometry(
            listOf(
                bounds.bottomLeft,
                PointEMU(bounds.left + bounds.width / 4, bounds.top),
                PointEMU(bounds.centerX, bounds.centerY),
                bounds.topRight,
                bounds.bottomRight,
            )
        )
    },
    style = ShapeStyle(line, fill),
    transform = ElementTransform(rotation = rotation),
)

private fun image(
    photo: TestMedia, lod: ImageLod, bounds: RectEMU, rotation: Float = 0f, style: ImageStyle = ImageStyle.DEFAULT,
): ImageElement = testImage(
    id = ElementId.generate(),
    bounds = bounds,
    zOrder = StackingTier.GRAPHICS.zOrder,
    media = photo,
    mimeType = "image/png",
    transform = ElementTransform(rotation = rotation),
    style = style,
    lod = lod,
)

/** 필압이 0.2 ~ 1.0 으로 변하는 물결 획. 자리 · 길이는 mm, [width] 는 pt. */
private fun wave(pen: PenType, color: Int, width: Float, left: Long, top: Long, length: Long, amplitude: Long): StrokeElement {
    val steps = 80
    val points = (0..steps).map { step ->
        val t = step.toDouble() / steps
        StrokePoint(
            x = left * MM + (length * MM * t).toLong(),
            y = top * MM + (amplitude * MM * sin(t * 6 * PI)).toLong(),
            pressure = (0.6 + 0.4 * sin(t * 4 * PI)).toFloat(),
            timestamp = step * 8L,
        )
    }
    return testCreateStroke(points, pen, color, width)
}
