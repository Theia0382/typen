package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokePointSource
import com.starpiece.typen.document.FormulaFontIdentity
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.engine.CaretQueries
import com.starpiece.typen.document.layout.domain.engine.FlowPagination
import com.starpiece.typen.document.layout.domain.engine.FormulaBoxMeasurer
import com.starpiece.typen.document.layout.domain.engine.LassoHitTest
import com.starpiece.typen.document.layout.domain.engine.LineXGeometry
import com.starpiece.typen.document.layout.domain.engine.OverlayHitTest
import com.starpiece.typen.document.layout.domain.engine.PageLayoutMetrics
import com.starpiece.typen.document.layout.domain.engine.PagePromotion
import com.starpiece.typen.document.layout.domain.engine.ParagraphLocator
import com.starpiece.typen.document.layout.domain.engine.SelectionGeometry
import com.starpiece.typen.document.layout.domain.engine.TextHitTester
import com.starpiece.typen.document.PromotionFailureException
import com.starpiece.typen.document.CaretPosition
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.PageTextSlice
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.PromotionResult
import com.starpiece.typen.document.SelectionFragment
import com.starpiece.typen.document.TextHitResult
import com.starpiece.typen.document.layout.VerticalDirection
import com.starpiece.typen.document.layout.VisualLineBounds
import com.starpiece.typen.document.layout.VisualLineNeighbor
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.layout.domain.engine.LineHorizontalPlacement
import com.starpiece.typen.document.layout.domain.engine.ParagraphRangeSplitter
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.TextMeasurement
import com.starpiece.typen.document.LayoutEngine

/**
 * Page-First Domain Model 의 LayoutEngine 표준 구현 — 협력 객체를 조립해 위임하는 파사드.
 *
 * # 구성 (책임 라벨은 layout-engine Spec §1.2)
 *
 * - [PageLayoutMetrics] (`metrics`) — 책임 A · K: contentArea · line layout · fit 경계 · 표시 슬라이스와
 *   캐시 3개(Tier 1 line layout · Tier 3 boundary metric · 이음매 채록 억제 맵)의 유일한 소유자.
 *   캐시 정책과 무효화 표는 그 KDoc 이 소유한다
 * - [FlowPagination] (`pagination`) — 책임 B · C · D · J: EphemeralPage 자동 생성 · 소멸, 문서 layout ·
 *   reflow, PermanentPage 별 흐름 격리
 * - [PagePromotion] (`promotion`) — 책임 E: 격상 commit-or-throw. reflow 는 `pagination` 에 위임
 * - [TextHitTester] · [OverlayHitTest] — 책임 H: 텍스트 · overlay hit test
 * - [CaretQueries] · [SelectionGeometry] — 책임 I: caret · 시각 라인 · 상하 이웃 · 선택 경계. 문단 위치
 *   해상([ParagraphLocator])과 줄 안 X 기하([LineXGeometry])를 함께 쓴다
 *
 * line layout · fit 경계 · 표시 슬라이스를 읽는 협력 객체는 모두 `metrics` 한 인스턴스를 거치므로 레이아웃 ·
 * 렌더 · 질의가 같은 line 격자를 본다
 * ("같은 엔진 인스턴스" 전제 — layout-engine Spec §13.1, ADR-0061 · 0064 · 0066). 이 클래스는 상태를
 * 갖지 않고 위임만 한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. [TextMeasurement] / [ILineBreaker] 는 Domain Layer interface
 * (측정 구현은 `typography`, 줄바꿈 구현은 [com.starpiece.typen.document.layout.domain.engine.LineBreaker] 이고 렌더 스택 조립이
 * 주입한다).
 *
 * @param textMeasurement 텍스트 폭/높이 측정 interface — [LineXGeometry] 가 쓴다
 * @param lineBreaker 줄 바꿈 계산 interface — [PageLayoutMetrics] 가 쓴다
 * @param cacheConfig 캐시 entry 한도 설정 (default: LayoutEngine Spec §13.2 — Tier 1 2,000 /
 *                    Tier 2 200 (정보적 — 측정 구현체 위임) / Tier 3 500).
 * @param logger 이음매 불일치 · caret 격자 불일치 · 상하 이웃 해상 관측 채널 — 앱의 렌더 스택 조립(편집 화면 · PDF ·
 *               썸네일)은 DI 의 실 [Logger] 를 넘겨 세 매체 모두 감지를 남긴다.
 * @param formulaFonts 수식 폰트의 정체 — [LineXGeometry] 가 수식 자리의 폭을 잴 때 저장 결과의 유효 판정에 쓴다
 *
 * @see LayoutEngine
 * @see <a href="docs/Specs/layout-engine/layout-engine-spec.md">LayoutEngine Spec</a>
 */
