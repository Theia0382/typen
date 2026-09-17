package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.RecordingLogger
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockMultiLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test

/**
 * `EditorCommand.AddOverlay.Target.CaretDisplayPage` (해상형, 신 D3=B2) 의 도메인 dispatch
 * 사슬 가드 — 이미지 삽입 대상 권위를 검증한다.
 *
 * # 오라클 규율
 *
 * 해상이 관측되는 leg(①-a~①-c)의 입력은 [MockTextMeasurement] + [MockSingleLineBreaker] /
 * [MockMultiLineBreaker] 로 구동한 실 [LayoutEngineImpl] 산출물만 사용한다 — 손조립 stub 금지
 * (`EditorEngineAddOverlayImagePromotionSlotTest.kt:20-26` 규율 승계). ①-e 계열은
 * `resolveCaretPosition` 이 null 을 내는 국면을 재현하기 위해, 경계(boundary) paragraph 의
 * fit 계산은 실 [LayoutEngineImpl] 로 구동하되 그 뒤를 담당할 자식 [EphemeralPage] 는
 * 자동 생성 cascading 을 거치지 않고 의도적으로 누락시킨 손조립 Document 를 쓴다(layout-engine
 * Spec §3.4 "퇴화 구성 — 강제 1줄 배치" 도입 이후에는 퇴화 contentArea 만으로는 이 null
 * 경로에 도달할 수 없다 — 강제 진행이 그 경로를 흡수한다). 이 leg 의 관심사는 해상 결과가
 * 아니라 해상 실패 시의 폴백/보존 귀속이라 자식 산출 자체가 불요하다. post-fix 기대값은 모두
 * fixture 유래 독립 literal page id 다 — `resolveCaretPosition` 등 생산 경로 함수를 재호출해
 * 얻지 않는다 (Planning §3.8-3 오라클 규율).
 *
 * # RED → GREEN 구동기 전환 (①-a, §4.3 RED 기록 규율 2항)
 *
 * ①-a 는 RED 실측과 GREEN 실측의 **구동기가 다르다** — Stage 5 착수 직전 HEAD
 * (`c0eac5985f5d5097218425214cab29438c9feac3`, Stage 4 HEAD) 에서 이 leg 을 구
 * `EditorCommand.AddOverlay(pageId = staleId, element = …)`(sealed Target 도입 전 API) 로
 * 구동해 **RED** 를 실측했다(오라클 = 귀속 페이지 == fixture literal page B id, 실제 결과 =
 * page A — `expected to contain: ElementId(...) but was: []`). Stage 5 가 sealed Target 을
 * 도입한 뒤, **동일 literal 오라클**을 `Target.CaretDisplayPage` 구동기로 다시 재는 것이
 * 아래 ①-a 본 leg 이다 — RED 증거는 "명령 인자 축 결함", GREEN 증거는 "해상 축 계약" 이라는
 * 서로 다른 것을 증명하므로 RED leg 를 폐기하지 않고 대조군으로 별도 leg([`Target Page
 * 유효 인자는 그대로 채택된다`])로 존치한다 (①-b 도 동형 — `PRE-FIX RED - stale ephemeral
 * pageId promotes the wrong band` 로 같은 HEAD 에서 RED 실측: `expected instance of
 * PermanentPage but was EphemeralPage`).
 */
