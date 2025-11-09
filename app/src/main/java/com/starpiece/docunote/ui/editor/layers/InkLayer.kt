package com.starpiece.docunote.ui.editor.layers

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas

/**
 * InkLayer Composable - 손글씨 레이어 (DOCUNOTE-86 Stage 2)
 *
 * 책임:
 * - 손글씨 스트로크 렌더링
 * - InteractiveHandwritingCanvas 재사용
 * - HandwritingViewModel과 통합하여 Document에 저장
 * - InputMode.HandwritingInput 시에만 표시 (조건부 렌더링)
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
 * @param inputMode 입력 모드 (HandwritingInput 시에만 표시)
 * @param handwritingViewModel 손글씨 ViewModel (스트로크 저장 관리)
 * @param modifier Compose Modifier
 */
@Composable
fun InkLayer(
    inputMode: InputMode,
    handwritingViewModel: com.starpiece.docunote.presentation.viewmodel.HandwritingViewModel,
    modifier: Modifier = Modifier
) {
    // 조건부 렌더링 (InputMode.HandwritingInput 시에만)
    if (inputMode == InputMode.HandwritingInput) {
        // InteractiveHandwritingCanvas가 자체 State 관리
        // 기본 펜 설정 사용 (PenType.PEN, Color.BLACK, 2.0f)
        InteractiveHandwritingCanvas(
            modifier = modifier,
            onStrokeAdded = { stroke ->
                // Stage 2: HandwritingViewModel 통합 완료
                handwritingViewModel.addStroke(stroke)
                if (BuildConfig.DEBUG) {
                    Log.d("InkLayer", "[Stage 2] Stroke added and saved to Document: id=${stroke.id}")
                }
            }
        )

        // LOG-5.3.1: InkLayer 표시
        SideEffect {
            if (BuildConfig.DEBUG) {
                Log.d("InkLayer", "[Task 5.3] InkLayer visible (HandwritingInput mode)")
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
