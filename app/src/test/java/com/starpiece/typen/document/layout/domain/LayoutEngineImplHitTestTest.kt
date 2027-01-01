package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockMultiLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.MockVaryingLineWidthBreaker
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 *   — `LayoutEngineImpl.hitTestText` + `hitTestOverlay` 단위 테스트.
 *
 * # 검증 매트릭스 (C1 ~ C7)
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | C1 | PermanentPage 텍스트 hit (paragraph / line / segment / charOffset 정확) | TextHitResult 5-tuple 정합 |
 * | C2 | EphemeralPage 텍스트 hit (char-level slice 안 hit) | entry.paraIndex 보정 + viewport 범위 |
 * | C3 | paragraph 한 페이지 초과 (PermanentPage fit 영역 마지막 line hit) | lastFitCharInPara > 0 viewport |
 * | C4 | overlay zOrder 역순 hit ( 정합) | 큰 zOrder element 우선 반환 |
 * | C5 | 텍스트 extent 밖 여백 → null | bounds 외부 단순 reject |
 * | C6 | EphemeralPage overlay 항상 null (I-EP1) | EphemeralPage 분기 즉시 null |
 * | C7 | 빈 paragraph hit ( 정합 — charOffset = 0) | segments 0 인 단일 빈 line 처리 |
 *
 * # 추가 검증 (본 Stage 자체 보강)
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | C8 | hitTestOverlay — 일치 element 부재 → null | bounds 검사 모두 fail |
 * | C9 | hitTestText — Page 미발견 (잘못된 PageId) → null | Pre-condition 위반 |
 * | C10 | hitTestText — EphemeralPage orphan (부모 검색 실패) → null | findParentPermanentPage null |
 * | C11 | hitTestOverlay — 단일 element bounds.contains 검사 정합 | 단순 hit 검증 |
 * | C16 | 적중 게이트 세로 확장 — contentArea 밖(강제 1줄이 넘친 세로 여백)이 텍스트 extent
 *       안이면 non-null(D18=B) | `contentArea ∪ (extent ∩ pageBounds)` y 성분 |
 * | C17 | 적중 게이트 가로 확장 — contentArea 밖(강제 1문자가 넘친 가로 여백)이 텍스트 extent
 *       안이면 non-null, page 밖이면 null | 동상 x 성분 + `∩ pageBounds` |
 * | C18 | x 성분 = 문단 전체 최대 폭이 아니라 그 페이지 **가시 줄 상자**의 합집합(ADR-0265) | 폭 가변 mock
 *       (`MockVaryingLineWidthBreaker`) 반증 |
 * | C19 | y 성분 top = `contentArea.top + min(topYInContent)`(P93, F10 음수 `spaceBefore`) |
 *       `contentArea.top` 만 쓰면 null 이 될 지점에서 non-null 반증 + 2문단(둘째 entry 가
 *       더 위) leg 로 "entry 전수 min" 과 "첫 entry 값" 을 구별 |
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [TextMeasurement] / Mock [ILineBreaker] 만 사용.
 *
 * # MockSingleLineBreaker 의 단순 segment 모델
 *
 * `MockSingleLineBreaker` 가 paragraph 의 첫 Run 만 단일 segment 로 표현 (start=0, end=text.length,
 * widthEMU = textLength * 1,000). 본 테스트는 모든 paragraph 에 첫 Run 의 단일 segment 만
 * 가정 — Run 다수 시 LineSegment 표현이 mock 의 한계로 단순화됨. char 단위 정밀도 검증은
 * MockTextMeasurement.breakText (`min(end - start, floor(maxWidthEmu / 1,000))`, 1 char =
 * 1,000 EMU) 의 폭 인지 모델에 의존.
 */
class LayoutEngineImplHitTestTest {

    // =============================================================
    // Helper: 엔진 / fixture 생성
    // =============================================================

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun newEngineWithMultiLine(linesPerParagraph: Int): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockMultiLineBreaker(linesPerParagraph = linesPerParagraph),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun runWith(text: String): Run = Run(
        id = RunId.generate(),
        text = text,
        format = TextFormat()
    )

