package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.VerticalDirection
import com.starpiece.typen.document.layout.domain.testing.CountingLineBreaker
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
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
     * `g`(오버플로 착지) 와 같은 [LayoutEngineV2Fixtures.elevenCharOverflowChain] 조립(복제
     * 재생성 방지). 첫 재확인이 즉시 정합해 보정 분기를 타지 않는다.
     */
    @Test
    fun `a - warm engine repeats parent-to-child Down and child-to-parent Up without new line layout`() {
        lateinit var counter: CountingLineBreaker
        val fixture = LayoutEngineV2Fixtures.elevenCharOverflowChain(
            breakerDecorator = { delegate -> CountingLineBreaker(delegate).also { counter = it } }
        )
        val engine = fixture.engine
        val laidOut = fixture.document
        val para = fixture.paragraph
        val parent = fixture.parent
        val child = fixture.child
        val warmCount = counter.callCount
        assertThat(warmCount).isGreaterThan(0)

        // 부모 마지막 line(line 1, offset [4,8)) 에서 Down → 자식 line(line 2) 진입.
        val down = engine.resolveVerticalNeighbor(
            laidOut, para.id, 5, CursorAffinity.Downstream, VerticalDirection.Down, Emu(1_000L)
        )!!
        assertThat(down.lineIndex).isEqualTo(2)
        assertThat(down.charOffset).isEqualTo(9)
        assertThat(engine.resolveCaretPosition(laidOut, down.paragraphId, down.charOffset, down.affinity)!!.pageId)
            .isEqualTo(child.id)
        assertThat(counter.callCount).isEqualTo(warmCount)

        // 자식 첫(유일) line 에서 Up → 부모 line 1 복귀.
        val up = engine.resolveVerticalNeighbor(
            laidOut, para.id, 9, CursorAffinity.Downstream, VerticalDirection.Up, Emu(1_000L)
        )!!
        assertThat(up.lineIndex).isEqualTo(1)
        assertThat(up.charOffset).isEqualTo(5)
        assertThat(engine.resolveCaretPosition(laidOut, up.paragraphId, up.charOffset, up.affinity)!!.pageId)
            .isEqualTo(parent.id)
        assertThat(counter.callCount).isEqualTo(warmCount)

        // Upstream 기점 — 정규화가 소유 PermanentPage 격자를 한 번 더 조회하지만 그 폭은 이미
        // warm 캐시에 있는 값이라 line layout 산출은 0 회다(경계 offset 4 = line 0 의 끝).
        val fromUpstream = engine.resolveVerticalNeighbor(
            laidOut, para.id, 4, CursorAffinity.Upstream, VerticalDirection.Down, Emu(1_000L)
        )!!
        assertThat(fromUpstream.lineIndex).isEqualTo(1)
        assertThat(fromUpstream.charOffset).isEqualTo(5)
        assertThat(counter.callCount).isEqualTo(warmCount)
    }

    /**
     * 발산 형상 — `crossGridEmptyEntryChain`(P41 기본값 인자, `breakerBDecorator` 로
     * [CountingLineBreaker] 주입) 의 Σ1 질의(`h`/AC7 착지 조립과 동일 조립·질의, 복제 재생성
     * 방지). 후보 표시 페이지가 [EphemeralPage] 라 `rawCharRangeOnDisplayPage` 는
     * `ensurePageBoundaryMetric` 을 부르지 않는 순수 `flowRange` 산식 arm 을 타고, 재확인 술어
     * (`isAttributedToDisplayPage` → `findParagraphLocation`)가 Tier-3 `PageBoundaryMetric`
     * 캐시를 만진다. 첫 질의가 표시 페이지 재확인 불일치 → 보정 경로를 태우고 `charOffset == 7`
     * 로 착지한 뒤, 같은 질의를 반복해도 line layout 을 새로 산출하지 않음을 확인한다.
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
            CursorAffinity.Downstream,
            VerticalDirection.Down,
            Emu(3_000L)
        )!!
        assertThat(warm.charOffset).isEqualTo(7)
        val warmCount = counter.callCount
        assertThat(warmCount).isGreaterThan(0)

        val repeat = fixture.engineB.resolveVerticalNeighbor(
            fixture.document,
            fixture.p1.id,
            7,
            CursorAffinity.Downstream,
            VerticalDirection.Down,
            Emu(3_000L)
        )!!
        assertThat(repeat.charOffset).isEqualTo(7)

        assertThat(counter.callCount).isEqualTo(warmCount)
    }
}
