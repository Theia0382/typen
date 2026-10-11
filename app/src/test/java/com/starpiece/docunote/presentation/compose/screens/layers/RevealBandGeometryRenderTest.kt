package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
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
import com.starpiece.docunote.domain.editor.computeRevealTarget
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.resolveRevealGeometry
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.testImage
import com.starpiece.docunote.TestBodies

/**
 * element 종류별 되돌림 강조 형상의 recording Canvas 가드.
 *
 * 실 [revealBandShapes] → [buildRevealDrawItems] → [drawRevealHighlightContent] 를
 * `mockk<Canvas>(relaxed = true)` 로 직접 구동한다(replica 아님 — 선례
 * [ElementLayerOwnerPageTopRenderTest]). `Paint` 는 mock 이 아니라 실 인스턴스를 쓰고(Robolectric
 * shadow), 각 leg 이 단일 element 입력이라 draw 호출도 정확히 1 회이므로 호출 직후 read-back 한
 * 필드값이 그 호출이 설정한 값과 항상 같다(재사용-mutable 오염 없음). 실 [ShapeRendererImpl] 로 도는
 * L-A0·L-A1 은 예외다 — ARROW 는 선과 화살촉 두 번 그려지고 렌더러가 풀링 `Paint`·캐시 `Path` 를
 * 재사용하므로, `drawPath` 호출 시점에 `Path` 사본과 두께를 뜬다.
 *
 * dpi 는 72f 로 고정한다 — `CoordinateSystem.emuToPixel`/`pointToPixel` 이 `emu / 12,700`·pt 항등이
 * 되어 기대값이 손계산 리터럴로 닫힌다. `positionCalculator` 는 dpi=72 를 그대로 갖는
 * fake([FixedDpiPositionCalculator] — rect·quad 변환이 소비하는 것은 `getDPI()` 뿐이다). fake 는 실
 * 구현체의 음수 EMU 거부를 재현하지 않으므로, owner page 밖 돌출(음수 page-local) 축은 L-S8 이 실
 * [PositionCalculatorImpl] 로 따로 판별한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class RevealBandGeometryRenderTest : BaseTest() {

    private val dpi = 72f
    private val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = TestBodies.store)
    private val positionCalculator = FixedDpiPositionCalculator(dpi)

    private val pageId = PageId.generate()
    private val ownerTopPx = 500f
    private val page = PermanentPage(
        id = pageId,
        pageSettings = pageSettings(),
        overlays = emptyList(),
        flow = TextFlow(listOf(paragraph("Body"))),
        ephemeralPageIds = emptyList()
    )
    private val pageViewports = listOf(PageViewport(page, PointPx(0f, ownerTopPx)))

    /** 피크 alpha 0x4C(=76) — factor 스케일이 손계산으로 닫히도록 alpha 를 고정한 리터럴. */
    private val peakArgb = 0x4C112233

    private fun pageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    private fun paragraph(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    private fun strokeAt(
        bounds: RectEMU,
        penType: PenType = PenType.PEN,
        baseWidth: Float = 2f
    ): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        penType = penType,
        color = 0xFF000000.toInt(),
        baseWidth = baseWidth,
        points = listOf(
            StrokePoint(x = bounds.left, y = bounds.top, pressure = 0.5f),
            StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 0.5f)
        )
    )

    /**
     * `RECTANGLE`(`minVertices = 2`) 기본 — 2 꼭짓점으로 유효 도형이 된다. [shapeType] 을
     * `POLYGON`(`minVertices = 3`)으로 바꾸면 같은 2 꼭짓점이 `validate()` 미달이 되어 형상
     * 분류가 [RevealBandShape.Rect] 폴백으로 떨어진다(L-S6b — `.dnote` 역직렬화로만 도달
     * 가능한 정의역, `ShapeElement.init` 은 `validate()` 를 검사하지 않는다).
     */
    private fun rectangleShape(
        bounds: RectEMU,
        lineStyle: LineStyle = LineStyle(),
        shapeType: ShapeType = ShapeType.RECTANGLE,
        transform: ElementTransform = ElementTransform.IDENTITY
    ): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        shapeType = shapeType,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))
        ),
        style = ShapeStyle(lineStyle = lineStyle),
        transform = transform
    )

    /**
     * ARROW(기본, `minVertices = 2`) 기하 — 끝점이 시작점과 수평(y 불변)이라 화살촉 머리 bounds 를
     * 손계산으로 닫을 수 있다. vertex 는 y=0 로 수평이라 geometry bounds 의 높이는 0 이지만 `bounds` 는
     * 높이 `1L` 로 둔다 — I-PE1(폭·높이 > 0)을 만족하는 최소값이고, geometry bounds 와의 차 1 EMU 는
     * I-SE1 허용오차(`RectEMU.EPSILON`) 안이다. vertex 를 `bounds` 에서 유도하지 않는다([rectangleShape]
     * 와 달리 화살촉 각도가 vertex 에서 직접 나오므로 수평을 그대로 지켜야 한다).
     */
    private fun arrowShape(
        lineStyle: LineStyle = LineStyle(),
        shapeType: ShapeType = ShapeType.ARROW
    ): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(left = 0L, top = 0L, right = 1_270_000L, bottom = 1L),
        zOrder = 0,
        shapeType = shapeType,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(0L, 0L), PointEMU(1_270_000L, 0L))
        ),
        style = ShapeStyle(lineStyle = lineStyle)
    )

    private fun imageAt(bounds: RectEMU, transform: ElementTransform): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png",
        transform = transform
    )

    // =================================================================================
    // L-S4 · L-S5 — seam(현행 Rect 채움 거동, GREEN-on-arrival)
    // =================================================================================

    @Test
    fun `L-S4 Rect band 는 drawRect 로 그려지고 좌표는 손계산 리터럴과 일치`() {
        val rect = RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L)
        val band = RevealHighlightBand(pageId, listOf(RevealBandShape.Rect(rect)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(
            canvas = canvas,
            items = items,
            factor = 1f,
            peakArgb = peakArgb,
            paint = Paint(),
            shapeRenderer = null,
            mediaContext = mediaContext
        )

        // dpi 72 → emu / 12,700. rect = (0,0,127_000,254_000) → (0,0,10,20)px, ownerTopPx 가산.
        verify(exactly = 1) {
            canvas.drawRect(0f, 0f + ownerTopPx, 10f, 20f + ownerTopPx, any())
        }
        verify(exactly = 0) { canvas.drawPath(any(), any()) }
    }

    @Test
    fun `L-S5 factor 가 0 이면 아무것도 그리지 않고, 0 초과면 alpha 가 factor 로 스케일된다`() {
        val rect = RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L)
        val band = RevealHighlightBand(pageId, listOf(RevealBandShape.Rect(rect)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val zeroCanvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(zeroCanvas, items, factor = 0f, peakArgb, Paint(), null, mediaContext)
        verify(exactly = 0) { zeroCanvas.drawRect(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { zeroCanvas.drawPath(any(), any()) }

        val paint = Paint()
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 0.5f, peakArgb, paint, null, mediaContext)
        // peakArgb 알파 0x4C(76) × 0.5 = 38.0 → toInt() = 38 (절사, 반올림 아님).
        assertThat(paint.alpha).isEqualTo(38)
    }

    @Test
    fun `L-S5b 획 경로 alpha 도 factor 로 스케일된다`() {
        val stroke = strokeAt(RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 100_000L))
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(stroke)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val paint = Paint()
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 0.5f, peakArgb, paint, null, mediaContext)

        assertThat(paint.alpha).isEqualTo(38)
    }

    @Test
    fun `L-S5c 도형 강조 스타일 사본의 fillStyle alpha 도 factor 로 스케일된다`() {
        val shape = rectangleShape(RectEMU(left = 0L, top = 0L, right = 200_000L, bottom = 200_000L))
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(shape)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val elementSlot = slot<ShapeElement>()
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 0.5f, peakArgb, Paint(), shapeRenderer, mediaContext)

        verify(exactly = 1) { shapeRenderer.render(canvas, capture(elementSlot), mediaContext, 6f) }
        assertThat(elementSlot.captured.style.fillStyle.alpha).isEqualTo(38)
    }

    // =================================================================================
    // L-S0~L-S3 — 종류별 형상 가드(구현 전 RED, 구현 후 GREEN)
    // =================================================================================

    /**
     * L-S0 — 산출([computeRevealTarget])→해상([resolveRevealGeometry])→draw 본체
     * ([drawRevealHighlightContent]) 실 사슬. 2 번째 page 에 있던 PEN 획이 되돌림으로
     * 사라지는 시나리오 — 종류별 형상이 구현되지 않은 seam 에서는 `drawRect` 로,
     * 구현 후에는 `drawPath` 로 그려진다.
     */
    @Test
    fun `L-S0 산출에서 draw 본체까지 사슬 — 획 삭제 되돌림은 drawPath 로 그려진다`() {
        val firstPage = PermanentPage(
            id = PageId.generate(), pageSettings = pageSettings(), overlays = emptyList(),
            flow = TextFlow(listOf(paragraph("First"))), ephemeralPageIds = emptyList()
        )
        val secondPageId = PageId.generate()
        val secondFlow = TextFlow(listOf(paragraph("Second")))
        val stroke = strokeAt(RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 100_000L))
        val beforeSecond = PermanentPage(
            id = secondPageId, pageSettings = pageSettings(), overlays = listOf(stroke),
            flow = secondFlow, ephemeralPageIds = emptyList()
        )
        val afterSecond = PermanentPage(
            id = secondPageId, pageSettings = pageSettings(), overlays = emptyList(),
            flow = secondFlow, ephemeralPageIds = emptyList()
        )
        val before = Document(id = DocumentId.generate(), pages = listOf(firstPage, beforeSecond), metadata = null)
        val after = Document(id = DocumentId.generate(), pages = listOf(firstPage, afterSecond), metadata = null)

        val target = computeRevealTarget(before, after)
        assertThat(target).isNotNull()

        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default()
        )
        val geometry = resolveRevealGeometry(target!!, after, engine)
        assertThat(geometry).isNotNull()

        val ownerSecondTopPx = 700_000f
        val viewports = listOf(
            PageViewport(firstPage, PointPx.ORIGIN),
            PageViewport(afterSecond, PointPx(0f, ownerSecondTopPx))
        )
        val items = buildRevealDrawItems(geometry!!.bands, viewports, positionCalculator, dpi, bodies = TestBodies.store)

        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), null, mediaContext)

        verify(exactly = 1) { canvas.translate(0f, ownerSecondTopPx) }
        verify(exactly = 1) { canvas.drawPath(any(), any()) }
        verify(exactly = 0) { canvas.drawRect(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `L-S1 PEN 획은 잉크 폭 플러스 여유 폭으로 drawPath 된다`() {
        val stroke = strokeAt(
            RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 100_000L),
            penType = PenType.PEN,
            baseWidth = 2f
        )
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(stroke)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val paint = Paint()
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, paint, null, mediaContext)

        verify(exactly = 1) { canvas.translate(0f, ownerTopPx) }
        verify(exactly = 1) { canvas.drawPath(any(), any()) }
        verify(exactly = 0) { canvas.drawRect(any(), any(), any(), any(), any()) }
        // 손계산: PEN 폭배율 1 × baseWidth 2pt + 여유 6pt = 8pt, dpi 72 에서 8px.
        assertThat(paint.style).isEqualTo(Paint.Style.STROKE)
        assertThat(paint.strokeWidth).isEqualTo(8f)
    }

    /**
     * L-S1b — 획 글로우의 끝단·꺾임은 잉크와 같은 ROUND cap/join 이다. 확정 잉크는
     * `BrushPathBuilder.configureLivePaint` 가 PEN·HIGHLIGHTER 에 ROUND/ROUND 를 준다 — 글로우가
     * `Paint.reset()` 기본값(BUTT cap · MITER join)에 머물면 center path 끝점에서 잘려 잉크의 둥근
     * 끝(잉크 폭 절반)이 글로우 밖으로 튀어나오고, PRESSURE_PEN outline 의 모서리에는 miter 가시가
     * 돋는다. 세 잉크 종류 전부를 판별한다.
     */
    @Test
    fun `L-S1b 획 글로우는 잉크와 같은 ROUND cap·join 으로 끝단까지 감싼다`() {
        listOf(PenType.PEN, PenType.HIGHLIGHTER, PenType.PRESSURE_PEN).forEach { penType ->
            val stroke = strokeAt(
                RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 100_000L),
                penType = penType
            )
            val band = RevealHighlightBand(pageId, revealBandShapes(listOf(stroke)))
            val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

            val paint = Paint()
            val canvas = mockk<Canvas>(relaxed = true)
            drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, paint, null, mediaContext)

            verify(exactly = 1) { canvas.drawPath(any(), any()) }
            assertThat(paint.strokeCap).isEqualTo(Paint.Cap.ROUND)
            assertThat(paint.strokeJoin).isEqualTo(Paint.Join.ROUND)
        }
    }

    @Test
    fun `L-S2 RECTANGLE 도형은 shapeRenderer 위임으로 강조 스타일 사본이 그려진다`() {
        val shape = rectangleShape(
            RectEMU(left = 0L, top = 0L, right = 200_000L, bottom = 200_000L),
            lineStyle = LineStyle(width = 2f, dashPattern = LineDash.DASH)
        )
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(shape)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val elementSlot = slot<ShapeElement>()
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), shapeRenderer, mediaContext)

        verify(exactly = 1) { shapeRenderer.render(canvas, capture(elementSlot), mediaContext, 6f) }
        verify(exactly = 0) { canvas.drawPath(any(), any()) }
        verify(exactly = 0) { canvas.drawRect(any(), any(), any(), any(), any()) }

        val captured = elementSlot.captured
        // ElementId 는 value class — 박싱된 wrapper 인스턴스는 접근마다 새로 만들어질 수 있어
        // isSameInstanceAs 는 이 타입에 맞지 않는다(Truth 가 그 사실을 직접 경고한다). 값(raw
        // UUID 문자열) 동일성으로 원본 id 가 그대로 전달됐음을 확인한다.
        assertThat(captured.id).isEqualTo(shape.id)
        assertThat(captured.bounds).isSameInstanceAs(shape.bounds)
        assertThat(captured.geometry).isSameInstanceAs(shape.geometry)
        assertThat(captured.transform).isSameInstanceAs(shape.transform)
        // 스타일 사본의 폭은 원본(2pt) 그대로다. 여유 6pt 는 위 verify 의 4번째 인자로 렌더러에
        // 전달되고, 그려진 두께(2 + 6 = 8pt)는 실 렌더러로 도는 L-A0·L-A1 과
        // ShapeRendererImplStrokeWidthMarginTest 가 검증한다. dashPattern 은 강조에서 SOLID 강제.
        assertThat(captured.style.lineStyle.width).isEqualTo(2f)
        assertThat(captured.style.lineStyle.dashPattern).isEqualTo(LineDash.SOLID)
        assertThat(captured.style.fillStyle.type).isEqualTo(FillType.SOLID)
        // 손계산: factor 1 → 알파 76(0x4C) 그대로 — 선·채움 색은 peakArgb 자체, fillStyle.alpha 는 76
        // (`configureFillPaint` 가 color 뒤 alpha 를 이 필드로 덮어쓰므로 알파의 권위는 이 값이다).
        assertThat(captured.style.lineStyle.color).isEqualTo(0x4C112233)
        assertThat(captured.style.fillStyle.color).isEqualTo(0x4C112233)
        assertThat(captured.style.fillStyle.alpha).isEqualTo(76)
    }

    @Test
    fun `L-S3 회전 이미지는 회전 사각형 quad 로 drawPath 된다`() {
        val image = imageAt(
            RectEMU(left = 1_000_000L, top = 2_000_000L, right = 3_000_000L, bottom = 5_000_000L),
            transform = ElementTransform(rotation = 90f)
        )
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(image)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), shapeRenderer, mediaContext)

        verify(exactly = 1) { canvas.translate(0f, ownerTopPx) }
        verify(exactly = 1) { canvas.drawPath(any(), any()) }
        verify(exactly = 0) { shapeRenderer.render(any(), any(), any(), any()) }
        verify(exactly = 0) { canvas.drawRect(any(), any(), any(), any(), any()) }
    }

    /**
     * L-S3b — 이미지 quad 의 꼭짓점은 **회전이 적용된** 표시 꼭짓점이다. L-S3 은 draw 경로(drawPath·
     * translate)만 판별하므로 분류가 변환 이전 `bounds` 꼭짓점으로 퇴행해도 GREEN 이다 — 이 leg 이
     * 그 퇴행을 잡는다. 기대값은 손계산 리터럴이다: center (2_000_000, 3_500_000) 기준 반폭·반높이
     * (1_000_000, 1_500_000) 의 네 꼭짓점을 90° 회전((dx, dy) → (−dy, dx)), 둘레 순서(topLeft →
     * topRight → bottomRight → bottomLeft) 유지. 회전의 Double 경유 절단으로 ±1 EMU 를 허용한다
     * (판별 delta 는 10⁵ EMU 규모).
     */
    @Test
    fun `L-S3b 회전 이미지 quad 꼭짓점은 회전이 적용된 둘레 순서 리터럴`() {
        val image = imageAt(
            RectEMU(left = 1_000_000L, top = 2_000_000L, right = 3_000_000L, bottom = 5_000_000L),
            transform = ElementTransform(rotation = 90f)
        )

        val shape = revealBandShapes(listOf(image)).single()

        assertThat(shape).isInstanceOf(RevealBandShape.Quad::class.java)
        val corners = (shape as RevealBandShape.Quad).corners
        val expected = listOf(
            PointEMU(3_500_000L, 2_500_000L), // topLeft 회전 결과
            PointEMU(3_500_000L, 4_500_000L), // topRight 회전 결과
            PointEMU(500_000L, 4_500_000L),   // bottomRight 회전 결과
            PointEMU(500_000L, 2_500_000L)    // bottomLeft 회전 결과
        )
        assertThat(corners).hasSize(expected.size)
        expected.zip(corners).forEach { (e, a) ->
            assertThat(abs(a.x - e.x)).isAtMost(1L)
            assertThat(abs(a.y - e.y)).isAtMost(1L)
        }
    }

    // =================================================================================
    // L-S6 · L-S7 — 폴백 3종 · 글로우 폭 상수 회귀
    // =================================================================================

    @Test
    fun `L-S6a shapeRenderer 가 null 이면 도형도 폴백 사각형으로 그려진다`() {
        val shape = rectangleShape(RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L))
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(shape)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), null, mediaContext)

        verify(exactly = 1) { canvas.drawRect(0f, 0f + ownerTopPx, 10f, 20f + ownerTopPx, any()) }
        verify(exactly = 0) { canvas.drawPath(any(), any()) }
    }

    @Test
    fun `L-S6b POLYGON 최소 꼭짓점 미달 도형은 표시 rect 사각형으로 폴백한다`() {
        val bounds = RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L)
        val shape = rectangleShape(bounds, shapeType = ShapeType.POLYGON)
        // vertexCount=2 < ShapeType.POLYGON.minVertices(3) — validate() 가 false, 분류가 Rect 로 폴백.
        assertThat(shape.geometry.validate(shape.shapeType)).isFalse()

        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(shape)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), shapeRenderer, mediaContext)

        verify(exactly = 1) { canvas.drawRect(0f, 0f + ownerTopPx, 10f, 20f + ownerTopPx, any()) }
        verify(exactly = 0) { shapeRenderer.render(any(), any(), any(), any()) }
    }

    @Test
    fun `L-S6c ERASER 획은 path 산출이 없어 표시 rect 사각형으로 폴백한다`() {
        val bounds = RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L)
        val stroke = strokeAt(bounds, penType = PenType.ERASER)

        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(stroke)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), null, mediaContext)

        verify(exactly = 1) { canvas.drawRect(0f, 0f + ownerTopPx, 10f, 20f + ownerTopPx, any()) }
        verify(exactly = 0) { canvas.drawPath(any(), any()) }
    }

    @Test
    fun `L-S7 글로우 폭 상수는 REVEAL_GLOW_MARGIN_PT 6pt 단독 소유`() {
        assertThat(REVEAL_GLOW_MARGIN_PT).isEqualTo(6f)
        // 획 8f = baseWidth(2f) + 여유(6f) — 획은 draw 시점 in-place paint 갱신이라 두 값의 합이
        // strokeWidth 리터럴(L-S1)로 직접 드러난다. 도형은 원본 폭(예: 2f) + 렌더러 입력 6f 를
        // 렌더러가 두께로 합성한다(L-A0·L-A1 의 8.0, ShapeRendererImplStrokeWidthMarginTest) — 스타일
        // 사본은 원본 폭을 그대로 옮길 뿐이다(L-S2).
        assertThat(2f + REVEAL_GLOW_MARGIN_PT).isEqualTo(8f)
    }

    // =================================================================================
    // L-A0 · L-A1 — 실 ShapeRendererImpl 로 도는 ARROW 강조 화살촉 (mockk 아님)
    // =================================================================================
    //
    // mockk `ShapeRenderer` 로 도는 L-S2 등은 위임 인자(스타일 사본 · 여유 인자)만 관측하므로, 실
    // `ShapeRendererImpl` 의 선 폭 종속 기하(화살촉 길이 `lineStyle.width * ARROW_HEAD_LENGTH_MULTIPLIER`)
    // 가 강조에서도 원본 폭을 쓰는지는 판별하지 못한다. 본 절은 실 렌더러로 산출 → 분류 → draw 본체
    // 사슬 전체를 구동해 여유가 두께에만 더해지고 화살촉 길이는 원본 폭 기준인지를 판별한다 — 여유가
    // 스타일 사본의 폭에 합쳐지면 머리 길이가 4 배(높이 32px)가 되어 L-A1 이 RED 다.

    /**
     * L-A1 — 실 [ShapeRendererImpl] 로 그려지는 ARROW 강조의 화살촉은 여유가 두께에만 더해지고,
     * 화살촉 길이·폭은 **원본** 선 폭(`2f`) 기준이어야 한다(강조 사본이 폭을 가산해 버리면 화살촉이
     * 과대해진다). 기대값은 독립 리터럴 손계산 — 머리 길이 `2 × ARROW_HEAD_LENGTH_MULTIPLIER(4) = 8px`,
     * 두 날개가 ±30° 로 뻗어 높이 `8px`(`8·sin30°` 의 두 배), 폭 `8·cos30° = 6.9282px`, 오른쪽 끝은
     * 끝점 `x = 100px`(`1_270_000 EMU / 12_700`, dpi 72 항등) 그대로.
     */
    @Test
    fun `L-A1 실 렌더러로 그려지는 ARROW 강조 화살촉은 원본 선 폭 기준 길이를 갖는다`() {
        val shape = arrowShape(lineStyle = LineStyle(width = 2f))
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(shape)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val realRenderer = ShapeRendererImpl(dpi = dpi)
        val paths = mutableListOf<Path>()
        val strokeWidths = mutableListOf<Float>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawPath(any<Path>(), any()) } answers {
            // 선 경로는 캐시 인스턴스, 머리 경로는 호출마다 새 Path 라 호출 시점 사본을 뜬다.
            paths += Path(firstArg())
            strokeWidths += secondArg<Paint>().strokeWidth
        }

        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), realRenderer, mediaContext)

        // 선 + 화살촉 — ARROW 는 열린 도형이라 채움 없음.
        assertThat(paths).hasSize(2)
        assertThat(strokeWidths[0]).isWithin(1e-3f).of(8.0f)
        assertThat(strokeWidths[1]).isWithin(1e-3f).of(8.0f)

        val headBounds = RectF()
        paths[1].computeBounds(headBounds, true)
        assertThat(headBounds.height()).isWithin(1e-3f).of(8.0f)
        assertThat(headBounds.width()).isWithin(1e-3f).of(6.9282f)
        assertThat(headBounds.right).isWithin(1e-3f).of(100.0f)
    }

    /** L-A0 대조 — 같은 기하의 LINE 은 화살촉이 없어 drawPath 1 회, 두께는 L-A1 과 동일 8px. */
    @Test
    fun `L-A0 대조 — 같은 기하 LINE 은 drawPath 1 회 두께 8`() {
        val shape = arrowShape(lineStyle = LineStyle(width = 2f), shapeType = ShapeType.LINE)
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(shape)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val realRenderer = ShapeRendererImpl(dpi = dpi)
        val strokeWidths = mutableListOf<Float>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawPath(any<Path>(), any()) } answers {
            strokeWidths += secondArg<Paint>().strokeWidth
        }

        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), realRenderer, mediaContext)

        assertThat(strokeWidths).hasSize(1)
        assertThat(strokeWidths[0]).isWithin(1e-3f).of(8.0f)
    }

    // =================================================================================
    // L-S8 — owner page 밖(음수 page-local) 돌출 element — 실 PositionCalculator
    // =================================================================================
    //
    // element 는 이동·회전에 clamp 가 없어 owner page 밖으로 돌출할 수 있다(표시 기하가 음수
    // page-local EMU 가 된다). 실 [PositionCalculatorImpl.documentToScreenPixel] 은 음수 EMU 를
    // `IllegalArgumentException` 으로 거부하므로, 강조 변환이 그 경로를 타면 Layer 의 `remember` 에서
    // 예외가 난다. [FixedDpiPositionCalculator] 는 그 전제를 재현하지 않으므로 이 절만 실 구현체를
    // 쓴다(density 0.45 → dpi 72 — 전제로 단언).

    /** L-S8a — 회전으로 page 왼쪽 밖까지 돌출한 이미지 quad. */
    @Test
    fun `L-S8a page 왼쪽 밖으로 회전 돌출한 이미지 quad 는 실 PositionCalculator 로도 예외 없이 그려진다`() {
        val realPositionCalculator = PositionCalculatorImpl(screenDensity = 0.45f)
        assertThat(realPositionCalculator.getDPI()).isEqualTo(72f)
        // bounds (0, 2_000_000)-(2_000_000, 5_000_000) 을 90° 회전 — 표시 x 범위는
        // center 1_000_000 ± 반높이 1_500_000 = −500_000 .. 2_500_000 (손계산).
        val image = imageAt(
            RectEMU(left = 0L, top = 2_000_000L, right = 2_000_000L, bottom = 5_000_000L),
            transform = ElementTransform(rotation = 90f)
        )
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(image)))
        // 판별 전제 — 분류된 quad 에 음수 page-local 꼭짓점이 실제로 있다.
        assertThat((band.shapes.single() as RevealBandShape.Quad).corners.minOf { it.x }).isLessThan(0L)

        val items = buildRevealDrawItems(listOf(band), pageViewports, realPositionCalculator, dpi, bodies = TestBodies.store)
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), null, mediaContext)

        verify(exactly = 1) { canvas.translate(0f, ownerTopPx) }
        verify(exactly = 1) { canvas.drawPath(any(), any()) }
    }

    /** L-S8b — page 왼쪽 밖으로 이동한 도형의 폴백 사각형(renderer 부재). */
    @Test
    fun `L-S8b page 왼쪽 밖으로 이동한 도형의 폴백 사각형은 음수 좌표 그대로 그려진다`() {
        val realPositionCalculator = PositionCalculatorImpl(screenDensity = 0.45f)
        assertThat(realPositionCalculator.getDPI()).isEqualTo(72f)
        val shape = rectangleShape(
            RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L),
            transform = ElementTransform(offsetX = -254_000L)
        )
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(shape)))
        val items = buildRevealDrawItems(listOf(band), pageViewports, realPositionCalculator, dpi, bodies = TestBodies.store)

        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), null, mediaContext)

        // 손계산: 표시 rect (−254_000, 0, −127_000, 254_000) EMU → dpi 72 에서 (−20, 0, −10, 20) px,
        // owner page top 가산.
        verify(exactly = 1) { canvas.drawRect(-20f, 0f + ownerTopPx, -10f, 20f + ownerTopPx, any()) }
        verify(exactly = 0) { canvas.drawPath(any(), any()) }
    }

    /**
     * L-S9 — owner page 원점 x·y 가 모두 0 이 아니면(`PointPx(37f, 500f)`, 축 뒤바뀜 판별용 서로
     * 다른 값) 사각형 항목은 네 변 전부에, 획·회전 이미지 quad·도형 항목은 `canvas.translate` 의
     * x·y 양쪽에 원점이 실린다. 위 leg 들은 원점 x 가 0 인 fixture 라 x 가산 누락을 판별하지 못한다.
     *
     * 손계산(dpi 72 → emu / 12,700): rect (0,0,127_000,254_000) → (0,0,10,20)px, 원점 가산 →
     * (37, 500, 47, 520). 한 band 에 사각형·PEN 획·회전 이미지·RECTANGLE 도형을 함께 실어 한 번 그린다 —
     * translate 는 획·quad·도형 3 항목에서 각 1 회.
     */
    @Test
    fun `L-S9 page 원점 x·y 는 사각형 네 변과 획·quad·도형 translate 양축에 실린다`() {
        val originViewports = listOf(PageViewport(page, PointPx(37f, 500f)))
        val rect = RectEMU(left = 0L, top = 0L, right = 127_000L, bottom = 254_000L)
        val stroke = strokeAt(RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 100_000L))
        val image = imageAt(
            RectEMU(left = 1_000_000L, top = 2_000_000L, right = 3_000_000L, bottom = 5_000_000L),
            transform = ElementTransform(rotation = 90f)
        )
        val shape = rectangleShape(RectEMU(left = 0L, top = 0L, right = 200_000L, bottom = 200_000L))
        val band = RevealHighlightBand(
            pageId,
            listOf(RevealBandShape.Rect(rect)) + revealBandShapes(listOf(stroke, image, shape))
        )
        val items = buildRevealDrawItems(listOf(band), originViewports, positionCalculator, dpi, bodies = TestBodies.store)

        val shapeRenderer = mockk<ShapeRenderer>(relaxed = true)
        val canvas = mockk<Canvas>(relaxed = true)
        drawRevealHighlightContent(canvas, items, factor = 1f, peakArgb, Paint(), shapeRenderer, mediaContext)

        verify(exactly = 1) { canvas.drawRect(37f, 500f, 47f, 520f, any()) }
        verify(exactly = 3) { canvas.translate(37f, 500f) }
        verify(exactly = 0) { canvas.translate(0f, any()) }
        verify(exactly = 1) { shapeRenderer.render(canvas, any(), mediaContext, 6f) }
    }
}

/**
 * dpi 를 그대로 갖는 [PositionCalculator] fake — [CoordinateSystem.emuToPixel] 로 직접 계산한다
 * (`PositionCalculatorImpl` 의 `densityToDpi` 역산 없이 dpi=72 리터럴을 그대로 쓴다).
 */
private class FixedDpiPositionCalculator(private val dpi: Float) : PositionCalculator {
    override fun getDPI(): Float = dpi

    override fun documentToScreenPixel(emuX: Long, emuY: Long): PointPx = PointPx(
        x = CoordinateSystem.emuToPixel(emuX, dpi),
        y = CoordinateSystem.emuToPixel(emuY, dpi)
    )

    override fun documentToScreenRect(rect: RectEMU): RectPx = RectPx(
        left = CoordinateSystem.emuToPixel(rect.left, dpi),
        top = CoordinateSystem.emuToPixel(rect.top, dpi),
        right = CoordinateSystem.emuToPixel(rect.right, dpi),
        bottom = CoordinateSystem.emuToPixel(rect.bottom, dpi)
    )
}
