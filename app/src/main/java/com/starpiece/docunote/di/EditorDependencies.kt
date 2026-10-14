package com.starpiece.docunote.di

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.presentation.image.cache.ScreenOriginalBitmaps
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.rendering.ViewportCalculator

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
 * ├── PaintPool.measurement ← () // 정준 DPI 고정
 * ├── PaintPool.raster ← (dpi)
 * ├── AndroidTextMeasurement ← (measurementPaintPool)
 * ├── TextRendererImpl ← (rasterPaintPool) // [TextRenderer] interface 표준 구현
 * ├── PositionCalculator ← (screenDensity)
 * ├── LayoutEngine ← (TextMeasurement, LineBreaker, LayoutCacheConfig)
 * ├── ShapeEngine ← (Document)
 * ├── ImageEngine ← (Document)
 * ├── HandwritingRenderer ← (dpi) // [StrokeRenderer] interface
 * ├── ShapeRenderer ← (dpi)
 * ├── ImageRenderer ← (ImageBitmapCache, dpi)
 * └── RenderingPipeline ← (DefaultPageRenderer ← 5 sub-renderer)
 * ```
 *
 * @property document 이 scope 의 유일한 렌더·install 대상이며, scope 엔진 격자로 재-layout 된
 * 산출이다 ([LayoutEngine.layoutDocument] 산출 — 디스크 원본이 아니다).
 * @property measurementPaintPool 측정 전용 Paint 객체 풀 (정준 DPI 고정) — **가드 관측
 * 전용**이다. 렌더는 [rasterPaintPool] 경유만, 측정은 [textMeasurement] 경유만 허용한다 —
 * 이 필드에서 직접 Paint 를 꺼내 측정/래스터를 섞는 소비자를 붙이지 않는다.
 * @property rasterPaintPool 래스터 전용 Paint 객체 풀 (매체 DPI 기반) — **가드 관측 전용**
 * (위와 동일 원칙).
 * @property textMeasurement 텍스트 측정기 ([measurementPaintPool] 경유)
 * @property textRenderer 텍스트 렌더러 ([TextRendererImpl] — 표준 구현, [rasterPaintPool] 경유)
 * @property positionCalculator 좌표 변환
 * @property layoutEngine 레이아웃 계산기
 * @property shapeEngine 도형 CRUD 엔진
 * @property imageEngine 이미지 CRUD 엔진
 * @property handwritingRenderer 손글씨 렌더러 ([com.starpiece.docunote.presentation.rendering.StrokeRenderer])
 * @property shapeRenderer 도형 렌더러 ([ShapeRenderer])
 * @property imageRenderer 이미지 렌더러 ([ImageRenderer])
 * @property screenOriginalBitmaps 화면 원본 이미지 비트맵의 준비 신호 · 보존 범위 · 준비 대기 ([ScreenOriginalBitmaps]) —
 * [imageRenderer] 가 쓰는 이미지 비트맵 캐시와 같은 인스턴스. EditorCanvas 가 결선한다.
 * @property renderingPipeline [RenderingPipeline] interface — 매체 무관 단일 진입점
 * @property viewportCalculators 페이지 배열 축별 가시 영역 산출 + zoom/pan transform clamp +
 * content size 산출 책임 ([ViewportCalculator] ISP interface) — 축마다 하나. EditorCanvas 가
 * [viewportCalculatorFor] 로 현재 축의 것을 고른다.
 * @property inputCoordinateResolvers 페이지 배열 축별 content-pixel -> page-local EMU 변환 책임
 * ([InputCoordinateResolver] ISP interface) — 축마다 하나. 입력 계층이 [inputCoordinateResolverFor]
 * 로 현재 축의 것을 받는다.
 */
data class EditorDependencies(
 val document: Document,
 val measurementPaintPool: PaintPool,
 val rasterPaintPool: PaintPool,
 val textMeasurement: ITextMeasurement,
 val textRenderer: TextRendererImpl,
 val positionCalculator: PositionCalculator,
 val layoutEngine: LayoutEngine,
 val shapeEngine: ShapeEngine,
 val imageEngine: ImageEngine,
 val handwritingRenderer: HandwritingRenderer,
 val shapeRenderer: ShapeRenderer,
 val imageRenderer: ImageRenderer,
 val screenOriginalBitmaps: ScreenOriginalBitmaps,
 val renderingPipeline: RenderingPipeline,
 val viewportCalculators: Map<PageFlowAxis, ViewportCalculator>,
 val inputCoordinateResolvers: Map<PageFlowAxis, InputCoordinateResolver>
) {
 /** [axis] 의 [ViewportCalculator] — 모든 축이 등록되어 있다(없으면 결선 오류로 즉시 실패). */
 fun viewportCalculatorFor(axis: PageFlowAxis): ViewportCalculator = viewportCalculators.getValue(axis)

 /** [axis] 의 [InputCoordinateResolver] — 모든 축이 등록되어 있다(없으면 결선 오류로 즉시 실패). */
 fun inputCoordinateResolverFor(axis: PageFlowAxis): InputCoordinateResolver = inputCoordinateResolvers.getValue(axis)
}
