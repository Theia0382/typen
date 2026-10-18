package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.starpiece.docunote.application.viewmodel.element.CropRotationDrag
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.compose.screens.model.elementCropChrome
import com.starpiece.docunote.presentation.compose.screens.model.elementHandleChrome
import com.starpiece.docunote.presentation.compose.theme.DimLevel
import com.starpiece.docunote.presentation.compose.theme.dimColor
import com.starpiece.docunote.presentation.rendering.CropDim
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.ResolvedCropChrome
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome

/**
 * ImageLayer Composable - 이미지 편집 핸들 렌더링 레이어
 *
 * EditorCanvas Box 내에서 zIndex(2.7f)에 배치됩니다.
 * ShapeLayer(Z=2.5) 위, CursorLayer(Z=3) 아래.
 *
 * 책임 (SRP):
 * - 선택된 이미지의 선택 영역 테두리 + 편집 핸들(리사이즈/회전 핸들) 렌더링
 * - 조작 중(이동 · 리사이즈 · 회전 · crop 세션) 한정 본체(ephemeral-body) 렌더링 — 핸들과
 *   동일한 ephemeral [selectedImageElement] 소스로 본체를 함께 그려 조작 중 본체가 핸들을
 *   즉시 따라오게 한다(dispatch 0 → Undo 무오염).
 *
 * 렌더링하지 않는 것:
 * - 조작 중이 아닐 때(선택만 된 상태 포함)의 이미지 본체 (RenderingPipeline 경로에서 처리) —
 *   ephemeral-active 가 아닐 때만 RenderingPipeline 이 본체를 담당하므로 이중 렌더가 없다.
 * - 삽입 전 미리보기 (이미지 배치 고스트는 [ImagePlacementGhostLayer] 가 그린다)
 *
 * 도형 모듈(ShapeLayer)과의 차이:
 * - liveShapeState 파라미터 없음 (이미지는 그리기 과정이 없고, 삽입 전 배치 고스트는 [ImagePlacementGhostLayer] 소관)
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
 * ```
 *
 * 선택된 이미지 상태는 [com.starpiece.docunote.application.viewmodel.element.ElementTransformController]
 * 가 SSoT 로 소유하고, [com.starpiece.docunote.application.viewmodel.ImageViewModel] 은
 * 이를 read-only StateFlow 로 노출합니다. 본 레이어는 그 StateFlow 를 관찰하여 렌더링만 합니다.
 *
 * 패턴 참조: ShapeLayer (presentation/compose/screens/layers/ShapeLayer.kt)
 * - Canvas.nativeCanvas 패턴으로 Android Canvas API 직접 사용
 * - content 좌표로 그린다 — 화면 배율 · 이동은 EditorCanvas 의 변환 레이어(graphicsLayer)가 한 번에 적용한다
 * - Box + fillMaxSize 구조
 *
 * Compose 최적화:
 * - selectedImageElement가 null이면 Canvas 그리기 연산 스킵
 * - ImageRenderer의 Paint 풀링으로 GC 압력 제거
 * - 드래그 프레임마다 바뀌는 선택 이미지는 provider 로 받아 그리기 단계에서 읽는다 — 값이 바뀌면 이 레이어(와
 *   부모)가 다시 구성되지 않고 이 Canvas 만 다시 그린다
 *
 * @param selectedImageElement 선택된 이미지 요소 provider — 그리기 단계에서 부른다(null이면 렌더링 스킵).
 *   EditorCanvas 가 ImageViewModel.selectedImageElement(= ElementTransformController.selectedElement)를
 *   수집한 State 를 읽는 람다를 넘긴다.
 * @param imageEphemeralActive ephemeral-body 게이팅 술어(EditorCanvas 가 선택 controller mode 의
 *   `isTransforming` 으로 산출한 값).
 *   true 인 동안에만 [selectedImageElement] 를 ephemeral 소스로 본체까지 그립니다 — committed
 *   본체 skip 과 동일 술어 단일 참조(게이팅 SSoT). false 면 RenderingPipeline 이 본체를 담당.
 * @param ownerPageOriginContentPx 선택 이미지 owner page 의 페이지 원점(content pixel, X·Y) — page-local
 *   geometry 를 content 좌표로 올리는 원점 offset. 선택 영역 본체/핸들 블록에
 *   `translate(origin.x, origin.y)` 단일 항으로 주입되어, owner 페이지의 ephemeral 렌더가
 *   committed 경로([com.starpiece.docunote.presentation.rendering.RenderingPipeline] per-page
 *   원점 translate)와 동일 좌표계로 정합한다. EditorCanvas 가 `ephemeralOwnerPageId ?:
 *   findOwnerPageId` 로 산출한 effective owner 의
 *   [com.starpiece.docunote.presentation.rendering.InputCoordinateResolver.pageOriginContentPx]
 *   를 하향 전달한다. **null(owner 미해결)이면 그 프레임 선택 영역 블록이 그려지지 않는다**
 *   (원점 fallback 금지 — 1페이지 밴드 오위치 재생산 차단, [ShapeLayer] 의 동일 규율과 정합).
 * @param mediaContext 렌더 매체 컨텍스트(EditorCanvas 의 remember(dpi) SSoT 하향 전달).
 *   ephemeral-body 의 [ImageRenderer.render] 호출에 사용합니다.
 * @param imageRenderer 이미지 렌더러 (EditorDependencies에서 주입).
 *   render() / renderHandles() 메서드를 호출합니다.
 * @param cropPreviewActive crop 모드(CROPPING) 여부(EditorCanvas 의 `imageMode.isCropping` 산출값).
 *   true 면 committed·resize-핸들 경로 대신 [ImageRenderer.renderCropPreview] (두 단계 dim + 이미지 원본 전체 +
 *   crop rect outline + crop 마크 + 회전 핸들) 만 그린다. 핸들이 미리보기 안에서 그려지므로 이때
 *   resize [ImageRenderer.renderHandles] 는 호출하지 않는다.
 * @param cropDimOuter crop 미리보기 2단계 dim 의 바깥 사각형(content px) provider — 그리기 단계에서 부른다(배율에 따라 바뀌는
 *   viewport 여유를 품어 pinch 프레임마다 달라진다). 이미지 배치 dim 과 같은 사각형이다.
 * @param cropRotationDrag crop 모드 회전 핸들을 끄는 동안의 표시 입력 provider — 그리기 단계에서 부른다(끌기를 시작하고 끝낼 때
 *   바뀐다 — 끄는 동안은 grab 반높이 하나라 같은 값).
 *   끌지 않으면 null.
 * @param scaleProvider 표시 시점 viewport 배율(zoom) — draw 시점에 읽어(recomposition 없이) 선택
 *   핸들·테두리·crop chrome 의 화면 dp 규격을 역보정한다(zoom 이 몇이든 화면에서 항상 같은 크기).
 *   기본값을 두지 않는다 — 배선을 잊으면 핸들이 zoom 에 비례해 확대되는, 본 파라미터가 고치려는
 *   바로 그 증상이 조용히 되살아난다.
 * @param originalBitmapEpoch 원본 이미지 비트맵 준비 신호 — 그리기 단계에서 읽는다. 조작 중인 이미지의 원본 비트맵이 준비
 *   전이면 LOD 로 그리고, 준비되면 이 값이 올라 이 레이어만 다시 그린다. 기본 `{ 0L }`(신호 없음).
 * @param modifier Compose Modifier (zIndex 등 외부에서 설정)
 *
 * @see com.starpiece.docunote.presentation.compose.screens.layers.ShapeLayer ShapeLayer 패턴 참조
 * @see com.starpiece.docunote.application.viewmodel.ImageViewModel 상태 관리
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRenderer 렌더링 위임
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas 레이어 배치
 */
