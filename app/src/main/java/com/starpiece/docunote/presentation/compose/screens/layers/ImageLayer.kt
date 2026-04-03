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
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.image.rendering.ImageRenderer

/**
 * ImageLayer Composable - 이미지 편집 핸들 렌더링 레이어 (DOCUNOTE-22 Stage 7)
 *
 * EditorCanvas Box 내에서 zIndex(2.7f)에 배치됩니다.
 * ShapeLayer(Z=2.5) 위, CursorLayer(Z=3) 아래.
 *
 * 책임 (SRP):
 * - 선택된 이미지의 편집 핸들(바운딩 박스, 리사이즈 핸들, 회전 핸들) 렌더링
 *
 * 렌더링하지 않는 것:
 * - 완성된 이미지 (RenderingPipeline 경로에서 처리)
 * - 실시간 프리뷰 (이미지는 원샷 삽입이므로 해당 없음)
 *
 * 도형 모듈(ShapeLayer)과의 차이:
 * - liveShapeState 파라미터 없음 (이미지는 그리기 과정 없이 즉시 삽입)
 * - selectedImageElement만 처리
 *
 * 아키텍처:
 * ```
 * UnifiedGestureLayer (Z=5)
 *   +-- 입력 처리 -> EditorCanvas 콜백 -> ImageViewModel.moveSelectedImage() 등
 *
 * ImageLayer (Z=2.7, 순수 렌더링)
 *   +-- selectedImageElement 핸들 렌더링 (ImageViewModel.selectedImageElement 관찰)
 *   +-- Canvas Transform 적용 (Content -> Screen 변환)
 * ```
 *
 * 패턴 참조: ShapeLayer (presentation/compose/screens/layers/ShapeLayer.kt)
 * - Canvas.nativeCanvas 패턴으로 Android Canvas API 직접 사용
 * - TransformState 기반 Canvas Transform 적용 (Content -> Screen 변환)
 * - Box + fillMaxSize 구조
 *
 * Compose 최적화:
 * - selectedImageElement가 null이면 Canvas 그리기 연산 스킵
 * - ImageRenderer의 Paint 풀링으로 GC 압력 제거
 * - 불필요한 recomposition 방지: 파라미터 변경 시에만 재렌더링
 *
 * @param selectedImageElement 선택된 이미지 요소 (null이면 렌더링 스킵).
 *   ImageViewModel.selectedImageElement를 collectAsState()로 수집하여 전달합니다.
 * @param imageRenderer 이미지 렌더러 (EditorDependencies에서 주입).
 *   renderHandles() 메서드를 호출합니다.
 * @param transformState 줌/패닝 변환 상태 (DOCUNOTE-101 패턴).
 *   Canvas Transform으로 Content -> Screen 좌표 변환에 사용합니다.
 * @param modifier Compose Modifier (zIndex 등 외부에서 설정)
 *
 * @see com.starpiece.docunote.presentation.compose.editor.layers.ShapeLayer ShapeLayer 패턴 참조
 * @see com.starpiece.docunote.application.viewmodel.ImageViewModel 상태 관리
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRenderer 렌더링 위임
 * @see com.starpiece.docunote.presentation.compose.editor.EditorCanvas 레이어 배치
 */
@Composable
fun ImageLayer(
    selectedImageElement: ImageElement?,
    imageRenderer: ImageRenderer,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvas = drawContext.canvas.nativeCanvas

            // 선택된 이미지의 편집 핸들 렌더링 (Canvas Transform 적용)
            // 핸들 좌표는 ImageElement.getHandlePositions()에서 EMU로 제공되므로,
            // ImageRenderer.renderHandles() 내부에서 EMU -> Pixel 변환 후
            // Canvas Transform으로 Content -> Screen 변환합니다.
            if (selectedImageElement != null) {
                canvas.save()
                canvas.translate(
                    -transformState.offsetX * transformState.scale,
                    -transformState.offsetY * transformState.scale
                )
                canvas.scale(transformState.scale, transformState.scale)

                imageRenderer.renderHandles(canvas, selectedImageElement)

                canvas.restore()

                if (BuildConfig.DEBUG) {
                    Log.v(
                        "ImageLayer",
                        "Rendered handles for: ${selectedImageElement.id} " +
                                "(bounds=${selectedImageElement.bounds})"
                    )
                }
            }
        }
    }

    // 디버그 로그: ImageLayer 가시성 상태 (SideEffect로 recomposition 시 출력)
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d(
                "ImageLayer",
                "ImageLayer visible (selected=${selectedImageElement != null})"
            )
        }
    }
}
