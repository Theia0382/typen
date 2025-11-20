package com.starpiece.docunote.ui.editor

import android.util.Log
import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.handwriting.compose.HandwritingCanvas
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.presentation.manager.DocumentManager
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.FormattingViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel

/**
 * InputMode용 Custom Saver
 *
 * rememberSaveable은 Parcelable/Serializable 타입만 지원하므로,
 * sealed class InputMode를 저장하기 위한 custom Saver 필요.
 *
 * String으로 직렬화: "TextInput", "HandwritingInput", "ShapeDrawing"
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
            else -> InputMode.TextInput  // Fallback
        }
    }
)

/**
 * 메인 에디터 화면 컴포넌트.
 *
 * ## InputMode State Ownership (DOCUNOTE-88 Phase 5 완료)
 *
 * **State Hoisting Pattern**:
 * - EditorScreen이 inputMode 상태를 소유 (Single Source of Truth)
 * - Toolbar와 EditorCanvas에 state/callback을 전달
 * - Configuration change 시 자동 복원 (rememberSaveable)
 *
 * **Architecture Benefits**:
 * - ViewModel에서 UI-only state 제거 (Clean Architecture 준수)
 * - Compose 네이티브 State 관리 (ViewModel 불필요)
 * - 테스트 단순화 (ViewModel mocking 불필요)
 * - Unidirectional Data Flow (UDF) 구현
 *
 * ## 책임
 *
 * - 3단 레이아웃 구성 (PageThumbnail, EditorCanvas, Toolbar)
 * - ViewModel StateFlow → Compose State 통합
 * - EditorCanvas를 통한 Pure Compose 렌더링 (AndroidView wrapper 제거 완료)
 * - HandwritingViewModel 생성 및 전달
 * - InputMode State 관리 (Single Source of Truth)
 *
 * ## Phase 4 Pure Compose Architecture
 *
 * - UI Shell: Compose (Preview 가능)
 * - Core Canvas: EditorCanvas Composable (Preview 가능)
 * - AndroidView wrapper: 0개 (완전 제거)
 *
 * @param documentManager 문서 관리 ViewModel
 * @param cursorViewModel 커서 상태 ViewModel
 * @param textInputViewModel 텍스트 입력 ViewModel
 * @param formattingViewModel 서식 상태 ViewModel
 * @param paragraphViewModel 단락 관리 ViewModel
 * @param renderingViewModel 렌더링 상태 ViewModel
 * @param textEditorEngine 텍스트 편집 엔진 (DOCUNOTE-74 Stage 7: HandwritingViewModel에 전달)
 * @param legacyViewModel 레거시 ViewModel (EditorViewModel, Document/LayoutEngine 제공)
 * @param initialInputMode 초기 입력 모드 (기본값: TextInput)
 *
 * @see InputMode State Hoisting Pattern 설명
 * @see EditorCanvas inputMode 파라미터 사용법
 * @see com.starpiece.docunote.ui.toolbar.ToolbarPanel currentInputMode 파라미터 사용법
 */
