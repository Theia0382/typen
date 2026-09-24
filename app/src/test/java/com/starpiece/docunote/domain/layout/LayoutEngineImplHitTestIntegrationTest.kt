package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageElement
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
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult
import org.junit.Test

/**
 *    — `LayoutEngine.hitTestText` 통합 검증 테스트.
 *
 * # 본 테스트의  영역 정합 (-22 = B + -19 = B)
 *
 * 본 테스트는   의 ** 차단 해제** 와 **interface default body fallback 정책**
 * 을 통합 검증하는 영역입니다. 기존 `LayoutEngineImplHitTestTest.kt` (C1 ~ C12) 가 hit test
 * 알고리즘의 단위 정합을 검증하는 반면, 본 테스트는:
 *
 * 1. **production [LayoutEngineImpl] 의 NotImplementedError 차단 해제 검증** (acceptance criterion #6)
 *    —  (tap → cursor placement chain) 진입 조건의 정합 (`hitTestText` 호출 → 결과
 *    또는 null 반환, NotImplementedError throw 0).
 *
 * 2. **interface default body fallback 정책 검증** (-19 = B 정합 + -13 = A 정합)
 *    — anonymous [LayoutEngine] subclass (override 누락) 가 production runtime 에 등장 0 임을
 *    가정하지만, 본 테스트는 default body 가 null 반환임을 명시 검증 ( 의 R1 결정 정합).
 *
 * 3. **end-to-end 통합 시나리오** — EphemeralPage chain + margins 적용 PermanentPage + 다단
 *    paragraph 의 hit test 정합 (단위 테스트의 단순 시나리오를 넘는 통합 영역).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [com.starpiece.docunote.domain.layout.ITextMeasurement]
 * / Mock [com.starpiece.docunote.domain.layout.ILineBreaker] 만 사용 (Robolectric 회피
 * 의 R2 정합).
 *
 * # 본 테스트의 매트릭스
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | I1 | `hitTestText` end-to-end happy path (PermanentPage + margins 적용) | TextHitResult non-null + paragraph 정합 |
 * | I2 | `hitTestText` 빈 영역 hit → null (-13 = A 정합) | margins 위 영역 bounds-out reject |
 * | I3 | `hitTestText` NotImplementedError throw 0 ( 차단 해제) | LayoutEngineImpl 호출 — Throwable 미발생 |
 * | I4 | `hitTestText` EphemeralPage hit (chain 구성된 통합 시나리오) | entry.paraIndex 보정 + parent reference |
 * | I5 | interface default body — `hitTestText` null fallback (-19 = B) | anonymous override 누락 → null |
 * | I6 | interface default body — `resolveCaretPosition` null fallback | nullable query default = null |
 * | I7 | interface default body — `resolveSelectionBounds` emptyList fallback | List return default = emptyList |
 * | I8 | interface default body — `hitTestOverlay` null fallback | nullable query default = null |
 * | I9 | `hitTestText` 호출 전후 비-hit 영역 → null ( 차단 해제 추가 검증) | 모든 분기 null 정합 |
 *
 * #  흡수 영역 명시 (-17 = A)
 *
 * 본 테스트는  의 잔여 작업 (interface default body KDoc 강화 + 단위 테스트 통합
 * 검증) 을 본  안 흡수 —  별도 jira issue 발급 0 (-17 = A 정합).
 */
class LayoutEngineImplHitTestIntegrationTest {

    // =============================================================
    // Helper: 엔진 / fixture 생성
    // =============================================================

    private fun newProductionEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun runWith(text: String): Run = Run(
        id = RunId.generate(),
        text = text,
        format = TextFormat()
    )

    private fun paragraphWith(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(runWith(text))
    )

