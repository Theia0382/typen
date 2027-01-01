package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.platform.logging.api.testing.RecordingLogger
import org.junit.Test
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.ILineBreaker

/**
 * 격자 불일치 방어 arm — 정규화 격자(소유 PermanentPage)와 소비 시점 렌더 격자(표시 Page)가
 * 어긋난 문서에서 `resolveCaretPosition` · `locateVisualLine` 이 **조용히 흡수하지 않고**
 * warning 1건을 남긴 뒤 Downstream 질의로 결정론적으로 수렴하는지를 직접 pin 한다(ADR-0107).
 *
 * # 도달 조건 — 폭에 반응하는 breaker 가 필요한 이유
 *
 * 자식 `EphemeralPage.pageSettings` 는 부모 사본(I-EP2)이므로 정상 문서에서는 두 격자가 같고
 * 이 arm 은 도달 불가다. 저장소의 기존 Mock breaker 는 전부 `contentWidthEmu` 를 무시하므로
 * 폭만 달리 준 문서로도 격자가 갈라지지 않는다 — 그래서 이 파일은 `contentWidthEmu` 에
 * 반응하는 [WidthDivergentLineBreaker] 를 두고 자식의 폭을 부모와 다르게 손조립해 I-EP2 가
 * 깨진 문서를 만든다(실 `LineBreaker` 는 폭에 반응하므로 이 반응 자체는 현실적이다).
 *
 * # 픽스처 — "AAAABBBBCCCCDDDD" 16자
 *
 * - 부모 폭 1,000,000 → 격자 `[4, 8, 12, 16]`(4 줄 × 4자, 줄 높이 50,000). 부모 높이 50,000 이라
 *   line 0 만 fit → `lastFitCharInPara = 4`.
 * - 자식 폭 500,000 → 격자 `[6, 11, 16]`(6/5/5자). 자식 `flowRange` 는 char `[4, 16)`.
 * - 질의 offset 8 은 **부모 격자에서만** 비말단 줄 끝(line 1 의 `endCharOffset`)이고 자식
 *   격자에서는 line 1 내부다 — 정규화는 Upstream 을 내지만 렌더 격자가 그 자리를 모른다.
 *
 * # 무차별 RED 방지
 *
 * 세 번째 leg 은 자식 폭을 부모와 같게 준 **정상** 문서로, 같은 질의가 warning 을 하나도 남기지
 * 않으면서 축이 실제로 살아 있음(Upstream 과 Downstream 의 caret 이 다름)을 함께 단언한다 —
 * 방어 arm 이 상시 발화하거나 축이 죽어 있으면 이 leg 이 먼저 깨진다.
 */
class LayoutEngineImplGridDivergenceDefenseTest {

    private companion object {
        const val TEXT = "AAAABBBBCCCCDDDD"
        const val OWNER_WIDTH_EMU = 1_000_000L
        const val DIVERGENT_CHILD_WIDTH_EMU = 500_000L
        const val LINE_HEIGHT_EMU = 50_000L
        const val DIVERGENCE_WARNING_PREFIX = "caret grid divergence"
    }

    /**
     * `contentWidthEmu` 에 반응하는 테스트 전용 breaker — [ownerWidthEmu] 로 물으면
     * [ownerCharSplits], 그 밖의 폭으로 물으면 [divergentCharSplits] 격자를 낸다.
     */
    private class WidthDivergentLineBreaker(
        private val ownerWidthEmu: Long,
        private val ownerCharSplits: List<Int>,
        private val divergentCharSplits: List<Int>
    ) : ILineBreaker {
        override fun calculateLineLayout(
            paragraph: Paragraph,
            contentWidthEmu: Emu
        ): ParagraphLineLayout {
            val splits = if (contentWidthEmu.value == ownerWidthEmu) ownerCharSplits else divergentCharSplits
            return segmentedLineLayout(paragraph, List(splits.size) { LINE_HEIGHT_EMU }, charSplits = splits)
        }
    }

    private class Fixture(
        val document: Document,
        val engine: LayoutEngineImpl,
        val logger: RecordingLogger,
        val paragraph: Paragraph,
        val parent: PermanentPage,
        val child: EphemeralPage
    )

    private fun pageSettings(widthEmu: Long, heightEmu: Long): PageSettings =
        LayoutEngineV2Fixtures.smallPageSettings(widthEmu = widthEmu, heightEmu = heightEmu)

