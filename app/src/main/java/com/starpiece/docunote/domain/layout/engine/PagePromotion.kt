package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.model.PromotionResult

/**
 * 격상(Promotion) commit-or-throw — EphemeralPage 를 같은 PageId 의 PermanentPage 로 바꾸고, 격상
 * 대상 뒤 형제 자식을 새 PermanentPage 로 동반 이관한다(LayoutEngine Spec §7 — 책임 E, ADR-0030).
 *
 * 입력 문서는 바뀌지 않는다 — staged 문서를 만들어 검증을 통과할 때만 그 뒤 reflow 결과를 돌려주고,
 * 실패는 모두 [PromotionFailureException] 으로 던진다. reflow 는 [FlowPagination] 에 위임한다.
 */
internal class PagePromotion(private val pagination: FlowPagination) {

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
     *    ([ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] 호출). 추출 범위는 `ephemeralPage.flowRange` 가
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
     * - **부분 적용 차단**: Step 1 ~ 5 의 staged Document 빌드는 **함수 지역 값**
     *   (`StagedPromotion`) 에서만 일어나며, 외부 [document] 인스턴스에는 영향 0.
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
     * # 구성 단계 함수
     *
     * - [resolvePromotionTarget] — Pre-condition ([com.starpiece.docunote.domain.document.findParentPermanentPage]
     *   top-level extension SSoT 로 부모 검색)
     * - [buildStagedPromotion] — Step 1 ~ 5 와 그 예외 매핑 ([stagePromotion] · [translateFollowingChildren] ·
     *   [recalibratePrecedingChildren] · [assembleStagedPages])
     * - [validateStagedPromotion] — Step 6 ([validatePromotionInvariants])
     * - 본 메서드 ([promote]) — 위 셋을 차례로 부르고 Step 7 reflow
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
    fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement?
    ): PromotionResult {
        val target = resolvePromotionTarget(document, ephemeralPageId)
        val staged = buildStagedPromotion(document, target, newOverlay)
        validateStagedPromotion(staged.document, target)

        // Step 7: cascading reflow — promoted PermanentPage 만. PageId 승계(I-FP3)로 promoted 의 id 는
        // 격상 대상 EphemeralPage 의 id 와 같다. 부모는 문단 수가 줄어들기만 하므로 reflow 의미가 없다.
        val finalDocument = pagination.applyTextFlowChange(
            document = staged.document,
            changedPermanentPageIds = setOf(target.ephemeralPage.id),
            invalidatedParagraphIds = emptySet()
        )
        return PromotionResult(
            document = finalDocument,
            splitMappings = staged.splitInfo.splitMappings
        )
    }

    /** 사전 조건을 통과한 격상 입력 — 대상 EphemeralPage · 그 부모 · 부모 자식 열 안 위치. */
    private data class PromotionTarget(
        val ephemeralPage: EphemeralPage,
        val parentPermanent: PermanentPage,
        val indexInParent: Int
    )

    /** Step 1~5 의 산출 — staged Document 와 Step 1 의 문단 split 매핑([PromotionResult.splitMappings] 의 원천). */
    private data class StagedPromotion(val document: Document, val splitInfo: ParagraphSplitInfo)

    /**
     * 사전 조건 — 격상 대상이 Document 안의 EphemeralPage 이고 overlays 가 비어 있으며(I-EP1), 부모
     * PermanentPage 가 그것을 자식 열에 올리고 있는지 확인한다. staged build 밖이라 위반은 각자의
     * [PromotionFailureException] 문면 그대로 던져진다.
     */
    private fun resolvePromotionTarget(document: Document, ephemeralPageId: PageId): PromotionTarget {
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
        return PromotionTarget(ephemeralPage, parentPermanent, ephemeralIndexInParent)
    }

    /**
     * Step 1~5 — staged Document 빌드. 이 구간의 예외는 모두 [PromotionFailureException] 으로 바꿔
     * 던진다(entity invariant 위반 · 그 밖의 예외를 구분한 문면). staged 결과는 지역 값이라 실패 시
     * 입력 document 는 그대로다.
     */
    private fun buildStagedPromotion(
        document: Document,
        target: PromotionTarget,
        newOverlay: PageElement?
    ): StagedPromotion = try {
        stagePromotion(document, target, newOverlay)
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
        // 기타 예외 (IllegalStateException 등 — Step 2 · 4 의 자식 조회 internal invariant 검증 포함)
        throw PromotionFailureException(
            "Promotion failed at staged build: ${e.message}",
            cause = e
        )
    }

    /** Step 1~5 의 본문 — [buildStagedPromotion] 의 `try` 안에서만 부른다. */
    private fun stagePromotion(
        document: Document,
        target: PromotionTarget,
        newOverlay: PageElement?
    ): StagedPromotion {
        val (ephemeralPage, parentPermanent, ephemeralIndexInParent) = target

        // Step 1: char range 추출 + paragraph split (helper 호출) — 추출 범위는
        //   `[E.start, flow 끝)` 으로 넓혀 격상 대상 이후의 형제(followingChildren) 전량을
        //   promoted 로 동반 이관한다(ADR-0030 — 꼬리 + 자식 동반 이관) — 격상 페이지가 원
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
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(parentPermanent.flow.paragraphs, widenedFlowRange)

        // Step 2: 자식 EphemeralPage 식별 — 격상 대상 직후 형제(followingChildren) 전량이
        //   promoted 기준 flowRange 로 번역되어 promoted 로 동반 이관된다
        //   ([translateFollowingChildrenToPromoted] helper 호출). Step 1 이 추출 범위를 flow
        //   끝까지 넓혔으므로 parent 에는 더 이상 후행 자식이 남지 않는다 — staged 번역값은
        //   Step 6 검증 통과용 최소 정합이고, 최종 자식 chain 의 권위는 Step 7 재유도다.
        val promotedChildren = translateFollowingChildren(document, target)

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
        val recalibratedPrecedingChildren = recalibratePrecedingChildren(
            document = document,
            precedingChildIds = precedingChildIdsList,
            updatedParagraphs = paragraphsForUpdatedPermanent,
            splitInfo = splitInfo
        )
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
        val stagedPages = assembleStagedPages(
            document = document,
            target = target,
            updatedParent = updatedParentPermanent,
            precedingChildren = recalibratedPrecedingChildren,
            promoted = promotedPermanent,
            promotedChildren = promotedChildren
        )
        return StagedPromotion(
            document = Document(
                id = document.id,
                pages = stagedPages,
                metadata = document.metadata
            ),
            splitInfo = splitInfo
        )
    }

    /**
     * Step 2 — 부모 자식 열에서 격상 대상 뒤의 형제(followingChildren)를 찾아 promoted 기준
     * flowRange 로 번역한 열([translateFollowingChildrenToPromoted]).
     */
    private fun translateFollowingChildren(document: Document, target: PromotionTarget): List<EphemeralPage> {
        val childIds = target.parentPermanent.ephemeralPageIds
        val followingChildPages = childIds.subList(target.indexInParent + 1, childIds.size).map { childId ->
            requireChildEphemeral(document, childId, label = "child")
        }
        return translateFollowingChildrenToPromoted(
            followingChildren = followingChildPages,
            ephemeralFlowRange = target.ephemeralPage.flowRange
        )
    }

    /**
     * Step 4 의 격상 대상 직전 자식(precedingChildren)들을 Step 1 의 문단 split 결과에 맞춰 재정렬한
     * 새 인스턴스 열 — id · pageSettings(deep copy) · overlays 는 승계하고 flowRange 만 바꾼다.
     */
    private fun recalibratePrecedingChildren(
        document: Document,
        precedingChildIds: List<PageId>,
        updatedParagraphs: List<Paragraph>,
        splitInfo: ParagraphSplitInfo
    ): List<EphemeralPage> = precedingChildIds.map { childId ->
        val childEphemeral = requireChildEphemeral(document, childId, label = "precedingChild")
        val recalibratedFlowRange = recalibrateChildFlowRange(
            originalFlowRange = childEphemeral.flowRange,
            updatedParagraphs = updatedParagraphs,
            splitInfo = splitInfo
        )
        EphemeralPage(
            id = childEphemeral.id,
            pageSettings = childEphemeral.pageSettings.copy(),       // deep copy
            overlays = childEphemeral.overlays,                       // I-EP1 자체 보존 (빈 list)
            flowRange = recalibratedFlowRange
        )
    }

    /**
     * 부모의 자식 열에 올라 있는 [childId] 의 [EphemeralPage] — 문서에 없거나 다른 타입이면 내부 모순
     * ([IllegalStateException]). [label] 은 메시지에 쓰는 역할 이름("child" · "precedingChild")이다.
     * staged build 안에서 던져져 [buildStagedPromotion] 이 "staged build" 실패로 감싼다.
     */
    private fun requireChildEphemeral(document: Document, childId: PageId, label: String): EphemeralPage {
        val childPage = document.pages.firstOrNull { it.id == childId }
            ?: throw IllegalStateException(
                "Internal: $label EphemeralPage id=${childId.raw} listed in " +
                    "parent.ephemeralPageIds but not found in Document.pages"
            )
        return childPage as? EphemeralPage
            ?: throw IllegalStateException(
                "Internal: $label Page id=${childId.raw} listed in parent.ephemeralPageIds " +
                    "but actual type=${childPage::class.simpleName} (expected EphemeralPage)"
            )
    }

    /**
     * Step 5 — staged Document 의 페이지 열.
     *
     * staged 구조:
     * parent + preceding... + promoted + promotedChildren...
     *
     * 이 구조는 부모 PermanentPage 의 ephemeralPageIds = [preceding...] 가 부모 직후
     * 연속 배치되어야 한다는 I-D4 정합을 보장한다. promotedPermanent 는 원래 격상
     * 대상이 있던 슬롯에 놓이므로 원 시각 슬롯이 보존되고, 그 직후에 동반 이관된
     * promotedChildren 이 연속 배치된다.
     *
     * 원래 ephemeralPage / 원래 precedingChild / 원래 followingChild 위치는 모두 skip
     * 하고, precedingChildren 은 updatedParent 위치 직후에, 동반 이관된
     * promotedChildren 은 promoted 위치 직후에 각각 재구성된 순서로 일괄 삽입한다.
     */
    private fun assembleStagedPages(
        document: Document,
        target: PromotionTarget,
        updatedParent: PermanentPage,
        precedingChildren: List<EphemeralPage>,
        promoted: PermanentPage,
        promotedChildren: List<EphemeralPage>
    ): List<Page> {
        val promotedChildIdSet: Set<PageId> = promotedChildren.map { it.id }.toSet()
        val precedingChildIdSet: Set<PageId> = precedingChildren.map { it.id }.toSet()
        return buildList(document.pages.size + 1) {
            for (page in document.pages) {
                when {
                    page.id == target.parentPermanent.id -> {
                        // updatedParent + precedingChildren_recalibrated 연속 배치 (I-D4 정합)
                        add(updatedParent)
                        addAll(precedingChildren)
                    }
                    page.id == target.ephemeralPage.id -> {
                        // promotedPermanent + 동반 이관 자식(promotedChildren) 연속 배치
                        // (I-D4 정합)
                        add(promoted)
                        addAll(promotedChildren)
                    }
                    page.id in precedingChildIdSet -> Unit  // 이미 updatedParent 직후 일괄 삽입
                    page.id in promotedChildIdSet -> Unit  // 이미 promotedPermanent 직후 삽입
                    else -> add(page)
                }
            }
        }
    }

    /** Step 6 — staged Document 검증(DocumentValidator + I-FP3 자체 검증). 위반은 "staged validation" 실패. */
    private fun validateStagedPromotion(stagedDocument: Document, target: PromotionTarget) {
        try {
            validatePromotionInvariants(
                stagedDocument = stagedDocument,
                promotedPageId = target.ephemeralPage.id,
                parentPageId = target.parentPermanent.id
            )
        } catch (e: DomainInvariantViolation) {
            throw PromotionFailureException(
                "Promotion failed at staged validation: ${e.message}",
                cause = e
            )
        }
    }

    /**
     * promote Step 4 안 precedingChild 의 flowRange 를 split 결과 paragraph 인스턴스 변경에 맞춰
     * 자동 재정렬한다.
     *
     * # 책임
     *
     * [ParagraphRangeSplitter.extractCharRangeWithParagraphSplit] (Step 1) 의 결과로 paragraph 인스턴스가 변경된 영역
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
     * 본 helper 는 promote Step 4 의 [recalibratePrecedingChildren] 안 단 한 번 호출 (DRY 정합).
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
     * 이동해야 한다 — promote 는 문단 중간 시작(Case B)을 처리하므로, 문단 index 평행 이동만으로는
     * 같은 문단 안 자식의 char 좌표가 맞지 않는다.
     *
     * # 승계 규율 (I-EP1 / I-EP2)
     *
     * 반환된 각 [EphemeralPage] 는 id·`pageSettings.copy()`·overlays 를 그대로 승계하고
     * flowRange 만 교체한다.
     *
     * # SSoT
     *
     * 본 helper 는 promote Step 2 의 [translateFollowingChildren] 안 단 한 번 호출한다 — promote 축의 자식
     * 번역 산식의 단일 진실 공급원이다.
     *
     * # 오라클 공백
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
    fun translateFollowingChildrenToPromoted(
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
}
