package com.starpiece.docunote.presentation.compose.editor

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tracing.trace
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.DeletePageTarget
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.presentation.compose.screens.model.ImageStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementDeleteTarget
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.ShapeStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.isEnabledFor
import com.starpiece.docunote.presentation.compose.screens.model.resolveImageStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.resolvePanelImageStyle
import com.starpiece.docunote.presentation.compose.screens.model.resolvePanelShapeStyle
import com.starpiece.docunote.presentation.compose.screens.model.resolvePanelShapeType
import com.starpiece.docunote.presentation.compose.screens.model.resolveSelectedElementDeleteTarget
import com.starpiece.docunote.presentation.compose.screens.model.resolveShapeStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.selectedElementMenuActionsFor
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.common.tracing.TraceSectionNames
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.ParagraphFormatPatch
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionFormat
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.presentation.compose.screens.CurrentPageIndexCache
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanel
import com.starpiece.docunote.presentation.compose.screens.editor.DeletePageConfirmDialog
import com.starpiece.docunote.presentation.compose.screens.editor.EditorFocusEntry
import com.starpiece.docunote.presentation.compose.screens.editor.editorFocusEntryRedirect
import com.starpiece.docunote.presentation.compose.screens.editor.rememberEditorFocusEntry
import com.starpiece.docunote.presentation.compose.screens.isTextContextMenuActionEnabled
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.compose.screens.resolveRenderedTextContextMenuRequest
import com.starpiece.docunote.presentation.compose.screens.resolveTextContextMenuActions
import com.starpiece.docunote.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.docunote.presentation.compose.toolbar.PenToolMemory
import com.starpiece.docunote.presentation.compose.toolbar.eraserTipConfig
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel
import com.starpiece.docunote.presentation.compose.toolbar.detectMarginPreset
import com.starpiece.docunote.presentation.compose.toolbar.resolvePenConfigChange
import com.starpiece.docunote.presentation.compose.util.ImeInputCoordinator
import com.starpiece.docunote.presentation.compose.util.ImeModelObservation
import com.starpiece.docunote.presentation.compose.util.IME_PRECEDING_TEXT_WINDOW
import com.starpiece.docunote.presentation.compose.util.applyToolbarTextFormat
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.input.ModeSelectionGuard
import com.starpiece.docunote.presentation.input.ShapeToolRelease
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * InputMode Custom Saver — sealed class 를 String 으로 직렬화.
 */
private val InputModeSaver = Saver<InputMode, String>(
    save = { inputMode ->
        when (inputMode) {
            InputMode.TextInput -> "TextInput"
            InputMode.ShapeDrawing -> "ShapeDrawing"
        }
    },
    restore = { saved ->
        when (saved) {
            "TextInput" -> InputMode.TextInput
            "ShapeDrawing" -> InputMode.ShapeDrawing
            // 인식 불가 문자열(구버전 Bundle 의 "ElementSelect" 및 제거된 손글씨 전용 값
            // 포함)은 기본 모드로 폴백.
            else -> InputMode.TextInput
        }
    }
)

/**
 * [PenConfig] 의 Compose listSaver.
 *
 * # 책임
 *
 * [rememberSaveable] 으로 hoist 된 [PenConfig] state 가 process death / configuration change
 * (rotation / theme 변경 / locale 변경 등) 시 Bundle 직렬화 path 를 통해 회복되도록 6 필드 직접
 * [listSaver] 로 직렬화한다.
 *
 * # 6 필드 직접 listSaver (KISS)
 *
 * [PenConfig] 의 6 필드 ([PenConfig.penType] / [PenConfig.color] / [PenConfig.baseWidth] /
 * [PenConfig.minWidth] / [PenConfig.maxWidth] / [PenConfig.eraserPressureEnabled]) 를 list 로 직접
 * 저장한다 — 별도 wrapper / Bundle helper 도입 0 (KISS / YAGNI 정합).
 *
 * **타입 정합**:
 * - [PenType] 은 [Enum.ordinal] 으로 [Int] 직렬화 → [PenType.entries] index 로 복원.
 * - [PenConfig.color] 는 [Int] (ARGB).
 * - [PenConfig.baseWidth] / [PenConfig.minWidth] / [PenConfig.maxWidth] 은 [Float] (Points 단위).
 * - [PenConfig.eraserPressureEnabled] 는 [Boolean].
 *
 * **복원 폴백**: 인덱스마다 타입을 검사하고, 결손이거나 타입이 다르면 예외 대신 [PenConfig.default]
 * 필드값으로 폴백한다. 앱 업데이트 경계에서 오는 옛 Bundle 도 이 규칙으로 처리된다 — 5필드 Bundle 은
 * 6번째가 없어 필압 반영이 꺼짐으로, 그보다 옛 6필드 Bundle 은 6번째 자리에 [Int] alpha 가 있어
 * [Boolean] 검사에 걸리지 않으므로 역시 꺼짐으로 복원된다.
 *
 * # 위치 — Presentation Layer
 *
 * 본 Saver 는 Presentation Layer ([com.starpiece.docunote.presentation.compose.editor.EditorScreen]
 * 의 internal val) 에 위치한다. Domain Layer 의 [PenConfig] 가 Compose Saveable runtime 에
 * 의존하지 않도록 분리 (Clean Architecture 정합 — Domain Layer 는 Android Framework 비의존).
 * Presentation Layer 의 [InputModeSaver] 와 동일 sibling pattern. `internal` 가시성은
 * `PenConfigSaverTest` (같은 모듈 test 소스셋)의 직접 접근을 위한 것이다.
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
internal val PenConfigSaver = listSaver<PenConfig, Any>(
    save = { config ->
        listOf(
            config.penType.ordinal,
            config.color,
            config.baseWidth,
            config.minWidth,
            config.maxWidth,
            config.eraserPressureEnabled
        )
    },
    restore = { saved ->
        val default = PenConfig.default()
        PenConfig(
            penType = (saved.getOrNull(0) as? Int)?.let { PenType.entries.getOrNull(it) } ?: default.penType,
            color = saved.getOrNull(1) as? Int ?: default.color,
            baseWidth = saved.getOrNull(2) as? Float ?: default.baseWidth,
            minWidth = saved.getOrNull(3) as? Float ?: default.minWidth,
            maxWidth = saved.getOrNull(4) as? Float ?: default.maxWidth,
            eraserPressureEnabled = saved.getOrNull(5) as? Boolean ?: default.eraserPressureEnabled
        )
    }
)

/**
 * [MarginPreset] Custom Saver — enum 을 name 문자열로 직렬화.
 *
 * 상태 타입은 [MarginPreset]? 다 (nullable). 미인식 문자열(향후 entry rename 등)에서
 * `restore` 는 null 을 반환하며, [rememberSaveable] 은 그 null 을 그대로 감싼 non-null
 * `MutableState<MarginPreset?>` 를 돌려준다 — init 람다가 재실행되는 것이 아니다. 복원된
 * null 은 "명시 의도 없음 → 여백 설정으로부터의 파생 판정만 사용" 이라는
 * [com.starpiece.docunote.presentation.compose.toolbar.LayoutTab] 의 기존 null 의미론과
 * 정확히 같은 값이므로, 별도 폴백 규약 없이 안전하게 강등된다.
 *
 * [InputModeSaver] / [PenConfigSaver] 와 동일 sibling pattern (Presentation Layer
 * file-private 배치 — Domain Layer 가 Compose Saveable runtime 에 의존하지 않는다).
 *
 * @see InputModeSaver
 * @see PenConfigSaver
 */
private val MarginPresetSaver = Saver<MarginPreset?, String>(
    save = { it?.name },
    restore = { saved -> MarginPreset.entries.firstOrNull { it.name == saved } }
)

/**
 * [PageId] Custom Saver — raw 문자열 직렬화. [MarginPresetSaver] sibling(file-private).
 */
private val PageIdSaver = Saver<PageId?, String>(
    save = { it?.raw },
    restore = { saved -> PageId(saved) }
)

/**
 * 여백 프리셋 재-seed 발화 판정 — owner [PageId] "전환" 시에만 true.
 *
 * `margins` 값은 입력이 아니다 — 같은 페이지 안 값 변화(사용자 mm 편집·Undo)로 재-seed 하면
 * 명시 CUSTOM 선택이 파생 판정에 덮이는 결함(ADR-0019 가 금지한 형태)이 재발한다. null
 * owner(전이 창)는 판정 보류다 — 전환으로 취급하지 않는다.
 *
 * @param previousOwnerPageId 직전에 관측한 owner PageId.
 * @param ownerPageId 현재 owner PageId.
 */
internal fun shouldReseedMarginPreset(previousOwnerPageId: PageId?, ownerPageId: PageId?): Boolean =
    ownerPageId != null && previousOwnerPageId != null && previousOwnerPageId != ownerPageId

