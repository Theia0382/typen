package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import org.junit.Test

/**
 * 상하 이동의 세대 교차 가드(R2) + AC3(b) EMPTY entry 교차 격자 형상의 엔진 종단(`execute`) 판정.
 *
 * 두 축 모두 신 동작의 봉인이다 — pre-fix 트리에는 `resolveVerticalNeighbor`/`locateVisualLine`
 * 자체가 없어 RED 개념이 성립하지 않는다(구현 후 신설 API 위에서만 컴파일된다).
 *
 * # R2 — 세대 교차
 *
 * 재생성 뒤 구세대 [LayoutEngineImpl](gen-1, 편집 엔진)이 산출한 커서를 신세대(gen-2, 렌더 엔진)
 * 가 자신의 line 격자로 올바르게 해상해야 한다. 같은 breaker 를 두 엔진에 물리면 단언이 구현과
 * 무관하게 항상 성립해 공허해지므로, 선례 [LayoutEngineImplCrossEngineSliceGuardTest]·
 * [LayoutEngineImplCrossGenerationBoundaryMetricGuardTest] 와 같이 `charSplits` 2벌을
 * 명시적으로 어긋나게 심고, 소비 세대(B) 격자로 손계산한 **독립 리터럴**(lineIndex · `rect.top`
 * EMU · pageId)로 단언한다 — "gen-1 산출과 동일" 형 단언은 쓰지 않는다.
 *
 * # AC3(b) — EMPTY entry 교차 격자 전진 종단
 *
 * [LayoutEngineImplVerticalNeighborTest] `h` 의 EMPTY entry 교차 격자 조립(엔진 A 가
 * `layoutDocument` 로 parent + middleChild + lastChild chain 을 만들고, 질의 엔진 B 는 `p2` 를
 * 다른 격자로 등록해 middleChild 관점 `p2` entry 가 EMPTY 가 되는 형상)을 그대로 재사용해,
 * `LayoutEngine.resolveVerticalNeighbor` 단위 호출이 아니라 [EditorEngineImpl.execute] 관통
 * 호출로 같은 형상을 검증한다 — 전진이 EMPTY entry 에서 멈추지 않고(fail-loud 0) `middleChild`
 * 에서 `lastChild` 로 표시 페이지가 전이됨(`resolveCaretPosition` 권위)을 판정한다.
 */
class LayoutEngineImplCrossEngineVerticalMoveGuardTest {

