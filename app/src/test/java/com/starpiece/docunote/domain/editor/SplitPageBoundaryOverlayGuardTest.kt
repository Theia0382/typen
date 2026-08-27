package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockMultiLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * `SplitPageAtCursor` 의 "분할선-overlay 정합" 축 전담 가드 — 실 [LayoutEngineImpl] +
 * [EditorEngineImpl] 2단 조립, 순수 JVM (ADR-0033).
 *
 * anchor-origin 경계 분할(문단 시작/끝)·자식-origin 분할·anchor fit 경계 분할의 overlay
 * 분배 분할선이 각 국면의 정합 좌표계(§8.1/§8.4 — anchor page-local 이거나 분배 자체가 없음)를
 * 지키는지 실엔진 리터럴로 봉인한다.
 *
 * # leg 구성
 *
 * - **B-1** : anchor-origin 경계(문단 시작, `charOffset==0`) — 분할선 = 이관되는 첫 문단
 *   블록의 top(`contentArea.top + paragraphTopOffsets[splitParaIndex]`). `spaceBefore>0`
 *   문단(o3 판별)까지 포함해 리터럴로 봉인한다.
 * - **B-2** : anchor-origin 경계(문단 끝, `charOffset==paragraphLength`) — B-1 과 동일 분할선
 *   (두 경계 분기가 같은 산식으로 수렴함을 이중 봉인).
 * - **B-3** : anchor-origin mid — 분할선은 캐럿 line top 무변경(대조군, pre-fix 부터 GREEN).
 * - **B-4** : 자식-origin 경계(문단 끝) — 분배 생략(D2=A), overlay 전량 anchor 잔존.
 * - **B-5** : 자식-origin × straddling 문단 — R1 가드(경계 분할 정규형 인코딩을 자식-origin
 *   까지 무조건 적용하는 오수리를 SplitFailed 회귀로 검출).
 * - **B-6** : anchor-origin 경계 × 자식 보유, 분할선이 anchor fit 경계를 가리키는 국면(R5
 *   가드) — 이관 콘텐츠가 없으므로 전량 잔존.
 * - **B-8** : margins > 0 — 이관 overlay 의 평행 이동량은 `splitLineY - contentArea.top`
 *   이어야 한다(UDQ-1=A). 전 fixture margins 0 인 나머지 leg 는 이 축을 원리적으로 관측하지
 *   못한다.
 *
 * 공통 조립은 [MockTextMeasurement] + `smallPageSettings` 기반 — `androidx.*` / `android.*`
 * 의존 0.
 *
 * @see <a href="/Docs/Decisions/ADR-0033-분할overlay분배의분할선과좌표계규약">ADR-0033</a>
 */
class SplitPageBoundaryOverlayGuardTest {

