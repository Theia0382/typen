package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 오버플로 자식 [EphemeralPage] id 안정화가 커서 표시 페이지의 dangling 참조를 자동 해소하는지
 * 확인하는 흡수 검증 가드 — 순수 JVM 도메인 결정론.
 *
 * [Cursor] 는 페이지 정체를 보유하지 않으며(ADR-0031, ADR-0037), 표시 페이지는
 * `LayoutEngine.resolveCaretPosition` 이 [Cursor.paragraphId] 로부터 소비 시점에 산출하는
 * 유일 권위다. 편집 엔진의 InsertText 실행 경로(`TextEditing.insertText`)는 `charOffset` 전진
 * 외에 paragraphId 를 갱신하지 않으므로, 자식 id 가 매 reflow 마다
 * 전량 재발급되면 이 표시 권위 산출이 reflow 직후 문서 어디에도 존재하지 않는 참조(dangling)를
 * 가리키게 되고, 이미지 삽입 대상 해석 등 그 산출을 조회하는 호출자가 조용히 폴백한다.
 *
 * 자식 chain **길이가 불변인 reflow** 한정으로 순번 재사용은 커서가 가리키던 자식 id 를 그대로
 * 보존해 dangling 을 원천 소멸시킨다. chain 이 줄어드는 reflow 는 pool 말미 id 가 소멸하므로
 * 이 흡수 범위 밖이다 — 커서가 그 말미 자식을 가리킨 상태의 chain 축소는 잔존 결함으로 별도
 * 기록한다.
 */
class EphemeralIdCursorAbsorptionTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    @Test
    fun `T-P2 - chain 길이 불변 InsertText 후 자식을 가리키던 커서 표시 페이지는 문서에 존속한다`() {
        val engine = newEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = engine, pageTranslation = DefaultElementPageTranslation())

        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()

        val overflowed = engine.applyTextFlowChange(doc, setOf(pageId), emptySet())
        val parent = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개")
            .that(parent.ephemeralPageIds).hasSize(2)

        // 커서가 말미 자식(= pool 말미)을 가리킨 상태를 각인한다 — 이 leg 는 chain 길이 불변
        //   조건(아래 전제 단언)이라 pool 말미도 소멸하지 않는다. chain 이 줄어드는 reflow 에서
        //   pool 말미 id 가 소멸하는 축은 흡수 범위 밖이다(잔존 기록 대상).
        val lastChildId = parent.ephemeralPageIds.last()
        val lastChild = overflowed.pages.first { it.id == lastChildId } as EphemeralPage
        val targetParagraph = parent.flow.paragraphs[lastChild.flowRange.startParaIndex]
        val cursor = Cursor(paragraphId = targetParagraph.id, charOffset = 0)

        val result = editorEngine.execute(
            document = overflowed,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText(text = "X")
        )

        val resultParent = result.document.pages.first { it.id == pageId } as PermanentPage
        assertWithMessage("전제 — InsertText 는 chain 길이를 바꾸지 않아야 한다(흡수 조건)")
            .that(resultParent.ephemeralPageIds).hasSize(2)

        // real LayoutEngineImpl 이므로 표시 권위 재산출로 전제를 검증한다 — InsertText 는
        // paragraphId 를 갱신하지 않으므로(charOffset 전진만) 표시 페이지도 각인한 자식
        // (lastChildId) 그대로여야 한다.
        val displayAfterInsert = engine.resolveCaretPosition(
            document = result.document,
            paragraphId = result.cursor.paragraphId,
            charOffset = result.cursor.charOffset,
            affinity = result.cursor.affinity
        )
        assertWithMessage(
            "전제 — InsertText 이후에도 cursor 의 표시 페이지는 각인한 자식(lastChildId) 이어야 " +
                "한다. 이 전제가 깨지면 아래 단언의 대상이 '각인한 자식 id' 가 아니게 되어 가드가 " +
                "무력화되므로 먼저 실패시킨다"
        ).that(displayAfterInsert?.pageId).isEqualTo(lastChildId)

        assertWithMessage(
            "각인한 자식 id 는 InsertText 이후에도 문서 전체에서 발견돼야 한다(dangling 소멸) — " +
                "reflow 마다 자식 id 를 전량 재발급하면 이 id 가 결과 문서 어디에도 남지 않는다"
        ).that(result.document.pages.map { it.id }).contains(lastChildId)
    }
}
