package com.starpiece.docunote.di

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.rendering.ImageRenderer
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.PaintPool
// DOCUNOTE-157 Stage 2 (UDQ-7 = A): 기존 구체 TextRenderer 는 신규 sub-renderer interface 와의
// 이름 충돌 해소를 위해 LegacyTextRenderer 로 임시 rename. Stage 6 영역에서 신규 impl 로 일괄 교체 후
// 폐기 예정.
// DOCUNOTE-157 Stage 3 (UDQ-7 = A): 기존 구체 RenderingPipeline 도 신규 [RenderingPipeline]
// interface (Spec §11.1) 와의 이름 충돌 해소를 위해 LegacyRenderingPipeline 으로 임시 rename.
import com.starpiece.docunote.presentation.rendering.LegacyRenderingPipeline
import com.starpiece.docunote.presentation.rendering.LegacyTextRenderer
import com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer

/**
 * Editor 모듈의 공유 의존성 (DOCUNOTE-74 Stage 7)
 *
 * 모든 Editor ViewModel이 공유하는 의존성을 캡슐화합니다.
 *
 * # DOCUNOTE-155 Stage 10 변경 (D8 = B 정합)
 *
 * v1 잔존 fields 가 폐기됨:
 * - `textEditorEngine: TextEditorEngine` — `domain/editor/TextEditorEngine.kt` 폐기
 * - `selectionManager: SelectionManager` — `domain/editor/SelectionManager.kt` 폐기
 * - `cursorManager: CursorManager` — `domain/editor/CursorManager.kt` 폐기
 *
 * 이들은 v2 [com.starpiece.docunote.domain.editor.EditorEngine] 가 흡수했으며,
 * v2 [com.starpiece.docunote.application.viewmodel.EditorViewModel] 은 EditorEngine 만
 * 의존합니다. EditorViewModel 은 [Document] / [LayoutEngine] 만 EditorDependencies 에서 받고
 * EditorEngine 인스턴스는 별도 factory 에서 받습니다 (ViewModelModule §EditorEngine factory).
 *
 * 다른 Layer (Handwriting / Image / Shape / Compose) 의 v1 ViewModel 호출자는 후속 issue
 * 영역에서 v2 마이그레이션 (DOCUNOTE-156 / 157 / 158).
 *
 * ## 설계 목적
 *
 * 1. **의존성 일관성**: 동일한 Engine 인스턴스를 모든 ViewModel에서 공유
 * 2. **초기화 순서 보장**: 의존성 그래프의 올바른 생성 순서 캡슐화
 * 3. **Koin 주입 단순화**: 각 ViewModel은 EditorDependencies만 받으면 됨
 *
 * ## 의존성 그래프 (v2)
 *
 * ```
 * EditorDependencies (Document 기반)
 * ├── PaintPool ← (dpi)
 * ├── AndroidTextMeasurement ← (PaintPool)
 * ├── LegacyTextRenderer ← (dpi, PaintPool)  // DOCUNOTE-157 Stage 2: 임시 rename (Stage 6 폐기 예정)
 * ├── PositionCalculator ← (Document, screenDensity, AndroidTextMeasurement)
 * ├── LayoutEngine ← (TextMeasurement, densityDpi, LineBreaker)
 * ├── StrokeEngine ← (Document)
 * ├── ShapeEngine ← (Document)
 * ├── ImageEngine ← (Document)
 * ├── HandwritingRenderer ← (dpi)
 * ├── ShapeRenderer ← (dpi)
 * ├── ImageRenderer ← (ImageBitmapCache, dpi)
 * └── LegacyRenderingPipeline ← (PositionCalculator, LegacyTextRenderer, HandwritingRenderer, ...)
 *      // DOCUNOTE-157 Stage 3: 임시 rename (Stage 6 폐기 예정 — 신규 RenderingPipeline interface 로 격상)
 * ```
 *
 * @property document 현재 편집 중인 Document
 * @property paintPool Paint 객체 풀 (DPI 기반)
 * @property textMeasurement 텍스트 측정기
 * @property textRenderer 텍스트 렌더러 (Legacy — DOCUNOTE-157 Stage 6 폐기 예정)
 * @property positionCalculator 좌표 변환 및 HitTest
 * @property layoutEngine 레이아웃 계산기
 * @property strokeEngine 손글씨 스트로크 엔진
 * @property shapeEngine 도형 CRUD 엔진
 * @property imageEngine 이미지 CRUD 엔진
 * @property handwritingRenderer 손글씨 렌더러
 * @property shapeRenderer 도형 렌더러
 * @property imageRenderer 이미지 렌더러
 * @property renderingPipeline 렌더링 파이프라인 (Legacy — DOCUNOTE-157 Stage 6 폐기 예정)
 */
data class EditorDependencies(
    val document: Document,
    val paintPool: PaintPool,
    val textMeasurement: AndroidTextMeasurement,
    val textRenderer: LegacyTextRenderer,
    val positionCalculator: PositionCalculator,
    val layoutEngine: LayoutEngine,
    val strokeEngine: StrokeEngine,
    val shapeEngine: ShapeEngine,
    val imageEngine: ImageEngine,
    val handwritingRenderer: HandwritingRenderer,
    val shapeRenderer: ShapeRenderer,
    val imageRenderer: ImageRenderer,
    val renderingPipeline: LegacyRenderingPipeline
)
