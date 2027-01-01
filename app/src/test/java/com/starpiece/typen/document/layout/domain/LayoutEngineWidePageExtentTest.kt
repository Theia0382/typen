package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.ILineBreaker

/**
 * T27·T28 — wide 페이지가 줄바꿈 폭(contentArea)과 페이지 분할 높이(EphemeralPage chain 길이)
 * 양쪽에 정합함을 가드한다(AC1 1차 축 자동 오라클). [LayoutEngineImpl.computeContentArea] 는
 * `pageSettings.pageSize` 실효 치수 원값만 소비하므로(`:261-268` — swap 없음) Stage 1 이후
 * 코드 무수정으로 이미 참이며, 본 파일은 그 사실을 회귀 봉인한다.
 *
 * 오라클은 전부 수기 산출 독립 리터럴이며 [LayoutEngineImpl] 산식을 재유도하지 않는다.
 * `LayoutEngineV2Fixtures.kt` 는 무수정(P21 — 268 append 접점) — wide fixture 는 본 파일 안
 * 지역 헬퍼로 둔다.
 *
 * # 본 파일 외
 *
 * portrait 단일 폭 케이스는 기존 `LayoutEngineImplLayoutTest`·`LayoutEngineImplAutoCreationTest`
 * 소관 — 본 파일은 wide·이종 폭 조합만 다룬다(중복 방지).
 */
class LayoutEngineWidePageExtentTest {

    // =============================================================
    // T27 — wide contentArea (줄바꿈 폭 축)
    // =============================================================

    /**
     * wide A4(width > height) + 40mm 여백 → contentArea = (1,440,000, 1,440,000, 9,252,000,
     * 6,120,000). 대조로 세로 A4 → (1,440,000, 1,440,000, 6,120,000, 9,252,000) — 두 값이
     * 폭·높이에서 서로 전치임을 교차 단언한다.
     *
     * 손 산출: wide A4 widthEmu 10,692,000 − marginRight 1,440,000 = 9,252,000 /
     * heightEmu 7,560,000 − marginBottom 1,440,000 = 6,120,000.
     */
    @Test
    fun computeContentArea_wideA4_yieldsTransposedRectRelativeToPortrait() {
        val engine = newEngine()
        val widePageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)),
            margins = PageMargins.DEFAULT_40MM
        )
        val portraitPageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)),
            margins = PageMargins.DEFAULT_40MM
        )

        val wideContentArea = engine.computeContentArea(widePageSettings)
        val portraitContentArea = engine.computeContentArea(portraitPageSettings)

        assertThat(wideContentArea).isEqualTo(
            RectEMU(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(9_252_000L), bottom = Emu(6_120_000L))
        )
        assertThat(portraitContentArea).isEqualTo(
            RectEMU(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(6_120_000L), bottom = Emu(9_252_000L))
        )
        // 교차 단언 — 두 contentArea 는 폭·높이가 서로 전치된 값이다.
        assertThat(wideContentArea.width).isEqualTo(portraitContentArea.height)
        assertThat(wideContentArea.height).isEqualTo(portraitContentArea.width)
    }

    // =============================================================
    // T28 — wide 페이지 분할 높이 (EphemeralPage chain 길이 축)
    // =============================================================

    /**
     * 같은 7개 문단 집합을 세로 A4(40mm 여백, contentHeight 7,812,000) 와 wide A4(contentHeight
     * 4,680,000) 에 각각 흘려 EphemeralPage chain 길이가 갈리는 것을 단언한다
     * ([LayoutEngineImplAutoCreationTest] `multiple paragraphs overflow yields cascading
     * EphemeralPage chain` 형태). [MockSingleLineBreaker] 는 `contentWidthEmu` 를 보지 않고
     * 항상 문단당 1 line·고정 높이를 내므로(`LayoutEngineV2Fixtures.kt:524-552`), 두 케이스의
     * 페이지당 수용 문단 수 차이는 순수하게 **높이 축**(contentArea.height)에서만 발생한다 —
     * 폭 축 변화(D9=A, Stage 14)와는 무관한 별개 관측이다.
     *
     * 손 산출(singleLineHeight = 2,000,000): 세로 A4 contentHeight = 7,812,000 →
     * floor(7,812,000 / 2,000,000) = 3 문단/페이지 → 7 문단 = 3+3+1 → 페이지 3 개(N).
     * wide A4 contentHeight = 4,680,000 → floor(4,680,000 / 2,000,000) = 2 문단/페이지 →
     * 7 문단 = 2+2+2+1 → 페이지 4 개(M). M(4) > N(3).
     */
    @Test
    fun layoutDocument_wideA4_yieldsLongerEphemeralPageChainThanPortrait() {
        val engine = newEngine(lineBreaker = MockSingleLineBreaker(singleLineHeight = 2_000_000L))
        val paragraphs = (1..7).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }

        val portraitSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)),
            margins = PageMargins.DEFAULT_40MM
        )
        val wideSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)),
            margins = PageMargins.DEFAULT_40MM
        )
        val portraitPage = LayoutEngineV2Fixtures.permanentPage(pageSettings = portraitSettings, paragraphs = paragraphs)
        val widePage = LayoutEngineV2Fixtures.permanentPage(pageSettings = wideSettings, paragraphs = paragraphs)

        val portraitResult = engine.layoutDocument(LayoutEngineV2Fixtures.document(pages = listOf(portraitPage)))
        val wideResult = engine.layoutDocument(LayoutEngineV2Fixtures.document(pages = listOf(widePage)))

        assertThat(portraitResult.pages).hasSize(3)
        assertThat(wideResult.pages).hasSize(4)
        assertThat(wideResult.pages.size).isGreaterThan(portraitResult.pages.size)
        val portraitPermanent = portraitResult.pages[0] as PermanentPage
        val widePermanent = wideResult.pages[0] as PermanentPage
        assertThat(portraitPermanent.ephemeralPageIds).hasSize(2)
        assertThat(widePermanent.ephemeralPageIds).hasSize(3)
    }

    private fun newEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(),
        cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = cacheConfig,
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )
}