@Composable
fun ImageLayer(
    selectedImageElement: () -> ImageElement?,
    imageEphemeralActive: Boolean,
    ownerPageOriginContentPx: PointPx?,
    mediaContext: RenderMediaContext,
    imageRenderer: ImageRenderer,
    cropPreviewActive: Boolean = false,
    cropDimOuter: () -> RectPx,
    cropRotationDrag: () -> CropRotationDrag?,
    scaleProvider: () -> Float,
    originalBitmapEpoch: () -> Long = { 0L },
    modifier: Modifier = Modifier
) {
    val cropDimStrongArgb = dimColor(DimLevel.STRONG).toArgb()
    val cropDimLightArgb = dimColor(DimLevel.LIGHT).toArgb()
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 원본 비트맵 준비 신호를 그리기 단계에서 읽는다 — 준비되면 이 Canvas 만 다시 그려 LOD 가 원본으로 바뀐다.
            originalBitmapEpoch()
            // 실 draw 본체를 순수 함수([drawImageLayerContent])에 위임한다 — @Composable plumbing 과
            // draw 로직을 분리(SRP)하여, owner 원점 주입 정합을 recording Canvas 로 구동·검증할 수
            // 있게 한다(테스트 가드가 replica 아닌 실 draw 경로를 구동).
            // handleChrome/cropChrome 해상은 draw 시점(DrawScope = Density)에서 scaleProvider() 를
            // 읽어 수행한다 — Composable 인자로 직접 읽으면 zoom 프레임마다 recomposition 이 발생하므로
            // lambda 로 미룬다.
            val scale = scaleProvider()
            drawImageLayerContent(
                canvas = drawContext.canvas.nativeCanvas,
                selectedImageElement = selectedImageElement(),
                imageEphemeralActive = imageEphemeralActive,
                ownerPageOriginContentPx = ownerPageOriginContentPx,
                mediaContext = mediaContext,
                imageRenderer = imageRenderer,
                cropPreviewActive = cropPreviewActive,
                handleChrome = elementHandleChrome(this, scale, mediaContext.dpi),
                cropChrome = elementCropChrome(this, scale),
                cropDim = if (cropPreviewActive) {
                    CropDimContent(cropDimOuter(), cropDimStrongArgb, cropDimLightArgb)
                } else {
                    null
                },
                cropRotationDrag = if (cropPreviewActive) cropRotationDrag() else null
            )
        }
    }
}

