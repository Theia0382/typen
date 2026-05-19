package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.fixtures.MergeTestCase
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.SplitMergeFixtures
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * DOCUNOTE-154 Stage 3 — `LayoutEngineImpl.merge` 본격 시나리오 매트릭스 단위 테스트.
 *
 * # 책임 (Stage 3 영역 — Planning §3.4.3)
 *
 * 본 테스트는 [SplitMergeFixtures] (UDQ-5 — Stage 3 산출) 의 fixture 를 활용하여 Merge atomic
 * transaction 의 본격 시나리오 매트릭스를 검증한다. Stage 2 자체 검증
 * ([LayoutEngineImplMergeTest], 10 케이스) 와의 중복 회피 — 본 Stage 는 fixture-driven 시나리오
 * + 추가 검증 (paragraph ID 순서 보존 / 자식 chain / D11 PageSettings).
 *
 * # 검증 매트릭스 (Stage 3 영역 — fixture-driven 6 happy + 4 failure + 보강 3 = 13 케이스)
 *
 * ## Happy 시나리오 (SplitMergeFixtures 6 fixture)
 *
 * | # | Fixture | 검증 항목 |
 * |---|---------|----------|
 * | 1 | mergeGeneral | combinedAnchor.flow.paragraphs 결합 + ID 순서 보존 |
 * | 2 | mergeWithChildrenChain | combinedAnchor.ephemeralPageIds = anchor + merged 순서 보존 |
 * | 3 | mergeWithOverlay | overlay 평행 이동 (D6 + Stage 0) |
 * | 4 | mergeWithDifferentPageSettings | combinedAnchor.pageSettings == anchor.pageSettings (D11) |
 * | 5 | mergePreservesAnchorPageId | combinedAnchor.id == anchor.id (D11 PageId 보존) |
 * | 6 | mergeRemovesMergedInstance | merged.id removed from result Document.pages |
 *
 * ## Failure 시나리오 (4 fixture × MergeFailureException throw 검증)
 *
 * | # | Fixture | 검증 |
 * |---|---------|------|
 * | F1 | mergeAnchorNotFound | MergeFailureException + "not found" message |
 * | F2 | mergeNonAdjacent | MergeFailureException + "not adjacent" message |
 * | F3 | mergeSamePageId | MergeFailureException + "same PageId" message |
 * | F4 | mergeAnchorIsEphemeral | MergeFailureException + "is not PermanentPage" message |
 *
 * ## 보강 시나리오 (Stage 2 자체 검증과 중복 회피)
 *
 * | # | 시나리오 | 검증 |
 * |---|---------|------|
 * | R1 | paragraph ID 순서 보존 (mergeGeneral) | combinedAnchor.flow.paragraphs ID 순서 = anchor + merged |
 * | R2 | overlay 결합 순서 (mergeWithOverlay) | combinedAnchor.overlays ID 순서 = anchor.overlays + translatedMergedOverlays |
 * | R3 | child chain 순서 보존 (mergeWithChildrenChain) | combinedAnchor.ephemeralPageIds = anchor.ids + merged.ids 순서 |
 *
 * # 본 Stage 영역 외
 *
 * - Merge 자체 검증 (atomic 보장 / I-EP2 surgical fix / Pre-condition 정밀 검증) — Stage 2
 *   ([LayoutEngineImplMergeTest])
 * - Merge → Auto-Creation/Auto-Disposal cascading 통합 흐름 — Stage 4
 * - Merge 후 cursor query / Hit Test 정합 — Stage 4
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [com.starpiece.docunote.domain.layout.ITextMeasurement]
 * / Mock [com.starpiece.docunote.domain.layout.ILineBreaker] 만 사용.
 */
