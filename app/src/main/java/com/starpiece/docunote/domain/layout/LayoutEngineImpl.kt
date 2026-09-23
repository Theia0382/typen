package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.ImageElement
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
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.cache.LineLayoutCache
import com.starpiece.docunote.domain.layout.cache.PageBoundaryCache
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PromotionResult
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult
import com.starpiece.docunote.domain.layout.model.VerticalDirection
import com.starpiece.docunote.domain.layout.model.VisualLineNeighbor
import com.starpiece.docunote.domain.layout.model.VisualLineBounds

/**
 * Page-First Domain Model 의 LayoutEngine 표준 구현.
 *
 * # 책임 영역
 *
 * LayoutEngine Spec §3 ~ §6 + §12 의 알고리즘을 entity 위에서 직접 구현한다:
 *   - **A**: Layout 계산 (TextFlow → Page Layout — §3)
 *   - **B**: EphemeralPage 자동 생성 (Auto-Creation — §4)
 *   - **C**: EphemeralPage 자동 소멸 (Auto-Disposal — §5)
 *   - **D**: Reflow (§6)
 *   - **J**: PermanentPage 별 흐름 격리 (I-FP5 자연 보장 — §6.4)
 *   - **K**: 3-tier LRU 캐시 (§12)
 *
 * 책임 E / F / G / H (격상 / Split / Merge / Hit Test / cursor query) 는 [LayoutEngine] 인터페이스의
 * default body 정책으로 노출되며, 본 클래스가 완전한 override 본문을 보유한다.
 *
 * # 책임 A — Layout 계산
 *
 * LayoutEngine Spec §3 의 Layout 계산 알고리즘을 구현한다:
 *   - [computeContentArea] — pageSettings → contentArea (margins 적용)
 *   - [getLineLayout] — Tier 1 (lineLayout) 캐시 hit / miss + ILineBreaker 위임
 *   - [computeFitRange] — char-level boundary 검출 (spec §3.4)
 *   - [getBoundaryMetric] — Tier 3 (boundaryMetric) 조회
 *
 * # 책임 B / C — Auto-Creation / Auto-Disposal
 *
 * LayoutEngine Spec §4 (Auto-Creation) + §5 (Auto-Disposal) 의 알고리즘을 char-level
 * FlowRange 단위로 구현한다:
 *   - [layoutDocument] — Auto-Creation / Auto-Disposal 통합 + 새 Document 반환 (immutable
 *     copy-on-write 패턴)
 *   - [autoCreateForPermanentPage] — spec §4.2 의 알고리즘 (내부 helper, Reflow 가 재사용)
 *   - [autoDisposeForPermanentPage] — spec §5.2 의 알고리즘 (내부 helper, Reflow 가 재사용)
 *   - [computeFitRangeForViewport] — spec §4.2 의 viewport 한정 fit 검출 (단일 EphemeralPage
 *     viewport 에 들어가는 char range 산출, [computeFitRange] 가 시작 offset 0 특수형으로
 *     위임하는 단일 fit 산식)
 *   - I-LE1 단조 증가 invariant 검증 (cascading 무한 루프 차단, spec §4.4)
 *
 * # 책임 D / J — Reflow / 흐름 격리
 *
 * LayoutEngine Spec §6 (Reflow) + §6.4 (PermanentPage 흐름 격리 — I-FP5) 의 알고리즘을
 * char-level FlowRange 단위로 구현한다:
 *   - [applyTextFlowChange] — spec §6.2 Reflow 4-step orchestration (책임 D)
 *     + spec §6.4 I-FP5 흐름 격리 (책임 J) — `changedPermanentPageIds` 안 PermanentPage 만
 *     순회, 다른 PermanentPage 인스턴스/캐시 영향 0
 *   - [invalidateLineLayoutForParagraphs] — Tier 1 (lineLayout) 캐시 paragraph-level 무효화
 *   - helper [autoCreateForPermanentPage] / [autoDisposeForPermanentPage] 재사용
 *
 * # 책임 K — 3-tier LRU 캐시
 *
 * LayoutEngine Spec §12 (캐싱 정책) + §13.2 (LayoutCacheConfig) 의 3-tier LRU 캐시를
 * 구현한다:
 *   - **Tier 1** (Paragraph lineLayout) — [LineLayoutCache] (capacity = `cacheConfig.maxLineLayoutEntries`,
 *     spec default 2,000). 키: `(ParagraphId, contentWidthEmu, contentHash)`.
 *   - **Tier 2** (Run baseline) — **본 클래스 자체 캐시 보유 X** (spec §12.2 정합).
 *     `ITextMeasurement` 구현체 (Presentation Layer 의 `AndroidTextMeasurement` /
 *     `PaintPool` / `FontMetrics`) 가 자체 캐시 관리. 본 클래스는 매 호출마다
 *     `textMeasurement.getBaselineOffset(format)` / `getTextHeight(format)` 위임만 수행.
 *   - **Tier 3** (Page boundary metric) — [PageBoundaryCache] (capacity =
 *     `cacheConfig.maxBoundaryMetricEntries`, spec default 500). 키: `PageId`.
 *
 * # 캐시 무효화 정책 (spec §3.4.2 규칙 3 / §12.4)
 *
 * Tier 3 는 조회 시 산출 원본 자기 검증(`boundaryMetricCache.getFresh` — 산출 원본 `TextFlow`
 * identity + `contentArea` 동등 대조, [ensurePageBoundaryMetric])이 정합을 보장한다 —
 * PermanentPage 의 `flow` 변경이 그 자체로 stale 을 만들어 다음 조회가 동기 재산출한다.
 * [invalidatePageBoundaryFor] 는 그 재산출 시점을 앞당기는 선택적 조기 evict 다.
 *
 * | 트리거 | Tier 1 | Tier 2 | Tier 3 |
 * |--------|:------:|:------:|:------:|
 * | paragraph.runs / paragraph.format 변경 | [invalidateLineLayoutForParagraphs] | (위임) | 조회 시 자기 검증 (선택적 조기 evict: [invalidatePageBoundaryFor]) |
 * | pageSettings 변경 | [invalidateLineLayoutForParagraphs] (해당 PermanentPage 의 모든 paragraph) | (위임) | 조회 시 자기 검증 (선택적 조기 evict: [invalidatePageBoundaryFor] 해당 PageId + 자식) |
 * | flowRange 변경 (EphemeralPage) | - | - | [invalidatePageBoundaryFor] 호출은 실질 no-op(EphemeralPage 는 Tier 3 entry 를 갖지 않음) — 표시 경계 정합은 조회 시 경계 스냅(spec §3.4.2 규칙 1·2)이 성립 |
 * | 측정 정준 DPI 상수 또는 폰트 자산 변경 (스택 재구성 사건) | [invalidateAllCaches] | (위임 측 정책) | [invalidateAllCaches] |
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. [textMeasurement] / [lineBreaker] 는 Domain Layer interface
 * (Presentation Layer 가 구현체 주입 — DI 정합).
 *
 * @property textMeasurement 텍스트 폭/높이 측정 interface
 * @property lineBreaker 줄 바꿈 계산 interface
 * @property cacheConfig 3-tier LRU 캐시 entry 한도 설정 (default: LayoutEngine Spec §13.2 — Tier 1
 *                      2,000 / Tier 2 200 (정보적 — PaintPool 위임) / Tier 3 500).
 * @property logger 이음매 불일치([detectSeamMismatch] — spec §3.4.2 규칙 3, I-LE3) 관측 채널.
 *                  default [NoOpLogger] — 기존 조립 지점(테스트 전량 + PDF·썸네일 렌더 스택 조립)은
 *                  명명 인자만 써서 기본 [NoOpLogger] 로 남고, 화면 조립(Presentation DI —
 *                  ViewModelModule.kt:211)만 실 [Logger] 를 주입한다 — PDF·썸네일 경로의 감지는
 *                  의도적으로 무음이다.
 *
 * @see LayoutEngine
 * @see ITextMeasurement
 * @see ILineBreaker
 * @see LayoutCacheConfig
 * @see LineLayoutCache
 * @see PageBoundaryCache
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine Spec</a>
 */
