package com.starpiece.docunote.presentation.compose.editor

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeDrawingMode
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementDeleteTarget
import com.starpiece.docunote.presentation.compose.screens.model.resolveSelectedElementDeleteTarget
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.ParagraphFormatPatch
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.thumbnail.PageThumbnailPanel
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarRenderingState
import com.starpiece.docunote.presentation.compose.util.computeImeTextDiff
import com.starpiece.docunote.presentation.compose.util.toEditorCommands
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.input.ModeSelectionGuard
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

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
            // 인식 불가 문자열(구버전 Bundle 의 "ElementSelect" 포함)은 기본 모드로 폴백.
            else -> InputMode.TextInput
        }
    }
)

/**
 * [PenConfig] 의 Compose listSaver —   신설
 *   (D_ITE= A + 정합).
 *
 * # 책임
 *
 * [rememberSaveable] 으로 hoist 된 [PenConfig] state 가 process death / configuration change
 * (rotation / theme 변경 / locale 변경 등) 시 Bundle 직렬화 path 를 통해 회복되도록 6 필드 직접
 * [listSaver] 로 직렬화한다.
 *
 * # 6 필드 직접 listSaver (정합 — KISS)
 *
 * [PenConfig] 의 6 필드 ([PenConfig.penType] / [PenConfig.color] / [PenConfig.baseWidth] /
 * [PenConfig.minWidth] / [PenConfig.maxWidth] / [PenConfig.alpha]) 를 list 로 직접 저장한다 —
 * 별도 wrapper / Bundle helper 도입 0 (KISS / YAGNI 정합).
 *
 * **타입 정합**:
 * - [PenType] 은 [Enum.ordinal] 으로 [Int] 직렬화 → [PenType.entries] index 로 복원.
 * - [PenConfig.color] / [PenConfig.alpha] 은 [Int] (color 는 ARGB / alpha 는 0..255).
 * - [PenConfig.baseWidth] / [PenConfig.minWidth] / [PenConfig.maxWidth] 은 [Float] (Points 단위).
 *
 * # 위치 정합 — Presentation Layer (R3 정합)
 *
 * 본 Saver 는 Presentation Layer ([com.starpiece.docunote.presentation.compose.screens.EditorScreen]
 * 의 file-private val) 에 위치한다. Domain Layer 의 [PenConfig] 가 Compose Saveable runtime 에
 * 의존하지 않도록 분리 (Clean Architecture 정합 — Domain Layer 는 Android Framework 비의존).
 * Presentation Layer 의 [InputModeSaver] 와 동일 sibling pattern.
 *
 * # 사용 예
 *
 * ```
 * var penConfig by rememberSaveable(stateSaver = PenConfigSaver) {
 *     mutableStateOf(PenConfig.default())
 * }
 * ```
 *
 * **`stateSaver` (vs `saver`)**: 본 Saver 는 [androidx.compose.runtime.MutableState] 안의
 * value 를 직렬화하는 용도이므로 [rememberSaveable] 의 `stateSaver` 인자에 결선한다 (
 * [InputModeSaver] 와 동일 pattern). `saver` 인자는 value 직접 직렬화 용도로 별개.
 *
 * @see PenConfig
 * @see PenType
 * @see InputModeSaver
 */
private val PenConfigSaver = listSaver<PenConfig, Any>(
    save = { config ->
        listOf(
            config.penType.ordinal,
            config.color,
            config.baseWidth,
            config.minWidth,
            config.maxWidth,
            config.alpha
        )
    },
    restore = { saved ->
        PenConfig(
            penType = PenType.entries[saved[0] as Int],
            color = saved[1] as Int,
            baseWidth = saved[2] as Float,
            minWidth = saved[3] as Float,
            maxWidth = saved[4] as Float,
            alpha = saved[5] as Int
        )
    }
)

