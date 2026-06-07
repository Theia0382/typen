package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.geometry.Offset
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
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

    /**
     * Page-local EMU anchor 를 screen-space pixel [Offset] 으로 변환한다 (forward).
     *
     * [contentPixelToPageLocalEMU] 의 단계별 정확한 역이다 — context menu 등 page-local EMU
     * anchor 를 보유한 신호를 screen 위치 (Popup anchor) 로 변환하는 단일 진입점이다.
     *
     * # 변환 단계 ([contentPixelToPageLocalEMU] 역순)
     *
     * 1. `pageId = document.findOwnerPageId(elementId)` — anchor 가 속한 page 식별
     *    (신호에 pageId 가 없으므로 owner lookup 으로 보완).
     * 2. `localPixel = CoordinateSystem.emuToPixel(anchor, dpi)` — page-local EMU -> page-local pixel.
     * 3. `cumulativeTop = Σ(앞선 page heightEmu -> pixel)` — owner page 앞 누적 높이 가산
     *    (`contentY = localPixelY + cumulativeTop`, X 축 offset 없음).
     * 4. `transformState.contentToScreen(contentX, contentY, Px, Py)` — pivot-aware forward.
     *
     * # pivot 공유 (round-trip 전제)
     *
     * [contentPixelToPageLocalEMU] inverse 가 소비하는 `transformOriginScreenX/Yprovider` 와
     * **동일한 pivot 값** (`Px = viewportWidth / 2`, `Py = viewportHeight / 2`,
     * [com.starpiece.docunote.presentation.layout.ViewportPivot.center]) 을 공유해야 forward∘inverse
     * round-trip 이 성립한다. 호출부는 inverse call site 와 동일 provider 를 주입한다.
     *
     * # clamp 미적용
     *
     * anchor 는 이미 page 내부 좌표이므로 forward 에서 page bound clamp 를 적용하지 않는다
     * ([contentPixelToPageLocalEMU] 의 inverse clamp 와 비대칭 — anchor 정의역은 page 내부).
     *
     * @param document owner page lookup 대상 [Document].
     * @param elementId anchor 소유 element 의 [ElementId] (owner pageId lookup 용).
     * @param anchor page-local EMU anchor [PointEMU].
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda (매 호출 fresh read).
     * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen pixels
     *   (Px = viewportWidth / 2). inverse 와 동일 값 공유.
     * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen pixels
     *   (Py = viewportHeight / 2). inverse 와 동일 값 공유.
     * @return screen-space pixel [Offset], 또는 null (owner page 미발견 / pages empty).
     *
     * @see contentPixelToPageLocalEMU
     * @see TransformState.contentToScreen
     */
    fun pageLocalEmuToScreenPx(
        document: Document,
        elementId: ElementId,
        anchor: PointEMU,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: () -> Float = { 0f },
        transformOriginScreenYProvider: () -> Float = { 0f }
    ): Offset?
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
