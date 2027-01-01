package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.TextMeasurement
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.assertDisplayConservation
import com.starpiece.typen.document.layout.domain.testing.cachedBoundaryMetric
import com.starpiece.typen.document.layout.domain.testing.createFormatSensitiveMockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.TextFormatPatch
import org.junit.Test
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 표시 경계 보존(I-LE3) — 부모↔첫 자식 이음매 연속성 가드. 회귀 가드(pre-fix 도 GREEN) —
 * [assertDisplayConservation] 은 시드 A pre-fix 에서도 성립하는 명제만 검사하므로, 이 클래스의
 * 두 시나리오는 RED 를 청구하지 않는다(AC1-a 의 리터럴 오라클만 RED 를 청구한다).
 *
 * - **T2** (시드 C) — `RegistryLineBreaker` 로 char-level 분할 경계를 직접 심어 실
 *   [LayoutEngineImpl.layoutDocument] 를 구동한 정적 chain 의 이음매를 검사한다.
 * - **T2b** — `LineBreaker` + [createFormatSensitiveMockTextMeasurement] 로 실
 *   [EditorEngineImpl.execute] 서식 변경 dispatch 가 이음매를 실제로 움직인 뒤에도 보존이
 *   유지됨을 검사한다. 비공허성 선행 단언(이음매가 실제로 이동했는가)이 성립하지 않으면 이
 *   축은 공허하게 GREEN 이 되므로, 먼저 그 이동 자체를 단정한다.
 *
 * 두 시나리오 모두 합성 격자(`RegistryLineBreaker` / fontSize 비례 mock) 위의 구조 가드이며,
 * 실기기 문자 미표시 증상의 재현이 아니다(실기기 축은 AC5 ⓑ 소관).
 */
class LayoutEngineImplSeamConservationGuardTest {

