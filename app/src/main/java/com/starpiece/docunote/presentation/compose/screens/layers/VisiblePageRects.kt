package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * 가시 페이지마다 그 페이지 사각형(content px) — 편집 캔버스의 형제 레이어가 페이지 영역을 그릴 때 쓰는 단일 산출점이다
 * (이미지 배치 dim 의 구멍 · 페이지 chrome 레이어의 그림자 · 테두리). 원점은 [PageViewport.pageOriginContentPx]
 * (주축은 누적, 교차축은 문서 교차축 최대 길이 중심축 정렬)이고 크기는 그 페이지 용지 치수를 [dpi] 로 환산한 값이다.
 *
 * @param viewportPages 가시 페이지와 그 content 원점.
 * @param dpi 화면 dpi.
 * @return 페이지 사각형 목록 (content px) — [viewportPages] 순서.
 */
internal fun visiblePageRectsContentPx(viewportPages: List<PageViewport>, dpi: Float): List<RectPx> =
    viewportPages.map { viewport ->
        val origin = viewport.pageOriginContentPx
        val size = viewport.page.pageSettings.pageSize
        RectPx(
            left = origin.x,
            top = origin.y,
            right = origin.x + CoordinateSystem.emuToPixel(size.widthEmu, dpi),
            bottom = origin.y + CoordinateSystem.emuToPixel(size.heightEmu, dpi)
        )
    }