/**
 * 메인 에디터 화면 컴포넌트.
 *
 * #   변경 (+ + +
 * —  fix)
 *
 * - **+ — ShapeViewModel state collectAsState 결선**:
 *   [ShapeViewModel.selectedShapeType] (StateFlow<ShapeType>) + [ShapeViewModel.currentStyle]
 *   (StateFlow<ShapeStyle>) 를 EditorScreen 안에서 직접 [collectAsState] 로 collect —
 *    의 [PenConfig] hoist sibling pattern 정합 (currentPenConfig hoist + onPenConfigChanged
 *   결선) — ShapeType / ShapeStyle 도 동일 UDF pattern 적용. ShapeViewModel = state owner /
 *   EditorScreen = collect site / [ToolbarPanel] = stateless presenter / [InsertTab] = selected
 *   비교 site.
 *
 * - **— ToolbarPanel default 보존 + 호출 site 명시 cascading**:
 *   ToolbarPanel 시그니처의 default 값 (`= ShapeType.RECTANGLE` / `= ShapeStyle.DEFAULT`) 보존
 *   (KISS + backward compat). EditorScreen 호출 site 만 명시 인자 (`selectedShapeType` /
 *   `currentShapeStyle`) cascading — 기존 ( 산출 직후) 본 인자 cascading 0
 *   → ToolbarPanel default 만 InsertTab 으로 전달 → ELLIPSE / LINE / ARROW 토글 시점에도 InsertTab
 *   selected 시각이 RECTANGLE 로 고정 회귀 (P0). 본 명시 cascading 으로 InsertTab selected 시각
 *   정합 회복.
 *
 * - **— fingerAsPenEnabled cascading 검증 ( sibling)**:
 *    산출의 fingerAsPenEnabled rememberSaveable hoist (line 297) +
 *   ToolbarPanel cascading + EditorCanvas cascading 보존 (변경 0). 본 검증으로
 *   영역의 ShapeType / ShapeStyle cascading 과 동일 UDF pattern 정합 보장.
 *
 * - ** callback 산출 보존**:
 *   `onShapeTypeChanged` / `onShapeStyleChanged` / `onImageInsertRequested` 의 dispatch 본문 변경
 *   0 ( 산출 Immutability 보장).
 *
 * #   변경 (+ + +
 * + + —  정합 회복)
 *
 * - **— Shape  정합 회복 (5 RC 중 /2)**:
 *   [ShapeViewModel] 인스턴스를 [koinViewModel] + [parametersOf] 로 hoist (+
 *   정합 — 별도 ViewModel + EditorScreen 직접 hoist).
 *    의 [HandwritingViewModel] sibling 패턴 정합. 기존 ( 산출)
 *   `onShapeTypeChanged` / `onShapeStyleChanged` 의 stub Log lambda 가  본문 정합으로
 *   `shapeViewModel.setShapeType` + `inputMode = InputMode.ShapeDrawing` 전환 / `shapeViewModel.setStyle`
 *   직접 dispatch 결선.
 *
 * - **— Image  정합 회복 (5 RC 중 /2/3)**:
 *   [ImageViewModel] 인스턴스를 [koinViewModel] + [parametersOf] 로 hoist (dpi 인자 — EditorCanvas
 *   본문 산출 SSoT 정합 — [DpiConstants.densityToDpi]([LocalDensity.current].density)). SAF launcher
 *   ([rememberLauncherForActivityResult] + [ActivityResultContracts.GetContent]) 등록 — URI
 *   결과 시점에 [resolveTargetPageIdForOverlay] 위임 + [ImageViewModel.insertImage] dispatch
 *   결선. 기존 ( 산출) `onImageInsertRequested` 의 stub Log lambda 가
 *    본문 정합으로 [imagePickerLauncher] 의 `launch` 호출 (image MIME filter wildcard)
 *   직접 결선.
 *
 * - **— Shape + Image 통합 영역 (공유 영역 활용)**:
 *   [resolveTargetPageIdForOverlay] helper 가 [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer]
 *   의 동일 정책 (cursor.pageId 우선 + 첫 PermanentPage fallback — +
 *   정합) 을 file-private 으로 흡수. EditorInputLayer 의 동일명 helper 는 private 정합 보존
 *   (~12 산출 보존 — 별도 helper 파일 신설은 + 영역).
 *
 * - **— ContentResolver byte path 정합**:
 *   [ImageViewModel.insertImage] 본문이 [android.content.ContentResolver.openInputStream] +
 *   [android.graphics.BitmapFactory.Options.inJustDecodeBounds] 로 픽셀 크기를 직접 추출 —
 *   EditorScreen 의 SAF launcher 는 URI 만 dispatch (ByteArray 변환은 ImageViewModel 안 IO
 *   thread 영역, ImageViewModel.factory 의 `androidContext().contentResolver` SSoT 정합 —
 *   ViewModelModule.kt:653).
 *
 * #   변경 (+ + +
 * + )
 *
 * - **+ — TapToMoveCursorLayer onTapDispatched 결선**:
 *   EditorCanvas 호출 site 의 [onTapDispatched] callback 본문에서 invisible BasicTextField 의
 *   imeFocusRequester.requestFocus() + LocalSoftwareKeyboardController.show() 호출 +
 *   산출 [imeTextFieldValue] reset () 을 수행. tap → IME 활성화 path 의 단일
 *   진입점 (R2 정합 — 외장 키보드용 focusRequester 와의 분리 보존, R1 정합 — ~5 의
 *   tap → MoveCursor dispatch 영역 변경 0).
 *
 * - **+ — onPreviewKeyEvent 보조 보존**:
 *   외장 키보드 시점의 character key / 방향키 / Enter / Backspace / Delete 처리 본문을
 *    산출 (ASCII printable 영역) + 후속 결선 (방향키 / Enter / Backspace /
 *   Delete 명시 처리) 그대로 보존. descendant-first preview 정합 — onPreviewKeyEvent 가 먼저
 *   dispatch 받으므로 외장 키보드의 character / navigation 키는 invisible BasicTextField 의
 *   InputConnection 도달 전 EditorCommand 직접 dispatch 로 흡수 (true return — descendant-first
 *   consume). Modifier 단독 / 미 처리 키만 false return 으로 BasicTextField 위임.
 *
 * # focus 자동 재요청 변경
 *
 * - **— focus 자동 재요청**: Row root 의 `.onFocusChanged` 결선 신설 +
 *   `LaunchedEffect(hasFocus)` 자동 재요청 path 추가. focus 손실 시 자동 복구.
 *    의 `LaunchedEffect(Unit)` first composition focus 는 보존.
 * - **— LaunchedEffect key**: `hasFocus` boolean key 정합 (Compose
 *   semantics 의 cancel + 재실행 정합 명확). 무한 loop 회피 검증 — 1차 Planning §3.4.
 *
 * # callback dispatch + Snackbar + formattingState 변경
 *
 * - **R3 — 9 callback dispatch 결선** (): ToolbarPanel 의 텍스트 서식 4 callback
 *   ([onFormatChanged] / [onFontSizeChanged] / [onAlignmentChanged] / [onColorSelected]) 와
 *   페이지 설정 1 callback ([onPageSettingsChanged]) 이 [EditorViewModel.dispatch] 로 결선.
 *   손글씨 / 도형 / 이미지 4 callback (onPenConfigChanged / onShapeTypeChanged /
 *   onShapeStyleChanged / onImageInsertRequested) 은 + 영역으로 deferred 보존
 *   ( — onPenConfigChanged 결선 /  — Shape + Image 결선).
 * - **R4 — lastOutcome Snackbar 결선** (): [EditorViewModel.lastOutcome]
 *   StateFlow 구독 + [Scaffold] / [SnackbarHost] / [LaunchedEffect] 분기. Failed outcome 만
 *   Snackbar 표시 (Success / OverlayAdded / BackspaceNoOp / SelectionClamped / NoOp 은 silent).
 * - **R5 — formattingState cursor-driven derive** (+ ):
 *   [Document] + [Cursor] 변경 시 [deriveFormattingViewState] 가 cursor 위치의 Run.format 을
 *   읽어 [FormattingViewState] 를 산출. EditorViewModel 에 별도 StateFlow 미신설 (Composable
 *   안 derive 정합).
 * - **— EditorCommand.ApplyPageSettings**: LayoutTab 의 PageSettings 변경이
 *   [EditorCommand.ApplyPageSettings] 로 dispatch. 정합 — 첫 PermanentPage
 *   에 적용 (cursor.pageId 기반 영역은 +).
 *
 * # 보존된  / 2 / 3  산출
 *
 * - InputMode State Hoisting (Single Source of Truth) — .
 * - PageThumbnailPanel + EditorCanvas + ToolbarPanel 3-단 Row 레이아웃 — .
 * - splitPageAtCursor / focus / 키보드 이동 — .
 * - EditorCanvas (PageViewport / ViewportManager 결선) — .
 *
 * @param editorViewModel 단일 [EditorViewModel] (5 specialized VM cascading 폐기).
 * @param editorDependencies Editor 공유 의존성.
 * @param initialInputMode 초기 입력 모드 (기본값: TextInput).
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

    // ============================================================================
    //   — fingerAsPenEnabled state hoist
    //   (+ + + )
    //
    // ## 결정 적용
    // - **** — fingerAsPenEnabled state 를 EditorScreen 에 hoist (EditorScreen
    //   = SSoT). DrawTab Section 0 Switch toggle → onFingerAsPenEnabledChanged callback →
    //   본 state 갱신 → ToolbarPanel + EditorCanvas + InkInputLayer 로 cascading.
    // - **** — InputMode 보존 + fingerAsPenEnabled 별도 state. 기존 (
    //    ~ ) 의 InputMode toggle path 가 DrawTab Section 0 Switch alias 였던
    //   상황에서,  영역에서 InputMode 와 fingerAsPenEnabled 가 분리되었다.
    //   InputMode 의 의미 (TextInput / HandwritingInput / ShapeDrawing) 보존 — InsertTab 등
    //   타 영역의 InputMode 활용 path 는 변경 0.
    //
    // ## rememberSaveable 정합 (회복 정합)
    // process death / configuration change 시 fingerAsPenEnabled 도 InputMode 와 동일하게 회복
    // 정합. Boolean 은 rememberSaveable 의 default Saver 가 자동 처리 (Bundle/Parcelable 호환).
    //
    // ## 초기값 = false
    // 사용자 친화 초기 정합 — 첫 실행 시 손가락은 cursor placement (TapToMoveCursorLayer)
    // 위임이 default. Stylus 입력은 fingerAsPenEnabled 무관 항상 InkInputLayer 처리.
    // ============================================================================
    var fingerAsPenEnabled by rememberSaveable { mutableStateOf(false) }

    // ============================================================================
    //   — penConfig state hoist (+
    //   + 정합 — F8 P1 회귀 복구).
    //
    // ## 결정 적용
    // - **** — EditorScreen 이 [PenConfig] state 의 SSoT. DrawTab Section 1 ~ 4
    //   의 PenType / 색상 / baseWidth toggle → onPenConfigChanged callback → 본 state 갱신
    //   → ToolbarPanel ([currentPenConfig] 인자) + EditorCanvas ([penConfig] 인자,
    //   신규) → InkInputLayer ([penConfig] 인자, 정합) cascading.
    //
    // - **** — file-private [PenConfigSaver] (6 필드 직접 listSaver — penType
    //   ordinal / color / baseWidth / minWidth / maxWidth / alpha) 로 직렬화 — process death /
    //   configuration change 시 회복 정합.
    //
    // - **** — InkInputLayer 의 default 고정 path 폐기 ( 의
    //   `val penConfig = remember { PenConfig.default() }` 는  에서 인자 결선으로 갱신).
    //
    // ## F8 P1 root cause (Investigation 정합)
    //
    // 기존 본문 line 555 `currentPenConfig = PenConfig.default()` — 매 recomposition 마다
    // default 새 인스턴스. line 598-603 `onPenConfigChanged = { Log.d(...) }` — empty Log
    // lambda → state hoist 자체 미존재 → DrawTab UI 갱신 0 (PenType / 색상 / 두께 변경 시
    // toggle 시각 반영 불가). 본  의 hoist + cascade 로 회귀 복구.
    //
    // ## 초기값 = [PenConfig.default]
    // PEN / 검정 / 2.0pt baseWidth (PenType.PEN SSoT) — 사용자 친화 첫 진입 정합.
    //  의 InkInputLayer 본문 default 와 동일 (visual / behavioral 일관성 보존).
    // ============================================================================
    var penConfig by rememberSaveable(stateSaver = PenConfigSaver) {
        mutableStateOf(PenConfig.default())
    }

    // EditorViewModel StateFlow 구독
    val document by editorViewModel.document.collectAsState()
    val documentVersion by editorViewModel.documentVersion.collectAsState()
    val cursor by editorViewModel.cursor.collectAsState()
    val lastOutcome by editorViewModel.lastOutcome.collectAsState()

    //   — HandwritingViewModel 주입 (정합).
    //   ViewModelModule 에 등록된 viewModel { (editorViewModel) -> HandwritingViewModel(...) }
    //   factory 를 koinViewModel + parametersOf(editorViewModel) 로 호출. EditorViewModel
    //   인스턴스가 동일 NavBackStackEntry ViewModelStore 에서 cascading 되므로 dispatch 결선
    //   정합 보장 (HandwritingViewModel.endLiveStroke → EditorViewModel.dispatch(AddOverlay)).
    val handwritingViewModel: HandwritingViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel) }
    )

    // ============================================================================
    //   — Shape + Image ViewModel hoist ( +
    //   ) —  정합 회복.
    //
    // ## 결정 적용
    // - **+ + ** — [ShapeViewModel] 을
    //   별도 ViewModel 로 EditorScreen 안에서 직접 hoist.  의
    //   [HandwritingViewModel] sibling 패턴 정합 — `koinViewModel + parametersOf(editorViewModel)`.
    //   ViewModelModule.kt:619 의 `viewModel { (editorViewModel) -> ShapeViewModel(...) }`
    //   factory 가 단일 진입점.
    //
    // - **+ + ** — [ImageViewModel] 도
    //   동일 패턴 — `koinViewModel + parametersOf(editorViewModel, dpi)`. dpi 산출은
    //   EditorCanvas (DpiConstants.densityToDpi(LocalDensity.current.density)) 와 동일 SSoT
    //   정합 (DPI SSoT 정본 = DpiConstants). ViewModelModule.kt:653 의
    //   `viewModel { (editorViewModel, dpi) -> ImageViewModel(...) }` factory 의 dpi 인자.
    //
    // ## DI scope 정합
    // EditorScope (NavBackStackEntry-scoped ViewModelStore) 에서 cascading 되므로 동일
    // [EditorViewModel] 인스턴스가 dispatch 결선 정합 보장 — Shape: `editorViewModel.dispatch(
    // EditorCommand.AddOverlay)` / Image: 동일 path. process death / configuration change
    // 시 Koin scoped ViewModelStore 재사용으로 자동 회복 (HandwritingViewModel sibling 정합).
    //
    // ## DPI 산출 (LocalDensity SSoT)
    // [LocalDensity.current.density] 는 단위 dp 의 px 비율 — [DpiConstants.densityToDpi] 가
    // DPI (dots per inch, 표준 mdpi = 160 dpi 기준) 를 산출한다 (정본 등식은 DpiConstants 에
    // 귀속). EditorCanvas 본문 `dpi` 변수와 동일 SSoT 정합 (Editor 매체는 Compose LocalDensity 기반).
    // ============================================================================
    val density = LocalDensity.current
    val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }

    val shapeViewModel: ShapeViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel) }
    )

    // ============================================================================
    //   —  fix
    //   ([ShapeViewModel.selectedShapeType] + [ShapeViewModel.currentStyle]
    //   collectAsState 결선)
    //
    // ## 결정 적용
    // - **+ ** — EditorScreen 안 직접 collectAsState.
    //    의 [PenConfig] hoist sibling pattern 정합 (currentPenConfig
    //   hoist + onPenConfigChanged 결선) — ShapeType / ShapeStyle 도 동일 pattern 적용.
    //   [ShapeViewModel] 이 state owner / EditorScreen 이 collect site (UDF 정합) /
    //   [ToolbarPanel] 이 stateless presenter / [InsertTab] 이 selected 비교 site.
    // - **** — ToolbarPanel 시그니처의 default 값 (`= ShapeType.RECTANGLE`
    //   / `= ShapeStyle.DEFAULT`) 보존 (KISS + backward compat). 본 EditorScreen 호출
    //   site 는 항상 명시 인자 cascading — default fallback 미사용 (
    //   이전 회귀 영역 회복).
    //
    // ##  의미 회복 ()
    // 기존 ( hoist 산출 직후) ToolbarPanel 호출 site 가
    // selectedShapeType / currentShapeStyle 인자 cascading 0 → ToolbarPanel 의 default
    // 값 (RECTANGLE / DEFAULT) 만 InsertTab 으로 전달 → 사용자가 ELLIPSE / LINE / ARROW
    // 토글 시점에도 InsertTab 의 selected 시각이 RECTANGLE 로 고정 회귀 (사용자 manual
    // 검증 보고 — "그려보면 선택되는 걸 알 수 있긴 해"). 본 collectAsState +
    // 영역 ToolbarPanel 호출 site 인자 명시 결선으로 InsertTab selected 시각 정합 회복.
    //
    // ## ShapeViewModel state flow 명명 정합 (Investigation §4.4 line 218~222)
    // ShapeViewModel.kt 의 실제 StateFlow 명은 `selectedShapeType` (ShapeType) +
    // `currentStyle` (ShapeStyle). ToolbarPanel parameter 명은 `selectedShapeType` +
    // `currentShapeStyle` — `currentStyle` ≠ `currentShapeStyle` 명명 차이가 존재하나
    // ToolbarPanel parameter 가 SSoT (presenter 시그니처 보존) — EditorScreen 안에서
    // 변수 명을 `currentShapeStyle` 로 alias 하여 ToolbarPanel 인자 cascading 정합.
    // ============================================================================
    val selectedShapeType by shapeViewModel.selectedShapeType.collectAsState()
    val currentShapeStyle by shapeViewModel.currentStyle.collectAsState()

    // ============================================================================
    // 도형 그리기 1회 종료 시 자동 모드 해제.
    //
    // [ShapeViewModel.drawingMode] 는 그리기 라이프사이클 SSoT 다. 그리기 제스처 1회가 끝나면
    // (유효 도형 commit 성공 또는 too-small 폐기) 항상 DRAWING → IDLE 로 전이한다. 이 전이를
    // 관찰해 InputMode SSoT 를 [InputMode.TextInput] 으로 되돌려, 사용자가 도형 하나를 그린 뒤
    // 곧바로 텍스트 편집/도형 선택으로 복귀할 수 있게 한다.
    //
    // ## 전이 가드 (직전값 DRAWING && 현재값 IDLE)
    // drawingMode 는 시작 시 IDLE 이므로 "현재값 == IDLE" 단순 판정은 그리기 시작 전부터 매 프레임
    // 발화한다. 직전값을 [remember] 로 기억해 *전이* 만 트리거 — IDLE 고정 상태의 재발화를 차단한다.
    // commit 성공·too-small 폐기 모두 DRAWING → IDLE 이므로 본 전이가 두 종료 경로를 균일 포괄한다.
    //
    // ## 모드 가드 (inputMode is ShapeDrawing)
    // 전이 시점에 사용자가 이미 다른 모드로 빠져나갔다면(경쟁) InputMode 를 덮어쓰지 않는다.
    //
    // ## ModeSelectionGuard 와의 책임 분리
    // 해제 후 inputMode = TextInput 이 되면 위쪽 LaunchedEffect(inputMode) 의
    // ModeSelectionGuard.shouldDeselectOnEnter(TextInput) 는 false → 방금 그린 도형 선택이 보존된다.
    // 본 effect 는 종료 트리거, 가드는 진입 모드 판정으로 책임이 분리되어 충돌하지 않는다.
    // ============================================================================
    val drawingMode by shapeViewModel.drawingMode.collectAsState()
    val prevDrawingMode = remember { mutableStateOf(drawingMode) }
    LaunchedEffect(drawingMode) {
        if (prevDrawingMode.value == ShapeDrawingMode.DRAWING &&
            drawingMode == ShapeDrawingMode.IDLE &&
            inputMode is InputMode.ShapeDrawing
        ) {
            inputMode = InputMode.TextInput
        }
        prevDrawingMode.value = drawingMode
    }

    val imageViewModel: ImageViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel, dpi) }
    )

    // ============================================================================
    // ElementControllerSet 조립 (합성 site) — element 조작 입력 단일 진입점.
    //
    // 두 ViewModel 의 [com.starpiece.docunote.application.viewmodel.element.ElementTransformController]
    // (조작 라이프사이클) + 도메인 `hitTestOverlay` 콜백 + VM 고유 select/deselect hook 을 묶어
    // [EditorCanvas] → [EditorInputLayer] 의 hit-first element 조작 path 에 cascading 한다.
    //
    // ## hit 콜백 wiring (Koin 무변경)
    // [com.starpiece.docunote.di.EditorDependencies.layoutEngine] 의 `hitTestOverlay` 를 현재
    // document(`editorViewModel.document.value` — 콜백 내부 fresh read)와 결합하여 주입한다.
    // EditorViewModel / Koin factory 무변경 — layoutEngine 접근을 합성 site 의 콜백 1개로 좁힘.
    //
    // ## select/deselect hook 경유
    // Shape 선택은 스타일 백업, 해제는 스타일 복원이라는 type-고유 hook 을 [ShapeViewModel.selectShape]
    // / [ShapeViewModel.deselectShape] 가 wrap 하므로, controller 의 raw select/deselect 가 아니라
    // VM wrap 메서드를 콜백으로 주입한다 (Image 는 hook 부재 — thin forward).
    //
    // ## 인스턴스 안정성
    // [remember] 키 = 두 ViewModel + layoutEngine + editorViewModel (모두 안정 인스턴스). document
    // 는 콜백 내부 fresh read 이므로 document 변경 시 set 인스턴스가 재생성되지 않는다 —
    // EditorInputLayer 의 `pointerInput` 키에 본 set 이 포함되어 있으므로, 안정성이 gesture
    // coroutine 의 불필요한 restart 를 방지한다.
    // ============================================================================
    val elementControllers = remember(
        shapeViewModel,
        imageViewModel,
        editorDependencies.layoutEngine,
        editorViewModel
    ) {
        ElementControllerSet(
            shapeController = shapeViewModel.transformController,
            imageController = imageViewModel.transformController,
            hitTestOverlay = { pageId, point ->
                editorDependencies.layoutEngine.hitTestOverlay(
                    editorViewModel.document.value,
                    pageId,
                    point
                )
            },
            onSelectShape = { shapeViewModel.selectShape(it) },
            onSelectImage = { imageViewModel.selectImage(it) },
            onDeselectShape = { shapeViewModel.deselectShape() },
            onDeselectImage = { imageViewModel.deselectImage() }
        )
    }

    // ============================================================================
    // 선택 element context menu 신호 통합 collect (single-collect SSoT).
    //
    // 도형 / 이미지 두 VM 의 [com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest]
    // StateFlow 를 EditorScreen 에서 단 1회 collect 한다. cross-type 단일 선택 불변 (양 신호 중
    // 최대 1개만 non-null) 에 의해 `shapeRequest ?: imageRequest` 병합이 무모호하다. 병합값
    // [activeContextMenuRequest] 와 삭제 hub callback 은 [EditorCanvas] 로 하향 전달되며
    // (state down / event up), EditorCanvas 는 신호를 재-collect 하지 않고 anchor 변환 + Popup
    // 표시만 담당한다 (신호 SSoT 는 controller, UI 중복 보관 금지).
    // ============================================================================
    val shapeContextMenuRequest by shapeViewModel.contextMenuRequest.collectAsState()
    val imageContextMenuRequest by imageViewModel.contextMenuRequest.collectAsState()
    val activeContextMenuRequest = shapeContextMenuRequest ?: imageContextMenuRequest

    // ============================================================================
    // 선택 element 삭제 dispatch hub.
    //
    // context menu 의 삭제 액션이 합류하는 단일 진입점이다. non-null 인 신호 측을 순수 helper
    // [resolveSelectedElementDeleteTarget] 로 식별해 해당 type VM 의 삭제 메서드
    // (`deleteSelectedShape` / `deleteSelectedImage`) 로 라우팅한다 — Composable 이 dispatch 를
    // 직접 호출하지 않고 VM 메서드 (dispatch SSoT keystone) 를 경유한다. 삭제 직후 양 VM 의
    // context menu 신호를 함께 소거해 소멸 element id 의 dangling 신호를 제거한다.
    // ============================================================================
    val onSelectedElementDelete: () -> Unit = {
        when (
            resolveSelectedElementDeleteTarget(
                shapeContextMenuRequest,
                imageContextMenuRequest
            )
        ) {
            SelectedElementDeleteTarget.SHAPE -> shapeViewModel.deleteSelectedShape()
            SelectedElementDeleteTarget.IMAGE -> imageViewModel.deleteSelectedImage()
            SelectedElementDeleteTarget.NONE -> Unit
        }
        // 삭제 후 dangling 신호 가드 — 양 VM 모두 dismiss (소멸 element id 잔존 차단).
        shapeViewModel.dismissContextMenu()
        imageViewModel.dismissContextMenu()
    }

    // ============================================================================
    // 선택 element context menu 닫기 hub (비-삭제 dismiss).
    //
    // 외부 tap 등 삭제를 동반하지 않는 닫기 경로가 합류하는 진입점이다. 신호 SSoT 인 controller 의
    // 소거를 VM 메서드 (`dismissContextMenu`) 경유로 호출한다 — UI 가 controller 를 직접 노출받지
    // 않는다. cross-type 단일 선택 불변과 무관하게 양 VM 을 dismiss 해도 부작용이 없다 (소거는
    // 멱등 — 이미 null 인 측은 no-op).
    // ============================================================================
    val onSelectedElementDismiss: () -> Unit = {
        shapeViewModel.dismissContextMenu()
        imageViewModel.dismissContextMenu()
    }

    // ============================================================================
    // 닫기 트리거 T1 — back press.
    //
    // context menu 가 떠 있을 때 (`activeContextMenuRequest != null`) back 입력을 가로채 메뉴를
    // 닫는다. [BackHandler] 는 enabled 가 false 면 back 을 소비하지 않으므로, 메뉴가 없을 때의
    // 기존 back 동작 (Editor 이탈 등) 은 그대로 보존된다. 닫기는 비-삭제 dismiss hub
    // ([onSelectedElementDismiss]) 로 합류한다 (controller 소거를 VM forward 경유).
    // ============================================================================
    BackHandler(enabled = activeContextMenuRequest != null) {
        onSelectedElementDismiss()
    }

    // ============================================================================
    // 닫기 트리거 T4 — 선택 해제 시 신호 소거.
    //
    // context menu 신호는 선택된 element 의 anchor 를 가리키므로, 그 element 의 선택이 풀리면
    // (selectedShapeId / selectedImageId 가 null 로 전이) 신호는 dangling 이 된다. 선택 id 를
    // effect key 로 삼는다 — LaunchedEffect 는 key 의 모든 변경(non-null -> non-null 재선택 포함)
    // 에서 재실행되며, 내부 `if (== null)` 가드가 실제 소거를 null 전이에서만 작동시킨다(멱등 —
    // 이미 null 인 신호는 no-op). T3 (삭제 동반 dismiss) 과 별개로, 외부 요인 (모드 전환 가드 등)
    // 에 의한 선택 해제 경로까지 닫기를 보장한다.
    // ============================================================================
    val selectedShapeId by shapeViewModel.selectedShapeId.collectAsState()
    val selectedImageId by imageViewModel.selectedImageId.collectAsState()
    LaunchedEffect(selectedShapeId) {
        if (selectedShapeId == null) {
            shapeViewModel.dismissContextMenu()
        }
    }
    LaunchedEffect(selectedImageId) {
        if (selectedImageId == null) {
            imageViewModel.dismissContextMenu()
        }
    }

    // ============================================================================
    // 모드 전환 시 stale element 선택 누수 차단.
    //
    // 선택된 도형/이미지의 핸들은 [EditorCanvas] 의 ShapeLayer / ImageLayer 가 selectedXElement
    // StateFlow non-null 여부로 InputMode 무관 always-on 렌더링한다. element 선택은 TextInput
    // 모드의 hit-first 판정에서만 일어나므로, TextInput 이 아닌 모드로 전환하면 그 선택은 조작
    // 불가능한 stale 선택이 되고 핸들만 화면에 잔존한다.
    //
    // [inputMode] state 변화를 키로 단일 effect 에서 [ModeSelectionGuard] 정책을 적용해, 모드를
    // 바꾸는 site (onInputModeChanged / onShapeTypeChanged 등)가 여럿이어도 동일 가드가 보장되도록
    // 한다 (해제 호출 분산 방지, SSoT).
    // ============================================================================
    LaunchedEffect(inputMode) {
        if (ModeSelectionGuard.shouldDeselectOnEnter(inputMode)) {
            elementControllers.deselectAll()
        }
    }

    // ============================================================================
    //   — SAF Image picker launcher ( +
    //   ) —  정합 회복.
    //
    // ## 결정 적용
    // - **+ ** — [rememberLauncherForActivityResult] +
    //   [ActivityResultContracts.GetContent] 으로 SAF image picker 등록. URI 결과 시점에
    //   [resolveTargetPageIdForOverlay] 위임 (cursor.pageId 우선 + 첫 PermanentPage fallback —
    //   EditorInputLayer 의 동일 정책 정합) + [ImageViewModel.insertImage] dispatch 결선.
    //
    // ## ContentResolver byte path ()
    // [ImageViewModel.insertImage] 본문이 [android.content.ContentResolver.openInputStream]
    // + [android.graphics.BitmapFactory.Options.inJustDecodeBounds] 로 픽셀 크기를 직접
    // 추출 — EditorScreen 의 SAF launcher 는 URI 만 dispatch. ByteArray 변환은 ImageViewModel
    // 안 IO thread 영역, ContentResolver SSoT 는 ViewModelModule.kt:658 의
    // `androidContext().contentResolver` (EditorScreen 의 LocalContext.current 의존 0).
    //
    // ## targetPageId fallback 정합
    // cursor.pageId 가 document.pages 안에 없으면 (이론상 불가) 첫 PermanentPage 로 fallback.
    // 둘 다 실패 (모두 EphemeralPage 인 비정상 상태) 시 SAF launcher 의 URI 결과는 silent
    // discard — Log.w 로 가시성 보강.
    // ============================================================================
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { contentUri ->
            val targetPageId = resolveTargetPageIdForOverlay(document, cursor)
            if (targetPageId != null) {
                imageViewModel.insertImage(contentUri, targetPageId) {
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            "EditorScreen",
                            "Image inserted: " +
                                "uri=$contentUri, targetPageId=${targetPageId.raw}"
                        )
                    }
                }
            } else {
                Log.w(
                    "EditorScreen",
                    "Image insert skipped — " +
                        "no resolvable target PageId (cursor.pageId=${cursor.pageId.raw} " +
                        "not found in document.pages, no PermanentPage fallback). uri=$contentUri"
                )
            }
        }
    }

    // R5 — formattingState cursor-driven derive (+ )
    //   pendingFormat overlay — collapsed-selection 서식 토글 시 toolbar 즉시 반영.
    //   pendingFormat 이 non-null 이면 cursor 위치의 Run.format 에 pending patch 를 overlay
    //   하여 FormattingViewState 산출 — 사용자가 Bold toggle 등을 누르면 toolbar 가 즉시
    //   활성 상태로 갱신됨 (아직 텍스트 입력 전이므로 Document 에는 변화 없음).
    val pendingFormat by editorViewModel.pendingFormat.collectAsState()
    val formattingState = remember(document, cursor, pendingFormat) {
        deriveFormattingViewState(document, cursor, pendingFormat)
    }

    // ToolbarRenderingState —  한정 default 고정 (UDQ-1 = A 정합)
    val renderingState = remember(documentVersion) {
        ToolbarRenderingState(renderVersion = documentVersion.toInt(), stylusOnlyMode = true)
    }

    // R4 — lastOutcome Snackbar host ()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(lastOutcome) {
        when (val outcome = lastOutcome) {
            is ExecutionOutcome.PromotionFailed -> {
                snackbarHostState.showSnackbar(
                    "서식 적용 실패: ${outcome.cause.message ?: outcome.cause::class.simpleName}"
                )
            }
            is ExecutionOutcome.SplitFailed -> {
                snackbarHostState.showSnackbar(
                    "페이지 나누기 실패: ${outcome.cause.message ?: outcome.cause::class.simpleName}"
                )
            }
            is ExecutionOutcome.MergeFailed -> {
                snackbarHostState.showSnackbar(
                    "페이지 합치기 실패: ${outcome.cause.message ?: outcome.cause::class.simpleName}"
                )
            }
            // — 나머지 outcome 은 silent (Success / OverlayAdded / BackspaceNoOp
            // / SelectionClamped / NoOp 은 사용자 알림 불필요).
            ExecutionOutcome.Success,
            is ExecutionOutcome.OverlayAdded,
            is ExecutionOutcome.BackspaceNoOp,
            is ExecutionOutcome.SelectionClamped,
            is ExecutionOutcome.NoOp -> Unit
        }
    }

    // FocusRequester — 키보드 입력 캡처.
    //
    // #   — focus 자동 재요청 (+ )
    //
    // recomposition 후 focus 가 다른 Composable (e.g. ToolbarPanel 의 IconButton) 으로 이동
    // 또는 system 이벤트로 손실되는 경우 EditorScreen 의 onPreviewKeyEvent 가 동작하지 않는
    // 회귀가 보고됨 ( 회귀 보고서 — Wiki Worklog `Iteration5-Regression-Planning`).
    //
    // ## 결선 path
    // 1. **first composition focus**: LaunchedEffect(Unit) — 한 번만 실행 ( 보존).
    // 2. **자동 재요청 path**: LaunchedEffect(hasFocus) — `!hasFocus` 일 때 requestFocus().
    //    Modifier.onFocusChanged 가 focusState.isFocused 를 hasFocus state 에 반영.
    //
    // ## 무한 loop 회피 (R1 — 1차 Planning §3.4 검증)
    // - LaunchedEffect(boolean) key — hasFocus 가 true → false → true 의 매 변경마다 cancel
    //   + 재실행. requestFocus() 호출 → onFocusChanged 가 isFocused = true 로 전환 → hasFocus
    //   = true → LaunchedEffect cancel + 재실행 (이번엔 `if (!hasFocus)` 가 false → no-op).
    //   동일 boolean 재호출은 Compose semantics 상 0 (key 동일 시 미실행).
    // - first composition 시점에는 hasFocus = false → LaunchedEffect(Unit) + LaunchedEffect(
    //   hasFocus) 모두 실행 → requestFocus() 가 2 번 호출. FocusRequester 의 idempotent
    //   정합으로 무해 (R4 — 1차 Planning §3.4 정합).
    val focusRequester = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(hasFocus) {
        if (!hasFocus) {
            focusRequester.requestFocus()
        }
    }

    // ================================================================================
    //   — IME 결선 state hoist
    //
    // ## 결정 적용
    // - **** — invisible BasicTextField + focusRequester +
    //   LocalSoftwareKeyboardController.show() path 의 결선 state 를 EditorScreen 에 hoist.
    // - **** — invisible BasicTextField 의 size/alpha (Modifier.size(1.dp).alpha(0f))
    //   를 본 결선의 BasicTextField 본문에 적용 (하단 Box wrapper 안 BasicTextField 본문 참조).
    // - **** — TextFieldValue 를 EditorScreen 안에 hoist (별도 ViewModel 미신설).
    // - **** — BasicTextField 의 위치는 EditorScreen 의 Box wrapper 안 (Row 와
    //   BasicTextField 가 sibling — Scaffold content lambda 안 Box).
    // - **** — TextFieldValue holder 는 rememberSaveable + TextFieldValue.Saver
    //   로 process death 회복 정합 (Saver 는 Compose 표준 제공 saver — `TextFieldValue.Saver`).
    //
    // ## focusRequester 의 분리 (R2 — Planning)
    // - 상단의 `focusRequester` ( — 외장 키보드 onPreviewKeyEvent 용) 는
    //   Row 의 modifier 에 결선되어 보존.
    // - 본 `imeFocusRequester` 는 **별도** FocusRequester 로 invisible BasicTextField 전용 —
    //    영역에서 TapToMoveCursorLayer 의 onTapDispatched 가 본 imeFocusRequester +
    //   keyboardController 를 호출하여 IME 를 활성화시킬 예정.
    //
    // ## onValueChange —  영역 한정
    // 본  의 onValueChange 는 단순 state 갱신 (`imeTextFieldValue = newValue`) 만 수행.
    // diff suffix-stripping → EditorCommand 매핑 본문은  영역.
    //
    // ## R3 — Compose IME 활성화 정합
    // BasicTextField 의 size 1.dp + alpha 0f 가 IME 활성화에 충분한 measurable bounds 를 제공
    // 하는지의 runtime 검증은 사용자 manual 영역 ( — Verification 영역).
    // ================================================================================

    // IME TextFieldValue holder — +
    var imeTextFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }

    // IME focusRequester — (외장 키보드용 focusRequester 와 분리 — R2)
    val imeFocusRequester = remember { FocusRequester() }

    // IME keyboard controller — .
    //    영역에서는 변수 보존 ( 의 TapToMoveCursorLayer onTapDispatched callback
    //   에서 keyboardController?.show() 호출 cascading 예정).
    val keyboardController = LocalSoftwareKeyboardController.current

    // R4 — Scaffold 안 SnackbarHost ()
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        // ============================================================================
        //   — Box wrapper ()
        //
        // 본 Box 는  에서 신설된 wrapper 로, 기존 3단 Row 와 invisible
        // BasicTextField 를 sibling 으로 보유. 기존 Row 의 modifier chain (`fillMaxSize +
        // padding(paddingValues) + focusRequester(focusRequester) + focusable() +
        // onFocusChanged + onPreviewKeyEvent`) 은 ~5 산출 보존 정합으로 변경 0.
        //
        // BasicTextField 는 Modifier.size(1.dp).alpha(0f) () 로 화면 비표시 +
        // 1 dp 의 measurable bounds 를 확보 (Compose IME 활성화 정합) — Box 의 좌상단 (default
        // alignment) 에 배치되며, Row 의 가시 영역을 가리지 않음.
        // ============================================================================
        Box(modifier = Modifier.fillMaxSize()) {
            // 3단 레이아웃 (~5 산출 보존 — Row 의 modifier chain 변경 0)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .focusRequester(focusRequester)
                    .focusable()
                    //   — focus 자동 재요청 결선 ().
                    //   focusState.isFocused → hasFocus state 갱신 → 상단 LaunchedEffect(hasFocus)
                    //   가 자동 재요청 path 를 트리거. — boolean key 정합.
                    .onFocusChanged { focusState ->
                        hasFocus = focusState.isFocused
                    }
                    .onPreviewKeyEvent { keyEvent ->
                        //   — onPreviewKeyEvent 보조 보존
                        //   (+ 정합).
                        //
                        //    산출 invisible BasicTextField 가 IME path 를 흡수하는
                        //   상황에서도, 외장 키보드 (블루투스 / 키보드 커버) 시점의 character /
                        //   navigation 키는 본 path 가 descendant-first preview 정합으로 먼저
                        //   dispatch 받는다. true return → consume → BasicTextField 의
                        //   InputConnection 도달 0 (중복 dispatch 회피).
                        //
                        //   본 path 의 명시 분기 — 방향키 (DirectionLeft/Right/Up/Down) /
                        //   Backspace / Delete / Enter (IME / NumPad) / ASCII printable.
                        //   Modifier 단독 (Shift / Ctrl / Alt / Meta) / 비-ASCII / 미 처리 Key
                        //   는 false return → BasicTextField 위임 (한글 IME composing / commit 등
                        //   은 BasicTextField 의 onValueChange path 가 흡수 —  산출).
                        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                        // Composing commit guard —
                        // composing 활성 상태에서 navigation / control 키 입력 시
                        // composing 을 강제 commit 한 후 원래 키를 처리한다.
                        //
                        // composing 중 MoveCursor 가 EditorEngine 커서를 이동시키면,
                        // 이후 IME 의 composing 갱신이 ImeTextDiff.Replace →
                        // DeleteBackward 를 산출할 때 composing buffer 가 아닌 다른
                        // char 를 삭제하여 데이터 손상이 발생할 수 있다.
                        //
                        // composition 을 null 로 설정하면 Compose framework 가 내부적으로
                        // finishComposingText() 를 호출하여 composing 을 확정한다.
                        // text 는 보존하여 이미 모델에 반영된 composing text 소실을 방지.
                        val isNavigationOrControl = keyEvent.key in navigationOrControlKeys
                        if (isNavigationOrControl && imeTextFieldValue.composition != null) {
                            imeTextFieldValue = TextFieldValue(
                                text = imeTextFieldValue.text,
                                selection = TextRange(imeTextFieldValue.text.length),
                                composition = null
                            )
                        }

                        when (keyEvent.key) {
                            Key.DirectionLeft -> {
                                editorViewModel.dispatch(
                                    EditorCommand.MoveCursor(
                                        CursorTarget.Direction(
                                            MoveDirection.Left,
                                            MoveGranularity.Character
                                        )
                                    )
                                )
                                true
                            }
                            Key.DirectionRight -> {
                                editorViewModel.dispatch(
                                    EditorCommand.MoveCursor(
                                        CursorTarget.Direction(
                                            MoveDirection.Right,
                                            MoveGranularity.Character
                                        )
                                    )
                                )
                                true
                            }
                            Key.DirectionUp -> {
                                editorViewModel.dispatch(
                                    EditorCommand.MoveCursor(
                                        CursorTarget.Direction(
                                            MoveDirection.Up,
                                            MoveGranularity.Line
                                        )
                                    )
                                )
                                true
                            }
                            Key.DirectionDown -> {
                                editorViewModel.dispatch(
                                    EditorCommand.MoveCursor(
                                        CursorTarget.Direction(
                                            MoveDirection.Down,
                                            MoveGranularity.Line
                                        )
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
                            //   — ASCII printable character key
                            //   (— codePoint 0x20 ~ 0x7E 한정).
                            //
                            //   본 분기는 명시 navigation / control Key (방향키 / Backspace / Delete /
                            //   Enter) 다음에 배치된 fallback path 다 — 명시 Key 가 매칭되지 않은
                            //   character key 만 본 분기에 도달한다. Modifier 단독 입력 (Shift / Ctrl
                            //   / Alt / Meta) 은 utf16CodePoint == 0 → isAsciiPrintable false → 분기 0
                            //   (R2 정합).
                            //
                            //   한글 IME composing / commit 영역은 별도 영역 (IME
                            //   D + C 보강) — 본 path 는 ASCII printable 만 처리하며 한글 IME 의
                            //   InputConnection / commitText path 는 별도 BasicTextField 또는 자체
                            //   InputConnection 결선 ( Stage 영역) 에서 다룬다.
                            else -> {
                                if (isAsciiPrintable(keyEvent.utf16CodePoint)) {
                                    val char = keyEvent.utf16CodePoint.toChar()
                                    editorViewModel.dispatch(
                                        EditorCommand.InsertText(char.toString())
                                    )
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                    }
            ) {
                // 좌측: 페이지 썸네일 패널 ( 한정 — navigateToPage 결선은 + 영역)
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
                            Log.d(
                                "EditorScreen",
                                "navigateToPage: 향후 구현 영역"
                            )
                        }
                    }
                )

                // 중앙: EditorCanvas —  (PageViewport + ViewportManager 결선) +
                //    (+ — inputMode + handwritingViewModel
                //   시그니처 격상) +  (— HandwritingViewModel 명시
                //   인자 결선). 정합 — 직접 인자 전달 (EditorDependencies 미통합).
                //
                //    영역: handwritingViewModel 인자 명시 결선 — koinViewModel 으로 주입된
                //                 인스턴스가 EditorCanvas 의 HandwritingInput branch 안 InkInputLayer
                //                 호출에 cascading 됨 ( 의 InkInputLayer 본문 결선).
                EditorCanvas(
                    document = document,
                    inputMode = inputMode,
                    renderingPipeline = editorDependencies.renderingPipeline,
                    viewportCalculator = editorDependencies.viewportCalculator,
                    inputCoordinateResolver = editorDependencies.inputCoordinateResolver,
                    //   —  분류 D 정합 — EditorCanvas 가
                    //   CursorLayer / InkPreviewLayer (ERASER 분기) 의 EMU → pixel 변환 SSoT
                    //   로 PositionCalculator 위임. editorDependencies.positionCalculator 직접
                    //   cascading (DI 정합 — EditorDependencies 의 동일 인스턴스 활용, koinInject
                    //   미도입).
                    positionCalculator = editorDependencies.positionCalculator,
                    handwritingViewModel = handwritingViewModel,
                    cursor = cursor,
                    editorViewModel = editorViewModel,
                    //   — TextInput branch 의 CursorLayer 가
                    //   LayoutEngine.resolveCaretPosition 호출 (+ 정합).
                    //   editorDependencies.layoutEngine 직접 cascading (DI 정합 —  영역에서
                    //   별도 koinInject 미도입, EditorDependencies 의 동일 인스턴스 활용).
                    layoutEngine = editorDependencies.layoutEngine,
                    // ====================================================================
                    //   — onTapDispatched callback 결선
                    //   (+ + ).
                    //
                    // ## callback 본문
                    // 1. **imeFocusRequester.requestFocus()** () —
                    //    산출 invisible BasicTextField 에 focus 부여 → Compose IME activation
                    //    chain 진입 (BasicTextField 가 focus 시 InputConnection 생성).
                    // 2. **keyboardController?.show()** () — soft keyboard
                    //    표시 명시 호출 (focus 만으로는 일부 단말 / IME 에서 미표시되는 회귀
                    //    회피). nullable safe-call (CompositionLocal 미제공 환경 안전성).
                    // 3. **imeTextFieldValue = TextFieldValue("")** () —
                    //    buffer reset. tap → MoveCursor dispatch 즉시 시점 reset 정합. 다음
                    //    onValueChange 가 oldText="" / newText="입력문자" 등으로 진입 →
                    //     산출 ImeTextDiff suffix-stripping 의 정확한 diff 산출 보장
                    //    (tap 전 buffer 잔존 영향 0).
                    //
                    // ## R2 정합 (Planning) — BasicTextField focus contention
                    // 본 callback 안 imeFocusRequester.requestFocus() 호출은 외장 키보드용
                    // focusRequester (Row 의 modifier 결선) 에서 invisible BasicTextField 의
                    // imeFocusRequester 로 focus 를 명시 전이한다. 이는 R2 정합 — tap → focus
                    // → IME show 의 단계적 전이 (외장 키보드 onPreviewKeyEvent 의 path 는
                    // BasicTextField 가 focus 받기 전 descendant-first preview 로 이미 처리됨).
                    //
                    // ## R3 정합 (Planning) — imeTextFieldValue reset 의 buffer 영향
                    // reset 시점은 tap → MoveCursor dispatch 즉시 (정합).
                    // 다음 onValueChange 가 oldText="" 로 시작 → diff 산출 정합 (
                    // 산출의 suffix-stripping 정확성 보장).
                    // ====================================================================
                    onTapDispatched = {
                        imeFocusRequester.requestFocus()
                        keyboardController?.show()
                        imeTextFieldValue = TextFieldValue("")
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "onTapDispatched: " +
                                    "imeFocusRequester.requestFocus + keyboardController.show + " +
                                    "imeTextFieldValue reset"
                            )
                        }
                    },
                    //   — fingerAsPenEnabled cascading
                    //   (+ + + 정합).
                    //   EditorCanvas 가 본 인자를 InkInputLayer.fingerAsPenEnabled 로 cascading —
                    //   Touch + fingerAsPenEnabled = false + InputMode.TextInput 시 InkInputLayer
                    //   skip → TapToMoveCursorLayer 위임 정합.
                    fingerAsPenEnabled = fingerAsPenEnabled,
                    //   — penConfig cascading (+
                    //   정합). EditorCanvas 가 본 인자를 InkInputLayer.penConfig
                    //   로 cascading —  의 default 고정 path 폐기.
                    penConfig = penConfig,
                    // ====================================================================
                    //   — ShapeViewModel + ImageViewModel +
                    //   ShapeRenderer + ImageRenderer cascading ( +  +
                    //   + 정합).
                    //
                    // ## ViewModel cascading ( 산출 hoist)
                    //  영역에서 hoist 된 [ShapeViewModel] / [ImageViewModel] 인스턴스
                    // (koinViewModel + parametersOf) 가 EditorCanvas 의 inner Box 안 ShapeLayer
                    // (Z=2.5) / ImageLayer (Z=2.7) placement 의 인자로 cascading —
                    // zIndex ordering 정합.
                    //
                    // ## Renderer cascading (EditorDependencies SSoT)
                    // [com.starpiece.docunote.di.EditorDependencies.shapeRenderer] /
                    // [com.starpiece.docunote.di.EditorDependencies.imageRenderer] 가 EditorCanvas
                    // 의 ShapeLayer / ImageLayer placement 의 인자로 cascading — DI 정합 (Stage
                    // 3+ 영역의 Renderer 본문 변경 0).
                    // ====================================================================
                    shapeViewModel = shapeViewModel,
                    imageViewModel = imageViewModel,
                    // ElementControllerSet cascading — hit-first element 조작 path 의 hit
                    //   resolve + 선택/조작 라이프사이클 단일 진입점 (합성 site 조립분).
                    elementControllers = elementControllers,
                    // 선택 element context menu 통합 신호 + 삭제 hub callback 하향 전달
                    //   (state down / event up). EditorCanvas 가 anchor 변환 + Popup 표시 담당,
                    //   신호 재-collect 0 (single-collect SSoT 는 EditorScreen).
                    selectedElementContextMenuRequest = activeContextMenuRequest,
                    onSelectedElementDelete = onSelectedElementDelete,
                    onSelectedElementDismiss = onSelectedElementDismiss,
                    shapeRenderer = editorDependencies.shapeRenderer,
                    imageRenderer = editorDependencies.imageRenderer,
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
                    //   — currentPenConfig state 결선
                    //   (정합 — F8 P1 회귀 복구). 기존 ( 산출)
                    //   `PenConfig.default()` 매 recomposition 새 인스턴스 path 폐기 — penConfig
                    //   hoist state 가 SSoT.
                    currentPenConfig = penConfig,

                    // R3 — 텍스트 서식 4 callback dispatch 결선 ()
                    onFormatChanged = { simpleTextFormat ->
                        editorViewModel.dispatch(
                            EditorCommand.ApplyTextFormat(simpleTextFormat.toTextFormatPatch())
                        )
                    },
                    onFontSizeChanged = { fontSizePt ->
                        // SimpleTextFormat.fontSize 는 pt 단위 (FontSizePresets) — TextFormatPatch.fontSize
                        // 는 half-points (Editor v0.5 spec §4.4 정합) — FontSizePresets.toHalfPoints
                        // 로 변환.
                        editorViewModel.dispatch(
                            EditorCommand.ApplyTextFormat(
                                TextFormatPatch(fontSize = FontSizePresets.toHalfPoints(fontSizePt))
                            )
                        )
                    },
                    onAlignmentChanged = { textAlignment ->
                        editorViewModel.dispatch(
                            EditorCommand.ApplyParagraphFormat(
                                ParagraphFormatPatch(alignment = textAlignment)
                            )
                        )
                    },
                    onColorSelected = { argbColor ->
                        editorViewModel.dispatch(
                            EditorCommand.ApplyTextFormat(TextFormatPatch(color = argbColor))
                        )
                    },

                    // 입력 모드 ( 산출 보존)
                    onInputModeChanged = { mode ->
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "InputMode changed: ${inputMode.displayName()} -> ${mode.displayName()}"
                            )
                        }
                        inputMode = mode
                    },

                    //   — onPenConfigChanged state 결선
                    //   (+ + 정합 — F8 P1 회귀 복구).
                    //
                    //   기존 ( 산출) empty Log lambda → DrawTab Section 1~4
                    //   의 PenType / 색상 / baseWidth toggle 시 state 갱신 0 → DrawTab UI
                    //   visual reflection 0 회귀 (F8) 의 root cause. 본  영역에서 state
                    //   갱신 결선 → DrawTab UI 즉시 반영 + InkInputLayer 의 startLiveStroke /
                    //   endLiveStroke 의 PenConfig 인자에 cascading.
                    onPenConfigChanged = { newConfig ->
                        penConfig = newConfig
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "PenConfig changed: " +
                                    "penType=${newConfig.penType}, color=${newConfig.color}, " +
                                    "baseWidth=${newConfig.baseWidth}"
                            )
                        }
                    },
                    // ====================================================================
                    //   —  fix
                    //   (selectedShapeType / currentShapeStyle 인자 명시 cascading)
                    //
                    // ## 결정 적용
                    // - **** — EditorScreen 의 collectAsState 산출 변수
                    //   ([selectedShapeType] / [currentShapeStyle]) 를 ToolbarPanel 호출
                    //   site 에 명시 인자로 cascading. 기존 ( 산출 직후)
                    //   본 인자 cascading 0 → ToolbarPanel 의 default 값 (RECTANGLE /
                    //   DEFAULT) 만 InsertTab 으로 전달 → 사용자가 ELLIPSE / LINE / ARROW
                    //   토글 시점에도 InsertTab 의 selected 시각이 RECTANGLE 로 고정 회귀.
                    // - **** — ToolbarPanel 시그니처의 default 값
                    //   (`= ShapeType.RECTANGLE` / `= ShapeStyle.DEFAULT`) 보존 — 본 EditorScreen
                    //   호출 site 만 명시 인자 cascading. ToolbarPanel 시그니처 변경 0 (R3
                    //   정합 — backward compat 영역 보존).
                    // ====================================================================
                    selectedShapeType = selectedShapeType,
                    currentShapeStyle = currentShapeStyle,

                    // ====================================================================
                    //   — Shape + Image callback dispatch
                    //   ( + ) —  정합 회복.
                    //
                    // ## 결정 적용
                    // - **— onShapeTypeChanged**: stub Log lambda 폐기 →
                    //   [ShapeViewModel.setShapeType] dispatch + `inputMode = InputMode.ShapeDrawing`
                    //   전환 결선.  본문은 InsertTab Section 1 의 ShapeType toggle 시 본
                    //   callback 으로 ShapeViewModel state 갱신 + InputMode 전환 후 [EditorCanvas]
                    //   의 ShapeDrawing branch 가 활성화 ( 영역 — Layer placement).
                    // - **— onShapeStyleChanged**: stub Log lambda 폐기 →
                    //   [ShapeViewModel.setStyle] dispatch 결선. ShapeViewModel 의 method 명은
                    //   `setStyle` (`setShapeStyle` 이 아닌).
                    // - **— onImageInsertRequested**: stub Log lambda 폐기 →
                    //   [imagePickerLauncher.launch]("image/*") 호출 결선. SAF GetContent 가
                    //   image/* MIME filter 로 시스템 image picker 호출 → URI 결과 → 상단의
                    //   imagePickerLauncher callback 본문 → [ImageViewModel.insertImage] dispatch.
                    //
                    // ## InputMode 전환 ()
                    // ShapeType 변경 시 자동으로 [InputMode.ShapeDrawing] 으로 전환 — 사용자가
                    // InsertTab 에서 도형 선택 후 즉시 도형 그리기 mode 진입 정합 ( UX
                    // 정합). [EditorCanvas] 의 ShapeDrawing branch 는  영역에서 활성화 —
                    // 본  에서는 inputMode state 갱신만 수행 (Layer placement 는 ).
                    // ====================================================================
                    onShapeTypeChanged = { shapeType ->
                        // 같은 도형 도구 재선택 토글 해제.
                        //   판정은 [ShapeViewModel.setShapeType] 호출 *전* 에 수행한다 —
                        //   setShapeType 이 selectedShapeType 를 즉시 갱신하므로, 비교를
                        //   먼저 하지 않으면 항상 동일 판정으로 false-toggle 된다.
                        val isReselectSameTool =
                            inputMode is InputMode.ShapeDrawing &&
                                shapeViewModel.selectedShapeType.value == shapeType
                        if (isReselectSameTool) {
                            // 같은 도구 재선택 → 모드 해제(토글). 도구 타입은 유지하여
                            //   다음 진입 시 동일 도구가 자연 선택되게 한다(setShapeType 미호출).
                            //   InsertTab selected 강조는 InputMode 전이로 자동 해제된다.
                            inputMode = InputMode.TextInput
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    "EditorScreen",
                                    "ShapeType re-selected: $shapeType, " +
                                        "InputMode → TextInput (toggle off)"
                                )
                            }
                        } else {
                            shapeViewModel.setShapeType(shapeType)
                            inputMode = InputMode.ShapeDrawing
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    "EditorScreen",
                                    "ShapeType changed: $shapeType, " +
                                        "InputMode → ShapeDrawing"
                                )
                            }
                        }
                    },
                    onShapeStyleChanged = { shapeStyle ->
                        shapeViewModel.setStyle(shapeStyle)
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "ShapeStyle changed: " +
                                    "lineColor=${shapeStyle.lineStyle.color}, " +
                                    "lineWidth=${shapeStyle.lineStyle.width}"
                            )
                        }
                    },
                    onImageInsertRequested = {
                        imagePickerLauncher.launch("image/*")
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "Image picker launched (image/*)"
                            )
                        }
                    },

                    // 페이지 나누기 ( 산출 보존)
                    onPageBreakInsertRequested = {
                        editorViewModel.splitPageAtCursor()
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorScreen", "splitPageAtCursor dispatched")
                        }
                    },

                    // — PageSettings 변경 dispatch 결선 (—
                    // PermanentPage 만 허용. 첫 PermanentPage 적용 영역 — cursor.pageId 기반은 +).
                    currentPageSettings = remember(document) {
                        document.firstPermanentPageSettings()
                    },
                    onPageSettingsChanged = { newPageSettings ->
                        val targetPageId = document.pages
                            .firstOrNull { it is PermanentPage }
                            ?.id
                        if (targetPageId != null) {
                            editorViewModel.dispatch(
                                EditorCommand.ApplyPageSettings(
                                    pageId = targetPageId,
                                    pageSettings = newPageSettings
                                )
                            )
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    "EditorScreen",
                                    "ApplyPageSettings dispatched (pageId=${targetPageId.raw})"
                                )
                            }
                        } else if (BuildConfig.DEBUG) {
                            Log.w(
                                "EditorScreen",
                                "onPageSettingsChanged skipped: no PermanentPage in Document"
                            )
                        }
                    },

                    //   — fingerAsPenEnabled / callback cascading
                    //   (+ + 정합).
                    //   ToolbarPanel → DrawTab Section 0 Switch 결선 path. EditorScreen 의
                    //   rememberSaveable state 가 SSoT (정합 — process death /
                    //   configuration change 회복 정합).
                    fingerAsPenEnabled = fingerAsPenEnabled,
                    onFingerAsPenEnabledChanged = { enabled ->
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "fingerAsPenEnabled toggled: " +
                                    "old=$fingerAsPenEnabled → new=$enabled"
                            )
                        }
                        fingerAsPenEnabled = enabled
                    }
                )
            }

            // ============================================================================
            //   — invisible BasicTextField 결선
            //
            // ## 결정 적용
            // - **** — invisible BasicTextField + imeFocusRequester 결선.
            //   imeFocusRequester 는 EditorScreen state hoist 영역의 별도 FocusRequester
            //   (외장 키보드용 focusRequester 와 분리 — R2).
            // - **** — Modifier.size(1.dp).alpha(0f) 으로 화면 비표시. 1 dp 의
            //   measurable bounds 가 Compose IME 활성화 정합 (R3 — 사용자 manual 검증 영역).
            // - **** — value/onValueChange 가 EditorScreen hoist 의 imeTextFieldValue
            //   state 와 결선.
            //
            // ## onValueChange —  영역 한정
            // 본  의 onValueChange 는 단순 state 갱신만 수행. diff suffix-stripping →
            // EditorCommand 매핑 본문은  영역 — 본 Stage 의 작업 분리 정합 (Spec CRITICAL
            // 항목 — onValueChange diff 매핑 본문 작성 금지).
            //
            // ## focus 우선순위
            // 본 BasicTextField 가 focus 를 자동으로 가져가지 않도록 별도의 LaunchedEffect /
            // requestFocus 호출 미배치.  영역의 TapToMoveCursorLayer onTapDispatched
            // callback 에서 imeFocusRequester.requestFocus() + keyboardController?.show() 를
            // 명시 호출하여 사용자 tap 시 IME 활성화 (R1 — Planning 정합).
            //
            // 기존  의 focusRequester (외장 키보드 onPreviewKeyEvent 용) 가
            // first composition 시점에 focus 를 점유하므로, 본 BasicTextField 는 idle 상태로
            // 대기 —  의 tap-to-IME 결선이 cascading 될 때까지 IME 미활성화.
            // ============================================================================
            BasicTextField(
                value = imeTextFieldValue,
                onValueChange = { newValue ->
                    // ====================================================================
                    //   — diff 산출 + EditorCommand dispatch
                    //
                    // ## 결정 적용
                    // - **** — suffix-stripping diff 알고리즘으로 oldText /
                    //   newText 비교 → InsertText / DeleteBackward / Replace 매핑.
                    // - **+ ** — 한글 IME composing 자동 흡수
                    //   (Compose framework 가 매 composing 시점마다 onValueChange 호출 →
                    //   본 helper 가 단순 text diff 매핑).
                    //
                    // ## dispatch chain
                    // 1. computeImeTextDiff(oldText, newText) → ImeTextDiff sealed 결과.
                    // 2. ImeTextDiff.toEditorCommands() → List<EditorCommand> 매핑.
                    // 3. forEach { editorViewModel.dispatch(cmd) } — 순차 dispatch.
                    // 4. imeTextFieldValue = newValue — state 갱신 (composition 보존).
                    //
                    // ## 한글 IME composing 보존 ()
                    // newValue 의 composition 이 non-null 인 상태에서도 imeTextFieldValue 를
                    // newValue 로 그대로 갱신 — Compose framework 가 다음 composing 시점에
                    // 동일 composition 위치 정합 보장. 의 reset (tap 시 비우기)
                    // 은  영역 (TapToMoveCursorLayer onTapDispatched callback).
                    //
                    // ## NoChange 처리 (R4)
                    // diff 가 NoChange 이면 toEditorCommands() == emptyList() — forEach 가
                    // no-op 으로 동작. dispatch 0 정합.
                    // ====================================================================

                    // Composing 상태 감지 — EditorViewModel 의 undo group 연동.
                    //
                    // TextFieldValue.composition 의 null/non-null 전이를 감지하여
                    // EditorViewModel.notifyComposingStateChanged 를 호출합니다.
                    //
                    // ## 전이 정책
                    // - oldComposition == null && newComposition != null → composing 진입
                    //   → notifyComposingStateChanged(true) → EditorEngine.beginUndoGroup
                    // - oldComposition != null && newComposition == null → composing 종료
                    //   → notifyComposingStateChanged(false) → EditorEngine.commitUndoGroup
                    // - 동일 상태 (null→null / non-null→non-null) → 호출 없음 (중복 방지)
                    //
                    // ## composing commit guard 연동
                    // onPreviewKeyEvent 의 composing commit guard 가 composition = null 로
                    // 강제 설정 → 본 onValueChange 가 트리거 → oldComposition non-null /
                    // newComposition null 감지 → notifyComposingStateChanged(false) → group
                    // commit 자연 발생.
                    val wasComposing = imeTextFieldValue.composition != null
                    val isComposing = newValue.composition != null
                    if (wasComposing != isComposing) {
                        editorViewModel.notifyComposingStateChanged(isComposing)
                    }

                    val diff = computeImeTextDiff(imeTextFieldValue.text, newValue.text)
                    diff.toEditorCommands().forEach { cmd ->
                        editorViewModel.dispatch(cmd)
                    }
                    imeTextFieldValue = newValue
                },
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f)
                    .focusRequester(imeFocusRequester)
            )
        }
    }

    //  한정 — onCut / onCopy / onPaste / onDelete 는 EditorScreenHost cascading 으로
    // MainActivity 의 Clipboard helper 4종에 라우팅됩니다 (본 컴포저블 직접 호출 0 — +
    // 영역에서 Context Menu / Long-press gesture 결선 후 본문 연결 예정).
    @Suppress("UNUSED_EXPRESSION")
    onCutAction; @Suppress("UNUSED_EXPRESSION")
    onCopyAction; @Suppress("UNUSED_EXPRESSION")
    onPasteAction; @Suppress("UNUSED_EXPRESSION")
    onDeleteAction

    //   — keyboardController 변수 보존 (Acceptance Criteria 4).
    //    영역의 TapToMoveCursorLayer onTapDispatched callback 결선 시점에
    //   keyboardController?.show() 호출 cascading. 본  영역에서는 LocalSoftwareKeyboardController
    //   의 CompositionLocal 추출 + 변수 보존만 수행 (정합).
    @Suppress("UNUSED_EXPRESSION")
    keyboardController
}

// ====================================================================================
// helper — formattingState cursor-driven derive (+ )
// ====================================================================================

/**
 * cursor 위치의 Run.format 을 [FormattingViewState] 로 변환.
 *
 * — Run 단위 derive (cursor 위치 직전 Run 의 format).
 * — EditorScreen Composable 안 derive (별도 EditorViewModel StateFlow 미신설).
 *
 * # 알고리즘
 * 1. cursor.paragraphId 의 Paragraph 검색 — 미발견 시 default [FormattingViewState] 반환.
 * 2. cursor.charOffset 위치의 Run 검색 — [Paragraph.findRunAtOffset]. 미발견 시 default 반환.
 * 3. Run.format → [SimpleTextFormat] 변환 + Paragraph.format.alignment 결합.
 *
 * # pendingFormat overlay
 * [pendingFormat] 이 non-null 이면 cursor 위치의 Run.format (base) 에 pending patch 를
 * overlay 하여 [SimpleTextFormat] 산출. 이는 collapsed-selection 서식 토글 시 toolbar 가
 * 즉시 반영되도록 보장 (Document mutation 전 transient state).
 *
 * 빈 paragraph (Run 미존재) 에서도 pendingFormat 이 non-null 이면 default [TextFormat] 에
 * patch 를 overlay 하여 toolbar 반영 — 사용자가 빈 paragraph 에서 Bold toggle 후 입력
 * 시작하기 전에도 toolbar Bold 활성 상태를 볼 수 있음.
 *
 * # 빈 paragraph 처리
 * Paragraph.runs 가 비어 있으면 default [FormattingViewState] 반환 (사용자가 첫 입력 전 상태).
 *
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor].
 * @param pendingFormat collapsed-selection 서식 토글의 transient patch. null 이면 overlay 없음.
 * @return cursor 위치의 서식이 반영된 [FormattingViewState].
 */
