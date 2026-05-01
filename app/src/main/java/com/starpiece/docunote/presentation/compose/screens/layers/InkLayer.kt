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
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.rendering.LiveStrokeState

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
 * @param liveStrokeState 실시간 스트로크 렌더링 상태 (Path + Paint 캡슐화)
 * @param eraserPosition 지우개 커서 위치 (UnifiedGestureLayer 상태)
 * @param currentPenConfig 현재 펜 설정 (penType, color, width)
 * @param transformState 줌/패닝 변환 상태 (DOCUNOTE-101 Stage 11)
 * @param modifier Compose Modifier
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.UnifiedGestureLayer 입력 처리
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas 상태 관리
 * @see LiveStrokeState 실시간 스트로크 렌더링 데이터 (DOCUNOTE-98 Stage 3)
 */
@Composable
fun InkLayer(
    liveStrokeState: LiveStrokeState?,
    eraserPosition: androidx.compose.ui.geometry.Offset?,
    currentPenConfig: com.starpiece.docunote.domain.handwriting.model.PenConfig,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
) {
    // DPI 계산 (지우개 반경 렌더링용)
    // DOCUNOTE-146 Stage 7: DpiConstants.densityToDpi SSoT 위임 (등식 #8)
    val density = LocalDensity.current.density
    val dpi = DpiConstants.densityToDpi(density)

    // 지우개 반경 (Points → Pixel 변환)
    // DOCUNOTE-146 Stage 7: 등식 #9 의미 명료화 — `dpi / 160f` = `density` 의 우회 표현이었음.
    // `baseWidth` (dp 단위) × density = px 로 직접 변환하여 의도 자명.
    val eraserRadiusPx = remember(currentPenConfig.baseWidth, density) {
        currentPenConfig.baseWidth / 2f * density
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Canvas를 사용하여 실시간 스트로크 및 지우개 커서 렌더링
        androidx.compose.foundation.Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val canvas = drawContext.canvas.nativeCanvas

            // DOCUNOTE-98 Stage 3: 커스텀 Path + Paint 렌더링
            // - liveStrokeState.path: Pixel 좌표 (Content 좌표계)
            // - liveStrokeState.paint: PenType에 따른 FILL 또는 STROKE
            // - Canvas Transform: Content -> Screen 변환 (줌/패닝 적용)
            // - 완성된 스트로크는 RenderingPipeline이 담당
            if (currentPenConfig.penType != PenType.ERASER && liveStrokeState != null) {
                // Canvas Transform 적용: Content -> Screen 변환
                canvas.save()
                canvas.translate(
                    -transformState.offsetX * transformState.scale,
                    -transformState.offsetY * transformState.scale
                )
                canvas.scale(transformState.scale, transformState.scale)

                // 커스텀 Path + Paint 렌더링 (canvas.drawPath)
                canvas.drawPath(liveStrokeState.path, liveStrokeState.paint)

                canvas.restore()

                if (BuildConfig.DEBUG) {
                    Log.v("InkLayer", "[DOCUNOTE-98] Rendered live stroke with custom Path " +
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

    // DOCUNOTE-98 Stage 3: InkLayer 렌더링 전용 (커스텀 Path 렌더링)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("InkLayer", "[DOCUNOTE-98] InkLayer visible (custom Path rendering)")
        }
    }
}
