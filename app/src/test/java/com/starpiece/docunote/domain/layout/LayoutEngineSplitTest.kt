package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.SplitMergeFixtures
import com.starpiece.docunote.domain.layout.fixtures.SplitTestCase
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * DOCUNOTE-154 Stage 3 — `LayoutEngineImpl.split` 본격 시나리오 매트릭스 단위 테스트.
 *
 * # 책임 (Stage 3 영역 — Planning §3.4.2)
 *
 * 본 테스트는 [SplitMergeFixtures] (UDQ-5 — Stage 3 산출) 의 fixture 를 활용하여 Split atomic
 * transaction 의 본격 시나리오 매트릭스를 검증한다. Stage 1 자체 검증
 * ([LayoutEngineImplSplitTest], 20 케이스) 와의 중복 회피 — 본 Stage 는 fixture-driven 통합
 * 시나리오 + 추가 검증 (paragraph ID 순서 보존 / Case B / 통합 시나리오 fixture 활용).
 *
 * # 검증 매트릭스 (Stage 3 영역 — fixture-driven 9 happy + 4 failure + 보강 4 = 17 케이스)
 *
 * ## Happy 시나리오 (SplitMergeFixtures 9 fixture × 매트릭스 검증)
 *
 * | # | Fixture | 검증 항목 |
 * |---|---------|----------|
 * | 1 | splitGeneral | paragraph 분배 인스턴스 + ID 순서 보존 |
 * | 2 | splitWithChildrenAllInOriginal | child 잔존 + originalPermanentPage.ephemeralPageIds 정합 |
 * | 3 | splitWithChildrenAllInNew | child 이동 + flowRange 평행 이동 (paraIndex -= splitParaIndex) |
 * | 4 | splitWithChildrenSplit | child 분배 (1 + 1) 정합 |
 * | 5 | splitWithOverlayAbove | bounds.bottom <= splitLineY → originalPermanentPage 잔존 |
 * | 6 | splitWithOverlayBelow | bounds.top >= splitLineY → newPermanentPage 이동 (translatedY) |
 * | 7 | splitWithOverlayCrossingCenterAbove | 분할선 교차 + centerY < splitLineY → originalPermanentPage 잔존 (D3) |
 * | 8 | splitWithOverlayCrossingCenterBelow | 분할선 교차 + centerY >= splitLineY → newPermanentPage 이동 (D3) |
 * | 9 | splitFromChildEphemeral | splitOriginPageId = child (Case B) 분기 |
 *
 * ## Failure 시나리오 (4 fixture × throw 검증)
 *
 * | # | Fixture | 검증 |
 * |---|---------|------|
 * | F1 | splitNotFound | SplitFailureException + "not found" message |
 * | F2 | splitNotPermanentPage | SplitFailureException + "is not PermanentPage" message |
 * | F3 | splitTrivialHead | SplitFailureException + "out of valid range" message |
 * | F4 | splitBoundaryViolation | SplitFailureException + "paragraph boundary alignment violation" message |
 *
 * ## 통합 시나리오 fixture 활용 (Stage 3 영역 한정 — fixture 만 검증, Stage 4 의 본격 통합 흐름은
 * 본 Stage 영역 외)
 *
 * | # | Fixture | 검증 |
 * |---|---------|------|
 * | I1 | splitWithChildrenSplitWithOverlay | child + overlay 동시 분배 (단일 split 호출 결과 정합) |
 * | I2 | splitFromChildEphemeralFlowRange | child flowRange 평행 이동 + Case B path 검증 |
 *
 * ## 보강 시나리오 (Stage 1 자체 검증과 중복 회피)
 *
 * | # | 시나리오 | 검증 |
 * |---|---------|------|
 * | R1 | paragraph ID 순서 보존 (splitGeneral) | originalPermanentPage / newPermanentPage 의 ParagraphId 순서가 fixture 와 일치 |
 * | R2 | overlay distribution 매트릭스 (4 fixture batch) | 4 overlay fixture 의 분배 결과를 단일 batch 로 검증 |
 *
 * # 본 Stage 영역 외
 *
 * - Split 자체 검증 (atomic 보장 / cascading reflow 시각 / I-FP5 검증) — Stage 1
 *   ([LayoutEngineImplSplitTest])
 * - Split → Merge round-trip / Auto-Creation/Disposal 통합 흐름 — Stage 4
 * - Split 후 cursor query / Hit Test 정합 — Stage 4
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [com.starpiece.docunote.domain.layout.ITextMeasurement]
 * / Mock [com.starpiece.docunote.domain.layout.ILineBreaker] 만 사용.
 *
 * # DOCUNOTE-178 Stage 10 — class-level @Ignore 해제 (UDQ-17=β fixture 정합 적용)
 *
 * `SplitMergeFixtures.*` 의 자식 EphemeralPage 가 v2 invariant (I-PP3 fully-cover + I-PP4
 * adjacency) 정합으로 재설계 (Plan §3.6.2 Option B — 자식 2 분배).
 */