class LayoutEngineImpl(
    textMeasurement: TextMeasurement,
    lineBreaker: ILineBreaker,
    cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default(),
    logger: Logger,
    formulaFonts: FormulaFontIdentity
) : LayoutEngine {

    /** 캐시 3개의 유일한 소유자 — 계산 · 표시 슬라이스 · 무효화. line 격자를 읽는 협력 객체가 이 인스턴스를 공유한다. */
    internal val metrics = PageLayoutMetrics(lineBreaker, cacheConfig, logger, LineHorizontalPlacement(JustifyUnits()))

    /** EphemeralPage 자동 생성 · 소멸과 문서 layout · reflow. */
    internal val pagination = FlowPagination(metrics)

    /** 격상 commit-or-throw. */
    internal val promotion = PagePromotion(pagination, DocumentValidator.create(), ParagraphRangeSplitter())

    /** 올가미 선택 판정 — 이 엔진의 부품. */
    private val lassoHits = LassoHitTest()

    /** overlay hit test — 이 엔진의 부품. */
    private val overlayHits = OverlayHitTest()

    private val lineX = LineXGeometry(textMeasurement, FormulaBoxMeasurer(formulaFonts, textMeasurement))
    private val locator = ParagraphLocator(metrics)
    private val textHits = TextHitTester(metrics, lineX)
    private val caret = CaretQueries(metrics, locator, lineX, logger, logIdentity = this)
    private val selection = SelectionGeometry(metrics, locator, lineX)

    override fun layoutDocument(document: Document): Document = pagination.layoutDocument(document)

    override fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphId>
    ): Document = pagination.applyTextFlowChange(document, changedPermanentPageIds, invalidatedParagraphIds)

    override fun computeContentArea(pageSettings: PageSettings): RectEMU = metrics.computeContentArea(pageSettings)

    override fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Emu
    ): ParagraphLineLayout? = metrics.getLineLayout(document, paragraphId, contentWidthEmu)

    override fun computePageTextSlice(document: Document, pageId: PageId): PageTextSlice? =
        metrics.computePageTextSlice(document, pageId)

    override fun invalidateAllCaches() = metrics.invalidateAllCaches()

    @Throws(PromotionFailureException::class)
    override fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement?
    ): PromotionResult = promotion.promote(document, ephemeralPageId, newOverlay)

    override fun hitTestText(document: Document, pageId: PageId, pointPageLocal: PointEMU): TextHitResult? =
        textHits.hitTestText(document, pageId, pointPageLocal)

    override fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU,
        isCandidate: (PageElement) -> Boolean
    ): PageElement? = overlayHits.hitTestOverlay(document, pageId, pointPageLocal, isCandidate)

    override fun hitTestLasso(
        document: Document,
        pageId: PageId,
        lasso: List<PointEMU>,
        isCandidate: (PageElement) -> Boolean,
        strokePoints: (StrokeElement) -> StrokePointSource
    ): List<PageElement> = lassoHits.select(document, pageId, lasso, isCandidate, strokePoints)

    override fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): CaretPosition? = caret.resolveCaretPosition(document, paragraphId, charOffset, affinity)

    override fun locateVisualLine(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): VisualLineBounds? = caret.locateVisualLine(document, paragraphId, charOffset, affinity)

    override fun resolveVerticalNeighbor(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        direction: VerticalDirection,
        goalXInContent: Emu
    ): VisualLineNeighbor? =
        caret.resolveVerticalNeighbor(document, paragraphId, charOffset, affinity, direction, goalXInContent)

    override fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphId,
        startCharOffset: Int,
        endParagraphId: ParagraphId,
        endCharOffset: Int
    ): List<SelectionFragment> =
        selection.resolveSelectionBounds(document, startParagraphId, startCharOffset, endParagraphId, endCharOffset)

    override fun measureRunsWidth(runs: List<Run>): Emu = lineX.measureRunsWidth(runs)
}
