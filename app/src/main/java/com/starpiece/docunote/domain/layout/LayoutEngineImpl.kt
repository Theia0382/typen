package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.cache.LineLayoutCache
import com.starpiece.docunote.domain.layout.cache.PageBoundaryCache
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.TextHitResult

/**
 * Page-First Domain Model (v2) 의 LayoutEngine 표준 구현.
 *
 * # 책임 영역 (본 Iter 2 — DOCUNOTE-152)
 *
 * spec v0.3 §3 ~ §6 + §12 의 알고리즘을 v2 entity (DOCUNOTE-150 산출물) 위에서 직접 구현:
 *   - **A**: Layout 계산 (TextFlow → Page Layout — §3) → Stage 2 영역
 *   - **B**: EphemeralPage 자동 생성 (Auto-Creation — §4) → Stage 3 영역
 *   - **C**: EphemeralPage 자동 소멸 (Auto-Disposal — §5) → Stage 3 영역
 *   - **D**: Reflow (§6) → Stage 4 영역
 *   - **J**: PermanentPage 별 흐름 격리 (I-FP5 자연 보장 — §6.4) → Stage 4 영역
 *   - **K**: 3-tier LRU 캐시 (§12) → **Stage 5 영역 (본 파일 본 Stage)**
 *
 * 책임 영역 외 (E / F / G / H — 격상 / Split / Merge / Hit Test / cursor query) 는 인터페이스
 * default body `TODO("DOCUNOTE-XXX")` 사용 — 본 클래스 override 없음 (DI5 옵션 B).
 *
 * # Stage 2 산출 (책임 A)
 *
 * Stage 2 는 LayoutEngine spec v0.3 §3 의 Layout 계산 알고리즘을 구현한다:
 *   - [computeContentArea] — pageSettings → contentArea (margins 적용)
 *   - [getLineLayout] — Tier 1 (lineLayout) 캐시 hit / miss + ILineBreaker 위임
 *   - [computeFitRange] — char-level boundary 검출 (spec §3.4)
 *   - [getBoundaryMetric] — Tier 3 (boundaryMetric) 조회
 *
 * # Stage 3 산출 (책임 B / C — 본 Stage)
 *
 * 본 Stage 는 LayoutEngine spec v0.3 §4 (Auto-Creation) + §5 (Auto-Disposal) 의 알고리즘을
 * char-level FlowRange 단위로 구현한다:
 *   - [layoutDocument] — Auto-Creation / Auto-Disposal 통합 + 새 Document 반환 (Stage 2 의
 *     캐시 갱신만 수행하는 패턴을 v2 immutable copy-on-write 패턴으로 격상)
 *   - [autoCreateForPermanentPage] — spec §4.2 의 알고리즘 (내부 helper, Stage 4 Reflow 가 재사용)
 *   - [autoDisposeForPermanentPage] — spec §5.2 의 알고리즘 (내부 helper, Stage 4 Reflow 가 재사용)
 *   - [computeFitRangeForViewport] — spec §4.2 의 viewport 한정 fit 검출 (단일 EphemeralPage
 *     viewport 에 들어가는 char range 산출, Stage 2 [computeFitRange] 와 분리된 helper)
 *   - I-LE1 단조 증가 invariant 검증 (cascading 무한 루프 차단, spec §4.4)
 *
 * # Stage 4 산출 (책임 D / J — 본 Stage)
 *
 * 본 Stage 는 LayoutEngine spec v0.3 §6 (Reflow) + §6.4 (PermanentPage 흐름 격리 — I-FP5)
 * 의 알고리즘을 char-level FlowRange 단위로 구현한다:
 *   - [applyTextFlowChange] — spec §6.2 Reflow 4-step orchestration (책임 D)
 *     + spec §6.4 I-FP5 흐름 격리 (책임 J) — `changedPermanentPageIds` 안 PermanentPage 만
 *     순회, 다른 PermanentPage 인스턴스/캐시 영향 0
 *   - [invalidateLineLayoutForParagraphs] — Tier 1 (lineLayout) 캐시 paragraph-level 무효화
 *     (Stage 5 LRU 본격 구현 시 동일 시그니처로 정밀화)
 *   - Stage 3 helper [autoCreateForPermanentPage] / [autoDisposeForPermanentPage] 재사용
 *
 * # Stage 5 산출 (책임 K — 본 Stage)
 *
 * 본 Stage 는 LayoutEngine spec v0.3 §12 (캐싱 정책) + §13.2 (LayoutCacheConfig) 의 3-tier LRU
 * 캐시를 본격 구현. Stage 2 ~ 4 의 unbounded `mutableMapOf` 임시 캐시를 LRU 로 정밀화:
 *   - **Tier 1** (Paragraph lineLayout) — [LineLayoutCache] (capacity = `cacheConfig.maxLineLayoutEntries`,
 *     spec default 2,000). 키: `(ParagraphId, contentWidthEmu, lineSpacing)`.
 *   - **Tier 2** (Run baseline) — **본 클래스 자체 캐시 보유 X** (spec §12.2 정합).
 *     `ITextMeasurement` 구현체 (Presentation Layer 의 `AndroidTextMeasurement` /
 *     `PaintPool` / `FontMetrics`) 가 자체 캐시 관리 (UDQ-3 결정). 본 클래스는 매 호출마다
 *     `textMeasurement.getBaselineOffset(format)` / `getTextHeight(format)` 위임만 수행.
 *   - **Tier 3** (Page boundary metric) — [PageBoundaryCache] (capacity =
 *     `cacheConfig.maxBoundaryMetricEntries`, spec default 500). 키: `PageId`.
 *
 * # 캐시 무효화 정책 (spec §12.4)
 *
 * | 트리거 | Tier 1 | Tier 2 | Tier 3 |
 * |--------|:------:|:------:|:------:|
 * | paragraph.runs / paragraph.format 변경 | [invalidateLineLayoutForParagraphs] | (위임) | [invalidatePageBoundaryFor] (호출자 책임) |
 * | pageSettings 변경 | [invalidateLineLayoutForParagraphs] (해당 PermanentPage 의 모든 paragraph) | (위임) | [invalidatePageBoundaryFor] (해당 PageId + 자식) |
 * | flowRange 변경 (EphemeralPage) | - | - | [invalidatePageBoundaryFor] (해당 EphemeralPageId) |
 * | ITextMeasurement / 폰트 변경 | [invalidateAllCaches] | (위임 측 정책) | [invalidateAllCaches] |
 *
 * # 본 Stage 영역 외
 *
 * 다음 메서드 / 항목은 본 Stage 에서 본문 작성 금지:
 *   - v1 호환 wrapper 7 메서드 — Stage 6
 *   - 단위 테스트 (LayoutCacheTest 등) — Stage 7
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. [textMeasurement] / [lineBreaker] 는 Domain Layer interface
 * (Presentation Layer 가 구현체 주입 — DI 정합).
 *
 * @property textMeasurement 텍스트 폭/높이 측정 interface (D8 정합 — DOCUNOTE-149 Stage 2)
 * @property lineBreaker 줄 바꿈 계산 interface
 * @property defaultDpi 기본 DPI — `ILineBreaker.calculateLineLayout(paragraph, contentWidthEMU, dpi)` 위임 시 사용.
 *                      Presentation Layer DI factory 가 디바이스 dpi 또는 PDF 표준 dpi (72f) 등을 주입.
 * @property cacheConfig 3-tier LRU 캐시 entry 한도 설정 (default: spec v0.3 §13.2 — Tier 1
 *                      2,000 / Tier 2 200 (정보적 — PaintPool 위임) / Tier 3 500). 본 Stage 5
 *                      LRU 본격 구현 시 init 블록에서 캐시 capacity 로 적용.
 *
 * @see LayoutEngine
 * @see ITextMeasurement
 * @see ILineBreaker
 * @see LayoutCacheConfig
 * @see LineLayoutCache
 * @see PageBoundaryCache
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3</a>
 */