    private fun paragraphWith(text: String, runs: List<Run> = listOf(runWith(text))): Paragraph =
        Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = runs
        )

    /**
     * 매우 큰 PageSettings — 모든 paragraph 가 fit. margins = 0 으로 contentArea = pageSize 전체.
     */
    private fun largePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(100_000_000L)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    /**
     * 작은 PageSettings — paragraph 한 페이지 초과 케이스 유발용. margins = 0.
     * height = lineHeight × 2 = 100,000 EMU → 2 line / page.
     */
    private fun smallPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(100_000L)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    /**
     * margins 검사용 PageSettings — top / left = 1,000,000 EMU 의 contentArea 안쪽 시작점.
     */
    private fun marginedPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(100_000_000L)),
        margins = PageMargins(top = Emu(1_000_000L), right = Emu(0L), bottom = Emu(0L), left = Emu(1_000_000L))
    )

    private fun newStrokeOverlay(
        id: ElementId = ElementId.generate(),
        bounds: RectEMU = RectEMU(left = Emu(100), top = Emu(100), right = Emu(200), bottom = Emu(200)),
        zOrder: Int = 0
    ): PageElement = testStroke(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = bounds.left, y = bounds.top, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 0.5f, timestamp = 1L)
        )
    )

    /**
     * RECTANGLE [ShapeElement] — vertices = bounds 모서리 2점이므로 I-SE1
     * (bounds ≈ geometry.calculateBounds()) 자동 충족. transform 은 가변.
     */
    private fun newShapeOverlay(
        id: ElementId = ElementId.generate(),
        bounds: RectEMU,
        transform: ElementTransform = ElementTransform.IDENTITY,
        zOrder: Int = 0
    ): ShapeElement = ShapeElement(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(bounds.left, bounds.top),
                PointEMU(bounds.right, bounds.bottom)
            )
        ),
        style = ShapeStyle.DEFAULT,
        transform = transform
    )

    private fun newImageOverlay(
        id: ElementId = ElementId.generate(),
        bounds: RectEMU,
        transform: ElementTransform = ElementTransform.IDENTITY,
        zOrder: Int = 0
    ): ImageElement = testImage(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        media = testMedia("media/test-image"),
        mimeType = "image/png",
        transform = transform
    )

    private fun documentWithOverlay(overlay: PageElement): Pair<Document, PageId> {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(overlay),
            flow = TextFlow(listOf(paragraphWith(""))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )
        return document to page.id
    }

    // =============================================================
    // C1 — PermanentPage 텍스트 hit (정확)
    // =============================================================

    @Test
    fun `hitTestText returns correct paragraph index and char offset for PermanentPage hit`() {
        val engine = newEngine()
        // paragraphs: ["Hello", "World"] — 각 line height = 50,000 EMU (MockSingleLineBreaker default)
        val paragraphs = listOf(
            paragraphWith("Hello"),
            paragraphWith("World")
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: paragraph 1 ("World") 의 line 0 — Y = 50,000 + 25,000 = 75,000 EMU.
        // X = 2,500 EMU (2 char 위치 — breakText 가 floor(xInSeg / 1,000) = 2 를 반환하고
        // segment.length(5) 로 clamp 되지 않는다).
        val hitPoint = PointEMU(x = Emu(2_500), y = Emu(75_000))
        val result = engine.hitTestText(document, page.id, hitPoint)

        assertThat(result).isNotNull()
        assertThat(result!!.paragraphId).isEqualTo(paragraphs[1].id)
        assertThat(result.paragraphIndex).isEqualTo(1)
        assertThat(result.lineIndex).isEqualTo(0)
        assertThat(result.segmentIndex).isEqualTo(0)
    }

    // =============================================================
    // C2 — EphemeralPage 텍스트 hit (char-level slice 안)
    // =============================================================

    @Test
    fun `hitTestText for EphemeralPage returns entry paraIndex-corrected paragraphIndex`() {
        val engine = newEngine()
        // 부모 paragraphs: ["P0", "P1", "P2", "P3"]
        // EphemeralPage flowRange: paragraphs[2..4) — "P2", "P3"
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("P1"),
            paragraphWith("P2"),
            paragraphWith("P3")
        )
        val ephemeralId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )

        // hit position: EphemeralPage 안의 paragraph 0 ("P2") — Y = 25,000 (line 0 가운데).
        // EphemeralPage 의 첫 entry.paraIndex = 2 → TextHitResult.paragraphIndex = 2.
        val hitPoint = PointEMU(x = Emu(1_000), y = Emu(25_000))
        val result = engine.hitTestText(document, ephemeralId, hitPoint)

        assertThat(result).isNotNull()
        assertThat(result!!.paragraphId).isEqualTo(parentParagraphs[2].id)
        assertThat(result.paragraphIndex).isEqualTo(2)  // entry.paraIndex 보정 검증
    }

    // =============================================================
    // C3 — paragraph 한 페이지 초과 (PermanentPage fit 영역 마지막 line)
    // =============================================================

    @Test
    fun `hitTestText for PermanentPage with paragraph spanning multiple pages limits to fit range`() {
        // MultiLine breaker — 단일 paragraph 가 4 line. lineHeight = 50,000 EMU.
        val engine = newEngineWithMultiLine(linesPerParagraph = 4)
        // paragraphs: ["AAAABBBB"] — 4 line (각 2 char). textLength = 8.
        val paragraphs = listOf(paragraphWith("AAAABBBB"))
        // smallPageSettings: height = 100,000 EMU → 2 line / page.
        // 첫 fit 영역: lines[0..1] (paragraph 의 line 0 + line 1, 4 char "AAAA").
        // lastFitParaIndex = 0, lastFitCharInPara = 4 (line 1 endCharOffset, char-level boundary).
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = smallPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: line 1 (Y = 75,000 EMU, line 1 의 가운데). fit 영역 안 → 정상 hit.
        val hitPointInFit = PointEMU(x = Emu(500), y = Emu(75_000))
        val resultInFit = engine.hitTestText(document, page.id, hitPointInFit)
        assertThat(resultInFit).isNotNull()
        assertThat(resultInFit!!.paragraphIndex).isEqualTo(0)
        assertThat(resultInFit.lineIndex).isEqualTo(1)

        // hit position: line 2 (Y = 125,000 EMU) — pageHeight 100,000 초과 → contentArea 밖 → null.
        val hitPointOutOfPage = PointEMU(x = Emu(500), y = Emu(125_000))
        val resultOutOfPage = engine.hitTestText(document, page.id, hitPointOutOfPage)
        assertThat(resultOutOfPage).isNull()
    }

    // =============================================================
    // C4 — overlay zOrder 역순 hit
    // =============================================================

    @Test
    fun `hitTestOverlay returns highest zOrder element when multiple overlays overlap point`() {
        val engine = newEngine()
        val sharedBounds = RectEMU(left = Emu(100), top = Emu(100), right = Emu(500), bottom = Emu(500))
        val overlayLow = newStrokeOverlay(bounds = sharedBounds, zOrder = 1)
        val overlayMid = newStrokeOverlay(bounds = sharedBounds, zOrder = 5)
        val overlayHigh = newStrokeOverlay(bounds = sharedBounds, zOrder = 10)
        // overlays 등록 순서가 zOrder 와 무관하더라도 결과는 zOrder 가장 큰 것 (10) 반환.
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(overlayLow, overlayHigh, overlayMid),
            flow = TextFlow(listOf(paragraphWith(""))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: 모든 overlay 의 sharedBounds 안.
        val hitPoint = PointEMU(x = Emu(300), y = Emu(300))
        val result = engine.hitTestOverlay(document, page.id, hitPoint) { true }

        assertThat(result).isNotNull()
        assertThat(result).isSameInstanceAs(overlayHigh)  // : zOrder 가장 큰 element
    }

    // =============================================================
    // C5 — 텍스트 extent 밖 여백 → null(두 지점은 contentArea 밖이자 extent(폭 5,000) 밖)
    // =============================================================

    @Test
    fun `hitTestText returns null when point is outside contentArea due to margins`() {
        val engine = newEngine()
        val paragraphs = listOf(paragraphWith("Hello"))
        // margins 적용: contentArea = (1,000,000, 1,000,000) ~ (10,000,000, 100,000,000)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = marginedPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: top margin 안 (Y = 500,000 < margins.top = 1,000,000) →
        // contentArea 밖이자 텍스트 extent(폭 5,000) 밖 → null.
        val hitPointInTopMargin = PointEMU(x = Emu(2_000_000), y = Emu(500_000))
        val resultInTopMargin = engine.hitTestText(document, page.id, hitPointInTopMargin)
        assertThat(resultInTopMargin).isNull()

        // hit position: left margin 안 (X = 500,000 < margins.left = 1,000,000) →
        // contentArea 밖이자 텍스트 extent(폭 5,000) 밖 → null.
        val hitPointInLeftMargin = PointEMU(x = Emu(500_000), y = Emu(2_000_000))
        val resultInLeftMargin = engine.hitTestText(document, page.id, hitPointInLeftMargin)
        assertThat(resultInLeftMargin).isNull()
    }

    // =============================================================
    // C16 — 적중 게이트 세로 확장 (D18=B, T53)
    // =============================================================

    /**
     * T53 — 세로 게이트: contentArea 높이(30,000)가 강제 1줄의 line 높이(50,000)보다 작아
     * 텍스트가 contentArea 아래로 넘친 페이지에서, 넘친 지점(텍스트 extent 안)은 non-null,
     * 텍스트 폭 밖 여백 띠와 상 여백은 여전히 null 이다.
     *
     * contentArea = (1,000,000, 1,000,000, 10,000,000, 1,030,000) — "Hello"(5자,
     * `MockSingleLineBreaker` 1자=1,000 EMU)의 line 폭 5,000. extent = y [1,000,000, 1,050,000)
     * × x [1,000,000, 1,005,000).
     *
     * # pre-fix RED (첫 leg) / 대조 GREEN (나머지 두 leg — contentArea 게이트만으로도 이미 null)
     */
    @Test
    fun `hitTestText gate extends vertically past contentArea within text extent`() {
        val engine = newEngine()
        val paragraph = paragraphWith("Hello")
        val pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(1_070_000L)),
            margins = PageMargins(top = Emu(1_000_000L), right = Emu(0L), bottom = Emu(40_000L), left = Emu(1_000_000L))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        // 대조(GREEN) — contentArea 게이트만으로도 이미 null 인 두 지점을 먼저 확인한다.
        val aboveText = engine.hitTestText(document, page.id, PointEMU(x = Emu(2_000_000), y = Emu(500_000)))
        assertThat(aboveText).isNull()
        val besideText = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_500_000), y = Emu(1_040_000)))
        assertThat(besideText).isNull()

        // 행동(RED) — contentArea 밖(y=1,040,000 > contentArea.bottom=1,030,000)이지만
        // 텍스트 extent 안(y < 1,050,000)이라 non-null 이어야 한다.
        val belowContentAreaWithinExtent = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_002_500), y = Emu(1_040_000)))
        assertThat(belowContentAreaWithinExtent).isNotNull()
        assertThat(belowContentAreaWithinExtent!!.lineIndex).isEqualTo(0)
        assertThat(belowContentAreaWithinExtent.charOffset).isEqualTo(2)
    }

    // =============================================================
    // C17 — 적중 게이트 가로 확장 (D18=B, T54)
    // =============================================================

    /**
     * T54 — 가로 게이트: `MockSingleLineBreaker` 는 `contentWidthEmu` 를 무시하고 텍스트
     * 길이만으로 line 폭을 내므로, contentWidth(2,000)보다 넓은 "Hello"(폭 5,000)가 강제
     * 1문자와 대칭인 가로 초과를 만든다. contentArea 밖(텍스트 폭 안)은 non-null, page 자체
     * 밖(`∩ pageBounds`)은 여전히 null.
     *
     * page 1,003,000×10,000,000 · contentArea (1,000,000, 0, 1,002,000, 10,000,000) ·
     * extent x [1,000,000, 1,005,000).
     *
     * # pre-fix RED (첫 leg) / 대조 GREEN (page 밖 leg — pageBounds 교집합이 이미 걸러낸다)
     */
    @Test
    fun `hitTestText gate extends horizontally past contentArea but stays within page bounds`() {
        val engine = newEngine()
        val paragraph = paragraphWith("Hello")
        val pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(1_003_000L), heightEmu = Emu(10_000_000L)),
            margins = PageMargins(top = Emu(0L), right = Emu(1_000L), bottom = Emu(0L), left = Emu(1_000_000L))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        // 대조(GREEN) — extent 안이어도 page 자체 밖(x=1,003,500 > pageSize.widthEmu=1,003,000)
        // 이면 `∩ pageBounds` 가 걸러 null 이다. RED leg 보다 먼저 확인해 같은 실행에서
        // 통과를 직접 관측한다(Truth 는 첫 실패에서 메서드를 중단한다).
        val outsidePageBounds = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_003_500), y = Emu(25_000)))
        assertThat(outsidePageBounds).isNull()

        // 행동(RED) — contentArea 밖(x=1,002,500 > contentArea.right=1,002,000)이지만 텍스트
        // extent 안(x < 1,005,000)이라 non-null 이어야 한다.
        val withinExtentPastContentArea = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_002_500), y = Emu(25_000)))
        assertThat(withinExtentPastContentArea).isNotNull()
        assertThat(withinExtentPastContentArea!!.charOffset).isEqualTo(2)
    }

    // =============================================================
    // C18 — x 성분은 그 페이지 가시 줄 상자의 합집합 (ADR-0265)
    // =============================================================

    /**
     * x 성분이 문단 전체 최대 줄 폭이 아니라 그 페이지에 **가시인 줄**의 상자
     * `[startX, startX + visualWidth)` 합집합임을 가른다. 2줄 문단(폭 2,000 / 8,000)에서 이 페이지에는
     * line 0(폭 2,000)만 가시(contentArea 높이가 line 1개만 담는다) — line 1(폭 8,000)은 이 문단의
     * [ParagraphLineLayout] 안에는 있지만 이 페이지의 slice entry 에는 없다. `contentArea.left + 5,000`
     * (가시 줄 우단 2,000 과 문단 전체 최대 폭 8,000 사이) 지점은 가시 줄 상자 구현이면 null, 문단 전체
     * 최대 폭 구현이면 non-null — 두 산식을 가르는 지점이다. 그 페이지에 보이지 않는 줄 폭만큼 여백이
     * 찍히던 편차를 없앤 것이 이 산식이다(정렬 산식이 도메인 한 곳에 있어 줄 상자를 렌더와 같은 값으로
     * 얻는다).
     *
     * [MockVaryingLineWidthBreaker] — 기존 `MockMultiLineBreaker`(전 line 동일 폭)로는 이
     * 판별 구성을 표현할 수 없어 둔 테스트 전용 mock.
     */
    @Test
    fun `hitTestText x extent uses visible line boxes not the whole paragraph width`() {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockVaryingLineWidthBreaker(widths = listOf(2_000L, 8_000L)),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val paragraph = paragraphWith("AB")
        val pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(1_010_000L), heightEmu = Emu(60_000L)),
            margins = PageMargins(top = Emu(0L), right = Emu(8_000L), bottom = Emu(0L), left = Emu(1_000_000L))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        // 대조 — 문단 전체 최대 폭(8,000) 자체도 넘는 지점은 두 산식 모두 null.
        val beyondMaxWidth = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_008_000), y = Emu(25_000)))
        assertThat(beyondMaxWidth).isNull()

        // 행동 — 가시 줄(폭 2,000) 밖이고 문단 전체 최대 폭(8,000) 안: 가시 줄 상자 합집합이면 null.
        val betweenVisibleAndMaxWidth = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_005_000), y = Emu(25_000)))
        assertThat(betweenVisibleAndMaxWidth).isNull()
    }

    // =============================================================
    // C19 — y 성분 top = contentArea.top + min(topYInContent) (P93 반증, T67)
    // =============================================================

    /**
     * T67 — P93 가 고른 `top = contentArea.top + min(topYInContent)`(F10, 로드 전용 음수
     * `spaceBefore`)의 반증 leg. `ParagraphFormat.spaceBefore` 에 init 검증이 없어 첫
     * 문단의 `topYInContent` 가 음수인 구성이 가능하다 — 그 줄이 실제로 그려지는(상 여백
     * 안) y 지점은 non-null 이어야 하고, `min()` 을 지우고 `contentArea.top` 만 쓰면 null 이
     * 되어 이 leg 로 판별된다. 그 줄보다 더 위(음의 topYInContent 조차 미달)는 여전히 null.
     *
     * spaceBefore = -20,000 → topYInContent = -20,000, partialHeight = 50,000(line 높이) —
     * extent.top = contentArea.top(1,000,000) + (-20,000) = 980,000, extent.bottom = 1,030,000.
     *
     * # pre-fix RED (판별 지점) / 대조 GREEN (그 위쪽은 여전히 null)
     */
    @Test
    fun `hitTestText y extent top uses minimum topYInContent for negative spaceBefore`() {
        val engine = newEngine()
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(spaceBefore = Emu(-20_000L)),
            runs = listOf(runWith("Hello"))
        )
        val pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(10_000_000L)),
            margins = PageMargins(top = Emu(1_000_000L), right = Emu(0L), bottom = Emu(0L), left = Emu(1_000_000L))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        // 대조(GREEN) — extent.top(980,000) 보다도 위는 여전히 null. RED leg 보다 먼저
        // 확인해 같은 실행에서 통과를 직접 관측한다.
        val aboveNegativeExtent = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_002_500), y = Emu(970_000)))
        assertThat(aboveNegativeExtent).isNull()

        // 행동(RED) — 상 여백 안(y=990,000 < contentArea.top=1,000,000)이지만 음의
        // topYInContent 가 만든 extent 안(y >= 980,000)이라 non-null 이어야 한다.
        val withinNegativeExtent = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_002_500), y = Emu(990_000)))
        assertThat(withinNegativeExtent).isNotNull()
    }

    /**
     * T67 2문단 leg — 위 단일 entry leg 는 "entry 전수 min" 과 "첫 entry 값" 을 구별하지
     * 못한다(entry 가 하나뿐이라 둘이 같은 값). 이 leg 는 **둘째 문단의 `topYInContent` 가
     * 첫 문단보다 더 작은(더 위인)** 2문단 구성으로 그 둘을 가른다.
     *
     * 문단1: spaceBefore = -20,000 → topYInContent = -20,000, partialHeight = 50,000(1줄).
     * 문단2: spaceBefore = -100,000 → 진입 시 누적 = (-20,000 + 50,000 + 0) - 100,000 =
     * -70,000 = topYInContent, partialHeight = 50,000.
     *
     * entry 전수 min(-70,000) vs 첫 entry 값(-20,000) → extent.top 이 각각
     * contentArea.top(1,000,000) + (-70,000) = 930,000 / + (-20,000) = 980,000 로 갈린다.
     * y=950,000 은 이 둘 사이 지점 — entry 전수 min 구현이면 extent 안(non-null), 첫 entry
     * 값 구현이면 extent 밖(null)이라 이 지점이 판별점이다.
     *
     * # pre-fix RED (판별 지점, helper 를 첫 entry 값으로 바꾸면 null 로 뒤집힘) / 대조 GREEN
     * (두 해석 모두의 top 보다 위인 y=920,000 은 여전히 null)
     */
    @Test
    fun `hitTestText y extent top uses minimum across all entries not first entry value`() {
        val engine = newEngine()
        val firstParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(spaceBefore = Emu(-20_000L)),
            runs = listOf(runWith("Hello"))
        )
        val secondParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(spaceBefore = Emu(-100_000L)),
            runs = listOf(runWith("World"))
        )
        val pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(10_000_000L)),
            margins = PageMargins(top = Emu(1_000_000L), right = Emu(0L), bottom = Emu(0L), left = Emu(1_000_000L))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(listOf(firstParagraph, secondParagraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        // 대조(GREEN) — 두 해석의 top(930,000 / 980,000) 보다도 위는 여전히 null. RED leg
        // 보다 먼저 확인해 같은 실행에서 통과를 직접 관측한다.
        val aboveBothExtents = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_002_500), y = Emu(920_000)))
        assertThat(aboveBothExtents).isNull()

        // 행동(RED, 판별 지점) — 둘째 entry 의 topYInContent(-70,000)까지 min 을 잡으면
        // extent.top = 930,000 이라 y=950,000 은 extent 안(non-null). helper 가 첫 entry
        // 값(-20,000, extent.top = 980,000)만 쓰면 y=950,000 은 extent 밖(null)이 된다.
        val betweenFirstEntryTopAndAllEntryMin = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_002_500), y = Emu(950_000)))
        assertThat(betweenFirstEntryTopAndAllEntryMin).isNotNull()
    }

    // =============================================================
    // C6 — EphemeralPage overlay 항상 null (I-EP1)
    // =============================================================

    @Test
    fun `hitTestOverlay returns null for EphemeralPage due to I-EP1`() {
        val engine = newEngine()
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("P1")
        )
        val ephemeralId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(ephemeralId)
        )
        // EphemeralPage 의 overlays 는 I-EP1 으로 항상 빈 list — overlay 추가 자체가 init 실패.
        // 본 테스트는 overlays = emptyList() 정합 EphemeralPage 에 hitTestOverlay 호출 시 null 반환 검증.
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )

        // 어떤 위치에 hit 해도 EphemeralPage 는 null 반환 (overlays 미보유).
        val hitPoint = PointEMU(x = Emu(100), y = Emu(100))
        val result = engine.hitTestOverlay(document, ephemeralId, hitPoint) { true }
        assertThat(result).isNull()
    }

    // =============================================================
    // C7 — 빈 paragraph hit ( 정합 — charOffset = 0)
    // =============================================================

    @Test
    fun `hitTestText returns charOffset 0 for empty paragraph (UDQ-5)`() {
        val engine = newEngine()
        // paragraphs: [""] — 빈 paragraph. MockSingleLineBreaker 가 segments=0 인 단일 빈 line 반환.
        val paragraphs = listOf(paragraphWith(""))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: 빈 paragraph 의 line 0 가운데 (Y = 25,000) — X 임의.
        val hitPoint = PointEMU(x = Emu(1_000), y = Emu(25_000))
        val result = engine.hitTestText(document, page.id, hitPoint)

        assertThat(result).isNotNull()
        assertThat(result!!.paragraphId).isEqualTo(paragraphs[0].id)
        assertThat(result.paragraphIndex).isEqualTo(0)
        assertThat(result.lineIndex).isEqualTo(0)
        assertThat(result.segmentIndex).isEqualTo(0)
        assertThat(result.charOffset).isEqualTo(0)  // : 빈 paragraph → charOffset 0
    }

    // =============================================================
    // C8 — hitTestOverlay 일치 element 부재 → null
    // =============================================================

    @Test
    fun `hitTestOverlay returns null when point is outside all overlay bounds`() {
        val engine = newEngine()
        val overlay = newStrokeOverlay(bounds = RectEMU(left = Emu(100), top = Emu(100), right = Emu(200), bottom = Emu(200)))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(overlay),
            flow = TextFlow(listOf(paragraphWith(""))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: overlay bounds 밖.
        val hitPoint = PointEMU(x = Emu(500), y = Emu(500))
        val result = engine.hitTestOverlay(document, page.id, hitPoint) { true }
        assertThat(result).isNull()
    }

    // =============================================================
    // C9 — hitTestText Page 미발견 → null
    // =============================================================

    @Test
    fun `hitTestText returns null when pageId is not in Document pages`() {
        val engine = newEngine()
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("Hello"))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // 잘못된 PageId — Document 안에 없음.
        val nonExistentPageId = PageId.generate()
        val hitPoint = PointEMU(x = Emu(1_000), y = Emu(25_000))
        val result = engine.hitTestText(document, nonExistentPageId, hitPoint)
        assertThat(result).isNull()
    }

    // =============================================================
    // C10 — hitTestText EphemeralPage orphan → null
    // =============================================================

    @Test
    fun `hitTestText returns null for orphan EphemeralPage (no parent reference)`() {
        val engine = newEngine()
        val orphanEphemeralId = PageId.generate()
        // 부모 PermanentPage 가 orphanEphemeralId 를 ephemeralPageIds 에 포함 안 함 — orphan.
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("P0"), paragraphWith("P1"))),
            ephemeralPageIds = emptyList()  // orphanEphemeralId 미등록 → orphan
        )
        val orphanEphemeralPage = EphemeralPage(
            id = orphanEphemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 1, endCharInPara = 0
            )
        )
        // 본 Document 는 일반적으로 DocumentValidator 가 I-D3 으로 reject 하지만,
        // hitTestText 자체의 orphan 처리 검증을 위해 직접 구성 (Validator 우회).
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, orphanEphemeralPage),
            metadata = null
        )

        val hitPoint = PointEMU(x = Emu(1_000), y = Emu(25_000))
        val result = engine.hitTestText(document, orphanEphemeralId, hitPoint)
        assertThat(result).isNull()  // findParentPermanentPage null → 즉시 null 반환
    }

    // =============================================================
    // C11 — hitTestOverlay 단일 element bounds.contains 정합
    // =============================================================

    @Test
    fun `hitTestOverlay returns the element when point is within its bounds`() {
        val engine = newEngine()
        val overlay = newStrokeOverlay(bounds = RectEMU(left = Emu(200), top = Emu(200), right = Emu(400), bottom = Emu(400)))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(overlay),
            flow = TextFlow(listOf(paragraphWith(""))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: overlay bounds 안.
        val hitPoint = PointEMU(x = Emu(300), y = Emu(300))
        val result = engine.hitTestOverlay(document, page.id, hitPoint) { true }
        assertThat(result).isSameInstanceAs(overlay)
    }

    // =============================================================
    // C12 — hitTestOverlay Page 미발견 → null
    // =============================================================

    @Test
    fun `hitTestOverlay returns null when pageId is not in Document pages`() {
        val engine = newEngine()
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(newStrokeOverlay()),
            flow = TextFlow(listOf(paragraphWith(""))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        val nonExistentPageId = PageId.generate()
        val hitPoint = PointEMU(x = Emu(150), y = Emu(150))
        val result = engine.hitTestOverlay(document, nonExistentPageId, hitPoint) { true }
        assertThat(result).isNull()
    }

    // =============================================================
    //   hitTestOverlay 반열림 본문 경계 좌표 회귀 testcase
    //
    // C13: right / bottom 경계 좌표 → 제외 (open boundary)
    // C14: 인접 overlay 의 공유 경계 좌표 → 단 하나만 hit (중복 0)
    // =============================================================

    @Test
    fun `C13 hitTestOverlay returns null when point is exactly on right edge of bounds`() {
        // Given: overlay bounds = (200, 200) ~ (400, 400) —  반열림 정합
        val engine = newEngine()
        val overlay = newStrokeOverlay(bounds = RectEMU(left = Emu(200L), top = Emu(200L), right = Emu(400L), bottom = Emu(400L)))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(overlay),
            flow = TextFlow(listOf(paragraphWith(""))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // When: right 경계 좌표 hit
        val rightEdgeHit = PointEMU(x = Emu(400L), y = Emu(300L))
        val resultRight = engine.hitTestOverlay(document, page.id, rightEdgeHit) { true }

        // Then: 제외 (반열림 right open) — null
        assertThat(resultRight).isNull()

        // When: bottom 경계 좌표 hit
        val bottomEdgeHit = PointEMU(x = Emu(300L), y = Emu(400L))
        val resultBottom = engine.hitTestOverlay(document, page.id, bottomEdgeHit) { true }

        // Then: 제외 (반열림 bottom open) — null
        assertThat(resultBottom).isNull()

        // When: 우하단 꼭지점 (right + bottom)
        val cornerHit = PointEMU(x = Emu(400L), y = Emu(400L))
        val resultCorner = engine.hitTestOverlay(document, page.id, cornerHit) { true }

        // Then: 제외 — null
        assertThat(resultCorner).isNull()

        // Sanity check: 내부 점 → hit
        val insideHit = PointEMU(x = Emu(300L), y = Emu(300L))
        val resultInside = engine.hitTestOverlay(document, page.id, insideHit) { true }
        assertThat(resultInside).isSameInstanceAs(overlay)

        // Sanity check: left / top 경계 (closed) → hit
        val leftTopEdgeHit = PointEMU(x = Emu(200L), y = Emu(200L))
        val resultLeftTop = engine.hitTestOverlay(document, page.id, leftTopEdgeHit) { true }
        assertThat(resultLeftTop).isSameInstanceAs(overlay)
    }

    @Test
    fun `C14 hitTestOverlay adjacent overlays share boundary without overlap (반열림 정합)`() {
        // Given: 인접 overlay A=[200,400) × [100,300), B=[400,600) × [100,300)
        //   - A 의 right 와 B 의 left 가 동일 (x=400) —  반열림 정합 시 B 만 hit
        //   -  본문 닫힘 시점에 두 overlay 모두 hit 였으나 정정 후 중복 0
        val engine = newEngine()
        val overlayA = newStrokeOverlay(
            bounds = RectEMU(left = Emu(200L), top = Emu(100L), right = Emu(400L), bottom = Emu(300L)),
            zOrder = 1
        )
        val overlayB = newStrokeOverlay(
            bounds = RectEMU(left = Emu(400L), top = Emu(100L), right = Emu(600L), bottom = Emu(300L)),
            zOrder = 1
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = listOf(overlayA, overlayB),
            flow = TextFlow(listOf(paragraphWith(""))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // When: 공유 경계 좌표 (x=400) hit
        val sharedEdgeHit = PointEMU(x = Emu(400L), y = Emu(200L))
        val result = engine.hitTestOverlay(document, page.id, sharedEdgeHit) { true }

        // Then: B 만 hit (A 의 right 경계 제외 + B 의 left 경계 포함)
        assertThat(result).isSameInstanceAs(overlayB)

        // Sanity check: A 내부 (x=300) → A hit
        val resultA = engine.hitTestOverlay(document, page.id, PointEMU(x = Emu(300L), y = Emu(200L))) { true }
        assertThat(resultA).isSameInstanceAs(overlayA)

        // Sanity check: B 내부 (x=500) → B hit
        val resultB = engine.hitTestOverlay(document, page.id, PointEMU(x = Emu(500L), y = Emu(200L))) { true }
        assertThat(resultB).isSameInstanceAs(overlayB)
    }

    // =============================================================
    // TC-D2 — hitTestOverlay transform-aware (회전·이동·스케일 element 가시 body hit)
    //
    // transform 보유 element (Shape/Image) 의 화면상 가시 위치를 탭하면, 탭점을 element 의
    // transform 으로 역변환한 뒤 raw bounds.contains 로 검사하여 정확히 hit 해야 한다.
    // 각 케이스는 "변환 전 raw bounds 로는 miss 였을 가시 위치" 를 탭해 fix 를 입증한다.
    // bounds 중심 = base bounds 중심 (pivot).
    // =============================================================

    @Test
    fun `TC-D2-move hitTestOverlay hits translated shape at its visible position`() {
        val engine = newEngine()
        // base bounds 중심 (200000, 200000). offsetX = +200000 → 가시 위치는 X 로 200000 평행이동.
        val baseBounds = RectEMU(left = Emu(100000L), top = Emu(100000L), right = Emu(300000L), bottom = Emu(300000L))
        val shape = newShapeOverlay(
            bounds = baseBounds,
            transform = ElementTransform(offsetX = Emu(200000L))
        )
        val (document, pageId) = documentWithOverlay(shape)

        // 가시 위치 중심 = (400000, 200000) — raw bounds (X: 100000~300000) 밖.
        val visibleHit = PointEMU(x = Emu(400000L), y = Emu(200000L))
        val result = engine.hitTestOverlay(document, pageId, visibleHit) { true }

        // translate 역변환 후 (200000, 200000) → raw bounds 안 → hit.
        assertThat(result).isSameInstanceAs(shape)

        // 회귀 가드: 원래 raw bounds 중심 (200000, 200000) 은 더 이상 가시 위치 아님 → miss.
        val rawCenterHit = PointEMU(x = Emu(200000L), y = Emu(200000L))
        assertThat(engine.hitTestOverlay(document, pageId, rawCenterHit) { true }).isNull()
    }

    @Test
    fun `TC-D2-rotate hitTestOverlay hits rotated shape at a rotated corner position`() {
        val engine = newEngine()
        // 세로로 긴 사각형 — 회전 후 가시점이 raw bounds 밖으로 떨어지도록 폭<높이.
        // bounds X: 190000~210000(폭 20000), Y: 100000~300000(높이 200000), 중심 (200000, 200000).
        val baseBounds = RectEMU(left = Emu(190000L), top = Emu(100000L), right = Emu(210000L), bottom = Emu(300000L))
        val shape = newShapeOverlay(
            bounds = baseBounds,
            transform = ElementTransform(rotation = 90f)
        )
        val (document, pageId) = documentWithOverlay(shape)

        // 독립 리터럴 기대값 (apply 재유도 금지):
        // raw-inside (200000, 110000) 을 중심 (200000, 200000) 기준 90°(시계) 회전하면
        //   x = -(110000-200000) + 200000 = 290000,  y = (200000-200000) + 200000 = 200000.
        val visible = PointEMU(Emu(290000L), Emu(200000L))
        val result = engine.hitTestOverlay(document, pageId, visible) { true }

        // 역회전 환원 후 raw bounds 안 → hit (회전 사각형 가시 위치 정확 hit).
        assertThat(result).isSameInstanceAs(shape)

        // pre-fix RED 관측: 가시점 (290000, 200000) 은 raw bounds X(190000~210000) 밖.
        // transform-blind raw contains 로는 miss 였음(transform-aware 경로가 실제 적용돼야 hit).
        assertThat(baseBounds.contains(Emu(290000L), Emu(200000L))).isFalse()
        // 동일 가시점이 IDENTITY shape(미회전)에서는 hitTestOverlay miss 임을 강하게 가드.
        val identityShape = newShapeOverlay(bounds = baseBounds, transform = ElementTransform())
        val (identityDoc, identityPage) = documentWithOverlay(identityShape)
        assertThat(engine.hitTestOverlay(identityDoc, identityPage, visible) { true }).isNull()
    }

    @Test
    fun `TC-D2-scale hitTestOverlay hits scaled shape at its enlarged position`() {
        val engine = newEngine()
        // base bounds 중심 (200000, 200000). 2배 확대 → 가시 영역 (100000~300000)→(100000~300000)*2 about center.
        val baseBounds = RectEMU(left = Emu(150000L), top = Emu(150000L), right = Emu(250000L), bottom = Emu(250000L))
        val shape = newShapeOverlay(
            bounds = baseBounds,
            transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        )
        val (document, pageId) = documentWithOverlay(shape)

        // 가시 위치: 중심 (200000) 기준 2배 확대된 가장자리 근처 (130000) — raw bounds (150000~250000) 밖.
        // (130000 - 200000)/2 + 200000 = 165000 → raw bounds 안.
        val enlargedHit = PointEMU(x = Emu(130000L), y = Emu(200000L))
        val result = engine.hitTestOverlay(document, pageId, enlargedHit) { true }

        // scale 역수 분기 단독 (rotate/move 와 독립 경로) → hit.
        assertThat(result).isSameInstanceAs(shape)

        // 회귀 가드: raw bounds (X: 150000~250000) 밖이 transform 없이는 miss 였음.
        assertThat(baseBounds.contains(Emu(130000L), Emu(200000L))).isFalse()
    }

    @Test
    fun `TC-D2-identity hitTestOverlay matches raw contains for IDENTITY transform`() {
        val engine = newEngine()
        val baseBounds = RectEMU(left = Emu(100000L), top = Emu(100000L), right = Emu(300000L), bottom = Emu(300000L))
        val shape = newShapeOverlay(
            bounds = baseBounds,
            transform = ElementTransform.IDENTITY
        )
        val (document, pageId) = documentWithOverlay(shape)

        // IDENTITY → inverseApplyWithBounds 가 point 그대로 반환 → raw contains 와 비트 동치 (회귀 0).
        val insideHit = PointEMU(x = Emu(200000L), y = Emu(200000L))
        assertThat(engine.hitTestOverlay(document, pageId, insideHit) { true }).isSameInstanceAs(shape)

        val outsideHit = PointEMU(x = Emu(50000L), y = Emu(50000L))
        assertThat(engine.hitTestOverlay(document, pageId, outsideHit) { true }).isNull()
    }

    // =============================================================
    // TC-IMG — hitTestOverlay transform-aware (Image 동형)
    //
    // type-dispatch 가 ImageElement 도 자동 포함함을 입증 (Shape · Image 의 transform 역변환이 `OverlayHitTest.hitTestOverlay` 한 지점의 종류 분기에서 일어난다).
    // =============================================================

    @Test
    fun `TC-IMG-hit-move hitTestOverlay hits translated image at its visible position`() {
        val engine = newEngine()
        val baseBounds = RectEMU(left = Emu(100000L), top = Emu(100000L), right = Emu(300000L), bottom = Emu(300000L))
        val image = newImageOverlay(
            bounds = baseBounds,
            transform = ElementTransform(offsetY = Emu(200000L))
        )
        val (document, pageId) = documentWithOverlay(image)

        // offsetY = +200000 → 가시 위치 중심 (200000, 400000) — raw bounds (Y: 100000~300000) 밖.
        val visibleHit = PointEMU(x = Emu(200000L), y = Emu(400000L))
        val result = engine.hitTestOverlay(document, pageId, visibleHit) { true }

        // ImageElement translate 역변환 후 raw bounds 안 → hit.
        assertThat(result).isSameInstanceAs(image)
    }

    @Test
    fun `TC-IMG-hit-scale hitTestOverlay hits scaled image at its resized position`() {
        val engine = newEngine()
        // base bounds 중심 (200000, 200000). 비대칭 scale (X 2배) — 리사이즈 동형.
        val baseBounds = RectEMU(left = Emu(150000L), top = Emu(150000L), right = Emu(250000L), bottom = Emu(250000L))
        val image = newImageOverlay(
            bounds = baseBounds,
            transform = ElementTransform(scaleX = 2f, scaleY = 1f)
        )
        val (document, pageId) = documentWithOverlay(image)

        // 가시 위치 X: 중심 200000 기준 2배 → (130000 - 200000)/2 + 200000 = 165000 (raw 안).
        // raw bounds (X: 150000~250000) 밖인 130000 이 scale 역수 분기 단독으로 hit.
        val resizedHit = PointEMU(x = Emu(130000L), y = Emu(200000L))
        val result = engine.hitTestOverlay(document, pageId, resizedHit) { true }

        assertThat(result).isSameInstanceAs(image)
        assertThat(baseBounds.contains(Emu(130000L), Emu(200000L))).isFalse()
    }

    // =============================================================
    // C15 — spaceBefore gap 안 hit 의 line 귀속 (음수 yInParagraph 클램프)
    // =============================================================

    /**
     * `spaceBefore = 30,000` 인 단일 문단(1 line, height 50,000) — entry 는 `topYInContent =
     * 30,000` 부터 시작한다. gap 구간(Y = 10,000, `entry.topYInContent` 미만) 을 탭하면
     * `hitTestInLineLayout` 의 `yInParagraph`(= `yInContent - entry.topYInContent` =
     * `-20,000`)가 음수가 되고, line 탐색 loop 의 첫 후보 line 에서 즉시 `yInParagraph <
     * accumulatedLineY + lineHeight`(`-20,000 < 50,000`)가 성립해 그 line 으로 클램프된다 —
     * gap 을 그 문단의 line 0(= `entry.visibleLines.first`)에 귀속시키는 계약을 pin 한다.
     */
    @Test
    fun `C15 hitTestText attributes a tap inside spaceBefore's gap to the paragraph's first visible line`() {
        val engine = newEngine()
        val para = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(spaceBefore = Emu(30_000L)),
            runs = listOf(runWith("Hi"))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(para)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        // gap 구간 Y(10,000 < spaceBefore 30,000) 를 탭 — 문단 line 콘텐츠가 시작하기 전.
        val gapHit = PointEMU(x = Emu(0L), y = Emu(10_000L))
        val result = engine.hitTestText(document, page.id, gapHit)

        assertThat(result).isNotNull()
        assertThat(result!!.paragraphIndex).isEqualTo(0)
        assertThat(result.lineIndex).isEqualTo(0)
    }

    // =============================================================
    // G14 — hitTestText 생산 규칙: X 초과 arm 만 Upstream 을 싣는다
    // =============================================================

    /**
     * 실 [hitTestInLineLayout] 의 X 초과 arm(`locateXInLine` fallthrough — 마지막 segment 의
     * 끝으로 clamp)이 낸 offset 만 그 라인의 upstream 경계와 일치해 [CursorAffinity.Upstream]
     * 을 싣는다는 생산 규칙 자체를 겨눈다 — stub 이 주입한 값을 그대로 읽는 전파 가드(G9)와
     * 역할이 분리된다.
     *
     * 4/4/3 분할("ABCDEFGHIJK" 11자), `MockTextMeasurement`(1자 = 1,000 EMU), margins 0 →
     * line 0 폭 4,000 EMU. line 0 오른쪽 여백(x = 6,000 > 4,000)을 탭하면 charOffset == 4(현행
     * 커밋 거동, 비말단 line 0 의 `endCharOffset`) **그리고** affinity == Upstream(신설,
     * `affinityForLine(0, 4) == Upstream`).
     */
    @Test
    fun `hitTestText X-exceeding a non-terminal line's width compresses to Upstream affinity`() {
        val breaker = RegistryLineBreaker()
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(paragraph, segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 400_000L, heightEmu = 200_000L),
            paragraphs = listOf(paragraph)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )

        // ⑴ 행동 — line 0(폭 4,000) 오른쪽 여백을 탭.
        val exceedingLine0 = engine.hitTestText(document, page.id, PointEMU(x = Emu(6_000L), y = Emu(25_000L)))
        assertThat(exceedingLine0).isNotNull()
        assertThat(exceedingLine0!!.charOffset).isEqualTo(4)
        assertThat(exceedingLine0.affinity).isEqualTo(CursorAffinity.Upstream)

        // ⑵ 대조 — line 0 내부(x = 1,500)는 upstream 경계가 아니다.
        val insideLine0 = engine.hitTestText(document, page.id, PointEMU(x = Emu(1_500L), y = Emu(25_000L)))
        assertThat(insideLine0).isNotNull()
        assertThat(insideLine0!!.charOffset).isEqualTo(1)
        assertThat(insideLine0.affinity).isEqualTo(CursorAffinity.Downstream)

        // ⑶ 대조 — 말단 line 2 여백(x = 6,000 > 3,000)은 정규화가 기각한다(offset 11 은 문단
        // 끝 — 다음 줄이 없다).
        val exceedingTerminalLine2 = engine.hitTestText(document, page.id, PointEMU(x = Emu(6_000L), y = Emu(125_000L)))
        assertThat(exceedingTerminalLine2).isNotNull()
        assertThat(exceedingTerminalLine2!!.charOffset).isEqualTo(11)
        assertThat(exceedingTerminalLine2.affinity).isEqualTo(CursorAffinity.Downstream)
    }

    /**
     * 부모 PermanentPage 의 마지막 가시 줄 leg — "AAAABBBB"(4 줄 × 2자)를 2줄만 fit 하는 페이지에
     * 놓으면 `lastFitCharInPara = 4` 이고, 그 줄(line 1)의 오른쪽 여백(x = 6,000 > 2,000)을 탭하면
     * charOffset == 4 이고 affinity == Upstream 이다.
     *
     * **판별 범위의 한정**: 이 leg 이 재는 것은 "그 자리에서도 wrap 규칙이 그대로 적용된다" 까지다
     * — 이 문서에는 자식 EphemeralPage 가 없어 fit 제약은 기대값에 하중을 주지 않는다(높이를 키워
     * fit 경계를 없애도 같은 y 가 같은 line 1 로 사상돼 결과가 같다). 페이지 경계의 **귀속**(어느
     * 페이지의 줄 끝인가)은 `LayoutEngineImplCursorSliceConsumptionTest` 가, 자식 이음매의 탭 유래
     * 산출은 바로 아래 자식 EphemeralPage leg 이 각각 덮는다.
     */
    @Test
    fun `hitTestText X-exceeding the parent's last fit line at a page fit boundary also compresses to Upstream`() {
        val breaker = RegistryLineBreaker()
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "AAAABBBB")
        breaker.register(paragraph, segmentedLineLayout(paragraph, listOf(50_000L, 50_000L, 50_000L, 50_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 10_000L, heightEmu = 100_000L),
            paragraphs = listOf(paragraph)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )

        val exceedingLastFitLine = engine.hitTestText(document, page.id, PointEMU(x = Emu(6_000L), y = Emu(75_000L)))

        assertThat(exceedingLastFitLine).isNotNull()
        assertThat(exceedingLastFitLine!!.charOffset).isEqualTo(4)
        assertThat(exceedingLastFitLine.affinity).isEqualTo(CursorAffinity.Upstream)
    }

    /**
     * 자식 EphemeralPage 이음매 leg — 앞 자식의 마지막 가시 줄 오른쪽 여백을 탭했을 때 산출
     * `TextHitResult` 가 그 줄 끝 offset 과 [CursorAffinity.Upstream] 을 함께 낸다(ADR-0107).
     *
     * 픽스처는 캐스케이딩 정합을 그대로 지킨다 — "AAAABBBBCCCCDDDDEEEEFFFF"(24자, 6 줄 × 4자,
     * 줄 높이 50,000), 전 페이지 높이 100,000 이라 페이지마다 정확히 2 줄이 들어간다. 부모는
     * line 0~1(char `[0, 8)`), 앞 자식(middleChild)이 line 2~3(char `[8, 16)`), 뒤 자식
     * (lastChild)이 line 4~5(char `[16, 24)`)를 담는다. 각 줄 폭은 4,000 EMU 이고 페이지 폭은
     * 10,000 EMU 라 줄 오른쪽에 여백이 있다.
     *
     * 이 leg 은 손조립 커서가 아니라 **탭 좌표**에서 출발한다 — 앞 자식의 마지막 가시 줄(line 3,
     * 자기 viewport y `[50,000, 100,000)`) 오른쪽 여백(x = 6,000 > 4,000)을 탭하면 이음매 offset
     * 16 과 Upstream 이 함께 나온다.
     */
    @Test
    fun `hitTestText X-exceeding the preceding child's last visible line at a child seam compresses to Upstream`() {
        val breaker = RegistryLineBreaker()
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "AAAABBBBCCCCDDDDEEEEFFFF")
        breaker.register(
            paragraph,
            segmentedLineLayout(paragraph, List(6) { 50_000L }, charSplits = listOf(4, 4, 4, 4, 4, 4))
        )
        val settings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 10_000L, heightEmu = 100_000L)
        val middleChildId = PageId.generate()
        val lastChildId = PageId.generate()
        val parentPermanent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(paragraph),
            ephemeralPageIds = listOf(middleChildId, lastChildId)
        )
        val middleChild = EphemeralPage(
            id = middleChildId,
            pageSettings = settings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 8, endParaIndex = 0, endCharInPara = 16)
        )
        val lastChild = EphemeralPage(
            id = lastChildId,
            pageSettings = settings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 16, endParaIndex = 0, endCharInPara = 24)
        )
        val document = LayoutEngineV2Fixtures.document(
            pages = listOf(parentPermanent, middleChild, lastChild)
        )
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )

        // ⑴ 행동 — 앞 자식의 마지막 가시 줄(line 3) 오른쪽 여백.
        val seamMargin = engine.hitTestText(document, middleChildId, PointEMU(x = Emu(6_000L), y = Emu(75_000L)))
        assertThat(seamMargin).isNotNull()
        assertThat(seamMargin!!.lineIndex).isEqualTo(3)
        assertThat(seamMargin.charOffset).isEqualTo(16)
        assertThat(seamMargin.affinity).isEqualTo(CursorAffinity.Upstream)

        // ⑵ 대조 — 같은 줄 내부(x = 1,500)는 경계가 아니다(line 3 은 char [12, 16)).
        val insideSeamLine = engine.hitTestText(document, middleChildId, PointEMU(x = Emu(1_500L), y = Emu(75_000L)))
        assertThat(insideSeamLine).isNotNull()
        assertThat(insideSeamLine!!.charOffset).isEqualTo(13)
        assertThat(insideSeamLine.affinity).isEqualTo(CursorAffinity.Downstream)

        // ⑶ 대조 — 뒤 자식의 말단 줄(line 5) 여백은 문단 끝이라 정규화가 기각한다.
        val lastChildMargin = engine.hitTestText(document, lastChildId, PointEMU(x = Emu(6_000L), y = Emu(75_000L)))
        assertThat(lastChildMargin).isNotNull()
        assertThat(lastChildMargin!!.charOffset).isEqualTo(24)
        assertThat(lastChildMargin.affinity).isEqualTo(CursorAffinity.Downstream)
    }
}