    private fun newEngine(
        breaker: ILineBreaker,
        textMeasurement: TextMeasurement = MockTextMeasurement()
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = textMeasurement,
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /**
     * 시드 C — p0·p1·p2 각 3 line `[50k,50k,50k]` `charSplits [2,2,2]`,
     * `smallPageSettings(heightEmu = 200_000)`. 손계산(부모 fit `(1, 2)`): p0 3 line(150,000) +
     * p1 line0(50,000) = 200,000 = 페이지 예산 정확히 소진 → 부모는 p1 을 line0 까지만(char 2)
     * 표시하고 첫 자식은 p1 line1 부터 시작한다(char-level 분할, 정렬 경계 아님).
     */
    @Test
    fun `T2 seed C — parent-first child seam stays line-continuous under a real engine`() {
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AABBCC")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "DDEEFF")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "GGHHII")
        val threeLineSplit = { p: Paragraph ->
            segmentedLineLayout(p, List(3) { 50_000L }, charSplits = listOf(2, 2, 2))
        }
        breaker.register(p0, threeLineSplit(p0))
        breaker.register(p1, threeLineSplit(p1))
        breaker.register(p2, threeLineSplit(p2))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1, p2))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val result = engine.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.isNotEmpty()) {
            "fixture precondition: 자식 chain 이 형성돼야 한다 — 실제 ${parent.ephemeralPageIds.size}"
        }
        val firstChild = result.pages.first { it.id == parent.ephemeralPageIds.first() } as EphemeralPage

        // 선행 단언 — 첫 자식이 char-level 분할(문단 중간)에서 시작한다(정렬 경계가 아니다).
        assertWithMessage("fixture precondition: 첫 자식은 char-level 분할이어야 한다")
            .that(firstChild.flowRange.startCharInPara).isGreaterThan(0)

        // 손계산 pin — 위 KDoc 산식의 실제 관측(부모 fit `(1, 2)`).
        val metric = engine.cachedBoundaryMetric(parent.id)
        assertWithMessage("fixture precondition: 부모 boundary metric 이 캐시돼 있어야 한다")
            .that(metric).isNotNull()
        assertWithMessage("fixture precondition: 부모 boundary 는 (1, 2) 여야 한다")
            .that(metric!!.lastFitParaIndex to metric.lastFitCharInPara).isEqualTo(1 to 2)
        assertWithMessage("fixture precondition: 첫 자식은 (1, 2) 에서 시작해야 한다")
            .that(firstChild.flowRange.startParaIndex to firstChild.flowRange.startCharInPara)
            .isEqualTo(1 to 2)

        // 손계산 pin — 부모는 p0 전체(line 0..2) + p1 line0(0..0) 만 표시한다.
        val parentSlice = engine.computePageTextSlice(result, parent.id)
        assertWithMessage("fixture precondition: 부모 슬라이스가 null 이 아니어야 한다")
            .that(parentSlice).isNotNull()
        assertWithMessage("손계산 pin — 부모 슬라이스가 예상 문단별 line 범위와 달라졌다")
            .that(parentSlice!!.entries.map { it.paraIndex to it.visibleLines })
            .isEqualTo(listOf(0 to 0..2, 1 to 0..0))

        // 손계산 pin — 첫 자식은 p1 line1..2 + p2 line0..1 을 표시한다.
        val firstChildSlice = engine.computePageTextSlice(result, firstChild.id)
        assertWithMessage("fixture precondition: 첫 자식 슬라이스가 null 이 아니어야 한다")
            .that(firstChildSlice).isNotNull()
        assertWithMessage("손계산 pin — 첫 자식 슬라이스가 예상 문단별 line 범위와 달라졌다")
            .that(firstChildSlice!!.entries.map { it.paraIndex to it.visibleLines })
            .isEqualTo(listOf(1 to 1..2, 2 to 0..1))

        assertDisplayConservation(engine, result, parent)
    }

    /**
     * 서식 변경이 실제로 fit 경계를 움직인 뒤에도 보존이 유지되는지 검사한다.
     *
     * 픽스처: `smallPageSettings(widthEmu = 300_000, heightEmu = 550_000)`, p0="AB"(2자, 항상
     * 1 line), p1="CDEFGHIJKLMN"(12자). [createFormatSensitiveMockTextMeasurement] 의 글자당
     * 폭 = `fontSize * 4,000L` EMU.
     *
     * - 기본 fontSize(22)에서 글자당 88,000 EMU → line 당 3자(`300,000 / 88,000 = 3`), p1 은
     *   4 line(각 167,640 EMU). 부모 fit: p0(167,640) + p1 line0(167,640) + line1(167,640) =
     *   502,920 ≤ 550,000, line2 를 더하면 670,560 > 550,000 → 부모 boundary `(1, 6)`
     *   (`endCharOffset(line1) = 6`).
     * - p1 전체(0..12)에 `fontSize = 33` patch 적용 후 글자당 132,000 EMU → line 당 2자
     *   (`300,000 / 132,000 = 2`), line 높이 251,460 EMU. 새 부모 fit: p0(167,640) +
     *   p1 line0(251,460) = 419,100 ≤ 550,000, line1 을 더하면 670,560 > 550,000 → 새 부모
     *   boundary `(1, 2)`.
     *
     * `(1, 6)` → `(1, 2)` 로 boundary 가 실제로 이동한다 — 비공허성 선행 단언이 이를 값으로
     * 확인한다.
     */
    @Test
    fun `T2b a format change dispatch shifts the seam and conservation still holds`() {
        val textMeasurement = createFormatSensitiveMockTextMeasurement()
        val breaker = LineBreaker(textMeasurement, TestFormulaFonts)
        val engine = newEngine(breaker, textMeasurement)
        val editorEngine = EditorEngineImpl(engine, pageTranslation = DefaultElementPageTranslation())

        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AB")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "CDEFGHIJKLMN")
        val settings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 300_000L, heightEmu = 550_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val laidOut = engine.layoutDocument(doc)
        val parentBefore = laidOut.pages.first { it.id == page.id } as PermanentPage
        require(parentBefore.ephemeralPageIds.isNotEmpty()) {
            "fixture precondition: 자식 chain 이 형성돼야 한다"
        }
        val firstChildBefore = laidOut.pages
            .first { it.id == parentBefore.ephemeralPageIds.first() } as EphemeralPage
        val metricBefore = engine.cachedBoundaryMetric(parentBefore.id)
        assertWithMessage("fixture precondition: 부모 boundary metric 이 캐시돼 있어야 한다")
            .that(metricBefore).isNotNull()
        val preTuple = metricBefore!!.lastFitParaIndex to metricBefore.lastFitCharInPara
        val preChildStart = firstChildBefore.flowRange.startParaIndex to firstChildBefore.flowRange.startCharInPara
        // 손계산 pin — 위 KDoc 산식의 실제 관측.
        assertWithMessage("fixture precondition: 서식 변경 전 부모 boundary 는 (1, 6) 이어야 한다")
            .that(preTuple).isEqualTo(1 to 6)

        val parentSliceBefore = engine.computePageTextSlice(laidOut, parentBefore.id)
        assertWithMessage("fixture precondition: 서식 변경 전 부모 슬라이스가 null 이 아니어야 한다")
            .that(parentSliceBefore).isNotNull()
        val p1EntryBefore = parentSliceBefore!!.entries.first { it.paraIndex == 1 }
        assertWithMessage("손계산 pin — 서식 변경 전 p1 은 line 0..1 을 표시해야 한다")
            .that(p1EntryBefore.visibleLines).isEqualTo(0..1)

        val p1TextLength = p1.runs.sumOf { it.text.length }
        val selection = Selection(
            anchor = Cursor(p1.id, 0),
            focus = Cursor(p1.id, p1TextLength)
        )
        val result = editorEngine.execute(
            document = laidOut,
            cursor = Cursor(p1.id, 0),
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(fontSize = 33))
        )
        assertWithMessage("dispatch 는 실제로 반영돼야 한다 — NoOp 이면 픽스처가 잘못됐다")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val parentAfter = result.document.pages.first { it.id == page.id } as PermanentPage
        require(parentAfter.ephemeralPageIds.isNotEmpty()) {
            "fixture precondition: dispatch 후에도 자식 chain 이 남아 있어야 한다"
        }
        val firstChildAfter = result.document.pages
            .first { it.id == parentAfter.ephemeralPageIds.first() } as EphemeralPage
        val metricAfter = engine.cachedBoundaryMetric(parentAfter.id)
        assertWithMessage("fixture precondition: dispatch 후 부모 boundary metric 이 캐시돼 있어야 한다")
            .that(metricAfter).isNotNull()
        val postTuple = metricAfter!!.lastFitParaIndex to metricAfter.lastFitCharInPara
        val postChildStart = firstChildAfter.flowRange.startParaIndex to firstChildAfter.flowRange.startCharInPara

        // 비공허성 선행 단언(한정) — 부모 metric 또는 첫 자식 flowRange 시작 중 적어도 하나가
        // dispatch 전후로 실제 이동했을 때만 아래 보존 검사가 이음매 이동을 겨냥한다.
        assertWithMessage(
            "서식 변경이 이음매를 전혀 움직이지 않았다 — pre=$preTuple/$preChildStart " +
                "post=$postTuple/$postChildStart"
        ).that(preTuple != postTuple || preChildStart != postChildStart).isTrue()
        // 손계산 pin — 위 KDoc 산식의 실제 관측.
        assertWithMessage("fixture precondition: 서식 변경 후 부모 boundary 는 (1, 2) 여야 한다")
            .that(postTuple).isEqualTo(1 to 2)

        val parentSliceAfter = engine.computePageTextSlice(result.document, parentAfter.id)
        assertWithMessage("fixture precondition: 서식 변경 후 부모 슬라이스가 null 이 아니어야 한다")
            .that(parentSliceAfter).isNotNull()
        val p1EntryAfter = parentSliceAfter!!.entries.first { it.paraIndex == 1 }
        assertWithMessage("손계산 pin — 서식 변경 후 p1 은 line 0..0 을 표시해야 한다")
            .that(p1EntryAfter.visibleLines).isEqualTo(0..0)

        assertDisplayConservation(engine, result.document, parentAfter)
    }
}
