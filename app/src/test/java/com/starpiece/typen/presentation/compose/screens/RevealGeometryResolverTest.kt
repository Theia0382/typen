package com.starpiece.typen.presentation.compose.screens

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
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
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.ILineBreaker
import com.starpiece.typen.core.layout.LayoutEngineImpl
import com.starpiece.typen.core.layout.cache.LayoutCacheConfig
import com.starpiece.typen.core.layout.model.LineInfo
import com.starpiece.typen.core.layout.model.LineSegment
import com.starpiece.typen.core.layout.model.ParagraphLineLayout
import com.starpiece.typen.core.layout.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.core.layout.testing.MockMultiLineBreaker
import com.starpiece.typen.core.layout.testing.MockSingleLineBreaker
import com.starpiece.typen.core.layout.testing.MockTextMeasurement
import com.starpiece.typen.domain.editor.RevealArea
import com.starpiece.typen.domain.editor.RevealTarget
import com.starpiece.typen.domain.editor.computeRevealTarget
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.presentation.compose.screens.layers.RevealBandShape
import com.starpiece.typen.presentation.compose.screens.layers.RevealHighlightBand
import org.junit.Test
import com.starpiece.typen.core.document.testing.testMedia
import com.starpiece.typen.core.document.testing.testStroke
import com.starpiece.typen.core.document.testing.testImage
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.core.layout.testing.lineSegment
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 단위 테스트 — [resolveRevealGeometry].
 *
 * 실 [LayoutEngineImpl] 로 [RevealTarget] 의 세 [RevealArea] 갈래(Overlays / ParagraphSpan /
 * WholePage)를 해상하고, 각 갈래의 미해상 `null` 을 검증한다. [resolveRevealGeometry] 자체를
 * 다시 호출해 기대값을 만들지 않는다 — `ParagraphSpan`/`WholePage` 갈래의 기대값은
 * [LayoutEngineImpl.resolveSelectionBounds]/[LayoutEngineImpl.computeContentArea] 를 테스트가
 * **독립적으로 직접 호출**해 얻은 결과([RectEMU.union] 은 이미 별도 리터럴로 검증된 합집합
 * 산식이므로 그 결과를 합치는 데만 재사용한다 — `resolveRevealGeometry` 의 분기 로직 자체를
 * 재유도하지 않는다)로 구성한다. `Overlays` 갈래의 기대값은 전부 손계산 리터럴이다 —
 * `transformedAabb`/`displayBoundsEmu`/`resolveRevealGeometry` 를 호출해 조립하지 않는다.
 */
class RevealGeometryResolverTest {

