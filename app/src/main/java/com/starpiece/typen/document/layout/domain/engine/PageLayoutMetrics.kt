package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.cache.LineLayoutCache
import com.starpiece.typen.document.layout.domain.cache.PageBoundaryCache
import com.starpiece.typen.document.PageBoundaryMetric
import com.starpiece.typen.document.PageTextSlice
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.ParagraphSliceEntry
import com.starpiece.typen.platform.logging.api.Logger

/**
 * 레이아웃 엔진의 캐시 소유자 — 문단 line layout(Tier 1) · PermanentPage boundary metric(Tier 3) ·
 * 이음매 불일치 채록 억제 맵을 단독으로 보유하고, 그 위의 계산(contentArea · line layout · fit 경계 ·
 * 표시 슬라이스)과 무효화 진입점을 제공한다 (LayoutEngine Spec §3 · §3.4.2 · §12 — 책임 A · K).
 *
 * 캐시는 이 객체 밖으로 나가지 않는다 — 다른 협력 객체는 이 객체의 API 로만 캐시를 거친다. 문서 분배
 * ([FlowPagination])는 contentArea · fit 경계 계산 · PermanentPage layout 기록 · 문단 line layout
 * 무효화를, 질의 객체([ParagraphLocator] · [TextHitTester] · [CaretQueries] · [SelectionGeometry])는
 * contentArea · line layout · 표시 슬라이스 · boundary metric 조회를 이 객체에 맡긴다. 격상
 * ([PagePromotion])은 분배를 거쳐 reflow 하므로 이 객체를 직접 쓰지 않는다. 이 객체를 쓰는 협력 객체는
 * 한 엔진 안에서 같은 인스턴스를 공유하므로 레이아웃 · 렌더 · 질의가 같은 line 격자를 본다.
 *
 * # 3-tier 캐시 (§12)
 *
 *   - **Tier 1** (Paragraph lineLayout) — [LineLayoutCache] (capacity = `cacheConfig.maxLineLayoutEntries`,
 *     spec default 2,000). 키: `(ParagraphId, contentWidthEmu, contentHash)`.
 *   - **Tier 2** (Run baseline · 텍스트 높이) — 이 객체는 보유하지 않는다(spec §12.2).
 *     `TextMeasurement` 구현체(`typography` 의 `AndroidTextMeasurement` · `PaintPool`)가 자체
 *     캐시를 관리하고, 그 수명은 측정 스택(측정 풀 인스턴스)과 같다 — 폰트 자산 또는 측정 정준 DPI
 *     상수 변경은 측정 스택 재조립으로 흡수된다. [LayoutCacheConfig.maxBaselineEntries] 는 정보적
 *     필드다.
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
 * @param lineBreaker 줄 바꿈 계산 (Tier 1 miss 시 위임)
 * @param cacheConfig Tier 1 · Tier 3 entry 한도
 * @param logger 이음매 불일치([detectSeamMismatch] — spec §3.4.2 규칙 3, I-LE3) 관측 채널. 조립 지점별 주입
 *   정책은 [com.starpiece.typen.document.layout.domain.LayoutEngineImpl] 의 `logger` 가 소유한다
 */
