package com.starpiece.docunote.domain.layout.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test

/**
 * Auto-Creation (실 [LayoutEngineImpl] 구동) 산출물에 promote / split / merge 를 적용한
 * 결과 × [DocumentValidator] 교차 검증 (AC3-c 파급 가드).
 *
 * [AutoCreationValidatorCrossCheckTest] (경로 a/b/c) 가 자식 EphemeralPage chain 생산 직후의
 * 상태를 검증한다면, 본 클래스는 그 산출물에 **후속 구조 변경 (promote/split/merge)** 을 적용한
 * 결과가 여전히 [DocumentValidator.validate] 를 통과함을 검증한다 — ADR-0023 D1 합집합 모델이
 * fit 경계 시작 자식을 재료로 하는 3 개 구조 변경 경로 전량에서 성립함을 실증한다.
 *
 * # 오라클 규율
 *
 * 입력은 [MockTextMeasurement] + [MockSingleLineBreaker] 로 구동한 실 [LayoutEngineImpl]
 * 산출물만 사용한다 — `AutoCreationValidatorCrossCheckTest` 와 동일 규율. 손조립 strict cover
 * 전제 stub 을 보유한 기존 promote / split / merge 시나리오 fixture 는 재사용하지 않는다.
 *
 * # merge 사후조건 오라벨 (I-LE2) 은 본 영역 외
 *
 * `validateMergeInvariants` 의 자체 검증 3건 가운데 combinedAnchor 부재 1건을 `invariantId ==
 * "I-LE2"` 로 단언하는 가드는 [LayoutEngineImplMergeTest] 가 보유한다 — 본 클래스는 정상 merge
 * 경로의 validator 통과만 다룬다.
 */
class PromoteSplitMergeValidatorCrossCheckTest {