private fun deriveFormattingViewState(
    document: Document,
    cursor: Cursor,
    pendingFormat: TextFormatPatch?
): FormattingViewState {
    val paragraph = document.findParagraph(cursor.paragraphId)
        ?: return if (pendingFormat != null) {
            // Paragraph 미발견이지만 pendingFormat 존재 — default TextFormat 에 overlay
            FormattingViewState(
                currentFormat = SimpleTextFormat.fromTextFormat(
                    pendingFormat.applyTo(com.starpiece.docunote.domain.document.model.TextFormat())
                )
            )
        } else {
            FormattingViewState()
        }

    val alignment = paragraph.format.alignment
    val run = paragraph.findRunAtOffset(cursor.charOffset)

    if (run == null) {
        // Run 미발견 — 빈 paragraph 또는 offset 범위 초과
        return if (pendingFormat != null) {
            FormattingViewState(
                currentFormat = SimpleTextFormat.fromTextFormat(
                    pendingFormat.applyTo(com.starpiece.docunote.domain.document.model.TextFormat())
                ),
                currentAlignment = alignment
            )
        } else {
            FormattingViewState(currentAlignment = alignment)
        }
    }

    // Run 존재 — base format 에 pendingFormat overlay (있으면)
    val effectiveFormat = if (pendingFormat != null) {
        pendingFormat.applyTo(run.format)
    } else {
        run.format
    }
    return FormattingViewState(
        currentFormat = SimpleTextFormat.fromTextFormat(effectiveFormat),
        currentAlignment = alignment
    )
}

