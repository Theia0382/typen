package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Orientation
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize

/**
 * 페이지 표면 기하 SSoT — orientation-aware extent 와 표면 contain 배치 산식의 단일 정의 위치.
 *
 * 현 적용 범위는 배경 렌더와 Library 썸네일 fit 이다. Editor 의 `ViewportManager` 와 PDF 표면은
 * orientation 을 swap 하지 않는(non-swap) extent 규약을 유지하며, 전 파이프라인 extent 정합은
 * 별도 이슈 `DOCUNOTE-223` 이 다룬다.
 *
 * # 책임
 *
 * 본 object 는 두 순수 함수를 제공한다:
 *
 * 1. [orientedPageSize] — [Orientation] 을 반영한 페이지 extent 산출 (Portrait 항등 /
 *    Landscape width·height swap).
 * 2. [computeContainPlacement] — 임의 표면(surface) 에 페이지를 contain 방식(전체 포함)으로
 *    중앙 배치하는 scale·offset 산출.
 *
 * # 무-clamp 사유
 *
 * [computeContainPlacement] 는 [TransformState.MIN_SCALE] / [TransformState.MAX_SCALE] /
 * [TransformState.DEFAULT_SCALE] 상한 등 viewport 상호작용 clamp 를 전혀 적용하지 않는다.
 * 그 clamp 들은 Editor 뷰포트의 "과확대 방지 / 과소 zoom 방지" 라는 상호작용 의미론이며,
 * 페이지 표면 배치라는 본 함수의 관심사가 아니다 (관심사 분리). Editor 용도로는
 * [TransformState.computeFitScale] 이 본 함수에 위임한 뒤 clamp 를 층으로 씌운다 — 산식은
 * 이 한 곳에만 있고(SSoT), clamp 적용 여부만 소비자별로 다르다(DRY).
 *
 * # 표면 좌표계
 *
 * [computeContainPlacement] 의 인자·반환값은 모두 **표면(surface) px** 좌표계다 — 페이지를
 * 그릴 대상(예: 썸네일 비트맵, PDF 페이지)의 좌상단을 원점으로 하는 pixel 단위이며, Editor
 * viewport 의 content 좌표계(스크롤·pan 이 반영되는 [TransformState.offsetX]/[TransformState.offsetY])와는
 * 다른 좌표계다. 반환된 [ContainPlacement.offsetXpx]/[ContainPlacement.offsetYpx] 는 표면 원점 기준 페이지
 * 좌상단의 절대 위치이며, 호출자가 `canvas.translate(offsetXpx, offsetYpx)` 로 그대로 적용할
 * 수 있는 형태다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Float 스칼라 + 기존 [PageSize] 재사용만 다룬다.
 *
 * @see TransformState.computeFitScale
 */
object PageSurfaceGeometry {

    /**
     * [Orientation] 을 반영한 페이지 extent (EMU).
     *
     * [PageSettings.orientation] 이 [Orientation.Portrait] 면 [PageSettings.pageSize] 를
     * 그대로 반환하고, [Orientation.Landscape] 면 width·height 를 swap 한 [PageSize] 를
     * 반환한다.
     *
     * @param pageSettings orientation·pageSize 를 보유한 페이지 설정.
     * @return orientation 이 반영된 [PageSize] (widthEmu/heightEmu).
     */
    fun orientedPageSize(pageSettings: PageSettings): PageSize {
        return when (pageSettings.orientation) {
            Orientation.Portrait -> pageSettings.pageSize
            Orientation.Landscape -> PageSize(
                widthEmu = pageSettings.pageSize.heightEmu,
                heightEmu = pageSettings.pageSize.widthEmu
            )
        }
    }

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
    fun computeContainPlacement(
        surfaceWidthPx: Float,
        surfaceHeightPx: Float,
        pageWidthPx: Float,
        pageHeightPx: Float,
        marginFactor: Float = 1f
    ): ContainPlacement {
        require(surfaceWidthPx > 0f) { "surfaceWidthPx must be > 0, but was: $surfaceWidthPx" }
        require(surfaceHeightPx > 0f) { "surfaceHeightPx must be > 0, but was: $surfaceHeightPx" }
        require(pageWidthPx > 0f) { "pageWidthPx must be > 0, but was: $pageWidthPx" }
        require(pageHeightPx > 0f) { "pageHeightPx must be > 0, but was: $pageHeightPx" }

        val widthFit = (surfaceWidthPx * marginFactor) / pageWidthPx
        val heightFit = (surfaceHeightPx * marginFactor) / pageHeightPx
        val scale = minOf(widthFit, heightFit)

        val offsetXpx = (surfaceWidthPx - pageWidthPx * scale) / 2f
        val offsetYpx = (surfaceHeightPx - pageHeightPx * scale) / 2f

        return ContainPlacement(scale = scale, offsetXpx = offsetXpx, offsetYpx = offsetYpx)
    }
}

/**
 * [PageSurfaceGeometry.computeContainPlacement] 결과 — 표면 좌표계 px.
 *
 * @property scale 페이지 전체를 표면 안에 포함하는 균등(uniform) 배율.
 * @property offsetXpx 표면 원점 기준 페이지 좌상단 X 좌표 (px, 중앙 정렬 결과).
 * @property offsetYpx 표면 원점 기준 페이지 좌상단 Y 좌표 (px, 중앙 정렬 결과).
 */
data class ContainPlacement(
    val scale: Float,
    val offsetXpx: Float,
    val offsetYpx: Float
)
