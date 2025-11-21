package com.starpiece.docunote.presentation.compose.editor.layers

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas

/**
 * InkLayer Composable - 손글씨 레이어 (DOCUNOTE-86 Stage 2, DOCUNOTE-88 Stage 28, Stage 34, Stage 40)
 *
 * 책임:
 * - 실시간 손글씨 입력 처리 (InteractiveHandwritingCanvas)
 * - HandwritingViewModel과 통합하여 Document에 저장
 * - InputMode.HandwritingInput 시에만 표시 (조건부 렌더링)
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 0개
 * - 조건부 렌더링 (InputMode에 따라)
 * - State Hoisting 패턴 (입력 콜백만)
 *
 * Stage 2 완료:
 * - ✅ HandwritingViewModel 통합
 * - ✅ 스트로크 → Document 저장
 * - ✅ TODO 주석 제거
 *
 * Stage 28 완료:
 * - ✅ detectTapGestures 제거 (손글씨 입력 복구)
 * - ✅ Stage 25 코드 롤백 (Tap 제스처 처리 제거)
 * - ✅ InteractiveHandwritingCanvas가 터치 이벤트 직접 수신
 *
 * Stage 34 완료:
 * - ✅ State Hoisting 적용 (HandwritingViewModel.strokes 구독)
 * - ✅ InteractiveHandwritingCanvas에 strokes 전달
 * - ✅ 손글씨 화면 렌더링 복구
 *
 * Stage 40 완료 (Hotfix):
 * - ✅ 이중 렌더링 문제 해결
 * - ✅ InteractiveHandwritingCanvas는 liveStroke만 렌더링
 * - ✅ RenderingPipeline이 완성 스트로크 렌더링
 * - ✅ SRP 복원: 입력 레이어 vs 렌더링 레이어 책임 분리
 *
 * Design Rationale (Stage 28):
 * - Stage 25에서 추가된 detectTapGestures가 손글씨 입력 block 확인
 * - 부모 Box의 detectTapGestures가 자식 Canvas의 awaitEachGesture와 충돌
 * - Context7 공식 문서: 부모-자식 제스처 충돌 경고
 * - 해결: detectTapGestures 제거하여 손글씨 입력 복구
 * - Trade-off: HandwritingInput 모드에서 Tap 커서 이동 불가 (허용)
 * - 장기 계획: Tap + Drag 통합 핸들러 설계 (Phase 5 Iteration 6+)
 *
 * Design Rationale (Stage 40):
 * - Stage 34의 State Hoisting이 이중 렌더링 유발 확인
 * - InteractiveHandwritingCanvas는 입력 + 실시간 프리뷰만 담당 (SRP)
 * - RenderingPipeline이 Document 기반 영속 렌더링 담당 (SSoT)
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
        // Stage 28: detectTapGestures 제거 - 손글씨 입력 복구
        // Stage 25 코드 롤백: 부모 Box의 detectTapGestures가 자식 Canvas의 이벤트 block 확인
        val gestureModifier = modifier

        // Stage 26 Step 1: Box 크기 로깅 추가 (근본 원인 검증)
        val sizeLoggingModifier = gestureModifier.onSizeChanged { size: IntSize ->
            if (BuildConfig.DEBUG) {
                Log.d("InkLayer.Size", "[Stage 26] Box size: width=${size.width}, height=${size.height}")
            }
        }

        // Box로 감싸서 Tap 제스처와 HandwritingCanvas 분리
        Box(modifier = sizeLoggingModifier) {
            // Stage 40: 이중 렌더링 제거
            // - InteractiveHandwritingCanvas는 liveStroke만 렌더링 (실시간 프리뷰)
            // - onStrokeAdded: ViewModel에 전달하여 Document 저장
            // - RenderingPipeline이 Document 기반 완성 스트로크 렌더링
            // 기본 펜 설정 사용 (PenType.PEN, Color.BLACK, 2.0f)
            // Stage 27: fillMaxSize() 추가 - Canvas가 부모 Box 크기를 채우도록 함
            InteractiveHandwritingCanvas(
                modifier = Modifier.fillMaxSize(),
                onStrokeAdded = { stroke ->
                    // Stage 2: HandwritingViewModel 통합 완료
                    // Stage 40: ViewModel이 Document 업데이트 → RenderingPipeline 렌더링
                    handwritingViewModel.addStroke(stroke)
                    if (BuildConfig.DEBUG) {
                        Log.d("InkLayer", "[Stage 40] Stroke added to Document: id=${stroke.id}")
                    }
                }
            )
        }

        // LOG-5.3.1: InkLayer 표시
        SideEffect {
            if (BuildConfig.DEBUG) {
                Log.d("InkLayer", "[Stage 40 Hotfix] InkLayer visible (live stroke preview only)")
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
