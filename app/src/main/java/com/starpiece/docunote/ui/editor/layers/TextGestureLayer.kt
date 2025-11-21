package com.starpiece.docunote.ui.editor.layers

import android.content.ClipboardManager
import android.util.Log
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.ui.editor.util.EditorGestureHandlers

/**
 * Text Gesture Layer (DOCUNOTE-88 Stage 16-18, Stage 20, Stage 21, Stage 25; DOCUNOTE-90 Stage 27; DOCUNOTE-74 Stage 8-2)
 *
 * Z-order 4f에서 모든 텍스트 관련 제스처 처리.
 * BasicTextField는 off-screen으로 이동하여 IME 전용으로 사용.
 *
 * 설계 근거 (Stage 16 Design):
 * - BasicTextField: IME 전용 버퍼 (화면 밖, zIndex=-1f)
 * - TextGestureLayer: 모든 터치 제스처 처리 (최상위, zIndex=4f)
 * - 관심사 분리: IME 로직 vs 터치 제스처 로직
 *
 * EditorViewModel 의존성 제거 (DOCUNOTE-74 Stage 8-2):
 * - editorViewModel을 EditorDependencies로 분해
 * - positionCalculator 접근은 editorDependencies에서 직접
 * - ViewportState 생성은 ParagraphViewModel의 메서드로 변경
 *
 * 처리하는 제스처:
 * - Tap: 커서 이동 + BasicTextField focus 활성화 (Stage 17 완료, Stage 25에서 리팩토링)
 * - Long Press: 단어 선택 + Context Menu (Stage 17 완료)
 * - Double Tap: 단어 선택 (Stage 18 완료)
 * - Drag: 선택 영역 확장 (Stage 18 완료, Stage 20에서 조건부로 수정, Stage 21 성능 측정)
 *
 * Architecture:
 * - Presentation Layer의 UI 컴포넌트
 * - EditorDependencies와 ParagraphViewModel에 대한 의존성 가짐
 * - MVVM 패턴 유지 (View → ViewModel → Compose)
 * - Stage 27: android.view.View 의존성 제거, 콜백 방식으로 리팩토링
 * - Stage 8-1: Selection/Clipboard 로직을 ParagraphViewModel으로 분리
 *
 * Stage 17 Implementation:
 * - Tap: setCursorByScreenTouch() + focusRequester.requestFocus()
 * - Long Press: startSelection() + showContextMenu()
 *
 * Stage 18 Implementation:
 * - Double Tap: startSelection() - 단어 경계 자동 감지 (findWordBoundaries)
 * - Drag: updateSelection() - 선택 영역 확장
 * - 제스처 우선순위: Compose가 자동 처리 (Double Tap > Tap, Drag > Tap)
 *
 * Stage 20 Implementation (손글씨 입력 복구):
 * - InputMode 기반 조건부 제스처 연결
 * - TextInput 모드: Drag 제스처 활성화 (텍스트 선택)
 * - HandwritingInput 모드: Drag 제스처 비활성화 (InkLayer로 이벤트 전달)
 * - Tap/LongPress/DoubleTap: 모든 모드에서 활성화
 *
 * Stage 21 Implementation (성능 측정):
 * - Drag 이벤트 간격 측정 (타임스탬프 로깅)
 * - 성능 병목 지점 식별
 * - 60fps(16ms) 기준 성능 모니터링
 *
 * Stage 25 Implementation (DRY 리팩토링):
 * - Tap 제스처 로직을 EditorGestureHandlers.handleTap()으로 추출
 * - InkLayer와 공용 로직 사용 (중복 제거)
 * - EditorCanvas에서 조건부 렌더링 (TextInput 모드만)
 *
 * Stage 27 Implementation (MVP → MVVM 리팩토링):
 * - android.view.View 파라미터 제거
 * - onShowContextMenu 콜백 추가: (Offset, List<ContextMenuItem>) -> Unit
 * - Long Press 핸들러: contextMenuManager 호출 대신 콜백 사용
 * - EditorCanvas의 State를 통해 Context Menu 관리 (MVVM)
 * - Unidirectional Data Flow: 하위 → 상위 (콜백), 상위 → 하위 (State)
 *
 * Stage 8-1 Implementation (Selection/Clipboard 메서드 분리):
 * - ParagraphViewModel 파라미터 추가
 * - Selection 메서드 호출을 paragraphViewModel으로 이동
 * - Context Menu 항목 생성 시 paragraphViewModel 상태 확인
 *
 * @param editorDependencies Editor 의존성 (positionCalculator, textEditorEngine 등)
 * @param paragraphViewModel Paragraph ViewModel (선택 영역 관리)
 * @param inputMode 현재 입력 모드 (TextInput 또는 HandwritingInput)
 * @param focusRequester BasicTextField에 focus 요청 (Stage 17, Stage 25에서 사용)
 * @param onShowContextMenu Context Menu 표시 콜백 (Stage 27: MVP → MVVM)
 * @param modifier Compose Modifier
 */