/**
 * [SimpleTextFormat] → [TextFormatPatch] 변환.
 *
 * 본 변환은 "ToolbarPanel 의 onFormatChanged 가 새 SimpleTextFormat 전체를 전달"하는 기존
 * 시그니처를 보존하며, 모든 nullable field 를 명시 값으로 채워 dispatch — 즉, ApplyTextFormat
 * 은 selection 안의 모든 Run 에 본 SimpleTextFormat 의 7 field 를 일괄 적용합니다.
 *
 * **fontSize 단위 변환**: SimpleTextFormat.fontSize 는 pt (Float) — TextFormatPatch.fontSize 는
 * half-points (Int) — [FontSizePresets.toHalfPoints] 정합.
 */
private fun SimpleTextFormat.toTextFormatPatch(): TextFormatPatch = TextFormatPatch(
    fontFamily = fontFamily,
    fontSize = FontSizePresets.toHalfPoints(fontSize),
    bold = isBold,
    italic = isItalic,
    underline = isUnderline,
    strikethrough = isStrikethrough,
    color = color
)

/**
 * Document 안 첫 [PermanentPage] 의 [PageSettings] 반환. 없으면 [PageSettings.DEFAULT].
 *
 * 정합 —  영역 한정 첫 PermanentPage 적용. cursor.pageId 기반
 * 산출은 + 영역.
 */
