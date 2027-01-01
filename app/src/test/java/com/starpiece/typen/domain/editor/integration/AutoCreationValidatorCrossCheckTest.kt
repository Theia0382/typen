package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * Auto-Creation (실 [LayoutEngineImpl] 구동) 산출물 × [DocumentValidator] 교차 검증.
 *
 * 자식 EphemeralPage chain 을 생산하는 경로 3 종의 산출 [Document] 가 전량
 * [DocumentValidator.validate] 를 통과함을 확인합니다 (재발 방지 통합 가드 — ADR-0023 D1
 * 합집합 모델의 실증).
 *
 * # 오라클 규율
 *
 * 입력은 [MockTextMeasurement] + [MockSingleLineBreaker] 로 구동한 실 [LayoutEngineImpl]
 * 산출물만 사용합니다 (측정 double 은 도메인 인터페이스의 대역일 뿐 문서 픽스처가 아닙니다 —
 * `LayoutEngineImplAutoCreationTest.kt:41-47` 선례). 손조립 strict cover 전제 stub 을 보유한
 * 기존 promote 시나리오 fixture 는 재사용하지 않습니다 (엔진 산출물과 형태가
 * 달라 false-green 재생산 — 별도 fixture 신설 없이 [LayoutEngineV2Fixtures] 만으로 충분).
 *
 * # 검증 범위
 *
 * - 경로 (a): [LayoutEngineImpl.applyTextFlowChange] — 텍스트 편집 reflow.
 * - 경로 (b): [LayoutEngineImpl.layoutDocument] — 전체 재계산 (`UndoHistory.undo` /
 *   `.redo` / `.rollbackTo` 모두 이 호출로 위임되므로 여기서 대표 검증).
 * - 경로 (c): [EditorEngineImpl.execute] 의 [EditorCommand.AddOverlay] — 비텍스트 mutation
 *   (손글씨 / 도형 / 이미지 3 종) 을 오버플로 문서의 PermanentPage 대상에 추가. EphemeralPage
 *   대상 추가는 격상(promote) 트리거 분기라 텍스트 흐름과 별개 경로이므로 본 가드 영역 외
 *   (`OverlayEditing` 클래스 KDoc 의 격상 트리거 절).
 *
 * # 본 영역 외
 *
 * - promote 적용 후 재검증 (경로 c 의 격상 파급) — 별도 가드 영역
 * - 렌더 정합 축 — `core/rendering` 의 `DefaultPageRendererTest` 계열
 */
class AutoCreationValidatorCrossCheckTest {

    private fun newEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = cacheConfig,
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /** [LayoutEngineV2Fixtures.overflowDocument] 위임. */
    private fun overflowDocument(): Pair<Document, PageId> = LayoutEngineV2Fixtures.overflowDocument()

    // ============================================================
    // 경로 (a) — applyTextFlowChange
    // ============================================================

    @Test
    fun `path a — applyTextFlowChange overflow output passes DocumentValidator`() {
        val engine = newEngine()
        val (doc, pageId) = overflowDocument()

        val result = engine.applyTextFlowChange(doc, setOf(pageId), emptySet())

        // 실물 오버플로 산출 사전 확인 — 자식 chain 미형성이면 본 가드가 공허해진다.
        val parent = result.pages.first { it.id == pageId } as PermanentPage
        assertThat(parent.ephemeralPageIds).isNotEmpty()

        DocumentValidator.create().validate(result)
    }

    // ============================================================
    // 경로 (b) — layoutDocument (Undo / Redo / RollbackToSnapshot 위임 대상)
    // ============================================================

    @Test
    fun `path b — layoutDocument overflow output passes DocumentValidator`() {
        val engine = newEngine()
        val (doc, pageId) = overflowDocument()

        val result = engine.layoutDocument(doc)

        val parent = result.pages.first { it.id == pageId } as PermanentPage
        assertThat(parent.ephemeralPageIds).isNotEmpty()

        DocumentValidator.create().validate(result)
    }

    // ============================================================
    // 경로 (c) — AddOverlay 비텍스트 mutation (Stroke / Shape / Image)
    // ============================================================

    @Test
    fun `path c — AddOverlay non-text mutation on overflow PermanentPage preserves DocumentValidator pass`() {
        val engine = newEngine()
        val (doc, pageId) = overflowDocument()
        val overflowed = engine.layoutDocument(doc)
        val editorEngine = EditorEngineImpl(layoutEngine = engine, pageTranslation = DefaultElementPageTranslation())
        val parent = overflowed.pages.first { it.id == pageId } as PermanentPage
        // 비공허 사전 단언 — 픽스처의 fit 산식이 바뀌어 자식 chain 이 형성되지 않으면 이 가드는
        // "자식 0개 문서에 overlay 추가"를 검증하는 공허 가드로 조용히 전락한다. 경로 (a)/(b) 와
        // 동일한 전제 단언을 여기서도 건다.
        assertThat(parent.ephemeralPageIds).isNotEmpty()
        val cursor = Cursor(
            paragraphId = parent.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        var current = overflowed

        val strokeResult = editorEngine.execute(
            document = current,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(pageId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )
        assertThat(strokeResult.outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        current = strokeResult.document
        DocumentValidator.create().validate(current)

        val shapeResult = editorEngine.execute(
            document = current,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(pageId),
                element = EditorEngineFixtures.newShapeOverlay()
            )
        )
        assertThat(shapeResult.outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        current = shapeResult.document
        DocumentValidator.create().validate(current)

        val imageResult = editorEngine.execute(
            document = current,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(pageId),
                element = EditorEngineFixtures.newImageOverlay()
            )
        )
        assertThat(imageResult.outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        current = imageResult.document
        DocumentValidator.create().validate(current)
    }
}
