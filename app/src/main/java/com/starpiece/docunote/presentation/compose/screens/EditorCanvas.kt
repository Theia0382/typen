package com.starpiece.docunote.presentation.compose.editor

import android.util.Log
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.ink.brush.InputToolType
import androidx.ink.brush.Brush
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke as InkStroke
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.TextInputViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.application.viewmodel.RenderingViewModel
import com.starpiece.docunote.application.viewstate.EditorViewState
import com.starpiece.docunote.presentation.compose.editor.layers.TextLayer
import com.starpiece.docunote.presentation.compose.editor.layers.SelectionLayer
import com.starpiece.docunote.presentation.compose.editor.layers.CursorLayer
import com.starpiece.docunote.presentation.compose.editor.layers.InkLayer
import com.starpiece.docunote.presentation.compose.editor.layers.ShapeLayer
import com.starpiece.docunote.presentation.compose.editor.layers.ImageLayer
import com.starpiece.docunote.presentation.compose.screens.layers.UnifiedGestureLayer
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuItem
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.handwriting.compose.BrushFactory
import java.util.UUID
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.model.EditorState
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import kotlinx.coroutines.flow.StateFlow

/**
 * 에디터 캔버스 컴포넌트 (텍스트 레이어 + 손글씨 레이어).
 *
 * ## State Hoisting (DOCUNOTE-88 Phase 5 완료, DOCUNOTE-74 Stage 8-2)
 *
 * **InputMode Parameter**:
 * - EditorScreen에서 명시적으로 전달 (Required parameter)
 * - ViewModel에서 관리하지 않음 (UI-only state)
 * - InkLayer와 UnifiedGestureLayer 조건부 렌더링에 사용
 *
 * **EditorViewModel 의존성 제거 (DOCUNOTE-74 Stage 8-2)**:
 * - EditorDependencies로 분해: layoutEngine, positionCalculator, textEditorEngine, renderingPipeline
 * - StateFlow는 파라미터로 직접 전달: document, viewState
 * - Context menu 액션은 콜백 함수로 받음: onCut, onCopy, onPaste, onDelete
 *
 * **Design Rationale**:
 * - Clean Architecture: ViewModel은 비즈니스 로직만 담당
 * - Compose Best Practice: UI state는 UI 레이어에서 관리
 * - Single Source of Truth: EditorScreen만 inputMode 소유
 * - 의존성 역전: 직접 의존 제거, 필요한 것만 받음
 *
 * ## 책임
 *
 * - BasicTextField 키보드 입력 처리
 * - IME Composing Text 처리 (KISS 알고리즘 적용)
 * - 4개 렌더링 레이어 통합 (TextLayer, SelectionLayer, InkLayer, CursorLayer)
 * - 통합 제스처 레이어 (UnifiedGestureLayer)
 * - HandwritingViewModel 통합
 * - Context Menu 제스처 처리
 * - Z-Order 제어
 * - State 구독 및 자동 recomposition
 *
 * ## Phase 4 Pure Compose Architecture
 *
 * - AndroidView wrapper 0개
 * - 단일 State 시스템
 * - Compose 네이티브 포커스 시스템
 *
 * ## Layer Z-Order (DOCUNOTE-50 Stage 13, DOCUNOTE-21 Stage 10, DOCUNOTE-22 Stage 7)
 *
 * - Z=-1: BasicTextField (off-screen, IME only)
 * - Z=0: TextLayer (텍스트 렌더링, Composing Text inline 포함)
 * - Z=1: SelectionLayer (선택 영역 하이라이트)
 * - Z=2: InkLayer (손글씨 렌더링)
 * - Z=2.5: ShapeLayer (도형 실시간 프리뷰 + 선택 핸들) (DOCUNOTE-21 Stage 10)
 * - Z=2.7: ImageLayer (선택된 이미지 편집 핸들) (DOCUNOTE-22 Stage 7)
 * - Z=3: CursorLayer (커서)
 * - Z=5: UnifiedGestureLayer (모든 입력 제스처 처리)
 *
 * @param textInputViewModel 텍스트 입력 ViewModel
 * @param document Document StateFlow (렌더링용)
 * @param viewState EditorViewState StateFlow (렌더링 상태 관리)
 * @param editorDependencies 에디터 의존성 (layoutEngine, positionCalculator, 등)
 * @param renderingViewModel 렌더링 ViewModel (렌더링 파이프라인 제공)
 * @param handwritingViewModel 손글씨 ViewModel (스트로크 저장 관리)
 * @param paragraphViewModel 단락 관리 ViewModel (SelectionState 제공)
 * @param cursorViewModel 커서 ViewModel (커서 위치 관리)
 * @param shapeViewModel 도형 ViewModel (도형 모드 상태 머신, 실시간 프리뷰, CRUD) (DOCUNOTE-21 Stage 10)
 * @param imageViewModel 이미지 ViewModel (이미지 삽입, 선택, 변환) (DOCUNOTE-22 Stage 7)
 * @param inputMode 현재 입력 모드 (EditorScreen에서 전달, Required)
 * @param onCut Cut 액션 콜백
 * @param onCopy Copy 액션 콜백
 * @param onPaste Paste 액션 콜백
 * @param onDelete Delete 액션 콜백
 * @param modifier Compose Modifier
 *
 * @see com.starpiece.docunote.ui.editor.EditorScreen InputMode State 소유자
 * @see com.starpiece.docunote.ui.editor.layers.InkLayer 손글씨 레이어
 * @see com.starpiece.docunote.presentation.compose.screens.layers.UnifiedGestureLayer 통합 제스처 레이어
 */
