package com.starpiece.docunote.presentation.compose.editor

import android.util.Log
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.thumbnail.PageThumbnailPanel
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarRenderingState
import com.starpiece.docunote.presentation.input.InputMode

/**
 * InputMode Custom Saver — sealed class 를 String 으로 직렬화.
 */
private val InputModeSaver = Saver<InputMode, String>(
    save = { inputMode ->
        when (inputMode) {
            InputMode.TextInput -> "TextInput"
            InputMode.HandwritingInput -> "HandwritingInput"
            InputMode.ShapeDrawing -> "ShapeDrawing"
        }
    },
    restore = { saved ->
        when (saved) {
            "TextInput" -> InputMode.TextInput
            "HandwritingInput" -> InputMode.HandwritingInput
            "ShapeDrawing" -> InputMode.ShapeDrawing
            else -> InputMode.TextInput
        }
    }
)

/**
 * 메인 에디터 화면 컴포넌트 (DOCUNOTE-158 Stage 1 — 단일 [EditorViewModel] cascading).
 *
 * # DOCUNOTE-158 Stage 1 변경
 *
 * - **UDQ-1 = A**: v1 [com.starpiece.docunote.application.viewmodel.RenderingViewModel] 폐기.
 *   본 컴포저블은 [EditorViewModel] 의 [EditorViewModel.documentVersion] /
 *   [EditorViewModel.document] / [EditorViewModel.cursor] / [EditorViewModel.selection]
 *   StateFlow 만 직접 구독합니다.
 * - **UDQ-2 흡수 (D10 = A)**: 기존 splitPageAtCursor TODO 가 활성됩니다 —
 *   [EditorViewModel.splitPageAtCursor] 호출.
 * - **UDQ-3 cascading**: [InsertTab] / [ToolbarPanel] 의 페이지 나누기 callback 이 v2
 *   [EditorViewModel.splitPageAtCursor] 로 직접 라우팅됩니다.
 *
 * # Stage 2 ~ 6 영역 (본 Stage 미처리)
 *
 * 손글씨 (PEN / PRESSURE_PEN / HIGHLIGHTER) / 도형 / 이미지 / 페이지 썸네일 navigateToPage /
 * SAF launcher / IME 결선 / 커서 layer 렌더링 / 자동 페이지 추적 등은 Stage 2 ~ 6 영역에서
 * 별도 본문 작성됩니다. 본 Stage 는 EditorViewModel cascading 정합 + InputMode State Hoisting
 * 보존만 수행합니다.
 *
 * @param editorViewModel v2 단일 [EditorViewModel] (5 specialized VM cascading 폐기)
 * @param editorDependencies Editor 공유 의존성
 * @param initialInputMode 초기 입력 모드 (기본값: TextInput)
 */
