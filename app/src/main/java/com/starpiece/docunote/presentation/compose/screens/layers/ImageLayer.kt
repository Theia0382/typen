package com.starpiece.docunote.presentation.compose.screens.layers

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
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper

/**
 * ImageLayer Composable - 이미지 편집 핸들 렌더링 레이어
 *
 * EditorCanvas Box 내에서 zIndex(2.7f)에 배치됩니다.
 * ShapeLayer(Z=2.5) 위, CursorLayer(Z=3) 아래.
 *
 * 책임 (SRP):
 * - 선택된 이미지의 선택 영역 테두리 + 편집 핸들(리사이즈/회전 핸들) 렌더링
 * - ephemeral-active(조작 중 ~ release-commit 반영 전) 한정 본체(ephemeral-body) 렌더링 —
 *   핸들과 동일한 ephemeral [selectedImageElement] 소스로 본체를 함께 그려 조작 중 본체가
 *   핸들을 즉시 따라오게 한다(dispatch 0 → Undo 무오염).
 *
 * 렌더링하지 않는 것:
 * - 정지(commit 반영 완료) 상태의 완성된 이미지 본체 (RenderingPipeline 경로에서 처리) —
 *   ephemeral-active 가 아닐 때만 RenderingPipeline 이 본체를 담당하므로 이중 렌더가 없다.
 * - 실시간 프리뷰 (이미지는 원샷 삽입이므로 해당 없음)
 *
 * 도형 모듈(ShapeLayer)과의 차이:
 * - liveShapeState 파라미터 없음 (이미지는 그리기 과정 없이 즉시 삽입)
 * - selectedImageElement만 처리
 *
 * 아키텍처:
 * ```
 * EditorInputLayer (Z=5)
 *   +-- 선택/조작(TextInput 모드 hit-first) -> 제스처 엔진 -> ElementGrab / ElementTap
 *         -> ElementControllerSet.resolve(단일 hitTestOverlay) -> ElementTransformController
 *         (선택 진입은 ImageViewModel.selectImage 콜백 경유 — Image 는 부가 hook 없는 thin forward)
 *
 * ImageLayer (Z=2.7, 순수 렌더링)
 *   +-- selectedImageElement 테두리 + 핸들 렌더링
 *         (ImageViewModel.selectedImageElement = controller.selectedElement 관찰)
 *   +-- Canvas Transform 적용 (Content -> Screen 변환)
 * ```
 *
 * 선택된 이미지 상태는 [com.starpiece.docunote.application.viewmodel.element.ElementTransformController]
 * 가 SSoT 로 소유하고, [com.starpiece.docunote.application.viewmodel.ImageViewModel] 은
 * 이를 read-only StateFlow 로 노출합니다. 본 레이어는 그 StateFlow 를 관찰하여 렌더링만 합니다.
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
 *   ImageViewModel.selectedImageElement(= ElementTransformController.selectedElement)를
 *   collectAsState()로 수집하여 전달합니다.
 * @param imageEphemeralActive ephemeral-body 게이팅 술어(EditorCanvas 의 isEphemeralActive 산출값).
 *   true 인 동안에만 [selectedImageElement] 를 ephemeral 소스로 본체까지 그립니다 — committed
 *   본체 skip 과 동일 술어 단일 참조(게이팅 SSoT). false 면 RenderingPipeline 이 본체를 담당.
 * @param mediaContext 렌더 매체 컨텍스트(EditorCanvas 의 remember(dpi) SSoT 하향 전달).
 *   ephemeral-body 의 [ImageRenderer.render] 호출에 사용합니다.
 * @param imageRenderer 이미지 렌더러 (EditorDependencies에서 주입).
 *   render() / renderHandles() 메서드를 호출합니다.
 * @param transformState 줌/패닝 변환 상태.
 *   Canvas Transform으로 Content -> Screen 좌표 변환에 사용합니다.
 * @param modifier Compose Modifier (zIndex 등 외부에서 설정)
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.ShapeLayer ShapeLayer 패턴 참조
 * @see com.starpiece.docunote.application.viewmodel.ImageViewModel 상태 관리
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRenderer 렌더링 위임
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas 레이어 배치
 */
@Composable
fun ImageLayer(
    selectedImageElement: ImageElement?,
    imageEphemeralActive: Boolean,
    mediaContext: RenderMediaContext,
    imageRenderer: ImageRenderer,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvas = drawContext.canvas.nativeCanvas

            // 선택된 이미지의 선택 영역 테두리 + 편집 핸들 렌더링 (Canvas Transform 적용)
            // bounds 4변 테두리와 리사이즈/회전 핸들을 표시합니다.
            // 핸들 좌표는 HandlePosition.boundsHandlePositions()에서 EMU로 제공되므로,
            // ImageRenderer.renderHandles() 내부에서 EMU -> Pixel 변환 후
            // Canvas Transform으로 Content -> Screen 변환합니다.
            if (selectedImageElement != null) {
                // CanvasTransformHelper 공유 확장 함수 사용. transformState = IDENTITY 바인딩
                // → isIdentity short-circuit no-op. center-pivot 항 (pivotScreen = 0f) 은
                // IDENTITY 경로 미실행 (이중 적용 차단).
                CanvasTransformHelper.withViewportTransform(
                    canvas = canvas,
                    transformState = transformState,
                    pivotScreenX = 0f,
                    pivotScreenY = 0f
                ) {
                    // ephemeral-body — ephemeral-active 동안에만 본체를 ephemeral 소스로 그린다.
                    // 게이팅 술어(imageEphemeralActive) = isEphemeralActive(mode∈TRANSFORMING OR
                    // release 후 commit 미반영)로, committed renderViewport 의 skip 과 동일 술어
                    // 단일 참조다. commit 반영(documentVersion 증가) 시 committed 가 본체를 인계하고
                    // ephemeral-body 는 중단(이중 렌더 회피).
                    if (imageEphemeralActive) {
                        imageRenderer.render(canvas, selectedImageElement, mediaContext)
                    }
                    imageRenderer.renderHandles(canvas, selectedImageElement)
                }

                if (BuildConfig.DEBUG) {
                    Log.v(
                        "ImageLayer",
                        "Rendered handles for: ${selectedImageElement.id} " +
                                "(bounds=${selectedImageElement.bounds}, " +
                                "ephemeralBody=$imageEphemeralActive)"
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
