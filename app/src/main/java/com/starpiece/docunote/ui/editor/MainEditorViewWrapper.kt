package com.starpiece.docunote.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.starpiece.docunote.presentation.view.MainEditorView
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel

/**
 * MainEditorView AndroidView 래퍼 (Phase 3 Stage 4)
 *
 * 책임:
 * - MainEditorView를 Compose UI에 통합
 * - Specialized ViewModels 설정
 * - RenderingPipeline 초기화
 *
 * Phase 3 Hybrid 아키텍처:
 * - EditorScreen (Compose) → MainEditorViewWrapper (AndroidView) → MainEditorView (View)
 * - Phase 4에서 MainEditorView를 완전히 Compose로 전환 예정
 *
 * 사용 예시:
 * ```kotlin
 * EditorScreen {
 *     Row {
 *         PageThumbnailPanel()
 *         MainEditorViewWrapper(
 *             cursorViewModel = cursorViewModel,
 *             renderingViewModel = renderingViewModel,
 *             paragraphViewModel = paragraphViewModel,
 *             legacyViewModel = editorViewModel,
 *             modifier = Modifier.weight(1f)
 *         )
 *         ToolbarPanel()
 *     }
 * }
 * ```
 *
 * @param cursorViewModel 커서 관리 ViewModel (Specialized)
 * @param renderingViewModel 렌더링 관리 ViewModel (Specialized)
 * @param paragraphViewModel 단락 관리 ViewModel (Specialized)
 * @param legacyViewModel 레거시 EditorViewModel (호환성 유지용, Phase 4 제거 예정)
 * @param modifier Compose Modifier
 *
 * @see MainEditorView
 * @see EditorScreen
 */
@Composable
fun MainEditorViewWrapper(
    cursorViewModel: CursorViewModel,
    renderingViewModel: RenderingViewModel,
    paragraphViewModel: ParagraphViewModel,
    legacyViewModel: EditorViewModel,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { context ->
            MainEditorView(context).apply {
                // Phase 2 호환성: 레거시 ViewModel 설정
                // Phase 4에서 제거 예정
                this.viewModel = legacyViewModel
                this.renderingPipeline = legacyViewModel.renderingPipeline

                // Phase 3: Specialized ViewModels 설정 (DOCUNOTE-64 Stage 5)
                this.setup(
                    cursor = cursorViewModel,
                    rendering = renderingViewModel,
                    paragraph = paragraphViewModel
                )

                // DOCUNOTE-87 Stage 1: 포커스 비활성화 (텍스트 입력 복구)
                // MainEditorView는 렌더링만 담당, 포커스 불필요
                // 텍스트 입력은 InvisibleIMEEditText가 담당
                this.isFocusable = false
                this.isFocusableInTouchMode = false
                // isClickable은 유지 (터치 이벤트 수신 필요)
            }
        },
        update = { view ->
            // State 변경 시 View 업데이트
            // Phase 3: 현재는 필요 없음 (ViewModel이 StateFlow로 자동 업데이트)
            // Phase 4: Compose 전환 시 이 블록 사용
        },
        modifier = modifier
    )
}