class LayoutEngineImpl(
    private val textMeasurement: ITextMeasurement,
    private val lineBreaker: ILineBreaker,
    private val defaultDpi: Float = CoordinateSystem.DEFAULT_DPI,
    private val cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
) : LayoutEngine {

    // ===== 3-tier LRU 캐시 (Stage 5 — 책임 K) =====

    /**
     * Tier 1 (Paragraph lineLayout) LRU 캐시 — spec v0.3 §12.1 / §13.2.
     *
     * 키: `(ParagraphId, contentWidthEmu, lineSpacing)` ([LineLayoutCache.Key]).
     * 값: [ParagraphLineLayout].
     * Capacity: [cacheConfig].`maxLineLayoutEntries` (spec default 2,000).
     *
     * # 무효화 트리거 (spec §12.4)
     *
     * | 트리거 | 적용 |
     * |--------|------|
     * | paragraph.runs / paragraph.format 변경 | [invalidateLineLayoutForParagraphs] (paragraphId 매칭 evict) |
     * | pageSettings 변경 | [invalidateLineLayoutForParagraphs] (해당 PermanentPage 의 모든 paragraphId 전달) |
     * | ITextMeasurement / 폰트 변경 | [invalidateAllCaches] (전체 evict) |
     *
     * # LRU 동작
     *
     * `accessOrder = true` 의 LinkedHashMap 으로 capacity 초과 시 가장 오래 사용되지 않은
     * (least recently used) entry 자동 evict. spec §13.2 의 default 2,000 entries 는 1,000
     * paragraph 문서 (각 paragraph 가 2 종 contentWidth 변형) 기준 hit ~100% 보장.
     */
    private val lineLayoutCache: LineLayoutCache = LineLayoutCache(
        maxEntries = cacheConfig.maxLineLayoutEntries
    )

    /**
     * Tier 3 (Page boundary metric) LRU 캐시 — spec v0.3 §12.3 / §13.2.
     *
     * 키: [PageId].
     * 값: [PageBoundaryMetric] (contentArea + lastFitParaIndex/CharInPara + paragraphTopOffsets).
     * Capacity: [cacheConfig].`maxBoundaryMetricEntries` (spec default 500).
     *
     * # 무효화 트리거 (spec §12.4)
     *
     * | 트리거 | 적용 |
     * |--------|------|
     * | pageSettings 변경 | [invalidatePageBoundaryFor] (해당 PageId + 자식 EphemeralPage Ids) |
     * | flow.paragraphs 변경 (PermanentPage) | [invalidatePageBoundaryFor] (해당 PermanentPageId + 자식) |
     * | flowRange 변경 (EphemeralPage) | [invalidatePageBoundaryFor] (해당 EphemeralPageId) |
     * | ITextMeasurement / 폰트 변경 | [invalidateAllCaches] (전체 evict) |
     */
    private val boundaryMetricCache: PageBoundaryCache = PageBoundaryCache(
        maxEntries = cacheConfig.maxBoundaryMetricEntries
    )

    // ===== Tier 2 (Run baseline) — 본 클래스 자체 캐시 보유 X =====

    /**
     * **Tier 2 (Run baseline) 위임 명시** — spec v0.3 §12.2 / UDQ-3 정합.
     *
     * Run baseline / 텍스트 높이 캐시는 **LayoutEngine 자체가 보유하지 않습니다**.
     * [textMeasurement] 구현체 (Presentation Layer 의 `AndroidTextMeasurement` /
     * `PaintPool` / `FontMetrics`) 가 자체 정책으로 캐시 관리:
     *   - 키: `TextFormat` hash
     *   - 값: `getBaselineOffset(format)` / `getTextHeight(format)` 결과
     *     (Android `Paint.getFontMetrics()` 비용 회피)
     *   - 무효화: `ITextMeasurement` 구현체 자체의 정책 — 폰트 / DPI 변경 시.
     *     LayoutEngine 측은 별도 무효화 액션 불필요.
     *
     * [LayoutCacheConfig.maxBaselineEntries] (spec default 200) 는 *정보적* 필드 — 실제
     * eviction 은 [textMeasurement] 측 정책 (DIP — 측정 비용 최적화는 측정 abstraction 의 책임).
     *
     * 본 클래스는 매 호출마다 [textMeasurement] 위임만 수행 — `lineBreaker.calculateLineLayout`
     * 안에서 [textMeasurement] 가 호출되며, baseline / height 측정 자체의 cache hit / miss 는
     * Presentation Layer 에서 처리됨.
     */
    @Suppress("unused") // 위임 명시 KDoc — 코드 본문 영역 0
    private val tier2BaselineCacheNote: Unit = Unit

    // ===== Stage 2 영역 (책임 A — Layout 계산 + boundary 검출 char-level) =====

    /**
     * spec v0.3 §3.1 — `contentArea` 산출.
     *
     * `pageSettings.pageSize - margins` 의 직사각형을 Page-local EMU 좌표 [RectEMU] 로 반환.
     *
     * # Long → Int narrowing 정책
     *
     * [com.starpiece.docunote.domain.document.model.PageSize] / [com.starpiece.docunote.domain.document.model.PageMargins]
     * 의 EMU 값은 Domain Model spec v0.2 §3.10 정합으로 [Long]. [RectEMU] 는 좌표 [Int].
     * spec v0.2 §3.10 의 Long 도입 사유 (Custom A0+ 등 매우 큰 페이지 표현 여유) 가 본 Stage
     * 의 일반 Page 범위 (A4 = 7,560,000 EMU, A0 = 30,243,000 EMU 미만) 에서는
     * `Int.MAX_VALUE` (2,147,483,647) 안에 안정적으로 들어가므로 narrowing 안전.
     * 향후 매우 큰 페이지 (Custom 비표준) 도입 시 [RectEMU] 자체의 Long 확장 (별도 이슈)
     * 영역에서 일괄 정정.
     *
     * @param pageSettings Page 의 설정 (pageSize + margins)
     * @return contentArea (Page-local EMU)
     */
    override fun computeContentArea(pageSettings: PageSettings): RectEMU {
        val left = pageSettings.margins.left.toInt()
        val top = pageSettings.margins.top.toInt()
        val right = (pageSettings.pageSize.widthEmu - pageSettings.margins.right).toInt()
        val bottom = (pageSettings.pageSize.heightEmu - pageSettings.margins.bottom).toInt()
        return RectEMU(left = left, top = top, right = right, bottom = bottom)
    }

    /**
     * spec v0.3 §3 + §4 + §5 — 문서 전체 layout 계산 + Auto-Creation + Auto-Disposal.
     *
     * 본 Stage 3 영역 — Stage 2 의 캐시 갱신 패턴을 v2 immutable copy-on-write 패턴으로
     * 격상하여 자식 EphemeralPage chain 을 적극 갱신한 새 [Document] 반환.
     *
     * # 처리 (Stage 3 영역)
     *
     * 1. Document.pages 안 모든 PermanentPage 순회
     * 2. 각 PermanentPage P 마다:
     *    a. contentArea 산출 ([computeContentArea]) + line layout / boundary metric 캐시 갱신
     *       ([computeAndCachePermanentPageLayout])
     *    b. Auto-Creation ([autoCreateForPermanentPage]) — boundary 초과분이 있으면 자식
     *       EphemeralPage chain 신규 생성 (cascading + I-LE1 단조 증가 검증)
     *    c. Auto-Disposal ([autoDisposeForPermanentPage]) — 빈 char range 자식 제거 (D10)
     * 3. PermanentPage 별 흐름 격리 (I-FP5) — 한 PermanentPage 의 Auto-Creation/Disposal 이
     *    다른 PermanentPage 영향 0. 본 메서드는 단순 순차 순회로 자연 보장.
     * 4. 모든 PermanentPage 처리 후 갱신된 [Document] 반환 (입력과 다른 인스턴스)
     *
     * # immutable copy-on-write 패턴
     *
     * Document / PermanentPage / EphemeralPage 는 모두 `class` 정의 (data class 아님 — UDQ-5
     * 옵션 A 정합) 으로 `.copy()` 자동 생성 안 됨. 명시적 새 인스턴스 생성으로 갱신:
     *   - PermanentPage: 새 PermanentPage 인스턴스 (id / pageSettings / overlays / flow 보존, ephemeralPageIds 갱신)
     *   - EphemeralPage: 새 EphemeralPage 인스턴스 (id / pageSettings / overlays 보존, flowRange 갱신)
     *   - Document: 새 Document 인스턴스 (id / metadata 보존, pages 갱신)
     *
     * # 본 Stage 영역 외 (Stage 4 Reflow)
     *
     * 본 메서드는 *전체 재계산* 패턴 — 모든 PermanentPage 의 자식 chain 을 폐기 후 새로 생성.
     * Reflow ([applyTextFlowChange] — Stage 4) 가 incremental 갱신 (변경된 PermanentPage 만
     * cascading) 을 도입. Stage 3 helper [autoCreateForPermanentPage] /
     * [autoDisposeForPermanentPage] 는 Stage 4 가 그대로 재사용.
     *
     * @param document 입력 문서
     * @return Auto-Creation / Auto-Disposal 후 갱신된 [Document] (immutable copy-on-write)
     */
    override fun layoutDocument(document: Document): Document {
        // Stage 3 의 *전체 재계산* 패턴: 모든 PermanentPage 의 자식 chain 을 폐기 후 새로 생성.
        // pages 의 순회는 PermanentPage 만 대상으로 — 기존 EphemeralPage 들은 자식 chain 재계산
        // 결과로 자연스럽게 교체됨.
        var current = document
        for (page in document.pages) {
            if (page is PermanentPage) {
                // 1. line layout / boundary metric 캐시 갱신 (Stage 2)
                computeAndCachePermanentPageLayout(page)

                // 2. 동일 PermanentPage 인스턴스에 대해 Auto-Creation + Auto-Disposal 적용.
                // current Document 안에서 동일 PageId 로 검색하여 갱신 흐름을 이어간다 (cascading
                // 중간에 Document 가 다른 PermanentPage 들을 보유하더라도 격리 유지 — I-FP5).
                val refreshed = current.pages.firstOrNull { it.id == page.id } as? PermanentPage
                    ?: page
                current = autoCreateForPermanentPage(current, refreshed)

                // Auto-Creation 직후의 P 인스턴스를 다시 찾아 Auto-Disposal 적용
                val afterCreate = current.pages.firstOrNull { it.id == page.id } as? PermanentPage
                    ?: refreshed
                current = autoDisposeForPermanentPage(current, afterCreate)
            }
        }
        return current
    }

    /**
     * spec v0.3 §3.2 + §12.1 — paragraph 의 line layout 조회 (캐시 hit / miss 분기).
     *
     * Tier 1 (lineLayout) 캐시 hit 시 캐시 결과 반환, miss 시 [lineBreaker] 위임 + 캐시 store.
     *
     * # 검색 정책
     *
     * Document.pages 안 모든 PermanentPage 의 `flow.paragraphs` 를 순회하여 paragraphId 일치
     * paragraph 검색. 일치 paragraph 가 없으면 null 반환.
     *
     * # ILineBreaker 위임
     *
     * `lineBreaker.calculateLineLayout(paragraph, contentWidthEmu, defaultDpi)` 호출.
     * dpi 는 본 클래스의 [defaultDpi] 사용 (DI factory 가 디바이스 dpi 또는 PDF 표준 dpi 등 주입).
     *
     * @param document 입력 문서 (paragraphId 검색용)
     * @param paragraphId 조회 대상 paragraph 식별자
     * @param contentWidthEmu 줄 바꿈 기준 너비 (EMU, 일반적으로 [computeContentArea] 결과의 width)
     * @return 캐시 또는 신규 산출된 [ParagraphLineLayout], paragraph 가 Document 안에 없으면 null
     */
    override fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Int
    ): ParagraphLineLayout? {
        val paragraph = findParagraph(document, paragraphId) ?: return null
        return getOrComputeLineLayout(paragraph, contentWidthEmu)
    }

    /**
     * spec v0.3 §12.4 — Tier 1 + Tier 3 캐시 전체 evict.
     *
     * # 호출 시점
     *
     * - `ITextMeasurement` 구현체 변경 (DPI / 폰트 변경)
     * - 글로벌 lineSpacing 정책 변경
     * - 디버깅 / 테스트 목적의 강제 무효화
     *
     * # Tier 2 (Run baseline) — 위임 영역
     *
     * Tier 2 는 본 클래스 자체 캐시 보유 X (spec §12.2). 본 메서드는 Tier 2 evict 호출 안 함 —
     * `ITextMeasurement` 구현체 (`AndroidTextMeasurement` / `PaintPool`) 가 자체 정책으로 evict.
     *
     * # 호출자 책임 (Tier 2 동기 evict 필요 시)
     *
     * 호출자가 폰트 / DPI 변경으로 Tier 2 도 동기 evict 가 필요한 경우, 본 메서드 호출 직전 또는
     * 직후에 `textMeasurement.clearCache()` 등 [ITextMeasurement] 측 evict API 별도 호출.
     */
    override fun invalidateAllCaches() {
        lineLayoutCache.clear()
        boundaryMetricCache.clear()
    }

    // ===== Stage 2 helper — 본 Stage 본문 영역 (책임 A) =====

    /**
     * PermanentPage 의 layout 산출 + 캐시 갱신.
     *
     * 1. contentArea 산출 ([computeContentArea])
     * 2. P.flow.paragraphs 순회 — 각 paragraph 의 line layout 산출 + Tier 1 store
     * 3. paragraph 별 누적 Y 오프셋 산출 (Page-local, contentArea.top 기준)
     * 4. computeFitRange(P) — char-level boundary 검출
     * 5. PageBoundaryMetric store (Tier 3)
     *
     * @param page PermanentPage
     */
    private fun computeAndCachePermanentPageLayout(page: PermanentPage) {
        val contentArea = computeContentArea(page.pageSettings)
        val contentWidthEmu = contentArea.width
        val paragraphs = page.flow.paragraphs

        // paragraph 별 line layout 산출 + Tier 1 캐시 store
        // 동시에 paragraph 별 totalHeight + spaceBefore + spaceAfter 누적 합산
        val paragraphTopOffsets = mutableListOf<Int>()
        var accumulatedY = 0
        for (paragraph in paragraphs) {
            paragraphTopOffsets.add(accumulatedY)
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
            // ParagraphFormat.spaceBefore / spaceAfter 가 v2 도메인에 없는 경우, 0 으로 처리.
            // 본 Iter 1 시점의 ParagraphFormat 은 alignment / leftIndent / rightIndent /
            // firstLineIndent / lineSpacing / pageBreakBefore 만 보유 (TextFormat.kt 정의).
            // spec v0.3 §3.3 의 spaceBefore / spaceAfter 는 향후 ParagraphFormat 확장 영역
            // (별도 이슈) — 본 Stage 는 0 으로 가정.
            accumulatedY += lineLayout.totalHeight
        }

        // boundary 검출 (char-level)
        val (lastFitParaIndex, lastFitCharInPara) = computeFitRange(page, contentArea)

        // Tier 3 (PageBoundaryMetric) LRU 캐시 store — capacity 초과 시 자동 evict
        // (Stage 5 — PageBoundaryCache.removeEldestEntry 위임)
        boundaryMetricCache.put(
            pageId = page.id,
            metric = PageBoundaryMetric(
                pageId = page.id,
                contentArea = contentArea,
                lastFitParaIndex = lastFitParaIndex,
                lastFitCharInPara = lastFitCharInPara,
                paragraphTopOffsets = paragraphTopOffsets.toList()
            )
        )
    }

    /**
     * spec v0.3 §3.4 — char-level boundary 검출.
     *
     * PermanentPage `P` 의 contentArea.height 안에 들어가는 char-level 위치
     * `(lastFitParaIndex, lastFitCharInPara)` 를 산출. 줄 단위 분할 (line break boundary) 로
     * paragraph 한 페이지 초과 케이스 (paragraph 안 char range 단위 분할) 표현.
     *
     * # 산출 패턴
     *
     * - paragraph 통째 fit (paragraph height ≤ 남은 높이) → 다음 paragraph 진행
     * - paragraph 첫 줄도 못 들어감 → `(i, 0)` 반환 (paragraph 통째로 다음 자식으로)
     * - paragraph 일부 fit → 들어가는 마지막 line 의 `endCharOffset` 으로 분할 → `(i, endCharOffset)` 반환
     * - 모든 paragraph fit → `(P.flow.paragraphs.size, 0)` 반환 (boundary 만족)
     *
     * # spaceBefore / spaceAfter 처리 (현재 ParagraphFormat 미보유)
     *
     * 본 Iter 1 ParagraphFormat 은 spaceBefore / spaceAfter 미보유. spec v0.3 §3.4 의 의사코드
     * 는 두 값을 paraHeightTotal 에 가산하지만 본 Stage 는 0 가정 (`paraHeightTotal = totalHeight`).
     * 향후 ParagraphFormat 확장 시 (별도 이슈) 가산 추가.
     *
     * @param page PermanentPage
     * @param contentArea Page-local contentArea (margins 적용 후)
     * @return `(lastFitParaIndex, lastFitCharInPara)` — fit 영역 마지막 paragraph index +
     *         paragraph 안 char offset (exclusive)
     */
    private fun computeFitRange(
        page: PermanentPage,
        contentArea: RectEMU
    ): Pair<Int, Int> {
        val contentWidthEmu = contentArea.width
        val contentHeight = contentArea.height
        val paragraphs = page.flow.paragraphs

        var accumulatedHeight = 0
        for ((i, paragraph) in paragraphs.withIndex()) {
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
            // spec §3.3: paraHeightTotal = spaceBefore + totalHeight + spaceAfter.
            // 현재 ParagraphFormat 미지원 → spaceBefore = spaceAfter = 0.
            val paraHeightTotal = lineLayout.totalHeight

            if (accumulatedHeight + paraHeightTotal <= contentHeight) {
                // paragraph 통째 fit
                accumulatedHeight += paraHeightTotal
                continue
            }

            // paragraph 일부 또는 전체가 boundary 초과 — 줄 단위 분할
            val availableHeight = contentHeight - accumulatedHeight
            if (availableHeight <= 0) {
                // paragraph 자체가 시작도 못 함 — 통째로 다음 자식으로
                return Pair(i, 0)
            }

            var lineHeightAcc = 0
            var lastFitLineIndex = -1
            for ((lineIdx, line) in lineLayout.lines.withIndex()) {
                if (lineHeightAcc + line.lineHeight > availableHeight) break
                lineHeightAcc += line.lineHeight
                lastFitLineIndex = lineIdx
            }

            if (lastFitLineIndex < 0) {
                // 첫 줄도 못 들어감 — paragraph 통째로 다음 자식으로
                return Pair(i, 0)
            }

            // 들어가는 마지막 line 의 끝 char offset = paragraph 안 줄 분할 위치
            val lastFitCharInPara = lineLayout.lines[lastFitLineIndex].endCharOffset
            return Pair(i, lastFitCharInPara)
        }

        // 모든 paragraph fit — boundary 만족
        return Pair(paragraphs.size, 0)
    }

    /**
     * Tier 1 (lineLayout) LRU 캐시 조회 / 산출 / store.
     *
     * 1. [LineLayoutCache.Key] (paragraphId × contentWidthEmu × lineSpacing) 으로 hit 확인
     * 2. miss 시 [lineBreaker.calculateLineLayout] 호출 ([defaultDpi] 위임).
     *    위임 안에서 [textMeasurement] 가 호출되며, 이때의 baseline / height 측정 cache (Tier 2)
     *    는 [textMeasurement] 자체 정책 (spec §12.2 위임).
     * 3. 결과 store + 반환. capacity 초과 시 가장 오래 사용되지 않은 entry 자동 evict
     *    ([LineLayoutCache.removeEldestEntry] 위임).
     *
     * @param paragraph 산출 대상 paragraph
     * @param contentWidthEmu 줄 바꿈 기준 너비 (EMU)
     * @return [ParagraphLineLayout] (캐시 또는 신규 산출)
     */
    private fun getOrComputeLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Int
    ): ParagraphLineLayout {
        val key = LineLayoutCache.Key(
            paragraphId = paragraph.id,
            contentWidthEmu = contentWidthEmu,
            lineSpacing = paragraph.format.lineSpacing
        )
        lineLayoutCache.get(key)?.let { return it }
        val computed = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu, defaultDpi)
        lineLayoutCache.put(key, computed)
        return computed
    }

    /**
     * Document.pages 안 모든 PermanentPage 의 `flow.paragraphs` 검색.
     *
     * 일치 paragraphId 가 있으면 [Paragraph] 반환, 없으면 null.
     */
    private fun findParagraph(document: Document, paragraphId: ParagraphId): Paragraph? {
        for (page in document.pages) {
            if (page is PermanentPage) {
                page.flow.paragraphs.firstOrNull { it.id == paragraphId }?.let { return it }
            }
        }
        return null
    }

    /**
     * PageId 의 boundary metric 조회 (Tier 3 캐시 hit / miss).
     *
     * Stage 3 의 Auto-Creation / Stage 4 의 Reflow 가 본 메서드를 통해 boundary metric 조회.
     * 본 Stage 는 외부 노출 인터페이스에는 없으므로 internal — 향후 Stage 가 필요 시 인터페이스 추가.
     *
     * @param pageId 조회 대상 PageId
     * @return [PageBoundaryMetric] (캐시 hit) 또는 null (캐시 miss — [layoutDocument] 미호출)
     */
    @Suppress("unused") // Stage 3 / 4 가 사용
    internal fun getBoundaryMetric(pageId: PageId): PageBoundaryMetric? =
        boundaryMetricCache.get(pageId)

    // ===== Stage 3 helper — 본 Stage 본문 영역 (책임 B — Auto-Creation) =====

    /**
     * spec v0.3 §4.2 — PermanentPage `P` 의 boundary 초과분을 자식 EphemeralPage chain 으로
     * 자동 생성 (char range 단위, cascading + I-LE1 단조 증가 검증).
     *
     * # 알고리즘 (의사코드 → 본 구현)
     *
     * ```
     * 1. (lastFitParaIndex, lastFitCharInPara) = computeFitRange(P, contentArea)  // Stage 2
     * 2. flowEnd = (P.flow.paragraphs.size, 0)
     * 3. if pBoundaryEnd == flowEnd → P 자체로 모든 paragraph cover, EphemeralPage 0 (자식 chain 폐기)
     * 4. (remainingStartPara, remainingStartChar) = pBoundaryEnd
     *    while remaining < flowEnd:
     *      a. childContentArea = computeContentArea(P.pageSettings)  // EphemeralPage pageSettings 부모 사본 — I-EP2
     *      b. (childEndPara, childEndChar) = computeFitRangeForViewport(
     *           P.flow.paragraphs, remainingStart..flowEnd, childContentArea)
     *      c. I-LE1 검증: (childEnd) > (remainingStart) (사전적), 위반 시 throw DomainInvariantViolation("...", "I-LE1")
     *      d. 새 EphemeralPage 생성 (id = generate(), flowRange = (remainingStart -> childEnd))
     *      e. remainingStart = childEnd
     * 5. P.ephemeralPageIds 갱신 + Document.pages 갱신 (P 위치에 updatedP + 직후에 newEphemerals 삽입)
     * ```
     *
     * # cascading 보장 (spec §4.3)
     *
     * `while` 루프가 boundary 초과분을 자식 chain 으로 자연 분배. 각 iteration 에서 자식
     * EphemeralPage 의 contentArea 안에 들어가지 않는 char range 가 다음 EphemeralPage 로
     * 이동 — 모든 char range 가 분배될 때까지 chain 확장.
     *
     * # I-LE1 단조 증가 (spec §4.4)
     *
     * `(childEndPara, childEndChar) > (remainingStartPara, remainingStartChar)` (사전적)
     * 이 위반되면 cascading 무한 루프 가능 — invariant 위반으로 즉시
     * [DomainInvariantViolation] (`invariantId = "I-LE1"`) throw.
     *
     * 정상 케이스에서는 [computeFitRangeForViewport] 가 viewport 안에 최소 1 line 또는
     * 1 paragraph 를 분배하여 단조 증가가 자연 보장됨. 비정상 케이스 (contentArea.height
     * 가 line 1 개 분도 안 되거나 [ILineBreaker] 가 빈 line 을 반환하는 등) 에서만 위반 가능.
     *
     * # I-FP5 흐름 격리 (spec §6.4)
     *
     * 본 메서드는 인자 PermanentPage `P` 의 자식 chain 만 갱신. Document.pages 의 다른
     * PermanentPage 들은 instance 그대로 보존 — 다른 PermanentPage 의 흐름 영향 0.
     *
     * # immutable copy-on-write
     *
     * - 새 PermanentPage 인스턴스 (id / pageSettings / overlays / flow 보존, ephemeralPageIds 갱신)
     * - 새 EphemeralPage 인스턴스들 (각각 새 PageId)
     * - 새 Document 인스턴스 (id / metadata 보존, pages 갱신)
     *
     * # invariant 보장 (요약 — spec §4.4)
     *
     * | Invariant | 보장 방식 |
     * |-----------|----------|
     * | I-D2 (`pages.first()` PermanentPage) | P 위치 보존 + EphemeralPage 들은 P 직후 삽입 |
     * | I-D3 (orphan 금지) | 새 EphemeralPage 들은 즉시 P.ephemeralPageIds 등록 |
     * | I-D4 (sequence 일치) | EphemeralPage 들의 Document.pages 안 등장 순서 = P.ephemeralPageIds 순서 |
     * | I-PP4 (자식 flowRange 인접 결합) | 인접 자식의 endChar == 다음 자식의 startChar (cascading 자연 보장) |
     * | I-EP1 (overlays empty) | 새 EphemeralPage 는 `overlays = emptyList()` |
     * | I-EP2 (pageSettings 부모 사본) | `pageSettings = P.pageSettings` |
     * | I-EP3 (start <= end 사전적) | [FlowRange.init] 자체 검증 |
     * | I-EP4 (char range 가 부모 흐름 안 유효) | endParaIndex <= P.flow.paragraphs.size (computeFitRangeForViewport 제약) |
     * | I-LE1 (cascading 단조 증가) | while 루프 안에서 검증, 위반 시 throw |
     *
     * @param document 입력 Document (인자 [page] 포함)
     * @param page Auto-Creation 대상 PermanentPage (Document.pages 안에 존재해야 함)
     * @return Auto-Creation 후 갱신된 [Document] (P 의 ephemeralPageIds + Document.pages 갱신)
     * @throws DomainInvariantViolation cascading 단조 증가 위반 시 (I-LE1)
     */
    internal fun autoCreateForPermanentPage(
        document: Document,
        page: PermanentPage
    ): Document {
        val contentArea = computeContentArea(page.pageSettings)
        val (lastFitParaIndex, lastFitCharInPara) = computeFitRange(page, contentArea)
        val flowEndPara = page.flow.paragraphs.size
        val flowEndChar = 0

        // 사전적 비교: pBoundaryEnd == flowEnd → P 자체로 모든 paragraph cover, 자식 chain 0
        if (lastFitParaIndex == flowEndPara && lastFitCharInPara == flowEndChar) {
            // 기존 자식 chain 이 있으면 폐기 (전체 재계산 패턴 — Stage 3 의 단순화)
            if (page.ephemeralPageIds.isEmpty()) {
                return document
            }
            return replacePermanentPage(
                document = document,
                oldPageId = page.id,
                newPermanentPage = newPermanentPageWithChildren(page, emptyList()),
                newEphemeralChildren = emptyList()
            )
        }

        // boundary 초과분 — 자식 EphemeralPage chain 신규 생성
        var remainingStartPara = lastFitParaIndex
        var remainingStartChar = lastFitCharInPara
        val newEphemeralPages = mutableListOf<EphemeralPage>()
        val newEphemeralIds = mutableListOf<PageId>()

        while (compareTuple(remainingStartPara, remainingStartChar, flowEndPara, flowEndChar) < 0) {
            // EphemeralPage 의 contentArea 는 부모 PermanentPage 의 pageSettings 사본 (I-EP2)
            // 으로부터 계산 — 본 단순 케이스에서는 동일 contentArea.
            val childContentArea = computeContentArea(page.pageSettings)
            val (childEndPara, childEndChar) = computeFitRangeForViewport(
                paragraphs = page.flow.paragraphs,
                startPara = remainingStartPara,
                startChar = remainingStartChar,
                endPara = flowEndPara,
                endChar = flowEndChar,
                contentArea = childContentArea
            )

            // I-LE1: 사전적 단조 증가 검증 — (childEnd) > (remainingStart). 동등 (childEnd ==
            // remainingStart) 이면 viewport 가 단 1 line / 1 paragraph 도 수용 못 함 → 무한 루프.
            if (compareTuple(
                    childEndPara, childEndChar,
                    remainingStartPara, remainingStartChar
                ) <= 0
            ) {
                throw DomainInvariantViolation(
                    message = "EphemeralPage cascading flowRange not monotonic: " +
                            "remainingStart=($remainingStartPara, $remainingStartChar) → " +
                            "childEnd=($childEndPara, $childEndChar). " +
                            "PageId=${page.id.raw}, contentArea.height=${childContentArea.height}",
                    invariantId = "I-LE1"
                )
            }

            val newId = PageId.generate()
            val newE = EphemeralPage(
                id = newId,
                pageSettings = page.pageSettings.copy(),  // I-EP2 — 부모 사본
                overlays = emptyList(),                    // I-EP1
                flowRange = FlowRange(
                    startParaIndex = remainingStartPara,
                    startCharInPara = remainingStartChar,
                    endParaIndex = childEndPara,
                    endCharInPara = childEndChar
                )
            )
            newEphemeralPages.add(newE)
            newEphemeralIds.add(newId)

            remainingStartPara = childEndPara
            remainingStartChar = childEndChar
        }

        // 부모 P 의 ephemeralPageIds 갱신 + Document.pages 갱신 (P + 새 자식들)
        val updatedPermanent = newPermanentPageWithChildren(page, newEphemeralIds)
        return replacePermanentPage(
            document = document,
            oldPageId = page.id,
            newPermanentPage = updatedPermanent,
            newEphemeralChildren = newEphemeralPages
        )
    }

    // ===== Stage 3 helper — 본 Stage 본문 영역 (책임 C — Auto-Disposal) =====

    /**
     * spec v0.3 §5.2 — PermanentPage `P` 의 자식 EphemeralPage 들 중 빈 char range
     * (`(start) == (end)` 사전적 동등) 자동 제거 (D10 트리거).
     *
     * # 알고리즘 (의사코드 → 본 구현)
     *
     * ```
     * 1. orphanIds = []
     * 2. for childId in P.ephemeralPageIds:
     *      child = document.findPage(childId)
     *      if child.flowRange 가 빈 char range → orphanIds.add(childId)
     * 3. if orphanIds.isEmpty() → 변경 없음, document 그대로 반환
     * 4. P.ephemeralPageIds 에서 orphanIds 제거 + Document.pages 에서 orphanIds 제거
     * ```
     *
     * # cascading 소멸 (spec §5.3)
     *
     * Auto-Creation ([autoCreateForPermanentPage]) 의 *전체 재계산* 패턴이 잉여 자식을
     * 자연 정리하므로, 본 메서드는 *안전망* 역할 — Reflow (Stage 4) 의 incremental 갱신 시
     * 빈 범위로 수렴한 자식이 누락되지 않도록 cleanup.
     *
     * # invariant 보장 (요약 — spec §5.4)
     *
     * | Invariant | 보장 방식 |
     * |-----------|----------|
     * | I-D3 (orphan 금지) | P.ephemeralPageIds + Document.pages 동시 제거 |
     * | I-D4 (sequence 일치) | 동시 제거로 자연 보장 |
     * | I-PP3 (char range cover) | 빈 char range 자식 제거는 cover 합집합에 영향 0 |
     * | I-PP4 (gap 없음) | reflow 가 인접 자식들의 flowRange 를 인접 결합으로 수렴시킨 후 호출 전제 |
     *
     * # immutable copy-on-write
     *
     * - 변경 없음 시 입력 [document] 인스턴스 그대로 반환 (no-op fast path)
     * - 변경 있음 시 새 PermanentPage / 새 Document 인스턴스 반환
     *
     * @param document 입력 Document (인자 [page] 포함)
     * @param page Auto-Disposal 대상 PermanentPage (Document.pages 안에 존재해야 함)
     * @return Auto-Disposal 후 갱신된 [Document], 변경 없으면 입력 그대로
     */
    internal fun autoDisposeForPermanentPage(
        document: Document,
        page: PermanentPage
    ): Document {
        if (page.ephemeralPageIds.isEmpty()) return document

        // 1. 빈 char range 자식 식별
        val orphanIds = mutableListOf<PageId>()
        for (childId in page.ephemeralPageIds) {
            val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage
                ?: continue
            // D10 트리거: (startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)
            // 사전적 동등 (FlowRange.init 이 start <= end 보장 — 동등이면 빈 범위)
            val isEmptyRange = child.flowRange.startParaIndex == child.flowRange.endParaIndex &&
                child.flowRange.startCharInPara == child.flowRange.endCharInPara
            if (isEmptyRange) {
                orphanIds.add(childId)
            }
        }

        if (orphanIds.isEmpty()) return document

        // 2. P.ephemeralPageIds 갱신 + Document.pages 에서 orphan 제거
        val orphanSet = orphanIds.toSet()
        val updatedEphemeralIds = page.ephemeralPageIds.filterNot { it in orphanSet }
        val updatedPermanent = newPermanentPageWithChildren(page, updatedEphemeralIds)
        val updatedPages = document.pages.mapNotNull { p ->
            when {
                p.id == page.id -> updatedPermanent
                p.id in orphanSet -> null
                else -> p
            }
        }
        return Document(
            id = document.id,
            pages = updatedPages,
            metadata = document.metadata
        )
    }

    // ===== Stage 3 helper — 내부 유틸 (Document / Page 갱신, viewport fit) =====

    /**
     * 새 PermanentPage 인스턴스 — id / pageSettings / overlays / flow 보존, ephemeralPageIds 만 갱신.
     *
     * PermanentPage 가 `data class` 가 아닌 `class` 이므로 `.copy()` 자동 생성 안 됨.
     * Stage 3 의 Auto-Creation / Auto-Disposal 이 P.ephemeralPageIds 만 갱신하는 패턴을
     * 표준화한다 (Stage 4 Reflow 도 재사용).
     *
     * @param original 원본 PermanentPage (id / pageSettings / overlays / flow 보존)
     * @param newEphemeralPageIds 갱신된 자식 EphemeralPage PageId 리스트 (정렬된 순서)
     * @return 새 PermanentPage 인스턴스
     */
    private fun newPermanentPageWithChildren(
        original: PermanentPage,
        newEphemeralPageIds: List<PageId>
    ): PermanentPage = PermanentPage(
        id = original.id,
        pageSettings = original.pageSettings,
        overlays = original.overlays,
        flow = original.flow,
        ephemeralPageIds = newEphemeralPageIds
    )

    /**
     * Document.pages 갱신 — `oldPageId` 위치의 PermanentPage 를 [newPermanentPage] 로 교체하고
     * 직후에 [newEphemeralChildren] 삽입. 기존 자식 EphemeralPage 들 (oldPageId 의 다음 위치
     * 부터 다른 PermanentPage 직전까지) 은 모두 제거 (전체 재계산 패턴).
     *
     * # 보장
     *
     * - I-D2 (`pages.first()` PermanentPage): oldPageId 가 PermanentPage 이므로 위치 보존
     * - I-D3 (orphan 금지): 새 EphemeralPage 들의 PageId 가 [newPermanentPage].ephemeralPageIds
     *   에 등록되어 있어야 함 (호출자 책임)
     * - I-D4 (sequence 일치): EphemeralPage 들의 등장 순서 = [newEphemeralChildren] 순서 =
     *   [newPermanentPage].ephemeralPageIds 순서 (호출자가 동일 순서 전달)
     * - I-FP5 (PermanentPage 흐름 격리): 다른 PermanentPage 인스턴스는 그대로 보존
     *
     * @param document 입력 Document
     * @param oldPageId 교체 대상 PermanentPage 의 PageId
     * @param newPermanentPage 새 PermanentPage 인스턴스 (oldPageId 와 동일 PageId)
     * @param newEphemeralChildren 새 자식 EphemeralPage 들 (정렬된 순서)
     * @return 갱신된 Document 인스턴스
     */
    private fun replacePermanentPage(
        document: Document,
        oldPageId: PageId,
        newPermanentPage: PermanentPage,
        newEphemeralChildren: List<EphemeralPage>
    ): Document {
        // 1. oldPageId 의 위치 검색
        val oldIndex = document.pages.indexOfFirst { it.id == oldPageId }
        if (oldIndex < 0) {
            // PermanentPage 가 Document.pages 안에 없음 — 호출자 계약 위반.
            // Domain Layer 순수성으로 RuntimeException 사용 (DomainInvariantViolation 은 spec
            // 의 I-* invariant 위반 표현 전용).
            throw IllegalArgumentException(
                "PermanentPage with id=${oldPageId.raw} not found in Document.pages"
            )
        }

        // 2. oldIndex 직후의 EphemeralPage 들 (다른 PermanentPage 직전까지) 의 끝 인덱스
        // 산출 — 본 Stage 의 *전체 재계산* 패턴은 기존 자식 chain 을 모두 폐기.
        var skipEnd = oldIndex + 1
        while (skipEnd < document.pages.size && document.pages[skipEnd] is EphemeralPage) {
            skipEnd++
        }

        // 3. 새 pages 구성: [0, oldIndex) + newPermanentPage + newEphemeralChildren + [skipEnd, size)
        val updatedPages = buildList(document.pages.size + newEphemeralChildren.size) {
            for (i in 0 until oldIndex) add(document.pages[i])
            add(newPermanentPage)
            addAll(newEphemeralChildren)
            for (i in skipEnd until document.pages.size) add(document.pages[i])
        }
        return Document(
            id = document.id,
            pages = updatedPages,
            metadata = document.metadata
        )
    }

    /**
     * spec v0.3 §4.2 — viewport 한정 fit 검출.
     *
     * [computeFitRange] 가 PermanentPage 전체 paragraphs 에 대해 fit 영역을 검출하는 반면,
     * 본 helper 는 **시작점 `(startPara, startChar)` 부터** 단일 EphemeralPage viewport
     * (height = `contentArea.height`) 안에 들어가는 char range 를 검출하여
     * `(endPara, endChar)` 를 반환한다. 종료 상한 `(endPara, endChar)` 도 인자로 전달되어
     * (`(remainingEndPara, remainingEndChar)` = `(paragraphs.size, 0)`) 그 이상으로는 진행
     * 안 함.
     *
     * # 알고리즘
     *
     * ```
     * 1. accumulatedHeight = 0
     * 2. for paraIndex in startPara..endPara:
     *      if paraIndex == endPara && endChar == 0 → break (상한 도달)
     *      lineLayout = getOrComputeLineLayout(paragraphs[paraIndex], contentArea.width)
     *      // paragraph 안 시작 line 검색 — paraIndex == startPara 이면 startChar 가 속한 line 부터
     *      startLineIdx = if paraIndex == startPara
     *          → lineLayout.findLineIndexForOffset(startChar) (startChar > 0 일 때) 또는 0
     *        else 0
     *      for lineIdx in startLineIdx until lineLayout.lines.size:
     *          if accumulatedHeight + line.lineHeight > contentArea.height
     *              → return (paraIndex, lineLayout.lines[lineIdx-1 또는 startLineIdx-1].endCharOffset)
     *              (들어가는 마지막 line 의 endCharOffset, 또는 한 줄도 못 들어갔으면 startChar 그대로)
     *          accumulatedHeight += line.lineHeight
     *      // paragraph 통째 fit (또는 paragraph 안 startChar 이후 모든 line fit) → 다음 paragraph
     * 3. 모든 paragraph 가 endPara 까지 fit → return (endPara, endChar) (상한 도달)
     * ```
     *
     * # paragraph 안 시작 line 처리
     *
     * `paraIndex == startPara && startChar > 0` 인 경우, paragraph 의 첫 line 부터가 아니라
     * `startChar` 가 속한 line 부터 viewport 에 분배. [LineInfo.endCharOffset] (DI3 — Stage 1
     * 신규 필드) 으로 paragraph-안 char offset 직접 매핑.
     *
     * # ParagraphFormat.spaceBefore / spaceAfter
     *
     * 현재 ParagraphFormat 미보유 — spec §3.4 의 `paraHeightTotal = spaceBefore + totalHeight
     * + spaceAfter` 는 `totalHeight` 만 사용 (추후 ParagraphFormat 확장 시 보강).
     *
     * @param paragraphs 부모 PermanentPage 의 `flow.paragraphs`
     * @param startPara viewport 시작 paragraph index (inclusive)
     * @param startChar viewport 시작 paragraph 안 char offset (inclusive)
     * @param endPara viewport 상한 paragraph index (exclusive — `(endPara, endChar)` tuple 기준)
     * @param endChar viewport 상한 paragraph 안 char offset (exclusive)
     * @param contentArea 단일 EphemeralPage viewport 의 contentArea (height 가 분배 한도)
     * @return `(viewportEndPara, viewportEndChar)` — viewport 안에 들어가는 마지막 char-level 위치
     */
    private fun computeFitRangeForViewport(
        paragraphs: List<Paragraph>,
        startPara: Int,
        startChar: Int,
        endPara: Int,
        endChar: Int,
        contentArea: RectEMU
    ): Pair<Int, Int> {
        val contentWidthEmu = contentArea.width
        val contentHeight = contentArea.height
        var accumulatedHeight = 0

        var paraIndex = startPara
        var charInParaCursor = startChar
        while (paraIndex < paragraphs.size) {
            // 상한 도달 검사 — (paraIndex, charInParaCursor) >= (endPara, endChar)
            if (compareTuple(paraIndex, charInParaCursor, endPara, endChar) >= 0) {
                return Pair(endPara, endChar)
            }

            val paragraph = paragraphs[paraIndex]
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
            val lines = lineLayout.lines

            if (lines.isEmpty()) {
                // 빈 paragraph (Run 0 개 또는 빈 텍스트) — paragraph 자체 height 0 으로 간주
                // 하고 다음 paragraph 진행. paragraph 경계는 (paraIndex + 1, 0).
                paraIndex++
                charInParaCursor = 0
                continue
            }

            // paragraph 안 시작 line 검색
            // paraIndex == startPara && charInParaCursor > 0 인 경우만 lookup 필요.
            val startLineIdx = if (paraIndex == startPara && charInParaCursor > 0) {
                // startChar 가 속한 line 의 index (해당 line 의 endCharOffset 이 startChar 보다 큰 첫 line)
                lines.indexOfFirst { it.endCharOffset > charInParaCursor }
                    .let { if (it < 0) lines.size - 1 else it }
            } else {
                0
            }

            // line 단위 분배 — startLineIdx 부터 시작
            var lastFitLineIdx = -1
            for (lineIdx in startLineIdx until lines.size) {
                val line = lines[lineIdx]
                if (accumulatedHeight + line.lineHeight > contentHeight) break
                accumulatedHeight += line.lineHeight
                lastFitLineIdx = lineIdx
            }

            if (lastFitLineIdx < 0) {
                // 첫 line 조차 viewport 에 안 들어감 → 현재 위치 그대로 반환 (paragraph
                // 자체가 시작도 못 한 상태). I-LE1 단조 증가는 호출자 ([autoCreateForPermanentPage])
                // 가 검증 — 여기서는 invariant 위반 책임 없음, 단순히 진행 안 함을 표현.
                return Pair(paraIndex, charInParaCursor)
            }

            // paragraph 안 마지막 fit line 의 endCharOffset = paragraph-안 char offset (exclusive)
            val lastFitEndChar = lines[lastFitLineIdx].endCharOffset

            // paragraph 통째 fit 판정 — startLineIdx 가 0 이면 paragraph 통째 fit 가능,
            // 그 외에는 paragraph 안 부분 fit 만 가능.
            val isWholeParagraphFit = (lastFitLineIdx == lines.size - 1)
            if (isWholeParagraphFit) {
                // 다음 paragraph 진행 — 상한 도달 검사
                paraIndex++
                charInParaCursor = 0
                if (compareTuple(paraIndex, charInParaCursor, endPara, endChar) >= 0) {
                    return Pair(endPara, endChar)
                }
                continue
            } else {
                // paragraph 안 부분 fit — 분할 위치 반환
                // 단, 상한 (endPara, endChar) 을 초과하면 상한 으로 clamp
                if (compareTuple(paraIndex, lastFitEndChar, endPara, endChar) > 0) {
                    return Pair(endPara, endChar)
                }
                return Pair(paraIndex, lastFitEndChar)
            }
        }

        // 모든 paragraphs 소진 — 상한 (endPara, endChar) 가 (paragraphs.size, 0) 인 경우 자연 도달
        return Pair(paragraphs.size, 0)
    }

    /**
     * 사전적 (lexicographic) tuple 비교 — `(aPara, aChar)` vs `(bPara, bChar)`.
     *
     * - 음수: `(aPara, aChar) < (bPara, bChar)`
     * - 0: 동등
     * - 양수: `(aPara, aChar) > (bPara, bChar)`
     *
     * Stage 3 Auto-Creation 의 cascading + I-LE1 검증 + viewport 상한 검사에서 사용.
     */
    private fun compareTuple(aPara: Int, aChar: Int, bPara: Int, bChar: Int): Int {
        if (aPara != bPara) return aPara.compareTo(bPara)
        return aChar.compareTo(bChar)
    }

    // ===== Stage 4 영역 (책임 D — Reflow + 책임 J — PermanentPage 흐름 격리 I-FP5) =====

    /**
     * spec v0.3 §6.2 Reflow 4-step + §6.4 PermanentPage 흐름 격리 (I-FP5).
     *
     * # 알고리즘 (4-step orchestration)
     *
     * 본 Stage 는 spec §6.2 의 Reflow 4-step 을 [changedPermanentPageIds] 안 각 PermanentPage
     * 마다 순차 적용:
     *
     * ```
     * for pageId in changedPermanentPageIds:
     *   page = current.findPage(pageId) as? PermanentPage ?: continue
     *
     *   // Step 1: lineLayout 캐시 무효화 (paragraph-level)
     *   invalidateLineLayoutForParagraphs(invalidatedParagraphIds)
     *
     *   // Step 2: Auto-Disposal — 빈 char range 자식 제거
     *   //   (spec §6.2 의 의사코드는 Auto-Create 가 Auto-Dispose 직전이지만, 본 구현은
     *   //   *전체 재계산* 패턴이므로 dispose-first 가 안전 — 빈 chunk 제거 후 새 chunk 생성)
     *   current = autoDisposeForPermanentPage(current, page)
     *
     *   // Step 3: Auto-Creation — char-level cascading + I-LE1 검증 (Stage 3 재사용)
     *   //   refreshed 검색: dispose 후 P 인스턴스가 변경되었으므로 동일 PageId 로 재조회
     *   refreshed = current.pages.firstOrNull { it.id == pageId } as? PermanentPage ?: page
     *   current = autoCreateForPermanentPage(current, refreshed)
     *
     *   // Step 4: boundary metric 캐시 갱신 (PageId 별 — Tier 3)
     *   //   autoCreateForPermanentPage 의 결과 P 인스턴스에 대해 재산출 + cache store
     *   afterCreate = current.pages.firstOrNull { it.id == pageId } as? PermanentPage ?: refreshed
     *   computeAndCachePermanentPageLayout(afterCreate)
     * ```
     *
     * # 4-step 순서 사유 (Auto-Dispose → Auto-Create)
     *
     * Stage 3 의 [autoCreateForPermanentPage] 는 **전체 재계산 패턴** — 기존 자식 EphemeralPage
     * chain 을 모두 폐기 후 새로 생성. spec §6.2 의 의사코드는 Auto-Create 직후 Auto-Dispose
     * (잉여 정리) 패턴이지만, *전체 재계산 패턴* 에서는 Auto-Create 결과로 빈 chunk 가 생성될
     * 가능성 자체가 거의 없음 (computeFitRangeForViewport 가 strict 단조 증가 → I-LE1 검증).
     *
     * 본 Stage 는 다음 사유로 **dispose-first → create-after** 순서 적용:
     *   1. 직전 Editor 변경 (paragraph 삭제 / 텍스트 흡수) 으로 기존 자식의 flowRange 가 빈
     *      char range 로 수렴할 수 있음 — 먼저 cleanup
     *   2. cleanup 후 Auto-Create 가 *깨끗한 P.ephemeralPageIds 상태* 위에서 새 chain 산출
     *   3. Auto-Create 의 *전체 재계산 패턴* 자체가 잉여 chunk 를 생성하지 않으므로 사후 dispose
     *      불필요
     *
     * # I-FP5 흐름 격리 보장 (spec §6.4 — 책임 J)
     *
     * 본 메서드는 [changedPermanentPageIds] 안 PageId 만 순회. 다른 PermanentPage 들의 인스턴스
     * 와 자식 EphemeralPage chain 은 [autoDisposeForPermanentPage] / [autoCreateForPermanentPage]
     * 의 [replacePermanentPage] private helper 가 자연 보존 (oldIndex 직후 영역 안에서만 동작).
     *
     * **격리 보장 매트릭스**:
     *
     * | 항목 | 보장 방식 |
     * |------|---------|
     * | 다른 PermanentPage 인스턴스 보존 | `replacePermanentPage` 가 oldIndex / skipEnd 범위 외 page 인스턴스 그대로 복사 |
     * | 다른 PermanentPage 의 paragraph 인스턴스 영향 0 | invalidateLineLayoutForParagraphs 가 paragraphId 매칭 entry 만 evict |
     * | 다른 PermanentPage 의 boundary metric cache 영향 0 | computeAndCachePermanentPageLayout 가 page.id 만 store (Tier 3) |
     * | 다른 PermanentPage 의 자식 EphemeralPage chain 영향 0 | replacePermanentPage 가 oldIndex 직후 EphemeralPage 들만 교체 |
     *
     * # cascading reflow 단조 증가 검증 (UDQ-4 / I-LE1)
     *
     * 본 메서드 자체는 cascading 검증 코드 없음 — Stage 3 의 [autoCreateForPermanentPage] 안에
     * 이미 I-LE1 검증 (`compareTuple <= 0` 시 `DomainInvariantViolation("...", "I-LE1")` throw)
     * 이 포함되어 있어 본 메서드는 호출만 수행. 비정상 case 시 throw 가 본 메서드 호출 stack
     * 으로 자연 전파.
     *
     * # invalidatedParagraphIds 처리
     *
     * `invalidatedParagraphIds` 는 [changedPermanentPageIds] 안 PermanentPage 들의 paragraph 일부
     * 만 invalidate 가 필요한 case (예: 텍스트 입력으로 단일 paragraph 만 변경된 경우) 에 사용.
     * empty set 인 경우 (default) 보수적으로 캐시 무효화 0 — Auto-Create 가 자체 cache hit 활용.
     * 호출자가 명시적으로 invalidate 대상을 전달해야 정확한 reflow.
     *
     * # immutable copy-on-write
     *
     * Stage 3 의 [autoCreateForPermanentPage] / [autoDisposeForPermanentPage] 의 immutable
     * copy-on-write 패턴이 그대로 cascading. 본 메서드는 새 [Document] 인스턴스 반환.
     *
     * @param document 입력 문서
     * @param changedPermanentPageIds reflow 대상 PermanentPage 식별자 set (I-FP5 격리 — 본
     *                                set 안 PermanentPage 만 처리)
     * @param invalidatedParagraphIds Tier 1 lineLayout 캐시 무효화 대상 paragraph 식별자 set
     *                                (default: empty — 캐시 무효화 0)
     * @return reflow 후 갱신된 [Document] (immutable copy-on-write)
     * @throws com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
     *         I-LE1 cascading 단조 증가 위반 시 (Stage 3 [autoCreateForPermanentPage] 가 throw)
     */
    override fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphId>
    ): Document {
        // I-FP5 격리: 빈 set fast path — 변경 없음
        if (changedPermanentPageIds.isEmpty()) return document

        // Step 1: lineLayout 캐시 무효화 (paragraph-level — Tier 1)
        // 전체 changedPermanentPageIds 처리 전에 한 번만 무효화 (paragraph 별 evict 는 idempotent).
        if (invalidatedParagraphIds.isNotEmpty()) {
            invalidateLineLayoutForParagraphs(invalidatedParagraphIds)
        }

        var current = document
        for (pageId in changedPermanentPageIds) {
            // I-FP5 격리: changedPermanentPageIds 안 PermanentPage 만 처리. EphemeralPage /
            // 부재 PageId 는 무시 (Editor 는 부모 PermanentPage 만 변경 — spec §6.4).
            val page = current.pages.firstOrNull { it.id == pageId } as? PermanentPage ?: continue

            // Step 2: Auto-Disposal — 빈 char range 자식 제거 (Stage 3 helper)
            current = autoDisposeForPermanentPage(current, page)

            // Step 3: Auto-Creation — char-level cascading + I-LE1 검증 (Stage 3 helper)
            // dispose 후 P 인스턴스가 변경된 경우 동일 PageId 로 재조회 (immutable copy-on-write
            // 패턴으로 새 인스턴스가 생성됨).
            val refreshed = current.pages.firstOrNull { it.id == pageId } as? PermanentPage
                ?: page
            current = autoCreateForPermanentPage(current, refreshed)

            // Step 4: boundary metric 캐시 갱신 (PageId 별 — Tier 3)
            // Auto-Creation 결과의 P 인스턴스 (자식 chain 갱신 후) 에 대해 재산출 + Tier 3 store.
            // computeAndCachePermanentPageLayout 는 P 의 자체 contentArea / paragraphTopOffsets /
            // (lastFitParaIndex, lastFitCharInPara) 만 산출 — 자식 EphemeralPage 들의 boundary
            // metric 은 본 Stage 영역 외 (자식들의 boundary metric 은 후속 이슈 DOCUNOTE-153/154
            // 가 필요 시 산출 — 현재 Tier 3 cache 는 PermanentPage entry 만 store).
            val afterCreate = current.pages.firstOrNull { it.id == pageId } as? PermanentPage
                ?: refreshed
            computeAndCachePermanentPageLayout(afterCreate)
        }

        return current
    }

    /**
     * Tier 1 (lineLayout) LRU 캐시 paragraph-level 무효화 — spec §12.4 무효화 매트릭스의
     * "paragraph.runs / paragraph.format 변경" 트리거 적용 helper.
     *
     * # 위임
     *
     * Stage 5 의 LRU 본격 구현으로 본 helper 는 [LineLayoutCache.invalidateForParagraphs] 위임.
     * paragraphId 매칭 entry 를 모든 contentWidthEmu / lineSpacing 차원에서 일괄 evict.
     *
     * # idempotent
     *
     * 동일 paragraphId 를 두 번 호출해도 결과 동일 — Stage 4 의 Reflow 4-step 안 호출이 안전.
     *
     * @param paragraphIds 무효화 대상 paragraph 식별자 set
     */
    internal fun invalidateLineLayoutForParagraphs(paragraphIds: Set<ParagraphId>) {
        lineLayoutCache.invalidateForParagraphs(paragraphIds)
    }

    /**
     * Tier 3 (PageBoundaryMetric) LRU 캐시 PageId-level 무효화 — spec §12.4 무효화 매트릭스의
     * "pageSettings 변경" / "flow.paragraphs 변경" / "flowRange 변경 (EphemeralPage)" 트리거 적용
     * helper. **Stage 5 신규 산출물**.
     *
     * # 위임
     *
     * [PageBoundaryCache.invalidateForPages] 위임. 단순 PageId 매칭 evict.
     *
     * # 호출자 책임 (cascading 자식 chain)
     *
     * spec §12.4 의 "PermanentPage + 자식" 무효화는 본 메서드 단일 호출로 표현 — 호출자가
     * `invalidatePageBoundaryFor(setOf(permanentId) + childEphemeralIds)` 형식으로 자식 chain
     * 까지 합쳐서 전달. 본 메서드는 호출자가 명시적으로 전달한 set 만 evict.
     *
     * # idempotent
     *
     * 동일 PageId 를 두 번 호출해도 결과 동일.
     *
     * @param pageIds 무효화 대상 PageId set (PermanentPage / EphemeralPage 모두 포함 가능)
     */
    internal fun invalidatePageBoundaryFor(pageIds: Set<PageId>) {
        boundaryMetricCache.invalidateForPages(pageIds)
    }

    // ===== DOCUNOTE-153 Stage 1 — paragraph split helper (E 격상 6-step 의 Step 1 영역) =====

    /**
     * spec v0.3 §7.2 Step 1 + Planning §3.1.1 — `flowRange` 가 가리키는 char range 를
     * `paragraphs` 에서 추출하면서 (필요 시) paragraph 를 split.
     *
     * # 책임
     *
     * 부모 PermanentPage `parentPermanent` 의 `flow.paragraphs` 에서
     * `ephemeralPage.flowRange` (4-tuple `(startParaIndex, startCharInPara, endParaIndex,
     * endCharInPara)`) 가 가리키는 char range 를 추출하여 격상 후의 새 PermanentPage
     * (spec 의 E') 의 `flow.paragraphs` 후보를 산출한다. 동시에 격상 후의 부모 PermanentPage
     * (spec 의 updated P) 의 `flow.paragraphs` 후보 (잔여) 를 산출한다.
     *
     * # 두 케이스 (Planning §3.1.1)
     *
     * **Case A — 경계 정렬** (`startCharInPara == 0 && endCharInPara == 0`):
     *   paragraph 가 단일 페이지 안에 fit 한 일반 케이스. paragraph 인스턴스 그대로 분배 —
     *   split 0, 새 ParagraphId 발급 0, 새 RunId 발급 0. ParagraphFormat / Run 인스턴스 보존
     *   (UDQ-1 / UDQ-7 — immutable copy 패턴, instance 동등 자연 보장).
     *
     * **Case B — paragraph split** (`startCharInPara > 0 || endCharInPara > 0`):
     *   paragraph 한 페이지 초과 케이스. start side / end side 의 paragraph 를 두 개로
     *   split 하여 char range 가 paragraph 경계로 재정렬. split 시 새 [ParagraphId.generate]
     *   발급 (D2). [splitRunsAtCharOffset] 가 Run 들의 split 을 처리 (Run 가로지름 시 새
     *   [RunId.generate], 경계 정렬 시 RunId 보존 — UDQ-7).
     *
     * # `startParaIndex == endParaIndex` 단일 paragraph 케이스
     *
     * 동일 paragraph 안에서 두 번 split (`(0, startCharInPara)` + `(startCharInPara,
     * endCharInPara)` + `(endCharInPara, paragraph 끝)`). 좌측 / 우측은 `forP` 에, 가운데는
     * `extracted` 에 분배. 새 ParagraphId 3 개 발급 (좌 / 가운데 / 우, 단 좌 또는 우가
     * empty paragraph 인 경우 발급 생략).
     *
     * # ParagraphFormat 복제 정책 (UDQ-1)
     *
     * paragraph split 시 새 paragraph 들은 `paragraph.format` 인스턴스를 그대로 공유 —
     * [com.starpiece.docunote.domain.document.model.ParagraphFormat] 자체가 immutable
     * `data class` 이므로 instance share 가 안전. 깊은 복사 불필요.
     *
     * # 인자 / 반환
     *
     * @param paragraphs 부모 PermanentPage 의 `flow.paragraphs` (격상 직전 상태).
     * @param flowRange `ephemeralPage.flowRange` — 격상 대상 char range.
     * @return Triple:
     *   - first ([extractedParagraphs]): 격상 후 새 PermanentPage `E'` 의 `flow.paragraphs` 후보.
     *   - second ([paragraphsForUpdatedPermanent]): 격상 후 부모 PermanentPage `updated P` 의
     *     `flow.paragraphs` 후보 (잔여).
     *   - third ([ParagraphSplitInfo]): split 메타정보 — 본 이슈는 사용 안 함, 단위 테스트
     *     검증 보조용 (UDQ-7 / R2 의 helper 동작 검증).
     *
     * # 단위 테스트 분리
     *
     * 본 helper 의 단위 테스트는 `LayoutEngineImplParagraphSplitTest` 가 담당 — Stage 6 의
     * promote 통합 테스트와 별개. helper 자체의 Case A / Case B / surrogate pair 보정 / RunId
     * 보존 정책을 직접 검증한다.
     *
     * # 본 Stage 영역 외
     *
     * - promote 본문 (`promote(document, ephemeralPageId, newOverlay): Document`) — Stage 2 영역
     * - I-FP3 invariant 검증 — Stage 2 영역
     * - findParentPermanentPage / validatePromotionInvariants — Stage 2 영역
     */
    internal fun extractCharRangeWithParagraphSplit(
        paragraphs: List<Paragraph>,
        flowRange: FlowRange
    ): Triple<List<Paragraph>, List<Paragraph>, ParagraphSplitInfo> {
        val startParaIndex = flowRange.startParaIndex
        val startCharInPara = flowRange.startCharInPara
        val endParaIndex = flowRange.endParaIndex
        val endCharInPara = flowRange.endCharInPara

        // Case A — 경계 정렬: startCharInPara == 0 && endCharInPara == 0
        // paragraph 인스턴스 그대로 분배 (split 0).
        if (startCharInPara == 0 && endCharInPara == 0) {
            val extractedParagraphs = paragraphs.subList(startParaIndex, endParaIndex).toList()
            val paragraphsForUpdatedPermanent = buildList(paragraphs.size) {
                addAll(paragraphs.subList(0, startParaIndex))
                addAll(paragraphs.subList(endParaIndex, paragraphs.size))
            }
            return Triple(extractedParagraphs, paragraphsForUpdatedPermanent, ParagraphSplitInfo.empty())
        }

        // Case B — paragraph split 필요
        // start side / end side 의 paragraph 를 분할하여 char range 를 paragraph 경계로 재정렬.
        val originalParagraphIds = mutableListOf<ParagraphId>()
        val splitMappings = mutableMapOf<ParagraphId, List<ParagraphId>>()

        // === 단일 paragraph 안 분할 (startParaIndex == endParaIndex) ===
        if (startParaIndex == endParaIndex) {
            // 동일 paragraph 안에서 (0, startCharInPara) + (startCharInPara, endCharInPara) +
            // (endCharInPara, paragraph 끝) 3 분할. 좌 / 우는 forP 에, 가운데는 extracted 에 분배.
            val originalParagraph = paragraphs[startParaIndex]
            originalParagraphIds.add(originalParagraph.id)

            // 1차 split: charOffset = startCharInPara → 좌 (0..startCharInPara) + 우 (startCharInPara..)
            val (firstSplitLeftRuns, firstSplitRightRuns) =
                splitRunsAtCharOffset(originalParagraph.runs, startCharInPara)

            // 2차 split: 우측을 다시 (endCharInPara - startCharInPara) 위치에서 분할
            // → 가운데 (startCharInPara..endCharInPara) + 우 (endCharInPara..)
            val midSplitOffset = endCharInPara - startCharInPara
            val (middleRuns, rightRuns) =
                splitRunsAtCharOffset(firstSplitRightRuns, midSplitOffset)

            // 좌 / 가운데 / 우 paragraph 생성 — 빈 paragraph 도 ParagraphId 발급 (호출자 영역에서
            // 자식 EphemeralPage 의 빈 flowRange 처리 또는 Auto-Disposal 로 자연 정리됨)
            val leftSplitParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = originalParagraph.format,        // UDQ-1: 인스턴스 그대로 (immutable)
                runs = firstSplitLeftRuns
            )
            val middleSplitParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = originalParagraph.format,
                runs = middleRuns
            )
            val rightSplitParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = originalParagraph.format,
                runs = rightRuns
            )

            splitMappings[originalParagraph.id] = listOf(
                leftSplitParagraph.id,
                middleSplitParagraph.id,
                rightSplitParagraph.id
            )

            val extractedParagraphs = listOf(middleSplitParagraph)
            val paragraphsForUpdatedPermanent = buildList(paragraphs.size + 1) {
                addAll(paragraphs.subList(0, startParaIndex))
                add(leftSplitParagraph)
                add(rightSplitParagraph)
                addAll(paragraphs.subList(startParaIndex + 1, paragraphs.size))
            }
            return Triple(
                extractedParagraphs,
                paragraphsForUpdatedPermanent,
                ParagraphSplitInfo(originalParagraphIds, splitMappings)
            )
        }

        // === 다중 paragraph (startParaIndex < endParaIndex) — start side / end side 독립 split ===
        val extractedParagraphs = mutableListOf<Paragraph>()
        val paragraphsBeforeStart = paragraphs.subList(0, startParaIndex).toList()
        val midParagraphs = paragraphs.subList(startParaIndex + 1, endParaIndex).toList()

        // start side split (필요 시): startCharInPara > 0
        var startSideLeftSplit: Paragraph? = null     // forP 의 잔여 (좌측)
        if (startCharInPara > 0) {
            val originalStartParagraph = paragraphs[startParaIndex]
            originalParagraphIds.add(originalStartParagraph.id)
            val (leftRuns, rightRuns) =
                splitRunsAtCharOffset(originalStartParagraph.runs, startCharInPara)
            startSideLeftSplit = Paragraph(
                id = ParagraphId.generate(),
                format = originalStartParagraph.format,
                runs = leftRuns
            )
            val startSideRightSplit = Paragraph(
                id = ParagraphId.generate(),
                format = originalStartParagraph.format,
                runs = rightRuns
            )
            splitMappings[originalStartParagraph.id] = listOf(
                startSideLeftSplit.id,
                startSideRightSplit.id
            )
            extractedParagraphs.add(startSideRightSplit)
        } else {
            // startCharInPara == 0 → paragraph[startParaIndex] 통째로 extracted
            extractedParagraphs.add(paragraphs[startParaIndex])
        }

        // mid paragraphs — 인스턴스 그대로 (split 0)
        extractedParagraphs.addAll(midParagraphs)

        // end side split (필요 시): endCharInPara > 0 (단, endParaIndex < paragraphs.size 일 때)
        var endSideRightSplit: Paragraph? = null      // forP 의 잔여 (우측)
        if (endCharInPara > 0) {
            // endParaIndex < paragraphs.size 가정 — endCharInPara > 0 인데 endParaIndex ==
            // paragraphs.size 이면 FlowRange.init 에서 검증되어야 할 invariant (paragraph 인덱스
            // 상한 외). DocumentValidator 가 I-EP4 로 검증하므로 본 helper 는 paragraphs 안
            // 유효 인덱스 가정.
            val originalEndParagraph = paragraphs[endParaIndex]
            originalParagraphIds.add(originalEndParagraph.id)
            val (leftRuns, rightRuns) =
                splitRunsAtCharOffset(originalEndParagraph.runs, endCharInPara)
            val endSideLeftSplit = Paragraph(
                id = ParagraphId.generate(),
                format = originalEndParagraph.format,
                runs = leftRuns
            )
            endSideRightSplit = Paragraph(
                id = ParagraphId.generate(),
                format = originalEndParagraph.format,
                runs = rightRuns
            )
            splitMappings[originalEndParagraph.id] = listOf(
                endSideLeftSplit.id,
                endSideRightSplit.id
            )
            extractedParagraphs.add(endSideLeftSplit)
        }

        // forP 구성: paragraphs[0..startParaIndex) + startSideLeftSplit (있으면) +
        //           endSideRightSplit (있으면) + paragraphs(endParaIndex 또는 +1..paragraphs.size)
        val paragraphsForUpdatedPermanent = buildList(paragraphs.size + 2) {
            addAll(paragraphsBeforeStart)
            startSideLeftSplit?.let { add(it) }
            endSideRightSplit?.let { add(it) }
            // endParaIndex 위치의 paragraph 가 split 되었으면 +1, 안 되었으면 endParaIndex 부터
            val tailStartIndex = if (endCharInPara > 0) endParaIndex + 1 else endParaIndex
            addAll(paragraphs.subList(tailStartIndex, paragraphs.size))
        }

        return Triple(
            extractedParagraphs.toList(),
            paragraphsForUpdatedPermanent,
            ParagraphSplitInfo(originalParagraphIds, splitMappings)
        )
    }

    /**
     * Planning §3.1.2 — Run 들의 누적 text length 가 [charOffset] 을 가로지르는 지점에서 split.
     *
     * # 알고리즘
     *
     * 1. 누적 길이 `accumulatedTextLength` 추적 + 각 Run 분류:
     *    - `runEnd <= charOffset` → 완전히 좌측 (RunId 보존 — UDQ-7)
     *    - `runStart >= charOffset` → 완전히 우측 (RunId 보존 — UDQ-7)
     *    - `runStart < charOffset < runEnd` → Run 가로지름 → split (새 RunId 2 개 발급 — D2)
     * 2. Run 가로지름 시 [adjustForSurrogatePair] 로 surrogate pair 안전 보정 (UDQ-2)
     * 3. split 결과 Run 들은 `paragraph.format` 의 Run 별 `format` 보존 (immutable share)
     *
     * # 경계 정렬 시 RunId 보존 정책 (UDQ-7 — 옵션 A)
     *
     * Run 끝과 charOffset 이 정확히 일치하는 케이스 (예: 첫 Run 30 자 + charOffset == 30):
     *   - 첫 Run 은 `runEnd <= charOffset` (`30 <= 30`) → 좌측, RunId 보존
     *   - 두 번째 Run 은 `runStart >= charOffset` → 우측, RunId 보존
     * split 미발생 — 새 RunId 발급 0. 호출자 (`extractCharRangeWithParagraphSplit`) 가 새
     * Paragraph 를 만들 때 동일 Run 인스턴스를 두 paragraph 에 분배.
     *
     * # 경계 케이스
     *
     * - `charOffset == 0` → 모든 Run 은 `runStart >= 0` 만족 → 좌측 빈 list, 우측 전체 (RunId 보존)
     * - `charOffset == totalTextLength` → 모든 Run 은 `runEnd <= totalTextLength` 만족 → 좌측 전체,
     *   우측 빈 list (RunId 보존)
     *
     * # 본 helper 의 invariant 보존
     *
     * - `Paragraph.init` 의 I-PA2 (RunId 유일성) 는 호출자 측 (`extractCharRangeWithParagraphSplit`)
     *   에서 새 Paragraph 생성 시 자연 보장 — 본 helper 가 RunId 보존하는 케이스에서도 동일 Run
     *   이 좌 / 우에 동시에 가지 않음 (좌 또는 우 중 하나로 분배).
     * - I-R1 / I-R2 (Run 시그니처) 는 [Run.init] 시점에서 자연 만족 — 빈 text Run (`""`) 도 허용
     *   (편집 중 임시 상태 정합).
     *
     * # 단위 테스트 분리
     *
     * 본 helper 의 단위 테스트는 `LayoutEngineImplParagraphSplitTest` 가 담당.
     *
     * @param runs 분할 대상 Run 시퀀스
     * @param charOffset paragraph 안 char offset (`0 <= charOffset <= totalTextLength`)
     * @return Pair(leftRuns, rightRuns) — 좌측 / 우측 Run list
     */
    internal fun splitRunsAtCharOffset(
        runs: List<Run>,
        charOffset: Int
    ): Pair<List<Run>, List<Run>> {
        val leftRuns = mutableListOf<Run>()
        val rightRuns = mutableListOf<Run>()
        var accumulatedTextLength = 0

        for (run in runs) {
            val runStart = accumulatedTextLength
            val runEnd = accumulatedTextLength + run.text.length
            when {
                // 완전히 좌측 — RunId 보존 (UDQ-7)
                runEnd <= charOffset -> leftRuns.add(run)
                // 완전히 우측 — RunId 보존 (UDQ-7)
                runStart >= charOffset -> rightRuns.add(run)
                // Run 가로지름 — split (D2: 새 RunId 2 개 발급)
                else -> {
                    val splitCharInRun = charOffset - runStart
                    val safeSplitCharInRun = adjustForSurrogatePair(run.text, splitCharInRun)
                    leftRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = run.text.substring(0, safeSplitCharInRun),
                            format = run.format
                        )
                    )
                    rightRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = run.text.substring(safeSplitCharInRun),
                            format = run.format
                        )
                    )
                }
            }
            accumulatedTextLength = runEnd
        }

        return Pair(leftRuns.toList(), rightRuns.toList())
    }

    /**
     * Planning §3.1.2 + UDQ-2 — surrogate pair 경계 안전 보정.
     *
     * UTF-16 surrogate pair 중간에서 split 되면 invalid String 이 생성됨 (high surrogate +
     * low surrogate 가 분리되어 reading 시 문자 깨짐). 본 helper 는 split 위치 직전 / 직후 두
     * char 가 surrogate pair 인지 검사하여, 그렇다면 split 위치를 **1 칸 후퇴** (`splitChar - 1`)
     * 시켜 surrogate pair 를 좌측 / 우측 중 한 쪽에 통째로 보존.
     *
     * # UDQ-2 결정 (옵션 A — 후퇴)
     *
     * - 후퇴 (`splitChar - 1`): split 위치가 surrogate pair 를 좌측에 포함시키지 않고 우측으로
     *   넘김 (또는 그 반대). 본 helper 는 후퇴 채택.
     * - 전진 (`splitChar + 1`): 반대 방향. 본 helper 미채택 (UDQ-2 옵션 B).
     * - 무시 (그대로): invalid String 생성 위험. 본 helper 미채택 (UDQ-2 옵션 C).
     *
     * # 알고리즘
     *
     * ```
     * 1. splitChar <= 0 또는 splitChar >= text.length → 보정 불필요 (boundary 자체)
     * 2. text[splitChar - 1] 가 high surrogate 이고 text[splitChar] 가 low surrogate
     *    → surrogate pair 한 가운데 → splitChar - 1 반환
     * 3. 그 외 → splitChar 그대로 반환
     * ```
     *
     * # Run 가로지름 + surrogate pair 동시 발생
     *
     * Run 의 [Run.text] 자체가 invalid surrogate pair (orphan high surrogate 등) 를 가지면
     * 본 helper 의 후퇴 동작이 의도하지 않은 결과 (1 칸 후퇴해도 여전히 invalid) 를 만들 수
     * 있음. 단, 호출자 (`Editor`) 가 valid UTF-16 만 입력하는 컨벤션 (Android `String` 자체의
     * 일반 컨벤션 정합) 으로 본 helper 는 valid input 만 가정.
     *
     * @param text Run 의 text
     * @param splitChar paragraph 안 char offset 으로부터 환산된 Run 안 split 위치
     *                  (0 <= splitChar <= text.length)
     * @return 보정된 split 위치 (surrogate pair 안 라면 `splitChar - 1`, 그 외 `splitChar` 그대로)
     */
    internal fun adjustForSurrogatePair(text: String, splitChar: Int): Int {
        if (splitChar <= 0 || splitChar >= text.length) return splitChar
        return if (text[splitChar - 1].isHighSurrogate() && text[splitChar].isLowSurrogate()) {
            splitChar - 1
        } else {
            splitChar
        }
    }

    // ===== DOCUNOTE-153 Stage 2 — promote 6-step atomic transaction =====

    /**
     * spec v0.3 §7.2 + Planning §3.2 — EphemeralPage 를 PermanentPage 로 격상하는
     * **6-step atomic transaction**.
     *
     * # 책임
     *
     * 사용자 액션 (예: EphemeralPage 영역에 손글씨 추가, 도형 삽입, 이미지 삽입) 으로 식별되는
     * `ephemeralPageId` 의 EphemeralPage 를 PermanentPage 로 격상한다. 격상 트리거가 된 새
     * overlay element ([newOverlay]) 는 격상 후 새 PermanentPage 의 `overlays` 에 포함된다.
     * **PageId 는 그대로 승계** 된다 (I-FP3, spec v0.2 §5) — 외부 참조 (커서 / 선택 / Overlay
     * 캐시 등) 의 PageId 기반 안정성 보장.
     *
     * # 6-step atomic transaction (Planning §3.2.1, D1 — staged Document commit-or-throw)
     *
     * 1. **Step 1** — 격상 대상 EphemeralPage `ephemeralPage` 의 부모 PermanentPage
     *    `parentPermanent` 를 검색 + char range 추출 + (필요 시) paragraph split
     *    ([extractCharRangeWithParagraphSplit] 호출 — Stage 1 산출물).
     * 2. **Step 2** — `parentPermanent.ephemeralPageIds` 안 `ephemeralPageId` 직후의 자식
     *    EphemeralPage 들 (followingChildren) 의 `flowRange` 를 평행 이동 (격상 대상의
     *    `startParaIndex` 만큼 좌측 이동, char offset 보존).
     * 3. **Step 3** — 새 PermanentPage `promotedPermanent` 생성 (PageId 승계 — I-FP3 /
     *    PageSettings deep copy — D9 / overlays = `ephemeralPage.overlays + newOverlay` —
     *    EphemeralPage 의 overlays 는 I-EP1 에 의해 항상 빈 list 이지만, 일관성을 위해
     *    `+ newOverlay` 패턴 채택).
     * 4. **Step 4** — 부모 PermanentPage 갱신 (`updatedParentPermanent`) — `flow.paragraphs`
     *    는 `paragraphsForUpdatedPermanent` 로 교체, `ephemeralPageIds` 는 격상 대상 직전까지의
     *    자식들만 보유 (자식 chain 절단 — followingChildren 은 `promotedPermanent` 로 이동).
     * 5. **Step 5** — staged Document 빌드 — `document.pages` 안에서 부모 PermanentPage 위치를
     *    `updatedParentPermanent` 로 교체, EphemeralPage 위치를 `promotedPermanent` 로 교체 +
     *    그 직후에 평행 이동된 followingChildren 삽입, 원래 followingChildren 위치는 skip.
     * 6. **Step 6** — staged Document 검증 ([validatePromotionInvariants]):
     *    [DocumentValidator.validate] 단일 위임 + I-FP3 (PageId 승계) 자체 검증.
     * 7. **Step 7 (cascading reflow — UDQ-3 권장 A)** — `applyTextFlowChange(staged,
     *    setOf(promotedPermanent.id))` 호출. `promotedPermanent` 의 자기 흐름이 자기 fit 영역을
     *    초과하면 자식 EphemeralPage 자동 생성 (Auto-Creation). `parentPermanent` 는 paragraph
     *    수가 줄어들기만 하므로 reflow 의미 0 (UDQ-3 사유).
     *
     * # atomic 보장 (D1 — staged commit-or-throw)
     *
     * - **부분 적용 차단**: Step 1 ~ 5 의 staged Document 빌드는 **함수 local 변수**
     *   (`stagedDocument`) 에서만 일어나며, 외부 [document] 인스턴스에는 영향 0.
     * - **검증 실패 시 throw**: Step 6 의 검증이 실패하면 [PromotionFailureException] throw —
     *   호출자는 staged Document 를 받지 못하고, 외부 [document] 는 그대로 보존됨 (rollback
     *   action 불필요).
     * - **Document.beginTransaction 미도입**: D1 결정에 따라 별도의 transaction 추상 미도입 —
     *   staged 함수 local + try-catch 자동 폐기 패턴.
     *
     * # PromotionFailureException throw 조건 (D3 — 단순 message + cause)
     *
     * - Pre-condition 위반: `ephemeralPageId` 가 EphemeralPage 가 아니거나 Document 안에 없음 /
     *   부모 PermanentPage 검색 실패 (orphan EphemeralPage) / EphemeralPage 의 overlays 가
     *   비빈 (I-EP1 사전 위반).
     * - staged build 중 예외: cause exception 첨부.
     * - staged 검증 실패: [DocumentValidator] 의 [DomainInvariantViolation] 또는 I-FP3 자체
     *   검증 위반 — cause exception 첨부.
     *
     * # 본 Stage 영역 (Stage 2)
     *
     * - 본 메서드 ([promote])
     * - [findParentPermanentPage] (Step 1 helper — Planning §3.2.3)
     * - [validatePromotionInvariants] (Step 6 helper — Planning §3.2.2)
     *
     * # 본 Stage 영역 외
     *
     * - Hit Test (`hitTestText` / `hitTestOverlay`) — Stage 3
     * - cursor / selection query (`resolveCaretPosition` / `queryCursorPageLocalPosition` /
     *   `resolveSelectionBounds`) — Stage 4
     * - PositionCalculator 부분 통합 — Stage 5
     * - 단위 테스트 본격 (`PromotionTest.kt`) — Stage 6 (단, promote 자체의 happy / failure
     *   path 단위 테스트는 본 Stage 의 하위 산출 영역으로 일부 포함)
     *
     * @param document 격상 대상 EphemeralPage 가 속한 Document.
     * @param ephemeralPageId 격상 대상 EphemeralPage 의 PageId.
     * @param newOverlay 격상 트리거가 된 새 overlay element. 격상 후 새 PermanentPage 의
     *                   `overlays` 에 포함된다.
     * @return 격상 + cascading reflow 후의 새 Document (immutable copy-on-write).
     * @throws PromotionFailureException atomic transaction 실패 시 (Pre-condition / staged build /
     *                                   검증 위반 — cause exception 첨부).
     */
    @Throws(PromotionFailureException::class)
    override fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement
    ): Document {
        // === Pre-condition 검증 (PromotionFailureException throw — D3) ===
        val ephemeralPage = document.pages.firstOrNull { it.id == ephemeralPageId }
            ?: throw PromotionFailureException(
                "Promotion failed at pre-condition: Page id=${ephemeralPageId.raw} not found in Document"
            )
        if (ephemeralPage !is EphemeralPage) {
            throw PromotionFailureException(
                "Promotion failed at pre-condition: Page id=${ephemeralPageId.raw} is not an EphemeralPage " +
                    "(actual type=${ephemeralPage::class.simpleName})"
            )
        }
        // I-EP1 사전 검증 — EphemeralPage.overlays 는 항상 빈 list (init 시점에서 보장되지만,
        // 격상 직전 명시 검증으로 atomic 의도 명확화).
        if (ephemeralPage.overlays.isNotEmpty()) {
            throw PromotionFailureException(
                "Promotion failed at pre-condition (I-EP1 violation): EphemeralPage id=${ephemeralPageId.raw} " +
                    ".overlays must be empty pre-promotion (overlays.size=${ephemeralPage.overlays.size})"
            )
        }
        val parentPermanent = findParentPermanentPage(document, ephemeralPageId)
            ?: throw PromotionFailureException(
                "Promotion failed at pre-condition: Orphan EphemeralPage id=${ephemeralPageId.raw} — " +
                    "no parent PermanentPage references this EphemeralPage in ephemeralPageIds"
            )
        val ephemeralIndexInParent = parentPermanent.ephemeralPageIds.indexOf(ephemeralPageId)
        if (ephemeralIndexInParent < 0) {
            // findParentPermanentPage 가 contains 로 찾았으므로 logically unreachable —
            // 방어적 검증 (Internal invariant 위반).
            throw PromotionFailureException(
                "Promotion failed at pre-condition: Internal — parent PermanentPage id=${parentPermanent.id.raw} " +
                    "does not list EphemeralPage id=${ephemeralPageId.raw} in ephemeralPageIds " +
                    "(findParentPermanentPage / indexOf inconsistency)"
            )
        }

        // === Step 1 ~ 5: staged Document 빌드 (D1 — try-catch 자동 폐기) ===
        val stagedDocument: Document = try {
            // Step 1: char range 추출 + paragraph split (Stage 1 산출 helper 호출)
            val (extractedParagraphs, paragraphsForUpdatedPermanent, _splitInfo) =
                extractCharRangeWithParagraphSplit(parentPermanent.flow.paragraphs, ephemeralPage.flowRange)

            // Step 2: 자식 EphemeralPage 식별 + flowRange 평행 이동 (char offset 보존)
            // parentPermanent.ephemeralPageIds 안 ephemeralPageId 직후의 자식들이 promotedPermanent
            // 로 이동. flowRange 의 startParaIndex / endParaIndex 는 parentPermanent.flow.paragraphs
            // 인덱스 기준 → promotedPermanent.flow.paragraphs (= extractedParagraphs) 인덱스 기준으로
            // 평행 이동 (deltaParaIndex = ephemeralPage.flowRange.startParaIndex 만큼 좌측 이동).
            val followingChildIds = parentPermanent.ephemeralPageIds
                .subList(ephemeralIndexInParent + 1, parentPermanent.ephemeralPageIds.size)
                .toList()
            val deltaParaIndex = ephemeralPage.flowRange.startParaIndex
            val translatedChildren: List<EphemeralPage> = followingChildIds.map { childId ->
                val childPage = document.pages.firstOrNull { it.id == childId }
                    ?: throw IllegalStateException(
                        "Internal: child EphemeralPage id=${childId.raw} listed in " +
                            "parent.ephemeralPageIds but not found in Document.pages"
                    )
                val childEphemeral = childPage as? EphemeralPage
                    ?: throw IllegalStateException(
                        "Internal: child Page id=${childId.raw} listed in parent.ephemeralPageIds " +
                            "but actual type=${childPage::class.simpleName} (expected EphemeralPage)"
                    )
                EphemeralPage(
                    id = childEphemeral.id,
                    pageSettings = childEphemeral.pageSettings.copy(),       // D9 — deep copy
                    overlays = childEphemeral.overlays,                       // I-EP1 자체 보존 (빈 list)
                    flowRange = FlowRange(
                        startParaIndex = childEphemeral.flowRange.startParaIndex - deltaParaIndex,
                        startCharInPara = childEphemeral.flowRange.startCharInPara,
                        endParaIndex = childEphemeral.flowRange.endParaIndex - deltaParaIndex,
                        endCharInPara = childEphemeral.flowRange.endCharInPara
                    )
                )
            }

            // Step 3: 새 PermanentPage promotedPermanent 생성 (I-FP3 PageId 승계, D9 deep copy)
            val promotedPermanent = PermanentPage(
                id = ephemeralPage.id,                                        // I-FP3 PageId 승계
                pageSettings = ephemeralPage.pageSettings.copy(),             // D9 — deep copy
                overlays = ephemeralPage.overlays + newOverlay,               // I-EP1 정합 (빈 list + new)
                flow = TextFlow(extractedParagraphs),
                ephemeralPageIds = followingChildIds                          // 자식들 이동
            )

            // Step 4: 부모 PermanentPage 갱신 (paragraphs 잔여 + 자식 chain 절단)
            val updatedParentPermanent = PermanentPage(
                id = parentPermanent.id,
                pageSettings = parentPermanent.pageSettings,                  // 변경 없음 — 인스턴스 보존
                overlays = parentPermanent.overlays,                          // 변경 없음 — 인스턴스 보존
                flow = TextFlow(paragraphsForUpdatedPermanent),
                ephemeralPageIds = parentPermanent.ephemeralPageIds
                    .subList(0, ephemeralIndexInParent)
                    .toList()
            )

            // Step 5: staged Document 빌드 — Document.pages 갱신
            //   - parentPermanent 위치를 updatedParentPermanent 로 교체
            //   - ephemeralPage 위치를 promotedPermanent 로 교체 + 그 직후에 translatedChildren 삽입
            //   - 원래 followingChildIds 위치는 skip (이미 promotedPermanent 직후에 삽입됨)
            val followingChildIdSet: Set<PageId> = followingChildIds.toSet()
            val stagedPages: List<Page> = buildList(document.pages.size + 1) {
                for (page in document.pages) {
                    when {
                        page.id == parentPermanent.id -> add(updatedParentPermanent)
                        page.id == ephemeralPage.id -> {
                            add(promotedPermanent)
                            addAll(translatedChildren)
                        }
                        page.id in followingChildIdSet -> Unit       // 이미 promotedPermanent 직후 삽입됨
                        else -> add(page)
                    }
                }
            }
            Document(
                id = document.id,
                pages = stagedPages,
                metadata = document.metadata
            )
        } catch (e: PromotionFailureException) {
            throw e
        } catch (e: DomainInvariantViolation) {
            // staged build 중 entity init 단계의 invariant 위반 (예: Paragraph init / TextFlow
            // init 의 자체 invariant) — atomic transaction 의 부분 적용은 staged local 만이므로
            // 외부 document 영향 0. cause exception 첨부.
            throw PromotionFailureException(
                "Promotion failed at staged build (entity invariant violation): ${e.message}",
                cause = e
            )
        } catch (e: Exception) {
            // 기타 예외 (IllegalStateException 등 — Step 2 의 internal invariant 검증 포함)
            throw PromotionFailureException(
                "Promotion failed at staged build: ${e.message}",
                cause = e
            )
        }

        // === Step 6: staged Document 검증 (DocumentValidator + I-FP3 자체 검증) ===
        try {
            validatePromotionInvariants(
                stagedDocument = stagedDocument,
                promotedPageId = ephemeralPage.id,
                parentPageId = parentPermanent.id
            )
        } catch (e: DomainInvariantViolation) {
            throw PromotionFailureException(
                "Promotion failed at staged validation: ${e.message}",
                cause = e
            )
        }

        // === Step 7: cascading reflow (UDQ-3 권장 A — promotedPermanent 만) ===
        // promotedPermanent 의 자기 흐름이 자기 fit 영역을 초과하면 자식 EphemeralPage 자동 생성
        // (Auto-Creation). parentPermanent 는 paragraph 수가 줄어들기만 하므로 reflow 의미 0
        // (UDQ-3 권장 A 사유 — Investigation Open Question 3 정밀화).
        //
        // PageId 승계 (I-FP3) 로 promotedPermanent.id == ephemeralPage.id — try block 의
        // local 변수 promotedPermanent 가 scope 밖이므로 외부 ephemeralPage.id 직접 사용.
        return applyTextFlowChange(
            document = stagedDocument,
            changedPermanentPageIds = setOf(ephemeralPage.id)
        )
    }

    /**
     * spec v0.3 §7.2 Step 1 + Planning §3.2.3 — EphemeralPage 의 부모 PermanentPage 검색.
     *
     * # 책임
     *
     * 주어진 [ephemeralPageId] 를 `ephemeralPageIds` 안에 포함하는 [PermanentPage] 를
     * [Document.pages] 에서 검색한다. I-PP4 (인접 결합) 가정 하에 정확히 0 또는 1 개 매칭
     * 결과가 보장된다 (DocumentValidator 가 I-D3 으로 EphemeralPage 가 정확히 1 개 부모에서
     * 참조됨을 검증). 검색 실패 시 (orphan EphemeralPage) `null` 반환 — 호출자
     * ([promote]) 가 [PromotionFailureException] 으로 변환.
     *
     * # 알고리즘
     *
     * `Document.pages` 의 [PermanentPage] 만 순회 (linear scan). 모든 PermanentPage 검사 후
     * `ephemeralPageIds` 안에 [ephemeralPageId] 가 있는 첫 PermanentPage 반환.
     *
     * # 시간 복잡도
     *
     * O(P + sum(|child_ids|)) where P = Document 의 PermanentPage 수. 일반 문서에서 P 와 자식
     * EphemeralPage 수 모두 작은 수 (수십 ~ 수백) 이므로 별도 캐시 불필요.
     *
     * # I-PP4 (인접 결합) 정합
     *
     * I-PP4 에 의해 EphemeralPage 는 정확히 1 개 PermanentPage 의 자식으로만 참조됨 — 본
     * helper 의 `firstOrNull` 은 안전 (0 개 / 1 개 매칭만 가능, 2 개 이상 매칭은
     * DocumentValidator 가 사전 차단).
     *
     * @param document 검색 대상 Document
     * @param ephemeralPageId 검색 대상 EphemeralPage 의 PageId
     * @return 부모 PermanentPage 또는 null (orphan 케이스)
     */
    private fun findParentPermanentPage(
        document: Document,
        ephemeralPageId: PageId
    ): PermanentPage? {
        return document.pages
            .filterIsInstance<PermanentPage>()
            .firstOrNull { ephemeralPageId in it.ephemeralPageIds }
    }

    /**
     * spec v0.3 §7.4 + Planning §3.2.2 — 격상 atomic transaction 의 staged Document 검증.
     *
     * # 책임
     *
     * 격상 6-step 의 Step 6 영역 — staged Document 의 invariant 검증. spec §7.4 의 검증 표
     * 8 항목 중:
     * - **7 항목** (I-D / I-PP / I-EP / I-TF4 / I-FP1 등) → [DocumentValidator.validate] 단일
     *   위임. DocumentValidator 가 모든 관계 invariant 검증.
     * - **1 항목** (I-FP3 PageId 승계) → 본 helper 자체 검증. DocumentValidator 가 검증하지 않는
     *   격상-specific invariant.
     *
     * # 검증 항목
     *
     * 1. **DocumentValidator.validate(stagedDocument)** — 모든 관계 invariant 통합 검증.
     * 2. **I-FP3 (PageId 승계)** — staged Document 의 [promotedPageId] 위치에 [PermanentPage]
     *    가 존재하는지 검증 (즉, EphemeralPage 가 PermanentPage 로 격상되었으며 PageId 가
     *    승계됨). 격상 결과 인스턴스 자체는 새 PermanentPage 이지만 PageId 는 동일.
     * 3. **I-PP4 (인접 결합) 보강** — staged Document 의 [parentPageId] 의 `ephemeralPageIds`
     *    가 더 이상 [promotedPageId] 를 포함하지 않는지 검증 (자식 chain 절단 정상 적용).
     *
     * # throw
     *
     * 검증 실패 시 [DomainInvariantViolation] throw. 호출자 ([promote]) 가
     * [PromotionFailureException] 으로 변환.
     *
     * # DI8 정합
     *
     * DocumentValidator 호출은 staged Document commit 시점만 수행 (cascading reflow 중간 호출
     * 없음). 본 helper 는 [promote] 의 Step 6 에서 단 한 번 호출됨.
     *
     * @param stagedDocument 검증 대상 staged Document (Step 5 빌드 결과)
     * @param promotedPageId 격상 대상 PageId (= ephemeralPage.id, 승계되어 promotedPermanent.id)
     * @param parentPageId 부모 PermanentPage 의 PageId
     * @throws DomainInvariantViolation invariant 위반 시 (DocumentValidator 또는 자체 검증)
     */
    private fun validatePromotionInvariants(
        stagedDocument: Document,
        promotedPageId: PageId,
        parentPageId: PageId
    ) {
        // 1. DocumentValidator 통합 검증 (DI8 정합 — atomic transaction commit 시점 OK)
        DocumentValidator.validate(stagedDocument)

        // 2. I-FP3 (PageId 승계) — staged Document 의 promotedPageId 위치에 PermanentPage 존재 검증
        val promotedPage = stagedDocument.pages.firstOrNull { it.id == promotedPageId }
            ?: throw DomainInvariantViolation(
                message = "I-FP3 violation: promoted PageId=${promotedPageId.raw} not found " +
                    "in staged Document.pages",
                invariantId = "I-FP3"
            )
        if (promotedPage !is PermanentPage) {
            throw DomainInvariantViolation(
                message = "I-FP3 violation: promoted PageId=${promotedPageId.raw} is not " +
                    "PermanentPage in staged Document (actual type=${promotedPage::class.simpleName})",
                invariantId = "I-FP3"
            )
        }

        // 3. I-PP4 (인접 결합) 보강 — parentPageId 의 ephemeralPageIds 가 promotedPageId 를
        //    더 이상 포함하지 않음을 검증 (자식 chain 절단 정상 적용).
        val updatedParent = stagedDocument.pages.firstOrNull { it.id == parentPageId }
            ?: throw DomainInvariantViolation(
                message = "Internal: parent PermanentPage id=${parentPageId.raw} missing " +
                    "in staged Document.pages",
                invariantId = "I-PP4"
            )
        if (updatedParent !is PermanentPage) {
            throw DomainInvariantViolation(
                message = "Internal: parent Page id=${parentPageId.raw} is not PermanentPage " +
                    "in staged Document (actual type=${updatedParent::class.simpleName})",
                invariantId = "I-PP4"
            )
        }
        if (promotedPageId in updatedParent.ephemeralPageIds) {
            throw DomainInvariantViolation(
                message = "I-PP4 violation: parent PermanentPage id=${parentPageId.raw} still " +
                    "lists promoted PageId=${promotedPageId.raw} in ephemeralPageIds after promotion",
                invariantId = "I-PP4"
            )
        }
    }

    // ===== DOCUNOTE-153 Stage 3 — Hit Test (책임 H — spec §11) =====

    /**
     * spec v0.3 §11.1 + Planning §3.3.1 — 텍스트 hit test (Page-local PointEMU →
     * `(paragraphId, paragraphIndex, lineIndex, segmentIndex, charOffset)` 5-tuple).
     *
     * # 책임 (D4 — char 단위 정밀도)
     *
     * 사용자 펜 / 터치 좌표 [pointPageLocal] (Page-local EMU) 가 텍스트 영역에 hit 했을 때
     * paragraph / line / segment / char offset 을 매핑하여 [TextHitResult] 반환. char-level
     * 정밀도는 [ITextMeasurement.breakText] 위임으로 산출 (segment 안 X 좌표 → char count).
     *
     * # 알고리즘 (Planning §3.3.1 의사코드)
     *
     * ```
     * 1. Page 식별 (Document.pages.firstOrNull { it.id == pageId })
     * 2. contentArea 산출 + bounds 검사 (out-of-bounds → null)
     * 3. PermanentPage / EphemeralPage 분기 → HitTestSlice 결정
     *    (paragraphs 슬라이스 + paraIndexBase + startCharInFirstPara + endCharInLastPara)
     * 4. paragraphs 순회 + 누적 Y 합산 + Y hit 검출 (paragraph-level)
     * 5. hit 한 paragraph 안에서 hitTestInLineLayout 호출 (line / segment / charOffset 산출)
     * 6. TextHitResult 반환. paragraph 어디에도 hit 없음 → null
     * ```
     *
     * # PermanentPage / EphemeralPage 분기 (spec §11.1 의사코드)
     *
     * **PermanentPage**: Tier 3 [PageBoundaryMetric] 의 `(lastFitParaIndex, lastFitCharInPara)`
     * 를 활용하여 fit 영역의 paragraph 슬라이스 산출. `lastFitCharInPara > 0` 이면 마지막
     * paragraph 가 char-level 분할되었으므로 `endIdx = lastFitParaIndex + 1` (해당 paragraph
     * 일부도 본 페이지에 표시). slice = `paragraphs.subList(0, endIdx)`, paraIndexBase = 0,
     * startCharInFirstPara = 0, endCharInLastPara = lastFitCharInPara.
     *
     * **EphemeralPage**: 부모 PermanentPage 의 `flow.paragraphs.subList(startParaIndex, endIdx)`.
     * `flowRange.endCharInPara > 0` 이면 마지막 paragraph 일부 표시 → `endIdx =
     * endParaIndex + 1`. paraIndexBase = `flowRange.startParaIndex`, startCharInFirstPara
     * = `flowRange.startCharInPara`, endCharInLastPara = `flowRange.endCharInPara`.
     *
     * # 빈 paragraph 처리 (UDQ-5 — 옵션 A)
     *
     * paragraph.runs 가 모두 빈 경우 (또는 runs 가 empty), [ILineBreaker] 가 segments=0 인
     * 단일 빈 line 을 반환 (Mock / Default 구현 모두 정합). [hitTestInLineLayout] 안에서 segments
     * 순회 loop 가 빈 segments 에서 자연 종료 — `charOffset = 0`, `segmentIndex = 0`,
     * `lineIndex = 0` 반환 (Enter 직후 빈 paragraph 의 cursor 위치 정합).
     *
     * # cache 활용 (책임 K — Tier 1 + Tier 3)
     *
     * - **Tier 1** ([lineLayoutCache]): paragraph 별 [ParagraphLineLayout] 조회 — 캐시 hit /
     *   miss 분기는 [getOrComputeLineLayout] 위임 (자동).
     * - **Tier 3** ([boundaryMetricCache]): PermanentPage 별 `(lastFitParaIndex,
     *   lastFitCharInPara)` 조회 — 캐시 miss 시 [ensurePageBoundaryMetric] 으로 즉시 산출 + store.
     *
     * # 본 Stage 영역 외
     *
     * - cursor / selection query (`resolveCaretPosition` / `queryCursorPageLocalPosition` /
     *   `resolveSelectionBounds`) — Stage 4
     * - PositionCalculator 통합 — Stage 5
     *
     * # Domain Layer 순수성
     *
     * 본 메서드 + helper ([hitTestInLineLayout] / [ensurePageBoundaryMetric]) 는 `android.*` /
     * `androidx.*` 의존 0. char-level 산출은 [textMeasurement] 의 [ITextMeasurement.breakText]
     * 위임 (Domain Layer interface).
     *
     * @param document hit test 대상 Document
     * @param pageId hit test 대상 Page 의 PageId (PermanentPage / EphemeralPage 모두 가능)
     * @param pointPageLocal Page-local EMU 좌표 (Page 좌상단 = `(0, 0)` 기준)
     * @return hit 한 텍스트 위치의 [TextHitResult] 또는 null (Page 미발견 / contentArea 밖 /
     *         paragraph 어디에도 hit 없음 / EphemeralPage orphan 케이스)
     */
    override fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? {
        // 1. Page 식별 (Document.pages.firstOrNull)
        val page = document.pages.firstOrNull { it.id == pageId } ?: return null

        // 2. contentArea 산출 + bounds 검사 (out-of-bounds → null)
        val contentArea = computeContentArea(page.pageSettings)
        if (!contentArea.contains(pointPageLocal.x, pointPageLocal.y)) return null

        // contentArea-local 좌표 (paragraph 위치 산출 기준)
        val xInContent = pointPageLocal.x - contentArea.left
        val yInContent = pointPageLocal.y - contentArea.top

        // 3. PermanentPage / EphemeralPage 분기 → HitTestSlice 결정
        val slice = when (page) {
            is PermanentPage -> {
                // Tier 3 cache hit 보장 (miss 시 즉시 산출 + store)
                val metric = ensurePageBoundaryMetric(page)
                val lastFitParaIndex = metric.lastFitParaIndex
                val lastFitCharInPara = metric.lastFitCharInPara
                val endIdx = if (lastFitCharInPara > 0) lastFitParaIndex + 1 else lastFitParaIndex
                val paragraphs = page.flow.paragraphs.subList(
                    0,
                    endIdx.coerceAtMost(page.flow.paragraphs.size)
                )
                HitTestSlice(
                    paragraphs = paragraphs,
                    paraIndexBase = 0,
                    startCharInFirstPara = 0,
                    endCharInLastPara = lastFitCharInPara
                )
            }
            is EphemeralPage -> {
                // 부모 PermanentPage 검색 (orphan 케이스 → null)
                val parentPermanent = findParentPermanentPage(document, page.id) ?: return null
                val flowRange = page.flowRange
                val endIdx = if (flowRange.endCharInPara > 0) {
                    flowRange.endParaIndex + 1
                } else {
                    flowRange.endParaIndex
                }
                val paragraphs = parentPermanent.flow.paragraphs.subList(
                    flowRange.startParaIndex,
                    endIdx.coerceAtMost(parentPermanent.flow.paragraphs.size)
                )
                HitTestSlice(
                    paragraphs = paragraphs,
                    paraIndexBase = flowRange.startParaIndex,
                    startCharInFirstPara = flowRange.startCharInPara,
                    endCharInLastPara = flowRange.endCharInPara
                )
            }
        }

        // 4. paragraphs 순회 + Y hit 검출 (paragraph-level)
        val contentWidthEmu = contentArea.width
        var accumulatedY = 0
        for ((indexInSlice, paragraph) in slice.paragraphs.withIndex()) {
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)

            // 첫 / 마지막 paragraph 의 char range 부분만 viewport — line index range 결정
            val lineRangeStart = if (indexInSlice == 0 && slice.startCharInFirstPara > 0) {
                lineLayout.findLineIndexForOffset(slice.startCharInFirstPara)
            } else {
                0
            }
            val lineRangeEnd = if (
                indexInSlice == slice.paragraphs.lastIndex &&
                slice.endCharInLastPara > 0
            ) {
                // endCharInLastPara 가 속한 line 까지가 viewport 안. exclusive 의미를
                // 그대로 반영하기 위해 endCharInLastPara - 1 의 line 까지 (단, 0 이상 보장).
                // findLineIndexForOffset 는 paragraph offset 이 속한 line 의 index 반환 —
                // 본 helper 는 offset 이 line 의 endCharOffset 와 정확히 일치하는 경계 case
                // 도 다음 line 으로 계산하므로 (paragraphOffset < accumulated + lineCharCount
                // 검사 정합), exclusive offset (endCharInLastPara) 의 직전 line 을 정확히
                // 반환하기 위해 (endCharInLastPara - 1) 사용.
                lineLayout.findLineIndexForOffset(
                    (slice.endCharInLastPara - 1).coerceAtLeast(0)
                )
            } else {
                lineLayout.lines.lastIndex.coerceAtLeast(0)
            }

            // viewport 안 paragraph 부분 height (lineRangeStart..lineRangeEnd inclusive)
            val paragraphPartialHeight = computeParagraphPartialHeight(
                lineLayout = lineLayout,
                lineRangeStart = lineRangeStart,
                lineRangeEnd = lineRangeEnd
            )

            if (yInContent < accumulatedY + paragraphPartialHeight) {
                // 이 paragraph 안 hit — line / segment / charOffset 산출
                val yInParagraph = yInContent - accumulatedY
                return hitTestInLineLayout(
                    lineLayout = lineLayout,
                    xInContent = xInContent,
                    yInParagraph = yInParagraph,
                    paragraph = paragraph,
                    paragraphIndex = slice.paraIndexBase + indexInSlice,
                    lineRangeStart = lineRangeStart,
                    lineRangeEnd = lineRangeEnd
                )
            }
            accumulatedY += paragraphPartialHeight
        }

        // contentArea 안이지만 paragraph 어디에도 hit 없음
        return null
    }

    /**
     * spec v0.3 §11.2 + Planning §3.3.3 — overlay (PageElement) hit test
     * (Page-local PointEMU → 가장 위 element).
     *
     * # 책임 (UDQ-4 — zOrder 역순 + 첫 hit)
     *
     * 사용자 좌표 [pointPageLocal] 이 자유 배치 element ([PageElement]) 에 hit 했는지 검사.
     * 일치 element 가 여러 개인 경우 zOrder **역순** (큰 zOrder = 위 = 먼저 hit) 으로 정렬한
     * 후 첫 hit element 반환 (UDQ-4 결정).
     *
     * # EphemeralPage 처리 (I-EP1)
     *
     * EphemeralPage 의 overlays 는 항상 빈 list (I-EP1) 이므로 EphemeralPage 의 hit test 는
     * 항상 null 반환 (spec §11.2 정합).
     *
     * # 정밀 hit test 위임 (spec §11.2)
     *
     * 본 메서드는 element 의 단순 [PageElement.bounds] 검사만 수행. element 자체의 정밀 hit
     * test (예: Stroke 의 path 안 hit / Image 의 alpha 채널 검사) 는 호출자 (Editor) 영역.
     *
     * # 본 Stage 영역 외
     *
     * - cursor / selection query — Stage 4
     * - PositionCalculator 통합 — Stage 5
     *
     * @param document hit test 대상 Document
     * @param pageId hit test 대상 Page 의 PageId
     * @param pointPageLocal Page-local EMU 좌표
     * @return hit 한 [PageElement] (zOrder 가장 큰 것) 또는 null (Page 미발견 / EphemeralPage /
     *         어떤 element 의 bounds 에도 hit 안 함)
     */
    override fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): PageElement? {
        // 1. Page 식별
        val page = document.pages.firstOrNull { it.id == pageId } ?: return null

        // 2. EphemeralPage 분기 — overlays 항상 빈 list (I-EP1) → null
        if (page is EphemeralPage) return null

        // 3. PermanentPage 분기 — overlays 의 zOrder 역순 정렬 후 첫 hit 반환 (UDQ-4)
        val permanentPage = page as? PermanentPage ?: return null
        return permanentPage.overlays
            .sortedByDescending { it.zOrder }
            .firstOrNull { element ->
                element.bounds.contains(pointPageLocal.x, pointPageLocal.y)
            }
    }

    // ===== Stage 3 helper — Hit Test 본문 영역 =====

    /**
     * Planning §3.3.2 — paragraph 안 (line, segment, charOffset) 산출 (D4 — char 단위 4-tuple).
     *
     * # 책임
     *
     * paragraph 의 [ParagraphLineLayout] 안에서 contentArea-local 좌표 (xInContent, yInParagraph)
     * 가 hit 한 line / segment / paragraph-안 char offset 을 산출하여 [TextHitResult] 반환.
     *
     * # 알고리즘 (3-step)
     *
     * **Step 1 — line index 결정**: viewport 안 line 범위 (`lineRangeStart..lineRangeEnd`)
     * 에서 yInParagraph 가 속한 line 검색. 누적 line height 가 yInParagraph 를 초과하는
     * 첫 line 의 index 반환. 못 찾으면 viewport 의 마지막 line ([lineRangeEnd]) 반환 (fallthrough).
     *
     * **Step 2 — segment / charOffsetInSegment 결정**: hit line 의 segments 순회 + 누적 X
     * 검사. xInContent 가 segment 의 누적 X + widthEMU 를 초과하지 않는 첫 segment 가 hit.
     * segment 안 char offset 은 [textMeasurement.breakText] 위임으로 산출 (segment 의
     * Run.text 의 [LineSegment.startOffset] ~ [LineSegment.endOffset] 범위, 최대 폭 = xInSeg
     * EMU → pixel 변환).
     *
     * **Step 3 — paragraph-안 absolute char offset 산출**: line 시작 char offset
     * (`lineLayout.lines[lineIndex - 1].endCharOffset` 또는 lineIndex == 0 이면 0) +
     * 이전 segments 의 length 합 + segment 안 char offset.
     *
     * # 빈 paragraph 처리 (UDQ-5 — 옵션 A)
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환.
     * Step 2 의 segments 순회 loop 가 자연 종료 (segments 가 empty) — `hitSegmentIndex = 0`,
     * `charOffsetInSegment = 0` 반환. Step 3 의 paragraph-안 absolute char offset 도 0 자연 산출
     * (lineIndex == 0 → lineStartCharOffset = 0, segments 0 합 = 0, charOffsetInSegment = 0).
     *
     * # EMU → Pixel 변환 (textMeasurement.breakText 위임)
     *
     * [textMeasurement.breakText] 의 `maxWidthPixel` 인자는 픽셀 단위 — segment 안 X 좌표
     * (xInSeg, EMU) 를 [CoordinateSystem.emuToPixel] 로 변환하여 전달. dpi 는 본 클래스의
     * [defaultDpi] 사용 (DI factory 가 디바이스 dpi 또는 PDF 표준 dpi 등 주입).
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] 는 Domain Layer interface 위임.
     *
     * @param lineLayout paragraph 의 line layout (Tier 1 캐시 hit / miss 산출 결과)
     * @param xInContent contentArea-local X 좌표 (EMU)
     * @param yInParagraph paragraph-local Y 좌표 (EMU, paragraph 시작 기준)
     * @param paragraph hit 한 paragraph (TextHitResult.paragraphId 산출용)
     * @param paragraphIndex hit 한 paragraph 가 PermanentPage.flow.paragraphs 안 0-based index
     *                       (EphemeralPage 의 경우 paraIndexBase + sliceIndex)
     * @param lineRangeStart viewport 안 line index 범위 시작 (inclusive)
     * @param lineRangeEnd viewport 안 line index 범위 끝 (inclusive)
     * @return hit 한 (line, segment, charOffset) 5-tuple 의 [TextHitResult]
     */
    private fun hitTestInLineLayout(
        lineLayout: ParagraphLineLayout,
        xInContent: Int,
        yInParagraph: Int,
        paragraph: Paragraph,
        paragraphIndex: Int,
        lineRangeStart: Int,
        lineRangeEnd: Int
    ): TextHitResult {
        // === Step 1: line index 결정 (viewport 안 line 범위에서 yInParagraph 검색) ===
        // yInParagraph 는 viewport 안 paragraph 부분의 Y (paragraph 의 lineRangeStart line 시작점
        // 을 0 으로 보는 좌표). 호출자 [hitTestText] 가 [computeParagraphPartialHeight] 로 viewport
        // 안 부분 height 만 누적했으므로, 본 helper 는 viewport 의 첫 line ([lineRangeStart]) 부터
        // 0 누적으로 시작 — paragraph 절대 시작점 기준이 아닌 viewport 부분 표시 기준.
        var hitLineIndex = lineRangeEnd  // default — viewport 마지막 line (fallthrough)
        var accumulatedLineY = 0
        for (lineIdxCandidate in lineRangeStart..lineRangeEnd) {
            val candidateLine = lineLayout.lines[lineIdxCandidate]
            if (yInParagraph < accumulatedLineY + candidateLine.lineHeight) {
                hitLineIndex = lineIdxCandidate
                break
            }
            accumulatedLineY += candidateLine.lineHeight
        }
        val hitLine = lineLayout.lines[hitLineIndex]

        // === Step 2: segment / charOffsetInSegment 결정 (xInContent 기준 누적 X) ===
        var segmentCumulativeX = 0
        var hitSegmentIndex = 0
        var charOffsetInSegment = 0
        var foundSegment = false

        for ((segmentIdxCandidate, lineSegment) in hitLine.segments.withIndex()) {
            if (xInContent < segmentCumulativeX + lineSegment.widthEMU) {
                hitSegmentIndex = segmentIdxCandidate
                // segment 안 char offset 산출 — textMeasurement.breakText 위임 (EMU → pixel 변환)
                val xInSegmentEmu = (xInContent - segmentCumulativeX).coerceAtLeast(0)
                val xInSegmentPixel = CoordinateSystem.emuToPixel(xInSegmentEmu, defaultDpi)
                // breakText 는 Run.text[start..end) 안에서 maxWidthPixel 안에 들어가는 char count 반환.
                // start = lineSegment.startOffset (LineSegment.startOffset — Run.text 안 0-based offset),
                // end = lineSegment.endOffset.
                val segmentRunText = lineSegment.run.text
                val segmentStartInRun = lineSegment.startOffset
                val segmentEndInRun = lineSegment.endOffset
                val charsFitWithinXInSegment = textMeasurement.breakText(
                    format = lineSegment.run.format,
                    text = segmentRunText,
                    start = segmentStartInRun,
                    end = segmentEndInRun,
                    maxWidthPixel = xInSegmentPixel
                )
                // breakText 반환값은 segment 안 fit char count (segment-local) — 그대로 사용.
                // 단, segment 의 length (= segmentEndInRun - segmentStartInRun) 를 초과하면 clamp.
                charOffsetInSegment = charsFitWithinXInSegment.coerceIn(0, lineSegment.length)
                foundSegment = true
                break
            }
            segmentCumulativeX += lineSegment.widthEMU
        }

        // segments 가 비어있거나 (UDQ-5 — 빈 paragraph) X 가 모든 segment 너비 합을 초과한 경우,
        // 마지막 segment 의 끝 위치로 fallthrough.
        if (!foundSegment) {
            if (hitLine.segments.isEmpty()) {
                // 빈 paragraph (UDQ-5) — segmentIndex = 0 / charOffsetInSegment = 0 자연 정합.
                hitSegmentIndex = 0
                charOffsetInSegment = 0
            } else {
                // X 가 line 의 모든 segment 폭 합 초과 — 마지막 segment 의 끝으로 clamp.
                hitSegmentIndex = hitLine.segments.lastIndex
                charOffsetInSegment = hitLine.segments[hitSegmentIndex].length
            }
        }

        // === Step 3: paragraph-안 absolute char offset 산출 ===
        // line 시작 char offset = 이전 line 의 endCharOffset (또는 lineIndex == 0 이면 0).
        val lineStartCharOffset = if (hitLineIndex == 0) {
            0
        } else {
            lineLayout.lines[hitLineIndex - 1].endCharOffset
        }
        // hit line 안 이전 segments 의 length 합.
        val charOffsetInLineBeforeHitSegment = hitLine.segments
            .take(hitSegmentIndex)
            .sumOf { it.length }
        val charOffset = lineStartCharOffset + charOffsetInLineBeforeHitSegment + charOffsetInSegment

        return TextHitResult(
            paragraphId = paragraph.id,
            paragraphIndex = paragraphIndex,
            lineIndex = hitLineIndex,
            segmentIndex = hitSegmentIndex,
            charOffset = charOffset
        )
    }

    /**
     * viewport 안 paragraph 부분 height (lineRangeStart..lineRangeEnd inclusive) 의 line height 합.
     *
     * # 책임
     *
     * paragraph 가 EphemeralPage 의 viewport 안 부분 표시 (첫 paragraph 의
     * `startCharInFirstPara > 0` 또는 마지막 paragraph 의 `endCharInLastPara > 0`) 시, line
     * 단위로 viewport 가 잘리는 영역의 height 를 정확히 산출한다. paragraph 통째 표시인 경우
     * (lineRangeStart = 0, lineRangeEnd = lines.lastIndex) 결과는 [ParagraphLineLayout.totalHeight]
     * 와 동일.
     *
     * # 빈 paragraph 처리 (UDQ-5)
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환 —
     * lineRangeStart = lineRangeEnd = 0 자연 정합. 결과 = 그 빈 line 의 lineHeight.
     *
     * # ParagraphFormat.spaceBefore / spaceAfter
     *
     * 현재 ParagraphFormat 미보유 — spec §3.4 의 `paraHeightTotal = spaceBefore + totalHeight
     * + spaceAfter` 는 `lineHeight 합` 만 사용 (추후 ParagraphFormat 확장 시 보강).
     *
     * @param lineLayout paragraph 의 line layout
     * @param lineRangeStart viewport 안 line index 시작 (inclusive)
     * @param lineRangeEnd viewport 안 line index 끝 (inclusive)
     * @return lineRangeStart..lineRangeEnd 의 line height 합 (EMU)
     */
    private fun computeParagraphPartialHeight(
        lineLayout: ParagraphLineLayout,
        lineRangeStart: Int,
        lineRangeEnd: Int
    ): Int {
        if (lineLayout.lines.isEmpty()) return 0
        var partialHeight = 0
        for (lineIdx in lineRangeStart..lineRangeEnd) {
            partialHeight += lineLayout.lines[lineIdx].lineHeight
        }
        return partialHeight
    }

    /**
     * Tier 3 ([boundaryMetricCache]) cache hit 보장 — miss 시 즉시 산출 + store 후 반환.
     *
     * # 책임
     *
     * Hit Test ([hitTestText]) 가 PermanentPage 분기에서 [PageBoundaryMetric] 의
     * `(lastFitParaIndex, lastFitCharInPara)` 를 활용 — 일반 호출 흐름은 Stage 2 의
     * [layoutDocument] / Stage 4 의 [applyTextFlowChange] 가 미리 [PageBoundaryMetric]
     * 을 store 하지만, 본 메서드는 cache miss 가 발생할 수 있는 비순서적 호출 (예: 단위 테스트
     * 또는 layoutDocument 미호출 직후 hitTestText 호출) 에 대비하여 안전하게 산출 + store.
     *
     * # 산출 패턴
     *
     * cache hit → 캐시 결과 반환. cache miss → [computeAndCachePermanentPageLayout] 호출
     * (Tier 1 + Tier 3 모두 갱신) + 갱신된 [PageBoundaryMetric] 반환. 갱신 직후 cache get 은
     * 항상 hit 보장 (실패 시 internal invariant 위반 — `IllegalStateException`).
     *
     * # idempotent
     *
     * 동일 PermanentPage 를 두 번 호출해도 결과 동일 (cache hit fast path).
     *
     * @param page PermanentPage (cache miss 시 layout 산출 대상)
     * @return [PageBoundaryMetric] (cache hit 또는 신규 산출)
     */
    private fun ensurePageBoundaryMetric(page: PermanentPage): PageBoundaryMetric {
        boundaryMetricCache.get(page.id)?.let { return it }
        // cache miss — Tier 1 + Tier 3 갱신 (Stage 2 의 산출 helper 재사용)
        computeAndCachePermanentPageLayout(page)
        return boundaryMetricCache.get(page.id)
            ?: throw IllegalStateException(
                "Internal: PageBoundaryMetric cache miss after computeAndCachePermanentPageLayout " +
                    "(pageId=${page.id.raw}). Tier 3 cache store invariant violated."
            )
    }

    // ===== v1 호환 wrapper (DI7 옵션 A — Stage 6 영역) =====

    /**
     * **v1 호환 wrapper 의 mutable state** — `calculateLayout(document)` 호출 결과를 저장.
     *
     * v2 의 [layoutDocument] 는 새 Document 를 반환하는 immutable copy-on-write 패턴이지만,
     * v1 호출자 (RenderingPipeline / EditorScreen 등 7 파일) 는 `calculateLayout(document)`
     * 호출 후 `getPages()` / `getPageCount()` / `getPageForY(y)` / `getDocumentHeight()` 등을
     * 인자 없이 호출하는 패턴. 본 mutable state 에 마지막 [layoutDocument] 결과를 저장하여
     * 인자 없는 v1 query 를 지원한다.
     *
     * # 동시성 정책
     *
     * 본 클래스는 단일 스레드 (Editor 메인 스레드 또는 PDF Export 격리 스레드) 에서만 사용
     * 되는 컨벤션 (RenderingStack 격리 — DOCUNOTE-149). volatile / synchronized 미사용.
     *
     * # 후속 이슈 (DOCUNOTE-153 / 154) 영역
     *
     * 호출자 측의 v2 마이그레이션 (Document 인자 직접 전달, `Document.pages` 직접 사용 등) 후
     * 본 mutable state + wrapper 메서드 7 개 일괄 폐기 예정.
     */
    private var lastLayoutDocument: Document? = null

    /**
     * v1 호환 wrapper — [layoutDocument] 호출 + 결과를 [lastLayoutDocument] 에 저장.
     *
     * v1 호출자 (RenderingPipeline / EditorScreen 등) 는 `calculateLayout(document)` 호출 후
     * 인자 없이 `getPages()` / `getPageCount()` / `getPageForY(y)` 등을 호출하므로, 본 wrapper
     * 가 mutable state 에 결과를 저장하여 v1 query 패턴을 지원한다.
     *
     * 호출자 v2 마이그레이션 시 (DOCUNOTE-153 / 154) 본 wrapper 호출처를 [layoutDocument] 호출
     * + 결과 Document 를 호출자 측 state 로 직접 보유하는 패턴으로 교체 예정.
     */
    @Deprecated(
        message = "Use layoutDocument(document): Document. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("layoutDocument(document)")
    )
    override fun calculateLayout(document: Document) {
        lastLayoutDocument = layoutDocument(document)
    }

    /**
     * v1 호환 wrapper — [lastLayoutDocument] 의 pages 반환.
     *
     * `calculateLayout` 미호출 상태에서는 빈 리스트 반환 (v1 동작 정합 — `LayoutEngine.kt`
     * v1 의 `getPages(): List<PageInfo> = emptyList()` default 정합).
     *
     * 호출자 v2 마이그레이션 시 (DOCUNOTE-153 / 154) `Document.pages` 직접 사용으로 교체 예정.
     */
    @Deprecated(
        message = "Use Document.pages directly. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("document.pages")
    )
    override fun getPages(): List<Page> = lastLayoutDocument?.pages ?: emptyList()

    /**
     * v1 호환 wrapper — [lastLayoutDocument].pages.size 반환.
     *
     * `calculateLayout` 미호출 상태에서는 0 반환 (v1 동작 정합).
     */
    @Deprecated(
        message = "Use Document.pages.size directly. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("document.pages.size")
    )
    override fun getPageCount(): Int = lastLayoutDocument?.pages?.size ?: 0

    /**
     * v1 호환 wrapper — Document-level Y 좌표 (EMU) 가 속한 [Page] 검색.
     *
     * # 동작
     *
     * Tier 3 (PageBoundaryMetric) 캐시 의 `paragraphTopOffsets` 합산을 통해 Page 별 누적 height
     * 를 산출한 후, 인자 [y] 가 속한 Page 를 반환. v2 의 viewport 정책은 DOCUNOTE-154 영역
     * 으로 본 wrapper 는 단순 누적 height 비교만 수행.
     *
     * # 본 wrapper 의 한계 (R5 / R7)
     *
     * v2 의 EphemeralPage chain 은 부모 PermanentPage 의 흐름을 분할 표현하므로 cumulative
     * Y 산출 시 자식 chain 도 별도 페이지로 누적해야 한다. 본 wrapper 는 단순화된 `pageSettings.pageHeight`
     * 누적 산출을 사용 — 정확한 cursor / scroll 매핑은 DOCUNOTE-154 의 v2 viewport 정책 영역.
     *
     * `calculateLayout` 미호출 상태 또는 빈 문서 → null 반환.
     */
    @Deprecated("v2 viewport/scroll 정책은 DOCUNOTE-154 영역. v1 compatibility wrapper.")
    override fun getPageForY(y: Int): Page? {
        val doc = lastLayoutDocument ?: return null
        var accumulatedY = 0L
        for (page in doc.pages) {
            val pageHeight = page.pageSettings.pageSize.heightEmu
            val pageBottom = accumulatedY + pageHeight
            if (y.toLong() < pageBottom) return page
            accumulatedY = pageBottom
        }
        return null
    }

    /**
     * v1 호환 wrapper — [viewport] 와 교차하는 [Page] 들 검색.
     *
     * # 동작
     *
     * [getPageForY] 와 동일한 cumulative Y 산출. viewport 의 top / bottom Y 가 걸치는 모든
     * Page 를 반환. EphemeralPage chain 정확 viewport 정책은 DOCUNOTE-154 영역.
     *
     * `calculateLayout` 미호출 상태 → 빈 리스트 반환.
     */
    @Deprecated("v2 viewport culling 정책은 DOCUNOTE-154 영역. v1 compatibility wrapper.")
    override fun getVisiblePages(viewport: RectEMU): List<Page> {
        val doc = lastLayoutDocument ?: return emptyList()
        val result = mutableListOf<Page>()
        var accumulatedY = 0L
        for (page in doc.pages) {
            val pageHeight = page.pageSettings.pageSize.heightEmu
            val pageTop = accumulatedY
            val pageBottom = accumulatedY + pageHeight
            // viewport 와 교차 검사
            val intersects = pageBottom > viewport.top.toLong() && pageTop < viewport.bottom.toLong()
            if (intersects) result.add(page)
            accumulatedY = pageBottom
        }
        return result
    }

    /**
     * v1 호환 wrapper — paragraph 의 Document-level bounds 산출.
     *
     * # 동작
     *
     * Tier 3 (PageBoundaryMetric) 캐시의 `paragraphTopOffsets` + Page-level cumulative Y 로
     * paragraph 의 Document-level top / bottom 산출. paragraph 가 EphemeralPage chain 에
     * 분산된 경우의 정확 bounds 는 DOCUNOTE-153 의 PositionCalculator 영역.
     *
     * `calculateLayout` 미호출 또는 paragraphId 미발견 → null 반환.
     *
     * # 본 wrapper 의 한계 (R5 / R7)
     *
     * 본 wrapper 는 paragraph 가 속한 PermanentPage 의 contentArea 를 단일 행 height 로
     * 계산하지 않고, `paragraphTopOffsets[i]` ~ `paragraphTopOffsets[i+1]` 의 차이로 paragraph
     * height 를 산출. 마지막 paragraph 는 Tier 3 캐시의 `lastFitParaIndex` 까지 사용.
     */
    @Deprecated("v2 paragraph bounds 산출은 PositionCalculator 영역 (DOCUNOTE-153). v1 compatibility wrapper.")
    override fun getParagraphBounds(paragraphId: ParagraphId): RectEMU? {
        val doc = lastLayoutDocument ?: return null
        var accumulatedPageY = 0L

        for (page in doc.pages) {
            val pageHeight = page.pageSettings.pageSize.heightEmu

            if (page is PermanentPage) {
                val paragraphIndex = page.flow.paragraphs.indexOfFirst { it.id == paragraphId }
                if (paragraphIndex >= 0) {
                    val metric = boundaryMetricCache.get(page.id)
                    val contentArea = metric?.contentArea ?: computeContentArea(page.pageSettings)
                    val topOffsets = metric?.paragraphTopOffsets

                    val paraTopInPage = topOffsets?.getOrNull(paragraphIndex)?.toLong() ?: 0L
                    val paraBottomInPage = topOffsets?.getOrNull(paragraphIndex + 1)?.toLong()
                        ?: contentArea.height.toLong()

                    val docTop = accumulatedPageY + contentArea.top.toLong() + paraTopInPage
                    val docBottom = accumulatedPageY + contentArea.top.toLong() + paraBottomInPage
                    val docLeft = contentArea.left.toLong()
                    val docRight = contentArea.right.toLong()
                    return RectEMU(
                        left = docLeft.toInt(),
                        top = docTop.toInt(),
                        right = docRight.toInt(),
                        bottom = docBottom.toInt()
                    )
                }
            }

            accumulatedPageY += pageHeight
        }
        return null
    }

    /**
     * v1 호환 wrapper — Document 전체 height (모든 Page 의 `pageSize.heightEmu` 합) 반환.
     *
     * # 동작
     *
     * `lastLayoutDocument.pages` 의 모든 Page 의 `pageSize.heightEmu` 합산. 정확한 multi-page
     * scroll 모델은 DOCUNOTE-154 영역.
     *
     * `calculateLayout` 미호출 상태 → 0 반환.
     */
    @Deprecated("v2 document height 산출은 Document.pages 합산 영역 (DOCUNOTE-154). v1 compatibility wrapper.")
    override fun getDocumentHeight(): Int {
        val doc = lastLayoutDocument ?: return 0
        val totalEmu = doc.pages.sumOf { it.pageSettings.pageSize.heightEmu }
        // Long → Int narrowing: 일반 multi-page 문서 (수백 페이지 이내) 는 Int.MAX_VALUE 안에
        // 안정적으로 들어감. 매우 긴 문서 (수천 페이지+) 는 별도 이슈에서 Long 확장.
        return if (totalEmu > Int.MAX_VALUE) Int.MAX_VALUE else totalEmu.toInt()
    }
}

