package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.presentation.compose.screens.EditorCanvasSession
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasCollaborators
import com.starpiece.docunote.presentation.compose.screens.CanvasPenState
import com.starpiece.docunote.presentation.compose.screens.ElementMenuBinding
import com.starpiece.docunote.presentation.compose.screens.TextMenuBinding
import com.starpiece.docunote.presentation.compose.screens.CanvasInputCallbacks
import com.starpiece.docunote.presentation.compose.screens.FormulaPanelBinding
import com.starpiece.docunote.presentation.rendering.FormulaRenderer
import org.koin.compose.koinInject
import com.starpiece.docunote.presentation.compose.screens.ViewportRequests
import com.starpiece.docunote.presentation.compose.screens.ViewportCallbacks
import androidx.activity.compose.ManagedActivityResultLauncher
import android.net.Uri
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import com.starpiece.docunote.application.viewmodel.CurrentPageSettings
import com.starpiece.docunote.application.viewmodel.RevealRequest
import com.starpiece.docunote.application.viewmodel.ViewportHoldRequest
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.image.model.ImageStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.tracing.trace
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.DeletePageTarget
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementClipMarker
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.PlacementPrepareResult
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.isEnabledFor
import com.starpiece.docunote.presentation.compose.screens.model.resolveImageStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.resolvePanelImageStyle
import com.starpiece.docunote.presentation.compose.screens.model.resolvePanelShapeStyle
import com.starpiece.docunote.presentation.compose.screens.model.resolvePanelShapeType
import com.starpiece.docunote.presentation.compose.screens.model.resolveSelectedElementDeleteTarget
import com.starpiece.docunote.presentation.compose.screens.model.resolveShapeStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.selectedElementMenuActionsFor
import com.starpiece.docunote.domain.common.tracing.TraceSectionNames
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionFormat
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.domain.model.LineSpacingPresets
import com.starpiece.docunote.presentation.compose.screens.CurrentPageIndexCache
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanel
import com.starpiece.docunote.presentation.compose.screens.isTextContextMenuActionEnabled
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.compose.screens.resolveRenderedTextContextMenuRequest
import com.starpiece.docunote.presentation.compose.screens.resolveTextContextMenuActions
import com.starpiece.docunote.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.docunote.presentation.compose.toolbar.eraserTipConfig
import com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel
import com.starpiece.docunote.presentation.compose.toolbar.detectMarginPreset
import com.starpiece.docunote.presentation.compose.util.ImeInputCoordinator
import com.starpiece.docunote.presentation.compose.util.ImeModelObservation
import com.starpiece.docunote.presentation.compose.util.IME_PRECEDING_TEXT_WINDOW
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.input.ShapeToolRelease
import com.starpiece.docunote.presentation.logging.AndroidLogger
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.starpiece.docunote.presentation.compose.screens.LassoMenuBinding

/**
 * 편집 화면 조립 단위(화면 · IME 세션 · 선택 수명 · 명령 허브)의 DEBUG 로그 태그 — 실기기 검증의 로그 앵커가 이 태그로
 * 거른다.
 */
