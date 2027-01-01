package com.starpiece.typen.typography.adapter.android

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.cachedBoundaryMetric
import com.starpiece.typen.document.layout.domain.testing.createMockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * LayoutEngineImpl — **퇴화 구성(degenerate configuration)** 의 강제 1줄 배치 계약 고정 가드.
 *
 * # 강제 1줄 배치 계약 — layout-engine Spec §3.4
 *
 * `contentArea.height` 가 첫 paragraph 첫 line 의 `lineHeight` 보다 작은 구성(퇴화 구성)에서도
 * layout-engine Spec §3.4 "퇴화 구성 — 강제 1줄 배치" 는 첫 line 을 강제로 배치해 진행을
 * 보장한다 — 폭 축 `LineBreaker` 의 강제 1문자 배치와 대칭인 계약이다. 본 파일은 그
 * 계약을 리터럴로 고정한다. 이 assertion 이 실패하면 거동이 (의도적으로든 회귀로든) 바뀐
 * 것이며, 그 경우 layout-engine Spec §3.4 개정과 함께 본 테스트도 의도적으로 갱신해야 한다.
 *
 * # 검증 항목 (Spec §3.4 표 1행 / 3행)
 *
 * `hitTestText` 를 contentArea 안 좌표로 호출하면 (a) `ensurePageBoundaryMetric` 경유로
 * `computeFitRange` 가 강제 배치된 첫 line 을 통째 fit 으로 산출해 `Pair(1, 0)` 이
 * Tier 3 캐시([getBoundaryMetric])에 관측되고, (b) 그 강제 line 이 슬라이스의 유일한 가시
 * line 이라 그 line 으로 클램프되어 결과가 non-null 임을 동시에 단언한다 — 두 거동은 같은
 * `ensurePageBoundaryMetric` 산출을 공유하는 단일 관측이다.
 *
 * T68 은 대칭인 폭 축 계약(강제 1문자 배치의 line width 가 `contentWidthEmu` 를 넘는다)을
 * 실 `LineBreaker` 로 봉인한다 — 판별 근거는 layout-engine Spec §3.2.1.
 *
 * # 자동 생성 cascading 은 본 파일 영역 외
 *
 * `layoutDocument`(→ `autoCreateForPermanentPage`) 는 이 fixture 에서 강제 배치된 첫 line 이
 * paragraph 전체(단일 line)를 통째로 덮어 `lastFitParaIndex == flow.paragraphs.size` 가
 * 성립하므로 EphemeralPage 0 개로 정상 완료한다 — I-LE1 위반이 아니다. 이는 §4 자동 생성
 * (책임 B)의 별도 거동이며, 본 파일은 §3.4 boundary 검출(책임 A) 단독 관측만 다룬다.
 *
 * # fixture
 *
 * `contentArea.height = 30,000 EMU` (margins 0) vs `MockSingleLineBreaker` 기본
 * `lineHeight = 50,000 EMU` — Implementation Finalize Worklog(DOCUNOTE-256 D-1)가 제안한
 * fixture shape 을 그대로 쓴다.
 *
 * # 본 영역 외
 *
 * - 정상 구성의 boundary 검출 — `LayoutEngineImplAutoCreationTest`
 * - 정상 구성의 hit test — `LayoutEngineImplHitTestTest`
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplDegenerateContentAreaTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /**
     * 퇴화 구성 — `contentArea.height`(30,000 EMU) < 첫 line `lineHeight`(50,000 EMU).
     * margins 0 이므로 contentArea = pageSize 전체.
     */
    private fun degeneratePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(1_000_000L), heightEmu = Emu(30_000L)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    private fun nonEmptyParagraph(): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = "Hello", format = TextFormat()))
    )

    @Test
    fun `퇴화 구성 고정 — computeFitRange Pair(1,0) 강제 배치와 hitTestText non-null (layout-engine Spec 3-4 강제 1줄 배치)`() {
        val engine = newEngine()
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = degeneratePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(nonEmptyParagraph())),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        // contentArea = (0,0)-(1,000,000, 30,000) — 명백히 margin 밖이 아닌 contentArea 안 탭.
        val hitPointInContentArea = PointEMU(x = Emu(0), y = Emu(15_000))
        val result = engine.hitTestText(document, page.id, hitPointInContentArea)

        // 강제 배치된 "Hello" line 으로 클램프되어 non-null.
        assertThat(result).isNotNull()

        // hitTestText 가 내부에서 ensurePageBoundaryMetric → computeFitRange 를 이미 구동했으므로
        // Tier 3 캐시에서 그 산출 결과를 직접 관측한다 (computeFitRange 자체는 private).
        // 강제 1줄 배치가 paragraph 전체(단일 line)를 통째로 덮어 boundary = (1, 0).
        val metric = engine.cachedBoundaryMetric(page.id)
        assertThat(metric).isNotNull()
        assertThat(metric!!.lastFitParaIndex).isEqualTo(1)
        assertThat(metric.lastFitCharInPara).isEqualTo(0)
    }

    /**
     * T68 (R96) — 강제 1문자 배치는 폭 축의 퇴화 구성이며, 높이 축의 강제 1줄 배치(위 테스트)
     * 와 대칭이다. `contentWidthEmu` 를 1 글자 advance(100,000 EMU, [createMockTextMeasurement])
     * 미만으로 주면 [LineBreaker] 가 그 1문자를 강제로 배치하고, 그 line 의 `width`
     * 는 `contentWidthEmu` 로 clamp 되지 않고 실측 advance 그대로 남는다 — 적중 게이트의
     * x 성분(가시 줄 상자 `[startX, startX + visualWidth)` 의 합집합)이 이 성질을 그대로 소비한다.
     *
     * `MockSingleLineBreaker`(폭 = 길이 × 1,000, `contentWidthEmu` 무관) 로는 "line 폭이
     * `contentWidthEmu` 를 넘는다" 는 성질 자체가 항상 참이라 이 계약을 반증하지 못한다 —
     * 본 테스트가 실 [LineBreaker] 로 그 계약을 실행형으로 봉인한다(R96).
     *
     * # 봉인 GREEN
     *
     * 현행 [LineBreaker] 구현("첫 문자도 안 들어감 → 강제로 1문자") 에서 이미 성립—
     * 새 계약을 명문화하는 실행형이지 회귀 수정이 아니다.
     */
    @Test
    fun `contentWidthEmu 가 1 글자 advance 미만이면 LineBreaker 는 강제 1문자를 배치하고 그 line width 는 contentWidthEmu 를 넘는다`() {
        val lineBreaker = LineBreaker(createMockTextMeasurement(), TestFormulaFonts)
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Hello", format = TextFormat()))
        )
        val contentWidthEmu = 50_000L // 1 글자(100,000 EMU) 의 절반 — 첫 문자도 못 들어가는 폭.

        val layout = lineBreaker.calculateLineLayout(paragraph, Emu(contentWidthEmu))

        assertThat(layout.lines).isNotEmpty()
        assertThat(layout.lines[0].width.value).isGreaterThan(contentWidthEmu)
        assertThat(layout.lines[0].endCharOffset).isEqualTo(1)
    }
}
