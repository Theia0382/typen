package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `EphemeralPage` 에 [EditorCommand.AddOverlay] 를 dispatch 했을 때 [EditorEngineImpl] 의
 * 격상(promote) atomic transaction 사슬이 실제로 성공하는지 검증하는 도메인 dispatch 사슬
 * 가드 (D5-(i)).
 *
 * # 오라클 규율
 *
 * 입력은 [MockTextMeasurement] + [MockSingleLineBreaker] 로 구동한 실 [LayoutEngineImpl]
 * 산출물만 사용한다 — 손조립 stub 금지 (`PromoteValidatorCrossCheckTest` KDoc "오라클 규율"
 * 규율 승계).
 *
 * # 검증 대상
 *
 * `[LayoutEngineV2Fixtures.overflowDocument]` 를 [LayoutEngineImpl.layoutDocument] 로
 * 분산시킨 뒤 첫 자식 [com.starpiece.typen.document.model.EphemeralPage] 를 대상으로
 * [EditorCommand.AddOverlay] 를 dispatch 한다. 격상은 격상 대상 이후 형제(둘째 자식)를 promoted
 * 로 동반 이관한다 — 둘째 자식이 id 안정으로 promoted 의 자식이 됨을 명시 단언해, "2 페이지
 * 시나리오로의 무음 퇴화"(격상 성공처럼 보이지만 실은 자식이 1 개뿐인 fixture 로 우연히 통과하는
 * 상태)를 차단한다.
 */
class EditorEngineAddOverlayPromotionChainTest {

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    @Test
    fun `AddOverlay dispatch on an Auto-Creation child promotes it while a sibling child survives`() {
        val layoutEngine = newLayoutEngine()
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = layoutEngine.layoutDocument(doc)
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())

        val parentBefore = overflowed.pages.first { it.id == pageId } as PermanentPage
        // 단언 1 — 사전: 2 자식 chain 형성 (isNotEmpty() 약점 대체 — 기존 가드는 fixture
        // 우연에 의존했다, Investigation §3.8).
        assertThat(parentBefore.ephemeralPageIds).hasSize(2)
        val firstChildId = parentBefore.ephemeralPageIds[0]
        val secondChildId = parentBefore.ephemeralPageIds[1]

        // cursor 는 대상 자식 페이지에 정합시킨다 — pageId 는 첫 자식, paragraphId 는 그 자식이
        //   표시하는 flowRange 의 시작 paragraph. 현행 AddOverlay 경로는 cursor 를 무변동 통과시켜
        //   오라클에 영향이 없으나, 훗날 cursor relocate 가 도입되면 비현실 입력(부모 구간의
        //   paragraph 를 자식 pageId 와 조합)으로 조용히 통과할 여지가 남는다
        //   (EditorEngineImplPromotionTriggerTest 선례 승계).
        val firstChild = overflowed.pages.first { it.id == firstChildId } as EphemeralPage
        val cursor = Cursor(
            paragraphId = parentBefore.flow.paragraphs[firstChild.flowRange.startParaIndex].id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val newOverlay = EditorEngineFixtures.newStrokeOverlay()
        val result = editorEngine.execute(
            document = overflowed,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(firstChildId),
                element = newOverlay
            )
        )

        // 단언 2 — outcome 이 격상 성공(PromotedAndAdded, 승계 PageId = firstChildId)임을 확인.
        val outcome = result.outcome
        assertThat(outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertThat(overlayResult).isInstanceOf(OverlayAddResult.PromotedAndAdded::class.java)
        assertThat((overlayResult as OverlayAddResult.PromotedAndAdded).promotedPageId)
            .isEqualTo(firstChildId)

        // 단언 3 — 격상 페이지가 PermanentPage 이고 overlays 에 신규 element 가 실림.
        val promotedPage = result.document.pages.first { it.id == firstChildId }
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)
        assertThat((promotedPage as PermanentPage).overlays.map { it.id }).contains(newOverlay.id)

        // 단언 4 — 둘째 자식은 promoted 로 동반 이관되어 id 안정으로 생존한다 (2 페이지
        // 시나리오로의 무음 퇴화 차단 — 이관 자식 ≥ 1 + id 승계를 한 단언으로 봉인). 부모는
        // 자식을 모두 잃는다 — 격상 대상과 후행 형제 모두 promoted 로 이관되기 때문이다.
        val parentAfter = result.document.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentAfter.ephemeralPageIds).isEmpty()
        val promotedAfter = result.document.pages.first { it.id == firstChildId } as PermanentPage
        assertThat(promotedAfter.ephemeralPageIds).containsExactly(secondChildId)

        // 단언 4-1 — 격상 완료: promoted 가 원 시각 슬롯을 유지한다 (격상 전/후 pages 에서
        // 같은 id 의 indexOfFirst 를 상대 비교 — 슬롯 변위가 0).
        assertThat(result.document.pages.indexOfFirst { it.id == firstChildId })
            .isEqualTo(overflowed.pages.indexOfFirst { it.id == firstChildId })

        // 단언 5 — 결과 Document 는 DocumentValidator 를 통과한다.
        DocumentValidator.create().validate(result.document)
    }
}
