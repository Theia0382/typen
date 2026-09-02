package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.CountingLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import com.starpiece.docunote.domain.layout.model.VerticalDirection
import org.junit.Test

/**
 * [LayoutEngineImpl.resolveVerticalNeighbor] 비용 가드 — warm 엔진에서 정상 형상 · 발산 형상
 * (표시 페이지 재확인 보정 경로, D8=B) 양쪽 모두 line layout 을 새로 산출하지 않음을
 * [CountingLineBreaker.callCount] 로 값 잠금한다. 호출 **횟수** 상한 자체는 구조(재확인
 * `findParagraphLocation` 호출식 개수)로 보장되며, 본 가드는 그 구조가 실제로 캐시 hit 경로만
 * 태우고 line layout 재산출을 유발하지 않는지를 확인한다.
 */
class LayoutEngineImplVerticalNeighborCostGuardTest {

    /**
     * 정상 형상(부모 + 자식 1, `heightEmu 120_000`) — `LayoutEngineImplVerticalNeighborTest`
     * `g`(오버플로 착지) 와 같은 조립. 첫 재확인이 즉시 정합해 보정 분기를 타지 않는다.
     */
    @Test
    fun `a - warm engine repeats parent-to-child Down and child-to-parent Up without new line layout`() {
        val delegate = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        delegate.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val counter = CountingLineBreaker(delegate)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = 400_000L, heightEmu = 120_000L),
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            paragraphs = listOf(para)
        )
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counter,
            cacheConfig = LayoutCacheConfig.default()
        )

        val laidOut = engine.layoutDocument(LayoutEngineV2Fixtures.document(pages = listOf(page)))
        val parent = laidOut.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.size == 1) {
            "fixture precondition: expected 1 ephemeral child, got ${parent.ephemeralPageIds.size}"
        }
        val child = laidOut.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val warmCount = counter.callCount

        // 부모 마지막 line(line 1, offset [4,8)) 에서 Down → 자식 line(line 2) 진입.
        val down = engine.resolveVerticalNeighbor(laidOut, para.id, 5, VerticalDirection.Down, 1_000L)!!
        assertThat(down.lineIndex).isEqualTo(2)
        assertThat(down.charOffset).isEqualTo(9)
        assertThat(engine.resolveCaretPosition(laidOut, down.paragraphId, down.charOffset)!!.pageId).isEqualTo(child.id)
        assertThat(counter.callCount).isEqualTo(warmCount)

        // 자식 첫(유일) line 에서 Up → 부모 line 1 복귀.
        val up = engine.resolveVerticalNeighbor(laidOut, para.id, 9, VerticalDirection.Up, 1_000L)!!
        assertThat(up.lineIndex).isEqualTo(1)
        assertThat(up.charOffset).isEqualTo(5)
        assertThat(engine.resolveCaretPosition(laidOut, up.paragraphId, up.charOffset)!!.pageId).isEqualTo(parent.id)
        assertThat(counter.callCount).isEqualTo(warmCount)
    }

    /**
     * 발산 형상 — `crossGridEmptyEntryChain`(P41 기본값 인자, `breakerBDecorator` 로
     * [CountingLineBreaker] 주입) 의 Σ1 질의(`h`/AC7 착지 조립과 동일 조립·질의, 복제 재생성
     * 방지). 첫 질의가 표시 페이지 재확인 불일치 → 보정 경로(`rawCharRangeOnDisplayPage` →
     * `ensurePageBoundaryMetric` Tier-3 hit)를 태우고 `charOffset == 7` 로 착지한 뒤, 같은 질의를
     * 반복해도 line layout 을 새로 산출하지 않음을 확인한다.
     */
    @Test
    fun `b - warm engine repeats the seam reconciliation Down query without new line layout`() {
        lateinit var counter: CountingLineBreaker
        val fixture = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            breakerBDecorator = { delegate -> CountingLineBreaker(delegate).also { counter = it } }
        )

        val warm = fixture.engineB.resolveVerticalNeighbor(
            fixture.document,
            fixture.p1.id,
            7,
            VerticalDirection.Down,
            3_000L
        )!!
        assertThat(warm.charOffset).isEqualTo(7)
        val warmCount = counter.callCount

        val repeat = fixture.engineB.resolveVerticalNeighbor(
            fixture.document,
            fixture.p1.id,
            7,
            VerticalDirection.Down,
            3_000L
        )!!
        assertThat(repeat.charOffset).isEqualTo(7)

        assertThat(counter.callCount).isEqualTo(warmCount)
    }
}
