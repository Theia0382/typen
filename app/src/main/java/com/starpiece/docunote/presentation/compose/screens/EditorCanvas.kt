package com.starpiece.docunote.presentation.compose.editor

/**
 * EditorCanvas — DOCUNOTE-158 Stage 1 placeholder (Tier A 110 hit 회복).
 *
 * # 본 Stage 처리 영역
 *
 * v1 EditorCanvas (1247 줄, 폐기된 5 ViewModel + 6 layer composable + UnifiedGestureLayer +
 * BasicTextField IME 결선) 의 본문은 후속 Stage 영역에서 v2 [com.starpiece.docunote.presentation.rendering.RenderingPipeline]
 * 호출 + 5 sub-renderer (TextRenderer / StrokeRenderer / ShapeRenderer / ImageRenderer /
 * BackgroundRenderer) interface 정합 + EditorViewModel StateFlow 구독으로 재구성됩니다.
 *
 * # 본 Stage 위치 정합
 *
 * EditorScreen.kt 의 private `EditorCanvas` composable 이 임시 placeholder Box 를 제공하며
 * (DOCUNOTE-157 산출 [com.starpiece.docunote.presentation.rendering.RenderingPipeline] 직접
 * 참조), 본 파일은 v1 EditorCanvas 본문 폐기를 위한 빈 컨테이너로 보존됩니다 — 후속
 * Stage 영역에서 v2 EditorCanvas 본문을 본 파일에 작성합니다.
 *
 * # Stage 2 ~ 6 영역
 *
 * - Stage 2: HandwritingViewModel + InkLayer + LiveStrokeState (DeterministicBrush)
 * - Stage 3: ShapeViewModel + ShapeLayer / ImageViewModel + ImageLayer
 * - Stage 4: TextLayer + SelectionLayer + CursorLayer (RenderingPipeline 호출)
 * - Stage 5: UnifiedGestureLayer + IME (BasicTextField off-screen z=-1)
 * - Stage 6: ContextMenuItem / ElementDragHandler / SAF 결선
 */