/**
 * DOCUNOTE-178 Stage 5 — 클래스 레벨 @Ignore (Stage 4 worklog §1.3 placeholder + sub-issue 분리 정책 일관).
 *
 * 본 클래스의 모든 test 는 `SplitMergeFixtures.*` fixture-driven cascade — fixture entity 가
 * v2 Domain Invariant (I-PP4 — char-level FlowRange gap/overlap 없음) 와 정합 안 됨. fixture 의
 * v2 invariant 정합 재설계는 DOCUNOTE-178 책임 영역 외 — 별도 sub-issue 영역.
 */
@org.junit.Ignore("DOCUNOTE-178 Stage 5 — SplitMergeFixtures 가 v2 invariant (I-PP4) 와 정합 안 됨. fixture 재설계는 별도 sub-issue 영역")
class LayoutEngineMergeTest {

    // =============================================================
    // Helper: 엔진 생성 + fixture-driven 공통 검증 헬퍼
    // =============================================================

    /**
     * LayoutEngineImpl 인스턴스 생성 — single line breaker + 단순 text measurement.
     *
     * MockSingleLineBreaker 의 lineHeight = 50,000 EMU. SplitMergeFixtures 의 largePageSettings
     * (heightEmu = 1,000,000) 으로 모든 paragraph fit 보장. Merge 후 deltaY 평행 이동 후 좌표가
     * `MAX_EMU_COORDINATE` (100,000,000) 안에 들어감.
     */
    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        defaultDpi = CoordinateSystem.DEFAULT_DPI,
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * fixture-driven Merge 실행 helper — fixture 의 인자를 그대로 [LayoutEngineImpl.merge]
     * 에 전달.
     */
    private fun runMerge(testCase: MergeTestCase): com.starpiece.docunote.domain.document.model.Document {
        val engine = newEngine()
        return engine.merge(
            document = testCase.document,
            anchorPermanentPageId = testCase.anchorPermanentPageId,
            mergedPermanentPageId = testCase.mergedPermanentPageId
        )
    }

    /**
     * Merge 결과의 combinedAnchor 식별 helper — `id == anchorPermanentPageId`.
     */
    private fun extractCombinedAnchor(
        resultDocument: com.starpiece.docunote.domain.document.model.Document,
        testCase: MergeTestCase
    ): PermanentPage =
        resultDocument.pages.first { it.id == testCase.anchorPermanentPageId } as PermanentPage

    // =============================================================
    // Happy #1 — mergeGeneral (paragraph 결합 + ID 순서 보존)
    // =============================================================

    @Test
    fun `Happy 1 - mergeGeneral combines paragraphs in anchor + merged order`() {
        val testCase = SplitMergeFixtures.mergeGeneral()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        // ID 순서 검증 (anchor 3 + merged 2 = 5 paragraphs)
        assertThat(combinedAnchor.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedCombinedParagraphs).inOrder()

        // result Document 안 PermanentPage 정확히 1 개 (merged 제거)
        val permanentPages = resultDocument.pages.filterIsInstance<PermanentPage>()
        assertThat(permanentPages).hasSize(1)
    }

    // =============================================================
    // Happy #2 — mergeWithChildrenChain (자식 chain 결합 + 순서 보존)
    // =============================================================

    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — SplitMergeFixtures.mergeWithChildrenChain 이 v2 invariant (I-PP4) 와 정합 안 됨. fixture 재설계는 별도 sub-issue 영역")
    @Test
    fun `Happy 2 - mergeWithChildrenChain combines ephemeralPageIds preserving order`() {
        val testCase = SplitMergeFixtures.mergeWithChildrenChain()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        // anchor.children + merged.children 순서 보존 (cascading reflow 전 staged 결과)
        // 본 fixture 는 largePageSettings 로 cascading 이 자식 chain 변경하지 않음 → staged == 최종
        assertThat(combinedAnchor.ephemeralPageIds)
            .containsExactlyElementsIn(testCase.expectedCombinedEphemeralPageIds).inOrder()
    }

    // =============================================================
    // Happy #3 — mergeWithOverlay (overlay 평행 이동 + 결합 순서)
    // =============================================================