@Composable
fun EditorCanvas(
    textInputViewModel: TextInputViewModel,
    document: StateFlow<Document>,
    viewState: StateFlow<EditorViewState>,
    editorDependencies: EditorDependencies,
    renderingViewModel: RenderingViewModel,
    handwritingViewModel: com.starpiece.docunote.application.viewmodel.HandwritingViewModel,
    paragraphViewModel: ParagraphViewModel,
    cursorViewModel: CursorViewModel,
    shapeViewModel: ShapeViewModel,
    imageViewModel: ImageViewModel,
    inputMode: com.starpiece.docunote.presentation.input.InputMode,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit,
    onShapeCommitted: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Task 5.1: State 수집 (StateFlow → Compose State)
    val doc by document.collectAsState()
    val editorViewState by viewState.collectAsState()

    // Stage 10: TextInputViewState 수집 (ComposingTextLayer용)
    val textInputViewState by textInputViewModel.inputState.collectAsState()

    // Stage 19: SelectionState 수집 (SelectionLayer용)
    val selectionState by paragraphViewModel.selectionStateFlow.collectAsState()

    // DOCUNOTE-21 Stage 10: ShapeViewModel State 수집 (ShapeLayer용)
    val liveShapeState by shapeViewModel.liveShapeState.collectAsState()
    val selectedShapeElement by shapeViewModel.selectedShapeElement.collectAsState()

    // DOCUNOTE-22 Stage 7: ImageViewModel State 수집 (ImageLayer용)
    val selectedImageElement by imageViewModel.selectedImageElement.collectAsState()

    // DOCUNOTE-112: 선택된 도형 이동/크기 변경/회전 제스처 상태 추적
    // TextInput 모드에서 도형 선택 상태의 드래그를 텍스트 선택 대신 도형 조작으로 라우팅합니다.
    // shapeDragMode: 현재 도형 드래그 종류 (None/Move/Resize/Rotate)
    // shapeDragHandle: 리사이즈/회전 시 드래그 중인 핸들 위치
    // previousDragEMU: delta 계산용 이전 드래그 위치 (EMU)
    var shapeDragMode by remember { mutableStateOf(ShapeDragMode.NONE) }
    var shapeDragHandle by remember { mutableStateOf<com.starpiece.docunote.domain.layout.model.HandlePosition?>(null) }
    var previousDragEMU by remember { mutableStateOf<com.starpiece.docunote.domain.layout.model.PointEMU?>(null) }

    // DOCUNOTE-22 Stage 7: 이미지 드래그 상태 추적 (도형 드래그와 동일 패턴)
    // imageDragMode: 현재 이미지 드래그 종류 (None/Move/Resize/Rotate)
    // imageDragHandle: 리사이즈/회전 시 드래그 중인 핸들 위치
    // previousImageDragEMU: delta 계산용 이전 드래그 위치 (EMU)
    var imageDragMode by remember { mutableStateOf(ImageDragMode.NONE) }
    var imageDragHandle by remember { mutableStateOf<com.starpiece.docunote.domain.layout.model.HandlePosition?>(null) }
    var previousImageDragEMU by remember { mutableStateOf<com.starpiece.docunote.domain.layout.model.PointEMU?>(null) }

    // Stage 51: PaintPool 생성 (ComposingTextLayer와 Document TextLayer의 SSoT)
    val context = LocalContext.current
    val dpi = remember { context.resources.displayMetrics.density * 160f }
    val paintPool = remember(dpi) {
        com.starpiece.docunote.presentation.layout.PaintPool(dpi)
    }

    // DOCUNOTE-112 DRY: ViewportState 캐싱 (여러 콜백에서 동일한 임시 객체 반복 생성 방지)
    // PositionCalculator에서 실제 DPI를 조회하되, 불가능하면 160f 폴백
    val viewportDpi = remember(editorDependencies.positionCalculator) {
        (editorDependencies.positionCalculator as? PositionCalculatorImpl)?.getDPI() ?: 160f
    }
    val cachedViewportState = remember(viewportDpi) {
        val tempRect = com.starpiece.docunote.domain.layout.model.Rectangle2D(0f, 0f, 9144000f, 13716000f)
        ViewportState(
            viewport = tempRect,
            dpi = viewportDpi
        )
    }

    // Stage 28: Density 계산 (픽셀 → DP 변환용)
    val density = LocalDensity.current.density

    // Task 4.1: BasicTextField value state
    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }

    // Stage 13 Hotfix 3: IME 버퍼 관리용 state
    var lastCommittedLength by remember { mutableIntStateOf(0) }

    // Stage 16: FocusRequester for BasicTextField (off-screen, IME only)
    val focusRequester = remember { FocusRequester() }

    // Stage 25: SoftwareKeyboardController for explicit IME show
    val keyboardController = LocalSoftwareKeyboardController.current

    // Task 5.1: EditorState (domain) 생성 (TextLayer 호환성)
    // TextLayer는 EditorState(domain)를 기대하지만 현재 EditorViewState(presentation)만 있음
    // 임시 변환: CursorPosition 생성 (editorViewState.cursorPosition이 null일 수 있음)
    // Stage 16: renderVersion으로 remember 키 변경 (DOCUNOTE-90)
    // - renderVersion은 모든 문서 변경을 추적 (Backspace, Delete 모두 증가)
    // - cursorPosition만으로는 Delete 시 화면 미갱신 문제 발생
    val editorState = remember(editorViewState.renderVersion) {
        val cursorPos = editorViewState.cursorPosition
        if (cursorPos != null && cursorPos.paragraph != null) {
            EditorState(
                cursorPosition = CursorPosition(
                    section = cursorPos.section,
                    paragraph = cursorPos.paragraph,
                    offset = cursorPos.offset
                ),
                selection = null,  // TODO: EditorViewState.selectionState → EditorState.selection 변환
                currentFormat = editorViewState.currentFormat
            )
        } else {
            // 기본값: 첫 Section, 첫 Paragraph, offset 0
            val firstSection = doc.sections.firstOrNull()
            val firstParagraph = firstSection?.paragraphs?.firstOrNull()
            if (firstSection != null && firstParagraph != null) {
                EditorState(
                    cursorPosition = CursorPosition(
                        section = firstSection,
                        paragraph = firstParagraph,
                        offset = 0
                    ),
                    selection = null,
                    currentFormat = editorViewState.currentFormat
                )
            } else {
                null
            }
        }
    }

    // Task 5.1: Recomposition 추적 (디버깅용)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "[Task 5.1] EditorCanvas recomposed")
            Log.d("EditorCanvas", "  - document sections: ${doc.sections.size}")
            Log.d("EditorCanvas", "  - editorViewState.renderVersion: ${editorViewState.renderVersion}")
            Log.d("EditorCanvas", "  - editorViewState.cursorPosition: ${editorViewState.cursorPosition}")
            Log.d("EditorCanvas", "  - editorState: $editorState")
        }
    }

    // Stage 13 Hotfix 3, Stage 59, Stage 63, Stage 64: 커서 이동 시 TextField 버퍼 리셋
    // Stage 59: 조합 중이 아닐 때만 리셋 (Stage 56 실패 원인 해결)
    // Stage 56 실패 원인: 조합 중에도 setComposingText("")가 호출되어 anchor 클리어
    // Stage 63: composition == null 체크 추가 (IME 조합 중에는 리셋 방지)
    // Stage 64: Delete 키 감지를 위해 renderVersion 의존성 추가
    //   - Delete 키 → renderVersion 증가 (Stage 13에서)
    //   - LaunchedEffect 트리거 → 화면 갱신 ✅
    LaunchedEffect(editorViewState.cursorPosition, editorViewState.renderVersion) {
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "[Stage 64 Debug] LaunchedEffect triggered - cursorPosition: ${editorViewState.cursorPosition}, renderVersion: ${editorViewState.renderVersion}, " +
                "text.isEmpty=${textFieldValue.text.isEmpty()}, " +
                "composition=${textFieldValue.composition}, " +
                "composingText='${textInputViewState.composingText}'")
        }

        if (textFieldValue.text.isNotEmpty() &&
            textFieldValue.composition == null &&
            textInputViewState.composingText.isEmpty()) {
            if (BuildConfig.DEBUG) {
                Log.d("EditorCanvas", "[Stage 63] Cursor moved (not composing), resetting TextField buffer")
            }
            textFieldValue = TextFieldValue("")
            lastCommittedLength = 0
            textInputViewModel.setComposingText("")
        }
    }

    // Stage 26: Context Menu State (SSoT - Single Source of Truth)
    var showContextMenu by remember { mutableStateOf(false) }
    var contextMenuPosition by remember { mutableStateOf(Offset.Zero) }
    var contextMenuActions by remember { mutableStateOf<List<ContextMenuItem>>(emptyList()) }

    // Stage 26: Context Menu 콜백 정의
    val onShowContextMenu: (Offset, List<ContextMenuItem>) -> Unit = { position, items ->
        contextMenuPosition = position
        contextMenuActions = items
        showContextMenu = true
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "[Stage 26] Context menu shown at offset: $position with ${items.size} items")
        }
    }

    val onDismissContextMenu: () -> Unit = {
        showContextMenu = false
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "[Stage 26] Context menu dismissed")
        }
    }

    // DOCUNOTE-48 Stage 6: Context Menu 표시 공통 함수 (DRY 원칙 적용)
    val showContextMenuForSelection: () -> Unit = {
        val currentSelection = paragraphViewModel.selectionStateFlow.value

        val menuPosition: Offset? = when (currentSelection) {
            is SelectionState.Range -> Offset(
                currentSelection.bounds.centerX(),
                currentSelection.bounds.top
            )
            is SelectionState.MultiRange -> Offset(
                currentSelection.totalBounds.centerX(),
                currentSelection.totalBounds.top
            )
            else -> null
        }

        if (menuPosition != null) {
            val contextMenuItems = mutableListOf<ContextMenuItem>()
            if (paragraphViewModel.canCopy()) {
                contextMenuItems.add(ContextMenuItem(
                    id = "cut",
                    title = "잘라내기",
                    isEnabled = true,
                    action = com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuAction.Cut
                ))
                contextMenuItems.add(ContextMenuItem(
                    id = "copy",
                    title = "복사",
                    isEnabled = true,
                    action = com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuAction.Copy
                ))
            }
            contextMenuItems.add(ContextMenuItem(
                id = "paste",
                title = "붙여넣기",
                isEnabled = true,
                action = com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuAction.Paste
            ))
            if (paragraphViewModel.canDelete()) {
                contextMenuItems.add(ContextMenuItem(
                    id = "delete",
                    title = "삭제",
                    isEnabled = true,
                    action = com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuAction.Delete
                ))
            }

            onShowContextMenu(menuPosition, contextMenuItems)
        }
    }

    // DOCUNOTE-112 DRY: 도형 Context Menu 아이템 빌더 (Long Press 2곳에서 동일 코드 중복 제거)
    val buildShapeContextMenuItems: () -> List<ContextMenuItem> = {
        listOf(
            ContextMenuItem(
                id = "shape_delete",
                title = "도형 삭제",
                isEnabled = true,
                action = com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuAction.Delete
            )
        )
    }

    // DOCUNOTE-22 Stage 7 DRY: 이미지 Context Menu 아이템 빌더
    val buildImageContextMenuItems: () -> List<ContextMenuItem> = {
        listOf(
            ContextMenuItem(
                id = "image_delete",
                title = "이미지 삭제",
                isEnabled = true,
                action = com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuAction.Delete
            )
        )
    }

    /**
     * 이미지 드래그 처리: 선택된 이미지의 이동/리사이즈/회전 (DOCUNOTE-22 Stage 7)
     *
     * handleShapeDrag()와 동일한 패턴으로, 이미지 선택 상태에서의 드래그를 처리합니다.
     * 이미지는 종횡비를 유지하는 리사이즈가 기본 동작입니다.
     *
     * @param contentX Content 좌표 X (Pixel)
     * @param contentY Content 좌표 Y (Pixel)
     * @return true: 이미지가 드래그를 처리함, false: 다음 핸들러로 폴백
     */
    fun handleImageDrag(contentX: Float, contentY: Float): Boolean {
        val currentSelectedImage = selectedImageElement ?: return false

        val currentEmuX = CoordinateSystem.pixelToEMU(contentX, dpi).toInt()
        val currentEmuY = CoordinateSystem.pixelToEMU(contentY, dpi).toInt()
        val currentEMU = com.starpiece.docunote.domain.layout.model.PointEMU(currentEmuX, currentEmuY)

        // 첫 번째 드래그 이벤트: 드래그 시작점으로 조작 모드 결정
        if (imageDragMode == ImageDragMode.NONE) {
            val hitHandle = currentSelectedImage.getHandleAt(currentEmuX, currentEmuY)

            when {
                hitHandle == com.starpiece.docunote.domain.layout.model.HandlePosition.ROTATION -> {
                    imageDragMode = ImageDragMode.ROTATE
                    imageDragHandle = hitHandle
                    previousImageDragEMU = currentEMU
                }
                hitHandle != null -> {
                    imageDragMode = ImageDragMode.RESIZE
                    imageDragHandle = hitHandle
                    previousImageDragEMU = currentEMU
                }
                currentSelectedImage.containsPoint(currentEmuX, currentEmuY) -> {
                    imageDragMode = ImageDragMode.MOVE
                    previousImageDragEMU = currentEMU
                }
                else -> {
                    // 이미지 외부: 선택 해제, 다음 핸들러로 폴백
                    imageViewModel.deselectImage()
                    imageDragMode = ImageDragMode.NONE
                    return false
                }
            }
        }

        // 이미지 조작 실행
        val prevEMU = previousImageDragEMU ?: return false
        val deltaX = currentEmuX - prevEMU.x
        val deltaY = currentEmuY - prevEMU.y
        previousImageDragEMU = currentEMU

        when (imageDragMode) {
            ImageDragMode.MOVE -> imageViewModel.moveSelectedImage(deltaX, deltaY)
            ImageDragMode.RESIZE -> {
                imageDragHandle?.let { imageViewModel.resizeSelectedImage(it, deltaX, deltaY) }
            }
            ImageDragMode.ROTATE -> {
                val bounds = currentSelectedImage.bounds
                val centerX = (bounds.left + bounds.right).toDouble() / 2 + currentSelectedImage.transform.offsetX
                val centerY = (bounds.top + bounds.bottom).toDouble() / 2 + currentSelectedImage.transform.offsetY
                val prevAngle = kotlin.math.atan2(prevEMU.y - centerY, prevEMU.x - centerX)
                val currAngle = kotlin.math.atan2(currentEmuY - centerY, currentEmuX - centerX)
                imageViewModel.rotateSelectedImage(Math.toDegrees(currAngle - prevAngle).toFloat())
            }
            ImageDragMode.NONE -> { /* 발생하지 않음 */ }
        }

        // 캐시 무효화 + 재렌더링
        editorDependencies.imageRenderer.invalidateCache(currentSelectedImage.id)
        renderingViewModel.triggerRender()
        return true
    }

    /**
     * 도형 드래그 처리: 선택된 도형의 이동/리사이즈/회전
     *
     * @param contentX Content 좌표 X (Pixel)
     * @param contentY Content 좌표 Y (Pixel)
     * @return true: 도형이 드래그를 처리함, false: 텍스트 선택으로 폴백
     */
    fun handleShapeDrag(contentX: Float, contentY: Float): Boolean {
        val currentSelectedShape = selectedShapeElement ?: return false

        val currentEmuX = CoordinateSystem.pixelToEMU(contentX, dpi).toInt()
        val currentEmuY = CoordinateSystem.pixelToEMU(contentY, dpi).toInt()
        val currentEMU = com.starpiece.docunote.domain.layout.model.PointEMU(currentEmuX, currentEmuY)

        // 첫 번째 드래그 이벤트: 드래그 시작점으로 조작 모드 결정
        if (shapeDragMode == ShapeDragMode.NONE) {
            val hitHandle = currentSelectedShape.getHandleAt(currentEmuX, currentEmuY)

            when {
                hitHandle == com.starpiece.docunote.domain.layout.model.HandlePosition.ROTATION -> {
                    shapeDragMode = ShapeDragMode.ROTATE
                    shapeDragHandle = hitHandle
                    previousDragEMU = currentEMU
                }
                hitHandle != null -> {
                    shapeDragMode = ShapeDragMode.RESIZE
                    shapeDragHandle = hitHandle
                    previousDragEMU = currentEMU
                }
                currentSelectedShape.containsPoint(currentEmuX, currentEmuY) -> {
                    shapeDragMode = ShapeDragMode.MOVE
                    previousDragEMU = currentEMU
                }
                else -> {
                    // 도형 외부: 선택 해제, 텍스트 선택으로 폴백
                    shapeViewModel.deselectShape()
                    shapeDragMode = ShapeDragMode.NONE
                    return false
                }
            }
        }

        // 도형 조작 실행
        val prevEMU = previousDragEMU ?: return false
        val deltaX = currentEmuX - prevEMU.x
        val deltaY = currentEmuY - prevEMU.y
        previousDragEMU = currentEMU

        when (shapeDragMode) {
            ShapeDragMode.MOVE -> shapeViewModel.moveSelectedShape(deltaX, deltaY)
            ShapeDragMode.RESIZE -> {
                shapeDragHandle?.let { shapeViewModel.resizeSelectedShape(it, deltaX, deltaY) }
            }
            ShapeDragMode.ROTATE -> {
                val bounds = currentSelectedShape.geometry.calculateBounds()
                val centerX = bounds.centerX.toDouble() + currentSelectedShape.transform.offsetX
                val centerY = bounds.centerY.toDouble() + currentSelectedShape.transform.offsetY
                val prevAngle = kotlin.math.atan2(prevEMU.y - centerY, prevEMU.x - centerX)
                val currAngle = kotlin.math.atan2(currentEmuY - centerY, currentEmuX - centerX)
                shapeViewModel.rotateSelectedShape(Math.toDegrees(currAngle - prevAngle).toFloat())
            }
            ShapeDragMode.NONE -> { /* 발생하지 않음 */ }
        }

        editorDependencies.shapeRenderer.invalidateCache(currentSelectedShape.id)
        renderingViewModel.triggerRender()
        return true
    }

    // Stage 16: Box는 레이어 컨테이너로만 사용 (제스처 처리는 TextGestureLayer로 이동)
    Box(modifier = modifier.fillMaxSize()) {
        // DOCUNOTE-101 Stage 9, Stage 11: ViewportManager와 TransformState 선언
        // 모든 레이어에서 사용할 수 있도록 Box 블록 최상단에 선언
        val viewportManager = remember {
            renderingViewModel.renderingPipeline.getViewportManager()
        }

        // DOCUNOTE-101 Stage 9: TransformState 구독 추가
        // StateFlow를 collectAsState()로 구독하여 TransformState 변경 시 EditorCanvas recomposition 트리거
        // 이를 통해 TextLayer, CursorLayer, SelectionLayer 등 하위 레이어도 자동으로 업데이트됨
        val transformState by viewportManager.transformState.collectAsState()

        // DOCUNOTE-101 Stage 9: TransformState 변경 디버그 로그
        SideEffect {
            if (BuildConfig.DEBUG) {
                Log.d("EditorCanvas", "[Stage 9] TransformState updated: scale=${transformState.scale}, " +
                    "offset=(${transformState.offsetX}, ${transformState.offsetY})")
            }
        }

        // Stage 28, Stage 35: Context Menu Rendering (Material 3 DropdownMenu)
        // Stage 35: onClick에서 EditorViewModel handle* 메서드 호출 추가
        if (showContextMenu) {
            DropdownMenu(
                expanded = showContextMenu,
                onDismissRequest = onDismissContextMenu,
                offset = DpOffset(
                    x = (contextMenuPosition.x / density).dp,
                    y = (contextMenuPosition.y / density).dp
                )
            ) {
                contextMenuActions.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.title) },
                        onClick = {
                            // Stage 35: title 기반 액션 처리 (ContextMenuItem에 onClick 콜백 없음)
                            // TextGestureLayer의 buildContextMenuItems에서 한글 title 사용
                            // DOCUNOTE-74 Stage 8-2: editorViewModel 제거, 콜백 함수 사용
                            when (item.title) {
                                "잘라내기" -> onCut()
                                "복사" -> onCopy()
                                "붙여넣기" -> onPaste()
                                "삭제" -> onDelete()
                                "도형 삭제" -> {
                                    shapeViewModel.deleteSelectedShape()
                                    renderingViewModel.triggerRender()
                                }
                                "이미지 삭제" -> {
                                    imageViewModel.deleteSelectedImage()
                                    renderingViewModel.triggerRender()
                                }
                            }
                            onDismissContextMenu()
                        },
                        enabled = item.isEnabled
                    )
                }
            }
        }

        // Task 5.1: Z-Order 0 - TextLayer (텍스트 렌더링)
        // DOCUNOTE-88 Stage 58: TextInputViewModel 전달 (Composing Text inline 렌더링)
        // DOCUNOTE-74 Stage 8-2: editorViewModel → editorDependencies 변경
        if (editorState != null) {
            TextLayer(
                editorState = editorState,
                document = doc,
                getParagraphBounds = { paragraph ->
                    editorDependencies.layoutEngine.getParagraphBounds(paragraph)
                },
                renderingViewModel = renderingViewModel,
                textInputViewModel = textInputViewModel,  // Stage 58: Composing Text 지원
                cursorPosition = editorViewState.cursorPosition,  // Stage 58: DocumentPosition 전달
                modifier = Modifier.zIndex(0f)
            )
        }

        // Task 5.1: Z-Order 1 - SelectionLayer (선택 영역)
        // DOCUNOTE-90 Stage 18-19: ui.selection.SelectionState 사용, selectionStateFlow 연결 완료
        // DOCUNOTE-101 Stage 11: transformState 전달
        SelectionLayer(
            selectionState = selectionState,
            transformState = transformState,
            modifier = Modifier.zIndex(1f)
        )

        // DOCUNOTE-88 Stage 59: ComposingTextLayer 제거
        // Composing Text는 이제 TextLayer에서 inline으로 렌더링됨 (Stage 57-58 완료)

        // DOCUNOTE-50 Stage 16: Z-Order 2 - InkLayer 렌더링 전용으로 변경
        // Stage 14: 입력 처리 제거, liveStroke와 eraserPosition을 파라미터로 받음
        // 렌더링만 담당 (입력 처리는 UnifiedGestureLayer에서 담당)
        // Stage 16: liveStroke 실시간 업데이트 구현 (MutableStrokeInputBatch 사용)
        var liveStroke by remember { mutableStateOf<InkStroke?>(null) }
        var eraserPosition by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }

        // Stage 16: 실시간 렌더링을 위한 상태 관리
        var currentInputBatch by remember { mutableStateOf<MutableStrokeInputBatch?>(null) }
        var strokeStartTime by remember { mutableLongStateOf(0L) }

        // Stage 16: Brush 생성 (penConfig 변화 시 재생성)
        val penConfig by renderingViewModel.penConfig.collectAsState()
        val currentBrush = remember(penConfig) {
            val widthPixel = CoordinateSystem.pointToPixel(penConfig.baseWidth, dpi)
            val brush = BrushFactory.createBrush(penConfig.penType, penConfig.color, widthPixel)
            // 디버그 로그: 실시간 렌더링 Brush
            Log.d("BrushDebug", "[LIVE] penConfig.baseWidth=${penConfig.baseWidth}, dpi=$dpi, widthPixel=$widthPixel, brush.size=${brush.size}")
            brush
        }

        // DOCUNOTE-101 Stage 11: transformState 전달
        InkLayer(
            liveStroke = liveStroke,
            eraserPosition = eraserPosition,
            currentPenConfig = penConfig,
            transformState = transformState,
            modifier = Modifier.fillMaxSize().zIndex(2f)
        )

        // DOCUNOTE-21 Stage 10: Z-Order 2.5 - ShapeLayer (도형 실시간 프리뷰 + 선택 핸들)
        // InkLayer(Z=2) 위, CursorLayer(Z=3) 아래에 배치합니다.
        // liveShapeState: 사용자가 터치/드래그로 도형을 그리고 있는 동안의 실시간 프리뷰
        // selectedShapeElement: 선택된 도형의 편집 핸들(바운딩 박스, 리사이즈 핸들)
        // shapeRenderer: EditorDependencies에서 주입받은 도형 렌더러
        ShapeLayer(
            liveShapeState = liveShapeState,
            selectedShapeElement = selectedShapeElement,
            shapeRenderer = editorDependencies.shapeRenderer,
            transformState = transformState,
            modifier = Modifier.fillMaxSize().zIndex(2.5f)
        )

        // DOCUNOTE-22 Stage 7: Z-Order 2.7 - ImageLayer (선택된 이미지의 편집 핸들)
        // ShapeLayer(Z=2.5) 위, CursorLayer(Z=3) 아래에 배치합니다.
        // selectedImageElement: 선택된 이미지의 편집 핸들(바운딩 박스, 리사이즈 핸들)
        // imageRenderer: EditorDependencies에서 주입받은 이미지 렌더러
        ImageLayer(
            selectedImageElement = selectedImageElement,
            imageRenderer = editorDependencies.imageRenderer,
            transformState = transformState,
            modifier = Modifier.fillMaxSize().zIndex(2.7f)
        )

        // Task 5.1: Z-Order 3 - CursorLayer (커서)
        // DOCUNOTE-74 Stage 8-2: editorViewModel → editorDependencies 변경
        // DOCUNOTE-101 Stage 11: transformState 전달
        CursorLayer(
            cursorPosition = editorViewState.cursorPosition,
            positionCalculator = editorDependencies.positionCalculator,
            transformState = transformState,
            modifier = Modifier.fillMaxSize().zIndex(3f)
        )

        // DOCUNOTE-50 Stage 13-14: Z-Order 5 - UnifiedGestureLayer (통합 제스처 처리)
        // - 스타일러스: 항상 손글씨 입력
        // - 지우개: 항상 지우개 처리
        // - 터치 + TextInput: 텍스트 제스처 (Tap, Long Press, Drag)
        // - 터치 + HandwritingInput: 손글씨 입력 (터치 펜)
        // Stage 13: 임시 Stroke 생성을 위한 상태
        // Stage 14: liveStroke와 eraserPosition 콜백 추가
        var currentStrokePoints by remember { mutableStateOf<MutableList<com.starpiece.docunote.domain.handwriting.model.StrokePoint>>(mutableListOf()) }
        // Stage 18: 스트로크 시작 시점의 penConfig 저장 (펜 업 시 동일한 값 사용)
        var strokeStartPenConfig by remember { mutableStateOf<com.starpiece.docunote.domain.handwriting.model.PenConfig?>(null) }
        // Stage 19: 스트로크 시작 시점의 Brush 저장 (실시간 렌더링 일관성)
        var strokeStartBrush by remember { mutableStateOf<Brush?>(null) }

        // DOCUNOTE-101 Stage 7, Stage 11: viewportManager는 Box 블록 최상단에서 선언됨

        UnifiedGestureLayer(
            inputMode = inputMode,
            selectionState = selectionState,  // DOCUNOTE-48 Stage 2: SelectionState 전달
            currentPenConfig = penConfig,
            positionCalculator = editorDependencies.positionCalculator,
            onEraseMove = { screenOffset ->
                // Stage 21: 지우개 커서 위치 업데이트 (Screen 좌표 유지)
                eraserPosition = screenOffset

                // DOCUNOTE-101 Stage 17: Transform 적용 - Screen -> Content 변환
                // 지우개 삭제 위치는 Content 좌표로 변환해야 정확한 DrawingElement 삭제 가능
                val (contentX, contentY) = transformState.screenToContent(screenOffset.x, screenOffset.y)

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 17] onEraseMove: screen=$screenOffset, content=($contentX, $contentY)")
                }

                // Content 좌표 -> EMU 변환
                val emuX = CoordinateSystem.pixelToEMU(contentX, dpi)
                val emuY = CoordinateSystem.pixelToEMU(contentY, dpi)

                // 첫 번째 Paragraph ID 가져오기
                val paragraphId = doc.sections.firstOrNull()
                    ?.paragraphs?.firstOrNull()?.id

                if (paragraphId != null) {
                    // 지우개 반지름: 현재 펜 설정의 기본 너비 * 2 (원형 지우개)
                    val latestPenConfig = renderingViewModel.penConfig.value
                    val eraserRadiusEmu = CoordinateSystem.pointToEMU(latestPenConfig.baseWidth * 2)

                    // 지우개 실행
                    handwritingViewModel.eraseDrawingElementsAt(
                        paragraphId,
                        emuX.toInt(),
                        emuY.toInt(),
                        eraserRadiusEmu
                    )
                }
            },
            onEraseEnd = {
                // Stage 21: 지우개 종료 시 커서 위치 초기화
                eraserPosition = null

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 21] onEraseEnd")
                }
            },
            onHandwritingStart = { point ->
                // Stage 20: StateFlow에서 직접 최신 PenConfig 읽기 (recomposition 타이밍 문제 해결)
                val latestPenConfig = renderingViewModel.penConfig.value
                strokeStartPenConfig = latestPenConfig

                // Stage 20: 최신 PenConfig로 Brush 새로 생성 (stale currentBrush 참조 대신)
                val widthPixel = CoordinateSystem.pointToPixel(latestPenConfig.baseWidth, dpi)
                strokeStartBrush = BrushFactory.createBrush(
                    latestPenConfig.penType,
                    latestPenConfig.color,
                    widthPixel
                )

                // Stage 17: Pressure 디버그 로그
                Log.d("PressureDebug", "=== STROKE START ===")
                Log.d("PressureDebug", "StrokePoint.pressure = ${point.pressure}")
                Log.d("PressureDebug", "penType = ${latestPenConfig.penType}")
                Log.d("PressureDebug", "baseWidth = ${latestPenConfig.baseWidth}")

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 16] onHandwritingStart: $point")
                }
                // Domain 모델 StrokePoint 저장
                currentStrokePoints = mutableListOf(point)

                // Stage 16: 실시간 렌더링 시작
                strokeStartTime = System.currentTimeMillis()
                currentInputBatch = MutableStrokeInputBatch()

                // StrokePoint (EMU) -> StrokeInput (Pixel) 변환
                val pixelX = CoordinateSystem.emuToPixel(point.x, dpi)
                val pixelY = CoordinateSystem.emuToPixel(point.y, dpi)

                currentInputBatch?.addOrThrow(
                    type = InputToolType.STYLUS,
                    x = pixelX,
                    y = pixelY,
                    elapsedTimeMillis = 0L,
                    pressure = point.pressure
                )

                // InkStroke 생성 및 liveStroke 업데이트
                currentInputBatch?.let { batch ->
                    liveStroke = InkStroke(strokeStartBrush ?: currentBrush, batch)
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorCanvas", "[Stage 16] liveStroke created at start")
                    }
                }
            },
            onHandwritingMove = { point ->
                // Stage 17: Pressure 디버그 로그 (10번째마다 출력하여 로그 폭주 방지)
                if (currentStrokePoints.size % 10 == 0) {
                    Log.d("PressureDebug", "Move[${currentStrokePoints.size}] pressure=${point.pressure}")
                }

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 16] onHandwritingMove: $point")
                }
                // Domain 모델 StrokePoint 저장
                currentStrokePoints = currentStrokePoints.apply { add(point) }

                // Stage 16: 실시간 렌더링 업데이트
                val elapsed = System.currentTimeMillis() - strokeStartTime

                // StrokePoint (EMU) -> StrokeInput (Pixel) 변환
                val pixelX = CoordinateSystem.emuToPixel(point.x, dpi)
                val pixelY = CoordinateSystem.emuToPixel(point.y, dpi)

                currentInputBatch?.addOrThrow(
                    type = InputToolType.STYLUS,
                    x = pixelX,
                    y = pixelY,
                    elapsedTimeMillis = elapsed,
                    pressure = point.pressure
                )

                // InkStroke 재생성 및 liveStroke 업데이트
                currentInputBatch?.let { batch ->
                    liveStroke = InkStroke(strokeStartBrush ?: currentBrush, batch)
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorCanvas", "[Stage 16] liveStroke updated (move)")
                    }
                }
            },
            onHandwritingEnd = {
                // Stage 17: Pressure 디버그 로그
                Log.d("PressureDebug", "=== STROKE END === (total points: ${currentStrokePoints.size})")

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 16] onHandwritingEnd - points: ${currentStrokePoints.size}")
                }
                // Stage 16: 실시간 렌더링 클리어
                liveStroke = null
                currentInputBatch = null
                strokeStartTime = 0L

                // 완성된 스트로크 저장 (Stage 18: 스트로크 시작 시점의 penConfig 사용)
                if (currentStrokePoints.isNotEmpty() && strokeStartPenConfig != null) {
                    val savedPenConfig = strokeStartPenConfig!!
                    // 디버그 로그: 펜 업 시 저장되는 baseWidth (시작 시점 값)
                    Log.d("BrushDebug", "[SAVE] strokeStartPenConfig.baseWidth=${savedPenConfig.baseWidth}, penType=${savedPenConfig.penType}")
                    val stroke = com.starpiece.docunote.domain.handwriting.model.Stroke(
                        id = UUID.randomUUID().toString(),
                        penType = savedPenConfig.penType,
                        color = savedPenConfig.color,
                        baseWidth = savedPenConfig.baseWidth
                    )
                    // 포인트를 개별 추가 (Stroke의 addPoint 메서드 사용)
                    currentStrokePoints.forEach { stroke.addPoint(it) }
                    handwritingViewModel.addStroke(stroke)
                    currentStrokePoints = mutableListOf()
                    strokeStartPenConfig = null  // Stage 18: 초기화
                    strokeStartBrush = null  // Stage 19: 초기화
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorCanvas", "[Stage 16] Stroke saved and liveStroke cleared")
                    }
                }
            },
            onTextTap = { offset ->
                // DOCUNOTE-101 Stage 12: Screen -> Content coordinate conversion
                val (contentX, contentY) = transformState.screenToContent(offset.x, offset.y)

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 12] onTextTap: screen=$offset, content=($contentX, $contentY), scale=${transformState.scale}")
                }

                // DOCUNOTE-22 Stage 7 + DOCUNOTE-112: TextInput 모드에서 히트 테스트 순서
                // 1. 이미지 히트 테스트 (최상위 레이어)
                // 2. 도형 히트 테스트
                // 3. 텍스트 커서 처리
                val tapEmuX = CoordinateSystem.pixelToEMU(contentX, dpi).toInt()
                val tapEmuY = CoordinateSystem.pixelToEMU(contentY, dpi).toInt()

                // 1. 이미지 히트 테스트 (DOCUNOTE-22 Stage 7)
                val hitImage = imageViewModel.findImageAt(tapEmuX, tapEmuY)
                if (hitImage != null) {
                    // 이미지 히트: 이미지 선택, 도형/텍스트 처리 스킵
                    // 기존 도형 선택이 있으면 해제
                    if (shapeViewModel.selectedShapeId.value != null) {
                        shapeViewModel.deselectShape()
                    }
                    imageViewModel.selectImage(hitImage.id)
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorCanvas", "[DOCUNOTE-22] Image hit in TextInput mode: imageId=${hitImage.id}, emu=($tapEmuX, $tapEmuY)")
                    }
                } else {
                    // 이미지 미히트: 선택된 이미지가 있으면 해제
                    if (imageViewModel.selectedImageId.value != null) {
                        imageViewModel.deselectImage()
                    }

                    // 2. 도형 히트 테스트 (DOCUNOTE-112)
                    val hitShapeId = shapeViewModel.hitTest(tapEmuX, tapEmuY)
                    if (hitShapeId != null) {
                        // 도형 히트: 도형 선택 (핸들 표시), 텍스트 커서 처리 스킵
                        shapeViewModel.selectShape(hitShapeId)
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorCanvas", "[DOCUNOTE-112] Shape hit in TextInput mode: shapeId=$hitShapeId, emu=($tapEmuX, $tapEmuY)")
                        }
                    } else {
                        // 도형 미히트: 선택된 도형이 있으면 해제, 기존 텍스트 커서 처리 진행
                        if (shapeViewModel.selectedShapeId.value != null) {
                            shapeViewModel.deselectShape()
                            if (BuildConfig.DEBUG) {
                                Log.d("EditorCanvas", "[DOCUNOTE-112] Shape deselected in TextInput mode")
                            }
                        }

                        // 3. 텍스트 커서 처리
                        // DOCUNOTE-101 Stage 22: isContentCoordinate=true 전달
                        cursorViewModel.setCursorByScreenTouch(
                            screenX = contentX,
                            screenY = contentY,
                            viewportState = cachedViewportState,
                            isContentCoordinate = true
                        )
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    }
                }
            },
            onTextLongPress = { offset ->
                // DOCUNOTE-101 Stage 12: Screen -> Content coordinate conversion
                val (contentX, contentY) = transformState.screenToContent(offset.x, offset.y)

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 12] onTextLongPress: screen=$offset, content=($contentX, $contentY), scale=${transformState.scale}")
                }

                // DOCUNOTE-22 Stage 7 + DOCUNOTE-112: Long Press 히트 테스트 순서
                // 1. 이미지 (선택됨 → Context Menu, 미선택 → 선택 + Context Menu)
                // 2. 도형 (선택됨 → Context Menu, 미선택 → 선택 + Context Menu)
                // 3. 텍스트 선택 시작
                val lpEmuX = CoordinateSystem.pixelToEMU(contentX, dpi).toInt()
                val lpEmuY = CoordinateSystem.pixelToEMU(contentY, dpi).toInt()

                // 1. 이미지 Long Press 처리 (DOCUNOTE-22 Stage 7)
                val longPressImage = selectedImageElement
                val skipByImage = if (longPressImage != null) {
                    val onImageHandle = longPressImage.getHandleAt(lpEmuX, lpEmuY) != null
                    val onImageBody = longPressImage.containsPoint(lpEmuX, lpEmuY)
                    if (onImageHandle || onImageBody) {
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorCanvas", "[DOCUNOTE-22] LongPress on selected image (handle=$onImageHandle, body=$onImageBody), showing context menu")
                        }
                        onShowContextMenu(offset, buildImageContextMenuItems())
                        true
                    } else {
                        false
                    }
                } else {
                    // 미선택 상태: 이미지 위 Long Press → 선택 + Context Menu
                    val hitImage = imageViewModel.findImageAt(lpEmuX, lpEmuY)
                    if (hitImage != null) {
                        imageViewModel.selectImage(hitImage.id)
                        onShowContextMenu(offset, buildImageContextMenuItems())
                        true
                    } else {
                        false
                    }
                }

                // 2. 도형 Long Press 처리 (DOCUNOTE-112)
                val skipTextSelection = skipByImage || run {
                    val longPressShape = selectedShapeElement
                    if (longPressShape != null) {
                        val onHandle = longPressShape.getHandleAt(lpEmuX, lpEmuY) != null
                        val onBody = longPressShape.containsPoint(lpEmuX, lpEmuY)
                        if (onHandle || onBody) {
                            if (BuildConfig.DEBUG) {
                                Log.d("EditorCanvas", "[DOCUNOTE-112] LongPress on selected shape (handle=$onHandle, body=$onBody), showing context menu")
                            }
                            onShowContextMenu(offset, buildShapeContextMenuItems())
                            true
                        } else {
                            false
                        }
                    } else {
                        val hitShapeId = shapeViewModel.hitTest(lpEmuX, lpEmuY)
                        if (hitShapeId != null) {
                            shapeViewModel.selectShape(hitShapeId)
                            onShowContextMenu(offset, buildShapeContextMenuItems())
                            true
                        } else {
                            false
                        }
                    }
                }

                // 3. 텍스트 선택 시작
                if (!skipTextSelection) {
                    // DOCUNOTE-101 Stage 22: isContentCoordinate=true 전달
                    paragraphViewModel.startSelection(
                        screenX = contentX,   // DOCUNOTE-101 Stage 12: Use content coordinates
                        screenY = contentY,   // DOCUNOTE-101 Stage 12: Use content coordinates
                        positionCalculator = editorDependencies.positionCalculator,
                        viewportState = cachedViewportState,
                        isContentCoordinate = true  // DOCUNOTE-101 Stage 22: 이중 변환 방지
                    )
                }
            },
            onTextDrag = { offset ->
                // DOCUNOTE-101 Stage 12: Screen -> Content coordinate conversion
                val (contentX, contentY) = transformState.screenToContent(offset.x, offset.y)

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 12] onTextDrag: screen=$offset, content=($contentX, $contentY), scale=${transformState.scale}")
                }

                // DOCUNOTE-22 Stage 7 + DOCUNOTE-112: 드래그 우선순위
                // 1. 이미지 드래그 (선택된 이미지가 있는 경우)
                // 2. 도형 드래그 (선택된 도형이 있는 경우)
                // 3. 텍스트 선택 (기본 동작)
                val handledByImage = handleImageDrag(contentX, contentY)

                if (!handledByImage) {
                    val handledByShape = handleShapeDrag(contentX, contentY)

                    if (!handledByShape) {
                        // 기존 텍스트 선택 동작
                        paragraphViewModel.updateSelection(
                            screenX = contentX,
                            screenY = contentY,
                            positionCalculator = editorDependencies.positionCalculator,
                            viewportState = cachedViewportState,
                            isContentCoordinate = true
                        )
                    }
                }
            },
            onTextDragEnd = {
                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 13] onTextDragEnd")
                }

                // DOCUNOTE-22 Stage 7: 이미지 드래그 종료 처리
                if (imageDragMode != ImageDragMode.NONE) {
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorCanvas", "[DOCUNOTE-22] Image drag ended: mode=$imageDragMode")
                    }
                    imageDragMode = ImageDragMode.NONE
                    imageDragHandle = null
                    previousImageDragEMU = null
                    imageViewModel.finishTransform()
                    renderingViewModel.triggerRender()
                }
                // DOCUNOTE-112: 도형 드래그 종료 처리
                else if (shapeDragMode != ShapeDragMode.NONE) {
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorCanvas", "[DOCUNOTE-112] Shape drag ended: mode=$shapeDragMode")
                    }
                    // 도형 조작 상태 초기화
                    shapeDragMode = ShapeDragMode.NONE
                    shapeDragHandle = null
                    previousDragEMU = null
                    // 렌더링 최종 트리거
                    renderingViewModel.triggerRender()
                } else {
                    // 기존 텍스트 선택 드래그 종료 처리
                    // DOCUNOTE-48 Stage 6: 공통 함수 사용 (DRY 원칙)
                    showContextMenuForSelection()
                }
            },
            onHandleDragStart = { handleType ->
                // DOCUNOTE-48 Stage 3: 핸들 드래그 시작
                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[DOCUNOTE-48 Stage 3] onHandleDragStart: handleType=$handleType")
                }
                // Hidden 상태로 전환하여 드래그 중 핸들 위치 업데이트 가능하도록 준비
            },
            onHandleDrag = { handleType, offset ->
                // DOCUNOTE-101 Stage 12: Screen -> Content coordinate conversion
                val (contentX, contentY) = transformState.screenToContent(offset.x, offset.y)

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Stage 12] onHandleDrag: handleType=$handleType, screen=$offset, content=($contentX, $contentY)")
                }

                // ParagraphViewModel의 핸들 업데이트 메서드 호출
                // DOCUNOTE-101 Stage 22: isContentCoordinate=true 전달
                when (handleType) {
                    com.starpiece.docunote.presentation.compose.selection.HandleType.START -> {
                        paragraphViewModel.updateSelectionByStartHandle(
                            screenX = contentX,   // DOCUNOTE-101 Stage 12: Use content coordinates
                            screenY = contentY,   // DOCUNOTE-101 Stage 12: Use content coordinates
                            positionCalculator = editorDependencies.positionCalculator,
                            viewportState = cachedViewportState,
                            isContentCoordinate = true  // DOCUNOTE-101 Stage 22: 이중 변환 방지
                        )
                    }
                    com.starpiece.docunote.presentation.compose.selection.HandleType.END -> {
                        paragraphViewModel.updateSelectionByEndHandle(
                            screenX = contentX,   // DOCUNOTE-101 Stage 12: Use content coordinates
                            screenY = contentY,   // DOCUNOTE-101 Stage 12: Use content coordinates
                            positionCalculator = editorDependencies.positionCalculator,
                            viewportState = cachedViewportState,
                            isContentCoordinate = true  // DOCUNOTE-101 Stage 22: 이중 변환 방지
                        )
                    }
                }
            },
            onHandleDragEnd = { handleType ->
                // DOCUNOTE-48 Stage 6: 핸들 드래그 종료 시 Context Menu 표시
                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[DOCUNOTE-48 Stage 6] onHandleDragEnd: handleType=$handleType")
                }
                // DOCUNOTE-48 Stage 6: 공통 함수 사용 (DRY 원칙)
                showContextMenuForSelection()
            },
            // DOCUNOTE-21 Stage 10: 도형 그리기 시작 콜백 (Screen 픽셀 → EMU 변환)
            // LLD 섹션 9.1 데이터 흐름: UGL(Screen) → EC(Content→EMU) → SVM.startDrawing(EMU)
            onShapeDrawStart = { screenOffset ->
                // Screen → Content 좌표 변환 (DOCUNOTE-101 Stage 12 패턴)
                val (contentX, contentY) = transformState.screenToContent(screenOffset.x, screenOffset.y)
                // Content(Pixel) → EMU 변환
                val emuX = CoordinateSystem.pixelToEMU(contentX, dpi).toInt()
                val emuY = CoordinateSystem.pixelToEMU(contentY, dpi).toInt()
                val startEMU = com.starpiece.docunote.domain.layout.model.PointEMU(emuX, emuY)

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[DOCUNOTE-21 Stage 10] onShapeDrawStart: screen=$screenOffset, content=($contentX, $contentY), emu=($emuX, $emuY)")
                }

                shapeViewModel.startDrawing(startEMU)
            },
            // DOCUNOTE-21 Stage 10: 도형 그리기 이동 콜백 (Screen 픽셀 → EMU 변환)
            onShapeDrawMove = { screenOffset ->
                val (contentX, contentY) = transformState.screenToContent(screenOffset.x, screenOffset.y)
                val emuX = CoordinateSystem.pixelToEMU(contentX, dpi).toInt()
                val emuY = CoordinateSystem.pixelToEMU(contentY, dpi).toInt()
                val currentEMU = com.starpiece.docunote.domain.layout.model.PointEMU(emuX, emuY)

                shapeViewModel.updateDrawing(currentEMU)
            },
            // DOCUNOTE-21 Stage 10: 도형 그리기 종료 콜백
            // commitShape()에서 최소 크기 검증 후 ShapeEngine을 통해 Document에 도형 추가
            onShapeDrawEnd = {
                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[DOCUNOTE-21 Stage 10] onShapeDrawEnd")
                }
                shapeViewModel.commitShape()
                // 도형 생성 후 렌더링 트리거 (RenderingPipeline에서 완성된 도형 렌더링)
                renderingViewModel.triggerRender()
                // 도형 그리기 완료 후 TextInput 모드 복귀
                onShapeCommitted()
            },
            // DOCUNOTE-21 Stage 10: 도형 탭 콜백 (히트 테스트로 선택/해제)
            // LLD 섹션 9.2 데이터 흐름: UGL(Screen) → EC(Content→EMU) → SVM.hitTest(EMU)
            onShapeTap = { screenOffset ->
                val (contentX, contentY) = transformState.screenToContent(screenOffset.x, screenOffset.y)
                val emuX = CoordinateSystem.pixelToEMU(contentX, dpi).toInt()
                val emuY = CoordinateSystem.pixelToEMU(contentY, dpi).toInt()

                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[DOCUNOTE-21 Stage 10] onShapeTap: screen=$screenOffset, emu=($emuX, $emuY)")
                }

                // 히트 테스트: 해당 좌표에 도형이 있으면 선택, 없으면 해제
                val hitShapeId = shapeViewModel.hitTest(emuX, emuY)
                if (hitShapeId != null) {
                    shapeViewModel.selectShape(hitShapeId)
                } else {
                    shapeViewModel.deselectShape()
                }
            },
            // DOCUNOTE-101 Stage 7: ViewportManager 전달 (줌/패닝 제스처 처리용)
            viewportManager = viewportManager,
            onTransformChanged = {
                // 줌/패닝 변경 시 재렌더링 트리거
                renderingViewModel.triggerRender()
            },
            modifier = Modifier.zIndex(5f)
        )

        // Stage 16: BasicTextField - Off-screen, IME only
        // - 화면 밖 위치 (offset(-1000.dp, -1000.dp))
        // - 최소 크기 (size(1.dp))
        // - 최하위 레이어 (zIndex = -1f)
        // - FocusRequester로 제어 (Stage 17에서 사용)
        BasicTextField(
            value = textFieldValue,
            onValueChange = { newValue ->
                // Stage 13 Hotfix 3: IME 상태 보존 방식 (TextField를 IME 전용 버퍼로 사용)
                if (BuildConfig.DEBUG) {
                    Log.d("EditorCanvas", "[Hotfix 3] onValueChange: text='${newValue.text}', composition=${newValue.composition}")
                }

                // 1. TextField는 IME가 주도 - 그대로 받아들임
                textFieldValue = newValue

                val composition = newValue.composition

                if (composition == null) {
                    // 2. Composition 완료 (null) - 새 텍스트를 Document에 커밋
                    val newTextLength = newValue.text.length

                    if (newTextLength < lastCommittedLength) {
                        // 사용자가 Backspace로 TextField 내용 삭제
                        // Document는 건드리지 않고 버퍼만 리셋
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorCanvas", "[Hotfix 3] TextField cleared by user (backspace)")
                        }
                        lastCommittedLength = newTextLength
                    } else if (newTextLength > lastCommittedLength) {
                        // 정상 커밋: 새 텍스트만 추출
                        val newText = newValue.text.substring(lastCommittedLength)
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorCanvas", "[Hotfix 3] Committing new text: '$newText'")
                        }
                        textInputViewModel.insertText(newText)
                        lastCommittedLength = newTextLength
                    }

                    // Composing text 종료
                    textInputViewModel.setComposingText("")

                    // 버퍼 오버플로우 방지: 1000자 이상이면 리셋
                    if (newValue.text.length > 1000) {
                        if (BuildConfig.DEBUG) {
                            Log.d("EditorCanvas", "[Hotfix 3] Buffer overflow, resetting")
                        }
                        textFieldValue = TextFieldValue("")
                        lastCommittedLength = 0
                    }
                } else {
                    // 3. Composing 중 - overlay 렌더링만 (Document 업데이트 안 함)
                    val composingText = newValue.text.substring(
                        composition.start,
                        composition.end
                    )
                    if (BuildConfig.DEBUG) {
                        Log.d("EditorCanvas", "[Hotfix 3] Composing: '$composingText'")
                    }
                    textInputViewModel.setComposingText(composingText)
                }
            },
            modifier = Modifier
                .size(1.dp)  // 최소 크기
                .offset(x = (-1000).dp, y = (-1000).dp)  // 화면 밖
                .zIndex(-1f)  // 최하위 레이어
                .focusRequester(focusRequester),  // Stage 17에서 focus 제어
            textStyle = TextStyle.Default,
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Default
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    // Enter 키는 "\n" 문자로 insertText에 전달됨
                    // TextInputViewModel.insertText()가 "\n" 감지 시
                    // createNewParagraph() 자동 호출
                }
            )
        )
    }

    // DOCUNOTE-50 Stage 13: Z-Order 검증 로그
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("EditorCanvas", "[Stage 13 Debug] Z-Order verification:")
            Log.d("EditorCanvas", "  - composingText='${textInputViewState.composingText}'")
            Log.d("EditorCanvas", "  - cursorPosition=${editorViewState.cursorPosition}")
            Log.d("EditorCanvas", "  - BasicTextField: zIndex=-1f (off-screen, IME only)")
            Log.d("EditorCanvas", "  - TextLayer: zIndex=0f (텍스트 렌더링 + Composing Text inline)")
            Log.d("EditorCanvas", "  - SelectionLayer: zIndex=1f (선택 영역 하이라이트)")
            Log.d("EditorCanvas", "  - InkLayer: zIndex=2f (손글씨 렌더링)")
            Log.d("EditorCanvas", "  - ShapeLayer: zIndex=2.5f (도형 프리뷰/핸들, liveShape=${liveShapeState != null}, selected=${selectedShapeElement != null})")
            Log.d("EditorCanvas", "  - ImageLayer: zIndex=2.7f (이미지 핸들, selected=${selectedImageElement != null})")
            Log.d("EditorCanvas", "  - CursorLayer: zIndex=3f (커서)")
            Log.d("EditorCanvas", "  - UnifiedGestureLayer: zIndex=5f (모든 입력 제스처 처리, InputMode=$inputMode)")
        }
    }
}

