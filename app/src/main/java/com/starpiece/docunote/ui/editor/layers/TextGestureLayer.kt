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
 * Text Gesture Layer (DOCUNOTE-88 Stage 16)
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
 * - Tap: 커서 이동 + BasicTextField focus 활성화 (Stage 17)
 * - Long Press: 단어 선택 + Context Menu (Stage 17)
 * - Double Tap: 단어 선택 (Stage 18)
 * - Drag: 선택 영역 확장 (Stage 18)
 *
 * Architecture:
 * - Presentation Layer의 UI 컴포넌트
 * - EditorViewModel에 대한 의존성만 가짐
 * - MVVM 패턴 유지 (View → ViewModel → Domain)
 *
 * @param editorViewModel Editor ViewModel (커서 이동, 선택 영역 관리)
 * @param focusRequester BasicTextField에 focus 요청 (Stage 17에서 사용)
 * @param modifier Compose Modifier
 */
@Composable
fun TextGestureLayer(
    editorViewModel: EditorViewModel,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(4f)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset ->
                        // TODO: Stage 17 - Tap 처리
                        // 1. offset → DocumentPosition 변환 (PositionCalculator.getPositionAt)
                        // 2. EditorViewModel.moveCursor(position)
                        // 3. focusRequester.requestFocus() - BasicTextField IME 활성화
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 16] Tap detected at offset=$offset (TODO: Stage 17 implementation)")
                        }
                    },
                    onLongPress = { offset ->
                        // TODO: Stage 17 - Long Press 처리
                        // 1. offset → DocumentPosition 변환
                        // 2. EditorViewModel.selectWordAt(position)
                        // 3. EditorViewModel.showContextMenu(anchorView) - Context Menu 표시
                        if (BuildConfig.DEBUG) {
                            Log.d("TextGestureLayer", "[Stage 16] Long press detected at offset=$offset (TODO: Stage 17 implementation)")
                        }
                    }
                )
            }
    )
}
