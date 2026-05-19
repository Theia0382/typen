package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
// DOCUNOTE-157 Stage 2 (UDQ-1 = A) — Spec Deviation 명시:
//   Renderer Spec v0.1 §15.1 / §11.3 informational 표는 PageSettings 의 import 경로를
//   `domain.layout.model.PageSettings` 로 표기. 그러나 실제 코드 SSoT 는
//   `domain.document.model.PageSettings.kt` (Page-First Domain Model v2 분리, grep 검증).
//   Spec 표기는 정정 대상이며, 본 import 는 실제 코드 정합을 우선한다 (사용자 결정 UDQ-1 = A).
import com.starpiece.docunote.domain.document.model.PageSettings

/**
 * 페이지 배경 sub-renderer interface (DOCUNOTE-157 Renderer Pipeline 재설계).
 *
 * # 책임 (Renderer spec v0.1 §11.3)
 *
 * Page-First Domain Model v2 의 [PageSettings] 를 입력으로 받아 단일 페이지의 배경 (그림자,
 * 흰색 용지, 테두리 등) 을 page-local 좌표계 안에서 단일 책임으로 렌더링한다.
 *
 * 본 interface 는 다음을 명시적으로 책임지지 않는다 (책임 분리):
 *
 * - 좌표 변환 (EMU ↔ pixel) — `CoordinateSystem` 책임
 * - Multi-page 격자 / 페이지 간 vertical advance — `LayoutEngine` / `RenderingPipeline` 책임
 * - 페이지 콘텐츠 (텍스트 / 손글씨 / 도형 / 이미지) — 별도 sub-renderer 책임
 * - 페이지 번호 표시 — 별도 책임 영역으로 분리될 수 있다 (Stage 6 영역 결정).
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
 * Editor / Thumbnail / PDF 매체 모두 동일 [PageSettings] 입력에 대해 시각 동등 결과를
 * 보장한다. PDF Export 시에는 vector path operator 로 출력된다.
 *
 * # DOCUNOTE-157 Stage 6 — Legacy 폐기 완료
 *
 * 본 interface 의 표준 구현은 [BackgroundRendererImpl] 이다. Stage 2~5 동안 임시 호환을 위해
 * 병존하던 `LegacyBackgroundRenderer` 는 Stage 6 에서 폐기되었으며, 호출자의 v1 → v2 동작
 * 마이그레이션은 DOCUNOTE-158 후속 영역이다.
 *
 * # PageSettings import 경로 (UDQ-1 = A)
 *
 * 실제 코드 SSoT 는 `com.starpiece.docunote.domain.document.model.PageSettings` 다 (Page-First
 * Domain Model v2 분리). Renderer Spec v0.1 §15.1 / §11.3 의 informational 표 표기 차이는
 * Worklog 의 "Spec Deviation" 항목에 기록되며, 별도 spec 정정 이슈 영역이 아니다.
 *
 * # 도메인 명명 — `BackgroundRenderer`
 *
 * 약식 식별자 사용 금지. Renderer spec v0.1 §11.3 의 도메인 명명 강제.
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
     * @param pageSettings 페이지 설정 ([PageSettings]) — pageSize / margins / orientation 정보.
     * @param mediaContext 매체 (Editor / Thumbnail / PDF) 별 DPI / 색상 공간 / target context.
     */
    fun render(canvas: Canvas, pageSettings: PageSettings, mediaContext: RenderMediaContext)
}
