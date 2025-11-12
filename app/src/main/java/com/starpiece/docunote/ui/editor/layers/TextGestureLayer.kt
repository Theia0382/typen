package com.starpiece.docunote.ui.editor.layers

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
import androidx.compose.ui.zIndex
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel

/**
 * Text Gesture Layer (DOCUNOTE-88 Stage 16-18, Stage 20, Stage 21)
 *
 * Z-order 4f에서 모든 텍스트 관련 제스처 처리.
 * BasicTextField는 off-screen으로 이동하여 IME 전용으로 사용.
 *
 * 설계 근거 (Stage 16 Design):
 * - BasicTextField: IME 전용 버퍼 (화면 밖, zIndex=-1f)
 * - TextGestureLayer: 모든 터치 제스처 처리 (최상위, zIndex=4f)
 * - 관심사 분리: IME 로직 vs 터치 제스처 로직
 *
 * 처리하는 제스처:
 * - Tap: 커서 이동 + BasicTextField focus 활성화 (Stage 17 완료)
 * - Long Press: 단어 선택 + Context Menu (Stage 17 완료)
 * - Double Tap: 단어 선택 (Stage 18 완료)
 * - Drag: 선택 영역 확장 (Stage 18 완료, Stage 20에서 조건부로 수정, Stage 21 성능 측정)
 *
 * Architecture:
 * - Presentation Layer의 UI 컴포넌트
 * - EditorViewModel에 대한 의존성만 가짐
 * - MVVM 패턴 유지 (View → ViewModel → Domain)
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
 * @param editorViewModel Editor ViewModel (커서 이동, 선택 영역 관리)
 * @param focusRequester BasicTextField에 focus 요청 (Stage 17에서 사용)
 * @param anchorView Context Menu anchor view (Stage 17에서 사용)
 * @param modifier Compose Modifier
 */
@Composable
fun TextGestureLayer(
    editorViewModel: EditorViewModel,
    focusRequester: FocusRequester,
    anchorView: android.view.View,
    modifier: Modifier = Modifier
) {
    // Stage 20: InputMode 구독 (조건부 제스처 연결)
    val viewState by editorViewModel.viewState.collectAsState()
    val inputMode = viewState.inputMode

    // Stage 21: 성능 측정용 타임스탬프 (Remember state)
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
                        // Stage 17: Tap 처리 - 커서 이동 + IME 활성화
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 17] Tap at offset=$offset")
                        }

                        // 1. 터치 위치 → 커서 이동 (EditorViewModel이 ViewportState 생성)
                        editorViewModel.setCursorByScreenTouch(
                            screenX = offset.x,
                            screenY = offset.y,
                            viewportState = editorViewModel.createViewportStateForGesture()
                        )

                        // 2. BasicTextField focus 요청 (IME 활성화)
                        focusRequester.requestFocus()

                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 17] Cursor moved and IME activated")
                        }
                    },
                    onLongPress = { offset ->
                        // Stage 17: Long Press 처리 - 단어 선택 + Context Menu
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 17] Long press at offset=$offset")
                        }

                        // 1. 선택 시작 (단어 경계 자동 감지 by findWordBoundaries)
                        editorViewModel.startSelection(
                            screenX = offset.x,
                            screenY = offset.y,
                            positionCalculator = editorViewModel.positionCalculator,
                            viewportState = editorViewModel.createViewportStateForGesture()
                        )

                        // 2. Context Menu 표시
                        editorViewModel.showContextMenu(anchorView)

                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 17] Selection started and context menu shown")
                        }
                    },
                    onDoubleTap = { offset ->
                        // Stage 18: Double Tap 처리 - 단어 선택
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 18] Double tap at offset=$offset")
                        }

                        // startSelection()은 내부적으로 findWordBoundaries()를 호출하여
                        // 터치 위치의 단어를 자동으로 감지하고 선택함
                        editorViewModel.startSelection(
                            screenX = offset.x,
                            screenY = offset.y,
                            positionCalculator = editorViewModel.positionCalculator,
                            viewportState = editorViewModel.createViewportStateForGesture()
                        )

                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 18] Word selected at $offset")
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
                                    Log.d("TextGestureLayer", "[Stage 21] Drag started at: $offset, time=$now")
                                }

                                // 드래그 시작 위치에서 선택 시작 (단어 경계 자동 감지)
                                editorViewModel.startSelection(
                                    screenX = offset.x,
                                    screenY = offset.y,
                                    positionCalculator = editorViewModel.positionCalculator,
                                    viewportState = editorViewModel.createViewportStateForGesture()
                                )
                            },
                            onDrag = { change, _ ->
                                // Stage 21: 성능 측정 - 이벤트 간격 계산
                                val now = System.currentTimeMillis()
                                val deltaTime = now - lastDragEventTime.value
                                lastDragEventTime.value = now

                                if (BuildConfig.DEBUG) {
                                    Log.d("TextGestureLayer", "[Stage 21] onDrag delta: ${deltaTime}ms, position: ${change.position}")
                                }

                                // Stage 18: Drag 중 - 선택 영역 확장
                                change.consume()  // 이벤트 소비 (TextInput 모드에서만)

                                val currentOffset = change.position

                                // 선택 영역 확장 (updateSelection)
                                editorViewModel.updateSelection(
                                    screenX = currentOffset.x,
                                    screenY = currentOffset.y,
                                    positionCalculator = editorViewModel.positionCalculator,
                                    viewportState = editorViewModel.createViewportStateForGesture()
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