    private fun newEngine(lineHeight: Long = 50_000L) = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = lineHeight),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun newMultiLineEngine(linesPerParagraph: Int) = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockMultiLineBreaker(linesPerParagraph = linesPerParagraph),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun pageSettings(marginsZero: Boolean = true): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
        margins = if (marginsZero) {
            PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
        } else {
            PageMargins(top = 100_000L, right = 50_000L, bottom = 100_000L, left = 50_000L)
        }
    )

    private fun paragraph(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    private fun singleParagraphDocument(text: String, settings: PageSettings = pageSettings()): Pair<Document, Paragraph> {
        val p = paragraph(text)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = settings,
            overlays = emptyList(),
            flow = TextFlow(listOf(p)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null) to p
    }

    private fun shapeAt(bounds: RectEMU, transform: ElementTransform = ElementTransform.IDENTITY): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))
            ),
            style = ShapeStyle.DEFAULT,
            transform = transform
        )

    private fun strokeAt(bounds: RectEMU): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 1f,
        points = emptyList()
    )

    private fun imageAt(bounds: RectEMU, transform: ElementTransform = ElementTransform.IDENTITY): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = transform
        )

    /**
     * L-B0 — 산출(domain)→해상(presentation) 경계를 [computeRevealTarget]·[resolveRevealGeometry]
     * 실 함수로 합성 호출하는 가드다(이동 이력이 있는 element 삭제 되돌림에서 band 좌표가 변환
     * 전 bounds 로 어긋나는 결함의 pre-fix RED). 결함 수정은 이 테스트를 고치지 않고 GREEN 으로
     * 만들어야 한다 — 오라클이 결함을 판별하는 기준이다. 이동 이력(`transform.offsetY`)이 있는
     * [ShapeElement] 가 되돌림으로 사라지는 시나리오에서, band 좌표는 `bounds` 가 아니라
     * `bounds + transform` 의 표시 rect 여야 한다. 수리 전 `RevealTargetScanner.diffOverlays` 는
     * `.bounds` 를 그대로 읽어 Δ 가 반영되지 않았다.
     */
    @Test
    fun `L-B0 산출에서 해상까지 합성 — 이동 이력 element 삭제 되돌림의 band 는 표시 rect`() {
        val pageId = PageId.generate()
        val flow = TextFlow(listOf(paragraph("Body")))
        val bounds = RectEMU(left = 1_000_000L, top = 2_000_000L, right = 3_000_000L, bottom = 4_000_000L)
        val delta = 500_000L
        assertThat(delta).isNotEqualTo(0L) // vacuous 금지 — Δ != 0

        val movedElement = shapeAt(bounds, transform = ElementTransform(offsetY = delta))
        val beforePage = PermanentPage(
            id = pageId, pageSettings = pageSettings(), overlays = listOf(movedElement),
            flow = flow, ephemeralPageIds = emptyList()
        )
        val afterPage = PermanentPage(
            id = pageId, pageSettings = pageSettings(), overlays = emptyList(),
            flow = flow, ephemeralPageIds = emptyList()
        )
        val before = Document(id = DocumentId.generate(), pages = listOf(beforePage), metadata = null)
        val after = Document(id = DocumentId.generate(), pages = listOf(afterPage), metadata = null)

        val target = computeRevealTarget(before = before, after = after)
        assertThat(target).isNotNull()

        val geometry = resolveRevealGeometry(target!!, after, newEngine())

        assertThat(geometry?.bandRect).isEqualTo(
            RectEMU(left = bounds.left, top = bounds.top + delta, right = bounds.right, bottom = bounds.bottom + delta)
        )
    }

    // =================================================================================
    // Overlays
    // =================================================================================

    @Test
    fun `Overlays — 대상 페이지가 있으면 band 은 element 표시 rect(항등 변환) 그대로, 형상은 revealBandShapes 분류`() {
        val (document, _) = singleParagraphDocument("Hello")
        val pageId = document.pages.first().id
        val rect = RectEMU(left = 10_000L, top = 20_000L, right = 30_000L, bottom = 40_000L)
        val element = shapeAt(rect) // transform 항등 — displayBoundsEmu() == bounds == rect
        val target = RevealTarget(ownerPageId = pageId, area = RevealArea.Overlays(listOf(element)))

        val geometry = resolveRevealGeometry(target, document, newEngine())

        // shapeAt 는 RECTANGLE(minVertices=2) 을 2 꼭짓점으로 만족하므로 revealBandShapes 가
        // Shape 로 분류한다(RevealBandShape.Shape 의 element 는 참조 동일 비교 — 같은 element
        // 인스턴스를 그대로 기대값에 싣는다).
        assertThat(geometry).isEqualTo(
            RevealGeometry(
                bandPageId = pageId,
                bandRect = rect,
                bands = listOf(
                    RevealHighlightBand(pageId, listOf(RevealBandShape.Shape(element)))
                ),
                resolution = RevealResolution.OVERLAY
            )
        )
    }

    @Test
    fun `Overlays — 대상 페이지가 문서에 없으면 null`() {
        val (document, _) = singleParagraphDocument("Hello")
        val rect = RectEMU(left = 0L, top = 0L, right = 1_000L, bottom = 1_000L)
        val element = shapeAt(rect)
        val target = RevealTarget(ownerPageId = PageId.generate(), area = RevealArea.Overlays(listOf(element)))

        val geometry = resolveRevealGeometry(target, document, newEngine())

        assertThat(geometry).isNull()
    }

    /**
     * L-C1 — [RevealArea.Overlays.overflowChildIndex] 가 있으면 표시 page 는 소유
     * [PermanentPage] 자신이 아니라 그 순번의 오버플로 자식이다.
     */
    @Test
    fun `L-C1 overflowChildIndex 는 표시 page 를 오버플로 자식으로 옮긴다`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val laid = engine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        val childId = parent.ephemeralPageIds[0] // fixture 입력 읽기 — resolveRevealGeometry 재유도 아님.

        val rect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 400_000L)
        val stroke = strokeAt(rect)
        val target = RevealTarget(
            ownerPageId = parentId,
            area = RevealArea.Overlays(listOf(stroke), overflowChildIndex = 0)
        )

        val geometry = resolveRevealGeometry(target, laid, engine)

        assertThat(geometry).isNotNull()
        assertThat(geometry!!.bandPageId).isEqualTo(childId)
        assertThat(geometry.bandRect).isEqualTo(rect)
        assertThat(geometry.bands.single().pageId).isEqualTo(childId)
        assertThat(geometry.resolution).isEqualTo(RevealResolution.OVERLAY)
    }

    /**
     * L-C2 — 순번이 실제 오버플로 자식 수를 넘으면(재계산 후 사슬이 그 순번을 채우지 못하면)
     * 진짜 미해상이다 — 소유 페이지로 조용히 대체되지 않는다(호출자가 미해상 채록 후 요청을 소진한다).
     */
    @Test
    fun `L-C2 overflowChildIndex 해상 실패는 null`() {
        val (original, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val laid = engine.layoutDocument(original)
        val parent = laid.pages.first { it.id == parentId } as PermanentPage
        // 전제 — 이 문서는 자식 2 개(index 0·1)뿐이다.
        assertThat(parent.ephemeralPageIds).hasSize(2)

        val rect = RectEMU(left = 0L, top = 0L, right = 1_000L, bottom = 1_000L)
        val stroke = strokeAt(rect)
        val target = RevealTarget(
            ownerPageId = parentId,
            area = RevealArea.Overlays(listOf(stroke), overflowChildIndex = 2)
        )

        val geometry = resolveRevealGeometry(target, laid, engine)

        assertThat(geometry).isNull()
    }

    /**
     * L-B1′ — 종류별 다중 element(획 · 이동한 도형 · 회전 이미지)의 band 는 각 표시 rect 의
     * union 이다. 리터럴은 손계산 — 획은 변환 없음(bounds 그대로), 도형은 순수 평행이동, 이미지는
     * [com.starpiece.typen.core.document.geometry.ElementTransform] 90° 회전 결과([bounds]=
     * `ElementDisplayBoundsTest` 와 같은 값을 재사용해 그 손계산 리터럴을 그대로 인용한다 — ±1 EMU
     * 허용은 같은 파일의 회전 leg 규약을 승계한다)를 각각 손으로 구해 union 한다.
     */
    @Test
    fun `L-B1′ 종류별 다중 element — band 는 각 표시 rect 의 union`() {
        val (document, _) = singleParagraphDocument("Hello")
        val pageId = document.pages.first().id

        val strokeBounds = RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 100_000L)
        val strokeEl = strokeAt(strokeBounds) // transform 없음 — displayBoundsEmu == bounds

        val shapeBounds = RectEMU(left = 2_000_000L, top = 6_000_000L, right = 2_500_000L, bottom = 6_500_000L)
        val shapeDelta = PointEMU(x = 100_000L, y = 200_000L)
        val shapeEl = shapeAt(shapeBounds, transform = ElementTransform(offsetX = shapeDelta.x, offsetY = shapeDelta.y))

        // ElementDisplayBoundsTest 와 같은 bounds — 그 파일이 이미 손계산·검증한 90° 회전 리터럴을
        // 재인용한다(재호출 아님 — 상수 재사용).
        val imageBounds = RectEMU(left = 1_000_000L, top = 2_000_000L, right = 3_000_000L, bottom = 5_000_000L)
        val imageEl = imageAt(imageBounds, transform = ElementTransform(rotation = 90f))

        val target = RevealTarget(ownerPageId = pageId, area = RevealArea.Overlays(listOf(strokeEl, shapeEl, imageEl)))

        val geometry = resolveRevealGeometry(target, document, newEngine())

        // 각 표시 rect 손계산 리터럴 —
        //   획   (0, 0, 100_000, 100_000)                       : 변환 없음(bounds 그대로)
        //   도형 (2_100_000, 6_200_000, 2_600_000, 6_700_000)   : 순수 평행이동 (+100_000, +200_000)
        //   이미지 (500_000, 2_500_000, 3_500_000, 4_500_000)   : 90° 회전(반너비·반높이 교환)
        // union → left=0 / top=0 / right=3_500_000(이미지 회전이 결정) / bottom=6_700_000(도형 이동이 결정).
        // 기대값은 리터럴 그대로 둔다 — RectEMU.union·minOf/maxOf 조립·transformedAabb·resolveRevealGeometry
        // 어느 것으로도 기대값을 재유도하지 않는다.
        val expectedUnion = RectEMU(left = 0L, top = 0L, right = 3_500_000L, bottom = 6_700_000L)
        // vacuous 금지 — union 의 right·bottom 이 변환 미반영 값(회전 전 이미지 right, 이동 전 도형 bottom)과
        // 달라야 transform 반영 여부를 판별한다.
        assertThat(expectedUnion.right).isNotEqualTo(imageBounds.right)
        assertThat(expectedUnion.bottom).isNotEqualTo(shapeBounds.bottom)
        assertRectEmuWithinTolerance(expectedUnion, geometry?.bandRect ?: error("geometry 는 null 이 아니어야 한다"))

        // 형상 종류 — revealBandShapes 가 입력 순서대로 종류별 형상을 낸다(Stroke/Shape/Quad).
        // 정확한 수치(quad 꼭짓점 등)는 ElementDisplayBoundsTest 가 이미 봉인하므로, 여기서는
        // sealed 하위타입 자체만 판별한다(수치 재유도 없음).
        val shapes = geometry?.bands?.single()?.shapes ?: error("bands 는 단일 page 1 band 여야 한다")
        assertThat(shapes.map { it::class }).containsExactly(
            RevealBandShape.Stroke::class,
            RevealBandShape.Shape::class,
            RevealBandShape.Quad::class
        ).inOrder()
        assertThat((shapes[0] as RevealBandShape.Stroke).element).isSameInstanceAs(strokeEl)
        assertThat((shapes[1] as RevealBandShape.Shape).element).isSameInstanceAs(shapeEl)
    }

    /** [ElementTransform.apply] 의 Double 경유 회전 절단(±1 EMU, 사전 규정)을 흡수하는 근접 비교. */
    private fun assertRectEmuWithinTolerance(expected: RectEMU, actual: RectEMU, toleranceEmu: Long = 1L) {
        assertThat(kotlin.math.abs(expected.left - actual.left) <= toleranceEmu).isTrue()
        assertThat(kotlin.math.abs(expected.top - actual.top) <= toleranceEmu).isTrue()
        assertThat(kotlin.math.abs(expected.right - actual.right) <= toleranceEmu).isTrue()
        assertThat(kotlin.math.abs(expected.bottom - actual.bottom) <= toleranceEmu).isTrue()
    }

    // =================================================================================
    // ParagraphSpan
    // =================================================================================

    @Test
    fun `ParagraphSpan — 단일 fragment 단일 rect 는 그 rect 를 band 로`() {
        val engine = newEngine()
        val (document, p) = singleParagraphDocument("Hello")
        val pageId = document.pages.first().id
        val target = RevealTarget(
            ownerPageId = pageId,
            area = RevealArea.ParagraphSpan(
                startParagraphId = p.id, startCharOffset = 0,
                endParagraphId = p.id, endCharOffset = p.runs.sumOf { it.text.length }
            )
        )

        // 독립 재질의 — resolveRevealGeometry 를 호출하지 않고 같은 엔진에 직접 질의해
        // 기대값을 얻는다(오라클이 SUT 를 우회하지 않는다).
        val expectedFragments = engine.resolveSelectionBounds(
            document, p.id, 0, p.id, p.runs.sumOf { it.text.length }
        )
        assertThat(expectedFragments).hasSize(1)
        assertThat(expectedFragments[0].rects).hasSize(1)

        val geometry = resolveRevealGeometry(target, document, engine)

        assertThat(geometry).isEqualTo(
            RevealGeometry(
                bandPageId = pageId,
                bandRect = expectedFragments[0].rects[0],
                bands = listOf(
                    RevealHighlightBand(pageId, expectedFragments[0].rects.map { RevealBandShape.Rect(it) })
                ),
                resolution = RevealResolution.TEXT_SPAN
            )
        )
    }

    @Test
    fun `ParagraphSpan — 한 fragment 안 여러 rect 는 합집합을 band 로`() {
        val engine = newMultiLineEngine(linesPerParagraph = 2)
        val (document, p) = singleParagraphDocument("HelloWorld")
        val pageId = document.pages.first().id
        val target = RevealTarget(
            ownerPageId = pageId,
            area = RevealArea.ParagraphSpan(
                startParagraphId = p.id, startCharOffset = 0,
                endParagraphId = p.id, endCharOffset = p.runs.sumOf { it.text.length }
            )
        )

        val expectedFragments = engine.resolveSelectionBounds(
            document, p.id, 0, p.id, p.runs.sumOf { it.text.length }
        )
        assertThat(expectedFragments).hasSize(1)
        assertThat(expectedFragments[0].rects.size).isGreaterThan(1)
        val expectedUnion = expectedFragments[0].rects.reduce { acc, rect -> acc.union(rect) }

        val geometry = resolveRevealGeometry(target, document, engine)

        assertThat(geometry).isEqualTo(
            RevealGeometry(
                bandPageId = pageId,
                bandRect = expectedUnion,
                bands = listOf(
                    RevealHighlightBand(pageId, expectedFragments[0].rects.map { RevealBandShape.Rect(it) })
                ),
                resolution = RevealResolution.TEXT_SPAN
            )
        )
    }

    /**
     * L-A2 — 붕괴 span(span 이 덮는 문단이 전부 0 자라 `resolveSelectionBounds` 가 fragment 를
     * 하나도 못 만드는 경우)도 기하가 해상돼야 한다(pre-fix RED — 수리 전에는 `firstOrNull() ?:
     * return null` 로 여기서 즉시 `null` 이 되었다). 기대 리터럴은 `newEngine()` 의 기본 fixture
     * (margins 0, pageSize 10,000,000×100,000,000 EMU, line height 50,000 EMU)로 손계산한다 —
     * `resolveCaretPosition` 을 호출해 기대값을 만들지 않는다.
     */
    @Test
    fun `L-A2 0 자 붕괴 span 은 caret 줄 밴드로 해상된다`() {
        val engine = newEngine()
        val (document, p) = singleParagraphDocument("")
        val pageId = document.pages.first().id
        val target = RevealTarget(
            ownerPageId = pageId,
            area = RevealArea.ParagraphSpan(
                startParagraphId = p.id, startCharOffset = 0,
                endParagraphId = p.id, endCharOffset = 0
            )
        )

        val geometry = resolveRevealGeometry(target, document, engine)

        assertThat(geometry?.bandRect).isEqualTo(
            RectEMU(left = 0L, top = 0L, right = 10_000_000L, bottom = 50_000L)
        )
    }

    /**
     * L-A3 — [RevealArea.ParagraphSpan.removedRuns] 에 측정 가능한 텍스트가 있으면, 밴드 폭은
     * 본문 폭이 아니라 그 **측정 폭**(`MockTextMeasurement` 1 char = 1,000 EMU → "Hello" = 5,000)
     * 이다 — L-A2 의 본문 폭 리터럴(10,000,000)과의 대조로 판별력을 확보한다. 두 leg 모두
     * `resolution == TEXT_COLLAPSED_FALLBACK` 을 여기서 함께 봉인한다(L-A2 는 결함을 판별한 오라클을
     * 그대로 보존해야 하므로 이 단언을 여기에 싣는다).
     */
    @Test
    fun `L-A3 removedRuns 가 있으면 밴드 폭은 측정 폭`() {
        val engine = newEngine()
        val (document, p) = singleParagraphDocument("")
        val pageId = document.pages.first().id
        val removedRun = Run(id = RunId.generate(), text = "Hello", format = TextFormat())
        val emptySpanTarget = RevealTarget(
            ownerPageId = pageId,
            area = RevealArea.ParagraphSpan(
                startParagraphId = p.id, startCharOffset = 0,
                endParagraphId = p.id, endCharOffset = 0
            )
        )
        val measuredSpanTarget = RevealTarget(
            ownerPageId = pageId,
            area = RevealArea.ParagraphSpan(
                startParagraphId = p.id, startCharOffset = 0,
                endParagraphId = p.id, endCharOffset = 0,
                removedRuns = listOf(removedRun)
            )
        )

        val emptyGeometry = resolveRevealGeometry(emptySpanTarget, document, engine)
        val measuredGeometry = resolveRevealGeometry(measuredSpanTarget, document, engine)

        // vacuous 금지 — L-A2(본문 폭 10,000,000)와 이 leg(측정 폭 5,000)의 밴드 폭이 실제로
        // 다름을 같은 엔진·같은 fixture 로 스스로 대조한다.
        assertThat(emptyGeometry?.bandRect?.width).isNotEqualTo(5_000L)
        assertThat(emptyGeometry?.resolution).isEqualTo(RevealResolution.TEXT_COLLAPSED_FALLBACK)

        assertThat(measuredGeometry?.bandRect).isEqualTo(
            RectEMU(left = 0L, top = 0L, right = 5_000L, bottom = 50_000L)
        )
        assertThat(measuredGeometry?.resolution).isEqualTo(RevealResolution.TEXT_COLLAPSED_FALLBACK)
    }

    @Test
    fun `ParagraphSpan — 해상 실패(paragraph 미발견)면 null`() {
        val (document, _) = singleParagraphDocument("Hello")
        val pageId = document.pages.first().id
        val danglingId = ParagraphId.generate()
        val target = RevealTarget(
            ownerPageId = pageId,
            area = RevealArea.ParagraphSpan(
                startParagraphId = danglingId, startCharOffset = 0,
                endParagraphId = danglingId, endCharOffset = 0
            )
        )

        val geometry = resolveRevealGeometry(target, document, newEngine())

        assertThat(geometry).isNull()
    }

    /**
     * 여러 [PermanentPage] 에 걸친 selection — `resolveSelectionBounds` 가 page 당 fragment 를
     * 낸다. band 는 **첫** fragment, bands 는 **전** fragment 라는 규정을 이 leg 가 갈라 본다 —
     * fragment 가 1 개뿐인 위 leg 들만으로는 "첫" 과 "전" 이 구별되지 않는다(first / last / all
     * 이 모두 같은 결과를 낸다). 기대값의 page 식별자는 fixture 가 만든 리터럴 식별자이며
     * [resolveRevealGeometry] 의 산출을 재유도하지 않는다.
     */
    @Test
    fun `ParagraphSpan — 여러 page 에 걸치면 band 는 첫 fragment, bands 는 전 fragment`() {
        val engine = newEngine()
        val p1 = paragraph("Hello")
        val p2 = paragraph("World")
        fun page(paragraphOfPage: Paragraph) = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphOfPage)),
            ephemeralPageIds = emptyList()
        )
        val firstPage = page(p1)
        val secondPage = page(p2)
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(firstPage, secondPage),
            metadata = null
        )
        val endOffset = p2.runs.sumOf { it.text.length }
        val target = RevealTarget(
            ownerPageId = firstPage.id,
            area = RevealArea.ParagraphSpan(
                startParagraphId = p1.id, startCharOffset = 0,
                endParagraphId = p2.id, endCharOffset = endOffset
            )
        )

        val expectedFragments = engine.resolveSelectionBounds(document, p1.id, 0, p2.id, endOffset)
        assertThat(expectedFragments).hasSize(2)
        assertThat(expectedFragments[0].pageId).isEqualTo(firstPage.id)
        assertThat(expectedFragments[1].pageId).isEqualTo(secondPage.id)

        val geometry = resolveRevealGeometry(target, document, engine)

        // band = 첫 fragment — 둘째 page 가 아님을 함께 단언해 "first" 를 갈라 본다.
        assertThat(geometry?.bandPageId).isEqualTo(firstPage.id)
        assertThat(geometry?.bandPageId).isNotEqualTo(secondPage.id)
        assertThat(geometry?.bandRect)
            .isEqualTo(expectedFragments[0].rects.reduce { acc, rect -> acc.union(rect) })
        // bands = 전 fragment — 첫 것만 싣지 않는다.
        assertThat(geometry?.bands).isEqualTo(
            listOf(
                RevealHighlightBand(firstPage.id, expectedFragments[0].rects.map { RevealBandShape.Rect(it) }),
                RevealHighlightBand(secondPage.id, expectedFragments[1].rects.map { RevealBandShape.Rect(it) })
            )
        )
    }

    // =================================================================================
    // L-T-L1~L-T-L4 — 산출([computeRevealTarget])→해상([resolveRevealGeometry]) 경계를 실
    //   LayoutEngineImpl 로 합성 호출한다. 기대 리터럴은 newEngine()/newMultiLineEngine() 의
    //   기본 fixture(1 char = 1,000 EMU, line height 50,000 EMU, margins 0)로 손계산한다.
    // =================================================================================

    private fun documentWithParagraph(pageId: PageId, paragraph: Paragraph, settings: PageSettings = pageSettings()): Document {
        val page = PermanentPage(
            id = pageId, pageSettings = settings, overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)), ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private fun paragraphAt(id: ParagraphId, text: String): Paragraph =
        Paragraph(id = id, format = ParagraphFormat(), runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat())))

    /**
     * [MockMultiLineBreaker] 는 [LineInfo.segments] 를 비워 두어, segment 문자수로 줄을 찾는
     * [LayoutEngineImpl.resolveCaretPosition] 소비 경로(`ParagraphLineLayout.findLineIndexForOffset`)
     * 가 항상 마지막 줄로 접힌다 — `resolveSelectionBounds` 소비 경로([LineInfo.endCharOffset]
     * 누적 경계만 봄)만 쓰는 다른 leg 는 이 문제를 드러내지 않는다. 이 fixture 는 caret 경로까지
     * 정확히 검증하기 위해 `endCharOffset` 과 정합하는 실 segment 를 채운다(단일 run 문단 전용).
     */
    private class SegmentedMultiLineBreaker(
        private val linesPerParagraph: Int,
        private val lineHeight: Long = 50_000L
    ) : ILineBreaker {
        override fun calculateLineLayout(paragraph: Paragraph, contentWidthEmu: Long): ParagraphLineLayout {
            val run = paragraph.runs.single()
            val textLength = run.text.length
            val charsPerLine = if (textLength > 0) (textLength + linesPerParagraph - 1) / linesPerParagraph else 0
            var cursor = 0
            val lines = (0 until linesPerParagraph).map { i ->
                val endChar = minOf(textLength, (i + 1) * charsPerLine)
                val segments = if (endChar > cursor) {
                    listOf(
                        lineSegment(
                            run = run, startOffset = cursor, endOffset = endChar,
                            widthEMU = (endChar - cursor) * 1_000L
                        )
                    )
                } else {
                    emptyList()
                }
                cursor = endChar
                LineInfo(
                    lineIndex = i, segments = segments, lineHeight = lineHeight,
                    baselineOffset = (lineHeight * 0.8).toLong(), width = charsPerLine * 1_000L, endCharOffset = endChar
                )
            }
            return ParagraphLineLayout(paragraphId = paragraph.id.raw, lines = lines, totalHeight = lineHeight * linesPerParagraph)
        }
    }

    private fun newSegmentedMultiLineEngine(linesPerParagraph: Int) = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = SegmentedMultiLineBreaker(linesPerParagraph = linesPerParagraph),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    @Test
    fun `L-T-L1 a pure insertion resolves to the inserted character's line rect`() {
        val engine = newEngine()
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val before = documentWithParagraph(pageId, paragraphAt(pId, "Hello"))
        val after = documentWithParagraph(pageId, paragraphAt(pId, "Hello!"))

        val target = computeRevealTarget(before = before, after = after)
        assertThat(target).isNotNull()
        val geometry = resolveRevealGeometry(target!!, after, engine)

        assertThat(geometry?.bandRect).isEqualTo(RectEMU(5_000L, 0L, 6_000L, 50_000L))
        assertThat(geometry?.resolution).isEqualTo(RevealResolution.TEXT_SPAN)
    }

    @Test
    fun `L-T-L2 undoing a mid-word insertion resolves to the collapsed-fallback band at the deletion point`() {
        val engine = newEngine()
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val before = documentWithParagraph(pageId, paragraphAt(pId, "HeXYZllo"))
        val after = documentWithParagraph(pageId, paragraphAt(pId, "Hello"))

        val target = computeRevealTarget(before = before, after = after)
        assertThat(target).isNotNull()
        val geometry = resolveRevealGeometry(target!!, after, engine)

        assertThat(geometry?.bandRect).isEqualTo(RectEMU(2_000L, 0L, 5_000L, 50_000L))
        assertThat(geometry?.resolution).isEqualTo(RevealResolution.TEXT_COLLAPSED_FALLBACK)
    }

    @Test
    fun `L-T-L3 an insertion inside a long paragraph resolves to just the containing line`() {
        val engine = newMultiLineEngine(linesPerParagraph = 30)
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val before = documentWithParagraph(pageId, paragraphAt(pId, "a".repeat(150) + "b".repeat(147)))
        val after = documentWithParagraph(pageId, paragraphAt(pId, "a".repeat(150) + "XYZ" + "b".repeat(147)))

        val target = computeRevealTarget(before = before, after = after)
        assertThat(target).isNotNull()
        val geometry = resolveRevealGeometry(target!!, after, engine)

        assertThat(geometry?.bandRect?.top).isEqualTo(750_000L)
        assertThat(geometry?.bandRect?.bottom).isEqualTo(800_000L)
        assertThat(geometry?.resolution).isEqualTo(RevealResolution.TEXT_SPAN)
    }

    @Test
    fun `L-T-L4 undoing an insertion inside a long paragraph resolves to the collapsed fallback on the containing line`() {
        // MockMultiLineBreaker 는 segment 를 채우지 않아 이 leg 가 거치는 resolveCaretPosition
        // 경로(줄 찾기가 segment 문자수 기준)를 검증할 수 없다 — SegmentedMultiLineBreaker 를 쓴다.
        val engine = newSegmentedMultiLineEngine(linesPerParagraph = 30)
        val pageId = PageId.generate()
        val pId = ParagraphId.generate()
        val before = documentWithParagraph(pageId, paragraphAt(pId, "a".repeat(150) + "XYZ" + "b".repeat(147)))
        val after = documentWithParagraph(pageId, paragraphAt(pId, "a".repeat(150) + "b".repeat(147)))

        val target = computeRevealTarget(before = before, after = after)
        assertThat(target).isNotNull()
        val geometry = resolveRevealGeometry(target!!, after, engine)

        assertThat(geometry?.bandRect?.top).isEqualTo(750_000L)
        assertThat(geometry?.bandRect?.bottom).isEqualTo(800_000L)
        assertThat(geometry?.bandRect?.width).isEqualTo(3_000L)
        assertThat(geometry?.resolution).isEqualTo(RevealResolution.TEXT_COLLAPSED_FALLBACK)
    }

    // =================================================================================
    // WholePage
    // =================================================================================

    @Test
    fun `WholePage — 대상 페이지가 있으면 band 은 computeContentArea 결과`() {
        val engine = newEngine()
        val settings = pageSettings(marginsZero = false)
        val (document, _) = singleParagraphDocument("Hello", settings)
        val pageId = document.pages.first().id
        val target = RevealTarget(ownerPageId = pageId, area = RevealArea.WholePage)

        // 독립 재질의 — computeContentArea 를 직접 호출해 기대값을 얻는다.
        val expectedContentArea = engine.computeContentArea(settings)

        val geometry = resolveRevealGeometry(target, document, engine)

        assertThat(geometry).isEqualTo(
            RevealGeometry(
                bandPageId = pageId,
                bandRect = expectedContentArea,
                bands = listOf(RevealHighlightBand(pageId, listOf(RevealBandShape.Rect(expectedContentArea)))),
                resolution = RevealResolution.WHOLE_PAGE
            )
        )
    }

    @Test
    fun `WholePage — 대상 페이지가 문서에 없으면 null`() {
        val (document, _) = singleParagraphDocument("Hello")
        val target = RevealTarget(ownerPageId = PageId.generate(), area = RevealArea.WholePage)

        val geometry = resolveRevealGeometry(target, document, newEngine())

        assertThat(geometry).isNull()
    }

    /**
     * L-T-L5 — 마지막 문단을 통째로 지운 되돌림(뒤에 남는 문단이 없는 순수 삭제)은 삭제 지점,
     * 곧 남은 마지막 문단의 **끝**에서 폴백 밴드를 낸다. 리터럴 손계산(1 char = 1,000 EMU · 줄
     * 높이 50,000 · 여백 0): caret = "aaa" 끝 x 3,000, 폭 = 사라진 "bbb" 3,000 → (3,000, 0, 6,000,
     * 50,000). 자리를 문단 시작으로 잡으면 (0, 0, 3,000, 50,000) 이 된다.
     */
    @Test
    fun `L-T-L5 undoing a trailing whole-paragraph addition resolves the fallback at the end of the last remaining paragraph`() {
        val engine = newEngine()
        val pageId = PageId.generate()
        val a = paragraphAt(ParagraphId.generate(), "aaa")
        val b = paragraphAt(ParagraphId.generate(), "bbb")
        fun docOf(paragraphs: List<Paragraph>) = Document(
            id = DocumentId.generate(),
            pages = listOf(
                PermanentPage(
                    id = pageId, pageSettings = pageSettings(), overlays = emptyList(),
                    flow = TextFlow(paragraphs), ephemeralPageIds = emptyList()
                )
            ),
            metadata = null
        )
        val before = docOf(listOf(a, b))
        val after = docOf(listOf(a))

        val target = computeRevealTarget(before = before, after = after)
        assertThat(target).isNotNull()
        val geometry = resolveRevealGeometry(target!!, after, engine)

        assertThat(geometry?.bandRect).isEqualTo(RectEMU(3_000L, 0L, 6_000L, 50_000L))
        assertThat(geometry?.resolution).isEqualTo(RevealResolution.TEXT_COLLAPSED_FALLBACK)
    }
}