    private fun newLayoutEngine(breaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun moveCursor(goalXInContent: Long? = null) = EditorCommand.MoveCursor(
        CursorTarget.Direction(
            direction = MoveDirection.Down,
            granularity = MoveGranularity.Line,
            goalXInContent = goalXInContent
        )
    )

    // ==================== R2 — 세대 교차 ====================

    @Test
    fun `R2 - a gen-1 vertical move result resolves under gen-2's own divergent grid, not gen-1's`() {
        // gen-1(A) — "GGGHHHIII"(9자) 를 [4,3,2] 로 분할(경계 char 4/7). 단일 PermanentPage,
        // 3-line 합계 150,000 EMU 는 contentArea 높이(200,000) 안이라 overflow 없음(자식 0).
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        val breakerA = RegistryLineBreaker()
        breakerA.register(paragraph, segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 3, 2)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 200_000L, heightEmu = 200_000L),
            paragraphs = listOf(paragraph)
        )
        val unlaidDocument = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engineA = newLayoutEngine(breakerA)
        val editorA = EditorEngineImpl(layoutEngine = engineA)
        val laidOut = engineA.layoutDocument(unlaidDocument)
        val parent = laidOut.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.isEmpty()) {
            "fixture precondition: expected no overflow (0 ephemeral children), got ${parent.ephemeralPageIds.size}"
        }

        // offset 2 는 A 의 line0([0,4)) 안 — xInContent = 2,000. Down 은 line1([4,7), width
        // 3,000) 안 goalX 2,000 → charOffset = 4 + floor(2,000/1,000) = 6 (A 관점 line1).
        val cursor = Cursor(paragraph.id, 2)
        val down = editorA.execute(laidOut, cursor, Selection.collapsed(cursor), moveCursor())

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.charOffset).isEqualTo(6)

        // 전제 확인(구조 오라클) — A 자신의 관점에서 착지 offset 6 은 line1(A 의 [4,3,2] 경계
        // 4/7 안). 이 값이 아래 B 관점과 다름을 보여 fixture 가 실제로 발산함을 확인한다.
        assertThat(engineA.locateVisualLine(down.document, paragraph.id, 6)!!.lineIndex).isEqualTo(1)

        // gen-2(B) — 같은 문단을 [3,3,3] 균등 분할(경계 char 3/6/9)로 등록한 cold 엔진. offset 6
        // 은 B 의 line1([3,6)) 의 **비말단 경계**(endCharOffset=6) 라 다음 라인(line2)에 귀속된다
        // — A 관점 line1 과 명시적으로 발산한다.
        val breakerB = RegistryLineBreaker()
        breakerB.register(paragraph, segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(3, 3, 3)))
        val engineB = newLayoutEngine(breakerB)

        // B 격자 기준 손계산 독립 리터럴 — lineIndex 2(경계 귀속) · rect.top = line0+line1 높이
        // 합(50,000+50,000=100,000) · pageId = 단일 PermanentPage.
        val locationUnderB = engineB.locateVisualLine(down.document, paragraph.id, down.cursor.charOffset)!!
        assertThat(locationUnderB.lineIndex).isEqualTo(2)

        val caretUnderB = engineB.resolveCaretPosition(down.document, paragraph.id, down.cursor.charOffset)!!
        assertThat(caretUnderB.rect.top).isEqualTo(100_000L)
        assertThat(caretUnderB.pageId).isEqualTo(parent.id)
    }

    // ==================== AC3(b) — EMPTY entry 교차 격자 전진 종단 ====================

    private class EmptyEntryChainFixture(
        val document: com.starpiece.docunote.domain.document.model.Document,
        val editorB: EditorEngineImpl,
        val engineB: LayoutEngineImpl,
        val middleChild: EphemeralPage,
        val lastChild: EphemeralPage,
        val p1: com.starpiece.docunote.domain.document.model.Paragraph,
        val p2: com.starpiece.docunote.domain.document.model.Paragraph
    )

    /**
     * [LayoutEngineImplVerticalNeighborTest] `h` 와 동형 조립 — 엔진 A(생산 격자)로
     * `layoutDocument` 를 구동해 parent + middleChild + lastChild 3-페이지 chain 을 만들고,
     * 질의는 다른 격자(엔진 B)로 한다. `p2` 를 A 는 `[4,3,2]`(이음매 char 7), B 는 단일 9자
     * line 으로 등록하면 middleChild 의 char 구간 `[0,7)` 이 B 의 유일한 line(`[0,9)`) 을 하나도
     * 완결시키지 못해 middleChild 의 `p2` entry 가 B 관점에서 EMPTY 가 된다.
     */
    private fun buildEmptyEntryChainFixture(): EmptyEntryChainFixture {
        val chainHeight = 220_000L
        fun threeLineUniform(p: com.starpiece.docunote.domain.document.model.Paragraph) =
            segmentedLineLayout(p, List(3) { 50_000L })

        val breakerA = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AAABBBCCC")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "DDDEEEFFF")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        breakerA.register(p0, threeLineUniform(p0))
        breakerA.register(p1, threeLineUniform(p1))
        breakerA.register(p2, segmentedLineLayout(p2, List(3) { 50_000L }, charSplits = listOf(4, 3, 2)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = chainHeight),
            paragraphs = listOf(p0, p1, p2)
        )
        val engineA = newLayoutEngine(breakerA)
        val laidOut = engineA.layoutDocument(LayoutEngineV2Fixtures.document(pages = listOf(page)))
        val parent = laidOut.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.size == 2) {
            "fixture precondition: expected 2 ephemeral children, got ${parent.ephemeralPageIds.size}"
        }
        val middleChild = laidOut.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val lastChild = laidOut.pages.first { it.id == parent.ephemeralPageIds[1] } as EphemeralPage

        val breakerB = RegistryLineBreaker()
        breakerB.register(p0, threeLineUniform(p0))
        breakerB.register(p1, threeLineUniform(p1))
        breakerB.register(p2, segmentedLineLayout(p2, listOf(50_000L))) // 단일 9자 line — A 의 [4,3,2] 와 발산
        val engineB = newLayoutEngine(breakerB)

        return EmptyEntryChainFixture(
            document = laidOut,
            editorB = EditorEngineImpl(layoutEngine = engineB),
            engineB = engineB,
            middleChild = middleChild,
            lastChild = lastChild,
            p1 = p1,
            p2 = p2
        )
    }

    @Test
    fun `AC3(b) - execute Down through a boundary-snap EMPTY entry does not halt and transitions the display page`() {
        val fixture = buildEmptyEntryChainFixture()

        // 전제 확인(구조 오라클) — middleChild 의 p2 entry 가 B 관점에서 실제로 EMPTY 인지.
        val middleSliceUnderB = fixture.engineB.computePageTextSlice(fixture.document, fixture.middleChild.id)!!
        val middleP2EntryUnderB = middleSliceUnderB.entries.first { it.paraIndex == 2 }
        assertThat(middleP2EntryUnderB.visibleLines.isEmpty()).isTrue()

        // p1 의 마지막 라인(line2, offset [6,9)) 끝 — goalX 8,000 explicit. (b) 가 같은
        // 슬라이스의 다음 entry(p2, EMPTY)를 만나 건너뛰고 (c) 로 다음 페이지(lastChild)까지
        // 전진해 그 p2 entry(line0)에 착지한다. goalX 8,000 은 B 의 단일 9자 line 안에서
        // charOffset 8 로 역매핑되며(floor(8,000/1,000)=8), 이는 middleChild 의 flowRange
        // 상한(char 7, 이음매)보다 크므로 lastChild 의 flowRange 안에 온전히 귀속된다 —
        // [LayoutEngineImplVerticalNeighborTest.h] 의 리터럴(goalX 3,000 → offset 3)은
        // middleChild flowRange 안(0 이상 7 미만)에 착지해 이 execute 판의 후행
        // `resolveCaretPosition` 단언(구조적 flowRange 귀속과 traversal 의 렌더 귀속이 갈리는
        // 이음매 경계 형상)과 충돌하므로 여기서는 채택하지 않는다.
        val cursor = Cursor(fixture.p1.id, 7)
        val down = fixture.editorB.execute(
            fixture.document,
            cursor,
            Selection.collapsed(cursor),
            moveCursor(goalXInContent = 8_000L)
        )

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.paragraphId).isEqualTo(fixture.p2.id)
        assertThat(down.cursor.charOffset).isEqualTo(8)

        val caret = fixture.engineB.resolveCaretPosition(down.document, down.cursor.paragraphId, down.cursor.charOffset)
        assertThat(caret).isNotNull()
        assertThat(caret!!.pageId).isEqualTo(fixture.lastChild.id)
    }
}
