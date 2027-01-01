package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.VerticalDirection
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.platform.logging.api.identityHex
import com.starpiece.typen.platform.logging.api.testing.RecordingLogger
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.ILineBreaker

/**
 * `LayoutEngineImpl.resolveVerticalNeighbor` 의 관측 좌석(AC13 ⑶) — 후보 확정
 * (`reconcileCharOffsetWithDisplayPage` 직후) 의 `logger.debug` 채록을 검증한다.
 *
 * 조립은 `LayoutEngineImplVerticalNeighborTest` 의 ⓐ·ⓔ 케이스와 같은 문서 형상 — "ABCDEFGHIJK"
 * (11자) 를 4/4/3 3-line 으로 나눈 단일 문단 단일 페이지, margins 0(page-local = contentArea-
 * local), W = 1,000 EMU/글자. 판정 리터럴(charOffset 9 등)은 그 파일이 이미 확정한 값이다 —
 * 이 파일의 판정 하중은 채록 유무·형식·`resolved`/`reconciled` 필드와 실 반환값의 일치에 있다.
 *
 * # RED 청구 없음
 *
 * 채록은 이 Stage 의 신설물이다 — 코드 변경 전 pre-fix RED 개념이 없다(신 동작 봉인).
 */
class LayoutEngineImplVerticalNeighborObservabilityTest {

    private fun newEngine(breaker: ILineBreaker, logger: Logger): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        logger = logger,
        formulaFonts = TestFormulaFonts
    )

    private fun zeroMarginSettings(heightEmu: Long = 400_000L, widthEmu: Long = 400_000L): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(widthEmu), heightEmu = Emu(heightEmu)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    /** "ABCDEFGHIJK"(11자) 를 4/4/3 3-line 으로 나눈 단일 문단 단일 페이지 문서. */
    private fun elevenCharThreeLineDocument(breaker: RegistryLineBreaker): Pair<Document, Paragraph> {
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return document to para
    }

    @Test
    fun `T-13f - Down with a neighbor logs one VerticalNeighbor entry matching the returned value`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val logger = RecordingLogger()
        val engine = newEngine(breaker, logger)

        val neighbor = engine.resolveVerticalNeighbor(
            document, para.id, 5, CursorAffinity.Downstream, VerticalDirection.Down, Emu(1_000L)
        )

        assertThat(neighbor).isNotNull()
        assertThat(neighbor!!.lineIndex).isEqualTo(2)
        assertThat(neighbor.charOffset).isEqualTo(9)
        assertThat(logger.debugs).hasSize(1)
        val call = logger.debugs.single()
        assertThat(call.tag).isEqualTo("LayoutEngineImpl")
        assertThat(call.message).isEqualTo(
            "VerticalNeighbor dir=Down from=(p=${para.id.raw.take(8)},off=5,aff=Downstream) " +
                "candidate=(page=${document.pages.first().id.raw.take(8)},para=0,line=${neighbor.lineIndex}) " +
                "resolved=${neighbor.charOffset} reconciled=${neighbor.charOffset} " +
                "aff=${neighbor.affinity} engine=${identityHex(engine)}"
        )
    }

    @Test
    fun `T-13f - Down past the last line at the document end records nothing`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val logger = RecordingLogger()
        val engine = newEngine(breaker, logger)

        val neighbor = engine.resolveVerticalNeighbor(
            document, para.id, 10, CursorAffinity.Downstream, VerticalDirection.Down, Emu(0L)
        )

        assertThat(neighbor).isNull()
        assertThat(logger.debugs).isEmpty()
    }

    /**
     * `resolved`/`reconciled` 두 필드가 실제로 다른 값을 찍는 형상 — `LayoutEngineImplVerticalNeighborTest`
     * AC7b 와 같은 조립(이음매 비말단 경계 char 5, `[5,4]`). goal X 0 은 line 1 시작(offset 5)으로
     * 먼저 풀리지만(`resolved`), 그 line 이 middleChild 구조 귀속과 불일치해
     * `reconcileCharOffsetWithDisplayPage` 가 lastChild 의 raw 구간으로 7 까지 보정한다
     * (`reconciled`). 두 필드가 항상 같은 값을 두 번 찍어도 GREEN 인 위 `T-13f - Down with a
     * neighbor logs one VerticalNeighbor entry matching the returned value` 의 사각을 메운다.
     */
    @Test
    fun `T-13f - a seam correction logs a resolved offset distinct from the reconciled one`() {
        var capturedBreakerB: ILineBreaker? = null
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(2) { 50_000L }, charSplits = listOf(5, 4)) },
            breakerBDecorator = { breaker -> capturedBreakerB = breaker; breaker }
        )
        val logger = RecordingLogger()
        val engine = newEngine(capturedBreakerB!!, logger)

        val neighbor = engine.resolveVerticalNeighbor(
            chain.document, chain.p2.id, 0, CursorAffinity.Downstream, VerticalDirection.Down, Emu(0L)
        )

        assertThat(neighbor).isNotNull()
        assertThat(neighbor!!.lineIndex).isEqualTo(1)
        assertThat(neighbor.charOffset).isEqualTo(7)
        assertThat(logger.debugs).hasSize(1)
        val message = logger.debugs.single().message
        assertThat(message).contains("resolved=5 reconciled=7")
    }
}
