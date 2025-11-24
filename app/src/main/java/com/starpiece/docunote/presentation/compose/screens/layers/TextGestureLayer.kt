package com.starpiece.docunote.presentation.compose.editor.layers

import android.content.ClipboardManager
import android.util.Log
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.ui.editor.util.EditorGestureHandlers
import com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuItem
import com.starpiece.docunote.presentation.compose.contextmenu.model.ContextMenuAction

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
 * - Long Press + Drag: 단어 선택 + 선택 영역 확장 + Context Menu (Stage 11에서 통합)
 * - Double Tap: 비활성화 (Stage 11에서 제거)
 * - 단순 Drag: 제거됨 (Stage 11에서 Long Press 후에만 가능)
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
 * Stage 11 Implementation (제스처 할당 수정):
 * - detectDragGesturesAfterLongPress로 Long Press + Drag 통합 처리
 * - Double Tap 비활성화 (단어 선택은 Long Press로만)
 * - 단순 Drag로 선택 영역 확장 제거 (Long Press 후에만 가능)
 * - Context Menu는 Long Press 종료 시점에 표시
 * - contextMenuPosition 상태로 Drag 중 Context Menu 위치 업데이트
 *
 * @param editorDependencies Editor 의존성 (positionCalculator, textEditorEngine 등)
 * @param paragraphViewModel Paragraph ViewModel (선택 영역 관리)
 * @param cursorViewModel 커서 ViewModel (커서 위치 관리)
 * @param inputMode 현재 입력 모드 (TextInput 또는 HandwritingInput)
 * @param focusRequester BasicTextField에 focus 요청 (Stage 17, Stage 25에서 사용)
 * @param onShowContextMenu Context Menu 표시 콜백 (Stage 27: MVP → MVVM)
 * @param modifier Compose Modifier
 */