// ============================================================================
// DOCUNOTE-153 Stage 1 — paragraph split helper 의 메타정보 컨테이너
// ============================================================================

/**
 * paragraph split helper ([LayoutEngineImpl.extractCharRangeWithParagraphSplit]) 의 split
 * 메타정보 컨테이너 — Planning §3.1.3.
 *
 * # 책임
 *
 * 본 data class 는 **단위 테스트의 검증 보조용** 으로만 사용된다. 본 이슈 (DOCUNOTE-153)
 * 의 promote 본문 (Stage 2) 은 본 data class 를 활용하지 않음 — D8 결정에 따라 promote 는
 * `Document` 만 반환하고 cursor 재매핑은 호출자 (Editor — 별도 후속 이슈) 가 Document
 * 검색만으로 수행. 본 data class 는 helper 의 split 동작 자체 (UDQ-7 의 RunId 보존, R2 의
 * surrogate pair 안전 보정 등) 를 단위 테스트에서 직접 검증하기 위한 *부수 정보 통로*.
 *
 * # 필드
 *
 * @property originalParagraphIds split 대상이 된 원래 [Paragraph] 들의 [ParagraphId] 시퀀스.
 *   - Case A (경계 정렬, split 0) → empty list ([empty])
 *   - Case B 단일 paragraph 안 분할 → 길이 1
 *   - Case B 다중 paragraph + start/end side 동시 split → 길이 2
 * @property splitMappings 원래 [ParagraphId] → split 결과로 생성된 새 [ParagraphId] 들의 매핑.
 *   - 단일 paragraph 안 분할 → 원래 1 개 → 새 3 개 (좌 / 가운데 / 우)
 *   - 다중 paragraph 의 start side / end side split → 각 원래 1 개 → 새 2 개 (좌 / 우)
 *
 * # 결정 매트릭스 반영
 *
 * - **D8** (promote 반환 형식 = `Document` 단일): 본 data class 는 promote 시그니처에 노출 X —
 *   `LayoutEngineImpl` 의 internal helper 시그니처 (`extractCharRangeWithParagraphSplit`)
 *   의 Triple 셋째 슬롯에만 등장. 외부 노출 X.
 * - **UDQ-5** (data class vs class — 옵션 A mixed): 본 컨테이너는 value-typed leaf — `data class`
 *   채택 (`equals` / `hashCode` 자동 가치). invariant 강도 약함 (단순 메타정보).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. [ParagraphId] (typed value class) 만 의존.
 *
 * @see LayoutEngineImpl.extractCharRangeWithParagraphSplit
 * @see LayoutEngineImpl.splitRunsAtCharOffset
 */
