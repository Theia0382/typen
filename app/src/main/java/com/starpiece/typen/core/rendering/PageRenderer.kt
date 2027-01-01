package com.starpiece.typen.core.rendering

import android.graphics.Canvas
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.Page

/**
 * Page 합성 위임 interface.
 *
 * # 책임 (Renderer spec §11.2)
 *
 * [RenderingPipeline.renderPage] 의 **내부 위임 interface** 다. [RenderingPipeline] 구현체가
 * 한 [Page] 의 합성 (Background → TextFlow → overlays) 을 sub-renderer 들에게 위임할 때 본
 * interface 를 사용한다.
 *
 * 본 interface 는 다음을 책임진다:
 *
 * - 한 [Page] 의 합성 단일 위임 — Background → TextFlow → overlays (zOrder ascending)
 * - `PermanentPage` / `EphemeralPage` sealed match 후 각 분기의 합성 정책 적용
 * - Sub-renderer 호출 순서 결정론 (Renderer spec §11.2)
 *
 * 본 interface 는 다음을 명시적으로 책임지지 않는다 (책임 분리):
 *
 * - 매체 (Editor / Thumbnail / PDF) 별 setup / teardown — [RenderingPipeline] 책임
 * - Page 가시성 산출 — ViewModel / Compose scroll state 책임
 * - 좌표 변환 (EMU ↔ pixel) — 길이 값 타입([com.starpiece.typen.document.Emu] · [com.starpiece.typen.document.Px] · [com.starpiece.typen.document.Pt])의 환산 멤버 책임
 * - Sub-renderer 의 paragraph / element 렌더링 — [TextRenderer] / [StrokeRenderer] /
 *   [ShapeRenderer] / [ImageRenderer] / [BackgroundRenderer] 책임
 *
 * # 합성 순서 (결정론, Renderer spec §11.2)
 *
 * 1. **Background** — [BackgroundRenderer] 호출 (페이지 용지 — 테두리는 화면 전용 레이어 몫)
 * 2. **TextFlow** — [TextRenderer] 호출 (paragraph 시퀀스, page-local viewport 안만)
 * 3. **Overlays** — `PermanentPage.overlays` zOrder ascending 순서로 [StrokeRenderer] /
 *    [ShapeRenderer] / [ImageRenderer] 호출. `EphemeralPage` 는 overlays 0 (I-EP1) → skip.
 *
 * # 좌표 계약
 *
 * 호출자 ([RenderingPipeline] 구현체) 는 본 메서드 호출 전 [canvas] 의 좌표계를 페이지 좌상단
 * (page-local origin) 으로 정렬해 두어야 한다. 본 interface 는 page-local 좌표계 안에서만
 * 그린다 — multi-page 격자 (페이지 간 vertical advance) 는 [RenderingPipeline] 책임이다.
 *
 * # 도메인 명명 — `PageRenderer`
 *
 * 약식 식별자 (`PR`, `Renderer`) 사용 금지. Renderer spec §11.2 의 도메인 명명 강제.
 *
 * @see RenderingPipeline
 * @see RenderMediaContext
 * @see TextRenderer
 * @see StrokeRenderer
 * @see ShapeRenderer
 * @see ImageRenderer
 * @see BackgroundRenderer
 */
interface PageRenderer {

    /**
     * 한 [Page] 의 합성을 실행한다.
     *
     * [RenderingPipeline.renderPage] 가 본 interface 로 위임한다. `PermanentPage` /
     * `EphemeralPage` sealed match 후 각 분기의 합성 정책을 적용하며, 합성 순서는 클래스
     * 주석에 정의된 결정론을 따른다 (Background → TextFlow → overlays).
     *
     * # 좌표 계약
     *
     * 호출자는 본 메서드 호출 전 [canvas] 의 좌표계를 페이지 좌상단 (page-local origin) 으로
     * 정렬해 두어야 한다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local origin 으로 정렬한 상태.
     * @param document 렌더링 대상 [Document] (텍스트 / overlays 모두 본 인스턴스에서 derive).
     * @param page 렌더링할 [Page] (PermanentPage / EphemeralPage sealed type).
     * @param mediaContext 매체별 DPI / 색상 공간 / target context.
     * @param skipElementIds overlays 합성 시 본 set 에 포함된 [ElementId] 를 가진 element 는
     *   skip 한다. 기본값 `emptySet()` 이면 모든 overlay 를 그린다 —
     *   [RenderingPipeline.renderViewport] 만 이 인자를 전달하며 다른 진입점은 미전달한다.
     */
    fun render(
        canvas: Canvas,
        document: Document,
        page: Page,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId> = emptySet()
    )
}
