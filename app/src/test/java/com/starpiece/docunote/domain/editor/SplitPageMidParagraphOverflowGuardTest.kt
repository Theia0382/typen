package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * `SplitPageAtCursor` 의 paragraph 중간(mid-paragraph) 정렬이 오버플로 자식을 보유한
 * anchor 위에서 일어날 때의 가드 — 실 [LayoutEngineImpl] + [EditorEngineImpl] 2단 조립,
 * 순수 JVM.
 *
 * `executeSplitPageAtCursor` 의 mid-paragraph 정렬 분기는 anchor 의 `flow.paragraphs` 를
 * 1개 늘리면서 `ephemeralPageIds` 를 원형 승계한다. 늘어난 flow 와 승계된 자식
 * `flowRange` 사이의 일시 어긋남이 `LayoutEngine.split` 의 staged validation 을 통과하는지,
 * 통과한다면 결과 문서가 실제로 유효한지를 검증한다.
 *
 * 커서는 straddle 거부(자식 페이지 내부 caret 의 페이지 나누기)와 이 축을 분리하기 위해
 * 부모 가시 구간의 마지막 문단에 둔다 — 자식 chain 을 straddle 하지 않으면서 mid-paragraph
 * 정렬만 강제한다.
 *
 * # leg 구성
 *
 * - **G3-a** : 재정합 축 — 정렬로 어긋난 자식 `flowRange` 가 재정합돼 분할이 성공하고 결과
 *   문서가 I-PP3 를 만족한다.
 * - **G3-b** : splitOrigin 재산출 축(overlay 판별) — 분할선 Y 는 anchor 자기 좌표계로 산출돼야
 *   한다. 재산출 기준을 rightPart(자식 페이지 표시)로 잡으면 분할선 Y 가 자식 page-local
 *   좌표(≈ contentArea.top)로 산출돼 anchor 의 overlay 전량이 새 P' 로 오이관된다.
 * - **G3-c** : 동일 축의 일반 국면 — 긴 문단을 뒤쪽(charOffset > 길이/2)에서 쪼갠다. leftPart
 *   기준이 아니면 `cursorCharOffset` 이 rightPart 길이를 넘어 분할선 Y 가 조용히 어긋난다.
 * - **G3-d** : mid 정렬이 재정합 후 **자식-origin**(anchor 아님)으로 재산출되는 국면(ADR-0033
 *   D2=A 를 mid 축에서도 실증) — leftPart 말미가 자식 viewport 의 마지막 문단이 되도록
 *   캐럿을 잡는다. overlay 는 분배 판정 없이 전량 anchor 잔존해야 한다.
 *
 * # 좌표 리터럴의 근거
 *
 * `smallPageSettings(heightEmu = 200_000L)` + margin 0 + [MockSingleLineBreaker] (문단당 1줄,
 * 높이 50,000 EMU) 조합에서 anchor 가시 구간의 문단 4개는 page-local Y = 0 / 50,000 /
 * 100,000 / 150,000 에 놓인다. 커서가 4번째 문단(index 3)에 있으므로 정합한 분할선 Y 는
 * **150,000** 이다.
 */
class SplitPageMidParagraphOverflowGuardTest {

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * anchor([parentPageId]) 의 `overlays` 만 [overlays] 로 갈아끼운 새 [Document] —
     * [LayoutEngineV2Fixtures.withOverlays] 위임 (조립 중복 해소).
     */
    private fun withAnchorOverlays(
        document: Document,
        parentPageId: PageId,
        overlays: List<PageElement>
    ): Document = LayoutEngineV2Fixtures.withOverlays(document, parentPageId, overlays)

    // =================================================================================
    // G3-a — mid-paragraph 정렬 + 오버플로 자식 보유 anchor 위 분할 (재정합 축)
    // =================================================================================

    @Test
    fun `G3 mid-paragraph split on anchor with overflow children should split successfully`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = layoutEngine.applyTextFlowChange(baseDoc, setOf(parentPageId), emptySet())
        val parent = overflowed.pages.first { it.id == parentPageId } as PermanentPage
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개").that(parent.ephemeralPageIds).hasSize(2)

