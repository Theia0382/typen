package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult

/**
 * Page-First Domain Model 의 LayoutEngine 인터페이스.
 *
 * # 책임
 *
 * 본 인터페이스는 LayoutEngine Spec §13.1 의 14 메서드(책임 H 의 페이지 표시 슬라이스 질의
 * [computePageTextSlice] 포함) + legacy wrapper 메서드를 정의한다. 책임 영역 매트릭스
 * (spec §1.2):
 *
 * | 책임 | 영역 | 노출 |
 * |---|---|---|
 * | A | Layout 계산 (TextFlow → Page Layout — §3) | 구현 |
 * | B | EphemeralPage 자동 생성 (Auto-Creation — §4) | 구현 |
 * | C | EphemeralPage 자동 소멸 (Auto-Disposal — §5) | 구현 |
 * | D | Reflow (§6) | 구현 |
 * | E | 격상 (Promotion — §7) | 시그니처 + default body |
 * | F | 페이지 나누기 (Split — §8) | 시그니처 + default body |
 * | G | 페이지 합치기 (Merge — §9) | 시그니처 + default body |
 * | H | cursor / selection / Hit Test / 페이지 표시 슬라이스 query (§10 / §11 / §13.5) | 시그니처 + default body |
 * | J | PermanentPage 별 흐름 격리 (I-FP5 — §6.4) | 구현 |
 * | K | 3-tier 캐시 (§12) | 구현 |
 *
 * # 시그니처 노출 정책
 *
 * [LayoutEngineImpl] 가 완전한 본문을 보유하는 5 메서드 (책임 A/B/C/D/J/K):
 *   - [layoutDocument]
 *   - [applyTextFlowChange]
 *   - [computeContentArea]
 *   - [getLineLayout]
 *   - [invalidateAllCaches]
 *
 * 책임 E/F/G/H 의 9 메서드는 interface default body 를 노출하며 [LayoutEngineImpl] 가 완전한
 * 본문 override 를 보유한다. default body 의 fallback 정책은 null / emptyList / error 다:
 *   - [promote] (default body — `error` throw)
 *   - [split] (default body — `error` throw)
 *   - [merge] (default body — `error` throw)
 *   - [queryCursorPageLocalPosition] (default body — `null`)
 *   - [resolveCaretPosition] (default body — `null`)
 *   - [resolveSelectionBounds] (default body — `emptyList`)
 *   - [hitTestText] (default body — `null`)
 *   - [hitTestOverlay] (default body — `null`)
 *   - [computePageTextSlice] (default body — `null`)
 *
 * 본 9 메서드의 default body 정책 상세는 아래 "후속 기여 영역" 헤더 KDoc 참조.
 *
 * # legacy wrapper
 *
 * 본 인터페이스는 legacy 시그니처 호환 wrapper 메서드 4 개를 [Deprecated] 로 노출한다. legacy 호출자
 * (RenderingPipeline / EditorScreen 등) 가 신규 시그니처 (Document 반환 / Document.pages
 * 직접 사용 / PositionCalculator query) 로 마이그레이션할 때까지 빌드 break 를 방지한다.
 *   - [calculateLayout]
 *   - [getPages]
 *   - [getParagraphBounds]
 *   - [getDocumentHeight]
 *
 * 호환 wrapper 의 실 구현은 [LayoutEngineImpl] 가 보유한다.
 *
 * # Domain Layer 순수성
 *
 * 본 인터페이스 + 모든 시그니처 타입 (`Document` / `Page` / `PageElement` / `PageId` / `ParagraphId`
 * / `RectEMU` / `PointEMU` / `ParagraphLineLayout` / `CaretPosition` / `SelectionFragment` /
 * `TextHitResult` / `PageBoundaryMetric` / `LayoutCacheConfig` / `PageTextSlice` /
 * `ParagraphSliceEntry` / `PromotionFailureException` / `SplitFailureException` /
 * `MergeFailureException`) 은 Domain Layer 위치 — `android.*` / `androidx.*` 의존 0.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngineImpl
 * @see com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
 * @see com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine Spec §13.1</a>
 */
