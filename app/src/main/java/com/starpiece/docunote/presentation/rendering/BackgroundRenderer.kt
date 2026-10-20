package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
// PageSettings 의 실제 코드 SSoT 는 domain.document.model.PageSettings.kt 이다.
import com.starpiece.docunote.domain.document.model.PageSettings

/**
 * 페이지 배경 sub-renderer interface.
 *
 * # 책임 (Renderer spec §11.3)
 *
 * Page-First Domain Model 의 [PageSettings] 를 입력으로 받아 단일 페이지의 용지 면(배경) 을
 * page-local 좌표계 안에서 단일 책임으로 렌더링한다.
 *
 * 본 interface 는 다음을 명시적으로 책임지지 않는다 (책임 분리):
 *
 * - 좌표 변환 (EMU ↔ pixel) — `CoordinateSystem` 책임
 * - Multi-page 격자 / 페이지 간 vertical advance — `LayoutEngine` / `RenderingPipeline` 책임
 * - 페이지 콘텐츠 (텍스트 / 손글씨 / 도형 / 이미지) — 별도 sub-renderer 책임
 * - 페이지 번호 표시 — 별도 책임 영역으로 분리될 수 있다.
 * - 페이지를 캔버스 배경과 구분하는 표시 (그림자 · 테두리) — 문서가 아니라 화면 전용 표시 효과다.
 *   편집 화면의 페이지 chrome 레이어가 렌더 파이프라인 밖에서 그린다 (Renderer spec §27).
 *
 * # 좌표 계약
 *
 * - [pageSettings] 의 pageSize / margins 는 **EMU** 기준이다. 호출자 (RenderingPipeline) 가
 *   상위 multi-page 변환을 담당한다.
 * - 본 메서드 호출 전 [canvas] 는 해당 page 의 좌상단을 (0, 0) 으로 하는 page-local 좌표계로
 *   정렬되어 있어야 한다.
 * - Pixel 변환은 [mediaContext.dpi] 를 통해 구현체 내부에서 수행한다.
 *
 * # 매체 시각 동등성
 *
 * Editor / Thumbnail / PDF 매체 모두 동일 [PageSettings] 입력에 대해 같은 용지를 그린다.
 * PDF Export 시에는 vector path operator 로 출력된다.
 *
 * 본 interface 의 표준 구현은 [BackgroundRendererImpl] 이다.
 *
 * # 도메인 명명 — `BackgroundRenderer`
 *
 * 약식 식별자 사용 금지. Renderer spec §11.3 의 도메인 명명 강제.
 *
 * @see TextRenderer
 * @see StrokeRenderer
 * @see ShapeRenderer
 * @see ImageRenderer
 * @see RenderMediaContext
 */
interface BackgroundRenderer {

    /**
     * 단일 페이지의 배경을 page-local 좌표계 안에서 렌더링한다.
     *
     * 호출자는 본 메서드 호출 전 [canvas] 를 해당 page 의 page-local 좌표계로 정렬해 두어야
     * 한다 (RenderingPipeline 책임). 본 메서드는 단일 page 의 배경만 그리며, multi-page 격자
     * 구성은 호출자 책임이다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬해야 한다.
     * @param pageSettings 페이지 설정 ([PageSettings]) — pageSize / margins 정보.
     * @param mediaContext 매체 (Editor / Thumbnail / PDF) 별 DPI / 색상 공간 / target context.
     */
    fun render(canvas: Canvas, pageSettings: PageSettings, mediaContext: RenderMediaContext)
}
