package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.ILineBreaker

/**
 * EphemeralPage 자동 생성 · 소멸과 문서 layout · reflow (LayoutEngine Spec §4 · §5 · §6 — 책임 B · C · D · J).
 *
 * 두 진입점의 PermanentPage 단위 처리 순서는 의도적으로 다르다 — [layoutDocument] 는 Auto-Creation
 * 뒤 Auto-Disposal, [applyTextFlowChange] 는 Auto-Disposal 뒤 Auto-Creation 이다. 경계 산출 ·
 * 캐시 갱신은 [PageLayoutMetrics] 에 위임하며, 한 PermanentPage 의 처리는 자기 자식 EphemeralPage
 * chain 만 바꾼다(I-FP5 흐름 격리). Auto-Creation 은 I-LE1 단조 증가를 검증해 cascading 무한 루프를
 * 막는다(§4.4).
 */
internal class FlowPagination(private val metrics: PageLayoutMetrics) {

    /**
     * LayoutEngine Spec §3 + §4 + §5 — 문서 전체 layout 계산 + Auto-Creation + Auto-Disposal.
     *
     * 자식 EphemeralPage chain 을 적극 갱신한 새 [Document] 를 immutable copy-on-write 로 반환한다.
     *
     * # 처리
     *
     * 1. Document.pages 안 모든 PermanentPage 순회
     * 2. 각 PermanentPage P 마다:
     *    a. contentArea 산출 ([PageLayoutMetrics.computeContentArea]) + line layout / boundary metric 캐시 갱신
     *       ([PageLayoutMetrics.computeAndCachePermanentPageLayout])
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
    fun layoutDocument(document: Document): Document {
        // *전체 재계산* 패턴: 모든 PermanentPage 의 자식 chain 인스턴스를 폐기 후 새로 생성
        // (id 는 autoCreateForPermanentPage 가 순번 재사용 — 변경 없는 chain 은 id 도 불변).
        // pages 의 순회는 PermanentPage 만 대상으로 — 기존 EphemeralPage 들은 자식 chain 재계산
        // 결과로 자연스럽게 교체됨.
        var current = document
        for (page in document.pages) {
            if (page is PermanentPage) {
                // 1. line layout / boundary metric 캐시 갱신
                metrics.computeAndCachePermanentPageLayout(page)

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
    fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphId> = emptySet()
    ): Document {
        // I-FP5 격리: 빈 set fast path — 변경 없음
        if (changedPermanentPageIds.isEmpty()) return document

        // Step 1: lineLayout 캐시 무효화 (paragraph-level — Tier 1)
        // 전체 changedPermanentPageIds 처리 전에 한 번만 무효화 (paragraph 별 evict 는 idempotent).
        if (invalidatedParagraphIds.isNotEmpty()) {
            metrics.invalidateLineLayoutForParagraphs(invalidatedParagraphIds)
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
            // computeAndCachePermanentPageLayout 는 P 의 자체 contentArea /
            // (lastFitParaIndex, lastFitCharInPara) 만 산출한다. 자식 EphemeralPage 들의 boundary
            // metric 은 현재 산출하지 않으며, Tier 3 cache 는 PermanentPage entry 만 store 한다.
            val afterCreate = current.pages.firstOrNull { it.id == pageId } as? PermanentPage
                ?: refreshed
            metrics.computeAndCachePermanentPageLayout(afterCreate)
        }

        return current
    }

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
     * [PageLayoutMetrics.computeFitRangeForViewport] 는 contentArea 가 첫 line 조차 못 담는 퇴화 구성에서도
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
    fun autoCreateForPermanentPage(
        document: Document,
        page: PermanentPage
    ): Document {
        val contentArea = metrics.computeContentArea(page.pageSettings)
        val (lastFitParaIndex, lastFitCharInPara) = metrics.computeFitRange(page, contentArea)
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
            val childContentArea = metrics.computeContentArea(page.pageSettings)
            val (childEndPara, childEndChar) = metrics.computeFitRangeForViewport(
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
    fun autoDisposeForPermanentPage(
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
}