internal class PageLayoutMetrics(
    private val lineBreaker: ILineBreaker,
    cacheConfig: LayoutCacheConfig,
    private val logger: Logger,
    private val linePlacement: LineHorizontalPlacement
) {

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
     * 키: [PageId]. 값: [PageBoundaryMetric] (contentArea + lastFitParaIndex/CharInPara)
     * + entry provenance(산출 원본 `TextFlow` 참조).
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
     * [detectSeamMismatch] 채록 억제 — 부모 [PageId] 별 마지막으로 채록한
     * `(parentEnd, childStart)` 스냅 튜플 조합.
     *
     * 감지 지점은 프레임마다·부모마다 지나는 경로라, 격자 발산이 지속되면 같은 불일치가 매
     * 프레임 재채록돼 프레임 예산을 해친다. 조합이 이전 채록과 같으면 재채록하지 않는다 — 튜플
     * 조합이 바뀔 때만(상태 변화 시점마다) 다시 1건 남긴다. [invalidateAllCaches] /
     * [invalidatePageBoundaryFor] 가 대응 항목을 함께 초기화한다.
     */
    private val seamMismatchLastLogged: MutableMap<PageId, Pair<Pair<Int, Int>, Pair<Int, Int>>> =
        mutableMapOf()

    /**
     * LayoutEngine Spec §3.1 — `contentArea` 산출.
     *
     * `pageSettings.pageSize - margins` 의 직사각형을 Page-local EMU 좌표 [RectEMU] 로 반환한다.
     *
     * [com.starpiece.typen.document.PageSize] / [com.starpiece.typen.document.PageMargins]
     * 의 EMU 값([com.starpiece.typen.document.Emu])과 [RectEMU] 의 네 좌표(`Long`)는 모두 정수 EMU — Custom 페이지를 포함한 임의 치수를
     * narrowing 손실 없이 그대로 전달한다.
     *
     * @param pageSettings Page 의 설정 (pageSize + margins)
     * @return contentArea (Page-local EMU)
     */
    fun computeContentArea(pageSettings: PageSettings): RectEMU {
        // PageMargins / PageSize 의 정수 EMU 를 narrow 없이 RectEMU 좌표로 옮긴다
        val left = pageSettings.margins.left.value
        val top = pageSettings.margins.top.value
        val right = (pageSettings.pageSize.widthEmu - pageSettings.margins.right).value
        val bottom = (pageSettings.pageSize.heightEmu - pageSettings.margins.bottom).value
        return RectEMU(left = left, top = top, right = right, bottom = bottom)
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
     * # 산출
     *
     * [getOrComputeLineLayout] 위임 — miss 면 `lineBreaker.calculateLineLayout(paragraph, contentWidthEmu)`
     * 결과에 [LineHorizontalPlacement.place] 가 줄 가로 배치를 채운 레이아웃이다.
     *
     * @param document 입력 문서 (paragraphId 검색용)
     * @param paragraphId 조회 대상 paragraph 식별자
     * @param contentWidthEmu 줄 바꿈 기준 너비 (EMU, 일반적으로 [computeContentArea]
     *                        결과의 width). interface + 내부 [getOrComputeLineLayout] /
     *                        [com.starpiece.typen.document.ILineBreaker] /
     *                        [LineLayoutCache.Key.contentWidthEmu] 모두 같은 EMU 폭으로 처리.
     * @return 캐시 또는 신규 산출된 [ParagraphLineLayout], paragraph 가 Document 안에 없으면 null
     */
    fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Emu
    ): ParagraphLineLayout? {
        val paragraph = findParagraph(document, paragraphId) ?: return null
        return getOrComputeLineLayout(paragraph, contentWidthEmu)
    }

    /**
     * LayoutEngine Spec §12.4 — Tier 1 + Tier 3 캐시 전체 evict.
     *
     * # 호출 시점
     *
     * - `TextMeasurement` 구현체 변경 (측정 정준 DPI 상수 또는 폰트 자산 변경)
     * - 글로벌 lineSpacing 정책 변경
     * - 디버깅 / 테스트 목적의 강제 무효화
     *
     * # Tier 2 (Run baseline) — 위임 영역
     *
     * Tier 2 는 본 클래스 자체 캐시 보유 X (spec §12.2). 본 메서드는 Tier 2 evict 호출 안 함 —
     * `TextMeasurement` 구현체 (`AndroidTextMeasurement` / `PaintPool`) 가 자체 정책으로 evict.
     *
     * # Tier 2 의 수명
     *
     * Tier 2(측정 풀의 Typeface · FontMetric LRU)를 비우는 공개 API 는 없다. 그 캐시는 측정 스택(측정 풀 인스턴스)과
     * 수명이 같아, 폰트 자산 또는 측정 정준 DPI 상수 변경은 측정 스택 재조립으로 흡수된다.
     */
    fun invalidateAllCaches() {
        lineLayoutCache.clear()
        boundaryMetricCache.clear()
        seamMismatchLastLogged.clear()
    }

    /**
     * PermanentPage 의 layout 산출 + 캐시 갱신.
     *
     * 1. contentArea 산출 ([computeContentArea])
     * 2. P.flow.paragraphs 순회 — 각 paragraph 의 line layout 산출 + Tier 1 store (fit 경계 뒤
     *    문단까지 전량 — 이후 질의 · 렌더의 Tier 1 hit)
     * 3. computeFitRange(P) — char-level boundary 검출
     * 4. PageBoundaryMetric store (Tier 3)
     *
     * @param page PermanentPage
     */
    fun computeAndCachePermanentPageLayout(page: PermanentPage) {
        val contentArea = computeContentArea(page.pageSettings)
        // getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu /
        // ILineBreaker.calculateLineLayout 은 모두 EMU 폭을 받으므로 contentArea.width 를
        // narrow 없이 넘긴다.
        val contentWidthEmu = Emu(contentArea.width)
        val paragraphs = page.flow.paragraphs

        // paragraph 별 line layout 산출 + Tier 1 캐시 store
        for (paragraph in paragraphs) {
            getOrComputeLineLayout(paragraph, contentWidthEmu)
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
                lastFitCharInPara = lastFitCharInPara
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
     * (fit 산식 1벌화 — 두 판정의 spaceBefore/spaceAfter 취급이 같다).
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
     *   다음 paragraph 로 진행한다 (위임의 자연 귀결)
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
    fun computeFitRange(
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
     * 2. miss 시 [lineBreaker.calculateLineLayout] 호출 후 [LineHorizontalPlacement.place] 로 줄마다의
     *    가로 배치(정렬 · 첫 줄 들여쓰기 · 양쪽 정렬 간격)를 채운다 — 캐시에는 배치까지 끝난 레이아웃이 들어간다.
     *    위임 안에서 `TextMeasurement` 가 호출되며, 이때의 baseline / height 측정 cache (Tier 2)
     *    는 `TextMeasurement` 자체 정책 (spec §12.2 위임).
     * 3. 결과 store + 반환. capacity 초과 시 가장 오래 사용되지 않은 entry 자동 evict
     *    ([LineLayoutCache.removeEldestEntry] 위임).
     *
     * @param paragraph 산출 대상 paragraph
     * @param contentWidthEmu 줄 바꿈 기준 너비 (EMU)
     * @return [ParagraphLineLayout] (캐시 또는 신규 산출)
     */
    fun getOrComputeLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Emu
    ): ParagraphLineLayout {
        val key = LineLayoutCache.Key(
            paragraphId = paragraph.id,
            contentWidthEmu = contentWidthEmu,
            contentHash = lineLayoutContentHash(paragraph)
        )
        lineLayoutCache.get(key)?.let { return it }
        val computed = linePlacement.place(
            layout = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu),
            format = paragraph.format,
            contentWidthEmu = contentWidthEmu
        )
        lineLayoutCache.put(key, computed)
        return computed
    }

    /**
     * [LineLayoutCache.Key.contentHash] 조립 — line-layout 에 영향하는 paragraph 콘텐츠의 구조 해시.
     *
     * paragraph 의 line 분할 결과에 영향하는 모든 입력을 망라한다:
     *   - `paragraph.format` — `ParagraphFormat` 전체 해시 (alignment / lineSpacing / leftIndent /
     *     firstLineIndent 등 line-break 폭·높이와 줄 가로 배치에 영향하는 필드를 subsume).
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
     * 성립한다. 수식은 Run 의 수식 조각이라 그 소스 digest · 표시 형식 · 저장 결과의 키(결과가 없으면 0)도
     * 해시 입력이다 — 수식 자리는 모두 같은 대체 문자라 텍스트만으로는 고친 수식의 폭 · 높이를 가르지 못한다. Run 에
     * 줄 레이아웃에 닿는 필드가 새로 생기면 본 해시 입력 도메인을 반드시 재검토해야 한다 — 미검토 시 해시가 조용히
     * 불완전해져 stale 렌더가 재발한다.
     *
     * @param paragraph 해시 대상 paragraph
     * @return line-layout 영향 콘텐츠 (runs + format) 의 32-bit 구조 해시
     */
    private fun lineLayoutContentHash(paragraph: Paragraph): Int {
        var h = paragraph.format.hashCode()
        for (run in paragraph.runs) {
            h = 31 * h + run.text.hashCode()
            h = 31 * h + run.format.hashCode()
            val formula = run.formula
            if (formula != null) {
                h = 31 * h + formula.sourceDigest.hashCode()
                h = 31 * h + formula.display.hashCode()
                h = 31 * h + (formula.layout?.key?.hashCode() ?: 0)
            }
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
     * @return [PageBoundaryMetric] (캐시 hit) 또는 null (캐시 miss — [FlowPagination.layoutDocument] 미호출)
     */
    @Suppress("unused")
    fun getBoundaryMetric(pageId: PageId): PageBoundaryMetric? =
        boundaryMetricCache.get(pageId)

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
     * [com.starpiece.typen.document.ParagraphLineLayout.findLineBoundaryIndex] 로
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
    fun computeFitRangeForViewport(
        paragraphs: List<Paragraph>,
        startPara: Int,
        startChar: Int,
        endPara: Int,
        endChar: Int,
        contentArea: RectEMU
    ): Pair<Int, Int> {
        // getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu /
        // ILineBreaker.calculateLineLayout 은 모두 EMU 폭을 받으므로 contentArea.width 를
        // narrow 없이 넘긴다.
        val contentWidthEmu = Emu(contentArea.width)
        val contentHeight = Emu(contentArea.height)
        var accumulatedHeight = Emu.ZERO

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
                    // (폭 축 LineBreaker 의 강제 1문자 배치와 대칭 — layout-engine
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
    fun invalidateLineLayoutForParagraphs(paragraphIds: Set<ParagraphId>) {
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
    fun invalidatePageBoundaryFor(pageIds: Set<PageId>) {
        boundaryMetricCache.invalidateForPages(pageIds)
        seamMismatchLastLogged.keys.removeAll(pageIds)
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
     * # 문단 배치 규약 — 소비자는 다시 유도하지 않는다
     *
     * [buildParagraphSliceEntries] 가 구간 안 문단을 spaceBefore 진입 가산 / lineRangeStart·End
     * 규약 / partialHeight+spaceAfter advance 로 배치한다. 텍스트 hit test([TextHitTester.hitTestText]) ·
     * caret · 선택 질의와 렌더러는 이 entry 를 순회할 뿐 배치를 다시 유도하지 않는다. `lastPara` 를
     * `paragraphs.lastIndex` 로 clamp 하는 한 줄이 마지막 문단 판정을 `paragraphs` 범위 안에 묶는다.
     * 빈 문단(line 0)은 [buildParagraphSliceEntries] 의 "경계 케이스"가 규정하는 대로 spacing 을
     * 소비하지 않는 것이 슬라이스 계약의 의도다.
     *
     * # I-EP4 위반 입력의 처분
     *
     * `flowRange`(`startParaIndex > endParaIndex`)가 I-EP4 를 위반하는 입력은
     * [buildParagraphSliceEntries] 의 순회 범위가 비어 entries 빈 list 로 수렴하며 예외를
     * 던지지 않는다 — 불변식 검증 자체는 `DocumentValidator` 소관이고, 본 메서드는 layout-engine
     * Spec §13.1 "default body 정책" 의 nullable query null 완화와 같은 결을 따른다.
     *
     * @return [PageTextSlice], 또는 null (Page 미발견 / EphemeralPage orphan)
     */
    fun computePageTextSlice(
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
            contentWidthEmu = Emu(contentArea.width)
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
            contentWidthEmu = Emu(contentArea.width)
        )
        val childStart = snapToLineBoundaryTuple(
            paragraphs = parentPermanent.flow.paragraphs,
            paraIndex = child.flowRange.startParaIndex,
            charInPara = child.flowRange.startCharInPara,
            contentWidthEmu = Emu(contentArea.width)
        )
        val comparison = compareValuesBy(parentEnd, childStart, { it.first }, { it.second })
        if (comparison == 0) return
        val lastLogged = seamMismatchLastLogged[parentPermanent.id]
        if (lastLogged != null && lastLogged.first == parentEnd && lastLogged.second == childStart) return
        seamMismatchLastLogged[parentPermanent.id] = parentEnd to childStart
        val kind = if (comparison < 0) "loss" else "dup"
        logger.warning(
            LAYOUT_ENGINE_LOG_TAG,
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
        contentWidthEmu: Emu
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
     * 높이를 산출한다 (배치 규약 — spaceBefore 진입 가산 / lineRangeStart·End 산식 /
     * partialHeight+spaceAfter advance).
     *
     * # `lastPara` clamp
     *
     * `endCharInPara == 0` 이면 구간은 `endParaIndex` 이전 문단까지만 포함하므로
     * `lastPara = endParaIndex - 1`. 이 값을 `paragraphs.lastIndex` 로 추가 clamp 해
     * `endParaIndex >= paragraphs.size` (I-EP4 위반 입력)에서도 순회가 `paragraphs` 범위를 넘지 않고
     * 마지막 문단에서 끝나게 한다.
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
        contentWidthEmu: Emu
    ): List<ParagraphSliceEntry> {
        val lastPara = (if (endCharInPara > 0) endParaIndex else endParaIndex - 1)
            .coerceAtMost(paragraphs.lastIndex)
        val entries = mutableListOf<ParagraphSliceEntry>()
        var acc = Emu.ZERO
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
                    partialHeight = Emu.ZERO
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
    ): Emu {
        if (lineLayout.lines.isEmpty()) return Emu.ZERO
        var partialHeight = Emu.ZERO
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
     * [computePageTextSlice] 의 Permanent arm · caret displayPage 산출(`findParagraphLocation`)
     * · `findDisplayPagesForParaIndex` 가 전부 본 메서드를 거친다. `page.flow`
     * identity 와 `contentArea` 가 캐시된 entry 의 산출 원본과 일치할 때만 캐시 값을 신뢰하고,
     * 그 외(부재 · 다른 `flow` 인스턴스 · 다른 `contentArea`)에는 [computeAndCachePermanentPageLayout]
     * 으로 동기 재산출한다. 이 자기 검증이 호출자의 무효화 규율에 기대지 않고 정합을 보장한다 —
     * 재생성 직후 첫 composition 1프레임 · 매체 export 스택처럼 다른 [com.starpiece.typen.document.layout.domain.LayoutEngineImpl] 인스턴스가
     * 같은 [Document] 를 질의하는 경우를 포함해, 어느 [com.starpiece.typen.document.layout.domain.LayoutEngineImpl] 인스턴스가 어느 시점의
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
    fun ensurePageBoundaryMetric(page: PermanentPage): PageBoundaryMetric {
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

    companion object {
        /**
         * 사전적 (lexicographic) tuple 비교 — `(aPara, aChar)` vs `(bPara, bChar)`.
         *
         * - 음수: `(aPara, aChar) < (bPara, bChar)`
         * - 0: 동등
         * - 양수: `(aPara, aChar) > (bPara, bChar)`
         *
         *  Auto-Creation 의 cascading + I-LE1 검증 + viewport 상한 검사에서 사용.
         */
        fun compareTuple(aPara: Int, aChar: Int, bPara: Int, bChar: Int): Int {
            if (aPara != bPara) return aPara.compareTo(bPara)
            return aChar.compareTo(bChar)
        }
    }
}
