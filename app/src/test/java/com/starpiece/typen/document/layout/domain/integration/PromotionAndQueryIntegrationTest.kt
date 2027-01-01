package com.starpiece.typen.document.layout.domain.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.PromotionFixtures
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 *   — Promotion + Query (Hit Test / cursor / selection) 통합 테스트.
 *
 * # 시나리오 (Case F1 ~ F4)
 *
 * 격상 (Promotion) 후 cursor / Hit Test / selection 의 정합성 검증 — 격상 결과 Document 가
 * 후속 query 메서드들에 대해 일관된 결과를 반환하는지 확인.
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | F1 | 격상 → cursor query → caret 위치 정확 | resolveCaretPosition 이 promotedPermanent 의 PageId 반환 (I-FP3) + 정확한 좌표 |
 * | F2 | 격상 → Hit Test → 같은 paragraphId 매핑 | hitTestText 가 격상 후 PermanentPage 의 paragraphId 반환 — Run/Paragraph 동일성 보존 |
 * | F3 | 격상 → resolveSelectionBounds → multi-page selection 정합 | 격상 전후 selection bounds 가 paragraph split 결과를 반영 |
 * | F4 | 격상 + paragraph split → cursor 위치 검증 (LayoutEngine 측 결과 한정 —  의 Editor 영역 제외) | resolveCaretPosition 이 split 으로 새 ParagraphId 가 발급된 paragraph 에 대해 정확한 caret 산출 |
 *
 * # 본 영역 외
 *
 * - Editor 영역 cursor 재매핑 (paragraph split 후 cursor 가 어느 새 ParagraphId 를 가리킬지)
 * - cascading reflow 의 자식 EphemeralPage 자동 생성 시각 검증 —  (Verification)
 *
 * # Mock 재사용
 *
 * - [PromotionFixtures] — 격상 시나리오 표준 fixture ( 결정 — 별도 파일)
 * - [MockSingleLineBreaker] / [MockTextMeasurement] —    산출
 *   (Mock 신규 정의 금지)
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [com.starpiece.typen.document.TextMeasurement] /
 * Mock [com.starpiece.typen.document.ILineBreaker] 만 사용.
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
     * 정합 검증에 집중 (line / segment 정밀도는  /  단위 테스트 영역).
     */
    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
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
        ).document

        // 격상 후 Document 안 promotedPermanent 가 동일 PageId 보유 (I-FP3)
        val promotedPage = promotedDocument.pages.first { it.id == originalEphemeralPageId }
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)

        // resolveCaretPosition: extractedParagraph[0] (== "Para2" 인스턴스 그대로) 의 char 0
        // 격상 결과 promotedPermanent 안에서 paragraph 0 으로 인식되어야 함.
        val caretPosition = engine.resolveCaretPosition(
            document = promotedDocument,
            paragraphId = firstExtractedParagraphId,
            charOffset = 0,
            affinity = CursorAffinity.Downstream
        )
        assertThat(caretPosition).isNotNull()
        // I-FP3: caret 의 pageId 가 promotedPermanent 의 PageId (== 원래 ephemeralPage.id) 와 일치
        assertThat(caretPosition!!.pageId).isEqualTo(originalEphemeralPageId)
        // promotedPermanent 안 paragraph 0 → contentArea-local Y = 0
        assertThat(caretPosition.rect.top).isEqualTo(Emu(0))
        // contentArea.left = 0 (margins 0) + xOffset 0 (charOffset = 0) = 0
        assertThat(caretPosition.rect.left).isEqualTo(Emu(0))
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
        ).document

        // hit position : promotedPermanent 안 paragraph 0 ("Para2") 의 line 0 가운데.
        // line height = 50,000 EMU → line 0 가운데 = Y 25,000 EMU.
        val hitPoint = PointEMU(x = Emu(1_000), y = Emu(25_000))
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
        ).document

        // selection: promotedPermanent 의 paragraph 0 ~ paragraph 1 전체 선택 ("Para2" ~ "Para3")
        // 동일 PermanentPage 안 selection 이므로 SelectionFragment 단일 ( 정합 — 같은 pageId).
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
        ).document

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
            charOffset = 0,
            affinity = CursorAffinity.Downstream
        )
        assertThat(caretPosition).isNotNull()
        // I-FP3: caret pageId == promotedPermanent.id (== 원래 ephemeralPage.id)
        assertThat(caretPosition!!.pageId).isEqualTo(originalEphemeralPageId)
        // promotedPermanent 안 paragraph index 1 → Y = 첫 paragraph height 50,000 EMU
        assertThat(caretPosition.rect.top).isEqualTo(Emu(50_000))
        // line 시작 (charOffset = 0) → x = 0
        assertThat(caretPosition.rect.left).isEqualTo(Emu(0))

        // 추가 검증: split 으로 새 ParagraphId 가 발급된 start side paragraph (격상 결과 promotedPermanent
        // 의 paragraph 0 — 새 "llo") 도 LayoutEngine 측에서 정상 처리됨.
        // 본 검증은 LayoutEngine 결과 한정 — Editor 영역 cursor 재매핑 (cursor 가 어느 새 ParagraphId 를
        // 가리킬지 결정) 은  영역.
        val newStartSideParagraphId = promotedPermanent.flow.paragraphs[0].id
        val newStartSideCaret = engine.resolveCaretPosition(
            document = promotedDocument,
            paragraphId = newStartSideParagraphId,
            charOffset = 0,
            affinity = CursorAffinity.Downstream
        )
        assertThat(newStartSideCaret).isNotNull()
        assertThat(newStartSideCaret!!.pageId).isEqualTo(originalEphemeralPageId)
        // 새 paragraph 가 promotedPermanent 안 paragraph index 0 → Y = 0
        assertThat(newStartSideCaret.rect.top).isEqualTo(Emu(0))
    }

    // =============================================================
    // 추가 통합 시나리오 — followingChildren chain 평행 이동 후 cursor query
    // =============================================================

    /**
     * 추출 범위가 `[E.start, flow 끝)` 으로 넓혀지므로 followingChild 1·2 도 promoted 로 동반
     * 이관된다. `PromotionFixtures.largePageSettings()` 를 쓰므로 promoted 의 넓힌 flow(P1~P5,
     * 5 paragraph)가 자체 fit 영역을 넘지 않아 followingChild 1·2 는 콘텐츠가 이미
     * promoted.flow 에 흡수된 채 문서에서 완전히 소멸한다 (자연 병합 분기, §0-1).
     * D2 슬롯 보존 가드로 승격 겸용 — pages 리터럴 배열 + promoted 인덱스 보존을 봉인한다.
     */
    @Test
    fun `Promotion of followingChildrenChain preserves the promoted slot and absorbs following children`() {
        val engine = newEngine()
        val scenario = PromotionFixtures.followingChildrenChain()
        val originalEphemeralPageId = scenario.ephemeralPage.id
        val parentPermanentId = scenario.parentPermanent.id
        val precedingChildId = scenario.parentPermanent.ephemeralPageIds[0]
        val followingChildIds = scenario.parentPermanent.ephemeralPageIds.drop(2)
        val slotBefore = scenario.document.pages.indexOfFirst { it.id == originalEphemeralPageId }

        val promotedDocument = engine.promote(
            document = scenario.document,
            ephemeralPageId = originalEphemeralPageId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        ).document

        // 슬롯 보존 리터럴 배열 — promoted 가 격상 전 원 위치를 유지한다. followingChild 1·2 는
        // 자연 병합으로 소멸하므로 pages 는 [parent, precedingChild, promoted] 3 개다.
        assertThat(promotedDocument.pages.map { it.id }).containsExactly(
            parentPermanentId, precedingChildId, originalEphemeralPageId
        ).inOrder()
        assertThat(promotedDocument.pages.indexOfFirst { it.id == originalEphemeralPageId })
            .isEqualTo(slotBefore)

        // 소유자 축 — promoted 는 후행 형제를 자연 병합해 자식 chain 이 비고, 형제는 문서에서
        // 완전히 소멸한다.
        val promotedPermanent = promotedDocument.pages.first { it.id == originalEphemeralPageId } as PermanentPage
        assertThat(promotedPermanent.ephemeralPageIds).isEmpty()
        followingChildIds.forEach { childId ->
            assertThat(promotedDocument.pages.none { it.id == childId }).isTrue()
        }

        // 콘텐츠 축 — 형제 소멸이 곧 콘텐츠 유실이 아님을 봉인한다. 소멸한 형제가 덮던 본문
        // (P3~P5) 은 promoted.flow 가 직접 보유해야 한다 (DocumentValidator 는 cover 불변식만
        // 검사하므로 문단 유실을 잡지 못한다 — 이 리터럴 단언이 유일한 오라클이다).
        assertThat(promotedPermanent.flow.paragraphs.map { it.runs.first().text })
            .containsExactly("P1", "P2", "P3", "P4", "P5")
            .inOrder()

        // 부모는 머리 문단(P0)과 precedingChild 만 잔존한다.
        val updatedParent = promotedDocument.pages.first { it.id == parentPermanentId } as PermanentPage
        assertThat(updatedParent.ephemeralPageIds).containsExactly(precedingChildId)
        assertThat(updatedParent.flow.paragraphs.map { it.runs.first().text })
            .containsExactly("P0")

        DocumentValidator.create().validate(promotedDocument)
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
        ).document

        // 격상 결과 promotedPermanent 안 paragraph 0 ("llo") 의 line 0 hit
        val promotedPermanent = promotedDocument.pages.first { it.id == originalEphemeralPageId } as PermanentPage
        val newPromotedParagraphId = promotedPermanent.flow.paragraphs[0].id

        // hit position : line 0 가운데 (Y = 25,000 EMU)
        val hitPoint = PointEMU(x = Emu(500), y = Emu(25_000))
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