/**
 * 메인 에디터 화면 컴포넌트.
 *
 * # Shape / Image state 결선
 *
 * - **ShapeViewModel state collectAsState**:
 *   [ShapeViewModel.selectedShapeType] (StateFlow<ShapeType>) + [ShapeViewModel.currentStyle]
 *   (StateFlow<ShapeStyle>) 를 EditorScreen 안에서 직접 [collectAsState] 로 collect 한다 —
 *   [PenConfig] hoist sibling pattern (currentPenConfig hoist + onPenConfigChanged
 *   결선) 과 동일 UDF pattern 을 적용한다. ShapeViewModel = state owner /
 *   EditorScreen = collect site / [ToolbarPanel] = stateless presenter / `InsertTab` = selected
 *   비교 site.
 *
 * - **ToolbarPanel default + 호출 site effective cascading**:
 *   ToolbarPanel 시그니처의 default 값 (`= ShapeType.RECTANGLE` / `= ShapeStyle.DEFAULT` /
 *   `selectedImageStyle = null`) 은 명시 인자 없는 호출처(Preview · 테스트)용이다 (KISS).
 *   EditorScreen 호출 site 만 effective 값 (`panelShapeType` / `panelShapeStyle` — 도형 선택
 *   중이면 선택 element 값, 비선택이면 다음-그리기 값 — 과 `panelImageStyle`) 을 명시 인자로
 *   cascading 하여, 선택 element 스타일 표시/편집과
 *   ELLIPSE / LINE / ARROW 도구 토글 시 InsertTab 의 selected 시각이 정확히 반영된다.
 *
 * - **fingerAsPenEnabled cascading**:
 *   fingerAsPenEnabled rememberSaveable hoist + ToolbarPanel cascading + EditorCanvas
 *   cascading 으로, ShapeType / ShapeStyle cascading 과 동일 UDF pattern 을 따른다.
 *
 * # Shape / Image ViewModel hoist
 *
 * - **Shape**:
 *   [ShapeViewModel] 인스턴스를 [koinViewModel] + [parametersOf] 로 hoist 한다 (별도 ViewModel +
 *   EditorScreen 직접 hoist). [HandwritingViewModel] sibling 패턴을 따른다.
 *   `onShapeTypeChanged` callback 이 `shapeViewModel.setShapeType` +
 *   `inputMode = InputMode.ShapeDrawing` 전환으로 결선된다. `onShapeStyleChanged` callback 은
 *   [resolveShapeStyleTarget] 판정 기반 분기 hub 다 — 도형 선택 중이면
 *   `shapeViewModel.updateSelectedStyle` (선택 element 의 style 교체), 비선택이면
 *   `shapeViewModel.setStyle` (다음-그리기 기본 스타일) 로 라우팅된다. 패널 표시값
 *   (`panelShapeStyle` / `panelShapeType`) 도 같은 선택 도형 collect State 에서 파생 상태로
 *   derive 되어 표시 = builder base = 라우팅 판정의 동일-source 불변이 성립한다. 루트 본문은 선택 element 값을
 *   읽지 않는다 — 드래그 프레임마다 바뀌는 값을 읽으면 프레임마다 이 함수 전체가 다시 구성되기 때문이다.
 *
 * - **Image**:
 *   [ImageViewModel] 인스턴스를 [koinViewModel] + [parametersOf] 로 hoist 한다 (dpi 인자 — EditorCanvas
 *   본문 산출 SSoT 정합 — [DpiConstants.densityToDpi]([LocalDensity.current].density)). SAF launcher
 *   ([rememberLauncherForActivityResult] + [ActivityResultContracts.GetContent]) 를 등록하여 URI
 *   결과 시점에 URI 만 [ImageViewModel.prepareImagePlacement] 로 넘겨 배치 모드를 연다 — 삽입 대상
 *   페이지·위치는 배치 확정([ImageViewModel.commitPlacement])이 받는 페이지·지점이다(공급형
 *   `AddOverlay.Target.Page`). 배치 모드의 권위는 [ImageViewModel.pendingPlacement](non-null =
 *   배치 모드)이며, 이 화면은 그 전이에 진입 정리(element·텍스트 선택 해제, 도형 모드면 TextInput
 *   복귀)를 걸고, 배치 취소 입력(Back · Esc · 도형 도구 선택 · 펜 설정 변경 · 손가락-펜 전환)을
 *   [ImageViewModel.cancelPlacement] 한 진입점에 잇는다. 배치 입력(누르기·끌기·떼기)과 안내 배너·고스트
 *   ·페이지 바깥 dim 은 [EditorCanvas] 가 같은 권위로 결선한다.
 *   `onImageInsertRequested` callback 이 [imagePickerLauncher] 의 `launch` 호출
 *   (image MIME filter wildcard) 로 직접 결선된다. `onImageStyleChanged` callback 은
 *   [resolveImageStyleTarget] 판정 기반 hub 다 — Image 선택 중이면
 *   `imageViewModel.updateSelectedImageStyle` (선택 element 의 style 교체, ReplaceOverlay
 *   단일 dispatch), 비선택이면 no-op drop 으로 라우팅된다 (Image 는 다음-그리기 스타일
 *   상태가 없어 Shape 의 NEXT_DRAW 등가물이 부재 — emit↔deselect race 방어 분기).
 *   패널 표시값 (`panelImageStyle`) 도 같은 선택 이미지 collect State 에서 파생 상태로
 *   derive 되어 표시 = builder base = 라우팅 판정의 동일-source 불변이 성립하며,
 *   `panelImageStyle` 의 non-null 자체가 `InsertTab` 의 Image 테두리 섹션 전환 게이트다.
 *
 * - **이미지 삽입 위치 판정**:
 *   삽입 사각형은 [com.starpiece.docunote.domain.image.ImagePlacement] 가 대상 페이지·지점과 원본
 *   크기로 산출하고, 대상 페이지는 배치 확정이 받은 페이지다(공급형 `Target.Page` — 도형·손글씨·eraser
 *   가 그린 band 로 owner 를 각인하는 것과 같은 공급형).
 *
 * - **ContentResolver byte path**:
 *   [ImageViewModel.prepareImagePlacement] 본문이 [android.content.ContentResolver.openInputStream] +
 *   [android.graphics.BitmapFactory.Options.inJustDecodeBounds] 로 픽셀 크기를 직접 추출한다 —
 *   EditorScreen 의 SAF launcher 는 URI 만 dispatch 한다 (ByteArray 변환은 ImageViewModel 안 IO
 *   thread 영역 — ContentResolver 는 ViewModelModule 의 ImageViewModel factory 가 주입하는
 *   `androidContext()` 의 것이 SSoT 다).
 *
 * # IME 결선
 *
 * - **EditorInputLayer(tap 경로) onTapDispatched**:
 *   [EditorCanvas] 호출 site 의 `onTapDispatched` callback 본문에서 세션 활성화(`activateImeSession`) +
 *   `LocalSoftwareKeyboardController.show()` 호출 + `imeCoordinator` buffer reset 을 수행하여,
 *   tap → IME 활성화 path 의 단일 진입점이 된다(tap → MoveCursor dispatch 는 변경되지 않는다).
 *   invisible BasicTextField 의 focus 요청은 이 callback 에 없다 — 세션 활성 전이가 composition
 *   에 반영된 뒤 별도 effect(`LaunchedEffect(imeSessionActive)`, editor Spec §18.3)가 수행하며,
 *   이미 Active 인 tap 은 focus 를 다시 요청하지 않는다. `.show()` 자체는 세션 재활성화가
 *   readOnly 해제만으로 프레임워크 표출을 여는 통상 경로에서는 no-op 이고, IME 인셋의 하강
 *   시작 에지를 전달하지 않는 기기의 표출 폴백으로만 쓰인다.
 *
 * - **onPreviewKeyEvent 결선 (공통 조상 Box)**:
 *   이미지 배치 모드인 동안의 `Esc` KeyDown 은 아래 모든 처분보다 먼저 배치 취소
 *   ([ImageViewModel.cancelPlacement])로 소비된다(편집형 필드 focus 여부 무관).
 *   외장 키보드 시점의 키 처리를 [handleEditorPreviewKey] 로 위임한다(부수효과가 콜백 인자로
 *   전부 노출되는 production 소유 순수 함수). 인터셉터는 invisible BasicTextField 의 공통 조상
 *   Box 에 배선되어, 조상→자손 터널링으로 focus 를 쥔 자손보다 먼저 dispatch 받는다(focus-무관
 *   도달). **편집형 양보(claim) 보유자가 focus 를 쥔 상태([isEditableFieldFocused])면 전 키를
 *   pass-through**한다(dispatch/composing 부수효과 0) — 그 필드 자신의 InputConnection·내장
 *   KeyMapping 이 편집을 처리한다. 그렇지 않으면 현행 문서 편집 라우팅이 적용된다 — bare
 *   방향키/Home/End 는 shift 여부로 MoveCursor 또는 ExtendSelection dispatch + consume(true)
 *   (참고: editor Spec §9.4·§23.5), bare Enter/Backspace/Delete 는 shift 무관 EditorCommand dispatch + consume(true),
 *   bare Page Up/Down 은 뷰포트 전용 페이지 전환(consume(true) 이되 EditorCommand 비생성 —
 *   참고: editor Spec §9.4), Ctrl+Z/Y 는 Undo/Redo, Ctrl+Home/End 는 첫/마지막 페이지 전환(동일하게
 *   EditorCommand 비생성), Ctrl+X/C/V 및 `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키는 클립보드
 *   host 위임(editor Spec §24.4 · 참고: §9.4), Ctrl+A 는 전체 선택(`EditorCommand.SelectPageText`
 *   dispatch — 선택이 걸친 시각 페이지가 2장 이상이면 그 전 구간, 아니면 표시 페이지), 그 외
 *   Ctrl 조합은 no-op swallow(consume),
 *   **문자 키는 조상 Box 에서 소비하지
 *   않고(false return) focus 자손 BasicTextField 의 InputConnection 으로 위임**하여 한글 IME
 *   조합/commit 이 onValueChange path 로 흡수된다 — 문자 InsertText 는 IME onValueChange 단일
 *   경로다.
 *
 * # focus 소유자 (IME 기본 focus 소유자)
 *
 * invisible BasicTextField(imeFocusRequester)가 **IME 기본 focus 소유자**다. `LaunchedEffect(Unit)`
 * first composition focus + `.onFocusChanged` → `imeHasFocus` state → [ImeFocusReclaimEffect] 의
 * 조건부 재획득(reclaim) path([shouldReclaimImeFocus])로, 편집형 양보(claim) 보유자가 없는 한
 * (`editableFocusClaims == 0`) transient focus 상실(Dialog dismiss 등) 후 focus 를 회복한다.
 * 편집형 claim 보유자(mm 필드 등)가 focus 를 쥔 동안은 재요청이 억제되어 그 필드가 focus 를
 * 유지하며, 조상 Box onPreviewKeyEvent 는 그 상태에서도 항상 focus 를 쥔 자손이 있어야
 * 발화하므로(focus-무관 도달) [handleEditorPreviewKey] 의 라우팅 전제는 그대로 유지된다.
 *
 * focus 는 위 결선으로 상시 유지되고, IME 세션(editor Spec §18.8)은 `imeSessionActive` state 가
 * `readOnly` 로 그 위에서 켜고 끈다(ADR-0105) — focus 획득과 세션 활성은 별개 축이다. 진입
 * 이중 결선(`LaunchedEffect(Unit)` 의 첫 focus 요청 + [ImeFocusReclaimEffect] 의 조건부 재획득)은
 * 세션 축과 무관하게 그대로이며, 둘 다 readOnly 여부와 무관하게 그 필드에 focus 를 준다. 그 위에
 * 세션 활성 전이 effect(`LaunchedEffect(imeSessionActive)`, editor Spec §18.3)가 세 번째 focus 요청
 * 결선으로 얹힌다 — 비활성→활성 전이 시점에만 요청하며(정의역 분리), 정상 활성 상태의 focus 보유는
 * 재획득 결선이 담보한다.
 * 프레임워크 의존 — foundation 1.7.3 `CoreTextField` 의 writeable `snapshotFlow`(K3),
 * `TextFieldKeyInput.process` 의 `editable` 게이트(K8), `KeyCommand.TAB` 의 `editsText`
 * 분기(K9), compose-ui 1.7.3 `FocusOwnerImpl` — BOM 상향 시 재실측 의무가 있다.
 *
 * # callback dispatch + Snackbar + formattingState
 *
 * - [ToolbarPanel] 의 텍스트 서식 4 callback
 *   (`onFormatToggled` / `onFontSizeChanged` / `onAlignmentChanged` / `onColorSelected`) 이
 *   [EditorViewModel.dispatch] 로 결선된다 — 서식 토글 · 글자 크기 · 글자 색은 바꾼 필드 하나만
 *   채운 `TextFormatPatch` 를 툴바 서식 단일 라우팅(`applyToolbarTextFormat`)에 넘기고 서식
 *   명령을 직접 만들지 않으며, 정렬은 `ApplyParagraphFormat` 을 직접 dispatch 한다 (페이지 설정
 *   callback 은 아래 헬퍼 중계 문단 참조).
 *   손글씨 / 도형 / 이미지 5 callback (`onPenConfigChanged` / `onShapeTypeChanged` /
 *   `onShapeStyleChanged` / `onImageStyleChanged` / `onImageInsertRequested`) 도 각각
 *   penConfig state 갱신 / ShapeViewModel state 갱신 (+ InputMode 전환) /
 *   선택-element·다음-그리기 분기 hub / 선택-element 라우팅 hub (SELECTED_ELEMENT 위임,
 *   NONE no-op drop) / SAF image picker 로 결선된다.
 * - [EditorViewModel.lastOutcome] StateFlow 구독 + [Scaffold] / [SnackbarHost] /
 *   [LaunchedEffect] 분기로 Failed outcome 만 Snackbar 표시한다 (Success / OverlayAdded /
 *   BackspaceNoOp / NoOp 은 silent).
 * - [Document] · [Cursor] · [Selection] · pendingFormat 변경 시 [deriveFormattingViewState] 가
 *   [FormattingViewState] 를 산출한다 — 선택이 있으면 선택 범위 서식 요약, 없으면 cursor 위치
 *   서식. EditorViewModel 에 별도 StateFlow 를 두지 않고 Composable 안에서 derive 한다.
 * - LayoutTab 의 PageSettings 변경은 [EditorViewModel] 의 페이지 설정 적용 헬퍼로 중계되어
 *   사이드바 하이라이트 페이지의 소유 PermanentPage 에 적용된다. 표시는
 *   [EditorViewModel.currentPageSettings] collect.
 *
 * @param editorViewModel 단일 [EditorViewModel].
 * @param editorDependencies Editor 공유 의존성.
 * @param focusEntry 편집 창 focus 진입 홀더 — IME 기본 focus 소유자의 요청자와 편집형 양보 카운터.
 *   호출자([EditorScreenHost])가 [rememberEditorFocusEntry] 로 만들어, 앱 바와 이 화면을 함께 감싸는
 *   바깥 Scaffold 의 진입 리다이렉트([editorFocusEntryRedirect])에도 같은 인스턴스를 넘긴다. 기본값
 *   없음 — 전달이 빠지면 진입 리다이렉트가 이 화면의 IME 통로 필드에 붙지 않은 요청자를 가리켜
 *   focus 체계가 예외를 던지므로, 누락을 컴파일 오류로 드러낸다.
 * @param initialInputMode 초기 입력 모드 (기본값: TextInput).
 * @param onCutAction 텍스트 context menu 잘라내기 항목 tap · Ctrl+X · `Key.Cut` 전용 키 시 host 로
 *   위임하는 콜백 — 클립보드 쓰기 + 선택 범위 삭제를 host(`LocalTextClipboardHost`)가 수행한다.
 * @param onCopyAction 텍스트 context menu 복사 항목 tap · Ctrl+C · `Key.Copy` 전용 키 시 host 로
 *   위임하는 콜백.
 * @param onPasteAction 텍스트 context menu 붙여넣기 항목 tap · Ctrl+V · `Key.Paste` 전용 키 시 host 로
 *   위임하는 콜백.
 * @param onDeleteAction 텍스트 context menu 삭제 항목 tap 시 host 로 위임하는 콜백 — 선택 범위
 *   삭제(`EditorCommand.DeleteSelection`)를 host 가 dispatch 한다.
 * @param canPasteFromHost 붙여넣기 가능한 텍스트 클립이 있는지 조회하는 host 술어(판정 산식의
 *   소유자는 [com.starpiece.docunote.presentation.compose.screens.editor.SystemTextClipboardHost.canPaste]) — 텍스트
 *   context menu 의 붙여넣기 항목 활성 여부(`isTextContextMenuActionEnabled`)로 그대로
 *   반영된다(내용 read 아님).
 * @param imeShrinkPx 호스트가 소프트 키보드 표출로 **추가로** 소비한 bottom px 를 되읽는 지연
 *   람다. [EditorCanvas] 로 그대로 통과해 초기 center(fit) 기준 높이 산출에 쓰인다 —
 *   본 Composable 은 값을 만들지 않고 중계만 한다. 기본값 `{ 0 }` 은 호출부가 IME 를 인셋에
 *   합류시키지 않는 경우(호스트 미결선·테스트)의 값이며, 그때 초기 center 기준 높이는 뷰포트 높이와 같다.
 * @param recentColors 앱 전역 최근 사용 색 목록 (RGB, 최신 우선) — [ToolbarPanel] 로 그대로
 *   중계돼 팔레트 팝업의 최근 행에 쓰인다. 기본값 없음 — 값의 소유자([RecentColorController])는
 *   호출자([EditorScreenHost])가 관찰하고, 이 Composable 은 값을 만들지 않는다.
 * @param onRecentColorUsed 최근 행 탭 또는 커스텀 색 편집 팝업 닫힘 시 기록할 RGB 콜백 —
 *   [ToolbarPanel] 로 그대로 중계된다. 기본값 없음 — 기록 실행은 호출자가 소유한다.
 * @param initialViewportAnchor [EditorCanvas] 로 그대로 중계되는 초기 배치 목표점(재열기 복원) —
 *   [EditorCanvas] 의 `restoreAnchor` 참조. 기본값 없음 — 값의 소유자(항목별 뷰포트 앵커 보유자)는
 *   호출자([EditorScreenHost])가 로드 경로에서 읽고, 이 Composable 은 값을 만들지 않는다.
 * @param onViewportAnchorCaptured [EditorCanvas] 로 그대로 중계되는 이탈 캡처 통지 콜백 —
 *   [EditorCanvas] 의 `onViewportAnchorCaptured` 참조. 기본값 없음 — 기록 실행은 호출자가 소유한다.
 * @param pageFlowAxis [EditorCanvas] 로 그대로 중계되는 유효 페이지 배열 축 — [EditorCanvas] 의
 *   `pageFlowAxis` 참조. 값은 호출자가 정하고 이 Composable 은 만들지 않는다. 기본값 없음 — 호스트가 진입 경로에서
 *   정한 유효 축을 빠뜨리면 컴파일이 잡는다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    editorViewModel: EditorViewModel,
    editorDependencies: EditorDependencies,
    focusEntry: EditorFocusEntry,
    initialInputMode: InputMode = InputMode.TextInput,
    onCutAction: () -> Unit,
    onCopyAction: () -> Unit,
    onPasteAction: () -> Unit,
    onDeleteAction: () -> Unit,
    canPasteFromHost: () -> Boolean,
    imeShrinkPx: () -> Int = { 0 },
    modifier: Modifier = Modifier,
    recentColors: List<Int>,
    onRecentColorUsed: (Int) -> Unit,
    initialViewportAnchor: ViewportAnchor?,
    onViewportAnchorCaptured: (ViewportAnchor?) -> Unit,
    pageFlowAxis: PageFlowAxis,
) {
    // 재구성 계측 — 이 본문이 실행될 때마다 구간 하나(프레임 측정 · 재구성 가드가 센다)
    trace(TraceSectionNames.COMPOSE_EDITOR_SCREEN) {}
    // InputMode State Hoisting (Single Source of Truth)
    var inputMode by rememberSaveable(stateSaver = InputModeSaver) {
        mutableStateOf(initialInputMode)
    }

    // ============================================================================
    // fingerAsPenEnabled state hoist
    //
    // EditorScreen 이 fingerAsPenEnabled state 의 SSoT 다. DrawTab Section 0 Switch toggle →
    //   onFingerAsPenEnabledChanged callback → 본 state 갱신 → ToolbarPanel + EditorCanvas +
    //   EditorInputLayer(stroke 경로) 로 cascading.
    // InputMode 와 fingerAsPenEnabled 는 분리된 별도 state 다. InputMode 의 의미
    //   (TextInput / ShapeDrawing) 는 InsertTab 등 타 영역에서 그대로 활용된다.
    //
    // ## rememberSaveable 회복
    // process death / configuration change 시 fingerAsPenEnabled 도 InputMode 와 동일하게
    // 회복된다. Boolean 은 rememberSaveable 의 default Saver 가 자동 처리 (Bundle/Parcelable 호환).
    //
    // ## 초기값 = false
    // 첫 실행 시 손가락은 cursor placement (EditorInputLayer(tap 경로)) 위임이 default 다.
    // Stylus 입력은 fingerAsPenEnabled 무관 항상 EditorInputLayer(stroke 경로) 처리.
    // 켜져 있어도 손가락의 짧은 tap · 정지 long-press · 텍스트 선택 핸들 · 선택된 element 조작은 손가락 조작으로
    //   돌아간다(EditorInputLayer 의 손가락 펜 판정 — FingerPenTouch).
    // ============================================================================
    var fingerAsPenEnabled by rememberSaveable { mutableStateOf(false) }

    // ============================================================================
    // penConfig state hoist.
    //
    // EditorScreen 이 [PenConfig] state 의 SSoT 다. DrawTab Section 1 ~ 4 의
    // PenType / 색상 / baseWidth toggle → onPenConfigChanged callback → 본 state 갱신
    // → ToolbarPanel (`currentPenConfig` 인자) + EditorCanvas (`penConfig` 인자)
    // → EditorInputLayer(stroke 경로) (`penConfig` 인자) cascading 한다.
    //
    // internal [PenConfigSaver] (6 필드 직접 listSaver — penType ordinal / color /
    // baseWidth / minWidth / maxWidth / eraserPressureEnabled) 로 직렬화하여 process death /
    // configuration change 시 회복한다.
    //
    // ## 초기값 = [PenConfig.default]
    // PEN / 검정 / 2.0pt baseWidth (PenType.PEN SSoT) — 사용자 친화 첫 진입.
    // ============================================================================
    var penConfig by rememberSaveable(stateSaver = PenConfigSaver) {
        mutableStateOf(PenConfig.default())
    }

    // ============================================================================
    // penToolMemory state hoist — penType 별 마지막 사용 색(PEN/PRESSURE_PEN/HIGHLIGHTER)
    // · 두께(4도구 — 지우개는 크기 값) 기억. [PenToolMemory.Saver] 로 직렬화하여 penConfig 와
    // 동일하게 process death / configuration change 시 회복한다. onPenConfigChanged 콜백에서
    // [resolvePenConfigChange] 를 통해 penConfig 와 함께 갱신된다.
    // ============================================================================
    var penToolMemory by rememberSaveable(stateSaver = PenToolMemory.Saver) {
        mutableStateOf(PenToolMemory.default())
    }

    // EditorViewModel StateFlow 구독
    val document by editorViewModel.document.collectAsState()

    // LAYOUT 탭 대상 페이지 설정 — 사이드바 하이라이트 페이지의 소유 PermanentPage
    //   (Ephemeral 이면 부모) 의 (ownerPageId, PageSettings) 원자 쌍. EditorViewModel.currentPageSettings 가 SSoT 다.
    //   seed 블록·표시·dispatch 결선이 모두 이 값을 원천으로 삼는다. 하이라이트는 아래 highlightedPageId
    //   (currentPageIndex 의 PageId 사상)가 ViewModel 에 통지한다 — owner 해상은 ViewModel 이 한다.
    val currentPageSettingsState by editorViewModel.currentPageSettings.collectAsState()

    // ============================================================================
    // selectedMarginPreset state hoist — 여백 프리셋 명시 상태(의도 채널).
    //
    // EditorScreen 이 이 state 의 SSoT 다. ToolbarPanel/LayoutTab 은 파라미터 중계만
    // 하고 상태를 복제하지 않는다. 갱신은 사용자의 여백 드롭다운 선택(LayoutTab 의
    // `onMarginPresetSelected` 파라미터)으로만 발생한다 — mm 직접 입력 commit / Undo /
    // 프리셋 값 적용 재구성으로는 갱신하지 않는다(sticky). 값 채널(LayoutTab 의
    // `currentPageSettings.margins`)이 CUSTOM 이 아닌 프리셋으로 되돌아가도 이 명시 상태는
    // 유지되며, LayoutTab 내부의 effective 산식이 CUSTOM 인 동안만 명시 상태가 파생 판정을
    // 이긴다.
    //
    // seed(최초 1회) 는 [editorViewModel] 이 생성자 시점부터 실 document 를 보유하므로
    // (EditorScreenHost → EditorDependencies → EditorViewModel 초기화 인자 결선)
    // [currentPageSettingsState] 의 Eagerly 초기값이 첫 컴포지션에 이미 하이라이트 초기값(문서 첫
    // 페이지)의 소유 PermanentPage 의 실 설정이다. rememberSaveable + 명시 Saver([MarginPresetSaver]) 로
    // process death / configuration change 시에도 복원된다.
    // ============================================================================
    var selectedMarginPreset by rememberSaveable(stateSaver = MarginPresetSaver) {
        mutableStateOf<MarginPreset?>(
            detectMarginPreset(currentPageSettingsState.pageSettings.margins)
        )
    }

    // 직전 owner 보유 상태도 rememberSaveable — 복원 직후 첫 컴포지션이 owner
    //   변화로 오판정해 복원된 CUSTOM 명시 의도를 파생값으로 덮는 것을 막는다 (ADR-0034).
    var lastMarginSeedOwnerPageId by rememberSaveable(stateSaver = PageIdSaver) {
        mutableStateOf(currentPageSettingsState.ownerPageId)
    }

    // 컴포지션 동결 — 위임 프로퍼티(currentPageSettingsState)를 effect 코루틴 안에서 읽으면
    //   실행 시점의 최신 세대가 반환돼 키(ownerPageId)와 읽는 값(margins)의 세대가 갈린다.
    //   래퍼 전체를 지역 val 로 동결해 키와 값이 같은 CurrentPageSettings 인스턴스에서 나오게
    //   한다 (displayedPageSettings 동결과 동일 기법).
    val currentPage = currentPageSettingsState

    // 재-seed 발화 — owner PageId 전환 시에만(ADR-0034). 키는 ownerPageId 단독:
    //   같은 페이지 안 settings 값 변화로는 effect 가 재시작되지 않는다 (219 재발 방지 1차 방어;
    //   2차 방어는 shouldReseedMarginPreset 이 margins 를 입력으로 받지 않는 것 자체다).
    LaunchedEffect(currentPage.ownerPageId) {
        if (shouldReseedMarginPreset(lastMarginSeedOwnerPageId, currentPage.ownerPageId)) {
            // 동결 래퍼 1회 읽기 — ownerPageId 와 margins 가 같은 CurrentPageSettings 세대다.
            selectedMarginPreset = detectMarginPreset(currentPage.pageSettings.margins)
        }
        if (currentPage.ownerPageId != null) {
            lastMarginSeedOwnerPageId = currentPage.ownerPageId
        }
    }

    val cursor by editorViewModel.cursor.collectAsState()
    val lastOutcome by editorViewModel.lastOutcome.collectAsState()

    // Undo/Redo 되돌림 지점 노출 단발 요청 — [EditorViewModel] 소유 `StateFlow`(출처가
    //   [pageJumpRequest]와 다르다, EditorCanvas KDoc 의 revealRequest 절 참조). EditorCanvas
    //   가 소비 후 onRevealHandled 로 null 하향을 위임한다(같은 소비·clear 프로토콜).
    val revealRequest by editorViewModel.revealRequest.collectAsState()

    // 페이지 명령 뒤 화면 유지 단발 요청 — [EditorViewModel] 소유 `StateFlow`([revealRequest] 와 같은
    //   소비 · clear 프로토콜). EditorCanvas 가 그 프레임의 커서 추종을 건너뛰고 앵커를 화면 중앙에
    //   둔 뒤 onViewportHoldHandled 로 null 하향을 위임한다.
    val viewportHoldRequest by editorViewModel.viewportHoldRequest.collectAsState()

    // 텍스트 selection + context menu 신호 collect — [cursor] 와 동형(화면이 EditorCanvas 로
    //   하향해 fragment 기하 질의의 입력 식별자로만 쓴다). 메뉴 신호는
    //   [EditorViewModel.textContextMenu] 가 dispatch 결과의 selection·outcome 에서 파생한다.
    val selection by editorViewModel.selection.collectAsState()
    val textContextMenuRequest by editorViewModel.textContextMenu.request.collectAsState()

    // ============================================================================
    // 페이지 관리 — INSERT 탭 삭제 버튼 enabled + 삭제 대상. EditorViewModel 이 SSoT — 본 화면은
    //   버튼 tap 시점에 deletePageTarget 을 스냅숏하고 표시 여부 분기만 수행한다 (Document 구조
    //   직접 접근 0).
    // ============================================================================
    val canDeleteCurrentPage by editorViewModel.canDeleteCurrentPage.collectAsState()

    // 페이지 삭제 확인 대화상자의 대상 (조건부 확인 — 참고: editor Spec §8.7.7) — "페이지 삭제"
    //   버튼 tap 시점의 EditorViewModel.deletePageTarget 스냅숏이다. 파괴될 콘텐츠가 있으면 이 값이
    //   세팅돼 DeletePageConfirmDialog 가 그 번호로 표시되고, 확인은 같은 스냅숏의 pageId 를
    //   지운다 — 대화상자가 지목하는 페이지와 지워지는 페이지가 갈리지 않는다. 빈 페이지면
    //   대화상자를 거치지 않고 곧바로 지운다. null = 대화상자 없음.
    var pendingDeleteTarget by remember { mutableStateOf<DeletePageTarget?>(null) }

    // ============================================================================
    // 사이드바 ↔ 뷰포트 양방향 채널 — 요청 State 하향 + handled/currentPage 콜백 상향.
    //   transform 소유는 EditorCanvas 가 계속 보유 (renderer Spec §12.1 계약 유지) — 여기 두 state
    //   는 "요청됨" / "현재 보이는 페이지" 만 들고, transform 자체를 계산·저장하지 않는다.
    //
    //   pageJumpRequest: 사이드바 탭 또는 키보드 페이지 네비게이션이 설정한 단발 요청. null = 요청
    //     없음. EditorCanvas 가 소비 후 onPageJumpHandled 로 null clear 를 위임한다.
    //   currentPageId: EditorCanvas 내부 단일 지점(뷰포트 중앙점 포함 페이지 — 주축 판정)에서 파생돼
    //     onCurrentPageChanged 로 상향 통지되는 값 — currentPage 의 SSoT 는 이 state 하나다.
    // ============================================================================
    var pageJumpRequest by remember { mutableStateOf<PageId?>(null) }
    var currentPageId by remember { mutableStateOf<PageId?>(null) }

    // 문서 전환 시 채널 리셋 (방어) — 이전 문서의 요청/현재페이지가 새 문서로 새어들지 않는다.
    LaunchedEffect(document.id) {
        pageJumpRequest = null
        currentPageId = null
    }

    // 1-based 평탄 인덱스 ↔ PageId 사상 — 코드베이스 유일 위치(프로덕션 호출자 1곳). EphemeralPage
    //   포함 평탄 인덱스는 문서 성장으로 재배열될 수 있으나, 채널 어휘 자체는 PageId 로 고정돼
    //   있어 이 사상은 패널 표시(1-based 번호)를 위한 최종 변환 지점일 뿐이다.
    //
    //   판정·보유 갱신은 CurrentPageIndexMapping.kt 로 추출돼 있다(renderer Spec §16.5):
    //   - currentPageId 미상향(최초 진입) → 1 (정당 초기값)
    //   - 문서에서 발견 → 평탄 인덱스 + 1
    //   - 미발견(정당 소실 — 삭제·병합) → 직전 유효 인덱스 유지(1..페이지 수 clamp, 보유 값이 없는
    //     최초·문서 전환 직후에는 1). 이 보유 값은 "표시 캐시" 일 뿐이다 — currentPage 의 채널 권위는
    //     여전히 위 currentPageId state 선언의 주석대로 그 state 하나이며, 다음 상향 통지가 자연 정정한다.
    //
    //   캐시 인스턴스는 remember(document.id) 로 컴포지션과 동기 리셋된다 — 문서 전환 첫 컴포지션에서
    //   구 currentPageId 가 새 문서에 미발견이어도 lastValidIndex 가 아직 0(미보유)이라 "미상향 → 1"
    //   정당 초기값으로 떨어진다. 위 LaunchedEffect(document.id) 의 currentPageId = null
    //   리셋은 채널 위생으로 별도 유지한다.
    //
    //   navigatePage 의 기준점 폴백(아래)도 이 값을 그대로 쓰므로, 소실 직후 키보드 페이지
    //   네비게이션은 1페이지가 아니라 직전 위치 근방에서 전진·후진을 재개한다 — 결함이 아니라
    //   currentPageId 소실 시 직전 유효 인덱스를 유지하는 정책이 이 사상을 거쳐 그대로 전파된 귀결이다.
    val currentPageIndexCache = remember(document.id) { CurrentPageIndexCache() }
    val currentPageIndex = remember(document, currentPageId) {
        currentPageIndexCache.resolve(document.pages, currentPageId)
    }

    // 사이드바가 하이라이트하는 페이지 — 페이지 단위 명령(삭제 · LAYOUT · 새 페이지 삽입)의 대상
    //   권위(ADR-0233). 채널 원값 currentPageId 가 아니라 사이드바가 실제로 그리는 인덱스
    //   (currentPageIndex — 표시 캐시 포함)의 PageId 를 통지한다 — 소실 · 최초 진입 창에도 대상이
    //   하이라이트와 같다(renderer Spec §16.5). 통지는 값이 바뀔 때만이다.
    val highlightedPageId: PageId? = document.pages.getOrNull(currentPageIndex - 1)?.id
    LaunchedEffect(highlightedPageId) {
        highlightedPageId?.let(editorViewModel::onHighlightedPageChanged)
    }

    // 키보드 페이지 네비게이션 — [PageNavRequest] → pageJumpRequest 하향. 사이드바와 같은
    //   채널(위 사이드바 ↔ 뷰포트 채널)을 재사용하므로 배치 정책·clamp 는 완전 공용이다.
    //
    //   pending-aware 기준 인덱스 — in-flight [pageJumpRequest] 가 있으면 그 대상에서 다음을
    //   산출한다. currentPageIndex 는 [EditorCanvas 파생 → 상향 통지 → 이 state 재구성] 왕복 후에야
    //   갱신되므로, 왕복 전 도착한 두 번째 키 이벤트가 같은 대상을 재계산해 페이지 전진이 조용히
    //   정지하는 경로(같은 값을 다시 설정하면 아무 일도 일어나지 않는다)가 열린다(bare PageUp/PageDown 은 연속 전진이
    //   의도라 isRepeat 게이트를 두지 않는다). in-flight PageId 를 기준 삼으면 왕복 지연과
    //   무관하게 대상이 순차 전진한다.
    //
    //   소실 방어: in-flight PageId 가 문서에서 사라졌으면(indexOfFirst = −1) currentPageIndex
    //   기준으로 자연 폴백한다.
    fun navigatePage(request: PageNavRequest) {
        val pages = document.pages
        if (pages.isEmpty()) return
        val baseIdx = pageJumpRequest
            ?.let { req -> pages.indexOfFirst { it.id == req } }
            ?.takeIf { it >= 0 }
            ?: (currentPageIndex - 1).coerceIn(0, pages.lastIndex)
        val targetIdx = when (request) {
            PageNavRequest.PREVIOUS_PAGE -> (baseIdx - 1).coerceAtLeast(0)
            PageNavRequest.NEXT_PAGE -> (baseIdx + 1).coerceAtMost(pages.lastIndex)
            PageNavRequest.FIRST_PAGE -> 0
            PageNavRequest.LAST_PAGE -> pages.lastIndex
        }
        pageJumpRequest = pages[targetIdx].id
    }

    // HandwritingViewModel 주입.
    //   ViewModelModule 에 등록된 viewModel { (editorViewModel) -> HandwritingViewModel(...) }
    //   factory 를 koinViewModel + parametersOf(editorViewModel) 로 호출. EditorViewModel
    //   인스턴스가 동일 NavBackStackEntry ViewModelStore 에서 cascading 되므로 dispatch 결선
    //   정합 보장 (HandwritingViewModel.endLiveStroke → EditorViewModel.dispatch(AddOverlay)).
    val handwritingViewModel: HandwritingViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel) }
    )

    // ============================================================================
    // Shape + Image ViewModel hoist.
    //
    // [ShapeViewModel] 을 별도 ViewModel 로 EditorScreen 안에서 직접 hoist 한다.
    //   [HandwritingViewModel] sibling 패턴 — `koinViewModel + parametersOf(editorViewModel)`.
    //   ViewModelModule 의 ShapeViewModel factory(`viewModel { (editorViewModel) ->
    //   ShapeViewModel(...) }`)가 단일 진입점이다.
    //
    // [ImageViewModel] 도
    //   동일 패턴 — `koinViewModel + parametersOf(editorViewModel, dpi)`. dpi 산출은
    //   EditorCanvas (DpiConstants.densityToDpi(LocalDensity.current.density)) 와 동일 SSoT
    //   정합 (DPI SSoT 정본 = DpiConstants). ViewModelModule 의 ImageViewModel factory
    //   (`viewModel { (editorViewModel, dpi) -> ImageViewModel(...) }`)의 dpi 인자.
    //
    // ## DI scope 정합
    // [EditorViewModel] 은 NavBackStackEntry 의 ViewModelStore 로 산출된 동일 인스턴스가
    // cascading 된다 — 편집 스코프는 편집 콘텐츠 composition 수명이다(foundation Spec §3
    // FND-INV3). 그래서 Shape: `editorViewModel.dispatch(EditorCommand.AddOverlay)` / Image:
    // 동일 path 로 dispatch 결선이 정합한다. configuration change(Activity 재생성)에는
    // NavBackStackEntry 의 ViewModelStore 가 유지돼 같은 인스턴스를 다시 받고, process death
    // 뒤에는 새로 만든다(HandwritingViewModel 과 같다).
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
    // ShapeViewModel state collectAsState
    //   ([ShapeViewModel.selectedShapeType] + [ShapeViewModel.currentStyle] +
    //   [ShapeViewModel.selectedShapeElement] 결선).
    //
    // EditorScreen 안에서 직접 collectAsState 한다.
    //   [PenConfig] hoist sibling pattern (currentPenConfig hoist + onPenConfigChanged
    //   결선) — ShapeType / ShapeStyle / 선택 ShapeElement 도 동일 pattern 을 적용한다.
    //   [ShapeViewModel] 이 state owner / EditorScreen 이 collect site (UDF) /
    //   [ToolbarPanel] 이 stateless presenter / `InsertTab` 이 selected 비교 site 다.
    //   ToolbarPanel 시그니처의 default 값 (`= ShapeType.RECTANGLE`
    //   / `= ShapeStyle.DEFAULT`) 은 명시 인자 없는 호출처(Preview · 테스트)용이다 (KISS).
    //   본 EditorScreen 호출 site 는 항상 명시 인자를 cascading 하므로 default fallback 을
    //   사용하지 않는다.
    //
    // ## 인자 명시 결선 (effective 값 cascading)
    // ToolbarPanel 호출 site 가 selectedShapeType / currentShapeStyle 인자를 effective 값
    // ([panelShapeType] / [panelShapeStyle]) 으로 명시 cascading 한다 — 도형 선택 중이면
    // 선택 element 의 값, 비선택이면 다음-그리기 값이 패널에 표시/편집된다.
    //
    // ## ShapeViewModel state flow 명명
    // ShapeViewModel.kt 의 실제 StateFlow 명은 `selectedShapeType` (ShapeType) +
    // `currentStyle` (ShapeStyle). ToolbarPanel parameter 명은 `selectedShapeType` +
    // `currentShapeStyle` — `currentStyle` ≠ `currentShapeStyle` 명명 차이가 존재하나
    // ToolbarPanel parameter 가 SSoT (presenter 시그니처 보존) — EditorScreen 안에서
    // 변수 명을 `currentShapeStyle` 로 alias 하여 ToolbarPanel 인자 cascading 정합.
    //
    // ## effective 계산 — 동일-source 불변
    // [panelShapeStyle] / [panelShapeType] 은 [resolvePanelShapeStyle] /
    // [resolvePanelShapeType] 순수 helper 로 derive 한다. 라우팅 판정
    // ([resolveShapeStyleTarget] — onShapeStyleChanged hub) 과 표시값과 with* builder base
    // 가 전부 [selectedShapeElementState] 단일 collect State 에서 파생되므로 (동일-source 불변),
    // "표시는 element 값인데 emit base 는 다음-그리기 값" 인 base 부정합이 구조적으로
    // 차단된다. [selectedShapeId] collect (선택 전이 소거 트리거) 는 별개 관심사라 따로
    // 둔다.
    //
    // ## 루트 본문은 선택 element 값을 읽지 않는다
    // 선택 element 는 이동 · 크기 · 회전 · crop 드래그 프레임마다 새 값이 된다. 루트 본문이 그 값을 읽으면
    // 프레임마다 이 함수 전체가 다시 구성된다. 그래서 수집은 State 로만 받고, 패널 값은 파생 상태로 좁힌다 —
    // 파생 값(스타일 · 종류)은 구조 동등으로 비교돼, 드래그 중 바뀌지 않는 스타일 · 종류는 무효화를 일으키지 않는다.
    // 라우팅 판정은 클릭 콜백 안에서 State 를 그 순간 읽는다(composition 구독이 아니다).
    //
    // ## 도형 타입 grid 강조 안전성 (InputMode 불변 의존)
    // panelShapeType cascading 이 InsertTab 도형 타입 grid 의 selected 강조
    // (`currentInputMode == ShapeDrawing && selectedShapeType == type`) 에 미치는 부수
    // 효과는 없다 — element 선택은 TextInput 모드에서만 성립하고 (ShapeDrawing 진입 시
    // ModeSelectionGuard 가 deselect), grid 강조는 ShapeDrawing 모드가 1차 게이트이므로
    // 두 상태의 교집합은 steady-state 기준 공집합이다. 이 안전성은 "element 선택은
    // TextInput 모드 한정" 불변에 의존한다 (ModeSelectionGuard deselect 가 effect 기반이라
    // 최대 1 composition pass 의 일시 강조 transient 는 자가 해소되는 양성 거동).
    // ============================================================================
    val selectedShapeType by shapeViewModel.selectedShapeType.collectAsState()
    val currentShapeStyle by shapeViewModel.currentStyle.collectAsState()
    val selectedShapeElementState: State<ShapeElement?> = shapeViewModel.selectedShapeElement.collectAsState()

    val panelShapeStyle by remember(selectedShapeElementState) {
        derivedStateOf { resolvePanelShapeStyle(selectedShapeElementState.value, currentShapeStyle) }
    }
    val panelShapeType by remember(selectedShapeElementState) {
        derivedStateOf { resolvePanelShapeType(selectedShapeElementState.value, selectedShapeType) }
    }

    // ============================================================================
    // 도형 그리기 1회 완결 시 자동 모드 해제.
    //
    // 도형 도구는 도형 하나를 그리면 풀려 텍스트 입력으로 돌아간다 — 사용자가 도형 하나를 그린 뒤 곧바로
    // 텍스트 편집/도형 선택으로 복귀할 수 있게 한다. 풀리는 계기는 그리기 완결(유효 도형 확정 · 너무 작음 폐기 ·
    // 확정 실패 복귀)뿐이고, 취소(두 번째 손가락으로 viewport 조작에 양보 · 시스템 터치 취소 · 입력 코루틴 취소)는
    // 무장을 소비하지 않는다. [ShapeViewModel.completedDrawings] 가 완결에서만 늘므로 그 증가를 관찰한다 — 판정은
    // [ShapeToolRelease.shouldRelease] (직전 관찰값 대비 증가 ∧ 도형 도구 무장 중).
    //
    // ## 모드 가드 (inputMode is ShapeDrawing)
    // 완결 시점에 사용자가 이미 다른 모드로 빠져나갔다면(경쟁) InputMode 를 덮어쓰지 않는다.
    //
    // ## ModeSelectionGuard 와의 책임 분리
    // 해제 후 inputMode = TextInput 이 되면 위쪽 LaunchedEffect(inputMode) 의
    // ModeSelectionGuard.shouldDeselectOnEnter(TextInput) 는 false → 방금 그린 도형 선택이 보존된다.
    // 본 effect 는 종료 트리거, 가드는 진입 모드 판정으로 책임이 분리되어 충돌하지 않는다.
    // ============================================================================
    val completedDrawings by shapeViewModel.completedDrawings.collectAsState()
    val prevCompletedDrawings = remember { mutableStateOf(completedDrawings) }
    LaunchedEffect(completedDrawings) {
        if (ShapeToolRelease.shouldRelease(prevCompletedDrawings.value, completedDrawings, inputMode)) {
            inputMode = InputMode.TextInput
        }
        prevCompletedDrawings.value = completedDrawings
    }

    val imageViewModel: ImageViewModel = koinViewModel(
        parameters = { parametersOf(editorViewModel, dpi) }
    )

    // ============================================================================
    // Image 스타일 패널 표시값 derive (동일-source 불변) — Shape effective derive 블록 대칭.
    //
    // 판정([resolveImageStyleTarget] — onImageStyleChanged hub)과 표시값·with* builder base
    // ([panelImageStyle]) 가 전부 [selectedImageElementState] 단일 collect State 에서 파생된다 —
    // "표시는 element 값인데 emit base 는 다른 값" 인 base 부정합을 구조적으로 차단한다.
    // panelImageStyle 의 non-null 자체가 InsertTab 의 Image 스타일 섹션 전환 게이트다
    // (전환형 패널 — Image 선택 중 Shape 스타일 그룹 ↔ Image 테두리 섹션 전환).
    // EditorCanvas 의 기존 selectedImageElement collect (핸들/ephemeral 용) 와는 같은
    // StateFlow 의 병행 구독으로 SSoT 는 controller 단일이다. selectedImageId collect
    // (선택 전이 소거 트리거) 는 별개 관심사라 따로 둔다.
    //
    // 루트 본문은 선택 이미지 값을 읽지 않고 패널 값만 파생 상태로 좁힌다(도형 블록과 같은 이유). 패널 값은 스타일
    // 전체다 — 표시값이 테두리 편집의 builder base 이기도 해서(InsertTab 의 `selectedImageStyle.withBorder…`) crop 을
    // 빼면 crop 편집 중의 테두리 변경이 낡은 crop 으로 스타일을 덮어쓴다. 그래서 crop 드래그 프레임(스타일의 crop 이
    // 바뀐다)에는 패널 값이 바뀌어 그 프레임마다 패널을 읽는 스코프가 다시 구성된다. 이동 · 크기 · 회전은 스타일을
    // 바꾸지 않는다.
    // ============================================================================
    val selectedImageElementState: State<ImageElement?> = imageViewModel.selectedImageElement.collectAsState()
    val panelImageStyle by remember(selectedImageElementState) {
        derivedStateOf { resolvePanelImageStyle(selectedImageElementState.value) }
    }

    // 이미지 배치 모드 — 권위는 [ImageViewModel.pendingPlacement](non-null = 배치 모드). 진입 정리
    //   effect · 배치 BackHandler · Esc · 도구 전환 취소가 이 값을 읽는다.
    val pendingPlacement by imageViewModel.pendingPlacement.collectAsState()
    val placementActive = pendingPlacement != null

    // element transform 활성 판정 — Ctrl+Z/Y 차단 게이트.
    // Shape / Image 의 공통 조작 상태(ElementTransformMode)를 OR 합성한다. drag(MOVING/RESIZING/
    // ROTATING) 진행 중에는 미커밋 ephemeral 상태라, 이때 키보드 단축키가 document 를 교체하면
    // release 시 stale ephemeral 이 잘못 커밋될 수 있어 단축키를 소비만 하고 dispatch 하지 않는다.
    val shapeTransformMode by shapeViewModel.shapeMode.collectAsState()
    val imageTransformMode by imageViewModel.imageMode.collectAsState()
    val anyElementTransformActive =
        shapeTransformMode.isTransforming || imageTransformMode.isTransforming

    // ============================================================================
    // ElementControllerSet 조립 (합성 site) — element 조작 입력 단일 진입점.
    //
    // 두 ViewModel 의 [com.starpiece.docunote.application.viewmodel.element.ElementTransformController]
    // (조작 라이프사이클) + 도메인 `hitTestOverlay` 콜백 + VM 고유 select/deselect hook 을 묶어
    // [EditorCanvas] → `EditorInputLayer` 의 hit-first element 조작 path 에 cascading 한다.
    //
    // ## hit 콜백 wiring (Koin 정의 비관여)
    // [com.starpiece.docunote.di.EditorDependencies.layoutEngine] 의 `hitTestOverlay` 를 현재
    // document(`editorViewModel.document.value` — 콜백 내부 fresh read)와 결합하여 주입한다.
    // EditorViewModel · Koin factory 를 거치지 않는다 — layoutEngine 접근을 합성 site 의 콜백
    // 1개로 좁힌다.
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
            hitTestOverlay = { pageId, point, isCandidate ->
                editorDependencies.layoutEngine.hitTestOverlay(
                    editorViewModel.document.value,
                    pageId,
                    point,
                    isCandidate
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
    // [activeContextMenuRequest] 는 대상 element id 만 싣는다 — 삭제 hub callback 과 함께
    // [EditorCanvas] 로 하향 전달되며 (state down / event up), EditorCanvas 는 신호를 재-collect
    // 하지 않고 선택 element SSoT 와의 기하 대조 + anchor 산출 + Popup 표시를 담당한다 (신호 SSoT 는
    // controller, UI 중복 보관 금지).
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
    // context menu 액션 목록 + 자르기 진입 hub (이미지 전용 보조 진입 경로) + 순서 조정 활성 집합.
    //
    // 항목 목록의 노출 판정은 활성 신호([activeContextMenuRequest]) · 삭제 라우팅
    // ([onSelectedElementDelete])과 **동일한** 활성 element type SSoT
    // ([resolveSelectedElementDeleteTarget], shape-first tie-break)에서 파생한다 — 활성 type 지식이
    // 한 곳에만 존재해, tie-break 변경 시 제공 액션이 활성 신호 / 삭제 라우팅과 desync 되지 않는다.
    // [selectedElementMenuActionsFor] 가 목록을 산출한다 (이미지 = 자르기 + 순서 4항목 + 삭제,
    // 도형 = 순서 4항목 + 삭제). 자르기 tap 은 [ImageViewModel.beginImageCrop] (CROPPING 진입) +
    // 양 VM dismiss 로 합류한다. 진입 대상 이미지는 long-press 가 이미 선택했으므로
    // (executeElementContextMenu 의 first-select) enterCropMode 의 선택-필요 계약을 충족한다.
    //
    // 순서 조정 활성 집합([selectedEnabledReorders])은 도형 / 이미지 두 VM 의 `*EnabledReorders`
    // StateFlow 를 병합한 값이다 (cross-type 단일 선택 — 최대 1개 non-null). context menu 활성
    // 술어([selectedElementMenuActionIsEnabled])와 INSERT 탭 전달값이 이 병합값을 공유해, 두
    // 진입점(INSERT 탭이 주 진입점, 컨텍스트 메뉴가 보조 진입점)이 같은 활성 판정을 본다.
    // ============================================================================
    val shapeEnabledReorders by shapeViewModel.shapeEnabledReorders.collectAsState()
    val imageEnabledReorders by imageViewModel.imageEnabledReorders.collectAsState()
    val selectedEnabledReorders = shapeEnabledReorders ?: imageEnabledReorders

    val selectedElementMenuActions = selectedElementMenuActionsFor(
        resolveSelectedElementDeleteTarget(shapeContextMenuRequest, imageContextMenuRequest)
    )
    val selectedElementMenuActionIsEnabled: (SelectedElementMenuAction) -> Boolean = {
        it.isEnabledFor(selectedEnabledReorders)
    }
    val onSelectedElementCrop: () -> Unit = {
        imageViewModel.beginImageCrop()
        // 진입 후 메뉴 닫기 — 양 VM dismiss (cross-type 단일 선택 불변, 소거는 멱등).
        shapeViewModel.dismissContextMenu()
        imageViewModel.dismissContextMenu()
    }

    // ============================================================================
    // 겹침 층 순서 조정 dispatch hub.
    //
    // 선택 없는 쪽 VM 의 `reorderSelectedShape` / `reorderSelectedImage` 는 controller 가 no-op 로
    // 흡수한다 (cross-type 단일 선택 불변, [ElementTransformController.reorder] 무선택 가드).
    // INSERT 탭 경로는 이 hub 만 결선하고 (닫을 대상 메뉴가 없다), context menu 경로는 이 hub
    // 실행 후 양 VM dismiss 를 더한다 (항목 실행 후 메뉴 닫기, [onSelectedElementCrop] 선례).
    // ============================================================================
    val onSelectedElementReorder: (OverlayReorder) -> Unit = { reorder ->
        shapeViewModel.reorderSelectedShape(reorder)
        imageViewModel.reorderSelectedImage(reorder)
    }
    val onSelectedElementMenuReorder: (OverlayReorder) -> Unit = { reorder ->
        onSelectedElementReorder(reorder)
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
    // 텍스트 context menu 항목 hub + 액션 hub + dismiss hub.
    //
    // 텍스트 메뉴 신호는 selection 파생([TextContextMenuRequest.Selection] — 선택 수명과 결속) /
    //   1회성([TextContextMenuRequest.Caret])이며, 두 신호를 닫는 경로는 전부
    //   [EditorViewModel.collapseSelectionIfActive] 한 곳이다 — Caret 은 그 자리에서 직접
    //   소거되고, Selection 은 selection 자체를 collapse 해 다음 결과 처리에서 재파생 소거된다.
    //
    // 항목 hub — [resolveTextContextMenuActions] 는 [textContextMenuRequest] 종류(Selection /
    //   Caret)에 대응하는 고정 항목 목록을 산출한다(클립보드 상태와 무관 — editor Spec §24.4
    //   항목 활성 규칙: 항목을 제거하지 않는다). 신호가 null 이면 빈 목록. Selection 5항목
    //   (잘라내기·복사·붙여넣기·전체 선택·삭제) / Caret 2항목(붙여넣기·전체 선택,
    //   editor Spec §24.4 항목 표).
    // 활성 술어 — [isTextContextMenuActionEnabled] 가 [canPasteFromHost] 값으로 붙여넣기,
    //   [EditorViewModel.canSelectPageText] 값(아래 [canSelectAll])으로 전체 선택 항목의 실행
    //   가능 여부를 산출한다(잘라내기·복사·삭제는 항상 활성). [EditorCanvas] 를 거쳐
    //   [TextContextMenu] `isActionEnabled` 로 그대로 전달된다.
    // 액션 hub — 활성 항목 tap 만 여기 도달한다(비활성은 [TextContextMenu] 내부에서 이미
    //   무시된다). Cut/Copy/Paste/Delete 를 host 결선 콜백([onCutAction]/[onCopyAction]/
    //   [onPasteAction]/[onDeleteAction])으로 위임 후 [EditorViewModel.collapseSelectionIfActive]
    //   를 호출한다 — 복사는 선택·메뉴 동시 소멸이 관례와 같고, 캐럿은 다른 소거 트리거와
    //   같은 규칙으로 선택 시작점에 놓인다(editor Spec §24.5 — Compose 텍스트 필드의 끝
    //   착지와는 다르다). 잘라내기·붙여넣기·삭제는 각자의 명령(`DeleteSelection`/`InsertText`)
    //   이 이미 collapse 하므로 멱등 호출이다. SelectAll 은 `EditorCommand.SelectPageText` 를
    //   직접 dispatch 하고(host 무관, editor Spec §24.8) 소거 호출을 건너뛴다(editor Spec §24.4,
    //   editor Spec §24.5 의 유일한 예외) — 방금 세운 선택을 즉시 접지 않기 위함이다.
    // dismiss hub — Popup 밖 tap 등 닫기 전용 경로. 텍스트 메뉴 호출부는 골격이
    //   `dismissOnClickOutside = false` 라 실질 도달 경로가 아니나, 다른 소거 경로와 동일하게
    //   [EditorViewModel.collapseSelectionIfActive] 로 결선해 규칙을 지킨다.
    // 렌더 게이트 — 위 네 hub 중 신호를 읽는 두 곳(항목 hub·활성 술어)은 원 신호(raw,
    //   [textContextMenuRequest])를 보고, 액션·dismiss hub 는 신호에 의존하지 않는다. 선택
    //   element context menu 와의 표출 상호배제는 별도 파생값([renderedTextContextMenuRequest],
    //   gated — [resolveRenderedTextContextMenuRequest])에 놓이며, 그 값은 [EditorCanvas] 인자
    //   1곳에만 전달된다.
    // ============================================================================
    val renderedTextContextMenuRequest =
        resolveRenderedTextContextMenuRequest(textContextMenuRequest, activeContextMenuRequest)
    val textContextMenuActions = textContextMenuRequest?.let { resolveTextContextMenuActions(it) }
        ?: emptyList()
    // canPaste 는 메뉴 신호([textContextMenuRequest]) 당 1회만 평가한다 — 술어 람다 안에서 매
    // 호출마다 재평가하면(Copy 항목 평가 시에도 eager) recomposition 마다 ClipboardManager Binder
    // 조회가 중복 발생한다.
    val canPaste = remember(textContextMenuRequest) { canPasteFromHost() }
    // canSelectAll 도 같은 관례(메뉴 신호당 1회 평가)를 따르되, 페이지 구조를 바꾸지 않는 dispatch
    // (ApplyTextFormat 등)는 신호 값을 바꾸지 않으므로 document/cursor/selection 도 key 에 넣는다 —
    // 신호만 key 로 잡으면 페이지 구조 변경 뒤 stale 활성이 남는다. 신호가 null 이면 엔진을 부르지
    // 않는다(메뉴 없는 프레임의 호출 0, editor Spec §24.4·§24.8).
    val canSelectAll = remember(textContextMenuRequest, document, cursor, selection) {
        if (textContextMenuRequest == null) false else editorViewModel.canSelectPageText()
    }
    val textContextMenuActionEnabled: (TextContextMenuAction) -> Boolean = { action ->
        isTextContextMenuActionEnabled(action, canPaste, canSelectAll)
    }
    val onTextContextMenuAction: (TextContextMenuAction) -> Unit = { action ->
        when (action) {
            TextContextMenuAction.Cut -> onCutAction()
            TextContextMenuAction.Copy -> onCopyAction()
            TextContextMenuAction.Paste -> onPasteAction()
            TextContextMenuAction.SelectAll -> editorViewModel.dispatch(EditorCommand.SelectPageText)
            TextContextMenuAction.Delete -> onDeleteAction()
        }
        if (BuildConfig.DEBUG) {
            val trigger = action.name.lowercase()
            Log.d(
                "EditorScreen",
                "selLifecycle trigger=$trigger inputMode=${inputMode.displayName()} " +
                    "collapsedBefore=${selection.isCollapsed}"
            )
        }
        // 전체 선택은 방금 세운 선택을 소거하지 않는다(editor Spec §24.4, editor Spec §24.5 의 유일한 예외) — dispatch 가
        // 동기 완주하므로 이 시점에는 이미 비-collapsed selection 이 서 있고, 조건 없이 collapse 를
        // 부르면 그 선택이 즉시 접힌다.
        if (action != TextContextMenuAction.SelectAll) editorViewModel.collapseSelectionIfActive()
    }
    val onTextContextMenuDismiss: () -> Unit = {
        if (BuildConfig.DEBUG) {
            Log.d(
                "EditorScreen",
                "selLifecycle trigger=dismiss inputMode=${inputMode.displayName()} " +
                    "collapsedBefore=${selection.isCollapsed}"
            )
        }
        editorViewModel.collapseSelectionIfActive()
    }

    // ============================================================================
    // 닫기 트리거 — back press.
    //
    // 선택 element context menu([activeContextMenuRequest]) 또는 텍스트 메뉴 신호(raw,
    // [textContextMenuRequest])가 남아 있을 때 back 입력을 가로채 각각을 닫는다. [BackHandler]
    // 는 enabled 가 false 면 back 을 소비하지 않으므로, 둘 다 없을 때의 기존 back 동작 (Editor
    // 이탈 등) 은 그대로 보존된다. 텍스트 메뉴는 selection 파생이므로
    // [EditorViewModel.collapseSelectionIfActive] 가 Caret 소거 + 비-collapsed selection collapse
    // dispatch 를 함께 수행한다(element 메뉴와 달리 별도 dismiss API 가 없다).
    //
    // enabled 판정은 렌더 게이트 값([renderedTextContextMenuRequest], gated)이 아니라 raw 를
    //   본다 — 두 값은 진리표로 동치다: element 신호가 non-null 이면 첫 disjunct 가 이미 true 이고,
    //   element 신호가 null 이면 gated=raw 라 둘째 disjunct 도 같다. 아래 본문의 두 호출
    //   ([onSelectedElementDismiss], `editorViewModel.collapseSelectionIfActive()`)은 조건 없이
    //   항상 실행되고 둘 다 멱등이므로 '텍스트 신호만 남아 재표출' 도 성립하지 않는다.
    // ============================================================================
    BackHandler(enabled = activeContextMenuRequest != null || textContextMenuRequest != null) {
        onSelectedElementDismiss()
        if (BuildConfig.DEBUG) {
            Log.d(
                "EditorScreen",
                "selLifecycle trigger=back inputMode=${inputMode.displayName()} " +
                    "collapsedBefore=${selection.isCollapsed}"
            )
        }
        editorViewModel.collapseSelectionIfActive()
    }

    // ============================================================================
    // 이미지 배치 모드 취소 — back press.
    //
    // 배치 모드인 동안 back 은 배치만 취소하고 편집 화면을 떠나지 않는다(한 번 더 누르면 기존 back).
    // 위 컨텍스트 메뉴 BackHandler 보다 나중에 선언해 우선한다 — 배치 모드 진입 정리가 선택을
    // 해제하므로 두 신호가 함께 서는 일은 없다. enabled 가 false 면 back 을 소비하지 않는다.
    // ============================================================================
    BackHandler(enabled = placementActive) {
        imageViewModel.cancelPlacement()
    }

    // 선택 id 는 아래 element 선택 전이 소거 effect 와 IME 세션 비텍스트 트리거 관측 블록의
    // element release 관측(`elementSelected`)이 읽는다 — element 메뉴 신호 effect 는 이 값을 읽지
    // 않고 activeContextMenuRequest · textContextMenuRequest 두 메뉴 신호만 key 로 판정한다.
    // element 선택 해제 시 context menu 신호 소거는 신호 생산자인
    // ElementTransformController.deselect() 가 단독 소유한다.
    val selectedShapeId by shapeViewModel.selectedShapeId.collectAsState()
    val selectedImageId by imageViewModel.selectedImageId.collectAsState()

    // ============================================================================
    // element 선택 전이 시 텍스트 selection·메뉴 소거.
    //
    // `ElementTap` 은 텍스트 selection 을 건드리지 않으므로, element 선택이 성립하는 순간
    // (selectedShapeId / selectedImageId 가 non-null 로 전이) 이전 텍스트 selection·메뉴가
    // 잔존할 수 있다. 두 id 를 함께 effect key 로 삼아 어느 쪽이 성립해도 감지한다.
    // [EditorViewModel.collapseSelectionIfActive] 가 메뉴 dismiss + 조건부 collapse dispatch
    // 를 담당하므로(이미 collapsed 면 dispatch 0), 첫 composition(둘 다 null)에서는 호출 자체가
    // no-op 수준(메뉴 dismiss 는 멱등, dispatch 는 조건부로 걸러진다).
    // ============================================================================
    LaunchedEffect(selectedShapeId, selectedImageId) {
        if (selectedShapeId != null || selectedImageId != null) {
            if (BuildConfig.DEBUG) {
                Log.d(
                    "EditorScreen",
                    "selLifecycle trigger=elementSelect inputMode=${inputMode.displayName()} " +
                        "collapsedBefore=${selection.isCollapsed}"
                )
            }
            editorViewModel.collapseSelectionIfActive()
        }
    }

    // ============================================================================
    // 비-collapsed 텍스트 selection 성립 시 element 선택 대칭 해제(불변식 벨트, ADR-0115) —
    //   바로 위 effect(element 선택 전이 시 텍스트 selection·메뉴 소거)의 반대 방향 거울이다.
    //   `elementControllers.deselectAll()` 은 editor dispatch 를 내지 않으므로 왕복 루프가
    //   없다: 이 effect 는 `selection.isCollapsed` 변화에만 반응하고, 위 effect 는
    //   `selectedShapeId`/`selectedImageId` 변화에만 반응한다 — 서로 다른 key 를 관찰하는 두
    //   effect 가 상대의 write 를 되먹임하지 않는다.
    //
    //   비활성 세션 아래에서는 도달 경로가 사실상 없다 — 비활성 IME 세션은 Shift+방향키·
    //   Ctrl+A 를 삼키고(resolveInactiveSessionKeyDisposition), element 선택 중 본문
    //   long-press 는 ElementDeselect 로 element 선택을 먼저 끄고서야 텍스트 선택이 선다.
    //   그래도 세션이 활성인 동안 element 를 다시 선택할 수 있는 한(예: element 선택 중 활성
    //   세션에서의 키보드 선택 확장 경로) 이 effect 가 불변식을 지킨다 — 벨트 자체는 단위
    //   테스트로만 검증한다.
    // ============================================================================
    LaunchedEffect(selection.isCollapsed) {
        if (!selection.isCollapsed) {
            if (BuildConfig.DEBUG) {
                Log.d(
                    "EditorScreen",
                    "selLifecycle trigger=textSelect inputMode=${inputMode.displayName()} " +
                        "collapsedBefore=false"
                )
            }
            elementControllers.deselectAll()
        }
    }

    // ============================================================================
    // element 메뉴 신호 성립 시 텍스트 selection·메뉴 소거.
    //
    // element 선택 전이 소거 effect 는 `selectedShapeId`/`selectedImageId` 를 key 로 하므로,
    // element 가 **이미** 선택된 상태에서 element 컨텍스트 메뉴만 새로 여는 경로(선택 id
    // 불변)에서는 발화하지 않는다 —
    // 이 effect 가 [activeContextMenuRequest] 를 key 에 넣어 그 경로를 담당한다.
    // element 메뉴가 **먼저** 표출된 뒤 본문(page 안·element 밖)을 long-press 하는 역순은 이
    // effect 의 처분 대상이 아니다 — 제스처 엔진이 `ElementDeselect`·`TextLongPress` 를 그
    // 순서로 산출하고 해제가 element 메뉴 신호를 함께 지우므로, 텍스트 신호가 서는
    // 프레임에는 [activeContextMenuRequest] 가 이미 null 이라 두 신호가 함께 서는 프레임 자체가
    // 생기지 않는다(라우팅 전제 — element 선택 중 본문 long-press).
    // ============================================================================
    LaunchedEffect(activeContextMenuRequest, textContextMenuRequest) {
        if (activeContextMenuRequest != null) {
            if (BuildConfig.DEBUG) {
                Log.d(
                    "EditorScreen",
                    "selLifecycle trigger=elementMenu inputMode=${inputMode.displayName()} " +
                        "collapsedBefore=${selection.isCollapsed}"
                )
            }
            editorViewModel.collapseSelectionIfActive()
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
    // 바꾸는 site (onShapeTypeChanged 진입/토글 해제, 자동 TextInput 복귀 등)가 여럿이어도 동일
    // 가드가 보장되도록 한다 (해제 호출 분산 방지, SSoT).
    //
    // element 와 달리 텍스트 selection 은 TextInput 이 아닌 모드에서도 성립할 수 있으므로
    // 전환 방향 불문 [EditorViewModel.collapseSelectionIfActive] 를 호출한다. TextInput 으로
    // **돌아올 때도** 소거해, 다른 모드에서 만들어진 보이지 않는 선택이 복귀 시 메뉴와 함께 튀어
    // 나오는 상태를 막는다(첫 composition 은 collapsed·null 이라 dispatch 0).
    // ============================================================================
    LaunchedEffect(inputMode) {
        if (ModeSelectionGuard.shouldDeselectOnEnter(inputMode)) {
            elementControllers.deselectAll()
        }
        if (BuildConfig.DEBUG) {
            Log.d(
                "EditorScreen",
                "selLifecycle trigger=inputMode inputMode=${inputMode.displayName()} " +
                    "collapsedBefore=${selection.isCollapsed}"
            )
        }
        editorViewModel.collapseSelectionIfActive()
    }

    // ============================================================================
    // 이미지 배치 모드 진입 정리.
    //
    // 배치 모드에 들어가면(false → true) element 선택을 해제하고 텍스트 선택을 접으며, 도형 그리기
    // 모드였으면 TextInput 으로 되돌린다 — 도형 모드의 입력 pre-gate 는 배치 입력보다 먼저 서므로
    // 두 모드가 함께 켜진 채로 두지 않는다. 배치 모드가 끝날 때(true → false)는 아무것도 하지 않는다 —
    // 확정이 막 선택한 새 이미지를 지우지 않기 위해서다.
    // ============================================================================
    LaunchedEffect(placementActive) {
        if (placementActive) {
            elementControllers.deselectAll()
            editorViewModel.collapseSelectionIfActive()
            if (inputMode !is InputMode.TextInput) {
                inputMode = InputMode.TextInput
            }
        }
    }

    // ============================================================================
    // SAF Image picker launcher.
    //
    // [rememberLauncherForActivityResult] +
    //   [ActivityResultContracts.GetContent] 으로 SAF image picker 를 등록한다. URI 결과 시점에
    //   URI 만 [ImageViewModel.prepareImagePlacement] 로 넘겨 배치 모드를 연다 — 원본 크기 환산 ·
    //   LOD 인코딩 · 원본 고정까지만 하고 문서는 바꾸지 않는다. 삽입 대상 페이지·위치는 배치 확정
    //   ([ImageViewModel.commitPlacement])이 받는 페이지·지점이다(공급형 `AddOverlay.Target.Page`).
    //
    // ## ContentResolver byte path
    // [ImageViewModel.prepareImagePlacement] 본문이 [android.content.ContentResolver.openInputStream]
    // + [android.graphics.BitmapFactory.Options.inJustDecodeBounds] 로 픽셀 크기를 직접
    // 추출 — EditorScreen 의 SAF launcher 는 URI 만 dispatch. ByteArray 변환은 ImageViewModel
    // 안 IO thread 영역, ContentResolver SSoT 는 ViewModelModule 의 ImageViewModel factory
    // 가 주입하는 `androidContext()` 의 것이다(EditorScreen 의 LocalContext.current 의존 0).
    // ============================================================================
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { contentUri ->
            imageViewModel.prepareImagePlacement(contentUri) { success ->
                if (BuildConfig.DEBUG) {
                    if (success) {
                        Log.d("EditorScreen", "Image placement prepared: uri=$contentUri")
                    } else {
                        Log.d("EditorScreen", "Image placement preparation failed: uri=$contentUri")
                    }
                }
            }
        }
    }

    // formattingState derive — 선택이 있으면 선택 범위 서식 요약(방향 무관, 섞이면 혼합),
    //   없으면 커서 위치 서식에 pendingFormat 을 overlay 한다. collapsed 서식 토글은 텍스트
    //   입력 전에도(Document 무변화) toolbar 에 즉시 반영된다.
    val pendingFormat by editorViewModel.pendingFormat.collectAsState()
    val formattingState = remember(document, cursor, selection, pendingFormat) {
        deriveFormattingViewState(document, cursor, selection, pendingFormat)
    }

    // lastOutcome Snackbar host.
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(lastOutcome) {
        editorOutcomeMessage(lastOutcome)?.let { snackbarHostState.showSnackbar(it) }
    }

    // 키보드 입력 캡처 focus 소유자는 invisible BasicTextField(imeFocusRequester)로 통합되어 있다
    //   (하단 IME 결선 참조). Row 는 focus 에 참여하지 않으며, IME 기본 focus 소유자인 IME 필드가
    //   first composition 시점 focus 를 점유하고, 편집형 양보 claim 이 없는 한 상실 시 자동
    //   재요청으로 회복한다.

    // ================================================================================
    // IME 결선 state hoist.
    //
    // invisible BasicTextField + focusRequester +
    //   LocalSoftwareKeyboardController.show() path 의 결선 state 를 EditorScreen 에 hoist 한다.
    //   focusRequester 와 편집형 양보 카운터만은 호스트가 만든 진입 홀더([EditorFocusEntry])의
    //   것을 받는다(아래 imeFocusRequester · editableFocusClaimState 선언).
    //   invisible BasicTextField 의 size/alpha (Modifier.size(1.dp).alpha(0f))
    //   를 BasicTextField 본문에 적용한다 (하단 Box wrapper 안 BasicTextField 본문 참조).
    //   BasicTextField 의 위치는 EditorScreen 의 Box wrapper 안 (Row 와
    //   BasicTextField 가 sibling — Scaffold content lambda 안 Box).
    //   composing buffer(`TextFieldValue`)는 [ImeInputCoordinator] 가 단일 소유하며,
    //   EditorScreen 은 [imeCoordinator] 로 hoist 한다 (별도 ViewModel 미신설).
    //
    // ## imeFocusRequester (IME 기본 focus 소유자)
    // - `imeFocusRequester` 는 invisible BasicTextField 전용 FocusRequester 로, 이 필드가 편집
    //   화면의 **IME 기본 focus 소유자**다. Row 는 focus 에 참여하지 않는다. 편집형 양보 claim
    //   보유자(mm 필드 등)가 focus 를 쥔 동안은 재요청이 억제되어 그 필드가 focus 를 유지한다.
    // - EditorInputLayer(tap 경로) 의 onTapDispatched 가 세션을 활성화한다(activateImeSession) —
    //   IME 기본 focus 소유자의 focus 요청은 세션 활성 전이 effect(editor Spec §18.3)가 수행한다.
    //
    // ## focus 획득/재획득 결선
    // - `LaunchedEffect(Unit)` — first composition 시점 IME 필드가 focus 를 점유한다.
    // - `.onFocusChanged` → `imeHasFocus` state → [ImeFocusReclaimEffect] — 재획득은 Compose
    //   focus 축만 본다. window focus 축은 재획득 대상이 아니며 별도 window 표면 대부분(컨텍스트
    //   메뉴 Popup 등)은 non-focusable 로 두어 IME 타깃·키 채널이 Activity window 를 떠나지
    //   않게 한다(editor Spec §18.7). 색상 팔레트 모달 창(`PaletteModalWindow`)은 이 전제의
    //   명시 예외다 — focus 를 갖는 전체 창이라, 열린 동안 키·IME 는 그 창이 받고 활동 window
    //   의 재획득은 억제된다(컴포지션 수명 양보 — 아래 편집형 claim 절 참조). 조상 Box
    //   onPreviewKeyEvent 는 항상 focus 를 쥔 자손이 있어야 발화하므로, "IME 기본 focus 소유자
    //   또는 양보(claim) 요청 중인 편집형 필드나 별도 focus 창이 항상 focus 를 쥔다" 가 키
    //   라우팅의 전제다. 결선은 합성 판정([shouldReclaimImeFocus]) 1개를 key 로 삼으므로 동일
    //   판정 재기동은 Compose semantics 상 미실행이라 무한 loop 를 회피한다.
    //
    // ## onValueChange
    // onValueChange 는 [imeCoordinator] 로 위임된다 — diff 산출 + EditorCommand dispatch 후
    //   buffer 갱신이 [ImeInputCoordinator.onImeValueChange] 안에서 수행된다.
    //
    // ## Compose IME 활성화
    // BasicTextField 의 size 1.dp + alpha 0f 가 IME 활성화에 충분한 measurable bounds 를 제공한다.
    //
    // ## IME 세션 활성 축 (editor Spec §18.8)
    // `imeSessionActive` state 가 BasicTextField 의 readOnly 를 켜고 끈다(ADR-0105) — focus 결선
    //   (위 focus 획득/재획득 절)과는 독립된 축이다. `activateImeSession`/`deactivateImeSession`
    //   헬퍼(아래 IME keyboard controller 절 뒤)가 유일한 write 경로다.
    // ================================================================================

    // IME composing buffer coordinator.
    val imeCoordinator = remember {
        ImeInputCoordinator(
            dispatch = editorViewModel::dispatch,
            notifyComposing = editorViewModel::notifyComposingStateChanged,
            observeModel = {
                val ownerCursor = editorViewModel.cursor.value
                ImeModelObservation(
                    cursor = ownerCursor,
                    documentVersion = editorViewModel.documentVersion.value,
                    textBeforeCursor = CursorPrecedingText.textBefore(
                        document = editorViewModel.document.value,
                        cursor = ownerCursor,
                        maxChars = IME_PRECEDING_TEXT_WINDOW,
                    ),
                    windowChars = IME_PRECEDING_TEXT_WINDOW,
                )
            },
        )
    }

    // composition 이탈 시 열린 composing Undo group 종결 — 판정·종결은 ImeInputCoordinator 가 소유.
    ComposingFinalizeOnDisposeEffect(imeCoordinator)

    // IME focusRequester — 편집 화면의 IME 기본 focus 소유자. 호스트가 만든 진입 홀더의 것을
    //   쓴다 — 호스트의 진입 리다이렉트가 같은 요청자로 빈 focus 진입을 보낸다.
    val imeFocusRequester = focusEntry.imeFocusRequester

    // IME 필드 focus 상태 — 조건부 재획득 판정([shouldReclaimImeFocus])의 원천 입력.
    var imeHasFocus by remember { mutableStateOf(false) }

    // IME 세션 활성 축(editor Spec §18.8) — focus 는 상시 유지하되, 이 state 가 invisible
    //   BasicTextField 의 readOnly 를 켜고 꺼 텍스트 편집 의도를 표현한다(ADR-0105). plain
    //   remember(rememberSaveable 비대상) — 화면 진입·재생성마다 비활성으로 시작한다.
    var imeSessionActive by remember { mutableStateOf(false) }

    // first composition focus — IME 필드가 기본 focus 소유자가 된다.
    LaunchedEffect(Unit) {
        imeFocusRequester.requestFocus()
    }

    // 편집형 양보(claim) 신호 — SSoT. 생산자는 두 갈래다: LayoutTab 의 여백 4면·용지 CUSTOM
    // 2필드가 4홉 콜백(MmTextField→MarginInputFields/PageSizeInputFields→LayoutTab→
    // ToolbarPanel→EditorScreen)으로 focus 실전이형 관용구(Modifier.editableFocusClaim)를 쓰고,
    // 색상 팔레트 모달 창(HomeTab/DrawTab/InsertTab→ColorPaletteSelector→PaletteModalWindow)이
    // 컴포지션 수명형 관용구(EditableFocusClaimHold)로 같은 카운터에 합류한다(창이 열린 동안
    // 내내 양보 1 — 하단 ToolbarPanel 호출부 참조). 카운터는 호스트가 만든 진입 홀더에 있다 —
    // 호스트의 진입 리다이렉트도 같은 카운터로 진입을 판정한다.
    val editableFocusClaimState = focusEntry.claimState

    // 색상 팔레트 스포이드의 효과 없는 문서 그림 provider — 편집 캔버스가 등록하고(이탈 시 null),
    //   툴바 패널 → HOME · DRAW · INSERT → 팔레트 다섯 곳까지 그대로 내린다. 이 화면은 값을 만들지
    //   않고 중계만 한다.
    var documentColorSnapshotProvider by remember { mutableStateOf<(suspend () -> DocumentColorSnapshot?)?>(null) }

    // 명령 뒤 화면 유지 앵커 provider — 편집 캔버스가 등록하고(이탈 시 null), 페이지 삭제 · LAYOUT
    //   적용 직전에 이 화면이 불러 그 순간의 화면 중앙 자리를 ViewModel 에 싣는다(ADR-0234). null
    //   (측정 전 · 미등록)이면 화면 유지 없이 현행 커서 추종이다.
    var viewportAnchorProvider by remember { mutableStateOf<(() -> ViewportHoldAnchor?)?>(null) }

    // 자동 재획득(reclaim) path — 판정은 [ImeFocusReclaimEffect] 내부의 [shouldReclaimImeFocus]
    // 가 단독 소유하고, 본 결선은 원시 입력만 전달한다.
    ImeFocusReclaimEffect(
        imeHasFocus = imeHasFocus,
        editableFocusClaims = editableFocusClaimState.claims,
        imeFocusRequester = imeFocusRequester,
    )

    // IME 세션 전이 헬퍼(editor Spec §18.8) — 둘 다 멱등이라 가드 없이 호출해도 안전하며, 로그는
    //   실제 전이 시에만 찍힌다. deactivate 는 composing 강제 commit(finalizeComposingIfActive) →
    //   선택 접기(collapseSelectionIfActive, 비활성 ∧ claim 0 ⇒ collapsed 불변식) → state write
    //   순서를 지킨다. 선택 접기는 claim 획득을 제외한다 — claim 중 선택은 서식 표면의 적용
    //   대상으로 남고 claim 해제 관측이 접는다(editor Spec §18.9).
    val activateImeSession: (ImeSessionTrigger) -> Unit = { trigger ->
        if (!imeSessionActive) {
            imeSessionActive = true
            if (BuildConfig.DEBUG) {
                Log.d("EditorScreen", "imeSession transition=Inactive→Active trigger=$trigger")
            }
        }
    }
    val deactivateImeSession: (ImeSessionTrigger) -> Unit = { trigger ->
        imeCoordinator.finalizeComposingIfActive()
        if (trigger != ImeSessionTrigger.EDITABLE_FIELD_CLAIM) editorViewModel.collapseSelectionIfActive()
        if (imeSessionActive) {
            imeSessionActive = false
            if (BuildConfig.DEBUG) {
                Log.d("EditorScreen", "imeSession transition=Active→Inactive trigger=$trigger")
            }
        }
    }

    // 세션 활성 전이 → IME 기본 focus 소유자 focus 요청(editor Spec §18.3) — 활성이 composition 에
    //   반영된 뒤 실행되어야 문서 BasicTextField 의 focus 콜백이 writeable(readOnly=false) 람다를
    //   본다. 편집형 필드가 focus 를 쥔 채 전이하면 그 필드의 입력 세션 종료와 문서 입력 세션
    //   시작이 한 프레임 배치로 접혀 하강이 없다. 트리거(tap·long-press)를 가리지 않는다.
    LaunchedEffect(imeSessionActive) {
        if (imeSessionActive) {
            imeFocusRequester.requestFocus()
        }
    }

    // IME 세션 비텍스트 트리거 관측 블록(editor Spec §18.8 Active→Inactive 표) — 관측자 6종을
    //   담는다: element release · 손글씨 release · 지우개 release · 소프트 키보드 하강 시작 에지 ·
    //   편집형 claim 획득 · 앱 이탈(ON_PAUSE). 도형 도구는 onShapeTypeChanged 에서, 페이지 밖
    //   tap 은 어댑터 콜백에서 즉시 처리하므로 여기 없다. element·손글씨·지우개는 release/cancel
    //   시점 관측이 필요해, 나머지 3종은 인셋·카운터·lifecycle 이라는 외부 신호원을 구독해야 해서
    //   effect 로 둔다. 헬퍼 선언 뒤에 둔다 — 지역 람다 deactivateImeSession 은 선언 이전에 참조할
    //   수 없다. 읽는 state(selectedShapeId/selectedImageId/anyElementTransformActive/
    //   handwritingViewModel/density/editableFocusClaimState/LocalLifecycleOwner)는 전부 이 지점
    //   보다 앞서 선언돼 있거나 이 블록 안에서 조회한다.
    //
    //   element(release 시점) — ElementGrab/ElementTap 은 같은 동기 패스에서 first-select + 조작을
    //   완주하므로, (selected, transforming) 이 (true, false) 로 안정되는 프레임이 곧 release
    //   (또는 첫 선택으로 조작 없이 끝난 tap) 다. 재-grab/resize/rotate 도 isTransforming 왕복으로
    //   release 에 재발화한다(멱등).
    val elementSelected = selectedShapeId != null || selectedImageId != null
    LaunchedEffect(elementSelected, anyElementTransformActive) {
        if (elementSelected && !anyElementTransformActive) {
            deactivateImeSession(ImeSessionTrigger.ELEMENT_RELEASE)
        }
    }

    //   손글씨(획 놓음)·지우개(커서 소멸) — 두 흐름은 수명이 독립이라 effect 를 흐름별로 하나씩 둔다.
    //   HandwritingViewModel 의 놓음 횟수(strokeReleases · eraserReleases)가 직전 관찰값보다 늘면 끈다 —
    //   첫 composition 의 값은 기준점이라 발화하지 않는다. 획은 확정(점이 모자라 폐기돼도)·취소, 지우개는 손 뗌·
    //   취소·owner band 이탈 프레임에서 늘고(band 복귀 뒤 재소멸 시 다시 늘어 재발화는 멱등), 한 프레임 안에 시작·
    //   확정된 획도 놓치지 않는다. 손가락 펜 켬의 손가락 판정이 tap·long-press 로 나 거둔 획·커서는 놓음이 아니라
    //   늘지 않는다 — 같은 gesture 의 tap·long-press 가 켠 세션과 만든 선택을 이 effect 가 다시 거두지 않는다.
    val strokeReleases by handwritingViewModel.strokeReleases.collectAsState()
    val eraserReleases by handwritingViewModel.eraserReleases.collectAsState()

    val prevStrokeReleases = remember { mutableStateOf(strokeReleases) }
    LaunchedEffect(strokeReleases) {
        if (strokeReleases > prevStrokeReleases.value) {
            deactivateImeSession(ImeSessionTrigger.STROKE_RELEASE)
        }
        prevStrokeReleases.value = strokeReleases
    }

    val prevEraserReleases = remember { mutableStateOf(eraserReleases) }
    LaunchedEffect(eraserReleases) {
        if (eraserReleases > prevEraserReleases.value) {
            deactivateImeSession(ImeSessionTrigger.ERASER_RELEASE)
        }
        prevEraserReleases.value = eraserReleases
    }

    //   소프트 키보드 하강 시작 에지(editor Spec §18.8) — 입력 의도가 없어졌다는 신호이므로
    //   유예·pending·타이머 없이 즉시 세션을 비활성화한다. 채널은 `imeAnimationTarget`
    //   (하강 **시작** 에지, `isImeVisible` 의 애니메이션 종료 대비 지연이 없다) 이며,
    //   composition 에서는 ValueInsets 객체만 받고 값은 snapshotFlow 안에서 읽어 인셋
    //   프레임마다 재구성을 일으키지 않는다. HW 키보드만 연결돼 소프트 키보드 전이가 없으면
    //   에지 자체가 없어 트리거도 없다. 세션은 이 하강에서 언제나 비활성화되지만(키보드
    //   없는 활성 세션을 남기지 않는다), [keyboardDismissEdgePreservesSelection] 이 양보
    //   (claim — [editableFocusClaimState])가 걸린 동안이라고 판정하면 트리거를
    //   `EDITABLE_FIELD_CLAIM` 으로 골라 선택을 접지 않는다 — 여백·용지 mm 필드 편집 중 문서
    //   tap 으로 재개하는 과도 구간처럼 claim 해제 관측(아래 `LaunchedEffect(editableFocusClaimState.claims)`)이
    //   뒤이어 선택을 접는 경우와 최종 상태가 같다.
    val imeAnimationTargetInsets = WindowInsets.imeAnimationTarget
    LaunchedEffect(Unit) {
        snapshotFlow { imeAnimationTargetInsets.getBottom(density) > 0 }
            .distinctUntilChanged()
            .collect { visible ->
                if (!visible && imeSessionActive) {
                    deactivateImeSession(
                        if (keyboardDismissEdgePreservesSelection(editableFocusClaimState.claims)) {
                            ImeSessionTrigger.EDITABLE_FIELD_CLAIM
                        } else {
                            ImeSessionTrigger.KEYBOARD_DISMISSED
                        }
                    )
                }
            }
    }

    //   편집형 claim 획득 — 여백·용지 mm 필드의 진입 순간(claims 0→1)과 색상 팔레트 모달 창이
    //   열리는 순간은 문서 caret 이 존재할 이유가 없으므로 세션을 즉시 비활성화한다. 1→2(필드
    //   간 이동)·2→1 재발화는 선게이트로 무발화(멱등). claims 는 [editableFocusClaimState]
    //   (SSoT) — 여백 4면·용지 CUSTOM 2필드와 색상 팔레트 모달 창이 이 카운터에 합류한다.
    //   이 비활성화는 선택을 접지 않는다
    //   ([deactivateImeSession] 의 트리거 분기) — claim 해제(claims 1→0 ∧ 세션 비활성 — 레벨 형
    //   술어는 claims == 0 ∧ !imeSessionActive) 순간 비로소 아래 else-if 가 그 선택을 접는다.
    //   레벨 형(prev 미추적)을 쓰는 이유는 claim 분기와 문법을 맞추고 신규 state 를 두지 않기
    //   위해서다 — 첫 composition(claims=0 · Inactive)에서 한 번 더 불려도 이미 collapsed 라
    //   dispatch 는 없다.
    LaunchedEffect(editableFocusClaimState.claims) {
        if (editableFocusClaimState.claims > 0 && imeSessionActive) {
            deactivateImeSession(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)
        } else if (editableFocusClaimState.claims == 0 && !imeSessionActive) {
            editorViewModel.collapseSelectionIfActive()
        }
    }

    //   앱 이탈(editor Spec §18.8) — SAF·홈·화면 off 등으로 ON_PAUSE 에 도달하면 세션을
    //   즉시 비활성화한다. 복귀 시 복원은 하지 않는다. [TextSelectionPauseCollapseEffect] 동형
    //   이되, 세션 state·헬퍼가 이 함수의 지역 스코프라 여기 인라인으로 둔다.
    val imeSessionPauseLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(imeSessionPauseLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && imeSessionActive) {
                deactivateImeSession(ImeSessionTrigger.APP_PAUSE)
            }
        }
        imeSessionPauseLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { imeSessionPauseLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // IME keyboard controller.
    //   EditorInputLayer(tap 경로) onTapDispatched callback
    //   에서 keyboardController?.show() 를 호출하여 cascading 한다.
    val keyboardController = LocalSoftwareKeyboardController.current

    // composing 활성 시 강제 commit (text 보존) — [ImeInputCoordinator.finalizeComposingIfActive]
    //   위임. composing 중 커서 이동 / Undo 가 발생하면 composing buffer 와 EditorEngine 커서
    //   위치가 불일치하여 데이터 손상이 발생할 수 있다. 편집형 양보(claim) 보유자가 focus 를 쥔
    //   상태에서는 이 guard 를 건너뛴다 — 문서 편집 상태가 아니므로 문서 composing buffer 를
    //   건드릴 이유가 없다([handleEditorPreviewKey] 참조).

    // Scaffold 안 SnackbarHost.
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        // 재구성 계측 — 이 content 람다 본문이 실행될 때마다 구간 하나
        trace(TraceSectionNames.COMPOSE_EDITOR_SCREEN_CONTENT) {}
        // 조합 중인 글자의 모델 범위 — EditorCanvas 가 그 아래에 조합 구간 표지(밑줄)를 긋는다.
        //   판정 · 범위는 coordinator 의 composingRange(조합 중 서식 적용과 같은 판정)가 정하고, 버퍼 ·
        //   문서 · 커서가 바뀔 때만 다시 부른다. 버퍼를 읽는 범위를 IME 통로 필드와 같은 이 람다로
        //   두어 버퍼 변화가 다시 그리는 범위를 넓히지 않는다(editor Spec §32).
        val composingRange = remember(imeCoordinator.bufferValue, document, cursor) {
            imeCoordinator.composingRange()
        }
        // ============================================================================
        // Box wrapper — 키 처리 인터셉터의 공통 조상.
        //
        // 본 Box 는 3단 Row 와 invisible BasicTextField 를 sibling 으로 보유하며, 둘의 공통
        // 조상이다. 단축키/키 처리 onPreviewKeyEvent 는 본 Box 에 배선되어 focus 를 쥔 자손의
        // 조상-우선 preview 로 항상 먼저 발화한다 → focus-무관 도달. Row 는 focus 에 참여하지
        // 않으며 onPreviewKeyEvent 도 보유하지 않는다.
        //
        // BasicTextField 는 Modifier.size(1.dp).alpha(0f) 로 화면 비표시 +
        // 1 dp 의 measurable bounds 를 확보한다 (Compose IME 활성화) — Box 의 좌상단 (default
        // alignment) 에 배치되며, Row 의 가시 영역을 가리지 않는다.
        // ============================================================================
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { keyEvent ->
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            "EditorScreen",
                            "selLifecycle key arrived key=${keyEvent.key} type=${keyEvent.type}"
                        )
                    }
                    // 이미지 배치 모드의 Esc — 배치만 취소하고 키를 소비한다(다른 키는 아래 처분 그대로).
                    if (placementActive && keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Escape) {
                        imageViewModel.cancelPlacement()
                        return@onPreviewKeyEvent true
                    }
                    // 비활성 세션 키 처분(editor Spec §18.8) — KeyDown · 편집형 필드 미focus ·
                    //   세션 비활성일 때만 판정한다. resolveCtrlShortcut/resolveBareKeyRoute 를
                    //   handleEditorPreviewKey 와 별도로 한 번 더 호출하는 순수 조립이며(결선
                    //   비용), Swallow 만 여기서 소비하고 Delegate/Untouched 는 그대로
                    //   handleEditorPreviewKey 로 흘러 오늘과 동일하게 처리된다.
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        !imeSessionActive &&
                        !isEditableFieldFocused(editableFocusClaimState.claims, imeHasFocus)
                    ) {
                        val disposition = resolveInactiveSessionKeyDisposition(
                            ctrl = if (keyEvent.isCtrlPressed) {
                                resolveCtrlShortcut(
                                    key = keyEvent.key,
                                    shiftPressed = keyEvent.isShiftPressed,
                                    transformActive = anyElementTransformActive,
                                    isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0,
                                    editableFieldFocused = false,
                                )
                            } else null,
                            bare = if (!keyEvent.isCtrlPressed) {
                                resolveBareKeyRoute(
                                    key = keyEvent.key,
                                    utf16CodePoint = keyEvent.utf16CodePoint,
                                    editableFieldFocused = false,
                                    shiftPressed = keyEvent.isShiftPressed,
                                )
                            } else null,
                        )
                        if (disposition == InactiveSessionKeyDisposition.Swallow) return@onPreviewKeyEvent true
                    }
                    // 키 처리 인터셉터 — 공통 조상 Box.onPreviewKeyEvent. 본문은 production 소유
                    //   순수 함수 [handleEditorPreviewKey] (pass-through 판정 SSoT)로 위임된다
                    //   — 부수효과가 전부 콜백 인자로 노출되므로, 편집형 양보 claim 보유자가
                    //   focus 를 쥔 상태에서는 dispatch/composing 부수효과 0 으로 전 키가
                    //   pass-through 된다(하네스가 같은 함수를 직접 결선해 검증할 수 있다).
                    handleEditorPreviewKey(
                        keyEvent = keyEvent,
                        editableFieldFocused = isEditableFieldFocused(
                            editableFocusClaimState.claims,
                            imeHasFocus,
                        ),
                        transformActive = anyElementTransformActive,
                        onCommand = { command ->
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    "EditorScreen",
                                    "Key dispatched: key=${keyEvent.key} command=$command"
                                )
                            }
                            editorViewModel.dispatch(command)
                        },
                        onFinalizeComposing = imeCoordinator::finalizeComposingIfActive,
                        onResetBuffer = imeCoordinator::resetBuffer,
                        onPageNavigate = ::navigatePage,
                        onClipboardAction = { action ->
                            when (action) {
                                ClipboardAction.Cut -> onCutAction()
                                ClipboardAction.Copy -> onCopyAction()
                                ClipboardAction.Paste -> onPasteAction()
                            }
                        },
                    )
                }
        ) {
            // 3단 레이아웃 — Row 는 focus 에 참여하지 않는다 (focus 소유자는 IME 기본 focus 소유자인
            //   invisible BasicTextField/imeFocusRequester). 키 처리는 공통 조상 Box 가 소유한다.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                // 좌측: 페이지 썸네일 패널 — currentPage 는 EditorCanvas 파생값을
                //   currentPageId 상향 통지 → 사상(위 currentPageIndex)을 거쳐 live 로 받는다.
                //   선택 시 pageJumpRequest 하향 — 사이드바 경로의 인덱스 → PageId 사상 지점이다.
                //   키보드 경로는 navigatePage 가 같은 사상을 수행하며, 두 지점 모두 document 를
                //   보유한 EditorScreen 안에 있다 — 사상은 document 보유자 단일 레이어 소관이다.
                PageThumbnailPanel(
                    modifier = Modifier
                        .width(120.dp)
                        .fillMaxHeight(),
                    currentPage = currentPageIndex,
                    totalPages = document.pages.size.coerceAtLeast(1),
                    onPageSelected = { pageNumber ->
                        document.pages.getOrNull(pageNumber - 1)?.id?.let { pageJumpRequest = it }
                    }
                )

                // 중앙: EditorCanvas (PageViewport + ViewportManager 결선, inputMode +
                //   handwritingViewModel 시그니처).
                //
                //   handwritingViewModel 인자가 명시 결선된다 — koinViewModel 으로 주입된
                //   인스턴스가 EditorCanvas 가 always-on 으로 배치하는 EditorInputLayer(손글씨
                //   경로는 InputMode 무관 — PointerType·finger-as-pen 술어) 호출에 cascading 된다.
                EditorCanvas(
                    document = document,
                    inputMode = inputMode,
                    imeSessionActive = imeSessionActive,
                    renderingPipeline = editorDependencies.renderingPipeline,
                    // 축별 산출점 접근자 — EditorCanvas 가 적용 축으로 인스턴스를 고른다.
                    viewportCalculatorFor = editorDependencies::viewportCalculatorFor,
                    inputCoordinateResolverFor = editorDependencies::inputCoordinateResolverFor,
                    pageFlowAxis = pageFlowAxis,
                    //   EditorCanvas 가 CursorLayer / InkPreviewLayer (ERASER 분기) 의
                    //   EMU → pixel 변환 SSoT 로 PositionCalculator 에 위임한다.
                    //   editorDependencies.positionCalculator 를 직접 cascading 한다
                    //   (EditorDependencies 의 동일 인스턴스 활용).
                    positionCalculator = editorDependencies.positionCalculator,
                    handwritingViewModel = handwritingViewModel,
                    cursor = cursor,
                    editorViewModel = editorViewModel,
                    //   EditorCanvas 가 이 엔진으로 caret 위치를 모드 무관 상시 해상하고,
                    //   [CursorLayer] 는 그 결과를 hoist 인자로 받는다.
                    //   editorDependencies.layoutEngine 을 직접 cascading 한다
                    //   (EditorDependencies 의 동일 인스턴스 활용).
                    layoutEngine = editorDependencies.layoutEngine,
                    // ====================================================================
                    // onTapDispatched callback 결선 — focus 요청은 세션 활성 전이 effect 로
                    // 항상 지연된다.
                    //
                    // ## callback 본문
                    // 1. **activateImeSession(ImeSessionTrigger.TAP)** — 세션을 Active 로
                    //    전이한다. IME 기본 focus 소유자의 focus 요청은 이 callback 에 없다 —
                    //    활성이 composition 에 반영된 뒤 별도 effect(`LaunchedEffect(imeSessionActive)`,
                    //    editor Spec §18.3)가 수행하며, 이미 Active 인 tap 은 무발화(멱등)다.
                    // 2. **keyboardController?.show()** — 세션 재활성화 뒤 readOnly 해제만으로
                    //    프레임워크가 표출을 여는 통상 경로에서는 no-op 이다. IME 인셋의 하강
                    //    시작 에지가 전달되지 않는 기기(세션은 Active 인 채 키보드만 사라져
                    //    재탭이 readOnly 를 바꾸지 못하는 경우)의 표출 폴백으로 존치한다.
                    //    nullable safe-call (CompositionLocal 미제공 환경 안전성).
                    // 3. **imeCoordinator.resetBuffer()** —
                    //    buffer reset. tap → MoveCursor dispatch 시점에 reset 한다. 다음
                    //    onValueChange 가 oldText="" / newText="입력문자" 등으로 진입하여
                    //    ImeTextDiff suffix-stripping 의 정확한 diff 산출을 보장한다
                    //    (tap 전 buffer 잔존 영향 0).
                    //
                    // ## 키 처리
                    // 키 처리 onPreviewKeyEvent 는 공통 조상 Box 에 배선되어 invisible
                    // BasicTextField 가 focus 를 쥔 상태에서도 조상-우선 preview 로 항상 먼저
                    // 발화한다(focus-무관 도달).
                    //
                    // ## buffer reset 의 buffer 영향
                    // reset 시점은 tap → MoveCursor dispatch 즉시이며,
                    // 다음 onValueChange 가 oldText="" 로 시작하여 suffix-stripping 정확성을 보장한다.
                    // ====================================================================
                    onTapOutsidePage = { deactivateImeSession(ImeSessionTrigger.TAP_OUTSIDE_PAGE) },
                    onTapDispatched = {
                        activateImeSession(ImeSessionTrigger.TAP)
                        keyboardController?.show()
                        imeCoordinator.resetBuffer()
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "onTapDispatched: keyboardController.show + buffer reset; " +
                                    "focus request deferred to session effect"
                            )
                        }
                    },
                    //   fingerAsPenEnabled cascading.
                    //   EditorCanvas 가 본 인자를 EditorInputLayer(stroke 경로).fingerAsPenEnabled 로
                    //   cascading 한다 — Touch + fingerAsPenEnabled = false + InputMode.TextInput 시
                    //   EditorInputLayer(stroke 경로) skip → EditorInputLayer(tap 경로) 위임. true 면 손가락은
                    //   잉크이되 짧은 tap · 정지 long-press 는 판정 뒤 tap 경로로, 텍스트 선택 핸들 · 선택된
                    //   element 위 down 은 바로 tap 경로로 간다.
                    fingerAsPenEnabled = fingerAsPenEnabled,
                    //   penConfig cascading.
                    //   EditorCanvas 가 본 인자를 EditorInputLayer(stroke 경로).penConfig 로 cascading 한다.
                    penConfig = penConfig,
                    // 지우개 입력(스타일러스 지우개 끝 · 측면 버튼을 누른 스타일러스)의 설정 — 지금 지우개를 고르면
                    //   적용될 크기 · 필압 반영(도구별 기억에서).
                    eraserTipConfig = eraserTipConfig(penConfig, penToolMemory),
                    // ====================================================================
                    // ShapeViewModel + ImageViewModel + ShapeRenderer + ImageRenderer cascading.
                    //
                    // ## ViewModel cascading
                    // hoist 된 [ShapeViewModel] / [ImageViewModel] 인스턴스
                    // (koinViewModel + parametersOf) 가 EditorCanvas 의 inner Box 안 ShapeLayer
                    // (Z=2.5) / ImageLayer (Z=2.7) placement 의 인자로 cascading 된다 —
                    // zIndex ordering.
                    //
                    // ## Renderer cascading (EditorDependencies SSoT)
                    // [com.starpiece.docunote.di.EditorDependencies.shapeRenderer] /
                    // [com.starpiece.docunote.di.EditorDependencies.imageRenderer] 가 EditorCanvas
                    // 의 ShapeLayer / ImageLayer placement 의 인자로 cascading 된다.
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
                    selectedElementMenuActions = selectedElementMenuActions,
                    isSelectedElementActionEnabled = selectedElementMenuActionIsEnabled,
                    onSelectedElementDelete = onSelectedElementDelete,
                    onSelectedElementCrop = onSelectedElementCrop,
                    onSelectedElementReorder = onSelectedElementMenuReorder,
                    onSelectedElementDismiss = onSelectedElementDismiss,
                    // 텍스트 selection + context menu 하향 전달 (state down / event up).
                    //   EditorCanvas 가 화면 layoutEngine 으로 fragment 기하를 질의하고
                    //   anchor 산출 + Popup 표시를 담당한다(신호 재-collect 0). 렌더 게이트
                    //   값([renderedTextContextMenuRequest], gated)을 전달한다 — element 메뉴와의
                    //   표출 상호배제(editor Spec §24.4 게이트 6번)가 이 인자 하나로 EditorCanvas 에 반영된다.
                    selection = selection,
                    composingRange = composingRange,
                    textContextMenuRequest = renderedTextContextMenuRequest,
                    textContextMenuActions = textContextMenuActions,
                    isTextContextMenuActionEnabled = textContextMenuActionEnabled,
                    // 잘라내기·붙여넣기·삭제는 문서를 바꾸므로 hub 실행 직후 IME buffer 를
                    //   초기화한다([onTextSelectionDispatched] 와 동형 관례) — 복사는 문서 불변이라
                    //   제외한다. 전체 선택도 문서는 불변이나 I-EE7 생산자 규율(전체 선택은 선택을
                    //   새로 세운다)에 따라 조합 상태가 stale 하지 않도록 직후 reset 대상이다(조건은
                    //   `action != Copy` — Copy 만 제외). hub([onTextContextMenuAction] 상위 val)는 imeCoordinator 선언
                    //   앞에 있어 본문에서 직접 캡처할 수 없으므로, 이 wrapper 가 유일한 결선
                    //   지점이다. 전체 선택은 선택 생산자(I-EE7)라 dispatch 직전 조합을 먼저
                    //   확정한다 — 메뉴가 떠 있는 동안 조합이 활성일 수 없다는 추론에 기대지 않고
                    //   결선으로 보증한다(editor Spec §24.7).
                    onTextContextMenuAction = { action ->
                        if (action == TextContextMenuAction.SelectAll) imeCoordinator.finalizeComposingIfActive()
                        onTextContextMenuAction(action)
                        if (action != TextContextMenuAction.Copy) imeCoordinator.resetBuffer()
                    },
                    onTextContextMenuDismiss = onTextContextMenuDismiss,
                    // IME 동기 훅 2개 — TextLongPress → SelectWordAt dispatch 직전/직후
                    //   (방향키 경로 onFinalizeComposing/onResetBuffer 와 동형).
                    onTextSelectionDispatching = { imeCoordinator.finalizeComposingIfActive() },
                    onTextSelectionDispatched = {
                        imeCoordinator.resetBuffer()
                        activateImeSession(ImeSessionTrigger.LONG_PRESS)
                    },
                    // 사이드바 ↔ 뷰포트 양방향 채널 결선 — 위 pageJumpRequest/currentPageId
                    //   state 를 하향/상향 각각 배선한다. 인덱스 산출은 여기서 하지 않는다(사상은
                    //   currentPageIndex 단일 위치, PageThumbnailPanel 호출부).
                    pageJumpRequest = pageJumpRequest,
                    onPageJumpHandled = { pageJumpRequest = null },
                    // Undo/Redo 되돌림 지점 노출(뷰포트 이동 + 강조) 결선 — 소진은
                    //   [EditorViewModel.onRevealHandled] 로 위임한다(ViewModel 소유 상태의
                    //   clear 는 ViewModel 자신의 메서드를 거친다 — 로컬 var 인 pageJumpRequest
                    //   와 달리 화면이 직접 null 대입하지 않는다).
                    revealRequest = revealRequest,
                    onRevealHandled = { editorViewModel.onRevealHandled() },
                    // 페이지 명령 뒤 화면 유지 — 요청 하향 · 소진 위임과 앵커 provider 상향 등록.
                    viewportHoldRequest = viewportHoldRequest,
                    onViewportHoldHandled = { editorViewModel.onViewportHoldHandled() },
                    onViewportAnchorProviderChanged = { viewportAnchorProvider = it },
                    onCurrentPageChanged = { currentPageId = it },
                    shapeRenderer = editorDependencies.shapeRenderer,
                    imageRenderer = editorDependencies.imageRenderer,
                    screenOriginalBitmaps = editorDependencies.screenOriginalBitmaps,
                    imeShrinkPx = imeShrinkPx,
                    // 뷰포트 앵커 재열기 복원 — 값·콜백 모두 이 화면은 만들지 않고 그대로
                    //   중계한다(recentColors/onRecentColorUsed 와 동형).
                    restoreAnchor = initialViewportAnchor,
                    onViewportAnchorCaptured = onViewportAnchorCaptured,
                    onDocumentColorSnapshotProviderChanged = { documentColorSnapshotProvider = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )

                // 우측: 툴바 패널
                // PageSettings 표시·적용 결선 — EditorViewModel.currentPageSettings 가 SSoT
                //   (사이드바 하이라이트 페이지의 소유 PermanentPage). 본 화면은 collect +
                //   중계만 한다. displayedPageSettings 는 반드시 컴포지션 동결 지역 val 이어야
                //   한다 — 위임 프로퍼티를 콜백 안에서 직독하면 호출 시점의 최신 값이 읽혀
                //   applyPageSettingsToCurrentPage 의 base 대조가 조립 세대와 어긋나 공허해진다.
                val displayedPageSettings = currentPageSettingsState.pageSettings
                val displayedOwnerPageId = currentPageSettingsState.ownerPageId
                ToolbarPanel(
                    modifier = Modifier
                        .width(240.dp)
                        .fillMaxHeight(),
                    formattingState = formattingState,
                    currentInputMode = inputMode,
                    // currentPenConfig state 결선.
                    //   penConfig hoist state 가 SSoT 다.
                    currentPenConfig = penConfig,

                    // 텍스트 서식 4 callback dispatch 결선 — 서식 토글 · 글자 크기 · 글자 색은 바꾼 필드
                    //   하나만 채운 TextFormatPatch 를 보낸다(선택 범위의 다른 서식 보존, ADR-0187).
                    //   세 서식 콜백은 applyToolbarTextFormat 단일 라우팅을 거친다.
                    onFormatToggled = { toggle, enabled ->
                        applyToolbarTextFormat(toggle.patch(enabled), imeCoordinator, editorViewModel::dispatch)
                    },
                    onFontSizeChanged = { fontSizePt ->
                        // 툴바 글자 크기는 pt 단위 (FontSizePresets) — TextFormatPatch.fontSize
                        // 는 half-points (Editor spec §4.3.2 정합) — FontSizePresets.toHalfPoints
                        // 로 변환.
                        applyToolbarTextFormat(
                            TextFormatPatch(fontSize = FontSizePresets.toHalfPoints(fontSizePt)),
                            imeCoordinator,
                            editorViewModel::dispatch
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
                        applyToolbarTextFormat(
                            TextFormatPatch(color = argbColor),
                            imeCoordinator,
                            editorViewModel::dispatch
                        )
                    },

                    // onPenConfigChanged state 결선.
                    //
                    //   DrawTab Section 1~4 의 PenType / 색상 / baseWidth toggle 시 state
                    //   갱신 → DrawTab UI 즉시 반영 + EditorInputLayer(stroke 경로) 의 startLiveStroke /
                    //   endLiveStroke 의 PenConfig 인자에 cascading 한다.
                    onPenConfigChanged = { newConfig ->
                        // 펜 설정 변경은 배치 모드를 취소한다(손글씨 도구로의 전환).
                        if (placementActive) imageViewModel.cancelPlacement()
                        val (resolvedConfig, updatedMemory) =
                            resolvePenConfigChange(penConfig, newConfig, penToolMemory)
                        penConfig = resolvedConfig
                        penToolMemory = updatedMemory
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "PenConfig changed: " +
                                    "penType=${resolvedConfig.penType}, color=${resolvedConfig.color}, " +
                                    "baseWidth=${resolvedConfig.baseWidth}"
                            )
                        }
                    },
                    // ====================================================================
                    // selectedShapeType / currentShapeStyle 인자 effective 값 cascading.
                    //
                    //   EditorScreen 의 effective 산출 변수 ([panelShapeType] /
                    //   [panelShapeStyle] — 선택 도형 collect State 의 파생 상태) 를 ToolbarPanel
                    //   호출 site 에 명시 인자로 cascading 한다. 도형 선택 중이면 패널이 선택
                    //   element 의 타입/스타일을 표시·편집하고 (채우기 섹션 노출도 element 의
                    //   shapeType.isClosed 기준), 비선택이면 다음-그리기 값으로 fallback 한다.
                    //   ELLIPSE / LINE / ARROW 도구 토글 시 InsertTab 의 selected 시각도
                    //   동일 경로로 반영된다 (비선택 시 fallback == 다음-그리기 도구 타입).
                    //   ToolbarPanel 시그니처의 default 값
                    //   (`= ShapeType.RECTANGLE` / `= ShapeStyle.DEFAULT`) 은 보존된다 — 본 EditorScreen
                    //   호출 site 만 명시 인자 cascading 하므로 ToolbarPanel 시그니처 변경은 없다
                    //   (backward compat 보존).
                    // ====================================================================
                    selectedShapeType = panelShapeType,
                    currentShapeStyle = panelShapeStyle,

                    // ====================================================================
                    // selectedImageStyle 인자 effective 값 cascading.
                    //
                    //   EditorScreen 의 derive 변수 ([panelImageStyle] —
                    //   선택 이미지 collect State 의 파생 상태) 를 ToolbarPanel 호출 site 에 명시
                    //   인자로 cascading 한다. non-null = Image 선택 중 (선택 element 의
                    //   style 이 패널 표시값 + with* builder base), null = Image 비선택.
                    //   ToolbarPanel 시그니처의 default 값 (`= null`) 은 명시 인자를
                    //   넘기지 않는 호출처(Preview · 테스트)를 위한 것이고, 본 EditorScreen
                    //   호출 site 는 항상 명시 인자를 cascading 한다.
                    // ====================================================================
                    selectedImageStyle = panelImageStyle,

                    // ====================================================================
                    // Shape + Image callback dispatch.
                    //
                    // - **onShapeTypeChanged**: [ShapeViewModel.setShapeType] state 갱신 +
                    //   `inputMode = InputMode.ShapeDrawing` 전환 결선. InsertTab Section 1 의
                    //   ShapeType toggle 시 본 callback 으로 ShapeViewModel state 갱신 + InputMode
                    //   전환 후 [EditorCanvas] 의 ShapeDrawing branch 가 활성화된다.
                    // - **onShapeStyleChanged**: 선택-element / 다음-그리기 의미론적 분기 hub.
                    //   [resolveShapeStyleTarget] 순수 helper 로 라우팅 대상을 판정한다 —
                    //   도형 선택 중이면 [ShapeViewModel.updateSelectedStyle] (ReplaceOverlay
                    //   단일 dispatch — 선택 element 의 style 교체), 아니면
                    //   [ShapeViewModel.setStyle] (다음-그리기 기본 스타일 — dispatch 0).
                    //   판정/표시값/builder base 는 모두 [selectedShapeElementState] 단일 collect
                    //   State 에서 파생된다 (동일-source 불변). Image 선택 중에는 패널이 Image
                    //   스타일 섹션으로 전환되어 Shape 스타일 emit 이 발생하지 않는다
                    //   (선택 도형 null 의 NEXT_DRAW 귀결은 방어 의미).
                    // - **onImageStyleChanged**: Image 선택-element 라우팅 hub.
                    //   [resolveImageStyleTarget] 순수 helper 로 라우팅 대상을 판정한다 —
                    //   Image 선택 중이면 [ImageViewModel.updateSelectedImageStyle]
                    //   (ReplaceOverlay 단일 dispatch — 선택 element 의 style 교체), 비선택이면
                    //   no-op drop (Image 는 다음-그리기 스타일 상태가 없어 NEXT_DRAW 등가물
                    //   부재 — 패널 게이트로 정상 도달 불가, emit↔deselect race 방어 분기).
                    //   판정/표시값/builder base 는 모두 [selectedImageElementState] 단일 collect
                    //   State 에서 파생된다 (동일-source 불변).
                    // - **onImageInsertRequested**:
                    //   [imagePickerLauncher.launch]("image/*") 호출 결선. SAF GetContent 가
                    //   image/* MIME filter 로 시스템 image picker 호출 → URI 결과 → 상단의
                    //   imagePickerLauncher callback 본문 → [ImageViewModel.prepareImagePlacement].
                    //
                    // ## InputMode 전환
                    // ShapeType 변경 시 자동으로 [InputMode.ShapeDrawing] 으로 전환하여, 사용자가
                    // InsertTab 에서 도형 선택 후 즉시 도형 그리기 mode 로 진입한다.
                    // 본 callback 은 inputMode state 갱신만 수행한다.
                    // ====================================================================
                    onShapeTypeChanged = { shapeType ->
                        // 도형 도구 선택은 배치 모드를 취소한다(도형 그리기로의 전환).
                        if (placementActive) imageViewModel.cancelPlacement()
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
                            deactivateImeSession(ImeSessionTrigger.SHAPE_TOOL)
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
                        // 판정 1회 바인딩 — State 는 접근마다 값을 읽으므로 composition 밖 콜백에서
                        //   이중 read 하면 when 분기와 DEBUG 로그가 별도 판정값을 가질 수 있다. 단일 val
                        //   바인딩이 invocation-로컬 단일 snapshot (판정-로그 일치) 을 보장한다.
                        val target = resolveShapeStyleTarget(selectedShapeElementState.value)
                        when (target) {
                            ShapeStyleTarget.SELECTED_ELEMENT ->
                                shapeViewModel.updateSelectedStyle(shapeStyle)
                            ShapeStyleTarget.NEXT_DRAW ->
                                shapeViewModel.setStyle(shapeStyle)
                        }
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "ShapeStyle changed: target=$target, " +
                                    "lineColor=${shapeStyle.lineStyle.color}, " +
                                    "lineWidth=${shapeStyle.lineStyle.width}"
                            )
                        }
                    },
                    onImageStyleChanged = { imageStyle ->
                        // 판정 1회 바인딩 — State 이중 read 방지 (onShapeStyleChanged 동형).
                        val target = resolveImageStyleTarget(selectedImageElementState.value)
                        when (target) {
                            ImageStyleTarget.SELECTED_ELEMENT ->
                                imageViewModel.updateSelectedImageStyle(imageStyle)
                            // 패널 게이트로 정상 도달 불가 — emit↔deselect race 방어.
                            ImageStyleTarget.NONE -> Unit
                        }
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "ImageStyle changed: target=$target, " +
                                    "border=${imageStyle.border}"
                            )
                        }
                    },
                    // ====================================================================
                    // crop 편집 진입/종료 cascading (INSERT 탭 crop 토글).
                    //
                    //   cropActive 는 선택 Image 의 `ElementTransformMode.isCropping` derive 값이다
                    //   (imageTransformMode 단일 collect). 토글 off→on 은 [ImageViewModel.beginImageCrop]
                    //   (CROPPING 진입, dispatch 0), on→off 는 [ImageViewModel.commitImageCrop] (single-commit-on-
                    //   exit — 세션 변경분을 단일 ReplaceOverlay 로 커밋). deselect / 타 element
                    //   select 종료는 ImageViewModel 의 select/deselect forward 가 커밋을 선행한다.
                    // ====================================================================
                    cropActive = imageTransformMode.isCropping,
                    onEnterCrop = { imageViewModel.beginImageCrop() },
                    onCommitCrop = { imageViewModel.commitImageCrop() },

                    onImageInsertRequested = {
                        imagePickerLauncher.launch("image/*")
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "Image picker launched (image/*)"
                            )
                        }
                    },

                    // 새 페이지 삽입 — 대상(하이라이트 페이지의 소유 PermanentPage chain 뒤)은 ViewModel 이
                    //   해상한다, 항상 활성. 삽입은 커서를 새 페이지로 옮기므로 화면은 커서 추종으로 따라간다.
                    onPageInsertRequested = {
                        editorViewModel.insertNewPageAfterCurrentPage()
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorScreen", "insertNewPageAfterCurrentPage dispatched")
                        }
                    },

                    // 페이지 삭제(파괴적 삭제) + 조건부 확인 게이팅.
                    //   tap 시점에 deletePageTarget(하이라이트 페이지 — VM 파생)을 스냅숏한다. 빈
                    //   페이지면 대화상자 없이 곧바로 그 페이지를 지우고, 파괴될 콘텐츠가 있으면
                    //   대화상자를 연다 — 확인은 같은 스냅숏의 pageId 로 지운다(아래 DeletePageConfirmDialog).
                    //   앵커는 page 앵커만 싣는다(text = null) — 화면은 삭제한 슬롯에 남는다.
                    onPageDeleteRequested = {
                        val target = editorViewModel.deletePageTarget.value
                        if (target == null) {
                            if (BuildConfig.DEBUG) {
                                Log.d("EditorScreen", "deletePage skipped: highlighted page unresolved")
                            }
                        } else if (target.contentEmpty) {
                            editorViewModel.deletePage(
                                target.pageId,
                                viewportAnchorProvider?.invoke()?.copy(text = null)
                            )
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    "EditorScreen",
                                    "deletePage dispatched (empty page, no confirm) page#=${target.pageNumber}"
                                )
                            }
                        } else {
                            pendingDeleteTarget = target
                        }
                    },
                    canDeleteCurrentPage = canDeleteCurrentPage,

                    // 겹침 층 순서 조정 (INSERT 탭 "순서" 섹션 — 주 진입점) — 활성 집합은
                    //   context menu 와 같은 병합값([selectedEnabledReorders]), dispatch 는 같은
                    //   hub([onSelectedElementReorder], 메뉴 경로의 dismiss 없이).
                    enabledReorders = selectedEnabledReorders,
                    onReorder = onSelectedElementReorder,

                    currentPageSettings = displayedPageSettings,
                    onPageSettingsChanged = { newPageSettings ->
                        editorViewModel.applyPageSettingsToCurrentPage(
                            basePageSettings = displayedPageSettings,
                            newPageSettings = newPageSettings,
                            viewportHold = viewportAnchorProvider?.invoke()
                        )
                    },
                    ownerPageId = displayedOwnerPageId,

                    // 여백 프리셋 명시 상태(의도 채널) cascading.
                    //   selectedMarginPreset hoist state 가 SSoT 다. 드롭다운 선택은
                    //   상태 갱신만 수행하고(dispatch 와 독립), CUSTOM 을 포함한 모든
                    //   선택에서 발화한다.
                    selectedMarginPreset = selectedMarginPreset,
                    onMarginPresetSelected = { preset -> selectedMarginPreset = preset },

                    //   fingerAsPenEnabled / callback cascading.
                    //   ToolbarPanel → DrawTab Section 0 Switch 결선 path. EditorScreen 의
                    //   rememberSaveable state 가 SSoT 다 (process death /
                    //   configuration change 회복).
                    fingerAsPenEnabled = fingerAsPenEnabled,
                    onFingerAsPenEnabledChanged = { enabled ->
                        // 손가락-펜 전환은 배치 모드를 취소한다(손가락 입력의 뜻이 바뀐다).
                        if (placementActive) imageViewModel.cancelPlacement()
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "fingerAsPenEnabled toggled: " +
                                    "old=$fingerAsPenEnabled → new=$enabled"
                            )
                        }
                        fingerAsPenEnabled = enabled
                    },

                    // 편집형 양보(claim) 신호 수신 — LayoutTab 사용자 정의 여백 mm 필드가 4홉으로
                    //   상향한 claim, 색상 팔레트 모달 창이 컴포지션 수명으로 쥐는 claim 을
                    //   SSoT([editableFocusClaimState])에 반영한다.
                    onFocusClaimChanged = editableFocusClaimState::onClaimChanged,

                    // 툴바 탭 전환 — 실제 인덱스 전이에서만 호출된다(ToolbarPanel.selectTab).
                    //   다른 편집 대상으로 옮겨가는 신호(모드 전환·element 선택 전이·element 메뉴
                    //   성립)와 같은 부류라 활성 텍스트 selection 을 함께 소거한다.
                    onTabSelected = {
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "selLifecycle trigger=tab inputMode=${inputMode.displayName()} " +
                                    "collapsedBefore=${selection.isCollapsed}"
                            )
                        }
                        editorViewModel.collapseSelectionIfActive()
                    },

                    // 팔레트 최근 사용 색 — 호스트가 관찰한 앱 전역 목록과 기록 콜백을 HOME·DRAW·
                    //   INSERT 팔레트까지 그대로 관통한다(기록은 편집 명령이 아니다).
                    recentColors = recentColors,
                    onRecentColorUsed = onRecentColorUsed,
                    // 스포이드 그림 provider — 편집 캔버스가 등록한 것을 팔레트까지 그대로 관통한다.
                    documentColorSnapshotProvider = documentColorSnapshotProvider,
                )
            }

            // 페이지 삭제 확인 다이얼로그 (조건부 확인 — 참고: editor Spec §8.7.7) —
            //   pendingDeleteTarget 이 있는 동안만 표시된다. 문면 번호와 확인 시 지우는 페이지가 같은
            //   tap 시점 스냅숏에서 나온다. 확인 시 deletePage + 닫기, 취소/외부 클릭 시 닫기만.
            pendingDeleteTarget?.let { target ->
                DeletePageConfirmDialog(
                    targetPageNumber = target.pageNumber,
                    onConfirm = {
                        editorViewModel.deletePage(
                            target.pageId,
                            viewportAnchorProvider?.invoke()?.copy(text = null)
                        )
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "EditorScreen",
                                "deletePage dispatched (confirmed via dialog) page#=${target.pageNumber}"
                            )
                        }
                        pendingDeleteTarget = null
                    },
                    onDismiss = { pendingDeleteTarget = null }
                )
            }

            // ============================================================================
            // invisible BasicTextField 결선
            //
            // - invisible BasicTextField + imeFocusRequester 결선. imeFocusRequester 는 호스트가
            //   만든 진입 홀더([EditorFocusEntry])의 FocusRequester 로, 이 필드가 편집 화면의 IME
            //   기본 focus 소유자다.
            // - Modifier.size(1.dp).alpha(0f) 으로 화면 비표시. 1 dp 의 measurable bounds 가
            //   Compose IME 활성화를 보장한다.
            // - value/onValueChange 가 [imeCoordinator] 의 buffer 로 위임된다 —
            //   [ImeInputCoordinator.onImeValueChange] 가 diff 산출 + EditorCommand dispatch +
            //   composing 상태 통지 + buffer 갱신을 전담한다.
            //
            // ## focus 소유자 + 재획득
            // 본 BasicTextField 가 IME 기본 focus 소유자다. EditorScreen hoist 의
            // `LaunchedEffect(Unit)` 가 first composition 에 focus 를 점유하고, `.onFocusChanged` →
            // `imeHasFocus` state → [ImeFocusReclaimEffect] 가 편집형 양보(claim) 보유자가 없는 한
            // transient focus 상실 시 자동 재요청으로 회복한다 (조상 Box onPreviewKeyEvent 가
            // 발화하려면 항상 focus 를 쥔 자손이 있어야 한다). 세션 활성 전이 effect
            // (`LaunchedEffect(imeSessionActive)`, editor Spec §18.3)가 활성이 composition 에
            // 반영된 뒤 이 필드의 focus 를 요청한다(tap·long-press 공통, 이미 Active 인 전이는
            // 무발화). tap 시 onTapDispatched 는 keyboardController?.show() 로 soft keyboard 를
            // 표출한다 — 세션 재활성화 자체는 readOnly 해제만으로 프레임워크가 열고, show() 는
            // IME 인셋 하강 에지를 관측하지 못하는 기기의 표출 폴백이다. 재획득은 다음 프레임에 도는
            // effect 라, 그 사이의 빈 focus 는 호스트의 진입 리다이렉트([editorFocusEntryRedirect] —
            // 같은 판정식)가 맡는다: 하드웨어 키로 터치 모드를 벗어난 뒤 편집형 필드가 focus 를 비우면
            // Android 의 새 focus 배정이 이 필드로 동기에 온다(앱 바 버튼이 아니라).
            //
            // ## IME 세션
            // readOnly = !imeSessionActive(editor Spec §18.8) — 세션 비활성 중에는 focus 를 쥔 채로도 편집
            // 불가(foundation 1.7.3 editable 게이트, K8/K9)가 되어 소프트 키보드 자동 표출을
            // 막는다. 4 인자 미지정 계약·EditorInfo 계약은 세션 활성 중에는 불변이다.
            // ============================================================================
            BasicTextField(
                value = imeCoordinator.bufferValue,
                onValueChange = { newValue ->
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            "EditorScreen",
                            "selLifecycle ime value len=${newValue.text.length} " +
                                "composing=${newValue.composition != null}"
                        )
                    }
                    imeCoordinator.onImeValueChange(newValue)
                },
                readOnly = !imeSessionActive,
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f)
                    .focusRequester(imeFocusRequester)
                    // IME 기본 focus 소유자 조건부 재획득 결선.
                    //   focusState.isFocused → imeHasFocus state 갱신 → [ImeFocusReclaimEffect] 가
                    //   [shouldReclaimImeFocus] 판정으로 조건부 재획득 path 를 트리거한다.
                    .onFocusChanged { focusState ->
                        imeHasFocus = focusState.isFocused
                    }
            )
        }
    }
}

// ====================================================================================
// helper — formattingState derive (선택 범위 요약 · 커서 서식)
// ====================================================================================

/**
 * HOME 툴바의 서식 표시 상태 산출 (editor Spec §11.4, ADR-0187).
 *
 * EditorScreen Composable 이 `remember(document, cursor, selection, pendingFormat)` 로 부르는
 * 순수 함수다 — EditorViewModel 에 별도 StateFlow 를 두지 않는다. 단위 테스트가 Compose 밖에서
 * 산출을 재도록 `internal` 이다.
 *
 * # 선택이 있을 때 — 선택 범위 요약
 * [selection] 이 비-collapsed 이고 [SelectionFormat.summarize] 가 요약을 내면, 선택 방향과
 * 무관하게 범위 안 보이는 글자들의 서식을 표시한다:
 * - 굵게 · 기울임 · 밑줄 · 취소선 — 범위 전체가 그 속성일 때만 켜짐(섞이면 꺼짐 — 누르면 범위
 *   전체를 켠다)
 * - 글자 크기 — 섞이면 `null`(빈 칸)
 * - 글자 색 — 섞이면 `null`("정해진 색 없음"), 사용자 지정 편집 시작값은 범위 첫 보이는 글자 색
 *
 * 대기 서식은 얹지 않는다 — 비-collapsed 선택을 만드는 명령이 대기 서식을 이미 해제한다.
 *
 * # 그 밖 — 커서 서식
 * collapsed 이거나 요약이 `null`(선택 끝점 미해상)이면 커서 위치 서식이다:
 * 1. cursor.paragraphId 의 Paragraph 검색 — 미발견이면 [TextFormat.DOCUMENT_DEFAULT] 기준.
 * 2. cursor.charOffset 위치의 Run — [Paragraph.findRunAtOffset](경계에서는 직전 Run). 미발견
 *    (Run 이 없는 문단)이면 [TextFormat.DOCUMENT_DEFAULT] 기준이되 정렬은 그 문단 값.
 * 3. [pendingFormat] 이 non-null 이면 그 base 에 patch 를 얹는다 — collapsed 서식 토글이
 *    입력 전에도 툴바에 바로 보인다.
 *
 * 정렬은 어느 경우든 커서 문단의 값이다(문단을 못 찾으면 기본값).
 *
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor].
 * @param selection 현재 [Selection].
 * @param pendingFormat collapsed-selection 서식 토글의 transient patch. null 이면 overlay 없음.
 * @return 표시 상태.
 */