private fun Document.firstPermanentPageSettings(): PageSettings =
    pages.firstOrNull { it is PermanentPage }
        ?.let { (it as PermanentPage).pageSettings }
        ?: PageSettings.DEFAULT

// ====================================================================================
// helper — ASCII printable character key 판정 ( )
// ====================================================================================

/**
 * [codePoint] 가 ASCII printable 범위 (0x20 ~ 0x7E) 인지 판정.
 *
 * —  의 character key 분기는 ASCII printable 범위 (space ~ tilde)
 * 한정. 한글 IME (composing / commit) 영역은  (+ C 보강) 으로 위임.
 *
 * **범위 근거**:
 * - 0x20 (space) ~ 0x7E (tilde) — ASCII 의 출력 가능 문자 95 개 (제어 문자 0x00 ~ 0x1F /
 *   0x7F DEL 제외).
 * - 본 범위 안에는 영문 대/소문자 / 숫자 / 특수문자 (`!@#$%^&*()` 등) 가 모두 포함.
 *
 * **분기 0 (false) 케이스**:
 * - utf16CodePoint == 0 — Modifier 단독 (Shift / Ctrl / Alt / Meta) 또는 control 키.
 * - 0x00 ~ 0x1F — ASCII 제어 문자 (BS / TAB / LF / CR / ESC 등 — 명시 Key 분기 우선).
 * - 0x7F — DEL.
 * - 0x80+ — 비-ASCII (한글 / 일본어 / 한자 / Emoji 등 — + 영역).
 *
 * @param codePoint [androidx.compose.ui.input.key.KeyEvent.utf16CodePoint] 의 Int 값.
 * @return [codePoint] 가 ASCII printable 범위 안이면 true, 아니면 false.
 */
