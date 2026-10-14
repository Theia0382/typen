package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import kotlin.math.roundToInt

/**
 * 이미지 배치 고스트의 불투명도 — 지금 놓으면 들어갈 이미지를 반투명하게 보인다. 실기기 체감으로 조정할 값이다.
 */
internal const val PLACEMENT_GHOST_ALPHA = 0.5f

/**
 * 이미지 배치 고스트 레이어 — 지금 놓으면 들어갈 이미지(문서 밖 임시 인스턴스)를 그 페이지 위에 반투명하게
 * 그린다.
 *
 * 편집 캔버스의 content 원점 영역(content-anchored sub-Box) 안에 둔다. [ghostPageOriginContentPx] 로 캔버스를
 * 옮겨 page-local 기하를 그 페이지 위로 올리고, 이미지 본체는 committed 합성과 같은 [ImageRenderer.render] 로
 * 그린다 — 렌더러 계약은 그대로이고 반투명은 오프스크린 레이어([PLACEMENT_GHOST_ALPHA])가 입힌다.
 *
 * 고스트 element 는 갱신마다 새 id 로 만들어지므로 이 레이어는 element id 를 key 로 쓰지 않는다(그리기마다
 * provider 가 주는 값을 그대로 그린다). 고스트는 끄는 프레임마다 바뀌므로 provider 로 받아 그리기 단계에서 읽는다 —
 * 값이 바뀌면 이 레이어(와 부모)가 다시 구성되지 않고 이 Canvas 만 다시 그린다. 비트맵은 원본 키(대기 이미지와 고스트가 같은 인스턴스)로 캐시되므로 끌기 중 다시 디코딩하지
 * 않는다.
 *
 * @param ghostElement 고스트 이미지 provider — 그리기 단계에서 부른다. null 이면 아무것도 그리지 않는다.
 * @param ghostPageOriginContentPx 고스트 페이지의 content 원점 — null 이면 아무것도 그리지 않는다.
 * @param mediaContext 렌더 매체 문맥(화면 dpi).
 * @param imageRenderer 이미지 렌더러.
 * @param originalBitmapEpoch 원본 이미지 비트맵 준비 신호 — 그리기 단계에서 읽는다. 고스트 원본 비트맵이 준비 전이면 LOD 로
 *   그리고, 준비되면 이 값이 올라 이 Canvas 만 다시 그린다. 기본 `{ 0L }`(신호 없음).
 * @param modifier 배치 modifier (호출자가 fillMaxSize · zIndex 를 준다).
 */
@Composable
internal fun ImagePlacementGhostLayer(
    ghostElement: () -> ImageElement?,
    ghostPageOriginContentPx: PointPx?,
    mediaContext: RenderMediaContext,
    imageRenderer: ImageRenderer,
    originalBitmapEpoch: () -> Long = { 0L },
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        originalBitmapEpoch()
        drawIntoCanvas { canvas ->
            drawPlacementGhost(
                canvas = canvas.nativeCanvas,
                ghostElement = ghostElement(),
                ghostPageOriginContentPx = ghostPageOriginContentPx,
                mediaContext = mediaContext,
                imageRenderer = imageRenderer
            )
        }
    }
}

/**
 * [ImagePlacementGhostLayer] 의 그리기 본문 — 페이지 원점으로 옮긴 뒤 고스트 사각형 범위의 오프스크린 레이어를
 * [PLACEMENT_GHOST_ALPHA] 로 열고 이미지를 그린다. 고스트나 원점이 없으면 무동작.
 */
internal fun drawPlacementGhost(
    canvas: android.graphics.Canvas,
    ghostElement: ImageElement?,
    ghostPageOriginContentPx: PointPx?,
    mediaContext: RenderMediaContext,
    imageRenderer: ImageRenderer
) {
    if (ghostElement == null || ghostPageOriginContentPx == null) return
    val dpi = mediaContext.dpi
    val bounds = ghostElement.bounds
    val saveCount = canvas.save()
    try {
        canvas.translate(ghostPageOriginContentPx.x, ghostPageOriginContentPx.y)
        // 오프스크린 범위를 고스트 사각형으로 한정한다 — 전체 캔버스 크기의 레이어를 만들지 않는다.
        canvas.saveLayerAlpha(
            CoordinateSystem.emuToPixel(bounds.left, dpi),
            CoordinateSystem.emuToPixel(bounds.top, dpi),
            CoordinateSystem.emuToPixel(bounds.right, dpi),
            CoordinateSystem.emuToPixel(bounds.bottom, dpi),
            (PLACEMENT_GHOST_ALPHA * 255).roundToInt()
        )
        imageRenderer.render(canvas, ghostElement, mediaContext)
    } finally {
        canvas.restoreToCount(saveCount)
    }
}