        // P4(index 3) — 부모 가시 구간([0,4))의 마지막 문단, charOffset 1 (mid-paragraph,
        //   "P4".length == 2 이므로 0 < 1 < 2). straddle 없음(splitParaIndex == 4 == 자식 시작).
        val p4 = parent.flow.paragraphs[3]
        assertWithMessage("전제 — 4번째 문단 텍스트는 \"P4\" 여야 한다")
            .that(p4.runs.joinToString("") { it.text }).isEqualTo("P4")
        val cursor = Cursor(pageId = parentPageId, paragraphId = p4.id, charOffset = 1)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = overflowed,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val totalParagraphs = permanentPages.sumOf { it.flow.paragraphs.size }
        assertWithMessage(
            "mid-paragraph 정렬이 실제로 paragraph 를 1개 늘렸어야 한다 — 결과 문서 전 " +
                "PermanentPage 의 flow.paragraphs 총합은 10 → 11"
        ).that(totalParagraphs).isEqualTo(11)

        val anchorAfter = permanentPages.first { it.id == parentPageId }
        assertWithMessage("anchor 말미 문단은 leftPart(\"P\")여야 한다")
            .that(anchorAfter.flow.paragraphs.last().runs.joinToString("") { it.text })
            .isEqualTo("P")

        val newPermanent = permanentPages.first { it.id != parentPageId }
        val newFirstParagraph = newPermanent.flow.paragraphs.first()
        assertWithMessage("새 P' 의 첫 문단은 rightPart(\"4\")여야 한다")
            .that(newFirstParagraph.runs.joinToString("") { it.text }).isEqualTo("4")
        assertWithMessage("rightPart 는 원본 P4 와 다른 신규 ParagraphId 를 가져야 한다(I-D7)")
            .that(newFirstParagraph.id).isNotEqualTo(p4.id)

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // G3-b — splitOrigin 재산출 축: 분할선 Y 는 anchor 자기 좌표계로 산출돼야 한다
    // =================================================================================

    /**
     * mid-paragraph 분할의 `splitOriginPageId` 재산출 기준을 overlay 분배 결과로 판별한다.
     *
     * `LayoutEngine.split` 은 분할선 Y 를 `splitOriginPageId` 의 page-local 좌표로 산출한 뒤,
     * 그 값으로 **anchor PermanentPage 자기 좌표계** 의 overlay 를 분배한다. 따라서 두 좌표계가
     * 일치해야 하며, 정렬 후 캐럿의 실제 표시 위치인 leftPart(= anchor) 가 재산출 기준이어야
     * 한다. 재산출을 rightPart(charOffset 0) 기준으로 잡으면 splitOrigin 이 자식
     * EphemeralPage 가 되어 분할선 Y ≈ 0(자식 상단)이 산출되고, anchor 의 overlay 가 위치와
     * 무관하게 전량 새 P' 로 이관된다.
     *
     * 리터럴: 분할선 Y = 150,000 (4번째 문단 상단). 위 overlay 는 anchor 잔존, 아래 overlay 는
     * 새 P' 로 `translatedY(-150,000)` 이관.
     */
    @Test
    fun `G3-b split line Y must be computed in the anchor page-local space not the child page`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = layoutEngine.applyTextFlowChange(baseDoc, setOf(parentPageId), emptySet())

