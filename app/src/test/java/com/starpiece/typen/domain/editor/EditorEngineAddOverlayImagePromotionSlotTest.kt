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
 * `EphemeralPage` 에 [EditorCommand.AddOverlay] 로 [com.starpiece.typen.document.model.ImageElement]
 * 를 dispatch 했을 때, 격상(promote) 이 element 를 실은 페이지의 원 시각 슬롯(`Document.pages`
 * 인덱스)을 보존하는지 검증하는 도메인 dispatch 사슬 가드 — 이미지 축.
 *
 * # 오라클 규율
 *
 * 입력은 [MockTextMeasurement] + [MockSingleLineBreaker] 로 구동한 실 [LayoutEngineImpl]
 * 산출물만 사용한다 — 손조립 stub 금지 (`PromoteValidatorCrossCheckTest` KDoc "오라클 규율"
 * 규율 승계). 하네스 문법은 `EditorEngineAddOverlayPromotionChainTest` 를 승계하되, 검증
 * 대상을 StrokeElement 축(부모 잔존 자식 개수)에서 이미지 축(슬롯 보존 리터럴 배열)으로
 * 옮긴다 — 두 축은 서로 다른 element 타입에 대한 서로 다른 관측이라 중복이 아니다.
 *
 * # 검증 대상
 *
 * `[LayoutEngineV2Fixtures.overflowDocument]` 를 [LayoutEngineImpl.layoutDocument] 로
 * 분산시킨 뒤 첫 자식 [EphemeralPage] 를 대상으로 [ImageElement] 를 실은
 * [EditorCommand.AddOverlay] 를 dispatch 한다. 격상 후 `Document.pages` 의 id 순서가 격상 전
 * 순서와 동형(promoted 가 원래 첫 자식의 슬롯을 유지 + 후행 형제가 그 직후에 옴)임을 리터럴
 * 배열로 단언한다.
 */
class EditorEngineAddOverlayImagePromotionSlotTest {

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    @Test
    fun `AddOverlay dispatch with ImageElement on an Auto-Creation child preserves the promoted page slot`() {
        val layoutEngine = newLayoutEngine()
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = layoutEngine.layoutDocument(doc)
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())

        val parentBefore = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentBefore.ephemeralPageIds).hasSize(2)
        val firstChildId = parentBefore.ephemeralPageIds[0]
        val secondChildId = parentBefore.ephemeralPageIds[1]

        val firstChild = overflowed.pages.first { it.id == firstChildId } as EphemeralPage
        val cursor = Cursor(
            paragraphId = parentBefore.flow.paragraphs[firstChild.flowRange.startParaIndex].id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val result = editorEngine.execute(
            document = overflowed,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(firstChildId),
                element = newOverlay
            )
        )

        // 단언 1 — outcome 이 격상 성공(PromotedAndAdded, 승계 PageId = firstChildId)임을 확인.
        val outcome = result.outcome
        assertThat(outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertThat(overlayResult).isInstanceOf(OverlayAddResult.PromotedAndAdded::class.java)
        assertThat((overlayResult as OverlayAddResult.PromotedAndAdded).promotedPageId)
            .isEqualTo(firstChildId)

        // 단언 2 — 격상 페이지가 PermanentPage 이고 ImageElement 가 overlays 에 적재됨.
        val promotedPage = result.document.pages.first { it.id == firstChildId }
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)
        assertThat((promotedPage as PermanentPage).overlays.map { it.id }).contains(newOverlay.id)

        // 단언 3 — 슬롯 보존 리터럴 배열 (REQ-5 이미지 축) — promoted 가 원래 첫 자식의 슬롯을
        // 유지하고, 후행 형제(둘째 자식)가 promoted 의 자식으로 그 직후 배치된다.
        assertThat(result.document.pages.map { it.id }).containsExactly(
            pageId, firstChildId, secondChildId
        ).inOrder()

        // 단언 4 — 결과 Document 는 DocumentValidator 를 통과한다.
        DocumentValidator.create().validate(result.document)
    }
}
