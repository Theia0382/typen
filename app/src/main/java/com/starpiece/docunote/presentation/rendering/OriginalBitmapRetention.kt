package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.displayBoundsEmu
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis

/**
 * 원본 비트맵 보존 범위의 띠 폭 — 화면 주축 길이의 배수. 화면을 주 스크롤 방향 양쪽으로 이만큼 넓힌 띠에 걸친 이미지의 원본
 * 비트맵은 LRU 가 밀어내지 않는다(조금 스크롤했다 돌아와도 LOD 가 다시 보이지 않게).
 */
internal const val RETENTION_SCREENS = 1

/**
 * 화면 주축 구간 [visible] (content px) 을 양쪽으로 화면 주축 길이 × [RETENTION_SCREENS] 만큼 넓힌 띠.
 */
internal fun retentionBand(visible: ClosedFloatingPointRange<Float>): ClosedFloatingPointRange<Float> {
    val margin = (visible.endInclusive - visible.start) * RETENTION_SCREENS
    return (visible.start - margin)..(visible.endInclusive + margin)
}

/**
 * 편집 화면의 원본 비트맵 보존 범위 — 보존할 이미지 원본 키.
 *
 * - [visiblePages] (콘텐츠 Canvas 가 그리는 가시 페이지)의 이미지 전부 — 가시 페이지는 통째로 그리므로 화면 밖 가장자리의
 *   이미지도 그린다.
 * - [bandPages] 가운데 가시 페이지가 아닌 페이지의 이미지 중, 표시 범위([displayBoundsEmu] — 회전 반영 축 정렬 상자)의
 *   주축 구간이 [band] 와 겹치는(교차 길이 > 0) 것.
 *
 * 주축만 본다 — 가시 페이지 culling 도 주축 구간 교차만 보고, 페이지는 통째로 그려져 교차축 위치는 그리기 여부와 무관하다.
 * 표시 범위(page-local EMU)는 [CoordinateSystem.emuToPixel] 로 px 로 바꾸고 그 페이지 원점의 주축 성분을 더해 [band] 와 같은
 * content px 로 비교한다.
 *
 * element 종류 분기에 포괄 갈래가 없다 — 원본 비트맵을 가지는 새 종류는 보존 참여 여부를 정해야 컴파일된다.
 *
 * @param visiblePages 가시 페이지와 원점.
 * @param bandPages 띠에 걸친 페이지와 원점 — 가시 페이지를 포함해도 된다.
 * @param band 띠 (content px 주축 구간 — [retentionBand]).
 * @param axis 페이지 배열 축.
 * @param dpi 화면 dpi.
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
internal fun originalBitmapRetentionKeys(
    visiblePages: List<PageViewport>,
    bandPages: List<PageViewport>,
    band: ClosedFloatingPointRange<Float>,
    axis: PageFlowAxis,
    dpi: Float,
): Set<MediaBodyKey> {
    val keys = HashSet<MediaBodyKey>()
    for (viewport in visiblePages) {
        for (element in viewport.page.overlays) {
            when (element) {
                is ImageElement -> keys += element.body
                is StrokeElement, is ShapeElement -> Unit
            }
        }
    }
    for (viewport in bandPages) {
        if (visiblePages.any { it.page.id == viewport.page.id }) continue
        val originMain = axis.main(viewport.pageOriginContentPx.x, viewport.pageOriginContentPx.y)
        for (element in viewport.page.overlays) {
            when (element) {
                is ImageElement -> {
                    val bounds = element.displayBoundsEmu()
                    val start = originMain + axis.main(
                        CoordinateSystem.emuToPixel(bounds.left, dpi),
                        CoordinateSystem.emuToPixel(bounds.top, dpi)
                    )
                    val end = originMain + axis.main(
                        CoordinateSystem.emuToPixel(bounds.right, dpi),
                        CoordinateSystem.emuToPixel(bounds.bottom, dpi)
                    )
                    if (start < band.endInclusive && end > band.start) keys += element.body
                }
                is StrokeElement, is ShapeElement -> Unit
            }
        }
    }
    return keys
}
