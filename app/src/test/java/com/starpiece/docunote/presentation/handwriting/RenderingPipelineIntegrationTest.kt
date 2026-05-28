package com.starpiece.docunote.presentation.handwriting

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Handwriting RenderingPipeline 통합 테스트 — Page-First Domain Model 정합.
 *
 * # legacy → mapping
 *
 * legacy 손글씨 통합 검증은 다음 legacy entity / API 에 의존:
 *
 * - [com.starpiece.docunote.domain.document.model.DrawingElement] — 폐기, [com.starpiece.docunote.domain.document.model.StrokeElement]
 *   가 대체.
 * - `HandwritingTestUtils.createTestStroke(...)` — 폐기, `createTestStrokeElement(...)` 가
 *   대체.
 * - `HandwritingRenderer.renderDrawingElement(...)` — 폐기, [com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer]
 *   는 StrokeElement 단위 dispatch.
 * - legacy `Document.sections[0].paragraphs[0]` 경로 — 폐기, 는 `Document.pages[0]` (PermanentPage
 *   cast) + `flow.paragraphs` + Page.overlays (StrokeElement) 분리.
 *
 * 손글씨 통합 검증은 [com.starpiece.docunote.presentation.rendering.integration.RenderingPipelineIntegrationTest]
 * 의 stroke overlay 영역 + 별도 sub-issue (HandwritingRenderer 단위 + StrokeElement bounds 검증) 으로
 * 분리됩니다.
 *
 * 본 placeholder 는 손글씨 통합 test 재설계 명세 가 확정될 때까지 @Ignore. helper
 * (`createTestStrokeElement` / `strokeElementsAreSimilar`) 는 재설계 시점에 직접 호출됩니다.
 */
@RunWith(RobolectricTestRunner::class)
@Ignore("v2 손글씨 통합 test 재설계 (별도 sub-issue 재설계 예정)")
class RenderingPipelineIntegrationTest : BaseTest() {

    @Test
    fun `placeholder — 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
