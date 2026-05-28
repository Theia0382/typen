package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test

/**
 * StrokeEngine Document 통합 테스트 — Page-First Domain Model 정합 .
 *
 * # legacy → mapping
 *
 * legacy StrokeEngine Document 통합 검증은 다음 legacy entity / API 에 의존:
 *
 * - [com.starpiece.docunote.domain.document.model.DrawingElement] — 폐기, [com.starpiece.docunote.domain.document.model.StrokeElement]
 *   (PageElement sealed 자식 1/3) 가 대체.
 * - [com.starpiece.docunote.domain.document.model.Section] — 폐기, [com.starpiece.docunote.domain.document.model.PermanentPage]
 *   가 대체.
 * - `Document.addSection` / `Section.addParagraph` / `Paragraph.addElement` 등의 legacy mutation
 *   API — 폐기, 는 immutable copy-on-write 패턴 + [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay]
 *   dispatch.
 * - StrokeEngine 시그니처 — 시그니처가 축소되었습니다 (`startStroke`, `addPoint`, `endStroke`
 *   세 메서드 만).
 *
 * StrokeEngine 통합 검증은 [com.starpiece.docunote.presentation.handwriting.RenderingPipelineIntegrationTest]
 * (해당 stroke overlay 렌더 통합) 영역 + 별도 sub-issue (StrokeEngine 단위 + EditorEngine.execute(AddOverlay)
 * dispatch 통합) 영역으로 분리됩니다.
 *
 * 본 placeholder 는 StrokeEngine 통합 test 재설계 명세 가 확정될 때까지 @Ignore.
 */
@Ignore("v2 StrokeEngine Document 통합 test 재설계")
class StrokeEngineIntegrationTest : BaseTest() {

    @Test
    fun `placeholder — 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
