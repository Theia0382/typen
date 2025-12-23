package com.starpiece.docunote.presentation.compose.editor.layers

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.TransformState

/**
 * InkLayer Composable - 손글씨 렌더링 레이어 (DOCUNOTE-50 Stage 14)
 *
 * **책임 (Stage 14 변경)**:
 * - 손글씨 렌더링만 담당 (입력 처리 제거)
 * - 완성된 스트로크: RenderingPipeline → Document 기반 렌더링
 * - 실시간 스트로크 (liveStroke): UnifiedGestureLayer → EditorCanvas 상태 관리
 * - 지우개 커서: eraserPosition → UnifiedGestureLayer 상태 관리
 *
 * **진화 과정**:
 * - Stage 2: HandwritingViewModel 통합
 * - Stage 28: detectTapGestures 제거 (손글씨 입력 복구)
 * - Stage 34: State Hoisting 적용 (HandwritingViewModel.strokes 구독)
 * - Stage 40: 이중 렌더링 제거 (liveStroke만 렌더링)
 * - Stage 51: 지우개 모드 입력 처리
 * - **Stage 14**: 입력 처리 완전 제거 → 렌더링 전용 레이어로 변경
 *
 * **SRP (Single Responsibility Principle) 복원**:
 * - InkLayer: 렌더링만 (입력 처리 제거)
 * - UnifiedGestureLayer: 모든 입력 처리
 * - 책임 분리로 코드 단순화 및 유지보수 개선
 *
 * **아키텍처**:
 * ```
 * UnifiedGestureLayer (Z=5)
 *   ├─ 입력 처리 + 상태 관리 (liveStroke, eraserPosition)
 *   └─ EditorCanvas에 콜백으로 전달
 *
 * InkLayer (Z=2, 순수 렌더링)
 *   ├─ liveStroke 렌더링 (펜 모드)
 *   ├─ 지우개 커서 렌더링 (지우개 모드)
 *   └─ Canvas를 사용한 간단한 렌더링
 * ```
 *
 * DOCUNOTE-101 Stage 11 -> Stage 17 -> Stage 24:
 * - Stage 11: TransformState 파라미터 추가
 * - Stage 17: liveStroke Canvas Transform 제거 (Stage 16에서 입력이 Content 좌표로 저장됨)
 * - Stage 24: liveStroke Canvas Transform 적용 (Content -> Screen 변환 필요)
 *   - Stage 17은 잘못된 수정이었음: Content 좌표를 Screen Canvas에 직접 렌더링했기 때문
 *   - 올바른 방식: Canvas Transform (translate + scale) 적용
 * - 지우개 커서는 Screen 좌표이므로 Transform 미적용
 *
 * @param liveStroke 실시간 그리는 스트로크 (UnifiedGestureLayer 상태)
 * @param eraserPosition 지우개 커서 위치 (UnifiedGestureLayer 상태)
 * @param currentPenConfig 현재 펜 설정 (penType, color, width)
 * @param transformState 줌/패닝 변환 상태 (DOCUNOTE-101 Stage 11)
 * @param modifier Compose Modifier
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.UnifiedGestureLayer 입력 처리
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas 상태 관리
 */
@Composable
fun InkLayer(
    liveStroke: androidx.ink.strokes.Stroke?,
    eraserPosition: androidx.compose.ui.geometry.Offset?,
    currentPenConfig: com.starpiece.docunote.domain.handwriting.model.PenConfig,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
) {
    // DPI 계산 (지우개 반경 렌더링용)
    val dpi = LocalDensity.current.density * 160f

    // 지우개 반경 (Points → Pixel 변환)
    val eraserRadiusPx = remember(currentPenConfig.baseWidth, dpi) {
        currentPenConfig.baseWidth / 2f * dpi / 160f
    }

    // CanvasStrokeRenderer (liveStroke 렌더링용)
    val renderer = remember { androidx.ink.rendering.android.canvas.CanvasStrokeRenderer.create() }
    val identityTransform = remember { androidx.ink.geometry.AffineTransform.IDENTITY }

    Box(modifier = modifier.fillMaxSize()) {
        // Canvas를 사용하여 실시간 스트로크 및 지우개 커서 렌더링
        androidx.compose.foundation.Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val canvas = drawContext.canvas.nativeCanvas

            // DOCUNOTE-101 Stage 24: liveStroke 렌더링 (Canvas Transform 적용)
            // - Stage 16에서 손글씨 입력이 Content 좌표로 저장됨
            // - liveStroke의 좌표가 Content 좌표이므로 Canvas Transform 필요
            // - Content -> Screen 변환: screenX = (contentX - offsetX) * scale
            // - 완성된 스트로크는 RenderingPipeline이 담당
            if (currentPenConfig.penType != PenType.ERASER && liveStroke != null) {
                // Canvas Transform 적용: Content -> Screen 변환
                canvas.save()
                canvas.translate(
                    -transformState.offsetX * transformState.scale,
                    -transformState.offsetY * transformState.scale
                )
                canvas.scale(transformState.scale, transformState.scale)

                renderer.draw(canvas, liveStroke, identityTransform)

                canvas.restore()

                if (BuildConfig.DEBUG) {
                    Log.v("InkLayer", "[Stage 24] Rendered live stroke with transform " +
                            "(scale=${transformState.scale}, offset=${transformState.offsetX},${transformState.offsetY})")
                }
            }

            // Stage 14: 지우개 커서 렌더링 (지우개 모드)
            // DOCUNOTE-101 Stage 11: 지우개 커서는 Screen 좌표이므로 Transform 미적용
            // - 사용자 터치 위치에 항상 커서 표시
            if (currentPenConfig.penType == PenType.ERASER && eraserPosition != null) {
                drawCircle(
                    color = androidx.compose.ui.graphics.Color.Gray.copy(alpha = 0.5f),
                    radius = eraserRadiusPx,
                    center = eraserPosition,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
                )

                if (BuildConfig.DEBUG) {
                    Log.v("InkLayer", "[Stage 14] Rendered eraser cursor at $eraserPosition")
                }
            }
        }
    }

    // LOG-5.3.1: InkLayer 렌더링 전용 (Stage 14)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("InkLayer", "[Stage 14] InkLayer visible (rendering only, no input processing)")
        }
    }
}