internal fun deriveFormattingViewState(
    document: Document,
    cursor: Cursor,
    selection: Selection,
    pendingFormat: TextFormatPatch?
): FormattingViewState {
    val paragraph = document.findParagraph(cursor.paragraphId)
    val alignment = paragraph?.format?.alignment ?: TextAlignment.LEFT

    SelectionFormat.summarize(document, selection)?.let { summary ->
        return FormattingViewState(
            isBold = summary.bold == true,
            isItalic = summary.italic == true,
            isUnderline = summary.underline == true,
            isStrikethrough = summary.strikethrough == true,
            fontSize = summary.fontSize?.let(FontSizePresets::fromHalfPoints),
            color = summary.color,
            customStartColor = summary.color ?: summary.leading.color,
            currentAlignment = alignment
        )
    }

    val base = paragraph?.findRunAtOffset(cursor.charOffset)?.format ?: TextFormat.DOCUMENT_DEFAULT
    val format = pendingFormat?.applyTo(base) ?: base
    return FormattingViewState(
        isBold = format.bold,
        isItalic = format.italic,
        isUnderline = format.underline,
        isStrikethrough = format.strikethrough,
        fontSize = FontSizePresets.fromHalfPoints(format.fontSize),
        color = format.color,
        customStartColor = format.color,
        currentAlignment = alignment
    )
}

