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
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl

/**
 * Editor 모듈의 공유 의존성
 *
 * 모든 Editor ViewModel이 공유하는 의존성을 캡슐화합니다.
 *
 * [com.starpiece.docunote.application.viewmodel.EditorViewModel] 은
 * [com.starpiece.docunote.domain.editor.EditorEngine] 만 의존합니다.
 *
 * ## 설계 목적
 *
 * 1. **의존성 일관성**: 동일한 Engine 인스턴스를 모든 ViewModel에서 공유
 * 2. **초기화 순서 보장**: 의존성 그래프의 올바른 생성 순서 캡슐화
 * 3. **Koin 주입 단순화**: 각 ViewModel은 EditorDependencies만 받으면 됨
 *
 * ## 의존성 그래프
 *
 * ```
 * EditorDependencies (Document 기반)
 * ├── PaintPool ← (dpi)
 * ├── AndroidTextMeasurement ← (PaintPool)
 * ├── TextRendererImpl ← (PaintPool) // [TextRenderer] interface 표준 구현
 * ├── PositionCalculator ← (Document, screenDensity, AndroidTextMeasurement)
 * ├── LayoutEngine ← (TextMeasurement, densityDpi, LineBreaker)
 * ├── StrokeEngine ← (Document)
 * ├── ShapeEngine ← (Document)
 * ├── ImageEngine ← (Document)
 * ├── HandwritingRenderer ← (dpi) // [StrokeRenderer] interface
 * ├── ShapeRendererImpl ← (dpi) // [com.starpiece.docunote.presentation.rendering.ShapeRenderer] interface
 * ├── ImageRendererImpl ← (ImageBitmapCache, dpi, byteSourceResolver) // [com.starpiece.docunote.presentation.rendering.ImageRenderer] interface
 * └── RenderingPipeline ← (DefaultPageRenderer ← 5 sub-renderer)
 * ```
 *
 * @property document 현재 편집 중인 Document
 * @property paintPool Paint 객체 풀 (DPI 기반)
 * @property textMeasurement 텍스트 측정기
 * @property textRenderer 텍스트 렌더러 ([TextRendererImpl] — 표준 구현)
 * @property positionCalculator 좌표 변환 및 HitTest
 * @property layoutEngine 레이아웃 계산기
 * @property strokeEngine 손글씨 스트로크 엔진
 * @property shapeEngine 도형 CRUD 엔진
 * @property imageEngine 이미지 CRUD 엔진
 * @property handwritingRenderer 손글씨 렌더러 ([com.starpiece.docunote.presentation.rendering.StrokeRenderer])
 * @property shapeRenderer 도형 렌더러 ([com.starpiece.docunote.presentation.rendering.ShapeRenderer])
 * @property imageRenderer 이미지 렌더러 ([com.starpiece.docunote.presentation.rendering.ImageRenderer])
 * @property renderingPipeline [RenderingPipeline] interface — 매체 무관 단일 진입점
 * @property viewportCalculator 가시 영역 산출 + zoom/pan transform clamp + cumulative content
 * size 산출 책임 ([ViewportCalculator] ISP interface). EditorCanvas 가 의존.
 * @property inputCoordinateResolver content-pixel -> page-local EMU 변환 책임
 * ([InputCoordinateResolver] ISP interface). EditorInputLayer 가 의존.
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
 val viewportCalculator: ViewportCalculator,
 val inputCoordinateResolver: InputCoordinateResolver
)