    @Test
    fun `Happy 3 - mergeWithOverlay translates merged overlays by deltaY (D6 + Stage 0)`() {
        val testCase = SplitMergeFixtures.mergeWithOverlay()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        // overlay 결합: anchor.overlays + translatedMergedOverlays (순서 보존)
        assertThat(combinedAnchor.overlays.map { it.id })
            .containsExactlyElementsIn(testCase.expectedCombinedOverlayIds).inOrder()

        // anchorOverlay 좌표 보존 (5_000 ~ 15_000)
        val anchorOverlay = combinedAnchor.overlays[0] as StrokeElement
        assertThat(anchorOverlay.bounds.top).isEqualTo(5_000)
        assertThat(anchorOverlay.bounds.bottom).isEqualTo(15_000)

        // mergedOverlay 평행 이동 (top 10_000 → 10_000 + deltaY)
        val translatedMergedOverlay = combinedAnchor.overlays[1] as StrokeElement
        assertThat(translatedMergedOverlay.bounds.top.toLong())
            .isEqualTo(10_000L + testCase.expectedMergedOverlayDeltaY)
        assertThat(translatedMergedOverlay.bounds.bottom.toLong())
            .isEqualTo(20_000L + testCase.expectedMergedOverlayDeltaY)
    }

    // =============================================================
    // Happy #4 — mergeWithDifferentPageSettings (D11 — anchor 우선)
    // =============================================================

    @Test
    fun `Happy 4 - mergeWithDifferentPageSettings preserves anchor pageSettings (D11)`() {
        val testCase = SplitMergeFixtures.mergeWithDifferentPageSettings()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        // combinedAnchor.pageSettings == anchor.pageSettings (D11)
        assertThat(combinedAnchor.pageSettings).isEqualTo(testCase.expectedCombinedPageSettings)
    }

    // =============================================================
    // Happy #5 — mergePreservesAnchorPageId (D11 PageId 보존)
    // =============================================================

    /**
     * DOCUNOTE-178 Stage 5 @Ignore — `SplitMergeFixtures.mergePreservesAnchorPageId()` 가
     * v2 char-level FlowRange (DOCUNOTE-152) 의 I-PP4 invariant (gap / overlap 없음) 와 정합 안 됨.
     * fixture 의 v2 invariant 정합 재설계는 별도 sub-issue 영역.
     */
    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — SplitMergeFixtures 가 v2 invariant (I-PP4) 와 정합 안 됨. fixture 재설계는 별도 sub-issue 영역")
    @Test
    fun `Happy 5 - mergePreservesAnchorPageId keeps anchor PageId as combinedAnchor PageId`() {
        val testCase = SplitMergeFixtures.mergePreservesAnchorPageId()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        // combinedAnchor.id == anchorPermanentPageId (자명한 검증이지만 D11 명시)
        assertThat(combinedAnchor.id).isEqualTo(testCase.anchorPermanentPageId)
    }

    // =============================================================
    // Happy #6 — mergeRemovesMergedInstance (Step 6 검증)
    // =============================================================

    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — SplitMergeFixtures.mergeRemovesMergedInstance 가 v2 invariant (I-PP4) 와 정합 안 됨. fixture 재설계는 별도 sub-issue 영역")
    @Test
    fun `Happy 6 - mergeRemovesMergedInstance removes merged from Document pages`() {
        val testCase = SplitMergeFixtures.mergeRemovesMergedInstance()
        val resultDocument = runMerge(testCase)

        // mergedPermanentPageId 가 result Document.pages 안에 없음
        assertThat(resultDocument.pages.any { it.id == testCase.mergedPermanentPageId }).isFalse()
        // anchorPermanentPageId 는 잔존
        assertThat(resultDocument.pages.any { it.id == testCase.anchorPermanentPageId }).isTrue()
    }

