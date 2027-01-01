package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `computeFitRangeForViewport` 의 viewport 시작 line lookup 이 표시 슬라이스 소비측
 * (`buildParagraphSliceEntries`)과 다른 산식(`indexOfFirst` + `lines.size - 1` 폴백)을 쓰던
 * 비대칭 — fit 은 존재하지 않는 "tail 라인" 을 재소비하고, 슬라이스는 같은 위치를
 * `findLineBoundaryIndex` 로 완전 절단(EMPTY)해 그 문단이 전량 EMPTY 인 페이지를 배정받는
 * 결함(문서 auto-creation 이 char-공집합 tail 자식을 만들어 다음 문단이 어느 페이지에도
 * 표시되지 않을 수 있었다) — 을 봉인한다.
 *
 * # 시드 A (합성 line 격자 — 실기기 증상 재현이 아니라 이 구조적 비대칭 자체의 가드)
 *
 * `smallPageSettings(100_000, 100_000)`. p0 는 4 글자를 `segmentedLineLayout` 으로 2 line
 * `[100_000, 100_000]`·`charSplits [4, 0]` 에 강제 배치한다 — line0 이 p0 전체(char 0..4)를
 * 담고 line1 은 char 0 개(양쪽 `endCharOffset == 4`)인 "말미 빈 line". p1 은 1 글자, 단일
 * line `[100_000]`.
 *
 * 부모(높이 100,000)는 line0(100,000)까지만 fit 하고 line1(총 200,000)은 넘쳐 부분 fit
 * `(0, 4)` 를 낸다. 자식 페이지는 `(0, 4)` 부터 시작한다 — `charInParaCursor(4) > 0` 인
 * 문단(p0) 첫 line 을 다시 찾아야 하는 유일한 국면이다.
 *
 * - **pre-fix**: `indexOfFirst { it.endCharOffset > 4 }` 는 두 line 모두 `endCharOffset == 4`
 *   라 매치가 없어 `-1 → lines.size - 1 = 1`(line1, 말미 빈 line) 로 폴백한다. 이 0자 line 이
 *   "정상 fit" 되어 whole-paragraph-fit 판정을 받고 p1 로 자연 전진 — char-공집합 자식(자식1
 *   `(0,4)→(1,0)`)과 p1 을 담는 자식2 `(1,0)→(2,0)` 가 각각 생성돼 페이지 3개가 된다. 그런데
 *   자식1 의 표시 슬라이스는 `findLineBoundaryIndex(4) = 2 > lines.lastIndex(1)` 로 p0 를
 *   완전 EMPTY 처리한다 — fit 은 line1 을 "표시했다" 고 진행했지만 슬라이스는 아무것도
 *   보여주지 않는 페이지 하나가 낭비된다(관측 대상은 아니지만, 큰 문서에서는 다음 문단이
 *   그런 EMPTY 자식 여러 개 뒤로 밀리다가 뷰포트 조회 상한을 넘겨 미표시로 남는 형상의
 *   최소 재현).
 * - **post-fix**: 같은 위치를 `findLineBoundaryIndex(4) = 2 = lines.size` 로 재는 것 자체가
 *   "이 문단은 이 페이지에 더 기여할 line 이 없다" 는 뜻 — 말미 경계 arm 이 p0 를 기여 0 으로
 *   건너뛰고 곧장 p1 로 전진해 자식이 1개(`(0,4)→(2,0)`)로 줄고, 페이지 총수는 2 개다.
 *
 * # spacing leg — `accumulatedHeight -= fmt.spaceBefore` 되돌림 + `spaceAfter` 미가산 전용 오라클
 *
 * 위 시드 A 는 p0.spaceBefore == 0(기본값)이라 되돌림 유무가 관측에 드러나지 않는다(되돌려도
 * 0, 안 되돌려도 0). 이 leg 는 별도 fixture — p0.spaceBefore = 60,000, p0.spaceAfter =
 * 60,000, contentArea.height = 200,000, p1 의 단일 line 높이 = 150,000 — 로 되돌림 자체를
 * 값으로 가른다. 부모 자신의 p0 fit(spaceBefore 60,000 + line0 100,000 = 160,000 ≤ 200,000,
 * + line1 100,000 = 260,000 > 200,000)은 부분 fit 이라 `spaceAfter` 를 가산하지 않으므로
 * 시드 A 와 같은 구조로 부분 fit `(0, 4)` 를 낸다 — 이 전제는 `spaceAfter` 값과 무관하게
 * 불변이다. 자식은 그 지점에서 시작해 말미 경계 arm 을 밟는다 —
 * **되돌리고 `spaceAfter` 를 가산하지 않으면** `accumulatedHeight` 가 0 으로 리셋돼 p1 fit
 * 이 `0 + 150,000 ≤ 200,000` 으로 성립해 자식 1개(`(0,4)→(2,0)`)가 된다. **되돌리지
 * 않거나 `spaceAfter` 를 잘못 가산하면** 60,000 이 남아 p1 fit 이 `60,000 + 150,000 =
 * 210,000 > 200,000` 으로 실패("no progress")해 자식1 이 `(0,4)→(1,0)` 로 끊기고 p1 을
 * 위한 자식2 가 별도로 생성돼 자식 2개가 된다 — 되돌림 누락과 `spaceAfter` 오가산 두 처분을
 * 함께 가르는 유일 변수다.
 */
