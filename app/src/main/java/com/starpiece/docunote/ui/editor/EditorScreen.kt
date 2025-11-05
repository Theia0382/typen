package com.starpiece.docunote.ui.editor

import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.starpiece.docunote.presentation.manager.DocumentManager
import com.starpiece.docunote.presentation.view.MainEditorView
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.FormattingViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel

/**
 * 메인 에디터 화면 (Phase 2: UI Shell Composable 전환)
 *
 * 책임:
 * - 3단 레이아웃 구성 (PageThumbnail, Editor, Toolbar)
 * - ViewModel StateFlow → Compose State 통합
 * - MainEditorView AndroidView 래핑 (임시, Phase 3-4에서 전환)
 *
 * Phase 2 Hybrid 아키텍처:
 * - UI Shell: Compose (Preview 가능)
 * - Core Canvas: View (AndroidView 래핑, Preview 불가)
 *
 * ## Stage 5: StateFlow 통합 검증 및 최적화
 *
 * **Recomposition 최적화 전략**:
 * - StateFlow를 collectAsState()로 Compose State 변환
 * - 자식 Composable (ToolbarPanel, PageThumbnailPanel)에서 필요한 속성만 추출
 * - 자식 Composable이 derivedStateOf로 세밀한 제어 수행
 * - SideEffect로 recomposition 횟수 추적
 *
 * **성능 목표**:
 * - 탭 전환: < 5회 recomposition
 * - 서식 변경: 전체 화면 recomposition 없음
 * - 페이지 선택: MainEditorView recomposition 없음
 *
 * @param documentManager 문서 관리 ViewModel
 * @param cursorViewModel 커서 상태 ViewModel
 * @param textInputViewModel 텍스트 입력 ViewModel
 * @param formattingViewModel 서식 상태 ViewModel
 * @param paragraphViewModel 단락 관리 ViewModel
 * @param renderingViewModel 렌더링 상태 ViewModel
 * @param legacyViewModel 레거시 ViewModel (Phase 4 제거 예정)
 */
@Composable
fun EditorScreen(
    documentManager: DocumentManager,
    cursorViewModel: CursorViewModel,
    textInputViewModel: TextInputViewModel,
    formattingViewModel: FormattingViewModel,
    paragraphViewModel: ParagraphViewModel,
    renderingViewModel: RenderingViewModel,
    legacyViewModel: com.starpiece.docunote.presentation.viewmodel.EditorViewModel
) {
    // Stage 5: Recomposition 추적
    val recompositionCount = remember { mutableIntStateOf(0) }
    SideEffect {
        recompositionCount.intValue++
        Log.d("Compose_EditorScreen", "Recomposition count: ${recompositionCount.intValue}")
    }

    // StateFlow → Compose State 변환
    val renderingState by renderingViewModel.renderingState.collectAsState()
    val cursorState by cursorViewModel.cursorState.collectAsState()
    val formattingState by formattingViewModel.formattingState.collectAsState()
    val documentState by documentManager.documentState.collectAsState()
    val inputState by textInputViewModel.inputState.collectAsState()

    // 3단 레이아웃
    Row(modifier = Modifier.fillMaxSize()) {
        // 좌측: 페이지 썸네일 패널 (Stage 3 구현 완료)
        com.starpiece.docunote.ui.thumbnail.PageThumbnailPanel(
            modifier = Modifier
                .width(120.dp)
                .fillMaxHeight(),
            documentState = documentState,
            onPageSelected = { pageNumber ->
                // TODO: Phase 3 - DocumentManager.navigateToPage(pageNumber)
            }
        )

        // 중앙: 메인 에디터 (AndroidView 래핑)
        AndroidView(
            factory = { context ->
                MainEditorView(context).apply {
                    // ViewModel 연결 (기존 패턴 유지)
                    this.viewModel = legacyViewModel
                    this.renderingPipeline = legacyViewModel.renderingPipeline
                    this.setup(
                        cursor = cursorViewModel,
                        rendering = renderingViewModel,
                        paragraph = paragraphViewModel
                    )
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )

        // 우측: 툴바 패널 (Stage 2 구현 완료)
        com.starpiece.docunote.ui.toolbar.ToolbarPanel(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight(),
            formattingState = formattingState,
            renderingState = renderingState,
            onFormatChanged = { formattingViewModel.applyFormat(it) },
            onAlignmentChanged = { /* TODO: Phase 3 - ParagraphViewModel.setAlignment(it) */ },
            onInputModeChanged = { renderingViewModel.setInputMode(it) },
            onPenConfigChanged = { /* TODO: Phase 3 - RenderingViewModel.setPenConfig(it) */ }
        )
    }
}
