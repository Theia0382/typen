package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.PromotionFixtures
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * DOCUNOTE-228 Iter02 축 1 — 오버플로 자식 [EphemeralPage] id 의 reflow 간 안정성(D3=A) 원인 축 가드.
 *
 * 봉인 대상 불변식: `FlowPagination.autoCreateForPermanentPage` 는 새 자식 chain 의 i 번째
 * id 로 인자 페이지의 기존 자식 chain i 번째 id 를 재사용하고, pool 을 넘어서는 증가분만
 * 신규 발급한다 (ADR-0025). 따라서 문서·chain 길이가 같은 reflow 를 몇 번 반복해도 자식 id
 * 배열은 불변이다 — 순수 JVM 도메인 결정론 (환경 무관).
 *
 * leg a/b 는 문서·자식 chain 이 불변인 반복 reflow 에서 id 리스트가 안정적임을, leg c/d 는
 * chain 증가/감소 시 앞부분 id 가 보존되고 증가분만 신규 발급됨을, leg e 는 `layoutDocument`
 * 의 create-before-dispose 순서 아래 폐기 예정(빈 range) 자식 id 재사용 허용(DP-2)을, leg f-3
 * 은 격상 말미 cascading reflow 가 잔존 자식 id 를 보존함을 검증한다.
 *
 * 전 leg 공통: [MockSingleLineBreaker] (paragraph 당 고정 1 line) + 작은 `pageSettings`
 * ([LayoutEngineV2Fixtures.smallPageSettings]) 로 자식 chain 형성을 결정론으로 유도한다 —
 * `androidx.*`/`android.*` 의존 0.
 */
