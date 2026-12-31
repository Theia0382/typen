package com.starpiece.typen.core.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.EphemeralPage
import com.starpiece.typen.core.document.model.FlowRange
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.validation.DocumentValidator
import com.starpiece.typen.core.layout.cache.LayoutCacheConfig
import com.starpiece.typen.core.layout.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.core.layout.testing.MockSingleLineBreaker
import com.starpiece.typen.core.layout.testing.MockTextMeasurement
import com.starpiece.typen.core.layout.testing.PromotionFixtures
import org.junit.Test
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 격상(promote) 산출 문서에서 element 를 실은 페이지가 원 시각 슬롯(`Document.pages` 인덱스)을
 * 보존하는지, 후행 자식이 슬롯 보존과 함께 promoted 로 정확히 귀속(id 안정 생존 또는 콘텐츠
 * 흡수)되는지 검증하는 도메인 가드.
 *
 * # 시나리오
 *
 * | leg | 구성 | 검증 |
 * |---|---|---|
 * | A | 오버플로 문서의 첫 자식(후행 형제 1 개 보유) 격상 | promoted 가 원 슬롯 유지 + 후행 형제가 id 안정으로 promoted 자식으로 동반 이관 |
 * | B | 오버플로 문서의 마지막 자식(후행 형제 없음) 격상 | 변위 0 대조군 |
 * | C | 단일 자식(선행·후행 형제 모두 없음) 격상 | 변위 0 대조군 |
 * | D | paragraph 중간에서 시작하는 격상(Case B start-side split) + 후행 자식(대용량 페이지 — 오버플로 없음) | promote 성공 + 검증기 통과 + 후행 자식 콘텐츠가 promoted 로 흡수 |
 *
 * # 오라클 규율
 *
 * 기대값은 리터럴 고정 — `pages.first { it.id == … }` 단독 조회로 순서 정보를 버리지 않고,
 * `pages.map { it.id }` 전체 배열 또는 격상 전후 인덱스 비교로 슬롯을 직접 검증한다. leg A는
 * [PromotionFixtures] 재사용 없이 [LayoutEngineV2Fixtures.overflowDocument] 실 엔진 산출물을
 * 사용한다(손조립 stub 금지 — `PromoteValidatorCrossCheckTest` 규율 승계).
 */
