package com.starpiece.docunote.ui.editor.layers

import android.util.Log
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel

/**
 * Text Gesture Layer (DOCUNOTE-88 Stage 16-17)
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
 * - Double Tap: 단어 선택 (Stage 18)
 * - Drag: 선택 영역 확장 (Stage 18)
 *
 * Architecture:
 * - Presentation Layer의 UI 컴포넌트
 * - EditorViewModel에 대한 의존성만 가짐
 * - MVVM 패턴 유지 (View → ViewModel → Domain)
 *
 * Stage 17 Implementation:
 * - Tap: setCursorByScreenTouch() + focusRequester.requestFocus()
 * - Long Press: startSelection() + showContextMenu() (단어 선택 미지원 시 커서 이동)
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
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(4f)
            .pointerInput(Unit) {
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

                        // 1. 선택 시작 (EditorViewModel.startSelection)
                        // Note: selectWordAt() API가 없으므로 startSelection() 사용
                        // 단어 선택은 추후 구현 (Stage 18 또는 별도 이슈)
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
                    }
                )
            }
    )
}