@Composable
fun TextGestureLayer(
    editorDependencies: EditorDependencies,
    paragraphViewModel: ParagraphViewModel,
    inputMode: InputMode,
    focusRequester: FocusRequester,
    onShowContextMenu: (Offset, List<com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem>) -> Unit,
    modifier: Modifier = Modifier
) {

    // DOCUNOTE-92 Stage 6: Clipboard 상태는 Long Press 시점에 확인 (Stage 5 버그 수정)
    val context = LocalContext.current
    val clipboardManager = context.getSystemService(ClipboardManager::class.java)

    // Stage 21: 성능 측정용 타임스탐프 (Remember state)
    val dragStartTime = remember { mutableStateOf(0L) }
    val lastDragEventTime = remember { mutableStateOf(0L) }

    // Stage 20: InputMode 전환 로깅 (디버깅용)
    if (BuildConfig.DEBUG) {
        Log.d("TextGestureLayer", "[Stage 20] Current inputMode=${inputMode.displayName()}")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(4f)
            // Stage 17-18, Stage 20: Tap, Long Press, Double Tap 제스처 (모든 모드에서 활성화)
            .pointerInput("tap_gestures") {
                detectTapGestures(
                    onTap = { offset ->
                        // Stage 17, Stage 25: Tap 처리 - 공용 핸들러 사용 (DRY)
                        // Stage 8-1: CursorViewModel 파라미터 추가
                        // DOCUNOTE-74 Stage 8-2: editorViewModel → editorDependencies 변경
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 8-1] Tap at offset=$offset (using shared handler)")
                        }

                        // Stage 25: EditorGestureHandlers.handleTap() 사용 불가
                        // DOCUNOTE-74 Stage 8-2: editorViewModel 제거로 handleTap 호출 불가
                        // 새 버전은 ParagraphViewModel의 setCursor 메서드를 사용해야 함
                        // TODO: EditorGestureHandlers.handleTap 재설계 필요 (Stage 8-2 후속)
                        // 임시: ViewportState를 직접 생성 (EditorViewModel.createViewportStateForGesture 로직 복사)
                        // 현재는 선택 영역 설정으로 대체 (커서 이동)
                        val dpi = (editorDependencies.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI() ?: 160f
                        val tempRect = Rectangle2D(0f, 0f, 9144000f, 13716000f)
                        val tempViewportState = com.starpiece.docunote.domain.layout.ViewportState(
                            viewport = tempRect,
                            dpi = dpi
                        )

                        paragraphViewModel.startSelection(
                            screenX = offset.x,
                            screenY = offset.y,
                            positionCalculator = editorDependencies.positionCalculator,
                            viewportState = tempViewportState
                        )

                        // IME 활성화
                        focusRequester.requestFocus()
                    },
                    onLongPress = { offset ->
                        // Stage 17: Long Press 처리 - 단어 선택 + Context Menu
                        // Stage 27: 콜백 방식으로 Context Menu 전달 (MVP → MVVM)
                        // Stage 8-1: Selection 메서드를 paragraphViewModel으로 호출
                        // DOCUNOTE-74 Stage 8-2: editorViewModel → editorDependencies 변경
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 8-1] Long press at offset=$offset")
                        }

                        // 1. 선택 시작 (단어 경계 자동 감지 by findWordBoundaries)
                        val dpi2 = (editorDependencies.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI() ?: 160f
                        val tempRect2 = Rectangle2D(0f, 0f, 9144000f, 13716000f)
                        val tempViewportState = com.starpiece.docunote.domain.layout.ViewportState(
                            viewport = tempRect2,
                            dpi = dpi2
                        )
                        paragraphViewModel.startSelection(
                            screenX = offset.x,
                            screenY = offset.y,
                            positionCalculator = editorDependencies.positionCalculator,
                            viewportState = tempViewportState
                        )

                        // 2. DOCUNOTE-92 Stage 6: Long Press 시점에 클립보드 상태 직접 확인
                        val hasClipboardContent = clipboardManager.hasPrimaryClip() &&
                            clipboardManager.primaryClip?.getItemAt(0)?.text?.isNotEmpty() == true

                        // 3. Context Menu 항목 생성 (Stage 8-1: paragraphViewModel 사용, DOCUNOTE-92 Stage 6: 현시점 Clipboard 상태 전달)
                        val menuItems = buildContextMenuItems(paragraphViewModel, hasClipboardContent)

                        // 3. Stage 27: 콜백을 통해 Context Menu 표시 요청
                        // - anchorView 의존성 제거
                        // - EditorCanvas가 상태 관리 (MVVM 방식)
                        onShowContextMenu(offset, menuItems)

                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 8-1] Selection started, context menu callback invoked with ${menuItems.size} items")
                        }
                    },
                    onDoubleTap = { offset ->
                        // Stage 18: Double Tap 처리 - 단어 선택
                        // Stage 8-1: Selection 메서드를 paragraphViewModel으로 호출
                        // DOCUNOTE-74 Stage 8-2: editorViewModel → editorDependencies 변경
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 8-1] Double tap at offset=$offset")
                        }

                        // startSelection()은 내부적으로 findWordBoundaries()를 호출하여
                        // 터치 위치의 단어를 자동으로 감지하고 선택함
                        val dpi3 = (editorDependencies.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI() ?: 160f
                        val tempRect3 = Rectangle2D(0f, 0f, 9144000f, 13716000f)
                        val tempViewportState = com.starpiece.docunote.domain.layout.ViewportState(
                            viewport = tempRect3,
                            dpi = dpi3
                        )
                        paragraphViewModel.startSelection(
                            screenX = offset.x,
                            screenY = offset.y,
                            positionCalculator = editorDependencies.positionCalculator,
                            viewportState = tempViewportState
                        )

                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 8-1] Word selected at $offset")
                        }
                    }
                )
            }
            // Stage 18, Stage 20: Drag 제스처 (조건부 연결)
            // TextInput 모드: 드래그로 텍스트 선택 영역 확장
            // HandwritingInput 모드: 드래그 제스처 비활성화 → InkLayer로 이벤트 전달
            .let { modifier ->
                if (inputMode == InputMode.TextInput) {
                    // TextInput 모드: Drag 제스처 활성화
                    modifier.pointerInput("drag_selection") {
                        detectDragGestures(
                            onDragStart = { offset ->
                                // Stage 21: 성능 측정 시작
                                val now = System.currentTimeMillis()
                                dragStartTime.value = now
                                lastDragEventTime.value = now

                                if (BuildConfig.DEBUG) {
                                    Log.d("TextGestureLayer", "[Stage 8-1] Drag started at: $offset, time=$now")
                                }

                                // 드래그 시작 위치에서 선택 시작 (단어 경계 자동 감지)
                                // Stage 8-1: paragraphViewModel 사용
                                // DOCUNOTE-74 Stage 8-2: editorViewModel → editorDependencies 변경
                                val dpi4 = (editorDependencies.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI() ?: 160f
                                val tempRect4 = Rectangle2D(0f, 0f, 9144000f, 13716000f)
                                val tempViewportState = com.starpiece.docunote.domain.layout.ViewportState(
                                    viewport = tempRect4,
                                    dpi = dpi4
                                )
                                paragraphViewModel.startSelection(
                                    screenX = offset.x,
                                    screenY = offset.y,
                                    positionCalculator = editorDependencies.positionCalculator,
                                    viewportState = tempViewportState
                                )
                            },
                            onDrag = { change, _ ->
                                // Stage 21: 성능 측정 - 이벤트 간격 계산
                                val now = System.currentTimeMillis()
                                val deltaTime = now - lastDragEventTime.value
                                lastDragEventTime.value = now

                                if (BuildConfig.DEBUG) {
                                    Log.d("TextGestureLayer", "[Stage 8-1] onDrag delta: ${deltaTime}ms, position: ${change.position}")
                                }

                                // Stage 18: Drag 중 - 선택 영역 확장
                                change.consume()  // 이벤트 소비 (TextInput 모드에서만)

                                val currentOffset = change.position

                                // 선택 영역 확장 (updateSelection)
                                // Stage 8-1: paragraphViewModel 사용
                                // DOCUNOTE-74 Stage 8-2: editorViewModel → editorDependencies 변경
                                val dpi5 = (editorDependencies.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI() ?: 160f
                                val tempRect5 = Rectangle2D(0f, 0f, 9144000f, 13716000f)
                                val tempViewportState = com.starpiece.docunote.domain.layout.ViewportState(
                                    viewport = tempRect5,
                                    dpi = dpi5
                                )
                                paragraphViewModel.updateSelection(
                                    screenX = currentOffset.x,
                                    screenY = currentOffset.y,
                                    positionCalculator = editorDependencies.positionCalculator,
                                    viewportState = tempViewportState
                                )
                            },
                            onDragEnd = {
                                // Stage 21: 성능 측정 - 전체 드래그 시간
                                val totalTime = System.currentTimeMillis() - dragStartTime.value

                                if (BuildConfig.DEBUG) {
                                    Log.d("TextGestureLayer", "[Stage 21] Drag ended, total duration: ${totalTime}ms")
                                }

                                // 선택 영역이 EditorViewModel에 저장되어 있으므로 추가 작업 불필요
                            }
                        )
                    }
                } else {
                    // HandwritingInput/ShapeDrawing 모드: Drag 제스처 비활성화
                    // 이벤트가 하위 레이어(InkLayer, Z=2f)로 전달됨
                    if (BuildConfig.DEBUG) {
                        Log.d("TextGestureLayer", "[Stage 20] Drag gesture disabled - events pass through to InkLayer (${inputMode.displayName()} mode)")
                    }
                    modifier
                }
            }
    )
}

