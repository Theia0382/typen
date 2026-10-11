package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.starpiece.docunote.domain.layout.model.RectPx

/**
 * 화면 전용 페이지 구분 표시(그림자 · 테두리)의 시각 값.
 *
 * 길이는 content px 다 — 편집 캔버스의 graphicsLayer 가 zoom 을 곱하므로 화면에서는 배율을 따라 커지고 작아진다.
 * 이 값들의 단일 출처다.
 */
internal object PageChromeStyle {

    /** 그림자를 페이지 오른쪽 · 아래로 밀어내는 거리 (content px). */
    const val SHADOW_OFFSET_PX: Float = 4f

    /** 테두리 선 두께 (content px). */
    const val BORDER_STROKE_WIDTH_PX: Float = 1f

    /** 그림자 색 `#CCCCCC`. */
    const val SHADOW_COLOR: Int = 0xFFCCCCCC.toInt()

    /** 테두리 색 `#DDDDDD`. */
    const val BORDER_COLOR: Int = 0xFFDDDDDD.toInt()
}

/**
 * 페이지 사각형마다 그림자와 테두리를 그린다 — 용지는 그리지 않는다(렌더 파이프라인이 위에서 흰 용지를 덮는다).
 *
 * 페이지마다 그림자 → 테두리 순서다.
 * - 그림자: 사각형을 오른쪽 · 아래로 [PageChromeStyle.SHADOW_OFFSET_PX] 만큼 민 사각형을 채운다.
 * - 테두리: 사각형을 선 두께 절반만큼 바깥으로 넓힌 외곽선이다 — 선 전체가 용지 바깥에 놓여 용지가 덮지 않는다.
 *
 * 두 Paint 모두 안티에일리어싱이 없다(용지 채우기와 같은 화소 규칙). 그리기 호출마다 같은 Paint 를 다시 쓴다.
 */
internal class PageChromePainter {

    private val shadowPaint = Paint().apply {
        color = PageChromeStyle.SHADOW_COLOR
        style = Paint.Style.FILL
        isAntiAlias = false
    }

    private val borderPaint = Paint().apply {
        color = PageChromeStyle.BORDER_COLOR
        style = Paint.Style.STROKE
        strokeWidth = PageChromeStyle.BORDER_STROKE_WIDTH_PX
        isAntiAlias = false
    }

    /**
     * [pageRects] 의 페이지마다 그림자 · 테두리를 [canvas] 에 그린다.
     *
     * @param canvas 그릴 Canvas — 좌표는 [pageRects] 와 같은 공간(content px).
     * @param pageRects 페이지 사각형 목록.
     */
    fun draw(canvas: android.graphics.Canvas, pageRects: List<RectPx>) {
        val offset = PageChromeStyle.SHADOW_OFFSET_PX
        val halfStroke = PageChromeStyle.BORDER_STROKE_WIDTH_PX / 2f
        for (rect in pageRects) {
            canvas.drawRect(rect.left + offset, rect.top + offset, rect.right + offset, rect.bottom + offset, shadowPaint)
            canvas.drawRect(
                rect.left - halfStroke,
                rect.top - halfStroke,
                rect.right + halfStroke,
                rect.bottom + halfStroke,
                borderPaint
            )
        }
    }
}

/**
 * 편집 캔버스의 페이지 chrome 레이어 — 페이지를 캔버스 배경과 구분하는 그림자 · 테두리를 그린다.
 *
 * 문서가 아니라 화면 표시 효과라 렌더 파이프라인 밖에 있다 — PDF · 썸네일 · 스포이드 그림에는 나타나지 않는다
 * (Renderer Spec §27). inner Box 의 첫 자식으로 두어 content Canvas(흰 용지 · 내용)보다 아래에 합성된다.
 *
 * inner Box 는 padded 원점이라 [contentOriginX] · [contentOriginY](viewport 여유)만큼 옮긴 뒤 content px 사각형을
 * 그린다 — content Canvas 와 같은 원점 처리다.
 *
 * @param pageRects 가시 페이지 사각형 (content px) — [visiblePageRectsContentPx].
 * @param contentOriginX inner Box 원점에서 content 원점까지의 가로 거리 (px).
 * @param contentOriginY inner Box 원점에서 content 원점까지의 세로 거리 (px).
 * @param modifier 배치 modifier.
 */
@Composable
internal fun PageChromeLayer(
    pageRects: List<RectPx>,
    contentOriginX: Float,
    contentOriginY: Float,
    modifier: Modifier = Modifier,
) {
    val painter = remember { PageChromePainter() }
    Canvas(modifier = modifier) {
        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            val saveCount = nativeCanvas.save()
            try {
                nativeCanvas.translate(contentOriginX, contentOriginY)
                painter.draw(nativeCanvas, pageRects)
            } finally {
                nativeCanvas.restoreToCount(saveCount)
            }
        }
    }
}
