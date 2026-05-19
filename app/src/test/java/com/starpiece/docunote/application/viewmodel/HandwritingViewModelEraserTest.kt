package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test

/**
 * HandwritingViewModel 지우개 기능 단위 테스트 — v2 Page-First Domain Model 정합
 * (DOCUNOTE-178 Stage 4c).
 *
 * # v1 → v2 mapping (UDQ-8 = A 정합, 보강 §4.2.6)
 *
 * v1 의 [HandwritingViewModel] Eraser 단위 검증은 다음 v1 entity / API 에 의존:
 *
 * - **[com.starpiece.docunote.domain.editor.TextEditorEngineImpl] 폐기** — v2 에서는
 *   [com.starpiece.docunote.application.viewmodel.EditorViewModel] 가 dispatch SSoT.
 * - **[com.starpiece.docunote.domain.document.model.DrawingElement] 폐기** — v2
 *   [com.starpiece.docunote.domain.document.model.StrokeElement] 가 대체.
 * - **[com.starpiece.docunote.domain.document.model.Section] 폐기** — v2
 *   [com.starpiece.docunote.domain.document.model.PermanentPage] 가 대체.
 * - **v1 `Stroke` 단독 클래스 폐기** — v2 StrokeElement 가 inline points 보유 (D4 결정).
 * - **v1 `eraseDrawingElementsAt(...)` 시그니처** — v2 [HandwritingViewModel.eraseStrokeElementsAt]
 *   (pageId / eraserCenterX / eraserCenterY / eraserRadius) 로 시그니처 변경.
 *
 * # R10 보고 — EditorCommand.RemoveOverlay 부재 (보강 §4.2.5 / §4.2.6 R10 Critical)
 *
 * v2 [com.starpiece.docunote.domain.editor.EditorCommand] sealed 안에 **RemoveOverlay 자식이
 * 부재합니다** (Planning 보강 §4.2.5 의 16 자식 표 정합 — Undo / Redo / RollbackToSnapshot 포함
 * 16 자식 만 정의되어 있음, RemoveOverlay 없음).
 *
 * v2 [HandwritingViewModel.eraseStrokeElementsAt] (`HandwritingViewModel.kt` L228) 의 구현은
 * 이 부재를 우회하여 다음 path 로 처리 — **`editorViewModel.setDocument(newDocument, cursor,
 * selection)` 직접 호출**. 이는 EditorCommand dispatch 단일 진입점 정책 (Editor spec v0.3
 * §10.1) 의 우회 path 이며, UndoStack snapshot 추가가 발생하지 않습니다 (Undo 영역의 Eraser
 * 동작 미지원).
 *
 * **본 Stage 4 영역 (compile 통과까지) 의 처리**:
 * - test 측 임시 처리 = **placeholder + @Ignore** (본 파일). v2 Eraser dispatch 시나리오 검증은
 *   v2 RemoveOverlay command 신설 또는 setDocument 직접 path 의 정합 검증 영역으로 분리.
 * - 실 코드 결함 보고 = 본 KDoc 의 R10 영역 + Stage 4 Worklog 의 R10 처리 명세 § 참조.
 *
 * **본 Stage 4 가 main code 변경 0 원칙** (`task.md` Stage 4 명세) 정합으로 v2 RemoveOverlay
 * 신설 또는 Eraser dispatch path 통합 (EditorCommand 신설 + executeRemoveOverlay 신설) 은
 * 별도 sub-issue 영역으로 후속 처리. 본 Stage 4 의 책임 = compile 0 도달 + R10 명시 보고.
 *
 * v1 test 의 모든 시나리오 (기하 교차 / 지우개 반경 / 존재하지 않는 paragraph / Stroke 교차
 * 알고리즘) 는 v2 의 새 시그니처 (StrokeElement / pageId / eraseStrokeElementsAt) 기반으로
 * 재설계되어야 합니다 (별도 sub-issue — RemoveOverlay command 추가 결정 + dispatch path 정합).
 */
@Ignore("v2 HandwritingViewModel Eraser 재설계 — DOCUNOTE-178 Stage 4c (R10 — EditorCommand.RemoveOverlay 부재 영역, 별도 sub-issue 재설계 예정)")
class HandwritingViewModelEraserTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정 (R10 RemoveOverlay 부재 영역)`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