// ====================================================================================
// helper — outcome 알림 문구 산출
// ====================================================================================

/**
 * [ExecutionOutcome] → 사용자 알림 문구.
 *
 * Snackbar 표시 문구 산출의 SSoT — [EditorScreen] 의 `lastOutcome` LaunchedEffect 가 소비한다.
 * 순수 함수로 분리되어 Compose 호스팅 없이 문구 산출 자체를 단위 테스트로 봉인할 수 있다.
 *
 * `when` 이 sealed 계층 전 arm 을 열거하므로, 새 [ExecutionOutcome] 멤버가 추가되면 컴파일이
 * 여기서 멈춘다 — "무음으로 새는 실패 outcome" 이 구조적으로 성립하지 않는다.
 *
 * [ExecutionOutcome.SplitFailed]/[ExecutionOutcome.MergeFailed] arm 은 UI 진입점이 없어
 * 사용자 조작으로는 도달하지 않는다 — exhaustive when 컴파일 강제로 sealed outcome 계약이
 * 존치하는 동안 이 arm 도 함께 존치가 필연이다. 도달 불가는 문구 산출 로직의 결함이 아니라
 * 진입점 부재의 귀결이며, 명령 계약을 직접 dispatch 하는 경로(테스트 등)로는 여전히 발화한다.
 *
 * @param outcome 최근 착지한 [ExecutionOutcome]. `null` 은 착지 이력 없음(초기 상태).
 * @return 사용자에게 보일 알림 문구. `null` 이면 알림 불필요 — 성공/무해 outcome 이거나
 *   `outcome` 자체가 `null` 인 경우다(무음).
 */