@Composable
fun EditorScreen(
    editorViewModel: EditorViewModel,
    editorDependencies: EditorDependencies,
    initialInputMode: InputMode = InputMode.TextInput,
    onCutAction: () -> Unit = {},
    onCopyAction: () -> Unit = {},
    onPasteAction: () -> Unit = {},
    onDeleteAction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // InputMode State Hoisting (Single Source of Truth)
    var inputMode by rememberSaveable(stateSaver = InputModeSaver) {
        mutableStateOf(initialInputMode)
    }

    // EditorViewModel StateFlow 구독
    val document by editorViewModel.document.collectAsState()
    val documentVersion by editorViewModel.documentVersion.collectAsState()

    // FormattingViewState — Stage 1 한정 default 고정 (Stage 2 ~ 6 영역에서 v2 FormattingViewModel 결선)
    val formattingState = remember { FormattingViewState() }

    // ToolbarRenderingState — Stage 1 한정 default 고정 (UDQ-1 = A 정합)
    val renderingState = remember(documentVersion) {
        ToolbarRenderingState(renderVersion = documentVersion.toInt(), stylusOnlyMode = true)
    }

    // FocusRequester — 키보드 입력 캡처
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    // 3단 레이아웃
    Row(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                when (keyEvent.key) {
                    Key.DirectionLeft -> {
                        editorViewModel.dispatch(
                            EditorCommand.MoveCursor(
                                CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)
                            )
                        )
                        true
                    }
                    Key.DirectionRight -> {
                        editorViewModel.dispatch(
                            EditorCommand.MoveCursor(
                                CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
                            )
                        )
                        true
                    }
                    Key.DirectionUp -> {
                        editorViewModel.dispatch(
                            EditorCommand.MoveCursor(
                                CursorTarget.Direction(MoveDirection.Up, MoveGranularity.Line)
                            )
                        )
                        true
                    }
                    Key.DirectionDown -> {
                        editorViewModel.dispatch(
                            EditorCommand.MoveCursor(
                                CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line)
                            )
                        )
                        true
                    }
                    Key.Backspace -> {
                        editorViewModel.dispatch(EditorCommand.DeleteBackward)
                        true
                    }
                    Key.Delete -> {
                        editorViewModel.dispatch(EditorCommand.DeleteForward)
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> {
                        editorViewModel.dispatch(EditorCommand.InsertParagraphBreak)
                        true
                    }
                    else -> false
                }
            }
    ) {
        // 좌측: 페이지 썸네일 패널 (Stage 1 한정 — navigateToPage 결선은 Stage 2 ~ 6 영역)
        PageThumbnailPanel(
            modifier = Modifier
                .width(120.dp)
                .fillMaxHeight(),
            documentState = remember(document, documentVersion) {
                com.starpiece.docunote.application.viewstate.DocumentViewState(
                    currentPage = 1,
                    totalPages = document.pages.size.coerceAtLeast(1)
                )
            },
            onPageSelected = { _ ->
                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "[DOCUNOTE-158 Stage 1] navigateToPage: Stage 2~6 영역 — 본 Stage 미결선")
                }
            }
        )

        // 중앙: EditorCanvas — public Composable (DOCUNOTE-158 Iteration 2 Stage 2 결선).
        //   Iteration 2 Stage 2 (UDQ-1 = B + UDQ_ITER2-1 = A + UDQ_ITER2-2 = A): EditorCanvas
        //   가 [ViewportManager] 의 getPageViewports / constrainTransform 결선 + scroll state
        //   + detectTransformGestures 본문을 흡수합니다. 본 호출 site 는 viewportManager
        //   parameter 만 추가 (Stage 1 산출물 보존 — Modifier.weight(1f).fillMaxHeight() 정합).
        //   inputMode 는 Stage 3 영역에서 layer 분기 (TextLayer / InkLayer / GestureLayer)
        //   결선 후 EditorCanvas 안으로 cascading 됩니다.
        EditorCanvas(
            document = document,
            renderingPipeline = editorDependencies.renderingPipeline,
            viewportManager = editorDependencies.viewportManager,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )

        // 우측: 툴바 패널
        ToolbarPanel(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight(),
            formattingState = formattingState,
            renderingState = renderingState,
            currentInputMode = inputMode,
            currentPenConfig = com.starpiece.docunote.domain.handwriting.model.PenConfig.default(),
            onFormatChanged = { /* Stage 2 ~ 6 영역 — v2 FormattingViewModel 결선 */ },
            onFontSizeChanged = { /* Stage 2 ~ 6 영역 */ },
            onAlignmentChanged = { /* Stage 2 ~ 6 영역 */ },
            onColorSelected = { /* Stage 2 ~ 6 영역 */ },
            onInputModeChanged = { mode ->
                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "InputMode changed: ${inputMode.displayName()} -> ${mode.displayName()}")
                }
                inputMode = mode
            },
            onPenConfigChanged = { /* Stage 2 영역 — v2 HandwritingViewModel 결선 */ },
            onShapeTypeChanged = { /* Stage 3 영역 — v2 ShapeViewModel 결선 */ },
            onShapeStyleChanged = { /* Stage 3 영역 */ },
            onImageInsertRequested = { /* Stage 3 영역 — v2 ImageViewModel 결선 */ },
            // DOCUNOTE-158 Stage 1 (UDQ-2 흡수 + UDQ-3 cascading 흡수)
            onPageBreakInsertRequested = {
                editorViewModel.splitPageAtCursor()
                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "[DOCUNOTE-158] splitPageAtCursor dispatched")
                }
            },
            // LayoutTab v2 PageSettings 정합 (Stage 1 한정 — 페이지 설정 변경 후 LayoutEngine
            // 재계산 결선은 Stage 2 ~ 6 영역, 본 Stage 는 callback 시그니처 정합만 수행)
            currentPageSettings = remember(document) {
                document.pages.firstOrNull()?.let {
                    (it as? com.starpiece.docunote.domain.document.model.PermanentPage)?.pageSettings
                } ?: com.starpiece.docunote.domain.document.model.PageSettings.DEFAULT
            },
            onPageSettingsChanged = { _ ->
                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "[DOCUNOTE-158 Stage 1] onPageSettingsChanged: Stage 2~6 영역")
                }
            }
        )
    }

    // Stage 1 한정 — onCut / onCopy / onPaste / onDelete 는 EditorScreenHost cascading 으로
    // MainActivity 의 Clipboard helper 4종에 라우팅됩니다 (본 컴포저블 직접 호출 0 — Stage 2 ~ 6
    // 영역에서 Context Menu / Long-press gesture 결선 후 본문 연결 예정).
    @Suppress("UNUSED_EXPRESSION")
    onCutAction; @Suppress("UNUSED_EXPRESSION")
    onCopyAction; @Suppress("UNUSED_EXPRESSION")
    onPasteAction; @Suppress("UNUSED_EXPRESSION")
    onDeleteAction
}

// DOCUNOTE-158 Iteration 2 Stage 1 (UDQ-2 = A 정합):
//   Iteration 1 의 private `EditorCanvas` placeholder Box 는 폐기되었습니다 — 본 컴포저블의
//   본문은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] (public) 로
//   격상되어 [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderViewport]
//   를 v0.2 시그니처 (`viewportPages: List<PageViewport>`) 정합으로 호출합니다.
