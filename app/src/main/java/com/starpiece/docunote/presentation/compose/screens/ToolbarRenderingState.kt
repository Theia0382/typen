package com.starpiece.docunote.presentation.compose.toolbar

/**
 * Toolbar 가 노출하는 렌더링 상태 — Presentation Layer 전용 (DOCUNOTE-158 Stage 1).
 *
 * # 책임
 *
 * 폐기된 v1 [com.starpiece.docunote.application.viewmodel.RenderingViewState] 의 자리를
 * 대체합니다 (UDQ-1 = A 정합 — RenderingViewModel 폐기). DRAW 탭 / DrawTab UI 가 표시하는
 * 펜 / 손글씨 모드 관련 UI 상태를 캡슐화합니다.
 *
 * # 영역 분리
 *
 * Stage 1 시점에는 [renderVersion] / [stylusOnlyMode] 만 보존합니다 — 두 필드 모두
 * Toolbar UI label / switch 영역에서 사용되며, 실제 rendering trigger 는 v2
 * [com.starpiece.docunote.presentation.rendering.RenderingPipeline] interface 가
 * StateFlow<Document> 구독을 통해 자동 처리합니다 (DOCUNOTE-157 Stage 7 산출).
 *
 * @property renderVersion DRAW 탭 UI 의 차분 식별자 (실제 화면 invalidate 책임 0 — UI 표시용).
 * @property stylusOnlyMode Stylus 전용 모드 활성 여부 (DrawTab switch UI 상태).
 */
data class ToolbarRenderingState(
    val renderVersion: Int = 0,
    val stylusOnlyMode: Boolean = true
)