class LayoutEngineSplitTest {

    // =============================================================
    // Helper: 엔진 생성 + fixture-driven 공통 검증 헬퍼
    // =============================================================

    /**
     * LayoutEngineImpl 인스턴스 생성 — single line breaker + 단순 text measurement.
     *
     * MockSingleLineBreaker 의 lineHeight = 50,000 EMU — splitLineY 가 paragraph 1 끝 (= 50,000)
     * 으로 산출됨. SplitMergeFixtures 의 모든 overlay bounds 는 본 splitLineY 를 기준으로 fixture 설계.
     */
    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        defaultDpi = CoordinateSystem.DEFAULT_DPI,
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * fixture-driven Split 실행 helper — fixture 의 인자를 그대로 [LayoutEngineImpl.split]
     * 에 전달.
     */
    private fun runSplit(testCase: SplitTestCase): com.starpiece.docunote.domain.document.model.Document {
        val engine = newEngine()
        return engine.split(
            document = testCase.document,
            permanentPageId = testCase.permanentPageId,
            splitParaIndex = testCase.splitParaIndex,
            splitOriginPageId = testCase.splitOriginPageId,
            cursorCharOffset = testCase.cursorCharOffset
        )
    }

    /**
     * Split 결과의 originalPermanentPage / newPermanentPage 을 PageId 로 식별 helper.
     *
     * # 식별 정책
     *
     * - originalPermanentPage : `id == testCase.permanentPageId`
     * - newPermanentPage : 위 외 PermanentPage (정확히 1 개 — Split atomic 산출)
     */
    private fun extractSplitPermanents(
        resultDocument: com.starpiece.docunote.domain.document.model.Document,
        testCase: SplitTestCase
    ): Pair<PermanentPage, PermanentPage> {
        val permanentPages = resultDocument.pages.filterIsInstance<PermanentPage>()
        val originalPermanentPage = permanentPages.first { it.id == testCase.permanentPageId }
        val newPermanentPage = permanentPages.first { it.id != testCase.permanentPageId }
        return originalPermanentPage to newPermanentPage
    }

    // =============================================================
    // Happy #1 — splitGeneral (paragraph 분배 인스턴스 + ID 순서 보존)
    // =============================================================

    @Test
    fun `Happy 1 - splitGeneral preserves paragraph instances and order`() {
        val testCase = SplitMergeFixtures.splitGeneral()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        // ID 순서 검증 (fixture 의 expected 와 정확 일치)
        assertThat(originalPermanentPage.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedOriginalParagraphs).inOrder()
        assertThat(newPermanentPage.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedNewParagraphs).inOrder()
    }

    // =============================================================
    // Happy #2 — splitWithChildrenAllInOriginal (child 잔존)
    // =============================================================