internal const val EDITOR_SCREEN_LOG_TAG = "EditorScreen"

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
 * 도구 상태의 Saver(`EditorToolState.kt` 의 `InputModeSaver` · [PenConfigSaver])와 동일 sibling pattern
 * (Presentation Layer 배치 — Domain Layer 가 Compose Saveable runtime 에 의존하지 않는다).
 *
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
 * # 편집 세션 조립 · 도구 상태 · 명령 허브
 *
 * - 보조 ViewModel 3종(손글씨 · 도형 · 이미지)과 element 제어는 [rememberEditorSessionParts] 가 한 자리에서 만든다
 * - 입력 모드 · 손가락 펜 · 펜 설정 · 도구별 기억은 [rememberEditorToolState] 가 화면 재생성에 보존한다
 * - 툴바 콜백과 선택 element · 텍스트 메뉴 명령은 [EditorCommandHub] 메서드로 간다. 화면이 composition 에서 읽은
 *   값(배치 모드 여부 · LAYOUT 탭 기준 페이지 설정 · 메뉴 신호 · 선택 element 값)은 호출부 람다가 인자로 넘긴다
 *
 * # Shape / Image 선택 결선
 *
 * - **Shape**:
 *   `onShapeTypeChanged` 가 `shapeViewModel.setShapeType` + `inputMode = InputMode.ShapeDrawing` 전환으로 이어진다
 *   ([EditorCommandHub.onShapeTypeChanged]). `onShapeStyleChanged` 는 [resolveShapeStyleTarget] 판정 기반 분기다 —
 *   도형 선택 중이면 `shapeViewModel.updateSelectedStyle` (선택 element 의 style 교체), 비선택이면
 *   `shapeViewModel.setStyle` (다음-그리기 기본 스타일) 로 라우팅된다. 패널 표시값
 *   (`panelShapeStyle` / `panelShapeType`) 도 같은 선택 도형 collect State 에서 파생 상태로
 *   derive 되어 표시 = builder base = 라우팅 판정의 동일-source 불변이 성립한다. 루트 본문은 선택 element 값을
 *   읽지 않는다 — 드래그 프레임마다 바뀌는 값을 읽으면 프레임마다 이 함수 전체가 다시 구성되기 때문이다.
 *
 * - **Image**:
 *   SAF launcher
 *   ([rememberLauncherForActivityResult] + [ActivityResultContracts.GetContent]) 를 등록하여 URI
 *   결과 시점에 URI 만 [ImageViewModel.prepareImagePlacement] 로 넘겨 배치 모드를 연다 — 삽입 대상
 *   페이지·위치는 배치 확정([ImageViewModel.commitPlacement])이 받는 페이지·지점이다(공급형
 *   `AddOverlay.Target.Page`). 배치 모드의 권위는 [ImageViewModel.pendingPlacement](non-null =
 *   배치 모드)이며, 이 화면은 그 전이에 진입 정리(element·텍스트 선택 해제, 도형 모드면 TextInput
 *   복귀)를 걸고, 배치 취소 입력(Back · Esc · 도형 도구 선택 · 펜 설정 변경 · 손가락-펜 전환)을
 *   [ImageViewModel.cancelPlacement] 한 진입점에 잇는다. 배치 입력(누르기·끌기·떼기)과 안내 배너·고스트
 *   ·페이지 바깥 dim 은 [EditorCanvas] 가 같은 권위로 결선한다.
 *   `onImageInsertRequested` callback 이 [imagePickerLauncher] 의 `launch` 호출
 *   (image MIME filter wildcard) 로 직접 결선된다. `onImageStyleChanged` 는
 *   [resolveImageStyleTarget] 판정 기반 분기다([EditorCommandHub.onImageStyleChanged]) — Image 선택 중이면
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
 *   [ImageViewModel.prepareImagePlacement] 본문이 [android.content.ContentResolver.openInputStream] 으로
 *   바이트를 읽고, 형식 판별 · 픽셀 크기 · (PNG · JPEG · WebP 밖 형식의) 다시 부호화는 이미지 수용 포트
 *   ([com.starpiece.docunote.domain.image.ImageIntake])가 한다 — EditorScreen 의 SAF launcher 는 URI 만 dispatch 한다
 *   (ByteArray 변환은 ImageViewModel 안 IO thread 영역 — ContentResolver 는 ViewModelModule 의 ImageViewModel factory 가
 *   주입하는 `androidContext()` 의 것이 SSoT 다).
 *
 * # IME 결선
 *
 * - **EditorInputLayer(tap 경로) onTapDispatched**:
 *   [EditorCanvas] 호출 site 의 `onTapDispatched` callback 본문에서 세션 활성화([ImeSessionController.activate]) +
 *   `LocalSoftwareKeyboardController.show()` 호출 + `imeCoordinator` buffer reset 을 수행하여,
 *   tap → IME 활성화 path 의 단일 진입점이 된다(tap → MoveCursor dispatch 는 변경되지 않는다).
 *   invisible BasicTextField 의 focus 요청은 이 callback 에 없다 — 세션 활성 전이가 composition
 *   에 반영된 뒤 별도 effect([ImeSessionEffects] 의 세션 활성 focus 요청, editor Spec §18.3)가 수행하며,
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
 * focus 는 위 결선으로 상시 유지되고, IME 세션(editor Spec §18.8)은 [ImeSessionController.active] 가
 * `readOnly` 로 그 위에서 켜고 끈다(ADR-0105) — focus 획득과 세션 활성은 별개 축이다. 진입
 * 이중 결선(`LaunchedEffect(Unit)` 의 첫 focus 요청 + [ImeFocusReclaimEffect] 의 조건부 재획득)은
 * 세션 축과 무관하게 그대로이며, 둘 다 readOnly 여부와 무관하게 그 필드에 focus 를 준다. 그 위에
 * 세션 활성 전이 effect([ImeSessionEffects] 의 세션 활성 focus 요청, editor Spec §18.3)가 세 번째 focus 요청
 * 결선으로 얹힌다 — 비활성→활성 전이 시점에만 요청하며(정의역 분리), 정상 활성 상태의 focus 보유는
 * 재획득 결선이 담보한다.
 * 프레임워크 의존 — foundation 1.7.3 `CoreTextField` 의 writeable `snapshotFlow`(K3),
 * `TextFieldKeyInput.process` 의 `editable` 게이트(K8), `KeyCommand.TAB` 의 `editsText`
 * 분기(K9), compose-ui 1.7.3 `FocusOwnerImpl` — BOM 상향 시 재실측 의무가 있다.
 *
 * # callback dispatch + Snackbar + formattingState
 *
 * - [ToolbarPanel] 의 텍스트 서식 5 callback
 *   (`onFormatToggled` / `onFontSizeChanged` / `onAlignmentChanged` / `onLineSpacingChanged` / `onColorSelected`) 은 [EditorCommandHub] 를
 *   거쳐 [EditorViewModel.dispatch] 로 간다 — 서식 토글 · 글자 크기 · 글자 색은 바꾼 필드 하나만 채운
 *   `TextFormatPatch` 를 툴바 서식 단일 라우팅(`applyToolbarTextFormat`)에 넘기고 서식 명령을 직접 만들지 않으며,
 *   정렬 · 줄 간격은 `ApplyParagraphFormat` 을 조합 버퍼 소유자의 재기준선 dispatch(`dispatchTextNeutral` — 조합 중에도 조합이
 *   이어진다)로 보낸다 (페이지 설정 callback 은 아래 헬퍼 중계 문단 참조).
 *   손글씨 / 도형 / 이미지 callback (`onPenConfigChanged` / `onShapeTypeChanged` / `onShapeStyleChanged` /
 *   `onImageStyleChanged`) 도 허브 메서드로 가 각각 펜 설정 갱신 / ShapeViewModel state 갱신 (+ InputMode 전환) /
 *   선택-element·다음-그리기 분기 / 선택-element 라우팅 (SELECTED_ELEMENT 위임, NONE no-op drop) 이 되고,
 *   `onImageInsertRequested` 는 SAF image picker 로 결선된다.
 * - [EditorViewModel.lastOutcome] StateFlow 구독 + [SnackbarHost](루트 Box 하단 중앙) /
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
 * @param elementClipMarker element 묶음 복사의 시스템 클립보드 표지 — 클립보드 host 와 같은 인스턴스(편집 진입 호스트가 지역값으로
 *   받아 내린다). element 붙여넣기가 최신 클립인지 이것으로 가른다.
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
 * @param rotationSnapEnabled [EditorCanvas] 로 그대로 중계되는 회전 스냅 설정 — [EditorCanvas] 의 `rotationSnapEnabled`
 *   참조. 값은 호출자가 앱 전역 설정 보유자에서 수집해 내리고 이 Composable 은 만들지 않는다. 기본값 없음.
 * @param onFormulaPanelOpenChanged 수식 편집 패널 열림 여부가 바뀔 때마다(닫힘 처분 중도 열림) — 호스트가 열린 동안 편집 화면
 *   크기를 연 순간 그대로 고정한다(ADR-0292).
 */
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
    elementClipMarker: ElementClipMarker,
    imeShrinkPx: () -> Int = { 0 },
    modifier: Modifier = Modifier,
    recentColors: List<Int>,
    onRecentColorUsed: (Int) -> Unit,
    initialViewportAnchor: ViewportAnchor?,
    onViewportAnchorCaptured: (ViewportAnchor?) -> Unit,
    pageFlowAxis: PageFlowAxis,
    rotationSnapEnabled: Boolean,
    onFormulaPanelOpenChanged: (Boolean) -> Unit = {},
) {
    // 재구성 계측 — 이 본문이 실행될 때마다 구간 하나(프레임 측정 · 재구성 가드가 센다)
    trace(TraceSectionNames.COMPOSE_EDITOR_SCREEN) {}
    // 도구 상태(입력 모드 · 손가락 펜 · 펜 설정 · 도구별 기억) — 화면 재생성에 보존된다([EditorToolState]). 이 화면이 SSoT 이며
    //   툴바 조작이 명령 허브를 거쳐 바꾸고, 툴바 패널 · 콘텐츠 캔버스 · 입력 계층이 읽는다.
    val toolState = rememberEditorToolState(initialInputMode)
    var inputMode by toolState::inputMode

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
    val selectedMarginPresetState = rememberSaveable(stateSaver = MarginPresetSaver) {
        mutableStateOf<MarginPreset?>(
            detectMarginPreset(currentPageSettingsState.pageSettings.margins)
        )
    }
    var selectedMarginPreset by selectedMarginPresetState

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
    val revealRequestState = editorViewModel.revealRequest.collectAsState()

    // 페이지 명령 뒤 화면 유지 단발 요청 — [EditorViewModel] 소유 `StateFlow`([revealRequest] 와 같은
    //   소비 · clear 프로토콜). EditorCanvas 가 그 프레임의 커서 추종을 건너뛰고 앵커를 화면 중앙에
    //   둔 뒤 onViewportHoldHandled 로 null 하향을 위임한다.
    val viewportHoldRequestState = editorViewModel.viewportHoldRequest.collectAsState()

    // 텍스트 selection + context menu 신호 collect — [cursor] 와 동형(화면이 EditorCanvas 로
    //   하향해 fragment 기하 질의의 입력 식별자로만 쓴다). 메뉴 신호는
    //   [EditorViewModel.textContextMenu] 가 dispatch 결과의 selection·outcome 에서 파생한다.
    val selectionState = editorViewModel.selection.collectAsState()
    val selection by selectionState
    val textContextMenuRequest by editorViewModel.textContextMenu.request.collectAsState()

    // ============================================================================
    // 페이지 관리 — INSERT 탭 삭제 버튼 enabled + 삭제 대상. EditorViewModel 이 SSoT — 본 화면은
    //   버튼 tap 시점에 deletePageTarget 을 스냅숏하고 표시 여부 분기만 수행한다 (Document 구조
    //   직접 접근 0).
    // ============================================================================
    val canDeleteCurrentPageState = editorViewModel.canDeleteCurrentPage.collectAsState()

    // 페이지 삭제 확인 대화상자의 대상 (조건부 확인 — 참고: editor Spec §8.7.7) — "페이지 삭제"
    //   버튼 tap 시점의 EditorViewModel.deletePageTarget 스냅숏이다. 파괴될 콘텐츠가 있으면 이 값이
    //   세팅돼 DeletePageConfirmDialog 가 그 번호로 표시되고, 확인은 같은 스냅숏의 pageId 를
    //   지운다 — 대화상자가 지목하는 페이지와 지워지는 페이지가 갈리지 않는다. 빈 페이지면
    //   대화상자를 거치지 않고 곧바로 지운다. null = 대화상자 없음.
    val pendingDeleteTargetState = remember { mutableStateOf<DeletePageTarget?>(null) }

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
    val pageJumpRequestState = remember { mutableStateOf<PageId?>(null) }
    val currentPageIdState = remember { mutableStateOf<PageId?>(null) }
    var pageJumpRequest by pageJumpRequestState
    var currentPageId by currentPageIdState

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

    // 편집 세션 조립 — 보조 ViewModel 3종(손글씨 · 도형 · 이미지)과 element 제어([rememberEditorSessionParts]).
    val sessionParts = rememberEditorSessionParts(editorViewModel, editorDependencies, elementClipMarker)
    val handwritingViewModel = sessionParts.handwritingViewModel
    val shapeViewModel = sessionParts.shapeViewModel
    val imageViewModel = sessionParts.imageViewModel
    val elementControllers = sessionParts.elementControllers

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

    val panelShapeStyleState = remember(selectedShapeElementState) {
        derivedStateOf { resolvePanelShapeStyle(selectedShapeElementState.value, currentShapeStyle) }
    }
    val panelShapeTypeState = remember(selectedShapeElementState) {
        derivedStateOf { resolvePanelShapeType(selectedShapeElementState.value, selectedShapeType) }
    }

    // ============================================================================
    // 도형 그리기 1회 완결 시 자동 모드 해제.
    //
    // 도형 도구는 도형 하나를 그리면 풀려 텍스트 입력으로 돌아간다 — 사용자가 도형 하나를 그린 뒤 곧바로
    // 텍스트 편집/도형 선택으로 복귀할 수 있게 한다. 풀리는 계기는 그리기 완결(유효 도형 확정 · 너무 작음 폐기 ·
    // 확정 실패 복귀)뿐이고, 취소(두 번째 손가락으로 viewport 조작에 양보 · 시스템 터치 취소 · 입력 코루틴 취소)는
    // 무장을 소비하지 않는다. [ShapeViewModel.completedDrawings] 가 완결에서만 늘므로 그 증가를 관찰한다 — 판정은
    // [ShapeToolRelease.shouldRelease] (직전 관찰값 대비 증가 ∧ 도형 도구 무장 중 — [SelectionLifecyclePolicy.onCompletedDrawings]).
    //
    // ## 모드 가드 (inputMode is ShapeDrawing)
    // 완결 시점에 사용자가 이미 다른 모드로 빠져나갔다면(경쟁) InputMode 를 덮어쓰지 않는다.
    //
    // ## ModeSelectionGuard 와의 책임 분리
    // 해제 후 inputMode = TextInput 이 되면 아래 [SelectionLifecycleEffects] 의 입력 모드 관측
    // ModeSelectionGuard.shouldDeselectOnEnter(TextInput) 는 false → 방금 그린 도형 선택이 보존된다.
    // 본 effect 는 종료 트리거, 가드는 진입 모드 판정으로 책임이 분리되어 충돌하지 않는다.
    // ============================================================================
    val completedDrawings by shapeViewModel.completedDrawings.collectAsState()
    // 선택 수명 정책(UI 조립 Spec §12.4) — 효과의 키 관측을 받아 접기 · 해제 · 모드 복귀를 정한다. 도형 완결 관측은 이
    //   자리의 효과가, 나머지 다섯 관측은 아래 [SelectionLifecycleEffects] 가 전한다.
    // 선택 수명 · 메뉴 명령 DEBUG 로그의 "inputMode=… collapsedBefore=…" 문면 — 호출 시점의 도구 상태 · 선택을 읽는다.
    val selectionDiagnostics: () -> String = remember(toolState, editorViewModel) {
        { "inputMode=${toolState.inputMode.displayName()} collapsedBefore=${editorViewModel.selection.value.isCollapsed}" }
    }
    val selectionPolicy = remember {
        SelectionLifecyclePolicy(
            collapseTextSelection = editorViewModel::collapseSelectionIfActive,
            deselectElements = elementControllers::deselectAll,
            clearLassoSelection = sessionParts.lassoController::clear,
            switchToTextInput = { inputMode = InputMode.TextInput },
            diagnostics = selectionDiagnostics,
            initialCompletedDrawings = completedDrawings,
        )
    }
    LaunchedEffect(completedDrawings) {
        selectionPolicy.onCompletedDrawings(completedDrawings, inputMode)
    }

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
    val panelImageStyleState = remember(selectedImageElementState) {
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
    // 올가미 묶음 이동 중도 같은 게이트다(놓을 때만 문서가 바뀐다). 미리보기는 끄는 프레임마다 바뀌므로 "이동 중인가" 만 파생
    //   상태로 읽는다 — 이 루트가 끄는 프레임마다 다시 구성되지 않는다.
    val lassoMovePreviewState = sessionParts.lassoController.movePreview.collectAsState()
    val lassoMoving by remember(lassoMovePreviewState) { derivedStateOf { lassoMovePreviewState.value != null } }
    val anyElementTransformActive =
        shapeTransformMode.isTransforming || imageTransformMode.isTransforming || lassoMoving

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

    // IME 세션 활성 축(editor Spec §18.8) — 전이 규칙은 [ImeSessionController] 가, 비텍스트 트리거 관측은
    //   [ImeSessionEffects] 가 소유한다. 손글씨 · 지우개 놓음 횟수는 관측 효과의 키이자 controller 의 첫 기준점이다.
    val strokeReleases by handwritingViewModel.strokeReleases.collectAsState()
    val eraserReleases by handwritingViewModel.eraserReleases.collectAsState()
    val imeSession = remember {
        ImeSessionController(
            finalizeComposing = imeCoordinator::finalizeComposingIfActive,
            collapseSelection = editorViewModel::collapseSelectionIfActive,
            initialStrokeReleases = strokeReleases,
            initialEraserReleases = eraserReleases,
        )
    }
    // 명령 허브(UI 조립 Spec §12.2) — 툴바 · 선택 element · 텍스트 메뉴 명령을 ViewModel 호출로 옮긴다([EditorCommandHub]).
    //   클립보드 동작은 화면 인자(편집 진입 호스트의 클립보드 host 결선)의 최신 묶음을 호출 시점에 읽는다.
    val clipboardActions by rememberUpdatedState(
        EditorClipboardActions(cut = onCutAction, copy = onCopyAction, paste = onPasteAction, delete = onDeleteAction)
    )
    // element 잘라내기 · 복사 · 붙여넣기 · 삭제 실행 — 묶음 메뉴 · 단일 선택 메뉴 · Caret 메뉴 · 올가미 붙여넣기 메뉴 · 키가 함께
    //   쓴다([ElementEditActions]). 단일 선택의 삭제는 메뉴 "삭제" 와 같은 경로([deleteSelectedElement])다.
    val elementEdit = remember(editorViewModel, sessionParts, toolState) {
        ElementEditActions(
            editorViewModel = editorViewModel,
            shapeViewModel = shapeViewModel,
            imageViewModel = imageViewModel,
            lasso = sessionParts.lassoController,
            clipboard = sessionParts.clipboardController,
            toolState = toolState,
        )
    }
    val commandHub = remember(editorViewModel, shapeViewModel, imageViewModel, toolState, imeSession, imeCoordinator, elementEdit) {
        EditorCommandHub(
            editorViewModel = editorViewModel,
            shapeViewModel = shapeViewModel,
            imageViewModel = imageViewModel,
            toolState = toolState,
            imeSession = imeSession,
            imeCoordinator = imeCoordinator,
            clipboard = { clipboardActions },
            diagnostics = selectionDiagnostics,
            elementPasteAtCaret = elementEdit::pasteAtCaret,
        )
    }


    // 준비가 끝난 흐름 조각 붙여넣기의 적용 — hub 가 조합 확정 → 적용 → IME 버퍼 초기화로 감싼다(ADR-0295). 열쇠에 hub 를
    //   넣는다 — hub 는 IME coordinator 등이 바뀌면 다시 만들어지고, ViewModel 만 열쇠로 두면 수집이 옛 hub(옛 coordinator)를
    //   붙든다. 수집이 다시 시작돼도 채널이 준비분을 들고 있어 잃지 않는다.
    LaunchedEffect(editorViewModel, commandHub) {
        for (prepared in editorViewModel.preparedPastes) commandHub.onPreparedPaste(prepared)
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
        commandHub.onSelectedElementDelete(shapeContextMenuRequest, imageContextMenuRequest)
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
    val onSelectedElementCrop: () -> Unit = commandHub::onSelectedElementCrop

    // ============================================================================
    // 겹침 층 순서 조정 dispatch hub.
    //
    // 선택 없는 쪽 VM 의 `reorderSelectedShape` / `reorderSelectedImage` 는 controller 가 no-op 로
    // 흡수한다 (cross-type 단일 선택 불변, [ElementTransformController.reorder] 무선택 가드).
    // INSERT 탭 경로는 이 hub 만 결선하고 (닫을 대상 메뉴가 없다), context menu 경로는 이 hub
    // 실행 후 양 VM dismiss 를 더한다 (항목 실행 후 메뉴 닫기, [onSelectedElementCrop] 선례).
    // ============================================================================
    val onSelectedElementReorder: (OverlayReorder) -> Unit = commandHub::onSelectedElementReorder
    val onSelectedElementMenuReorder: (OverlayReorder) -> Unit = commandHub::onSelectedElementMenuReorder

    // ============================================================================
    // 선택 element context menu 닫기 hub (비-삭제 dismiss).
    //
    // 외부 tap 등 삭제를 동반하지 않는 닫기 경로가 합류하는 진입점이다. 신호 SSoT 인 controller 의
    // 소거를 VM 메서드 (`dismissContextMenu`) 경유로 호출한다 — UI 가 controller 를 직접 노출받지
    // 않는다. cross-type 단일 선택 불변과 무관하게 양 VM 을 dismiss 해도 부작용이 없다 (소거는
    // 멱등 — 이미 null 인 측은 no-op).
    // ============================================================================
    val onSelectedElementDismiss: () -> Unit = commandHub::onSelectedElementDismiss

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
    // 액션 hub([EditorCommandHub.onTextContextMenuAction]) — 활성 항목 tap 만 여기 도달한다(비활성은 [TextContextMenu]
    //   내부에서 이미 무시된다). Cut/Copy/Paste/Delete 를 host 결선 콜백([onCutAction]/[onCopyAction]/
    //   [onPasteAction]/[onDeleteAction])으로 위임 후 [EditorViewModel.collapseSelectionIfActive]
    //   를 호출한다 — 복사는 선택·메뉴 동시 소멸이 관례와 같고, 캐럿은 다른 소거 트리거와
    //   같은 규칙으로 선택 시작점에 놓인다(editor Spec §24.5 — Compose 텍스트 필드의 끝
    //   착지와는 다르다). 잘라내기·붙여넣기·삭제는 각자의 명령(`DeleteSelection`/`InsertText`)
    //   이 이미 collapse 하므로 멱등 호출이다. SelectAll 은 `EditorCommand.SelectPageText` 를
    //   직접 dispatch 하고(host 무관, editor Spec §24.8) 소거 호출을 건너뛴다(editor Spec §24.4,
    //   editor Spec §24.5 의 유일한 예외) — 방금 세운 선택을 즉시 접지 않기 위함이다. IME 조합 확정(전체 선택 앞) ·
    //   버퍼 초기화(복사 제외, 끝)도 같은 메서드가 지킨다.
    // dismiss hub([EditorCommandHub.onTextContextMenuDismiss]) — Popup 밖 tap 등 닫기 전용 경로. 텍스트 메뉴 호출부는 골격이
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
    val onTextContextMenuAction: (TextContextMenuAction) -> Unit = commandHub::onTextContextMenuAction
    val onTextContextMenuDismiss: () -> Unit = commandHub::onTextContextMenuDismiss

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
    //   element 신호가 null 이면 gated=raw 라 둘째 disjunct 도 같다. 본문([EditorCommandHub.onMenuBack])의 두 호출
    //   (element 메뉴 닫기, `editorViewModel.collapseSelectionIfActive()`)은 조건 없이 항상 실행되고 둘 다 멱등이므로
    //   '텍스트 신호만 남아 재표출' 도 성립하지 않는다.
    // ============================================================================
    BackHandler(enabled = activeContextMenuRequest != null || textContextMenuRequest != null) {
        commandHub.onMenuBack()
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
    // 올가미 묶음 선택 — IME 세션 관측의 element 선택에 더한다(묶음 선택 중 하드웨어 키가 텍스트로 가지 않게).
    val lassoSelectionState = sessionParts.lassoController.selection.collectAsState()
    val lassoSelected by remember(lassoSelectionState) { derivedStateOf { lassoSelectionState.value != null } }

    // ============================================================================
    // 선택 수명 효과 — element 선택 · 텍스트 선택 · element 메뉴 · 입력 모드 · 이미지 배치 모드의 관측을
    //   [SelectionLifecycleEffects] 가 [selectionPolicy] 로 전한다(규칙과 근거는 그 정책의 메서드 KDoc).
    //   이 자리(루트 본문, IME 세션 효과 앞)에서 부른다 — 같은 프레임의 "선택 접기 → 조합 확정" 순서를 지킨다.
    //   텍스트 선택은 접힘 여부 하나만 키로 넘긴다(루트가 선택 범위를 읽는 선택 수명 쪽 유일한 자리).
    // ============================================================================
    SelectionLifecycleEffects(
        policy = selectionPolicy,
        selectedShapeId = selectedShapeId,
        selectedImageId = selectedImageId,
        selectionCollapsed = selection.isCollapsed,
        elementMenuRequest = activeContextMenuRequest,
        textMenuRequest = textContextMenuRequest,
        inputMode = inputMode,
        placementActive = placementActive,
        onInputModeApplied = elementEdit::onInputModeApplied,
    )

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
    // 으로 바이트를 읽고, 형식 판별 · 픽셀 크기 · 다시 부호화는 이미지 수용 포트(ImageIntake)가 한다 —
    // EditorScreen 의 SAF launcher 는 URI 만 dispatch. ByteArray 변환은 ImageViewModel 안 IO thread 영역,
    // ContentResolver SSoT 는 ViewModelModule 의 ImageViewModel factory 가 주입하는 `androidContext()` 의
    // 것이다(EditorScreen 의 LocalContext.current 의존 0).
    //
    // ## 준비 실패 알림
    // 고른 이미지를 받아들이지 못하면([PlacementPrepareResult.UNREADABLE]) 편집 화면 Snackbar 로 한 줄 알린다
    // ([imagePlacementPrepareMessage]). 완료 콜백은 composition 밖(준비 코루틴의 마무리)에서 불리므로 composition 의
    // 코루틴 스코프에서 띄운다. 취소는 알리지 않는다.
    // ============================================================================
    // 편집 화면 Snackbar host — dispatch 결과 알림(아래 lastOutcome)과 이미지 준비 실패 알림이 함께 쓴다.
    val snackbarHostState = remember { SnackbarHostState() }
    val imagePlacementNoticeScope = rememberCoroutineScope()
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { contentUri ->
            imageViewModel.prepareImagePlacement(contentUri) { result ->
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "Image placement prepare result=$result: uri=$contentUri")
                }
                imagePlacementPrepareMessage(result)?.let { message ->
                    imagePlacementNoticeScope.launch { snackbarHostState.showSnackbar(message) }
                }
            }
        }
    }


    // 대기 서식 — 서식 표시 파생(본문 [EditorScreenBody])이 읽는다. 수집은 이 자리(효과 순서), 읽기는 본문 스코프.
    val pendingFormatState = editorViewModel.pendingFormat.collectAsState()

    // lastOutcome Snackbar.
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
    //   BasicTextField 가 sibling — [EditorScreenBody] 의 Box).
    //   composing buffer(`TextFieldValue`)는 [ImeInputCoordinator] 가 단일 소유하며,
    //   EditorScreen 은 [imeCoordinator] 로 hoist 한다 (별도 ViewModel 미신설).
    //
    // ## imeFocusRequester (IME 기본 focus 소유자)
    // - `imeFocusRequester` 는 invisible BasicTextField 전용 FocusRequester 로, 이 필드가 편집
    //   화면의 **IME 기본 focus 소유자**다. Row 는 focus 에 참여하지 않는다. 편집형 양보 claim
    //   보유자(mm 필드 등)가 focus 를 쥔 동안은 재요청이 억제되어 그 필드가 focus 를 유지한다.
    // - EditorInputLayer(tap 경로) 의 onTapDispatched 가 세션을 활성화한다([ImeSessionController.activate]) —
    //   IME 기본 focus 소유자의 focus 요청은 세션 활성 전이 effect(editor Spec §18.3)가 수행한다.
    //
    // ## focus 획득/재획득 결선
    // - `LaunchedEffect(Unit)` — first composition 시점 IME 필드가 focus 를 점유한다.
    // - `.onFocusChanged` → `imeHasFocus` state → [ImeFocusReclaimEffect] — 재획득은 Compose
    //   focus 축만 본다. window focus 축은 재획득 대상이 아니며 별도 window 표면 대부분(컨텍스트
    //   메뉴 Popup 등)은 non-focusable 로 두어 IME 타깃·키 채널이 Activity window 를 떠나지
    //   않게 한다(editor Spec §18.7). 모달 카드 창(`ModalCardWindow` — 색상 팔레트 · 수식 편집
    //   패널)은 이 전제의 명시 예외다 — focus 를 갖는 전체 창이라, 열린 동안 키·IME 는 그 창이 받고 활동 window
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
    // [ImeSessionController.active] 가 BasicTextField 의 readOnly 를 켜고 끈다(ADR-0105) — focus 결선
    //   (위 focus 획득/재획득 절)과는 독립된 축이다. [ImeSessionController.activate] /
    //   [ImeSessionController.deactivate] 가 유일한 write 경로다.
    // ================================================================================


    // IME focusRequester — 편집 화면의 IME 기본 focus 소유자. 호스트가 만든 진입 홀더의 것을
    //   쓴다 — 호스트의 진입 리다이렉트가 같은 요청자로 빈 focus 진입을 보낸다.
    val imeFocusRequester = focusEntry.imeFocusRequester

    // IME 필드 focus 상태 — 조건부 재획득 판정([shouldReclaimImeFocus])의 원천 입력.
    val imeHasFocusState = remember { mutableStateOf(false) }
    val imeHasFocus by imeHasFocusState

    // 편집형 양보(claim) 신호 — SSoT. 생산자는 세 갈래다: LayoutTab 의 여백 4면·용지 CUSTOM
    // 2필드가 4홉 콜백(MmTextField→MarginInputFields/PageSizeInputFields→LayoutTab→
    // ToolbarPanel→EditorScreen)으로, HomeTab 의 줄 간격 칸이 3홉 콜백(LineSpacingField→HomeTab→
    // ToolbarPanel→EditorScreen)으로 focus 실전이형 관용구(Modifier.editableFocusClaim)를 쓰고,
    // 색상 팔레트 모달 창(HomeTab/DrawTab/InsertTab→ColorPaletteSelector→PaletteModalWindow)이
    // 컴포지션 수명형 관용구(EditableFocusClaimHold)로, 수식 편집 패널 창(EditorCanvas 의
    // FormulaPanelBinding.onFocusClaimChanged → FormulaPanelHost → ModalCardWindow)이 같은 관용구로
    // 같은 카운터에 합류한다(창이 열린 동안 내내 양보 1 — 하단 ToolbarPanel · EditorCanvas 호출부 참조). 카운터는 호스트가 만든 진입 홀더에 있다 —
    // 호스트의 진입 리다이렉트도 같은 카운터로 진입을 판정한다.
    val editableFocusClaimState = focusEntry.claimState

    // 색상 팔레트 스포이드의 효과 없는 문서 그림 provider — 편집 캔버스가 등록하고(이탈 시 null),
    //   툴바 패널 → HOME · DRAW · INSERT → 팔레트 다섯 곳까지 그대로 내린다. 이 화면은 값을 만들지
    //   않고 중계만 한다.
    val documentColorSnapshotProviderState = remember { mutableStateOf<(suspend () -> DocumentColorSnapshot?)?>(null) }

    // 명령 뒤 화면 유지 앵커 provider — 편집 캔버스가 등록하고(이탈 시 null), 페이지 삭제 · LAYOUT
    //   적용 직전에 이 화면이 불러 그 순간의 화면 중앙 자리를 ViewModel 에 싣는다(ADR-0234). null
    //   (측정 전 · 미등록)이면 화면 유지 없이 현행 커서 추종이다.
    val viewportAnchorProviderState = remember { mutableStateOf<(() -> ViewportHoldAnchor?)?>(null) }

    // IME 세션 활성 축(editor Spec §18.8) — 세션 객체([ImeSessionController])는 명령 허브와 함께 위에서 만든다. 비텍스트 트리거
    //   관측은 [ImeSessionEffects] 가 이 자리(루트 본문, 선택 수명 효과 뒤)에서 controller 에 전한다.
    val imeSessionActive = imeSession.active
    val formulaPanelKeyboard = LocalSoftwareKeyboardController.current
    ImeSessionEffects(
        controller = imeSession,
        sessionActive = imeSessionActive,
        imeCoordinator = imeCoordinator,
        imeHasFocus = imeHasFocus,
        imeFocusRequester = imeFocusRequester,
        editableFocusClaimState = editableFocusClaimState,
        editableFocusClaims = editableFocusClaimState.claims,
        elementSelected = selectedShapeId != null || selectedImageId != null || lassoSelected,
        anyElementTransformActive = anyElementTransformActive,
        strokeReleases = strokeReleases,
        eraserReleases = eraserReleases,
        density = LocalDensity.current,
        onFormulaPanelResumed = {
            formulaPanelKeyboard?.show()
            imeCoordinator.resetBuffer()
        },
    )
    // 수식 편집 패널이 앱 안에서 닫히면(열 때 세션이 켜져 있었을 때) 문서 입력 세션을 다시 켠다(ADR-0291). 닫힘 신호는 세션
    //   상태기계에 재개 대기만 세운다 — 켜는 판정(양보 0 · 활동 창 focus · 패널 키보드 하강 관측)과 해제 규칙은 상태기계가,
    //   켠 직후의 키보드 표출 · 버퍼 초기화는 위 효과 열의 콜백이 한다.
    val formulaPanelViewModel = sessionParts.formulaPanelViewModel
    LaunchedEffect(formulaPanelViewModel) {
        formulaPanelViewModel.closed.collect { closed -> imeSession.onFormulaPanelClosed(closed.resumeImeSession) }
    }
    // 패널 열림 여부를 호스트에 알린다 — 호스트가 열린 동안 편집 화면 크기를 연 순간 그대로 고정한다(ADR-0292). 열림 여부
    //   흐름만 수집해 패널 입력(소스 칸 글자마다 바뀌는 상태)이 이 루트를 재구성하지 않게 한다. 닫힘 처분 중도 열림이다.
    val currentOnFormulaPanelOpenChanged by rememberUpdatedState(onFormulaPanelOpenChanged)
    LaunchedEffect(formulaPanelViewModel) {
        formulaPanelViewModel.state.map { it != null }.distinctUntilChanged().collect { open -> currentOnFormulaPanelOpenChanged(open) }
    }


    // 화면 트리 — 본문([EditorScreenBody])과 하단 중앙 Snackbar. 편집 진입 호스트의 Scaffold 가 창 인셋을 이미 소비하므로
    //   본문에 덧댈 인셋 여백은 없다.
    Box(modifier = modifier.fillMaxSize()) {
        EditorScreenBody(
            editorViewModel = editorViewModel,
            editorDependencies = editorDependencies,
            sessionParts = sessionParts,
            toolState = toolState,
            commandHub = commandHub,
            selectionPolicy = selectionPolicy,
            imeSession = imeSession,
            imeSessionActive = imeSessionActive,
            imeCoordinator = imeCoordinator,
            focusEntry = focusEntry,
            imeHasFocusState = imeHasFocusState,
            document = document,
            cursor = cursor,
            selectionState = selectionState,
            pendingFormatState = pendingFormatState,
            currentPageIndex = currentPageIndex,
            currentPageSettingsState = currentPageSettingsState,
            pageJumpRequestState = pageJumpRequestState,
            currentPageIdState = currentPageIdState,
            navigatePage = ::navigatePage,
            revealRequestState = revealRequestState,
            viewportHoldRequestState = viewportHoldRequestState,
            viewportAnchorProviderState = viewportAnchorProviderState,
            documentColorSnapshotProviderState = documentColorSnapshotProviderState,
            canDeleteCurrentPageState = canDeleteCurrentPageState,
            pendingDeleteTargetState = pendingDeleteTargetState,
            selectedMarginPresetState = selectedMarginPresetState,
            placementActive = placementActive,
            anyElementTransformActive = anyElementTransformActive,
            imageTransformMode = imageTransformMode,
            panelShapeTypeState = panelShapeTypeState,
            panelShapeStyleState = panelShapeStyleState,
            panelImageStyleState = panelImageStyleState,
            selectedShapeElementState = selectedShapeElementState,
            selectedImageElementState = selectedImageElementState,
            imagePickerLauncher = imagePickerLauncher,
            activeContextMenuRequest = activeContextMenuRequest,
            selectedElementMenuActions = selectedElementMenuActions,
            selectedElementMenuActionIsEnabled = selectedElementMenuActionIsEnabled,
            selectedEnabledReorders = selectedEnabledReorders,
            onSelectedElementDelete = onSelectedElementDelete,
            onSelectedElementCrop = onSelectedElementCrop,
            onSelectedElementReorder = onSelectedElementReorder,
            onSelectedElementMenuReorder = onSelectedElementMenuReorder,
            onSelectedElementDismiss = onSelectedElementDismiss,
            textContextMenuRequest = textContextMenuRequest,
            renderedTextContextMenuRequest = renderedTextContextMenuRequest,
            textContextMenuActions = textContextMenuActions,
            canPasteFromHost = canPasteFromHost,
            onTextContextMenuAction = onTextContextMenuAction,
            onTextContextMenuDismiss = onTextContextMenuDismiss,
            onCutAction = onCutAction,
            onCopyAction = onCopyAction,
            onPasteAction = onPasteAction,
            pageFlowAxis = pageFlowAxis,
            rotationSnapEnabled = rotationSnapEnabled,
            imeShrinkPx = imeShrinkPx,
            initialViewportAnchor = initialViewportAnchor,
            onViewportAnchorCaptured = onViewportAnchorCaptured,
            recentColors = recentColors,
            onRecentColorUsed = onRecentColorUsed,
            elementEdit = elementEdit,
        )
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }
}