internal fun editorOutcomeMessage(outcome: ExecutionOutcome?): String? = when (outcome) {
    is ExecutionOutcome.PromotionFailed ->
        "페이지 격상 실패: ${outcome.cause.message ?: outcome.cause::class.simpleName}"
    is ExecutionOutcome.SplitFailed ->
        "페이지 나누기 실패: ${outcome.cause.message ?: outcome.cause::class.simpleName}"
    is ExecutionOutcome.MergeFailed ->
        "페이지 합치기 실패: ${outcome.cause.message ?: outcome.cause::class.simpleName}"
    is ExecutionOutcome.DeletePageFailed ->
        "페이지 삭제 실패: ${outcome.cause.message ?: outcome.cause::class.simpleName}"
    is ExecutionOutcome.OverlayAdded -> when (val added = outcome.result) {
        is OverlayAddResult.PromotionFailed ->
            "손글씨/도형 추가 실패: ${added.cause.message ?: added.cause::class.simpleName}"
        OverlayAddResult.AddedToPermanent,
        is OverlayAddResult.PromotedAndAdded -> null
    }
    ExecutionOutcome.Success, is ExecutionOutcome.BackspaceNoOp,
    is ExecutionOutcome.NoOp,
    ExecutionOutcome.WordSelected, ExecutionOutcome.WordAbsentCaretPlaced,
    is ExecutionOutcome.TextUnitSelected, is ExecutionOutcome.TextUnitAbsentCaretPlaced, null -> null
}