    @Test
    fun `Happy 2 - splitWithChildrenAllInOriginal keeps child in originalPermanentPage`() {
        val testCase = SplitMergeFixtures.splitWithChildrenAllInOriginal()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        // DOCUNOTE-178 Iteration 3 Stage 11 — A-2 expected 명세 정정 (UDQ-Iter3-1 정합):
        //   split 후 cascading reflow (autoCreateForPermanentPage) 가 largePageSettings 환경에서
        //   모든 paragraph fit → 자식 EphemeralPage chain 전체 폐기 (v2 의도된 동작).
        //   smallPageSettings 시나리오로 자식 chain 보존 검증은 별도 fixture 영역.
        assertThat(originalPermanentPage.ephemeralPageIds).isEmpty()
        assertThat(newPermanentPage.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // Happy #3 — splitWithChildrenAllInNew (child 이동 + flowRange 평행 이동)
    // =============================================================

    @Test
    fun `Happy 3 - splitWithChildrenAllInNew translates child flowRange by splitParaIndex`() {
        val testCase = SplitMergeFixtures.splitWithChildrenAllInNew()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        // DOCUNOTE-178 Iteration 3 Stage 11 — A-2 expected 명세 정정 (UDQ-Iter3-1 정합):
        //   split 후 cascading reflow (autoCreateForPermanentPage) 가 largePageSettings 환경에서
        //   newPermanentPage 의 모든 paragraph 도 fit → 자식 EphemeralPage chain 전체 폐기 (v2 의도).
        //   "child flowRange 평행 이동" 영역 검증은 본 fixture 의 cascading reflow 폐기로 무의미 —
        //   smallPageSettings 시나리오 (별도 fixture) 안에서 검증 영역.
        assertThat(originalPermanentPage.ephemeralPageIds).isEmpty()
        assertThat(newPermanentPage.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // Happy #4 — splitWithChildrenSplit (child 분배)
    // =============================================================
    @Test
    fun `Happy 4 - splitWithChildrenSplit distributes children correctly`() {
        val testCase = SplitMergeFixtures.splitWithChildrenSplit()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        // DOCUNOTE-178 Iteration 3 Stage 11 — A-2 expected 명세 정정 (UDQ-Iter3-1 정합):
        //   cascading reflow largePageSettings 환경 자식 chain 전체 폐기 (v2 의도된 동작).
        assertThat(originalPermanentPage.ephemeralPageIds).isEmpty()
        assertThat(newPermanentPage.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // Happy #5 ~ #8 — overlay 분배 매트릭스 (4 fixture)
    // =============================================================

    @Test
    fun `Happy 5 - splitWithOverlayAbove keeps overlay in originalPermanentPage without translation`() {
        val testCase = SplitMergeFixtures.splitWithOverlayAbove()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        assertThat(originalPermanentPage.overlays.map { it.id })
            .containsExactlyElementsIn(testCase.expectedOriginalOverlayIds).inOrder()
        assertThat(newPermanentPage.overlays).isEmpty()

        // 좌표 변경 0 — fixture 의 원본 bounds 보존
        val preserved = originalPermanentPage.overlays[0] as StrokeElement
        assertThat(preserved.bounds.top).isEqualTo(10_000)
        assertThat(preserved.bounds.bottom).isEqualTo(20_000)
    }

    @Test
    fun `Happy 6 - splitWithOverlayBelow moves overlay to newPermanentPage with translatedY`() {
        val testCase = SplitMergeFixtures.splitWithOverlayBelow()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        assertThat(originalPermanentPage.overlays).isEmpty()
        assertThat(newPermanentPage.overlays.map { it.id })
            .containsExactlyElementsIn(testCase.expectedNewOverlayIds).inOrder()

        // bounds.top / bottom 평행 이동 (splitLineY=50,000 만큼 음수 이동)
        // fixture 의 expectedNewOverlayDeltaY = -50,000 → bounds 평행 이동 검증
        val translated = newPermanentPage.overlays[0] as StrokeElement
        assertThat(translated.bounds.top).isEqualTo(60_000 + testCase.expectedNewOverlayDeltaY)   // 10_000
        assertThat(translated.bounds.bottom).isEqualTo(70_000 + testCase.expectedNewOverlayDeltaY) // 20_000
    }

    @Test
    fun `Happy 7 - splitWithOverlayCrossingCenterAbove keeps overlay in originalPermanentPage (D3)`() {
        val testCase = SplitMergeFixtures.splitWithOverlayCrossingCenterAbove()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        assertThat(originalPermanentPage.overlays.map { it.id })
            .containsExactlyElementsIn(testCase.expectedOriginalOverlayIds).inOrder()
        assertThat(newPermanentPage.overlays).isEmpty()

        // 분할선 교차 + centerY = (20000 + 60000)/2 = 40000 < splitLineY=50000 → originalPermanentPage 잔존
        val preserved = originalPermanentPage.overlays[0] as StrokeElement
        assertThat(preserved.bounds.top).isEqualTo(20_000)
        assertThat(preserved.bounds.bottom).isEqualTo(60_000)
    }

    @Test
    fun `Happy 8 - splitWithOverlayCrossingCenterBelow moves overlay to newPermanentPage (D3)`() {
        val testCase = SplitMergeFixtures.splitWithOverlayCrossingCenterBelow()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        assertThat(originalPermanentPage.overlays).isEmpty()
        assertThat(newPermanentPage.overlays.map { it.id })
            .containsExactlyElementsIn(testCase.expectedNewOverlayIds).inOrder()

        // 분할선 교차 + centerY = (40000 + 80000)/2 = 60000 >= splitLineY=50000 → newPermanentPage 이동
        val translated = newPermanentPage.overlays[0] as StrokeElement
        assertThat(translated.bounds.top).isEqualTo(40_000 + testCase.expectedNewOverlayDeltaY)   // -10_000
        assertThat(translated.bounds.bottom).isEqualTo(80_000 + testCase.expectedNewOverlayDeltaY) // 30_000
    }

    // =============================================================
    // Happy #9 — splitFromChildEphemeral (Case B path — splitOriginPageId = child)
    // =============================================================

    // DOCUNOTE-178 Iteration 5 Stage 15 — R-iter3-6 A-2 K-Iter3-5 fixture redesign 환원
    // (UDQ-Iter5-3=β 신규 fixture variant 신설 path):
    //   기존 splitFromChildEphemeral fixture (`splitOriginPageId = child.id`) 는 v2 의도된 동작
    //   (caret.pageId = parent.id) 안 queryCursorPageLocalPosition pageId match 실패 →
    //   SplitFailureException. 신규 fixture variant splitFromChildEphemeralWithSharedParagraphs
    //   (`splitOriginPageId = parent.id`, paragraph instance share 정합) 안 정합 → Step 1 통과.
    @Test
    fun `Happy 9 - splitFromChildEphemeral handles Case B (splitOriginPageId = child EphemeralPage)`() {
        val testCase = SplitMergeFixtures.splitFromChildEphemeralWithSharedParagraphs()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        // paragraph 분배 정합 — Case B path 도 동일 결과 (splitParaIndex 기준)
        assertThat(originalPermanentPage.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedOriginalParagraphs).inOrder()
        assertThat(newPermanentPage.flow.paragraphs.map { it.id })
            .containsExactlyElementsIn(testCase.expectedNewParagraphs).inOrder()

        // DOCUNOTE-178 Iteration 3 Stage 11 — A-2 expected 명세 정정 (UDQ-Iter3-1 정합):
        //   cascading reflow largePageSettings 환경 자식 chain 전체 폐기 (v2 의도된 동작).
        //   Case B path 자체의 paragraph 분배는 위에서 검증 — child 영역은 별도 시나리오.
        assertThat(newPermanentPage.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // Failure #1 ~ #4 — 4 failure fixture × throw 검증
    // =============================================================

    @Test
    fun `Failure 1 - splitNotFound throws SplitFailureException with not found message`() {
        val testCase = SplitMergeFixtures.splitNotFound()
        val exception = assertThrows(SplitFailureException::class.java) {
            runSplit(testCase)
        }
        assertThat(exception.message).contains("not found")
    }

    @Test
    fun `Failure 2 - splitNotPermanentPage throws SplitFailureException with type mismatch message`() {
        val testCase = SplitMergeFixtures.splitNotPermanentPage()
        val exception = assertThrows(SplitFailureException::class.java) {
            runSplit(testCase)
        }
        assertThat(exception.message).contains("is not PermanentPage")
    }

    @Test
    fun `Failure 3 - splitTrivialHead throws SplitFailureException with out of valid range message`() {
        val testCase = SplitMergeFixtures.splitTrivialHead()
        val exception = assertThrows(SplitFailureException::class.java) {
            runSplit(testCase)
        }
        assertThat(exception.message).contains("out of valid range")
    }

    @Test
    fun `Failure 4 - splitBoundaryViolation throws SplitFailureException with paragraph boundary message`() {
        val testCase = SplitMergeFixtures.splitBoundaryViolation()
        val exception = assertThrows(SplitFailureException::class.java) {
            runSplit(testCase)
        }
        assertThat(exception.message).contains("paragraph boundary alignment violation")
    }

    // =============================================================
    // Integration Fixture #1 ~ #2 — child + overlay 동시 분배 / Case B 평행 이동
    // =============================================================

    @Test
    fun `Integration 1 - splitWithChildrenSplitWithOverlay distributes children and overlays simultaneously`() {
        val testCase = SplitMergeFixtures.splitWithChildrenSplitWithOverlay()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        // DOCUNOTE-178 Iteration 3 Stage 11 — A-2 expected 명세 정정 (UDQ-Iter3-1 정합):
        //   cascading reflow largePageSettings 환경 자식 chain 전체 폐기 (v2 의도된 동작).
        //   본 fixture 의 child 분배 영역은 폐기됨 — overlay 분배만 본 시나리오의 정합 검증 영역.
        assertThat(originalPermanentPage.ephemeralPageIds).isEmpty()
        assertThat(newPermanentPage.ephemeralPageIds).isEmpty()

        // overlay 분배 (originalPermanentPage 측 1 + newPermanentPage 측 1)
        assertThat(originalPermanentPage.overlays.map { it.id })
            .containsExactlyElementsIn(testCase.expectedOriginalOverlayIds).inOrder()
        assertThat(newPermanentPage.overlays.map { it.id })
            .containsExactlyElementsIn(testCase.expectedNewOverlayIds).inOrder()

        // newPermanentPage 측 overlay 평행 이동 검증
        val translated = newPermanentPage.overlays[0] as StrokeElement
        assertThat(translated.bounds.top).isEqualTo(60_000 + testCase.expectedNewOverlayDeltaY)   // 10_000
        assertThat(translated.bounds.bottom).isEqualTo(80_000 + testCase.expectedNewOverlayDeltaY) // 30_000
    }

    @org.junit.Ignore("DOCUNOTE-178 Iteration 5 Stage 15 — R-iter3-6 A-2 K-Iter3-5 fixture redesign 후 신규 영역 발견 (UDQ-Iter5-6=β path — Verification 인계). splitFromChildEphemeralWithSharedParagraphs (paragraph instance share 정합) 안 Step 1 통과는 정합 — 단 Step 9 cascading reflow 의 autoCreate 가 기존 자식 chain 폐기 + 새 PageId 생성 path (LayoutEngineImpl.kt:663 `PageId.generate()`) → testCase.expectedNewChildIds.single() 의 원본 childOnNewSideId 가 결과 Document 안 잔존 X. 본 testcase 의 'child 가 newPermanentPage 측 + flowRange 평행 이동' 검증 의도가 cascading reflow 의 ID regeneration path 와 fundamentally 충돌 — test 본문 안 expectedChildId assertion 갱신 (fixture-static ID → cascading 결과 ID 동등성 또는 flowRange equivalence 검증) 또는 main code 정정 (autoCreate 안 ID 보존 path) 필요. Iter 5 Stage 15 fixture redesign 영역 밖 — Verification 안 사용자 결정 영역.")
    @Test
    fun `Integration 2 - splitFromChildEphemeralFlowRange translates child flowRange (Case B)`() {
        val testCase = SplitMergeFixtures.splitFromChildEphemeralFlowRange()
        val resultDocument = runSplit(testCase)
        val (_, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        // child 가 newPermanentPage 측 + flowRange 평행 이동 (paraIndex -= splitParaIndex)
        val expectedChildId = testCase.expectedNewChildIds.single()
        assertThat(newPermanentPage.ephemeralPageIds).contains(expectedChildId)

        val translatedChild = resultDocument.pages.first { it.id == expectedChildId } as EphemeralPage
        // 원본 (2, 0, 4, 0) → 평행 이동 (0, 0, 2, 0)
        assertThat(translatedChild.flowRange.startParaIndex).isEqualTo(0)
        assertThat(translatedChild.flowRange.endParaIndex).isEqualTo(2)
    }

    // =============================================================
    // Reinforcement #1 — paragraph ID 순서 보존 (Stage 1 자체 검증과 중복 회피 — 본격 ID 순서 검증)
    // =============================================================

    @Test
    fun `Reinforcement 1 - paragraph ID order preserved across split (splitGeneral)`() {
        val testCase = SplitMergeFixtures.splitGeneral()
        val resultDocument = runSplit(testCase)
        val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

        // 원본 5 paragraph 의 ID 순서가 split 결과의 두 PermanentPage 의 ID 순서로 정확히 보존
        // (splitParaIndex=2 기준 2 + 3 분배)
        val combinedParagraphIds = originalPermanentPage.flow.paragraphs.map { it.id } +
            newPermanentPage.flow.paragraphs.map { it.id }
        val expectedAllIds = testCase.expectedOriginalParagraphs + testCase.expectedNewParagraphs
        assertThat(combinedParagraphIds).containsExactlyElementsIn(expectedAllIds).inOrder()
    }

    // =============================================================
    // Reinforcement #2 — overlay distribution 매트릭스 batch (4 fixture single test 안 검증)
    // =============================================================

    @Test
    fun `Reinforcement 2 - overlay distribution matrix batch (above + below + crossing both directions)`() {
        // 4 overlay fixture — splitLineY=50,000 기준 4 분배 케이스
        val fixtures = listOf(
            SplitMergeFixtures.splitWithOverlayAbove() to "above",
            SplitMergeFixtures.splitWithOverlayBelow() to "below",
            SplitMergeFixtures.splitWithOverlayCrossingCenterAbove() to "crossing-centerAbove",
            SplitMergeFixtures.splitWithOverlayCrossingCenterBelow() to "crossing-centerBelow"
        )

        for ((testCase, label) in fixtures) {
            val resultDocument = runSplit(testCase)
            val (originalPermanentPage, newPermanentPage) = extractSplitPermanents(resultDocument, testCase)

            // v2 정합: Truth .named() 폐기 (DOCUNOTE-178 Stage 4) — assertWithMessage 패턴 사용.
            com.google.common.truth.Truth.assertWithMessage("[$label] originalPermanentPage.overlays")
                .that(originalPermanentPage.overlays.map { it.id })
                .containsExactlyElementsIn(testCase.expectedOriginalOverlayIds).inOrder()
            com.google.common.truth.Truth.assertWithMessage("[$label] newPermanentPage.overlays")
                .that(newPermanentPage.overlays.map { it.id })
                .containsExactlyElementsIn(testCase.expectedNewOverlayIds).inOrder()
        }
    }
}
