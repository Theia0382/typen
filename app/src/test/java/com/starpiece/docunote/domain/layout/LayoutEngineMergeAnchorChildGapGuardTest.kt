package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MergeTestCase
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.SplitMergeFixtures
import org.junit.Test

/**
 * `LayoutEngineImpl.merge` Step 6 이 anchor 자신이 보유한 자식 EphemeralPage 의 flowRange 를
 * 손대지 않는 데서 오는 경계 결함을 현실적 fixture(첫 자식 start > (0,0), 병합 후 자식 chain
 * 생존 pageSettings) 로 재현하는 가드.
 *
 * # 책임
 *
 * anchor 가 자식을 보유한 채 병합될 때, anchor 마지막 자식의 flowRange.end 가 결합 후의
 * parentParagraphsSize 까지 확장되지 않으면 그 gap(merged 의 직접 표시 구간)이 [DocumentValidator]
 * 의 I-PP3/I-PP4 를 위반한다. 자식 유무 조합 3가지(anchor 자식 ∧ merged 자식 / anchor 자식 ∧
 * merged 무자식 / anchor 무자식 ∧ merged 자식)를 각각 재현한다.
 *
 * # 결과 상태 관측 원칙
 *
 * 각 가드는 (1) 자식 chain 이 실제로 생존함을 먼저 확인(non-vacuity 선행 단언)한 뒤에만
 * (2) chain 순서·연속성·cover 를 검증한다. anchor 무자식 케이스는 Step 6 의 해당 arm 이
 * 애초에 개입하지 않는 대조군으로, 흡수(disposal) 가 정상 동작함을 함께 확인한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [ITextMeasurement] / Mock [ILineBreaker] 만 사용.
 */