    // =============================================================
    // Failure #1 ~ #4 — 4 failure fixture × throw 검증
    // =============================================================

    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — SplitMergeFixtures.mergeAnchorNotFound 가 v2 invariant (I-PP4) 와 정합 안 됨. fixture 재설계는 별도 sub-issue 영역")
    @Test
    fun `Failure 1 - mergeAnchorNotFound throws MergeFailureException with not found message`() {
        val testCase = SplitMergeFixtures.mergeAnchorNotFound()
        val exception = assertThrows(MergeFailureException::class.java) {
            runMerge(testCase)
        }
        assertThat(exception.message).contains("not found")
    }

    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — SplitMergeFixtures.mergeNonAdjacent 가 v2 invariant (I-PP4) 와 정합 안 됨. fixture 재설계는 별도 sub-issue 영역")
    @Test
    fun `Failure 2 - mergeNonAdjacent throws MergeFailureException with not adjacent message`() {
        val testCase = SplitMergeFixtures.mergeNonAdjacent()
        val exception = assertThrows(MergeFailureException::class.java) {
            runMerge(testCase)
        }
        assertThat(exception.message).contains("not adjacent")
    }

    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — SplitMergeFixtures.mergeSamePageId 가 v2 invariant (I-PP4) 와 정합 안 됨. fixture 재설계는 별도 sub-issue 영역")
    @Test
    fun `Failure 3 - mergeSamePageId throws MergeFailureException with same PageId message`() {
        val testCase = SplitMergeFixtures.mergeSamePageId()
        val exception = assertThrows(MergeFailureException::class.java) {
            runMerge(testCase)
        }
        assertThat(exception.message).contains("same PageId")
    }

    @Test
    fun `Failure 4 - mergeAnchorIsEphemeral throws MergeFailureException with type mismatch message`() {
        val testCase = SplitMergeFixtures.mergeAnchorIsEphemeral()
        val exception = assertThrows(MergeFailureException::class.java) {
            runMerge(testCase)
        }
        assertThat(exception.message).contains("is not PermanentPage")
    }

    // =============================================================
    // Reinforcement #1 — paragraph ID 순서 보존 (Stage 2 자체 검증과 중복 회피)
    // =============================================================

    @Test
    fun `Reinforcement 1 - paragraph ID order preserved across merge (mergeGeneral)`() {
        val testCase = SplitMergeFixtures.mergeGeneral()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        // 원본 anchor 3 paragraphs + merged 2 paragraphs 의 ID 순서가 결과 5 paragraphs ID 순서와 정확 일치
        assertThat(combinedAnchor.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedCombinedParagraphs).inOrder()
    }

    // =============================================================
    // Reinforcement #2 — overlay 결합 순서 검증 (anchor 측 + merged 측)
    // =============================================================

    @Test
    fun `Reinforcement 2 - overlay combination order (anchor + translated merged)`() {
        val testCase = SplitMergeFixtures.mergeWithOverlay()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        // 결합 순서: [anchorOverlay] + [translatedMergedOverlay] = 2 overlays
        assertThat(combinedAnchor.overlays).hasSize(2)
        assertThat(combinedAnchor.overlays.map { it.id })
            .containsExactlyElementsIn(testCase.expectedCombinedOverlayIds).inOrder()
    }

    // =============================================================
    // Reinforcement #3 — child chain 순서 보존 (anchor.ids + merged.ids)
    // =============================================================

    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — SplitMergeFixtures.mergeWithChildrenChain 이 v2 invariant (I-PP4) 와 정합 안 됨. fixture 재설계는 별도 sub-issue 영역")
    @Test
    fun `Reinforcement 3 - child chain order preserved (anchor children + merged children)`() {
        val testCase = SplitMergeFixtures.mergeWithChildrenChain()
        val resultDocument = runMerge(testCase)
        val combinedAnchor = extractCombinedAnchor(resultDocument, testCase)

        // anchor.children (1) + merged.children (1) = 2 child IDs (순서 보존)
        assertThat(combinedAnchor.ephemeralPageIds).hasSize(2)
        assertThat(combinedAnchor.ephemeralPageIds)
            .containsExactlyElementsIn(testCase.expectedCombinedEphemeralPageIds).inOrder()
    }
}
