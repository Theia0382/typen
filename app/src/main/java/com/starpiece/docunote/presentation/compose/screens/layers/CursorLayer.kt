package com.starpiece.docunote.presentation.compose.editor.layers

/**
 * CursorLayer — DOCUNOTE-158 Stage 1 placeholder (4 hit 회복).
 *
 * # 본 Stage 처리 영역
 *
 * v1 CursorLayer (236 줄, 폐기된 v1 [com.starpiece.docunote.domain.layout.model.DocumentPosition]
 * 의존 + Compose drawBehind cursor blink 애니메이션) 의 본문은 후속 Stage 영역에서 v2
 * [com.starpiece.docunote.application.viewmodel.EditorViewModel.cursor] StateFlow + v2
 * [com.starpiece.docunote.presentation.rendering.CursorRenderer] interface 호출로 재구성됩니다.
 *
 * # Stage 4 영역
 *
 * - [com.starpiece.docunote.presentation.rendering.CursorRenderer] (현 표준 [com.starpiece.docunote.presentation.rendering.CursorRendererImpl])
 *   직접 호출 — Compose drawBehind 안 native canvas 위임
 * - cursor blink 애니메이션 (rememberInfiniteTransition + alpha)
 * - 빈 paragraph 시각적 피드백 (DOCUNOTE-88 Stage 23 정합)
 * - TransformState contentToScreen 좌표 변환
 */
