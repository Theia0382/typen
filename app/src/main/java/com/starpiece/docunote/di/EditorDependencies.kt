package com.starpiece.docunote.di

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.rendering.ImageRenderer
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.TextRenderer
import com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer

/**
 * Editor 모듈의 공유 의존성 (DOCUNOTE-74 Stage 7)
 *
 * 모든 Editor ViewModel이 공유하는 의존성을 캡슐화합니다.
 * Document 생성 시 한 번만 생성되어 모든 ViewModel에 전달됩니다.
 *
 * ## 설계 목적
 *
 * 1. **의존성 일관성**: 동일한 Engine 인스턴스를 모든 ViewModel에서 공유
 * 2. **초기화 순서 보장**: 의존성 그래프의 올바른 생성 순서 캡슐화
 * 3. **Koin 주입 단순화**: 각 ViewModel은 EditorDependencies만 받으면 됨
 * 4. **테스트 용이성**: Mock EditorDependencies로 전체 의존성 대체 가능
 *
 * ## 의존성 그래프
 *
 * ```
 * EditorDependencies (Document 기반)
 * ├── PaintPool ← (dpi)
 * ├── AndroidTextMeasurement ← (PaintPool)
 * ├── TextRenderer ← (dpi, PaintPool)
 * ├── PositionCalculator ← (Document, screenDensity, AndroidTextMeasurement)
 * ├── LayoutEngine ← (TextRenderer, densityDpi)
 * ├── TextEditorEngine ← (Document, PositionCalculator, LayoutEngine)
 * ├── StrokeEngine ← (Document)
 * ├── ShapeEngine ← (Document)
 * ├── ImageEngine ← (Document) [DOCUNOTE-22 Stage 4]
 * ├── SelectionManager ← (TextEditorEngine, LayoutEngine)
 * ├── CursorManager ← ()
 * ├── HandwritingRenderer ← (dpi)
 * ├── ShapeRenderer ← (dpi)
 * ├── ImageRenderer ← (ImageBitmapCache, dpi) [DOCUNOTE-22 Stage 4]
 * └── RenderingPipeline ← (PositionCalculator, TextRenderer, HandwritingRenderer, PaintPool, ShapeRenderer, ImageRenderer)
 * ```
 *
 * ## ViewModel별 의존성 매핑
 *
 * - **CursorViewModel**: textEditorEngine, cursorManager, positionCalculator
 * - **TextInputViewModel**: textEditorEngine, layoutEngine
 * - **FormattingViewModel**: textEditorEngine, selectionManager
 * - **ParagraphViewModel**: textEditorEngine, layoutEngine, selectionManager
 * - **RenderingViewModel**: renderingPipeline, strokeEngine
 * - **ShapeViewModel**: shapeEngine, textEditorEngine
 * - **DocumentManager**: textEditorEngine, layoutEngine, documentRepository(별도)
 *
 * ## 사용 예시
 *
 * ```kotlin
 * // ViewModelModule.kt
 * factory { (document: Document) ->
 *     // EditorDependencies 생성 로직
 *     EditorDependencies(...)
 * }
 *
 * viewModel { (deps: EditorDependencies) ->
 *     CursorViewModel(
 *         textEditorEngine = deps.textEditorEngine,
 *         cursorManager = deps.cursorManager,
 *         positionCalculator = deps.positionCalculator
 *     )
 * }
 *
 * // EditorActivity.kt
 * val editorDeps = get<EditorDependencies> { parametersOf(document) }
 * val cursorViewModel = getViewModel<CursorViewModel> { parametersOf(editorDeps) }
 * ```
 *
 * @property document 현재 편집 중인 Document
 * @property paintPool Paint 객체 풀 (DPI 기반)
 * @property textMeasurement 텍스트 측정기
 * @property textRenderer 텍스트 렌더러
 * @property positionCalculator 좌표 변환 및 HitTest
 * @property layoutEngine 레이아웃 계산기
 * @property textEditorEngine 텍스트 편집 엔진
 * @property strokeEngine 손글씨 스트로크 엔진
 * @property shapeEngine 도형 CRUD 엔진 (DOCUNOTE-21 Stage 8)
 * @property imageEngine 이미지 CRUD 엔진 (DOCUNOTE-22 Stage 4)
 * @property selectionManager 선택 영역 관리자
 * @property cursorManager 커서 관리자
 * @property handwritingRenderer 손글씨 렌더러
 * @property shapeRenderer 도형 렌더러 (DOCUNOTE-21 Stage 8)
 * @property imageRenderer 이미지 렌더러 (DOCUNOTE-22 Stage 4)
 * @property renderingPipeline 렌더링 파이프라인
 */
data class EditorDependencies(
    val document: Document,
    val paintPool: PaintPool,
    val textMeasurement: AndroidTextMeasurement,
    val textRenderer: TextRenderer,
    val positionCalculator: PositionCalculator,
    val layoutEngine: LayoutEngine,
    val textEditorEngine: TextEditorEngine,
    val strokeEngine: StrokeEngine,
    val shapeEngine: ShapeEngine,
    val imageEngine: ImageEngine,
    val selectionManager: SelectionManager,
    val cursorManager: CursorManager,
    val handwritingRenderer: HandwritingRenderer,
    val shapeRenderer: ShapeRenderer,
    val imageRenderer: ImageRenderer,
    val renderingPipeline: RenderingPipeline
)
