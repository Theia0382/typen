package com.starpiece.docunote.di

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.PaintPool
// DOCUNOTE-157 Stage 7 (UDQ-7=A 회복): Stage 6 의 LegacyXxx 폐기에 따라 v2 [RenderingPipeline]
//   interface + [TextRendererImpl] 로 격상. 본 데이터 클래스의 textRenderer / renderingPipeline
//   필드 타입도 v2 정합.
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.rendering.ViewportManager
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl

/**
 * Editor 모듈의 공유 의존성 (DOCUNOTE-74 Stage 7 + DOCUNOTE-157 Stage 7 v2 마이그레이션).
 *
 * 모든 Editor ViewModel이 공유하는 의존성을 캡슐화합니다.
 *
 * # DOCUNOTE-157 Stage 7 변경 (UDQ-7 = A 회복)
 *
 * Stage 6 에서 LegacyXxx 3 클래스 (`LegacyTextRenderer` / `LegacyBackgroundRenderer` /
 * `LegacyRenderingPipeline`) 가 폐기되었으며, 본 데이터 클래스의 필드 타입도 Stage 7 에서
 * v2 정합으로 격상되었습니다:
 *
 * - `textRenderer`: `LegacyTextRenderer` → [TextRendererImpl] (v2 [com.starpiece.docunote.presentation.rendering.TextRenderer]
 *   interface 의 표준 구현체).
 * - `renderingPipeline`: `LegacyRenderingPipeline` → v2 [RenderingPipeline] interface (현
 *   표준 구현체는 [com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl]).
 *
 * # DOCUNOTE-155 Stage 10 변경 보존 (D8 = B 정합)
 *
 * v1 잔존 fields (`textEditorEngine` / `selectionManager` / `cursorManager`) 는 Stage 10
 * 에서 폐기됨. v2 [com.starpiece.docunote.domain.editor.EditorEngine] 가 흡수했으며, v2
 * [com.starpiece.docunote.application.viewmodel.EditorViewModel] 은 EditorEngine 만 의존합니다.
 *
 * ## 설계 목적
 *
 * 1. **의존성 일관성**: 동일한 Engine 인스턴스를 모든 ViewModel에서 공유
 * 2. **초기화 순서 보장**: 의존성 그래프의 올바른 생성 순서 캡슐화
 * 3. **Koin 주입 단순화**: 각 ViewModel은 EditorDependencies만 받으면 됨
 *
 * ## 의존성 그래프 (v2 — DOCUNOTE-157 Stage 7)
 *
 * ```
 * EditorDependencies (Document 기반)
 * ├── PaintPool ← (dpi)
 * ├── AndroidTextMeasurement ← (PaintPool)
 * ├── TextRendererImpl ← (PaintPool)  // v2 [TextRenderer] interface 표준 구현
 * ├── PositionCalculator ← (Document, screenDensity, AndroidTextMeasurement)
 * ├── LayoutEngine ← (TextMeasurement, densityDpi, LineBreaker)
 * ├── StrokeEngine ← (Document)
 * ├── ShapeEngine ← (Document)
 * ├── ImageEngine ← (Document)
 * ├── HandwritingRenderer ← (dpi)  // v2 [StrokeRenderer] interface 정합
 * ├── ShapeRendererImpl ← (dpi)  // v2 [com.starpiece.docunote.presentation.rendering.ShapeRenderer] interface 정합
 * ├── ImageRendererImpl ← (ImageBitmapCache, dpi, byteSourceResolver)  // v2 [com.starpiece.docunote.presentation.rendering.ImageRenderer] interface 정합
 * └── RenderingPipeline ← (DefaultPageRenderer ← 5 sub-renderer)
 * ```
 *
 * @property document 현재 편집 중인 Document
 * @property paintPool Paint 객체 풀 (DPI 기반)
 * @property textMeasurement 텍스트 측정기
 * @property textRenderer 텍스트 렌더러 ([TextRendererImpl] — v2 표준 구현)
 * @property positionCalculator 좌표 변환 및 HitTest
 * @property layoutEngine 레이아웃 계산기
 * @property strokeEngine 손글씨 스트로크 엔진
 * @property shapeEngine 도형 CRUD 엔진
 * @property imageEngine 이미지 CRUD 엔진
 * @property handwritingRenderer 손글씨 렌더러 (v2 [com.starpiece.docunote.presentation.rendering.StrokeRenderer] 정합)
 * @property shapeRenderer 도형 렌더러 (v2 [com.starpiece.docunote.presentation.rendering.ShapeRenderer] 정합)
 * @property imageRenderer 이미지 렌더러 (v2 [com.starpiece.docunote.presentation.rendering.ImageRenderer] 정합)
 * @property renderingPipeline v2 [RenderingPipeline] interface — 매체 무관 단일 진입점
 * @property viewportManager 가시 영역 산출 + zoom/pan transform clamp (DOCUNOTE-158 Iteration 2 Stage 2,
 *   UDQ-1 = B 결선) — Editor 의 Compose Canvas 가 [ViewportManager.getPageViewports] /
 *   [ViewportManager.constrainTransform] 를 호출하여 가시 page + page-local clip 을 산출.
 */
data class EditorDependencies(
    val document: Document,
    val paintPool: PaintPool,
    val textMeasurement: AndroidTextMeasurement,
    val textRenderer: TextRendererImpl,
    val positionCalculator: PositionCalculator,
    val layoutEngine: LayoutEngine,
    val strokeEngine: StrokeEngine,
    val shapeEngine: ShapeEngine,
    val imageEngine: ImageEngine,
    val handwritingRenderer: HandwritingRenderer,
    val shapeRenderer: ShapeRendererImpl,
    val imageRenderer: ImageRendererImpl,
    val renderingPipeline: RenderingPipeline,
    val viewportManager: ViewportManager
)