/**
 * [ImageLayer] 의 실 draw 본체 — Android [android.graphics.Canvas] 위에 선택 이미지의 owner
 * 원점 정합 본체/핸들을 그린다.
 *
 * @Composable [ImageLayer] 가 `drawContext.canvas.nativeCanvas` 로 이 함수를 호출하며, 렌더 정합
 * 가드는 동일 함수를 recording Canvas 로 구동해 owner 원점 주입을 검증한다(실 draw 경로 —
 * replica 아님).
 *
 * 선택 영역 블록은 [ownerPageOriginContentPx] 의 `translate(x, y)` 를 단일 항으로 주입해 page-local
 * geometry 를 owner page 의 content 원점으로 올린다. 본체(ephemeral-active)와 핸들이 동일
 * translate 블록 안이므로 함께 정합한다. translate 격리는 블록 내부
 * [android.graphics.Canvas.save]/[android.graphics.Canvas.restore] 로 보장한다.
 * [ownerPageOriginContentPx] 가 null(owner 미해결)이면 블록 자체가 진입하지 않는다(원점 fallback
 * 금지 — 1페이지 밴드 오위치 재생산 차단).
 *
 * crop 미리보기의 dim 바깥 사각형은 content px 로 받아 owner 원점을 빼 page-local px 로 넘긴다 — 미리보기가 owner 원점
 * translate 블록 안에서 그려지기 때문이다.
 *
 * @param cropDim crop 미리보기 dim 입력(content px) — [cropPreviewActive] 일 때만 쓴다(그때 null 이면 미리보기를 그리지 않는다).
 * @param cropRotationDrag crop 모드 회전 핸들을 끄는 동안의 표시 입력 — 끌지 않으면 null.
 */
