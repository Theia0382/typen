package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * Page-First Domain Model (v2) 의 LayoutEngine 표준 구현.
 *
 * # 책임 영역 (본 Iter 2 — DOCUNOTE-152)
 *
 * spec v0.3 §3 ~ §6 + §12 의 알고리즘을 v2 entity (DOCUNOTE-150 산출물) 위에서 직접 구현:
 *   - **A**: Layout 계산 (TextFlow → Page Layout — §3) → **Stage 2 영역 (본 파일 본 Stage)**
 *   - **B**: EphemeralPage 자동 생성 (Auto-Creation — §4) → Stage 3 영역
 *   - **C**: EphemeralPage 자동 소멸 (Auto-Disposal — §5) → Stage 3 영역
 *   - **D**: Reflow (§6) → Stage 4 영역
 *   - **J**: PermanentPage 별 흐름 격리 (I-FP5 자연 보장 — §6.4) → Stage 4 영역
 *   - **K**: 3-tier 캐시 (§12) → Stage 5 영역 (본 Stage 는 단순 in-memory map)
 *
 * 책임 영역 외 (E / F / G / H — 격상 / Split / Merge / Hit Test / cursor query) 는 인터페이스
 * default body `TODO("DOCUNOTE-XXX")` 사용 — 본 클래스 override 없음 (DI5 옵션 B).
 *
 * # Stage 2 산출 (책임 A)
 *
 * 본 Stage 는 LayoutEngine spec v0.3 §3 의 Layout 계산 알고리즘을 구현한다:
 *   - [computeContentArea] — pageSettings → contentArea (margins 적용)
 *   - [layoutDocument] — 문서 전체 layout 계산 + 캐시 갱신 (Auto-Creation/Disposal 은 Stage 3 가 본문 채움)
 *   - [getLineLayout] — Tier 1 (lineLayout) 캐시 hit / miss + ILineBreaker 위임
 *   - [computeFitRange] — char-level boundary 검출 (spec §3.4)
 *   - [getBoundaryMetric] — Tier 3 (boundaryMetric) 조회
 *
 * # 본 Stage 영역 외
 *
 * 다음 메서드는 본 Stage 에서 본문 작성 금지:
 *   - [applyTextFlowChange] — Stage 4 (Reflow)
 *   - [invalidateAllCaches] — Stage 5 (3-tier 캐시 본격 구현 시 정밀화). 본 Stage 는 simple
 *     map clear 만 제공
 *   - v1 호환 wrapper 7 메서드 — Stage 6
 *
 * # 캐시 정책 (본 Stage 단순 구현)
 *
 * Stage 5 의 LRU 본격 구현 전, 본 Stage 는 unbounded `mutableMapOf` 두 개로 임시 캐시:
 *   - [lineLayoutCache] — Tier 1 (paragraphId × contentWidthEmu × lineSpacing)
 *   - [boundaryMetricCache] — Tier 3 (PageId)
 *
 * Tier 2 (Run baseline) 는 `ITextMeasurement` 위임 영역 (UDQ-3) — 본 클래스 자체 캐시 보유 X.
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
 * @property cacheConfig 3-tier LRU 캐시 entry 한도 설정 (default: spec v0.3 §13.2). 본 Stage 는
 *                      한도 검증 미적용 (Stage 5 본격 구현 시 LRU 도입).
 *
 * @see LayoutEngine
 * @see ITextMeasurement
 * @see ILineBreaker
 * @see LayoutCacheConfig
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3</a>
 */