class LayoutEngineImpl(
    private val textMeasurement: ITextMeasurement,
    private val lineBreaker: ILineBreaker,
    private val cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default(),
    private val logger: Logger = NoOpLogger
) : LayoutEngine {

    // ===== 3-tier LRU 캐시 (책임 K) =====

    /**
     * Tier 1 (Paragraph lineLayout) LRU 캐시 — LayoutEngine Spec §12.1 / §13.2.
     *
     * 키: `(ParagraphId, contentWidthEmu, contentHash)` ([LineLayoutCache.Key]).
     * 값: [ParagraphLineLayout].
     * Capacity: [cacheConfig].`maxLineLayoutEntries` (spec default 2,000).
     *
     * # 무효화 트리거 (spec §12.4)
     *
     * | 트리거 | 적용 |
     * |--------|------|
     * | paragraph.runs / paragraph.format 변경 | [invalidateLineLayoutForParagraphs] (paragraphId 매칭 evict) |
     * | pageSettings 변경 | [invalidateLineLayoutForParagraphs] (해당 PermanentPage 의 모든 paragraphId 전달) |
     * | 측정 정준 DPI 상수 또는 폰트 자산 변경 (스택 재구성 사건) | [invalidateAllCaches] (전체 evict) |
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
     * Tier 3 (Page boundary metric) LRU 캐시 — LayoutEngine Spec §3.4.2 규칙 3 / §12.3 / §13.2.
     *
     * 키: [PageId]. 값: [PageBoundaryMetric] (contentArea + lastFitParaIndex/CharInPara +
     * paragraphTopOffsets) + entry provenance(산출 원본 `TextFlow` 참조).
     * Capacity: [cacheConfig].`maxBoundaryMetricEntries` (spec default 500).
     *
     * # 산출 원본 자기 검증
     *
     * [ensurePageBoundaryMetric] 이 유일한 **재산출 유발** 소비 경로다 — `boundaryMetricCache.getFresh`
     * 로 질의 페이지의 `flow` identity + `contentArea` 를 대조해 일치할 때만 캐시 값을 신뢰하고,
     * 그 외에는 [computeAndCachePermanentPageLayout] 으로 동기 재산출한다. [detectSeamMismatch] 도
     * `getFresh` 를 조회하지만 재산출을 유발하지 않는 비강제 peek(miss 시 즉시 skip)이다. 이 자기 검증이
     * 무효화 규율에 기대지 않고 정합을 보장하므로, 아래 트리거의 [invalidatePageBoundaryFor] 는
     * 재산출 시점을 앞당기는 선택적 조기 evict 다(flowRange 변경 트리거만 예외 — EphemeralPage 는
     * Tier 3 entry 자체가 없다).
     *
     * # 무효화 트리거 (spec §12.4)
     *
     * | 트리거 | 적용 |
     * |--------|------|
     * | pageSettings 변경 | 조회 시 자기 검증 (선택적 조기 evict: [invalidatePageBoundaryFor] 해당 PageId + 자식) |
     * | flow.paragraphs 변경 (PermanentPage) | 조회 시 자기 검증 (선택적 조기 evict: [invalidatePageBoundaryFor] 해당 PermanentPageId + 자식) |
     * | flowRange 변경 (EphemeralPage) | 무효화 대상 없음 — [invalidatePageBoundaryFor] 호출은 실질 no-op(EphemeralPage 는 Tier 3 entry 를 갖지 않음). 표시 경계 정합은 조회 시 경계 스냅(spec §3.4.2 규칙 1·2)이 성립 |
     * | 측정 정준 DPI 상수 또는 폰트 자산 변경 (스택 재구성 사건) | [invalidateAllCaches] (전체 evict) |
     */
    private val boundaryMetricCache: PageBoundaryCache = PageBoundaryCache(
        maxEntries = cacheConfig.maxBoundaryMetricEntries
    )

    /**
     * [detectSeamMismatch] 채록 억제(R16) — 부모 [PageId] 별 마지막으로 채록한
     * `(parentEnd, childStart)` 스냅 튜플 조합.
     *
     * 감지 지점은 프레임마다·부모마다 지나는 경로라, 격자 발산이 지속되면 같은 불일치가 매
     * 프레임 재채록돼 프레임 예산을 해친다. 조합이 이전 채록과 같으면 재채록하지 않는다 — 튜플
     * 조합이 바뀔 때만(상태 변화 시점마다) 다시 1건 남긴다. [invalidateAllCaches] /
     * [invalidatePageBoundaryFor] 가 대응 항목을 함께 초기화한다.
     */
    private val seamMismatchLastLogged: MutableMap<PageId, Pair<Pair<Int, Int>, Pair<Int, Int>>> =
        mutableMapOf()

    // ===== Tier 2 (Run baseline) — 본 클래스 자체 캐시 보유 X =====

    /**
     * **Tier 2 (Run baseline) 위임 명시** — LayoutEngine Spec §12.2 정합.
     *
     * Run baseline / 텍스트 높이 캐시는 **LayoutEngine 자체가 보유하지 않습니다**.
     * [textMeasurement] 구현체 (Presentation Layer 의 `AndroidTextMeasurement` /
     * `PaintPool` / `FontMetrics`) 가 자체 정책으로 캐시 관리:
     *   - 키: `TextFormat` hash
     *   - 값: `getBaselineOffset(format)` / `getTextHeight(format)` 결과
     *     (Android `Paint.getFontMetrics()` 비용 회피)
     *   - 무효화: `ITextMeasurement` 구현체 자체의 정책 — 폰트 자산 또는 측정 정준 DPI 상수
     *     변경 시. LayoutEngine 측은 별도 무효화 액션 불필요.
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

    // ===== 책임 A (Layout 계산 + boundary 검출 char-level) =====

    /**
     * LayoutEngine Spec §3.1 — `contentArea` 산출.
     *
     * `pageSettings.pageSize - margins` 의 직사각형을 Page-local EMU 좌표 [RectEMU] 로 반환한다.
     *
     * [com.starpiece.docunote.domain.document.model.PageSize] / [com.starpiece.docunote.domain.document.model.PageMargins]
     * 의 EMU 값과 [RectEMU] 의 네 좌표는 모두 [Long] — Custom 페이지를 포함한 임의 치수를
     * narrowing 손실 없이 그대로 전달한다.
     *
     * @param pageSettings Page 의 설정 (pageSize + margins)
     * @return contentArea (Page-local EMU)
     */
    override fun computeContentArea(pageSettings: PageSettings): RectEMU {
        // RectEMU(Long) cascade — PageMargins/PageSize는 이미 Long, .toInt() narrow 제거
        val left = pageSettings.margins.left
        val top = pageSettings.margins.top
        val right = pageSettings.pageSize.widthEmu - pageSettings.margins.right
        val bottom = pageSettings.pageSize.heightEmu - pageSettings.margins.bottom
        return RectEMU(left = left, top = top, right = right, bottom = bottom)
    }

    /**
     * LayoutEngine Spec §3 + §4 + §5 — 문서 전체 layout 계산 + Auto-Creation + Auto-Disposal.
     *
     * 자식 EphemeralPage chain 을 적극 갱신한 새 [Document] 를 immutable copy-on-write 로 반환한다.
     *
     * # 처리
     *
     * 1. Document.pages 안 모든 PermanentPage 순회
     * 2. 각 PermanentPage P 마다:
     *    a. contentArea 산출 ([computeContentArea]) + line layout / boundary metric 캐시 갱신
     *       ([computeAndCachePermanentPageLayout])
     *    b. Auto-Creation ([autoCreateForPermanentPage]) — boundary 초과분이 있으면 자식
     *       EphemeralPage chain 신규 생성 (cascading + I-LE1 단조 증가 검증)
     *    c. Auto-Disposal ([autoDisposeForPermanentPage]) — 빈 char range 자식 제거
     * 3. PermanentPage 별 흐름 격리 (I-FP5) — 한 PermanentPage 의 Auto-Creation/Disposal 이
     *    다른 PermanentPage 영향 0. 본 메서드는 단순 순차 순회로 자연 보장.
     * 4. 모든 PermanentPage 처리 후 갱신된 [Document] 반환 (입력과 다른 인스턴스)
     *
     * # immutable copy-on-write 패턴
     *
     * Document / PermanentPage / EphemeralPage 는 모두 `class` 정의 (data class 아님) 으로
     * `.copy()` 자동 생성 안 됨. 명시적 새 인스턴스 생성으로 갱신:
     *   - PermanentPage: 새 PermanentPage 인스턴스 (id / pageSettings / overlays / flow 보존, ephemeralPageIds 갱신)
     *   - EphemeralPage: 새 EphemeralPage 인스턴스 (id / pageSettings / overlays 보존, flowRange 갱신)
     *   - Document: 새 Document 인스턴스 (id / metadata 보존, pages 갱신)
     *
     * # 전체 재계산 패턴
     *
     * 본 메서드는 *전체 재계산* 패턴 — 모든 PermanentPage 의 자식 chain 인스턴스를 폐기 후 새로
     * 생성한다. id 값은 [autoCreateForPermanentPage] 가 각 PermanentPage 의 기존 자식 chain
     * 순번을 재사용하므로 (reflow 간 id 안정성), 본 메서드를 반복 호출해도 chain 이 불변이면
     * 자식 id 배열도 불변이다.
     * Reflow ([applyTextFlowChange]) 가 incremental 갱신 (변경된 PermanentPage 만 cascading) 을
     * 담당하며, helper [autoCreateForPermanentPage] / [autoDisposeForPermanentPage] 를 재사용한다.
     *
     * @param document 입력 문서
     * @return Auto-Creation / Auto-Disposal 후 갱신된 [Document] (immutable copy-on-write)
     */
    override fun layoutDocument(document: Document): Document {
        // *전체 재계산* 패턴: 모든 PermanentPage 의 자식 chain 인스턴스를 폐기 후 새로 생성
        // (id 는 autoCreateForPermanentPage 가 순번 재사용 — 변경 없는 chain 은 id 도 불변).
        // pages 의 순회는 PermanentPage 만 대상으로 — 기존 EphemeralPage 들은 자식 chain 재계산
        // 결과로 자연스럽게 교체됨.
        var current = document
        for (page in document.pages) {
            if (page is PermanentPage) {
                // 1. line layout / boundary metric 캐시 갱신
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
     * LayoutEngine Spec §3.2 + §12.1 — paragraph 의 line layout 조회 (캐시 hit / miss 분기).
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
     * `lineBreaker.calculateLineLayout(paragraph, contentWidthEmu)` 호출.
     *
     * @param document 입력 문서 (paragraphId 검색용)
     * @param paragraphId 조회 대상 paragraph 식별자
     * @param contentWidthEmu 줄 바꿈 기준 너비 ([Long] EMU, 일반적으로 [computeContentArea]
     *                        결과의 width). interface + 내부 [getOrComputeLineLayout] /
     *                        [com.starpiece.docunote.domain.layout.ILineBreaker] /
     *                        [LineLayoutCache.Key.contentWidthEmu] 모두 Long 으로 처리.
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
     * LayoutEngine Spec §12.4 — Tier 1 + Tier 3 캐시 전체 evict.
     *
     * # 호출 시점
     *
     * - `ITextMeasurement` 구현체 변경 (측정 정준 DPI 상수 또는 폰트 자산 변경)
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
     * 호출자가 폰트 자산 또는 측정 정준 DPI 상수 변경으로 Tier 2 도 동기 evict 가 필요한 경우, 본 메서드 호출 직전 또는
     * 직후에 `textMeasurement.clearCache()` 등 [ITextMeasurement] 측 evict API 별도 호출.
     */
    override fun invalidateAllCaches() {
        lineLayoutCache.clear()
        boundaryMetricCache.clear()
        seamMismatchLastLogged.clear()
    }

    // ===== helper — 책임 A =====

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
        //    (-8 = C 정합): getOrComputeLineLayout /
        // LineLayoutCache.Key.contentWidthEmu / ILineBreaker.calculateLineLayout 모두 Long 격상으로
        // contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        val contentWidthEmu = contentArea.width
        val paragraphs = page.flow.paragraphs

        // paragraph 별 line layout 산출 + Tier 1 캐시 store
        // 동시에 paragraph 별 totalHeight + spaceBefore + spaceAfter 누적 합산
        // LayoutEngine Spec §3.3: paraHeightTotal = spaceBefore + totalHeight + spaceAfter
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
        // (PageBoundaryCache.removeEldestEntry 위임)
        boundaryMetricCache.put(
            pageId = page.id,
            metric = PageBoundaryMetric(
                pageId = page.id,
                contentArea = contentArea,
                lastFitParaIndex = lastFitParaIndex,
                lastFitCharInPara = lastFitCharInPara,
                paragraphTopOffsets = paragraphTopOffsets.toList()
            ),
            sourceFlow = page.flow
        )
    }

    /**
     * LayoutEngine Spec §3.4 — char-level boundary 검출.
     *
     * PermanentPage `P` 의 contentArea.height 안에 들어가는 char-level 위치
     * `(lastFitParaIndex, lastFitCharInPara)` 를 산출한다. [computeFitRangeForViewport] 에
     * `(startPara, startChar) = (0, 0)`, 상한 `(endPara, endChar) = (P.flow.paragraphs.size, 0)`
     * 로 위임한다 — PermanentPage 전체 fit 판정은 viewport fit 판정의 시작 offset 0 특수형이다
     * (fit 산식 1벌화, 두 산식이 spaceBefore/spaceAfter 취급에서 어긋나던 발산을 해소).
     *
     * # 산출 패턴 (위임된 실 거동)
     *
     * - paragraph 진입 시 spaceBefore 를 먼저 예산에서 소비한 후 줄 단위로 분배한다
     * - paragraph 통째 fit (그 예산 안에 모든 line 이 들어감) → spaceAfter 가산 후 다음
     *   paragraph 진행 — line 전부가 들어가지만 spaceAfter 만으로 boundary 를 넘는 문단도
     *   이 분기로 처리되어 `(i, 전체char)` 로 퇴화하지 않는다
     * - 시작 튜플(`paraIndex == startPara && charInParaCursor == startChar`)에서 첫 줄조차
     *   (spaceBefore 차감 후) 예산에 못 들어감 → **퇴화 구성**, §3.4 강제 1줄 배치로 첫 line 을
     *   강제 가산하고 whole/partial 판정으로 합류 → `(0, endCharOffset)` 또는 이어지는
     *   paragraph 로 전체 fit 시 `(1, 0)` 반환
     * - 시작 튜플이 아닌 상태(이미 다른 line 이 놓인 뒤)에서 첫 줄이 예산에 못 들어감 →
     *   `(i, 현재 char)` 반환 (다음 페이지로 넘김 — 강제 배치 대상이 아니다)
     * - paragraph 일부 line 만 fit → 들어가는 마지막 line 의 `endCharOffset` 으로 분할 →
     *   `(i, endCharOffset)` 반환
     * - 모든 paragraph fit → `(P.flow.paragraphs.size, 0)` 반환 (boundary 만족)
     * - `lines` 가 빈 문단은 spaceBefore·spaceAfter 만 예산에 가산하고 예산 초과와 무관하게
     *   다음 paragraph 로 진행한다 (구 본문의 `(i, 0)` 반환과 다르다 — 위임의 자연 귀결로 수용된
     *   divergence, 되돌리지 않는다)
     *
     * # spaceBefore / spaceAfter 처리
     *
     * LayoutEngine Spec §3.4: `paraHeightTotal = spaceBefore + totalHeight + spaceAfter`.
     * spaceBefore 는 paragraph 진입 시 줄 단위 예산에서 즉시 차감되므로(부분 fit 라인 수 판정에
     * 반영), spaceAfter 는 paragraph 의 line 전부가 fit 했을 때만 다음 paragraph 진행 전에
     * 가산된다.
     *
     * @param page PermanentPage
     * @param contentArea Page-local contentArea (margins 적용 후)
     * @return `(lastFitParaIndex, lastFitCharInPara)` — fit 영역 마지막 paragraph index +
     *         paragraph 안 char offset (exclusive)
     */
    private fun computeFitRange(
        page: PermanentPage,
        contentArea: RectEMU
    ): Pair<Int, Int> = computeFitRangeForViewport(
        paragraphs = page.flow.paragraphs,
        startPara = 0,
        startChar = 0,
        endPara = page.flow.paragraphs.size,
        endChar = 0,
        contentArea = contentArea
    )

    /**
     * Tier 1 (lineLayout) LRU 캐시 조회 / 산출 / store.
     *
     * 1. [LineLayoutCache.Key] (paragraphId × contentWidthEmu × contentHash) 으로 hit 확인
     * 2. miss 시 [lineBreaker.calculateLineLayout] 호출.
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
            contentHash = lineLayoutContentHash(paragraph)
        )
        lineLayoutCache.get(key)?.let { return it }
        val computed = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu)
        lineLayoutCache.put(key, computed)
        return computed
    }

    /**
     * [LineLayoutCache.Key.contentHash] 조립 — line-layout 에 영향하는 paragraph 콘텐츠의 구조 해시.
     *
     * paragraph 의 line 분할 결과에 영향하는 모든 입력을 망라한다:
     *   - `paragraph.format` — `ParagraphFormat` 전체 해시 (lineSpacing / leftIndent /
     *     firstLineIndent 등 line-break 폭·높이에 영향하는 필드를 subsume).
     *   - 각 `run.text` + `run.format` — 텍스트 내용과 서식 (폭 측정에 영향).
     *
     * `run.id` 는 식별자로 line-layout 무영향이므로 미포함 (undo 는 동일 콘텐츠 복원 —
     * id 가 아닌 콘텐츠 identity 로 stale 여부를 판정). 31-base 다항 combine 은 JVM 표준
     * (`String.hashCode` / data class `hashCode`) 패턴.
     *
     * # 해시 조립 SSoT
     *
     * 콘텐츠-aware 캐시 키의 커버 범위는 본 helper 가 유일 권위이며,
     * [LineLayoutCache.Key.contentHash] KDoc 은 이를 지시만 한다 (재서술 금지 — DRY).
     *
     * # 입력 완전성 (forward guard)
     *
     * 캐시의 stale 방지는 (1) 본 helper 가 line-layout 영향 입력을 모두 망라하고 (2) 서로 다른
     * 콘텐츠가 동일 32-bit 해시로 충돌하지 않는다는 두 전제에 확률적으로 의존한다. (2) 는 ~2^-32
     * 확률로만 깨지므로 표준 해시 캐시 관행상 무시 가능하나, (1) 은 결정론적 전제여서 반드시
     * 유지돼야 한다. 現 도메인 모델에서 [Paragraph] 는 `runs` + `format` 만 보유하고, 손글씨 /
     * 도형 / 이미지는 page-level `PageElement` 로 정의되어 line-layout 을 미경유하므로 (1) 이
     * 성립한다. 향후 [Paragraph] 에 inline element (수식 / inline image 등) 가 추가되면 본 해시
     * 입력 도메인을 반드시 재검토해야 한다 — 미검토 시 해시가 조용히 불완전해져 stale 렌더가
     * 재발한다.
     *
     * @param paragraph 해시 대상 paragraph
     * @return line-layout 영향 콘텐츠 (runs + format) 의 32-bit 구조 해시
     */
    private fun lineLayoutContentHash(paragraph: Paragraph): Int {
        var h = paragraph.format.hashCode()
        for (run in paragraph.runs) {
            h = 31 * h + run.text.hashCode()
            h = 31 * h + run.format.hashCode()
        }
        return h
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
     * PageId 의 boundary metric 무검증 조회 — 테스트 seam.
     *
     * production 소비 조회는 [ensurePageBoundaryMetric](`getFresh`) 하나다. 본 메서드는
     * [PageBoundaryCache.get] 무검증 peek 위임이라 산출 원본 정합을 보장하지 않으며, 세대 간
     * stale 관측 가드가 그 성질을 이용한다. 외부 노출 인터페이스에는 없으므로 internal 로 둔다.
     *
     * @param pageId 조회 대상 PageId
     * @return [PageBoundaryMetric] (캐시 hit) 또는 null (캐시 miss — [layoutDocument] 미호출)
     */
    @Suppress("unused")
    internal fun getBoundaryMetric(pageId: PageId): PageBoundaryMetric? =
        boundaryMetricCache.get(pageId)

    // ===== helper — 책임 B (Auto-Creation) =====

    /**
     * LayoutEngine Spec §4.2 — PermanentPage `P` 의 boundary 초과분을 자식 EphemeralPage chain 으로
     * 자동 생성 (char range 단위, cascading + I-LE1 단조 증가 검증).
     *
     * # 알고리즘 (의사코드 → 본 구현)
     *
     * ```
     * 1. (lastFitParaIndex, lastFitCharInPara) = computeFitRange(P, contentArea)  //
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
     * [computeFitRangeForViewport] 는 contentArea 가 첫 line 조차 못 담는 퇴화 구성에서도
     * 시작 위치의 첫 line 을 강제로 배치해 진행을 보장한다 (layout-engine Spec §3.4 "퇴화
     * 구성 — 강제 1줄 배치" 계약). 이 검증은 그 보장이 깨지는 경우 — [ILineBreaker] 가
     * 진행 없는 line (`endCharOffset` 이 시작 위치와 동일) 을 반환하는 결함 상황 — 만을
     * 막는 방어선으로 남는다.
     *
     * # I-FP5 흐름 격리 (spec §6.4)
     *
     * 본 메서드는 인자 PermanentPage `P` 의 자식 chain 만 갱신. Document.pages 의 다른
     * PermanentPage 들은 instance 그대로 보존 — 다른 PermanentPage 의 흐름 영향 0.
     *
     * # immutable copy-on-write
     *
     * - 새 PermanentPage 인스턴스 (id / pageSettings / overlays / flow 보존, ephemeralPageIds 갱신)
     * - 새 EphemeralPage 인스턴스들 (id 는 인자 [page] 의 기존 자식 chain 순번을 재사용하고,
     *   chain 증가분만 새 PageId 발급 — reflow 간 id 안정성, layout-engine spec §4.2 /
     *   Domain Model spec §4.3)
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
            // 기존 자식 chain 이 있으면 폐기 (전체 재계산 패턴) — 신규 자식 chain 길이 0 이라
            // 재사용 pool 자체가 없다. 기존 자식 id 전량 소멸 (replacePermanentPage skipEnd).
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

        // id 순번 재사용 (reflow 간 안정성 — layout-engine spec §4.2 / Domain Model spec §4.3,
        // ADR-0025): 새 chain 의 i 번째 자식 id 는 인자 [page] 의 기존 자식
        // chain(page.ephemeralPageIds) i 번째 id 를 그대로 쓴다. pool 을 넘어서는 증가분만
        // [PageId.generate] 로 신규 발급한다. pool 순서는
        // page.ephemeralPageIds 선언 순서(= Document.pages 안 등장 순서, I-D4) 이므로 같은 입력
        // → 같은 id 배열 (결정론). chain 감소 시 pool 말미 잉여 id 는 [replacePermanentPage] 의
        // skipEnd 전량 교체로 문서에서 소멸하며 이후 reflow 의 pool 에 재등장하지 않는다 — 부활 없음.
        val reusePool: List<PageId> = page.ephemeralPageIds
        var reuseCursor = 0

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

            val newId = if (reuseCursor < reusePool.size) reusePool[reuseCursor] else PageId.generate()
            reuseCursor++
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

    // ===== helper — 책임 C (Auto-Disposal) =====

    /**
     * LayoutEngine Spec §5.2 — PermanentPage `P` 의 자식 EphemeralPage 들 중 빈 char range
     * (`(start) == (end)` 사전적 동등) 자동 제거 (빈 char range 트리거).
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
     * 자연 정리하므로, 본 메서드는 *안전망* 역할 — Reflow 의 incremental 갱신 시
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
            // 트리거: (startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)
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

    // ===== helper — 내부 유틸 (Document / Page 갱신, viewport fit) =====

    /**
     * 새 PermanentPage 인스턴스 — id / pageSettings / overlays / flow 보존, ephemeralPageIds 만 갱신.
     *
     * PermanentPage 가 `data class` 가 아닌 `class` 이므로 `.copy()` 자동 생성 안 됨.
     * Auto-Creation / Auto-Disposal 이 P.ephemeralPageIds 만 갱신하는 패턴을
     * 표준화한다 (Reflow 도 재사용).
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
     * 부터 다른 PermanentPage 직전까지) 은 모두 제거 (전체 재계산 패턴 — **인스턴스**는 매번
     * 새로 생성한다. **id 값**은 호출자([autoCreateForPermanentPage])가 pool 순번 재사용으로
     * 넘긴 값이 그대로 실리므로, pool 을 넘는 잉여 구 id 만 본 교체로 소멸한다).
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
        // 산출 — *전체 재계산* 패턴은 기존 자식 chain 을 모두 폐기.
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
     * LayoutEngine Spec §4.2 — viewport 한정 fit 검출.
     *
     * 두 진입점(전체 fit — [computeFitRange] · viewport fit — 본 helper)이 공유하는 단일 fit
     * 산식이다. 본 helper 는 **시작점 `(startPara, startChar)` 부터** 단일 EphemeralPage
     * viewport (height = `contentArea.height`) 안에 들어가는 char range 를 검출하여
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
     *      accumulatedHeight += fmt.spaceBefore  // paragraph 진입 시 즉시 소비
     *      if lineLayout.lines.isEmpty():
     *          → accumulatedHeight += fmt.spaceAfter; 다음 paragraph 로 무조건 전진
     *      // paragraph 안 시작 line 검색 — paraIndex == startPara 이면 startChar 를 line 경계로 스냅
     *      startLineIdx = if paraIndex == startPara && startChar > 0
     *          → lineLayout 의 findLineBoundaryIndex 로 startChar 스냅 또는 0
     *      if startLineIdx >= lineLayout.lines.size:  // 말미 경계
     *          → accumulatedHeight -= fmt.spaceBefore; 다음 paragraph 로 전진 (기여 0)
     *      for lineIdx in startLineIdx until lineLayout.lines.size:
     *          if accumulatedHeight + line.lineHeight > contentArea.height:
     *              if 한 줄도 못 들어갔고 (paraIndex, charInParaCursor) == (startPara, startChar):
     *                  → **퇴화 구성**, lines[startLineIdx] 를 강제 가산(§3.4 강제 1줄 배치)한
     *                  뒤 whole/partial 판정으로 합류 (아래 두 반환 중 하나로 귀결)
     *              else:
     *                  → return (paraIndex, charInParaCursor) (다음 페이지로 넘김)
     *              → return (paraIndex, lineLayout.lines[lineIdx-1 또는 startLineIdx-1].endCharOffset)
     *              (들어가는 마지막 line 의 endCharOffset)
     *          accumulatedHeight += line.lineHeight
     *      // paragraph 통째 fit → spaceAfter 가산 후 다음 paragraph (paragraph 안 startChar 이후
     *      // 모든 line fit 도 이 분기)
     * 3. 모든 paragraph 가 endPara 까지 fit → return (endPara, endChar) (상한 도달)
     * ```
     *
     * # paragraph 안 시작 line 처리
     *
     * `paraIndex == startPara && startChar > 0` 인 경우, `startChar` 를
     * [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout.findLineBoundaryIndex] 로
     * 이 격자의 line 경계에 스냅한 index 부터 분배한다. 스냅 결과가 `lines.size`(말미 경계)이면
     * 이 문단은 이 viewport 에 기여 0 이다.
     *
     * # ParagraphFormat.spaceBefore / spaceAfter
     *
     * spec §3.4: `paraHeightTotal = spaceBefore + totalHeight + spaceAfter`. 실 거동은 이 합산을
     * 한 번에 산출하지 않고 진행 중 분할 소비한다 — spaceBefore 는 paragraph 진입 즉시 예산에
     * 가산, spaceAfter 는 paragraph 의 line 전부가 fit(whole fit)했을 때만 가산. 빈 lines
     * 문단은 spaceBefore + spaceAfter 만 가산하고 예산 초과 여부와 무관하게 다음 paragraph 로
     * 전진한다. 말미 경계 문단(시작 line 스냅 결과가 `lines.size`)은 진입 시 가산한 `spaceBefore`
     * 를 되돌려 spacing 을 전혀 소비하지 않고 전진한다 — 표시 슬라이스의 EMPTY entry 가 spacing
     * 을 가산하지 않는 것과 대칭이다.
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
        //    (-8 = C 정합): getOrComputeLineLayout /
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
            // 표시 슬라이스 소비측(buildParagraphSliceEntries)과 동일한 char→line 경계 변환을
            // 써서 스냅한다 — LayoutEngine Spec §3.4.2 규칙 1.
            val startLineIdx = if (paraIndex == startPara && charInParaCursor > 0) {
                lineLayout.findLineBoundaryIndex(charInParaCursor)
            } else {
                0
            }

            if (startLineIdx >= lines.size) {
                // 말미 경계 — 이 문단은 이 viewport 에 기여 0. 표시 슬라이스의 EMPTY entry
                // 계약(§3.4.1·§13.5)과 대칭으로 spacing 을 소비하지 않는다: 진입 시 가산한
                // spaceBefore 를 되돌리고 다음 문단 선두로 전진한다 (LayoutEngine Spec §3.4.2
                // 규칙 1). 전진 후 튜플은 직전 튜플보다 사전적으로 크므로 I-LE1 을 해치지 않는다.
                accumulatedHeight -= fmt.spaceBefore
                paraIndex++
                charInParaCursor = 0
                continue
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
                if (paraIndex == startPara && charInParaCursor == startChar) {
                    // 퇴화 구성 — 페이지가 첫 line 조차 못 담아도 한 줄은 강제로 놓는다
                    // (폭 축 AndroidLineBreaker 의 강제 1문자 배치와 대칭 — layout-engine
                    // Spec §3.4 "퇴화 구성 — 강제 1줄 배치" 계약). 진행이 보장되므로 I-LE1 은
                    // breaker 가 진행 없는 line 을 낼 때만 남는 방어선이다.
                    lastFitLineIdx = startLineIdx
                    accumulatedHeight += lines[startLineIdx].lineHeight
                } else {
                    // 이 viewport 에 이미 다른 paragraph/line 이 놓여 있으면 강제하지 않고
                    // 현재 위치 그대로 반환 — 현행대로 다음 페이지로 넘긴다.
                    return Pair(paraIndex, charInParaCursor)
                }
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
     *  Auto-Creation 의 cascading + I-LE1 검증 + viewport 상한 검사에서 사용.
     */
    private fun compareTuple(aPara: Int, aChar: Int, bPara: Int, bChar: Int): Int {
        if (aPara != bPara) return aPara.compareTo(bPara)
        return aChar.compareTo(bChar)
    }

    // ===== 책임 D (Reflow) + 책임 J (PermanentPage 흐름 격리 I-FP5) =====

    /**
     * LayoutEngine Spec §6.2 Reflow 4-step + §6.4 PermanentPage 흐름 격리 (I-FP5).
     *
     * # 알고리즘 (4-step orchestration)
     *
     * spec §6.2 의 Reflow 4-step 을 [changedPermanentPageIds] 안 각 PermanentPage 마다 순차 적용한다:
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
     *   // Step 3: Auto-Creation — char-level cascading + I-LE1 검증 (helper 재사용)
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
     * [autoCreateForPermanentPage] 는 **전체 재계산 패턴** — 기존 자식 EphemeralPage chain 을
     * 모두 폐기 후 새로 생성한다. spec §6.2 의 의사코드는 Auto-Create 직후 Auto-Dispose
     * (잉여 정리) 패턴이지만, *전체 재계산 패턴* 에서는 Auto-Create 결과로 빈 chunk 가 생성될
     * 가능성 자체가 거의 없다 (computeFitRangeForViewport 가 strict 단조 증가 → I-LE1 검증).
     *
     * 다음 사유로 **dispose-first → create-after** 순서를 적용한다:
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
     * # cascading reflow 단조 증가 검증 (I-LE1)
     *
     * 본 메서드 자체는 cascading 검증 코드가 없다. [autoCreateForPermanentPage] 안에 이미
     * I-LE1 검증 (`compareTuple <= 0` 시 `DomainInvariantViolation("...", "I-LE1")` throw)
     * 이 포함되어 있어 본 메서드는 호출만 수행하며, 비정상 case 시 throw 가 본 메서드 호출
     * stack 으로 자연 전파된다.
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
     * [autoCreateForPermanentPage] / [autoDisposeForPermanentPage] 의 immutable copy-on-write
     * 패턴이 그대로 cascading 되며, 본 메서드는 새 [Document] 인스턴스를 반환한다.
     *
     * @param document 입력 문서
     * @param changedPermanentPageIds reflow 대상 PermanentPage 식별자 set (I-FP5 격리 — 본
     *                                set 안 PermanentPage 만 처리)
     * @param invalidatedParagraphIds Tier 1 lineLayout 캐시 무효화 대상 paragraph 식별자 set
     *                                (default: empty — 캐시 무효화 0)
     * @return reflow 후 갱신된 [Document] (immutable copy-on-write)
     * @throws com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
     *         I-LE1 cascading 단조 증가 위반 시 ([autoCreateForPermanentPage] 가 throw)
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

            // Step 2: Auto-Disposal — 빈 char range 자식 제거 (helper)
            current = autoDisposeForPermanentPage(current, page)

            // Step 3: Auto-Creation — char-level cascading + I-LE1 검증 (helper)
            // dispose 후 P 인스턴스가 변경된 경우 동일 PageId 로 재조회 (immutable copy-on-write
            // 패턴으로 새 인스턴스가 생성됨).
            val refreshed = current.pages.firstOrNull { it.id == pageId } as? PermanentPage
                ?: page
            current = autoCreateForPermanentPage(current, refreshed)

            // Step 4: boundary metric 캐시 갱신 (PageId 별 — Tier 3)
            // Auto-Creation 결과의 P 인스턴스 (자식 chain 갱신 후) 에 대해 재산출 + Tier 3 store.
            // computeAndCachePermanentPageLayout 는 P 의 자체 contentArea / paragraphTopOffsets /
            // (lastFitParaIndex, lastFitCharInPara) 만 산출한다. 자식 EphemeralPage 들의 boundary
            // metric 은 현재 산출하지 않으며, Tier 3 cache 는 PermanentPage entry 만 store 한다.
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
     * 본 helper 는 [LineLayoutCache.invalidateForParagraphs] 에 위임한다. paragraphId 매칭
     * entry 를 모든 contentWidthEmu / contentHash 차원에서 일괄 evict 한다.
     *
     * # idempotent
     *
     * 동일 paragraphId 를 두 번 호출해도 결과가 동일하므로 Reflow 4-step 안 호출이 안전하다.
     *
     * @param paragraphIds 무효화 대상 paragraph 식별자 set
     */
    internal fun invalidateLineLayoutForParagraphs(paragraphIds: Set<ParagraphId>) {
        lineLayoutCache.invalidateForParagraphs(paragraphIds)
    }

    /**
     * Tier 3 (PageBoundaryMetric) LRU 캐시 PageId-level 무효화 — spec §12.4 무효화 매트릭스의
     * "flowRange 변경 (EphemeralPage)" 트리거 적용 helper.
     *
     * # 정합은 조회 시 자기 검증이 보장한다
     *
     * PermanentPage 의 `pageSettings` / `flow.paragraphs` 변경에 대해서는 본 메서드가 정합의
     * 필요조건이 아니다 — [ensurePageBoundaryMetric] 의 `boundaryMetricCache.getFresh` 가 매
     * 조회마다 산출 원본(`flow` identity + `contentArea`)을 대조해 stale entry 를 스스로
     * 재산출하므로(spec §3.4.2 규칙 3), 이 두 트리거에서 본 메서드는 그 재산출 시점을 앞당기는
     * **선택적 조기 evict** 다 — production 호출자는 0(ADR-0051 조건 1 대조상, 오검증 조기
     * 최적화 hook 으로 존치). EphemeralPage 의 `flowRange` 변경도 마찬가지다 — EphemeralPage 는
     * Tier 3 entry 를 갖지 않으므로(put 은 [computeAndCachePermanentPageLayout] 단일 지점 —
     * PermanentPage 만) 해당 PageId evict 는 실질 no-op 이며, 본 메서드는 Tier 3 에 대해 어느
     * 트리거에서도 정합의 필요조건이 아니다. EphemeralPage 의 표시 경계 정합은 조회 시 경계
     * 스냅(spec §3.4.2 규칙 1·2)이 성립시킨다.
     *
     * # 위임
     *
     * [PageBoundaryCache.invalidateForPages] 위임. 단순 PageId 매칭 evict.
     *
     * # idempotent
     *
     * 동일 PageId 를 두 번 호출해도 결과 동일.
     *
     * @param pageIds 무효화 대상 PageId set (PermanentPage / EphemeralPage 모두 포함 가능)
     */
    internal fun invalidatePageBoundaryFor(pageIds: Set<PageId>) {
        boundaryMetricCache.invalidateForPages(pageIds)
        seamMismatchLastLogged.keys.removeAll(pageIds)
    }

    // ===== paragraph split helper (E 격상 6-step 의 Step 1) =====

    /**
     * LayoutEngine Spec §7.2 Step 1 — `flowRange` 가 가리키는 char range 를 `paragraphs` 에서
     * 추출하면서 (필요 시) paragraph 를 split.
     *
     * # 책임
     *
     * 부모 PermanentPage `parentPermanent` 의 `flow.paragraphs` 에서
     * `ephemeralPage.flowRange` (4-tuple `(startParaIndex, startCharInPara, endParaIndex,
     * endCharInPara)`) 가 가리키는 char range 를 추출하여 격상 후의 새 PermanentPage
     * (spec 의 E') 의 `flow.paragraphs` 후보를 산출한다. 동시에 격상 후의 부모 PermanentPage
     * (spec 의 updated P) 의 `flow.paragraphs` 후보 (잔여) 를 산출한다.
     *
     * # 두 케이스
     *
     * **Case A — 경계 정렬** (`startCharInPara == 0 && endCharInPara == 0`):
     *   paragraph 가 단일 페이지 안에 fit 한 일반 케이스. paragraph 인스턴스 그대로 분배 —
     *   split 0, 새 ParagraphId 발급 0, 새 RunId 발급 0. ParagraphFormat / Run 인스턴스 보존
     *   (immutable copy 패턴, instance 동등 자연 보장).
     *
     * **Case B — paragraph split** (`startCharInPara > 0 || endCharInPara > 0`):
     *   paragraph 한 페이지 초과 케이스. start side / end side 의 paragraph 를 두 개로
     *   split 하여 char range 가 paragraph 경계로 재정렬. split 시 새 [ParagraphId.generate]
     *   를 발급한다. [splitRunsAtCharOffset] 가 Run 들의 split 을 처리한다 (Run 가로지름 시 새
     *   [RunId.generate], 경계 정렬 시 RunId 보존).
     *
     * # `startParaIndex == endParaIndex` 단일 paragraph 케이스
     *
     * 동일 paragraph 안에서 두 번 split (`(0, startCharInPara)` + `(startCharInPara,
     * endCharInPara)` + `(endCharInPara, paragraph 끝)`). 좌측 / 우측은 `forP` 에, 가운데는
     * `extracted` 에 분배. 새 ParagraphId 3 개 발급 (좌 / 가운데 / 우, 단 좌 또는 우가
     * empty paragraph 인 경우 발급 생략).
     *
     * # ParagraphFormat 복제 정책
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
     *   - third ([ParagraphSplitInfo]): split 메타정보 — production 경로는 사용하지 않으며,
     *     단위 테스트 검증 보조용이다.
     *
     * # 단위 테스트 분리
     *
     * 본 helper 의 단위 테스트는 `LayoutEngineImplParagraphSplitTest` 가 담당하며, promote 통합
     * 테스트와는 별개로 helper 자체의 Case A / Case B / surrogate pair 보정 / RunId 보존 정책을
     * 직접 검증한다.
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
                format = originalParagraph.format,        // 인스턴스 그대로 (immutable)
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
     * Run 들의 누적 text length 가 [charOffset] 을 가로지르는 지점에서 split.
     *
     * # 알고리즘
     *
     * 1. 누적 길이 `accumulatedTextLength` 추적 + 각 Run 분류:
     *    - `runEnd <= charOffset` → 완전히 좌측 (RunId 보존)
     *    - `runStart >= charOffset` → 완전히 우측 (RunId 보존)
     *    - `runStart < charOffset < runEnd` → Run 가로지름 → split (새 RunId 2 개 발급)
     * 2. Run 가로지름 시 [adjustForSurrogatePair] 로 surrogate pair 안전 보정
     * 3. split 결과 Run 들은 `paragraph.format` 의 Run 별 `format` 보존 (immutable share)
     *
     * # 경계 정렬 시 RunId 보존 정책
     *
     * Run 끝과 charOffset 이 정확히 일치하는 케이스 (예: 첫 Run 30 자 + charOffset == 30):
     *   - 첫 Run 은 `runEnd <= charOffset` (`30 <= 30`) → 좌측, RunId 보존
     *   - 두 번째 Run 은 `runStart >= charOffset` → 우측, RunId 보존
     * split 미발생 — 새 RunId 발급 0. 호출자 (`extractCharRangeWithParagraphSplit`) 가 새
     * Paragraph 를 만들 때 동일 Run 인스턴스를 두 paragraph 에 분배.
     *
     * # 경계 케이스
     *
     * - `charOffset == 0` → 길이 > 0 인 Run 은 전부 우측 (`runStart >= 0`); **선두 zero-length
     *   Run 은 첫 arm `runEnd <= charOffset` (`0 <= 0`) 으로 좌측**에 귀속된다 (RunId 보존).
     * - `charOffset == totalTextLength` → 모든 Run 은 `runEnd <= totalTextLength` 만족 → 좌측 전체
     *   (말미 zero-length Run 도 같은 첫 arm 으로 좌측에 귀속), 우측 빈 list (RunId 보존)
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
                // 완전히 좌측 — RunId 보존
                runEnd <= charOffset -> leftRuns.add(run)
                // 완전히 우측 — RunId 보존
                runStart >= charOffset -> rightRuns.add(run)
                // Run 가로지름 — split (새 RunId 2 개 발급)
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
     * surrogate pair 경계 안전 보정.
     *
     * UTF-16 surrogate pair 중간에서 split 되면 invalid String 이 생성됨 (high surrogate +
     * low surrogate 가 분리되어 reading 시 문자 깨짐). 본 helper 는 split 위치 직전 / 직후 두
     * char 가 surrogate pair 인지 검사하여, 그렇다면 split 위치를 **1 칸 후퇴** (`splitChar - 1`)
     * 시켜 surrogate pair 를 좌측 / 우측 중 한 쪽에 통째로 보존.
     *
     * # 보정 방향 (후퇴)
     *
     * - 후퇴 (`splitChar - 1`): split 위치가 surrogate pair 를 좌측에 포함시키지 않고 우측으로
     *   넘김 (또는 그 반대). 본 helper 는 후퇴를 채택한다.
     * - 전진 (`splitChar + 1`): 반대 방향. 본 helper 는 채택하지 않는다.
     * - 무시 (그대로): invalid String 생성 위험. 본 helper 는 채택하지 않는다.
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

    // ===== promote 6-step atomic transaction (책임 E) =====

    /**
     * LayoutEngine Spec §7.2 — EphemeralPage 를 PermanentPage 로 격상하는
     * **6-step atomic transaction**.
     *
     * # 책임
     *
     * 사용자 액션 (예: EphemeralPage 영역에 손글씨 추가, 도형 삽입, 이미지 삽입) 으로 식별되는
     * `ephemeralPageId` 의 EphemeralPage 를 PermanentPage 로 격상한다. 격상 트리거가 된 새
     * overlay element ([newOverlay]) 가 있으면 격상 후 새 PermanentPage 의 `overlays` 에
     * 포함된다 — [newOverlay] 는 선택 인자로, null 이면 overlay 없이 순수 구조 격상만 수행한다
     * (예: PermanentPage 삭제 시 EphemeralPage 자식을 승계시키는 경로).
     * **PageId 는 그대로 승계** 된다 (I-FP3, Domain Model Spec §5) — 외부 참조 (커서 / 선택 / Overlay
     * 캐시 등) 의 PageId 기반 안정성 보장.
     *
     * # 6-step atomic transaction (staged Document commit-or-throw)
     *
     * 1. **Step 1** — 격상 대상 EphemeralPage `ephemeralPage` 의 부모 PermanentPage
     *    `parentPermanent` 를 검색 + char range 추출 + (필요 시) paragraph split
     *    ([extractCharRangeWithParagraphSplit] 호출). 추출 범위는 `ephemeralPage.flowRange` 가
     *    아니라 `[E.start, parent.flow 끝)` 으로 넓힌다 (`endParaIndex = parent.flow.paragraphs.size`,
     *    `endCharInPara = 0`) — 격상 대상 이후의 본문 꼬리까지 promoted 가 통째로 흡수한다.
     *    귀결로 격상 대상의 원 end 경계에서는 paragraph split 이 발생하지 않는다 (시작 경계만 분할).
     * 2. **Step 2** — `parentPermanent.ephemeralPageIds` 안 `ephemeralPageId` 직후의 자식
     *    EphemeralPage 들 (followingChildren) 전량을 promoted 기준 `flowRange` 로 번역해 동반
     *    이관한다 ([translateFollowingChildrenToPromoted] 호출 — 격상 대상의 `startParaIndex`
     *    만큼 좌측 평행 이동 + 같은 문단에서 시작할 때의 char 원점 보정).
     * 3. **Step 3** — 새 PermanentPage `promotedPermanent` 생성 (PageId 승계 — I-FP3 /
     *    PageSettings deep copy / overlays = `ephemeralPage.overlays + listOfNotNull(newOverlay)` —
     *    EphemeralPage 의 overlays 는 I-EP1 에 의해 항상 빈 list 이지만, 일관성을 위해
     *    `+` 패턴 채택. [newOverlay] 가 null 이면 `listOfNotNull` 이 빈 list 를 산출해
     *    promoted PermanentPage 의 overlays 도 빈 채로 남는다).
     * 4. **Step 4** — 부모 PermanentPage 갱신 (`updatedParentPermanent`) — `flow.paragraphs`
     *    는 `paragraphsForUpdatedPermanent` 로 교체, `ephemeralPageIds` 는 격상 대상 직전까지의
     *    자식들만 보유 (자식 chain 절단 — followingChildren 은 `promotedPermanent` 로 이동).
     * 5. **Step 5** — staged Document 빌드 — `document.pages` 안에서 부모 PermanentPage 위치를
     *    `updatedParentPermanent` + 그 직후 precedingChildren 으로 교체, EphemeralPage 위치를
     *    `promotedPermanent` + 그 직후 동반 이관된 followingChildren 으로 교체, 원래
     *    precedingChildren / followingChildren 위치는 skip. 격상 페이지는 원 시각 슬롯을 유지한다.
     * 6. **Step 6** — staged Document 검증 ([validatePromotionInvariants]):
     *    [DocumentValidator.validate] 단일 위임 + I-FP3 (PageId 승계) 자체 검증.
     * 7. **Step 7 (cascading reflow)** — `applyTextFlowChange(staged,
     *    setOf(promotedPermanent.id))` 호출. `promotedPermanent` 의 자기 흐름이 자기 fit 영역을
     *    초과하면 자식 EphemeralPage 자동 생성 (Auto-Creation). `parentPermanent` 는 paragraph
     *    수가 줄어들기만 하므로 reflow 의미가 없다.
     *
     * # atomic 보장 (staged commit-or-throw)
     *
     * - **부분 적용 차단**: Step 1 ~ 5 의 staged Document 빌드는 **함수 local 변수**
     *   (`stagedDocument`) 에서만 일어나며, 외부 [document] 인스턴스에는 영향 0.
     * - **검증 실패 시 throw**: Step 6 의 검증이 실패하면 [PromotionFailureException] throw —
     *   호출자는 staged Document 를 받지 못하고, 외부 [document] 는 그대로 보존됨 (rollback
     *   action 불필요).
     * - **Document.beginTransaction 미도입**: 별도의 transaction 추상을 도입하지 않고,
     *   staged 함수 local + try-catch 자동 폐기 패턴을 사용한다.
     *
     * # PromotionFailureException throw 조건 (단순 message + cause)
     *
     * - Pre-condition 위반: `ephemeralPageId` 가 EphemeralPage 가 아니거나 Document 안에 없음 /
     *   부모 PermanentPage 검색 실패 (orphan EphemeralPage) / EphemeralPage 의 overlays 가
     *   비빈 (I-EP1 사전 위반).
     * - staged build 중 예외: cause exception 첨부.
     * - staged 검증 실패: [DocumentValidator] 의 [DomainInvariantViolation] 또는 I-FP3 자체
     *   검증 위반 — cause exception 첨부.
     *
     * # 구성 helper
     *
     * - 본 메서드 ([promote])
     * - [com.starpiece.docunote.domain.document.findParentPermanentPage] (Step 1 helper —
     *   top-level extension SSoT)
     * - [validatePromotionInvariants] (Step 6 helper)
     *
     * @param document 격상 대상 EphemeralPage 가 속한 Document.
     * @param ephemeralPageId 격상 대상 EphemeralPage 의 PageId.
     * @param newOverlay 격상 트리거가 된 새 overlay element. non-null 이면 격상 후 새
     *                   PermanentPage 의 `overlays` 에 포함된다. null 이면 overlay 없이 순수
     *                   구조 격상만 수행 — promoted PermanentPage 의 overlays 는 빈 채로 남는다.
     * @return 격상 + cascading reflow 후의 새 Document (immutable copy-on-write) + 시작 경계
     *         걸침 문단의 split 매핑 ([PromotionResult]) — 호출자(Editor)가 cursor / selection
     *         재매핑에 소비한다.
     * @throws PromotionFailureException atomic transaction 실패 시 (Pre-condition / staged build /
     *                                   검증 위반 — cause exception 첨부).
     */
    @Throws(PromotionFailureException::class)
    override fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement?
    ): PromotionResult {
        // === Pre-condition 검증 (PromotionFailureException throw) ===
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

        // Step 1 의 splitMappings 는 반환 표면(PromotionResult)에 실어야 하지만 try 블록
        // 로컬(splitInfo)이라 블록 밖에서 직접 참조할 수 없다 — 성공 경로에서만 채워지는
        // lateinit var 로 스코프를 넘긴다 (실패 경로는 예외로 함수를 즉시 이탈하므로 미초기화
        // 상태로 읽히지 않는다).
        lateinit var promotionSplitInfo: ParagraphSplitInfo

        // === Step 1 ~ 5: staged Document 빌드 (try-catch 자동 폐기) ===
        val stagedDocument: Document = try {
            // Step 1: char range 추출 + paragraph split (helper 호출) — 추출 범위는
            //   `[E.start, flow 끝)` 으로 넓혀 격상 대상 이후의 형제(followingChildren) 전량을
            //   promoted 로 동반 이관한다. split(페이지 나누기) 의 "꼬리 + 자식 동반 이관" 모델
            //   (distributeChildrenForSplit) 을 promote 에도 승계한 형태 — 격상 페이지가 원
            //   시각 슬롯을 유지하고 본문 읽기 순서([머리]→[가운데]→[꼬리])가 보존된다.
            //   splitInfo 는 Step 4 안 precedingChildren 의 flowRange 자동 재정렬 input 으로 활용
            //   (endParaIndex + endCharInPara 모두 재계산).
            val widenedFlowRange = FlowRange(
                startParaIndex = ephemeralPage.flowRange.startParaIndex,
                startCharInPara = ephemeralPage.flowRange.startCharInPara,
                endParaIndex = parentPermanent.flow.paragraphs.size,
                endCharInPara = 0
            )
            val (extractedParagraphs, paragraphsForUpdatedPermanent, splitInfo) =
                extractCharRangeWithParagraphSplit(parentPermanent.flow.paragraphs, widenedFlowRange)
            promotionSplitInfo = splitInfo

            // Step 2: 자식 EphemeralPage 식별 — 격상 대상 직후 형제(followingChildren) 전량이
            //   promoted 기준 flowRange 로 번역되어 promoted 로 동반 이관된다
            //   ([translateFollowingChildrenToPromoted] helper 호출). Step 1 이 추출 범위를 flow
            //   끝까지 넓혔으므로 parent 에는 더 이상 후행 자식이 남지 않는다 — staged 번역값은
            //   Step 6 검증 통과용 최소 정합이고, 최종 자식 chain 의 권위는 Step 7 재유도다.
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
            val promotedChildren = translateFollowingChildrenToPromoted(
                followingChildren = followingChildPages,
                ephemeralFlowRange = ephemeralPage.flowRange
            )

            // Step 3: 새 PermanentPage promotedPermanent 생성 (I-FP3 PageId 승계, deep copy)
            val promotedPermanent = PermanentPage(
                id = ephemeralPage.id,                                        // I-FP3 PageId 승계
                pageSettings = ephemeralPage.pageSettings.copy(),             // deep copy
                overlays = ephemeralPage.overlays + listOfNotNull(newOverlay), // I-EP1 정합 (빈 list + new)
                flow = TextFlow(extractedParagraphs),
                ephemeralPageIds = promotedChildren.map { it.id }             // 후행 형제 동반 이관 (seed)
            )

            // Step 4: 부모 PermanentPage 갱신 (paragraphs 잔여 + 자식 chain 절단)
            //
            //   precedingChildren flowRange 자동 재정렬:
            //   Step 1 의 `extractCharRangeWithParagraphSplit` 결과로 paragraph 인스턴스가 변경된
            //   경우 (Case B start side / both side split), 격상 대상 직전 자식들 (precedingChildren)
            //   의 flowRange 가 새 parent.paragraphs 인덱스 / 길이 기준으로 정합 안 되는 경우가 발생한다.
            //   `recalibrateChildFlowRange` helper 가 splitInfo 기반으로 endParaIndex + endCharInPara
            //   를 자동 재계산하여 경계 정규형을 유지한다 — I-PP4 가 인접 자식의 end/start 를
            //   tuple 동등 비교하므로 형제간 정규형 불일치는 합집합 모델에서도 I-PP4 를 깬다.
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
                    pageSettings = childEphemeral.pageSettings.copy(),       // deep copy
                    overlays = childEphemeral.overlays,                       // I-EP1 자체 보존 (빈 list)
                    flowRange = recalibratedFlowRange
                )
            }
            //   updatedParentPermanent.ephemeralPageIds 는 precedingChild(recalibrated) 만
            //   보유한다 — 격상 대상 이후 형제는 전량 promoted 로 이관되어 parent 에 남지 않는다.
            val updatedParentPermanent = PermanentPage(
                id = parentPermanent.id,
                pageSettings = parentPermanent.pageSettings,                  // 변경 없음 — 인스턴스 보존
                overlays = parentPermanent.overlays,                          // 변경 없음 — 인스턴스 보존
                flow = TextFlow(paragraphsForUpdatedPermanent),
                ephemeralPageIds = precedingChildIdsList
            )

            // Step 5: staged Document 빌드 — Document.pages 갱신 (I-D4 정합 — 부모 직후 자식들이
            // ephemeralPageIds 순서로 연속 배치).
            //
            //   staged 구조:
            //   parent + preceding... + promoted + promotedChildren...
            //
            //   이 구조는 부모 PermanentPage 의 ephemeralPageIds = [preceding...] 가 부모 직후
            //   연속 배치되어야 한다는 I-D4 정합을 보장한다. promotedPermanent 는 원래 격상
            //   대상이 있던 슬롯에 놓이므로 원 시각 슬롯이 보존되고, 그 직후에 동반 이관된
            //   promotedChildren 이 연속 배치된다.
            //
            //   원래 ephemeralPage / 원래 precedingChild / 원래 followingChild 위치는 모두 skip
            //   하고, precedingChildren 은 updatedParent 위치 직후에, 동반 이관된
            //   promotedChildren 은 promoted 위치 직후에 각각 재구성된 순서로 일괄 삽입한다.
            val promotedChildIdSet: Set<PageId> = promotedChildren.map { it.id }.toSet()
            val precedingChildIdSet: Set<PageId> = precedingChildIdsList.toSet()
            val stagedPages: List<Page> = buildList(document.pages.size + 1) {
                for (page in document.pages) {
                    when {
                        page.id == parentPermanent.id -> {
                            // updatedParent + precedingChildren_recalibrated 연속 배치 (I-D4 정합)
                            add(updatedParentPermanent)
                            addAll(recalibratedPrecedingChildren)
                        }
                        page.id == ephemeralPage.id -> {
                            // promotedPermanent + 동반 이관 자식(promotedChildren) 연속 배치
                            // (I-D4 정합)
                            add(promotedPermanent)
                            addAll(promotedChildren)
                        }
                        page.id in precedingChildIdSet -> Unit  // 이미 updatedParent 직후 일괄 삽입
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

        // === Step 7: cascading reflow (promotedPermanent 만) ===
        // promotedPermanent 의 자기 흐름이 자기 fit 영역을 초과하면 자식 EphemeralPage 자동 생성
        // (Auto-Creation). parentPermanent 는 paragraph 수가 줄어들기만 하므로 reflow 의미 0.
        //
        // PageId 승계 (I-FP3) 로 promotedPermanent.id == ephemeralPage.id — try block 의
        // local 변수 promotedPermanent 가 scope 밖이므로 외부 ephemeralPage.id 직접 사용.
        val finalDocument = applyTextFlowChange(
            document = stagedDocument,
            changedPermanentPageIds = setOf(ephemeralPage.id)
        )
        return PromotionResult(
            document = finalDocument,
            splitMappings = promotionSplitInfo.splitMappings
        )
    }

    // findParentPermanentPage 는 top-level extension
    // [com.starpiece.docunote.domain.document.findParentPermanentPage] 가 SSoT 다.
    // 호출 site (promote / hitTestText) 는 extension 호출로 위임한다.

    /**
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
     * # 알고리즘
     *
     * precedingChild 는 격상 대상 직전 자식 — 즉, 자식의 flowRange 는 항상
     * `parent.paragraphs[0..splitParaIndex]` 영역 안에 위치하며, end 측이 split 대상 paragraph
     * 인덱스보다 작거나 같다 (이 invariant 는 promote 호출 시점의 도메인 I-PP3 가 보장).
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
     *      도메인 I-EP4 위반 (precedingChild 가 split 대상 paragraph 의 길이를 초과).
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
     * @return 재정렬된 flowRange — start 보존, end 만 정규화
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
            // (lastEnd = (endParaIndex + 1, 0) — I-PP4 인접 tuple 동등 비교를 위한 경계 정규형 유지)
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
     * promote Step 2 안 followingChildren(격상 대상 직후 형제들)을 promoted 기준 flowRange 로
     * 번역한다.
     *
     * # 책임
     *
     * Step 1 이 추출 범위를 `[E.start, flow 끝)` 으로 넓히므로 격상 대상과 그 이후 형제가 모두
     * promoted 로 동반 이관된다 — followingChildren 은 더 이상 parent 안에 잔존하지 않고, 전량
     * promoted 기준 좌표계로 번역되어 promoted 의 자식 chain seed 로 반환된다.
     *
     * # 번역 산식
     *
     * ```
     * newParaIndex  = oldParaIndex - ephemeralFlowRange.startParaIndex
     * newCharInPara = if (oldParaIndex == ephemeralFlowRange.startParaIndex)
     *                     oldCharInPara - ephemeralFlowRange.startCharInPara
     *                 else oldCharInPara
     * ```
     *
     * 평행 이동(첫 줄)에 더해, followingChild 의 위치가 격상 대상 시작 문단과 같은 문단일 때만
     * char 원점 보정 항(둘째 줄)이 적용된다 — 같은 문단 안에서는 promoted.flow 의 문단 0 이
     * `ephemeralFlowRange.startCharInPara` 위치에서 시작하므로, char 좌표의 원점이 그만큼
     * 이동해야 한다. split(페이지 나누기) 의 대응 산식(`distributeChildrenForSplit`)은 이 보정
     * 항이 없다 — split 은 문단을 통째로 두 PermanentPage 중 하나로 이관할 뿐 문단을 쪼개지
     * 않는 반면(char-level 로 경계를 걸치는 자식은 end 절단 재정규화로 처리 — 재정규화도
     * paragraph index 원점 자체는 그대로다), promote 는 문단 중간 시작(Case B)을 처리하기
     * 때문이다.
     *
     * # 승계 규율 (I-EP1 / I-EP2)
     *
     * 반환된 각 [EphemeralPage] 는 id·`pageSettings.copy()`·overlays 를 그대로 승계하고
     * flowRange 만 교체한다.
     *
     * # SSoT
     *
     * 본 helper 는 [LayoutEngineImpl.promote] Step 2 안 단 한 번 호출한다 — promote 축의 자식
     * 번역 산식의 단일 진실 공급원이다 (split 축은 `distributeChildrenForSplit` 이 별도 소유).
     *
     * # 오라클 공백과 T11
     *
     * 둘째 줄의 char 원점 보정은 promote 의 최종 문서에서 관측되지 않는다 — Step 7
     * (`applyTextFlowChange`)의 재유도가 promoted 자식 chain 을 전량 교체하므로, 본 helper 가
     * 산출한 staged 값은 Step 6 검증 통과용 최소 정합일 뿐이다. 번역 산식 자체의 정확성은
     * `LayoutEngineImplPromotedChildTranslationTest` 가 직접 봉인한다 (internal 승격 사유).
     *
     * @param followingChildren parent.ephemeralPageIds 안 ephemeralIndexInParent + 1 이후 자식들
     *                          (원 parent 좌표계)
     * @param ephemeralFlowRange 격상 대상 EphemeralPage 의 원 flowRange (parent.paragraphs 인덱스
     *                           기준 — widenedFlowRange 가 아니라 원 범위)
     * @return followingChildren 전량을 promoted 기준 flowRange 로 번역한 리스트
     */
    internal fun translateFollowingChildrenToPromoted(
        followingChildren: List<EphemeralPage>,
        ephemeralFlowRange: FlowRange
    ): List<EphemeralPage> {
        fun translate(paraIndex: Int, charInPara: Int): Pair<Int, Int> {
            val newParaIndex = paraIndex - ephemeralFlowRange.startParaIndex
            val newCharInPara =
                if (paraIndex == ephemeralFlowRange.startParaIndex) {
                    charInPara - ephemeralFlowRange.startCharInPara
                } else {
                    charInPara
                }
            return Pair(newParaIndex, newCharInPara)
        }

        return followingChildren.map { child ->
            val (newStartParaIndex, newStartCharInPara) =
                translate(child.flowRange.startParaIndex, child.flowRange.startCharInPara)
            val (newEndParaIndex, newEndCharInPara) =
                translate(child.flowRange.endParaIndex, child.flowRange.endCharInPara)
            EphemeralPage(
                id = child.id,
                pageSettings = child.pageSettings.copy(),          // deep copy
                overlays = child.overlays,                          // I-EP1 보존 (빈 list)
                flowRange = FlowRange(
                    startParaIndex = newStartParaIndex,
                    startCharInPara = newStartCharInPara,
                    endParaIndex = newEndParaIndex,
                    endCharInPara = newEndCharInPara
                )
            )
        }
    }

    /**
     * LayoutEngine Spec §7.4 — 격상 atomic transaction 의 staged Document 검증.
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
        // 1. DocumentValidator 통합 검증 (atomic transaction commit 시점 정합 OK)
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

    // ===== Split atomic 7-step (책임 F — spec §8) =====

    /**
     * LayoutEngine Spec §8.3 — PermanentPage 를 두 PermanentPage 로 나누는
     * **7-step atomic transaction**.
     *
     * # 책임 (책임 F)
     *
     * `EditorCommand.SplitPageAtCursor` dispatch 로 호출되는 페이지 나누기. 분할 대상
     * PermanentPage `originalPermanentPage` (= [permanentPageId] 의 페이지) 를 두 개의 PermanentPage
     * 로 분리한다:
     *   - **originalPermanentPage** (= 분할 후 앞, PageId 보존): paragraphs[0 until splitParaIndex]
     *   - **newPermanentPage** (= 분할 후 뒤, 새 PageId 발급): paragraphs[splitParaIndex until end]
     *
     * 자식 EphemeralPage chain 은 분할 경계 `(splitParaIndex, 0)` 과의 char-level 사전식
     * 비교로 두 PermanentPage 에 분배된다 (spec §8.2, §8.3 Step 3) — 경계를 char-level 로
     * 걸치는 자식은 이관 문단의 head chars 를 포기하도록 end 가 경계로 절단 재정규화된다
     * ([distributeChildrenForSplit] 4분기). overlay 는 분할선 Y (Page-local) 좌표를 기준으로
     * 분배된다 (bounds.center.y 기준).
     *
     * # 7-step atomic transaction (staged Document commit-or-throw)
     *
     * 1. **Step 1** — 게이트 통과 확인 + `splitLineY` 산출 (`splitOriginPageId` 자신의 Page-local
     *    좌표계 안 cursor 의 line top Y — [paragraphIdAtSplitCursor] + `queryCursorPageLocalPosition`,
     *    null 이면 [SplitFailureException]). **측정 프레임**: 이 값은 정렬 *전*(문단 경계 정렬
     *    이전) 레이아웃 기준의 caret line top 이다 — 정렬 후 문서 위에서 재질의하면 rightPart 의
     *    top(= 이 값 + line 높이)이 나와 값이 달라진다(G3-b·G3-c 가 봉인). Step 4 가 이 값을
     *    직접 쓰는 것은 **mid 국면**뿐이다 — 자식-origin(분배 생략)과 anchor-origin 경계
     *    (`paragraphTopOffsets` 기반 별도 산식)에서는 쓰이지 않는다 (Step 4 참조, ADR-0033).
     * 2. **Step 2** — paragraph 분할 (paragraphs 리스트는 [splitParaIndex] 라는 paragraph
     *    경계에서 분리 — Editor 가 사전 정렬):
     *      - `forOriginal` = paragraphs.subList(0, splitParaIndex)
     *      - `forNew` = paragraphs.subList(splitParaIndex, end)
     *    `cursorCharOffset` 이 paragraph 끝/시작 (boundary) 인 경우 paragraph 단위 분배만 수행한다.
     *    paragraph 중간 분할은 Editor 측이 사전 정렬 후 호출한다. 이 정렬은 **분할 위치**에만
     *    적용되며, 자식 EphemeralPage chain 의 char-level 경계까지 정렬시키지는 않는다 (Step 3).
     * 3. **Step 3** — 자식 EphemeralPage 분배 (경계 `(splitParaIndex, 0)` 과의 char-level
     *    사전식 비교, ①→②→③→④ 순서가 규범 — [distributeChildrenForSplit] 참조):
     *      - ① `flowRange.endParaIndex < splitParaIndex` 또는 (`== splitParaIndex` 이고
     *        `endCharInPara == 0`) → originalPermanentPage 잔존 (flowRange 그대로)
     *      - ② `flowRange.startParaIndex >= splitParaIndex` → newPermanentPage 이동
     *        (flowRange paragraph index 평행 이동: idx -= splitParaIndex, char offset 보존).
     *        자식 전체가 이관 문단 내부인 국면(`startParaIndex == endParaIndex == splitParaIndex`)
     *        도 이 분기로 온다.
     *      - ③ `flowRange.endParaIndex == splitParaIndex` (이 지점 도달 시 `endCharInPara > 0`
     *        함의) → originalPermanentPage 잔존 + end 를 `(splitParaIndex, 0)` 으로 절단
     *        재정규화 (이관 문단의 head chars 커버리지 포기 — Step 9 cascading reflow 가 실
     *        레이아웃에 재정합)
     *      - ④ 그 외 (`startParaIndex < splitParaIndex < endParaIndex`) →
     *        [SplitFailureException] (paragraph 경계 정렬 위반)
     * 4. **Step 4** — overlay 분배. 분배 분할선은 국면별로 다르다(ADR-0033, [distributeOverlaysForSplit]
     *    참조) — 분배 대상(`originalPermanentPage.overlays`)은 언제나 anchor page-local(ADR-0010)
     *    이므로 분배 분할선도 anchor page-local 이거나(경계/mid), 분배 자체가 없다(자식-origin):
     *      - **자식-origin** (`splitOriginPage is EphemeralPage`) → 분배 생략, 전량
     *        originalPermanentPage 잔존 (I-EP1 + anchor 가시 밴드 불변).
     *      - **anchor-origin 경계 분할** (`cursorCharOffset == 0`, 경계 분할 정규형) → 분할선 =
     *        `contentArea.top + paragraphTopOffsets[splitParaIndex]` (이관되는 첫 문단 블록의 top).
     *      - **anchor-origin mid** (`cursorCharOffset > 0`) → 분할선 = Step 1 의 `splitLineY`.
     *    판정은 `bounds.center.y` 기준 — `bounds.bottom <= 분할선` → originalPermanentPage 잔존
     *    (좌표 변경 0), `bounds.top >= 분할선` → newPermanentPage 이동
     *    (`translatedY(-(분할선 - contentArea.top))` — 이관 원점 보정, spec §8.5. P′ 의 이관
     *    콘텐츠는 P′ 자신의 contentArea.top 에서 다시 시작하므로), 분할선 교차 →
     *    `centerY < 분할선` → 잔존, 그 외 이동.
     * 5. **Step 5** — `originalPermanentPage` (전반부) 명시 생성자 (PageId 보존, paragraphs/자식/overlays 갱신).
     * 6. **Step 6** — `newPermanentPage` (후반부) 명시 생성자 (새 PageId 발급, PageSettings deep copy).
     * 7. **Step 7** — Document.pages 갱신 (originalPermanentPage 위치 다음에 newPermanentPage + 잔존
     *    자식 chain 보존, newPermanentPage 측 자식 chain 은 newPermanentPage 직후로 이동. 잔존
     *    자식 중 Step 3 ③ 이 절단 재정규화한 자식은 그 재정규화 인스턴스로 교체).
     * 8. **검증** ([validateSplitInvariants] — DocumentValidator + I-FP5 자체 검증).
     * 9. **cascading reflow** (`applyTextFlowChange(staged, setOf(originalPermanentPage.id, newPermanentPage.id))`).
     *    originalPermanentPage 는 paragraphs 줄어들어 자식 EphemeralPage 자동 소멸 가능,
     *    newPermanentPage 는 자기 흐름이 자기 fit 영역을 초과하면 자식 EphemeralPage 자동 생성.
     *
     * # atomic 보장 (staged commit-or-throw)
     *
     * - **부분 적용 차단**: Step 1 ~ 7 의 staged Document 빌드는 함수 local 변수 (`stagedDocument`)
     *   에서만 일어나며, 외부 [document] 인스턴스에는 영향 0.
     * - **검증 실패 시 throw**: Step 8 의 검증이 실패하면 [SplitFailureException] throw — 호출자는
     *   staged Document 를 받지 못하고, 외부 [document] 는 그대로 보존됨 (rollback action 불필요).
     * - **Document.beginTransaction 미도입**: 별도의 transaction 추상을 도입하지 않고, staged
     *   commit-or-throw 패턴으로 atomic 의도를 충족한다.
     *
     * # PageSettings deep copy
     *
     * - **originalPermanentPage**: pageSettings 인스턴스 그대로 보존 (변경 0, 참조 share 안전).
     * - **newPermanentPage**: `originalPermanentPage.pageSettings.copy()` (deep copy) — 향후 사용자가
     *   newPermanentPage 의 PageSettings 만 변경할 때 originalPermanentPage 영향 0 보장.
     * - **이동되는 자식 EphemeralPage**: `child.pageSettings.copy()` (deep copy) — newPermanentPage
     *   소속 자식들은 newPermanentPage 의 PageSettings 변경에 종속되어야 함 (I-EP2 정합).
     *
     * # 도메인 명명 정합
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
     * # 호출자 책임 분리
     *
     * cursor 이동 (분할 후 cursor 가 newPermanentPage 의 첫 paragraph 시작점으로 이동) 은 Editor
     * 책임이다. LayoutEngine.split 자체는 cursor 위치를 변경하지 않으며, 단순히 두 PermanentPage
     * 로 분리된 staged Document 만 반환한다.
     *
     * @param document 입력 Document (불변, 외부 인스턴스 영향 0)
     * @param permanentPageId 분할 대상 PermanentPage 의 PageId
     * @param splitParaIndex 분할 위치 paragraph 인덱스 (P.flow.paragraphs 안 0-based, valid 범위 [1, paragraphs.size - 1])
     * @param splitOriginPageId cursor 가 위치한 페이지 (P 자체 또는 P 의 자식 EphemeralPage)
     * @param cursorCharOffset cursor 의 paragraph 안 char offset. Step 1 게이트의 질의 인자이면서
     *        동시에 Step 4 의 국면 판별자다 — **경계 분할 정규형**: 값 0 은 "경계 분할" 을 뜻하는
     *        프로토콜이며 (anchor-origin 문단 끝을 Editor 가 0 으로 재인코딩해 호출한다),
     *        1 이상은 문단 중간 분할이다 (ADR-0033, [LayoutEngine.split] KDoc 정본)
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
        // === Pre-condition 검증 (SplitFailureException throw) ===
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
            // Editor 가 trivial 케이스를 사전 reject — LayoutEngine 은 재차 검증.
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

        // === Step 1 ~ 7: staged Document 빌드 (try-catch 자동 폐기) ===
        // newPermanentPage / updatedOriginalPermanentPage 는 검증 + cascading reflow 단계에서도 참조.
        val newPermanentPagePersistent: PermanentPage
        val updatedOriginalPermanentPagePersistent: PermanentPage
        val stagedDocument: Document = try {
            // Step 1: 분할선 Y 좌표 산출 (paragraphIdAtSplitCursor)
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
            //    (-8 = C 정합): splitLineY 가 Long 으로 격상되어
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

            // Step 2: paragraph 분할 — 분할 *위치* 의 paragraph 경계 정렬 전제 (Editor 사전 정렬).
            // 이 전제는 분할 위치에만 적용되며 자식 chain 의 char-level 경계에는 미치지 않는다.
            val paragraphsForOriginal: List<Paragraph> = originalPermanentPage.flow.paragraphs
                .subList(0, splitParaIndex)
                .toList()
            val paragraphsForNew: List<Paragraph> = originalPermanentPage.flow.paragraphs
                .subList(splitParaIndex, totalParagraphs)
                .toList()

            // Step 3: 자식 EphemeralPage 분배 — char-level 사전식 4분기
            // (① 잔존 / ② 이동 / ③ 경계 절단 재정규화 / ④ 거부(throw))
            val childDistribution = distributeChildrenForSplit(
                document = document,
                originalChildIds = originalPermanentPage.ephemeralPageIds,
                splitParaIndex = splitParaIndex
            )
            val childIdsForOriginal = childDistribution.childIdsForOriginal
            val childIdsForNew = childDistribution.childIdsForNew
            val translatedChildrenForNew = childDistribution.translatedChildrenForNew
            val renormalizedByIdForOriginal: Map<PageId, EphemeralPage> =
                childDistribution.renormalizedChildrenForOriginal.associateBy { it.id }

            // Step 4: overlay 분배 (국면별 분배 분할선 — ADR-0033)
            // 분배 대상(originalPermanentPage.overlays)은 anchor page-local(ADR-0010)이므로
            // 분배 분할선도 anchor page-local 이거나(경계/mid), 분배 자체가 없다(자식-origin).
            val (overlaysForOriginal, overlaysForNew) = when {
                splitOriginPage is EphemeralPage ->
                    // 자식-origin (D2=A): anchor 가시 밴드는 분할 전후 불변이고 I-EP1 로
                    // overlay 는 그 밴드 위에만 존재 — 분배 판정 없이 전량 잔존 (이동 0).
                    Pair(originalPermanentPage.overlays, emptyList())
                cursorCharOffset == 0 -> {
                    // anchor-origin 경계 분할 (ADR-0033 — 경계 분할 정규형 인코딩):
                    // 분할선 = 이관되는 첫 문단 블록의 top (그 문단 자신의 spaceBefore 앞),
                    // anchor page-local.
                    val boundaryMetric = ensurePageBoundaryMetric(originalPermanentPage)
                    val boundaryLineY = boundaryMetric.contentArea.top +
                        (boundaryMetric.paragraphTopOffsets.getOrNull(splitParaIndex)
                            ?: throw IllegalStateException(
                                "Internal: paragraphTopOffsets[$splitParaIndex] missing for " +
                                    "PermanentPage id=${originalPermanentPage.id.raw}"
                            ))
                    distributeOverlaysForSplit(
                        overlays = originalPermanentPage.overlays,
                        splitLineY = boundaryLineY,
                        contentAreaTop = boundaryMetric.contentArea.top
                    )
                }
                else -> {
                    // anchor-origin mid: 분할선 = 캐럿 line top (Spec §8.4 문면 그대로 — 무변경).
                    // 금지: 이 분기에서 paragraphTopOffsets[splitParaIndex] 를 쓰면 안 된다 —
                    // 엔진이 받는 문서는 정렬 *후* 문서라 그 값은 rightPart 의 top(= 캐럿 line
                    // top + lineHeight)이고, D3=A 의 "mid 무변경" 문면과 splitLineY 봉인을 깬다.
                    val boundaryMetric = ensurePageBoundaryMetric(originalPermanentPage)
                    distributeOverlaysForSplit(
                        overlays = originalPermanentPage.overlays,
                        splitLineY = splitLineY,
                        contentAreaTop = boundaryMetric.contentArea.top
                    )
                }
            }

            // Step 5: updatedOriginalPermanentPage (전반부) — 명시 생성자 (PageId 보존)
            val updatedOriginalPermanentPage = PermanentPage(
                id = originalPermanentPage.id,                            // PageId 보존
                pageSettings = originalPermanentPage.pageSettings,        // 변경 0 — 인스턴스 보존
                overlays = overlaysForOriginal,
                flow = TextFlow(paragraphsForOriginal),
                ephemeralPageIds = childIdsForOriginal
            )

            // Step 6: newPermanentPage (후반부) — 명시 생성자 (새 PageId, deep copy)
            val newPermanentPage = PermanentPage(
                id = PageId.generate(),                                    // I-D6 신규 PageId
                pageSettings = originalPermanentPage.pageSettings.copy(),  // deep copy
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
                        page.id in renormalizedByIdForOriginal -> {
                            // Step 3 ③ 이 절단 재정규화한 잔존 자식 — 구 인스턴스 대신 재정규화
                            // 인스턴스로 교체 (교체 누락 시 구 인스턴스가 그대로 통과해 Step 8
                            // 검증에서 I-EP4 가 재발화한다).
                            add(renormalizedByIdForOriginal.getValue(page.id))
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

        // === Step 9: cascading reflow (original + new 양쪽) ===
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
     * 분할선 Y 산출에 사용할 cursor 위치 paragraph 식별.
     *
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
     *     (cursor 가 분할선 직전 paragraph 의 마지막 line 끝에 위치 — paragraph 경계 정렬).
     *
     * **Case B — splitOriginPageId 가 자식 EphemeralPage** (cursor 가 자식 viewport 안):
     *   - 자식 EphemeralPage 의 `flowRange` 가 가리키는 paragraph 슬라이스 안에서 cursor 가
     *     `splitParaIndex - 1` paragraph 의 끝에 위치 (paragraph 경계 정렬).
     *   - 분할선 Y 산출 기준 paragraph = `originalPermanentPage.flow.paragraphs[splitParaIndex - 1]`
     *     (자식 EphemeralPage 가 표시하는 paragraph 슬라이스 안에 포함된 paragraph).
     *
     * # 결과 의미
     *
     * - **first**: paragraph 의 [ParagraphId] — [queryCursorPageLocalPosition] 호출에 사용.
     * - **second**: 부모 PermanentPage 의 `flow.paragraphs` 안 0-based index — paragraph 위치
     *   disambiguate 용 (호출자 영역에서는 본 시점 사용 처 없음, 향후 확장 여지).
     *
     * # 본 helper 의 단순 모델
     *
     * 본 구현은 spec §8.4 의 단순 접근 — `splitParaIndex - 1` paragraph 의 cursor charOffset
     * 위치를 분할선 Y 로 사용한다. paragraph 가 한 페이지 초과 케이스의 정밀 disambiguate 는
     * Editor 가 splitParaIndex 결정 시 사전 처리한다 (paragraph 경계 정렬 가정).
     * LayoutEngine 본 helper 는 paragraph 경계 정렬 후의 단순 inverse 만 수행한다.
     *
     * # 역할 축소 — 게이트 전용 (ADR-0033)
     *
     * 본 helper 의 반환값은 [queryCursorPageLocalPosition] 호출의 **입력 식별**(캐럿 문단 근사)
     * 으로만 쓰인다 — anchor-origin 경계 분할과 mid 분할의 실제 **분배 분할선**은 `split`
     * Step 4 에서 국면별로 별도 산출한다(경계는 `paragraphTopOffsets[splitParaIndex]`, mid 는
     * 이 helper 가 도운 게이트의 결과값 `splitLineY` 자체). 즉 문단 시작 국면에서 본 helper 가
     * 질의하는 paragraph(`splitParaIndex - 1`) 와 실제 분배 분할선의 기준 paragraph
     * (`splitParaIndex`) 가 서로 다를 수 있으나, 이 helper 의 결과는 게이트 통과 여부(null 판정)
     * 에만 쓰이므로 무해한 근사다.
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
        // 단순 가정 — Editor 가 splitParaIndex 결정 시 paragraph 경계 정렬을 사전 처리.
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
                // (Editor 가 splitParaIndex 결정 시 자식 viewport 안 paragraph 만 가능).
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
     * [distributeChildrenForSplit] 의 반환형 — 잔존/이동 자식 Id 목록에 더해, ③ 경계 절단
     * 재정규화로 인스턴스가 교체된 잔존 자식(0 또는 1개 — 걸침 자식은 I-PP4 인접 연속성에
     * 의해 최대 1개이고 항상 잔존 열의 마지막 자식이다)을 함께 나른다.
     */
    private data class ChildSplitDistribution(
        val childIdsForOriginal: List<PageId>,
        val childIdsForNew: List<PageId>,
        val translatedChildrenForNew: List<EphemeralPage>,
        val renormalizedChildrenForOriginal: List<EphemeralPage>
    )

    /**
     * Step 3 의 자식 EphemeralPage 분배 helper.
     *
     * # 책임
     *
     * `originalChildIds` (originalPermanentPage 의 자식 EphemeralPage Ids) 를 분할 경계
     * `(splitParaIndex, 0)` 과의 char-level 사전식 비교로 두 PermanentPage 측에 분배한다
     * (spec §8.2·§8.3). 분기 순서가 규범이다 (① 이 ② 에 선행 — 빈 자식 `(s,0,s,0)` 의 경계
     * 국면 거동을 보존하기 위해서다):
     *
     *   - **① 잔존**: `endParaIndex < splitParaIndex` 또는 (`endParaIndex == splitParaIndex`
     *     이고 `endCharInPara == 0`) → originalPermanentPage 잔존, flowRange 무변경.
     *   - **② 이동**: `startParaIndex >= splitParaIndex` → newPermanentPage 이동 (flowRange
     *     paragraph index 평행 이동: `idx -= splitParaIndex`, char offset 보존). 자식 전체가
     *     이관 문단 내부인 국면(`startParaIndex == endParaIndex == splitParaIndex`)도 여기로
     *     온다.
     *   - **③ 경계 절단 재정규화**: `endParaIndex == splitParaIndex` (이 지점 도달 시
     *     `endCharInPara > 0 && startParaIndex < splitParaIndex` 함의) → originalPermanentPage
     *     잔존 + end 를 `(splitParaIndex, 0)` 으로 절단한 새 [EphemeralPage] 인스턴스로 교체.
     *     자식이 덮던 문단 `splitParaIndex` 의 head chars `[0, endCharInPara)` 는 그 문단과
     *     함께 newPermanentPage 로 이관되고 newPermanentPage 는 자기 flow 머리부터 직접
     *     표시하므로, 잔존 자식은 그 구간을 더 이상 커버할 필요가 없다. staged 산출물의
     *     char-level 값은 Step 9 cascading reflow 가 실 레이아웃에 재도출한다 —
     *     [FlowRange.copy] 는 init 을 재통과하므로 I-EP3 도 구조적으로 재검증된다.
     *   - **④ 거부**: 그 외 (`startParaIndex < splitParaIndex < endParaIndex`) →
     *     [SplitFailureException] (paragraph 경계 정렬 위반 — Editor 의 사전 정렬 가정 위반).
     *
     * # promote 축의 [recalibrateChildFlowRange] 와의 구별
     *
     * 같은 클래스의 [recalibrateChildFlowRange] (promote Step 4 전용) 도 자식 flowRange 의
     * end 를 정규화하지만 방향이 반대다 — 그쪽은 `endCharInPara == newParagraphLength` 일 때
     * `(endParaIndex + 1, 0)` 으로 **전진**해 커버리지를 보존하는 반면, 본 helper 의 ③ 은
     * `(splitParaIndex, 0)` 으로 **후진** 절단해 newPermanentPage 로 이관된 head chars 의
     * 커버리지를 의도적으로 포기한다 — 두 helper 는 사후 조건이 반대라 통합하지 않는다.
     *
     * # 분배 결과 메타정보 ([ChildSplitDistribution])
     *
     * - **childIdsForOriginal**: originalPermanentPage.ephemeralPageIds 후보.
     * - **childIdsForNew**: newPermanentPage.ephemeralPageIds 후보.
     * - **translatedChildrenForNew**: newPermanentPage 측 자식들의 평행 이동된
     *   [EphemeralPage] 인스턴스 list (Document.pages 갱신 시 사용).
     * - **renormalizedChildrenForOriginal**: ③ 이 절단 재정규화한 잔존 자식의 교체 인스턴스
     *   list (0 또는 1개 — Document.pages 갱신 시 원래 인스턴스를 이 인스턴스로 교체해야 한다).
     *
     * # PageSettings deep copy
     *
     * 이동되는 자식 EphemeralPage 의 pageSettings 는 deep copy. newPermanentPage 의 PageSettings
     * 변경 시 자식들이 일관되게 따라가야 하므로 (I-EP2 정합), 자식들도 인스턴스 격리.
     * ③ 재정규화 자식은 잔존 부모 인스턴스 보존(Step 5)과 대칭으로 pageSettings 인스턴스를
     * 그대로 승계한다.
     *
     * # I-EP1 보존
     *
     * EphemeralPage.overlays 는 항상 빈 list (I-EP1) — 본 helper 는 overlays 그대로 share
     * (빈 list 은 다중 reference 안전).
     *
     * # throw 케이스
     *
     * - **SplitFailureException** (paragraph 경계 위반): ④ 거부 분기 (`startParaIndex <
     *   splitParaIndex < endParaIndex`). Editor 가 사전 정렬을 미수행하면 발생한다.
     * - **IllegalStateException** (internal): childId 가 Document 안에서 EphemeralPage 가 아닌 경우
     *   (parent.ephemeralPageIds invariant 위반 — DocumentValidator 가 사전 검증해야 함).
     *
     * @param document 입력 Document (자식 EphemeralPage 검색용)
     * @param originalChildIds originalPermanentPage 의 자식 EphemeralPage Ids
     * @param splitParaIndex 분할 위치 paragraph 인덱스
     * @return [ChildSplitDistribution]
     * @throws SplitFailureException paragraph 경계 위반 자식 발견 시 (④)
     */
    private fun distributeChildrenForSplit(
        document: Document,
        originalChildIds: List<PageId>,
        splitParaIndex: Int
    ): ChildSplitDistribution {
        val childIdsForOriginal = mutableListOf<PageId>()
        val childIdsForNew = mutableListOf<PageId>()
        val translatedChildrenForNew = mutableListOf<EphemeralPage>()
        val renormalizedChildrenForOriginal = mutableListOf<EphemeralPage>()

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
                // ① 잔존 — end <= (splitParaIndex, 0), char-level (I-EP4 end-marker 규약 이행).
                //   빈 자식 (s,0,s,0) 도 여기 (endCharInPara == 0).
                flowRange.endParaIndex < splitParaIndex ||
                    (flowRange.endParaIndex == splitParaIndex && flowRange.endCharInPara == 0) -> {
                    childIdsForOriginal.add(childId)
                }
                // ② 이동 — start >= (splitParaIndex, 0). corner(자식 전체가 이관 문단 내부)도
                //   여기로 온다 — 현행 이동 분기와 동일 술어·동일 산식.
                flowRange.startParaIndex >= splitParaIndex -> {
                    // 모두 newPermanentPage 측 paragraphs 안 → newPermanentPage 이동
                    // flowRange paragraph index 평행 이동 (char offset 보존).
                    childIdsForNew.add(childId)
                    translatedChildrenForNew.add(
                        EphemeralPage(
                            id = childEphemeral.id,
                            pageSettings = childEphemeral.pageSettings.copy(),       // deep copy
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
                // ③ 경계 절단 재정규화 (Iter02 Option B) — 자식이 분할 경계를 char-level 로
                //   걸침. 이관 문단 head 는 newPermanentPage 가 직접 표시하므로 잔존 자식의
                //   end 를 문서 끝 마커로 절단. Step 9 cascading reflow 가 실 레이아웃에
                //   재정합 (merge Step 6 동형 원리).
                flowRange.endParaIndex == splitParaIndex -> {
                    childIdsForOriginal.add(childId)
                    renormalizedChildrenForOriginal.add(
                        EphemeralPage(
                            id = childEphemeral.id,                        // id 보존 (leg f-1 계약 정합)
                            pageSettings = childEphemeral.pageSettings,    // 잔존 측 부모 인스턴스 보존과 대칭 (Step 5)
                            overlays = childEphemeral.overlays,            // I-EP1 보존 (빈 list)
                            flowRange = flowRange.copy(endCharInPara = 0)  // data class copy — init 재통과로 I-EP3 재검증
                        )
                    )
                }
                // ④ paragraph 경계 정렬 위반 — startParaIndex < splitParaIndex < endParaIndex
                else -> {
                    throw SplitFailureException(
                        "Split failed at Step 3 (paragraph boundary alignment violation): " +
                            "child EphemeralPage id=${childId.raw} flowRange=" +
                            "[startPara=${flowRange.startParaIndex}, endPara=${flowRange.endParaIndex}] " +
                            "straddles splitParaIndex=$splitParaIndex. " +
 "Editor () must align paragraph boundary before LayoutEngine.split."
                    )
                }
            }
        }

        return ChildSplitDistribution(
            childIdsForOriginal = childIdsForOriginal.toList(),
            childIdsForNew = childIdsForNew.toList(),
            translatedChildrenForNew = translatedChildrenForNew.toList(),
            renormalizedChildrenForOriginal = renormalizedChildrenForOriginal.toList()
        )
    }

    /**
     * spec §8.5 — Step 4 의 overlay 분배 helper.
     *
     * # 책임 (bounds.center.y 기준)
     *
     * `overlays` (originalPermanentPage 의 overlays) 를 분할선 Y ([splitLineY], originalPermanentPage
     * page-local EMU) 기준으로 두 PermanentPage 측에 분배. 분할선 교차 케이스는
     * [com.starpiece.docunote.domain.layout.model.RectEMU.centerY] 비교 (spec §8.5 의 기본 정책).
     *
     * # 분배 정책 (spec §8.5 표)
     *
     * | 위치 관계 | 분배 |
     * |----------|------|
     * | `bounds.bottom <= splitLineY` | originalPermanentPage 잔존 (좌표 변경 0) |
     * | `bounds.top >= splitLineY` | newPermanentPage 이동 (Y 좌표 평행 이동: `bounds.y -= (splitLineY - contentAreaTop)`) |
     * | 분할선 교차 + `bounds.centerY < splitLineY` | originalPermanentPage 잔존 (기본 정책) |
     * | 분할선 교차 + `bounds.centerY >= splitLineY` | newPermanentPage 이동 (Y 좌표 평행 이동) |
     *
     * # PageElement.translatedY 활용
     *
     * newPermanentPage 측 overlay 는 [com.starpiece.docunote.domain.document.model.PageElement.translatedY]
     * (`-(splitLineY - contentAreaTop)`) 호출 — sealed 자식 3 종 (Stroke / Shape / Image) 이 각자
     * 좌표 표현을 일관 평행 이동한다. `contentAreaTop` 보정은 P′ 의 이관 콘텐츠가 P′ 자신의
     * contentArea.top 에서 다시 시작하기 때문이다 — 이 보정이 없으면
     * `originalPermanentPage.contentArea.top` 만큼 이관 콘텐츠가 위로 밀린다. overlay geometry 가
     * owner page-local 절대 EMU 라는 규약(ADR-0010)이 **이관 후에도** 성립하려면 원점을 P′ 의
     * contentArea.top 으로 옮겨야 한다는 귀결이며, 이 이동량 축의 규범 소유처는 **spec §8.5** 다
     * (ADR-0033 은 분배 분할선과 그 좌표 공간만 규정하고 이동량 축은 명시적으로 규정하지 않는다).
     * 본 helper 는 인터페이스 호출만 수행한다 (DIP 정합).
     *
     * # 분할선 교차 정밀도
     *
     * 분할선 교차 케이스의 정밀 옵션 (예: 큰 도형 / 손글씨 stroke 의 사용자 선택) 은 현재
     * 미지원이며, 본 helper 는 spec §8.5 의 기본 정책 (centerY) 만 구현한다.
     *
     * @param overlays 분배 대상 overlay list (originalPermanentPage.overlays)
     * @param splitLineY 분할선 Y 좌표 (originalPermanentPage page-local EMU — 호출자가 국면별로
     *   산출한다: 경계 분할은 `contentArea.top + paragraphTopOffsets[splitParaIndex]`, mid 는
     *   Step 1 의 캐럿 line top. 자식-origin 국면은 본 helper 를 호출하지 않는다)
     * @param contentAreaTop originalPermanentPage 의 contentArea.top (Page-local EMU) — 이관
     *        overlay 의 평행 이동 원점 보정에 사용 (spec §8.5)
     * @return Pair(overlaysForOriginal, overlaysForNew)
     */
    private fun distributeOverlaysForSplit(
        overlays: List<PageElement>,
        splitLineY: Long,
        contentAreaTop: Long
    ): Pair<List<PageElement>, List<PageElement>> {
        val overlaysForOriginal = mutableListOf<PageElement>()
        val overlaysForNew = mutableListOf<PageElement>()

        for (overlay in overlays) {
            val isOriginalSide: Boolean = when {
                overlay.bounds.bottom <= splitLineY -> true
                overlay.bounds.top >= splitLineY -> false
                else -> overlay.bounds.centerY < splitLineY    // 분할선 교차 시 centerY 기준
            }

            if (isOriginalSide) {
                overlaysForOriginal.add(overlay)
            } else {
                // newPermanentPage 측 — Y 좌표 평행 이동. P′ 의 이관 콘텐츠는 P′ 자신의
                // contentArea.top 에서 다시 시작하므로, 이동량은 splitLineY 자체가 아니라
                // splitLineY 에서 contentAreaTop 을 제한 값이다 (spec §8.5).
                overlaysForNew.add(overlay.translatedY(-(splitLineY - contentAreaTop)))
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
     * spec §8.7 — Split atomic transaction 의 staged Document 검증.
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
        // 1. DocumentValidator 통합 검증 (atomic transaction commit 시점 정합 OK)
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

    // ===== Merge atomic 6-step (책임 G — spec §9) =====

    /**
     * LayoutEngine Spec §9.3 — 인접한 두 PermanentPage 를 한 PermanentPage 로 합치는
     * **6-step atomic transaction**.
     *
     * # 책임 (책임 G)
     *
     * `EditorCommand.MergeAdjacentPages` dispatch 로 호출되는 페이지 합치기. 두 인접
     * PermanentPage 를 결합한다:
     *   - **anchorPermanentPage** (= 결합 후 잔존, PageId / pageSettings 보존):
     *     paragraphs / overlays / ephemeralPageIds 가 anchor + merged 결합으로 갱신.
     *   - **mergedPermanentPage** (= 결합 후 제거): paragraphs / overlays / ephemeralPageIds
     *     가 anchor 측으로 흡수되며, [Document.pages] 에서 제거.
     *
     * 자식 EphemeralPage chain 은 anchor 의 자식 chain 끝에 merged 의 자식 chain 이 순서
     * 보존하여 append. overlays 는 merged 의 overlays 가 anchor 좌표계로 평행 이동되어 결합
     * ([com.starpiece.docunote.domain.document.model.PageElement.translatedY]).
     *
     * # 6-step atomic transaction (staged Document commit-or-throw)
     *
     * 1. **Step 1** — `deltaY` (cumulative content height, Long) 산출. anchor 의 paragraphs 가
     *    차지하는 전체 vertical extent (anchor 자체 + 자식 chain). [computeCumulativeContentHeight]
     *    가 Tier 3 캐시 ([PageBoundaryCache]) 의 `paragraphTopOffsets` / `lastFitParaIndex` /
     *    `lastFitCharInPara` 를 활용한다 (spec §9.4 자식 contentArea 누적).
     * 2. **Step 2** — paragraph 결합:
     *      - `mergedParagraphs = anchorPermanentPage.flow.paragraphs + mergedPermanentPage.flow.paragraphs`
     * 3. **Step 3** — ephemeralPageIds 결합 (merged 의 자식들이 anchor 자식 chain 끝에 append):
     *      - `mergedEphemeralPageIds = anchorPermanentPage.ephemeralPageIds + mergedPermanentPage.ephemeralPageIds`
     * 4. **Step 4** — overlays 결합 (merged 의 overlays 를 anchor 좌표계로 평행 이동):
     *      - `translatedMergedOverlays = mergedPermanentPage.overlays.map { it.translatedY(deltaY) }`
     *      - `combinedOverlays = anchorPermanentPage.overlays + translatedMergedOverlays`
     * 5. **Step 5** — `combinedAnchor` 인스턴스 생성 (anchor.pageSettings 우선, instance
     *    share 안전 — anchor 인스턴스 자체가 staged 안에서 교체되므로 pageSettings 의 share 는
     *    문제 없음).
     * 6. **Step 6** — Document.pages 갱신:
     *      - anchor 위치 → combinedAnchor 로 교체
     *      - merged 인스턴스 제거 (merged 의 자식 EphemeralPage 들은 Document.pages 안에서
     *        merged 직후 위치에 그대로 잔존 — combinedAnchor.ephemeralPageIds 에 등록되어 있어
     *        자연 합류, I-D4 정합)
     *      - merged 의 자식 EphemeralPage 들의 `pageSettings` 를 anchor.pageSettings 사본으로
     *        즉시 교체 (I-EP2 staged validation 통과 보장). 자식 flowRange 는 그대로 보존 —
     *        cascading reflow (Step 9) 의 Auto-Disposal/Auto-Creation 이 layout 차이를 자동 흡수.
     * 7. **Step 7** ~ **Step 8** — 검증 ([validateMergeInvariants]):
     *      - DocumentValidator.validate (staged build 후 단일 호출, I-D / I-PP / I-EP /
     *        I-TF4 / I-FP1 자동 흡수)
     *      - Merge-specific 자체 검증 (combinedAnchor 존재 / merged 제거)
     * 8. **Step 9** — `cascading reflow` (`applyTextFlowChange(staged, setOf(combinedAnchor.id))`).
     *    combinedAnchor 의 paragraph 가 늘어났으므로 Auto-Creation/Auto-Disposal 로 자식 chain
     *    재산출 — merged 의 PageSettings 차이가 자동 흡수된다.
     *
     * # atomic 보장 (staged commit-or-throw)
     *
     * - **부분 적용 차단**: Step 1 ~ 6 의 staged Document 빌드는 함수 local 변수 (`stagedDocument`)
     *   에서만 일어나며, 외부 [document] 인스턴스에는 영향 0.
     * - **검증 실패 시 throw**: Step 7 ~ 8 의 검증이 실패하면 [MergeFailureException] throw —
     *   호출자는 staged Document 를 받지 못하고, 외부 [document] 는 그대로 보존됨 (rollback action 불필요).
     * - **Document.beginTransaction 미도입**: 별도의 transaction 추상을 도입하지 않고, staged
     *   commit-or-throw 패턴으로 atomic 의도를 충족한다.
     *
     * # PageSettings 우선 정책 (spec §9.5)
     *
     * - **combinedAnchor.pageSettings**: anchorPermanentPage.pageSettings 인스턴스 그대로 보존
     *   (변경 0). 사용자 의도 — "anchor 에 merged 의 흐름을 합친다" — 와 정합.
     * - **mergedPermanentPage.pageSettings**: 합치기 결과에서 유실 (PageSettings 보존 0).
     * - **merged 의 자식 EphemeralPage pageSettings**: Step 6 에서 anchor.pageSettings 사본으로
     *   교체 (I-EP2 staged validation 통과 보장). cascading reflow 가
     *   자식 chain 자체를 재산출하므로 자식 인스턴스의 pageSettings 교체는 일시적 — 최종 자식
     *   chain 은 Auto-Creation 이 anchor.pageSettings 사본으로 새로 생성 (I-EP2 자연 만족).
     *
     * # cascading reflow (spec §9.6)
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
     * # 도메인 명명 정합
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
     * # 호출자 책임 분리
     *
     * cursor 이동 (합치기 후 cursor 의 paragraph / charOffset 보존) 은 Editor 책임이다.
     * LayoutEngine.merge 자체는 cursor 위치를 변경하지 않으며, 단순히 결합된 staged
     * Document 만 반환한다.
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
        // === Pre-condition 검증 (MergeFailureException throw) ===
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

        // === Step 1 ~ 6: staged Document 빌드 (try-catch 자동 폐기) ===
        // combinedAnchor 는 검증 + cascading reflow 단계에서도 참조.
        val combinedAnchorPersistent: PermanentPage
        val stagedDocument: Document = try {
            // Step 1: deltaY 산출 (Tier 3 cache 활용 정밀 산출, spec §9.4)
            val deltaY: Long = computeCumulativeContentHeight(document, anchorPermanentPage)

            // Step 2: paragraph 결합 (anchor.paragraphs + merged.paragraphs)
            val mergedParagraphs: List<Paragraph> =
                anchorPermanentPage.flow.paragraphs + mergedPermanentPage.flow.paragraphs

            // Step 3: ephemeralPageIds 결합 (anchor.children + merged.children, 순서 보존)
            val mergedEphemeralPageIds: List<PageId> =
                anchorPermanentPage.ephemeralPageIds + mergedPermanentPage.ephemeralPageIds

            // Step 4: overlay 평행 이동 + 결합 (PageElement.translatedY 활용)
            val translatedMergedOverlays: List<PageElement> =
                mergedPermanentPage.overlays.map { overlay -> overlay.translatedY(deltaY) }
            val combinedOverlays: List<PageElement> =
                anchorPermanentPage.overlays + translatedMergedOverlays

            // Step 5: combinedAnchor 명시 생성자 (anchor.pageSettings 우선, PageId 보존)
            val combinedAnchor = PermanentPage(
                id = anchorPermanentPage.id,                          // PageId 보존
                pageSettings = anchorPermanentPage.pageSettings,      // anchor 우선 (instance share 안전)
                overlays = combinedOverlays,
                flow = TextFlow(mergedParagraphs),
                ephemeralPageIds = mergedEphemeralPageIds
            )
            combinedAnchorPersistent = combinedAnchor

            // Step 6: Document.pages 갱신 + 자식 pageSettings 교체
            //   - anchor 위치 → combinedAnchor 로 교체
            //   - merged 인스턴스 제거 (merged.id 위치 skip)
            //   - merged 의 자식 EphemeralPage 들은 그대로 잔존 (Document.pages 안 위치 보존,
            //     I-D4 만족 — combinedAnchor.ephemeralPageIds 가 anchor.children + merged.children
            //     순서로 등록되어 자연 합류)
            //   - **자식 pageSettings 교체**: merged 의 자식 EphemeralPage 들의 pageSettings 를
            //     anchor.pageSettings 사본으로 교체. 이 교체로 staged validation (I-EP2) 통과
            //     보장. cascading reflow 의 Auto-Creation 이 자식 chain 자체를 재산출하므로
            //     본 교체는 일시적 — 최종 결과는 anchor.pageSettings 사본 자식 chain.
            //   - **flowRange 평행 이동 (spec §9.3 Step 6)**:
            //     merged 의 자식 EphemeralPage 들의 `flowRange` 를 combinedAnchor 좌표계로
            //     평행 이동. merged 의 자식은 원래 `merged.flow.paragraphs` 인덱스 기준이지만
            //     combinedAnchor 의 paragraphs 는 `anchor.paragraphs + merged.paragraphs` 이므로
            //     `startParaIndex / endParaIndex` 를 `anchor.flow.paragraphs.size` 만큼 평행
            //     이동한다. 평행 이동만으로는 anchor 가 자식을 보유한 경우 gap 이 남는다 —
            //     anchor 자신의 자식 chain 은 이동하지 않으므로 그 마지막 자식의
            //     `flowRange.end` 는 여전히 anchor 단독 flow 끝을 가리키고, 그 뒤 구간
            //     (merged 가 직접 표시하던 구간)을 아무 자식도 cover 하지 않는다.
            //     anchor 측 end 를 아래에서 확장하는 별도 arm 이 이 gap 을 메워
            //     anchorLastChild.end == mergedFirstChild.start (또는 결합 flow 끝, merged
            //     무자식 시) 의 I-PP4/I-PP3 adjacency 를 만족시킨다. 평행 이동 + end 확장
            //     후 cascading reflow 가 자연 흡수.
            val mergedChildIdSet: Set<PageId> = mergedPermanentPage.ephemeralPageIds.toSet()
            val anchorPageSettings = anchorPermanentPage.pageSettings
            val anchorParagraphsSize: Int = anchorPermanentPage.flow.paragraphs.size

            // merged 좌표계 paragraph 인덱스 → combinedAnchor 좌표계 평행 이동 (단일 정의).
            // 아래 merged 자식 arm 의 translatedFlowRange 와 anchor 자식 end 확장(extendedEnd)이
            // **정확히 같은 tuple** 을 산출해야 I-PP4 adjacency 가 성립하므로, 산식을 두 벌로
            // 복제하지 않고 이 지역 함수 하나만 호출한다.
            fun translateParaIndex(mergedParaIndex: Int): Int = mergedParaIndex + anchorParagraphsSize

            // anchor 마지막 자식의 flowRange.end 확장 대상 (있으면) 선계산.
            //   - merged 자식 보유 시: merged 첫 자식의 원본 flowRange.start 를 anchor 좌표계로
            //     평행 이동한 값 — 아래 merged 자식 arm 이 만드는 translatedFlowRange.start 와
            //     동일 tuple 이라 확장된 end 가 정확히 그 자식의 start 와 맞물린다 (I-PP4).
            //   - merged 무자식 시: 결합 flow 끝 (anchorParagraphsSize + merged.paragraphs.size, 0)
            //     — I-PP3 (마지막 자식 end == parent paragraphs 크기) 형태.
            val anchorLastChildId: PageId? = anchorPermanentPage.ephemeralPageIds.lastOrNull()
            val mergedFirstChildId: PageId? = mergedPermanentPage.ephemeralPageIds.firstOrNull()
            val extendedEnd: Pair<Int, Int> = if (mergedFirstChildId != null) {
                val mergedFirstChild =
                    document.pages.first { it.id == mergedFirstChildId } as EphemeralPage
                Pair(
                    translateParaIndex(mergedFirstChild.flowRange.startParaIndex),
                    mergedFirstChild.flowRange.startCharInPara
                )
            } else {
                Pair(translateParaIndex(mergedPermanentPage.flow.paragraphs.size), 0)
            }

            val stagedPages: List<Page> = buildList(document.pages.size) {
                for (page in document.pages) {
                    when {
                        page.id == anchorPermanentPage.id -> add(combinedAnchor)
                        page.id == mergedPermanentPage.id -> Unit                  // merged 인스턴스 제거
                        page.id == anchorLastChildId && page is EphemeralPage -> {
                            // anchor 자신의 마지막 자식 — end 를 merged 흡수분까지 확장한다
                            // (merged 자식 arm 과 id 집합이 서로소이므로 arm 순서 무관).
                            add(
                                EphemeralPage(
                                    id = page.id,
                                    pageSettings = page.pageSettings.copy(),
                                    overlays = page.overlays,
                                    flowRange = page.flowRange.copy(
                                        endParaIndex = extendedEnd.first,
                                        endCharInPara = extendedEnd.second
                                    )
                                )
                            )
                        }
                        page.id in mergedChildIdSet && page is EphemeralPage -> {
                            // merged 자식의 pageSettings 교체 (spec §9.5 — anchor 설정 승계).
                            // flowRange 를 combinedAnchor 좌표계로 평행 이동 (spec §9.3 Step 6).
                            val originalFlowRange = page.flowRange
                            val translatedFlowRange = FlowRange(
                                startParaIndex = translateParaIndex(originalFlowRange.startParaIndex),
                                startCharInPara = originalFlowRange.startCharInPara,
                                endParaIndex = translateParaIndex(originalFlowRange.endParaIndex),
                                endCharInPara = originalFlowRange.endCharInPara
                            )
                            add(
                                EphemeralPage(
                                    id = page.id,
                                    pageSettings = anchorPageSettings.copy(),       // deep copy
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

        // === Step 9: cascading reflow (combinedAnchor 만 — 자동 흡수) ===
        // combinedAnchor 의 paragraph 가 늘어났으므로:
        // - Auto-Creation: anchor 자체 contentArea 초과분이 자식 chain 으로 자연 분배
        // - Auto-Disposal: 빈 char range 로 수렴한 자식 (anchor 또는 merged 측) 제거
        // - merged 의 PageSettings 차이는 자동 흡수 (자식 chain 자체가 anchor.pageSettings
        //   사본으로 재산출 — Auto-Creation 안 newE.pageSettings = page.pageSettings.copy()).
        // I-FP5 (PermanentPage 흐름 격리) 에 의해 다른 PermanentPage 영향 0.
        return applyTextFlowChange(
            document = stagedDocument,
            changedPermanentPageIds = setOf(combinedAnchorPersistent.id)
        )
    }

    /**
     * spec §9.2 — Merge Pre-condition 의 인접성 검증 helper.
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
     * spec §9.4 — Merge Step 1 의 cumulative content height 산출 helper.
     *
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
     * # 단순화 사유 (paragraph 한 페이지 초과 케이스)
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

        // 자식 EphemeralPage chain 의 pageSize.heightEmu 누적 (페이지 단위 누적)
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
     * spec §9.7 — Merge atomic transaction 의 staged Document 검증.
     *
     * # 책임
     *
     * Merge 6-step 의 Step 7 ~ 8 영역 — staged Document 의 invariant 검증. spec §9.7 의 검증
     * 표는 4 행이며 그 분담은:
     * - **1 행** (Document 관계 invariant — I-D2 / I-D3 / I-D4 / I-PP3 / I-PP4 / I-EP2 / I-FP5)
     *   → [DocumentValidator.validate] 단일 위임. DocumentValidator 가 통합 검증한다.
     * - **3 건 (Merge-specific)** — 본 helper 자체 검증 (`invariantId = "I-LE2"` — merge
     *   staged 트랜잭션 사후조건, Document 관계 invariant 인 I-PP3 과 별개 namespace):
     *   1. combinedAnchor 가 staged Document 안에 존재
     *   2. combinedAnchor 가 PermanentPage 타입
     *   3. mergedPermanentPage 가 staged Document 에서 제거됨 (Merge atomic 결과 명시)
     *
     * # 검증 항목
     *
     * 1. **DocumentValidator.validate(stagedDocument)** — 모든 관계 invariant 통합 검증.
     *    자식 pageSettings 교체 (merged 자식) 후 호출 — I-EP2 자연 통과.
     * 2. **combinedAnchor 존재 검증** — [combinedAnchorId] (= anchor.id) 가 staged Document
     *    안에 존재 (Step 5 ~ 6 의 atomic 빌드 결과 검증).
     * 3. **combinedAnchor 타입 검증** — 그 인스턴스가 PermanentPage.
     * 4. **merged 인스턴스 제거 검증** — [removedMergedId] 가 staged Document.pages 에서 제거됨
     *    (Step 6 의 merged 인스턴스 skip 정상 적용 검증).
     *
     * # throw
     *
     * 검증 실패 시 [DomainInvariantViolation] throw. 호출자 ([merge]) 가
     * [MergeFailureException] 으로 변환.
     *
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
        // 1. DocumentValidator 통합 검증 (atomic transaction commit 시점 정합 OK)
        DocumentValidator.validate(stagedDocument)

        // 2. combinedAnchor 존재 검증 — staged Document 안에 PermanentPage 로 존재
        val combinedAnchor = stagedDocument.pages.firstOrNull { it.id == combinedAnchorId }
            ?: throw DomainInvariantViolation(
                message = "Merge invariant violation: combinedAnchor id=${combinedAnchorId.raw} " +
                    "not found in staged Document.pages",
                invariantId = "I-LE2"
            )
        if (combinedAnchor !is PermanentPage) {
            throw DomainInvariantViolation(
                message = "Merge invariant violation: combinedAnchor id=${combinedAnchorId.raw} " +
                    "is not PermanentPage in staged Document " +
                    "(actual type=${combinedAnchor::class.simpleName})",
                invariantId = "I-LE2"
            )
        }

        // 3. merged 인스턴스 제거 검증 — staged Document.pages 에서 제거됨
        if (stagedDocument.pages.any { it.id == removedMergedId }) {
            throw DomainInvariantViolation(
                message = "Merge invariant violation: merged id=${removedMergedId.raw} " +
                    "still exists in staged Document.pages (Step 6 removal not applied)",
                invariantId = "I-LE2"
            )
        }
    }

    // ===== Hit Test (책임 H — spec §11) =====

    /**
     * LayoutEngine Spec §11.1 — 텍스트 hit test (Page-local PointEMU →
     * `(paragraphId, paragraphIndex, lineIndex, segmentIndex, charOffset)` 5-tuple).
     *
     * # 책임 (char 단위 정밀도)
     *
     * 사용자 펜 / 터치 좌표 [pointPageLocal] (Page-local EMU) 가 텍스트 영역에 hit 했을 때
     * paragraph / line / segment / char offset 을 매핑하여 [TextHitResult] 반환. char-level
     * 정밀도는 [ITextMeasurement.breakText] 위임으로 산출 (segment 안 X 좌표 → char count).
     *
     * # 알고리즘 (의사코드)
     *
     * ```
     * 1. Page 식별 (Document.pages.firstOrNull { it.id == pageId })
     * 2. contentArea 산출 (게이트 입력 — bounds 검사는 4단계로 이동)
     * 3. computePageTextSlice(document, pageId) 로 표시 슬라이스 질의 — 렌더 / hit-test /
     *    caret 이 공유하는 단일 생산자 (Page 미발견 / EphemeralPage orphan → null)
     * 4. 적중 게이트 검사 — `contentArea.contains(p) || (textExtent.contains(p) &&
     *    pageBounds.contains(p))`(D18=B). textExtent 는 [computeTextExtentPageLocal] 이
     *    슬라이스에서 산출한다(게이트 밖 → null). 이 순서(슬라이스·owner 해석이 게이트보다
     *    앞)는 현행(게이트가 슬라이스보다 앞)에서 뒤바뀐 것 — 게이트가 결국 null 을 내는
     *    여백 탭도 슬라이스·owner 해석을 선행 지불하지만 탭·long-press 경로 한정이라 수용한다
     * 5. slice.entries 순회 + Y hit 검출 (paragraph-level. entry 의 topYInContent/
     *    partialHeight 로 판정 — 누적 산식은 재유도하지 않는다). `visibleLines` 가 비어 있는
     *    entry(경계 스냅이 만든 EMPTY entry)는 이 순회와 아래 7 의 clamp 양쪽 모두에서 판정
     *    대상에서 제외한다 — 두 arm 이 대칭으로 EMPTY 를 skip 한다
     * 6. hit 한 entry 안에서 hitTestInLineLayout 호출 (line / segment / charOffset 산출,
     *    entry.visibleLines 가 line 범위를 제공)
     * 7. TextHitResult 반환. 어떤 entry 에도 hit 없음 → 마지막 entry 로 Y 를 clamp 해
     *    hitTestInLineLayout 재호출 (아래 "라인 아래 clamp" 참조). entries 가 비어 클램프
     *    대상 자체가 없으면 null — 슬라이스에 비-EMPTY entry 가 없는 경우(정상 경로
     *    미도달 — §3.4 강제 1줄 배치가 최소 한 줄을 놓는다. 진행 없는 line 을 내는 결함
     *    ILineBreaker 또는 격자 발산으로 entry 전부 EMPTY 인 방어 분기)에 한정된다.
     * ```
     *
     * # 라인 아래 clamp (DOCUNOTE-256 — 적중 게이트 전역 적용, D18=B 로 게이트 자체가 확장)
     *
     * 적중 게이트 안이지만 어떤 entry 에도 hit 하지 못한 경우(순회가 자연 종료된 경우),
     * X 는 그대로 두고 Y 만 슬라이스의 **마지막 entry(마지막 표시 line)** 로 clamp 하여
     * hit 을 성립시킨다 — 일반 워드프로세서 관례(문서 하단 여백 클릭 = 마지막 줄 끝
     * 커서)와 일치한다. clamp 시 `yInParagraph = entry.partialHeight - 1` (그 entry 의
     * viewport 부분 마지막 Y) 로 [hitTestInLineLayout] 을 재호출한다. `entry.visibleLines`
     * 가 EphemeralPage 슬라이스의 가시 범위를 이미 상한하므로, clamp 결과는 "마지막 가시
     * line 을 같은 X 로 직접 탭한 결과"와 정의상 동일하다 — 새 offset 의미론을 도입하지
     * 않는다. 적중 게이트 밖(텍스트 extent 밖 여백)은 4단계 게이트 검사에서 이미 null 로
     * 걸러지므로 이 clamp 의 영향을 받지 않는다(여백 무반응 정책 불변).
     *
     * # 표시 슬라이스 소비 (spec §13.5 — 단일 생산자)
     *
     * PermanentPage / EphemeralPage 의 분기 산출(fit 경계 vs `flowRange`)은
     * [computePageTextSlice] 가 전담한다 — 본 메서드는 그 결과 [PageTextSlice.entries] 를
     * 순회할 뿐, paragraph 슬라이스 · line 범위 · Y 배치를 직접 산출하지 않는다. 각
     * `entry.paraIndex` 는 `slice.ownerPermanentPageId` 로 식별한 owner [PermanentPage] 의
     * `flow.paragraphs` 안 절대 index — [TextHitResult.paragraphIndex] 로 그대로 반환된다.
     *
     * # 빈 paragraph 처리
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
     * - **Tier 3** ([boundaryMetricCache]): [computePageTextSlice] 가 PermanentPage 분기에서
     *   경유하는 [ensurePageBoundaryMetric] 이 fresh miss(부재 또는 산출 원본 불일치) 시 즉시
     *   산출 + store.
     *
     * # Domain Layer 순수성
     *
     * 본 메서드 + helper ([hitTestInLineLayout] / [computePageTextSlice]) 는 `android.*` /
     * `androidx.*` 의존 0. char-level 산출은 [textMeasurement] 의 [ITextMeasurement.breakText]
     * 위임 (Domain Layer interface).
     *
     * @param document hit test 대상 Document
     * @param pageId hit test 대상 Page 의 PageId (PermanentPage / EphemeralPage 모두 가능)
     * @param pointPageLocal Page-local EMU 좌표 (Page 좌상단 = `(0, 0)` 기준)
     * @return hit 한 텍스트 위치의 [TextHitResult]. 적중 게이트 밖(텍스트 extent 밖 여백,
     *         D18=B) / Page 미발견 / EphemeralPage orphan / `slice.ownerPermanentPageId` 가
     *         `document.pages` 에서 [PermanentPage] 로 해석되지 않는 경우(프로그래밍 오류 —
     *         유효 Document 에서 도달 불가, 위 H 계열 nullable query 의 null 완화 정책을
     *         그대로 따른다) 케이스는 null. 게이트 안이지만 어떤 entry 에도 hit 하지 못한
     *         경우는 마지막 entry 로 clamp 되어 non-null 반환("라인 아래 clamp" 참조) —
     *         슬라이스에 비-EMPTY entry 가 없는 경우(정상 경로 미도달 — §3.4 강제 1줄
     *         배치가 최소 한 줄을 놓는다. 진행 없는 line 을 내는 결함 ILineBreaker 또는
     *         격자 발산으로 entry 전부 EMPTY 인 방어 분기)만 예외적으로 null.
     */
    override fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? {
        // 1. Page 식별 (Document.pages.firstOrNull)
        val page = document.pages.firstOrNull { it.id == pageId } ?: return null

        // 2. contentArea 산출 (게이트 입력 — bounds 검사는 4단계 게이트로 이동, D18=B).
        //    (-8 = C 정합): hitTestInLineLayout(xInContent: Long,
        // yInParagraph: Long) Long 격상으로 PointEMU.x/y(Long) - RectEMU.left/top(Long) = Long 와 동형 정합.
        val contentArea = computeContentArea(page.pageSettings)
        //    (-8 = C 정합): getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu
        // 모두 Long 격상으로 contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        val contentWidthEmu = contentArea.width

        // 3. 표시 슬라이스 질의 — 렌더 / hit-test / caret 공유 SSoT (ADR-0036). PermanentPage /
        // EphemeralPage 분기의 fit 경계 vs flowRange 산출은 computePageTextSlice 가 전담한다.
        val slice = computePageTextSlice(document, pageId) ?: return null
        val owner = document.pages.firstOrNull { it.id == slice.ownerPermanentPageId } as? PermanentPage
            ?: return null
        val ownerParagraphs = owner.flow.paragraphs

        // 4. 적중 게이트 — contentArea 안이거나 (텍스트 extent ∩ page bounds) 안이면 hit
        // 성립(D18=B). contentArea 밖일 때만 extent 를 산출한다 — OR 게이트의 자연 단락 평가이며,
        // 정상(fit) 페이지의 흔한 경로(contentArea 안)에서 불필요한 extent 산출을 피한다.
        val insideContentArea = contentArea.contains(pointPageLocal.x, pointPageLocal.y)
        if (!insideContentArea) {
            val textExtent = computeTextExtentPageLocal(slice, ownerParagraphs, contentArea, contentWidthEmu)
            val pageBounds = page.pageSettings.pageSize.toRectEMU()
            val insideTextExtent = textExtent != null &&
                textExtent.contains(pointPageLocal.x, pointPageLocal.y) &&
                pageBounds.contains(pointPageLocal.x, pointPageLocal.y)
            if (!insideTextExtent) return null
        }

        // contentArea-local 좌표 (paragraph 위치 산출 기준)
        val xInContent = pointPageLocal.x - contentArea.left
        val yInContent = pointPageLocal.y - contentArea.top

        // 5. entries 순회 + Y hit 검출 (paragraph-level)
        for (entry in slice.entries) {
            // 빈 entry(visibleLines.isEmpty()) 는 hit 판정에서 제외한다 — 아래 clamp arm 과
            // 대칭인 필수 정정이다. hit 조건(topYInContent + partialHeight)은 포함 검사가
            // 아니라 아래 경계 초과 스캔이라, partialHeight == 0 인 entry 는 topYInContent
            // "미만"의 모든 y (앞 문단 spaceAfter 간격 포함)를 가로챈다 — 가로채면
            // hitTestInLineLayout 이 빈 line range 로 호출돼 엉뚱한 line 을 반환하거나
            // (lines 가 비면) 예외를 던진다.
            if (entry.visibleLines.isEmpty()) continue
            if (yInContent < entry.topYInContent + entry.partialHeight) {
                // 이 entry 안 hit — line / segment / charOffset 산출
                val paragraph = ownerParagraphs[entry.paraIndex]
                val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
                return hitTestInLineLayout(
                    lineLayout = lineLayout,
                    xInContent = xInContent,
                    yInParagraph = yInContent - entry.topYInContent,
                    paragraph = paragraph,
                    paragraphIndex = entry.paraIndex,
                    lineRangeStart = entry.visibleLines.first,
                    lineRangeEnd = entry.visibleLines.last
                )
            }
        }

        // 적중 게이트 안이지만 entry 어디에도 hit 없음 — 마지막 entry 로 Y 를 clamp 해
        // hit 을 성립시킨다 (게이트 전역 적용 — KDoc "라인 아래 clamp").
        // X 는 그대로(xInContent) 두고 Y 만 그 entry 의 viewport 부분 마지막 지점으로
        // clamp — 일반 워드프로세서 관례(문서 하단 클릭 = 마지막 줄 끝 커서).
        // visibleLines 가 비어 있는 entry(빈 paragraph — line 0 placeholder) 는 clamp 대상에서
        // 제외한다 — .first/.last 가 lines 를 갖지 않는 entry 에 대해 정의되지 않는다.
        val lastEntry = slice.entries.lastOrNull { !it.visibleLines.isEmpty() }
            // 슬라이스에 비-EMPTY entry 가 없는 경우(정상 경로 미도달 — §3.4 강제 1줄
            // 배치가 최소 한 줄을 놓는다. 진행 없는 line 을 내는 결함 ILineBreaker 또는
            // 격자 발산으로 entry 전부 EMPTY 인 방어 분기).
            ?: return null
        val lastParagraph = ownerParagraphs[lastEntry.paraIndex]
        val lastLineLayout = getOrComputeLineLayout(lastParagraph, contentWidthEmu)
        return hitTestInLineLayout(
            lineLayout = lastLineLayout,
            xInContent = xInContent,
            yInParagraph = (lastEntry.partialHeight - 1).coerceAtLeast(0),
            paragraph = lastParagraph,
            paragraphIndex = lastEntry.paraIndex,
            lineRangeStart = lastEntry.visibleLines.first,
            lineRangeEnd = lastEntry.visibleLines.last
        )
    }

    /**
     * [hitTestText] 적중 게이트의 텍스트 extent 산출 (D18=B) — `contentArea` 만으로는 놓치는
     * 강제 1줄·1문자를 페이지 경계까지 되찾기 위해, [slice] 가 실제로 그리는 텍스트의
     * page-local bounding box 를 낸다.
     *
     * # 산식
     *
     * 비-EMPTY entry(`visibleLines` 가 [IntRange.EMPTY] 가 아닌 entry) 전수에서:
     * - `top` = `contentArea.top + min(entry.topYInContent)` — F10(`spaceBefore < 0`, 로드
     *   전용)에서 음수가 될 수 있다(P93)
     * - `bottom` = `contentArea.top + max(entry.topYInContent + entry.partialHeight)`
     * - `right` = `contentArea.left + max(그 문단 [ParagraphLineLayout.maxLineWidth])` — 확정
     *   문면("그 페이지 `line.width` 최댓값")보다 넓은 **문단 전체** 최댓값이다(P95). 정렬
     *   안전: CENTER/RIGHT 의 line 시작 X 가 문단 전체 최대 폭 기준(TextRendererImpl)이라
     *   글리프 advance 박스가 `[left, left+maxLineWidth)` 를 넘지 않는 것은 이 값일 때만
     *   보장된다. 편차는 문단이 페이지를 걸치고 최대 폭 line 이 다른 페이지에 있을 때만
     *   생기며 상한은 강제 1문자에서 한 글리프 advance 차(`T66`)
     * - `left` = `contentArea.left`
     *
     * 비-EMPTY entry 가 하나도 없으면 `null` (게이트는 contentArea 만으로 판정).
     *
     * # 산출 위치 — `PageTextSlice` 필드 신설 없음 (P92)
     *
     * extent 의 유일 소비처는 이 게이트다 — 렌더는 소비하지 않으므로 공유 data class
     * ([PageTextSlice] / [ParagraphSliceEntry])를 넓히지 않고 이 메서드가 슬라이스 +
     * [getOrComputeLineLayout] 조회로 직접 산출한다(YAGNI). [hitTestText] 가 [computePageTextSlice]
     * 직후 호출하며 그 안의 `buildParagraphSliceEntries` 가 entry 마다 이미
     * [getOrComputeLineLayout] 을 호출해 Tier 1([lineLayoutCache])을 채우므로, 여기서 같은 키
     * (`paragraphId × contentWidthEmu × contentHash`)로 다시 읽는 조회는 warm hit 이 구성상
     * 보장된다(한 페이지 문단 수 ≪ 캐시 용량) — O(entries) 해시 조회이며 줄바꿈 재산출은
     * 없다. 탭 · long-press 경로([EditorEngineImpl.executeSelectWordAt] /
     * [EditorEngineImpl.resolveCursorAtPoint]) 한정이고 매 프레임 렌더 경로에는 없다.
     *
     * @param slice 대상 [PageTextSlice] (호출자가 이미 질의)
     * @param ownerParagraphs 슬라이스 owner [PermanentPage] 의 `flow.paragraphs`
     * @param contentArea page-local contentArea (extent 좌표 변환 기준)
     * @param contentWidthEmu [getOrComputeLineLayout] 캐시 키의 폭 — [hitTestText] 가 이미
     *                        산출한 `contentArea.width` 를 그대로 전달한다
     * @return page-local [RectEMU] extent, 또는 비-EMPTY entry 가 없으면 `null`
     */
    private fun computeTextExtentPageLocal(
        slice: PageTextSlice,
        ownerParagraphs: List<Paragraph>,
        contentArea: RectEMU,
        contentWidthEmu: Long
    ): RectEMU? {
        val visibleEntries = slice.entries.filter { !it.visibleLines.isEmpty() }
        if (visibleEntries.isEmpty()) return null

        var minTopYInContent = Long.MAX_VALUE
        var maxBottomYInContent = Long.MIN_VALUE
        var maxWidth = 0L
        for (entry in visibleEntries) {
            minTopYInContent = minOf(minTopYInContent, entry.topYInContent)
            maxBottomYInContent = maxOf(maxBottomYInContent, entry.topYInContent + entry.partialHeight)
            val paragraph = ownerParagraphs[entry.paraIndex]
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
            maxWidth = maxOf(maxWidth, lineLayout.maxLineWidth)
        }

        return RectEMU(
            left = contentArea.left,
            top = contentArea.top + minTopYInContent,
            right = contentArea.left + maxWidth,
            bottom = contentArea.top + maxBottomYInContent
        )
    }

    /**
     * LayoutEngine Spec §13.1 선언 / §13.5 계약 (computePageTextSlice) — 페이지 표시 슬라이스 산출.
     *
     * # 책임
     *
     * 렌더 / hit-test / caret·selection 이 공유하는 "이 Page 가 어느 텍스트의 어느 line 을
     * 어느 Y 에 표시하는가" 의 단일 생산자. [page] 가 [PermanentPage] 면 [ensurePageBoundaryMetric]
     * 의 fit 경계(`lastFitParaIndex` / `lastFitCharInPara`)까지, [EphemeralPage] 면 자기
     * `flowRange` 가 가리키는 char-level 구간까지를 [buildParagraphSliceEntries] 로 절단한다.
     *
     * # [hitTestText] 산식과의 동등성
     *
     * 유효 Document(I-EP4 성립) + 구간 안 모든 문단이 line ≥ 1(빈 문단 없음) 인 경우,
     * [buildParagraphSliceEntries] 는 [hitTestText] 의 문단 loop 산식(spaceBefore 진입 가산 /
     * lineRangeStart·End 규약 / partialHeight+spaceAfter advance)과 동등하다. `lastPara` 를
     * `paragraphs.lastIndex` 로 clamp 하는 한 줄이 두 산식의 마지막 문단 판정을 일치시킨다.
     * 빈 문단(line 0)은 이 동등성 밖이다 — 아래 "경계 케이스"가 규정하는 대로 spacing 을
     * 소비하지 않는 것이 슬라이스 계약의 의도다.
     *
     * # I-EP4 위반 입력의 처분
     *
     * `flowRange`(`startParaIndex > endParaIndex`)가 I-EP4 를 위반하는 입력은
     * [buildParagraphSliceEntries] 의 순회 범위가 비어 entries 빈 list 로 수렴하며 예외를
     * 던지지 않는다 — 불변식 검증 자체는 `DocumentValidator` 소관이고, 본 메서드는 위 H 계열
     * nullable query 의 null 완화 정책과 같은 결을 따른다.
     *
     * @return [PageTextSlice], 또는 null (Page 미발견 / EphemeralPage orphan)
     */
    override fun computePageTextSlice(
        document: Document,
        pageId: PageId
    ): PageTextSlice? {
        val page = document.pages.firstOrNull { it.id == pageId } ?: return null
        val contentArea = computeContentArea(page.pageSettings)

        val owner: PermanentPage
        val startParaIndex: Int
        val startCharInPara: Int
        val endParaIndex: Int
        val endCharInPara: Int
        when (page) {
            is PermanentPage -> {
                // Tier 3 cache hit 보장 (cache miss 시 전 페이지 fit 을 동기 재산출 + store 한다 — 성능 계약, §12.3).
                val metric = ensurePageBoundaryMetric(page)
                owner = page
                startParaIndex = 0
                startCharInPara = 0
                endParaIndex = metric.lastFitParaIndex
                endCharInPara = metric.lastFitCharInPara
            }
            is EphemeralPage -> {
                val parentPermanent = document.findParentPermanentPage(page.id) ?: return null
                owner = parentPermanent
                startParaIndex = page.flowRange.startParaIndex
                startCharInPara = page.flowRange.startCharInPara
                endParaIndex = page.flowRange.endParaIndex
                endCharInPara = page.flowRange.endCharInPara
            }
        }

        val entries = buildParagraphSliceEntries(
            paragraphs = owner.flow.paragraphs,
            startParaIndex = startParaIndex,
            startCharInPara = startCharInPara,
            endParaIndex = endParaIndex,
            endCharInPara = endCharInPara,
            contentWidthEmu = contentArea.width
        )
        if (page is EphemeralPage) {
            detectSeamMismatch(child = page, parentPermanent = owner)
        }
        return PageTextSlice(pageId = page.id, ownerPermanentPageId = owner.id, entries = entries)
    }

    /**
     * layout-engine Spec §3.4.2 규칙 3(I-LE3) 이음매 불일치 감지 — 부모 Tier-3 metric 이 스냅한
     * 표시 경계와 [child] (부모의 첫 자식 한정) [EphemeralPage.flowRange] 가 스냅한 표시 경계를
     * O(1) 비교하고, 불일치 시 [logger] 로 관측을 남긴다.
     *
     * # 대상 한정 — 첫 자식만
     *
     * [parentPermanent].[PermanentPage.ephemeralPageIds] 의 첫 원소가 [child] 일 때만 발동한다.
     * 두 번째 이후 자식은 그 앞 형제 자식과의 이음매를 검사해야 하므로 같은 비교식(부모 Tier-3
     * metric ↔ 자식 flowRange)이 성립하지 않는다 — 전량(entries 전부 EMPTY) 검사는 정당한
     * tail 자식·빈 문단 자식에서도 상시 발화해 채택하지 않았다.
     *
     * # 비강제 peek — 자식 프레임이 부모 fit 을 유발하지 않는다
     *
     * [PageBoundaryCache.getFresh] 로 부모 metric 을 조회하되, 미캐시 또는 stale 이면(`null`)
     * 즉시 반환한다 — [ensurePageBoundaryMetric] 을 호출하지 않는다. 부모 자신의 다음 조회가
     * 스스로 재산출한다.
     *
     * # 스냅 비교 — 튜플 정규화가 필요한 이유
     *
     * `(paraIndex, textLength(paraIndex))` 와 `(paraIndex+1, 0)` 은 둘 다 유효한 같은 위치의
     * 표현(I-EP4)이라 char 값 raw 비교는 정상 상태에서 오탐한다. [snapToLineBoundaryTuple] 로
     * 두 경계를 같은 line 격자의 (paraIndex, lineBoundaryIndex) 로 정규화한 뒤 비교한다.
     *
     * # 같은 격자 근거
     *
     * 두 경계를 모두 부모 `contentArea` 로 스냅한다. 자식 `pageSettings` 는 부모 사본(I-EP2)이라
     * 소비 페이지 격자와 동일하며, 서로 다른 격자로 스냅하면 비교 자체가 무의미해진다.
     *
     * # 채록 억제
     *
     * [seamMismatchLastLogged] 가 부모 [PageId] 별 마지막 채록 튜플 조합을 보관 — 같은 조합이면
     * 재채록하지 않는다.
     *
     * @param child 검사 대상 [EphemeralPage] (첫 자식이 아니면 즉시 반환)
     * @param parentPermanent 소유 [PermanentPage]
     */
    private fun detectSeamMismatch(child: EphemeralPage, parentPermanent: PermanentPage) {
        if (parentPermanent.ephemeralPageIds.firstOrNull() != child.id) return
        val contentArea = computeContentArea(parentPermanent.pageSettings)
        val metric = boundaryMetricCache.getFresh(parentPermanent.id, parentPermanent.flow, contentArea)
            ?: return
        val parentEnd = snapToLineBoundaryTuple(
            paragraphs = parentPermanent.flow.paragraphs,
            paraIndex = metric.lastFitParaIndex,
            charInPara = metric.lastFitCharInPara,
            contentWidthEmu = contentArea.width
        )
        val childStart = snapToLineBoundaryTuple(
            paragraphs = parentPermanent.flow.paragraphs,
            paraIndex = child.flowRange.startParaIndex,
            charInPara = child.flowRange.startCharInPara,
            contentWidthEmu = contentArea.width
        )
        val comparison = compareValuesBy(parentEnd, childStart, { it.first }, { it.second })
        if (comparison == 0) return
        val lastLogged = seamMismatchLastLogged[parentPermanent.id]
        if (lastLogged != null && lastLogged.first == parentEnd && lastLogged.second == childStart) return
        seamMismatchLastLogged[parentPermanent.id] = parentEnd to childStart
        val kind = if (comparison < 0) "loss" else "dup"
        logger.warning(
            TAG,
            "I-LE3 seam mismatch: parent=${parentPermanent.id.raw} child=${child.id.raw} " +
                "parentEnd=$parentEnd childStart=$childStart kind=$kind"
        )
    }

    /**
     * char-level 경계 `(paraIndex, charInPara)` 를 line 격자 경계 `(paraIndex, lineBoundaryIndex)`
     * 로 정규화한다 — [detectSeamMismatch] 의 스냅 비교 전용.
     *
     * `charInPara == 0` (또는 [paraIndex] 가 이미 paragraph 범위를 벗어남)이면 정규화가
     * 불필요하므로 그대로 반환한다. 그 외에는 [paraIndex] 문단의 [ParagraphLineLayout]
     * 에서 [ParagraphLineLayout.findLineBoundaryIndexOrNull] 로 경계 index 를 구하고, 말미
     * 경계(`null`)면 다음 문단의 시작(`(paraIndex + 1, 0)`)으로 넘긴다.
     *
     * @param paragraphs 소유 PermanentPage 의 `flow.paragraphs` 전체
     * @param paraIndex char-level 경계의 문단 index
     * @param charInPara 문단 안 char offset
     * @param contentWidthEmu line 분할 기준 너비 (EMU)
     * @return `(paraIndex, lineBoundaryIndex)` 정규화 튜플
     */
    private fun snapToLineBoundaryTuple(
        paragraphs: List<Paragraph>,
        paraIndex: Int,
        charInPara: Int,
        contentWidthEmu: Long
    ): Pair<Int, Int> {
        if (paraIndex >= paragraphs.size || charInPara == 0) return paraIndex to 0
        val layout = getOrComputeLineLayout(paragraphs[paraIndex], contentWidthEmu)
        val boundary = layout.findLineBoundaryIndexOrNull(charInPara) ?: return (paraIndex + 1) to 0
        return paraIndex to boundary
    }

    /**
     * [computePageTextSlice] 의 char-level 구간 → 문단별 line 슬라이스 산출.
     *
     * `(startParaIndex, startCharInPara)` (inclusive) 부터 `(endParaIndex, endCharInPara)`
     * (exclusive) 까지의 구간을 문단 순서대로 순회하며 각 문단의 표시 line 범위·배치 Y·부분
     * 높이를 산출한다 ([hitTestText] 문단 loop 와 동일 규약 — spaceBefore 진입 가산 /
     * lineRangeStart·End 산식 / partialHeight+spaceAfter advance).
     *
     * # `lastPara` clamp (동등성 보정)
     *
     * `endCharInPara == 0` 이면 구간은 `endParaIndex` 이전 문단까지만 포함하므로
     * `lastPara = endParaIndex - 1`. 이 값을 `paragraphs.lastIndex` 로 추가 clamp 해
     * `endParaIndex >= paragraphs.size` (I-EP4 위반 입력)에서도 마지막 문단 판정이
     * [hitTestText] 의 `subList` 절단과 일치하도록 한다.
     *
     * # 경계 스냅 — `findLineBoundaryIndex`
     *
     * `startCharInPara`/`endCharInPara` 는 이 문단을 **다른 격자로 layout 한 엔진**(다른
     * [ILineBreaker] 인스턴스, 또는 wire 로부터 복원된 legacy 경계)이 산출했을 수 있어, 이
     * [ParagraphLineLayout] 의 실제 line 경계와 정확히 일치한다는 보장이 없다. 그 char
     * 경계를 그대로 `findLineIndexForOffset` 으로 "포함 line" 을 찾으면, 이 격자의 한 line
     * 내부에 떨어지는 경계가 그 line 전체를 시작쪽·끝쪽 양쪽 절단에 각각 포함시켜 이중
     * 렌더를 만든다. `findLineBoundaryIndex` 는 대신 "완결" 기준으로 line 경계 index 를
     * 내므로, start 절단은 `boundary(startCharInPara)`, end 절단은
     * `boundary(endCharInPara) - 1` 로 정규화된다 — 두 절단이 같은 anchor `boundary(B)` 에서
     * 유도되어, 이 문단이 인접한 두 슬라이스(부모 end / 자식 start)에 걸쳐 나뉠 때 line 집합이
     * 서로소 + 합집합으로 구성상 보장된다. line 경계에 정확히 일치하는 char 경계(정렬
     * 입력 — production 의 유일한 형상)에서는 두 산식이 동치라 거동이 바뀌지 않는다.
     *
     * # 경계 케이스 — `visibleLines == `[IntRange.EMPTY]
     *
     * 아래 두 경우 모두 `visibleLines = `[IntRange.EMPTY]`, partialHeight = 0` 인 entry 를
     * 내고, `spaceBefore`/`spaceAfter` 를 가산하지 않은 채 다음 문단으로 진행한다 (0 높이
     * placeholder — 강제 1-line 표시로 대체하지 않는다):
     * - `lineLayout.lines.isEmpty()` (문단의 line 자체가 0 개)
     * - 스냅된 `lineStart > lineEnd` (이 문단의 표시 구간이 이 격자에서 완전히 비게 절단됨 —
     *   외래 경계가 이 line 격자의 어떤 line 도 완결하지 못하는 내부/퇴화 char 위치인 경우)
     *
     * @param paragraphs owner PermanentPage 의 `flow.paragraphs` 전체
     * @param startParaIndex 구간 시작 문단 index (inclusive)
     * @param startCharInPara 구간 시작 문단 안 char offset (inclusive)
     * @param endParaIndex 구간 끝 문단 index
     * @param endCharInPara 구간 끝 문단 안 char offset (exclusive)
     * @param contentWidthEmu line 분할 기준 너비 (EMU)
     * @return 문단 순서대로의 [ParagraphSliceEntry] list
     */
    private fun buildParagraphSliceEntries(
        paragraphs: List<Paragraph>,
        startParaIndex: Int,
        startCharInPara: Int,
        endParaIndex: Int,
        endCharInPara: Int,
        contentWidthEmu: Long
    ): List<ParagraphSliceEntry> {
        val lastPara = (if (endCharInPara > 0) endParaIndex else endParaIndex - 1)
            .coerceAtMost(paragraphs.lastIndex)
        val entries = mutableListOf<ParagraphSliceEntry>()
        var acc = 0L
        for (i in startParaIndex..lastPara) {
            val paragraph = paragraphs[i]
            val lineLayout = getOrComputeLineLayout(paragraph, contentWidthEmu)
            val lineStart = if (i == startParaIndex && startCharInPara > 0) {
                lineLayout.findLineBoundaryIndex(startCharInPara)
            } else {
                0
            }
            val lineEnd = if (i == lastPara && endCharInPara > 0) {
                lineLayout.findLineBoundaryIndex(endCharInPara) - 1
            } else {
                lineLayout.lines.lastIndex
            }
            if (lineStart > lineEnd) {
                entries += ParagraphSliceEntry(
                    paraIndex = i,
                    paragraphId = paragraph.id,
                    visibleLines = IntRange.EMPTY,
                    topYInContent = acc,
                    partialHeight = 0L
                )
                continue
            }
            val fmt = paragraph.format
            acc += fmt.spaceBefore
            val partial = computeParagraphPartialHeight(
                lineLayout = lineLayout,
                lineRangeStart = lineStart,
                lineRangeEnd = lineEnd
            )
            entries += ParagraphSliceEntry(
                paraIndex = i,
                paragraphId = paragraph.id,
                visibleLines = lineStart..lineEnd,
                topYInContent = acc,
                partialHeight = partial
            )
            acc += partial + fmt.spaceAfter
        }
        return entries
    }

    /**
     * LayoutEngine Spec §11.2 — overlay (PageElement) hit test
     * (Page-local PointEMU → 가장 위 element).
     *
     * # 책임 (zOrder 역순 + 첫 hit)
     *
     * 사용자 좌표 [pointPageLocal] 이 자유 배치 element ([PageElement]) 에 hit 했는지 검사.
     * 일치 element 가 여러 개인 경우 zOrder **역순** (큰 zOrder = 위 = 먼저 hit) 으로 정렬한
     * 후 첫 hit element 반환.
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

        // 3. PermanentPage 분기 — overlays 의 zOrder 역순 정렬 후 첫 hit 반환
        val permanentPage = page as? PermanentPage ?: return null
        return permanentPage.overlays
            .sortedByDescending { it.zOrder }
            .firstOrNull { element ->
                // transform 보유 type (Shape/Image) 은 탭점을 element 의 변환으로 역변환한 뒤
                // raw bounds.contains 로 검사한다. 회전·이동·스케일된 element 의 화면상 가시
                // 위치를 정확히 hit 하기 위함 (회전 사각형 → 역회전 환원).
                // PageElement sealed interface 는 transform 을 노출하지 않으므로 구체 type 으로
                // narrowing 한다. 역변환 산식 (inverseApplyWithBounds) 의 pivot 은 element.bounds
                // 중심이다. ShapeElement 는 bounds ≈ geometry.calculateBounds() (RectEMU.EPSILON 이내)
                // 이고 handle 경로도 bounds 중심이라 ≤1 EMU 동치. crop 이 적용된 ImageElement 도
                // handle·committed 렌더·first-select 판정이 모두 가시 crop-window 중심(bounds 중심)
                // pivot 으로 통일되어 있어, off-center crop 이미지의 body 재선택이 렌더와 정합한다.
                // isIdentity() 변환은 point 를 그대로 반환하므로 미변환 element 는 raw contains 와 동치.
                val testPoint = when (element) {
                    is ShapeElement ->
                        element.transform.inverseApplyWithBounds(pointPageLocal, element.bounds)
                    is ImageElement ->
                        element.transform.inverseApplyWithBounds(pointPageLocal, element.bounds)
                    else -> pointPageLocal   // StrokeElement: transform 미보유 → raw
                }
                element.bounds.contains(testPoint.x, testPoint.y)
            }
    }

    /**
     * run 열의 advance 폭 합(EMU) — [textMeasurement] 에 위임하는 단순 합. 줄바꿈·wrap 을
     * 고려하지 않는다 (LayoutEngine KDoc "measureRunsWidth" 참조).
     */
    override fun measureRunsWidth(runs: List<Run>): Long =
        runs.sumOf { textMeasurement.measureTextWidth(it.format, it.text) }

    // ===== helper — Hit Test =====

    /**
     * paragraph 안 (line, segment, charOffset) 산출 (char 단위 4-tuple).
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
     * **Step 2·3 — X→(segment, charOffset) 역매핑**: hit line 이 정해진 뒤의 나머지 산식
     * ([locateXInLine] 위임 — segment 누적 X 스캔 + [textMeasurement.breakText] + paragraph-안
     * absolute char offset 산출)은 이 helper 가 수직 이동 이웃 해상
     * ([resolveVerticalNeighbor])과 공유한다. 산식 자체는 위임 전과 한 글자도 바뀌지 않았다.
     *
     * # 빈 paragraph 처리
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환.
     * [locateXInLine] 의 segments 순회 loop 가 자연 종료 (segments 가 empty) — `hitSegmentIndex = 0`,
     * `charOffsetInSegment = 0` 반환. paragraph-안 absolute char offset 도 0 자연 산출
     * (lineIndex == 0 → lineStartCharOffset = 0, segments 0 합 = 0, charOffsetInSegment = 0).
     *
     * # EMU 직접 산술 (textMeasurement.breakText 위임)
     *
     * [textMeasurement.breakText] 의 `maxWidthEmu` 인자에 segment 안 X 좌표 (xInSeg, EMU) 를
     * 직접 전달. 단위 변환은 ITextMeasurement 구현체 내부 책임 — Domain Layer에서는 EMU만 취급.
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] 는 Domain Layer interface 위임.
     *
     * @param lineLayout paragraph 의 line layout (Tier 1 캐시 hit / miss 산출 결과)
     * @param xInContent contentArea-local X 좌표 (EMU)
     * @param yInParagraph paragraph-local Y 좌표 (EMU, paragraph 시작 기준)
     * @param paragraph hit 한 paragraph (TextHitResult.paragraphId 산출용)
     * @param paragraphIndex hit 한 paragraph 가 owner PermanentPage.flow.paragraphs 안 0-based
     *                       index ([ParagraphSliceEntry.paraIndex] 그대로)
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
        // yInParagraph 는 슬라이스 entry 기준(entry.topYInContent 를 0 으로 보는) 좌표다.
        // 누적 주체는 [buildParagraphSliceEntries] 다 — 그 helper 가 viewport 안 부분 height
        // 만 [computeParagraphPartialHeight] 로 누적해 entry 에 실으므로, 본 helper 는
        // viewport 의 첫 line ([lineRangeStart]) 부터 0 누적으로 시작 — paragraph 절대
        // 시작점 기준이 아닌 viewport 부분 표시 기준.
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

        // === Step 2·3: X→(segment, charOffset) 역매핑 (locateXInLine 위임) ===
        val (hitSegmentIndex, charOffset) = locateXInLine(lineLayout, hitLineIndex, xInContent)

        // affinity 압축 — X 초과 arm 이 낸 offset 만 그 라인의 upstream 경계와 일치해
        // Upstream 을 싣는다. 라인 내부·빈 문단 fallback 은 항상 Downstream.
        return TextHitResult(
            paragraphId = paragraph.id,
            paragraphIndex = paragraphIndex,
            lineIndex = hitLineIndex,
            segmentIndex = hitSegmentIndex,
            charOffset = charOffset,
            affinity = lineLayout.affinityForLine(hitLineIndex, charOffset)
        )
    }

    /**
     * line 안 contentArea-local X 좌표 → (segment, paragraph-안 absolute char offset) 역매핑.
     *
     * [hitTestInLineLayout] (탭 hit-test)과 [resolveVerticalNeighbor] (수직 이동 goal X 역매핑)가
     * 공유하는 X→offset 산식의 유일한 정의 — 두 소비자 모두 line index 를 먼저 정한 뒤 (탭은 Y
     * 스캔으로, 수직 이동은 이웃 line 탐색으로) 이 helper 로 X 를 char offset 으로 바꾼다.
     *
     * # 알고리즘 (2-step)
     *
     * **segment / charOffsetInSegment 결정**: [lineIndex] 줄의 segments 순회 + 누적 X 검사.
     * `xInContent` 가 segment 의 누적 X + widthEMU 를 초과하지 않는 첫 segment 가 hit. segment 안
     * char offset 은 [textMeasurement.breakText] 위임으로 산출 (segment 의 Run.text 의
     * [LineSegment.startOffset] ~ [LineSegment.endOffset] 범위, 최대 폭 = xInSeg EMU). 두 fallthrough
     * arm 은 결과가 다르다 — segments 가 비어있으면(빈 paragraph) segmentIndex 0 / offset 0, X 가
     * 모든 segment 너비 합을 초과하면 마지막 segment 의 끝으로 clamp.
     *
     * **paragraph-안 absolute char offset 산출**: [ParagraphLineLayout.lineStartCharOffset] +
     * hit line 안 이전 segments 의 length 합 + segment 안 char offset.
     *
     * # EMU 직접 산술 (textMeasurement.breakText 위임)
     *
     * [textMeasurement.breakText] 의 `maxWidthEmu` 인자에 segment 안 X 좌표 (xInSeg, EMU) 를
     * 직접 전달. 단위 변환은 ITextMeasurement 구현체 내부 책임 — Domain Layer에서는 EMU만 취급.
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] 는 Domain Layer interface 위임.
     *
     * @param lineLayout paragraph 의 line layout (Tier 1 캐시 hit / miss 산출 결과)
     * @param lineIndex 대상 줄의 0-based 인덱스 ([lineLayout].lines 안)
     * @param xInContent contentArea-local X 좌표 (EMU)
     * @return (segmentIndex, paragraph-안 absolute char offset)
     */
    private fun locateXInLine(
        lineLayout: ParagraphLineLayout,
        lineIndex: Int,
        xInContent: Long
    ): Pair<Int, Int> {
        val hitLine = lineLayout.lines[lineIndex]

        var segmentCumulativeX = 0L
        var hitSegmentIndex = 0
        var charOffsetInSegment = 0
        var foundSegment = false

        for ((segmentIdxCandidate, lineSegment) in hitLine.segments.withIndex()) {
            if (xInContent < segmentCumulativeX + lineSegment.widthEMU) {
                hitSegmentIndex = segmentIdxCandidate
                // segment 안 char offset 산출 — textMeasurement.breakText 위임 (EMU 직접 전달)
                val xInSegmentEmu = (xInContent - segmentCumulativeX).coerceAtLeast(0L)
                // breakText 는 Run.text[start..end) 안에서 maxWidthEmu 안에 들어가는 char count 반환.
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
                    maxWidthEmu = xInSegmentEmu
                )
                // breakText 반환값은 segment 안 fit char count (segment-local) — 그대로 사용.
                // 단, segment 의 length (= segmentEndInRun - segmentStartInRun) 를 초과하면 clamp.
                charOffsetInSegment = charsFitWithinXInSegment.coerceIn(0, lineSegment.length)
                foundSegment = true
                break
            }
            segmentCumulativeX += lineSegment.widthEMU
        }

        // segments 가 비어있거나 (빈 paragraph) X 가 모든 segment 너비 합을 초과한 경우,
        // 마지막 segment 의 끝 위치로 fallthrough.
        if (!foundSegment) {
            if (hitLine.segments.isEmpty()) {
                // 빈 paragraph  — segmentIndex = 0 / charOffsetInSegment = 0 자연 정합.
                hitSegmentIndex = 0
                charOffsetInSegment = 0
            } else {
                // X 가 line 의 모든 segment 폭 합 초과 — 마지막 segment 의 끝으로 clamp.
                hitSegmentIndex = hitLine.segments.lastIndex
                charOffsetInSegment = hitLine.segments[hitSegmentIndex].length
            }
        }

        // paragraph-안 absolute char offset 산출.
        val lineStartCharOffset = lineLayout.lineStartCharOffset(lineIndex)
        // hit line 안 이전 segments 의 length 합.
        val charOffsetInLineBeforeHitSegment = hitLine.segments
            .take(hitSegmentIndex)
            .sumOf { it.length }
        val charOffset = lineStartCharOffset + charOffsetInLineBeforeHitSegment + charOffsetInSegment

        return hitSegmentIndex to charOffset
    }

    /**
     * viewport 안 paragraph 부분 height (lineRangeStart..lineRangeEnd inclusive) 의 line height 합.
     *
     * # 책임
     *
     * paragraph 가 EphemeralPage 의 viewport 안 부분 표시 (호출자 [buildParagraphSliceEntries]
     * 기준 첫 paragraph 의 `startCharInPara > 0` 또는 마지막 paragraph 의 `endCharInPara > 0`)
     * 시, line 단위로 viewport 가 잘리는 영역의 height 를 정확히 산출한다. paragraph 통째 표시인 경우
     * (lineRangeStart = 0, lineRangeEnd = lines.lastIndex) 결과는 [ParagraphLineLayout.totalHeight]
     * 와 동일.
     *
     * # 빈 paragraph 처리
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
     * Tier 3 ([boundaryMetricCache]) 산출 원본 자기 검증 조회(spec §3.4.2 규칙 3) — fresh hit
     * 보장, miss(부재 또는 stale) 시 즉시 산출 + store 후 반환.
     *
     * # 책임
     *
     * [computePageTextSlice] 의 Permanent arm · caret displayPage 산출([findParagraphLocation])
     * · 분할선 Y 산출 2곳 · [findDisplayPagesForParaIndex] 가 전부 본 메서드를 거친다. `page.flow`
     * identity 와 `contentArea` 가 캐시된 entry 의 산출 원본과 일치할 때만 캐시 값을 신뢰하고,
     * 그 외(부재 · 다른 `flow` 인스턴스 · 다른 `contentArea`)에는 [computeAndCachePermanentPageLayout]
     * 으로 동기 재산출한다. 이 자기 검증이 호출자의 무효화 규율에 기대지 않고 정합을 보장한다 —
     * 재생성 직후 첫 composition 1프레임 · 매체 export 스택처럼 다른 [LayoutEngineImpl] 인스턴스가
     * 같은 [Document] 를 질의하는 경우를 포함해, 어느 [LayoutEngineImpl] 인스턴스가 어느 시점의
     * [Document] 를 질의하든 반환되는 metric 은 그 질의 시점의 그 페이지에서 산출된 값이다.
     *
     * # idempotent
     *
     * 동일 `page.flow` 인스턴스로 두 번 호출해도 결과 동일 (fresh hit fast path — 재산출 없음).
     *
     * @param page PermanentPage (fresh miss 시 layout 산출 대상)
     * @return [PageBoundaryMetric] (fresh hit 또는 신규 산출 — 반환값은 항상 [page] 의 그 `flow`·
     *         `contentArea` 에서 산출된 값)
     */
    private fun ensurePageBoundaryMetric(page: PermanentPage): PageBoundaryMetric {
        val contentArea = computeContentArea(page.pageSettings)
        boundaryMetricCache.getFresh(page.id, page.flow, contentArea)?.let { return it }
        // fresh miss(부재 또는 stale) — Tier 1 + Tier 3 갱신 (산출 helper 재사용)
        computeAndCachePermanentPageLayout(page)
        return boundaryMetricCache.get(page.id)
            ?: throw IllegalStateException(
                "Internal: PageBoundaryMetric cache miss after computeAndCachePermanentPageLayout " +
                    "(pageId=${page.id.raw}). Tier 3 cache store invariant violated."
            )
    }

    // =============================================================
    // cursor / selection query (책임 I — spec §10)
    // =============================================================

    /**
     * LayoutEngine Spec §10.1 — `(paragraphId, charOffset)` → caret rectangle 산출.
     *
     * # 책임 (책임 I)
     *
     * 사용자 텍스트 cursor 의 `(paragraphId, charOffset)` 가 표시되는 화면 위치를 [CaretPosition]
     * 으로 반환. caret 의 [RectEMU] width = [CARET_WIDTH_EMU] (1 EMU — 시각상 의미 없음, 단순
     * 위치 marker). height = paragraph 의 line height. 좌표계는 displayPage Page-local EMU.
     *
     * # 알고리즘 (의사코드)
     *
     * ```
     * 1. findParagraphLocation(paragraphId, charOffset, affinity) 으로 paragraph 가 표시되는
     *    displayPage + paraIndexInPermanentPage + effectiveAffinity 식별 (paragraph 한 페이지
     *    초과 케이스 · 페이지 fit 경계 disambiguate — ADR-0107)
     * 2. contentArea 산출 + ParagraphLineLayout 조회 (Tier 1 cache hit 보장)
     * 2.5. 격자 불일치 방어 — effectiveAffinity 가 Upstream 인데 이 렌더 격자에서 그 경계가
     *      (I-EP2 위반) warn 후 Downstream 으로 재질의해 displayPage 까지 되돌린다
     * 3. line index 결정 (resolveLineIndex(charOffset, effectiveAffinity) — 경계 offset 은 축이
     *    앞/다음 라인을 가른다)
     * 4. entry lookup (computePageTextSlice) 으로 viewport 시작 line 확정, effectiveLineIndex 로
     *    coerce (정상 경로에서는 no-op)
     * 5. effectiveLineIndex 라인 기준으로 line 안 char offset + segment 누적 X 산출
     *    (textMeasurement.measureTextWidth 위임)
     * 6. paragraphTopInDisplay 산출 (computePageTextSlice 의 entry lookup — entry.topYInContent)
     * 7. caret RectEMU 빌드 (left = contentArea.left + xOffset, top = contentArea.top +
     *    paragraphTopInDisplay + lineTopOffset, width = CARET_WIDTH_EMU, height = line.lineHeight)
     * ```
     *
     * # 캐시 활용 (책임 K — Tier 1 + Tier 3)
     *
     * - **Tier 1** ([lineLayoutCache]): paragraph 별 [ParagraphLineLayout] 조회 — [getOrComputeLineLayout].
     * - **Tier 3** ([boundaryMetricCache]): PermanentPage 별 metric 조회 — [ensurePageBoundaryMetric].
     *   cursor query 는 신규 캐시 0 — Tier 1 + Tier 3 를 매번 lookup 한다.
     *
     * # paragraph 한 페이지 초과 케이스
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
     * paragraph 의 *전체* line layout 을 산출하지만, [computePageTextSlice] 가 반환하는 entry 의
     * `visibleLines.first` 를 viewport 시작 line 으로 삼아 [computeLineTopOffsetInViewport] 가
     * 그 line 을 0 으로 보정 (paragraph 의 viewport 안 부분만 누적).
     *
     * # 빈 paragraph 처리
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환. line.segments
     * 순회 loop 가 자연 종료 — `xOffsetEmu = 0` (line 시작점). caret = paragraph 시작 위치
     * (Enter 직후 빈 paragraph 의 cursor 정합).
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] / [lineBreaker] (Domain Layer interface)
     * 위임만 수행.
     *
     * @param document 입력 Document (paragraphId 검색용)
     * @param paragraphId cursor 가 위치한 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset (cursor 위치)
     * @param affinity [charOffset] 이 wrap 경계 · 페이지 fit 경계일 때 앞/다음 라인 중 어느
     *        쪽을 겨냥하는지 — 기본값 없음(호출부의 명시 배선을 컴파일이 강제한다)
     * @return caret 의 [CaretPosition] (displayPage Page-local EMU 좌표) 또는 null
     *         (paragraph 가 Document 안에 없거나 displayPage 식별 실패)
     * @throws IllegalStateException disambiguate 된 displayPage 의 슬라이스에 이 paragraph 의
     *         entry 가 없거나(entry 부재), 있어도 `visibleLines` 가 비어 있는 경우(경계 스냅이
     *         이 문단을 완전히 절단) — 둘 다 caret 질의 시점에는 있어야 하는 표시 line 이
     *         없다는 같은 성격의 불변식 위반이다
     */
    override fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): CaretPosition? {
        // Step 1 — paragraph 위치 (containingPermanentPage, paraIndexInPermanentPage, displayPage) 식별
        var location = findParagraphLocation(document, paragraphId, charOffset, affinity) ?: return null
        val paragraph = location.containingPermanentPage.flow.paragraphs[location.paraIndexInPermanentPage]
        val safeCharOffset = charOffset.coerceAtLeast(0)

        // Step 2 — contentArea + line layout 조회 (Tier 1 cache hit / miss)
        //    (-8 = C 정합): getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu
        // 모두 Long 격상으로 contentArea.width(Long) 와 동형 정합, `.toInt()` narrow 자연 해소.
        var displayPage = location.displayPage
        var contentArea = computeContentArea(displayPage.pageSettings)
        var lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)

        // 격자 불일치 방어(ADR-0107). 정규화 격자(소유 PermanentPage)와 이 렌더 격자(표시
        // 페이지)가 I-EP2 전제대로 일치하면 이 조건은 절대 참이 되지 않는다
        // — 전제가 깨진 문서에서만 발동해 페이지까지 Downstream 으로 되돌린다(조용한
        // 흡수 대신 결정론적 수렴).
        if (location.effectiveAffinity == CursorAffinity.Upstream &&
            lineLayout.upstreamLineIndexOrNull(safeCharOffset) == null
        ) {
            logger.warning(
                TAG,
                "caret grid divergence paraIndex=${location.paraIndexInPermanentPage} " +
                    "displayPage=${displayPage.id.raw} offset=$safeCharOffset"
            )
            location = findParagraphLocation(document, paragraphId, charOffset, CursorAffinity.Downstream)
                ?: return null
            displayPage = location.displayPage
            contentArea = computeContentArea(displayPage.pageSettings)
            lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)
        }

        // Step 3 — line index 결정 (경계 offset 은 effectiveAffinity 가 앞/다음 라인을 가른다)
        val lineIndex = lineLayout.resolveLineIndex(safeCharOffset, location.effectiveAffinity)
        if (lineIndex !in lineLayout.lines.indices) return null

        // Step 4 — paragraphTopInDisplay 산출 (computePageTextSlice entry lookup — ADR-0036 단일 생산자)
        // entry 부재는 findParagraphLocation 이 이미 확정한 displayPage 안에 이 paragraph 의 슬라이스
        // 항목이 없다는 뜻 — caret 은 이미 disambiguate 된 displayPage 1곳을 묻는 점 질의이므로
        // 부재가 불변식 위반이다. fail-loud (§3.4 caret 처분 — selection 의 skip 처분과 다르다).
        val slice = computePageTextSlice(document, displayPage.id)
            ?: throw IllegalStateException(
                "Internal: computePageTextSlice null for displayPage id=${displayPage.id.raw} " +
                    "paraIndex=${location.paraIndexInPermanentPage}"
            )
        val entry = slice.entries.firstOrNull { it.paraIndex == location.paraIndexInPermanentPage }
            ?: throw IllegalStateException(
                "Internal: slice entry missing for paraIndex=${location.paraIndexInPermanentPage} " +
                    "displayPage id=${displayPage.id.raw}"
            )
        // entry.visibleLines 가 비어 있으면(경계 스냅이 이 문단을 완전히 절단한 경우) 아래
        // `.first` 가 예외 없이 1(IntRange.EMPTY 는 1..0)을 돌려줘 caret 이 조용히 오배치된다
        // — findParagraphLocation 이 이 paraIndex 를 이 displayPage 로 disambiguate 했다는 것은
        // 그 문단의 표시 line 이 있어야 한다는 뜻이므로, EMPTY 도달은 entry 부재와 동급의
        // 불변식 위반이다. fail-loud. (정규화가 참인 경로에서는 이 arm 이
        // 구조적으로 도달 불가하다 — ADR-0107 3항, 가드 G15.)
        if (entry.visibleLines.isEmpty()) {
            throw IllegalStateException(
                "Internal: slice entry has empty visibleLines for paraIndex=${location.paraIndexInPermanentPage} " +
                    "displayPage id=${displayPage.id.raw}"
            )
        }
        val paragraphTopInDisplay = entry.topYInContent

        // Step 5 — viewport 안 line 위치 확정 (effectiveLineIndex). 이 확정 *이후*에만
        // X 입력(line·lineStart·charOffsetInLine·xOffsetEmu)을 산출한다. entry.startChar 의
        // findLineBoundaryIndex 산출과 lineIndex 가 같은 격자에서 나오므로(ADR-0107 2항),
        // charOffset 이 이 entry 의 raw 구간 안이면 coerce 는 구조적으로 no-op 이다 — 그
        // 전제가 깨진 방어 arm(격자 발산 문서)에서만 실제로 무는 안전망으로
        // 남긴다(261 계약).
        val viewportLineStart = entry.visibleLines.first
        val effectiveLineIndex = lineIndex.coerceAtLeast(viewportLineStart)
        if (effectiveLineIndex != lineIndex) {
            logger.warning(
                TAG,
                "caret coerce bite lineIndex=$lineIndex viewportLineStart=$viewportLineStart " +
                    "paraIndex=${location.paraIndexInPermanentPage}"
            )
        }
        val resolvedLineIndex = effectiveLineIndex.coerceIn(lineLayout.lines.indices)
        val targetLine = lineLayout.lines[resolvedLineIndex]
        val targetLineStartCharOffset = lineLayout.lineStartCharOffset(resolvedLineIndex)
        val targetCharOffsetInLine = (safeCharOffset - targetLineStartCharOffset).coerceAtLeast(0)

        // Step 6 — line 안 segment 누적 X + segment 안 부분 폭 산출 (textMeasurement 위임)
        // segment.widthEMU 는 EMU 단위 — line 안 누적 X 산출에 직접 사용. segment 안 부분 폭은
        // textMeasurement.measureTextWidth (EMU 반환) 로 segment 안 부분 폭 산출.
        val xOffsetEmu = computeXOffsetInLine(targetLine, targetCharOffsetInLine)

        // Step 7 — line 의 paragraph-local Y 산출 (paragraph 의 line 0 기준)
        // EphemeralPage viewport 안 paragraph 의 경우, viewport 시작 line 까지의 누적 height 가
        // paragraphTopInDisplay 에 이미 반영되었으므로 lineTopOffset 은 paragraph 시작 line 0 기준.
        val lineTopOffsetInViewport = computeLineTopOffsetInViewport(
            lineLayout = lineLayout,
            viewportLineStart = viewportLineStart,
            targetLineIndex = effectiveLineIndex
        )

        // Step 8 — caret RectEMU 빌드 (Page-local EMU)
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
     * (paragraphId, charOffset) 이 놓인 시각 라인 (wrap 라인) 의 사실 — [resolveCaretPosition] 의
     * 부분집합(Y 산출 없음, 슬라이스 조회 없음).
     *
     * @see com.starpiece.docunote.domain.layout.LayoutEngine.locateVisualLine
     */
    override fun locateVisualLine(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): VisualLineBounds? {
        var location = findParagraphLocation(document, paragraphId, charOffset, affinity) ?: return null
        val paragraph = location.containingPermanentPage.flow.paragraphs[location.paraIndexInPermanentPage]
        val safeCharOffset = charOffset.coerceAtLeast(0)
        var contentArea = computeContentArea(location.displayPage.pageSettings)
        var lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)

        // 격자 불일치 방어(resolveCaretPosition 과 같은 논증 — ADR-0107 4항).
        if (location.effectiveAffinity == CursorAffinity.Upstream &&
            lineLayout.upstreamLineIndexOrNull(safeCharOffset) == null
        ) {
            logger.warning(
                TAG,
                "caret grid divergence paraIndex=${location.paraIndexInPermanentPage} " +
                    "displayPage=${location.displayPage.id.raw} offset=$safeCharOffset"
            )
            location = findParagraphLocation(document, paragraphId, charOffset, CursorAffinity.Downstream)
                ?: return null
            contentArea = computeContentArea(location.displayPage.pageSettings)
            lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)
        }

        val lineIndex = lineLayout.resolveLineIndex(safeCharOffset, location.effectiveAffinity)
        val line = lineLayout.lines.getOrNull(lineIndex) ?: return null
        val lineStart = lineLayout.lineStartCharOffset(lineIndex)
        // X 는 현행 그대로 이 라인 안 char offset 산식을 쓴다 — upstream 이면 charOffsetInLine 이
        // 그 라인의 전체 segment 문자수와 같아, 별도 산식 없이 그 라인 끝 X 가 그대로
        // 나온다(ADR-0106).
        val x = computeXOffsetInLine(line, (safeCharOffset - lineStart).coerceAtLeast(0))
        val lineEndCaretOffset = lineLayout.lineEndCaretOffset(lineIndex)
        return VisualLineBounds(
            paragraphId = paragraphId,
            lineIndex = lineIndex,
            lineStartCharOffset = lineStart,
            lineEndCaretOffset = lineEndCaretOffset,
            xInContent = x,
            lineEndAffinity = lineLayout.affinityForLine(lineIndex, lineEndCaretOffset)
        )
    }

    /**
     * (paragraphId, charOffset) 이 놓인 시각 라인의 위/아래 인접 시각 라인을 찾아 goalXInContent
     * 를 역매핑한다.
     *
     * Y 를 한 번도 산출하지 않는다 — 슬라이스는 "이 페이지가 어느 line 을 표시하는가" 의 열거로만
     * 쓰고, 문단 간격(spacing) 누적이나 [computeLineTopOffsetInViewport] 는 호출·재유도 모두
     * 없다. 문단 간격 / contentArea 밖 / 라인 아래 clamp 세 함정은 이 구조에서 원천적으로
     * 발생하지 않는다 — Y 가 아니라 라인 식별로 이웃을 정하기 때문이다.
     *
     * step 1 의 [findParagraphLocation] 실패는 null 이 아니라 fail-loud 다 — 정상 경로에서는
     * 호출자가 같은 (document, paragraphId, charOffset) 으로 [locateVisualLine] 을 먼저 불러
     * 이미 성공을 확인했고 [findParagraphLocation] 은 결정론적이므로, 두 호출 사이에 결과가
     * 갈릴 수 없다. 이 질의의 null 이 "문서 끝" 한 가지 뜻만 갖게 하려면(슬라이스 불변식 위반
     * 3 지점과 같은 처분) step 1 도 같은 등급으로 올려야 한다.
     *
     * 후보 라인이 발견된 표시 페이지와 역매핑 산출 offset 의 귀속 페이지가 어긋나는 교차 세대
     * 이음매 형상의 재확인·보정은 [isAttributedToDisplayPage]·[reconcileCharOffsetWithDisplayPage]
     * 로 위임된다(D8=B, ADR-0064).
     *
     * 후보 확정 뒤 `reconcileCharOffsetWithDisplayPage` 직후를 `logger.debug` 로 채록한다(AC13
     * 관측 좌석 ⑶) — 문서 끝(반환 null) 경로는 채록하지 않는다.
     *
     * @see com.starpiece.docunote.domain.layout.LayoutEngine.resolveVerticalNeighbor
     */
    override fun resolveVerticalNeighbor(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        direction: VerticalDirection,
        goalXInContent: Long
    ): VisualLineNeighbor? {
        val location = findParagraphLocation(document, paragraphId, charOffset, affinity)
            ?: error(
                "resolveVerticalNeighbor: paragraph not found (paragraphId=${paragraphId.raw}, " +
                    "charOffset=$charOffset) — 정상 경로는 locateVisualLine 이 먼저 같은 인자로 " +
                    "성공한 뒤에만 이 질의를 부른다"
            )
        val displayPage = location.displayPage
        val paraIndex = location.paraIndexInPermanentPage
        val contentArea = computeContentArea(displayPage.pageSettings)
        val paragraph = location.containingPermanentPage.flow.paragraphs[paraIndex]
        val lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)
        val lineIndex = lineLayout.resolveLineIndex(charOffset.coerceAtLeast(0), location.effectiveAffinity)

        val slice = computePageTextSlice(document, displayPage.id)
            ?: throw IllegalStateException(
                "Internal: computePageTextSlice null for displayPage id=${displayPage.id.raw}"
            )
        val entryIdx = slice.entries.indexOfFirst { it.paraIndex == paraIndex }
        if (entryIdx < 0) {
            throw IllegalStateException(
                "Internal: slice entry missing for paraIndex=$paraIndex displayPage id=${displayPage.id.raw}"
            )
        }
        val entry = slice.entries[entryIdx]
        if (entry.visibleLines.isEmpty()) {
            throw IllegalStateException(
                "Internal: slice entry has empty visibleLines for paraIndex=$paraIndex " +
                    "displayPage id=${displayPage.id.raw}"
            )
        }
        val effectiveLine = lineIndex.coerceIn(entry.visibleLines.first, entry.visibleLines.last)

        // 정상 경로에서는 displayPage 가 findParagraphLocation 산출로 document.pages 에서
        // 얻어진 값이므로 여기서 반드시 발견된다 — 발견 실패는 다른 슬라이스 불변식 위반
        // 3 지점과 같은 등급의 내부 모순으로 fail-loud 한다 (조용한 오답 순회 방지).
        val displayPageIndex = document.pages.indexOfFirst { it.id == displayPage.id }
        if (displayPageIndex < 0) {
            throw IllegalStateException(
                "Internal: displayPage not found in document.pages (displayPage id=${displayPage.id.raw})"
            )
        }

        val candidate: VerticalLineCandidate = when (direction) {
            VerticalDirection.Up -> if (effectiveLine > entry.visibleLines.first) {
                VerticalLineCandidate(slice.ownerPermanentPageId, paraIndex, effectiveLine - 1, contentArea, displayPage.id)
            } else {
                findVerticalNeighborInSlice(slice, entryIdx - 1 downTo 0, contentArea)
                    ?: findVerticalNeighborAcrossPages(
                        document,
                        (displayPageIndex - 1) downTo 0,
                        fromLast = true
                    )
                    ?: return null
            }
            VerticalDirection.Down -> if (effectiveLine < entry.visibleLines.last) {
                VerticalLineCandidate(slice.ownerPermanentPageId, paraIndex, effectiveLine + 1, contentArea, displayPage.id)
            } else {
                findVerticalNeighborInSlice(slice, (entryIdx + 1) until slice.entries.size, contentArea)
                    ?: findVerticalNeighborAcrossPages(
                        document,
                        (displayPageIndex + 1) until document.pages.size,
                        fromLast = false
                    )
                    ?: return null
            }
        }

        val targetOwner = document.pages.firstOrNull { it.id == candidate.ownerPermanentPageId } as? PermanentPage
            ?: throw IllegalStateException(
                "Internal: owner PermanentPage not found (ownerPermanentPageId=" +
                    "${candidate.ownerPermanentPageId.raw})"
            )
        val targetParagraph = targetOwner.flow.paragraphs[candidate.paraIndex]
        val targetLayout = getOrComputeLineLayout(targetParagraph, candidate.contentArea.width)
        val targetLine = targetLayout.lines[candidate.lineIndex]
        val resolvedCharOffset = if (goalXInContent >= targetLine.width) {
            targetLayout.lineEndCaretOffset(candidate.lineIndex)
        } else {
            locateXInLine(targetLayout, candidate.lineIndex, goalXInContent).second
                .coerceIn(
                    targetLayout.lineStartCharOffset(candidate.lineIndex),
                    targetLayout.lineEndCaretOffset(candidate.lineIndex)
                )
        }
        val reconciledCharOffset = reconcileCharOffsetWithDisplayPage(
            document, candidate, targetParagraph.id, targetLayout, resolvedCharOffset
        )
        // reconcile 이 offset 을 보정했을 수 있으므로, 반환 affinity 는 그 최종 offset 에서
        // 다시 압축한다("보정 후 재압축" — 보정이 조용한 no-op 이 되는 것을 막는다).
        val reconciledAffinity = targetLayout.affinityForLine(candidate.lineIndex, reconciledCharOffset)
        logger.debug(
            TAG,
            "VerticalNeighbor dir=$direction from=(p=${paragraphId.raw.take(8)},off=$charOffset,aff=$affinity) " +
                "candidate=(page=${candidate.displayPageId.raw.take(8)},para=${candidate.paraIndex}," +
                "line=${candidate.lineIndex}) resolved=$resolvedCharOffset reconciled=$reconciledCharOffset " +
                "aff=$reconciledAffinity engine=${identityHex(this)}"
        )
        return VisualLineNeighbor(
            targetParagraph.id,
            candidate.lineIndex,
            reconciledCharOffset,
            reconciledAffinity
        )
    }

    /**
     * 후보 표시 페이지 [displayPage] 가 [paraIndex] 에 부여하는 raw char 구간 — arm 마다 원천이
     * 다르다.
     *
     * - [EphemeralPage]: 자기 [EphemeralPage.flowRange] 의 원본 char 구간(스냅 없음, layout-engine
     *   spec §10.1) — [reconcileCharOffsetWithDisplayPage] 의 보정 경로가 실제로 타는 유일 arm.
     * - [PermanentPage]: 부모 fit 경계 구간(스냅 산출과 같은 원천이라 raw 가 아니다) — sealed
     *   `when` 완결을 위한 total-function arm 이며, 부모 표시 페이지의 재확인 불일치는 구조적으로
     *   불가능하다(입력 커서와 (a)/(b) arm 후보가 같은 [ensurePageBoundaryMetric] 산출을 공유).
     *
     * @param inclusiveEnd 이 문단의 이음매 offset 을 [displayPage] 에 포함할지 — 호출자
     *        [reconcileCharOffsetWithDisplayPage] 가 재확인 대상 offset 의 압축 affinity 로 정한다
     * @return raw char 구간, 또는 null([paraIndex] 가 [displayPage] 밖)
     */
    private fun rawCharRangeOnDisplayPage(displayPage: Page, paraIndex: Int, inclusiveEnd: Boolean): IntRange? =
        when (displayPage) {
            is PermanentPage -> parentFitCharRange(ensurePageBoundaryMetric(displayPage), paraIndex, inclusiveEnd)
            is EphemeralPage -> displayPage.flowRange.rawCharRangeInParagraph(paraIndex, inclusiveEnd)
        }

    /**
     * [resolveVerticalNeighbor] 이 재확인의 재료로 쓰는 술어 — [charOffset] 이 귀속 권위
     * ([findParagraphLocation])가 `(paragraphId, charOffset)` 에 부여하는 표시 페이지와
     * [displayPageId] 가 같은지, 엄격 동일성으로만 판정한다.
     *
     * 예외를 던지지 않는다 — [resolveCaretPosition]·`runCatching` 을 쓰지 않는다. null(문단
     * 미발견 — 정상 경로 도달 불가)은 동일성 실패로 취급한다. [CaretPosition.pageId] 는
     * [findParagraphLocation] 산출 `displayPage.id` 와 구성상 동일하므로, 이 술어는
     * [resolveCaretPosition] 과 같은 권위를 X·Y 산출(슬라이스 재조립 + [ITextMeasurement] 위임)
     * 없이 소비한다.
     *
     * @param affinity [charOffset] 이 압축하는 [CursorAffinity] — 재확인은 이 축까지 포함해
     *        귀속 권위와 같은 조건으로 판정한다(ADR-0107). 기본값 없음 — 호출자가 매번
     *        압축한 값을 명시한다
     * @return [charOffset] 의 귀속 표시 페이지가 [displayPageId] 와 같으면 true
     */
    private fun isAttributedToDisplayPage(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        displayPageId: PageId
    ): Boolean = findParagraphLocation(document, paragraphId, charOffset, affinity)?.displayPage?.id == displayPageId

    /**
     * 후보 라인 [candidate] 의 역매핑 산출 [resolvedCharOffset] 을 그 라인의 표시 페이지
     * ([VerticalLineCandidate.displayPageId])와 재확인·정합시킨다(D8=B, ADR-0064).
     *
     * ⑴ [resolvedCharOffset] 이 그 (line, offset) 쌍이 압축하는 [CursorAffinity] 로 표시
     * 페이지에 귀속되면 그대로 반환(재확인 1회) — 격자 일치 형상의 유일 경로.
     * ⑵ 아니면
     * `[lineStartCharOffset(lineIndex), lineEndCaretOffset(lineIndex)]
     * ∩ rawCharRangeOnDisplayPage` 로 clamp 한 값(교집합 안 최근접값)으로 재확인한다:
     * 교집합이 비면(비말단 0자 줄 — [ILineBreaker] 계약이 금지하지 않으며 `AndroidLineBreaker`
     * 는 firstLineIndent 가 contentWidth 이상일 때 실제로 산출한다, AC7d 가드) [resolvedCharOffset]
     * 그대로.
     * clamp 결과가 [resolvedCharOffset] 과 같으면(교집합 안에 있었으나 표시 페이지로 귀속되지
     * 않음 — 부모 fit 경계 중복 배정 축) 재확인 추가 없이 그대로. 그 외에는 clamp 값을 다시
     * 재확인해(재확인 총 2회) 귀속되면 그 값을, 아니면 [resolvedCharOffset] 을 반환한다.
     *
     * 루프·상한이 없다. 재확인 불일치는 어느 경로에서도 예외를 만들지 않는다 — 실패 축은
     * [resolvedCharOffset] 그대로 반환하는 현행 거동이다. 유일한 throw 는 [candidate] 의
     * `displayPageId` 가 같은 질의 안 `document.pages` 에서 사라진 내부 모순이며, 재확인
     * 판정과는 무관하다(기존 fail-loud ⑤ `:4663` 과 같은 등급).
     *
     * @return 정합된 charOffset — `[lineStartCharOffset(candidate.lineIndex),
     *         lineEndCaretOffset(candidate.lineIndex)]` 안을 벗어나지 않는다
     */
    private fun reconcileCharOffsetWithDisplayPage(
        document: Document,
        candidate: VerticalLineCandidate,
        targetParagraphId: ParagraphId,
        targetLayout: ParagraphLineLayout,
        resolvedCharOffset: Int
    ): Int {
        val resolvedAffinity = targetLayout.affinityForLine(candidate.lineIndex, resolvedCharOffset)
        if (isAttributedToDisplayPage(
                document, targetParagraphId, resolvedCharOffset, resolvedAffinity, candidate.displayPageId
            )
        ) {
            return resolvedCharOffset
        }
        val displayPage = document.pages.firstOrNull { it.id == candidate.displayPageId }
            ?: throw IllegalStateException(
                "Internal: candidate displayPage not found (displayPageId=${candidate.displayPageId.raw})"
            )
        val rawRange = rawCharRangeOnDisplayPage(
            displayPage, candidate.paraIndex, resolvedAffinity == CursorAffinity.Upstream
        ) ?: return resolvedCharOffset
        val lineFirst = targetLayout.lineStartCharOffset(candidate.lineIndex)
        val lineLast = targetLayout.lineEndCaretOffset(candidate.lineIndex)
        val lo = maxOf(lineFirst, rawRange.first)
        val hi = minOf(lineLast, rawRange.last)
        if (lo > hi) return resolvedCharOffset
        val corrected = resolvedCharOffset.coerceIn(lo, hi)
        if (corrected == resolvedCharOffset) return resolvedCharOffset
        val correctedAffinity = targetLayout.affinityForLine(candidate.lineIndex, corrected)
        return if (isAttributedToDisplayPage(
                document, targetParagraphId, corrected, correctedAffinity, candidate.displayPageId
            )
        ) {
            corrected
        } else {
            resolvedCharOffset
        }
    }

    /**
     * [resolveVerticalNeighbor] 후보 탐색 (b) — 같은 표시 페이지 슬라이스 안 인접 entry.
     *
     * [indices] 를 순서대로 보며 첫 non-EMPTY entry(`visibleLines` 비어있지 않음)를 찾는다 —
     * [entries] 안 경계 스냅 절단 유래 EMPTY entry 는 자연히 건너뛰어진다(빈 flow PermanentPage
     * 는 순회 구조상 entries 자체가 0 이라 EMPTY entry 를 만들지 않는다 — 그 경우는
     * [findVerticalNeighborAcrossPages] 가 처리한다). 진입 line 은 역방향 탐색([indices] 의
     * step 이 음수, 즉 Up)이면 그 entry 의 마지막 표시 line, 순방향(Down)이면 첫 표시 line.
     *
     * @param slice 현재 표시 페이지의 [PageTextSlice]
     * @param indices 탐색할 [slice].entries 인덱스 순서
     * @param contentArea 현재 표시 페이지의 contentArea (페이지가 바뀌지 않으므로 그대로 재사용)
     * @return 찾은 [VerticalLineCandidate], 또는 null ([indices] 안에 non-EMPTY entry 없음)
     */
    private fun findVerticalNeighborInSlice(
        slice: PageTextSlice,
        indices: IntProgression,
        contentArea: RectEMU
    ): VerticalLineCandidate? {
        for (idx in indices) {
            val candidateEntry = slice.entries[idx]
            if (candidateEntry.visibleLines.isEmpty()) continue
            val lineIndex = if (indices.step < 0) candidateEntry.visibleLines.last else candidateEntry.visibleLines.first
            return VerticalLineCandidate(slice.ownerPermanentPageId, candidateEntry.paraIndex, lineIndex, contentArea, slice.pageId)
        }
        return null
    }

    /**
     * [resolveVerticalNeighbor] 후보 탐색 (c) — `document.pages` 를 순서대로 전진하며 표시
     * 페이지를 바꿔 찾는다 (부모↔자식 EphemeralPage 경계와 PermanentPage 흐름 경계를 모두 넘는다).
     *
     * [pageIndices] 의 각 페이지에서 [computePageTextSlice] 가 null 이거나 non-EMPTY entry 가
     * 없으면 다음 페이지로 — flow.paragraphs 가 빈 PermanentPage 유래 슬라이스는 entries 자체가
     * non-EMPTY 후보 0 이라 자연히 건너뛰어진다. 진입 line 은 [fromLast] 가 true(Up)면 그 페이지의
     * 마지막 non-EMPTY entry 의 마지막 표시 line, false(Down)면 첫 non-EMPTY entry 의 첫 표시 line.
     *
     * @param document 입력 Document
     * @param pageIndices 탐색할 `document.pages` 인덱스 순서
     * @param fromLast true 면 각 페이지의 마지막 non-EMPTY entry(Up), false 면 첫 non-EMPTY entry(Down)
     * @return 찾은 [VerticalLineCandidate], 또는 null ([pageIndices] 끝까지 non-EMPTY entry 없음 — 문서 끝)
     */
    private fun findVerticalNeighborAcrossPages(
        document: Document,
        pageIndices: IntProgression,
        fromLast: Boolean
    ): VerticalLineCandidate? {
        for (idx in pageIndices) {
            val page = document.pages[idx]
            val pageSlice = computePageTextSlice(document, page.id) ?: continue
            val nonEmptyEntry = if (fromLast) {
                pageSlice.entries.lastOrNull { !it.visibleLines.isEmpty() }
            } else {
                pageSlice.entries.firstOrNull { !it.visibleLines.isEmpty() }
            }
            if (nonEmptyEntry != null) {
                val lineIndex = if (fromLast) nonEmptyEntry.visibleLines.last else nonEmptyEntry.visibleLines.first
                return VerticalLineCandidate(
                    ownerPermanentPageId = pageSlice.ownerPermanentPageId,
                    paraIndex = nonEmptyEntry.paraIndex,
                    lineIndex = lineIndex,
                    contentArea = computeContentArea(page.pageSettings),
                    displayPageId = page.id
                )
            }
        }
        return null
    }

    /**
     * LayoutEngine Spec §10.1 — cursor 의 displayPage Page-local 좌표 query.
     *
     * # 책임
     *
     * `(pageId, paragraphId, charOffset)` 3-tuple 으로부터 cursor 의 Page-local [PointEMU] 산출.
     * [resolveCaretPosition] 본문을 재사용하되 [pageId] 일치 검증 추가 (caret.pageId 와 인자
     * [pageId] 가 다르면 cursor 가 인자 [pageId] 가 아닌 다른 displayPage 에 표시됨 → null).
     *
     * # 알고리즘
     *
     * ```
     * 1. resolveCaretPosition(paragraphId, charOffset) 호출
     * 2. caret == null → null 반환 (paragraph 미발견)
     * 3. caret.pageId != pageId → null 반환 (cursor 가 다른 displayPage 에 표시)
     * 4. PointEMU(x = caret.rect.left, y = caret.rect.top) 반환
     * ```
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
        val caret = resolveCaretPosition(document, paragraphId, charOffset, CursorAffinity.Downstream)
            ?: return null
        if (caret.pageId != pageId) return null
        return PointEMU(x = caret.rect.left, y = caret.rect.top)
    }

    /**
     * LayoutEngine Spec §10.2 — selection (anchor + focus) → displayPage 별 selection rectangle list 산출.
     *
     * # 책임 (책임 I)
     *
     * `(startParagraphId, startCharOffset)` ~ `(endParagraphId, endCharOffset)` 범위의 selection 영역을
     * displayPage 별 [SelectionFragment] list 로 반환. paragraph 가 PermanentPage fit + 자식
     * EphemeralPage viewport 에 걸친 경우, 동일 paragraph 의 line 들이 두 displayPage 별로
     * 분할 — 각 displayPage 마다 별도 [SelectionFragment] 생성.
     *
     * # 알고리즘 (의사코드)
     *
     * ```
     * 1. start / end ParagraphLocation 식별 (findParagraphLocation, charOffset disambiguate)
     * 2. start.containingPermanentPage != end.containingPermanentPage → multi-PermanentPage selection 분기
     * 3. paraIdx (startParaIdx ~ endParaIdx) 순회:
     *    a. paragraph 의 selection char range 산출 (charStart, charEnd)
     *    b. paragraph 가 표시되는 displayPage list 산출 (findDisplayPagesForParaIndex)
     *    c. 각 displayPage 마다:
     *       - lineLayout 조회
     *       - viewport 안 line index 범위 (vpStartLine, vpEndLine)
     *       - selection char range 와 viewport line range 의 교차 line 별 RectEMU 산출
     *       - fragmentsByPageId[displayPage.id] 에 추가
     * 4. document.pages 순서로 SelectionFragment list 빌드
     * ```
     *
     * # multi-page 정밀
     *
     * paragraph 가 두 displayPage (P fit + 자식 EphemeralPage) 에 걸친 경우, 동일 paragraph 의
     * line 들이 두 displayPage 의 viewport 별로 line 단위 분할. 각 displayPage 마다 viewport 안
     * 표시되는 line 들에 대해서만 selection rectangle 산출.
     *
     * # multi-PermanentPage selection
     *
     * selection 이 두 PermanentPage 에 걸친 경우 (예: 페이지 1 ~ 페이지 3), [resolveSelectionBoundsAcrossPermanentPages]
     * 위임. 각 PermanentPage 안에서 단일 PermanentPage selection 알고리즘 재귀 호출 (분기 종료 보장).
     *
     * # 캐시 활용 (책임 K — Tier 1 + Tier 3)
     *
     * - **Tier 1** (lineLayout): paragraph 별 [getOrComputeLineLayout].
     * - **Tier 3** (boundaryMetric): PermanentPage 별 [ensurePageBoundaryMetric].
     * - **신규 캐시 0**: 매번 lookup.
     *
     * # 빈 paragraph 처리
     *
     * 빈 paragraph 도 단일 빈 line 보유 → [computeLineRectsInRange] 가 빈 segments 의 line 에서
     * 빈 list 반환. selection 시각상 0 너비 — 정상 동작.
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
        // 선택 산출은 affinity 를 받지 않는다 — Downstream 명시로 산출을
        // 문자 그대로 보존한다(split 기준점과 같은 사유 — 종전 산출 보존, ADR-0107 5항).
        val startLocation = findParagraphLocation(
            document, startParagraphId, startCharOffset, CursorAffinity.Downstream
        ) ?: return emptyList()
        val endLocation = findParagraphLocation(document, endParagraphId, endCharOffset, CursorAffinity.Downstream)
            ?: return emptyList()

        // Step 2 — multi-PermanentPage selection 분기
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
        // displayPage 당 슬라이스 재구성을 1회로 묶는 호출 스코프 로컬 캐시 (엔진 Tier 캐시 신설
        // 아님 — 위 "캐시 활용" 절의 "신규 캐시 0" 은 엔진 캐시 계열을 뜻한다). paraIndex ×
        // displayPage 이중 루프에서 같은 displayPage 의 슬라이스를 문단 수만큼 반복 재구성하면
        // buildParagraphSliceEntries 의 O(구간 길이) 순회가 선택 문단 수만큼 곱해져 O(n²) 이 된다.
        val sliceByPage = HashMap<PageId, PageTextSlice?>()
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

            // paragraph 가 표시되는 displayPage list (한 paragraph 가 두 displayPage 에 분할 가능)
            val displayPagesForParagraph = findDisplayPagesForParaIndex(
                document = document,
                parentPermanentPage = parentPermanentPage,
                paraIndex = paraIndex
            )

            for (displayPage in displayPagesForParagraph) {
                val contentArea = computeContentArea(displayPage.pageSettings)
                //    (-8 = C 정합): getOrComputeLineLayout /
                // LineLayoutCache.Key.contentWidthEmu Long 격상으로 contentArea.width(Long) 와 동형 정합,
                // `.toInt()` narrow 자연 해소.
                val lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)

                // displayPage 의 viewport 안 line index 범위 + paragraph 시작 Y — computePageTextSlice
                // entry lookup (ADR-0036 단일 생산자). entry 부재(= 이 displayPage 에 이 paragraph 가
                // 표시되지 않음)는 selection 이 displayPage 를 순회하며 묻는 정상 입력이므로 skip
                // (caret 의 fail-loud 처분과 다르다 — §3.4).
                val slice = sliceByPage.getOrPut(displayPage.id) {
                    computePageTextSlice(document, displayPage.id)
                } ?: continue
                val entry = slice.entries.firstOrNull { it.paraIndex == paraIndex } ?: continue
                val viewportStartLine = entry.visibleLines.first
                val viewportEndLine = entry.visibleLines.last

                if (viewportStartLine > viewportEndLine) continue

                // selection char range 와 viewport line range 의 교차 line 별 RectEMU 산출
                val rects = computeLineRectsInRange(
                    lineLayout = lineLayout,
                    charStart = charStart,
                    charEnd = charEnd,
                    viewportStartLine = viewportStartLine,
                    viewportEndLine = viewportEndLine,
                    contentArea = contentArea,
                    paragraphTopInDisplay = entry.topYInContent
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

    // ===== helper — paragraph 위치 식별 (책임 I) =====

    /**
     * paragraph 의 displayPage 식별 (charOffset disambiguate).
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
     *    - charOffset >= lastFitCharInPara → 자식 안. [findChildEphemeralForParaIndexAndCharOffset]
     *      로 자식 검색.
     * 3. paragraph 의 paraIndex == lastFitParaIndex && lastFitCharInPara == 0 → 완전히 자식 안.
     *    [findChildEphemeralForParaIndexAndCharOffset] 로 자식 검색.
     * 4. paragraph 의 paraIndex > lastFitParaIndex → 완전히 자식 chain 안.
     *    [findChildEphemeralForParaIndexAndCharOffset] 로 자식 chain 안 disambiguate.
     *
     * 이 부모 fit 경계 술어(1·2 의 `< lastFitParaIndex` / `lastFitCharInPara > 0` 분기)의 range 형
     * 정의는 [parentFitCharRange] 가 SSoT 다 — 이 메서드 본문은 charOffset 을 포함한 술어라
     * 동치가 `charOffset ≥ 0`(I-CUR1, `com.starpiece.docunote.domain.editor.Cursor`) 위에서만
     * 성립해 그대로 유지한다.
     *
     * # viewport 안 paragraph 시작 line 산출
     *
     * viewport 안 paragraph 시작 line index 는 이 메서드가 산출하지 않는다 — caret / selection
     * 소비자가 [computePageTextSlice] 의 entry(`visibleLines.first`)로 직접 얻는다 (표시 슬라이스
     * 단일 생산자 — ADR-0036).
     *
     * # 캐시 활용
     *
     * Tier 3 [boundaryMetricCache] 활용 — [ensurePageBoundaryMetric] 으로 fresh hit 보장(산출
     * 원본 자기 검증).
     *
     * # affinity 정규화 (ADR-0106 · ADR-0107)
     *
     * [affinity] 가 [CursorAffinity.Upstream] 이면, 이 문단의 소유 [PermanentPage] 자신의
     * `pageSettings` 로 얻은 line 격자에서 `charOffset` 이 비말단·비공 라인의 `endCharOffset`
     * 인지를 [ParagraphLineLayout.upstreamLineIndexOrNull] 로 먼저 검사한다 — 그 결과
     * ([ParagraphLocation.effectiveAffinity])가 부모 fit 술어([parentFitCharRange])와 자식
     * chain 술어([FlowRange.rawCharRangeInParagraph]) 양쪽의 `inclusiveEnd` 를 함께 결정해,
     * 페이지 귀속과 라인 귀속이 같은 정규화 값에서 파생된다(ADR-0107 2항). 이 정규화 격자(소유
     * PermanentPage)가 소비 시점 렌더 격자(표시 Page)와 같다는 전제는 I-EP2 다 — 그 전제가
     * 깨진 문서의 방어는 [resolveCaretPosition]·[locateVisualLine] 의 재질의가 맡는다.
     *
     * @param document 입력 Document
     * @param paragraphId 검색 대상 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset (paragraph 한 페이지 초과 disambiguate 용)
     * @param affinity charOffset 이 wrap 경계일 때 앞 라인(Upstream) / 다음 라인(Downstream) 중
     *        어느 쪽을 겨냥하는지 — 기본값 없음, 페이지 fit 경계도 같은 축을
     *        받는다(ADR-0107)
     * @return 식별된 [ParagraphLocation] 또는 null (paragraph 가 어느 PermanentPage 에도 없음 또는
     *         자식 chain 안에서도 미발견 — I-PP4 위반 케이스 시)
     */
    private fun findParagraphLocation(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): ParagraphLocation? {
        for (page in document.pages) {
            if (page !is PermanentPage) continue
            val paraIndex = page.flow.paragraphs.indexOfFirst { it.id == paragraphId }
            if (paraIndex < 0) continue

            val metric = ensurePageBoundaryMetric(page)

            // 정규화 — Upstream 요청일 때만 소유 PermanentPage 자신의 line 격자를 조회한다
            // (Downstream 요청은 조회 없이 즉시 Downstream — 선택 경로 비용 0).
            val effectiveAffinity = if (affinity == CursorAffinity.Upstream) {
                val ownerContentArea = computeContentArea(page.pageSettings)
                val paragraph = page.flow.paragraphs[paraIndex]
                val ownerLineLayout = getOrComputeLineLayout(paragraph, ownerContentArea.width)
                if (ownerLineLayout.upstreamLineIndexOrNull(charOffset) != null) {
                    CursorAffinity.Upstream
                } else {
                    CursorAffinity.Downstream
                }
            } else {
                CursorAffinity.Downstream
            }
            val inclusiveEnd = effectiveAffinity == CursorAffinity.Upstream

            // 부모 fit 술어 — 인라인 비교를 range 의 contains 로 접은 단일
            // 정의(parentFitCharRange).
            val fitRange = parentFitCharRange(metric, paraIndex, inclusiveEnd)
            if (fitRange != null && charOffset in fitRange) {
                return ParagraphLocation(
                    containingPermanentPage = page,
                    paraIndexInPermanentPage = paraIndex,
                    displayPage = page,
                    effectiveAffinity = effectiveAffinity
                )
            }

            // 자식 EphemeralPage 안 — charOffset 기반 disambiguate
            val childEphemeralPage = findChildEphemeralForParaIndexAndCharOffset(
                document = document,
                parent = page,
                paraIndex = paraIndex,
                charOffset = charOffset,
                inclusiveEnd = inclusiveEnd
            ) ?: return null

            return ParagraphLocation(
                containingPermanentPage = page,
                paraIndexInPermanentPage = paraIndex,
                displayPage = childEphemeralPage,
                effectiveAffinity = effectiveAffinity
            )
        }
        return null
    }

    /**
     * paragraph 가 여러 자식에 걸친 경우 charOffset 으로 disambiguate.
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
     * @param inclusiveEnd 자식 chain 이음매 offset 을 그 앞 자식에 포함할지 — Upstream 정규화가
     *        참일 때만 true(ADR-0107 — 첫 매칭 자식이 이기므로 앞 자식이 이긴다)
     * @return charOffset 을 cover 하는 자식 EphemeralPage, 없으면 마지막 매칭 자식 (boundary 케이스)
     *         또는 null (어느 자식도 cover 안 함 — I-PP4 위반 케이스)
     */
    private fun findChildEphemeralForParaIndexAndCharOffset(
        document: Document,
        parent: PermanentPage,
        paraIndex: Int,
        charOffset: Int,
        inclusiveEnd: Boolean
    ): EphemeralPage? {
        var lastMatchingChild: EphemeralPage? = null
        for (childId in parent.ephemeralPageIds) {
            val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage ?: continue
            val range = child.flowRange.rawCharRangeInParagraph(paraIndex, inclusiveEnd) ?: continue
            lastMatchingChild = child
            if (charOffset in range) {
                return child
            }
        }
        // boundary 케이스 (charOffset == 마지막 자식의 endCharInPara) — 마지막 매칭 자식 반환
        return lastMatchingChild
    }

    /**
     * paragraph 가 표시되는 displayPage list 산출 (multi-page 정밀).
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
     * # multi-page 정밀 케이스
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

        // P fit 영역에 일부라도 포함되는지 검사 — 선택 산출은 affinity 를 받지 않는다
        // (`inclusiveEnd = false` 고정): 산출이 문자 그대로 같아야 하는 계약이다.
        if (parentFitCharRange(metric, paraIndex, inclusiveEnd = false) != null) {
            result.add(parentPermanentPage)
        }

        // 자식 EphemeralPage chain 순회 — flowRange cover 자식 추가
        for (childId in parentPermanentPage.ephemeralPageIds) {
            val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage ?: continue
            if (child.flowRange.coversParaIndex(paraIndex)) {
                result.add(child)
            }
        }
        return result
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
        var lineStartCharOffset = lineLayout.lineStartCharOffset(safeStart)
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
     * 안 부분 폭 ([textMeasurement.measureTextWidth] 위임, EMU 반환) 합산.
     *
     * # boundary 케이스 (segment.widthEMU fast path)
     *
     * - charOffsetInLine == 0 → 0 반환 (line 시작점).
     * - charOffsetInLine 이 segment 의 끝과 정확히 일치 → 누적된 segment.widthEMU 반환 (정밀
     *   재측정 회피 — segment.widthEMU 가 line break 시점의 권위 EMU 값).
     * - charOffsetInLine 이 segment 안 중간 → measureTextWidth (EMU) 로 부분 폭 산출.
     * - charOffsetInLine == line 의 char 합 (또는 초과) → 전체 line.width 반환 (line 끝점).
     * - segments 비어있음 (빈 paragraph / line) → 0 반환.
     *
     * # segment.widthEMU vs measureTextWidth fast path 사유
     *
     * `LineSegment.widthEMU` 는 [ILineBreaker] 가 line break 시점에 산출하여 보유한 권위 EMU 값.
     * `textMeasurement.measureTextWidth` 는 내부적으로 플랫폼 측정 → EMU 변환을 수행하므로 부동
     * 소수점 round-off 가 발생할 수 있음 (line break 시점의 segment.widthEMU 와 미세 차이). segment 끝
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
                        // segment 안 중간 — measureTextWidth 가 EMU Long 직접 반환
                        val partialWidthEmu = textMeasurement.measureTextWidth(
                            format = segment.run.format,
                            text = segment.run.text,
                            start = segment.startOffset,
                            end = segment.startOffset + charOffsetInSegment
                        )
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
     * selection 이 두 PermanentPage 에 걸친 케이스 처리.
     *
     * # 책임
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
     * # 무한 루프 차단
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
    // 상수 (CARET_WIDTH_EMU)
    // =============================================================

    /**
     * caret rectangle width 상수.
     *
     * # 의미
     *
     * caret ([CaretPosition.rect]) 의 [RectEMU.width] = 1 EMU. EMU (English Metric Unit) 1 단위는
     * 시각상 무시할 수 있는 크기 (1 EMU = 1/914,400 inch) 로, 사용자 화면에는 보이지 않는 단순 위치 marker.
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

        /** [logger] 관측 태그(선례: `EditorEngineImpl.TAG`) — [detectSeamMismatch] 가 사용. */
        const val TAG = "LayoutEngineImpl"
    }
}

// ============================================================================
// paragraph split helper 의 메타정보 컨테이너
// ============================================================================

/**
 * paragraph split helper ([LayoutEngineImpl.extractCharRangeWithParagraphSplit]) 의 split
 * 메타정보 컨테이너.
 *
 * # 책임
 *
 * splitMappings 는 [PromotionResult] 반환 표면으로
 * 노출되며 Editor 가 cursor / selection 재매핑에 소비한다. 본 data class 자체는 internal 로
 * 유지된다 (외부 계약은 [PromotionResult] 가
 * 소유) — helper 의 split 동작 자체 (RunId 보존, surrogate pair 안전 보정 등) 를 단위
 * 테스트에서 직접 검증하기 위한 *부수 정보 통로* 로도 겸용된다.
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
 * # 노출 정책
 *
 * 본 data class 자체는 promote 시그니처에 노출되지 않는다 (`LayoutEngineImpl` 의 internal
 * helper 시그니처 `extractCharRangeWithParagraphSplit` 의 Triple 셋째 슬롯에만 등장). 단
 * `splitMappings` 필드 값은 promote 가 [PromotionResult] 로 복사해 외부 계약으로 노출한다 —
 * data class 컨테이너와 필드 값의 노출
 * 범위가 다르다. 본 컨테이너는 value-typed leaf 로 `data class` 를 채택한다 (`equals` /
 * `hashCode` 자동 — invariant 강도 약한 단순 메타정보).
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
// cursor / selection query 의 paragraph 위치 컨테이너
// ============================================================================

/**
 * paragraph 의 displayPage 위치 — `findParagraphLocation` 결과 컨테이너.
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
 *   기준으로 수행. viewport 시작 line index 는 이 컨테이너가 보유하지 않는다 — caret / selection
 *   소비자가 [LayoutEngineImpl.computePageTextSlice] 의 entry(`visibleLines.first`)로 직접 얻는다
 *   (표시 슬라이스 단일 생산자 — ADR-0036).
 * @property effectiveAffinity 정규화된 [CursorAffinity] — 요청 affinity 가
 *   [CursorAffinity.Upstream] 이고 소유 [containingPermanentPage] 의 line 격자에서 그 charOffset 이
 *   비말단·비공 라인의 `endCharOffset` 일 때만 [CursorAffinity.Upstream], 그 외(요청이
 *   Downstream 이거나 Upstream 요청이 무효)에는 [CursorAffinity.Downstream]. [displayPage]
 *   와 [paraIndexInPermanentPage] 는 이 값에서 파생된 같은 판단을 공유한다 — 페이지 귀속과
 *   라인 귀속이 서로 다른 정규화를 쓰지 않는다(ADR-0107 2항).
 *
 * # 동작 정밀
 *
 * - displayPage 는 PermanentPage / EphemeralPage 만 가능하다.
 * - paragraph 가 P fit + 자식 EphemeralPage 에 걸친 경우,
 *   [LayoutEngineImpl.findParagraphLocation] 이 charOffset 으로 disambiguate 하여 단일
 *   displayPage 를 반환한다. Selection 시 [LayoutEngineImpl.findDisplayPagesForParaIndex] 가
 *   모든 displayPage list 를 별도 산출한다.
 * - 본 컨테이너는 value-typed leaf 로 `data class` 를 채택한다 (invariant 강도 약한 단순 위치
 *   메타정보).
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
    val effectiveAffinity: CursorAffinity
)

// ============================================================================
// raw 귀속 구간 helper
// ============================================================================

/**
 * [paraIndex] 가 이 [FlowRange] 의 char-level 구간 안에 있는지 — [LayoutEngineImpl] 의 자식
 * cover 가드(`findChildEphemeralForParaIndexAndCharOffset`·`findDisplayPagesForParaIndex`)가
 * 복제해 두던 3줄과 동치인 단일 정의.
 *
 * `paraIndex == endParaIndex && endCharInPara == 0` 이면 이 [FlowRange] 는 그 paragraph 를
 * 포함하지 않는다(다음 paragraph 직전까지의 경계 표현, FlowRange 문서 참조).
 */
private fun FlowRange.coversParaIndex(paraIndex: Int): Boolean =
    paraIndex >= startParaIndex &&
        paraIndex <= endParaIndex &&
        !(paraIndex == endParaIndex && endCharInPara == 0)

/**
 * 이 [FlowRange] 가 [paraIndex] 안에서 가리키는 raw char 구간(end exclusive) — [coversParaIndex]
 * 가 false 면 null.
 *
 * [paraIndex] 가 시작 paragraph 면 `startCharInPara` 부터, 아니면 `0` 부터. [paraIndex] 가 종료
 * paragraph 면 `endCharInPara` 까지(exclusive), 아니면 `Int.MAX_VALUE` 까지(paragraph 의 모든
 * char).
 */
private fun FlowRange.rawCharRangeInParagraph(paraIndex: Int, inclusiveEnd: Boolean): IntRange? {
    if (!coversParaIndex(paraIndex)) return null
    val start = if (paraIndex == startParaIndex) startCharInPara else 0
    val end = if (paraIndex == endParaIndex) endCharInPara else Int.MAX_VALUE
    return if (paraIndex == endParaIndex && inclusiveEnd) start..end else start until end
}

/**
 * [metric] 이 표현하는 부모 fit 경계가 [paraIndex] 에 부여하는 raw char 구간 —
 * [LayoutEngineImpl.findDisplayPagesForParaIndex] 가 복제해 두던 fit 술어의 range 형 정의.
 *
 * [paraIndex] 가 fit 경계 전이면 문단 전체([Int.MIN_VALUE], `MAX)` — 호출부
 * ([LayoutEngineImpl.findParagraphLocation])가 `charOffset` 을 coerce 하기 전에 이 술어를
 * 묻으므로 음수 입력도 이 arm 을 통과해야 한다), fit 경계 paragraph 이며 fit 문자수가 0
 * 초과면 그 앞부분(`[0, lastFitCharInPara)`, [inclusiveEnd] 면 그 경계 문자까지 포함한
 * `[0, lastFitCharInPara]` — upstream 정규화가 그 경계 offset 을 이 부모로 남긴다, ADR-0107),
 * 그 외에는 이 부모로 귀속되지 않는다(null).
 */
private fun parentFitCharRange(metric: PageBoundaryMetric, paraIndex: Int, inclusiveEnd: Boolean): IntRange? = when {
    paraIndex < metric.lastFitParaIndex -> Int.MIN_VALUE until Int.MAX_VALUE
    paraIndex == metric.lastFitParaIndex && metric.lastFitCharInPara > 0 ->
        if (inclusiveEnd) 0..metric.lastFitCharInPara else 0 until metric.lastFitCharInPara
    else -> null
}

/**
 * [LayoutEngineImpl.resolveVerticalNeighbor] 이 후보 탐색 중 찾은 착지 시각 라인 — owner
 * PermanentPage 식별자 + 그 flow 안 paraIndex + line index + 그 line 격자를 산출할 contentArea +
 * 이 후보가 발견된 표시 페이지 식별자.
 *
 * `ownerPermanentPageId`/`paraIndex` 는 [PageTextSlice]/[ParagraphSliceEntry] 와 같은 식별
 * 방식(문단 원본 소유 PermanentPage + flow 안 절대 index)을 그대로 쓴다 — 최종 단계에서
 * `document.pages.first { it.id == ownerPermanentPageId }` 로 실제 [Paragraph] 를 얻는다.
 *
 * `displayPageId` 는 이 질의 1회 안에서만 사는 지역 값이며 [VisualLineNeighbor] 에 실리지
 * 않는다 — 표시 페이지 권위는 [LayoutEngineImpl.resolveCaretPosition] 하나다(ADR-0037). 산출
 * offset 이 이 표시 페이지로 귀속되는지 재확인하는 재료로만 쓰인다(ADR-0064).
 *
 * @see LayoutEngineImpl.resolveVerticalNeighbor
 */
private data class VerticalLineCandidate(
    val ownerPermanentPageId: PageId,
    val paraIndex: Int,
    val lineIndex: Int,
    val contentArea: RectEMU,
    val displayPageId: PageId
)
