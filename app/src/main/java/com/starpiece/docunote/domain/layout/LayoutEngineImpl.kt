package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.cache.LineLayoutCache
import com.starpiece.docunote.domain.layout.cache.PageBoundaryCache
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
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
        // RectEMU(Long) cascade — PageMargins/PageSize는 이미 Long, .toInt() narrow 제거
        // (DOCUNOTE-163 Phase 1 Stage 1 정합).
        val left = pageSettings.margins.left
        val top = pageSettings.margins.top
        val right = pageSettings.pageSize.widthEmu - pageSettings.margins.right
        val bottom = pageSettings.pageSize.heightEmu - pageSettings.margins.bottom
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
     * @param contentWidthEmu 줄 바꿈 기준 너비 (EMU, 일반적으로 [computeContentArea] 결과의 width).
     *                        DOCUNOTE-163 Phase 2 Stage 5 + Phase 4.5 Stage 14 (UDQ-163-8 = C 정합)
     *                        으로 interface + 내부 [getOrComputeLineLayout] / [com.starpiece.docunote.domain.layout.ILineBreaker]
     *                        / [LineLayoutCache.Key.contentWidthEmu] 모두 [Long] 격상 — 잠정 `.toInt()`
     *                        narrow conversion 자연 해소.
     * @return 캐시 또는 신규 산출된 [ParagraphLineLayout], paragraph 가 Document 안에 없으면 null
     */
    override fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Long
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
        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): getOrComputeLineLayout /
        // LineLayoutCache.Key.contentWidthEmu / ILineBreaker.calculateLineLayout 모두 Long 격상으로
        // contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        val contentWidthEmu = contentArea.width
        val paragraphs = page.flow.paragraphs

        // paragraph 별 line layout 산출 + Tier 1 캐시 store
        // 동시에 paragraph 별 totalHeight + spaceBefore + spaceAfter 누적 합산
        // spec v0.3 §3.3: paraHeightTotal = spaceBefore + totalHeight + spaceAfter
        val paragraphTopOffsets = mutableListOf<Long>()
        var accumulatedY = 0L
        for (paragraph in paragraphs) {
            paragraphTopOffsets.add(accumulatedY)
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
            val fmt = paragraph.format
            accumulatedY += fmt.spaceBefore + lineLayout.totalHeight + fmt.spaceAfter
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
     * # spaceBefore / spaceAfter 처리
     *
     * spec v0.3 §3.3: `paraHeightTotal = spaceBefore + totalHeight + spaceAfter`.
     * ParagraphFormat.spaceBefore / spaceAfter 필드를 실제 참조하여 paraHeightTotal 산출.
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
        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): getOrComputeLineLayout /
        // LineLayoutCache.Key.contentWidthEmu / ILineBreaker.calculateLineLayout 모두 Long 격상으로
        // contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        val contentWidthEmu = contentArea.width
        val contentHeight = contentArea.height
        val paragraphs = page.flow.paragraphs

        var accumulatedHeight = 0L
        for ((i, paragraph) in paragraphs.withIndex()) {
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
            // spec §3.3: paraHeightTotal = spaceBefore + totalHeight + spaceAfter.
            val fmt = paragraph.format
            val paraHeightTotal = fmt.spaceBefore + lineLayout.totalHeight + fmt.spaceAfter

            if (accumulatedHeight + paraHeightTotal <= contentHeight) {
                // paragraph 통째 fit
                accumulatedHeight += paraHeightTotal
                continue
            }

            // paragraph 일부 또는 전체가 boundary 초과 — 줄 단위 분할
            val availableHeight = contentHeight - accumulatedHeight
            if (availableHeight <= 0L) {
                // paragraph 자체가 시작도 못 함 — 통째로 다음 자식으로
                return Pair(i, 0)
            }

            var lineHeightAcc = 0L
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
        contentWidthEmu: Long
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
     * spec §3.4: `paraHeightTotal = spaceBefore + totalHeight + spaceAfter`.
     * ParagraphFormat.spaceBefore / spaceAfter 필드를 실제 참조하여 paraHeightTotal 산출.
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
        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): getOrComputeLineLayout /
        // LineLayoutCache.Key.contentWidthEmu / ILineBreaker.calculateLineLayout 모두 Long 격상으로
        // contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        val contentWidthEmu = contentArea.width
        val contentHeight = contentArea.height
        var accumulatedHeight = 0L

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
            val fmt = paragraph.format

            // spec §3.3: spaceBefore 는 paragraph 시작 전 가산.
            // paragraph 통째로 fit 여부와 무관하게 paragraph 진입 시 spaceBefore 를 소비.
            accumulatedHeight += fmt.spaceBefore

            if (lines.isEmpty()) {
                // 빈 paragraph (Run 0 개 또는 빈 텍스트) — spaceAfter 도 가산 후 진행.
                accumulatedHeight += fmt.spaceAfter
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
                // spec §3.3: spaceAfter 는 paragraph 종료 후 가산.
                accumulatedHeight += fmt.spaceAfter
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
     * - [com.starpiece.docunote.domain.document.findParentPermanentPage] (Step 1 helper —
     *   Planning §3.2.3, DOCUNOTE-155 Stage 0 cosmetic 으로 top-level extension SSoT 흡수)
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
        val parentPermanent = document.findParentPermanentPage(ephemeralPageId)
            ?: throw PromotionFailureException(
                "Promotion failed at pre-condition: Orphan EphemeralPage id=${ephemeralPageId.raw} — " +
                    "no parent PermanentPage references this EphemeralPage in ephemeralPageIds"
            )
        // findParentPermanentPage 는 PermanentPage 인스턴스가 [pageId] 를 가리키는 경우 자기
        // 자신을 반환할 수 있으나 (PermanentPage), 본 promote 진입은 위에서 ephemeralPage 가
        // EphemeralPage 임을 사전 검증했으므로 결과는 항상 ephemeralPage 의 부모 PermanentPage.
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
            // DOCUNOTE-178 Iteration 3 Stage 11 — splitInfo 활용:
            //   Step 4 안 precedingChildren 의 flowRange 자동 재정렬 input 으로 활용
            //   (UDQ-Iter3-2 = Step 4 / UDQ-Iter3-3 = (b) endParaIndex + endCharInPara 모두 재계산).
            val (extractedParagraphs, paragraphsForUpdatedPermanent, splitInfo) =
                extractCharRangeWithParagraphSplit(parentPermanent.flow.paragraphs, ephemeralPage.flowRange)

            // Step 2: 자식 EphemeralPage 식별 + followingChildren 분리 (parent vs promoted)
            //
            // DOCUNOTE-178 Iteration 5 Stage 16 — R-iter3-6 A-1 main code 정정 (D-Iter5-2=B,
            //   UDQ-Iter5-1=α helper 신설):
            //   parentPermanent.ephemeralPageIds 안 ephemeralPageId 직후의 자식들 (followingChildren)
            //   은 cover 영역이 v2 도메인 invariant (I-PP3/I-PP4) 안 *parent 의 잔여 paragraphs* 영역.
            //   따라서 promoted 로 이동하면 parent 의 잔여 paragraphs 가 cover 안 됨 (I-PP3 위반).
            //   v2 정합 path = followingChildren 가 parent 안 잔존 + 새 parent.paragraphs 인덱스
            //   기준으로 flowRange 재정렬 ([partitionFollowingChildrenForPromotion] helper 호출).
            val followingChildIds = parentPermanent.ephemeralPageIds
                .subList(ephemeralIndexInParent + 1, parentPermanent.ephemeralPageIds.size)
                .toList()
            val followingChildPages: List<EphemeralPage> = followingChildIds.map { childId ->
                val childPage = document.pages.firstOrNull { it.id == childId }
                    ?: throw IllegalStateException(
                        "Internal: child EphemeralPage id=${childId.raw} listed in " +
                            "parent.ephemeralPageIds but not found in Document.pages"
                    )
                childPage as? EphemeralPage
                    ?: throw IllegalStateException(
                        "Internal: child Page id=${childId.raw} listed in parent.ephemeralPageIds " +
                            "but actual type=${childPage::class.simpleName} (expected EphemeralPage)"
                    )
            }
            val (parentRetainedFollowingChildren, promotedChildren) =
                partitionFollowingChildrenForPromotion(
                    followingChildren = followingChildPages,
                    ephemeralFlowRange = ephemeralPage.flowRange,
                    updatedParentParagraphs = paragraphsForUpdatedPermanent,
                    splitInfo = splitInfo
                )

            // Step 3: 새 PermanentPage promotedPermanent 생성 (I-FP3 PageId 승계, D9 deep copy)
            val promotedPermanent = PermanentPage(
                id = ephemeralPage.id,                                        // I-FP3 PageId 승계
                pageSettings = ephemeralPage.pageSettings.copy(),             // D9 — deep copy
                overlays = ephemeralPage.overlays + newOverlay,               // I-EP1 정합 (빈 list + new)
                flow = TextFlow(extractedParagraphs),
                ephemeralPageIds = promotedChildren.map { it.id }             // 자식들 이동 (Iter 5 v2 — 일반적으로 empty)
            )

            // Step 4: 부모 PermanentPage 갱신 (paragraphs 잔여 + 자식 chain 절단)
            //
            // DOCUNOTE-178 Iteration 3 Stage 11 — Step 4 안 precedingChildren flowRange 자동 재정렬
            // (UDQ-Iter3-2 정합 — K-Iter3-2):
            //   Step 1 의 `extractCharRangeWithParagraphSplit` 결과로 paragraph 인스턴스가 변경된
            //   경우 (Case B start side / both side split), 격상 대상 직전 자식들 (precedingChildren)
            //   의 flowRange 가 새 parent.paragraphs 인덱스 / 길이 기준으로 정합 안 되는 영역 발생.
            //   `recalibrateChildFlowRange` helper 가 splitInfo 기반으로 endParaIndex + endCharInPara
            //   를 자동 재계산하여 새 parent 의 I-PP3 strict (lastEnd 정합) 보장 (UDQ-Iter3-3 = (b)).
            val precedingChildIdsList = parentPermanent.ephemeralPageIds
                .subList(0, ephemeralIndexInParent)
                .toList()
            val recalibratedPrecedingChildren: List<EphemeralPage> = precedingChildIdsList.map { childId ->
                val childPage = document.pages.firstOrNull { it.id == childId }
                    ?: throw IllegalStateException(
                        "Internal: precedingChild EphemeralPage id=${childId.raw} listed in " +
                            "parent.ephemeralPageIds but not found in Document.pages"
                    )
                val childEphemeral = childPage as? EphemeralPage
                    ?: throw IllegalStateException(
                        "Internal: precedingChild Page id=${childId.raw} listed in " +
                            "parent.ephemeralPageIds but actual type=${childPage::class.simpleName} " +
                            "(expected EphemeralPage)"
                    )
                val recalibratedFlowRange = recalibrateChildFlowRange(
                    originalFlowRange = childEphemeral.flowRange,
                    updatedParagraphs = paragraphsForUpdatedPermanent,
                    splitInfo = splitInfo
                )
                EphemeralPage(
                    id = childEphemeral.id,
                    pageSettings = childEphemeral.pageSettings.copy(),       // D9 — deep copy
                    overlays = childEphemeral.overlays,                       // I-EP1 자체 보존 (빈 list)
                    flowRange = recalibratedFlowRange
                )
            }
            // DOCUNOTE-178 Iteration 5 Stage 16 — updatedParentPermanent.ephemeralPageIds 안
            //   precedingChild (recalibrated) + parentRetainedFollowingChild (recalibrated) 결합:
            //   v2 도메인 I-PP3/I-PP4 정합 — followingChildren 가 parent 잔여 paragraphs 의 cover 자식.
            val updatedParentPermanent = PermanentPage(
                id = parentPermanent.id,
                pageSettings = parentPermanent.pageSettings,                  // 변경 없음 — 인스턴스 보존
                overlays = parentPermanent.overlays,                          // 변경 없음 — 인스턴스 보존
                flow = TextFlow(paragraphsForUpdatedPermanent),
                ephemeralPageIds = precedingChildIdsList +
                    parentRetainedFollowingChildren.map { it.id }
            )

            // Step 5: staged Document 빌드 — Document.pages 갱신 (I-D4 정합 — 부모 직후 자식들이
            // ephemeralPageIds 순서로 연속 배치).
            //
            // DOCUNOTE-178 Iteration 5 Stage 16 — staged 구조 변경:
            //   기존 (Iter 3): parent + [preceding..., promoted(at ephemeral 자리), followingChildren_translated...]
            //   v2 (Iter 5):  parent + [preceding..., followingChildren_retained...] + promoted + promotedChildren
            //
            //   이 구조는 부모 PermanentPage 의 ephemeralPageIds = [preceding..., followingChildren...]
            //   가 부모 직후 연속 배치되어야 한다는 I-D4 정합 보장. promotedPermanent 는 그 다음에
            //   배치 (자체 자식 promotedChildren 이 있다면 그 직후 연속 배치).
            //
            //   원래 ephemeralPage / 원래 followingChild / 원래 precedingChild 위치는 모두 skip 하고
            //   updatedParent 위치 직후에 재구성된 순서로 일괄 삽입.
            val promotedChildIdSet: Set<PageId> = promotedChildren.map { it.id }.toSet()
            val parentRetainedFollowingChildIdSet: Set<PageId> =
                parentRetainedFollowingChildren.map { it.id }.toSet()
            val precedingChildIdSet: Set<PageId> = precedingChildIdsList.toSet()
            val stagedPages: List<Page> = buildList(document.pages.size + 1) {
                for (page in document.pages) {
                    when {
                        page.id == parentPermanent.id -> {
                            // updatedParent + 자식 sequence (precedingChildren_recalibrated +
                            // parentRetainedFollowingChildren) 연속 배치 (I-D4 정합)
                            add(updatedParentPermanent)
                            addAll(recalibratedPrecedingChildren)
                            addAll(parentRetainedFollowingChildren)
                        }
                        page.id == ephemeralPage.id -> {
                            // promotedPermanent + 자체 자식 (promotedChildren — v2 일반적으로 empty)
                            // 연속 배치 (I-D4 정합)
                            add(promotedPermanent)
                            addAll(promotedChildren)
                        }
                        page.id in precedingChildIdSet -> Unit  // 이미 updatedParent 직후 일괄 삽입
                        page.id in parentRetainedFollowingChildIdSet -> Unit  // 동일
                        page.id in promotedChildIdSet -> Unit  // 이미 promotedPermanent 직후 삽입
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

    // findParentPermanentPage : DOCUNOTE-155 Stage 0 cosmetic — top-level extension
    // [com.starpiece.docunote.domain.document.findParentPermanentPage] 로 SSoT 흡수.
    // private helper 제거 + 호출 site (promote / hitTestText) 는 extension 호출로 위임.

    /**
     * DOCUNOTE-178 Iteration 3 Stage 11 (Planning §3.1.2 / D-Iter3-4 재검증 §4.2.2 / UDQ-Iter3-3 = (b)) —
     * promote Step 4 안 precedingChild 의 flowRange 를 split 결과 paragraph 인스턴스 변경에 맞춰
     * 자동 재정렬한다.
     *
     * # 책임
     *
     * [extractCharRangeWithParagraphSplit] (Step 1) 의 결과로 paragraph 인스턴스가 변경된 영역
     * (Case B start side / both side split) 에서, 격상 대상 직전 자식들 (precedingChildren) 의
     * `flowRange.endParaIndex` / `endCharInPara` 가 새 `parent.paragraphs` 의 길이 / 인덱스 기준
     * 으로 정합되도록 재계산한다.
     *
     * # 알고리즘 (UDQ-Iter3-3 = (b) 정합)
     *
     * precedingChild 는 격상 대상 직전 자식 — 즉, 자식의 flowRange 는 항상
     * `parent.paragraphs[0..splitParaIndex]` 영역 안에 위치하며, end 측이 split 대상 paragraph
     * 인덱스보다 작거나 같다 (이 invariant 는 promote 호출 시점의 v2 도메인 I-PP3 가 보장).
     *
     * 재계산 logic:
     *
     * 1. **`endCharInPara == 0` 인 경우**:
     *    - paragraph 경계 정렬 — `endParaIndex` 가 새 `updatedParagraphs` 의 인덱스 한계
     *      (`updatedParagraphs.size`) 를 초과하지 않는지 검증만 수행하고 그대로 반환.
     * 2. **`endCharInPara > 0` 인 경우** — split 대상 paragraph 안에 endpoint 가 위치:
     *    - 새 `updatedParagraphs[endParaIndex]` 의 textLength 와 `endCharInPara` 를 비교.
     *    - `endCharInPara == updatedParagraphs[endParaIndex].textLength` →
     *      paragraph 경계 정렬로 정규화 (lastEnd → `(endParaIndex + 1, 0)`).
     *    - `endCharInPara < updatedParagraphs[endParaIndex].textLength` →
     *      새 paragraph 안 유효 endpoint — 보존.
     *    - `endCharInPara > updatedParagraphs[endParaIndex].textLength` →
     *      v2 도메인 I-EP4 위반 (precedingChild 가 split 대상 paragraph 의 길이를 초과).
     *      이 영역은 호출 시점 fixture 가 invariant 위반 — staged validation 단계에서 catch 됨.
     *      본 helper 는 endpoint 정규화 시도만 — endCharInPara 를 새 paragraph 의 textLength 로
     *      clamp 하면 정보 손실 위험. 보존하여 staged validation 에 위임.
     *
     * start 측 (`startParaIndex` / `startCharInPara`) 은 precedingChild 의 start 가 일반적으로
     * `(0, 0)` 또는 다른 precedingChild 의 endpoint 와 일치하며, split 대상 paragraph 영역과는
     * 분리되어 있으므로 본 helper 안 재계산 영역 외 (즉, start 는 보존).
     *
     * # SSoT
     *
     * 본 helper 는 `LayoutEngineImpl.promote` Step 4 안 단 한 번 호출 (DRY 정합).
     *
     * @param originalFlowRange precedingChild 의 원본 flowRange (parent.paragraphs 인덱스 기준)
     * @param updatedParagraphs Step 1 의 `paragraphsForUpdatedPermanent` — 새 parent.paragraphs
     * @param splitInfo Step 1 의 [ParagraphSplitInfo] — 본 helper 는 split 발생 여부 판단의
     *                  보조 정보로 활용 (`originalParagraphIds.isEmpty()` == Case A → 재계산 0).
     * @return 재정렬된 flowRange — start 보존, end 만 정규화 (UDQ-Iter3-3 = (b))
     */
    private fun recalibrateChildFlowRange(
        originalFlowRange: FlowRange,
        updatedParagraphs: List<Paragraph>,
        splitInfo: ParagraphSplitInfo
    ): FlowRange {
        // Case A (split 0) — paragraph 인스턴스 변경 없음 → 재계산 불필요, 원본 그대로 반환
        if (splitInfo.originalParagraphIds.isEmpty()) {
            return originalFlowRange
        }

        val endParaIndex = originalFlowRange.endParaIndex
        val endCharInPara = originalFlowRange.endCharInPara

        // endCharInPara == 0 → 경계 정렬 (paragraph 인스턴스 변경 영향 없음)
        if (endCharInPara == 0) {
            return originalFlowRange
        }

        // endCharInPara > 0 → split 대상 paragraph 안 endpoint
        // 방어적 검증: endParaIndex 가 updatedParagraphs 의 유효 인덱스 범위 안인지 확인.
        if (endParaIndex < 0 || endParaIndex >= updatedParagraphs.size) {
            // 인덱스 범위 외 — staged validation 에서 catch (본 helper 는 보존하여 위임)
            return originalFlowRange
        }

        val newParagraphLength = updatedParagraphs[endParaIndex].textLength()

        return when {
            // endCharInPara 가 새 paragraph 끝과 일치 → paragraph 경계 정렬로 정규화
            // (lastEnd = (endParaIndex + 1, 0) — I-PP3 strict 정합)
            endCharInPara == newParagraphLength -> FlowRange(
                startParaIndex = originalFlowRange.startParaIndex,
                startCharInPara = originalFlowRange.startCharInPara,
                endParaIndex = endParaIndex + 1,
                endCharInPara = 0
            )
            // endCharInPara 가 새 paragraph 안 유효 — 보존
            endCharInPara < newParagraphLength -> originalFlowRange
            // endCharInPara 가 새 paragraph 길이를 초과 → staged validation 에 위임 (보존)
            else -> originalFlowRange
        }
    }

    /**
     * DOCUNOTE-178 Iteration 5 Stage 16 (Planning §3.3.2 / D-Iter5-2=B / UDQ-Iter5-1=α) —
     * promote Step 2 안 followingChildren 의 cover 영역을 *parent 안 잔존* vs *promoted 로 이동*
     * 분리한다.
     *
     * # 책임 (R-iter3-6 A-1 정정 path)
     *
     * Iter 3 의 algorithm 은 `parentPermanent.ephemeralPageIds` 안 ephemeralPageId 직후의 자식들
     * (followingChildren) 을 전체 promotedPermanent 로 이동 + 단순 좌측 평행 이동 (delta =
     * ephemeralFlowRange.startParaIndex) 했다. 그러나 v2 도메인 invariant (I-PP3/I-PP4 strict) 안
     * followingChildren 의 flowRange 는 **parent 의 잔여 paragraphs 영역** (= [endParaIndex, end)
     * + Case B endSideRightSplit) 을 cover 한다 — 즉, 격상 후에도 cover 대상이 parent 안에 잔존.
     *
     * 따라서 v2 정합 path = followingChildren 가 parent 안 잔존 + 새 `updatedParent.paragraphs`
     * 인덱스 기준으로 flowRange 재정렬 (= 본 helper 반환의 first 영역).
     *
     * # algorithm (v2)
     *
     * 1. 각 followingChild 의 (oldStartParaIndex, oldStartCharInPara) + (oldEndParaIndex,
     *    oldEndCharInPara) 를 new updatedParent 안 (newStart, newEnd) 로 매핑
     *    ([mapFollowingPositionToNewParent]).
     * 2. 새 [EphemeralPage] 인스턴스 생성 (D9 deep copy 정합) + new flowRange 적용.
     * 3. 본 helper 안 일반적인 v2 logic 안 모든 followingChildren 가 parent 안 잔존 → second 영역
     *    (promotedChildren) 은 항상 empty list.
     *
     * # 의도된 동작 (Stage 16 환원 6 testcase 정합)
     *
     * - **Case A boundary-aligned** (ephemeralFlowRange = (startPara, 0, endPara, 0)):
     *   followingChild 의 start = (endPara, 0) → 새 updatedParent 안 (startPara, 0) (좌측 평행 이동
     *   `endPara - startPara` 만큼). parent 안 잔존.
     * - **Case B end-side split** (ephemeralFlowRange.endCharInPara > 0):
     *   followingChild 의 start = (endPara, endCharInPara) → 새 updatedParent 안
     *   (startPara + numSplitsRetained_before_endSplit, 0) (endSideRightSplit 위치). parent 안 잔존.
     * - **Case B both-side split**: 동일 — startSideLeftSplit + endSideRightSplit 가 parent 안 추가.
     * - **multi-followingChild chain**: 모든 followingChildren 가 동일 logic 적용.
     *
     * # SSoT
     *
     * 본 helper 는 [LayoutEngineImpl.promote] Step 2 안 단 한 번 호출 (DRY 정합).
     * [recalibrateChildFlowRange] 와 동일 패턴 — flowRange 재정렬 logic 의 단일 진실 공급원.
     *
     * # invariant 보장 (Iter 5 Stage 16 — Step 6 [validatePromotionInvariants] 통과)
     *
     * - **I-PP3 strict** (자식 union ⊆ parent.size cover): followingChildren 의 신규 flowRange 가
     *   `updatedParent.paragraphs.size` 까지 정확히 cover 함을 보장 (precedingChild + ephemeral 이
     *   추출되었으므로 followingChild 가 잔여 영역 cover).
     * - **I-PP4 strict** (인접 결합): followingChildren 간 인접 결합 + precedingChild 와 의 인접
     *   결합 보장 (좌측 평행 이동만 적용 — 인접 결합은 보존됨).
     *
     * @param followingChildren parent.ephemeralPageIds 안 ephemeralIndexInParent + 1 이후 자식들
     * @param ephemeralFlowRange 격상 대상 EphemeralPage 의 flowRange (parent.paragraphs 인덱스 기준)
     * @param updatedParentParagraphs 부모 갱신 후 paragraphs ([extractCharRangeWithParagraphSplit]
     *                                결과의 paragraphsForUpdatedPermanent)
     * @param splitInfo Step 1 의 [ParagraphSplitInfo] — Case A vs Case B 식별 + split 결과 메타정보
     * @return Pair(parentRetainedChildren, promotedChildren) — parent 안 잔존 (recalibrated) +
     *         promoted 안 이동 (v2 일반적으로 empty)
     */
    private fun partitionFollowingChildrenForPromotion(
        followingChildren: List<EphemeralPage>,
        ephemeralFlowRange: FlowRange,
        updatedParentParagraphs: List<Paragraph>,
        splitInfo: ParagraphSplitInfo
    ): Pair<List<EphemeralPage>, List<EphemeralPage>> {
        // v2 logic — 모든 followingChildren 가 parent 안 잔존, promoted 로 이동 0
        val parentRetained: List<EphemeralPage> = followingChildren.map { child ->
            val (newStartParaIndex, newStartCharInPara) = mapFollowingPositionToNewParent(
                oldParaIndex = child.flowRange.startParaIndex,
                oldCharInPara = child.flowRange.startCharInPara,
                ephemeralFlowRange = ephemeralFlowRange,
                splitInfo = splitInfo
            )
            val (newEndParaIndex, newEndCharInPara) = mapFollowingPositionToNewParent(
                oldParaIndex = child.flowRange.endParaIndex,
                oldCharInPara = child.flowRange.endCharInPara,
                ephemeralFlowRange = ephemeralFlowRange,
                splitInfo = splitInfo
            )
            EphemeralPage(
                id = child.id,
                pageSettings = child.pageSettings.copy(),         // D9 — deep copy
                overlays = child.overlays,                         // I-EP1 보존 (빈 list)
                flowRange = FlowRange(
                    startParaIndex = newStartParaIndex,
                    startCharInPara = newStartCharInPara,
                    endParaIndex = newEndParaIndex,
                    endCharInPara = newEndCharInPara
                )
            )
        }
        return Pair(parentRetained, emptyList())
    }

    /**
     * DOCUNOTE-178 Iteration 5 Stage 16 — followingChild 의 (oldParaIndex, oldCharInPara) 를
     * 새 updatedParent.paragraphs 인덱스 기준의 (newParaIndex, newCharInPara) 로 매핑하는 helper.
     *
     * # 매핑 logic
     *
     * 새 updatedParent.paragraphs 의 구성 (extractCharRangeWithParagraphSplit 영역):
     * - segment A: paragraphs[0..startParaIndex)                      (변경 없음)
     * - segment B: startSideLeftSplit (Case B startCharInPara > 0 만)
     * - segment C: endSideRightSplit  (Case B endCharInPara > 0 만, 또는 single-paragraph split)
     * - segment D: paragraphs[tailStartIndex..end)                    (좌측 평행 이동)
     *
     * 여기서 `tailStartIndex = endParaIndex + 1` (endSplit 있음) OR `endParaIndex` (없음) OR
     * `startParaIndex + 1` (single-paragraph split).
     *
     * # 매핑 케이스
     *
     * - oldParaIndex < startParaIndex → 변경 없음 (segment A)
     * - oldParaIndex == endParaIndex AND oldCharInPara == endCharInPara > 0 → segment C 의
     *   endSideRightSplit 위치, newCharInPara = 0 (rightSplit 의 시작)
     * - oldParaIndex >= tailStartIndex → segment D (좌측 평행 이동)
     *
     * # I-PP4 invariant 가정
     *
     * followingChild 는 I-PP4 안 ephemeral 의 직후 자식 → start_position = ephemeral.end_position
     * (= `(endParaIndex, endCharInPara)`). 따라서 oldParaIndex == endParaIndex AND oldCharInPara
     * == endCharInPara 매핑 logic 이 첫 매핑 site 의 정확 적용 site.
     *
     * @return Pair(newParaIndex, newCharInPara)
     */
    private fun mapFollowingPositionToNewParent(
        oldParaIndex: Int,
        oldCharInPara: Int,
        ephemeralFlowRange: FlowRange,
        splitInfo: ParagraphSplitInfo
    ): Pair<Int, Int> {
        val startParaIndex = ephemeralFlowRange.startParaIndex
        val endParaIndex = ephemeralFlowRange.endParaIndex
        val startCharInPara = ephemeralFlowRange.startCharInPara
        val endCharInPara = ephemeralFlowRange.endCharInPara

        val hasStartSideSplit = startCharInPara > 0
        val hasEndSideSplit = endCharInPara > 0
        val singleParagraphSplit =
            startParaIndex == endParaIndex && splitInfo.originalParagraphIds.isNotEmpty()

        val numSplitsRetained: Int =
            if (singleParagraphSplit) 2
            else (if (hasStartSideSplit) 1 else 0) + (if (hasEndSideSplit) 1 else 0)

        val tailStartIndex: Int =
            if (singleParagraphSplit) startParaIndex + 1
            else if (hasEndSideSplit) endParaIndex + 1
            else endParaIndex

        return when {
            // Before extraction zone — unchanged (segment A)
            oldParaIndex < startParaIndex -> Pair(oldParaIndex, oldCharInPara)

            // At endParaIndex with endCharInPara > 0 → maps to endSideRightSplit position
            // (segment C). In single-paragraph split, this is the rightSplit at startParaIndex + 1.
            // In multi-paragraph case, endSideRightSplit at startParaIndex + (1 if startSplit) + 0.
            hasEndSideSplit && oldParaIndex == endParaIndex && oldCharInPara == endCharInPara -> {
                val rightSplitPos =
                    if (singleParagraphSplit) startParaIndex + 1
                    else startParaIndex + (if (hasStartSideSplit) 1 else 0)
                Pair(rightSplitPos, 0)
            }

            // After extraction zone (tailStartIndex onwards) — shifted left by extracted count
            // (segment D)
            oldParaIndex >= tailStartIndex -> {
                val newIdx = oldParaIndex - tailStartIndex + startParaIndex + numSplitsRetained
                Pair(newIdx, oldCharInPara)
            }

            // Defensive: oldParaIndex in extraction zone but not at endSideRightSplit boundary —
            // followingChild shouldn't reference extracted paragraphs under I-PP4 strict.
            // staged validation 에 위임 (보존).
            else -> Pair(oldParaIndex, oldCharInPara)
        }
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

    // ===== DOCUNOTE-154 Stage 1 — Split atomic 7-step (책임 F — spec §8) =====

    /**
     * spec v0.3 §8.3 + Planning §3.2 — PermanentPage 를 두 PermanentPage 로 나누는
     * **7-step atomic transaction**.
     *
     * # 책임 (책임 F)
     *
     * 사용자 명시 액션 (메뉴 / 단축키 / 툴바 버튼) 으로 호출되는 페이지 나누기. 분할 대상
     * PermanentPage `originalPermanentPage` (= [permanentPageId] 의 페이지) 를 두 개의 PermanentPage
     * 로 분리한다:
     *   - **originalPermanentPage** (= 분할 후 앞, PageId 보존): paragraphs[0 until splitParaIndex]
     *   - **newPermanentPage** (= 분할 후 뒤, 새 PageId 발급): paragraphs[splitParaIndex until end]
     *
     * 자식 EphemeralPage chain 은 paragraph 경계 (D2 / spec §8.2) 를 기준으로 두 PermanentPage 에
     * 분배되며, overlay 는 분할선 Y (Page-local) 좌표를 기준으로 분배 (D3 — bounds.center.y 기준).
     *
     * # 7-step atomic transaction (Planning §3.2.2, D1 — staged Document commit-or-throw)
     *
     * 1. **Step 1** — 분할선 Y 좌표 산출. `splitOriginPageId` (cursor 가 위치한 페이지 — P 자체
     *    또는 P 의 자식 EphemeralPage) 의 Page-local 좌표계 안에서 cursor 의 Y. 분할선이 P 의
     *    contentArea 좌표계로 의미가지려면 splitOriginPageId 가 EphemeralPage 인 경우 부모
     *    PermanentPage 좌표계로 보정 필요 — 본 구현은 spec §8.4 의 단순 접근 (cursor 의 line top Y
     *    를 분할선으로 사용, splitOriginPageId 가 EphemeralPage 면 그 페이지 자체 좌표계 Y 사용 —
     *    overlay 분배 시 P 의 좌표계와 비교되므로 P 자체에서 cursor query 호출이 안전).
     * 2. **Step 2** — paragraph 분할 (D2 paragraph 경계 정렬 가정):
     *      - `forOriginal` = paragraphs.subList(0, splitParaIndex)
     *      - `forNew` = paragraphs.subList(splitParaIndex, end)
     *    `cursorCharOffset` 이 paragraph 끝/시작 (boundary) 인 경우 paragraph 단위 분배만 수행.
     *    paragraph 중간 분할은 Editor (DOCUNOTE-156) 가 사전 정렬 후 호출 (R2 정합).
     * 3. **Step 3** — 자식 EphemeralPage 분배 (paragraph 경계 위반 시 throw):
     *      - `flowRange.endParaIndex <= splitParaIndex` → originalPermanentPage 잔존 (flowRange 그대로)
     *      - `flowRange.startParaIndex >= splitParaIndex` → newPermanentPage 이동
     *        (flowRange paragraph index 평행 이동: idx -= splitParaIndex, char offset 보존)
     *      - 그 외 → [SplitFailureException] (paragraph 경계 정렬 위반)
     * 4. **Step 4** — overlay 분배 (D3 bounds.center.y 기준):
     *      - `bounds.bottom <= splitLineY` → originalPermanentPage 잔존 (좌표 변경 0)
     *      - `bounds.top >= splitLineY` → newPermanentPage 이동 (translatedY(-splitLineY) — Stage 0 산출)
     *      - 분할선 교차 → bounds.centerY < splitLineY → originalPermanentPage 잔존, 그 외 newPermanentPage 이동
     * 5. **Step 5** — `originalPermanentPage` (전반부) 명시 생성자 (PageId 보존, paragraphs/자식/overlays 갱신).
     * 6. **Step 6** — `newPermanentPage` (후반부) 명시 생성자 (새 PageId 발급, PageSettings deep copy).
     * 7. **Step 7** — Document.pages 갱신 (originalPermanentPage 위치 다음에 newPermanentPage + 잔존
     *    자식 chain 보존, newPermanentPage 측 자식 chain 은 newPermanentPage 직후로 이동).
     * 8. **검증** ([validateSplitInvariants] — DocumentValidator + I-FP5 자체 검증).
     * 9. **cascading reflow** (`applyTextFlowChange(staged, setOf(originalPermanentPage.id, newPermanentPage.id))` —
     *    D5 정합. originalPermanentPage 는 paragraphs 줄어들어 자식 EphemeralPage 자동 소멸 가능,
     *    newPermanentPage 는 자기 흐름이 자기 fit 영역을 초과하면 자식 EphemeralPage 자동 생성).
     *
     * # atomic 보장 (D1 — staged commit-or-throw)
     *
     * - **부분 적용 차단**: Step 1 ~ 7 의 staged Document 빌드는 함수 local 변수 (`stagedDocument`)
     *   에서만 일어나며, 외부 [document] 인스턴스에는 영향 0.
     * - **검증 실패 시 throw**: Step 8 의 검증이 실패하면 [SplitFailureException] throw — 호출자는
     *   staged Document 를 받지 못하고, 외부 [document] 는 그대로 보존됨 (rollback action 불필요).
     * - **Document.beginTransaction 미도입**: D1 결정에 따라 별도의 transaction 추상 미도입 —
     *   staged commit-or-throw 패턴으로 atomic 의도 충족.
     *
     * # PageSettings deep copy (D9)
     *
     * - **originalPermanentPage**: pageSettings 인스턴스 그대로 보존 (변경 0, 참조 share 안전).
     * - **newPermanentPage**: `originalPermanentPage.pageSettings.copy()` (deep copy) — 향후 사용자가
     *   newPermanentPage 의 PageSettings 만 변경할 때 originalPermanentPage 영향 0 보장.
     * - **이동되는 자식 EphemeralPage**: `child.pageSettings.copy()` (deep copy) — newPermanentPage
     *   소속 자식들은 newPermanentPage 의 PageSettings 변경에 종속되어야 함 (I-EP2 정합).
     *
     * # 도메인 명명 정합 (cosmetic 정정 합의)
     *
     * 본 구현은 도메인 명명 강제 — 약식 변수명 (`P` / `P'` / `Pa` / `Pb` / `E`) 사용 0:
     *   - `originalPermanentPage` (분할 후 앞, PageId 보존)
     *   - `newPermanentPage` (분할 후 뒤, 새 PageId)
     *   - `forOriginal` / `forNew` (paragraph / ephemeralPageIds / overlays 분배 결과)
     *   - `splitLineY` / `cursorCharOffset` / `splitParaIndex` / `splitOriginPageId`
     *
     * # Pre-condition / 실패 케이스 (SplitFailureException throw)
     *
     * | 검증 | 실패 message |
     * |------|--------------|
     * | [permanentPageId] 가 Document 안에 없음 | "Page id=... not found in Document" |
     * | [permanentPageId] 가 PermanentPage 가 아님 | "Page id=... is not PermanentPage (actual=...)" |
     * | [splitParaIndex] 가 trivial 범위 (0 또는 paragraphs.size) | "splitParaIndex=... out of valid range [1, ...]" |
     * | [splitOriginPageId] 가 Document 안에 없음 | "splitOriginPageId=... not found" |
     * | [splitOriginPageId] 가 originalPermanentPage 또는 자기 자식 EphemeralPage 가 아님 | "splitOriginPageId=... not eligible (must be permanentPageId itself or its child EphemeralPage)" |
     * | Step 1 cursor query 실패 (paragraphId 미발견 또는 displayPage 불일치) | "queryCursorPageLocalPosition returned null ..." |
     * | Step 3 paragraph 경계 위반 자식 EphemeralPage 발견 | "child EphemeralPage id=... straddles split boundary ..." |
     * | Step 8 staged validation 실패 (DocumentValidator 또는 I-FP5) | "Split failed at staged validation: ..." |
     *
     * # 호출자 책임 분리 (R7 정합)
     *
     * cursor 이동 (분할 후 cursor 가 newPermanentPage 의 첫 paragraph 시작점으로 이동) 은 Editor
     * (DOCUNOTE-156) 영역. LayoutEngine.split 자체는 cursor 위치 변경하지 않음 — 단순히 두 PermanentPage
     * 로 분리된 staged Document 만 반환.
     *
     * @param document 입력 Document (불변, 외부 인스턴스 영향 0)
     * @param permanentPageId 분할 대상 PermanentPage 의 PageId
     * @param splitParaIndex 분할 위치 paragraph 인덱스 (P.flow.paragraphs 안 0-based, valid 범위 [1, paragraphs.size - 1])
     * @param splitOriginPageId cursor 가 위치한 페이지 (P 자체 또는 P 의 자식 EphemeralPage)
     * @param cursorCharOffset cursor 의 paragraph 안 char offset (분할선 Y 산출용)
     * @return atomic 성공 후 cascading reflow 까지 적용된 새 Document (immutable copy-on-write)
     * @throws SplitFailureException Pre-condition 위반 / staged build 실패 / staged validation 실패 시
     */
    @Throws(SplitFailureException::class)
    override fun split(
        document: Document,
        permanentPageId: PageId,
        splitParaIndex: Int,
        splitOriginPageId: PageId,
        cursorCharOffset: Int
    ): Document {
        // === Pre-condition 검증 (D2 — SplitFailureException throw) ===
        val originalPermanentPageRaw = document.pages.firstOrNull { it.id == permanentPageId }
            ?: throw SplitFailureException(
                "Split failed at pre-condition: Page id=${permanentPageId.raw} not found in Document"
            )
        if (originalPermanentPageRaw !is PermanentPage) {
            throw SplitFailureException(
                "Split failed at pre-condition: Page id=${permanentPageId.raw} is not PermanentPage " +
                    "(actual type=${originalPermanentPageRaw::class.simpleName})"
            )
        }
        val originalPermanentPage: PermanentPage = originalPermanentPageRaw
        val totalParagraphs = originalPermanentPage.flow.paragraphs.size
        if (splitParaIndex !in 1 until totalParagraphs) {
            // splitParaIndex == 0 또는 splitParaIndex == totalParagraphs → trivial split (분할 무의미).
            // Editor (DOCUNOTE-156) 가 trivial 케이스 사전 reject — LayoutEngine 은 재차 검증.
            throw SplitFailureException(
                "Split failed at pre-condition: splitParaIndex=$splitParaIndex out of valid range " +
                    "[1, ${totalParagraphs - 1}] (totalParagraphs=$totalParagraphs). " +
                    "Trivial splits (head or tail of PermanentPage) must be rejected by Editor."
            )
        }

        // splitOriginPageId 자격 검증 — originalPermanentPage 자체 또는 그 자식 EphemeralPage
        val splitOriginPage = document.pages.firstOrNull { it.id == splitOriginPageId }
            ?: throw SplitFailureException(
                "Split failed at pre-condition: splitOriginPageId=${splitOriginPageId.raw} " +
                    "not found in Document"
            )
        val isSplitOriginEligible = when {
            splitOriginPageId == originalPermanentPage.id -> true
            splitOriginPage is EphemeralPage &&
                splitOriginPageId in originalPermanentPage.ephemeralPageIds -> true
            else -> false
        }
        if (!isSplitOriginEligible) {
            throw SplitFailureException(
                "Split failed at pre-condition: splitOriginPageId=${splitOriginPageId.raw} " +
                    "is not eligible (must be permanentPageId=${permanentPageId.raw} itself or " +
                    "its child EphemeralPage)"
            )
        }

        // === Step 1 ~ 7: staged Document 빌드 (D1 — try-catch 자동 폐기) ===
        // newPermanentPage / updatedOriginalPermanentPage 는 검증 + cascading reflow 단계에서도 참조.
        val newPermanentPagePersistent: PermanentPage
        val updatedOriginalPermanentPagePersistent: PermanentPage
        val stagedDocument: Document = try {
            // Step 1: 분할선 Y 좌표 산출 (UDQ-3 — paragraphIdAtSplitCursor)
            val splitCursorParagraph = paragraphIdAtSplitCursor(
                document = document,
                originalPermanentPage = originalPermanentPage,
                splitOriginPageId = splitOriginPageId,
                splitOriginPage = splitOriginPage,
                splitParaIndex = splitParaIndex,
                cursorCharOffset = cursorCharOffset
            ) ?: throw SplitFailureException(
                "Split failed at Step 1: paragraphIdAtSplitCursor returned null " +
                    "(splitOriginPageId=${splitOriginPageId.raw}, splitParaIndex=$splitParaIndex, " +
                    "cursorCharOffset=$cursorCharOffset)"
            )
            val (splitCursorParagraphId, _) = splitCursorParagraph
            // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): splitLineY 가 Long 으로 격상되어
            // PointEMU.y(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
            val splitLineY: Long = queryCursorPageLocalPosition(
                document = document,
                pageId = splitOriginPageId,
                paragraphId = splitCursorParagraphId,
                charOffset = cursorCharOffset
            )?.y ?: throw SplitFailureException(
                "Split failed at Step 1: queryCursorPageLocalPosition returned null " +
                    "(splitOriginPageId=${splitOriginPageId.raw}, " +
                    "paragraphId=${splitCursorParagraphId.raw}, " +
                    "cursorCharOffset=$cursorCharOffset)"
            )

            // Step 2: paragraph 분할 (D2 — paragraph 경계 정렬 가정)
            val paragraphsForOriginal: List<Paragraph> = originalPermanentPage.flow.paragraphs
                .subList(0, splitParaIndex)
                .toList()
            val paragraphsForNew: List<Paragraph> = originalPermanentPage.flow.paragraphs
                .subList(splitParaIndex, totalParagraphs)
                .toList()

            // Step 3: 자식 EphemeralPage 분배 (paragraph 경계 위반 시 throw)
            val (childIdsForOriginal, childIdsForNew, translatedChildrenForNew) =
                distributeChildrenForSplit(
                    document = document,
                    originalChildIds = originalPermanentPage.ephemeralPageIds,
                    splitParaIndex = splitParaIndex
                )

            // Step 4: overlay 분배 (D3 — bounds.center.y 기준 + Stage 0 translatedY 활용)
            val (overlaysForOriginal, overlaysForNew) = distributeOverlaysForSplit(
                overlays = originalPermanentPage.overlays,
                splitLineY = splitLineY
            )

            // Step 5: updatedOriginalPermanentPage (전반부) — 명시 생성자 (PageId 보존)
            val updatedOriginalPermanentPage = PermanentPage(
                id = originalPermanentPage.id,                            // PageId 보존
                pageSettings = originalPermanentPage.pageSettings,        // 변경 0 — 인스턴스 보존
                overlays = overlaysForOriginal,
                flow = TextFlow(paragraphsForOriginal),
                ephemeralPageIds = childIdsForOriginal
            )

            // Step 6: newPermanentPage (후반부) — 명시 생성자 (새 PageId, D9 deep copy)
            val newPermanentPage = PermanentPage(
                id = PageId.generate(),                                    // I-D6 신규 PageId
                pageSettings = originalPermanentPage.pageSettings.copy(),  // D9 — deep copy
                overlays = overlaysForNew,
                flow = TextFlow(paragraphsForNew),
                ephemeralPageIds = childIdsForNew
            )

            updatedOriginalPermanentPagePersistent = updatedOriginalPermanentPage
            newPermanentPagePersistent = newPermanentPage

            // Step 7: Document.pages 갱신 — buildList 패턴 (promote 패턴 line 1714~1726 정합)
            //   - originalPermanentPage 위치 → updatedOriginalPermanentPage 로 교체
            //     (그 직후의 originalPermanentPage 자식 chain 중 forOriginal 쪽은 다음 iteration 들이 그대로 추가)
            //   - newPermanentPage 측 자식들 (translatedChildrenForNew) 은 원래 위치에서 skip
            //   - originalPermanentPage 자식 chain 끝난 후 newPermanentPage + 그 자식 chain 일괄 삽입
            //
            // 본 알고리즘은 Document.pages 안에서 자식 EphemeralPage 가 부모 PermanentPage 직후에
            // [PermanentPage.ephemeralPageIds] 순서로 연속 배치된다는 I-D4 invariant 를 유지함.
            val childIdSetForNew: Set<PageId> = childIdsForNew.toSet()
            val originalChildIdSet: Set<PageId> = originalPermanentPage.ephemeralPageIds.toSet()
            val stagedPages: List<Page> = buildList(document.pages.size + 1) {
                var insertedNewPermanentChain = false
                for (page in document.pages) {
                    when {
                        page.id == originalPermanentPage.id -> {
                            add(updatedOriginalPermanentPage)
                        }
                        page.id in childIdSetForNew -> {
                            // newPermanentPage 측 자식 — 원래 위치에서 skip (newPermanentPage 직후 일괄 삽입)
                            // 다만 originalPermanentPage 의 자식 chain 의 마지막 child 가 newPermanentPage
                            // 측 child 인지 확인하여 chain 종료 시점에 newPermanentPage + 자식 일괄 삽입.
                            Unit
                        }
                        else -> add(page)
                    }
                    // newPermanentPage + 자식 chain 일괄 삽입 시점 — originalPermanentPage 의 마지막 자식
                    // EphemeralPage (forOriginal 쪽) 직후. 단, originalPermanentPage 자식이 모두 forNew 쪽이면
                    // updatedOriginalPermanentPage 직후로 이동. 두 케이스를 통합하여, originalChildIdSet 의 마지막
                    // child 를 처리한 후 newPermanentPage 를 삽입하는 패턴을 사용한다.
                    if (!insertedNewPermanentChain && shouldInsertNewPermanentAfter(
                            currentPage = page,
                            originalPermanentPage = originalPermanentPage,
                            originalChildIdSet = originalChildIdSet,
                            childIdsForOriginalSet = childIdsForOriginal.toSet(),
                            childIdSetForNew = childIdSetForNew
                        )
                    ) {
                        add(newPermanentPage)
                        for (translatedChild in translatedChildrenForNew) {
                            add(translatedChild)
                        }
                        insertedNewPermanentChain = true
                    }
                }
                // 안전망: originalPermanentPage 가 자식 0 개거나 childIdsForOriginal 도 비어 있는데
                // shouldInsertNewPermanentAfter 가 false 만 반환한 경우 (논리적으로 도달 불가지만 방어).
                if (!insertedNewPermanentChain) {
                    add(newPermanentPage)
                    for (translatedChild in translatedChildrenForNew) {
                        add(translatedChild)
                    }
                }
            }

            Document(
                id = document.id,
                pages = stagedPages,
                metadata = document.metadata
            )
        } catch (e: SplitFailureException) {
            throw e
        } catch (e: DomainInvariantViolation) {
            // staged build 중 entity init 단계의 invariant 위반 (예: PermanentPage / TextFlow / EphemeralPage
            // init 의 자체 invariant) — atomic transaction 의 부분 적용은 staged local 만이므로 외부
            // document 영향 0. cause exception 첨부.
            throw SplitFailureException(
                "Split failed at staged build (entity invariant violation): ${e.message}",
                cause = e
            )
        } catch (e: Exception) {
            // 기타 예외 (IllegalStateException 등 — distributeChildrenForSplit 의 internal invariant 검증 포함)
            throw SplitFailureException(
                "Split failed at staged build: ${e.message}",
                cause = e
            )
        }

        // === Step 8: staged Document 검증 (DocumentValidator + Split-specific I-FP5) ===
        try {
            validateSplitInvariants(
                stagedDocument = stagedDocument,
                originalPermanentPageId = updatedOriginalPermanentPagePersistent.id,
                newPermanentPageId = newPermanentPagePersistent.id
            )
        } catch (e: DomainInvariantViolation) {
            throw SplitFailureException(
                "Split failed at staged validation: ${e.message}",
                cause = e
            )
        }

        // === Step 9: cascading reflow (D5 — original + new 양쪽) ===
        // - originalPermanentPage: paragraphs 줄어들어 자식 EphemeralPage 가 빈 char range 로
        //   수렴할 가능성 (Auto-Disposal §5).
        // - newPermanentPage: 새 PermanentPage 로서 자기 contentArea + paragraphs 검증, 필요 시
        //   자식 EphemeralPage 자동 생성 (Auto-Creation §4).
        // I-FP5 (PermanentPage 흐름 격리) 에 의해 다른 PermanentPage 영향 0.
        return applyTextFlowChange(
            document = stagedDocument,
            changedPermanentPageIds = setOf(
                updatedOriginalPermanentPagePersistent.id,
                newPermanentPagePersistent.id
            )
        )
    }

    /**
     * Planning §3.2.5 + UDQ-3 — 분할선 Y 산출에 사용할 cursor 위치 paragraph 식별.
     *
     * # 책임 (UDQ-3)
     *
     * cursor 가 표시되는 페이지 ([splitOriginPageId]) 에 대해, 분할선 Y 산출에 사용할 paragraph
     * 의 [ParagraphId] + 부모 PermanentPage 안 0-based paragraph index 를 식별한다.
     *
     * # 두 케이스
     *
     * **Case A — splitOriginPageId == originalPermanentPage.id** (cursor 가 P 자체에 위치):
     *   - cursor 가 P 의 fit 영역 안에서 분할 위치 (`splitParaIndex - 1` paragraph 의 끝 또는
     *     `splitParaIndex` paragraph 의 시작) 에 있음.
     *   - 분할선 Y 산출 기준 paragraph = `originalPermanentPage.flow.paragraphs[splitParaIndex - 1]`
     *     (cursor 가 분할선 직전 paragraph 의 마지막 line 끝에 위치 — D2 paragraph 경계 정렬 정합).
     *
     * **Case B — splitOriginPageId 가 자식 EphemeralPage** (cursor 가 자식 viewport 안):
     *   - 자식 EphemeralPage 의 `flowRange` 가 가리키는 paragraph 슬라이스 안에서 cursor 가
     *     `splitParaIndex - 1` paragraph 의 끝에 위치 (D2 정합).
     *   - 분할선 Y 산출 기준 paragraph = `originalPermanentPage.flow.paragraphs[splitParaIndex - 1]`
     *     (자식 EphemeralPage 가 표시하는 paragraph 슬라이스 안에 포함된 paragraph).
     *
     * # 결과 의미
     *
     * - **first**: paragraph 의 [ParagraphId] — [queryCursorPageLocalPosition] 호출에 사용.
     * - **second**: 부모 PermanentPage 의 `flow.paragraphs` 안 0-based index — paragraph 위치
     *   disambiguate 용 (호출자 영역에서는 본 시점 사용 처 없음, 향후 확장 여지).
     *
     * # 본 helper 의 단순 모델 (Planning §3.2.5)
     *
     * 본 1차 안은 spec §8.4 의 단순 접근 — `splitParaIndex - 1` paragraph 의 cursor charOffset
     * 위치를 분할선 Y 로 사용. paragraph 가 한 페이지 초과 케이스의 정밀 disambiguate 는 향후
     * Editor 영역 (DOCUNOTE-156) 에서 splitParaIndex 결정 시 사전 처리됨 (R2 paragraph 경계
     * 정렬 가정). LayoutEngine 본 helper 는 paragraph 경계 정렬 후의 단순 inverse 만 수행.
     *
     * # 인자
     *
     * @param document 입력 Document
     * @param originalPermanentPage 분할 대상 PermanentPage
     * @param splitOriginPageId cursor 가 위치한 페이지의 PageId
     * @param splitOriginPage [splitOriginPageId] 의 [Page] (Pre-condition 단계에서 이미 lookup 완료)
     * @param splitParaIndex 분할 위치 paragraph 인덱스
     * @param cursorCharOffset cursor 의 paragraph 안 char offset
     * @return Pair(paragraphId, paraIndexInPermanentPage), splitOriginPage 가 자격 외이거나
     *         paraIndex 가 valid 범위 밖이면 null
     */
    private fun paragraphIdAtSplitCursor(
        document: Document,
        originalPermanentPage: PermanentPage,
        splitOriginPageId: PageId,
        splitOriginPage: Page,
        splitParaIndex: Int,
        cursorCharOffset: Int
    ): Pair<ParagraphId, Int>? {
        // splitParaIndex 가 valid 범위 [1, paragraphs.size - 1] 임은 호출자 (Pre-condition) 가 검증.
        // 본 helper 는 cursor 가 위치한 paragraph = splitParaIndex - 1 (분할선 직전 paragraph 끝)
        // 단순 가정 — Editor 가 splitParaIndex 결정 시 paragraph 경계 정렬을 사전 처리 (R2).
        val paraIndexInPermanentPage = (splitParaIndex - 1).coerceIn(
            0, originalPermanentPage.flow.paragraphs.lastIndex
        )

        return when (splitOriginPage) {
            is PermanentPage -> {
                // splitOriginPageId == originalPermanentPage.id 가정 — Pre-condition 에서 자격 검증됨.
                if (splitOriginPageId != originalPermanentPage.id) return null
                val paragraph = originalPermanentPage.flow.paragraphs.getOrNull(paraIndexInPermanentPage)
                    ?: return null
                paragraph.id to paraIndexInPermanentPage
            }
            is EphemeralPage -> {
                // splitOriginPage 가 originalPermanentPage 의 자식 EphemeralPage 가정 — Pre-condition 에서 자격 검증됨.
                if (splitOriginPageId !in originalPermanentPage.ephemeralPageIds) return null
                // EphemeralPage 가 표시하는 paragraph 슬라이스 안에서 cursor 위치 paragraph 식별.
                // 단순 모델: paraIndex = splitParaIndex - 1 이 자식의 flowRange 안인지 검증
                // (R2 정합 — Editor 가 splitParaIndex 결정 시 자식 viewport 안 paragraph 만 가능).
                val flowRange = splitOriginPage.flowRange
                val effectiveParaIndex = paraIndexInPermanentPage.coerceIn(
                    flowRange.startParaIndex,
                    minOf(flowRange.endParaIndex, originalPermanentPage.flow.paragraphs.lastIndex)
                )
                val paragraph = originalPermanentPage.flow.paragraphs.getOrNull(effectiveParaIndex)
                    ?: return null
                // cursorCharOffset 의 사용처 — 본 helper 는 paragraph 식별만 담당 (splitLineY 산출은
                // 호출자가 queryCursorPageLocalPosition 으로 수행). cursorCharOffset 은 inline 검증만.
                if (cursorCharOffset < 0) return null
                paragraph.id to effectiveParaIndex
            }
        }
    }

    /**
     * Planning §3.2.3 — Step 3 의 자식 EphemeralPage 분배 helper.
     *
     * # 책임
     *
     * `originalChildIds` (originalPermanentPage 의 자식 EphemeralPage Ids) 를 paragraph 경계
     * (D2 / spec §8.2) 를 기준으로 두 PermanentPage 측에 분배:
     *   - `flowRange.endParaIndex <= splitParaIndex` → originalPermanentPage 잔존 (flowRange 그대로)
     *   - `flowRange.startParaIndex >= splitParaIndex` → newPermanentPage 이동 (flowRange paragraph
     *     index 평행 이동: `idx -= splitParaIndex`, char offset 보존)
     *   - 그 외 → [SplitFailureException] (paragraph 경계 정렬 위반, R2 — Editor 의 사전 정렬 가정 위반)
     *
     * # 분배 결과 메타정보
     *
     * - **first** (`childIdsForOriginal`): originalPermanentPage.ephemeralPageIds 후보.
     * - **second** (`childIdsForNew`): newPermanentPage.ephemeralPageIds 후보.
     * - **third** (`translatedChildrenForNew`): newPermanentPage 측 자식들의 평행 이동된
     *   [EphemeralPage] 인스턴스 list (Document.pages 갱신 시 사용).
     *
     * # PageSettings deep copy (D9)
     *
     * 이동되는 자식 EphemeralPage 의 pageSettings 는 deep copy. newPermanentPage 의 PageSettings
     * 변경 시 자식들이 일관되게 따라가야 하므로 (I-EP2 정합), 자식들도 인스턴스 격리.
     *
     * # I-EP1 보존
     *
     * EphemeralPage.overlays 는 항상 빈 list (I-EP1) — 본 helper 는 overlays 그대로 share
     * (빈 list 은 다중 reference 안전).
     *
     * # throw 케이스
     *
     * - **SplitFailureException** (paragraph 경계 위반): `startParaIndex < splitParaIndex < endParaIndex`
     *   인 자식이 발견된 경우. Editor (DOCUNOTE-156) 가 사전 정렬 미수행 시 발생 — R2 정합.
     * - **IllegalStateException** (internal): childId 가 Document 안에서 EphemeralPage 가 아닌 경우
     *   (parent.ephemeralPageIds invariant 위반 — DocumentValidator 가 사전 검증해야 함).
     *
     * @param document 입력 Document (자식 EphemeralPage 검색용)
     * @param originalChildIds originalPermanentPage 의 자식 EphemeralPage Ids
     * @param splitParaIndex 분할 위치 paragraph 인덱스
     * @return Triple(childIdsForOriginal, childIdsForNew, translatedChildrenForNew)
     * @throws SplitFailureException paragraph 경계 위반 자식 발견 시
     */
    private fun distributeChildrenForSplit(
        document: Document,
        originalChildIds: List<PageId>,
        splitParaIndex: Int
    ): Triple<List<PageId>, List<PageId>, List<EphemeralPage>> {
        val childIdsForOriginal = mutableListOf<PageId>()
        val childIdsForNew = mutableListOf<PageId>()
        val translatedChildrenForNew = mutableListOf<EphemeralPage>()

        for (childId in originalChildIds) {
            val childPage = document.pages.firstOrNull { it.id == childId }
                ?: throw IllegalStateException(
                    "Internal: child PageId=${childId.raw} listed in parent.ephemeralPageIds " +
                        "but not found in Document.pages"
                )
            val childEphemeral = childPage as? EphemeralPage
                ?: throw IllegalStateException(
                    "Internal: child Page id=${childId.raw} listed in parent.ephemeralPageIds " +
                        "but actual type=${childPage::class.simpleName} (expected EphemeralPage)"
                )

            val flowRange = childEphemeral.flowRange
            when {
                flowRange.endParaIndex <= splitParaIndex -> {
                    // 모두 originalPermanentPage 측 paragraphs 안 → originalPermanentPage 잔존
                    childIdsForOriginal.add(childId)
                }
                flowRange.startParaIndex >= splitParaIndex -> {
                    // 모두 newPermanentPage 측 paragraphs 안 → newPermanentPage 이동
                    // flowRange paragraph index 평행 이동 (char offset 보존).
                    childIdsForNew.add(childId)
                    translatedChildrenForNew.add(
                        EphemeralPage(
                            id = childEphemeral.id,
                            pageSettings = childEphemeral.pageSettings.copy(),       // D9 — deep copy
                            overlays = childEphemeral.overlays,                       // I-EP1 보존 (빈 list)
                            flowRange = FlowRange(
                                startParaIndex = flowRange.startParaIndex - splitParaIndex,
                                startCharInPara = flowRange.startCharInPara,
                                endParaIndex = flowRange.endParaIndex - splitParaIndex,
                                endCharInPara = flowRange.endCharInPara
                            )
                        )
                    )
                }
                else -> {
                    // startParaIndex < splitParaIndex < endParaIndex → paragraph 경계 정렬 위반 (D2)
                    throw SplitFailureException(
                        "Split failed at Step 3 (paragraph boundary alignment violation): " +
                            "child EphemeralPage id=${childId.raw} flowRange=" +
                            "[startPara=${flowRange.startParaIndex}, endPara=${flowRange.endParaIndex}] " +
                            "straddles splitParaIndex=$splitParaIndex. " +
                            "Editor (DOCUNOTE-156) must align paragraph boundary before LayoutEngine.split."
                    )
                }
            }
        }

        return Triple(
            childIdsForOriginal.toList(),
            childIdsForNew.toList(),
            translatedChildrenForNew.toList()
        )
    }

    /**
     * Planning §3.2.4 + spec §8.5 — Step 4 의 overlay 분배 helper.
     *
     * # 책임 (D3 — bounds.center.y 기준)
     *
     * `overlays` (originalPermanentPage 의 overlays) 를 분할선 Y ([splitLineY], Page-local EMU) 기준으로
     * 두 PermanentPage 측에 분배. 분할선 교차 케이스는 [com.starpiece.docunote.domain.layout.model.RectEMU.centerY]
     * 비교 (spec §8.5 의 기본 정책).
     *
     * # 분배 정책 (spec §8.5 표)
     *
     * | 위치 관계 | 분배 |
     * |----------|------|
     * | `bounds.bottom <= splitLineY` | originalPermanentPage 잔존 (좌표 변경 0) |
     * | `bounds.top >= splitLineY` | newPermanentPage 이동 (Y 좌표 평행 이동: `bounds.y -= splitLineY`) |
     * | 분할선 교차 + `bounds.centerY < splitLineY` | originalPermanentPage 잔존 (기본 정책) |
     * | 분할선 교차 + `bounds.centerY >= splitLineY` | newPermanentPage 이동 (Y 좌표 평행 이동) |
     *
     * # Stage 0 산출 PageElement.translatedY 활용 (D6)
     *
     * newPermanentPage 측 overlay 는 [com.starpiece.docunote.domain.document.model.PageElement.translatedY]
     * (`-splitLineY.toLong()`) 호출 — Stage 0 산출의 sealed 자식 3 종 (Stroke / Shape / Image) 이
     * 각자 좌표 표현을 일관 평행 이동. 본 helper 는 인터페이스 호출만 수행 (DIP 정합).
     *
     * # 향후 보강 영역 (R4)
     *
     * 분할선 교차 케이스의 정밀 옵션 (예: 큰 도형 / 손글씨 stroke 의 사용자 선택) 은 향후 보강
     * 영역. 본 helper 는 spec §8.5 의 기본 정책 (centerY) 만 구현.
     *
     * @param overlays 분배 대상 overlay list (originalPermanentPage.overlays)
     * @param splitLineY 분할선 Y 좌표 (Page-local EMU, splitOriginPageId 좌표계)
     * @return Pair(overlaysForOriginal, overlaysForNew)
     */
    private fun distributeOverlaysForSplit(
        overlays: List<PageElement>,
        splitLineY: Long
    ): Pair<List<PageElement>, List<PageElement>> {
        val overlaysForOriginal = mutableListOf<PageElement>()
        val overlaysForNew = mutableListOf<PageElement>()

        for (overlay in overlays) {
            val isOriginalSide: Boolean = when {
                overlay.bounds.bottom <= splitLineY -> true
                overlay.bounds.top >= splitLineY -> false
                else -> overlay.bounds.centerY < splitLineY    // D3 — 분할선 교차 시 centerY 기준
            }

            if (isOriginalSide) {
                overlaysForOriginal.add(overlay)
            } else {
                // newPermanentPage 측 — Y 좌표 평행 이동 (Stage 0 산출 D6 활용)
                overlaysForNew.add(overlay.translatedY(-splitLineY))
            }
        }

        return Pair(overlaysForOriginal.toList(), overlaysForNew.toList())
    }

    /**
     * Step 7 buildList 의 newPermanentPage 일괄 삽입 시점 결정 helper.
     *
     * # 책임
     *
     * Document.pages 의 순회 안에서, newPermanentPage + 그 자식 chain 을 어느 page 직후에 삽입할지
     * 결정. 두 케이스:
     *
     * **Case 1 — originalPermanentPage 가 자식 EphemeralPage 를 보유 + forOriginal 쪽 자식이 1 개 이상**:
     *   - originalPermanentPage 의 마지막 forOriginal 측 자식 (Document.pages 안 등장 순서 기준)
     *     처리 직후 newPermanentPage 일괄 삽입.
     *   - 본 helper 는 currentPage 가 originalPermanentPage 의 자식 chain 의 마지막 forOriginal
     *     자식인지 검사.
     *
     * **Case 2 — originalPermanentPage 의 자식이 모두 forNew 쪽이거나 자식 0 개**:
     *   - currentPage == originalPermanentPage 직후 newPermanentPage 일괄 삽입.
     *
     * # 알고리즘
     *
     * 1. currentPage.id == originalPermanentPage.id → forOriginal 자식이 0 개일 때만 true 반환
     *    (자식이 있으면 다음 자식 처리 후 본 helper 가 true 반환).
     * 2. currentPage.id 가 originalPermanentPage 의 forOriginal 자식 → originalPermanentPage 의
     *    자식 chain 안에서 본 currentPage 가 마지막 forOriginal 자식인지 검사 (다음 자식이 없거나
     *    forNew 자식이면 true).
     * 3. 그 외 → false.
     *
     * @param currentPage Document.pages 순회 중인 현재 page
     * @param originalPermanentPage 분할 대상 PermanentPage
     * @param originalChildIdSet originalPermanentPage 의 모든 자식 EphemeralPage Ids set
     * @param childIdsForOriginalSet forOriginal 쪽 자식 PageIds set
     * @param childIdSetForNew forNew 쪽 자식 PageIds set
     * @return true 이면 본 page 직후 newPermanentPage + 자식 chain 일괄 삽입
     */
    private fun shouldInsertNewPermanentAfter(
        currentPage: Page,
        originalPermanentPage: PermanentPage,
        originalChildIdSet: Set<PageId>,
        childIdsForOriginalSet: Set<PageId>,
        childIdSetForNew: Set<PageId>
    ): Boolean {
        // Case 2 — currentPage == originalPermanentPage + forOriginal 자식 0 개
        if (currentPage.id == originalPermanentPage.id) {
            return childIdsForOriginalSet.isEmpty()
        }

        // Case 1 — currentPage 가 originalPermanentPage 의 forOriginal 측 자식인지 검사
        if (currentPage.id !in childIdsForOriginalSet) return false

        // currentPage 가 originalPermanentPage 의 자식 chain 안 마지막 forOriginal 자식인지 검사
        // (originalPermanentPage.ephemeralPageIds 안 currentPage 다음 위치의 자식이 모두 forNew 측인지).
        val currentIndex = originalPermanentPage.ephemeralPageIds.indexOf(currentPage.id)
        if (currentIndex < 0) return false
        val remainingChildIds = originalPermanentPage.ephemeralPageIds
            .subList(currentIndex + 1, originalPermanentPage.ephemeralPageIds.size)
        // 다음 자식이 없거나 모두 forNew 측이면 본 currentPage 가 마지막 forOriginal 자식
        return remainingChildIds.all { it in childIdSetForNew && it !in childIdsForOriginalSet } ||
            remainingChildIds.all { it !in originalChildIdSet }
    }

    /**
     * Planning §3.2.6 + spec §8.7 — Split atomic transaction 의 staged Document 검증.
     *
     * # 책임
     *
     * Split 7-step 의 Step 8 영역 — staged Document 의 invariant 검증. spec §8.7 의 검증 표
     * 7 항목 중:
     * - **6 항목** (I-D2 / I-D3 / I-D4 / I-D6 / I-PP4 / I-EP3 / I-EP4) → [DocumentValidator.validate]
     *   단일 위임. DocumentValidator 가 모든 관계 invariant 검증.
     * - **1 항목** (I-FP5 PermanentPage 흐름 격리) → 본 helper 자체 검증. originalPermanentPage 와
     *   newPermanentPage 의 `flow.paragraphs` 가 ParagraphId 수준에서 disjoint 함을 검증.
     *
     * # 검증 항목
     *
     * 1. **DocumentValidator.validate(stagedDocument)** — 모든 관계 invariant 통합 검증.
     * 2. **originalPermanent + newPermanent 존재 검증** — 두 PageId 모두 staged Document 안에
     *    PermanentPage 로 존재.
     * 3. **I-FP5 (흐름 격리)** — originalPermanent.flow.paragraphs 와 newPermanent.flow.paragraphs
     *    의 ParagraphId 가 disjoint (intersect = empty). paragraph 인스턴스 / id 가 두 PermanentPage
     *    에 동시에 등장하면 위반.
     * 4. **I-D6 보강** — newPermanentPage 의 신규 PageId 가 staged Document 안 다른 PageId 와
     *    충돌 없음 (DocumentValidator 가 검증하지만 Split-specific 명시).
     *
     * # throw
     *
     * 검증 실패 시 [DomainInvariantViolation] throw. 호출자 ([split]) 가
     * [SplitFailureException] 으로 변환.
     *
     * # DI8 정합
     *
     * DocumentValidator 호출은 staged Document commit 시점만 수행 (cascading reflow 중간 호출
     * 없음). 본 helper 는 [split] 의 Step 8 에서 단 한 번 호출됨.
     *
     * @param stagedDocument 검증 대상 staged Document (Step 7 빌드 결과)
     * @param originalPermanentPageId 분할 후 originalPermanentPage 의 PageId
     * @param newPermanentPageId 분할 후 newPermanentPage 의 PageId
     * @throws DomainInvariantViolation invariant 위반 시 (DocumentValidator 또는 자체 검증)
     */
    private fun validateSplitInvariants(
        stagedDocument: Document,
        originalPermanentPageId: PageId,
        newPermanentPageId: PageId
    ) {
        // 1. DocumentValidator 통합 검증 (DI8 정합 — atomic transaction commit 시점 OK)
        DocumentValidator.validate(stagedDocument)

        // 2. originalPermanent / newPermanent 존재 검증
        val originalPermanentPage = stagedDocument.pages.firstOrNull { it.id == originalPermanentPageId }
            ?: throw DomainInvariantViolation(
                message = "Split invariant violation: originalPermanentPage id=" +
                    "${originalPermanentPageId.raw} not found in staged Document.pages",
                invariantId = "I-FP5"
            )
        if (originalPermanentPage !is PermanentPage) {
            throw DomainInvariantViolation(
                message = "Split invariant violation: originalPermanentPage id=" +
                    "${originalPermanentPageId.raw} is not PermanentPage in staged Document " +
                    "(actual type=${originalPermanentPage::class.simpleName})",
                invariantId = "I-FP5"
            )
        }
        val newPermanentPage = stagedDocument.pages.firstOrNull { it.id == newPermanentPageId }
            ?: throw DomainInvariantViolation(
                message = "Split invariant violation: newPermanentPage id=" +
                    "${newPermanentPageId.raw} not found in staged Document.pages",
                invariantId = "I-FP5"
            )
        if (newPermanentPage !is PermanentPage) {
            throw DomainInvariantViolation(
                message = "Split invariant violation: newPermanentPage id=" +
                    "${newPermanentPageId.raw} is not PermanentPage in staged Document " +
                    "(actual type=${newPermanentPage::class.simpleName})",
                invariantId = "I-FP5"
            )
        }

        // 3. I-FP5 (PermanentPage 흐름 격리) — 두 PermanentPage 의 paragraph ids disjoint
        val originalParaIds = originalPermanentPage.flow.paragraphs.map { it.id }.toSet()
        val newParaIds = newPermanentPage.flow.paragraphs.map { it.id }.toSet()
        val intersect = originalParaIds intersect newParaIds
        if (intersect.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "I-FP5 violation: originalPermanentPage and newPermanentPage share " +
                    "paragraph ids ${intersect.map { it.raw }} (PermanentPage flow isolation violated)",
                invariantId = "I-FP5"
            )
        }

        // 4. I-D6 보강 — newPermanentPage 의 PageId 가 originalPermanentPage 와 다름 (자명 만족,
        //    명시 검증으로 atomic 의도 명확화). DocumentValidator 가 다른 모든 page 와의 충돌도 검증.
        if (newPermanentPageId == originalPermanentPageId) {
            throw DomainInvariantViolation(
                message = "I-D6 violation: newPermanentPage id=${newPermanentPageId.raw} " +
                    "must differ from originalPermanentPage id (Split must allocate new PageId)",
                invariantId = "I-D6"
            )
        }
    }

    // ===== DOCUNOTE-154 Stage 2 — Merge atomic 6-step (책임 G — spec §9) =====

    /**
     * spec v0.3 §9.3 + Planning §3.3 — 인접한 두 PermanentPage 를 한 PermanentPage 로 합치는
     * **6-step atomic transaction**.
     *
     * # 책임 (책임 G)
     *
     * 사용자 명시 액션 (페이지 사이 "합치기" 버튼) 으로 호출되는 페이지 합치기. 두 인접
     * PermanentPage 를 결합한다:
     *   - **anchorPermanentPage** (= 결합 후 잔존, PageId / pageSettings 보존):
     *     paragraphs / overlays / ephemeralPageIds 가 anchor + merged 결합으로 갱신.
     *   - **mergedPermanentPage** (= 결합 후 제거): paragraphs / overlays / ephemeralPageIds
     *     가 anchor 측으로 흡수되며, [Document.pages] 에서 제거.
     *
     * 자식 EphemeralPage chain 은 anchor 의 자식 chain 끝에 merged 의 자식 chain 이 순서
     * 보존하여 append. overlays 는 merged 의 overlays 가 anchor 좌표계로 평행 이동되어 결합
     * (Stage 0 산출 [com.starpiece.docunote.domain.document.model.PageElement.translatedY] — D6).
     *
     * # 6-step atomic transaction (Planning §3.3.2, D1 — staged Document commit-or-throw)
     *
     * 1. **Step 1** — `deltaY` (cumulative content height, Long) 산출. anchor 의 paragraphs 가
     *    차지하는 전체 vertical extent (anchor 자체 + 자식 chain). [computeCumulativeContentHeight]
     *    가 Tier 3 캐시 ([PageBoundaryCache]) 의 `paragraphTopOffsets` / `lastFitParaIndex` /
     *    `lastFitCharInPara` 활용 — UDQ-1 정합 (spec §9.4 자식 contentArea 누적).
     * 2. **Step 2** — paragraph 결합:
     *      - `mergedParagraphs = anchorPermanentPage.flow.paragraphs + mergedPermanentPage.flow.paragraphs`
     * 3. **Step 3** — ephemeralPageIds 결합 (merged 의 자식들이 anchor 자식 chain 끝에 append):
     *      - `mergedEphemeralPageIds = anchorPermanentPage.ephemeralPageIds + mergedPermanentPage.ephemeralPageIds`
     * 4. **Step 4** — overlays 결합 (merged 의 overlays 를 anchor 좌표계로 평행 이동):
     *      - `translatedMergedOverlays = mergedPermanentPage.overlays.map { it.translatedY(deltaY) }`
     *      - `combinedOverlays = anchorPermanentPage.overlays + translatedMergedOverlays`
     * 5. **Step 5** — `combinedAnchor` 인스턴스 생성 (D11 — anchor.pageSettings 우선, instance
     *    share 안전 — anchor 인스턴스 자체가 staged 안에서 교체되므로 pageSettings 의 share 는
     *    문제 없음).
     * 6. **Step 6** — Document.pages 갱신:
     *      - anchor 위치 → combinedAnchor 로 교체
     *      - merged 인스턴스 제거 (merged 의 자식 EphemeralPage 들은 Document.pages 안에서
     *        merged 직후 위치에 그대로 잔존 — combinedAnchor.ephemeralPageIds 에 등록되어 있어
     *        자연 합류, I-D4 정합)
     *      - **R3 / UDQ-2 surgical fix** — merged 의 자식 EphemeralPage 들의 `pageSettings` 를
     *        anchor.pageSettings 사본으로 즉시 교체 (I-EP2 staged validation 통과 보장). 자식
     *        flowRange 는 그대로 보존 — cascading reflow (Step 9) 의 Auto-Disposal/Auto-Creation
     *        이 layout 차이를 자동 흡수.
     * 7. **Step 7** ~ **Step 8** — 검증 ([validateMergeInvariants]):
     *      - DocumentValidator.validate (D9 — staged build 후 단일 호출, I-D / I-PP / I-EP /
     *        I-TF4 / I-FP1 자동 흡수)
     *      - Merge-specific 자체 검증 (combinedAnchor 존재 / merged 제거)
     * 8. **Step 9** — `cascading reflow` (`applyTextFlowChange(staged, setOf(combinedAnchor.id))` —
     *    D5 정합). combinedAnchor 의 paragraph 가 늘어났으므로 Auto-Creation/Auto-Disposal 로
     *    자식 chain 재산출 — merged 의 PageSettings 차이 (R3) 가 자동 흡수 (UDQ-2 옵션 A 정합).
     *
     * # atomic 보장 (D1 — staged commit-or-throw)
     *
     * - **부분 적용 차단**: Step 1 ~ 6 의 staged Document 빌드는 함수 local 변수 (`stagedDocument`)
     *   에서만 일어나며, 외부 [document] 인스턴스에는 영향 0.
     * - **검증 실패 시 throw**: Step 7 ~ 8 의 검증이 실패하면 [MergeFailureException] throw —
     *   호출자는 staged Document 를 받지 못하고, 외부 [document] 는 그대로 보존됨 (rollback action 불필요).
     * - **Document.beginTransaction 미도입**: D1 결정에 따라 별도의 transaction 추상 미도입 —
     *   staged commit-or-throw 패턴으로 atomic 의도 충족.
     *
     * # PageSettings 우선 정책 (D11 / spec §9.5)
     *
     * - **combinedAnchor.pageSettings**: anchorPermanentPage.pageSettings 인스턴스 그대로 보존
     *   (변경 0). 사용자 의도 — "anchor 에 merged 의 흐름을 합친다" — 와 정합.
     * - **mergedPermanentPage.pageSettings**: 합치기 결과에서 유실 (PageSettings 보존 0).
     * - **merged 의 자식 EphemeralPage pageSettings**: Step 6 에서 anchor.pageSettings 사본으로
     *   교체 (I-EP2 staged validation 통과 보장, R3 / UDQ-2 surgical fix). cascading reflow 가
     *   자식 chain 자체를 재산출하므로 자식 인스턴스의 pageSettings 교체는 일시적 — 최종 자식
     *   chain 은 Auto-Creation 이 anchor.pageSettings 사본으로 새로 생성 (I-EP2 자연 만족).
     *
     * # cascading reflow (D5 / spec §9.6)
     *
     * combinedAnchor 만 reflow 대상 — `applyTextFlowChange(staged, setOf(combinedAnchor.id))`.
     * I-FP5 (PermanentPage 흐름 격리) 에 의해 다른 PermanentPage 영향 0. cascading reflow 가
     * 처리하는 것:
     *   - anchor 자체의 contentArea 안에 fit 되지 않는 paragraph 가 자식 EphemeralPage 로 이동
     *     (Auto-Creation §4)
     *   - 기존 anchor / merged 의 자식 EphemeralPage 들 중 빈 char range 로 수렴한 것은 제거
     *     (Auto-Disposal §5)
     *   - 필요 시 새 자식 EphemeralPage 가 추가 생성
     *
     * # 도메인 명명 정합 (cosmetic 정정 합의)
     *
     * 본 구현은 도메인 명명 강제 — 약식 변수명 (`Pa` / `Pb` / `mergedPa`) 사용 0:
     *   - `anchorPermanentPage` (결합 후 잔존, PageId / pageSettings 보존)
     *   - `mergedPermanentPage` (결합 후 제거)
     *   - `combinedAnchor` (Step 5 결과 PermanentPage 인스턴스)
     *   - `mergedParagraphs` / `mergedEphemeralPageIds` / `translatedMergedOverlays` /
     *     `combinedOverlays` / `deltaY`
     *
     * # Pre-condition / 실패 케이스 (MergeFailureException throw)
     *
     * | 검증 | 실패 message |
     * |------|--------------|
     * | [anchorPermanentPageId] 가 Document 안에 없음 | "anchor PageId=... not found" |
     * | [anchorPermanentPageId] 가 PermanentPage 가 아님 | "anchor PageId=... is not PermanentPage (actual=...)" |
     * | [mergedPermanentPageId] 가 Document 안에 없음 | "merged PageId=... not found" |
     * | [mergedPermanentPageId] 가 PermanentPage 가 아님 | "merged PageId=... is not PermanentPage (actual=...)" |
     * | anchor 와 merged 가 동일 PageId | "anchor and merged are the same PageId=..." |
     * | anchor 와 merged 가 인접 아님 | "anchor and merged are not adjacent ..." |
     * | Step 1 cumulative height 산출 실패 | "computeCumulativeContentHeight failed: ..." |
     * | Step 7 ~ 8 staged validation 실패 (DocumentValidator 또는 Merge-specific) | "Merge failed at staged validation: ..." |
     *
     * # 호출자 책임 분리 (R7 정합)
     *
     * cursor 이동 (합치기 후 cursor 의 paragraph / charOffset 보존) 은 Editor (DOCUNOTE-156)
     * 영역. LayoutEngine.merge 자체는 cursor 위치 변경하지 않음 — 단순히 결합된 staged
     * Document 만 반환.
     *
     * @param document 입력 Document (불변, 외부 인스턴스 영향 0)
     * @param anchorPermanentPageId 결합 후 잔존하는 anchor PermanentPage 의 PageId
     * @param mergedPermanentPageId 결합 후 제거되는 merged PermanentPage 의 PageId
     * @return atomic 성공 후 cascading reflow 까지 적용된 새 Document (immutable copy-on-write)
     * @throws MergeFailureException Pre-condition 위반 / staged build 실패 / staged validation 실패 시
     */
    @Throws(MergeFailureException::class)
    override fun merge(
        document: Document,
        anchorPermanentPageId: PageId,
        mergedPermanentPageId: PageId
    ): Document {
        // === Pre-condition 검증 (D3 — MergeFailureException throw) ===
        val anchorPermanentPageRaw = document.pages.firstOrNull { it.id == anchorPermanentPageId }
            ?: throw MergeFailureException(
                "Merge failed at pre-condition: anchor PageId=${anchorPermanentPageId.raw} not found in Document"
            )
        if (anchorPermanentPageRaw !is PermanentPage) {
            throw MergeFailureException(
                "Merge failed at pre-condition: anchor PageId=${anchorPermanentPageId.raw} " +
                    "is not PermanentPage (actual type=${anchorPermanentPageRaw::class.simpleName})"
            )
        }
        val anchorPermanentPage: PermanentPage = anchorPermanentPageRaw

        val mergedPermanentPageRaw = document.pages.firstOrNull { it.id == mergedPermanentPageId }
            ?: throw MergeFailureException(
                "Merge failed at pre-condition: merged PageId=${mergedPermanentPageId.raw} not found in Document"
            )
        if (mergedPermanentPageRaw !is PermanentPage) {
            throw MergeFailureException(
                "Merge failed at pre-condition: merged PageId=${mergedPermanentPageId.raw} " +
                    "is not PermanentPage (actual type=${mergedPermanentPageRaw::class.simpleName})"
            )
        }
        val mergedPermanentPage: PermanentPage = mergedPermanentPageRaw

        if (anchorPermanentPageId == mergedPermanentPageId) {
            throw MergeFailureException(
                "Merge failed at pre-condition: anchor and merged are the same PageId=" +
                    "${anchorPermanentPageId.raw} (Merge requires two distinct PermanentPages)"
            )
        }

        if (!isAdjacent(document, anchorPermanentPage, mergedPermanentPage)) {
            throw MergeFailureException(
                "Merge failed at pre-condition: anchor PageId=${anchorPermanentPageId.raw} " +
                    "and merged PageId=${mergedPermanentPageId.raw} are not adjacent " +
                    "(another PermanentPage exists between them in Document.pages, or " +
                    "merged does not follow anchor's child chain). Adjacency required by spec §9.2."
            )
        }

        // === Step 1 ~ 6: staged Document 빌드 (D1 — try-catch 자동 폐기) ===
        // combinedAnchor 는 검증 + cascading reflow 단계에서도 참조.
        val combinedAnchorPersistent: PermanentPage
        val stagedDocument: Document = try {
            // Step 1: deltaY 산출 (UDQ-1 — Tier 3 cache 활용 정밀 산출, spec §9.4)
            val deltaY: Long = computeCumulativeContentHeight(document, anchorPermanentPage)

            // Step 2: paragraph 결합 (anchor.paragraphs + merged.paragraphs)
            val mergedParagraphs: List<Paragraph> =
                anchorPermanentPage.flow.paragraphs + mergedPermanentPage.flow.paragraphs

            // Step 3: ephemeralPageIds 결합 (anchor.children + merged.children, 순서 보존)
            val mergedEphemeralPageIds: List<PageId> =
                anchorPermanentPage.ephemeralPageIds + mergedPermanentPage.ephemeralPageIds

            // Step 4: overlay 평행 이동 + 결합 (D6 — Stage 0 산출 PageElement.translatedY 활용)
            val translatedMergedOverlays: List<PageElement> =
                mergedPermanentPage.overlays.map { overlay -> overlay.translatedY(deltaY) }
            val combinedOverlays: List<PageElement> =
                anchorPermanentPage.overlays + translatedMergedOverlays

            // Step 5: combinedAnchor 명시 생성자 (D11 — anchor.pageSettings 우선, PageId 보존)
            val combinedAnchor = PermanentPage(
                id = anchorPermanentPage.id,                          // PageId 보존 (D11)
                pageSettings = anchorPermanentPage.pageSettings,      // D11 — anchor 우선 (instance share 안전)
                overlays = combinedOverlays,
                flow = TextFlow(mergedParagraphs),
                ephemeralPageIds = mergedEphemeralPageIds
            )
            combinedAnchorPersistent = combinedAnchor

            // Step 6: Document.pages 갱신 + R3 / UDQ-2 surgical fix
            //   - anchor 위치 → combinedAnchor 로 교체
            //   - merged 인스턴스 제거 (merged.id 위치 skip)
            //   - merged 의 자식 EphemeralPage 들은 그대로 잔존 (Document.pages 안 위치 보존,
            //     I-D4 만족 — combinedAnchor.ephemeralPageIds 가 anchor.children + merged.children
            //     순서로 등록되어 자연 합류)
            //   - **R3 surgical fix**: merged 의 자식 EphemeralPage 들의 pageSettings 를
            //     anchor.pageSettings 사본으로 교체. 이 교체로 staged validation (I-EP2) 통과
            //     보장. cascading reflow 의 Auto-Creation 이 자식 chain 자체를 재산출하므로
            //     본 surgical fix 는 일시적 — 최종 결과는 anchor.pageSettings 사본 자식 chain.
            //   - **UDQ-Iter3-4 / K-Iter3-3 (DOCUNOTE-178 Iteration 3 Stage 12 — spec §9.5 정합)**:
            //     merged 의 자식 EphemeralPage 들의 `flowRange` 를 combinedAnchor 좌표계로
            //     평행 이동. merged 의 자식은 원래 `merged.flow.paragraphs` 인덱스 기준이지만
            //     combinedAnchor 의 paragraphs 는 `anchor.paragraphs + merged.paragraphs` 이므로
            //     `startParaIndex / endParaIndex` 를 `anchor.flow.paragraphs.size` 만큼 평행
            //     이동해야 anchorChild.end == mergedChild.start (I-PP4 adjacency) 정합. 평행
            //     이동 후 cascading reflow 가 자연 흡수.
            val mergedChildIdSet: Set<PageId> = mergedPermanentPage.ephemeralPageIds.toSet()
            val anchorPageSettings = anchorPermanentPage.pageSettings
            val anchorParagraphsSize: Int = anchorPermanentPage.flow.paragraphs.size
            val stagedPages: List<Page> = buildList(document.pages.size) {
                for (page in document.pages) {
                    when {
                        page.id == anchorPermanentPage.id -> add(combinedAnchor)
                        page.id == mergedPermanentPage.id -> Unit                  // merged 인스턴스 제거
                        page.id in mergedChildIdSet && page is EphemeralPage -> {
                            // R3 / UDQ-2 surgical fix — merged 자식의 pageSettings 교체.
                            // UDQ-Iter3-4 / K-Iter3-3 (DOCUNOTE-178 Iter 3 Stage 12) —
                            // flowRange 를 combinedAnchor 좌표계로 평행 이동 (spec §9.5 정합).
                            val originalFlowRange = page.flowRange
                            val translatedFlowRange = FlowRange(
                                startParaIndex = originalFlowRange.startParaIndex + anchorParagraphsSize,
                                startCharInPara = originalFlowRange.startCharInPara,
                                endParaIndex = originalFlowRange.endParaIndex + anchorParagraphsSize,
                                endCharInPara = originalFlowRange.endCharInPara
                            )
                            add(
                                EphemeralPage(
                                    id = page.id,
                                    pageSettings = anchorPageSettings.copy(),       // D9 — deep copy
                                    overlays = page.overlays,                       // I-EP1 자체 보존 (빈 list)
                                    flowRange = translatedFlowRange
                                )
                            )
                        }
                        else -> add(page)
                    }
                }
            }

            Document(
                id = document.id,
                pages = stagedPages,
                metadata = document.metadata
            )
        } catch (e: MergeFailureException) {
            throw e
        } catch (e: DomainInvariantViolation) {
            // staged build 중 entity init 단계의 invariant 위반 (예: PermanentPage / TextFlow /
            // EphemeralPage init 의 자체 invariant) — atomic transaction 의 부분 적용은 staged
            // local 만이므로 외부 document 영향 0. cause exception 첨부.
            throw MergeFailureException(
                "Merge failed at staged build (entity invariant violation): ${e.message}",
                cause = e
            )
        } catch (e: Exception) {
            // 기타 예외 (IllegalStateException 등 — computeCumulativeContentHeight internal 검증 포함)
            throw MergeFailureException(
                "Merge failed at staged build: ${e.message}",
                cause = e
            )
        }

        // === Step 7 ~ 8: staged Document 검증 (DocumentValidator + Merge-specific) ===
        try {
            validateMergeInvariants(
                stagedDocument = stagedDocument,
                combinedAnchorId = combinedAnchorPersistent.id,
                removedMergedId = mergedPermanentPage.id
            )
        } catch (e: DomainInvariantViolation) {
            throw MergeFailureException(
                "Merge failed at staged validation: ${e.message}",
                cause = e
            )
        }

        // === Step 9: cascading reflow (D5 — combinedAnchor 만, UDQ-2 자동 흡수) ===
        // combinedAnchor 의 paragraph 가 늘어났으므로:
        // - Auto-Creation: anchor 자체 contentArea 초과분이 자식 chain 으로 자연 분배
        // - Auto-Disposal: 빈 char range 로 수렴한 자식 (anchor 또는 merged 측) 제거
        // - merged 의 PageSettings 차이 (R3) 는 자동 흡수 (자식 chain 자체가 anchor.pageSettings
        //   사본으로 재산출 — Auto-Creation 안 newE.pageSettings = page.pageSettings.copy()).
        // I-FP5 (PermanentPage 흐름 격리) 에 의해 다른 PermanentPage 영향 0.
        return applyTextFlowChange(
            document = stagedDocument,
            changedPermanentPageIds = setOf(combinedAnchorPersistent.id)
        )
    }

    /**
     * Planning §3.3.3 + spec §9.2 — Merge Pre-condition 의 인접성 검증 helper.
     *
     * # 책임
     *
     * [Document.pages] 안에서 [anchorPermanentPage] 의 자식 EphemeralPage chain 직후에
     * [mergedPermanentPage] 가 위치하는지 검증. spec §9.2 의 "anchor 와 merged 가 인접" 정의:
     *   - anchor 의 자식이 없으면 → anchor 직후 merged
     *   - anchor 의 자식이 있으면 → anchor 의 마지막 자식 EphemeralPage 직후 merged
     *
     * I-D4 (EphemeralPage 등장 순서 = parent.ephemeralPageIds 순서) 정합 — anchor 의 자식 chain
     * 은 anchor 직후에 연속 배치 (anchor.ephemeralPageIds 순서) 보장.
     *
     * # 알고리즘
     *
     * 1. [anchorPermanentPage] 의 [Document.pages] 안 인덱스 검색 (`anchorIdx`)
     * 2. anchor 직후의 EphemeralPage 들을 skip (anchor 의 자식 chain — I-D4 정합)
     * 3. skip 직후 page 가 [mergedPermanentPage] 인지 검증
     *
     * # 시간 복잡도
     *
     * O(P + |anchor.children|) where P = Document.pages.size. 일반 문서에서 P 는 작은 수
     * (수십 ~ 수백), anchor.children 도 작은 수 — 별도 캐시 불필요.
     *
     * # I-PP4 정합
     *
     * I-PP4 (자식 viewport 정렬) 가 자식 chain 의 인접 결합을 보장 — 본 helper 는 자식이 anchor
     * 직후에 연속 배치되어 있다는 invariant 를 활용. DocumentValidator 가 사전 보장.
     *
     * @param document 검색 대상 Document
     * @param anchorPermanentPage anchor PermanentPage (Document.pages 안에 존재 가정)
     * @param mergedPermanentPage merged PermanentPage (Document.pages 안에 존재 가정)
     * @return true 이면 anchor 의 자식 chain 직후에 merged 가 위치 (인접) — Merge 가능
     */
    private fun isAdjacent(
        document: Document,
        anchorPermanentPage: PermanentPage,
        mergedPermanentPage: PermanentPage
    ): Boolean {
        val pages = document.pages
        val anchorIdx = pages.indexOfFirst { it.id == anchorPermanentPage.id }
        if (anchorIdx < 0) return false

        // anchor 직후의 EphemeralPage 들 (anchor 의 자식 chain) 을 skip 후 첫 page 검사.
        // I-D4 정합 — 자식 chain 은 anchor 직후에 anchor.ephemeralPageIds 순서로 연속 배치.
        var idx = anchorIdx + 1
        while (idx < pages.size && pages[idx] is EphemeralPage) {
            idx++
        }
        return idx < pages.size && pages[idx].id == mergedPermanentPage.id
    }

    /**
     * Planning §3.3.4 + spec §9.4 — Merge Step 1 의 cumulative content height 산출 helper.
     *
     * # 책임 (UDQ-1)
     *
     * [anchorPermanentPage] 의 paragraphs 가 차지하는 전체 vertical extent (Page-local EMU,
     * Page 좌상단 (0, 0) 기준) 를 산출. 이 값이 Step 4 의 overlay 평행 이동 거리 (`deltaY`) —
     * merged 좌표계의 (0, 0) 이 anchor 좌표계의 (0, deltaY) 가 됨.
     *
     * # 산출 공식 (spec §9.4 — paragraph 통째 fit + paragraph 한 페이지 초과 두 케이스)
     *
     * **Case A — anchor 자체로 모든 paragraph fit** (`lastFitParaIndex == flow.paragraphs.size`):
     *   - anchor.children 0 개 — `deltaY = anchorContentArea.bottom` 단순 산출
     *     (= anchor 의 페이지 하단 — pageSize.heightEmu 사용)
     *
     * **Case B — anchor + 자식 chain 분배** (`lastFitParaIndex < flow.paragraphs.size`):
     *   - anchor 자체의 contentArea 의 height 까지 사용 +
     *   - 각 자식 EphemeralPage 의 pageSize.heightEmu 누적 (자식 chain 끝까지 paragraphs 분배)
     *   - 단순 공식: `deltaY = anchor.pageSize.heightEmu + sum(child.pageSize.heightEmu)`
     *     (페이지 단위 누적 — 한 페이지가 끝나는 지점 = 다음 페이지 (0, 0))
     *
     * # 단순화 사유 (UDQ-1 — paragraph 한 페이지 초과 케이스)
     *
     * spec §9.4 의사코드는 anchor 의 contentArea 안 마지막 paragraph 의 bottom Y + 자식 chain
     * 의 contentArea height 누적 패턴이지만, 본 구현은 더 robust 한 **페이지 단위 누적**:
     *   - merged 의 (0, 0) 은 merged 의 페이지 좌상단 — anchor 좌표계에서는 anchor 의 페이지
     *     끝 (= anchor.pageSize.heightEmu) + anchor 의 자식 chain 의 페이지 끝 누적
     *   - 자식 EphemeralPage 의 pageSize.heightEmu 는 anchor.pageSettings.pageSize.heightEmu
     *     사본 (I-EP2) 과 동일 — anchor 의 자식 chain 은 모두 anchor.pageSize 와 동일.
     *
     * # Tier 3 캐시 활용 (책임 K)
     *
     * 본 helper 는 자식 chain 검색 시 [Document.pages] 직접 조회 — Tier 3 캐시 ([boundaryMetricCache])
     * 는 hit / miss 무관 (자식 EphemeralPage 의 pageSize 만 필요). cascading reflow 직후 시점
     * (사용자 액션 종료 직전) 에 호출되므로 자식 chain 의 invariant (I-EP2 — pageSettings 부모
     * 사본) 가 만족 가정. 위반 시 [IllegalStateException] throw (호출자가 [MergeFailureException]
     * 으로 변환).
     *
     * # 빈 anchor 처리
     *
     * `anchor.flow.paragraphs.isEmpty()` 인 경우 — `deltaY = 0` 반환 (merged 의 (0, 0) 이
     * anchor 의 (0, 0) 과 동일). 일반 정상 케이스는 anchor 가 최소 1 paragraph 보유 (I-TF2).
     *
     * @param document 입력 Document (자식 EphemeralPage 검색용)
     * @param anchorPermanentPage anchor PermanentPage (cumulative height 산출 대상)
     * @return cumulative content height (Long, Page-local EMU, anchor 좌상단 기준)
     * @throws IllegalStateException 자식 chain 의 EphemeralPage 가 Document.pages 안에 없거나
     *                                 EphemeralPage 가 아닌 경우 (호출자 [merge] 가 catch)
     */
    private fun computeCumulativeContentHeight(
        document: Document,
        anchorPermanentPage: PermanentPage
    ): Long {
        // Case: 빈 paragraphs — deltaY = 0 (정상 케이스 아니지만 방어적 처리)
        if (anchorPermanentPage.flow.paragraphs.isEmpty()) {
            return 0L
        }

        // anchor 자체의 페이지 height (Page-local EMU, Page 좌상단 = (0, 0) 기준 끝)
        var deltaY: Long = anchorPermanentPage.pageSettings.pageSize.heightEmu

        // 자식 EphemeralPage chain 의 pageSize.heightEmu 누적 (UDQ-1 — 페이지 단위 누적)
        // I-EP2 정합 — 자식의 pageSize 는 anchor.pageSize 사본과 동일.
        for (childId in anchorPermanentPage.ephemeralPageIds) {
            val childPage = document.pages.firstOrNull { it.id == childId }
                ?: throw IllegalStateException(
                    "Internal: child PageId=${childId.raw} listed in anchor.ephemeralPageIds " +
                        "but not found in Document.pages (computeCumulativeContentHeight)"
                )
            val childEphemeral = childPage as? EphemeralPage
                ?: throw IllegalStateException(
                    "Internal: child Page id=${childId.raw} listed in anchor.ephemeralPageIds " +
                        "but actual type=${childPage::class.simpleName} (expected EphemeralPage, " +
                        "computeCumulativeContentHeight)"
                )
            deltaY += childEphemeral.pageSettings.pageSize.heightEmu
        }

        return deltaY
    }

    /**
     * Planning §3.3.5 + spec §9.7 — Merge atomic transaction 의 staged Document 검증.
     *
     * # 책임
     *
     * Merge 6-step 의 Step 7 ~ 8 영역 — staged Document 의 invariant 검증. spec §9.7 의 검증 표
     * 5 항목 중:
     * - **5 항목** (I-D2 / I-D3 / I-D4 / I-PP3 / I-PP4 / I-EP2 / I-FP5) → [DocumentValidator.validate]
     *   단일 위임. DocumentValidator 가 모든 관계 invariant 통합 검증.
     * - **2 항목 (Merge-specific)** — 본 helper 자체 검증:
     *   1. combinedAnchor 가 staged Document 안에 PermanentPage 로 존재 (I-PP3 / I-PP1)
     *   2. mergedPermanentPage 가 staged Document 에서 제거됨 (Merge atomic 결과 명시)
     *
     * # 검증 항목
     *
     * 1. **DocumentValidator.validate(stagedDocument)** — 모든 관계 invariant 통합 검증.
     *    R3 / UDQ-2 surgical fix (merged 자식의 pageSettings 교체) 후 호출 — I-EP2 자연 통과.
     * 2. **combinedAnchor 존재 검증** — [combinedAnchorId] (= anchor.id) 가 staged Document
     *    안에 PermanentPage 인스턴스로 존재 (Step 5 ~ 6 의 atomic 빌드 결과 검증).
     * 3. **merged 인스턴스 제거 검증** — [removedMergedId] 가 staged Document.pages 에서 제거됨
     *    (Step 6 의 merged 인스턴스 skip 정상 적용 검증).
     *
     * # throw
     *
     * 검증 실패 시 [DomainInvariantViolation] throw. 호출자 ([merge]) 가
     * [MergeFailureException] 으로 변환.
     *
     * # DI8 정합
     *
     * DocumentValidator 호출은 staged Document commit 시점만 수행 (cascading reflow 중간 호출
     * 없음). 본 helper 는 [merge] 의 Step 7 ~ 8 에서 단 한 번 호출됨.
     *
     * @param stagedDocument 검증 대상 staged Document (Step 6 빌드 결과)
     * @param combinedAnchorId combinedAnchor 의 PageId (= anchorPermanentPage.id)
     * @param removedMergedId 제거된 merged 의 PageId (= mergedPermanentPage.id)
     * @throws DomainInvariantViolation invariant 위반 시 (DocumentValidator 또는 자체 검증)
     */
    private fun validateMergeInvariants(
        stagedDocument: Document,
        combinedAnchorId: PageId,
        removedMergedId: PageId
    ) {
        // 1. DocumentValidator 통합 검증 (DI8 정합 — atomic transaction commit 시점 OK)
        DocumentValidator.validate(stagedDocument)

        // 2. combinedAnchor 존재 검증 — staged Document 안에 PermanentPage 로 존재
        val combinedAnchor = stagedDocument.pages.firstOrNull { it.id == combinedAnchorId }
            ?: throw DomainInvariantViolation(
                message = "Merge invariant violation: combinedAnchor id=${combinedAnchorId.raw} " +
                    "not found in staged Document.pages",
                invariantId = "I-PP3"
            )
        if (combinedAnchor !is PermanentPage) {
            throw DomainInvariantViolation(
                message = "Merge invariant violation: combinedAnchor id=${combinedAnchorId.raw} " +
                    "is not PermanentPage in staged Document " +
                    "(actual type=${combinedAnchor::class.simpleName})",
                invariantId = "I-PP3"
            )
        }

        // 3. merged 인스턴스 제거 검증 — staged Document.pages 에서 제거됨
        if (stagedDocument.pages.any { it.id == removedMergedId }) {
            throw DomainInvariantViolation(
                message = "Merge invariant violation: merged id=${removedMergedId.raw} " +
                    "still exists in staged Document.pages (Step 6 removal not applied)",
                invariantId = "I-PP3"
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
        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): hitTestInLineLayout(xInContent: Long,
        // yInParagraph: Long) Long 격상으로 PointEMU.x/y(Long) - RectEMU.left/top(Long) = Long 와 동형 정합.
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
                // 부모 PermanentPage 검색 (orphan 케이스 → null).
                // EphemeralPage 분기이므로 extension 결과는 항상 부모 PermanentPage (자기 자신
                // 케이스 = PermanentPage 분기는 위 when 의 다른 가지에서 처리).
                val parentPermanent = document.findParentPermanentPage(page.id) ?: return null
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
        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu
        // 모두 Long 격상으로 contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        val contentWidthEmu = contentArea.width
        var accumulatedY = 0L
        for ((indexInSlice, paragraph) in slice.paragraphs.withIndex()) {
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
            val fmt = paragraph.format

            // spec v0.3 §3.3: spaceBefore 는 paragraph 텍스트 영역 이전에 가산
            accumulatedY += fmt.spaceBefore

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
            accumulatedY += paragraphPartialHeight + fmt.spaceAfter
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
        xInContent: Long,
        yInParagraph: Long,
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
        var accumulatedLineY = 0L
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
        var segmentCumulativeX = 0L
        var hitSegmentIndex = 0
        var charOffsetInSegment = 0
        var foundSegment = false

        for ((segmentIdxCandidate, lineSegment) in hitLine.segments.withIndex()) {
            if (xInContent < segmentCumulativeX + lineSegment.widthEMU) {
                hitSegmentIndex = segmentIdxCandidate
                // segment 안 char offset 산출 — textMeasurement.breakText 위임 (EMU → pixel 변환)
                // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): LineSegment.widthEMU 가 Long 으로 격상되어
                // xInSegmentEmu(Long) → emuToPixel(Long) 와 동형 정합, `.toLong()` narrow 자연 해소.
                val xInSegmentEmu = (xInContent - segmentCumulativeX).coerceAtLeast(0L)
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
     * 본 메서드는 line height 합만 산출하며, spaceBefore / spaceAfter 는 포함하지 않습니다.
     * 호출자가 paragraph 단위 누적 시 spaceBefore / spaceAfter 를 별도 가산해야 합니다.
     * (spec §3.4: `paraHeightTotal = spaceBefore + totalHeight + spaceAfter`)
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
    ): Long {
        if (lineLayout.lines.isEmpty()) return 0L
        var partialHeight = 0L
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

    // =============================================================
    // DOCUNOTE-153 Stage 4 — cursor / selection query (책임 I — spec §10)
    // =============================================================

    /**
     * spec v0.3 §10.1 + Planning §3.4.4 — `(paragraphId, charOffset)` → caret rectangle 산출.
     *
     * # 책임 (책임 I)
     *
     * 사용자 텍스트 cursor 의 `(paragraphId, charOffset)` 가 표시되는 화면 위치를 [CaretPosition]
     * 으로 반환. caret 의 [RectEMU] width = [CARET_WIDTH_EMU] (1 EMU — 시각상 의미 없음, 단순
     * 위치 marker). height = paragraph 의 line height. 좌표계는 displayPage Page-local EMU.
     *
     * # 알고리즘 (Planning §3.4.4 의사코드)
     *
     * ```
     * 1. findParagraphLocation(paragraphId, charOffset) 으로 paragraph 가 표시되는 displayPage
     *    + paraIndexInPermanentPage + charOffsetInDisplay 식별 (paragraph 한 페이지 초과 케이스 disambiguate)
     * 2. contentArea 산출 + ParagraphLineLayout 조회 (Tier 1 cache hit 보장)
     * 3. line index + line 안 char offset 결정 (findLineIndexForOffset)
     * 4. line 안 segment 누적 X + segment 안 부분 폭 산출 (textMeasurement.measureTextWidth 위임)
     * 5. paragraphTopInDisplay 산출 (computeParagraphTopOffsetInDisplayPage — Tier 3 활용)
     * 6. caret RectEMU 빌드 (left = contentArea.left + xOffset, top = contentArea.top +
     *    paragraphTopInDisplay + lineTopOffset, width = CARET_WIDTH_EMU, height = line.lineHeight)
     * ```
     *
     * # 캐시 활용 (책임 K — Tier 1 + Tier 3, D6 정합)
     *
     * - **Tier 1** ([lineLayoutCache]): paragraph 별 [ParagraphLineLayout] 조회 — [getOrComputeLineLayout].
     * - **Tier 3** ([boundaryMetricCache]): PermanentPage 별 metric 조회 — [ensurePageBoundaryMetric].
     *   D6 결정 정합 (cursor query 신규 캐시 0 — Tier 1 + Tier 3 매번 lookup).
     *
     * # paragraph 한 페이지 초과 케이스 (D11)
     *
     * paragraph 가 PermanentPage P 의 fit 영역 + 자식 EphemeralPage viewport 에 걸친 경우
     * (paraIndex == lastFitParaIndex && lastFitCharInPara > 0), [findParagraphLocation] 이
     * `charOffset` 을 활용하여 cursor 가 P 안 (charOffset < lastFitCharInPara) / 자식 안 (>=)
     * 인지 disambiguate. 시각상 cursor 가 정확한 displayPage 안에 위치 보장.
     *
     * # EphemeralPage 의 paragraph viewport 보정
     *
     * paragraph 가 자식 EphemeralPage 안에 표시되는 경우, viewport 시작점이 paragraph 시작 char
     * offset 0 이 아닌 `flowRange.startCharInPara` 이므로 line / Y 계산 시 보정 필요. 본 구현은
     * paragraph 의 *전체* line layout 을 산출하지만, viewport 안 표시 시작 line ([startCharInPara]
     * 가 속한 line) 의 paragraph-local Y 를 [computeParagraphTopOffsetInDisplayPage] 가 0 으로
     * 보정 (paragraph 의 viewport 안 부분만 누적).
     *
     * # 빈 paragraph 처리 (UDQ-5 정합 — Stage 3 정합)
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환. line.segments
     * 순회 loop 가 자연 종료 — `xOffsetEmu = 0` (line 시작점). caret = paragraph 시작 위치
     * (Enter 직후 빈 paragraph 의 cursor 정합).
     *
     * # 본 Stage 영역 외
     *
     * - PositionCalculatorImpl 통합 (Stage 5 — Screen ↔ EMU + viewport transform 위임).
     * - 단위 테스트 본격 (Stage 6 — `LayoutEngineImplCursorQueryTest` 등).
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] / [lineBreaker] (Domain Layer interface)
     * 위임만 수행.
     *
     * @param document 입력 Document (paragraphId 검색용)
     * @param paragraphId cursor 가 위치한 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset (cursor 위치)
     * @return caret 의 [CaretPosition] (displayPage Page-local EMU 좌표) 또는 null
     *         (paragraph 가 Document 안에 없거나 displayPage 식별 실패)
     */
    override fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int
    ): CaretPosition? {
        // Step 1 — paragraph 위치 (containingPermanentPage, paraIndexInPermanentPage, displayPage) 식별
        val location = findParagraphLocation(document, paragraphId, charOffset) ?: return null
        val displayPage = location.displayPage
        val paragraph = location.containingPermanentPage.flow.paragraphs[location.paraIndexInPermanentPage]

        // Step 2 — contentArea + line layout 조회 (Tier 1 cache hit / miss)
        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu
        // 모두 Long 격상으로 contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        val contentArea = computeContentArea(displayPage.pageSettings)
        val lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)

        // Step 3 — line index + line 안 char offset 결정
        // charOffset 은 paragraph 안 절대 char offset (0-based, 0 ~ paragraph textLength).
        // findLineIndexForOffset 이 charOffset 이 속한 line 의 index 반환 (boundary 케이스에서
        // 다음 line 으로 자연 매핑).
        val safeCharOffset = charOffset.coerceAtLeast(0)
        val lineIndex = lineLayout.findLineIndexForOffset(safeCharOffset)
        val line = lineLayout.lines.getOrNull(lineIndex) ?: return null
        val lineStartCharOffset = if (lineIndex == 0) {
            0
        } else {
            lineLayout.lines[lineIndex - 1].endCharOffset
        }
        val charOffsetInLine = (safeCharOffset - lineStartCharOffset).coerceAtLeast(0)

        // Step 4 — line 안 segment 누적 X + segment 안 부분 폭 산출 (textMeasurement 위임)
        // segment.widthEMU 는 EMU 단위 — line 안 누적 X 산출에 직접 사용. segment 안 부분 폭은
        // textMeasurement.measureTextWidth (Pixel 반환) → CoordinateSystem.pixelToEMU 변환.
        val xOffsetEmu = computeXOffsetInLine(line, charOffsetInLine)

        // Step 5 — paragraphTopInDisplay 산출 (Tier 3 활용 + viewport 보정)
        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): computeParagraphTopOffsetInDisplayPage
        // Long 격상으로 contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        val paragraphTopInDisplay = computeParagraphTopOffsetInDisplayPage(
            location = location,
            contentWidthEmu = contentArea.width
        )

        // Step 6 — line 의 paragraph-local Y 산출 (paragraph 의 line 0 기준)
        // EphemeralPage viewport 안 paragraph 의 경우, viewport 시작 line 까지의 누적 height 가
        // paragraphTopInDisplay 에 이미 반영되었으므로 lineTopOffset 은 paragraph 시작 line 0 기준.
        // 단, EphemeralPage viewport 의 첫 paragraph 가 viewport 시작 line 보다 위에서 시작하는
        // line 들의 height 를 빼야 하므로 별도 보정 필요 — viewportLineStart 산출.
        val viewportLineStart = computeViewportLineStartForParagraph(
            location = location,
            lineLayout = lineLayout
        )
        // viewportLineStart 가 hit line 보다 크면 caret 이 viewport 밖 (= 사용자 cursor 가 다른
        // displayPage 에 표시되어야 함) — 호출자 정상 시나리오에서는 발생 불가 (findParagraphLocation
        // 이 disambiguate 함). 안전 fallback 으로 viewportLineStart 사용.
        val effectiveLineIndex = lineIndex.coerceAtLeast(viewportLineStart)
        val lineTopOffsetInViewport = computeLineTopOffsetInViewport(
            lineLayout = lineLayout,
            viewportLineStart = viewportLineStart,
            targetLineIndex = effectiveLineIndex
        )
        val targetLine = lineLayout.lines.getOrNull(effectiveLineIndex) ?: line

        // Step 7 — caret RectEMU 빌드 (Page-local EMU)
        val caretLeft = contentArea.left + xOffsetEmu
        val caretTop = contentArea.top + paragraphTopInDisplay + lineTopOffsetInViewport
        val caretRect = RectEMU(
            left = caretLeft,
            top = caretTop,
            right = caretLeft + CARET_WIDTH_EMU,
            bottom = caretTop + targetLine.lineHeight
        )

        return CaretPosition(
            pageId = displayPage.id,
            rect = caretRect,
            baselineOffsetEmu = targetLine.baselineOffset
        )
    }

    /**
     * spec v0.3 §10.1 + Planning §3.4.5 — cursor 의 displayPage Page-local 좌표 query.
     *
     * # 책임
     *
     * `(pageId, paragraphId, charOffset)` 3-tuple 으로부터 cursor 의 Page-local [PointEMU] 산출.
     * [resolveCaretPosition] 본문을 재사용하되 [pageId] 일치 검증 추가 (caret.pageId 와 인자
     * [pageId] 가 다르면 cursor 가 인자 [pageId] 가 아닌 다른 displayPage 에 표시됨 → null).
     *
     * # 알고리즘 (Planning §3.4.5)
     *
     * ```
     * 1. resolveCaretPosition(paragraphId, charOffset) 호출
     * 2. caret == null → null 반환 (paragraph 미발견)
     * 3. caret.pageId != pageId → null 반환 (cursor 가 다른 displayPage 에 표시)
     * 4. PointEMU(x = caret.rect.left, y = caret.rect.top) 반환
     * ```
     *
     * # D5 정합 (PositionCalculatorImpl 마이그레이션)
     *
     * Stage 5 의 PositionCalculatorImpl.calculateCursorRect 본문 마이그레이션 시 본 메서드 활용.
     *
     * @param document 입력 Document
     * @param pageId cursor 가 표시될 것으로 예상되는 Page 의 PageId
     * @param paragraphId cursor 가 위치한 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset
     * @return Page-local [PointEMU] 또는 null (paragraph 미발견 / 다른 displayPage 표시)
     */
    override fun queryCursorPageLocalPosition(
        document: Document,
        pageId: PageId,
        paragraphId: ParagraphId,
        charOffset: Int
    ): PointEMU? {
        val caret = resolveCaretPosition(document, paragraphId, charOffset) ?: return null
        if (caret.pageId != pageId) return null
        return PointEMU(x = caret.rect.left, y = caret.rect.top)
    }

    /**
     * spec v0.3 §10.2 + Planning §3.4.6 — selection (anchor + focus) → displayPage 별 selection
     * rectangle list 산출 (D11 정밀).
     *
     * # 책임 (책임 I)
     *
     * `(startParagraphId, startCharOffset)` ~ `(endParagraphId, endCharOffset)` 범위의 selection 영역을
     * displayPage 별 [SelectionFragment] list 로 반환. paragraph 가 PermanentPage fit + 자식
     * EphemeralPage viewport 에 걸친 경우 (D11), 동일 paragraph 의 line 들이 두 displayPage 별로
     * 분할 — 각 displayPage 마다 별도 [SelectionFragment] 생성.
     *
     * # 알고리즘 (Planning §3.4.6 의사코드)
     *
     * ```
     * 1. start / end ParagraphLocation 식별 (findParagraphLocation, charOffset disambiguate)
     * 2. start.containingPermanentPage != end.containingPermanentPage → multi-PermanentPage selection 분기 (UDQ-6)
     * 3. paraIdx (startParaIdx ~ endParaIdx) 순회:
     *    a. paragraph 의 selection char range 산출 (charStart, charEnd)
     *    b. paragraph 가 표시되는 displayPage list 산출 (findDisplayPagesForParaIndex — D11)
     *    c. 각 displayPage 마다:
     *       - lineLayout 조회
     *       - viewport 안 line index 범위 (vpStartLine, vpEndLine)
     *       - selection char range 와 viewport line range 의 교차 line 별 RectEMU 산출
     *       - fragmentsByPageId[displayPage.id] 에 추가
     * 4. document.pages 순서로 SelectionFragment list 빌드
     * ```
     *
     * # multi-page 정밀 (D11)
     *
     * paragraph 가 두 displayPage (P fit + 자식 EphemeralPage) 에 걸친 경우, 동일 paragraph 의
     * line 들이 두 displayPage 의 viewport 별로 line 단위 분할. 각 displayPage 마다 viewport 안
     * 표시되는 line 들에 대해서만 selection rectangle 산출.
     *
     * # multi-PermanentPage selection (UDQ-6)
     *
     * selection 이 두 PermanentPage 에 걸친 경우 (예: 페이지 1 ~ 페이지 3), [resolveSelectionBoundsAcrossPermanentPages]
     * 위임. 각 PermanentPage 안에서 단일 PermanentPage selection 알고리즘 재귀 호출 (분기 종료 보장).
     *
     * # 캐시 활용 (책임 K — Tier 1 + Tier 3, D6)
     *
     * - **Tier 1** (lineLayout): paragraph 별 [getOrComputeLineLayout].
     * - **Tier 3** (boundaryMetric): PermanentPage 별 [ensurePageBoundaryMetric].
     * - **신규 캐시 0** (D6 정합): 매번 lookup.
     *
     * # 빈 paragraph 처리 (UDQ-5 정합)
     *
     * 빈 paragraph 도 단일 빈 line 보유 → [computeLineRectsInRange] 가 빈 segments 의 line 에서
     * 빈 list 반환. selection 시각상 0 너비 — 정상 동작.
     *
     * # 본 Stage 영역 외
     *
     * - PositionCalculatorImpl 통합 (Stage 5).
     * - 단위 테스트 본격 (Stage 6).
     *
     * @param document 입력 Document
     * @param startParagraphId selection 시작 paragraph
     * @param startCharOffset selection 시작 paragraph 안 char offset (0-based)
     * @param endParagraphId selection 끝 paragraph
     * @param endCharOffset selection 끝 paragraph 안 char offset (0-based, exclusive)
     * @return displayPage 별 [SelectionFragment] list (Document.pages 순서). selection 이 비어있거나
     *         paragraph 미발견 시 빈 list.
     */
    override fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphId,
        startCharOffset: Int,
        endParagraphId: ParagraphId,
        endCharOffset: Int
    ): List<SelectionFragment> {
        // Step 1 — start / end ParagraphLocation 식별 (charOffset disambiguate)
        val startLocation = findParagraphLocation(document, startParagraphId, startCharOffset)
            ?: return emptyList()
        val endLocation = findParagraphLocation(document, endParagraphId, endCharOffset)
            ?: return emptyList()

        // Step 2 — multi-PermanentPage selection 분기 (UDQ-6)
        if (startLocation.containingPermanentPage.id != endLocation.containingPermanentPage.id) {
            return resolveSelectionBoundsAcrossPermanentPages(
                document = document,
                startLocation = startLocation,
                startCharOffset = startCharOffset,
                endLocation = endLocation,
                endCharOffset = endCharOffset
            )
        }

        // 동일 PermanentPage 안 selection — start / end paragraph 순서 검증
        val parentPermanentPage = startLocation.containingPermanentPage
        val startParaIndex = startLocation.paraIndexInPermanentPage
        val endParaIndex = endLocation.paraIndexInPermanentPage
        if (startParaIndex > endParaIndex) {
            // 사용자가 역순으로 selection 시도 — 빈 결과 (정상화 책임은 Editor 영역).
            return emptyList()
        }

        // Step 3 — displayPage 별 RectEMU list 누적
        val fragmentsByPageId = LinkedHashMap<PageId, MutableList<RectEMU>>()
        for (paraIndex in startParaIndex..endParaIndex) {
            val paragraph = parentPermanentPage.flow.paragraphs[paraIndex]
            val paragraphTextLength = paragraph.runs.sumOf { it.text.length }

            // paragraph 의 selection char range 산출
            val charStart = if (paraIndex == startParaIndex) {
                startCharOffset.coerceIn(0, paragraphTextLength)
            } else {
                0
            }
            val charEnd = if (paraIndex == endParaIndex) {
                endCharOffset.coerceIn(0, paragraphTextLength)
            } else {
                paragraphTextLength
            }
            if (charStart >= charEnd && !(paraIndex == startParaIndex && paraIndex == endParaIndex && charStart == charEnd)) {
                // 빈 char range — caret-only 케이스가 아니라면 skip.
                if (charStart >= charEnd) continue
            }

            // paragraph 가 표시되는 displayPage list (D11 — 한 paragraph 가 두 displayPage 에 분할 가능)
            val displayPagesForParagraph = findDisplayPagesForParaIndex(
                document = document,
                parentPermanentPage = parentPermanentPage,
                paraIndex = paraIndex
            )

            for (displayPage in displayPagesForParagraph) {
                val contentArea = computeContentArea(displayPage.pageSettings)
                // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): getOrComputeLineLayout /
                // LineLayoutCache.Key.contentWidthEmu Long 격상으로 contentArea.width(Long) 와 동형 정합,
                // `.toInt()` narrow 자연 해소.
                val lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)

                // displayPage 의 viewport 안 line index 범위
                val (viewportStartLine, viewportEndLine) = computeLineRangeInDisplayPage(
                    displayPage = displayPage,
                    parentPermanentPage = parentPermanentPage,
                    paraIndex = paraIndex,
                    lineLayout = lineLayout
                )

                if (viewportStartLine > viewportEndLine) continue

                // displayPage 안 paragraph 시작 Y 위치 산출
                val paragraphTopInDisplay = computeParagraphTopOffsetInDisplayPage(
                    location = ParagraphLocation(
                        containingPermanentPage = parentPermanentPage,
                        paraIndexInPermanentPage = paraIndex,
                        displayPage = displayPage,
                        viewportLineStartInParagraph = viewportStartLine
                    ),
                    // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): computeParagraphTopOffsetInDisplayPage
                    // Long 격상으로 contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
                    contentWidthEmu = contentArea.width
                )

                // selection char range 와 viewport line range 의 교차 line 별 RectEMU 산출
                val rects = computeLineRectsInRange(
                    lineLayout = lineLayout,
                    charStart = charStart,
                    charEnd = charEnd,
                    viewportStartLine = viewportStartLine,
                    viewportEndLine = viewportEndLine,
                    contentArea = contentArea,
                    paragraphTopInDisplay = paragraphTopInDisplay
                )
                if (rects.isNotEmpty()) {
                    fragmentsByPageId.getOrPut(displayPage.id) { mutableListOf() }.addAll(rects)
                }
            }
        }

        // Step 4 — Document.pages 순서로 SelectionFragment list 빌드
        return document.pages
            .filter { it.id in fragmentsByPageId.keys }
            .map { page ->
                SelectionFragment(
                    pageId = page.id,
                    rects = fragmentsByPageId.getValue(page.id).toList()
                )
            }
    }

    // ===== Stage 4 helper — paragraph 위치 식별 (책임 I) =====

    /**
     * Planning §3.4.1 — paragraph 의 displayPage 식별 (charOffset disambiguate).
     *
     * # 책임
     *
     * Document 안 모든 PermanentPage 를 순회하여 [paragraphId] 가 속한 PermanentPage P 를 검색
     * 후, P 의 fit 영역 + 자식 EphemeralPage chain 중 paragraph 의 (paraIndex, charOffset) 위치가
     * 표시되는 displayPage 를 disambiguate. paragraph 한 페이지 초과 케이스 (paragraph 가 P fit +
     * 자식 EphemeralPage 에 걸친 경우) 에서 [charOffset] 으로 정확한 displayPage 식별.
     *
     * # disambiguate 알고리즘
     *
     * 1. paragraph 의 paraIndex < lastFitParaIndex → 완전히 P fit 안. displayPage = P.
     * 2. paragraph 의 paraIndex == lastFitParaIndex && lastFitCharInPara > 0 → P fit + 자식 분할.
     *    - charOffset < lastFitCharInPara → P fit 안. displayPage = P.
     *    - charOffset >= lastFitCharInPara → 자식 안. findChildEphemeralForParaIndex 로 자식 검색.
     * 3. paragraph 의 paraIndex == lastFitParaIndex && lastFitCharInPara == 0 → 완전히 자식 안.
     *    findChildEphemeralForParaIndex 로 자식 검색.
     * 4. paragraph 의 paraIndex > lastFitParaIndex → 완전히 자식 chain 안. findChildEphemeralForParaIndex
     *    + charOffset 으로 자식 chain 안 disambiguate.
     *
     * # viewport 안 paragraph 시작 line 산출
     *
     * displayPage 가 EphemeralPage 인 경우, viewport 안 paragraph 의 line 시작 index 가 자식
     * flowRange.startCharInPara 에 의해 결정 (paragraph 가 자식의 첫 paragraph 인 경우만 0 보다 큼).
     * 결과 [ParagraphLocation.viewportLineStartInParagraph] 에 반영.
     *
     * # 캐시 활용
     *
     * Tier 3 [boundaryMetricCache] 활용 — [ensurePageBoundaryMetric] 으로 cache hit 보장.
     *
     * @param document 입력 Document
     * @param paragraphId 검색 대상 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset (paragraph 한 페이지 초과 disambiguate 용)
     * @return 식별된 [ParagraphLocation] 또는 null (paragraph 가 어느 PermanentPage 에도 없음 또는
     *         자식 chain 안에서도 미발견 — I-PP4 위반 케이스 시)
     */
    private fun findParagraphLocation(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int
    ): ParagraphLocation? {
        for (page in document.pages) {
            if (page !is PermanentPage) continue
            val paraIndex = page.flow.paragraphs.indexOfFirst { it.id == paragraphId }
            if (paraIndex < 0) continue

            val metric = ensurePageBoundaryMetric(page)
            val lastFitParaIndex = metric.lastFitParaIndex
            val lastFitCharInPara = metric.lastFitCharInPara

            // Case 1: paragraph 가 완전히 P fit 안
            val isFullyInPFit = paraIndex < lastFitParaIndex
            // Case 2: paragraph 가 P fit + 자식 분할 (boundary paragraph)
            val isBoundaryParagraph = paraIndex == lastFitParaIndex && lastFitCharInPara > 0
            // Case 2 안에서 charOffset 이 P fit 영역 안 (< lastFitCharInPara) 이면 P 안
            val isCursorInPFit = isBoundaryParagraph && charOffset < lastFitCharInPara

            if (isFullyInPFit || isCursorInPFit) {
                return ParagraphLocation(
                    containingPermanentPage = page,
                    paraIndexInPermanentPage = paraIndex,
                    displayPage = page,
                    viewportLineStartInParagraph = 0
                )
            }

            // 자식 EphemeralPage 안 — charOffset 기반 disambiguate
            val childEphemeralPage = findChildEphemeralForParaIndexAndCharOffset(
                document = document,
                parent = page,
                paraIndex = paraIndex,
                charOffset = charOffset
            ) ?: return null

            // viewport 안 paragraph 시작 line index 산출
            val viewportLineStartInParagraph = computeViewportLineStartForChildEphemeral(
                parentPermanentPage = page,
                childEphemeralPage = childEphemeralPage,
                paraIndex = paraIndex
            )

            return ParagraphLocation(
                containingPermanentPage = page,
                paraIndexInPermanentPage = paraIndex,
                displayPage = childEphemeralPage,
                viewportLineStartInParagraph = viewportLineStartInParagraph
            )
        }
        return null
    }

    /**
     * Planning §3.4.2 — paraIndex 기준 자식 EphemeralPage 검색 (selection iteration 용).
     *
     * # 책임
     *
     * [parentPermanentPage].ephemeralPageIds 순회 + 각 자식의 flowRange 가 paraIndex 를 cover 하는지
     * 검사. I-PP4 (인접 결합) 가정 하에 정확히 0 또는 1 개 자식이 매칭되는 단순 케이스에서 사용.
     * paragraph 가 두 자식에 걸친 경우 (D11) 첫 매칭 자식 반환 — 호출자
     * ([findDisplayPagesForParaIndex]) 가 list 산출 시 본 helper 를 보조로 활용 가능.
     *
     * # 매칭 조건 (char-level)
     *
     * ```
     * startParaIndex <= paraIndex <= endParaIndex
     * AND (paraIndex < endParaIndex OR endCharInPara > 0)   ← endCharInPara == 0 이면 endParaIndex 미포함
     * ```
     *
     * @param document 입력 Document (자식 EphemeralPage 검색용)
     * @param parentPermanentPage 부모 PermanentPage
     * @param paraIndex 부모 PermanentPage.flow.paragraphs 안 0-based paragraph index
     * @return 매칭 자식 [EphemeralPage] 또는 null (어느 자식도 cover 안 함)
     */
    private fun findChildEphemeralForParaIndex(
        document: Document,
        parentPermanentPage: PermanentPage,
        paraIndex: Int
    ): EphemeralPage? {
        for (childId in parentPermanentPage.ephemeralPageIds) {
            val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage ?: continue
            val flowRange = child.flowRange
            if (paraIndex < flowRange.startParaIndex) continue
            if (paraIndex > flowRange.endParaIndex) continue
            if (paraIndex == flowRange.endParaIndex && flowRange.endCharInPara == 0) continue
            return child
        }
        return null
    }

    /**
     * Planning §3.4.1 보강 — paragraph 가 여러 자식에 걸친 경우 (D11) charOffset 으로 disambiguate.
     *
     * # 책임
     *
     * paragraph 가 두 자식 EphemeralPage 의 viewport 에 걸친 경우, charOffset 이 속한 자식을 정확히
     * 식별 (각 자식의 flowRange 안 char range 와 charOffset 비교).
     *
     * # disambiguate 알고리즘
     *
     * 자식들을 ephemeralPageIds 순서대로 순회 (chain 순서 = 흐름 순서, I-PP4 인접 결합 보장):
     * - 자식이 paraIndex 의 일부만 cover 하는 경우, 자식의 paragraph 안 char range 를 산출.
     *   - 자식이 paraIndex 의 시작 (paraIndex == startParaIndex): char range = [startCharInPara, ...].
     *   - 자식이 paraIndex 의 끝 (paraIndex == endParaIndex): char range = [..., endCharInPara).
     *   - 자식이 paraIndex 를 완전히 cover (startParaIndex < paraIndex < endParaIndex): char range = [0, paragraphLength].
     * - charOffset 이 char range 안 [startCharInPara, endCharInPara) 인지 검사.
     *
     * # boundary 케이스
     *
     * charOffset 이 자식 chain 의 마지막 자식 끝점 (= paragraph 끝) 과 정확히 일치하는 경우, 마지막
     * 매칭 자식 반환. 사용자 cursor 가 paragraph 끝에서 다음 paragraph 시작점 사이의 boundary 위치.
     *
     * @param document 입력 Document
     * @param parent 부모 PermanentPage
     * @param paraIndex paragraph 의 paraIndex
     * @param charOffset paragraph 안 char offset
     * @return charOffset 을 cover 하는 자식 EphemeralPage, 없으면 마지막 매칭 자식 (boundary 케이스)
     *         또는 null (어느 자식도 cover 안 함 — I-PP4 위반 케이스)
     */
    private fun findChildEphemeralForParaIndexAndCharOffset(
        document: Document,
        parent: PermanentPage,
        paraIndex: Int,
        charOffset: Int
    ): EphemeralPage? {
        var lastMatchingChild: EphemeralPage? = null
        for (childId in parent.ephemeralPageIds) {
            val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage ?: continue
            val flowRange = child.flowRange
            if (paraIndex < flowRange.startParaIndex) continue
            if (paraIndex > flowRange.endParaIndex) continue
            if (paraIndex == flowRange.endParaIndex && flowRange.endCharInPara == 0) continue

            // 자식이 paraIndex 의 paragraph 안 char range 산출
            val childStartCharInPara = if (paraIndex == flowRange.startParaIndex) {
                flowRange.startCharInPara
            } else {
                0
            }
            val childEndCharInPara = if (paraIndex == flowRange.endParaIndex) {
                flowRange.endCharInPara
            } else {
                Int.MAX_VALUE  // paragraph 의 모든 char 까지
            }

            lastMatchingChild = child
            if (charOffset in childStartCharInPara until childEndCharInPara) {
                return child
            }
        }
        // boundary 케이스 (charOffset == 마지막 자식의 endCharInPara) — 마지막 매칭 자식 반환
        return lastMatchingChild
    }

    /**
     * Planning §3.4.6 + §3.4.7 — paragraph 가 표시되는 displayPage list (D11 정밀).
     *
     * # 책임
     *
     * 한 paragraph 가 PermanentPage P 의 fit 영역 + 자식 EphemeralPage chain 안의 viewport 에
     * 걸쳐 분할 표시되는 경우, **모든** displayPage 를 list 로 반환. selection bounds 산출 시 동일
     * paragraph 의 line 들이 두 displayPage 별로 분할되어 각각 별도 [SelectionFragment] 빌드.
     *
     * # 알고리즘
     *
     * 1. P 의 metric 조회 (lastFitParaIndex, lastFitCharInPara)
     * 2. paraIndex 가 P fit 영역에 일부라도 포함 → P 추가
     *    (paraIndex < lastFitParaIndex || (paraIndex == lastFitParaIndex && lastFitCharInPara > 0))
     * 3. P.ephemeralPageIds 순회 — 각 자식의 flowRange 가 paraIndex cover → 자식 추가
     *
     * # D11 multi-page 정밀 케이스
     *
     * paragraph 가 (lastFitParaIndex == paraIndex && lastFitCharInPara > 0) 인 경우 — paragraph 가
     * P fit + 자식 첫 EphemeralPage 에 분할. 결과 list = [P, firstChildEphemeral].
     *
     * @param document 입력 Document
     * @param parentPermanentPage 부모 PermanentPage
     * @param paraIndex paragraph 의 paraIndex
     * @return paragraph 를 표시하는 displayPage list (Document 안 page 순서, 일반적으로 1 ~ 2 개)
     */
    private fun findDisplayPagesForParaIndex(
        document: Document,
        parentPermanentPage: PermanentPage,
        paraIndex: Int
    ): List<Page> {
        val result = mutableListOf<Page>()
        val metric = ensurePageBoundaryMetric(parentPermanentPage)
        val lastFitParaIndex = metric.lastFitParaIndex
        val lastFitCharInPara = metric.lastFitCharInPara

        // P fit 영역에 일부라도 포함되는지 검사
        val isInPFit = paraIndex < lastFitParaIndex ||
            (paraIndex == lastFitParaIndex && lastFitCharInPara > 0)
        if (isInPFit) {
            result.add(parentPermanentPage)
        }

        // 자식 EphemeralPage chain 순회 — flowRange cover 자식 추가
        for (childId in parentPermanentPage.ephemeralPageIds) {
            val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage ?: continue
            val flowRange = child.flowRange
            if (paraIndex < flowRange.startParaIndex) continue
            if (paraIndex > flowRange.endParaIndex) continue
            if (paraIndex == flowRange.endParaIndex && flowRange.endCharInPara == 0) continue
            result.add(child)
        }
        return result
    }

    /**
     * Planning §3.4.6 — displayPage 의 viewport 안 paragraph 의 line index 범위 산출.
     *
     * # 책임
     *
     * displayPage 가 표시하는 paragraph 의 viewport 안 line index 범위를 (start, end) inclusive
     * pair 로 반환. selection bounds 산출 시 동일 paragraph 의 line 들이 두 displayPage 별로
     * 분할되는 경우 각 displayPage 의 line 범위를 정확히 식별.
     *
     * # PermanentPage 분기
     *
     * - lastFitParaIndex 보다 앞 paragraph (paraIndex < lastFitParaIndex) → 전체 line 범위 (0..lastIndex)
     * - boundary paragraph (paraIndex == lastFitParaIndex && lastFitCharInPara > 0) → P fit 안 line 들만
     *   (0..findLineIndexForOffset(lastFitCharInPara - 1))
     * - 그 외 → 빈 범위 (start > end). 호출자가 skip.
     *
     * # EphemeralPage 분기
     *
     * - flowRange.startParaIndex == paraIndex && startCharInPara > 0 → viewport start line 보정
     *   (findLineIndexForOffset(startCharInPara))
     * - flowRange.endParaIndex == paraIndex && endCharInPara > 0 → viewport end line 보정
     *   (findLineIndexForOffset(endCharInPara - 1))
     * - 그 외 (paragraph 가 자식 viewport 안 완전 표시) → 전체 line 범위
     *
     * @param displayPage paragraph 가 표시되는 displayPage
     * @param parentPermanentPage paragraph 의 부모 PermanentPage
     * @param paraIndex paragraph 의 paraIndex (in parent)
     * @param lineLayout paragraph 의 line layout (Tier 1 cache hit / miss)
     * @return (viewportStartLine, viewportEndLine) inclusive pair. start > end 이면 viewport 가
     *         paragraph 를 표시 안 함.
     */
    private fun computeLineRangeInDisplayPage(
        displayPage: Page,
        parentPermanentPage: PermanentPage,
        paraIndex: Int,
        lineLayout: ParagraphLineLayout
    ): Pair<Int, Int> {
        val totalLineLastIndex = lineLayout.lines.lastIndex.coerceAtLeast(0)
        return when (displayPage) {
            is PermanentPage -> {
                val metric = ensurePageBoundaryMetric(displayPage)
                val lastFitParaIndex = metric.lastFitParaIndex
                val lastFitCharInPara = metric.lastFitCharInPara
                when {
                    paraIndex < lastFitParaIndex -> 0 to totalLineLastIndex
                    paraIndex == lastFitParaIndex && lastFitCharInPara > 0 -> {
                        val endLineIndex = lineLayout
                            .findLineIndexForOffset((lastFitCharInPara - 1).coerceAtLeast(0))
                        0 to endLineIndex
                    }
                    else -> 1 to 0  // 빈 범위 (start > end)
                }
            }
            is EphemeralPage -> {
                val flowRange = displayPage.flowRange
                if (paraIndex < flowRange.startParaIndex || paraIndex > flowRange.endParaIndex) {
                    return 1 to 0  // viewport 밖
                }
                if (paraIndex == flowRange.endParaIndex && flowRange.endCharInPara == 0) {
                    return 1 to 0  // viewport 밖 (endCharInPara == 0 이면 endParaIndex 미포함)
                }
                val viewportStartLine = if (paraIndex == flowRange.startParaIndex && flowRange.startCharInPara > 0) {
                    lineLayout.findLineIndexForOffset(flowRange.startCharInPara)
                } else {
                    0
                }
                val viewportEndLine = if (paraIndex == flowRange.endParaIndex && flowRange.endCharInPara > 0) {
                    lineLayout.findLineIndexForOffset((flowRange.endCharInPara - 1).coerceAtLeast(0))
                } else {
                    totalLineLastIndex
                }
                viewportStartLine to viewportEndLine
            }
            // 본 sealed class 외 분기 (현재 Page = sealed PermanentPage / EphemeralPage 외)
            // 는 컴파일 타임 차단 — 본 else 는 도달 불가.
        }
    }

    /**
     * Planning §3.4.3 — displayPage 안 paragraph 의 contentArea-local Y 시작 위치 산출.
     *
     * # 책임
     *
     * paragraph 가 displayPage 안에서 시작하는 Y 위치 (contentArea.top 기준의 offset) 산출. caret
     * 위치 + selection rectangle 빌드 시 paragraph 의 화면 Y 좌표 기준점.
     *
     * # PermanentPage 분기
     *
     * Tier 3 [PageBoundaryMetric] 의 [PageBoundaryMetric.paragraphTopOffsets] 에서 paraIndex 에
     * 해당하는 누적 Y 직접 lookup (cache hit fast path).
     *
     * # EphemeralPage 분기 (D6 — 신규 캐시 0, 매번 산출)
     *
     * EphemeralPage 의 viewport 안 paragraph 들은 viewport 시작점 (flowRange.startParaIndex,
     * startCharInPara) 부터 누적 height 산출:
     *   - viewport 첫 paragraph (paraIndex == startParaIndex) 의 line layout 에서 startCharInPara
     *     가 속한 line index 부터 paragraph 마지막 line 까지 height 누적 (computeParagraphPartialHeight).
     *   - 그 다음 paragraph 부터 paraIndex 직전 paragraph 까지 totalHeight 누적.
     *
     * # viewport 안 paragraph 자체의 line 시작 보정
     *
     * paraIndex 가 viewport 첫 paragraph (paraIndex == startParaIndex && startCharInPara > 0) 인
     * 경우, paragraph 자체의 시작점이 viewport 시작점과 일치 — paragraphTop = 0 반환. 단,
     * [ParagraphLocation.viewportLineStartInParagraph] 가 line layout 안에서 viewport 시작 line
     * index 를 보유하므로, caret / selection 렌더 시 [computeLineTopOffsetInViewport] 가 line Y
     * offset 산출 시 viewport 시작 line 부터 0 누적으로 보정.
     *
     * @param location paragraph 위치 (containingPermanentPage / paraIndexInPermanentPage / displayPage / viewportLineStartInParagraph)
     * @param contentWidthEmu paragraph line layout 산출 기준 contentWidth (EMU)
     * @return contentArea-local Y 시작 offset (EMU)
     */
    private fun computeParagraphTopOffsetInDisplayPage(
        location: ParagraphLocation,
        contentWidthEmu: Long
    ): Long {
        val displayPage = location.displayPage
        val paraIndex = location.paraIndexInPermanentPage
        val paragraphs = location.containingPermanentPage.flow.paragraphs

        return when (displayPage) {
            is PermanentPage -> {
                val metric = ensurePageBoundaryMetric(displayPage)
                metric.paragraphTopOffsets.getOrNull(paraIndex)
                    ?: throw IllegalStateException(
                        "Internal: paragraphTopOffsets[$paraIndex] missing for " +
                            "PermanentPage id=${displayPage.id.raw}"
                    )
            }
            is EphemeralPage -> {
                val flowRange = displayPage.flowRange
                val firstParaIndexInViewport = flowRange.startParaIndex
                val firstParaStartCharInViewport = flowRange.startCharInPara

                var accumulatedY = 0L
                for (idx in firstParaIndexInViewport until paraIndex) {
                    val intermediateParagraph = paragraphs[idx]
                    val intermediateFmt = intermediateParagraph.format
                    val intermediateLineLayout = getOrComputeLineLayout(
                        intermediateParagraph,
                        contentWidthEmu
                    )
                    // spec v0.3 §3.3: spaceBefore + lineHeight + spaceAfter
                    accumulatedY += intermediateFmt.spaceBefore
                    if (idx == firstParaIndexInViewport && firstParaStartCharInViewport > 0) {
                        // 첫 paragraph 의 viewport 안 부분만 height 누적
                        val viewportFirstLine = intermediateLineLayout.findLineIndexForOffset(
                            firstParaStartCharInViewport
                        )
                        val viewportLastLine = intermediateLineLayout.lines.lastIndex.coerceAtLeast(0)
                        accumulatedY += computeParagraphPartialHeight(
                            lineLayout = intermediateLineLayout,
                            lineRangeStart = viewportFirstLine,
                            lineRangeEnd = viewportLastLine
                        )
                    } else {
                        accumulatedY += intermediateLineLayout.totalHeight
                    }
                    accumulatedY += intermediateFmt.spaceAfter
                }
                // paraIndex 자체의 spaceBefore 가산 (paragraph 텍스트 시작 전 간격)
                if (paraIndex < paragraphs.size) {
                    accumulatedY += paragraphs[paraIndex].format.spaceBefore
                }
                accumulatedY
            }
        }
    }

    /**
     * paragraph 의 viewport 안 시작 line index 산출 — EphemeralPage 의 첫 paragraph 의 line 보정용.
     *
     * # 책임
     *
     * displayPage 가 EphemeralPage 인 경우, paragraph 의 line 들 중 viewport 안에 표시되는 시작
     * line index 산출. caret rendering 시 line top offset 누적 시작점.
     *
     * # 동작
     *
     * - displayPage = PermanentPage → 0 반환 (PermanentPage 는 paragraph 시작부터 표시).
     * - displayPage = EphemeralPage → flowRange.startParaIndex == paraIndex && startCharInPara > 0 인
     *   경우 findLineIndexForOffset(startCharInPara) 반환. 그 외 0 반환.
     *
     * @param location paragraph 위치
     * @param lineLayout paragraph 의 line layout
     * @return viewport 안 paragraph 시작 line index (0-based)
     */
    private fun computeViewportLineStartForParagraph(
        location: ParagraphLocation,
        lineLayout: ParagraphLineLayout
    ): Int {
        // ParagraphLocation 에 이미 산출되어 보유 — 이를 신뢰. (findParagraphLocation /
        // resolveSelectionBounds 가 모두 정확히 산출.)
        return location.viewportLineStartInParagraph.coerceIn(0, lineLayout.lines.lastIndex.coerceAtLeast(0))
    }

    /**
     * EphemeralPage 자식 안 paragraph 의 viewport 시작 line index 산출 (findParagraphLocation 보조).
     *
     * # 책임
     *
     * 자식 EphemeralPage 의 viewport 안에서 paragraph 의 시작 line index 산출. paragraph 가 자식의
     * 첫 paragraph 인 경우 (paraIndex == flowRange.startParaIndex && startCharInPara > 0), startCharInPara
     * 가 속한 line 이 viewport 시작 line. 그 외 0.
     *
     * @param parentPermanentPage paragraph 의 부모 PermanentPage
     * @param childEphemeralPage paragraph 가 표시되는 자식 EphemeralPage
     * @param paraIndex paragraph 의 paraIndex (in parent)
     * @return viewport 안 paragraph 시작 line index
     */
    private fun computeViewportLineStartForChildEphemeral(
        parentPermanentPage: PermanentPage,
        childEphemeralPage: EphemeralPage,
        paraIndex: Int
    ): Int {
        val flowRange = childEphemeralPage.flowRange
        if (paraIndex != flowRange.startParaIndex) return 0
        if (flowRange.startCharInPara <= 0) return 0
        val paragraph = parentPermanentPage.flow.paragraphs.getOrNull(paraIndex) ?: return 0
        val contentArea = computeContentArea(childEphemeralPage.pageSettings)
        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): getOrComputeLineLayout /
        // LineLayoutCache.Key.contentWidthEmu Long 격상으로 contentArea.width(Long) 와 동형 정합,
        // `.toInt()` narrow 자연 해소.
        val lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)
        return lineLayout.findLineIndexForOffset(flowRange.startCharInPara)
    }

    /**
     * 특정 line 의 viewport-local Y top 오프셋 산출 (viewport 시작 line 기준 0 누적).
     *
     * # 책임
     *
     * caret rendering 시 paragraph 안 line 의 Y 위치 산출. viewport 시작 line 부터 targetLineIndex
     * 직전 line 까지의 lineHeight 합산.
     *
     * # PermanentPage / paragraph 통째 표시 케이스
     *
     * viewport 시작 line == 0 → paragraph 시작 line 부터 누적. [ParagraphLineLayout.getLineTopOffset]
     * 과 동일한 결과.
     *
     * # EphemeralPage / paragraph 일부 viewport 표시 케이스
     *
     * viewport 시작 line > 0 → viewport 첫 line 의 Y top offset = 0 으로 보정. paragraph 의
     * viewport 안 부분만의 line top 누적.
     *
     * @param lineLayout paragraph 의 line layout
     * @param viewportLineStart viewport 시작 line index (0-based)
     * @param targetLineIndex 산출 대상 line index (0-based, viewportLineStart 이상)
     * @return viewport 시작 line 기준 targetLineIndex 의 top Y offset (EMU)
     */
    private fun computeLineTopOffsetInViewport(
        lineLayout: ParagraphLineLayout,
        viewportLineStart: Int,
        targetLineIndex: Int
    ): Long {
        if (lineLayout.lines.isEmpty()) return 0L
        val safeStart = viewportLineStart.coerceIn(0, lineLayout.lines.lastIndex)
        val safeTarget = targetLineIndex.coerceIn(safeStart, lineLayout.lines.lastIndex)
        var accumulatedY = 0L
        for (idx in safeStart until safeTarget) {
            accumulatedY += lineLayout.lines[idx].lineHeight
        }
        return accumulatedY
    }

    /**
     * selection char range 와 viewport line range 의 교차 line 별 RectEMU 산출.
     *
     * # 책임
     *
     * paragraph 안 selection char range [charStart, charEnd) 와 displayPage viewport 의 line index
     * range [viewportStartLine, viewportEndLine] 의 교차에 대해, 각 line 마다 selection rectangle
     * (Page-local EMU) 빌드. 한 line 안 selection 시작 / 끝 X 좌표는 segment 누적 + 부분 폭 산출.
     *
     * # 알고리즘 (line 별 처리)
     *
     * 1. line 의 paragraph-안 char range [lineStartChar, lineEndChar) 산출.
     * 2. selection 과 line 의 char 교차 [intersectStart, intersectEnd) 산출.
     *    intersectStart = max(charStart, lineStartChar), intersectEnd = min(charEnd, lineEndChar).
     * 3. 교차가 비어있으면 (intersectStart >= intersectEnd) skip.
     * 4. line 안 segment 누적 X 산출:
     *    - intersectStart 가 속한 segment 까지 누적 + segment 안 부분 폭.
     *    - intersectEnd 가 속한 segment 까지 누적 + segment 안 부분 폭.
     * 5. RectEMU(left, top, right, bottom) 빌드 (line 의 viewport-local Y 기준 + paragraphTopInDisplay
     *    + contentArea.left/top 적용).
     *
     * # caret-only 케이스 (charStart == charEnd)
     *
     * 호출자 ([resolveSelectionBounds]) 가 사전 차단 — 본 helper 는 caret 케이스 처리 안 함
     * (selection 비어있음 = 빈 list 반환).
     *
     * @param lineLayout paragraph 의 line layout
     * @param charStart selection 시작 char offset (paragraph 안 0-based)
     * @param charEnd selection 끝 char offset (paragraph 안 0-based, exclusive)
     * @param viewportStartLine viewport 시작 line index (inclusive)
     * @param viewportEndLine viewport 끝 line index (inclusive)
     * @param contentArea displayPage 의 contentArea (Page-local EMU)
     * @param paragraphTopInDisplay paragraph 의 contentArea-local Y 시작 위치
     * @return line 별 RectEMU list (Page-local EMU). selection 교차 없으면 빈 list.
     */
    private fun computeLineRectsInRange(
        lineLayout: ParagraphLineLayout,
        charStart: Int,
        charEnd: Int,
        viewportStartLine: Int,
        viewportEndLine: Int,
        contentArea: RectEMU,
        paragraphTopInDisplay: Long
    ): List<RectEMU> {
        if (charStart >= charEnd) return emptyList()
        if (viewportStartLine > viewportEndLine) return emptyList()
        if (lineLayout.lines.isEmpty()) return emptyList()

        val result = mutableListOf<RectEMU>()
        val safeStart = viewportStartLine.coerceIn(0, lineLayout.lines.lastIndex)
        val safeEnd = viewportEndLine.coerceIn(safeStart, lineLayout.lines.lastIndex)

        // viewport 시작 line 의 paragraph-안 char start offset 산출
        var lineStartCharOffset = if (safeStart == 0) {
            0
        } else {
            lineLayout.lines[safeStart - 1].endCharOffset
        }
        // viewport-local Y 누적 (viewport 첫 line 의 Y = 0 기준)
        var accumulatedYInViewport = 0L

        for (lineIdx in safeStart..safeEnd) {
            val line = lineLayout.lines[lineIdx]
            val lineEndCharOffset = line.endCharOffset

            val intersectStart = kotlin.math.max(charStart, lineStartCharOffset)
            val intersectEnd = kotlin.math.min(charEnd, lineEndCharOffset)

            if (intersectStart < intersectEnd) {
                // 교차 영역 — line 안 X 좌표 산출
                val xStartInLine = computeXOffsetInLine(line, intersectStart - lineStartCharOffset)
                val xEndInLine = computeXOffsetInLine(line, intersectEnd - lineStartCharOffset)
                val rectLeft = contentArea.left + xStartInLine
                val rectRight = contentArea.left + xEndInLine
                val rectTop = contentArea.top + paragraphTopInDisplay + accumulatedYInViewport
                val rectBottom = rectTop + line.lineHeight
                result.add(
                    RectEMU(
                        left = rectLeft,
                        top = rectTop,
                        right = rectRight.coerceAtLeast(rectLeft),
                        bottom = rectBottom
                    )
                )
            }

            accumulatedYInViewport += line.lineHeight
            lineStartCharOffset = lineEndCharOffset
        }
        return result
    }

    /**
     * line 안 char offset 의 X 위치 산출 (line 의 segment 누적 X + 부분 폭).
     *
     * # 책임
     *
     * line 의 segments 를 순회하면서 charOffsetInLine 이 속한 segment 까지의 누적 widthEMU + segment
     * 안 부분 폭 ([textMeasurement.measureTextWidth] 위임 → [CoordinateSystem.pixelToEMU] 변환) 합산.
     *
     * # boundary 케이스 (segment.widthEMU fast path)
     *
     * - charOffsetInLine == 0 → 0 반환 (line 시작점).
     * - charOffsetInLine 이 segment 의 끝과 정확히 일치 → 누적된 segment.widthEMU 반환 (정밀
     *   pixelToEMU 변환 회피 — segment.widthEMU 가 line break 시점의 권위 EMU 값).
     * - charOffsetInLine 이 segment 안 중간 → measureTextWidth + pixelToEMU 변환으로 부분 폭 산출.
     * - charOffsetInLine == line 의 char 합 (또는 초과) → 전체 line.width 반환 (line 끝점).
     * - segments 비어있음 (빈 paragraph / line, UDQ-5) → 0 반환.
     *
     * # segment.widthEMU vs measureTextWidth fast path 사유
     *
     * `LineSegment.widthEMU` 는 [ILineBreaker] 가 line break 시점에 산출하여 보유한 권위 EMU 값.
     * `textMeasurement.measureTextWidth` 는 동일 측정의 Pixel 결과 — pixel ↔ EMU 변환은 부동
     * 소수점 round-off 가 발생 (예: pixel 5,000f → EMU 28,575,000 vs widthEMU 5,000). segment 끝
     * boundary 케이스 (charOffsetInLine == 누적 + segmentLength) 에서 fast path 적용으로 권위
     * widthEMU 정합 보장.
     *
     * @param line paragraph 의 한 [LineInfo]
     * @param charOffsetInLine line 안 char offset (0-based, 0 ~ line 의 char 합)
     * @return line 의 시작점 기준 X 위치 (EMU)
     */
    private fun computeXOffsetInLine(
        line: com.starpiece.docunote.domain.layout.model.LineInfo,
        charOffsetInLine: Int
    ): Long {
        if (charOffsetInLine <= 0) return 0L
        if (line.segments.isEmpty()) return 0L

        var xOffsetEmu = 0L
        var consumed = 0
        for (segment in line.segments) {
            val segmentLength = segment.length
            val segmentEndChar = consumed + segmentLength
            if (segmentEndChar >= charOffsetInLine) {
                val charOffsetInSegment = (charOffsetInLine - consumed).coerceIn(0, segmentLength)
                when {
                    charOffsetInSegment <= 0 -> {
                        // segment 시작점 = 누적 X 그대로
                    }
                    charOffsetInSegment == segmentLength -> {
                        // segment 끝점 — segment.widthEMU fast path (권위 EMU 값)
                        xOffsetEmu += segment.widthEMU
                    }
                    else -> {
                        // segment 안 중간 — measureTextWidth + pixelToEMU 변환
                        // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): LineSegment.widthEMU /
                        // xOffsetEmu 모두 Long 으로 격상되어 pixelToEMU(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
                        val partialWidthPixel = textMeasurement.measureTextWidth(
                            format = segment.run.format,
                            text = segment.run.text,
                            start = segment.startOffset,
                            end = segment.startOffset + charOffsetInSegment
                        )
                        val partialWidthEmu = CoordinateSystem.pixelToEMU(partialWidthPixel, defaultDpi)
                        xOffsetEmu += partialWidthEmu
                    }
                }
                return xOffsetEmu
            }
            xOffsetEmu += segment.widthEMU
            consumed += segmentLength
        }
        // charOffsetInLine 이 line 끝점을 초과하는 경우 — 전체 line.width 반환
        return xOffsetEmu
    }

    /**
     * Planning §3.4.7 — selection 이 두 PermanentPage 에 걸친 케이스 처리 (UDQ-6 영역 내 결정).
     *
     * # 책임 (UDQ-6 — 본 이슈 영역 내)
     *
     * selection 이 두 PermanentPage 에 걸친 경우 (예: 페이지 1 ~ 페이지 3), 각 PermanentPage 안에서
     * 동일 PermanentPage selection 알고리즘 (`resolveSelectionBounds`) 재귀 호출하여 displayPage 별
     * [SelectionFragment] list 통합 반환.
     *
     * # 알고리즘
     *
     * ```
     * 1. PermanentPage 만 추출 + 인덱스 산출 (startPIdx ~ endPIdx)
     * 2. 각 PermanentPage 마다:
     *    - 첫 PermanentPage: (sParaId, sChar) = (startLocation paragraph, startCharOffset),
     *                       (eParaId, eChar) = (P 마지막 paragraph, paragraph 끝)
     *    - 중간 PermanentPage: (sParaId, sChar) = (P 첫 paragraph, 0),
     *                          (eParaId, eChar) = (P 마지막 paragraph, paragraph 끝)
     *    - 마지막 PermanentPage: (sParaId, sChar) = (P 첫 paragraph, 0),
     *                            (eParaId, eChar) = (endLocation paragraph, endCharOffset)
     *    - resolveSelectionBounds 재귀 호출 (동일 PermanentPage 분기 보장 — 무한 루프 차단)
     * 3. 모든 SelectionFragment list 합치기
     * ```
     *
     * # 무한 루프 차단 (UDQ-6 결정)
     *
     * 재귀 호출 시 sParaId / eParaId 가 모두 동일 PermanentPage 안에서 발생 — 본 helper 분기로
     * 진입하지 않음 (start.containingPermanentPage == end.containingPermanentPage). 따라서 1-level 재귀로 자연 종료.
     *
     * @param document 입력 Document
     * @param startLocation selection 시작 ParagraphLocation
     * @param startCharOffset selection 시작 char offset
     * @param endLocation selection 끝 ParagraphLocation
     * @param endCharOffset selection 끝 char offset
     * @return PermanentPage 별 SelectionFragment list 통합
     */
    private fun resolveSelectionBoundsAcrossPermanentPages(
        document: Document,
        startLocation: ParagraphLocation,
        startCharOffset: Int,
        endLocation: ParagraphLocation,
        endCharOffset: Int
    ): List<SelectionFragment> {
        val permanentPages = document.pages.filterIsInstance<PermanentPage>()
        val startPermanentIndex = permanentPages.indexOf(startLocation.containingPermanentPage)
        val endPermanentIndex = permanentPages.indexOf(endLocation.containingPermanentPage)
        if (startPermanentIndex < 0 || endPermanentIndex < 0) return emptyList()
        if (startPermanentIndex > endPermanentIndex) return emptyList()  // 역순 selection

        val allFragments = mutableListOf<SelectionFragment>()
        for (idx in startPermanentIndex..endPermanentIndex) {
            val permanentPage = permanentPages[idx]
            val firstParagraphInP = permanentPage.flow.paragraphs.firstOrNull() ?: continue
            val lastParagraphInP = permanentPage.flow.paragraphs.lastOrNull() ?: continue
            val lastParagraphTextLength = lastParagraphInP.runs.sumOf { it.text.length }

            val sParagraphId = if (idx == startPermanentIndex) {
                permanentPage.flow.paragraphs[startLocation.paraIndexInPermanentPage].id
            } else {
                firstParagraphInP.id
            }
            val sChar = if (idx == startPermanentIndex) startCharOffset else 0
            val eParagraphId = if (idx == endPermanentIndex) {
                permanentPage.flow.paragraphs[endLocation.paraIndexInPermanentPage].id
            } else {
                lastParagraphInP.id
            }
            val eChar = if (idx == endPermanentIndex) endCharOffset else lastParagraphTextLength

            allFragments += resolveSelectionBounds(
                document = document,
                startParagraphId = sParagraphId,
                startCharOffset = sChar,
                endParagraphId = eParagraphId,
                endCharOffset = eChar
            )
        }
        return allFragments
    }

    // =============================================================
    // DOCUNOTE-153 Stage 4 — 상수 (CARET_WIDTH_EMU)
    // =============================================================

    /**
     * Stage 4 의 caret rectangle width 상수 (Planning §"신규 상수 1 개").
     *
     * # 의미
     *
     * caret ([CaretPosition.rect]) 의 [RectEMU.width] = 1 EMU. EMU (English Metric Unit) 1 단위는
     * 시각상 0 px 미만 (1 EMU = 1/914,400 inch) 으로, 사용자 화면에는 보이지 않는 단순 위치 marker.
     *
     * # 사용 위치
     *
     * - [resolveCaretPosition] — caret RectEMU.right = caret RectEMU.left + CARET_WIDTH_EMU.
     *
     * # 정책 (단일 변경점)
     *
     * - **하드코딩 금지**: `1` 직접 사용 금지. 본 const 참조.
     * - **단일 변경점**: caret width 정책 변경 시 본 const 1 곳만 수정.
     * - **변경 시 영향**: caret 의 화면 표시 width 시각 영향 (caret 자체 시각 그리기는 Renderer 영역).
     *
     * # 단위
     *
     * EMU (Long → 본 const 는 Int. EMU 좌표계 [RectEMU] 의 좌표 type 정합).
     */
    private companion object {
        const val CARET_WIDTH_EMU: Int = 1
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
    override fun getPageForY(y: Long): Page? {
        // DOCUNOTE-163 Phase 2 Stage 5 정합 — y: Int → Long 격상으로 y.toLong() narrow 자연 해소.
        val doc = lastLayoutDocument ?: return null
        var accumulatedY = 0L
        for (page in doc.pages) {
            val pageHeight = page.pageSettings.pageSize.heightEmu
            val pageBottom = accumulatedY + pageHeight
            if (y < pageBottom) return page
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
            // viewport 와 교차 검사 — DOCUNOTE-163 Phase 1 Stage 1 정합 (RectEMU Long 격상으로
            // viewport.top / viewport.bottom 가 이미 Long, `.toLong()` narrow 자연 해소).
            val intersects = pageBottom > viewport.top && pageTop < viewport.bottom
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

                    // DOCUNOTE-163 Phase 4.5 Stage 14 (UDQ-163-8 = C 정합): paragraphTopOffsets 가
                    // List<Long> 으로 격상되어 `.toLong()` narrow 자연 해소. contentArea.height(Long) 동형.
                    val paraTopInPage = topOffsets?.getOrNull(paragraphIndex) ?: 0L
                    val paraBottomInPage = topOffsets?.getOrNull(paragraphIndex + 1)
                        ?: contentArea.height

                    val docTop = accumulatedPageY + contentArea.top + paraTopInPage
                    val docBottom = accumulatedPageY + contentArea.top + paraBottomInPage
                    val docLeft = contentArea.left
                    val docRight = contentArea.right
                    // RectEMU(Long) cascade — .toInt() narrow 제거 (DOCUNOTE-163 Phase 1 Stage 1 정합).
                    return RectEMU(
                        left = docLeft,
                        top = docTop,
                        right = docRight,
                        bottom = docBottom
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
     * `calculateLayout` 미호출 상태 → 0L 반환.
     *
     * # 반환 타입
     *
     * DOCUNOTE-163 Phase 2 Stage 5 정합으로 [Long] 격상 — 매우 긴 문서 (수천 페이지+) 에서 Int.MAX_VALUE
     * (2,147,483,647 EMU) 를 초과할 수 있는 누적 높이를 Long 으로 보존 (Int 캡 narrow 자연 해소).
     */
    @Deprecated("v2 document height 산출은 Document.pages 합산 영역 (DOCUNOTE-154). v1 compatibility wrapper.")
    override fun getDocumentHeight(): Long {
        val doc = lastLayoutDocument ?: return 0L
        return doc.pages.sumOf { it.pageSettings.pageSize.heightEmu }
    }

    /**
     * v1 호환 wrapper — paragraph 의 [ParagraphLineLayout] 캐시 조회 (DOCUNOTE-153 Stage 5).
     *
     * # 동작
     *
     * `lastLayoutDocument` 의 PermanentPage 들을 순회하며 [paragraphId] 가 속한 PermanentPage 검색.
     * 검색된 PermanentPage 의 `contentArea.width` 를 자동 산출 후 v2 [getLineLayout] 본격 메서드 호출
     * (Tier 1 캐시 hit / miss 자연 분기).
     *
     * # `calculateLayout` 미호출 상태
     *
     * `lastLayoutDocument` 가 null → null 반환 (v1 동작 정합).
     */
    @Deprecated(
        message = "Use getLineLayout(document, paragraphId, contentWidthEmu) directly. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("getLineLayout(document, paragraphId, contentWidthEmu)")
    )
    override fun getLineLayout(paragraphId: ParagraphId): ParagraphLineLayout? {
        val doc = lastLayoutDocument ?: return null
        for (page in doc.pages) {
            if (page is PermanentPage) {
                val containsParagraph = page.flow.paragraphs.any { it.id == paragraphId }
                if (containsParagraph) {
                    // DOCUNOTE-163 Phase 2 Stage 5 정합 — LayoutEngine.getLineLayout(contentWidthEmu: Long)
                    // 격상으로 contentArea.width(Long) 자연 widening, .toInt() narrow 자연 해소.
                    val contentWidthEmu = computeContentArea(page.pageSettings).width
                    return getLineLayout(
                        document = doc,
                        paragraphId = paragraphId,
                        contentWidthEmu = contentWidthEmu
                    )
                }
            }
        }
        return null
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

// ============================================================================
// DOCUNOTE-153 Stage 4 — cursor / selection query 의 paragraph 위치 컨테이너
// ============================================================================

/**
 * paragraph 의 displayPage 위치 — Planning §3.4.1 의 `findParagraphLocation` 결과 컨테이너.
 *
 * # 책임
 *
 * `findParagraphLocation` 이 paragraph 를 검색한 결과를 단일 컨테이너로 묶어 cursor / selection
 * query 메서드 ([LayoutEngineImpl.resolveCaretPosition] / [LayoutEngineImpl.resolveSelectionBounds])
 * 에 일관 입력으로 사용된다.
 *
 * # 필드
 *
 * @property containingPermanentPage paragraph 가 속한 부모 [PermanentPage] (paragraph 가 항상 PermanentPage 의
 *   `flow.paragraphs` 안에 존재 — TextFlow owner 단일 invariant I-TF1).
 * @property paraIndexInPermanentPage `containingPermanentPage.flow.paragraphs` 안의 0-based paragraph index.
 * @property displayPage paragraph 가 시각적으로 표시되는 [Page] (containingPermanentPage 자체 또는 자식
 *   [EphemeralPage]). cursor / selection query 의 좌표 산출은 displayPage 의 contentArea / pageSettings
 *   기준으로 수행.
 * @property viewportLineStartInParagraph paragraph 의 line layout 안에서 viewport 시작 line index
 *   (0-based). PermanentPage 는 항상 0 (paragraph 시작부터 표시), EphemeralPage 의 첫 paragraph 의
 *   경우 `flowRange.startCharInPara` 가 속한 line index. selection / caret 의 line top offset 산출 시
 *   기준점.
 *
 * # 결정 매트릭스 반영
 *
 * - **D6** (Page 자식 2 종): displayPage = PermanentPage / EphemeralPage 만 가능.
 * - **D11** (paragraph 한 페이지 초과 selection 정밀): paragraph 가 P fit + 자식 EphemeralPage 에
 *   걸친 경우, [LayoutEngineImpl.findParagraphLocation] 이 charOffset 으로 disambiguate 하여 단일
 *   displayPage 반환. Selection 시 [LayoutEngineImpl.findDisplayPagesForParaIndex] 가 모든 displayPage
 *   list 별도 산출.
 * - **UDQ-5** (data class vs class — 옵션 A mixed): 본 컨테이너는 value-typed leaf — `data class`
 *   채택. invariant 강도 약함 (단순 위치 메타정보).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Domain Layer entity (Page / PermanentPage) 만 의존.
 *
 * @see LayoutEngineImpl.findParagraphLocation
 * @see LayoutEngineImpl.resolveCaretPosition
 * @see LayoutEngineImpl.resolveSelectionBounds
 */
private data class ParagraphLocation(
    val containingPermanentPage: PermanentPage,
    val paraIndexInPermanentPage: Int,
    val displayPage: Page,
    val viewportLineStartInParagraph: Int
)