class LayoutEngineImpl(
    private val textMeasurement: ITextMeasurement,
    private val lineBreaker: ILineBreaker,
    private val defaultDpi: Float = CoordinateSystem.DEFAULT_DPI,
    @Suppress("unused") private val cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
) : LayoutEngine {

    // ===== 캐시 (Stage 2 — 단순 in-memory map, Stage 5 가 LRU 로 정밀화) =====

    /**
     * Tier 1 (lineLayout) 캐시 키 — paragraph × contentWidth × lineSpacing.
     *
     * lineSpacing 은 [com.starpiece.docunote.domain.document.model.ParagraphFormat.lineSpacing]
     * 값을 직접 키 component 로 사용. Stage 5 의 LRU 에서 동일 키 형식 유지.
     */
    private data class LineLayoutCacheKey(
        val paragraphId: ParagraphId,
        val contentWidthEmu: Int,
        val lineSpacing: Float
    )

    /**
     * Tier 1 (lineLayout) 캐시. Stage 2 단순 unbounded map — Stage 5 가 LRU 도입.
     *
     * 무효화 정책 (spec §12.4):
     *   - paragraph 변경 시 해당 paragraphId entry evict
     *   - pageSettings 변경 시 해당 PermanentPage 의 모든 paragraph entry evict
     *   - ITextMeasurement 변경 시 전체 evict ([invalidateAllCaches] — Stage 5)
     */
    private val lineLayoutCache: MutableMap<LineLayoutCacheKey, ParagraphLineLayout> = mutableMapOf()

    /**
     * Tier 3 (PageBoundaryMetric) 캐시. Stage 2 단순 unbounded map.
     *
     * 무효화 정책 (spec §12.4): `flow.paragraphs` 변경 / pageSettings 변경 / 자식 chain 변경 시
     * 해당 PageId entry evict. 전체 evict 는 [invalidateAllCaches] (Stage 5).
     */
    private val boundaryMetricCache: MutableMap<PageId, PageBoundaryMetric> = mutableMapOf()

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
     * spec v0.3 §3 — 문서 전체 layout 계산.
     *
     * 본 Stage 2 영역 — 모든 PermanentPage 에 대해 line layout / boundary metric 캐시 갱신.
     * Auto-Creation (§4) / Auto-Disposal (§5) 의 본문은 Stage 3 영역 — 본 Stage 는 입력
     * Document 를 그대로 반환 (캐시만 갱신).
     *
     * # 처리 (Stage 2 영역)
     *
     * 1. Document.pages 안 모든 PermanentPage 순회
     * 2. 각 PermanentPage P 마다:
     *    a. contentArea 산출 ([computeContentArea])
     *    b. P.flow.paragraphs 의 각 paragraph 에 대해 line layout 산출 + Tier 1 캐시 store
     *    c. boundary metric (lastFitParaIndex, lastFitCharInPara, paragraphTopOffsets) 산출 +
     *       Tier 3 캐시 store
     * 3. EphemeralPage 들에 대해 부모 PermanentPage 의 캐시 결과 재사용 — 별도 산출 없음
     * 4. 입력 Document 그대로 반환 (Stage 3 가 Auto-Creation 본문 추가 시 새 Document 반환)
     *
     * # 본 Stage 영역 외 (Stage 3 추가 영역)
     *
     * - PermanentPage P 에 대해 `computeFitRange(P)` 결과가 (`flow.paragraphs.size`, 0) 미만이면
     *   `autoCreateForPermanentPage(P)` 호출 → 자식 EphemeralPage chain 생성
     * - 자식 EphemeralPage 들의 빈 char range 는 `autoDisposeForPermanentPage(P)` 호출 → 제거
     *
     * @param document 입력 문서
     * @return 본 Stage 는 입력 그대로 반환 (Stage 3 가 Auto-Creation/Disposal 후 새 Document 반환)
     */
    override fun layoutDocument(document: Document): Document {
        for (page in document.pages) {
            if (page is PermanentPage) {
                computeAndCachePermanentPageLayout(page)
            }
            // EphemeralPage 는 부모 PermanentPage 의 캐시 결과 재사용 — 별도 처리 없음.
            // 자식 EphemeralPage 의 boundary metric 자체는 §3.4 의 viewport 한정 분배 결과
            // (Stage 3 의 Auto-Creation 알고리즘 영역). 본 Stage 는 PermanentPage 의 boundary
            // 만 산출.
        }
        return document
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
     * 캐시 전체 무효화 (본 Stage 단순 구현).
     *
     * Stage 5 의 LRU 본격 구현 시 정밀화. 본 Stage 는 두 캐시 map 의 `clear()` 만 수행.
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

        // Tier 3 (PageBoundaryMetric) 캐시 store
        boundaryMetricCache[page.id] = PageBoundaryMetric(
            pageId = page.id,
            contentArea = contentArea,
            lastFitParaIndex = lastFitParaIndex,
            lastFitCharInPara = lastFitCharInPara,
            paragraphTopOffsets = paragraphTopOffsets.toList()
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
     * Tier 1 (lineLayout) 캐시 조회 / 산출 / store.
     *
     * 1. 캐시 키 (paragraphId × contentWidthEmu × lineSpacing) 으로 hit 확인
     * 2. miss 시 [lineBreaker.calculateLineLayout] 호출 ([defaultDpi] 위임)
     * 3. 결과 store + 반환
     *
     * @param paragraph 산출 대상 paragraph
     * @param contentWidthEmu 줄 바꿈 기준 너비 (EMU)
     * @return [ParagraphLineLayout] (캐시 또는 신규 산출)
     */
    private fun getOrComputeLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Int
    ): ParagraphLineLayout {
        val key = LineLayoutCacheKey(
            paragraphId = paragraph.id,
            contentWidthEmu = contentWidthEmu,
            lineSpacing = paragraph.format.lineSpacing
        )
        lineLayoutCache[key]?.let { return it }
        val computed = lineBreaker.calculateLineLayout(paragraph, contentWidthEmu, defaultDpi)
        lineLayoutCache[key] = computed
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
        boundaryMetricCache[pageId]

    // ===== Stage 4 영역 (책임 D — Reflow) =====

    override fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphId>
    ): Document =
        TODO("DOCUNOTE-152 Iter 2 Stage 4 — Reflow 4-step + I-FP5 흐름 격리")

    // ===== v1 호환 wrapper (DI7 옵션 A — Stage 6 영역) =====

    @Deprecated(
        message = "Use layoutDocument(document): Document. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("layoutDocument(document)")
    )
    override fun calculateLayout(document: Document) {
        TODO("DOCUNOTE-152 Iter 2 Stage 6 — v1 wrapper: layoutDocument 결과를 mutable state 에 저장")
    }

    @Deprecated(
        message = "Use Document.pages directly. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("document.pages")
    )
    override fun getPages(): List<Page> =
        TODO("DOCUNOTE-152 Iter 2 Stage 6 — v1 wrapper: 마지막 layoutDocument 결과의 pages 반환")

    @Deprecated(
        message = "Use Document.pages.size directly. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("document.pages.size")
    )
    override fun getPageCount(): Int =
        TODO("DOCUNOTE-152 Iter 2 Stage 6 — v1 wrapper: 마지막 layoutDocument 결과의 pages.size 반환")

    @Deprecated("v2 viewport/scroll 정책은 DOCUNOTE-154 영역. v1 compatibility wrapper.")
    override fun getPageForY(y: Int): Page? =
        TODO("DOCUNOTE-152 Iter 2 Stage 6 — v1 wrapper, 실 산출은 DOCUNOTE-154")

    @Deprecated("v2 viewport culling 정책은 DOCUNOTE-154 영역. v1 compatibility wrapper.")
    override fun getVisiblePages(viewport: RectEMU): List<Page> =
        TODO("DOCUNOTE-152 Iter 2 Stage 6 — v1 wrapper, 실 산출은 DOCUNOTE-154")

    @Deprecated("v2 paragraph bounds 산출은 PositionCalculator 영역 (DOCUNOTE-153). v1 compatibility wrapper.")
    override fun getParagraphBounds(paragraphId: ParagraphId): RectEMU? =
        TODO("DOCUNOTE-152 Iter 2 Stage 6 — v1 wrapper, 실 산출은 DOCUNOTE-153")

    @Deprecated("v2 document height 산출은 Document.pages 합산 영역 (DOCUNOTE-154). v1 compatibility wrapper.")
    override fun getDocumentHeight(): Int =
        TODO("DOCUNOTE-152 Iter 2 Stage 6 — v1 wrapper, 실 산출은 DOCUNOTE-154")
}
