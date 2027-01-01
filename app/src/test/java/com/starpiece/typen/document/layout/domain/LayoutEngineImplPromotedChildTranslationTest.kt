package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.PromotionFixtures
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `PagePromotion.translateFollowingChildrenToPromoted` (promote Step 2, internal) 의 번역
 * 산식 자체를 직접 호출해 리터럴 단위로 봉인하는 가드.
 *
 * # 오라클 공백과 본 가드의 역할
 *
 * 번역 산식의 char 원점 보정 항(§2.1-3 둘째 줄)은 promote 의 최종 문서 오라클로는 관측되지
 * 않는다 — Step 7 재유도가 promoted 자식 chain 을 전량 교체하기 때문이다. 본 가드는 helper
 * 를 직접 호출해 그 보정 항을 리터럴로 봉인한다 (internal 승격 사유).
 *
 * # leg 구성
 *
 * - leg ⓐ 경계 정렬 — 보정 항 미발동(평행 이동만)
 * - leg ⓑ Case B start-side — 후행 자식이 격상 대상과 **다른** 문단에서 시작(보정 항 미발동)
 * - leg ⓒ E 가 단일 문단 안 + 후행 자식이 **같은** 문단에서 시작(보정 항 발동)
 * - leg ⓓ id · pageSettings · overlays 승계 (I-EP1 / I-EP2)
 */
class LayoutEngineImplPromotedChildTranslationTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = com.starpiece.typen.document.LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    // =============================================================
    // leg ⓐ — 경계 정렬 (보정 항 미발동, 평행 이동만)
    // =============================================================

    @Test
    fun `leg A — boundary-aligned following child translates by pure parallel shift`() {
        val engine = newEngine()
        val followingChild = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PromotionFixtures.largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 3, startCharInPara = 0, endParaIndex = 5, endCharInPara = 0)
        )
        val ephemeralFlowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 3, endCharInPara = 0)

        val translated = engine.promotion.translateFollowingChildrenToPromoted(
            followingChildren = listOf(followingChild),
            ephemeralFlowRange = ephemeralFlowRange
        )

        assertThat(translated).hasSize(1)
        assertThat(translated[0].flowRange).isEqualTo(FlowRange(2, 0, 4, 0))
    }

    // =============================================================
    // leg ⓑ — Case B start-side split, 후행 자식이 다른 문단에서 시작 (보정 항 미발동)
    // =============================================================

    @Test
    fun `leg B — Case B start-side split with a following child starting in a different paragraph translates without the char origin correction`() {
        val engine = newEngine()
        val followingChild = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PromotionFixtures.largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 3, startCharInPara = 0, endParaIndex = 5, endCharInPara = 0)
        )
        // 격상 대상이 문단 1 의 char 2 부터 문단 3 경계까지(start-side split) — 후행 자식은
        // 문단 3 에서 시작(격상 대상의 시작 문단(1)과 다르다) → 보정 항 미발동.
        val ephemeralFlowRange = FlowRange(startParaIndex = 1, startCharInPara = 2, endParaIndex = 3, endCharInPara = 0)

        val translated = engine.promotion.translateFollowingChildrenToPromoted(
            followingChildren = listOf(followingChild),
            ephemeralFlowRange = ephemeralFlowRange
        )

        assertThat(translated).hasSize(1)
        assertThat(translated[0].flowRange).isEqualTo(FlowRange(2, 0, 4, 0))
    }

    // =============================================================
    // leg ⓒ — E 가 단일 문단 안 + 후행 자식이 같은 문단에서 시작 (보정 항 발동)
    // =============================================================

    /**
     * parent 문단 "Hello World" 하나 — E = (0,2,0,5) ("llo" 추출), 후행 자식 = (0,5,1,0)
     * (" World" 부분, 격상 대상과 **같은** 문단(0)에서 시작). 보정 항 없이 단순 평행 이동만
     * 하면 새 start 는 (0,5) 가 되어 promoted.flow 의 문단 0("llo", 길이 3) 범위를 초과한다 —
     * 보정 항(`charInPara - ephemeralFlowRange.startCharInPara`)이 있어야 (0,3) 이 되어
     * promoted 문단 0 의 유효 char 범위 안에 들어온다.
     */
    @Test
    fun `leg C — a following child starting in the same paragraph as E applies the char origin correction`() {
        val engine = newEngine()
        val followingChild = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PromotionFixtures.largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 5, endParaIndex = 1, endCharInPara = 0)
        )
        val ephemeralFlowRange = FlowRange(startParaIndex = 0, startCharInPara = 2, endParaIndex = 0, endCharInPara = 5)

        val translated = engine.promotion.translateFollowingChildrenToPromoted(
            followingChildren = listOf(followingChild),
            ephemeralFlowRange = ephemeralFlowRange
        )

        assertThat(translated).hasSize(1)
        assertThat(translated[0].flowRange).isEqualTo(FlowRange(0, 3, 1, 0))
    }

    // =============================================================
    // leg ⓓ — id / pageSettings / overlays 승계 (I-EP1 / I-EP2)
    // =============================================================

    /**
     * `EphemeralPage` 는 I-EP1(`overlays.isEmpty()`)을 `init` 에서 강제하므로 followingChild
     * 는 항상 빈 overlays 를 가진다 — 본 leg 는 id·pageSettings 승계를 리터럴로, overlays 는
     * I-EP1 보존(빈 채로 유지)을 단언한다.
     */
    @Test
    fun `leg D — translated children preserve id, pageSettings, and overlays`() {
        val engine = newEngine()
        val originalId = PageId.generate()
        val originalPageSettings = PromotionFixtures.largePageSettings()
        val followingChild = EphemeralPage(
            id = originalId,
            pageSettings = originalPageSettings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 3, startCharInPara = 0, endParaIndex = 5, endCharInPara = 0)
        )
        val ephemeralFlowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 3, endCharInPara = 0)

        val translated = engine.promotion.translateFollowingChildrenToPromoted(
            followingChildren = listOf(followingChild),
            ephemeralFlowRange = ephemeralFlowRange
        )

        assertThat(translated).hasSize(1)
        assertThat(translated[0].id).isEqualTo(originalId)
        assertThat(translated[0].pageSettings).isEqualTo(originalPageSettings)
        assertThat(translated[0].overlays).isEmpty()
    }
}
