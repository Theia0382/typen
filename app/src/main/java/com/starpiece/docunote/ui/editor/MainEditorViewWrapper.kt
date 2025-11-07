package com.starpiece.docunote.ui.editor

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.starpiece.docunote.BuildConfig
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
    // DOCUNOTE-87 Stage 2: StateFlow를 Compose State로 변환
    // Context7 공식 패턴: collectAsState()로 변환하여 recomposition 트리거
    val renderingState by renderingViewModel.renderingState.collectAsState()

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
            // DOCUNOTE-87 Stage 2: update 블록 구현 (서식 버튼 복구)
            // Context7 공식 패턴: "As state is read here, AndroidView will recompose"

            // ✅ State를 읽어 recomposition 트리거
            val currentRenderVersion = renderingState.renderVersion
            val currentInputMode = renderingState.inputMode

            // DOCUNOTE-87 Stage 10: InputMode에 따른 터치 이벤트 제어
            // 손글씨 모드: MainEditorView 터치 비활성화 → InteractiveHandwritingCanvas가 터치 받음
            // 텍스트 모드: MainEditorView 터치 활성화 → 커서 이동 등
            when (currentInputMode) {
                com.starpiece.docunote.presentation.input.InputMode.HandwritingInput -> {
                    view.isEnabled = false
                    view.isClickable = false
                }
                com.starpiece.docunote.presentation.input.InputMode.TextInput -> {
                    view.isEnabled = true
                    view.isClickable = true
                }
                com.starpiece.docunote.presentation.input.InputMode.ShapeDrawing -> {
                    view.isEnabled = false
                    view.isClickable = false
                }
            }

            // ✅ Canvas 기반 View는 명시적 invalidate() 호출 필수
            // MainEditorView.onDraw() → RenderingPipeline.render() 호출됨
            view.invalidate()

            // 디버깅용 로그 (검증 시 확인)
            if (BuildConfig.DEBUG) {
                Log.d("MainEditorViewWrapper",
                    "Update triggered: renderVersion=$currentRenderVersion, " +
                    "inputMode=${currentInputMode.displayName()}, " +
                    "enabled=${view.isEnabled}, clickable=${view.isClickable}")
            }
        },
        modifier = modifier
    )
}
