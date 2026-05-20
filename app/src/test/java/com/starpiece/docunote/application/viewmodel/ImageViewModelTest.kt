package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test

/**
 * ImageViewModel 단위 테스트 — v2 Page-First Domain Model 정합 (DOCUNOTE-178 Stage 4c).
 *
 * # v1 → v2 mapping (UDQ-8 = A 정합, 보강 §4.2.6)
 *
 * v1 의 [ImageViewModel] 단위 검증은 다음 v1 entity / API 에 의존:
 *
 * - **[com.starpiece.docunote.domain.editor.TextEditorEngine] 폐기** — v2 에서는
 *   [com.starpiece.docunote.application.viewmodel.EditorViewModel] 가 [com.starpiece.docunote.domain.editor.EditorEngine.execute]
 *   dispatch 의 SSoT. ImageViewModel 은 EditorViewModel 을 ctor 의존성으로 받음.
 * - **`textEditorEngine.getCursorPosition()` 폐기** — v2 cursor 상태는 [com.starpiece.docunote.domain.editor.Cursor]
 *   immutable + EditorViewModel.cursor StateFlow.
 * - **`CursorPosition.paragraph` (instance) 폐기** — v2 [Cursor.paragraphId]
 *   ([com.starpiece.docunote.domain.document.model.ParagraphId]) 로 대체.
 * - **v1 `ImageEngine.insertImage(uri, paragraph)` 폐기** — v2 [com.starpiece.docunote.domain.image.ImageEngine.buildImage]
 *   builder + 호출자 (ImageViewModel) 가 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay]
 *   dispatch (보강 §4.2.4 / `ImageEngine.kt` L72 정합).
 *
 * v2 시그니처 (정확 / 보강 §4.2.6):
 * ```
 * ImageViewModel(
 *     imageEngine: ImageEngine,                     // v2 — buildImage builder only
 *     editorViewModel: EditorViewModel,             // v2 — EditorCommand dispatch SSoT
 *     contentResolver: ContentResolver,             // SAF (변경 없음)
 *     dpi: Float,                                   // EMU 변환용 (변경 없음)
 *     imageByteSink: ImageByteSink = ImageByteSink.NOOP  // v2 신설 — media/ 파트 byte 등록
 * )
 * ```
 *
 * v2 mock 검증 패턴 (보강 §4.2.6):
 * ```
 * verify { imageEngine.buildImage(...) }
 * verify { editorViewModel.dispatch(
 *     match { it is EditorCommand.AddOverlay && it.element is ImageElement }
 * ) }
 * ```
 *
 * v1 test 의 모든 시나리오 (상태 머신 / select / move / resize / rotate / delete / hitTest /
 * AddOverlay dispatch 검증) 는 v2 mock 패턴 기반으로 재설계되어야 합니다 (별도 sub-issue —
 * EditorViewModel mock 인프라 + AddOverlay dispatch verify pattern + StateFlow 검증).
 *
 * # R10 Critical (보강 §5.2)
 *
 * Stage 4c primary risk = ViewModel mock dispatch 정확성. v2 EditorViewModel mock 의 dispatch
 * 호출 시그니처가 EditorCommand sealed 의 정확한 자식 (AddOverlay) 매칭이어야 runtime PASS.
 *
 * 본 placeholder 는 v2 ImageViewModel 재설계 명세 가 확정될 때까지 @Ignore. v2 통합 검증은
 * 별도 sub-issue (EditorViewModel mock 인프라 도입 후) 에서 수행 예정.
 */
@Ignore("v2 ImageViewModel + EditorCommand.AddOverlay dispatch 검증 재설계 — DOCUNOTE-178 Stage 4c (별도 sub-issue 재설계 예정)")
class ImageViewModelTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