/**
 * 키보드 입력 처리 헬퍼 함수 (Task 4.2-4.3)
 *
 * 책임:
 * - 텍스트 추가 감지 → insertText() 호출
 * - Backspace 감지 → deleteText() 호출
 * - Enter 키는 "\n" 문자로 insertText()에 전달 (자동 처리)
 *
 * @param oldValue 이전 TextFieldValue
 * @param newValue 새 TextFieldValue
 * @param textInputViewModel 텍스트 입력 ViewModel
 */
/**
 * 선택된 도형의 드래그 조작 모드
 *
 * TextInput 모드에서 도형이 선택된 상태의 드래그를 분류합니다.
 * 드래그 시작점이 핸들 위인지, 도형 본체 위인지, 또는 도형 외부인지에 따라
 * 다른 조작 모드로 전환됩니다.
 *
 * @see EditorCanvas onTextDrag 콜백에서 shapeDragMode로 사용
 */
private enum class ShapeDragMode {
    /** 도형 조작 없음 (기본 텍스트 선택 동작) */
    NONE,
    /** 도형 본체 드래그 — moveSelectedShape */
    MOVE,
    /** 리사이즈 핸들 드래그 — resizeSelectedShape */
    RESIZE,
    /** 회전 핸들 드래그 — rotateSelectedShape */
    ROTATE
}