internal data class ParagraphSplitInfo(
    val originalParagraphIds: List<ParagraphId>,
    val splitMappings: Map<ParagraphId, List<ParagraphId>>
) {
    companion object {
        /**
         * Case A (경계 정렬) — split 0 의 empty 인스턴스 factory.
         */
        fun empty(): ParagraphSplitInfo = ParagraphSplitInfo(
            originalParagraphIds = emptyList(),
            splitMappings = emptyMap()
        )
    }
}

// ============================================================================
// DOCUNOTE-153 Stage 3 — Hit Test 의 paragraph 슬라이스 결정 컨테이너
// ============================================================================

/**
 * Hit Test ([LayoutEngineImpl.hitTestText]) 의 PermanentPage / EphemeralPage 분기 결과
 * 통합 컨테이너 — Planning §3.3.4.
 *
 * # 책임
 *
 * `hitTestText` 본문이 PermanentPage / EphemeralPage 분기에서 산출하는 4 항목 (paragraphs
 * 슬라이스 + paraIndexBase + startCharInFirstPara + endCharInLastPara) 을 단일 컨테이너로
 * 묶어, 본문 loop 의 paragraph 순회 + Y hit 검출 + line range 결정에 일관 입력으로 사용된다.
 *
 * # 분기별 산출 패턴
 *
 * **PermanentPage 분기**:
 * - `paragraphs` = `permanentPage.flow.paragraphs.subList(0, lastFitParaIndex (+ 1))`
 *   (lastFitCharInPara > 0 이면 +1 — 마지막 paragraph 일부 표시)
 * - `paraIndexBase` = 0
 * - `startCharInFirstPara` = 0 (PermanentPage 의 첫 paragraph 는 항상 처음부터)
 * - `endCharInLastPara` = lastFitCharInPara (paragraph 단위 분배 시 0)
 *
 * **EphemeralPage 분기**:
 * - `paragraphs` = `parentPermanent.flow.paragraphs.subList(startParaIndex, endParaIndex (+ 1))`
 *   (endCharInPara > 0 이면 +1)
 * - `paraIndexBase` = `flowRange.startParaIndex` (TextHitResult.paragraphIndex 산출 base)
 * - `startCharInFirstPara` = `flowRange.startCharInPara` (첫 paragraph 의 부분 시작 위치)
 * - `endCharInLastPara` = `flowRange.endCharInPara` (마지막 paragraph 의 부분 끝 위치)
 *
 * # 결정 매트릭스 반영
 *
 * - **D6** (Page 자식 2 종): PermanentPage / EphemeralPage 만 처리. EphemeralPage 의 부모
 *   PermanentPage 는 `findParentPermanentPage` 호출로 검색.
 * - **UDQ-5** (data class vs class): 본 컨테이너는 value-typed leaf — `data class` 채택.
 *   invariant 강도 약함 (단순 슬라이스 메타정보).
 * - **D4** (char 단위 정밀도): startCharInFirstPara / endCharInLastPara 는 paragraph-안 char
 *   offset (exclusive) 으로, `hitTestInLineLayout` 의 viewport 안 line 범위 산출에 직접 사용.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. [Paragraph] (Domain Layer entity) 만 의존.
 *
 * @property paragraphs Hit Test 대상 paragraph 슬라이스 (Page 가 표시하는 viewport 안 부분).
 * @property paraIndexBase paragraphs 의 첫 항목이 부모 PermanentPage.flow.paragraphs 안에서
 *   가지는 0-based index. PermanentPage 분기는 0, EphemeralPage 분기는 flowRange.startParaIndex.
 * @property startCharInFirstPara paragraphs 의 첫 paragraph 의 viewport 시작 char offset
 *   (inclusive, 0-based). 0 이면 paragraph 처음부터 표시.
 * @property endCharInLastPara paragraphs 의 마지막 paragraph 의 viewport 끝 char offset
 *   (exclusive, 0-based). 0 이면 paragraph 끝까지 표시 (또는 paragraph 통째로 다음 페이지로).
 *
 * @see LayoutEngineImpl.hitTestText
 * @see LayoutEngineImpl.hitTestInLineLayout
 */
private data class HitTestSlice(
    val paragraphs: List<Paragraph>,
    val paraIndexBase: Int,
    val startCharInFirstPara: Int,
    val endCharInLastPara: Int
)
