package com.starpiece.docunote.presentation.compose.editor.layers

import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.handwriting.compose.InteractiveHandwritingCanvas
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * InkLayer Composable - 손글씨 레이어 (DOCUNOTE-86 Stage 2, DOCUNOTE-88 Stage 28, Stage 34, Stage 40, DOCUNOTE-51 Stage 4)
 *
 * 책임:
 * - 실시간 손글씨 입력 처리 (InteractiveHandwritingCanvas)
 * - HandwritingViewModel과 통합하여 Document에 저장
 * - InputMode.HandwritingInput 시에만 표시 (조건부 렌더링)
 * - 지우개 모드 입력 처리 및 ViewModel.eraseDrawingElementsAt() 호출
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
 * Stage 51 (DOCUNOTE-51) 완료:
 * - ✅ 지우개 모드 입력 처리
 * - ✅ 지우개 커서 렌더링
 * - ✅ ViewModel.eraseDrawingElementsAt() 호출
 * - ✅ Screen → EMU 좌표 변환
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
 * Design Rationale (Stage 51 - 지우개 모드):
 * - 지우개는 스트로크를 그리지 않음 (onStrokeAdded 미호출)
 * - 지우개는 터치 위치를 추적하고 ViewModel.eraseDrawingElementsAt() 호출
 * - 좌표 변환: Screen (Pixel) → EMU (ISO/IEC 29500 표준)
 * - PositionCalculator.screenToDocumentEMU() 사용 (이미 구현됨)
 *
 * @param inputMode 입력 모드 (HandwritingInput 시에만 표시)
 * @param handwritingViewModel 손글씨 ViewModel (스트로크 저장 및 지우개 처리)
 * @param positionCalculator 좌표 변환기 (Screen → EMU)
 * @param currentPenConfig 현재 펜 설정 (penType, color, width)
 * @param modifier Compose Modifier
 */
