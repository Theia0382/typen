package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.PromotionFixtures
import com.starpiece.docunote.domain.layout.fixtures.SplitMergeFixtures
import org.junit.Test

/**
 * DOCUNOTE-228 Iter02 축 1 — 오버플로 자식 [EphemeralPage] id 의 reflow 간 안정성(D3=A) 원인 축 가드.
 *
 * 봉인 대상 불변식: [LayoutEngineImpl.autoCreateForPermanentPage] 는 새 자식 chain 의 i 번째
 * id 로 인자 페이지의 기존 자식 chain i 번째 id 를 재사용하고, pool 을 넘어서는 증가분만
 * 신규 발급한다 (ADR-0025). 따라서 문서·chain 길이가 같은 reflow 를 몇 번 반복해도 자식 id
 * 배열은 불변이다 — 순수 JVM 도메인 결정론 (환경 무관).
 *
 * leg a/b 는 문서·자식 chain 이 불변인 반복 reflow 에서 id 리스트가 안정적임을, leg c/d 는
 * chain 증가/감소 시 앞부분 id 가 보존되고 증가분만 신규 발급됨을, leg e 는 `layoutDocument`
 * 의 create-before-dispose 순서 아래 폐기 예정(빈 range) 자식 id 재사용 허용(DP-2)을, leg f-1
 * ~ f-3 은 분할/병합/격상 말미 cascading reflow 가 잔존 자식 id 를 보존함을 검증한다. leg f 를
 * 세 @Test 로 분리해 둔 것은 JUnit 이 첫 단언 실패에서 중단해도 나머지 연산의 RED/GREEN 이
 * 독립적으로 관측되게 하기 위해서다.
 *
 * 전 leg 공통: [MockSingleLineBreaker] (paragraph 당 고정 1 line) + 작은 `pageSettings`
 * ([LayoutEngineV2Fixtures.smallPageSettings]) 로 자식 chain 형성을 결정론으로 유도한다 —
 * `androidx.*`/`android.*` 의존 0.
 */
