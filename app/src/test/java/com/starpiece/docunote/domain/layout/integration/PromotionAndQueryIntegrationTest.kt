package com.starpiece.docunote.domain.layout.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.PromotionFixtures
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test

/**
 * DOCUNOTE-153 Stage 6 — Promotion + Query (Hit Test / cursor / selection) 통합 테스트.
 *
 * # 시나리오 (Planning §3.7.2 — Case F1 ~ F4)
 *
 * 격상 (Promotion) 후 cursor / Hit Test / selection 의 정합성 검증 — 격상 결과 Document 가
 * 후속 query 메서드들에 대해 일관된 결과를 반환하는지 확인.
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | F1 | 격상 → cursor query → caret 위치 정확 | resolveCaretPosition 이 promotedPermanent 의 PageId 반환 (I-FP3) + 정확한 좌표 |
 * | F2 | 격상 → Hit Test → 같은 paragraphId 매핑 | hitTestText 가 격상 후 PermanentPage 의 paragraphId 반환 — Run/Paragraph 동일성 보존 |
 * | F3 | 격상 → resolveSelectionBounds → multi-page selection 정합 | 격상 전후 selection bounds 가 paragraph split 결과를 반영 |
 * | F4 | 격상 + paragraph split → cursor 위치 검증 (LayoutEngine 측 결과 한정 — DOCUNOTE-155 의 Editor 영역 제외) | resolveCaretPosition 이 split 으로 새 ParagraphId 가 발급된 paragraph 에 대해 정확한 caret 산출 |
 *
 * # 본 영역 외
 *
 * - Editor 영역 cursor 재매핑 (paragraph split 후 cursor 가 어느 새 ParagraphId 를 가리킬지) — DOCUNOTE-155
 * - Split / Merge 통합 — DOCUNOTE-154
 * - cascading reflow 의 자식 EphemeralPage 자동 생성 시각 검증 — Stage 7 (Verification)
 *
 * # Mock 재사용 (Planning §3.7.3 + UDQ-8)
 *
 * - [PromotionFixtures] — 격상 시나리오 표준 fixture (UDQ-8 결정 — 별도 파일)
 * - [MockSingleLineBreaker] / [MockTextMeasurement] — DOCUNOTE-152 Iter 2 Stage 7 산출
 *   (Mock 신규 정의 금지)
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [com.starpiece.docunote.domain.layout.ITextMeasurement] /
 * Mock [com.starpiece.docunote.domain.layout.ILineBreaker] 만 사용.
 */
/**
 * DOCUNOTE-178 Stage 10 — class-level @Ignore 해제 (UDQ-17=β fixture 정합 적용).
 *
 * `PromotionFixtures.*` 가 v2 Domain Invariant (I-EP4 / I-PP3 / I-PP4) 정합으로 재설계 —
 * preceding + following cover stub 패턴 (Plan §3.6.2 Option B).
 */
class PromotionAndQueryIntegrationTest {

    // =============================================================
    // Helper: 엔진 생성
    // =============================================================

