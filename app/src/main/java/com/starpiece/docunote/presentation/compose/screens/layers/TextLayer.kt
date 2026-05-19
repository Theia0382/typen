package com.starpiece.docunote.presentation.compose.editor.layers

/**
 * TextLayer — DOCUNOTE-158 Stage 1 placeholder (Tier A 10 hit 회복).
 *
 * # 본 Stage 처리 영역
 *
 * v1 TextLayer (207 줄, 폐기된 RenderingViewModel + TextInputViewModel + EditorState +
 * v1 [com.starpiece.docunote.domain.layout.model.DocumentPosition] 의존) 의 본문은 후속
 * Stage 영역에서 v2 [com.starpiece.docunote.presentation.rendering.RenderingPipeline] +
 * v2 [com.starpiece.docunote.presentation.rendering.TextRenderer] interface 호출 + v2
 * [com.starpiece.docunote.application.viewmodel.EditorViewModel] StateFlow 구독으로 재구성됩니다.
 *
 * # Stage 4 영역
 *
 * - [com.starpiece.docunote.presentation.rendering.TextRenderer.renderText] 직접 호출
 * - documentVersion 구독 (UDQ-5 = A) + viewport-aware 부분 invalidate
 * - composing text 처리 (IME) — DOCUNOTE-159 Stage 4 영역
 * - PerformanceMonitor 결선 (120Hz target frame budget)
 */
