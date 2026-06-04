package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * Content-pixel -> page-local EMU 변환 interface.
 *
 * [EditorInputLayer][com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer]
 * 가 의존하는 단일 메서드만 분리한 ISP (Interface Segregation Principle) 정합 interface.
 *
 * # 책임
 *
 * Compose Canvas content-space pixel 좌표를 [PageLocalHit] (대상 [PageId] + page-local
 * [PointEMU]) 로 변환한다.
 *
 * # ISP 분리 근거
 *
 * [EditorInputLayer] 는 본 메서드만 사용하며, viewport 산출 / transform clamp / cumulative
 * content size 산출은 [ViewportCalculator] 가 담당.
 * 단일 [ViewportManagerImpl] 이 두 interface 를 구현하되, 소비자는 자신의 책임에 해당하는
 * interface 에만 의존한다 (ISP).
 *
 * @see ViewportManagerImpl
 * @see ViewportCalculator
 * @see PageLocalHit
 */
interface InputCoordinateResolver {

    /**
     * Compose Canvas content-space pixel 좌표를 [PageLocalHit] (대상 [PageId] +
     * page-local [PointEMU]) 로 변환한다.
     *
     * @param document 대상 [Document].
     * @param contentX pointer event X 좌표 (px, screen space).
     * @param contentY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda.
     * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen
     *   pixels (Px = viewportWidth / 2). [TransformState.screenToContent] inverse 에 직접 공급.
     * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen
     *   pixels (Py = viewportHeight / 2). [TransformState.screenToContent] inverse 에 직접 공급.
     * @return [PageLocalHit] or null (cumulative content 영역 밖).
     *
     * @see PageLocalHit
     */
    fun contentPixelToPageLocalEMU(
        document: Document,
        contentX: Float,
        contentY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: () -> Float = { 0f },
        transformOriginScreenYProvider: () -> Float = { 0f }
    ): PageLocalHit?
}

/**
 * content-pixel -> page-local EMU 변환 결과.
 *
 * [InputCoordinateResolver.contentPixelToPageLocalEMU] 가 산출하는 hit 결과 -- 어느 [PageId]
 * 의 어느 page-local [PointEMU] 에 hit 했는지 표현한다.
 *
 * @property pageId hit page 의 [PageId].
 * @property point page-local [PointEMU] 좌표 (page 좌상단 = `(0, 0)` 기준, 0 이상의 [Long]).
 */
data class PageLocalHit(
    val pageId: PageId,
    val point: PointEMU
)