/**
 * 편집 화면 본문 — 3단 레이아웃(페이지 썸네일 · 콘텐츠 캔버스 · 툴바 패널), 페이지 삭제 확인 대화상자, IME 통로 필드와 그 공통
 * 조상의 키 처리 인터셉터. [EditorScreen] 이 조립한 상태 · 명령을 받아 그린다.
 *
 * # 재구성 스코프
 *
 * non-inline composable 이라 자기 재구성 스코프를 갖는다 — 이 본문만 읽는 상태가 바뀌면 [EditorScreen] 루트는 다시 구성되지 않는다.
 * 그래서 인자는 읽는 자리를 보존하는 형태로 받는다:
 * - 루트가 composition 에서 읽지 않는 위임 State(삭제 가능 여부 · 되돌림 요청 · 화면 유지 요청 · 패널 표시값 3종 · 대기 서식)와 선택
 *   범위는 `State` 로 받아 이 본문에서 읽는다
 * - 이 본문이 쓰거나 콜백에서 호출 순간에 읽는 상태(사이드바 이동 요청 · 현재 페이지 · IME 필드 focus · 삭제 확인 대상 · 여백 프리셋 ·
 *   화면 유지 앵커 · 스포이드 공급자)는 `MutableState` 로 받는다
 * - 루트가 이미 composition 에서 읽는 값(문서 · 커서 · 배치 모드 · 메뉴 신호 등)과 안정 객체 · 콜백은 값으로 받는다. 입력 모드 · 손가락
 *   펜 · 펜 설정 · 도구별 기억은 도구 상태 객체에서 이 본문이 읽는다
 *
 * 재구성 계측 구간 [TraceSectionNames.COMPOSE_EDITOR_SCREEN_CONTENT] 를 본문 첫 줄에 둔다. 선택 범위를 읽는 파생 두 개(서식 표시 ·
 * 텍스트 메뉴 전체 선택 가능 판정)는 이 본문에 있다 — 루트의 선택 범위 읽기는 선택 수명 효과의 인자 하나뿐이다.
 */