    private fun newLayoutEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L)
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * B-1~B-3·B-5·R10 공통 fixture — [LayoutEngineV2Fixtures.smallPageSettings] (100,000 x
     * 200,000, margins 0, 4-fit) + 3 문단 "P0"·"P1"·"P2"(각 길이 2, 자식 미형성).
     * `P2.format.spaceBefore = 20,000` — B-1/B-2 의 spaceBefore 판별 축(o3)의 전제.
     *
     * `SplitMergeFixtures.smallPageSettings()` (height 100,000, 2-fit) 와 이름이 같은 다른
     * 함수이므로 혼동 금지 — 본 클래스는 [LayoutEngineV2Fixtures] 만 사용한다.
     */
    private data class ThreeParagraphFixture(
        val document: Document,
        val parentPageId: PageId,
        val p0Id: ParagraphId,
        val p1Id: ParagraphId,
        val p2Id: ParagraphId
    )

    private fun threeParagraphFixture(): ThreeParagraphFixture {
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "P0")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "P1")
        val p2 = LayoutEngineV2Fixtures.paragraph(
            text = "P2",
            format = ParagraphFormat(spaceBefore = 20_000L)
        )
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(),
            paragraphs = listOf(p0, p1, p2)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return ThreeParagraphFixture(document, page.id, p0.id, p1.id, p2.id)
    }

    // =================================================================================
    // B-1 — anchor-origin 경계(문단 시작) — 분할선 = 이관 문단 블록의 top
    // =================================================================================

    @Test
    fun `B-1 anchor-origin boundary split at paragraph start distributes overlays at the transferred paragraph block top`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)
        val fixture = threeParagraphFixture()

        val o1 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 60_000L, right = 10_000L, bottom = 90_000L)
        )
        val o2 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 110_000L, right = 10_000L, bottom = 140_000L)
        )
        // spaceBefore 판별 축 — P2 의 spaceBefore=20,000 이 분할선 산식에서 가산 전 값임을
        // 판별한다(§ ADR-0033 — paragraphTopOffsets 는 자기 spaceBefore 가산 전 값).
        val o3 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 105_000L, right = 10_000L, bottom = 115_000L)
        )
        val documentWithOverlays = LayoutEngineV2Fixtures.withOverlays(
            fixture.document, fixture.parentPageId, listOf(o1, o2, o3)
        )

        val cursor = Cursor(pageId = fixture.parentPageId, paragraphId = fixture.p2Id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = documentWithOverlays,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val anchorAfter = permanentPages.first { it.id == fixture.parentPageId }
        val newPermanent = permanentPages.first { it.id != fixture.parentPageId }

        assertWithMessage(
            "분할선(=100,000, P2 블록 top) 위 overlay(o1)만 anchor 에 잔존해야 한다"
        ).that(anchorAfter.overlays.map { it.id }).containsExactly(o1.id)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다")
            .that(anchorAfter.overlays.single().bounds.top).isEqualTo(60_000L)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다")
            .that(anchorAfter.overlays.single().bounds.bottom).isEqualTo(90_000L)

        assertWithMessage("분할선 아래 overlay(o2·o3) 는 새 P' 로 이관돼야 한다")
            .that(newPermanent.overlays.map { it.id }).containsExactly(o2.id, o3.id)
        val o2After = newPermanent.overlays.first { it.id == o2.id }
        assertWithMessage("o2 는 100,000 만큼 평행 이동해야 한다 (110,000 - 100,000)")
            .that(o2After.bounds.top).isEqualTo(10_000L)
        assertWithMessage("o2 는 100,000 만큼 평행 이동해야 한다 (140,000 - 100,000)")
            .that(o2After.bounds.bottom).isEqualTo(40_000L)
        val o3After = newPermanent.overlays.first { it.id == o3.id }
        assertWithMessage("o3 는 100,000 만큼 평행 이동해야 한다 (105,000 - 100,000)")
            .that(o3After.bounds.top).isEqualTo(5_000L)
        assertWithMessage("o3 는 100,000 만큼 평행 이동해야 한다 (115,000 - 100,000)")
            .that(o3After.bounds.bottom).isEqualTo(15_000L)

        assertWithMessage("새 P' 의 첫 문단은 \"P2\" 여야 한다")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("P2")

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // B-2 — anchor-origin 경계(문단 끝) — B-1 과 동일 분할선(이중 봉인)
    // =================================================================================

    @Test
    fun `B-2 anchor-origin boundary split at paragraph end distributes overlays at the same block top as paragraph-start`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)
        val fixture = threeParagraphFixture()

        val o1 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 60_000L, right = 10_000L, bottom = 90_000L)
        )
        val o2 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 110_000L, right = 10_000L, bottom = 140_000L)
        )
        val o3 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 105_000L, right = 10_000L, bottom = 115_000L)
        )
        val documentWithOverlays = LayoutEngineV2Fixtures.withOverlays(
            fixture.document, fixture.parentPageId, listOf(o1, o2, o3)
        )

        // P1 끝(charOffset==length==2) — 문단 끝 분기(:2482). splitParaIndex 는 B-1 과 동일(2).
        val cursor = Cursor(pageId = fixture.parentPageId, paragraphId = fixture.p1Id, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = documentWithOverlays,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val anchorAfter = permanentPages.first { it.id == fixture.parentPageId }
        val newPermanent = permanentPages.first { it.id != fixture.parentPageId }

        assertWithMessage(
            "두 경계 분기(문단 시작·끝)의 분할선은 같은 산식으로 수렴한다 — B-1 과 동일 오라클"
        ).that(anchorAfter.overlays.map { it.id }).containsExactly(o1.id)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다")
            .that(anchorAfter.overlays.single().bounds.top).isEqualTo(60_000L)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다")
            .that(anchorAfter.overlays.single().bounds.bottom).isEqualTo(90_000L)

        assertWithMessage("분할선 아래 overlay(o2·o3) 는 새 P' 로 이관돼야 한다")
            .that(newPermanent.overlays.map { it.id }).containsExactly(o2.id, o3.id)
        val o2After = newPermanent.overlays.first { it.id == o2.id }
        assertWithMessage("o2 는 100,000 만큼 평행 이동해야 한다 (110,000 - 100,000)")
            .that(o2After.bounds.top).isEqualTo(10_000L)
        assertWithMessage("o2 는 100,000 만큼 평행 이동해야 한다 (140,000 - 100,000)")
            .that(o2After.bounds.bottom).isEqualTo(40_000L)
        val o3After = newPermanent.overlays.first { it.id == o3.id }
        assertWithMessage("o3 는 100,000 만큼 평행 이동해야 한다 (105,000 - 100,000)")
            .that(o3After.bounds.top).isEqualTo(5_000L)
        assertWithMessage("o3 는 100,000 만큼 평행 이동해야 한다 (115,000 - 100,000)")
            .that(o3After.bounds.bottom).isEqualTo(15_000L)

        assertWithMessage("새 P' 의 첫 문단은 \"P2\" 여야 한다")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("P2")

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // B-3 — anchor-origin mid — 분할선 무변경 (대조군, pre-fix 부터 GREEN)
    // =================================================================================

    @Test
    fun `B-3 anchor-origin mid split keeps the split line at the caret line top`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)
        val fixture = threeParagraphFixture()

        val o1 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 10_000L, right = 10_000L, bottom = 40_000L)
        )
        val o2 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 60_000L, right = 10_000L, bottom = 90_000L)
        )
        val documentWithOverlays = LayoutEngineV2Fixtures.withOverlays(
            fixture.document, fixture.parentPageId, listOf(o1, o2)
        )

        // P1 mid (charOffset=1, "P1".length==2) — 캐럿 line top(=50,000) 이 분할선.
        val cursor = Cursor(pageId = fixture.parentPageId, paragraphId = fixture.p1Id, charOffset = 1)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = documentWithOverlays,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val anchorAfter = permanentPages.first { it.id == fixture.parentPageId }
        val newPermanent = permanentPages.first { it.id != fixture.parentPageId }

        assertWithMessage("분할선(50,000) 위 overlay(o1) 만 anchor 에 잔존해야 한다")
            .that(anchorAfter.overlays.map { it.id }).containsExactly(o1.id)

        assertWithMessage("분할선 아래 overlay(o2) 는 새 P' 로 이관돼야 한다")
            .that(newPermanent.overlays.map { it.id }).containsExactly(o2.id)
        assertWithMessage("o2 는 50,000 만큼 평행 이동해야 한다 (60,000 - 50,000)")
            .that(newPermanent.overlays.single().bounds.top).isEqualTo(10_000L)

        assertWithMessage("새 P' 의 첫 문단은 rightPart(\"1\")여야 한다")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("1")

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // B-4 — 자식-origin 경계(문단 끝) — 분배 생략(D2=A), 전량 anchor 잔존
    // =================================================================================

    @Test
    fun `B-4 child-origin boundary split at paragraph end keeps anchor overlays untouched (D2=A)`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)
        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = layoutEngine.applyTextFlowChange(baseDoc, setOf(parentPageId), emptySet())
        val parent = overflowed.pages.first { it.id == parentPageId } as PermanentPage
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개").that(parent.ephemeralPageIds).hasSize(2)

        val o1 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 100_000L, right = 10_000L, bottom = 150_000L)
        )
        val o2 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 160_000L, right = 10_000L, bottom = 190_000L)
        )
        val documentWithOverlays = LayoutEngineV2Fixtures.withOverlays(overflowed, parentPageId, listOf(o1, o2))

        // P8(index 7) — 첫 자식 [4,8) 의 마지막 문단 → splitOrigin = 첫 자식(자식-origin).
        val p8 = parent.flow.paragraphs[7]
        assertWithMessage("전제 — 8번째 문단 텍스트는 \"P8\" 여야 한다")
            .that(p8.runs.joinToString("") { it.text }).isEqualTo("P8")

        val cursor = Cursor(pageId = parent.ephemeralPageIds[0], paragraphId = p8.id, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = documentWithOverlays,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val anchorAfter = permanentPages.first { it.id == parentPageId }
        val newPermanent = permanentPages.first { it.id != parentPageId }

        assertWithMessage(
            "자식-origin split(D2=A) — anchor 가시 밴드는 분할 전후 불변이므로 overlay 는 전량 " +
                "anchor 에 잔존해야 한다(이동 0)"
        ).that(anchorAfter.overlays.map { it.id }).containsExactly(o1.id, o2.id)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다(이동 0 을 등치로 봉인)")
            .that(anchorAfter.overlays.map { it.bounds.top }).containsExactly(100_000L, 160_000L)
        assertWithMessage("새 P' 에는 overlay 가 없어야 한다")
            .that(newPermanent.overlays).isEmpty()

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // B-5 — 자식-origin × straddling 문단 (R1 가드 — 무조건 재인코딩 오수리 검출)
    // =================================================================================

    /**
     * [MockMultiLineBreaker] (문단당 3 line, line 높이 50,000)로 문단당 총 높이 150,000 을
     * 만들어, `smallPageSettings()` (contentArea 200,000)의 부모 잔여 50,000 안에 P1 의 첫
     * line 만 들어가는 straddling 문단을 조성한다 — P1 은 line 0 만 부모에, line 1~2 는 자식에
     * 표시된다.
     *
     * 방침 ⓚ 의 경계 분할 정규형 인코딩은 **anchor-origin 문단 끝에만** 적용되고 자식-origin
     * 문단 끝에는 적용되지 않는다(조건부). 본 leg 는 그 조건부가 실제로 지켜지는지 검증한다 —
     * 무조건 재인코딩 오수리라면 straddling 문단 끝 질의 `(문단1, 0)` 이 부모로 해석돼
     * Step 1 게이트가 null 을 반환, split 이 SplitFailed 로 회귀한다(Iter01 D1=B 역전).
     */
    @Test
    fun `B-5 child-origin split at a straddling paragraph end keeps anchor overlays untouched`() {
        val layoutEngine = newLayoutEngine(
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 3, lineHeight = 50_000L)
        )
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)
        val fixture = threeParagraphFixture()

        val overflowed = layoutEngine.applyTextFlowChange(
            fixture.document, setOf(fixture.parentPageId), emptySet()
        )
        val parent = overflowed.pages.first { it.id == fixture.parentPageId } as PermanentPage
        assertWithMessage("전제 — P1 이 straddle 해 자식이 최소 1개 생성돼야 한다")
            .that(parent.ephemeralPageIds).isNotEmpty()

        val resolvedPageId = layoutEngine.resolveCaretPosition(
            document = overflowed,
            paragraphId = fixture.p1Id,
            charOffset = 2
        )?.pageId
        assertWithMessage("전제 — P1 끝(charOffset=2) 은 straddle 로 자식 페이지에 표시돼야 한다")
            .that(resolvedPageId).isNotEqualTo(fixture.parentPageId)
        assertWithMessage("전제 — 위 표시 페이지는 실제 자식이어야 한다")
            .that(parent.ephemeralPageIds).contains(resolvedPageId)

        val o1 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 100_000L, right = 10_000L, bottom = 150_000L)
        )
        val o2 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 160_000L, right = 10_000L, bottom = 190_000L)
        )
        val documentWithOverlays = LayoutEngineV2Fixtures.withOverlays(overflowed, fixture.parentPageId, listOf(o1, o2))

        val cursor = Cursor(pageId = resolvedPageId!!, paragraphId = fixture.p1Id, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = documentWithOverlays,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage(
            "자식-origin split 자체는 성공해야 한다(D1=B, R1 — 무조건 재인코딩 오수리라면 " +
                "이 outcome 이 SplitFailed 로 회귀한다) (was: ${result.outcome})"
        ).that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val anchorAfter = permanentPages.first { it.id == fixture.parentPageId }
        val newPermanent = permanentPages.first { it.id != fixture.parentPageId }

        assertWithMessage(
            "자식-origin split(D2=A) — overlay 는 전량 anchor 에 잔존해야 한다(이동 0)"
        ).that(anchorAfter.overlays.map { it.id }).containsExactly(o1.id, o2.id)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다")
            .that(anchorAfter.overlays.map { it.bounds.top }).containsExactly(100_000L, 160_000L)
        assertWithMessage("새 P' 에는 overlay 가 없어야 한다")
            .that(newPermanent.overlays).isEmpty()

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // B-6 — anchor-origin 경계 × 자식 보유, 분할선이 anchor fit 경계를 가리키는 국면 (R5 가드)
    // =================================================================================

    @Test
    fun `B-6 anchor-origin boundary split pointing past the fit range retains all overlays`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)
        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = layoutEngine.applyTextFlowChange(baseDoc, setOf(parentPageId), emptySet())
        val parent = overflowed.pages.first { it.id == parentPageId } as PermanentPage
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개").that(parent.ephemeralPageIds).hasSize(2)

        val o1 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 100_000L, right = 10_000L, bottom = 150_000L)
        )
        val o2 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 160_000L, right = 10_000L, bottom = 190_000L)
        )
        val documentWithOverlays = LayoutEngineV2Fixtures.withOverlays(overflowed, parentPageId, listOf(o1, o2))

        // P4(index 3) — anchor fit 안에 온전히 표시(anchor-origin 확정). 끝(charOffset=2).
        val p4 = parent.flow.paragraphs[3]
        assertWithMessage("전제 — 4번째 문단 텍스트는 \"P4\" 여야 한다")
            .that(p4.runs.joinToString("") { it.text }).isEqualTo("P4")

        val cursor = Cursor(pageId = parentPageId, paragraphId = p4.id, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = documentWithOverlays,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val anchorAfter = permanentPages.first { it.id == parentPageId }
        val newPermanent = permanentPages.first { it.id != parentPageId }

        assertWithMessage(
            "분할선이 anchor fit 경계(contentArea 하단)를 가리켜 이관 콘텐츠가 없다 — 전량 " +
                "잔존해야 한다"
        ).that(anchorAfter.overlays.map { it.id }).containsExactly(o1.id, o2.id)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다")
            .that(anchorAfter.overlays.map { it.bounds.top }).containsExactly(100_000L, 160_000L)
        assertWithMessage("새 P' 에는 overlay 가 없어야 한다")
            .that(newPermanent.overlays).isEmpty()

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // R10 — 방침 ⓒ 폴백 origin 의 게이트 outcome 전이 (SplitFailed → Success)
    // =================================================================================

    /**
     * `resolveCaretPosition` 이 `(paragraphId, len)` 질의에서 null 을 반환해 splitOrigin 이
     * anchor.id 로 대입되는 폴백 국면(Iter01 방침 ⓒ)에서, 경계 분할 정규형 인코딩(방침 ⓚ)이
     * 이 폴백 origin 질의를 `(paragraphId, 0)` 으로 바꾼다. boundary 문단(일부만 fit)은
     * `charOffset==0` 질의가 항상 anchor fit 안에서 성공하므로(부모 표시분 존재는 자식
     * 존재와 무관), split 의 Step 1 게이트가 SplitFailed → Success 로 전이한다.
     *
     * 이 전이 자체는 Iter01 D1=B(자식-표시 국면도 분할 계속) 정합의 **확대**이지 역전이 아니다
     * — R10 은 이 전이가 실제로 도달 가능함을 봉인한다.
     */
    @Test
    fun `R10 fallback splitOrigin at boundary paragraph without covering child transitions from SplitFailed to Success after normalization`() {
        val layoutEngine = newLayoutEngine(
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 3, lineHeight = 50_000L)
        )
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)
        val fixture = threeParagraphFixture()

        // 자식 EphemeralPage 를 만들지 않은 raw 문서 — P1(index1) 은 geometry 상 straddle
        // 하지만 그 자식이 문서 안에 없다. (P1, len=2) 질의는 null 이어야 한다(방침 ⓒ 폴백 전제).
        val resolvedAtEnd = layoutEngine.resolveCaretPosition(
            document = fixture.document,
            paragraphId = fixture.p1Id,
            charOffset = 2
        )?.pageId
        assertWithMessage("전제 — 자식 부재로 (P1,len=2) 질의는 null 이어야 한다(방침 ⓒ 폴백 유발)")
            .that(resolvedAtEnd).isNull()

        val cursor = Cursor(pageId = fixture.parentPageId, paragraphId = fixture.p1Id, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = fixture.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage(
            "R10 — 경계 분할 정규형 인코딩(방침 ⓚ) 적용 후에는 폴백 origin(anchor) 질의가 " +
                "(문단, 0) 으로 바뀌어 항상 anchor fit 안에서 성공한다(SplitFailed → Success " +
                "전이, Iter01 D1=B 정합 확대). was: ${result.outcome}"
        ).that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        assertWithMessage("split 결과 PermanentPage 는 2개여야 한다").that(permanentPages).hasSize(2)

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // B-8 — margins > 0, 이관 overlay 평행 이동량의 contentArea.top 보정 (UDQ-1=A)
    // =================================================================================

    /**
     * `distributeOverlaysForSplit` 의 이관 overlay 평행 이동량은 `splitLineY` 를 그대로 빼는
     * 대신 `contentArea.top` 원점 보정을 거쳐야 한다(UDQ-1=A — 규범 소유처는 layout-engine
     * Spec §8.5 이며, ADR-0033 은 분배 분할선·좌표 공간만 규정하고 이동량 축은 규정하지 않는다)
     * — P′ 의 이관 콘텐츠는
     * P′ 자신의 `contentArea.top` 에서 다시 시작하기 때문이다. 나머지 leg 는 전부 margins 0
     * 이라 이 축을 원리적으로 관측하지 못하므로, 이 leg 만 `margins.top = 30,000` fixture 를
     * 쓴다.
     */
    @Test
    fun `B-8 overlay translation amount is corrected by contentArea top when margins are non-zero (UDQ-1=A)`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = 100_000L, heightEmu = 200_000L),
            margins = PageMargins(left = 0L, top = 30_000L, right = 0L, bottom = 0L)
        )
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "P0")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "P1")
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = pageSettings,
            paragraphs = listOf(p0, p1)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val overlay = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 100_000L, right = 10_000L, bottom = 120_000L)
        )
        val documentWithOverlays = LayoutEngineV2Fixtures.withOverlays(document, page.id, listOf(overlay))

        // P1 시작 (charOffset==0) — anchor-origin 경계 분할. splitParaIndex=1.
        val cursor = Cursor(pageId = page.id, paragraphId = p1.id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = documentWithOverlays,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val newPermanent = permanentPages.first { it.id != page.id }

        // 분할선 = contentArea.top(30,000) + paragraphTopOffsets[1](50,000) = 80,000.
        // 정합 이동량 = -(80,000 - contentArea.top(30,000)) = -50,000 (UDQ-1=A) — splitLineY
        // 자체를 그대로 빼면(-80,000) margins.top 만큼 더 밀린 값(20,000/40,000)이 나온다.
        assertWithMessage(
            "이관 overlay 의 평행 이동량은 splitLineY 자체가 아니라 splitLineY - contentArea.top " +
                "이어야 한다 (UDQ-1=A) — margins.top=30,000 만큼 더 밀리면 안 된다"
        ).that(newPermanent.overlays.single().bounds.top).isEqualTo(50_000L)
        assertWithMessage("bottom 도 동일 이동량이어야 한다")
            .that(newPermanent.overlays.single().bounds.bottom).isEqualTo(70_000L)

        DocumentValidator.validate(result.document)
    }
}