// ====================================================================================
// helper — IME 기본 focus 소유자 재획득(reclaim) 판정 + 편집형 양보(claim) 집계
// ====================================================================================

/**
 * IME 기본 focus 소유자(invisible BasicTextField)가 focus 를 재획득(reclaim)해야 하는가.
 *
 * 편집형 필드(양보 claim 보유자)가 focus 를 쥐고 있는 동안은 재요청을 억제한다 —
 * `editableFocusClaims == 0` 이 아니면 편집형 보유자가 있다는 뜻이므로 재요청하지 않는다.
 * 앵커는 focus 를 얻지 않는다(editor Spec §18.9); IconButton·Tab traversal 등 그 밖의
 * 비편집 위젯은 claim 을 걸지 않으므로 즉시 회수된다(억제는 편집형 claim 보유 구간에 한정된다).
 *
 * @param imeHasFocus IME 기본 focus 소유자의 현재 focus 보유 여부.
 * @param editableFocusClaims 편집형 필드의 양보 claim 카운터. 0 이 아니면 재요청을 억제한다.
 */
internal fun shouldReclaimImeFocus(imeHasFocus: Boolean, editableFocusClaims: Int): Boolean =
    !imeHasFocus && editableFocusClaims == 0

/**
 * 키를 편집형 보유자(양보 claim 을 쥔 필드)에게 통과시켜야 하는가.
 *
 * IME 기본 focus 소유자가 focus 를 쥐면 claim 잔존과 무관하게 false 다 — claim 이 stale 로
 * 남은 채 IME 필드가 focus 를 되찾은 조합에서 전 키가 invisible BasicTextField 의
 * InputConnection·내장 KeyMapping 으로 새는 것을 방지한다.
 *
 * @param editableFocusClaims 편집형 필드의 양보 claim 카운터.
 * @param imeHasFocus IME 기본 focus 소유자의 현재 focus 보유 여부.
 */