/**
 * Context Menu 항목 생성 (Stage 27, Stage 35, Stage 8-1)
 *
 * 현재 ParagraphViewModel 상태를 기반으로 활성화/비활성화된
 * Context Menu 항목 리스트를 생성합니다.
 *
 * Stage 35: Cut MenuItem 추가 (표준 순서: Cut, Copy, Paste, Delete)
 * Stage 8-1: ParagraphViewModel 사용 (EditorViewModel에서 마이그레이션)
 *
 * @param paragraphViewModel 단락 ViewModel (선택 상태, 클립보드 상태 확인)
 * @return Context Menu 항목 리스트
 */
private fun buildContextMenuItems(
    paragraphViewModel: ParagraphViewModel,
    hasClipboardContent: Boolean  // DOCUNOTE-92 Stage 5: 클립보드 상태 파라미터
): List<com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem> {
    val items = mutableListOf<com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem>()

    // Stage 35: Cut (선택 영역 있을 때 활성화)
    // Stage 8-1: paragraphViewModel 사용
    items.add(
        com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem(
            id = "cut",
            title = "잘라내기",
            action = com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Cut,
            isEnabled = paragraphViewModel.canCopy() && paragraphViewModel.canDelete()
        )
    )

    // Copy (선택 영역 있을 때 활성화)
    // Stage 8-1: paragraphViewModel 사용
    items.add(
        com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem(
            id = "copy",
            title = "복사",
            action = com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Copy,
            isEnabled = paragraphViewModel.canCopy()
        )
    )

    // Paste (클립보드에 내용 있을 때 활성화)
    // DOCUNOTE-92 Stage 5: hasClipboardContent를 통한 동적 활성화
    items.add(
        com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem(
            id = "paste",
            title = "붙여넣기",
            action = com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Paste,
            isEnabled = hasClipboardContent
        )
    )

    // Delete (선택 영역 있을 때 활성화)
    // Stage 8-1: paragraphViewModel 사용
    items.add(
        com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem(
            id = "delete",
            title = "삭제",
            action = com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction.Delete,
            isEnabled = paragraphViewModel.canDelete()
        )
    )

    return items
}
