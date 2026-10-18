package com.starpiece.docunote.presentation.layout

import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx

/**
 * page-local EMU 점을 그 page 의 content px 원점 위의 점으로 놓는다 — page-local → content px
 * **위치 계산**의 단일 권위다.
 *
 * 축마다 [CoordinateSystem.emuToPixel] 로 page-local px 를 낸 뒤 [pageOrigin] 의 같은 축 성분을
 * Float 덧셈 한 번으로 더한다. 연산 순서가 고정이라 같은 입력은 언제나 같은 비트를 낸다.
 *
 * **정의역**: page-local EMU 는 음수일 수 있고 page 크기를 넘을 수 있다 — element 는 owner page
 * 왼쪽·위로 돌출하고 손글씨 획은 page 밖으로 이어 그려진다. 이 함수는 그런 값을 자르거나 거부하지
 * 않고 그대로 환산한다.
 *
 * **이 함수가 맡지 않는 것**: 원점 자체의 산출(가시 page 는
 * [com.starpiece.docunote.presentation.rendering.PageViewport.pageOriginContentPx], 비가시 page 포함은
 * [com.starpiece.docunote.presentation.rendering.InputCoordinateResolver.pageOriginContentPx]),
 * page 원점으로 이미 평행 이동한 캔버스 안의 page-local 스칼라 환산과 길이 환산(둘 다
 * [CoordinateSystem.emuToPixel] 직접 호출), content px ↔ screen px 의 뷰포트 변환
 * ([com.starpiece.docunote.domain.layout.TransformState]).
 *
 * @param point page-local EMU 점(음수 · page 밖 허용).
 * @param pageOrigin 그 page 의 content px 원점.
 * @param dpi 매체 래스터 DPI([CoordinateSystem.emuToPixel] 가 유효 범위를 검증한다).
 * @return content px 점.
 */
fun pageLocalToContentPx(point: PointEMU, pageOrigin: PointPx, dpi: Float): PointPx =
    PointPx(
        CoordinateSystem.emuToPixel(point.x, dpi) + pageOrigin.x,
        CoordinateSystem.emuToPixel(point.y, dpi) + pageOrigin.y
    )

/**
 * page-local EMU 사각형을 content px 사각형으로 놓는다 — 네 변을 각각 [pageLocalToContentPx] 와 같은
 * 순서(변마다 [CoordinateSystem.emuToPixel] 한 번 뒤 원점 성분 덧셈 한 번)로 환산한다.
 *
 * 정의역은 [pageLocalToContentPx] 와 같다 — 음수 · page 밖 변을 그대로 받는다. 변의 순서는 입력을
 * 그대로 따르며 정렬하지 않는다.
 *
 * @param rect page-local EMU 사각형.
 * @param pageOrigin 그 page 의 content px 원점.
 * @param dpi 매체 래스터 DPI.
 * @return content px 사각형.
 */
fun pageLocalRectToContentPx(rect: RectEMU, pageOrigin: PointPx, dpi: Float): RectPx =
    RectPx(
        CoordinateSystem.emuToPixel(rect.left, dpi) + pageOrigin.x,
        CoordinateSystem.emuToPixel(rect.top, dpi) + pageOrigin.y,
        CoordinateSystem.emuToPixel(rect.right, dpi) + pageOrigin.x,
        CoordinateSystem.emuToPixel(rect.bottom, dpi) + pageOrigin.y
    )

/**
 * content px 사각형을 그 page 의 page-local px 사각형으로 놓는다 — [pageLocalRectToContentPx] 의 위치 몫의 역(원점 성분을
 * 빼는 방향). 단위 환산은 없다(둘 다 px).
 *
 * page 원점으로 평행 이동한 캔버스에 content px 로 구한 사각형을 그릴 때 쓴다(예: crop 미리보기 dim 의 바깥 사각형). 변마다
 * 원점 성분을 Float 뺄셈 한 번으로 빼며, 음수 · page 밖 변을 그대로 받고 변의 순서를 정렬하지 않는다.
 *
 * @param rect content px 사각형.
 * @param pageOrigin 그 page 의 content px 원점.
 * @return page-local px 사각형.
 */
fun contentRectToPageLocalPx(rect: RectPx, pageOrigin: PointPx): RectPx =
    RectPx(
        rect.left - pageOrigin.x,
        rect.top - pageOrigin.y,
        rect.right - pageOrigin.x,
        rect.bottom - pageOrigin.y
    )