internal fun isEditableFieldFocused(editableFocusClaims: Int, imeHasFocus: Boolean): Boolean =
    editableFocusClaims > 0 && !imeHasFocus

/**
 * IME 기본 focus 소유자(invisible BasicTextField)의 조건부 재획득(reclaim) 결선.
 *
 * 판정은 [shouldReclaimImeFocus] 가 단독 소유한다 — 본 결선은 원시 입력만 받아 위임하므로
 * 하네스가 판정식을 대신 공급할 수 없다. 합성된 단일 상태([shouldReclaim])로
 * [LaunchedEffect] 를 재기동해, 두 원천 상태([imeHasFocus]·[editableFocusClaims])가 같은
 * 프레임 안에서 함께 바뀌어도 과도 상태에 발화하는 race 를 구조적으로 배제한다.
 *
 * @param imeHasFocus IME 기본 focus 소유자의 현재 focus 보유 여부.
 * @param editableFocusClaims 편집형 필드의 양보 claim 카운터.
 * @param imeFocusRequester IME 기본 focus 소유자 전용 [FocusRequester].
 */
@Composable
internal fun ImeFocusReclaimEffect(
    imeHasFocus: Boolean,
    editableFocusClaims: Int,
    imeFocusRequester: FocusRequester,
) {
    val shouldReclaim = shouldReclaimImeFocus(imeHasFocus, editableFocusClaims)
    LaunchedEffect(shouldReclaim) {
        if (shouldReclaim) imeFocusRequester.requestFocus()
    }
}

/**
 * IME composing 중 composition 이탈 시 열린 Undo group 을 종결하는 결선.
 *
 * composition 이탈(popBackStack · 매니페스트 `configChanges` 미선언 구성 변경으로 인한 Activity
 * 재생성)은 Compose IME 세션을 닫지만 [ImeInputCoordinator] 에는 마지막 composition 상태가 남고,
 * 생존한 ViewModel 의 Undo group 은 열린 채 잔존해 이후 편집이 undo 항목 없이 흡수된다. 본 결선은
 * dispose 시 [ImeInputCoordinator.finalizeComposingIfActive] 만 호출한다 — composition 이 없으면
 * no-op 이고, 있으면 text 를 보존한 채 composition 을 닫아 `notifyComposing(false)` 를 발화시킨다.
 * dispatch·buffer reset 은 하지 않는다(dispose 시 추가 mutation 0).
 *
 * key 는 [imeCoordinator] 다 — 인스턴스가 교체되면 구 인스턴스를 먼저 종결한다.
 */
@Composable
internal fun ComposingFinalizeOnDisposeEffect(imeCoordinator: ImeInputCoordinator) {
    DisposableEffect(imeCoordinator) {
        onDispose { imeCoordinator.finalizeComposingIfActive() }
    }
}

// ====================================================================================
// helper — 조상 Box.onPreviewKeyEvent 결선 본문 (focus-aware pass-through SSoT)
// ====================================================================================

/**
 * 조상 Box.onPreviewKeyEvent 결선 본문 — 부수효과가 전부 콜백 인자로 노출되는 production 소유
 * 순수 함수.
 *
 * IME 세션이 비활성이고 [editableFieldFocused] 도 false 인 KeyDown 은 조상 Box 의 선행 블록
 * ([resolveInactiveSessionKeyDisposition], editor Spec §18.8)이 이 함수보다 먼저 판정해
 * 커서 의존 키(Handle/Clipboard/Cut/Copy/Paste/SelectAll)를 이 함수에 도달하기 전에 이미
 * 소비(consume)한다 — 이 함수는 그 필터를 통과한 나머지(위임 5종 + 세션 활성 + 편집형 필드
 * focus)만 받으므로 세션 상태 자체는 인자로 받지 않는다.
 *
 * [editableFieldFocused] 가 true 면(편집형 양보 claim 보유자가 IME 기본 focus 소유자 대신
 * focus 를 쥔 상태 — [isEditableFieldFocused]) **전 키를 pass-through**한다: [onCommand] /
 * [onFinalizeComposing] / [onResetBuffer] / [onPageNavigate] / [onClipboardAction] 어느 콜백도
 * 호출되지 않고(부수효과 0) `false` 를 반환해 focus 를 쥔 편집형 필드 자신의 InputConnection·내장
 * KeyMapping 이 편집을 처리하게 한다. false 면 현행 문서 편집 라우팅을 그대로 수행한다 —
 * composing commit guard (navigation/control 키 입력 시 composing 강제 commit) → Ctrl 조합
 * ([resolveCtrlShortcut] — Ctrl+Z/Y 는 Undo/Redo, Ctrl+X/C/V 는 클립보드 잘라내기/복사/붙여넣기,
 * Ctrl+A 는 전체 선택(editor Spec §24.8), Ctrl+Home/End 는 페이지 전환, 그 외는 no-op
 * swallow) → bare-key 라우팅([resolveBareKeyRoute] —
 * 방향키/Home/End 는 shift 여부로 MoveCursor/ExtendSelection, Backspace/Delete/Enter 는
 * dispatch+consume, `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키는 클립보드 위임, Page Up/Down 은
 * 페이지 전환, 문자 키는 focus 자손 BasicTextField 로 위임). 페이지 전환은 뷰포트 전용 조작이라
 * (참고: editor Spec §9.4) [onPageNavigate] 발화 시 [onFinalizeComposing]/[onResetBuffer] 는 호출하지 않는다(문서
 * 불변 조작 — bare Page Up/Down 은 [navigationOrControlKeys] 무조건 원소가 아니고, Ctrl+Home/End
 * 는 Ctrl 눌림 상태라 bare 전용 집합([bareOnlyComposingGuardKeys]) 조건도 만족하지 않아 composing
 * guard 두 조건 어느 쪽에도 걸리지 않는다). 클립보드 액션(Cut/Copy/Paste)은 [runClipboardAction]
 * 이 직접 finalize/reset 을 수행한다(Copy 는 문서 불변이라 둘 다 건너뛴다).
 *
 * @param keyEvent 조상 Box 가 수신한 원시 [KeyEvent].
 * @param editableFieldFocused 편집형 양보 claim 보유자가 focus 를 쥔 상태인가.
 * @param transformActive element 조작 drag 진행 중 여부 (Ctrl 단축키 게이트 — [resolveCtrlShortcut]).
 * @param onCommand [EditorCommand] dispatch 콜백.
 * @param onFinalizeComposing composing buffer 강제 commit 콜백.
 * @param onResetBuffer composing buffer reset 콜백.
 * @param onPageNavigate 뷰포트 전용 페이지 전환 콜백(Page Up/Down·Ctrl+Home/End) — command 를
 *   생성하지 않는다. 기본값 없는 필수 인자다 — no-op 기본값은 결선 누락을 침묵시킨다.
 * @param onClipboardAction Ctrl+X/C/V 및 `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키로 산출된
 *   [ClipboardAction] 을 host 로 위임하는 콜백. 기본값 없는 필수 인자다.
 * @return 이 결선이 키를 소비했는가 (`true` = consume, `false` = pass-through).
 */
internal fun handleEditorPreviewKey(
    keyEvent: KeyEvent,
    editableFieldFocused: Boolean,
    transformActive: Boolean,
    onCommand: (EditorCommand) -> Unit,
    onFinalizeComposing: () -> Unit,
    onResetBuffer: () -> Unit,
    onPageNavigate: (PageNavRequest) -> Unit,
    onClipboardAction: (ClipboardAction) -> Unit,
): Boolean {
    if (keyEvent.type != KeyEventType.KeyDown) return false

    // Composing commit guard — 편집형 양보 claim 보유자가 focus 를 쥔 상태에서는 건너뛴다
    //   (문서 편집 상태가 아니므로 문서 composing buffer 를 건드릴 이유가 없다 — 부수효과 0
    //   원칙). composing 중 MoveCursor 가 EditorEngine 커서를 이동시키면, 이후 IME 의 composing
    //   갱신이 ImeTextDiff.Replace(커서 앞 대체)를 산출할 때 composing buffer 가 아닌 다른
    //   char 를 대체하여 데이터 손상이 발생할 수 있다. bare Home/End 는 두 번째 조건
    //   ([bareOnlyComposingGuardKeys])으로만 확정한다 — Ctrl+Home/End(뷰포트 페이지 전환)는
    //   조합을 건드리지 않는다(Home/End 는 8 원소 [navigationOrControlKeys] 에 들지 않는다).
    if (!editableFieldFocused &&
        (
            keyEvent.key in navigationOrControlKeys ||
                (!keyEvent.isCtrlPressed && keyEvent.key in bareOnlyComposingGuardKeys)
            )
    ) {
        onFinalizeComposing()
    }

    if (keyEvent.isCtrlPressed) {
        return when (
            resolveCtrlShortcut(
                key = keyEvent.key,
                shiftPressed = keyEvent.isShiftPressed,
                transformActive = transformActive,
                isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0,
                editableFieldFocused = editableFieldFocused,
            )
        ) {
            CtrlShortcutAction.Undo -> {
                onFinalizeComposing()
                onCommand(EditorCommand.Undo)
                onResetBuffer()
                true
            }
            CtrlShortcutAction.Redo -> {
                onFinalizeComposing()
                onCommand(EditorCommand.Redo)
                onResetBuffer()
                true
            }
            CtrlShortcutAction.Cut ->
                runClipboardAction(ClipboardAction.Cut, onFinalizeComposing, onClipboardAction, onResetBuffer)
            CtrlShortcutAction.Copy ->
                runClipboardAction(ClipboardAction.Copy, onFinalizeComposing, onClipboardAction, onResetBuffer)
            CtrlShortcutAction.Paste ->
                runClipboardAction(ClipboardAction.Paste, onFinalizeComposing, onClipboardAction, onResetBuffer)
            // Ctrl+A — 전체 선택(editor Spec §24.8). 선택 생산자(I-EE7)라 Undo/Redo 와 동형인
            //   직전 finalize · 직후 reset 규율을 여기서 직접 수행한다.
            CtrlShortcutAction.SelectAll -> {
                onFinalizeComposing()
                onCommand(EditorCommand.SelectPageText)
                onResetBuffer()
                true
            }
            // Ctrl+Home/End — 뷰포트 전용 페이지 전환(command 비생성). onFinalizeComposing/
            //   onResetBuffer 미호출(문서 불변 조작).
            CtrlShortcutAction.JumpFirstPage -> {
                onPageNavigate(PageNavRequest.FIRST_PAGE)
                true
            }
            CtrlShortcutAction.JumpLastPage -> {
                onPageNavigate(PageNavRequest.LAST_PAGE)
                true
            }
            // Undo/Redo/Cut/Copy/Paste/SelectAll/JumpFirstPage/JumpLastPage 로 귀착하지 않는
            //   문서 편집 상태의 모든 Ctrl 조합 — 소비만(no-op swallow).
            CtrlShortcutAction.Consume -> true
            // 편집형 양보 claim 보유자가 focus 를 쥔 상태 — 부수효과 0 으로 pass-through.
            CtrlShortcutAction.PassThrough -> false
        }
    }

    // bare-key 라우팅 판정 SSoT — 결정(consume) + command 매핑을 [resolveBareKeyRoute] 가 함께
    //   반환하고, 본 when-block 은 재사상 없이 그대로 dispatch / consume 한다.
    return when (
        val route = resolveBareKeyRoute(
            keyEvent.key,
            keyEvent.utf16CodePoint,
            editableFieldFocused,
            shiftPressed = keyEvent.isShiftPressed,
        )
    ) {
        is BareKeyRoute.Handle -> {
            onCommand(route.command)
            onResetBuffer()
            true
        }
        // Page Up/Down — 뷰포트 전용 페이지 전환(command 비생성). onResetBuffer 미호출
        //   (문서 불변 조작).
        is BareKeyRoute.PageNavigate -> {
            onPageNavigate(route.request)
            true
        }
        // Key.Cut/Key.Copy/Key.Paste 전용 키 — Ctrl 조합과 동일한 클립보드 실행 경로(DRY).
        is BareKeyRoute.Clipboard ->
            runClipboardAction(route.action, onFinalizeComposing, onClipboardAction, onResetBuffer)
        // 문자 키(편집형 미focus) 또는 편집형 양보 claim 보유자 focus 중 전 키 — 조상 Box 미소비.
        //   focus 를 쥔 자손의 InputConnection/내장 KeyMapping 으로 위임된다.
        BareKeyRoute.PassThrough -> false
    }
}

/**
 * 클립보드 액션([ClipboardAction.Cut]/[ClipboardAction.Copy]/[ClipboardAction.Paste]) 공용
 * 실행부 — Ctrl+X/C/V 분기와 [BareKeyRoute.Clipboard] 분기가 함께 호출한다(DRY).
 *
 * [action] 이 [ClipboardAction.Copy] 가 아니면 dispatch 직전 [onFinalizeComposing], 직후
 * [onResetBuffer] 를 호출한다 — Undo/Redo 선례와 동형인 선택 생산자·문서 변이 규율이다. Copy 는
 * 문서를 바꾸지 않으므로 finalize/reset 어느 쪽도 호출하지 않는다 — finalize 를 걸면 복사의
 * 부수효과로 조합이 commit 되는 문서 변경이 생긴다. 항상 소비(true)한다.
 */
private fun runClipboardAction(
    action: ClipboardAction,
    onFinalizeComposing: () -> Unit,
    onClipboardAction: (ClipboardAction) -> Unit,
    onResetBuffer: () -> Unit,
): Boolean {
    if (action != ClipboardAction.Copy) onFinalizeComposing()
    onClipboardAction(action)
    if (action != ClipboardAction.Copy) onResetBuffer()
    return true
}

// ====================================================================================
// helper — bare-key 라우팅 판정 (조상 Box.onPreviewKeyEvent SSoT)
// ====================================================================================

/**
 * 뷰포트 전용 페이지 전환 요청 — [EditorCommand] 를 생성하지 않는다(ADR-0012
 * 비관여). [BareKeyRoute.PageNavigate] / [CtrlShortcutAction.JumpFirstPage] /
 * [CtrlShortcutAction.JumpLastPage] 가 산출해 EditorScreen 의 `navigatePage` 결선(사이드바
 * 페이지 이동과 동일 채널 재사용)으로 소비된다. 사이드바 점프와 배치 정책·clamp 를 완전 공용한다.
 */
internal enum class PageNavRequest { PREVIOUS_PAGE, NEXT_PAGE, FIRST_PAGE, LAST_PAGE }

/**
 * 클립보드 조작 어휘(editor Spec §24.4) — Ctrl+X/C/V 와 `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키가 공통으로
 * 산출한다. [BareKeyRoute.Clipboard] / [CtrlShortcutAction.Cut] / [CtrlShortcutAction.Copy] /
 * [CtrlShortcutAction.Paste] 가 이 값으로 귀착하고, `EditorScreen` 은 `onClipboardAction` 콜백에서
 * host 콜백(`onCutAction`/`onCopyAction`/`onPasteAction`)으로 위임한다.
 */
