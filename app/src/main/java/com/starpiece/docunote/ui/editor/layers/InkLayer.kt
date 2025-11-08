package com.starpiece.docunote.ui.editor.layers

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas

/**
 * InkLayer Composable - 손글씨 레이어 (Phase 4 Stage 5 - Task 5.3)
 *
 * 책임:
 * - 손글씨 스트로크 렌더링
 * - InteractiveHandwritingCanvas 재사용 (Phase 3.5 완성 자산)
 * - InputMode.HandwritingInput 시에만 표시 (조건부 렌더링)
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 0개
 * - 조건부 렌더링 (InputMode에 따라)
 * - State Hoisting 패턴 100% 준수
 *
 * Phase 3.5 자산 재사용:
 * - ✅ InteractiveHandwritingCanvas.kt 그대로 사용 (수정 불필요)
 * - ✅ InteractiveHandwritingCanvas가 자체 State 관리
 * - ✅ Android Ink API 통합 (Phase 3 Stage 5 완성)
 *
 * Phase 3.5 교훈 반영:
 * - ✅ 조건부 렌더링 (if 문)
 * - ✅ Phase 3.5 완성 자산 재사용
 * - ✅ 터치 우선권 문제 해결 (AndroidView 제거로)
 *
 * **Note**: InteractiveHandwritingCanvas는 자체적으로 State를 관리하므로
 * HandwritingViewModel이 불필요합니다. Phase 4+에서 ViewModel 통합 시 수정 예정.
 *
 * @param inputMode 입력 모드 (HandwritingInput 시에만 표시)
 * @param modifier Compose Modifier
 */
@Composable
fun InkLayer(
    inputMode: InputMode,
    modifier: Modifier = Modifier
) {
    // Task 5.3: 조건부 렌더링 (InputMode.HandwritingInput 시에만)
    if (inputMode == InputMode.HandwritingInput) {
        // InteractiveHandwritingCanvas가 자체 State 관리
        // 기본 펜 설정 사용 (PenType.PEN, Color.BLACK, 2.0f)
        InteractiveHandwritingCanvas(
            modifier = modifier,
            onStrokeAdded = { stroke ->
                // TODO: Phase 4+에서 HandwritingViewModel 통합 시
                // 스트로크를 ViewModel에 전달하여 저장
                if (BuildConfig.DEBUG) {
                    Log.d("InkLayer", "[Task 5.3] Stroke added: id=${stroke.id}")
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
