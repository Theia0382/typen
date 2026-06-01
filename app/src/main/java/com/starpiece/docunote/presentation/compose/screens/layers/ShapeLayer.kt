package com.starpiece.docunote.presentation.compose.editor.layers

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper

/**
 * ShapeLayer Composable - 도형 렌더링 레이어
 *
 * EditorCanvas Box 내에서 zIndex(2.5f)에 배치됩니다.
 * InkLayer(Z=2) 위, CursorLayer(Z=3) 아래.
 *
 * 책임 (SRP):
 * - liveShape 실시간 프리뷰 렌더링 (도형 그리기 중)
 * - 선택된 도형의 선택 영역 테두리 + 편집 핸들(리사이즈/회전 핸들) 렌더링
 *
 * 렌더링하지 않는 것:
 * - 완성된 도형 (RenderingPipeline 경로에서 처리)
 *
 * 아키텍처:
 * ```
 * EditorInputLayer (Z=5)
 *   +-- 도형 그리기(ShapeDrawing 모드) -> EditorCanvas 콜백 -> ShapeViewModel.updateDrawing()
 *   +-- 선택/조작(TextInput 모드 hit-first) -> 제스처 엔진 -> ElementGrab / ElementTap
 *         -> ElementControllerSet.resolve(단일 hitTestOverlay) -> ElementTransformController
 *         (선택 진입은 ShapeViewModel.selectShape 콜백 경유 — 스타일 백업 wrap)
 *
 * ShapeLayer (Z=2.5, 순수 렌더링)
 *   +-- liveShapeState 프리뷰 렌더링 (ShapeViewModel.liveShapeState 관찰)
 *   +-- selectedShapeElement 테두리 + 핸들 렌더링
 *         (ShapeViewModel.selectedShapeElement = controller.selectedElement 관찰)
 *   +-- Canvas Transform 적용 (Content -> Screen 변환)
 * ```
 *
 * 선택된 도형 상태는 [com.starpiece.docunote.application.viewmodel.element.ElementTransformController]
 * 가 SSoT 로 소유하고, [com.starpiece.docunote.application.viewmodel.ShapeViewModel] 은
 * 이를 read-only StateFlow 로 노출합니다. 본 레이어는 그 StateFlow 를 관찰하여 렌더링만 합니다.
 *
 * 패턴 참조: InkPreviewLayer (presentation/compose/screens/layers/InkPreviewLayer.kt)
 * - Canvas.nativeCanvas 패턴으로 Android Canvas API 직접 사용
 * - TransformState 기반 Canvas Transform 적용 (Content -> Screen 변환)
 * - Box + fillMaxSize 구조
 *
 * Compose 최적화:
 * - liveShapeState / selectedShapeElement가 null이면 Canvas 그리기 연산 스킵
 * - ShapeRenderer의 Paint 풀링으로 GC 압력 제거
 * - 불필요한 recomposition 방지: 파라미터 변경 시에만 재렌더링
 *
 * @param liveShapeState 실시간 도형 프리뷰 상태 (null이면 그리기 중 아님).
 *   ShapeViewModel.liveShapeState를 collectAsState()로 수집하여 전달합니다.
 * @param selectedShapeElement 선택된 도형 요소 (null이면 선택 없음).
 *   ShapeViewModel.selectedShapeElement(= ElementTransformController.selectedElement)를
 *   collectAsState()로 수집하여 전달합니다.
 * @param shapeRenderer 도형 렌더러 (EditorDependencies에서 주입).
 *   renderLiveShape()와 renderHandles() 메서드를 호출합니다.
 * @param transformState 줌/패닝 변환 상태.
 *   Canvas Transform으로 Content -> Screen 좌표 변환에 사용합니다.
 * @param modifier Compose Modifier (zIndex 등 외부에서 설정)
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer InkPreviewLayer 패턴 참조
 * @see com.starpiece.docunote.application.viewmodel.ShapeViewModel 상태 관리
 * @see com.starpiece.docunote.presentation.rendering.ShapeRenderer 렌더링 위임
 * @see com.starpiece.docunote.presentation.compose.editor.EditorCanvas 레이어 배치
 */
@Composable
fun ShapeLayer(
    liveShapeState: LiveShapeState?,
    selectedShapeElement: ShapeElement?,
    shapeRenderer: ShapeRenderer,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvas = drawContext.canvas.nativeCanvas

            // 1. liveShape 실시간 프리뷰 렌더링 (Canvas Transform 적용)
            // 사용자가 터치/드래그로 도형을 그리고 있는 동안의 실시간 프리뷰입니다.
            // LiveShapeState의 좌표는 EMU (Content 좌표계)이므로,
            // ShapeRenderer 내부에서 EMU -> Pixel 변환 후 Canvas Transform으로 Content -> Screen 변환합니다.
            // InkLayer 패턴과 동일한 Canvas Transform 방식입니다.
            if (liveShapeState != null) {
                // CanvasTransformHelper 공유 확장 함수 사용
                // Content -> Screen 변환
                CanvasTransformHelper.withViewportTransform(canvas, transformState) {
                    shapeRenderer.renderLiveShape(
                        canvas = canvas,
                        type = liveShapeState.shapeType,
                        start = liveShapeState.start,
                        end = liveShapeState.end,
                        style = liveShapeState.style
                    )
                }

                if (BuildConfig.DEBUG) {
                    Log.v(
                        "ShapeLayer",
                        "Rendered liveShape: ${liveShapeState.shapeType} " +
                                "(start=${liveShapeState.start}, end=${liveShapeState.end}, " +
                                "transform: scale=${transformState.scale}, " +
                                "offset=${transformState.offsetX},${transformState.offsetY})"
                    )
                }
            }

            // 2. 선택된 도형의 선택 영역 테두리 + 편집 핸들 렌더링 (Canvas Transform 적용)
            // 선택된 도형의 bounds 4변 테두리와 꼭짓점/중점 리사이즈 핸들 + 회전 핸들을 표시합니다.
            // 핸들 좌표는 HandlePosition.boundsHandlePositions()에서 EMU로 제공되므로,
            // ShapeRenderer.renderHandles() 내부에서 EMU -> Pixel 변환 후
            // Canvas Transform으로 Content -> Screen 변환합니다.
            if (selectedShapeElement != null) {
                CanvasTransformHelper.withViewportTransform(canvas, transformState) {
                    shapeRenderer.renderHandles(canvas, selectedShapeElement)
                }

                if (BuildConfig.DEBUG) {
                    Log.v(
                        "ShapeLayer",
                        "Rendered handles for: ${selectedShapeElement.id} " +
                                "(type=${selectedShapeElement.shapeType})"
                    )
                }
            }
        }
    }

    // 디버그 로그: ShapeLayer 가시성 상태 (SideEffect로 recomposition 시 출력)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d(
                "ShapeLayer",
                "ShapeLayer visible (liveShape=${liveShapeState != null}, " +
                        "selected=${selectedShapeElement != null})"
            )
        }
    }
}