class LayoutEngineMergeAnchorChildGapGuardTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun runMerge(testCase: MergeTestCase): com.starpiece.docunote.domain.document.model.Document {
        val engine = newEngine()
        return engine.merge(
            document = testCase.document,
            anchorPermanentPageId = testCase.anchorPermanentPageId,
            mergedPermanentPageId = testCase.mergedPermanentPageId
        )
    }

    private fun extractCombinedAnchor(
        resultDocument: com.starpiece.docunote.domain.document.model.Document,
        testCase: MergeTestCase
    ): PermanentPage =
        resultDocument.pages.first { it.id == testCase.anchorPermanentPageId } as PermanentPage

    /**
     * 결과 자식 chain 이 서로 char-level 로 인접(I-PP4)하고, 마지막 자식의 end 가 결합 flow
     * 끝까지 도달(I-PP3)하는지 리터럴로 검증하는 공통 helper.
     */
    private fun assertChainCoverContinuous(
        resultDocument: com.starpiece.docunote.domain.document.model.Document,
        combinedAnchor: PermanentPage
    ) {
        val children = combinedAnchor.ephemeralPageIds.map { id ->
            resultDocument.pages.first { it.id == id } as EphemeralPage
        }
        for (i in 1 until children.size) {
            val prevEnd = children[i - 1].flowRange
            val currStart = children[i].flowRange
            assertThat(prevEnd.endParaIndex).isEqualTo(currStart.startParaIndex)
            assertThat(prevEnd.endCharInPara).isEqualTo(currStart.startCharInPara)
        }
        val lastChild = children.last()
        assertThat(lastChild.flowRange.endParaIndex).isEqualTo(combinedAnchor.flow.paragraphs.size)
        assertThat(lastChild.flowRange.endCharInPara).isEqualTo(0)
    }

    // =============================================================
    // 경우 A — anchor 자식 보유 ∧ merged 자식 보유
    // =============================================================

    @Test
    fun `case A - anchor and merged both have children - anchor last child end extends to cover merged`() {
        val testCase = SplitMergeFixtures.mergeWithChildrenChain()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        assertThat(combinedAnchor.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedCombinedParagraphs).inOrder()

        // non-vacuity 선행 단언
        assertThat(combinedAnchor.ephemeralPageIds).isNotEmpty()

        // anchor 측 자식 id + merged 측 자식 id 가 순서대로 재사용된다 (anchor 측 id 보존)
        assertThat(combinedAnchor.ephemeralPageIds)
            .containsExactlyElementsIn(testCase.expectedCombinedEphemeralPageIds).inOrder()

        assertChainCoverContinuous(resultDocument, combinedAnchor)
    }

    // =============================================================
    // 경우 B — anchor 자식 보유 ∧ merged 무자식
    // =============================================================

    @Test
    fun `case B - anchor has children and merged has none - anchor last child end extends to combined flow end`() {
        val testCase = SplitMergeFixtures.mergeAnchorChildrenMergedNoChildren()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        assertThat(combinedAnchor.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedCombinedParagraphs).inOrder()

        // non-vacuity 선행 단언
        assertThat(combinedAnchor.ephemeralPageIds).isNotEmpty()

        // anchor 측 자식 id 가 재사용 pool 의 첫 원소로 보존된다 (anchor 측 id 보존).
        // merged 는 자식이 없었으므로 pool 은 anchorChildId 1 개뿐 — overflow 가 그 pool 을
        // 초과하는 만큼만 신규 id 가 발급된다.
        assertThat(combinedAnchor.ephemeralPageIds.first())
            .isEqualTo(testCase.expectedCombinedEphemeralPageIds.first())

        assertChainCoverContinuous(resultDocument, combinedAnchor)
    }

    // =============================================================
    // 대조군 — anchor 무자식 ∧ merged 자식 보유
    // =============================================================

    @Test
    fun `anchor has no children and merged has children - absorption succeeds without anchor-side fix`() {
        val testCase = SplitMergeFixtures.mergeAnchorNoChildrenMergedHasChildren()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        assertThat(combinedAnchor.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedCombinedParagraphs).inOrder()
        assertThat(resultDocument.pages.any { it.id == testCase.mergedPermanentPageId }).isFalse()

        // anchor 가 애초에 자식이 없었으므로 largePageSettings 흡수 아래서는 merged 의 자식도
        // Auto-Disposal 로 전량 해제된다 — Step 6 의 anchor 마지막 자식 end 확장 arm 은 이
        // 경로에 개입할 여지 자체가 없다(대조군).
        assertThat(combinedAnchor.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // 포화 anchor 흡수의 페이지 수 net 불변 (리터럴 고정, 회귀 봉인)
    // =============================================================

    @Test
    fun `saturated anchor absorbing merged keeps total page count net-unchanged`() {
        val testCase = SplitMergeFixtures.mergeAutoCreationCascading()
        val beforePermanentCount = testCase.document.pages.filterIsInstance<PermanentPage>().size
        val beforeEphemeralCount = testCase.document.pages.filterIsInstance<EphemeralPage>().size

        val resultDocument = runMerge(testCase)

        val afterPermanentCount = resultDocument.pages.filterIsInstance<PermanentPage>().size
        val afterEphemeralCount = resultDocument.pages.filterIsInstance<EphemeralPage>().size

        // 관측값을 리터럴로 고정한다 (회귀 봉인). anchor(2 paragraphs, 자체 fit 영역을 정확히
        // 채움 — 포화) + merged(2 paragraphs, 자식 0) 흡수는 merged 인스턴스 제거
        // (PermanentPage −1) 와 동시에, 흡수분이 anchor 의 자체 fit 영역을 넘는 만큼 자식
        // EphemeralPage 신규 생성(EphemeralPage +1) 을 유발한다. 총 페이지 수(Permanent+Ephemeral)
        // 는 병합 전후 net 불변이므로, 총수만 비교하는 구조 전이 판정 조건은 이 경계에서
        // 무발화한다 — 분해 카운트(Permanent/Ephemeral 각각의 증감) 로만 판별 가능하다.
        assertThat(beforePermanentCount).isEqualTo(2)
        assertThat(beforeEphemeralCount).isEqualTo(0)
        assertThat(afterPermanentCount).isEqualTo(1)
        assertThat(afterEphemeralCount).isEqualTo(1)
        assertThat(afterPermanentCount + afterEphemeralCount)
            .isEqualTo(beforePermanentCount + beforeEphemeralCount)
    }
}