interface LayoutEngine {

    // ==================== 구현 영역 (책임 A/B/C/D/J/K) ====================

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
     *                                (default: empty — 무효화 없음. [LayoutEngineImpl] 은 이
     *                                set 이 비어있으면 Tier 1 evict 를 0 회 수행하므로, 내용이
     *                                바뀐 paragraph 를 호출자가 명시해야 그 paragraph 의 stale
     *                                [ParagraphLineLayout] 이 캐시에서 제거된다)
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
     * @param contentWidthEmu 줄 바꿈 기준 너비 ([Long] EMU, contentArea.width). 내부
     *                        [com.starpiece.docunote.domain.layout.ILineBreaker] /
     *                        [com.starpiece.docunote.domain.layout.cache.LineLayoutCache.Key.contentWidthEmu]
     *                        모두 Long 으로 처리.
     * @return [ParagraphLineLayout] (캐시 결과 또는 신규 산출), paragraph 가 Document 안에 없으면 null
     */
    fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Long
    ): ParagraphLineLayout?

    /**
     * 캐시 전체 무효화 (Tier 1 + Tier 3).
     *
     * 호출 시점: ITextMeasurement 구현 변경 / 폰트 변경 / 글로벌 lineSpacing 정책 변경.
     */
    fun invalidateAllCaches()

    // ==================== 후속 기여 영역 (책임 E/F/G/H — default body) ====================
    //
    // 본 영역의 9 메서드는 interface 의 default body 로 노출되며, [LayoutEngineImpl] 가 완전한
    // 본문 override 를 보유합니다. default body 의 정책:
    //
    // 1. **runtime 진입 0 보존** — 모든 production 호출 site 는 [LayoutEngineImpl] 의 override
    //    본문으로 진입합니다 (9 메서드 모두 [LayoutEngineImpl] 가 완전한 본문 override 보유).
    //    본 default body 는 다음 시나리오에서만 진입 가능:
    //    - test stub 이 LayoutEngine 을 직접 구현하면서 의도적으로 일부 메서드를 override 하지
    //      않은 경우 (e.g. EditorEngineFixtures.kt 의 [internal class StubLayoutEngine])
    //    - 새 LayoutEngine 구현체가 부분 구현을 노출하는 경우
    //
    // 2. **fallback policy** (null-or-error 정책):
    //    - **nullable return → null** : `queryCursorPageLocalPosition` / `resolveCaretPosition` /
    //      `hitTestText` / `hitTestOverlay` / `computePageTextSlice` (빈 영역 hit = null —
    //      `computePageTextSlice` 의 null 은 Page 미발견 / EphemeralPage orphan 에 한정된다.
    //      `hitTestText` production
    //      override 는 정상 경로에서 contentArea 안이면 라인 아래 clamp 로 non-null 을
    //      반환하므로, 그 override 의 null 은 contentArea 밖(margin) / Page 미발견 /
    //      EphemeralPage orphan / 빈 슬라이스(contentArea 높이 < 첫 line 높이)에 한정된다.
    //      default body 는 언제나 null 이다. 상세는 [LayoutEngineImpl.hitTestText]
    //      KDoc "라인 아래 clamp" 참조).
    //    - **List return → emptyList()** : `resolveSelectionBounds` (selection 활성 케이스의 단순
    //      합리적 무흠집 default — caller 는 emptyList 를 "selection 안 hit fragment 0" 으로 해석).
    //    - **non-null Document return → `error()` throw** : `promote` / `split` / `merge` (mutation
    //      operation 의 silent no-op 회피 — caller 가 "atomic transaction 성공" 으로 오인 차단).
    //
    // 3. 본 default body 정책으로 인해 어떤 호출 site 도 NotImplementedError 를 throw 하지
    //    않으며, tap → cursor placement chain 의 진입 조건을 보장합니다.

    /**
     * 격상 (Promotion) atomic transaction — spec v0.3 §7.2.
     *
     * EphemeralPage 를 PermanentPage 로 격상합니다. PageId 는 그대로 승계 (I-FP3) — 외부 참조
     * 의 PageId 기반 안정성 보장. atomic transaction (6-step) 의 본문은 [LayoutEngineImpl] 가
     * 보유하며, 본 default body 는 위 정책 #2 의 mutation operation 에 해당하므로 silent
     * no-op 회피를 위해 `error` throw.
     *
     * `newOverlay` 는 선택 인자다 — overlay element 를 트리거로 한 격상(손글씨/도형/이미지
     * 삽입)뿐 아니라, overlay 없이 순수 구조 조작으로 격상만을 요구하는 호출(예: PermanentPage
     * 삭제 시 EphemeralPage 자식을 승계시키는 경로)도 같은 atomic transaction 으로 처리한다.
     *
     * @throws PromotionFailureException atomic transaction 실패 시 (override 본문 정합).
     * @throws IllegalStateException default body 진입 — override 누락 시 명시적 실패.
     */
    @Throws(PromotionFailureException::class)
    fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement?
    ): Document = error(
        "LayoutEngine.promote default body invoked — LayoutEngineImpl override required " +
            "(mutation no-op 회피)."
    )

    /**
     * 페이지 나누기 (Split) atomic transaction — layout-engine Spec §8.3.
     *
     * 본문은 [LayoutEngineImpl] 가 보유. 본 default body 는 mutation operation 의 silent no-op
     * 회피를 위해 `error` throw (위 정책 #2).
     *
     * @param document 입력 Document (불변, 외부 인스턴스 영향 0).
     * @param permanentPageId 분할 대상 PermanentPage 의 PageId.
     * @param splitParaIndex 분할 위치 paragraph 인덱스 (`P.flow.paragraphs` 안 0-based).
     * @param splitOriginPageId cursor 가 표시되는 페이지 — 분할 대상 PermanentPage 자체이거나
     *   그 자식 EphemeralPage (layout-engine Spec §8.1).
     * @param cursorCharOffset cursor 의 paragraph 안 char offset — **경계 분할 정규형**: 값 0 은
     *   anchor-origin 경계 분할(문단 시작 또는 끝)을 뜻하고, 그 외(> 0)는 anchor-origin
     *   mid-paragraph 분할을 뜻한다(layout-engine Spec §8.1, §8.4). `splitOriginPageId` 가
     *   자식 EphemeralPage(자식-origin)일 때는 이 정규형이 적용되지 않고 실 caret offset
     *   그대로 전달된다 — overlay 분배 자체가 생략되므로 정규형 판별이 불요하다.
     * @throws SplitFailureException atomic transaction 실패 시 (override 본문 정합).
     * @throws IllegalStateException default body 진입 — override 누락 시 명시적 실패.
     */
    @Throws(SplitFailureException::class)
    fun split(
        document: Document,
        permanentPageId: PageId,
        splitParaIndex: Int,
        splitOriginPageId: PageId,
        cursorCharOffset: Int
    ): Document = error(
        "LayoutEngine.split default body invoked — LayoutEngineImpl override required " +
            "(mutation no-op 회피)."
    )

    /**
     * 페이지 합치기 (Merge) atomic transaction — spec v0.3 §9.3.
     *
     * 본문은 [LayoutEngineImpl] 가 보유. 본 default body 는 mutation operation 의 silent no-op
     * 회피를 위해 `error` throw (위 정책 #2).
     *
     * @throws MergeFailureException atomic transaction 실패 시 (override 본문 정합).
     * @throws IllegalStateException default body 진입 — override 누락 시 명시적 실패.
     */
    @Throws(MergeFailureException::class)
    fun merge(
        document: Document,
        anchorPermanentPageId: PageId,
        mergedPermanentPageId: PageId
    ): Document = error(
        "LayoutEngine.merge default body invoked — LayoutEngineImpl override required " +
            "(mutation no-op 회피)."
    )

    /**
     * cursor 의 Page-local 좌표 query — spec v0.3 §8.4.
     *
     * cursor (paragraphId / charOffset) 를 입력으로 [pageId] 의 Page-local EMU 좌표 반환. 본문은
     * [LayoutEngineImpl] 가 보유.
     *
     * # default body fallback
     *
     * 본 default body 는 [PointEMU]? null 반환 (위 정책 #2 — nullable query 의 합리적
     * 무흠집 default — caller 는 null 을 "좌표 매핑 불가" 로 해석).
     *
     * @return cursor 의 Page-local EMU 좌표, 또는 null (default body / 매핑 불가).
     */
    fun queryCursorPageLocalPosition(
        document: Document,
        pageId: PageId,
        paragraphId: ParagraphId,
        charOffset: Int
    ): PointEMU? = null

    /**
     * caret 의 화면 좌표 query — spec v0.3 §10.1.
     *
     * cursor (paragraphId / charOffset) 의 caret 좌표 ([CaretPosition]) 반환. 본문은
     * [LayoutEngineImpl] 가 보유.
     *
     * # default body fallback
     *
     * 본 default body 는 null 반환 (위 정책 #2 — nullable query 의 합리적 무흠집 default —
     * caller 는 null 을 "caret 위치 매핑 불가" 로 해석).
     *
     * @return caret 의 화면 좌표 [CaretPosition], 또는 null (default body / paragraph 미발견).
     */
    fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int
    ): CaretPosition? = null

    /**
     * selection 영역 query — spec v0.3 §10.2.
     *
     * (start, end) 의 paragraphId / charOffset 가 표현하는 selection 의 화면 좌표 fragment 들
     * 반환. 본문은 [LayoutEngineImpl] 가 보유.
     *
     * # default body fallback
     *
     * 본 default body 는 emptyList 반환 (위 정책 #2 — List return 의 합리적 무흠집 default —
     * caller 는 emptyList 를 "selection fragment 0" 으로 해석).
     *
     * @return selection 의 [SelectionFragment] list, 또는 emptyList (default body / paragraph 미발견).
     */
    fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphId,
        startCharOffset: Int,
        endParagraphId: ParagraphId,
        endCharOffset: Int
    ): List<SelectionFragment> = emptyList()

    /**
     * 텍스트 hit test — spec v0.3 §11.1.
     *
     * Page-local EMU 좌표를 paragraph / line / segment / charOffset 4-tuple ([TextHitResult])
     * 로 매핑. 본문은 [LayoutEngineImpl] 가 보유 (완전 구현 + 정합 검증).
     *
     * # default body fallback
     *
     * 본 default body 는 null 반환 (위 정책 #2 — 빈 영역 hit = null). tap → cursor placement
     * chain 의 진입 조건 충족 — NotImplementedError throw 0.
     *
     * # override 정합
     *
     * - [LayoutEngineImpl.hitTestText] : production 본문 (PermanentPage / EphemeralPage 분기 +
     *   contentArea bounds 검사 + paragraph 순회 + line / segment / charOffset 산출 + contentArea
     *   안 miss 시 마지막 표시 line 으로의 Y clamp — 상세는 그 KDoc "라인 아래 clamp" 참조).
     * - [com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement] / [com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker]
     *   기반 Domain 단위 테스트 (`LayoutEngineImplHitTestTest.kt`) 가 본문 정합 검증.
     *
     * @return hit 한 텍스트 위치의 [TextHitResult], 또는 null (default body / Page 미발견 /
     *         contentArea 밖 / EphemeralPage orphan / 빈 슬라이스 — contentArea 높이가 첫 line
     *         높이보다 작은 경우). contentArea 안이고 표시 line 이 하나라도 있으면, production
     *         override 는 어떤 paragraph line 에도 hit 하지 못해도 마지막 표시 line 으로 clamp 해
     *         non-null 을 반환한다.
     */
    fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? = null

    /**
     * 페이지 표시 슬라이스 query — 렌더 / hit-test / caret·selection 이 공유하는 "이 Page 가
     * 어느 텍스트의 어느 line 을 어느 Y 에 표시하는가" 의 단일 생산자.
     *
     * [pageId] 가 가리키는 Page 가 표시하는 문단별 line 범위·배치 Y·부분 높이를
     * [PageTextSlice] 로 반환한다 — [PermanentPage] 는 fit 경계([PageBoundaryMetric.lastFitParaIndex]
     * / `lastFitCharInPara`) 까지, [EphemeralPage] 는 자기 `flowRange` 가 가리키는 구간까지
     * 절단한다. 본문은 [LayoutEngineImpl] 가 보유.
     *
     * # default body fallback
     *
     * 본 default body 는 null 반환 (위 정책 #2 — H 계열 nullable query 의 합리적 무흠집
     * default — caller 는 null 을 "슬라이스 산출 불가" 로 해석).
     *
     * # 경계 스냅 — 소비 격자 자기정합
     *
     * fit 경계·`flowRange` 의 char 위치는 **이 엔진의 line 격자와 다른 격자**(다른
     * [ILineBreaker] 인스턴스, 또는 wire 로부터 복원된 문서)가 산출했을 수 있다. 본 질의는
     * 그 char 경계를 그대로 line 포함 검사에 쓰지 않고, 이 엔진의 line 경계로 **정규화(스냅)**
     * 한다(`ParagraphLineLayout.findLineBoundaryIndex` — [LayoutEngineImpl] 의
     * `buildParagraphSliceEntries` 가 적용). 그 결과 이 격자의 어떤 line 도 완결하지 못하는
     * char 경계는 그 문단의 표시 구간을 빈 것으로 만들 수 있다 —
     * [ParagraphSliceEntry.visibleLines] 가 [IntRange.EMPTY] 인 entry 참조. 이 정규화가
     * "이 Page 가 표시하는 line" 을 항상 **이 엔진 자신의 격자 안에서만** 서로소·완비로
     * 정의한다 — 입력 경계가 이 격자와 다른 격자에서 왔더라도, 그 격자가 어떻게 분할했는지와
     * 무관하게 이 질의의 답은 자기 자신과만 정합한다.
     *
     * # Tier 3 유발 (성능 계약) 과 warm 의 출처
     *
     * [pageId] 가 [PermanentPage] 이고 [PageBoundaryMetric] Tier 3 캐시가 miss 상태면, 본 질의는
     * `ensurePageBoundaryMetric` 경유로 그 Page 의 fit 을 **동기 재산출**한다(전 문단 line
     * layout 순회 + 캐시 mutation). 이 warm 은 항상 **같은 엔진 인스턴스**가 만든다 —
     * `layoutDocument` 가 그 엔진으로 문단을 fit 하며 이미 채우거나(cold export/썸네일/화면
     * 로드 진입점), 또는 `applyTextFlowChange` 가 편집 중 채운다. 두 warm 경로 모두 이 질의를
     * 던지는 엔진 자신이 채운 캐시이므로, 위 "경계 스냅" 절이 규정하는 자기정합과 warm 여부는
     * 독립 축이다 — cache evict·무효화 직후 프레임에서는 이 재산출이 렌더 스레드에서 동기
     * 실행될 수 있으나, 그렇게 채워지는 fit 도 이 엔진 자신의 격자다.
     *
     * @return [PageTextSlice], 또는 null (default body / Page 미발견 / EphemeralPage orphan —
     *         부모 [PermanentPage] lookup 실패)
     */
    fun computePageTextSlice(
        document: Document,
        pageId: PageId
    ): PageTextSlice? = null

    /**
     * overlay (PageElement) hit test — spec v0.3 §11.2.
     *
     * Page-local EMU 좌표가 자유 배치 element ([PageElement]) 에 hit 했는지 검사 + 가장 위
     * (zOrder 최대) element 반환. 본문은 [LayoutEngineImpl] 가 보유.
     *
     * # default body fallback
     *
     * 본 default body 는 null 반환 (위 정책 #2 — nullable query 의 합리적 무흠집 default —
     * caller 는 null 을 "어떤 element 에도 hit 없음" 으로 해석).
     *
     * @return hit 한 [PageElement] (zOrder 가장 큰 것), 또는 null (default body / Page 미발견 /
     *         어떤 element 의 bounds 에도 hit 안 함).
     */
    fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): PageElement? = null

    // ==================== legacy 시그니처 호환 wrapper ====================

    /**
     * legacy wrapper — 현재 [layoutDocument] 가 새 [Document] 반환 패턴을 사용하므로,
     * 본 wrapper 는 내부 mutable state 에 마지막 layout 결과 [Document] 를 저장하는 용도.
     *
     * 호출자 측 (RenderingPipeline / EditorScreen 등 7 파일) 은 신규 시그니처로 마이그레이션
     * 진행 중이다.
     */
    @Deprecated(
        message = "Use layoutDocument(document): Document. legacy compatibility wrapper.",
        replaceWith = ReplaceWith("layoutDocument(document)")
    )
    fun calculateLayout(document: Document)

    /**
     * legacy wrapper — [Document.pages] 를 직접 노출 (PermanentPage + EphemeralPage 평탄 sequence).
     */
    @Deprecated(
        message = "Use Document.pages directly. legacy compatibility wrapper.",
        replaceWith = ReplaceWith("document.pages")
    )
    fun getPages(): List<Page>

    /**
     * legacy wrapper — 현재 paragraph bounds 산출은 PositionCalculator 가 담당한다.
     */
    @Deprecated("Use PositionCalculator for paragraph bounds. legacy compatibility wrapper.")
    fun getParagraphBounds(paragraphId: ParagraphId): RectEMU?

    /**
     * legacy wrapper — 현재 document height 산출은 Document.pages 합산으로 수행한다.
     *
     * 반환 타입은 [Long] — Document-level 누적 높이는 매우 긴 문서 (수천 페이지+) 에서
     * Int.MAX_VALUE 를 초과할 수 있으므로 Long 으로 보존한다.
     */
    @Deprecated("Use Document.pages sum for document height. legacy compatibility wrapper.")
    fun getDocumentHeight(): Long

    /**
     * legacy wrapper — paragraph 의 [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout] 캐시 조회.
     *
     * # 동작
     *
     * 현재 [getLineLayout] 은 `(document, paragraphId, contentWidthEmu)` 3-tuple 시그니처를 사용하나,
     * 본 wrapper 는 internal mutable state `lastLayoutDocument` 를 활용하여 단일 [ParagraphId] 인자만으로
     * 호출 가능. 현재 `contentWidthEmu` 는 paragraph 가 속한 PermanentPage 의 contentArea 폭으로
     * 자동 산출 (`computeContentArea(page.pageSettings).width`).
     *
     * # 본 wrapper 의 한계
     *
     * - `lastLayoutDocument` 가 null (calculateLayout 미호출 상태) 인 경우 null 반환.
     * - paragraph 가 어떤 PermanentPage 의 flow 에도 속하지 않으면 null 반환.
     *
     * # 호출자 마이그레이션
     *
     * 본 wrapper 호출자 (RenderingPipeline.resolveLineLayout) 는 Document 직접 전달 시그니처로의
     * 마이그레이션을 진행 중이다.
     *
     * @return paragraph 의 [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout]
     *         (Tier 1 캐시 hit / miss 분기), 또는 calculateLayout 미호출 / paragraph 미발견 시 null.
     */
    @Deprecated(
        message = "Use getLineLayout(document, paragraphId, contentWidthEmu) directly. legacy compatibility wrapper.",
        replaceWith = ReplaceWith("getLineLayout(document, paragraphId, contentWidthEmu)")
    )
    fun getLineLayout(paragraphId: ParagraphId): com.starpiece.docunote.domain.layout.model.ParagraphLineLayout?
}