private fun isAsciiPrintable(codePoint: Int): Boolean = codePoint in 0x20..0x7E

/**
 * composing commit guard 대상 키 집합.
 *
 * composing 활성 상태에서 이 키들이 입력되면 composing 을 강제 commit 한 후
 * 원래 키 처리를 수행한다. composing 중 커서 이동 / 삭제 / 문단 분리가 발생하면
 * composing buffer 와 EditorEngine 커서 위치가 불일치하여 데이터 손상이 발생할 수 있다.
 */
private val navigationOrControlKeys = setOf(
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.DirectionUp,
    Key.DirectionDown,
    Key.Backspace,
    Key.Delete,
    Key.Enter,
    Key.NumPadEnter,
)

// ====================================================================================
// helper — Overlay targetPageId 해석 (  — )
// ====================================================================================

/**
 * Image / Shape Overlay 추가 시점의 targetPageId 를 결정한다 (
 *  — 정합).
 *
 * # 결정 정책 (EditorInputLayer 의 동일명 helper 정합 — + )
 *
 * 1. ****: [Cursor.pageId] 가 [Document.pages] 안에 존재하면 그대로 사용.
 * 2. **fallback**: cursor.pageId 가 [Document.pages] 안에 존재하지 않는 경우
 *    첫 [PermanentPage] 를 fallback 으로 사용 — silent failure 가시성 정합으로 [Log.w] 보강.
 * 3. **fallback 도 실패** (document.pages 가 모두 EphemeralPage 이거나 빈 list — 이론상 도달
 *    불가) → `null` 반환. 호출자 (SAF launcher callback / + 의 ShapeDrawing path) 가
 *    별도 [Log.w] + dispatch skip 처리.
 *
 * # EditorInputLayer 의 동일 helper 와의 관계
 *
 * [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] 안의
 * `resolveTargetPageId` 와 동일 정책이지만, 해당 helper 는 `private` 가시성으로 EditorInputLayer.kt
 * 안에 캡슐화되어 있다 (  산출 — ~12 산출 보존
 * 정합으로 본  영역에서 가시성 변경 0). 본 EditorScreen file-private helper 는
 * 동일 정책을 흡수하며, 별도 helper 파일 (예: `OverlayTargetPageResolver.kt`) 으로의 통합은
 * + 영역 (DRY 통합 영역).
 *
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor].
 * @return Overlay 추가 targetPageId. 결정 불가 시 `null`.
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer
 */
private fun resolveTargetPageIdForOverlay(
    document: Document,
    cursor: Cursor
): PageId? {
    // 1. cursor.pageId 가 document.pages 안에 존재하면 그대로 사용 ().
    val cursorPage = document.pages.firstOrNull { it.id == cursor.pageId }
    if (cursorPage != null) {
        return cursorPage.id
    }

    // 2. fallback — 첫 PermanentPage. silent failure 가시성 보강.
    val firstPermanent = document.pages.firstOrNull { it is PermanentPage }
    if (firstPermanent != null) {
        Log.w(
            "EditorScreen",
            "resolveTargetPageIdForOverlay fallback to first " +
                "PermanentPage (cursor.pageId=${cursor.pageId.raw} not found in document.pages). " +
                "fallbackPageId=${firstPermanent.id.raw}"
        )
        return firstPermanent.id
    }
    return null
}

//   (UDQ-2 = A 정합):
//    의 private `EditorCanvas` placeholder Box 는 폐기되었습니다 — 본 컴포저블의
//   본문은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] (public) 로
//   격상되어 [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderViewport]
//   를 v0.2 시그니처 (`viewportPages: List<PageViewport>`) 정합으로 호출합니다.