internal fun drawImageLayerContent(
    canvas: android.graphics.Canvas,
    selectedImageElement: ImageElement?,
    imageEphemeralActive: Boolean,
    ownerPageOriginContentPx: PointPx?,
    mediaContext: RenderMediaContext,
    imageRenderer: ImageRenderer,
    cropPreviewActive: Boolean = false,
    handleChrome: ResolvedHandleChrome,
    cropChrome: ResolvedCropChrome,
    cropDim: CropDimContent?,
    cropRotationDrag: CropRotationDrag?
) {
    // 선택된 이미지의 선택 영역 테두리 + 편집 핸들 렌더링
    // bounds 4변 테두리와 리사이즈/회전 핸들을 표시합니다.
    // 핸들 좌표는 HandlePosition.boundsHandlePositions()에서 EMU로 제공되므로,
    // ImageRenderer.renderHandles() 내부에서 EMU -> Pixel 변환 후
    // content 좌표로 그립니다(화면 변환은 상위 변환 레이어).
    // 진입 조건은 selectedImageElement 와 원점이 모두 non-null 일 때만 — 원점 미해결(null)
    // 시 블록 자체가 진입하지 않는다(owner 미해결 프레임의 1페이지 밴드 오위치 재생산 차단).
    if (selectedImageElement != null && ownerPageOriginContentPx != null) {
        // owner 원점 주입 — page-local geometry 를 owner page 의 content 원점으로
        // 올린다. translate 누출을 막기 위해 save/restore 로 격리한다.
        canvas.save()
        canvas.translate(ownerPageOriginContentPx.x, ownerPageOriginContentPx.y)
        if (cropPreviewActive) {
            // crop 모드 — committed·resize-핸들 경로 대신 편집 전용 미리보기를 그린다
            // (두 단계 dim + 이미지 원본 전체 + crop rect outline + crop 마크 + 회전 핸들). 핸들은
            // renderCropPreview 내부에서 그리므로 resize renderHandles 는 호출하지 않는다.
            if (cropDim != null) {
                val outer = cropDim.outerContentPx
                val dim = CropDim(
                    outerPx = RectF(
                        outer.left - ownerPageOriginContentPx.x,
                        outer.top - ownerPageOriginContentPx.y,
                        outer.right - ownerPageOriginContentPx.x,
                        outer.bottom - ownerPageOriginContentPx.y
                    ),
                    strongArgb = cropDim.strongArgb,
                    lightArgb = cropDim.lightArgb
                )
                imageRenderer.renderCropPreview(
                    canvas, selectedImageElement, mediaContext, cropChrome, handleChrome, dim, cropRotationDrag
                )
            }
        } else {
            // ephemeral-body — ephemeral-active(조작 mode) 동안에만 본체를 ephemeral 소스로
            // 그린다. 게이팅 술어(imageEphemeralActive) 는 committed renderViewport 의 skip
            // 과 동일 술어 단일 참조다. 놓는 재구성에서 게이트가 꺼지면 이미 커밋된 문서의
            // 본체를 committed 경로가 합성 순서 자리에서 그린다(이중 렌더 없음).
            if (imageEphemeralActive) {
                imageRenderer.render(canvas, selectedImageElement, mediaContext)
            }
            imageRenderer.renderHandles(canvas, selectedImageElement, handleChrome, mediaContext)
        }
        canvas.restore()
    }
}

/**
 * [drawImageLayerContent] 의 crop 미리보기 dim 입력 — 바깥 사각형이 content px 다(렌더러에 넘기기 전에 owner 원점을 뺀다).
 *
 * @property outerContentPx 2단계 dim 바깥 사각형(content px).
 * @property strongArgb 2단계 dim 색(ARGB).
 * @property lightArgb 1단계 dim 색(ARGB).
 */
internal data class CropDimContent(val outerContentPx: RectPx, val strongArgb: Int, val lightArgb: Int)
