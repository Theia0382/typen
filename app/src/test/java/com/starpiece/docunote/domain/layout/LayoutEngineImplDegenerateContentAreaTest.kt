package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test

/**
 * LayoutEngineImpl — **퇴화 구성(degenerate configuration)** 의 명문화된 한계 거동 고정 가드.
 *
 * # 알려진 한계 고정 가드 — layout-engine Spec §3.4
 *
 * `contentArea.height` 가 첫 paragraph 첫 line 의 `lineHeight` 보다 작은 구성(퇴화 구성)은
 * layout-engine Spec §3.4 "알려진 한계 — 퇴화 구성 (미지원)" 이 **미지원 구성으로 명문 규정**한다
 * — `computeFitRange` 의 `Pair(0, 0)` 정규화(산식 확장)도 여백·폰트 하한 강제(상류 차단)도
 * 계약에 포함되지 않는다. 본 파일은 그 명문화된 거동을 리터럴로 고정한다 — **수리 가드가
 * 아니다**. 이 assertion 이 실패하면 거동이 (의도적으로든 회귀로든) 바뀐 것이며, 그 경우
 * layout-engine Spec §3.4 개정과 함께 본 테스트도 의도적으로 갱신해야 한다.
 *
 * # 검증 항목 (Spec §3.4 표 1행 / 3행)
 *
 * `hitTestText` 를 contentArea 안 좌표로 호출하면 (a) `ensurePageBoundaryMetric` 경유로
 * `computeFitRange` 의 `Pair(0, 0)` 이 Tier 3 캐시([getBoundaryMetric])에 관측되고, (b) 슬라이스의
 * 가시 line 이 0 이라 클램프 대상 자체가 없어 결과가 `null` 임을 동시에 단언한다 — 두 거동은
 * 같은 `ensurePageBoundaryMetric` 산출을 공유하는 단일 관측이다.
 *
 * # 자동 생성 cascading 은 본 파일 영역 외
 *
 * `layoutDocument`(→ `autoCreateForPermanentPage`) 는 이 fixture 에서 I-LE1(단조 증가) 위반으로
 * `DomainInvariantViolation` 을 던진다 — cascading 시작 위치와 viewport 산출 결과가 모두
 * `(0, 0)` 이라 진행이 없기 때문이다. 이는 §4 자동 생성(책임 B)의 별도 거동이며, 본 파일은
 * §3.4 boundary 검출(책임 A) 단독 관측만 다룬다 — `hitTestText` 는 `computeFitRange` 만 경유하고
 * cascading 루프를 거치지 않으므로 이 예외 경로에 걸리지 않는다.
 *
 * # fixture
 *
 * `contentArea.height = 30,000 EMU` (margins 0) vs `MockSingleLineBreaker` 기본
 * `lineHeight = 50,000 EMU` — Implementation Finalize Worklog(DOCUNOTE-256 D-1)가 제안한
 * fixture shape 을 그대로 쓴다.
 *
 * # 본 영역 외
 *
 * - 정상 구성의 boundary 검출 — [LayoutEngineImplAutoCreationTest]
 * - 정상 구성의 hit test — [LayoutEngineImplHitTestTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplDegenerateContentAreaTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * 퇴화 구성 — `contentArea.height`(30,000 EMU) < 첫 line `lineHeight`(50,000 EMU).
     * margins 0 이므로 contentArea = pageSize 전체.
     */
    private fun degeneratePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 1_000_000L, heightEmu = 30_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    private fun nonEmptyParagraph(): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = "Hello", format = TextFormat()))
    )

    @Test
    fun `퇴화 구성 고정 — computeFitRange Pair(0,0) 과 hitTestText null (layout-engine Spec 3-4 알려진 한계)`() {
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
        val hitPointInContentArea = PointEMU(x = 0, y = 15_000)
        val result = engine.hitTestText(document, page.id, hitPointInContentArea)

        assertThat(result).isNull()

        // hitTestText 가 내부에서 ensurePageBoundaryMetric → computeFitRange 를 이미 구동했으므로
        // Tier 3 캐시에서 그 산출 결과를 직접 관측한다 (computeFitRange 자체는 private).
        val metric = engine.getBoundaryMetric(page.id)
        assertThat(metric).isNotNull()
        assertThat(metric!!.lastFitParaIndex).isEqualTo(0)
        assertThat(metric.lastFitCharInPara).isEqualTo(0)
    }
}
