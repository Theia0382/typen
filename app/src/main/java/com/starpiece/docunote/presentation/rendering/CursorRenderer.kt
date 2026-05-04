package com.starpiece.docunote.presentation.rendering

/**
 * CursorRenderer — DOCUNOTE-158 Stage 5 placeholder (D3 = A — 폐기 영역).
 *
 * # 폐기 근거
 *
 * 본 클래스는 v1 Cursor 렌더링 책임체였으며, v2 (Page-First Domain Model + Renderer Spec
 * §11.3) 에서는 다음 두 결정으로 폐기되었습니다:
 *
 * - **D3 = A** (Cursor / Selection 시각화 폐기) — Renderer Spec §11.3 의 sub-renderer 5 종
 *   (TextRenderer / StrokeRenderer / ShapeRenderer / ImageRenderer / BackgroundRenderer) 에
 *   Cursor / Selection 이 포함되지 않음. v2 는 Cursor / Selection 시각화를 RenderingPipeline
 *   외부 (Compose Layer 직접 drawLine) 로 격상.
 * - **UDQ-4 = A** (v2 Compose Layer 단순화) — Cursor 렌더링은 Compose
 *   `CursorLayer` Composable 의 `drawBehind` 안 단순 `drawLine` 으로 충분 (Phase 4 정밀
 *   영역 외 — blink 애니메이션 / 빈 paragraph 시각 피드백 등은 후속 Stage 영역).
 *
 * # 본문 위치
 *
 * v2 Cursor 렌더링은 다음 영역에서 수행됩니다:
 *
 * - [com.starpiece.docunote.presentation.compose.editor.layers.CursorLayer] —
 *   Compose Composable, [com.starpiece.docunote.application.viewmodel.EditorViewModel.cursor]
 *   StateFlow 직접 구독 + `drawBehind` 안 [androidx.compose.ui.graphics.drawscope.DrawScope.drawLine]
 *   호출 (Stage 영역 — 본 Stage 는 placeholder 만 노출).
 *
 * # 본 placeholder 의 의미
 *
 * 본 file 은 클래스 본문 0 — 폐기 표지를 명시화한 placeholder 입니다. 이전 사용처
 * (SelectionLayer / EditorActivity 등) 의 import 가 v2 영역에서 모두 제거되었으므로 본
 * file 자체를 지워도 컴파일 영향이 없으나, 본 placeholder 를 보존함으로써:
 *
 * - 본 폐기 결정의 근거 (D3 = A / UDQ-4 = A) 를 코드 영역에서 즉시 확인 가능
 * - 향후 Cursor 렌더링 영역 확장 시 본 file 의 doc 영역에 결정 기록을 자연 누적
 *
 * @see com.starpiece.docunote.presentation.compose.editor.layers.CursorLayer
 * @see <a href="/Docs/Specs/rendering/docunote-renderer-spec-v0.1">Renderer Spec v0.1 §11.3</a>
 */