@Composable
fun EditorScreen(
    documentManager: DocumentManager,
    cursorViewModel: CursorViewModel,
    textInputViewModel: TextInputViewModel,
    formattingViewModel: FormattingViewModel,
    paragraphViewModel: ParagraphViewModel,
    renderingViewModel: RenderingViewModel,
    textEditorEngine: TextEditorEngine,
    editorDependencies: com.starpiece.docunote.di.EditorDependencies,
    legacyViewModel: com.starpiece.docunote.presentation.viewmodel.EditorViewModel,
    initialInputMode: InputMode = InputMode.TextInput
) {
    // Stage 36: InputMode State Hoisting (Single Source of Truth)
    var inputMode by rememberSaveable(stateSaver = InputModeSaver) {
        mutableStateOf(initialInputMode)
    }

    // Debug: InputMode 초기화 로그
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("EditorScreen", "InputMode state: ${inputMode.displayName()}")
        }
    }

    // Stage 2: HandwritingViewModel 생성 (DOCUNOTE-74 Stage 7: TextEditorEngine 직접 주입)
    val handwritingViewModel = remember(textEditorEngine) {
        com.starpiece.docunote.presentation.viewmodel.HandwritingViewModel(textEditorEngine)
    }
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

    // DOCUNOTE-90 Stage 1: FocusRequester 생성
    val focusRequester = remember { FocusRequester() }

    // DOCUNOTE-90 Stage 1: 초기 포커스 요청
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    // 3단 레이아웃
    Row(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                // DOCUNOTE-90 Stage 2: KeyEvent 캡처 로그
                Log.d("EditorScreen", "onPreviewKeyEvent: key=${keyEvent.key}, type=${keyEvent.type}")

                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.DirectionLeft -> {
                            Log.d("EditorScreen", "Arrow LEFT detected, calling moveCursorLeft()")
                            cursorViewModel.moveCursorLeft()
                            true
                        }
                        Key.DirectionRight -> {
                            Log.d("EditorScreen", "Arrow RIGHT detected, calling moveCursorRight()")
                            cursorViewModel.moveCursorRight()
                            true
                        }
                        Key.DirectionUp -> {
                            Log.d("EditorScreen", "Arrow UP detected, calling moveCursorUp()")
                            cursorViewModel.moveCursorUp()
                            true
                        }
                        Key.DirectionDown -> {
                            Log.d("EditorScreen", "Arrow DOWN detected, calling moveCursorDown()")
                            cursorViewModel.moveCursorDown()
                            true
                        }
                        Key.Backspace -> {
                            Log.d("EditorScreen", "Backspace detected, calling deleteText()")
                            textInputViewModel.deleteText()
                            true
                        }
                        Key.Delete -> {
                            Log.d("EditorScreen", "Delete detected, calling deleteForward()")
                            textInputViewModel.deleteForward()
                            true
                        }
                        else -> {
                            Log.d("EditorScreen", "Key not handled: ${keyEvent.key}")
                            false
                        }
                    }
                } else {
                    false
                }
            }
    ) {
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

        // 중앙: EditorCanvas (Stage 2: HandwritingViewModel 통합, Stage 36: inputMode 명시적 전달)
        // EditorCanvas는 4개 레이어를 내부적으로 통합:
        // - TextLayer (Z-Order 0)
        // - SelectionLayer (Z-Order 1)
        // - InkLayer (Z-Order 2, HandwritingViewModel 통합)
        // - CursorLayer (Z-Order 3)
        // - BasicTextField (Z-Order 4, 투명)
        // DOCUNOTE-74 Stage 8-2: editorViewModel 분해 → editorDependencies + StateFlow
        EditorCanvas(
            textInputViewModel = textInputViewModel,
            document = legacyViewModel.document,  // Document StateFlow
            viewState = legacyViewModel.viewState,  // EditorViewState StateFlow
            editorDependencies = editorDependencies,  // 의존성 (layoutEngine, positionCalculator 등)
            renderingViewModel = renderingViewModel,
            handwritingViewModel = handwritingViewModel,  // Stage 2: 손글씨 ViewModel
            paragraphViewModel = paragraphViewModel,  // DOCUNOTE-90 Stage 19: SelectionState 제공
            inputMode = inputMode,  // Stage 36: EditorScreen에서 명시적 전달
            onCut = { legacyViewModel.handleCut() },  // Context menu 콜백
            onCopy = { legacyViewModel.handleCopy() },
            onPaste = { legacyViewModel.handlePaste() },
            onDelete = { legacyViewModel.handleDelete() },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )

        // 우측: 툴바 패널 (Stage 2 구현 완료, Stage 8: penConfig 추가, Stage 36: currentInputMode 전달)
        com.starpiece.docunote.ui.toolbar.ToolbarPanel(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight(),
            formattingState = formattingState,
            renderingState = renderingState,
            currentInputMode = inputMode,  // Stage 36: EditorScreen에서 명시적 전달
            currentPenConfig = currentPenConfig,  // Phase 3 Stage 8
            onFormatChanged = { formattingViewModel.applyFormat(it) },
            onAlignmentChanged = { /* TODO: Phase 3 - ParagraphViewModel.setAlignment(it) */ },
            onInputModeChanged = { mode ->
                // Stage 36: ViewModel 호출 제거, 로컬 State만 업데이트 (Single Source of Truth)
                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "InputMode changed: ${inputMode.displayName()} -> ${mode.displayName()}")
                }
                inputMode = mode  // State Hoisting: 로컬 상태만 업데이트
            },
            onPenConfigChanged = { renderingViewModel.setPenConfig(it) }  // Phase 3 Stage 8: 구현 완료
        )
    }
}
