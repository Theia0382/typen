package com.starpiece.docunote.domain.layout.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test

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
 * 기존 promote / split / merge 시나리오 fixture 는 재사용하지 않습니다 (엔진 산출물과 형태가
 * 달라 false-green 재생산 — 별도 fixture 신설 없이 [LayoutEngineV2Fixtures] 만으로 충분).
 *
 * # 검증 범위
 *
 * - 경로 (a): [LayoutEngineImpl.applyTextFlowChange] — 텍스트 편집 reflow.
 * - 경로 (b): [LayoutEngineImpl.layoutDocument] — 전체 재계산 (`EditorEngineImpl.undo` /
 *   `.redo` / `.executeRollbackToSnapshot` 모두 이 호출로 위임되므로 여기서 대표 검증).
 * - 경로 (c): [EditorEngineImpl.execute] 의 [EditorCommand.AddOverlay] — 비텍스트 mutation
 *   (손글씨 / 도형 / 이미지 3 종) 을 오버플로 문서의 PermanentPage 대상에 추가. EphemeralPage
 *   대상 추가는 격상(promote) 트리거 분기라 텍스트 흐름과 별개 경로이므로 본 가드 영역 외
 *   (`EditorEngineImpl.kt:41,:86` KDoc §5).
 *
 * # 본 영역 외
 *
 * - promote / split / merge 적용 후 재검증 (경로 c 의 격상 파급) — 별도 가드 영역
 * - 렌더 정합 축 — `presentation/rendering` 의 `DefaultPageRendererTest` 계열
 */
class AutoCreationValidatorCrossCheckTest {

    private fun newEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = cacheConfig
    )

    /**
     * 4 fit/page (height 200,000 EMU / lineHeight 50,000 EMU), 10 paragraph → 자식
     * EphemeralPage 2 개, 첫 자식 start=(4,0) (fit 경계 — 0 이 아님).
     */
    private fun overflowDocument(): Pair<Document, PageId> {
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = paragraphs)
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return doc to page.id
    }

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

        DocumentValidator.validate(result)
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

        DocumentValidator.validate(result)
    }

    // ============================================================
    // 경로 (c) — executeAddOverlay 비텍스트 mutation (Stroke / Shape / Image)
    // ============================================================

    @Test
    fun `path c — executeAddOverlay non-text mutation on overflow PermanentPage preserves DocumentValidator pass`() {
        val engine = newEngine()
        val (doc, pageId) = overflowDocument()
        val overflowed = engine.layoutDocument(doc)
        val editorEngine = EditorEngineImpl(layoutEngine = engine)
        val parent = overflowed.pages.first { it.id == pageId } as PermanentPage
        // 비공허 사전 단언 — 픽스처의 fit 산식이 바뀌어 자식 chain 이 형성되지 않으면 이 가드는
        // "자식 0개 문서에 overlay 추가"를 검증하는 공허 가드로 조용히 전락한다. 경로 (a)/(b) 와
        // 동일한 전제 단언을 여기서도 건다.
        assertThat(parent.ephemeralPageIds).isNotEmpty()
        val cursor = Cursor(
            pageId = pageId,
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
                pageId = pageId,
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )
        assertThat(strokeResult.outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        current = strokeResult.document
        DocumentValidator.validate(current)

        val shapeResult = editorEngine.execute(
            document = current,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                pageId = pageId,
                element = EditorEngineFixtures.newShapeOverlay()
            )
        )
        assertThat(shapeResult.outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        current = shapeResult.document
        DocumentValidator.validate(current)

        val imageResult = editorEngine.execute(
            document = current,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                pageId = pageId,
                element = EditorEngineFixtures.newImageOverlay()
            )
        )
        assertThat(imageResult.outcome).isInstanceOf(ExecutionOutcome.OverlayAdded::class.java)
        current = imageResult.document
        DocumentValidator.validate(current)
    }
}
