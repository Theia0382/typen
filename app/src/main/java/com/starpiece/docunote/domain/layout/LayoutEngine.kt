package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult

/**
 * Page-First Domain Model (v2) 의 LayoutEngine 인터페이스.
 *
 * # 책임
 *
 * 본 인터페이스는 LayoutEngine spec v0.3 §13.1 의 13 메서드 + 본 Iter 2 의 v1 호환 wrapper
 * 7 메서드를 정의한다. 책임 영역 매트릭스 (spec §1.2):
 *
 * | 책임 | 영역 | 본 Iter 2 (DOCUNOTE-152) | 후속 이슈 |
 * |---|---|---|---|
 * | A | Layout 계산 (TextFlow → Page Layout — §3) | 구현 | — |
 * | B | EphemeralPage 자동 생성 (Auto-Creation — §4) | 구현 | — |
 * | C | EphemeralPage 자동 소멸 (Auto-Disposal — §5) | 구현 | — |
 * | D | Reflow (§6) | 구현 | — |
 * | E | 격상 (Promotion — §7) | 시그니처만 | DOCUNOTE-153 |
 * | F | 페이지 나누기 (Split — §8) | 시그니처만 | DOCUNOTE-154 |
 * | G | 페이지 합치기 (Merge — §9) | 시그니처만 | DOCUNOTE-154 |
 * | H | cursor / selection / Hit Test query (§10 / §11) | 시그니처만 | DOCUNOTE-153 |
 * | J | PermanentPage 별 흐름 격리 (I-FP5 — §6.4) | 구현 | — |
 * | K | 3-tier 캐시 (§12) | 구현 | — |
 *
 * # 시그니처 노출 정책 (DI5 옵션 B)
 *
 * 본 Iter 2 (DOCUNOTE-152) 가 구현하는 5 메서드 (책임 A/B/C/D/J/K):
 *   - [layoutDocument]
 *   - [applyTextFlowChange]
 *   - [computeContentArea]
 *   - [getLineLayout]
 *   - [invalidateAllCaches]
 *
 * 후속 이슈가 구현하는 8 메서드 (책임 E/F/G/H — default body `TODO("DOCUNOTE-XXX")`):
 *   - [promote] (DOCUNOTE-153)
 *   - [split] (DOCUNOTE-154)
 *   - [merge] (DOCUNOTE-154)
 *   - [queryCursorPageLocalPosition] (DOCUNOTE-153)
 *   - [resolveCaretPosition] (DOCUNOTE-153)
 *   - [resolveSelectionBounds] (DOCUNOTE-153)
 *   - [hitTestText] (DOCUNOTE-153)
 *   - [hitTestOverlay] (DOCUNOTE-153)
 *
 * # v1 호환 wrapper (DI7 옵션 A)
 *
 * 본 인터페이스는 v1 시그니처 호환 wrapper 메서드 7 개를 [Deprecated] 로 노출한다. v1 호출자
 * (RenderingPipeline / EditorScreen 등 7 파일) 가 v2 신규 시그니처 (Document 반환 / Document.pages
 * 직접 사용 / PositionCalculator query) 로 마이그레이션할 때까지 빌드 break 를 방지한다.
 *   - [calculateLayout]
 *   - [getPages]
 *   - [getPageCount]
 *   - [getPageForY]
 *   - [getVisiblePages]
 *   - [getParagraphBounds]
 *   - [getDocumentHeight]
 *
 * 호환 wrapper 의 실 구현은 본 Iter 2 Stage 6 영역 (LayoutEngineImpl).
 *
 * # Domain Layer 순수성
 *
 * 본 인터페이스 + 모든 시그니처 타입 (`Document` / `Page` / `PageElement` / `PageId` / `ParagraphId`
 * / `RectEMU` / `PointEMU` / `ParagraphLineLayout` / `CaretPosition` / `SelectionFragment` /
 * `TextHitResult` / `PageBoundaryMetric` / `LayoutCacheConfig` / `PromotionFailureException` /
 * `SplitFailureException` / `MergeFailureException`) 은 Domain Layer 위치 — `android.*` /
 * `androidx.*` 의존 0.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngineImpl
 * @see com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
 * @see com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3 §13.1</a>
 */