    /**
     * @param childWidthEmu 자식 [EphemeralPage] 의 폭 — 부모와 다르게 주면 격자가 갈라진다.
     */
    private fun buildFixture(childWidthEmu: Long): Fixture {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = TEXT)
        val breaker = WidthDivergentLineBreaker(
            ownerWidthEmu = OWNER_WIDTH_EMU,
            ownerCharSplits = listOf(4, 4, 4, 4),
            divergentCharSplits = listOf(6, 5, 5)
        )
        val childId = PageId.generate()
        val parent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = pageSettings(OWNER_WIDTH_EMU, LINE_HEIGHT_EMU),
            paragraphs = listOf(paragraph),
            ephemeralPageIds = listOf(childId)
        )
        val child = EphemeralPage(
            id = childId,
            pageSettings = pageSettings(childWidthEmu, 1_000_000L),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 4, endParaIndex = 0, endCharInPara = 16)
        )
        val logger = RecordingLogger()
        return Fixture(
            document = LayoutEngineV2Fixtures.document(pages = listOf(parent, child)),
            engine = LayoutEngineImpl(
                textMeasurement = MockTextMeasurement(),
                lineBreaker = breaker,
                cacheConfig = LayoutCacheConfig.default(),
                logger = logger,
                formulaFonts = TestFormulaFonts
            ),
            logger = logger,
            paragraph = paragraph,
            parent = parent,
            child = child
        )
    }

    private fun RecordingLogger.divergenceWarningCount(): Int =
        warnings.count { it.message.startsWith(DIVERGENCE_WARNING_PREFIX) }

    /**
     * 발산 문서에서 `resolveCaretPosition(Upstream)` 은 warning 1건을 남기고 Downstream 질의와
     * **같은** 페이지·좌표로 수렴한다.
     *
     * 자식 격자 `[6, 11, 16]` 에서 offset 8 은 line 1(char `[6, 11)`) 안이고, 자식 슬라이스는
     * `findLineBoundaryIndex(4) = 0` 부터 표시하므로 line 1 의 top 은 앞선 line 0 높이 50,000,
     * caret X 는 line 1 안 2자 = 2,000 이다(수기 유도 — 산출 재호출 없음).
     */
    @Test
    fun `resolveCaretPosition warns once and converges to the Downstream answer when the render grid diverges`() {
        val f = buildFixture(childWidthEmu = DIVERGENT_CHILD_WIDTH_EMU)

        val upstream = f.engine.resolveCaretPosition(
            f.document, f.paragraph.id, charOffset = 8, affinity = CursorAffinity.Upstream
        )

        assertThat(f.logger.divergenceWarningCount()).isEqualTo(1)
        assertThat(upstream).isNotNull()
        assertThat(upstream!!.pageId).isEqualTo(f.child.id)
        assertThat(upstream.rect.top).isEqualTo(Emu(50_000L))
        assertThat(upstream.rect.left).isEqualTo(Emu(2_000L))

        // 같은 질의를 Downstream 으로 물으면 방어 arm 이 발동하지 않고(warning 증가 0) 결과가 동일.
        val downstream = f.engine.resolveCaretPosition(
            f.document, f.paragraph.id, charOffset = 8, affinity = CursorAffinity.Downstream
        )
        assertThat(f.logger.divergenceWarningCount()).isEqualTo(1)
        assertThat(downstream).isNotNull()
        assertThat(downstream!!.pageId).isEqualTo(upstream.pageId)
        assertThat(downstream.rect).isEqualTo(upstream.rect)
    }

    /**
     * 같은 발산 문서에서 `locateVisualLine(Upstream)` 도 같은 방어를 수행한다 — warning 1건 +
     * Downstream 과 동일한 라인 사실.
     */
    @Test
    fun `locateVisualLine warns once and converges to the Downstream answer when the render grid diverges`() {
        val f = buildFixture(childWidthEmu = DIVERGENT_CHILD_WIDTH_EMU)

        val upstream = f.engine.locateVisualLine(
            f.document, f.paragraph.id, charOffset = 8, affinity = CursorAffinity.Upstream
        )

        assertThat(f.logger.divergenceWarningCount()).isEqualTo(1)
        assertThat(upstream).isNotNull()
        assertThat(upstream!!.lineIndex).isEqualTo(1)
        assertThat(upstream.lineStartCharOffset).isEqualTo(6)
        assertThat(upstream.lineEndCaretOffset).isEqualTo(11)
        assertThat(upstream.xInContent.value).isEqualTo(2_000L)

        val downstream = f.engine.locateVisualLine(
            f.document, f.paragraph.id, charOffset = 8, affinity = CursorAffinity.Downstream
        )
        assertThat(f.logger.divergenceWarningCount()).isEqualTo(1)
        assertThat(downstream).isEqualTo(upstream)
    }

    /**
     * 안전 대조 leg — 자식 폭을 부모와 같게 준 정상 문서(I-EP2 성립)에서는 같은 질의가 warning 을
     * 하나도 남기지 않고, 축이 실제로 살아 있어 Upstream 과 Downstream 의 caret 이 갈린다.
     *
     * 부모 격자 `[4, 8, 12, 16]` 을 자식도 그대로 쓰므로 자식 슬라이스는
     * `findLineBoundaryIndex(4) = 1` 부터 표시한다 — offset 8 을 Upstream 으로 물으면 자식의 첫
     * 표시 줄(line 1) 끝(x = 4,000, top = 0), Downstream 으로 물으면 그 다음 줄(line 2) 첫머리
     * (x = 0, top = 50,000)다.
     */
    @Test
    fun `resolveCaretPosition does not warn and keeps the axis live when parent and child grids agree`() {
        val f = buildFixture(childWidthEmu = OWNER_WIDTH_EMU)

        val upstream = f.engine.resolveCaretPosition(
            f.document, f.paragraph.id, charOffset = 8, affinity = CursorAffinity.Upstream
        )
        val downstream = f.engine.resolveCaretPosition(
            f.document, f.paragraph.id, charOffset = 8, affinity = CursorAffinity.Downstream
        )

        assertThat(f.logger.divergenceWarningCount()).isEqualTo(0)
        assertThat(upstream).isNotNull()
        assertThat(upstream!!.pageId).isEqualTo(f.child.id)
        assertThat(upstream.rect.left).isEqualTo(Emu(4_000L))
        assertThat(upstream.rect.top).isEqualTo(Emu(0L))
        assertThat(downstream).isNotNull()
        assertThat(downstream!!.pageId).isEqualTo(f.child.id)
        assertThat(downstream.rect.left).isEqualTo(Emu(0L))
        assertThat(downstream.rect.top).isEqualTo(Emu(50_000L))
    }
}