        // above — 분할선(150,000) 위: 첫 줄 밴드. below — 분할선 아래: 4번째 줄 밴드 내부.
        val above = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 10_000L, right = 10_000L, bottom = 40_000L)
        )
        val below = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 160_000L, right = 10_000L, bottom = 190_000L)
        )
        val documentWithOverlays =
            withAnchorOverlays(overflowed, parentPageId, listOf(above, below))

        val parent = documentWithOverlays.pages.first { it.id == parentPageId } as PermanentPage
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개").that(parent.ephemeralPageIds).hasSize(2)
        val p4 = parent.flow.paragraphs[3]
        assertWithMessage("전제 — 4번째 문단 텍스트는 \"P4\" 여야 한다")
            .that(p4.runs.joinToString("") { it.text }).isEqualTo("P4")

        val cursor = Cursor(pageId = parentPageId, paragraphId = p4.id, charOffset = 1)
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
            "분할선(150,000) 위 overlay 는 anchor 에 잔존해야 한다 — 자식 page-local 기준으로 " +
                "분할선이 산출되면(≈0) 이 overlay 가 새 P' 로 오이관된다"
        ).that(anchorAfter.overlays.map { it.id }).containsExactly(above.id)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다")
            .that(anchorAfter.overlays.single().bounds.top).isEqualTo(10_000L)

        assertWithMessage("분할선 아래 overlay 는 새 P' 로 이관돼야 한다")
            .that(newPermanent.overlays.map { it.id }).containsExactly(below.id)
        assertWithMessage(
            "이관 overlay 는 분할선 만큼 평행 이동해야 한다 — 160,000 - 150,000 = 10,000. " +
                "이 리터럴이 분할선 Y == 150,000(anchor 자기 좌표계)을 고정한다"
        ).that(newPermanent.overlays.single().bounds.top).isEqualTo(10_000L)

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // G3-c — 긴 문단을 뒤쪽에서 쪼개는 일반 국면 (charOffset > 문단길이 / 2)
    // =================================================================================

    /**
     * G3-a 의 `"P4"`(길이 2) + `charOffset 1` 은 leftPart / rightPart 가 모두 길이 1 이라
     * `cursorCharOffset` 이 어느 쪽에 적용돼도 유효한 우연이다. 이 leg 는 길이 10 문단을
     * `charOffset 8` 에서 쪼개 그 우연을 제거한다 — 재산출 기준이 rightPart 면
     * `resolveCaretPosition(rightPart.id, 8)` 이 rightPart 를 **표시하는 페이지**를 기준으로
     * 분할선을 산출하게 되는데, 그 표시 페이지는 anchor 가 아닌 페이지일 수 있어 분할선 Y 가
     * anchor 좌표계와 어긋난다 — 실 RED 축은 표시 페이지 오판별이지, `cursorCharOffset` 이
     * paragraph 길이 범위를 넘어 조용히 clamp 되는 문제가 아니다. leftPart 기준이면
     * 8 == leftPart 길이로 정확히 말미를 가리켜 표시 페이지가 anchor 로 정확히 산출된다.
     */
    @Test
    fun `G3-c long paragraph split past the midpoint keeps the split line at the anchor line band`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument()
        val basePage = baseDoc.pages.first { it.id == parentPageId } as PermanentPage
        // index 3 문단만 길이 10 으로 교체 — 나머지는 원형(1줄/문단) 유지.
        val longParagraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJ")
        val replacedParagraphs = basePage.flow.paragraphs.toMutableList()
            .apply { set(3, longParagraph) }
            .toList()
        val longDoc = LayoutEngineV2Fixtures.replaceParentFlow(baseDoc, basePage, replacedParagraphs)
        val overflowed = layoutEngine.applyTextFlowChange(longDoc, setOf(parentPageId), emptySet())

        val above = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 10_000L, right = 10_000L, bottom = 40_000L)
        )
        val below = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 160_000L, right = 10_000L, bottom = 190_000L)
        )
        val documentWithOverlays =
            withAnchorOverlays(overflowed, parentPageId, listOf(above, below))

        val parent = documentWithOverlays.pages.first { it.id == parentPageId } as PermanentPage
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개").that(parent.ephemeralPageIds).hasSize(2)
        val target = parent.flow.paragraphs[3]
        assertWithMessage("전제 — 4번째 문단은 길이 10 이어야 한다")
            .that(target.runs.joinToString("") { it.text }).isEqualTo("ABCDEFGHIJ")

        // charOffset 8 — 문단 중간이되 뒤쪽(8 > 10/2). leftPart 길이 8, rightPart 길이 2.
        val cursor = Cursor(pageId = parentPageId, paragraphId = target.id, charOffset = 8)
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

        assertWithMessage("anchor 말미 문단은 leftPart(\"ABCDEFGH\")여야 한다")
            .that(anchorAfter.flow.paragraphs.last().runs.joinToString("") { it.text })
            .isEqualTo("ABCDEFGH")
        assertWithMessage("새 P' 의 첫 문단은 rightPart(\"IJ\")여야 한다")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("IJ")

        assertWithMessage("분할선(150,000) 위 overlay 는 anchor 에 잔존해야 한다")
            .that(anchorAfter.overlays.map { it.id }).containsExactly(above.id)
        assertWithMessage(
            "이관 overlay 의 평행 이동량이 분할선 Y == 150,000 임을 고정한다 — rightPart 기준 " +
                "재산출이면 이 값이 달라진다"
        ).that(newPermanent.overlays.single().bounds.top).isEqualTo(10_000L)

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // G3-d — mid 정렬이 자식-origin 으로 재산출되는 국면 (ADR-0033 D2=A 를 mid 축에서 실증)
    // =================================================================================

    /**
     * `overflowDocument`(10 문단, 4-fit, 자식 [4,8)·[8,10)) 위에서 P8(index 7, 첫 자식의
     * 마지막 문단)을 mid(charOffset 1)로 쪼갠다. 재정합 후 anchor 는 11 문단이 되어 자식이
     * [4,8)·[8,11) 로 재산출되고, leftPart("P", 원본 P8 의 [ParagraphId] 승계)는 여전히 첫
     * 자식의 마지막 문단이다 — splitOrigin 재산출 기준(leftPart 말미)이 **자식**으로
     * 재산출되는, G3-a/b/c 에는 없던 국면이다.
     *
     * overlay 는 분배 판정 없이 전량 anchor 잔존해야 한다(D2=A) — 자식-local 분할선(150,000)
     * 으로 오분배하는 현행 결함은 이 leg 가 RED 로 검출한다.
     */
    @Test
    fun `G3-d mid split re-resolving to a child EphemeralPage keeps anchor overlays untouched (D2=A)`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = layoutEngine.applyTextFlowChange(baseDoc, setOf(parentPageId), emptySet())

        val o1 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 100_000L, right = 10_000L, bottom = 150_000L)
        )
        val o2 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 160_000L, right = 10_000L, bottom = 190_000L)
        )
        val documentWithOverlays = withAnchorOverlays(overflowed, parentPageId, listOf(o1, o2))

        val parent = documentWithOverlays.pages.first { it.id == parentPageId } as PermanentPage
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개").that(parent.ephemeralPageIds).hasSize(2)
        val p8 = parent.flow.paragraphs[7]
        assertWithMessage("전제 — 8번째 문단 텍스트는 \"P8\" 여야 한다")
            .that(p8.runs.joinToString("") { it.text }).isEqualTo("P8")

        // P8 mid(charOffset 1) — leftPart 말미가 첫 자식 [4,8) 의 마지막 문단이라 splitOrigin
        // 재산출이 자식으로 향한다(G3-a/b/c 는 모두 anchor 로 재산출되는 국면).
        val cursor = Cursor(pageId = parentPageId, paragraphId = p8.id, charOffset = 1)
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
            "자식-origin(D2=A) — overlay 는 전량 anchor 에 잔존해야 한다(이동 0)"
        ).that(anchorAfter.overlays.map { it.id }).containsExactly(o1.id, o2.id)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다")
            .that(anchorAfter.overlays.map { it.bounds.top }).containsExactly(100_000L, 160_000L)
        assertWithMessage("새 P' 에는 overlay 가 없어야 한다")
            .that(newPermanent.overlays).isEmpty()

        val newFirstParagraph = newPermanent.flow.paragraphs.first()
        assertWithMessage("새 P' 의 첫 문단은 rightPart(\"8\")여야 한다")
            .that(newFirstParagraph.runs.joinToString("") { it.text }).isEqualTo("8")

        DocumentValidator.validate(result.document)
    }
}