@Composable
private fun EditorScreenBody(
    editorViewModel: EditorViewModel,
    editorDependencies: EditorDependencies,
    sessionParts: EditorSessionParts,
    toolState: EditorToolState,
    commandHub: EditorCommandHub,
    selectionPolicy: SelectionLifecyclePolicy,
    imeSession: ImeSessionController,
    imeSessionActive: Boolean,
    imeCoordinator: ImeInputCoordinator,
    focusEntry: EditorFocusEntry,
    imeHasFocusState: MutableState<Boolean>,
    document: Document,
    cursor: Cursor,
    selectionState: State<Selection>,
    pendingFormatState: State<TextFormatPatch?>,
    currentPageIndex: Int,
    currentPageSettingsState: CurrentPageSettings,
    pageJumpRequestState: MutableState<PageId?>,
    currentPageIdState: MutableState<PageId?>,
    navigatePage: (PageNavRequest) -> Unit,
    revealRequestState: State<RevealRequest?>,
    viewportHoldRequestState: State<ViewportHoldRequest?>,
    viewportAnchorProviderState: MutableState<(() -> ViewportHoldAnchor?)?>,
    documentColorSnapshotProviderState: MutableState<(suspend () -> DocumentColorSnapshot?)?>,
    canDeleteCurrentPageState: State<Boolean>,
    pendingDeleteTargetState: MutableState<DeletePageTarget?>,
    selectedMarginPresetState: MutableState<MarginPreset?>,
    placementActive: Boolean,
    anyElementTransformActive: Boolean,
    imageTransformMode: ElementTransformMode,
    panelShapeTypeState: State<ShapeType>,
    panelShapeStyleState: State<ShapeStyle>,
    panelImageStyleState: State<ImageStyle?>,
    selectedShapeElementState: State<ShapeElement?>,
    selectedImageElementState: State<ImageElement?>,
    imagePickerLauncher: ManagedActivityResultLauncher<String, Uri?>,
    activeContextMenuRequest: ContextMenuRequest?,
    selectedElementMenuActions: List<SelectedElementMenuAction>,
    selectedElementMenuActionIsEnabled: (SelectedElementMenuAction) -> Boolean,
    selectedEnabledReorders: Set<OverlayReorder>?,
    onSelectedElementDelete: () -> Unit,
    onSelectedElementCrop: () -> Unit,
    onSelectedElementReorder: (OverlayReorder) -> Unit,
    onSelectedElementMenuReorder: (OverlayReorder) -> Unit,
    onSelectedElementDismiss: () -> Unit,
    textContextMenuRequest: TextContextMenuRequest?,
    renderedTextContextMenuRequest: TextContextMenuRequest?,
    textContextMenuActions: List<TextContextMenuAction>,
    canPasteFromHost: () -> Boolean,
    onTextContextMenuAction: (TextContextMenuAction) -> Unit,
    onTextContextMenuDismiss: () -> Unit,
    onCutAction: () -> Unit,
    onCopyAction: () -> Unit,
    onPasteAction: () -> Unit,
    pageFlowAxis: PageFlowAxis,
    rotationSnapEnabled: Boolean,
    imeShrinkPx: () -> Int,
    initialViewportAnchor: ViewportAnchor?,
    onViewportAnchorCaptured: (ViewportAnchor?) -> Unit,
    recentColors: List<Int>,
    onRecentColorUsed: (Int) -> Unit,
    elementEdit: ElementEditActions,
) {
    // 재구성 계측 — 이 본문이 실행될 때마다 구간 하나
    trace(TraceSectionNames.COMPOSE_EDITOR_SCREEN_CONTENT) {}
    val handwritingViewModel = sessionParts.handwritingViewModel
    val shapeViewModel = sessionParts.shapeViewModel
    val imageViewModel = sessionParts.imageViewModel
    val elementControllers = sessionParts.elementControllers
    val imeFocusRequester = focusEntry.imeFocusRequester
    val editableFocusClaimState = focusEntry.claimState
    val inputMode by toolState::inputMode
    val fingerAsPenEnabled by toolState::fingerAsPenEnabled
    val penConfig by toolState::penConfig
    val penToolMemory by toolState::penToolMemory
    val selection by selectionState
    val canDeleteCurrentPage by canDeleteCurrentPageState
    val revealRequest by revealRequestState
    val viewportHoldRequest by viewportHoldRequestState
    val panelShapeType by panelShapeTypeState
    val panelShapeStyle by panelShapeStyleState
    val panelImageStyle by panelImageStyleState
    var imeHasFocus by imeHasFocusState
    var pageJumpRequest by pageJumpRequestState
    var pendingDeleteTarget by pendingDeleteTargetState
    var selectedMarginPreset by selectedMarginPresetState
    val documentColorSnapshotProvider by documentColorSnapshotProviderState
    val viewportAnchorProvider by viewportAnchorProviderState

    // formattingState derive — 선택이 있으면 선택 범위 서식 요약(방향 무관, 섞이면 혼합),
    //   없으면 커서 위치 서식에 pendingFormat 을 overlay 한다. collapsed 서식 토글은 텍스트
    //   입력 전에도(Document 무변화) toolbar 에 즉시 반영된다.
    val pendingFormat by pendingFormatState
    val formattingState = remember(document, cursor, selection, pendingFormat) {
        deriveFormattingViewState(document, cursor, selection, pendingFormat)
    }

    // 텍스트 메뉴 항목 활성 술어 — 항목 · 렌더 게이트 파생과 그 근거는 [EditorScreen] 의 텍스트 context menu 절.
    // canPaste 는 메뉴 신호([textContextMenuRequest]) 당 1회만 평가한다 — 술어 람다 안에서 매
    // 호출마다 재평가하면(Copy 항목 평가 시에도 eager) recomposition 마다 ClipboardManager Binder
    // 조회가 중복 발생한다.
    //   Caret 메뉴는 element 클립이 시스템 클립보드의 최신이어도 붙여넣기를 켠다(누른 점에 element 를 붙인다).
    val canPaste = remember(textContextMenuRequest) {
        canPasteFromHost() || (textContextMenuRequest == TextContextMenuRequest.Caret && elementEdit.hasLatestClip())
    }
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

    // IME keyboard controller.
    //   EditorInputLayer(tap 경로) onTapDispatched callback
    //   에서 keyboardController?.show() 를 호출하여 cascading 한다.
    val keyboardController = LocalSoftwareKeyboardController.current

    // composing 활성 시 강제 commit (text 보존) — [ImeInputCoordinator.finalizeComposingIfActive]
    //   위임. composing 중 커서 이동 / Undo 가 발생하면 composing buffer 와 EditorEngine 커서
    //   위치가 불일치하여 데이터 손상이 발생할 수 있다. 편집형 양보(claim) 보유자가 focus 를 쥔
    //   상태에서는 이 guard 를 건너뛴다 — 문서 편집 상태가 아니므로 문서 composing buffer 를
    //   건드릴 이유가 없다([handleEditorPreviewKey] 참조).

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
                    AndroidLogger.debug(
                        EDITOR_SCREEN_LOG_TAG,
                        "selLifecycle key arrived key=${keyEvent.key} type=${keyEvent.type}"
                    )
                }
                // 이미지 배치 모드의 Esc — 배치만 취소하고 키를 소비한다(다른 키는 아래 처분 그대로).
                if (placementActive && keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Escape) {
                    imageViewModel.cancelPlacement()
                    return@onPreviewKeyEvent true
                }
                // 문서 키 라우팅 판정 — KeyDown · 편집형 필드 미focus 일 때 Ctrl 조합 · bare 키의 라우팅을 한 번만 산출해 아래
                //   element 경로와 비활성 세션 처분이 함께 쓴다(handleEditorPreviewKey 는 같은 판정을 자기 안에서 한 번 더 한다).
                val documentKeyDown = keyEvent.type == KeyEventType.KeyDown &&
                    !isEditableFieldFocused(editableFocusClaimState.claims, imeHasFocus)
                val ctrlAction = if (documentKeyDown && keyEvent.isCtrlPressed) {
                    resolveCtrlShortcut(
                        key = keyEvent.key,
                        shiftPressed = keyEvent.isShiftPressed,
                        transformActive = anyElementTransformActive,
                        isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0,
                        editableFieldFocused = false,
                    )
                } else null
                val bareRoute = if (documentKeyDown && !keyEvent.isCtrlPressed) {
                    resolveBareKeyRoute(
                        key = keyEvent.key,
                        utf16CodePoint = keyEvent.utf16CodePoint,
                        editableFieldFocused = false,
                        shiftPressed = keyEvent.isShiftPressed,
                    )
                } else null
                // element 경로 키(editor Spec §38) — element 선택의 잘라내기 · 복사 · 삭제와 element 클립 붙여넣기는 텍스트 경로 ·
                //   비활성 세션 처분보다 먼저 판정한다(element 선택 중에는 세션이 꺼져 있어 그 처분이 키를 삼킨다).
                if (documentKeyDown) {
                    val elementKey = resolveElementKeyAction(
                        ctrl = ctrlAction,
                        bare = bareRoute,
                        key = keyEvent.key,
                        transformActive = anyElementTransformActive,
                        elementSelected = elementEdit.hasSelection(),
                        latestClip = elementEdit::hasLatestClip,
                    )
                    if (elementKey != null) {
                        when (elementKey) {
                            ElementKeyAction.Cut -> elementEdit.cutSelection()
                            ElementKeyAction.Copy -> elementEdit.copySelection()
                            ElementKeyAction.Paste -> elementEdit.pasteAtCurrentPage()
                            ElementKeyAction.Delete -> elementEdit.deleteSelection()
                        }
                        return@onPreviewKeyEvent true
                    }
                }
                // 비활성 세션 키 처분(editor Spec §18.8) — KeyDown · 편집형 필드 미focus · 세션 비활성일 때만 판정한다. 위에서
                //   산출한 라우팅을 분류만 하는 순수 조립이며, Swallow 만 여기서 소비하고 Delegate/Untouched 는 그대로
                //   handleEditorPreviewKey 로 흘러 오늘과 동일하게 처리된다.
                // 세션 활성은 키 도착 시점 값으로 읽는다(재구성 전 같은 프레임의 키도 최신 값)
                if (documentKeyDown && !imeSession.active) {
                    val disposition = resolveInactiveSessionKeyDisposition(ctrl = ctrlAction, bare = bareRoute)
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
                            AndroidLogger.debug(
                                EDITOR_SCREEN_LOG_TAG,
                                "Key dispatched: key=${keyEvent.key} command=$command"
                            )
                        }
                        editorViewModel.dispatch(command)
                    },
                    onFinalizeComposing = imeCoordinator::finalizeComposingIfActive,
                    onResetBuffer = imeCoordinator::resetBuffer,
                    onPageNavigate = navigatePage,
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
            modifier = Modifier.fillMaxSize()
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

            // 중앙: EditorCanvas — 편집 세션(ViewModel 4종 · element 제어 · 렌더 · 산출 협력자)은 필수 묶음이라 입력 계층 ·
            //   시각 레이어가 늘 마운트된다.
            // 편집 캔버스 인자 묶음 — 묶음은 equals 가 없어(참조 동일성) remember 로 만들고, 키는 묶음이 담는 composition 값
            //   전부다(키가 빠지면 묶음 안 람다가 옛 값에 고착된다). 프레임 값은 묶음에 넣지 않는다(캔버스가 provider 로 읽는다).
            val canvasSession = remember(sessionParts, editorDependencies, editorViewModel) {
                EditorCanvasSession(
                    editorViewModel = editorViewModel,
                    handwritingViewModel = sessionParts.handwritingViewModel,
                    shapeViewModel = sessionParts.shapeViewModel,
                    imageViewModel = sessionParts.imageViewModel,
                    elementControllers = sessionParts.elementControllers,
                    lassoController = sessionParts.lassoController,
                    collaborators = EditorCanvasCollaborators(
                        renderingPipeline = editorDependencies.renderingPipeline,
                        layoutEngine = editorDependencies.layoutEngine,
                        strokeRenderer = editorDependencies.strokeRenderer,
                        shapeRenderer = editorDependencies.shapeRenderer,
                        imageRenderer = editorDependencies.imageRenderer,
                        screenOriginalBitmaps = editorDependencies.screenOriginalBitmaps,
                        viewportCalculatorFor = editorDependencies::viewportCalculatorFor,
                        inputCoordinateResolverFor = editorDependencies::inputCoordinateResolverFor,
                    ),
                )
            }
            val eraserTip = eraserTipConfig(penConfig, penToolMemory)
            val lassoKinds = toolState.lassoKinds
            val canvasPen = remember(fingerAsPenEnabled, penConfig, eraserTip, lassoKinds) {
                CanvasPenState(
                    fingerAsPenEnabled = fingerAsPenEnabled,
                    penConfig = penConfig,
                    eraserTipConfig = eraserTip,
                    lassoKinds = lassoKinds
                )
            }
            val canvasElementMenu = remember(
                activeContextMenuRequest, selectedElementMenuActions, selectedElementMenuActionIsEnabled,
                onSelectedElementDelete, onSelectedElementCrop, onSelectedElementMenuReorder, onSelectedElementDismiss, elementEdit
            ) {
                ElementMenuBinding(
                    request = activeContextMenuRequest,
                    actions = selectedElementMenuActions,
                    isActionEnabled = selectedElementMenuActionIsEnabled,
                    onDelete = onSelectedElementDelete,
                    onCrop = onSelectedElementCrop,
                    onReorder = onSelectedElementMenuReorder,
                    onDismiss = onSelectedElementDismiss,
                    onCut = { elementEdit.cutSelection() },
                    onCopy = { elementEdit.copySelection() },
                )
            }
            // 올가미 메뉴 — 묶음 메뉴 실행 · 닫기와 붙여넣기 메뉴(위치는 [ElementEditActions.pasteMenuAt] Compose 상태).
            val lassoPasteMenuAt = elementEdit.pasteMenuAt
            val canvasLassoMenu = remember(elementEdit, lassoPasteMenuAt, sessionParts) {
                LassoMenuBinding(
                    onBundleAction = elementEdit::onBundleMenuAction,
                    onBundleDismiss = sessionParts.lassoController::dismissMenu,
                    pasteMenuAt = lassoPasteMenuAt,
                    onPaste = elementEdit::onPasteMenuPaste,
                    onPasteDismiss = elementEdit::onPasteMenuDismiss,
                    onLongPress = elementEdit::onLassoLongPress,
                )
            }
            val canvasTextMenu = remember(
                renderedTextContextMenuRequest, textContextMenuActions, textContextMenuActionEnabled,
                onTextContextMenuAction, onTextContextMenuDismiss
            ) {
                // 텍스트 메뉴 동작 — IME 조합 확정 · 버퍼 초기화 규율까지 허브 메서드가 지킨다([EditorCommandHub.onTextContextMenuAction]).
                //   렌더 게이트 값([renderedTextContextMenuRequest], gated)을 넘긴다 — element 메뉴와의 표출 상호배제(editor Spec
                //   §24.4 게이트 6번)가 이 값 하나로 캔버스에 반영된다.
                TextMenuBinding(
                    request = renderedTextContextMenuRequest,
                    actions = textContextMenuActions,
                    isActionEnabled = textContextMenuActionEnabled,
                    onAction = onTextContextMenuAction,
                    onDismiss = onTextContextMenuDismiss,
                )
            }
            val focusManager = LocalFocusManager.current
            val canvasInput = remember(imeSession, imeCoordinator, keyboardController, focusManager, editableFocusClaimState, imeHasFocusState) {
                CanvasInputCallbacks(
                    // tap — 세션 활성화 · IME 표출 폴백 · buffer reset. focus 요청은 이 콜백에 없다 — 세션 활성 전이가 composition
                    //   에 반영된 뒤 [ImeSessionEffects] 의 세션 활성 focus 요청(editor Spec §18.3)이 한다(이미 Active 면 무발화).
                    //   show() 는 IME 인셋 하강 에지를 관측하지 못하는 기기의 표출 폴백이다. reset 은 다음 onValueChange 가
                    //   oldText="" 로 시작하게 해 ImeTextDiff suffix-stripping 의 정확한 diff 를 보장한다.
                    onTapDispatched = {
                        imeSession.activate(ImeSessionTrigger.TAP)
                        keyboardController?.show()
                        imeCoordinator.resetBuffer()
                        if (BuildConfig.DEBUG) {
                            AndroidLogger.debug(
                                EDITOR_SCREEN_LOG_TAG,
                                "onTapDispatched: keyboardController.show + buffer reset; " +
                                    "focus request deferred to session effect"
                            )
                        }
                    },
                    onTapOutsidePage = { imeSession.deactivate(ImeSessionTrigger.TAP_OUTSIDE_PAGE) },
                    // 커서 · 선택이 바뀌기 직전(탭 · long-press · 다중 탭 · element 잡기 · tap · 컨텍스트 메뉴 · 획 시작) — 툴바의
                    //   편집형 칸(줄 간격 · 여백 · 용지 mm)이 focus 를 쥐고 있으면 focus 를 해제해 그 칸의 blur 확정을 지금 실행한다.
                    //   칸 확정은 같은 focus 이벤트 안에서 dispatch 되고 양보 해제의 선택 접기는 다음 프레임 효과라, 칸에 친 값은
                    //   편집을 시작할 때의 선택에 적용된 뒤 조작이 커서 · 선택을 바꾼다(editor Spec §18.2).
                    onSelectionChanging = {
                        if (isEditableFieldFocused(editableFocusClaimState.claims, imeHasFocusState.value)) {
                            focusManager.clearFocus()
                        }
                    },
                    // IME 동기 훅 2개 — TextLongPress → SelectWordAt dispatch 직전/직후(방향키 경로 onFinalizeComposing ·
                    //   onResetBuffer 와 동형).
                    onTextSelectionDispatching = { imeCoordinator.finalizeComposingIfActive() },
                    onTextSelectionDispatched = {
                        imeCoordinator.resetBuffer()
                        imeSession.activate(ImeSessionTrigger.LONG_PRESS)
                    },
                    // 수식 tap — 커서 배치 대신 그 수식의 편집 패널(ADR-0290). 닫힐 때 세션 재개 여부는 지금 세션 상태로 정한다.
                    onFormulaTapped = { target -> sessionParts.formulaPanelViewModel.openEdit(target, imeSession.active) },
                )
            }
            // 수식 편집 패널 결선 — 상태 · 카드 입력 · 닫기 · 패널 창의 양보(편집형 양보 카운터로 올린다).
            val formulaPanelState by sessionParts.formulaPanelViewModel.state.collectAsState()
            val formulaRenderer: FormulaRenderer = koinInject()
            val canvasFormulaPanel = remember(formulaPanelState, sessionParts.formulaPanelViewModel, formulaRenderer, editableFocusClaimState) {
                val panel = sessionParts.formulaPanelViewModel
                FormulaPanelBinding(
                    state = formulaPanelState,
                    formulaRenderer = formulaRenderer,
                    onSourceChanged = panel::onSourceChanged,
                    onDisplayChanged = panel::onDisplayChanged,
                    onClose = panel::close,
                    onFocusClaimChanged = editableFocusClaimState::onClaimChanged,
                )
            }
            val canvasViewportRequests = remember(pageJumpRequest, revealRequest, viewportHoldRequest, initialViewportAnchor) {
                ViewportRequests(
                    pageJump = pageJumpRequest,
                    reveal = revealRequest,
                    hold = viewportHoldRequest,
                    restoreAnchor = initialViewportAnchor,
                )
            }
            val canvasViewportCallbacks = remember(
                editorViewModel, onViewportAnchorCaptured, imeShrinkPx,
                pageJumpRequestState, viewportAnchorProviderState, currentPageIdState, documentColorSnapshotProviderState
            ) {
                ViewportCallbacks(
                    // 사이드바 ↔ 뷰포트 양방향 채널 — 점프 요청 소진은 로컬 상태를 직접 지우고, 되돌림 · 화면 유지 요청 소진은
                    //   ViewModel 소유 상태라 ViewModel 메서드로 위임한다.
                    onPageJumpHandled = { pageJumpRequestState.value = null },
                    onRevealHandled = { editorViewModel.onRevealHandled() },
                    onViewportHoldHandled = { editorViewModel.onViewportHoldHandled() },
                    onViewportAnchorProviderChanged = { viewportAnchorProviderState.value = it },
                    onCurrentPageChanged = { currentPageIdState.value = it },
                    onViewportAnchorCaptured = onViewportAnchorCaptured,
                    onDocumentColorSnapshotProviderChanged = { documentColorSnapshotProviderState.value = it },
                    imeShrinkPx = imeShrinkPx,
                )
            }
            EditorCanvas(
                session = canvasSession,
                document = document,
                cursor = cursor,
                selection = selection,
                composingRange = composingRange,
                inputMode = inputMode,
                imeSessionActive = imeSessionActive,
                pageFlowAxis = pageFlowAxis,
                rotationSnapEnabled = rotationSnapEnabled,
                pen = canvasPen,
                elementMenu = canvasElementMenu,
                lassoMenu = canvasLassoMenu,
                textMenu = canvasTextMenu,
                input = canvasInput,
                viewportRequests = canvasViewportRequests,
                viewportCallbacks = canvasViewportCallbacks,
                formulaPanel = canvasFormulaPanel,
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
                onFormatToggled = commandHub::onFormatToggled,
                onFontSizeChanged = commandHub::onFontSizeChanged,
                onAlignmentChanged = commandHub::onAlignmentChanged,
                onLineSpacingChanged = commandHub::onLineSpacingChanged,
                onColorSelected = commandHub::onColorSelected,

                // 펜 설정 변경 — [EditorCommandHub.onPenConfigChanged](배치 모드 여부는 이 composition 의 값).
                onPenConfigChanged = { newConfig -> commandHub.onPenConfigChanged(newConfig, placementActive) },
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
                onShapeTypeChanged = { shapeType -> commandHub.onShapeTypeChanged(shapeType, placementActive) },
                onShapeStyleChanged = { shapeStyle ->
                    commandHub.onShapeStyleChanged(shapeStyle, selectedShapeElementState.value)
                },
                onImageStyleChanged = { imageStyle ->
                    commandHub.onImageStyleChanged(imageStyle, selectedImageElementState.value)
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

                // "수식 넣기" — 수식 하나만 고른 상태면 그 수식의 재편집, 아니면 넣는 자리에 새 수식(ADR-0289). 넣는 자리는 텍스트
                //   커서라 도형 도구가 무장돼 있으면 텍스트 입력으로 돌린다.
                onFormulaInsertRequested = {
                    if (inputMode != InputMode.TextInput) toolState.inputMode = InputMode.TextInput
                    val panel = sessionParts.formulaPanelViewModel
                    val selectedFormula = editorViewModel.selectedFormula()
                    if (selectedFormula != null) panel.openEdit(selectedFormula, imeSessionActive) else panel.openNew(imeSessionActive)
                },
                onImageInsertRequested = {
                    imagePickerLauncher.launch("image/*")
                    if (BuildConfig.DEBUG) {
                        AndroidLogger.debug(
                            EDITOR_SCREEN_LOG_TAG,
                            "Image picker launched (image/*)"
                        )
                    }
                },

                // 새 페이지 삽입 — [EditorCommandHub.onPageInsertRequested].
                onPageInsertRequested = commandHub::onPageInsertRequested,

                // 페이지 삭제(파괴적 삭제) + 조건부 확인 — [EditorCommandHub.onPageDeleteRequested] 가 확인이 필요한 대상을
                //   돌려주면 확인 대화상자(아래 DeletePageConfirmDialog)를 연다. 화면 유지 앵커는 바로 지울 때만 읽는다.
                onPageDeleteRequested = {
                    commandHub.onPageDeleteRequested { viewportAnchorProvider?.invoke() }?.let { pendingDeleteTarget = it }
                },
                canDeleteCurrentPage = canDeleteCurrentPage,

                // 겹침 층 순서 조정 (INSERT 탭 "순서" 섹션 — 주 진입점) — 활성 집합은
                //   context menu 와 같은 병합값([selectedEnabledReorders]), dispatch 는 같은
                //   hub([onSelectedElementReorder], 메뉴 경로의 dismiss 없이).
                enabledReorders = selectedEnabledReorders,
                onReorder = onSelectedElementReorder,

                currentPageSettings = displayedPageSettings,
                onPageSettingsChanged = { newPageSettings ->
                    commandHub.onPageSettingsChanged(displayedPageSettings, newPageSettings, viewportAnchorProvider?.invoke())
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
                onFingerAsPenEnabledChanged = { enabled -> commandHub.onFingerAsPenEnabledChanged(enabled, placementActive) },
                lassoKinds = toolState.lassoKinds,
                onLassoToolSelected = { commandHub.onLassoToolSelected(placementActive) },
                onLassoKindToggled = commandHub::onLassoKindToggled,

                // 편집형 양보(claim) 신호 수신 — LayoutTab 사용자 정의 여백 · 용지 mm 필드가 4홉으로,
                //   HomeTab 줄 간격 칸이 3홉으로 상향한 claim, 색상 팔레트 모달 창이 컴포지션 수명으로 쥐는 claim 을
                //   SSoT([editableFocusClaimState])에 반영한다.
                onFocusClaimChanged = editableFocusClaimState::onClaimChanged,

                // 툴바 탭 전환 — 실제 인덱스 전이에서만 호출된다(ToolbarPanel.selectTab).
                //   다른 편집 대상으로 옮겨가는 신호(모드 전환·element 선택 전이·element 메뉴
                //   성립)와 같은 부류라 활성 텍스트 selection 을 함께 소거한다.
                onTabSelected = { selectionPolicy.onToolbarTabSelected() },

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
                    commandHub.confirmPageDelete(target) { viewportAnchorProvider?.invoke() }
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
        // ([ImeSessionEffects] 의 세션 활성 focus 요청, editor Spec §18.3)가 활성이 composition 에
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
                    AndroidLogger.debug(
                        EDITOR_SCREEN_LOG_TAG,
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
 * 정렬 · 줄 간격(문단 서식)은 비-collapsed 선택이면 범위 문단들의 요약([SelectionFormat.summarizeParagraphs]
 * — 섞이면 `null`), 그 밖에는 커서 문단의 값이다(문단을 못 찾으면 기본값 LEFT · 1.0).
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
    val paragraphSummary = SelectionFormat.summarizeParagraphs(document, selection)
    val alignment = if (paragraphSummary != null) {
        paragraphSummary.alignment
    } else {
        paragraph?.format?.alignment ?: TextAlignment.LEFT
    }
    val lineSpacing = if (paragraphSummary != null) {
        paragraphSummary.lineSpacing
    } else {
        paragraph?.format?.lineSpacing ?: LineSpacingPresets.DEFAULT
    }

    SelectionFormat.summarize(document, selection)?.let { summary ->
        return FormattingViewState(
            isBold = summary.bold == true,
            isItalic = summary.italic == true,
            isUnderline = summary.underline == true,
            isStrikethrough = summary.strikethrough == true,
            fontSize = summary.fontSize?.let(FontSizePresets::fromHalfPoints),
            color = summary.color,
            customStartColor = summary.color ?: summary.leading.color,
            currentAlignment = alignment,
            currentLineSpacing = lineSpacing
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
        currentAlignment = alignment,
        currentLineSpacing = lineSpacing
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
 * @param outcome 최근 착지한 [ExecutionOutcome]. `null` 은 착지 이력 없음(초기 상태).
 * @return 사용자에게 보일 알림 문구. `null` 이면 알림 불필요 — 성공/무해 outcome 이거나
 *   `outcome` 자체가 `null` 인 경우다(무음).
 */
internal fun editorOutcomeMessage(outcome: ExecutionOutcome?): String? = when (outcome) {
    is ExecutionOutcome.PromotionFailed ->
        "페이지 격상 실패: ${outcome.cause.message ?: outcome.cause::class.simpleName}"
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

/**
 * 이미지 배치 준비 결과 → 편집 화면 Snackbar 문구. 알리지 않으면 `null`.
 *
 * 고른 이미지를 받아들이지 못했을 때([PlacementPrepareResult.UNREADABLE])만 알린다 — 성공은 배치 모드 진입이 곧 응답이고,
 * 취소는 사용자가 한 일이다. `when` 이 enum 전 갈래를 열거하므로 결과가 늘면 컴파일이 여기서 멈춘다.
 */
internal fun imagePlacementPrepareMessage(result: PlacementPrepareResult): String? = when (result) {
    PlacementPrepareResult.UNREADABLE -> "이미지를 넣을 수 없습니다 — 읽을 수 없는 형식이거나 손상된 파일입니다"
    PlacementPrepareResult.PREPARED, PlacementPrepareResult.CANCELLED -> null
}

//   EditorCanvas 본문은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
//   (public) 에 있으며, [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderViewport]
//   를 현행 시그니처 (`viewportPages: List<PageViewport>`) 정합으로 호출합니다.