class LayoutEngineImplEphemeralIdStabilityTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    /** [document] 안 [parent] 를 찾아 flow.paragraphs 만 [newParagraphs] 로 교체한 새 Document. */
    private fun replaceParentFlow(
        document: Document,
        parent: PermanentPage,
        newParagraphs: List<Paragraph>
    ): Document {
        val updatedParent = PermanentPage(
            id = parent.id,
            pageSettings = parent.pageSettings,
            overlays = parent.overlays,
            flow = com.starpiece.docunote.domain.document.model.TextFlow(newParagraphs),
            ephemeralPageIds = parent.ephemeralPageIds
        )
        return Document(
            id = document.id,
            pages = document.pages.map { if (it.id == parent.id) updatedParent else it },
            metadata = document.metadata
        )
    }

    private fun paragraphs(vararg texts: String): List<Paragraph> =
        texts.map { LayoutEngineV2Fixtures.paragraph(text = it) }

    // ============================================================
    // leg a — applyTextFlowChange 2회 (동일 부모) — 자식 id 리스트 안정
    // ============================================================

    @Test
    fun `leg a — applyTextFlowChange twice on unchanged parent yields identical child id list`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = paragraphs(*(1..10).map { "P$it" }.toTypedArray())
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result1 = engine.applyTextFlowChange(doc, setOf(page.id), emptySet())
        val parent1 = result1.pages.first { it.id == page.id } as PermanentPage
        assertWithMessage("전제 — 오버플로 자식이 형성돼야 본 가드가 공허하지 않다")
            .that(parent1.ephemeralPageIds).isNotEmpty()

        val result2 = engine.applyTextFlowChange(result1, setOf(page.id), emptySet())
        val parent2 = result2.pages.first { it.id == page.id } as PermanentPage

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
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = paragraphs(*(1..10).map { "P$it" }.toTypedArray())
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result1 = engine.layoutDocument(doc)
        val parent1 = result1.pages.first { it.id == page.id } as PermanentPage
        assertWithMessage("전제 — 오버플로 자식이 형성돼야 본 가드가 공허하지 않다")
            .that(parent1.ephemeralPageIds).isNotEmpty()

        val result2 = engine.layoutDocument(result1)
        val parent2 = result2.pages.first { it.id == page.id } as PermanentPage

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
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val basePage = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = paragraphs(*(1..10).map { "P$it" }.toTypedArray())
        )
        val baseDoc = LayoutEngineV2Fixtures.document(pages = listOf(basePage))
        val baseResult = engine.applyTextFlowChange(baseDoc, setOf(basePage.id), emptySet())
        val baseParent = baseResult.pages.first { it.id == basePage.id } as PermanentPage
        val ids0 = baseParent.ephemeralPageIds
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개").that(ids0).hasSize(2)

        val grownParagraphs = paragraphs(*(1..15).map { "P$it" }.toTypedArray())
        val grownDoc = replaceParentFlow(baseResult, baseParent, grownParagraphs)
        val grownResult = engine.applyTextFlowChange(grownDoc, setOf(basePage.id), emptySet())
        val grownParent = grownResult.pages.first { it.id == basePage.id } as PermanentPage
        val ids1 = grownParent.ephemeralPageIds
        assertWithMessage("전제 — 15 paragraphs/4-fit → 자식 3개(chain 증가)").that(ids1).hasSize(3)

        assertWithMessage("chain 증가 — 기존 앞 2개 id 는 보존돼야 한다 (D3=A 순번 재사용)")
            .that(ids1.take(2)).isEqualTo(ids0)
        assertWithMessage("chain 증가분(3번째)은 기존 id 와 겹치지 않는 신규 발급이어야 한다")
            .that(ids0).doesNotContain(ids1[2])

        DocumentValidator.validate(grownResult)
    }

    // ============================================================
    // leg d — 문단 삭제로 chain 감소 → 앞 k'개 id 보존 + 잉여 id 부활 없음
    // ============================================================

    @Test
    fun `leg d — chain 감소 시 앞 k'개 id 보존 + 잉여 id 는 문서 전체에서 부재`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val bigParagraphs = paragraphs(*(1..15).map { "P$it" }.toTypedArray())
        val basePage = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = bigParagraphs)
        val baseDoc = LayoutEngineV2Fixtures.document(pages = listOf(basePage))
        val baseResult = engine.applyTextFlowChange(baseDoc, setOf(basePage.id), emptySet())
        val baseParent = baseResult.pages.first { it.id == basePage.id } as PermanentPage
        val ids0 = baseParent.ephemeralPageIds
        assertWithMessage("전제 — 15 paragraphs/4-fit → 자식 3개").that(ids0).hasSize(3)

        val shrunkParagraphs = bigParagraphs.take(10)
        val shrunkDoc = replaceParentFlow(baseResult, baseParent, shrunkParagraphs)
        val shrunkResult = engine.applyTextFlowChange(shrunkDoc, setOf(basePage.id), emptySet())
        val shrunkParent = shrunkResult.pages.first { it.id == basePage.id } as PermanentPage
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
    // leg f-1 — 분할(split) 말미 cascading reflow — 잔존 자식 id 보존
    // ============================================================

    /**
     * 기존 [SplitMergeFixtures.splitWithChildrenAllInNewSmallPage] 재사용 (4 paragraphs,
     * 2-line/page fit) — 유일 잔존 자식(targetChild)이 new 측으로 전량 이동한 뒤 new 측 자체
     * 오버플로가 그 pool 을 그대로 재소비하는 형태라 id churn 이 정확히 드러난다.
     */
    @Test
    fun `leg f-1 — split 말미 cascading reflow 가 잔존 자식 id 를 보존한다`() {
        val engine = newEngine()
        val splitCase = SplitMergeFixtures.splitWithChildrenAllInNewSmallPage()
        val splitResult = engine.split(
            document = splitCase.document,
            permanentPageId = splitCase.permanentPageId,
            splitParaIndex = splitCase.splitParaIndex,
            splitOriginPageId = splitCase.splitOriginPageId,
            cursorCharOffset = splitCase.cursorCharOffset
        )
        val newPermanentPage = splitResult.pages.filterIsInstance<PermanentPage>()
            .first { it.id != splitCase.permanentPageId }
        assertWithMessage("전제 — split 결과 new 측이 오버플로해 자식을 보유해야 한다")
            .that(newPermanentPage.ephemeralPageIds).hasSize(1)
        assertWithMessage(
            "split 말미 cascading reflow — new 측 유일 잔존 자식은 split 전 targetChild id 를 " +
                "재사용해야 한다 (D3=A, §2.2.5 churn 주장의 가드)"
        ).that(newPermanentPage.ephemeralPageIds.first())
            .isEqualTo(splitCase.expectedNewChildIds.first())
    }

    // ============================================================
    // leg f-2 — 병합(merge) 말미 cascading reflow — 잔존 자식 id 보존
    // ============================================================

    /**
     * anchor 무자식(자체 fit) + merged 자식 1개(자체 오버플로 유래), 결합 후 오버플로.
     *
     * anchor 측에 pre-existing child 를 두면 merge 의 staged validation(cascading reflow *이전*
     * `DocumentValidator.validate`, `LayoutEngineImpl.kt:3450`)이 I-PP3 위반으로 거부한다 —
     * anchor 자신의 child 는 merge Step 6 의 flowRange 평행 이동 대상이 아니라서(대상은 merged
     * 의 child 뿐, `:3199`) anchor local end 가 combined paragraphs 크기까지 못 미치기 때문이다.
     * pre-existing child 를 merged 측에 둬야 Step 6 이 그 flowRange 를 combined 좌표계 말미까지
     * 평행 이동시켜 staged I-PP3 가 성립한다 — 이는 fixture 제약이지 D3=A 대상 성질이 아니다
     * (anchor 가 자식을 보유한 병합 자체가 거부되는 잠복 결함은 별도 기록 대상이다).
     */
    @Test
    fun `leg f-2 — merge 말미 cascading reflow 가 잔존 자식 id 를 보존한다`() {
        val mergeSettings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L) // 2-line/page
        val anchor = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = mergeSettings,
            paragraphs = paragraphs("A1", "A2")
        )
        val mergedChildId = PageId.generate()
        val mergedChild = LayoutEngineV2Fixtures.ephemeralPage(
            id = mergedChildId,
            pageSettings = mergeSettings,
            flowRange = FlowRange(startParaIndex = 2, startCharInPara = 0, endParaIndex = 4, endCharInPara = 0)
        )
        val merged = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = mergeSettings,
            paragraphs = paragraphs("M1", "M2", "M3", "M4"),
            ephemeralPageIds = listOf(mergedChildId)
        )
        val mergeDoc = LayoutEngineV2Fixtures.document(pages = listOf(anchor, merged, mergedChild))

        val engine = newEngine()
        val mergeResult = engine.merge(mergeDoc, anchor.id, merged.id)
        val combinedAnchor = mergeResult.pages.first { it.id == anchor.id } as PermanentPage

        assertWithMessage("전제 — 결합 6 paragraphs/2-fit → 자식 2개(chain 증가 포함)")
            .that(combinedAnchor.ephemeralPageIds).hasSize(2)
        assertWithMessage(
            "merge 말미 cascading reflow — 잔존 자식(index0)은 merge 전 merged 의 " +
                "pre-existing 자식 id 를 재사용해야 한다 (D3=A — merge Step 6 이 그 flowRange 를 " +
                "combined 좌표계로 평행 이동시켜 pool 에 실어 나른다)"
        ).that(combinedAnchor.ephemeralPageIds[0]).isEqualTo(mergedChildId)
        assertWithMessage("chain 증가분(index1)은 신규 발급 — pre-merge id 와 겹치지 않아야 한다")
            .that(combinedAnchor.ephemeralPageIds[1]).isNotEqualTo(mergedChildId)

        DocumentValidator.validate(mergeResult)
    }

    // ============================================================
    // leg f-3 — 격상(promote) — 잔존 형제 id 보존 (방어층)
    // ============================================================

    /**
     * parent 의 잔존 자식(target 형제)은 promote 가 부모를 reflow 하지 않으므로 애초에 id
     * 재발급 경로를 타지 않는다(§2.2.5 "parent 는 reflow 의미 0"). 본 leg 는 그 성질을 회귀
     * 감시(방어층)로 봉인한다 — id 순번 재사용 도입 전에도 성립하던 성질이라, D3=A 의 RED→GREEN
     * 전환 증거는 leg f-1 / f-2 가 견인한다.
     */
    @Test
    fun `leg f-3 — promote 는 부모를 reflow 하지 않아 잔존 형제 id 가 보존된다`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = paragraphs(*(1..10).map { "P$it" }.toTypedArray())
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val overflowed = engine.applyTextFlowChange(doc, setOf(page.id), emptySet())
        val parent = overflowed.pages.first { it.id == page.id } as PermanentPage
        assertWithMessage("전제 — 자식 2개(promote 대상 + 잔존 형제)")
            .that(parent.ephemeralPageIds).hasSize(2)
        val (targetChildId, siblingChildId) = parent.ephemeralPageIds

        val promoted = engine.promote(
            document = overflowed,
            ephemeralPageId = targetChildId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        )
        val updatedParent = promoted.pages.first { it.id == page.id } as PermanentPage

        assertWithMessage(
            "격상 대상은 부모 chain 에서 절단되고, 잔존 형제 id 는 보존돼야 한다"
        ).that(updatedParent.ephemeralPageIds).containsExactly(siblingChildId)
    }
}
