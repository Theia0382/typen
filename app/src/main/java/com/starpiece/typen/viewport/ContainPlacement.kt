package com.starpiece.typen.viewport

import com.starpiece.typen.document.Px

/**
 * 페이지 표면 contain 배치 — 표면 좌표계 px 의 배율과 위치, 그리고 그 산식([of])의 정본.
 *
 * 페이지 표면 extent 는 [com.starpiece.typen.document.PageSettings.pageSize]
 * 실효 치수 하나이며 방향 개념이 없다 — 전 매체(Screen·PDF·Thumbnail)가 같은 값을 그대로
 * 소비한다. [of] 가 그 extent 를 임의 표면(surface) 위에 contain 방식(전체 포함)으로
 * 중앙 배치하는 scale·offset 산식이다.
 *
 * # 무-clamp 사유
 *
 * [of] 는 [TransformState.MIN_SCALE] / [TransformState.MAX_SCALE] /
 * [TransformState.DEFAULT_SCALE] 상한 등 viewport 상호작용 clamp 를 전혀 적용하지 않는다.
 * 그 clamp 들은 Editor 뷰포트의 "과확대 방지 / 과소 zoom 방지" 라는 상호작용 의미론이며,
 * 페이지 표면 배치라는 본 함수의 관심사가 아니다 (관심사 분리). Editor 용도로는
 * [TransformState.computeFitScale] 이 본 함수에 위임한 뒤 clamp 를 층으로 씌운다 — 산식은
 * 이 한 곳에만 있고(SSoT), clamp 적용 여부만 소비자별로 다르다(DRY).
 *
 * # 표면 좌표계
 *
 * [of] 의 인자·반환값은 모두 **표면(surface) px** 좌표계다 — 페이지를
 * 그릴 대상(예: 썸네일 비트맵, PDF 페이지)의 좌상단을 원점으로 하는 pixel 단위이며, Editor
 * viewport 의 content 좌표계(스크롤·pan 이 반영되는 [TransformState.offsetX]/[TransformState.offsetY])와는
 * 다른 좌표계다. 반환된 [ContainPlacement.offsetXpx]/[ContainPlacement.offsetYpx] 는 표면 원점 기준 페이지
 * 좌상단의 절대 위치이며, 호출자가 `canvas.translate(offsetXpx, offsetYpx)` 로 그대로 적용할
 * 수 있는 형태다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 배율(`Float`)과 [Px] 스칼라만 다룬다.
 *
 * @see TransformState.computeFitScale
 *
 * @property scale 페이지 전체를 표면 안에 포함하는 균등(uniform) 배율.
 * @property offsetXpx 표면 원점 기준 페이지 좌상단 X 좌표 (px, 중앙 정렬 결과).
 * @property offsetYpx 표면 원점 기준 페이지 좌상단 Y 좌표 (px, 중앙 정렬 결과).
 */
data class ContainPlacement(
    val scale: Float,
    val offsetXpx: Px,
    val offsetYpx: Px
) {
    companion object {
        /**
         * 표면(surface) 에 페이지를 contain 방식(전체 포함)으로 중앙 배치하는 변환을 산출한다.
         *
         * 페이지 가로·세로 중 표면에 더 강하게 제약되는 축(binding axis)을 기준으로 scale 을
         * 정하고, 표면 중앙에 페이지가 오도록 offset 을 산출한다. 무-clamp — 상한/하한 없이
         * 산식 그대로의 값을 반환한다 (clamp 는 소비자 책임, 클래스 KDoc 참조).
         *
         * 산식:
         * ```
         * scale   = min(surfaceWidthPx  * marginFactor / pageWidthPx,
         *               surfaceHeightPx * marginFactor / pageHeightPx)
         * offsetX = (surfaceWidthPx  - pageWidthPx  * scale) / 2
         * offsetY = (surfaceHeightPx - pageHeightPx * scale) / 2
         * ```
         *
         * @param surfaceWidthPx 표면 가로 pixel (> 0).
         * @param surfaceHeightPx 표면 세로 pixel (> 0).
         * @param pageWidthPx 페이지 가로 pixel (> 0).
         * @param pageHeightPx 페이지 세로 pixel (> 0).
         * @param marginFactor 가로·세로 공통 여백 비율 (기본 1f — edge-to-edge, 여백 없음).
         * @return scale·offsetXpx·offsetYpx 를 담은 [ContainPlacement] (표면 좌표계, 클래스 KDoc 참조).
         * @throws IllegalArgumentException 네 치수(surfaceWidthPx/surfaceHeightPx/pageWidthPx/
         *   pageHeightPx) 중 하나라도 0 이하면.
         */
        fun of(
            surfaceWidthPx: Px,
            surfaceHeightPx: Px,
            pageWidthPx: Px,
            pageHeightPx: Px,
            marginFactor: Float = 1f
        ): ContainPlacement {
            val surfaceWidth = surfaceWidthPx.value
            val surfaceHeight = surfaceHeightPx.value
            val pageWidth = pageWidthPx.value
            val pageHeight = pageHeightPx.value
            require(surfaceWidth > 0f) { "surfaceWidthPx must be > 0, but was: $surfaceWidth" }
            require(surfaceHeight > 0f) { "surfaceHeightPx must be > 0, but was: $surfaceHeight" }
            require(pageWidth > 0f) { "pageWidthPx must be > 0, but was: $pageWidth" }
            require(pageHeight > 0f) { "pageHeightPx must be > 0, but was: $pageHeight" }

            val widthFit = (surfaceWidth * marginFactor) / pageWidth
            val heightFit = (surfaceHeight * marginFactor) / pageHeight
            val scale = minOf(widthFit, heightFit)

            val offsetXpx = Px((surfaceWidth - pageWidth * scale) / 2f)
            val offsetYpx = Px((surfaceHeight - pageHeight * scale) / 2f)

            return ContainPlacement(scale = scale, offsetXpx = offsetXpx, offsetYpx = offsetYpx)
        }
    }
}