    private fun newEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L)
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * 4 fit/page (height 200,000 EMU / lineHeight 50,000 EMU), 10 paragraph → 자식
     * EphemeralPage 2 개 (첫 자식 flowRange=[4,8), 둘째 자식 flowRange=[8,10)) —
     * `AutoCreationValidatorCrossCheckTest.overflowDocument` 와 동일 파라미터.
     */
    private fun overflowDocument(): Pair<Document, PageId> {
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = paragraphs)
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return doc to page.id
    }

    // ============================================================
    // promote — Auto-Creation 자식을 격상한 산출물의 validator 통과
    // ============================================================

    @Test
    fun `promote of an Auto-Creation child preserves DocumentValidator pass`() {
        val engine = newEngine()
        val (doc, pageId) = overflowDocument()
        val overflowed = engine.layoutDocument(doc)
        val parent = overflowed.pages.first { it.id == pageId } as PermanentPage
        // 실물 오버플로 산출 사전 확인 — 격상 대상 자식이 없으면 본 가드가 공허해진다.
        assertThat(parent.ephemeralPageIds).isNotEmpty()
        val firstChildId = parent.ephemeralPageIds.first()

        val result = engine.promote(
            document = overflowed,
            ephemeralPageId = firstChildId,
            newOverlay = EditorEngineFixtures.newStrokeOverlay()
        )

        // 격상 산출물이 I-FP3 (PageId 승계) 을 만족하는 새 PermanentPage 를 포함함을 사전 확인.
        assertThat(result.pages.any { it.id == firstChildId && it is PermanentPage }).isTrue()

        DocumentValidator.validate(result)
    }

    // ============================================================
    // split — 잔존 자식 flowRange 무변경 분기 (LayoutEngineImpl.distributeChildrenForSplit,
    // endParaIndex <= splitParaIndex 분기) 를 명시로 거치는 산출물의 validator 통과
    // ============================================================

    @Test
    fun `split at Auto-Creation child boundary exercises residual-child branch and preserves DocumentValidator pass`() {
        val engine = newEngine()
        val (doc, pageId) = overflowDocument()
        val overflowed = engine.layoutDocument(doc)
        val parent = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val firstChild = overflowed.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        // splitParaIndex=8 은 첫 자식의 flowRange.endParaIndex(=8) 와 정확히 일치 —
        // distributeChildrenForSplit 의 "endParaIndex <= splitParaIndex → originalPermanentPage
        // 잔존 (flowRange 무변경)" 분기를 첫 자식이, "startParaIndex >= splitParaIndex → newPermanentPage
        // 이동 (flowRange 평행 이동)" 분기를 둘째 자식이 동시에 거친다.
        val splitParaIndex = firstChild.flowRange.endParaIndex
        assertThat(splitParaIndex).isEqualTo(8)

        // splitOriginPageId 는 cursor 가 실제 표시되는 displayPage — paragraph 인덱스
        // (splitParaIndex-1)=7 (P8) 은 첫 자식의 viewport [4,8) 마지막 paragraph 이므로
        // firstChild 가 cursor 의 displayPage 다 (parent 자신은 [0,4) 만 직접 표시하므로
        // splitOriginPageId=pageId 로는 queryCursorPageLocalPosition 이 null 을 반환한다).
        val result = engine.split(
            document = overflowed,
            permanentPageId = pageId,
            splitParaIndex = splitParaIndex,
            splitOriginPageId = firstChild.id,
            cursorCharOffset = 0
        )

        // split 결과 PermanentPage 가 정확히 2 개 (originalPermanentPage + newPermanentPage).
        assertThat(result.pages.filterIsInstance<PermanentPage>()).hasSize(2)

        DocumentValidator.validate(result)
    }

    // ============================================================
    // merge — Auto-Creation 자식 chain 을 보유한 merged PermanentPage 를 결합한 산출물의
    // validator 통과
    // ============================================================

    /**
     * anchor 는 자식 0 개(2 paragraph, 4-fit 안에 온전히 들어감), merged 는 실 Auto-Creation
     * 자식 chain(2 개, 마지막 자식 end == mergedParagraphsSize) 을 보유한다.
     *
     * # 조합 선택 근거 — merge staged 검증은 cascading reflow **이전** 시점에 수행된다
     * (`LayoutEngineImpl.merge` Step 7~8 이 Step 9 cascading reflow 보다 먼저 실행 —
     * `validateMergeInvariants` 가 `stagedDocument` 를 cascading 적용 전에 검증한다). 따라서
     * 결합된 자식 chain 이 staged 시점에 **이미** parentParagraphsSize 까지 gap 없이 이어져야
     * 한다. anchor 자신이 overflow 자식을 보유하면 그 자식들이 anchor 자신의 paragraphs 안에서
     * 끝나므로(anchorSize) merged 의 paragraphs 시작 지점과 gap 이 생긴다(merged 의 직접 표시
     * 선두 구간이 결합 후에는 어떤 자식에도 속하지 않게 되므로 — 이는 D1 과 무관한 merge 자체의
     * staged-ordering 제약이라 본 이슈 범위 밖). merged 의 마지막 자식 end 가 정확히
     * mergedParagraphsSize 이므로 anchorSize 만큼 평행 이동해도 combinedAnchor 전체를 gap
     * 없이 cover 한다 — 이 조합만이 두 자식 chain 을 모두 보유한 형태로 gap 없이 성립한다.
     */
    @Test
    fun `merge of a simple anchor with an Auto-Creation-bearing merged PermanentPage preserves DocumentValidator pass`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val anchorParagraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        val anchorPage = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = anchorParagraphs)
        val anchorDoc = LayoutEngineV2Fixtures.document(pages = listOf(anchorPage))
        val anchorResult = engine.layoutDocument(anchorDoc)
        val anchor = anchorResult.pages.first { it.id == anchorPage.id } as PermanentPage
        assertThat(anchor.ephemeralPageIds).isEmpty()

        val (mergedDoc, mergedPageId) = overflowDocument()
        val mergedResult = engine.layoutDocument(mergedDoc)
        val merged = mergedResult.pages.first { it.id == mergedPageId } as PermanentPage
        // 실물 오버플로 산출 사전 확인 — merged 자식 chain 미형성이면 본 가드가 공허해진다.
        assertThat(merged.ephemeralPageIds).isNotEmpty()

        // 두 산출물을 한 Document 로 결합 — Document.pages 순서 [anchor, merged, childMerged..]
        // 가 LayoutEngineImpl.isAdjacent 의 "anchor 직후 EphemeralPage chain 을 skip 후 첫
        // PermanentPage 가 merged" 인접 조건을 그대로 만족한다 (anchor 자신은 자식 0).
        val combinedDocument = Document(
            id = DocumentId.generate(),
            pages = anchorResult.pages + mergedResult.pages,
            metadata = null
        )

        val result = engine.merge(
            document = combinedDocument,
            anchorPermanentPageId = anchor.id,
            mergedPermanentPageId = mergedPageId
        )

        // 결합 결과 PermanentPage 가 정확히 1 개 (combinedAnchor).
        assertThat(result.pages.filterIsInstance<PermanentPage>()).hasSize(1)

        DocumentValidator.validate(result)
    }
}
