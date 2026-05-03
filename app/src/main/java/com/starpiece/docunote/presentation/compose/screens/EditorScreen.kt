package com.starpiece.docunote.presentation.compose.editor

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.FormattingViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.application.viewmodel.RenderingViewModel
import com.starpiece.docunote.application.viewmodel.LayoutViewModel
import com.starpiece.docunote.application.viewmodel.TextInputViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.starpiece.docunote.application.viewstate.EditorViewState
import com.starpiece.docunote.presentation.compose.thumbnail.PageThumbnailPanel
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel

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
 * - ShapeViewModel 생성 및 전달 (DOCUNOTE-21 Stage 10)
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
 * @param editorDependencies Editor 공유 의존성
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
    initialInputMode: InputMode = InputMode.TextInput,
    // DOCUNOTE-92 Stage 5: Context Menu 콜백 추가
    onCutAction: () -> Unit = {},
    onCopyAction: () -> Unit = {},
    onPasteAction: () -> Unit = {},
    onDeleteAction: () -> Unit = {},
    // DOCUNOTE-138: Scaffold padding 전달용 (EditorScreenHost 가 AppBar 호스팅)
    modifier: Modifier = Modifier,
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
        com.starpiece.docunote.application.viewmodel.HandwritingViewModel(textEditorEngine)
    }

    // DOCUNOTE-21 Stage 10: ShapeViewModel 생성
    // HandwritingViewModel과 동일한 패턴 (remember + 직접 생성)
    // ShapeEngine과 TextEditorEngine은 EditorDependencies에서 접근
    val shapeViewModel = remember(editorDependencies) {
        com.starpiece.docunote.application.viewmodel.ShapeViewModel(
            shapeEngine = editorDependencies.shapeEngine,
            textEditorEngine = editorDependencies.textEditorEngine
        )
    }

    // DOCUNOTE-22 Stage 6: ImageViewModel 생성
    // ShapeViewModel과 동일한 패턴 (remember + 직접 생성)
    // ContentResolver는 Context에서 획득, DPI는 DisplayMetrics에서 계산
    val context = LocalContext.current
    val imageViewModel = remember(editorDependencies) {
        // DOCUNOTE-146 Stage 7: DpiConstants.densityToDpi SSoT 위임
        val dpi = DpiConstants.densityToDpi(context.resources.displayMetrics.density)
        com.starpiece.docunote.application.viewmodel.ImageViewModel(
            imageEngine = editorDependencies.imageEngine,
            textEditorEngine = editorDependencies.textEditorEngine,
            contentResolver = context.contentResolver,
            dpi = dpi
        )
    }

    // DOCUNOTE-117 Stage 3: LayoutViewModel 생성
    // HandwritingViewModel, ShapeViewModel과 동일한 패턴 (remember + 직접 생성)
    // textEditorEngine: Document 접근, layoutEngine: 레이아웃 재계산
    // onLayoutChanged: renderingViewModel.triggerRender() 호출로 화면 갱신
    val layoutViewModel = remember(editorDependencies) {
        LayoutViewModel(
            textEditorEngine = editorDependencies.textEditorEngine,
            layoutEngine = editorDependencies.layoutEngine,
            onLayoutChanged = { renderingViewModel.triggerRender() }
        )
    }

    // DOCUNOTE-22 Stage 6: SAF ActivityResultLauncher 등록
    // "image/*" MIME 타입으로 갤러리 UI를 열고, 선택된 URI를 ImageViewModel에 전달합니다.
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            imageViewModel.insertImage(it) {
                // 이미지 삽입 완료 후 렌더링 트리거 (비동기 완료 콜백)
                renderingViewModel.triggerRender()
            }
            if (BuildConfig.DEBUG) {
                Log.d("EditorScreen", "[DOCUNOTE-22] Image selected from SAF: $it")
            }
        }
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
    val pageSettingsState by layoutViewModel.pageSettingsState.collectAsState()  // DOCUNOTE-117 Stage 3

    // DOCUNOTE-74 Stage 8-3: Document StateFlow 생성 (EditorCanvas 전달용)
    val documentStateFlow = remember(editorDependencies.document) {
        MutableStateFlow(editorDependencies.document).asStateFlow()
    }

    // DOCUNOTE-74 Stage 8-3: EditorViewState StateFlow 생성 (EditorCanvas 전달용)
    // 각 ViewModel의 State를 통합하여 EditorViewState 생성
    val editorViewState = remember(
        renderingState.renderVersion,
        cursorState.cursorPosition,
        formattingState.currentFormat,
        documentState,
        inputState.composingText  // DOCUNOTE-92 Stage 3: composingText 변경 시 recomposition
    ) {
        // SavingState 변환 (DocumentViewState.SavingState → EditorViewState.SavingState)
        val savingState = when (documentState.savingState) {
            is com.starpiece.docunote.application.viewstate.SavingState.Idle ->
                EditorViewState.SavingState.Idle
            is com.starpiece.docunote.application.viewstate.SavingState.Saving ->
                EditorViewState.SavingState.Saving
            is com.starpiece.docunote.application.viewstate.SavingState.Error ->
                EditorViewState.SavingState.Error((documentState.savingState as com.starpiece.docunote.application.viewstate.SavingState.Error).message)
        }

        EditorViewState(
            renderVersion = renderingState.renderVersion,
            currentFormat = formattingState.currentFormat,
            currentAlignment = formattingState.currentAlignment,
            cursorPosition = cursorState.cursorPosition,
            composingText = inputState.composingText,
            stylusOnlyMode = renderingState.stylusOnlyMode,
            canUndo = false,  // Phase 2에서 구현 예정
            canRedo = false,  // Phase 2에서 구현 예정
            currentPage = documentState.currentPage,  // DOCUNOTE-118: DocumentViewState에서 동기화
            totalPages = documentState.totalPages,
            zoomLevel = documentState.zoomLevel,
            documentModified = documentState.documentModified,
            savingState = savingState
        )
    }
    val editorViewStateFlow = remember(editorViewState) {
        MutableStateFlow(editorViewState).asStateFlow()
    }

    // DOCUNOTE-90 Stage 1: FocusRequester 생성
    val focusRequester = remember { FocusRequester() }

    // DOCUNOTE-90 Stage 1: 초기 포커스 요청
    // DOCUNOTE-92 Stage 3: 커서 위치 초기화
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        cursorViewModel.initializeCursor()
    }

    // DOCUNOTE-118 Stage 4: ViewportManager 참조 (navigateToPage, currentPage 추적에서 공유)
    val viewportManager = remember {
        editorDependencies.renderingPipeline.getViewportManager()
    }

    // DOCUNOTE-118 Stage 4: TransformState 구독 (currentPage 추적용)
    val transformState by viewportManager.transformState.collectAsState()

    // DOCUNOTE-118 Stage 4 Step 1: totalPages 동기화 + setContentBounds 초기화
    // 실제 디바이스 DPI (렌더링과 동일한 DPI 사용)
    // DOCUNOTE-146 Stage 7: DpiConstants.densityToDpi SSoT 위임
    val screenDensity = LocalDensity.current.density
    val deviceDpi = DpiConstants.densityToDpi(screenDensity)

    // renderVersion 변경 = 레이아웃 재계산 완료 → 페이지 수 업데이트 + 콘텐츠 경계 설정
    LaunchedEffect(renderingState.renderVersion) {
        val layoutEngine = editorDependencies.layoutEngine
        val total = layoutEngine.getPageCount()
        val dpi = deviceDpi

        if (total > 0) {
            // totalPages 업데이트 (변경 시에만)
            if (total != documentState.totalPages) {
                documentManager.updatePageState(documentState.currentPage, total)
            }

            // setContentBounds 업데이트 (문서 크기 변경에 따른 스크롤 범위 제한)
            val pages = layoutEngine.getPages()
            val lastPage = pages.last()
            val docHeightPixels = CoordinateSystem.emuToPixel(lastPage.pageBottomY, dpi)
            // pageWidth는 첫 번째 Section의 PageSettings에서 가져옴
            val pageWidthEMU = editorDependencies.textEditorEngine.getDocument()
                .sections.firstOrNull()?.pageSettings?.pageWidth
                ?: PageSettings().pageWidth  // A4 기본값 fallback
            val docWidthPixels = CoordinateSystem.emuToPixel(pageWidthEMU, dpi)

            viewportManager.setContentBounds(docWidthPixels, docHeightPixels)

            if (BuildConfig.DEBUG) {
                Log.d("EditorScreen", "[DOCUNOTE-118] totalPages=$total, " +
                    "contentBounds=(${docWidthPixels}, ${docHeightPixels})")
            }
        }
    }

    // DOCUNOTE-118 Stage 4 Step 2: currentPage 실시간 추적
    // TransformState(offsetY, scale) 변경 → 뷰포트 중심 Y → 현재 페이지 판별
    LaunchedEffect(transformState.offsetY, transformState.scale) {
        val viewportSize = viewportManager.getViewportSize()
        if (viewportSize.second <= 0) return@LaunchedEffect  // 뷰포트 미초기화

        val dpi = deviceDpi

        // 콘텐츠 공간에서 뷰포트 중심 Y 계산
        val visibleContentHeight = viewportSize.second.toFloat() / transformState.scale
        val centerContentY = transformState.offsetY + visibleContentHeight / 2f

        // 픽셀 → EMU 변환
        val centerYEMU = CoordinateSystem.pixelToEMU(centerContentY, dpi)

        // 현재 페이지 판별
        val page = editorDependencies.layoutEngine.getPageForY(centerYEMU)
        if (page != null && page.pageNumber != documentState.currentPage) {
            documentManager.updatePageState(page.pageNumber, documentState.totalPages)

            if (BuildConfig.DEBUG) {
                Log.d("EditorScreen", "[DOCUNOTE-118] currentPage=${page.pageNumber} " +
                    "(centerY=${centerContentY}px, ${centerYEMU}EMU)")
            }
        }
    }

    // DOCUNOTE-118 Stage 4 Step 3: navigateToPage 공유 함수
    // 썸네일 클릭, Page Up/Down, Ctrl+Home/End에서 재사용
    // remember(editorDependencies)로 안정적 참조 유지
    val navigateToPage: (Int) -> Unit = remember(editorDependencies) {
        { pageNumber: Int ->
            val pages = editorDependencies.layoutEngine.getPages()
            if (pages.isNotEmpty()) {
                // 범위 검사 (1-based)
                val clampedPage = pageNumber.coerceIn(1, pages.size)
                val targetPage = pages[clampedPage - 1]

                // EMU → 픽셀 변환
                val dpi = deviceDpi
                val targetPixelY = CoordinateSystem.emuToPixel(targetPage.pageOffsetY, dpi)

                // 현재 scale, offsetX 유지, offsetY만 변경
                val currentTransform = viewportManager.getCurrentTransform()
                viewportManager.updateTransform(
                    currentTransform.copy(offsetY = targetPixelY)
                )

                // 재렌더링 트리거
                renderingViewModel.triggerRender()

                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "[DOCUNOTE-118] navigateToPage($clampedPage): " +
                        "pageOffsetY=${targetPage.pageOffsetY}EMU -> ${targetPixelY}px")
                }
            }
        }
    }

    // 3단 레이아웃
    // DOCUNOTE-138: 외부 modifier (Scaffold padding 등) 를 fillMaxSize 보다 먼저 적용
    Row(
        modifier = modifier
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
                        // DOCUNOTE-118 Stage 5 Step 1: Page Up — 이전 페이지로 이동
                        Key.PageUp -> {
                            Log.d("EditorScreen", "Page UP detected, currentPage=${documentState.currentPage}")
                            val current = documentState.currentPage
                            if (current > 1) {
                                navigateToPage(current - 1)
                            }
                            true
                        }
                        // DOCUNOTE-118 Stage 5 Step 1: Page Down — 다음 페이지로 이동
                        Key.PageDown -> {
                            Log.d("EditorScreen", "Page DOWN detected, currentPage=${documentState.currentPage}")
                            val current = documentState.currentPage
                            if (current < documentState.totalPages) {
                                navigateToPage(current + 1)
                            }
                            true
                        }
                        // DOCUNOTE-118 Stage 5 Step 2: Ctrl+Home — 첫 페이지로 이동
                        Key.MoveHome -> {
                            if (keyEvent.isCtrlPressed) {
                                Log.d("EditorScreen", "Ctrl+Home detected, navigating to page 1")
                                navigateToPage(1)
                                true
                            } else {
                                false  // 일반 Home 키는 미처리 (향후 줄 시작 이동 등에 사용 가능)
                            }
                        }
                        // DOCUNOTE-118 Stage 5 Step 2: Ctrl+End — 마지막 페이지로 이동
                        Key.MoveEnd -> {
                            if (keyEvent.isCtrlPressed) {
                                Log.d("EditorScreen", "Ctrl+End detected, navigating to page ${documentState.totalPages}")
                                navigateToPage(documentState.totalPages)
                                true
                            } else {
                                false  // 일반 End 키는 미처리
                            }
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
        PageThumbnailPanel(
            modifier = Modifier
                .width(120.dp)
                .fillMaxHeight(),
            documentState = documentState,
            onPageSelected = { pageNumber ->
                // DOCUNOTE-118 Stage 4 Step 4: 썸네일 클릭 → 페이지 이동
                navigateToPage(pageNumber)
            }
        )

        // 중앙: EditorCanvas (Stage 2: HandwritingViewModel 통합, Stage 36: inputMode 명시적 전달)
        // EditorCanvas는 5개 렌더링 레이어를 내부적으로 통합:
        // - TextLayer (Z-Order 0)
        // - SelectionLayer (Z-Order 1)
        // - InkLayer (Z-Order 2, HandwritingViewModel 통합)
        // - ShapeLayer (Z-Order 2.5, DOCUNOTE-21 Stage 10)
        // - CursorLayer (Z-Order 3)
        // - BasicTextField (Z-Order -1, off-screen IME only)
        // DOCUNOTE-74 Stage 8-3: EditorViewModel 제거 → editorDependencies + StateFlow만 사용
        // DOCUNOTE-92 Stage 10: cursorViewModel 파라미터 추가
        EditorCanvas(
            textInputViewModel = textInputViewModel,
            document = documentStateFlow,  // Document StateFlow
            viewState = editorViewStateFlow,  // EditorViewState StateFlow (변환됨)
            editorDependencies = editorDependencies,  // 의존성 (layoutEngine, positionCalculator 등)
            renderingViewModel = renderingViewModel,
            handwritingViewModel = handwritingViewModel,  // Stage 2: 손글씨 ViewModel
            paragraphViewModel = paragraphViewModel,  // DOCUNOTE-90 Stage 19: SelectionState 제공
            cursorViewModel = cursorViewModel,  // DOCUNOTE-92 Stage 10: 커서 위치 관리
            shapeViewModel = shapeViewModel,  // DOCUNOTE-21 Stage 10: 도형 ViewModel
            imageViewModel = imageViewModel,  // DOCUNOTE-22 Stage 6: 이미지 ViewModel
            inputMode = inputMode,  // Stage 36: EditorScreen에서 명시적 전달
            onCut = onCutAction,  // DOCUNOTE-92 Stage 5: Activity 콜백 연결
            onCopy = onCopyAction,  // DOCUNOTE-92 Stage 5: Activity 콜백 연결
            onPaste = onPasteAction,  // DOCUNOTE-92 Stage 5: Activity 콜백 연결
            onDelete = onDeleteAction,  // DOCUNOTE-92 Stage 5: Activity 콜백 연결
            onShapeCommitted = { inputMode = InputMode.TextInput },  // DOCUNOTE-112: 도형 그리기 후 TextInput 복귀
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )

        // DOCUNOTE-112: ShapeViewModel StateFlow 수집 (InsertTab 연동)
        val selectedShapeType by shapeViewModel.selectedShapeType.collectAsState()
        val currentShapeStyle by shapeViewModel.currentStyle.collectAsState()
        val selectedShapeElement by shapeViewModel.selectedShapeElement.collectAsState()

        // 우측: 툴바 패널 (Stage 2 구현 완료, Stage 8: penConfig 추가, Stage 36: currentInputMode 전달)
        // DOCUNOTE-112: 도형 관련 파라미터 추가 (InsertTab 활성화)
        ToolbarPanel(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight(),
            formattingState = formattingState,
            renderingState = renderingState,
            currentInputMode = inputMode,  // Stage 36: EditorScreen에서 명시적 전달
            currentPenConfig = currentPenConfig,  // Phase 3 Stage 8
            onFormatChanged = { formattingViewModel.applyFormat(it) },
            onFontSizeChanged = { size -> formattingViewModel.setFontSize(size) },  // DOCUNOTE-39
            onAlignmentChanged = { /* Phase 3에서 ParagraphViewModel.setAlignment(it) 구현 예정 */ },
            onColorSelected = { color -> formattingViewModel.setTextColor(color) },  // DOCUNOTE-36
            onInputModeChanged = { mode ->
                // Stage 36: ViewModel 호출 제거, 로컬 State만 업데이트 (Single Source of Truth)
                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "InputMode changed: ${inputMode.displayName()} -> ${mode.displayName()}")
                }
                inputMode = mode  // State Hoisting: 로컬 상태만 업데이트
            },
            onPenConfigChanged = { renderingViewModel.setPenConfig(it) },  // Phase 3 Stage 8: 구현 완료
            // DOCUNOTE-112: 도형 관련 파라미터
            selectedShapeType = selectedShapeElement?.shapeType ?: selectedShapeType,
            currentShapeStyle = selectedShapeElement?.style ?: currentShapeStyle,
            onShapeTypeChanged = { type ->
                // 도형 선택 중이면 먼저 선택 해제
                if (selectedShapeElement != null) {
                    shapeViewModel.deselectShape()
                }
                if (type == selectedShapeType && inputMode == InputMode.ShapeDrawing) {
                    // 같은 도형 재클릭 → 선택 해제, TextInput 복귀
                    inputMode = InputMode.TextInput
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorScreen", "ShapeType deselected: $type, back to TextInput")
                    }
                } else {
                    shapeViewModel.setShapeType(type)
                    inputMode = InputMode.ShapeDrawing
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorScreen", "ShapeType changed: $type, ShapeDrawing mode")
                    }
                }
            },
            onShapeStyleChanged = { style ->
                if (selectedShapeElement != null) {
                    shapeViewModel.updateSelectedStyle(style)
                    // 스타일 변경 후 캐시 무효화 + 재렌더링
                    editorDependencies.shapeRenderer.invalidateCache(selectedShapeElement!!.id)
                    renderingViewModel.triggerRender()
                } else {
                    shapeViewModel.setStyle(style)
                }
            },
            // DOCUNOTE-22 Stage 6: 이미지 삽입 요청 콜백
            onImageInsertRequested = {
                imagePickerLauncher.launch("image/*")
                if (BuildConfig.DEBUG) {
                    Log.d("EditorScreen", "[DOCUNOTE-22] Image picker launched")
                }
            },
            // DOCUNOTE-119: 페이지 나누기 삽입 요청 콜백
            // DOCUNOTE-159 Stage 2 (UDQ-2 = B): broken paragraphViewModel.insertPageBreak() 제거
            // EditorScreen 은 editorViewModel parameter 미보유 (DOCUNOTE-74 Stage 8-3 제거)
            // → DOCUNOTE-158 영역의 EditorViewModel parameter cascading 후 splitPageAtCursor() 활성
            onPageBreakInsertRequested = {
                // TODO(DOCUNOTE-158): editorViewModel.splitPageAtCursor() — parameter cascading 후 활성
                if (BuildConfig.DEBUG) {
                    Log.d("DOCUNOTE-159", "splitPageAtCursor: TODO — DOCUNOTE-158 영역의 EditorViewModel parameter cascading 후 활성")
                }
            },
            // DOCUNOTE-117 Stage 3: LayoutViewModel 연결
            currentPageSettings = pageSettingsState,
            onPageSettingsChanged = { newSettings ->
                layoutViewModel.updatePageSettings(newSettings)
            }
        )
    }
}
