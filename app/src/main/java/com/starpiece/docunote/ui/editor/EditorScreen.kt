package com.starpiece.docunote.ui.editor

import android.util.Log
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.handwriting.compose.HandwritingCanvas
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.manager.DocumentManager
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.FormattingViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel

/**
 * 메인 에디터 화면 (Phase 4: Pure Compose 전환 완료)
 *
 * 책임:
 * - 3단 레이아웃 구성 (PageThumbnail, EditorCanvas, Toolbar)
 * - ViewModel StateFlow → Compose State 통합
 * - EditorCanvas를 통한 Pure Compose 렌더링 (AndroidView wrapper 제거 완료)
 *
 * Phase 4 Pure Compose 아키텍처:
 * - UI Shell: Compose (Preview 가능)
 * - Core Canvas: EditorCanvas Composable (Preview 가능)
 * - AndroidView wrapper: 0개 (완전 제거)
 *
 * ## DOCUNOTE-86 Stage 6: AndroidView wrapper 제거 완료
 *
 * **Pure Compose 달성**:
 * - MainEditorViewWrapper 제거
 * - MainEditorView (Custom View) 제거
 * - EditorCanvas (Pure Compose) 사용
 * - BasicTextField 키보드 입력 처리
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
 * - 페이지 선택: EditorCanvas recomposition 없음
 *
 * @param documentManager 문서 관리 ViewModel
 * @param cursorViewModel 커서 상태 ViewModel
 * @param textInputViewModel 텍스트 입력 ViewModel
 * @param formattingViewModel 서식 상태 ViewModel
 * @param paragraphViewModel 단락 관리 ViewModel
 * @param renderingViewModel 렌더링 상태 ViewModel
 * @param legacyViewModel 레거시 ViewModel (EditorViewModel, Document/LayoutEngine 제공)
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
        if (BuildConfig.DEBUG) {
            Log.d("EditorScreen", "Recomposition count: ${recompositionCount.intValue}")
        }
    }

    // StateFlow → Compose State 변환
    val renderingState by renderingViewModel.renderingState.collectAsState()
    val cursorState by cursorViewModel.cursorState.collectAsState()
    val formattingState by formattingViewModel.formattingState.collectAsState()
    val documentState by documentManager.documentState.collectAsState()
    val inputState by textInputViewModel.inputState.collectAsState()
    val currentPenConfig by renderingViewModel.penConfig.collectAsState()  // Phase 3 Stage 8

    // Stage 8-1: InputMode 변경 및 HandwritingCanvas 표시 추적
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("EditorScreen", "Recomposed - inputMode=${renderingState.inputMode.displayName()}, showCanvas=${renderingState.inputMode == InputMode.HandwritingInput}")
        }
    }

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

        // 중앙: EditorCanvas (Phase 4: Pure Compose, AndroidView wrapper 제거 완료)
        // EditorCanvas는 4개 레이어를 내부적으로 통합:
        // - TextLayer (Z-Order 0)
        // - SelectionLayer (Z-Order 1)
        // - InkLayer (Z-Order 2, 조건부)
        // - CursorLayer (Z-Order 3)
        // - BasicTextField (Z-Order 4, 투명)
        EditorCanvas(
            textInputViewModel = textInputViewModel,
            editorViewModel = legacyViewModel,  // EditorViewModel (Document, LayoutEngine 제공)
            renderingViewModel = renderingViewModel,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )

        // 우측: 툴바 패널 (Stage 2 구현 완료, Stage 8: penConfig 추가)
        com.starpiece.docunote.ui.toolbar.ToolbarPanel(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight(),
            formattingState = formattingState,
            renderingState = renderingState,
            currentPenConfig = currentPenConfig,  // Phase 3 Stage 8
            onFormatChanged = { formattingViewModel.applyFormat(it) },
            onAlignmentChanged = { /* TODO: Phase 3 - ParagraphViewModel.setAlignment(it) */ },
            onInputModeChanged = { mode ->
                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "onInputModeChanged called: ${mode.displayName()}")
                }
                renderingViewModel.setInputMode(mode)
            },
            onPenConfigChanged = { renderingViewModel.setPenConfig(it) }  // Phase 3 Stage 8: 구현 완료
        )
    }
}