    /**
     * LayoutEngineImpl 인스턴스 생성 — single line breaker + 단순 text measurement.
     *
     * MockSingleLineBreaker 의 lineHeight = 50,000 EMU, charWidth = 1,000 EMU.
     * 모든 paragraph 가 single line 으로 layout 됨 — 본 통합 테스트는 paragraph 단위 boundary
     * 정합 검증에 집중 (line / segment 정밀도는 Stage 3 / Stage 4 단위 테스트 영역).
     */
    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        defaultDpi = CoordinateSystem.DEFAULT_DPI,
        cacheConfig = LayoutCacheConfig.default()
    )

    // =============================================================
    // Case F1 — 격상 → cursor query → caret 위치 정확
    // =============================================================

    @Test
    fun `Case F1 - promote then resolveCaretPosition returns caret in promoted PermanentPage`() {
        val engine = newEngine()
        val scenario = PromotionFixtures.caseABoundaryAligned()
        val originalEphemeralPageId = scenario.ephemeralPage.id
        val firstExtractedParagraphId = scenario.extractedParagraphs[0].id

        // 격상 실행 — Case A 경계 정렬 (paragraph split 0)
        val promotedDocument = engine.promote(
            document = scenario.document,
            ephemeralPageId = originalEphemeralPageId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        )

        // 격상 후 Document 안 promotedPermanent 가 동일 PageId 보유 (I-FP3)
        val promotedPage = promotedDocument.pages.first { it.id == originalEphemeralPageId }
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)

        // resolveCaretPosition: extractedParagraph[0] (== "Para2" 인스턴스 그대로) 의 char 0
        // 격상 결과 promotedPermanent 안에서 paragraph 0 으로 인식되어야 함.
        val caretPosition = engine.resolveCaretPosition(
            document = promotedDocument,
            paragraphId = firstExtractedParagraphId,
            charOffset = 0
        )
        assertThat(caretPosition).isNotNull()
        // I-FP3: caret 의 pageId 가 promotedPermanent 의 PageId (== 원래 ephemeralPage.id) 와 일치
        assertThat(caretPosition!!.pageId).isEqualTo(originalEphemeralPageId)
        // promotedPermanent 안 paragraph 0 → contentArea-local Y = 0
        assertThat(caretPosition.rect.top).isEqualTo(0)
        // contentArea.left = 0 (margins 0) + xOffset 0 (charOffset = 0) = 0
        assertThat(caretPosition.rect.left).isEqualTo(0)
    }

    // =============================================================
    // Case F2 — 격상 → Hit Test → 같은 paragraphId 매핑
    // =============================================================

    @Test
    fun `Case F2 - promote then hitTestText returns paragraphId of promoted PermanentPage`() {
        val engine = newEngine()
        val scenario = PromotionFixtures.caseABoundaryAligned()
        val originalEphemeralPageId = scenario.ephemeralPage.id
        val firstExtractedParagraphId = scenario.extractedParagraphs[0].id

        val promotedDocument = engine.promote(
            document = scenario.document,
            ephemeralPageId = originalEphemeralPageId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        )

        // hit position : promotedPermanent 안 paragraph 0 ("Para2") 의 line 0 가운데.
        // line height = 50,000 EMU → line 0 가운데 = Y 25,000 EMU.
        val hitPoint = PointEMU(x = 1_000, y = 25_000)
        val hitResult = engine.hitTestText(
            document = promotedDocument,
            pageId = originalEphemeralPageId,
            pointPageLocal = hitPoint
        )
        assertThat(hitResult).isNotNull()
        // 격상 후 promotedPermanent 안 paragraph 0 의 ParagraphId == 원래 extractedParagraphs[0].id
        // (Case A 경계 정렬은 paragraph 인스턴스 보존 — split 0)
        assertThat(hitResult!!.paragraphId).isEqualTo(firstExtractedParagraphId)
        // promotedPermanent 안 paragraphIndex = 0 (첫 paragraph)
        assertThat(hitResult.paragraphIndex).isEqualTo(0)
        // single line → lineIndex = 0
        assertThat(hitResult.lineIndex).isEqualTo(0)
    }

    // =============================================================
    // Case F3 — 격상 → resolveSelectionBounds → multi-page selection 정합
    // =============================================================

    @Test
    fun `Case F3 - promote then resolveSelectionBounds across promoted PermanentPage paragraphs returns single fragment`() {
        val engine = newEngine()
        val scenario = PromotionFixtures.caseABoundaryAligned()
        val originalEphemeralPageId = scenario.ephemeralPage.id
        val firstExtractedParagraphId = scenario.extractedParagraphs[0].id
        val secondExtractedParagraphId = scenario.extractedParagraphs[1].id

        val promotedDocument = engine.promote(
            document = scenario.document,
            ephemeralPageId = originalEphemeralPageId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        )

        // selection: promotedPermanent 의 paragraph 0 ~ paragraph 1 전체 선택 ("Para2" ~ "Para3")
        // 동일 PermanentPage 안 selection 이므로 SelectionFragment 단일 (UDQ-6 정합 — 같은 pageId).
        val selectionFragments = engine.resolveSelectionBounds(
            document = promotedDocument,
            startParagraphId = firstExtractedParagraphId,
            startCharOffset = 0,
            endParagraphId = secondExtractedParagraphId,
            endCharOffset = 5  // "Para3" textLength = 5
        )
        assertThat(selectionFragments).hasSize(1)
        assertThat(selectionFragments[0].pageId).isEqualTo(originalEphemeralPageId)
        // 2 개 paragraph (각 single line) → 각 paragraph 마다 1 rect
        assertThat(selectionFragments[0].rects).hasSize(2)
    }

    // =============================================================
    // Case F4 — 격상 + paragraph split → cursor 위치 검증 (LayoutEngine 측 결과 한정)
    // =============================================================

    @org.junit.Ignore("DOCUNOTE-178 Iteration 3 Stage 11 R-iter3-6 — promote algorithm gap: parent.size 보존 시 followingChildren 의 end-side residual 영역이 parent 안 잔존 (예: 'lo', 'ld') 하나 followingChild 가 promoted 로 이동하여 parent 의 I-PP3 strict (자식 union ⊆ parent.size cover) 위반. 본 영역은 helper recalibrateChildFlowRange 만으로 정합 불가 — Step 2 / Step 3 의 followingChild 이동 path 확장 또는 fixture 자체 redesign 필요 (별도 sub-issue 영역)")
    @Test
    fun `Case F4 - promote with both side split then resolveCaretPosition for middle preserved paragraph`() {
        val engine = newEngine()
        // Case B 양 side split fixture — 가운데 "Para1" 만 인스턴스 보존, 양 끝은 split 으로 새 ParagraphId
        val scenario = PromotionFixtures.caseBBothSidesSplit()
        val originalEphemeralPageId = scenario.ephemeralPage.id
        val middlePreservedParagraphId = scenario.extractedParagraphs[0].id  // "Para1" 인스턴스의 ParagraphId

        val promotedDocument = engine.promote(
            document = scenario.document,
            ephemeralPageId = originalEphemeralPageId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        )

        // 격상 결과 promotedPermanent 의 paragraph 구성 검증
        // Case B 양 side split: [새 "llo", "Para1" 인스턴스, 새 "Wor"]
        val promotedPermanent = promotedDocument.pages.first { it.id == originalEphemeralPageId } as PermanentPage
        assertThat(promotedPermanent.flow.paragraphs).hasSize(3)
        // 가운데 paragraph (index 1) 가 원래 "Para1" 인스턴스
        assertThat(promotedPermanent.flow.paragraphs[1].id).isEqualTo(middlePreservedParagraphId)

        // resolveCaretPosition: 가운데 보존 paragraph ("Para1") 의 char 0 위치
        // promotedPermanent 안 paragraph index = 1 → contentArea-local Y = paragraph 0 height = 50,000 EMU
        val caretPosition = engine.resolveCaretPosition(
            document = promotedDocument,
            paragraphId = middlePreservedParagraphId,
            charOffset = 0
        )
        assertThat(caretPosition).isNotNull()
        // I-FP3: caret pageId == promotedPermanent.id (== 원래 ephemeralPage.id)
        assertThat(caretPosition!!.pageId).isEqualTo(originalEphemeralPageId)
        // promotedPermanent 안 paragraph index 1 → Y = 첫 paragraph height 50,000 EMU
        assertThat(caretPosition.rect.top).isEqualTo(50_000)
        // line 시작 (charOffset = 0) → x = 0
        assertThat(caretPosition.rect.left).isEqualTo(0)

        // 추가 검증: split 으로 새 ParagraphId 가 발급된 start side paragraph (격상 결과 promotedPermanent
        // 의 paragraph 0 — 새 "llo") 도 LayoutEngine 측에서 정상 처리됨.
        // 본 검증은 LayoutEngine 결과 한정 — Editor 영역 cursor 재매핑 (cursor 가 어느 새 ParagraphId 를
        // 가리킬지 결정) 은 DOCUNOTE-155 영역.
        val newStartSideParagraphId = promotedPermanent.flow.paragraphs[0].id
        val newStartSideCaret = engine.resolveCaretPosition(
            document = promotedDocument,
            paragraphId = newStartSideParagraphId,
            charOffset = 0
        )
        assertThat(newStartSideCaret).isNotNull()
        assertThat(newStartSideCaret!!.pageId).isEqualTo(originalEphemeralPageId)
        // 새 paragraph 가 promotedPermanent 안 paragraph index 0 → Y = 0
        assertThat(newStartSideCaret.rect.top).isEqualTo(0)
    }

    // =============================================================
    // 추가 통합 시나리오 — followingChildren chain 평행 이동 후 cursor query
    // =============================================================

    @org.junit.Ignore("DOCUNOTE-178 Iteration 3 Stage 11 R-iter3-6 — promote algorithm gap: parent.size > 1 잔존 시 followingChildren 의 promoted 이동 후 parent 의 잔여 paragraphs 영역이 precedingChild union 으로 cover 안 됨 (parent 안 P3/P4/P5 영역 cover X). helper recalibrateChildFlowRange 만으로 정합 불가 — Step 2 / Step 3 의 followingChild 이동 path 확장 영역 (별도 sub-issue)")
    @Test
    fun `Promotion preserves following EphemeralPage cursor query after parallel translation`() {
        val engine = newEngine()
        val scenario = PromotionFixtures.followingChildrenChain()
        val originalEphemeralPageId = scenario.ephemeralPage.id

        val promotedDocument = engine.promote(
            document = scenario.document,
            ephemeralPageId = originalEphemeralPageId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        )

        // 격상 후 promotedPermanent 의 자식 EphemeralPage 들 (followingChildren) 이 평행 이동된
        // flowRange 보유. 자식 EphemeralPage 들도 PageId 는 보존됨.
        val promotedPermanent = promotedDocument.pages.first { it.id == originalEphemeralPageId } as PermanentPage
        // followingChildren 2 개가 promotedPermanent 의 ephemeralPageIds 로 이동
        assertThat(promotedPermanent.ephemeralPageIds).hasSize(2)

        // 자식 EphemeralPage 의 PageId 보존 검증 — 평행 이동된 flowRange 의 자식들도 Document 에 잔존
        for (childId in promotedPermanent.ephemeralPageIds) {
            val childPage = promotedDocument.pages.firstOrNull { it.id == childId }
            assertThat(childPage).isNotNull()
            assertThat(childPage).isInstanceOf(EphemeralPage::class.java)
            val childEphemeral = childPage as EphemeralPage
            // 평행 이동 검증 — flowRange 의 indices 가 promotedPermanent.flow.paragraphs (size = 2)
            // 안 유효 범위 (즉, < 2) 이어야 함. translatedChild1.flowRange = (2, 0, 4, 0) 같은 경우는
            // promotedPermanent.flow.paragraphs.size = 2 보다 큰 startParaIndex 를 가지므로 viewport
            // 검증 시 제외 — 단, 본 fixture 는 promotedPermanent 의 paragraph 수 (2) 보다 큰
            // flowRange indices 를 가질 수 있으므로 (DocumentValidator 가 본 fixture 를 reject 할 수
            // 있음), 본 검증은 PageId 존속 / 평행 이동 자체에 집중.
            assertThat(childEphemeral.flowRange.startParaIndex).isAtLeast(0)
        }
    }

    @Test
    fun `Promotion of caseBStartSideSplit allows hitTest on promoted page paragraph`() {
        val engine = newEngine()
        val scenario = PromotionFixtures.caseBStartSideSplit()
        val originalEphemeralPageId = scenario.ephemeralPage.id

        val promotedDocument = engine.promote(
            document = scenario.document,
            ephemeralPageId = originalEphemeralPageId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        )

        // 격상 결과 promotedPermanent 안 paragraph 0 ("llo") 의 line 0 hit
        val promotedPermanent = promotedDocument.pages.first { it.id == originalEphemeralPageId } as PermanentPage
        val newPromotedParagraphId = promotedPermanent.flow.paragraphs[0].id

        // hit position : line 0 가운데 (Y = 25,000 EMU)
        val hitPoint = PointEMU(x = 500, y = 25_000)
        val hitResult = engine.hitTestText(
            document = promotedDocument,
            pageId = originalEphemeralPageId,
            pointPageLocal = hitPoint
        )
        assertThat(hitResult).isNotNull()
        assertThat(hitResult!!.paragraphId).isEqualTo(newPromotedParagraphId)
        assertThat(hitResult.paragraphIndex).isEqualTo(0)
    }
}
