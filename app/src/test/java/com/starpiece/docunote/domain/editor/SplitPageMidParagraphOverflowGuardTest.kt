package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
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
 */
class SplitPageMidParagraphOverflowGuardTest {

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    // =================================================================================
    // G3 — mid-paragraph 정렬 + 오버플로 자식 보유 anchor 위 분할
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
}