internal enum class ClipboardAction { Cut, Copy, Paste }

/**
 * IME 세션 전이 로그 앵커(editor Spec §18.8) — `activateImeSession`/`deactivateImeSession` 이
 * 실제 전이 시에만 찍는 DEBUG 로그의 trigger 라벨이다. 진입은 초기값이 이미 비활성이라 전이가
 * 없으므로 `ENTRY` 값을 두지 않는다. `EDITABLE_FIELD_CLAIM` 은 선택을 접지 않는 유일한
 * 트리거다 — 그 선택은 claim 해제 관측이 대신 접는다. 소프트 키보드 하강 시작 에지도
 * [keyboardDismissEdgePreservesSelection] 이 양보(claim)가 걸려 있다고 판정하면 이 트리거를
 * 골라 선택을 보존한다(하강 자체는 claim 유무와 무관하게 언제나 세션을 끝낸다).
 */
private enum class ImeSessionTrigger {
    TAP,
    LONG_PRESS,
    SHAPE_TOOL,
    STROKE_RELEASE,
    ERASER_RELEASE,
    ELEMENT_RELEASE,
    TAP_OUTSIDE_PAGE,
    KEYBOARD_DISMISSED,
    APP_PAUSE,
    EDITABLE_FIELD_CLAIM,
}

/**
 * bare-key(Ctrl 미눌림) 라우팅 판정 결과.
 *
 * [resolveBareKeyRoute] 가 산출하며, 조상 Box.onPreviewKeyEvent when-block 은 이 결과를
 * **재사상 없이** 그대로 사용하여 dispatch / consume 한다 — 라우팅 결정(consume)과 command 매핑을
 * 단일 소유(SSoT)한다.
 */
internal sealed interface BareKeyRoute {
    /**
     * bare 방향키 / Home / End / Backspace / Delete / Enter — [command] 를 dispatch 하고 조상
     * Box 에서 소비(consume=true)한다. focus 자손 BasicTextField 의 InputConnection 도달 0.
     * 방향키/Home/End 는 shift 눌림 여부에 따라 [EditorCommand.MoveCursor] 또는
     * [EditorCommand.ExtendSelection] 으로 갈린다(참고: editor Spec §9.4·§23.5 — [resolveBareKeyRoute] 참조).
     */
    data class Handle(val command: EditorCommand) : BareKeyRoute

    /**
     * bare Page Up/Down — 뷰포트 전용 페이지 전환 [request] 를 소비(consume=true)한다.
     * command 를 생성하지 않으며(ADR-0012 비관여), focus 자손 BasicTextField 의 InputConnection
     * 도달 0.
     */
    data class PageNavigate(val request: PageNavRequest) : BareKeyRoute

    /**
     * `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키(Android `KEYCODE_CUT`/`KEYCODE_COPY`/
     * `KEYCODE_PASTE`) — 문자 입력이 아니므로 [PassThrough] 의 IME 위임 원칙과 충돌하지 않는다.
     * [action] 을 [runClipboardAction] 이 host 콜백으로 위임한다.
     */
    data class Clipboard(val action: ClipboardAction) : BareKeyRoute

    /**
     * **소비하지 않는다**(consume=false) — 위임처는 현재 focus 를 쥔 편집 주체다. 문서 편집
     * 상태(편집형 미focus)의 문자 키는 focus 자손 invisible BasicTextField 의 InputConnection
     * 으로 위임되어 한글 IME 조합/commit 및 라틴/숫자/기호 입력이 onValueChange path 로
     * 흡수된다(문자 InsertText 의 단일 경로, SSoT). 편집형 양보 claim 보유자가 focus 를 쥔
     * 상태([isEditableFieldFocused])의 **전 키**도 같은 변이로 그 필드에 위임된다.
     */
    data object PassThrough : BareKeyRoute
}

/**
 * bare-key(Ctrl 미눌림) 라우팅 판정.
 *
 * [editableFieldFocused] 가 true 면(편집형 양보 claim 보유자가 focus 를 쥔 상태) **전 키**를
 * [BareKeyRoute.PassThrough] 한다. false 면(문서 편집 상태) 방향키/Home/End 는 [shiftPressed] 에
 * 따라 [EditorCommand.MoveCursor](false) 또는 [EditorCommand.ExtendSelection](true, 참고: editor Spec §9.4·§23.5 — 같은
 * [CursorTarget.Direction])으로 [BareKeyRoute.Handle], Backspace/Delete/Enter 는 shift 무관
 * [BareKeyRoute.Handle], Page Up/Down 은 [BareKeyRoute.PageNavigate](참고: editor Spec §9.4 — 뷰포트 전용
 * 페이지 전환, command 비생성), `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키는
 * [BareKeyRoute.Clipboard](editor Spec §24.4 · 참고: §9.4), 그 외 모든 키(문자 포함)는 [BareKeyRoute.PassThrough] 다 — 문자
 * 키는 codePoint 값과 무관하게 항상 위임한다(ASCII 라틴/숫자/기호도 IME onValueChange
 * (`commitText`) path 로, 한글은 composing path 로 흡수된다). 이로써 하드웨어 키보드 한글 조합이
 * 조상 Box 에서 raw ASCII 로 가로채이는 회귀가 원천 제거된다.
 *
 * bare `Home`/`End` 는 시각 라인 시작/끝 커서 명령이다 — [MoveDirection.LineStart]/
 * [MoveDirection.LineEnd] 를 [MoveGranularity.Line] 으로 [BareKeyRoute.Handle] 한다. 페이지
 * 전환 방향의 Home/End 는 [resolveCtrlShortcut] 의 **Ctrl**+Home/End 조합에서만 성립한다(별개
 * 배선 — 이 함수는 Ctrl 미눌림 상태에서만 호출된다).
 *
 * bare PageUp/PageDown 에는 `isRepeat` 게이트를 두지 않는다(Ctrl+Home/End 와의 비대칭 —
 * 의도적) — First/Last 는 멱등이라 hold 반복이 무의미하지만, Prev/Next 는 연속 전진이 사용자
 * 의도 그 자체다. 연타·hold 시 통지 왕복 지연 문제는 소비 측(EditorScreen `navigatePage`)의
 * pending-aware 기준 인덱스가 닫는다.
 *
 * `Key.Cut`/`Key.Copy`/`Key.Paste` 는 Android `KEYCODE_CUT`/`KEYCODE_COPY`/`KEYCODE_PASTE`
 * 전용 키로 문자 입력이 아니므로 bare 경로에서 [BareKeyRoute.Clipboard] 로 라우팅해도 IME
 * 위임(문자 키 원칙)과 충돌하지 않는다 — [runClipboardAction] 이 결선을 Ctrl+X/C/V 와 공유한다.
 *
 * @param key 입력된 키 (Ctrl 미눌림 상태에서만 호출됨 — Ctrl 조합은 상위 Ctrl-guard 가 전담).
 * @param utf16CodePoint [androidx.compose.ui.input.key.KeyEvent.utf16CodePoint] 의 Int 값.
 *   라우팅 결정은 `key` 만으로 이루어지며 codePoint 값에 무관하다(문자 키는 codePoint 와 무관하게
 *   항상 위임하므로 GREEN 판정에서 codePoint 는 결과에 영향을 주지 않는다). 시그니처에 유지하는
 *   것은 판정 SSoT 함수의 입력 계약을 명시하고, 회귀 게이트 단위 테스트가 pre-fix RED 재구성
 *   (codePoint 로 분기하던 버그 형상)을 codePoint 주입으로 falsifiable 하게 재현할 수 있도록 하기
 *   위함이다.
 * @param editableFieldFocused 편집형 양보 claim 보유자가 focus 를 쥔 상태인가 — 참이면 전 키
 *   pass-through 한다.
 * @param shiftPressed Shift modifier 동시 눌림 여부 — 방향키/Home/End 를 [EditorCommand.MoveCursor]
 *   대신 [EditorCommand.ExtendSelection] 으로 갈리게 하는 게이트(참고: editor Spec §9.4·§23.5).
 * @return 라우팅 결정 + command 매핑을 담은 [BareKeyRoute].
 */
@Suppress("UNUSED_PARAMETER")
internal fun resolveBareKeyRoute(
    key: Key,
    utf16CodePoint: Int,
    editableFieldFocused: Boolean,
    shiftPressed: Boolean,
): BareKeyRoute {
    if (editableFieldFocused) return BareKeyRoute.PassThrough
    return when (key) {
        Key.DirectionLeft -> directionRoute(MoveDirection.Left, MoveGranularity.Character, shiftPressed)
        Key.DirectionRight -> directionRoute(MoveDirection.Right, MoveGranularity.Character, shiftPressed)
        Key.DirectionUp -> directionRoute(MoveDirection.Up, MoveGranularity.Line, shiftPressed)
        Key.DirectionDown -> directionRoute(MoveDirection.Down, MoveGranularity.Line, shiftPressed)
        Key.Backspace -> BareKeyRoute.Handle(EditorCommand.DeleteBackward)
        Key.Delete -> BareKeyRoute.Handle(EditorCommand.DeleteForward)
        Key.Enter, Key.NumPadEnter -> BareKeyRoute.Handle(EditorCommand.InsertParagraphBreak)
        Key.PageUp -> BareKeyRoute.PageNavigate(PageNavRequest.PREVIOUS_PAGE)
        Key.PageDown -> BareKeyRoute.PageNavigate(PageNavRequest.NEXT_PAGE)
        Key.MoveHome -> directionRoute(MoveDirection.LineStart, MoveGranularity.Line, shiftPressed)
        Key.MoveEnd -> directionRoute(MoveDirection.LineEnd, MoveGranularity.Line, shiftPressed)
        Key.Cut -> BareKeyRoute.Clipboard(ClipboardAction.Cut)
        Key.Copy -> BareKeyRoute.Clipboard(ClipboardAction.Copy)
        Key.Paste -> BareKeyRoute.Clipboard(ClipboardAction.Paste)
        else -> BareKeyRoute.PassThrough
    }
}

/**
 * bare 방향키/Home/End 공용 라우팅 — [shiftPressed] 가 false 면 [EditorCommand.MoveCursor],
 * true 면 같은 [CursorTarget.Direction] 으로 [EditorCommand.ExtendSelection] 을 [BareKeyRoute.Handle]
 * 한다(참고: editor Spec §9.4·§23.5). anchor 보존·focus 이동은 [EditorCommand.ExtendSelection] 실행부(도메인)의 책임이다.
 */
private fun directionRoute(
    direction: MoveDirection,
    granularity: MoveGranularity,
    shiftPressed: Boolean,
): BareKeyRoute.Handle {
    val target = CursorTarget.Direction(direction, granularity)
    return BareKeyRoute.Handle(
        if (shiftPressed) EditorCommand.ExtendSelection(target) else EditorCommand.MoveCursor(target)
    )
}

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

/**
 * bare 상태(`isCtrlPressed` 가 거짓)에서만 composing 을 확정하는 키 집합.
 *
 * [navigationOrControlKeys] 와 달리 Ctrl 눌림 여부를 함께 판정해야 한다 — Ctrl+Home/End 는
 * 뷰포트 전용 페이지 전환([CtrlShortcutAction.JumpFirstPage]/[CtrlShortcutAction.JumpLastPage])
 * 이라 문서 composing buffer 를 건드릴 이유가 없고, 그 조합을 이 집합에 넣으면 페이지 점프가
 * 조합을 확정시키는 회귀가 된다. bare Home/End 는 [MoveDirection.LineStart]/[MoveDirection.LineEnd]
 * 커서 이동이라 [navigationOrControlKeys] 의 다른 원소들과 동일하게 composing 을 확정해야 한다.
 */
private val bareOnlyComposingGuardKeys = setOf(
    Key.MoveHome,
    Key.MoveEnd,
)

/**
 * Ctrl 조합 단축키의 판정 결과.
 *
 * [resolveCtrlShortcut] 가 키 + Shift/transform/repeat 상태로부터 산출한다.
 */
internal enum class CtrlShortcutAction {
    /** Ctrl+Z — Undo dispatch 후 소비. */
    Undo,

    /** Ctrl+Y — Redo dispatch 후 소비. */
    Redo,

    /** Ctrl+Home — 뷰포트 전용 첫 페이지 전환(command 비생성) 후 소비. */
    JumpFirstPage,

    /** Ctrl+End — 뷰포트 전용 마지막 페이지 전환(command 비생성) 후 소비. */
    JumpLastPage,

    /** Ctrl+X — 클립보드 잘라내기(editor Spec §24.4) [ClipboardAction.Cut] 위임 후 소비. */
    Cut,

    /** Ctrl+C — 클립보드 복사(editor Spec §24.4) [ClipboardAction.Copy] 위임 후 소비. */
    Copy,

    /** Ctrl+V — 클립보드 붙여넣기(editor Spec §24.4) [ClipboardAction.Paste] 위임 후 소비. */
    Paste,

    /** Ctrl+A — 전체 선택(editor Spec §24.8) [EditorCommand.SelectPageText] dispatch 후 소비. */
    SelectAll,

    /**
     * 문서 편집 상태에서 Undo/Redo/JumpFirstPage/JumpLastPage/Cut/Copy/Paste/SelectAll 로
     * 귀착하지 않는 **모든** Ctrl 조합 — 소비만 하고 dispatch 0(no-op swallow).
     *
     * transform 활성 / Ctrl+Shift+Z / held repeat 뿐 아니라, 그 외 비단축키 Ctrl 조합
     * (Ctrl+편집 Backspace/Delete/방향키 등)의 no-op swallow 를 포함한다. 소비(true)로 focus
     * 자손 BasicTextField 의 InputConnection 도달을 차단하여 진짜 no-op 을 보장한다.
     */
    Consume,

    /**
     * 편집형 양보 claim 보유자가 focus 를 쥔 상태의 **모든** Ctrl 조합 — 소비하지 않는다
     * (consume=false). 부수효과 0 으로 그 필드에 pass-through 된다 — mm 필드 focus 중 Ctrl+Z/Y
     * 도 문서 Undo/Redo 로 귀착하지 않고 필드로 통과한다.
     */
    PassThrough
}

/**
 * Ctrl 조합 단축키 판정 — Ctrl+Z = Undo / Ctrl+Y = Redo(단일 Redo 바인딩) / Ctrl+X = 잘라내기 /
 * Ctrl+C = 복사 / Ctrl+V = 붙여넣기(editor Spec §24.4) / Ctrl+A = 전체 선택
 * (editor Spec §24.8) / Ctrl+Home = 첫 페이지 전환 / Ctrl+End = 마지막 페이지 전환
 * (참고: editor Spec §9.4 — 뷰포트 전용, command 비생성).
 *
 * [editableFieldFocused] 가 true 면(편집형 양보 claim 보유자가 focus 를 쥔 상태) **모든** Ctrl
 * 조합을 [CtrlShortcutAction.PassThrough] 한다(다른 게이트보다 우선). false(문서 편집 상태)
 * 인 한 이 함수는 결코 pass-through 를 반환하지 않으며, 다음 세 게이트는 Undo/Redo/
 * JumpFirstPage/JumpLastPage/Cut/Copy/Paste/SelectAll 대신 [CtrlShortcutAction.Consume] 을
 * 반환하여 단축키를 소비만 하고 dispatch 하지 않는다. 소비(true) 는 focus 를 쥔 invisible
 * BasicTextField 의 내장 undo/redo/cut/copy/paste/select-all KeyMapping 이 유령 버퍼로 새는
 * 것을 함께 차단한다.
 *
 * - **transform 활성**: element transform(MOVING/RESIZING/ROTATING) drag 중 document 를 교체하면
 *   release 시 stale ephemeral 이 잘못 커밋될 수 있으므로 소비만 한다.
 * - **Ctrl+Shift+Z/X/C/V/A/Home/End (shiftPressed)**: Redo 단축키는 Ctrl+Y 단일 바인딩이므로
 *   Ctrl+Shift+Z 는 Undo/Redo 어느 쪽으로도 귀착시키지 않고 무동작 소비한다. Ctrl+Shift+X/C/V/A
 *   는 비표준 조합이라 동형으로 무동작 소비한다. bare Shift+Home/End 는 [resolveBareKeyRoute] 가
 *   [EditorCommand.ExtendSelection] 으로 결선했으나(참고: editor Spec §9.4·§23.5), Ctrl+Shift+Home/End 는 페이지 전환
 *   관례 밖이라 동형으로 무동작 소비한다.
 * - **held repeat (isRepeat)**: key-repeat 로 반복 도달하는 KeyDown 은 hold 당 단일
 *   undo/redo/잘라내기/복사/붙여넣기/전체 선택/페이지 전환을 위해 첫 누름(repeatCount==0)
 *   이후를 소비만 한다 — First/Last 는 멱등이라 hold 반복이 무의미하다.
 *
 * Z/Y/X/C/V/A/Home/End 가 아닌 **모든** Ctrl 조합(Ctrl+편집 Backspace/Delete/방향키 등)은 문서
 * 편집 상태에서 [CtrlShortcutAction.Consume] 로 no-op swallow 한다 — `editableFieldFocused =
 * false` 인 한 이 함수는 결코 미처리(pass-through)를 반환하지 않으므로, 소비하는 조상 Box 아래
 * focus 자손 BasicTextField 로 Ctrl 조합이 새어 하위 편집을 유발하지 않는다. Ctrl 누수 방지
 * 계약은 문서 편집 상태로 한정된다.
 *
 * @param key 입력된 키 (Ctrl 이 눌린 상태에서만 호출됨).
 * @param shiftPressed Shift modifier 동시 눌림 여부 (Ctrl+Shift+Z/X/C/V/A/Home/End 무동작 게이트 입력).
 * @param transformActive element 조작 drag 진행 중 여부.
 * @param isRepeat key-repeat 로 반복 발화된 KeyDown 여부 (repeatCount>0).
 * @param editableFieldFocused 편집형 양보 claim 보유자가 focus 를 쥔 상태인가 — 참이면 전 Ctrl
 *   조합 pass-through(다른 게이트보다 우선).
 */
internal fun resolveCtrlShortcut(
    key: Key,
    shiftPressed: Boolean,
    transformActive: Boolean,
    isRepeat: Boolean,
    editableFieldFocused: Boolean,
): CtrlShortcutAction {
    if (editableFieldFocused) return CtrlShortcutAction.PassThrough
    return when (key) {
        Key.Z -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Undo
        }
        Key.Y -> when {
            // Shift 는 Key.Y 판정에 게이트하지 않는다 — Redo 는 Ctrl+Y 단일 바인딩(Ctrl+Shift+Y 별도 매핑 없음).
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Redo
        }
        // Ctrl+X/C/V — 클립보드 잘라내기/복사/붙여넣기(editor Spec §24.4). Z/Y 와 동일 보수 정책: Shift/
        //   transform/repeat 게이트는 Consume(무동작 소비).
        Key.X -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Cut
        }
        Key.C -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Copy
        }
        Key.V -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.Paste
        }
        // Ctrl+A — 전체 선택(editor Spec §24.8). Z/Y 와 동일 보수 정책:
        //   Shift/transform/repeat 게이트는 Consume(무동작 소비).
        Key.A -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.SelectAll
        }
        // Ctrl+Home/End — 뷰포트 전용 첫/마지막 페이지 전환. Z/Y 와 동일 보수 정책:
        //   Shift/transform/repeat 게이트는 Consume(무동작 소비), First/Last 는 hold 반복이
        //   무의미하므로 isRepeat 도 Consume 한다.
        Key.MoveHome -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.JumpFirstPage
        }
        Key.MoveEnd -> when {
            shiftPressed -> CtrlShortcutAction.Consume
            transformActive -> CtrlShortcutAction.Consume
            isRepeat -> CtrlShortcutAction.Consume
            else -> CtrlShortcutAction.JumpLastPage
        }
        // Z/Y/X/C/V/A/Home/End 를 제외한 모든 Ctrl 조합(Ctrl+편집 Backspace/Delete/방향키 등)은
        // no-op swallow — 조상 Box 가 소비하여 focus 자손 BasicTextField 에 도달 0 → 진짜 no-op.
        else -> CtrlShortcutAction.Consume
    }
}

// ====================================================================================
// helper — 비활성 IME 세션 키 처분 판정 (조상 Box.onPreviewKeyEvent 선행 블록 SSoT)
// ====================================================================================

/** 비활성 세션에서 도달한 KeyDown 의 처분 — 키 표를 갖지 않고 라우팅 결과만 분류한다(editor Spec §18.8). */
internal enum class InactiveSessionKeyDisposition { Delegate, Swallow, Untouched }

/**
 * [ctrl] 은 Ctrl 눌림일 때 [resolveCtrlShortcut] 결과, [bare] 는 그 밖일 때 [resolveBareKeyRoute] 결과 —
 * 호출부가 정확히 하나만 non-null 로 넘긴다. 둘 다 null 이면 [InactiveSessionKeyDisposition.Untouched].
 */
internal fun resolveInactiveSessionKeyDisposition(
    ctrl: CtrlShortcutAction?,
    bare: BareKeyRoute?,
): InactiveSessionKeyDisposition = when {
    ctrl != null -> when (ctrl) {
        CtrlShortcutAction.Undo, CtrlShortcutAction.Redo,
        CtrlShortcutAction.JumpFirstPage, CtrlShortcutAction.JumpLastPage -> InactiveSessionKeyDisposition.Delegate
        CtrlShortcutAction.Cut, CtrlShortcutAction.Copy, CtrlShortcutAction.Paste,
        CtrlShortcutAction.SelectAll -> InactiveSessionKeyDisposition.Swallow
        CtrlShortcutAction.Consume, CtrlShortcutAction.PassThrough -> InactiveSessionKeyDisposition.Untouched
    }
    bare != null -> when (bare) {
        is BareKeyRoute.PageNavigate -> InactiveSessionKeyDisposition.Delegate
        is BareKeyRoute.Handle, is BareKeyRoute.Clipboard -> InactiveSessionKeyDisposition.Swallow
        BareKeyRoute.PassThrough -> InactiveSessionKeyDisposition.Untouched
    }
    else -> InactiveSessionKeyDisposition.Untouched
}

/**
 * 소프트 키보드 하강 시작 에지가 선택을 접지 않아야 하는지 판정한다(editor Spec §18.8) —
 * 양보(claim)가 하나 이상 걸려 있는 동안(편집 화면 양보 카운터 `editableFocusClaimState.claims`
 * 가 1 이상)의 하강은 세션은 끝내되 선택은 보존해야 한다(그 뒤 claim 해제 관측이 그 선택을
 * 대신 접는다). `ImeSessionTrigger` 가 `private enum` 이라 이 함수의 반환형이 될 수 없어
 * `Boolean` 을 돌려주고, 호출부가 [ImeSessionTrigger.EDITABLE_FIELD_CLAIM] /
 * [ImeSessionTrigger.KEYBOARD_DISMISSED] 중 고르는 데 쓴다.
 */
internal fun keyboardDismissEdgePreservesSelection(editableFocusClaims: Int): Boolean =
    editableFocusClaims > 0

//   EditorCanvas 본문은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
//   (public) 에 있으며, [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderViewport]
//   를 현행 시그니처 (`viewportPages: List<PageViewport>`) 정합으로 호출합니다.