class LayoutEngineImplTailBoundaryFitGuardTest {

    private fun newEngine(breaker: RegistryLineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    @Test
    fun `tail boundary at viewport start folds into the next paragraph instead of yielding an all-EMPTY child page`() {
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "ABCD")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "E")
        breaker.register(p0, segmentedLineLayout(p0, listOf(100_000L, 100_000L), charSplits = listOf(4, 0)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(100_000L)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 100_000L, heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val result = engine.layoutDocument(document)
        val parent = result.pages.first { it.id == page.id } as PermanentPage

        assertThat(result.pages).hasSize(2)
        assertThat(parent.ephemeralPageIds).hasSize(1)

        val child1 = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        assertThat(child1.flowRange)
            .isEqualTo(FlowRange(startParaIndex = 0, startCharInPara = 4, endParaIndex = 2, endCharInPara = 0))

        val childSlice = engine.computePageTextSlice(result, child1.id)!!
        val p0Entry = childSlice.entries.first { it.paraIndex == 0 }
        val p1Entry = childSlice.entries.first { it.paraIndex == 1 }
        assertThat(p0Entry.visibleLines).isEqualTo(IntRange.EMPTY)
        assertThat(p1Entry.visibleLines).isEqualTo(0..0)

        val parentSlice = engine.computePageTextSlice(result, parent.id)!!
        assertThat(parentSlice.entries.single().visibleLines).isEqualTo(0..1)
    }

    @Test
    fun `spacing leg — the tail boundary arm reverts the spaceBefore it accumulated on entry`() {
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(
            text = "ABCD",
            format = ParagraphFormat(spaceBefore = Emu(60_000L), spaceAfter = Emu(60_000L))
        )
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "E")
        breaker.register(p0, segmentedLineLayout(p0, listOf(100_000L, 100_000L), charSplits = listOf(4, 0)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(150_000L)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 100_000L, heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val result = engine.layoutDocument(document)
        val parent = result.pages.first { it.id == page.id } as PermanentPage

        // 전제 — 부모 자신의 p0 fit 은 여전히 부분 fit (0, 4) 여야 spacing leg 가 시드 A 와
        // 같은 tail-boundary 국면을 재현한다(되돌림 검증 대상은 자식 fit 축이다).
        assertThat(parent.ephemeralPageIds).isNotEmpty()
        val firstChild = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        assertThat(firstChild.flowRange.startParaIndex).isEqualTo(0)
        assertThat(firstChild.flowRange.startCharInPara).isEqualTo(4)

        // 되돌림이 성립할 때만 accumulatedHeight 가 0 으로 리셋돼 p1(150,000)이 200,000 예산에
        // 들어가 자식이 1개로 닫힌다 — 되돌리지 않으면 60,000 이 남아 p1 이 fit 하지 못하고
        // 자식이 2개(0자 tail 자식 + p1 자식)로 갈라진다.
        assertThat(parent.ephemeralPageIds).hasSize(1)
        assertThat(firstChild.flowRange)
            .isEqualTo(FlowRange(startParaIndex = 0, startCharInPara = 4, endParaIndex = 2, endCharInPara = 0))

        val childSlice = engine.computePageTextSlice(result, firstChild.id)!!
        val p1Entry = childSlice.entries.first { it.paraIndex == 1 }
        assertThat(p1Entry.visibleLines).isEqualTo(0..0)
    }
}