    /**
     * 통합 테스트용 표준 PageSettings — A4-ish 표준 비율 + 적당한 margins (1,000,000 EMU =
     * 1 inch — top/left/right/bottom 동일).
     *
     * - pageSize : 8,000,000 × 12,000,000 EMU (≈ 8.75" × 13.1")
     * - margins : 1,000,000 EMU (≈ 1") all sides
     * - contentArea : (1_000_000, 1_000_000) ~ (7_000_000, 11_000_000)
     */
    private fun standardPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 8_000_000L, heightEmu = 12_000_000L),
        margins = PageMargins(
            top = 1_000_000L,
            right = 1_000_000L,
            bottom = 1_000_000L,
            left = 1_000_000L
        )
    )

    /**
     * minimal margins PageSettings — bounds 검사 단순화용 (margins = 0 → contentArea = pageSize).
     */
    private fun zeroMarginPageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    // =============================================================
    // I1 — `hitTestText` end-to-end happy path (PermanentPage + margins)
    // =============================================================

    @Test
    fun `production hitTestText returns non-null TextHitResult for valid hit within content area`() {
        val engine = newProductionEngine()
        val paragraphs = listOf(
            paragraphWith("Hello"),
            paragraphWith("World")
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = standardPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: contentArea (1_000_000, 1_000_000) 안 paragraph 0 의 line 0.
        // MockSingleLineBreaker 의 lineHeight = 50,000 EMU.
        // contentArea.top = margins.top = 1,000,000 → page-local Y = 1,000,000 + 25,000 = 1,025,000.
        val hitPoint = PointEMU(x = 1_001_000, y = 1_025_000)
        val result = engine.hitTestText(document, page.id, hitPoint)

        assertThat(result).isNotNull()
        assertThat(result!!.paragraphId).isEqualTo(paragraphs[0].id)
        assertThat(result.paragraphIndex).isEqualTo(0)
    }

    // =============================================================
    // I2 — `hitTestText` 빈 영역 hit → null (-13 = A 정합)
    // =============================================================

    @Test
    fun `production hitTestText returns null for hit in margin area (UDQ_ITER5-13 empty area policy)`() {
        val engine = newProductionEngine()
        val paragraphs = listOf(paragraphWith("Hello"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = standardPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // hit position: top margin 안 (Y < margins.top = 1,000,000) — -13 = A 정합.
        val hitInTopMargin = PointEMU(x = 2_000_000, y = 500_000)
        val resultTop = engine.hitTestText(document, page.id, hitInTopMargin)
        assertThat(resultTop).isNull()

        // hit position: left margin 안 (X < margins.left = 1,000,000) — -13 = A 정합.
        val hitInLeftMargin = PointEMU(x = 500_000, y = 2_000_000)
        val resultLeft = engine.hitTestText(document, page.id, hitInLeftMargin)
        assertThat(resultLeft).isNull()

        // hit position: right margin 안 (X > pageSize.width - margins.right = 7,000,000).
        val hitInRightMargin = PointEMU(x = 7_500_000, y = 2_000_000)
        val resultRight = engine.hitTestText(document, page.id, hitInRightMargin)
        assertThat(resultRight).isNull()
    }

    // =============================================================
    // I3 — `hitTestText` NotImplementedError throw 0 ( 차단 해제)
    // =============================================================

    @Test
    fun `production hitTestText does not throw NotImplementedError - R-CRIT unblocked for Stage 3`() {
        val engine = newProductionEngine()
        val paragraphs = listOf(paragraphWith("Test"))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // 다양한 좌표에서 hitTestText 호출 — NotImplementedError throw 0 검증 ( 차단 해제).
        // hit / no-hit 결과 무관 — Throwable 가 발생하지 않음을 검증.
        val coordinates = listOf(
            PointEMU(x = 0, y = 0),
            PointEMU(x = 1_000, y = 25_000),  // hit
            PointEMU(x = 5_000_000, y = 5_000_000),  // pageSize 안 — 빈 영역
            PointEMU(x = 100_000_000, y = 100_000_000),  // pageSize 밖
            PointEMU(x = -1, y = -1)  // 음수
        )

        // 각 좌표에 대해 호출 — Throwable 미발생 + 결과는 null 또는 TextHitResult.
        coordinates.forEach { point ->
            val result = engine.hitTestText(document, page.id, point)
            // result 는 null 또는 TextHitResult — 어떤 경우든 NotImplementedError throw 0.
            assertThat(result == null || result is TextHitResult).isTrue()
        }
    }

    // =============================================================
    // I4 — `hitTestText` EphemeralPage hit (chain 구성된 통합 시나리오)
    // =============================================================

    @Test
    fun `production hitTestText returns entry paraIndex-corrected result for EphemeralPage in chain`() {
        val engine = newProductionEngine()
        // 부모 PermanentPage 의 paragraphs : ["P0", "P1", "P2", "P3"].
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("P1"),
            paragraphWith("P2"),
            paragraphWith("P3")
        )
        val ephemeralPageId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        // EphemeralPage flowRange : paragraphs[2..4) — "P2", "P3".
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )

        // hit position: EphemeralPage 안 paragraph 0 ("P2") 의 line 0 가운데 (Y = 25,000).
        // 첫 entry.paraIndex = 2 → TextHitResult.paragraphIndex = 2 (entry.paraIndex 보정).
        val hitPoint = PointEMU(x = 1_000, y = 25_000)
        val result = engine.hitTestText(document, ephemeralPageId, hitPoint)

        assertThat(result).isNotNull()
        assertThat(result!!.paragraphId).isEqualTo(parentParagraphs[2].id)
        assertThat(result.paragraphIndex).isEqualTo(2)
    }

    // =============================================================
    // I5 — interface default body fallback (`hitTestText` null)
    // =============================================================

    @Test
    fun `interface default body hitTestText returns null fallback (UDQ_ITER5-19 B)`() {
        // anonymous LayoutEngine — override 0.   의 default body fallback 정책 검증.
        val anonymousEngine = object : MinimalLayoutEngine() {
            // hitTestText override 누락 — interface default body 진입.
        }
        val document = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        // 어떤 입력에 대해서도 default body 는 null 반환 (-13 = A 정합).
        val result = anonymousEngine.hitTestText(
            document = document,
            pageId = PageId.generate(),
            pointPageLocal = PointEMU(x = 100, y = 100)
        )
        assertThat(result).isNull()
    }

    // =============================================================
    // I6 — interface default body fallback (`resolveCaretPosition` null)
    // =============================================================

    @Test
    fun `interface default body resolveCaretPosition returns null fallback`() {
        val anonymousEngine = object : MinimalLayoutEngine() {}
        val document = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = anonymousEngine.resolveCaretPosition(
            document = document,
            paragraphId = ParagraphId.generate(),
            charOffset = 0,
            affinity = com.starpiece.docunote.domain.layout.model.CursorAffinity.Downstream
        )
        assertThat(result).isNull()
    }

    // =============================================================
    // I7 — interface default body fallback (`resolveSelectionBounds` emptyList)
    // =============================================================

    @Test
    fun `interface default body resolveSelectionBounds returns emptyList fallback`() {
        val anonymousEngine = object : MinimalLayoutEngine() {}
        val document = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = anonymousEngine.resolveSelectionBounds(
            document = document,
            startParagraphId = ParagraphId.generate(),
            startCharOffset = 0,
            endParagraphId = ParagraphId.generate(),
            endCharOffset = 0
        )
        assertThat(result).isEmpty()
    }

    // =============================================================
    // I8 — interface default body fallback (`hitTestOverlay` null)
    // =============================================================

    @Test
    fun `interface default body hitTestOverlay returns null fallback`() {
        val anonymousEngine = object : MinimalLayoutEngine() {}
        val document = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = anonymousEngine.hitTestOverlay(
            document = document,
            pageId = PageId.generate(),
            pointPageLocal = PointEMU(x = 100, y = 100),
            isCandidate = { true }
        )
        assertThat(result).isNull()
    }

    // =============================================================
    // I9 — `hitTestText` 모든 분기 NotImplementedError throw 0 ( 차단 해제 추가)
    // =============================================================

    @Test
    fun `production hitTestText handles all branch paths without NotImplementedError throw`() {
        val engine = newProductionEngine()

        // 분기 1 : 빈 Document — page 미발견 → null.
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )
        val resultEmpty = engine.hitTestText(
            document = emptyDocument,
            pageId = PageId.generate(),
            pointPageLocal = PointEMU(x = 100, y = 100)
        )
        assertThat(resultEmpty).isNull()  // page 미발견 — Throwable 미발생.

        // 분기 2 : EphemeralPage orphan — parent 미등록 → null.
        val orphanEphemeralId = PageId.generate()
        val orphanParent = PermanentPage(
            id = PageId.generate(),
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("X"))),
            ephemeralPageIds = emptyList()  // orphan — orphanEphemeralId 미등록.
        )
        val orphanEphemeral = EphemeralPage(
            id = orphanEphemeralId,
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 1, endCharInPara = 0
            )
        )
        val orphanDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(orphanParent, orphanEphemeral),
            metadata = null
        )
        val resultOrphan = engine.hitTestText(
            document = orphanDocument,
            pageId = orphanEphemeralId,
            pointPageLocal = PointEMU(x = 1_000, y = 25_000)
        )
        assertThat(resultOrphan).isNull()  // findParentPermanentPage null — Throwable 미발생.
    }

    // =============================================================
    // T9 — 빈 PermanentPage 라인 아래 Y 탭 → non-null hit + 커서 배치 (DOCUNOTE-256, R11)
    // =============================================================

    /**
     * DOCUNOTE-256 T9 (guard-first Step 3-1) — 빈 PermanentPage(단일 빈 paragraph)의
     * contentArea 안, 그 유일한 line 아래(paragraph 순회가 자연 종료되는 지점)를 탭하면,
     * 수리 전 `hitTestText` 는 paragraph 순회 종료 후 `return null` 로 귀결된다(증상 2 —
     * DOCUNOTE-256 Investigation §5.2). 이는 "쓸 수도 지울 수도 없는 빈 페이지" 증상의
     * hit-test 층 근본 원인이다.
     *
     * hit position: `standardPageSettings()` 의 contentArea(= (1,000,000,1,000,000) ~
     * (7,000,000,11,000,000)) 안, `MockSingleLineBreaker` 의 lineHeight(50,000 EMU)를 훨씬
     * 초과하는 Y(contentArea.top + 500,000)로 탭한다 — 빈 paragraph 의 유일한 line 아래.
     *
     * Stage 3 Step 3-2 (loop 캡처 + clamp arm, §2.3)가 적용되면 마지막 표시 line 으로
     * Y 가 clamp 되어 non-null 로 전환된다 (UDQ-1=B — contentArea 전역 적용).
     */
    @Test
    fun `T9 - production hitTestText below the only line of an empty PermanentPage returns non-null after clamp`() {
        val engine = newProductionEngine()
        val emptyParagraph = paragraphWith("")
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = standardPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(emptyParagraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // contentArea.top = 1,000,000. 빈 paragraph 의 유일한 line height = 50,000 EMU
        // (MockSingleLineBreaker) — yInContent = 500,000 은 그 아래(순회가 자연 종료되는 지점).
        val hitBelowLine = PointEMU(x = 2_000_000, y = 1_500_000)
        val result = engine.hitTestText(document, page.id, hitBelowLine)

        assertThat(result).isNotNull()
        assertThat(result!!.paragraphId).isEqualTo(emptyParagraph.id)
        assertThat(result.paragraphIndex).isEqualTo(0)
        assertThat(result.charOffset).isEqualTo(0)
    }

    // =============================================================
    // T10 — metamorphic: 텍스트 보유 단락 아래 탭 ≡ 마지막 표시 line 동일 X 직접 탭
    // (DOCUNOTE-256, UDQ-1=B — contentArea 전역)
    // =============================================================

    /**
     * DOCUNOTE-256 T10 — clamp 의 정직성을 forward 산식 재유도 없이 독립 오라클로 검증한다.
     * 텍스트를 보유한 paragraph 의 유일한 line 아래를 탭한 결과가, 그 line(= 마지막 표시
     * line)을 동일 X 로 직접 탭한 결과와 **정확히 동일**해야 한다 — clamp 가 새 offset
     * 의미론을 도입하지 않고 "마지막 가시 line 을 같은 X 로 직접 탭한 결과"와 정의상
     * 동치라는 §2.3 의 주장을 두 production 호출의 상호 비교로 검증한다(값을 손계산하지
     * 않음 — metamorphic oracle).
     */
    @Test
    fun `T10 - production hitTestText below a text-bearing paragraph matches direct tap on last displayed line (metamorphic)`() {
        val engine = newProductionEngine()
        val paragraph = paragraphWith("Hello")
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = standardPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )

        // contentArea.left = 1,000,000. xInContent = 2,000 — "Hello" segment(5,000 EMU) 안.
        val pageLocalX = 1_002_000L
        // 직접 탭 — 유일한 line 안(yInContent = 25,000 < lineHeight 50,000).
        val directTapOnLastLine = PointEMU(x = pageLocalX, y = 1_025_000)
        // clamp 대상 탭 — 그 line 아래(yInContent = 500,000, 순회가 자연 종료되는 지점).
        val tapBelowLine = PointEMU(x = pageLocalX, y = 1_500_000)

        val directResult = engine.hitTestText(document, page.id, directTapOnLastLine)
        val clampedResult = engine.hitTestText(document, page.id, tapBelowLine)

        assertThat(directResult).isNotNull()
        assertThat(clampedResult).isEqualTo(directResult)
    }

    // =============================================================
    // T11 — EphemeralPage 밴드 아래 탭 → 마지막 가시 line 착지 (동일 밴드 내, DOCUNOTE-256 R12)
    // =============================================================

    /**
     * DOCUNOTE-256 T11 — EphemeralPage 슬라이스(부모 flow 의 부분 구간)의 표시 영역 아래를
     * 탭했을 때, clamp 결과가 그 슬라이스 **안**(마지막 가시 paragraph)에 머물고 슬라이스
     * 밖(다음 페이지가 표시할 부모 flow 의 뒤쪽 paragraph)으로 새지 않는지 검증한다(R12 —
     * EphemeralPage clamp 상한 위반 방지). 순회 loop 의 캡처가 슬라이스 범위 안에서만
     * 갱신되므로 구조적으로 상한되지만, 그 구조를 실측으로 봉인한다.
     *
     * fixture: 부모 paragraphs = [P0, P1, P2, P3, P4]. EphemeralPage flowRange = (2,0)~(4,0)
     * → 슬라이스 = [P2, P3] (P4 는 슬라이스 밖 — 다음 페이지 몫). 탭 Y 는 P2+P3 의 총
     * line height(50,000×2=100,000)를 훨씬 초과한다.
     */
    @Test
    fun `T11 - production hitTestText tap below EphemeralPage band lands on last visible line within same band`() {
        val engine = newProductionEngine()
        val parentParagraphs = listOf(
            paragraphWith("P0"),
            paragraphWith("P1"),
            paragraphWith("P2"),
            paragraphWith("P3"),
            paragraphWith("P4")
        )
        val ephemeralPageId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = zeroMarginPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )

        // 밴드(P2,P3) 표시 영역 아래 — 순회가 자연 종료되는 지점.
        val hitBelowBand = PointEMU(x = 1_000, y = 500_000)
        val result = engine.hitTestText(document, ephemeralPageId, hitBelowBand)

        assertThat(result).isNotNull()
        // 밴드의 마지막 paragraph(P3, parent 안 index 3)에 착지 — 밴드 밖(P4, index 4)으로 안 샌다.
        assertThat(result!!.paragraphIndex).isEqualTo(3)
        assertThat(result.paragraphId).isEqualTo(parentParagraphs[3].id)
        assertThat(result.paragraphId).isNotEqualTo(parentParagraphs[4].id)
    }

    /**
     * 통합 테스트 영역 helper — interface default body fallback 검증을 위한 minimal LayoutEngine
     * 추상 클래스. override 한 메서드는 simple no-op, override 하지 않은 메서드는 interface 의
     * default body(error / null / emptyList)로 진입한다 (production 에서 호출되지 않는 helper).
     *
     * 본 helper 는 본 테스트 클래스 안에서만 사용되며, default body 진입을 강제하기 위해
     * **9 메서드 모두 override 0** (interface 의 default body 가 직접 진입).
     */
    private abstract class MinimalLayoutEngine : LayoutEngine {
        // ===== 구현 영역 (책임 A/B/C/D/H(시각 라인 질의)/J/K) — production 진입 0, 단순 no-op =====
        override fun layoutDocument(document: Document): Document = document

        override fun applyTextFlowChange(
            document: Document,
            changedPermanentPageIds: Set<PageId>,
            invalidatedParagraphIds: Set<ParagraphId>
        ): Document = document

        override fun computeContentArea(
            pageSettings: com.starpiece.docunote.domain.document.model.PageSettings
        ): RectEMU = RectEMU(left = 0, top = 0, right = 0, bottom = 0)

        override fun getLineLayout(
            document: Document,
            paragraphId: ParagraphId,
            contentWidthEmu: Long
        ): ParagraphLineLayout? = null

        // 시각 라인 질의 2종은 interface default body 가 없는 완전 본문 abstract 라 (책임 H,
        // P15) 이 helper 도 반드시 override 해야 한다 — 9 메서드의 "의도적 누락" 과는 다른
        // 처분이다. 단순 no-op(null 반환).
        override fun locateVisualLine(
            document: Document,
            paragraphId: ParagraphId,
            charOffset: Int,
            affinity: com.starpiece.docunote.domain.layout.model.CursorAffinity
        ): com.starpiece.docunote.domain.layout.model.VisualLineBounds? = null

        override fun resolveVerticalNeighbor(
            document: Document,
            paragraphId: ParagraphId,
            charOffset: Int,
            affinity: com.starpiece.docunote.domain.layout.model.CursorAffinity,
            direction: com.starpiece.docunote.domain.layout.model.VerticalDirection,
            goalXInContent: Long
        ): com.starpiece.docunote.domain.layout.model.VisualLineNeighbor? = null

        override fun invalidateAllCaches() {
            // no-op
        }

        // ===== 본 영역 9 메서드 — override 의도적 누락 =====
        // promote / split / merge / queryCursorPageLocalPosition / resolveCaretPosition /
        // resolveSelectionBounds / hitTestText / hitTestOverlay / computePageTextSlice 의
        // override 누락 → interface 의 default body 가 진입한다 (fallback 정책 검증 영역).
    }
}
