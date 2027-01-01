package com.starpiece.typen.presentation.compose.screens.layers

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.RectPx
import com.starpiece.typen.document.Px

/**
 * 화면 전용 페이지 구분 표시(테두리)의 시각 값 — 이 값들의 단일 출처.
 *
 * 테두리 두께는 화면 px 다 — 편집 캔버스의 graphicsLayer 가 배율을 곱하므로, 그리는 쪽이 표시 배율로 나눈 content px
 * 두께를 쓴다([PageChromePainter] — 환산은 [TransformState.screenLengthToContentPx]). 페이지 그림자는 없다.
 */
internal object PageChromeStyle {

    /** 테두리 두께 (화면 px). 배율과 무관하게 화면에서 이 두께다. */
    val BORDER_SCREEN_PX: Px = Px(1f)

    /** 테두리 색 `#DDDDDD`. */
    const val BORDER_COLOR: Int = 0xFFDDDDDD.toInt()
}

/**
 * 페이지 사각형마다 테두리를 그린다 — 용지는 그리지 않는다(렌더 파이프라인이 위에서 흰 용지를 덮는다).
 *
 * 테두리는 용지 바로 바깥의 띠 네 개다 — 위 `[l − t, top − t, r + t, top)` · 아래 `[l − t, bottom, r + t, bottom + t)` ·
 * 왼 `[l − t, top, l, bottom)` · 오른 `[r, top, r + t, bottom)`, 두께 `t = BORDER_SCREEN_PX / 배율` (content px). 화면에서
 * 띠는 길이 정확히 화면 1 px 의 반열린 구간이라 화소 중심을 정확히 하나 품고, 그 중심은 용지 바깥이라 용지 채우기(비 AA
 * — 화소 중심이 용지 안인 화소만 칠한다)가 덮지 않는다. 그래서 테두리는 배율 · pan 위치와 무관하게 늘 화면 1 px 로 찍히고
 * 용지 위 콘텐츠를 가리지 않는다. 모서리는 위 · 아래 띠가 좌우로 `t` 만큼 넓어 덮는다.
 *
 * Paint 는 안티에일리어싱이 없는 채우기다(용지 채우기와 같은 화소 규칙). 그리기 호출마다 같은 Paint 를 다시 쓴다.
 */
internal class PageChromePainter {

    private val borderPaint = Paint().apply {
        color = PageChromeStyle.BORDER_COLOR
        style = Paint.Style.FILL
        isAntiAlias = false
    }

    /**
     * [pageRects] 의 페이지마다 용지 바로 바깥 테두리 띠를 [canvas] 에 그린다.
     *
     * @param canvas 그릴 Canvas — 좌표는 [pageRects] 와 같은 공간(content px).
     * @param pageRects 페이지 사각형 목록.
     * @param scale 편집 캔버스의 표시 배율(content px → 화면 px) — 띠 두께를 화면 px 로 맞추는 분모.
     */
    fun draw(canvas: android.graphics.Canvas, pageRects: List<RectPx>, scale: Float) {
        // 띠 두께 — 페이지 사각형 성분과 함께 Canvas 좌표(px)에 바로 쓴다.
        val t = TransformState.screenLengthToContentPx(PageChromeStyle.BORDER_SCREEN_PX, scale).value
        for (rect in pageRects) {
            canvas.drawRect(rect.left.value - t, rect.top.value - t, rect.right.value + t, rect.top.value, borderPaint)
            canvas.drawRect(rect.left.value - t, rect.bottom.value, rect.right.value + t, rect.bottom.value + t, borderPaint)
            canvas.drawRect(rect.left.value - t, rect.top.value, rect.left.value, rect.bottom.value, borderPaint)
            canvas.drawRect(rect.right.value, rect.top.value, rect.right.value + t, rect.bottom.value, borderPaint)
        }
    }
}

/**
 * [PageChromeLayer] 에 넘길 표시 배율 상태 — 변환에서 배율만 파생한다. 파생 상태라 offset 만 바뀌는 pan 프레임에는 값이
 * 같아 읽는 쪽(chrome 레이어의 그리기 단계)을 무효화하지 않고, 배율이 바뀐 프레임에만 무효화한다. 호출자가 `remember` 로
 * 한 번 만든다.
 *
 * @param transformState 편집 캔버스 변환 provider — 파생 계산 안에서만 읽는다.
 * @return 표시 배율의 파생 상태.
 */
internal fun pageChromeScaleState(transformState: () -> TransformState): State<Float> =
    derivedStateOf { transformState().scale }

/**
 * 편집 캔버스의 페이지 chrome 레이어 — 페이지를 캔버스 배경과 구분하는 테두리를 그린다.
 *
 * 문서가 아니라 화면 표시 효과라 렌더 파이프라인 밖에 있다 — PDF · 썸네일 · 스포이드 그림에는 나타나지 않는다
 * (Renderer Spec §27). inner Box 의 첫 자식으로 두어 content Canvas(흰 용지 · 내용)보다 아래에 합성된다 — 테두리는 용지
 * 바로 바깥에만 그리므로 용지가 덮는 부분이 없다.
 *
 * 노드는 content Canvas 와 같은 content origin 배치([modifier] — 배율과 무관한 여백 offset · 노드 예산 절사 content 크기)라 노드
 * 원점이 content 원점이고, content px 사각형을 원점 이동 없이 그린다. 배율은 그리기 단계에서 [scale] 로 읽는다 — 호출자가
 * 변환의 배율만 파생한 상태([pageChromeScaleState])를 넘기므로, 배율이 바뀐 프레임(pinch)에만 다시 기록하고 pan 프레임에는 다시 기록하지 않는다.
 * 테두리의 바깥 띠는 노드 범위 밖에 그려진다.
 *
 * @param pageRects 가시 페이지 사각형 (content px) — [visiblePageRectsContentPx].
 * @param scale 편집 캔버스 표시 배율의 파생 상태 — 그리기 단계에서만 읽는다.
 * @param modifier 배치 modifier — content origin 배치를 받는다.
 */
@Composable
internal fun PageChromeLayer(
    pageRects: List<RectPx>,
    scale: State<Float>,
    modifier: Modifier = Modifier,
) {
    val painter = remember { PageChromePainter() }
    Canvas(modifier = modifier) {
        drawIntoCanvas { canvas ->
            painter.draw(canvas.nativeCanvas, pageRects, scale.value)
        }
    }
}