class LayoutEngineImplPromoteSlotPreservationTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    // ============================================================
    // leg A — 첫 자식(후행 형제 1 개) 격상 — 슬롯 보존 + 동반 이관
    // ============================================================

    @Test
    fun `leg A — promoting the first Auto-Creation child preserves its visual slot and carries the following sibling`() {
        val engine = newEngine()
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = engine.layoutDocument(doc)

        val parentBefore = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentBefore.ephemeralPageIds).hasSize(2)
        val firstChildId = parentBefore.ephemeralPageIds[0]
        val secondChildId = parentBefore.ephemeralPageIds[1]

        val result = engine.promote(
            document = overflowed,
            ephemeralPageId = firstChildId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        ).document

        // 원 시각 슬롯 리터럴 배열 — promoted 가 후행 형제보다 앞선 원래 위치를 유지한다.
        assertThat(result.pages.map { it.id }).containsExactly(
            pageId, firstChildId, secondChildId
        ).inOrder()
        assertThat(result.pages.indexOfFirst { it.id == firstChildId })
            .isEqualTo(overflowed.pages.indexOfFirst { it.id == firstChildId })

        // 부모는 자식을 모두 잃는다 — 선행 자식이 없고, 후행 자식은 promoted 로 이관된다.
        val parentAfter = result.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentAfter.ephemeralPageIds).isEmpty()

        // 후행 형제는 promoted 의 자식으로 id 안정 이관 + flowRange 는 promoted 기준 재유도.
        val promoted = result.pages.first { it.id == firstChildId } as PermanentPage
        assertThat(promoted.ephemeralPageIds).containsExactly(secondChildId)
        val translatedSecondChild = result.pages.first { it.id == secondChildId } as EphemeralPage
        assertThat(translatedSecondChild.flowRange).isEqualTo(FlowRange(4, 0, 6, 0))

        DocumentValidator.create().validate(result)
    }

    // ============================================================
    // leg B — 마지막 자식(후행 형제 없음) 격상 — 변위 0 대조군
    // ============================================================

    @Test
    fun `leg B — promoting the last Auto-Creation child causes zero slot displacement`() {
        val engine = newEngine()
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = engine.layoutDocument(doc)

        val parentBefore = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentBefore.ephemeralPageIds).hasSize(2)
        val firstChildId = parentBefore.ephemeralPageIds[0]
        val secondChildId = parentBefore.ephemeralPageIds[1]
        val slotBefore = overflowed.pages.indexOfFirst { it.id == secondChildId }

        val result = engine.promote(
            document = overflowed,
            ephemeralPageId = secondChildId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        ).document

        assertThat(result.pages.indexOfFirst { it.id == secondChildId }).isEqualTo(slotBefore)
        val parentAfter = result.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentAfter.ephemeralPageIds).containsExactly(firstChildId)
        val promoted = result.pages.first { it.id == secondChildId } as PermanentPage
        assertThat(promoted.ephemeralPageIds).isEmpty()

        DocumentValidator.create().validate(result)
    }

    // ============================================================
    // leg C — 단일 자식(선행·후행 형제 모두 없음) 격상 — 변위 0 대조군
    // ============================================================

    @Test
    fun `leg C — promoting an only Auto-Creation child causes zero slot displacement`() {
        val engine = newEngine()
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocumentSingleChild()
        val overflowed = engine.layoutDocument(doc)

        val parentBefore = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentBefore.ephemeralPageIds).hasSize(1)
        val onlyChildId = parentBefore.ephemeralPageIds[0]
        val slotBefore = overflowed.pages.indexOfFirst { it.id == onlyChildId }

        val result = engine.promote(
            document = overflowed,
            ephemeralPageId = onlyChildId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        ).document

        assertThat(result.pages.indexOfFirst { it.id == onlyChildId }).isEqualTo(slotBefore)
        val parentAfter = result.pages.first { it.id == pageId } as PermanentPage
        assertThat(parentAfter.ephemeralPageIds).isEmpty()
        val promoted = result.pages.first { it.id == onlyChildId } as PermanentPage
        assertThat(promoted.ephemeralPageIds).isEmpty()

        DocumentValidator.create().validate(result)
    }

    // ============================================================
    // leg D — Case B(start-side split) × 후행 자식 손조립 — 슬롯 보존 + 후행 콘텐츠 흡수
    // ============================================================

    /**
     * leg D 시나리오 컨테이너 — 부모 / 격상 대상 / 후행 자식의 [PageId] 를 노출한다.
     */
    private data class CaseBWithFollowingChildScenario(
        val document: Document,
        val parentId: PageId,
        val targetId: PageId,
        val followingChildId: PageId
    )

    /**
     * 부모 paragraphs = ["Para0", "Hello", "Para2", "Para3", "Para4"].
     *
     * - precedingChild = (0,0,1,2) — "Para0" + "Hello" 의 char 0~2("He") cover (I-PP4 인접 —
     *   target 의 start 직전까지 char-level gap 없이 이어져야 한다).
     * - target(격상 대상) = (1,2,3,0) — "Hello" 의 char 2 부터("llo") + "Para2" cover
     *   (start-side split, end 는 경계 정렬).
     * - followingChild = (3,0,5,0) — "Para3","Para4" cover.
     *
     * [PromotionFixtures.largePageSettings] 를 사용 — promoted 의 넓힌 추출 flow(4 paragraph)가
     * 자체 fit 영역을 넘지 않아 후행 자식이 항상 콘텐츠 흡수(자연 병합) 분기를 타도록 결정론으로
     * 고정한다.
     */
    private fun caseBWithFollowingChild(): CaseBWithFollowingChildScenario {
        val parentParagraphs = listOf(
            PromotionFixtures.paragraphOf("Para0"),
            PromotionFixtures.paragraphOf("Hello"),
            PromotionFixtures.paragraphOf("Para2"),
            PromotionFixtures.paragraphOf("Para3"),
            PromotionFixtures.paragraphOf("Para4")
        )
        val precedingChildId = PageId.generate()
        val targetId = PageId.generate()
        val followingChildId = PageId.generate()
        val settings = PromotionFixtures.largePageSettings()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = settings,
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(precedingChildId, targetId, followingChildId)
        )
        val precedingChild = EphemeralPage(
            id = precedingChildId,
            pageSettings = settings,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 2)
        )
        val target = EphemeralPage(
            id = targetId,
            pageSettings = settings,
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1, startCharInPara = 2,
                endParaIndex = 3, endCharInPara = 0
            )
        )
        val followingChild = EphemeralPage(
            id = followingChildId,
            pageSettings = settings,
            overlays = emptyList(),
            flowRange = FlowRange(3, 0, 5, 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, precedingChild, target, followingChild),
            metadata = null
        )
        DocumentValidator.create().validate(document)
        return CaseBWithFollowingChildScenario(
            document = document,
            parentId = parentPermanent.id,
            targetId = targetId,
            followingChildId = followingChildId
        )
    }

    @Test
    fun `leg D — Case B start-side split promotion with a following sibling preserves the promoted slot and absorbs the sibling`() {
        val engine = newEngine()
        val scenario = caseBWithFollowingChild()
        val slotBefore = scenario.document.pages.indexOfFirst { it.id == scenario.targetId }

        val result = engine.promote(
            document = scenario.document,
            ephemeralPageId = scenario.targetId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        ).document

        // 슬롯 보존 — promoted 가 격상 전 target 의 위치를 유지한다.
        assertThat(result.pages.indexOfFirst { it.id == scenario.targetId }).isEqualTo(slotBefore)

        // 후행 자식은 promoted 의 자체 fit 영역 안에 완전히 흡수되어 문서에서 소멸하고, 콘텐츠는
        // promoted.flow 가 전량 보유한다 — 대용량 pageSettings 로 재유도 오버플로가 없는 분기를
        // 결정론으로 고정한다.
        assertThat(result.pages.none { it.id == scenario.followingChildId }).isTrue()
        val promoted = result.pages.first { it.id == scenario.targetId } as PermanentPage
        assertThat(promoted.ephemeralPageIds).isEmpty()
        assertThat(promoted.flow.paragraphs.map { paragraph -> paragraph.runs.joinToString("") { it.text } })
            .containsExactly("llo", "Para2", "Para3", "Para4")
            .inOrder()

        DocumentValidator.create().validate(result)
    }
}
