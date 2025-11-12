package com.starpiece.docunote.ui.editor.layers

import android.util.Log
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas
import com.starpiece.docunote.presentation.ui.editor.util.EditorGestureHandlers
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel

/**
 * InkLayer Composable - 손글씨 레이어 (DOCUNOTE-86 Stage 2, DOCUNOTE-88 Stage 25)
 *
 * 책임:
 * - 손글씨 스트로크 렌더링
 * - InteractiveHandwritingCanvas 재사용
 * - HandwritingViewModel과 통합하여 Document에 저장
 * - InputMode.HandwritingInput 시에만 표시 (조건부 렌더링)
 * - HandwritingInput 모드에서 Tap 제스처 처리 (Stage 25)
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 0개
 * - 조건부 렌더링 (InputMode에 따라)
 * - State Hoisting 패턴 100% 준수
 *
 * Stage 2 완료:
 * - ✅ HandwritingViewModel 통합
 * - ✅ 스트로크 → Document 저장
 * - ✅ TODO 주석 제거
 *
 * Stage 25 완료:
 * - ✅ Tap 제스처 처리 추가 (enableTapGesture 파라미터)
 * - ✅ EditorGestureHandlers.handleTap() 사용 (DRY)
 * - ✅ HandwritingInput 모드에서 커서 이동 가능
 *
 * Design Rationale (Stage 25):
 * - HandwritingInput 모드에서도 Tap으로 커서 이동 필요
 * - TextGestureLayer가 조건부 렌더링되므로 InkLayer가 Tap 처리
 * - 공용 EditorGestureHandlers 사용으로 중복 코드 제거
 *
 * @param inputMode 입력 모드 (HandwritingInput 시에만 표시)
 * @param handwritingViewModel 손글씨 ViewModel (스트로크 저장 관리)
 * @param enableTapGesture Tap 제스처 활성화 여부 (Stage 25, HandwritingInput 모드에서 true)
 * @param editorViewModel Editor ViewModel (Tap 제스처 처리용, Stage 25)
 * @param focusRequester BasicTextField FocusRequester (Tap 제스처 처리용, Stage 25)
 * @param modifier Compose Modifier
 */
@Composable
fun InkLayer(
    inputMode: InputMode,
    handwritingViewModel: com.starpiece.docunote.presentation.viewmodel.HandwritingViewModel,
    enableTapGesture: Boolean = false,
    editorViewModel: EditorViewModel? = null,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    // 조건부 렌더링 (InputMode.HandwritingInput 시에만)
    if (inputMode == InputMode.HandwritingInput) {
        // Stage 25: Tap 제스처 추가 (조건부)
        val gestureModifier = if (enableTapGesture && editorViewModel != null && focusRequester != null) {
            modifier.pointerInput("ink_tap_gesture") {
                detectTapGestures(
                    onTap = { offset ->
                        // Stage 25: 공용 Tap 핸들러 사용
                        if (BuildConfig.DEBUG) {
                            Log.d("InkLayer", "[Stage 25] Tap detected at offset=$offset")
                        }
                        EditorGestureHandlers.handleTap(offset, editorViewModel, focusRequester)
                    }
                )
            }
        } else {
            modifier
        }

        // Stage 26 Step 1: Box 크기 로깅 추가 (근본 원인 검증)
        val sizeLoggingModifier = gestureModifier.onSizeChanged { size: IntSize ->
            if (BuildConfig.DEBUG) {
                Log.d("InkLayer.Size", "[Stage 26] Box size: width=${size.width}, height=${size.height}")
            }
        }

        // Box로 감싸서 Tap 제스처와 HandwritingCanvas 분리
        Box(modifier = sizeLoggingModifier) {
            // InteractiveHandwritingCanvas가 자체 State 관리
            // 기본 펜 설정 사용 (PenType.PEN, Color.BLACK, 2.0f)
            // Stage 27: fillMaxSize() 추가 - Canvas가 부모 Box 크기를 채우도록 함
            InteractiveHandwritingCanvas(
                modifier = Modifier.fillMaxSize(),
                onStrokeAdded = { stroke ->
                    // Stage 2: HandwritingViewModel 통합 완료
                    handwritingViewModel.addStroke(stroke)
                    if (BuildConfig.DEBUG) {
                        Log.d("InkLayer", "[Stage 2] Stroke added and saved to Document: id=${stroke.id}")
                    }
                }
            )
        }

        // LOG-5.3.1: InkLayer 표시
        SideEffect {
            if (BuildConfig.DEBUG) {
                Log.d("InkLayer", "[Stage 25] InkLayer visible (HandwritingInput mode, tapGesture=${enableTapGesture})")
            }
        }
    }

    // LOG-5.3.1: InkLayer 숨김
    SideEffect {
        if (BuildConfig.DEBUG && inputMode != InputMode.HandwritingInput) {
            Log.d("InkLayer", "[Task 5.3] InkLayer hidden (TextInput mode)")
        }
    }
}
