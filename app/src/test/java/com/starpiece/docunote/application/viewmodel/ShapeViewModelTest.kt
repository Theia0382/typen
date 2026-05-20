package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test

/**
 * ShapeViewModel 단위 테스트 — v2 Page-First Domain Model 정합 (DOCUNOTE-178 Stage 4c).
 *
 * # v1 → v2 mapping (UDQ-8 = A 정합, 보강 §4.2.3 / §4.2.6)
 *
 * v1 의 [ShapeViewModel] 단위 검증은 다음 v1 entity / API 에 의존:
 *
 * - **[com.starpiece.docunote.domain.editor.TextEditorEngine] 폐기** — v2 에서는
 *   [com.starpiece.docunote.application.viewmodel.EditorViewModel] 가 [com.starpiece.docunote.domain.editor.EditorEngine.execute]
 *   dispatch 의 SSoT.
 * - **`textEditorEngine.getCursorPosition()` 폐기** — v2 [Cursor] immutable + EditorViewModel.cursor
 *   StateFlow.
 * - **`CursorPosition.paragraph` (instance) 폐기** — v2 [Cursor.paragraphId] 로 대체.
 * - **v1 `ShapeEngine.createShape(type, start, end, paragraph)` 폐기** — v2 [com.starpiece.docunote.domain.shape.ShapeEngine.buildShape]
 *   builder (`ShapeEngine.kt` L73, 보강 §4.2.3 정합) — paragraph 인자 폐기. 호출자가
 *   [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] dispatch.
 *
 * v2 시그니처 (정확 / 보강 §4.2.3):
 * ```
 * shapeEngine.buildShape(
 *     type: ShapeType,
 *     startEMU: PointEMU,
 *     endEMU: PointEMU,
 *     style: ShapeStyle = ShapeStyle.DEFAULT,
 *     zOrder: Int = 0
 * ): ShapeElement  // — Document mutation 책임 X
 *
 * editorViewModel.dispatch(
 *     EditorCommand.AddOverlay(
 *         pageId = targetPageId,
 *         element = shapeElement  // PageElement 자식
 *     )
 * )
 * ```
 *
 * v2 mock 검증 패턴 (보강 §4.2.6):
 * ```
 * verify { shapeEngine.buildShape(any(), any(), any(), any(), any()) }
 * verify { editorViewModel.dispatch(
 *     match { it is EditorCommand.AddOverlay && it.element is ShapeElement }
 * ) }
 * ```
 *
 * v1 test 의 모든 시나리오 (상태 머신 / startDrawing / updateDrawing / commitShape /
 * cancelDrawing / select / delete / hitTest / setShapeType / setStyle) 는 v2 mock 패턴 기반
 * 으로 재설계되어야 합니다 (별도 sub-issue — EditorViewModel mock 인프라 + AddOverlay
 * dispatch verify pattern + StateFlow 검증).
 *
 * # R10 Critical (보강 §5.2)
 *
 * Stage 4c primary risk = ShapeViewModel mock dispatch 정확성. v2 EditorViewModel mock 의
 * dispatch 호출 시그니처가 EditorCommand sealed 의 정확한 자식 (AddOverlay) 매칭이어야 runtime
 * PASS. v1 의 paragraph 인자 누락은 compile 정합이 보장하지만 runtime 시 ShapeElement bounds
 * 산출 의도 검증이 별도 필요.
 *
 * 본 placeholder 는 v2 ShapeViewModel 재설계 명세 가 확정될 때까지 @Ignore.
 */
@Ignore("v2 ShapeViewModel + EditorCommand.AddOverlay dispatch 검증 재설계 — DOCUNOTE-178 Stage 4c (별도 sub-issue 재설계 예정)")
class ShapeViewModelTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