class AddOverlayCaretDisplayTargetGuardTest {

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default()
    )

    // =================================================================================
    // ①-a — stale-but-existing 명령 인자 오귀속 (pre-fix RED 필수 실측, 구동기 전환)
    // =================================================================================

    /**
     * 커서 문단은 페이지 B(paragraphIds[1]) 소유이며, 명령 인자로는 stale 하게 다른 살아있는
     * 페이지 A(page1Id) 를 넘긴다 — `AddOverlay.Target.Page` 축이 넘겨받던 stale 인자 형태를
     * 재현한다. `Target.CaretDisplayPage` 는 명령 인자 pageId 를 아예 읽지 않고 커서의
     * paragraphId 로만 해상하므로 귀속은 항상 B(paragraphId 소유 페이지) 다.
     *
     * `logger.warnings` 가 비어 있음을 함께 단언한다 — paragraphId 해상이 성공하면 폴백
     * 사다리([EditorEngineImpl] 의 private `resolveOverlayFallbackPage` 류)가 발동하지 않아
     * warning 이 전무해야 하고, 두 경로 모두 B 귀속이라는 같은 최종 상태를 내는 국면에서 이
     * 1줄이 해상 축과 폴백 축을 결정적으로 가른다.
     */
    @Test
    fun `CaretDisplayPage resolves to the cursor's paragraph-owning page, ignoring a stale command argument`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val page1Id = builder.permanentPageIds[0]
        val page2Id = builder.permanentPageIds[1]
        val cursor = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = newLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.CaretDisplayPage,
                element = newOverlay
            )
        )

        val page2After = result.document.pages.first { it.id == page2Id } as PermanentPage
        assertThat(page2After.overlays.map { it.id }).contains(newOverlay.id)
        val page1After = result.document.pages.first { it.id == page1Id } as PermanentPage
        assertThat(page1After.overlays).isEmpty()
        assertThat(logger.warnings).isEmpty()
    }

    /**
     * 대조군(공급형 의미론 무변 봉인) — `Target.Page(A)` 로 유효한 A 를 직접 넘기면 재해석
     * 없이 그대로 A 에 귀속된다. CaretDisplayPage 도입이 공급형 경로를 바꾸지 않았음을
     * 고정한다.
     *
     * `logger.warnings` 가 비어 있음을 함께 단언한다 — 유효한 pageId 는 `document.findPage`
     * 로 즉시 해상돼 폴백 사다리가 발동하지 않는다.
     */
    @Test
    fun `Target Page with a valid pageId is still accepted unfiltered (supply-form unchanged)`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val page1Id = builder.permanentPageIds[0]
        val page2Id = builder.permanentPageIds[1]
        val cursor = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = newLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(page1Id),
                element = newOverlay
            )
        )

        val page1After = result.document.pages.first { it.id == page1Id } as PermanentPage
        assertThat(page1After.overlays.map { it.id }).contains(newOverlay.id)
        val page2After = result.document.pages.first { it.id == page2Id } as PermanentPage
        assertThat(page2After.overlays).isEmpty()
        assertThat(logger.warnings).isEmpty()
    }

    // =================================================================================
    // ①-b — stale ephemeral pageId 오위치 promote (pre-fix RED 필수 실측)
    // =================================================================================

    /**
     * 커서는 parent 의 첫 자식 EphemeralPage(firstChildId) 안 문단에 있다. `Target
     * CaretDisplayPage` 는 커서 표시 밴드(firstChildId) 를 해상해 그 밴드를 promote 한다 —
     * 살아있는 다른 밴드(secondChildId) 로 오위치 promote 하지 않는다.
     */
    @Test
    fun `CaretDisplayPage promotes the cursor's own display band, not a sibling ephemeral page`() {
        val layoutEngine = newLayoutEngine()
        val (doc, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = layoutEngine.layoutDocument(doc)
        val parent = overflowed.pages.first { it.id == parentId } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val firstChildId = parent.ephemeralPageIds[0]
        val secondChildId = parent.ephemeralPageIds[1]
        val firstChild = overflowed.pages.first { it.id == firstChildId } as EphemeralPage

        val cursor = Cursor(
            paragraphId = parent.flow.paragraphs[firstChild.flowRange.startParaIndex].id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val result = editorEngine.execute(
            document = overflowed,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.CaretDisplayPage,
                element = newOverlay
            )
        )

        val promotedPage = result.document.pages.first { it.id == firstChildId }
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)
        assertThat((promotedPage as PermanentPage).overlays.map { it.id }).contains(newOverlay.id)
        val untouchedSibling = result.document.pages.first { it.id == secondChildId }
        assertThat(untouchedSibling).isInstanceOf(EphemeralPage::class.java)
    }

    // =================================================================================
    // ①-c — seam 결정론 leg (charOffset == lastFitCharInPara → 자식 밴드, post-fix 전용)
    // =================================================================================

    private class SeamScenario(
        val document: Document,
        val layoutEngine: LayoutEngineImpl,
        val paragraphId: ParagraphId,
        val childBandId: PageId
    )

    private companion object {
        /**
         * seam 경계 leftLength — fixture 산식(단일 paragraph 50 char, 5 line × 10 char/line,
         * 2 line/page)의 독립 literal. `EditorEnginePromoteCursorRemapGuardTest.LEFT_LENGTH`
         * 와 동일 산식(같은 fixture shape)의 별도 계상 — 파일 간 상수 공유는 하지 않는다
         * (각 파일이 자기 시나리오의 literal 을 스스로 소유).
         */
        const val SEAM_OFFSET = 20
    }

    /**
     * 실 [LayoutEngineImpl.layoutDocument] 로 구동해 `startCharInPara > 0` 인 첫 자식
     * [EphemeralPage] 를 seam 대상으로 반환한다 (`EditorEnginePromoteCursorRemapGuardTest.
     * caseBScenario` 와 동형 fixture shape — 이 파일은 promote 반환이 아니라 CaretDisplayPage
     * 해상의 seam 귀속만 관측한다).
     */
    private fun seamScenario(): SeamScenario {
        val paragraphId = ParagraphId.generate()
        val paragraph = LayoutEngineV2Fixtures.paragraph(id = paragraphId, text = "0123456789".repeat(5))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(paragraph))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default()
        )
        val overflowed = layoutEngine.layoutDocument(doc)

        val parent = overflowed.pages.first { it.id == page.id } as PermanentPage
        val children = parent.ephemeralPageIds.map { id -> overflowed.pages.first { it.id == id } as EphemeralPage }
        val childBand = children.first { it.flowRange.startCharInPara > 0 }
        assertThat(childBand.flowRange.startParaIndex).isEqualTo(0)
        assertThat(childBand.flowRange.startCharInPara).isEqualTo(SEAM_OFFSET)

        return SeamScenario(overflowed, layoutEngine, paragraphId, childBand.id)
    }

    /**
     * `charOffset == lastFitCharInPara`(20) seam offset 의 **Downstream** 커서는 자식 밴드로
     * 결정론 수렴한다(안전 대조 leg — Downstream 기준 경계 분기는 D4=B 로도 무변경). Upstream
     * 이면 부모로 수렴함은 아래 D9=A 신설 leg 가 덮는다(Planning §3.3-5 규약, D9=A).
     */
    @Test
    fun `CaretDisplayPage resolves a seam offset (charOffset equals lastFitCharInPara) to the child band`() {
        val scenario = seamScenario()
        val cursor = Cursor(
            paragraphId = scenario.paragraphId,
            charOffset = SEAM_OFFSET
        )
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val editorEngine = EditorEngineImpl(layoutEngine = scenario.layoutEngine)

        val result = editorEngine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.CaretDisplayPage,
                element = newOverlay
            )
        )

        val promotedPage = result.document.pages.first { it.id == scenario.childBandId }
        assertThat(promotedPage).isInstanceOf(PermanentPage::class.java)
        assertThat((promotedPage as PermanentPage).overlays.map { it.id }).contains(newOverlay.id)
    }

    /**
     * D9=A 픽스처 — "AAAABBBB"(8자, 4 line × 2자, line height 50,000) 단일 문단, 부모
     * 2-line fit(height 100,000 → `lastFitCharInPara = 4`, line 1 의 `endCharOffset`),
     * 자식 [EphemeralPage] 가 char `[4,8)` 를 담당한다 — Stage 3 가 이미 확정한
     * `LayoutEngineImplCursorSliceConsumptionTest` 의 "AAAABBBB" 픽스처와 동일 산식
     * (그 테스트의 `atBoundaryUpstream` 이 `(pid,4,Upstream)` → 부모, `rect.left=2_000L`,
     * `rect.top=50_000L` 을 이미 pin 했다 — 이 값들을 이 파일이 재계상하지 않는다).
     */
    private class D9Fixture(
        val document: Document,
        val layoutEngine: LayoutEngineImpl,
        val paragraphId: ParagraphId,
        val parentId: PageId,
        val childId: PageId
    )

    private fun d9Fixture(): D9Fixture {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "AAAABBBB")
        val breaker = RegistryLineBreaker()
        breaker.register(paragraph, segmentedLineLayout(paragraph, List(4) { 50_000L }))
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default()
        )
        val ephemeralId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 100_000L, heightEmu = 100_000L),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val child = EphemeralPage(
            id = ephemeralId,
            pageSettings = parent.pageSettings,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 4, endParaIndex = 0, endCharInPara = 8)
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(parent, child), metadata = null)
        return D9Fixture(document, layoutEngine, paragraph.id, parent.id, ephemeralId)
    }

    /**
     * D9=A — fit 경계 offset(4) 의 **Upstream** 커서는 부모 [PermanentPage] 로 수렴한다.
     * caret 이 보이는 페이지(부모)와 이미지가 들어가는 페이지가 같다는 D4=B·D9=A 의 약속을
     * 파괴적 명령(이미지 삽입)에서 직접 검증한다 — 자식은 promote 되지 않고 EphemeralPage
     * 그대로 남는다.
     */
    @Test
    fun `CaretDisplayPage resolves an Upstream fit-boundary cursor to the parent page without promoting the child band (D9=A)`() {
        val fixture = d9Fixture()
        val cursor = Cursor(paragraphId = fixture.paragraphId, charOffset = 4, affinity = CursorAffinity.Upstream)
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val editorEngine = EditorEngineImpl(layoutEngine = fixture.layoutEngine)

        val result = editorEngine.execute(
            document = fixture.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.CaretDisplayPage,
                element = newOverlay
            )
        )

        val parentAfter = result.document.pages.first { it.id == fixture.parentId } as PermanentPage
        assertThat(parentAfter.overlays.map { it.id }).contains(newOverlay.id)
        val childAfter = result.document.pages.first { it.id == fixture.childId }
        assertThat(childAfter).isInstanceOf(EphemeralPage::class.java)

        assertThat(editorEngine.resolveDisplayPageId(fixture.document, cursor, selection))
            .isEqualTo(fixture.parentId)
    }

    /**
     * 탭 유래 leg — 같은 fit 경계의 Upstream 커서를 손조립이 아니라 실제 hit-test
     * ([EditorEngineImpl.resolveCursorAtPoint])로 산출해 같은 결선(부모 귀속)을 확인한다.
     * line 1(`[2,4)`, 폭 2,000)의 폭을 넘는 X 로 그 줄 행(y=75,000)을 탭하면
     * [locateXInLine] 의 X 초과 arm 이 line 1 끝(offset 4)으로 clamp 되고, 그 offset 이
     * 비말단 line 1 의 `endCharOffset` 과 일치해 P3 압축이 upstream 을 싣는다(G14 와 같은
     * 산식 — 여기서는 그 upstream 이 AddOverlay 로 실제로 이어짐을 확인한다) —
     * false-green 해소(§2.11.5 KDoc 대조).
     */
    @Test
    fun `a tap-derived Upstream cursor at the fit boundary resolves CaretDisplayPage to the parent, not the child`() {
        val fixture = d9Fixture()
        val editorEngine = EditorEngineImpl(layoutEngine = fixture.layoutEngine)

        val tapCursor = editorEngine.resolveCursorAtPoint(
            fixture.document, fixture.parentId, PointEMU(x = 6_000L, y = 75_000L)
        )
        assertThat(tapCursor).isEqualTo(Cursor(fixture.paragraphId, 4, CursorAffinity.Upstream))

        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val result = editorEngine.execute(
            document = fixture.document,
            cursor = tapCursor!!,
            selection = Selection.collapsed(tapCursor),
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.CaretDisplayPage,
                element = newOverlay
            )
        )

        val parentAfter = result.document.pages.first { it.id == fixture.parentId } as PermanentPage
        assertThat(parentAfter.overlays.map { it.id }).contains(newOverlay.id)
        val childAfter = result.document.pages.first { it.id == fixture.childId }
        assertThat(childAfter).isInstanceOf(EphemeralPage::class.java)
    }

    // =================================================================================
    // ①-e — 해상 불가 보존 귀속 leg (§3.3-3 정정 봉인)
    //
    // paragraph(50 char, 2 line/page fit — `SeamScenario` 와 동형 fixture shape) 가 첫
    // PermanentPage 에 부분 fit(`lastFitCharInPara` = 20)하는 **경계(boundary) paragraph**
    // 이지만, 자동 생성 cascading 을 거치지 않고 손조립해 실제로 그 뒤를 담당할 자식
    // EphemeralPage 가 존재하지 않는다. `charOffset`(25) 이 그 경계 너머(>= 20)를 가리켜
    // [LayoutEngineImpl.findChildEphemeralForParaIndexAndCharOffset] 이 대상 자식을 찾지
    // 못하므로 `resolveCaretPosition` 이 Step 1(`findParagraphLocation`)에서 `null` 을
    // 반환한다 — paragraph 자체는 그 PermanentPage 가 실제로 보유하는 완전히 유효한
    // 참조라는 점이 중요하다(문단 자체가 없는 경우가 아니라 해상 산식이 실패하는 경우).
    // 강제 1줄 배치 계약(layout-engine Spec §3.4, D9=A) 도입 이후에는 정상 breaker 아래의
    // 퇴화 contentArea 로는 이 null 경로에 더 이상 도달하지 못하므로(강제 진행이 그 경로를
    // 흡수한다), 이 leg 은 "경계 paragraph + 누락된 자식" 구성으로 해상 실패를 재현한다.
    // =================================================================================

    /**
     * `resolveCaretPosition` 해상 실패는 NoOp 이 아니라 소유 PermanentPage 에 보존
     * 귀속되고, "unresolvable" 사유의 warning 이 남는다 (ADR-0031 규정 4 후반부 — 해상형도
     * 사용자 입력을 무음 폐기하지 않는다, §3.3-3 정정).
     */
    @Test
    fun `CaretDisplayPage resolution failure preserves attribution to the owning PermanentPage instead of NoOp`() {
        val paragraphId = ParagraphId.generate()
        val paragraph = LayoutEngineV2Fixtures.paragraph(id = paragraphId, text = "0123456789".repeat(5))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList() // 손조립 — 경계를 넘는 char range 를 담당할 자식이 없다.
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        // lastFitCharInPara == 20 (2 line × 10 char/line) 너머 — 자식이 없어 해상 실패.
        val cursor = Cursor(paragraphId = paragraphId, charOffset = 25)
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val logger = RecordingLogger()
        val boundaryLayoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default()
        )
        val engine = EditorEngineImpl(layoutEngine = boundaryLayoutEngine, logger = logger)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.CaretDisplayPage,
                element = newOverlay
            )
        )

        assertThat(result.outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        val pageAfter = result.document.pages.first { it.id == page.id } as PermanentPage
        assertThat(pageAfter.overlays.map { it.id }).contains(newOverlay.id)
        assertThat(logger.warnings).hasSize(1)
        val warningMessage = logger.warnings.single().message
        assertThat(warningMessage).contains("unresolvable")
        assertThat(warningMessage).contains(paragraphId.raw)
        assertThat(warningMessage).contains("byCursor=true")
    }

    /**
     * 사다리 2단까지 실패(Document 안 PermanentPage 가 전무)일 때만 NoOp 이다 — ①-e 의 대조
     * leg.
     */
    @Test
    fun `CaretDisplayPage NoOps only when the fallback ladder is fully exhausted (no PermanentPage at all)`() {
        val orphanEphemeral = EphemeralPage(
            id = PageId.generate(),
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 1, endCharInPara = 0)
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(orphanEphemeral), metadata = null)
        val cursor = Cursor(paragraphId = ParagraphId.generate(), charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newImageOverlay()
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = newLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.CaretDisplayPage,
                element = newOverlay
            )
        )

        assertThat(result.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
        assertThat((result.outcome as ExecutionOutcome.NoOp).reason)
            .contains("add-overlay-target-unresolvable(caret-display:")
        assertThat(result.document).isSameInstanceAs(document)
        assertThat(logger.warnings).isEmpty()
    }
}