/**
 * 선택된 이미지의 드래그 조작 모드 (DOCUNOTE-22 Stage 7)
 *
 * [ShapeDragMode]와 동일한 패턴으로, TextInput 모드에서 이미지가 선택된 상태의
 * 드래그를 분류합니다. 드래그 시작점이 핸들 위인지, 이미지 본체 위인지,
 * 또는 이미지 외부인지에 따라 다른 조작 모드로 전환됩니다.
 *
 * @see EditorCanvas onTextDrag 콜백에서 imageDragMode로 사용
 */
private enum class ImageDragMode {
    /** 이미지 조작 없음 (다음 핸들러로 폴백) */
    NONE,
    /** 이미지 본체 드래그 — moveSelectedImage */
    MOVE,
    /** 리사이즈 핸들 드래그 — resizeSelectedImage (종횡비 유지) */
    RESIZE,
    /** 회전 핸들 드래그 — rotateSelectedImage */
    ROTATE
}

private fun handleKeyboardInput(
    oldValue: TextFieldValue,
    newValue: TextFieldValue,
    textInputViewModel: TextInputViewModel
) {
    when {
        // Task 4.2: 텍스트 추가
        newValue.text.length > oldValue.text.length -> {
            val insertedText = newValue.text.substring(oldValue.text.length)
            if (BuildConfig.DEBUG) {
                Log.d("EditorCanvas", "Text changed: '${oldValue.text}' → '${newValue.text}'")
                Log.d("EditorCanvas", "insertText called: '$insertedText'")
            }
            textInputViewModel.insertText(insertedText)
        }
        // Task 4.3: Backspace (텍스트 삭제)
        newValue.text.length < oldValue.text.length -> {
            if (BuildConfig.DEBUG) {
                Log.d("EditorCanvas", "Backspace pressed, deleteBackward called")
            }
            textInputViewModel.deleteText()  // defaults to BACKWARD
        }
    }
}