@Composable
fun TextGestureLayer(
    editorDependencies: EditorDependencies,
    paragraphViewModel: ParagraphViewModel,
    cursorViewModel: CursorViewModel,
    inputMode: InputMode,
    focusRequester: FocusRequester,
    onShowContextMenu: (Offset, List<ContextMenuItem>) -> Unit,
    modifier: Modifier = Modifier
) {

    // DOCUNOTE-92 Stage 6: Clipboard 상태는 Long Press 시점에 확인 (Stage 5 버그 수정)
    val context = LocalContext.current
    val clipboardManager = context.getSystemService(ClipboardManager::class.java)

    // Stage 21: 성능 측정용 타임스탐프 (Remember state)
    val dragStartTime = remember { mutableStateOf(0L) }
    val lastDragEventTime = remember { mutableStateOf(0L) }

    // Stage 11: Context Menu 위치 저장 (detectDragGesturesAfterLongPress용)
    val contextMenuPosition = remember { mutableStateOf(Offset.Zero) }

    // Stage 20: InputMode 전환 로깅 (디버깅용)
    if (BuildConfig.DEBUG) {
        Log.d("TextGestureLayer", "[Stage 20] Current inputMode=${inputMode.displayName()}")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(4f)
            // Stage 17-18, Stage 20: Tap 제스처 (모든 모드에서 활성화)
            // DOCUNOTE-50 Stage 8: 스타일러스 펜은 제외 (InkLayer에서 처리)
            .pointerInput("tap_gestures") {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)

                    // DOCUNOTE-50 Stage 8: 스타일러스 필터링
                    // 스타일러스/지우개는 InkLayer에서 처리
                    if (down.type == PointerType.Stylus || down.type == PointerType.Eraser) {
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 8] Stylus/Eraser filtered out: type=${down.type}")
                        }
                        return@awaitEachGesture
                    }

                    // 손가락 터치만 Tap 처리
                    val up = waitForUpOrCancellation()
                    if (up != null) {
                        val offset = up.position

                        // DOCUNOTE-92 Stage 10: 터치 커서 이동 버그 수정
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 10] Tap at offset=$offset - moving cursor")
                        }

                        val dpi = (editorDependencies.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI() ?: 160f
                        val tempRect = Rectangle2D(0f, 0f, 9144000f, 13716000f)
                        val tempViewportState = com.starpiece.docunote.domain.layout.ViewportState(
                            viewport = tempRect,
                            dpi = dpi
                        )

                        // 버그 수정: startSelection() → setCursorByScreenTouch()
                        cursorViewModel.setCursorByScreenTouch(
                            screenX = offset.x,
                            screenY = offset.y,
                            viewportState = tempViewportState
                        )

                        // IME 활성화
                        focusRequester.requestFocus()
                    }
                }
            }
            // Stage 11: Long Press + Drag 제스처 (detectDragGesturesAfterLongPress로 통합)
            // TextInput 모드: Long Press → 단어 선택 + Context Menu, Long Press + Drag → 선택 영역 확장
            // HandwritingInput 모드: Long Press + Drag 비활성화 → InkLayer로 이벤트 전달
            // DOCUNOTE-50 Stage 9: awaitEachGesture 기반으로 재작성, 스타일러스 필터링 추가
            .let { modifier ->
                if (inputMode == InputMode.TextInput) {
                    // TextInput 모드: Long Press + Drag 제스처 활성화
                    modifier.pointerInput("longpress_selection") {
                        awaitEachGesture {
                            // Step 1: 첫 번째 포인터 다운 이벤트
                            val down = awaitFirstDown(requireUnconsumed = false)

                            // Step 2: 스타일러스/지우개 필터링
                            if (down.type == PointerType.Stylus || down.type == PointerType.Eraser) {
                                if (BuildConfig.DEBUG) {
                                    Log.d("TextGestureLayer", "[Stage 9] Stylus/Eraser filtered out: type=${down.type}")
                                }
                                return@awaitEachGesture
                            }

                            // Step 3: Long Press 대기
                            val longPress = awaitLongPressOrCancellation(down.id)
                            if (longPress == null) {
                                // Long Press 취소됨 (포인터 이동 또는 해제)
                                return@awaitEachGesture
                            }

                            // Step 4: Long Press 완료 - 단어 선택 (기존 onDragStart 로직)
                            val initialPosition = longPress.position
                            contextMenuPosition.value = initialPosition

                            val now = System.currentTimeMillis()
                            dragStartTime.value = now
                            lastDragEventTime.value = now

                            // ViewportState 생성 및 startSelection 호출
                            val dpi = (editorDependencies.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI() ?: 160f
                            val tempViewportState = com.starpiece.docunote.domain.layout.ViewportState(
                                viewport = Rectangle2D(0f, 0f, 9144000f, 13716000f),
                                dpi = dpi
                            )
                            paragraphViewModel.startSelection(
                                screenX = initialPosition.x,
                                screenY = initialPosition.y,
                                positionCalculator = editorDependencies.positionCalculator,
                                viewportState = tempViewportState
                            )

                            if (BuildConfig.DEBUG) {
                                Log.d("TextGestureLayer", "[Stage 9] Long press selection started at: $initialPosition")
                            }

                            // Step 5: Drag 이벤트 처리 루프
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break

                                if (change.pressed) {
                                    // 기존 onDrag 로직
                                    val dragNow = System.currentTimeMillis()
                                    val deltaTime = dragNow - lastDragEventTime.value
                                    lastDragEventTime.value = dragNow

                                    change.consume()

                                    val currentOffset = change.position
                                    contextMenuPosition.value = currentOffset

                                    val dragDpi = (editorDependencies.positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI() ?: 160f
                                    val dragViewportState = com.starpiece.docunote.domain.layout.ViewportState(
                                        viewport = Rectangle2D(0f, 0f, 9144000f, 13716000f),
                                        dpi = dragDpi
                                    )
                                    paragraphViewModel.updateSelection(
                                        screenX = currentOffset.x,
                                        screenY = currentOffset.y,
                                        positionCalculator = editorDependencies.positionCalculator,
                                        viewportState = dragViewportState
                                    )

                                    if (BuildConfig.DEBUG) {
                                        Log.d("TextGestureLayer", "[Stage 9] Selection drag delta: ${deltaTime}ms, position: $currentOffset")
                                    }
                                } else {
                                    // Step 6: Up 이벤트 - 기존 onDragEnd 로직
                                    val totalTime = System.currentTimeMillis() - dragStartTime.value

                                    if (BuildConfig.DEBUG) {
                                        Log.d("TextGestureLayer", "[Stage 9] Selection drag ended, total duration: ${totalTime}ms")
                                    }

                                    // Context Menu 항목 생성 및 표시
                                    val hasClipboardContent = clipboardManager.hasPrimaryClip() &&
                                        clipboardManager.primaryClip?.getItemAt(0)?.text?.isNotEmpty() == true
                                    val menuItems = buildContextMenuItems(paragraphViewModel, hasClipboardContent)
                                    onShowContextMenu(contextMenuPosition.value, menuItems)

                                    break
                                }
                            }
                        }
                    }
                } else {
                    // HandwritingInput/ShapeDrawing 모드: Long Press + Drag 비활성화
                    // 이벤트가 하위 레이어(InkLayer, Z=2f)로 전달됨
                    if (BuildConfig.DEBUG) {
                        Log.d("TextGestureLayer", "[Stage 20] Long press + drag gesture disabled - events pass through to InkLayer (${inputMode.displayName()} mode)")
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
): List<ContextMenuItem> {
    val items = mutableListOf<ContextMenuItem>()

    // Stage 35: Cut (선택 영역 있을 때 활성화)
    // Stage 8-1: paragraphViewModel 사용
    items.add(
        ContextMenuItem(
            id = "cut",
            title = "잘라내기",
            action = ContextMenuAction.Cut,
            isEnabled = paragraphViewModel.canCopy() && paragraphViewModel.canDelete()
        )
    )

    // Copy (선택 영역 있을 때 활성화)
    // Stage 8-1: paragraphViewModel 사용
    items.add(
        ContextMenuItem(
            id = "copy",
            title = "복사",
            action = ContextMenuAction.Copy,
            isEnabled = paragraphViewModel.canCopy()
        )
    )

    // Paste (클립보드에 내용 있을 때 활성화)
    // DOCUNOTE-92 Stage 5: hasClipboardContent를 통한 동적 활성화
    items.add(
        ContextMenuItem(
            id = "paste",
            title = "붙여넣기",
            action = ContextMenuAction.Paste,
            isEnabled = hasClipboardContent
        )
    )

    // Delete (선택 영역 있을 때 활성화)
    // Stage 8-1: paragraphViewModel 사용
    items.add(
        ContextMenuItem(
            id = "delete",
            title = "삭제",
            action = ContextMenuAction.Delete,
            isEnabled = paragraphViewModel.canDelete()
        )
    )

    return items
}