class LayoutEngineImplEphemeralIdStabilityTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun paragraphs(vararg texts: String): List<Paragraph> =
        texts.map { LayoutEngineV2Fixtures.paragraph(text = it) }

    // ============================================================
    // leg a — applyTextFlowChange 2회 (동일 부모) — 자식 id 리스트 안정
    // ============================================================

    @Test
    fun `leg a — applyTextFlowChange twice on unchanged parent yields identical child id list`() {
        val engine = newEngine()
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()

        val result1 = engine.applyTextFlowChange(doc, setOf(pageId), emptySet())
        val parent1 = result1.pages.first { it.id == pageId } as PermanentPage
        assertWithMessage("전제 — 오버플로 자식이 형성돼야 본 가드가 공허하지 않다")
            .that(parent1.ephemeralPageIds).isNotEmpty()

        val result2 = engine.applyTextFlowChange(result1, setOf(pageId), emptySet())
        val parent2 = result2.pages.first { it.id == pageId } as PermanentPage

        assertWithMessage(
            "동일 부모에 변경 없이 2회 reflow — 자식 chain id 리스트가 안정돼야 한다 (D3=A)"
        ).that(parent2.ephemeralPageIds).isEqualTo(parent1.ephemeralPageIds)
    }

    // ============================================================
    // leg b — layoutDocument 2회 (Undo/Redo 경로 — P3 원인 축)
    // ============================================================

    @Test
    fun `leg b — layoutDocument twice on unchanged document yields identical child id list`() {
        val engine = newEngine()
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()

        val result1 = engine.layoutDocument(doc)
        val parent1 = result1.pages.first { it.id == pageId } as PermanentPage
        assertWithMessage("전제 — 오버플로 자식이 형성돼야 본 가드가 공허하지 않다")
            .that(parent1.ephemeralPageIds).isNotEmpty()

        val result2 = engine.layoutDocument(result1)
        val parent2 = result2.pages.first { it.id == pageId } as PermanentPage

        assertWithMessage(
            "layoutDocument 2회(Undo/Redo 대표 경로) — 자식 chain id 리스트가 안정돼야 한다 (D3=A)"
        ).that(parent2.ephemeralPageIds).isEqualTo(parent1.ephemeralPageIds)
    }

    // ============================================================
    // leg c — 문단 추가로 chain 증가 → 앞 k개 id 보존 + 증가분만 신규·전역 유일
    // ============================================================

    @Test
    fun `leg c — chain 증가 시 앞 k개 id 보존 + 증가분만 신규 전역 유일`() {
        val engine = newEngine()
        val (baseDoc, basePageId) = LayoutEngineV2Fixtures.overflowDocument()
        val baseResult = engine.applyTextFlowChange(baseDoc, setOf(basePageId), emptySet())
        val baseParent = baseResult.pages.first { it.id == basePageId } as PermanentPage
        val ids0 = baseParent.ephemeralPageIds
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개").that(ids0).hasSize(2)

        val grownParagraphs = paragraphs(*(1..15).map { "P$it" }.toTypedArray())
        val grownDoc = LayoutEngineV2Fixtures.replaceParentFlow(baseResult, baseParent, grownParagraphs)
        val grownResult = engine.applyTextFlowChange(grownDoc, setOf(basePageId), emptySet())
        val grownParent = grownResult.pages.first { it.id == basePageId } as PermanentPage
        val ids1 = grownParent.ephemeralPageIds
        assertWithMessage("전제 — 15 paragraphs/4-fit → 자식 3개(chain 증가)").that(ids1).hasSize(3)

        assertWithMessage("chain 증가 — 기존 앞 2개 id 는 보존돼야 한다 (D3=A 순번 재사용)")
            .that(ids1.take(2)).isEqualTo(ids0)
        assertWithMessage("chain 증가분(3번째)은 기존 id 와 겹치지 않는 신규 발급이어야 한다")
            .that(ids0).doesNotContain(ids1[2])

        DocumentValidator.create().validate(grownResult)
    }

    // ============================================================
    // leg d — 문단 삭제로 chain 감소 → 앞 k'개 id 보존 + 잉여 id 부활 없음
    // ============================================================

    @Test
    fun `leg d — chain 감소 시 앞 k'개 id 보존 + 잉여 id 는 문서 전체에서 부재`() {
        val engine = newEngine()
        val (baseDoc, basePageId) = LayoutEngineV2Fixtures.overflowDocument15()
        val baseResult = engine.applyTextFlowChange(baseDoc, setOf(basePageId), emptySet())
        val baseParent = baseResult.pages.first { it.id == basePageId } as PermanentPage
        val ids0 = baseParent.ephemeralPageIds
        assertWithMessage("전제 — 15 paragraphs/4-fit → 자식 3개").that(ids0).hasSize(3)

        val shrunkParagraphs = baseParent.flow.paragraphs.take(10)
        val shrunkDoc = LayoutEngineV2Fixtures.replaceParentFlow(baseResult, baseParent, shrunkParagraphs)
        val shrunkResult = engine.applyTextFlowChange(shrunkDoc, setOf(basePageId), emptySet())
        val shrunkParent = shrunkResult.pages.first { it.id == basePageId } as PermanentPage
        val ids1 = shrunkParent.ephemeralPageIds
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개(chain 감소)").that(ids1).hasSize(2)

        assertWithMessage("chain 감소 — 앞 2개 id 는 보존돼야 한다 (D3=A 순번 재사용)")
            .that(ids1).isEqualTo(ids0.take(2))

        val discardedId = ids0[2]
        assertWithMessage("pool 말미 잉여 id 는 문서 전체 어디에도 재등장(부활)하지 않아야 한다")
            .that(shrunkResult.pages.map { it.id }).doesNotContain(discardedId)
    }

    // ============================================================
    // leg e — 빈 range 자식 존재 + layoutDocument (create-before-dispose, DP-2 봉인)
    // ============================================================

    @Test
    fun `leg e — layoutDocument 의 새 chain 첫 자식은 폐기 예정 빈 range 자식 id 를 재사용한다 (DP-2)`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val ownParagraphs = paragraphs(*(1..6).map { "P$it" }.toTypedArray())
        val emptyChildId = PageId.generate()
        val emptyChild = LayoutEngineV2Fixtures.ephemeralPage(
            id = emptyChildId,
            pageSettings = settings,
            flowRange = FlowRange(startParaIndex = 6, startCharInPara = 0, endParaIndex = 6, endCharInPara = 0)
        )
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = ownParagraphs,
            ephemeralPageIds = listOf(emptyChildId)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page, emptyChild))

        val result = engine.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage

        assertWithMessage("전제 — 6 paragraphs/4-fit → 오버플로 자식 1개 형성")
            .that(parent.ephemeralPageIds).hasSize(1)
        assertWithMessage(
            "layoutDocument 는 create-before-dispose 순서라, 새 chain 첫 자식이 " +
                "(곧 폐기될) 빈 range 자식 id 를 재사용해야 한다 (DP-2)"
        ).that(parent.ephemeralPageIds.first()).isEqualTo(emptyChildId)
    }

    // ============================================================
    // leg f-3 — 격상(promote) — 잔존 형제 id 보존 (방어층)
    // ============================================================

    /**
     * parent 의 형제(target 직후 자식)는 promote 가 원 추출 범위를 `[E.start, flow 끝)` 으로
     * 넓혀 동반 이관하므로, promote 가 부모를 reflow 하지 않는다는 성질(§2.2.5 "parent 는
     * reflow 의미 0")과 무관하게 **소유자가 부모에서 promoted 로 이동**한다. 본 leg 는 그
     * 이동된 소유자 축에서 id 가 재발급되지 않음을 회귀 감시(방어층)로 봉인한다 — id 순번
     * 재사용 도입 전에도 성립하던 성질이라, D3=A 의 RED→GREEN 전환 증거는 leg f-1 / f-2 가
     * 견인한다. **T1 leg A 와 축이 다르다** — T1 leg A 는 promoted 슬롯·자식 flowRange 리터럴
     * (Step 7 재유도==번역 봉인)을 검증하고, 본 leg 는 "형제 PageId 가 문서 전체에서 재발급
     * 되지 않는다"는 id 안정성 방어층을 검증한다.
     */
    @Test
    fun `leg f-3 — promote 는 잔존 형제를 promoted 로 동반 이관하며 그 id 를 재발급하지 않는다`() {
        val engine = newEngine()
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = engine.applyTextFlowChange(doc, setOf(pageId), emptySet())
        val parent = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertWithMessage("전제 — 자식 2개(promote 대상 + 후행 형제)")
            .that(parent.ephemeralPageIds).hasSize(2)
        val (targetChildId, siblingChildId) = parent.ephemeralPageIds

        val promoted = engine.promote(
            document = overflowed,
            ephemeralPageId = targetChildId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        ).document
        val updatedParent = promoted.pages.first { it.id == pageId } as PermanentPage
        val promotedPermanent = promoted.pages.first { it.id == targetChildId } as PermanentPage

        assertWithMessage(
            "부모는 격상 대상과 후행 형제를 모두 잃는다 — 형제도 promoted 로 이관된다"
        ).that(updatedParent.ephemeralPageIds).isEmpty()
        assertWithMessage(
            "잔존 형제는 promoted 로 동반 이관되며 id 는 보존돼야 한다 (소유자 축 이동)"
        ).that(promotedPermanent.ephemeralPageIds).containsExactly(siblingChildId)

        // 형제 PageId 무재발급 — 문서 전체의 EphemeralPage id 집합이 격상 전 형제 id 하나로만
        // 구성돼야 한다 (pool 밖 신규 EphemeralPage id 가 없다).
        val ephemeralIdsAfter = promoted.pages.filterIsInstance<EphemeralPage>().map { it.id }
        assertWithMessage("promote 는 형제 EphemeralPage id 를 재발급하지 않는다")
            .that(ephemeralIdsAfter).containsExactly(siblingChildId)
    }
}
