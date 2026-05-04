package com.starpiece.docunote.presentation.rendering

/**
 * SelectionRenderer — DOCUNOTE-158 Stage 5 placeholder (D3 = A — 폐기 영역).
 *
 * # 폐기 근거
 *
 * 본 클래스는 v1 Selection (선택 영역) 렌더링 책임체였으며, v2 (Page-First Domain Model +
 * Renderer Spec §11.3) 에서는 다음 두 결정으로 폐기되었습니다:
 *
 * - **D3 = A** (Cursor / Selection 시각화 폐기) — Renderer Spec §11.3 의 sub-renderer 5 종
 *   (TextRenderer / StrokeRenderer / ShapeRenderer / ImageRenderer / BackgroundRenderer) 에
 *   Cursor / Selection 이 포함되지 않음. v2 는 Selection 시각화를 RenderingPipeline 외부
 *   (Compose Layer 직접 drawRect) 로 격상.
 * - **UDQ-4 = A** (v2 Compose Layer 단순화) — Selection 렌더링은 Compose
 *   `SelectionLayer` Composable 의 `drawBehind` 안 단순 `drawRect` 로 충분 (Phase 4 정밀
 *   영역 외 — selection handle teardrop 등 정밀 시각화는
 *   [com.starpiece.docunote.presentation.compose.editor.layers.SelectionLayer] 안에서 응집).
 *
 * # 본문 위치
 *
 * v2 Selection 렌더링은 다음 영역에서 수행됩니다:
 *
 * - [com.starpiece.docunote.presentation.compose.editor.layers.SelectionLayer] —
 *   Compose Composable, `drawBehind` 안 [androidx.compose.ui.graphics.drawscope.DrawScope.drawRect]
 *   호출. v2 [com.starpiece.docunote.application.viewmodel.EditorViewModel.selection]
 *   StateFlow 직접 구독 (Stage 영역 — 본 Stage 는 placeholder 만 노출).
 *
 * # 본 placeholder 의 의미
 *
 * 본 file 은 클래스 본문 0 — 폐기 표지를 명시화한 placeholder 입니다. v1 사용처 (DI 등) 가
 * v2 영역에서 모두 제거되었으므로 본 file 자체를 지워도 컴파일 영향이 없으나, 본 placeholder
 * 를 보존함으로써:
 *
 * - 본 폐기 결정의 근거 (D3 = A / UDQ-4 = A) 를 코드 영역에서 즉시 확인 가능
 * - 향후 Selection 렌더링 영역 확장 시 본 file 의 doc 영역에 결정 기록을 자연 누적
 *
 * @see com.starpiece.docunote.presentation.compose.editor.layers.SelectionLayer
 * @see <a href="/Docs/Specs/rendering/docunote-renderer-spec-v0.1">Renderer Spec v0.1 §11.3</a>
 */