interface LayoutEngine {

    // ==================== 본 Iter 2 영역 (구현 — 책임 A/B/C/D/J/K) ====================

    /**
     * 문서 전체의 layout 을 계산하고 (필요 시) EphemeralPage 자동 생성/소멸을 수행한 결과 [Document] 반환.
     *
     * 처리 (spec v0.3 §3 + §4 + §5):
     * 1. 모든 PermanentPage 에 대해 Auto-Creation (§4.2) 순차 실행 — fit 영역 boundary 검출
     *    → 자식 EphemeralPage chain 생성
     * 2. 모든 PermanentPage 에 대해 Auto-Disposal (§5.2) 순차 실행 — 빈 char range 자식 제거
     * 3. Tier 1 (lineLayout) / Tier 3 (boundaryMetric) 캐시 갱신
     *
     * 결과: Document.pages 가 PermanentPage + 자식 EphemeralPage chain 으로 갱신.
     * 호출 시점: 최초 문서 로딩 / 전체 재계산.
     *
     * @param document 입력 문서
     * @return 자동 생성/소멸 후 갱신된 [Document] (immutable copy-on-write)
     */
    fun layoutDocument(document: Document): Document

    /**
     * 변경된 PermanentPage 들을 reflow.
     *
     * 처리 (spec v0.3 §6.2 4-step):
     * 1. lineLayout 캐시 무효화 (paragraph 별)
     * 2. Auto-Creation (§4.2) — boundary 검출 후 자식 EphemeralPage chain 갱신
     * 3. Auto-Disposal (§5.2) — 빈 char range 자식 제거
     * 4. boundary metric 캐시 갱신 (PageId 별)
     *
     * # I-FP5 흐름 격리 (책임 J — spec §6.4)
     *
     * 한 PermanentPage 의 reflow 는 자기 자식 EphemeralPage chain 만 cascading. 다른
     * PermanentPage 의 흐름 (자기 TextFlow + 자식 EphemeralPage chain) 은 영향 받지 않음.
     *
     * @param document 입력 문서
     * @param changedPermanentPageIds reflow 대상 PermanentPage 식별자 set
     * @param invalidatedParagraphIds Tier 1 lineLayout 캐시 무효화 대상 paragraph 식별자 set
     *                                (default: empty — 전체 PermanentPage 의 모든 paragraph 무효화)
     * @return reflow 후 갱신된 [Document] (immutable copy-on-write)
     */
    fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphId> = emptySet()
    ): Document

    /**
     * Page 의 contentArea 산출 (margins 적용 후 텍스트 영역) — spec v0.3 §3.1.
     *
     * 결과 [RectEMU] 의 좌표계는 Page-local EMU (PageSettings.pageSize 안 좌표).
     *
     * @param pageSettings Page 의 설정 (pageSize + margins)
     * @return contentArea (Page-local EMU, margins 적용 후)
     */
    fun computeContentArea(pageSettings: PageSettings): RectEMU

    /**
     * Paragraph 의 line layout 조회 (캐시 hit / miss 분기) — spec v0.3 §3.2 + §12.1.
     *
     * Tier 1 (lineLayout) 캐시 hit 시 캐시 결과 반환, miss 시 [com.starpiece.docunote.domain.layout.ILineBreaker]
     * 위임 + 캐시 store 후 반환. 호출 시점: Renderer 가 paragraph 그릴 때.
     *
     * @param document 입력 문서 (paragraphId 가 속한 PermanentPage 검색용)
     * @param paragraphId 조회 대상 paragraph 식별자
     * @param contentWidthEmu 줄 바꿈 기준 너비 (EMU, contentArea.width)
     * @return [ParagraphLineLayout] (캐시 결과 또는 신규 산출), paragraph 가 Document 안에 없으면 null
     */
    fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Int
    ): ParagraphLineLayout?

    /**
     * 캐시 전체 무효화 (Tier 1 + Tier 3).
     *
     * 호출 시점: ITextMeasurement 구현 변경 / 폰트 변경 / 글로벌 lineSpacing 정책 변경.
     */
    fun invalidateAllCaches()

    // ==================== 본 Iter 2 영역 외 (시그니처 + body TODO — DI5 옵션 B) ====================

    /**
     * 격상 (Promotion) atomic transaction — spec v0.3 §7.2.
     *
     * EphemeralPage 를 PermanentPage 로 격상. PageId 는 그대로 승계 (I-FP3) — 외부 참조의
     * PageId 기반 안정성 보장.
     *
     * **본 Iter 2 (DOCUNOTE-152) 영역 외** — body `TODO("DOCUNOTE-153")` 으로 NotImplementedError throw.
     * 실 구현은 DOCUNOTE-153 영역.
     *
     * @throws PromotionFailureException atomic transaction 실패 시
     */
    @Throws(PromotionFailureException::class)
    fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement
    ): Document = TODO("DOCUNOTE-153 — promote 6-step atomic transaction")

    /**
     * 페이지 나누기 (Split) atomic transaction — spec v0.3 §8.3.
     *
     * **본 Iter 2 (DOCUNOTE-152) 영역 외** — body `TODO("DOCUNOTE-154")` 으로 NotImplementedError throw.
     *
     * @throws SplitFailureException atomic transaction 실패 시
     */
    @Throws(SplitFailureException::class)
    fun split(
        document: Document,
        permanentPageId: PageId,
        splitParaIndex: Int,
        splitOriginPageId: PageId,
        cursorCharOffset: Int
    ): Document = TODO("DOCUNOTE-154 — split atomic transaction")

    /**
     * 페이지 합치기 (Merge) atomic transaction — spec v0.3 §9.3.
     *
     * **본 Iter 2 (DOCUNOTE-152) 영역 외** — body `TODO("DOCUNOTE-154")` 으로 NotImplementedError throw.
     *
     * @throws MergeFailureException atomic transaction 실패 시
     */
    @Throws(MergeFailureException::class)
    fun merge(
        document: Document,
        anchorPermanentPageId: PageId,
        mergedPermanentPageId: PageId
    ): Document = TODO("DOCUNOTE-154 — merge atomic transaction")

    /**
     * cursor 의 Page-local 좌표 query — spec v0.3 §8.4.
     *
     * **본 Iter 2 (DOCUNOTE-152) 영역 외** — body `TODO("DOCUNOTE-153")` 으로 NotImplementedError throw.
     */
    fun queryCursorPageLocalPosition(
        document: Document,
        pageId: PageId,
        paragraphId: ParagraphId,
        charOffset: Int
    ): PointEMU? = TODO("DOCUNOTE-153 — cursor page-local position query")

    /**
     * caret 의 화면 좌표 query — spec v0.3 §10.1.
     *
     * **본 Iter 2 (DOCUNOTE-152) 영역 외** — body `TODO("DOCUNOTE-153")` 으로 NotImplementedError throw.
     */
    fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int
    ): CaretPosition? = TODO("DOCUNOTE-153 — caret position resolution")

    /**
     * selection 영역 query — spec v0.3 §10.2.
     *
     * **본 Iter 2 (DOCUNOTE-152) 영역 외** — body `TODO("DOCUNOTE-153")` 으로 NotImplementedError throw.
     */
    fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphId,
        startCharOffset: Int,
        endParagraphId: ParagraphId,
        endCharOffset: Int
    ): List<SelectionFragment> = TODO("DOCUNOTE-153 — selection bounds resolution")

    /**
     * 텍스트 hit test — spec v0.3 §11.1.
     *
     * **본 Iter 2 (DOCUNOTE-152) 영역 외** — body `TODO("DOCUNOTE-153")` 으로 NotImplementedError throw.
     */
    fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? = TODO("DOCUNOTE-153 — text hit test")

    /**
     * overlay (PageElement) hit test — spec v0.3 §11.2.
     *
     * **본 Iter 2 (DOCUNOTE-152) 영역 외** — body `TODO("DOCUNOTE-153")` 으로 NotImplementedError throw.
     */
    fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): PageElement? = TODO("DOCUNOTE-153 — overlay hit test")

    // ==================== v1 시그니처 호환 wrapper (DI7 옵션 A — Stage 6 영역) ====================

    /**
     * v1 호환 wrapper — v2 의 [layoutDocument] 가 새 [Document] 반환 패턴을 사용하므로,
     * 본 wrapper 는 내부 mutable state 에 마지막 layout 결과 [Document] 를 저장하는 용도.
     *
     * 호출자 측 v2 마이그레이션 (RenderingPipeline / EditorScreen 등 7 파일) 은 본 Iter 2 Stage 6
     * 영역 + 후속 이슈 (DOCUNOTE-153 / 154) 영역.
     */
    @Deprecated(
        message = "Use layoutDocument(document): Document. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("layoutDocument(document)")
    )
    fun calculateLayout(document: Document)

    /**
     * v1 호환 wrapper — v2 는 [Document.pages] 를 직접 노출 (PermanentPage + EphemeralPage 평탄 sequence).
     */
    @Deprecated(
        message = "Use Document.pages directly. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("document.pages")
    )
    fun getPages(): List<Page>

    /** v1 호환 wrapper — Document.pages.size 직접 사용 권장. */
    @Deprecated(
        message = "Use Document.pages.size directly. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("document.pages.size")
    )
    fun getPageCount(): Int

    /**
     * v1 호환 wrapper — v2 의 viewport / scroll 정책은 후속 이슈 (DOCUNOTE-154) 영역.
     *
     * @param y document-level Y 좌표 (EMU)
     */
    @Deprecated("v2 viewport/scroll 정책은 DOCUNOTE-154 영역. v1 compatibility wrapper.")
    fun getPageForY(y: Int): Page?

    /**
     * v1 호환 wrapper — v2 의 viewport culling 정책은 후속 이슈 (DOCUNOTE-154) 영역.
     */
    @Deprecated("v2 viewport culling 정책은 DOCUNOTE-154 영역. v1 compatibility wrapper.")
    fun getVisiblePages(viewport: RectEMU): List<Page>

    /**
     * v1 호환 wrapper — v2 의 paragraph bounds 산출은 PositionCalculator 영역 (DOCUNOTE-153).
     */
    @Deprecated("v2 paragraph bounds 산출은 PositionCalculator 영역 (DOCUNOTE-153). v1 compatibility wrapper.")
    fun getParagraphBounds(paragraphId: ParagraphId): RectEMU?

    /**
     * v1 호환 wrapper — v2 의 document height 산출은 Document.pages 합산 영역 (DOCUNOTE-154).
     */
    @Deprecated("v2 document height 산출은 Document.pages 합산 영역 (DOCUNOTE-154). v1 compatibility wrapper.")
    fun getDocumentHeight(): Int

    /**
     * v1 호환 wrapper — paragraph 의 [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout] 캐시 조회.
     *
     * # 동작 (DOCUNOTE-153 Stage 5 — D7 정합)
     *
     * v2 의 [getLineLayout] 은 `(document, paragraphId, contentWidthEmu)` 3-tuple 시그니처를 사용하나,
     * 본 wrapper 는 internal mutable state `lastLayoutDocument` 를 활용하여 단일 [ParagraphId] 인자만으로
     * 호출 가능. v2 의 `contentWidthEmu` 는 paragraph 가 속한 PermanentPage 의 contentArea 폭으로
     * 자동 산출 (`computeContentArea(page.pageSettings).width`).
     *
     * # 본 wrapper 의 한계
     *
     * - `lastLayoutDocument` 가 null (calculateLayout 미호출 상태) 인 경우 null 반환.
     * - paragraph 가 어떤 PermanentPage 의 flow 에도 속하지 않으면 null 반환.
     *
     * # 호출자 v2 마이그레이션 영역
     *
     * 본 wrapper 호출자 (RenderingPipeline.resolveLineLayout) 의 v2 마이그레이션 (Document 직접 전달)
     * 은 DOCUNOTE-154 (RenderingPipeline 본문 마이그레이션) 영역.
     *
     * @return paragraph 의 [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout]
     *         (Tier 1 캐시 hit / miss 분기), 또는 calculateLayout 미호출 / paragraph 미발견 시 null.
     */
    @Deprecated(
        message = "Use getLineLayout(document, paragraphId, contentWidthEmu) directly. v1 compatibility wrapper.",
        replaceWith = ReplaceWith("getLineLayout(document, paragraphId, contentWidthEmu)")
    )
    fun getLineLayout(paragraphId: ParagraphId): com.starpiece.docunote.domain.layout.model.ParagraphLineLayout?
}