@Composable
fun InkLayer(
    inputMode: InputMode,
    handwritingViewModel: com.starpiece.docunote.application.viewmodel.HandwritingViewModel,
    positionCalculator: com.starpiece.docunote.domain.layout.PositionCalculator,
    currentPenConfig: com.starpiece.docunote.domain.handwriting.model.PenConfig,
    modifier: Modifier = Modifier
) {
    // 조건부 렌더링 수정 (DOCUNOTE-50 Stage 4)
    // - 기존: InputMode.HandwritingInput 시에만 표시
    // - 변경: 항상 표시, 스타일러스는 InputMode 무관하게 처리
    // - InteractiveHandwritingCanvas가 모든 터치(스타일러스/손가락)를 처리
    // Stage 28: detectTapGestures 제거 - 손글씨 입력 복구
    // Stage 25 코드 롤백: 부모 Box의 detectTapGestures가 자식 Canvas의 이벤트 block 확인
    val gestureModifier = modifier

    // Stage 26 Step 1: Box 크기 로깅 추가 (근본 원인 검증)
    val sizeLoggingModifier = gestureModifier.onSizeChanged { size: IntSize ->
        if (BuildConfig.DEBUG) {
            Log.d("InkLayer.Size", "[Stage 26] Box size: width=${size.width}, height=${size.height}")
        }
    }

    // DPI 계산 (Stage 51: 지우개 반경 변환용)
    val dpi = LocalDensity.current.density * 160f

    // Stage 51: 지우개 모드 상태 (InkLayer에서 관리)
    var eraserPositionLocal by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }

    // Stage 51: 지우개 반경 (Points → Pixel 변환)
    val eraserRadiusPx = remember(currentPenConfig.baseWidth, dpi) {
        currentPenConfig.baseWidth / 2f * dpi / 160f
    }

    // Box로 감싸서 Tap 제스처와 HandwritingCanvas 분리
    // Stage 51: 지우개 모드에서는 Box에 pointerInput 추가
    val boxModifier = if (currentPenConfig.penType == PenType.ERASER) {
        sizeLoggingModifier.pointerInput(currentPenConfig.penType, eraserRadiusPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                eraserPositionLocal = down.position

                // Stage 6: 지우개 처리 호출 - 터치 다운 시 삭제
                try {
                    val coordEMU = positionCalculator.screenToDocumentEMU(down.position.x, down.position.y)
                    val eraserRadiusEMU = (eraserRadiusPx * (914400f / dpi)).toInt()

                    handwritingViewModel.eraseDrawingElementsAt(
                        paragraphId = coordEMU.paragraph.id,
                        eraserCenterX = coordEMU.x_EMU,
                        eraserCenterY = coordEMU.y_EMU,
                        eraserRadius = eraserRadiusEMU
                    )

                    if (BuildConfig.DEBUG) {
                        Log.d("InkLayer.Eraser", "[Stage 6] Erased at touch down: (${coordEMU.x_EMU}, ${coordEMU.y_EMU}) EMU")
                    }
                } catch (e: Exception) {
                    Log.e("InkLayer.Eraser", "[Stage 6] Eraser failed at touch down: ${e.message}", e)
                }

                var dragging = true
                while (dragging) {
                    val event = awaitPointerEvent()
                    event.changes.forEach { change ->
                        if (change.pressed) {
                            eraserPositionLocal = change.position

                            // Stage 6: 지우개 처리 호출 - 드래그 중 반복 삭제
                            try {
                                val coordEMU = positionCalculator.screenToDocumentEMU(change.position.x, change.position.y)
                                val eraserRadiusEMU = (eraserRadiusPx * (914400f / dpi)).toInt()

                                handwritingViewModel.eraseDrawingElementsAt(
                                    paragraphId = coordEMU.paragraph.id,
                                    eraserCenterX = coordEMU.x_EMU,
                                    eraserCenterY = coordEMU.y_EMU,
                                    eraserRadius = eraserRadiusEMU
                                )

                                if (BuildConfig.DEBUG) {
                                    Log.v("InkLayer.Eraser", "[Stage 6] Erased during drag: (${coordEMU.x_EMU}, ${coordEMU.y_EMU}) EMU")
                                }
                            } catch (e: Exception) {
                                Log.e("InkLayer.Eraser", "[Stage 6] Eraser failed during drag: ${e.message}", e)
                            }
                        }
                    }

                    if (event.changes.all { !it.pressed }) {
                        eraserPositionLocal = null
                        dragging = false

                        if (BuildConfig.DEBUG) {
                            Log.d("InkLayer.Eraser", "[Stage 6] Eraser ended")
                        }
                    }
                }
            }
        }
    } else {
        sizeLoggingModifier
    }

    Box(modifier = boxModifier) {
        // Stage 40: 이중 렌더링 제거
        // - InteractiveHandwritingCanvas는 liveStroke만 렌더링 (실시간 프리뷰)
        // - onStrokeAdded: ViewModel에 전달하여 Document 저장
        // - RenderingPipeline이 Document 기반 완성 스트로크 렌더링
        // Stage 51: 펜 타입에 따라 다른 콜백 제공
        // Stage 27: fillMaxSize() 추가 - Canvas가 부모 Box 크기를 채우도록 함
        // Stage 7: inputFilter 추가 - 스타일러스/InputMode 기반 필터링
        InteractiveHandwritingCanvas(
            penType = currentPenConfig.penType,
            color = currentPenConfig.color,
            width = currentPenConfig.baseWidth,
            modifier = Modifier.fillMaxSize(),
            eraserPositionOverride = eraserPositionLocal,
            onStrokeAdded = { stroke ->
                // 펜 모드: Stage 2 HandwritingViewModel 통합 완료
                // Stage 40: ViewModel이 Document 업데이트 → RenderingPipeline 렌더링
                if (currentPenConfig.penType != PenType.ERASER) {
                    handwritingViewModel.addStroke(stroke)
                    if (BuildConfig.DEBUG) {
                        Log.d("InkLayer", "[Stage 40] Stroke added to Document: id=${stroke.id}")
                    }
                }
            },
            onErase = { eraserPositionScreen, eraserRadiusPx ->
                // Stage 51: 지우개 모드 입력 처리
                if (currentPenConfig.penType == PenType.ERASER && eraserPositionLocal != null) {
                    // 1. Screen 좌표 → EMU 좌표 변환
                    val coordEMU = positionCalculator.screenToDocumentEMU(
                        eraserPositionScreen.x,
                        eraserPositionScreen.y
                    )

                    // 2. 지우개 반경 변환 (Pixel → EMU)
                    // 1 EMU = 914400 units per inch, 1 inch = dpi pixels
                    val eraserRadiusEMU = (eraserRadiusPx * (914400f / dpi)).toInt()

                    // 3. ViewModel.eraseDrawingElementsAt() 호출
                    handwritingViewModel.eraseDrawingElementsAt(
                        paragraphId = coordEMU.paragraph.id,
                        eraserCenterX = coordEMU.x_EMU,
                        eraserCenterY = coordEMU.y_EMU,
                        eraserRadius = eraserRadiusEMU
                    )

                    if (BuildConfig.DEBUG) {
                        Log.d("InkLayer.Eraser", "[Stage 51] Erased at (${coordEMU.x_EMU}, ${coordEMU.y_EMU}) EMU")
                        Log.d("InkLayer.Eraser", "  - Screen position: (${eraserPositionScreen.x}, ${eraserPositionScreen.y})")
                        Log.d("InkLayer.Eraser", "  - Eraser radius: $eraserRadiusEMU EMU")
                    }
                }
            },
            onEraseEnd = {
                // Stage 51: 지우개 종료 (현재는 특별히 할 작업 없음)
                if (BuildConfig.DEBUG && currentPenConfig.penType == PenType.ERASER) {
                    Log.d("InkLayer.Eraser", "[Stage 51] Eraser ended")
                }
            },
            inputFilter = { change ->
                // Stage 7: 입력 필터링 로직
                // - 스타일러스/지우개는 항상 InkLayer에서 처리
                // - 터치는 InputMode에 따라 분기
                val isStylus = change.type == PointerType.Stylus || change.type == PointerType.Eraser

                when {
                    isStylus -> true  // 스타일러스는 항상 허용
                    inputMode == InputMode.HandwritingInput -> true  // HandwritingInput 모드에서 터치 허용
                    else -> false  // TextInput 모드에서 터치는 TextGestureLayer가 처리
                }.also { accepted ->
                    if (BuildConfig.DEBUG) {
                        Log.d("InkLayer.Filter", "[Stage 7] Input: type=${change.type}, inputMode=$inputMode, accepted=$accepted")
                    }
                }
            }
        )
    }

    // LOG-5.3.1: InkLayer 표시 (DOCUNOTE-50 Stage 4: 항상 표시)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("InkLayer", "[Stage 50-4] InkLayer visible (always, stylus support enabled)")
        }
    }
}
