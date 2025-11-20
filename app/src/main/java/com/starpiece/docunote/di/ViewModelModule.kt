package com.starpiece.docunote.di

import android.content.Context
import android.view.View
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.editor.CursorManager
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.editor.SelectionManagerImpl
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.TextEditorEngineImpl
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.StrokeEngineImpl
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.manager.DocumentManager
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.TextRenderer
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.FormattingViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module

/**
 * ViewModel Layer 의존성 모듈 (DOCUNOTE-73 Phase 2 Stage 4)
 *
 * Presentation Layer의 ViewModel들을 Koin DI로 정의합니다.
 *
 * Clean Architecture 준수:
 * - Domain Layer 인터페이스를 의존성으로 주입
 * - Document 의존 컴포넌트는 Factory 패턴으로 제공
 * - ViewModel은 viewModel() DSL로 정의
 *
 * 의존성 그래프:
 * ```
 * EditorViewModel
 *   ├── TextEditorEngine ← (Document, PositionCalculator, LayoutEngine, Logger)
 *   ├── RenderingPipeline ← (PositionCalculator, TextRenderer, HandwritingRenderer)
 *   ├── LayoutEngine ← (TextRenderer, DPI)
 *   ├── PositionCalculator ← (Document, screenDensity, ITextMeasurement, Logger)
 *   ├── CursorManager
 *   ├── DocumentRepository (from DataModule)
 *   ├── StrokeEngine ← (Document)
 *   ├── SelectionManager ← (TextEditorEngine, LayoutEngine, Logger)
 *   ├── DocumentManager ← (TextEditorEngine, DocumentRepository, LayoutEngine)
 *   ├── CursorViewModel ← (TextEditorEngine, CursorManager, PositionCalculator)
 *   ├── TextInputViewModel ← (TextEditorEngine, LayoutEngine)
 *   ├── FormattingViewModel ← (TextEditorEngine, SelectionManager)
 *   └── ParagraphViewModel ← (TextEditorEngine, LayoutEngine, SelectionManager)
 *
 * RenderingViewModel
 *   ├── RenderingPipeline
 *   └── StrokeEngine
 * ```
 *
 * 사용 예시:
 * ```kotlin
 * // Activity에서 ViewModel 주입
 * class EditorActivity : ComponentActivity() {
 *     private val editorViewModel: EditorViewModel by viewModel {
 *         parametersOf(Document.createEmpty(), placeholderView)
 *     }
 * }
 * ```
 */
val viewModelModule = module {

    // ========================================
    // Factory Definitions (Document-dependent)
    // ========================================

    /**
     * PaintPool Factory
     *
     * DPI를 기반으로 Paint 객체들을 관리합니다.
     * Document와 독립적이지만, 매번 새로 생성해야 합니다.
     *
     * @param dpi DPI 값 (screenDensity * 160)
     */
    factory { (dpi: Float) ->
        PaintPool(dpi)
    }

    /**
     * TextRenderer Factory
     *
     * 텍스트 렌더링을 담당합니다.
     *
     * @param dpi DPI 값
     * @param paintPool PaintPool 인스턴스
     */
    factory { (dpi: Float, paintPool: PaintPool) ->
        TextRenderer(dpi, paintPool)
    }

    /**
     * AndroidTextMeasurement Factory
     *
     * 텍스트 측정을 담당합니다.
     *
     * @param paintPool PaintPool 인스턴스
     */
    factory { (paintPool: PaintPool) ->
        AndroidTextMeasurement(paintPool)
    }

    /**
     * PositionCalculator Factory
     *
     * 좌표 변환 및 HitTest를 담당합니다.
     *
     * @param document Document 인스턴스
     * @param screenDensity 화면 밀도
     * @param textMeasurement 텍스트 측정기
     */
    factory { (document: Document, screenDensity: Float, textMeasurement: AndroidTextMeasurement) ->
        PositionCalculatorImpl(
            document = document,
            screenDensity = screenDensity,
            textMeasurement = textMeasurement,
            logger = get()  // Logger from DomainModule
        )
    }

    /**
     * LayoutEngine Factory
     *
     * 레이아웃 계산을 담당합니다.
     *
     * @param textRenderer TextRenderer 인스턴스
     * @param densityDpi DPI 값
     */
    factory { (textRenderer: TextRenderer, densityDpi: Float) ->
        LayoutEngineImpl(textRenderer, densityDpi)
    }

    /**
     * TextEditorEngine Factory
     *
     * 텍스트 편집 엔진입니다.
     *
     * @param document Document 인스턴스
     * @param positionCalculator PositionCalculator 인스턴스
     * @param layoutEngine LayoutEngine 인스턴스
     */
    factory { (document: Document, positionCalculator: PositionCalculator, layoutEngine: LayoutEngine) ->
        TextEditorEngineImpl(
            document = document,
            positionCalculator = positionCalculator,
            layoutEngine = layoutEngine,
            logger = get()  // Logger from DomainModule
        )
    }

    /**
     * StrokeEngine Factory
     *
     * 손글씨 스트로크 엔진입니다.
     *
     * @param document Document 인스턴스
     */
    factory { (document: Document) ->
        StrokeEngineImpl(document)
    }

    /**
     * SelectionManager Factory
     *
     * 선택 영역을 관리합니다.
     *
     * @param textEditorEngine TextEditorEngine 인스턴스
     * @param layoutEngine LayoutEngine 인스턴스
     */
    factory { (textEditorEngine: TextEditorEngine, layoutEngine: LayoutEngine) ->
        SelectionManagerImpl(
            textEditorEngine = textEditorEngine,
            layoutEngine = layoutEngine,
            logger = get()  // Logger from DomainModule
        )
    }

    /**
     * HandwritingRenderer Factory
     *
     * 손글씨 렌더링을 담당합니다.
     *
     * @param dpi DPI 값
     */
    factory { (dpi: Float) ->
        HandwritingRenderer(dpi)
    }

    /**
     * RenderingPipeline Factory
     *
     * 렌더링 파이프라인입니다.
     *
     * @param positionCalculator PositionCalculator 인스턴스
     * @param textRenderer TextRenderer 인스턴스
     * @param handwritingRenderer HandwritingRenderer 인스턴스
     */
    factory { (positionCalculator: PositionCalculator, textRenderer: TextRenderer, handwritingRenderer: HandwritingRenderer) ->
        RenderingPipeline(
            positionCalculator = positionCalculator,
            textRenderer = textRenderer,
            handwritingRenderer = handwritingRenderer
        )
    }

    // ========================================
    // Specialized ViewModel Factories
    // ========================================

    /**
     * CursorViewModel Factory
     *
     * 커서 관리 ViewModel입니다.
     *
     * @param textEditorEngine TextEditorEngine 인스턴스
     * @param cursorManager CursorManager 인스턴스
     * @param positionCalculator PositionCalculator 인스턴스
     */
    factory { (textEditorEngine: TextEditorEngine, cursorManager: CursorManager, positionCalculator: PositionCalculator) ->
        CursorViewModel(
            textEditorEngine = textEditorEngine,
            cursorManager = cursorManager,
            positionCalculator = positionCalculator
        )
    }

    /**
     * TextInputViewModel Factory
     *
     * 텍스트 입력 ViewModel입니다.
     *
     * @param textEditorEngine TextEditorEngine 인스턴스
     * @param layoutEngine LayoutEngine 인스턴스
     */
    factory { (textEditorEngine: TextEditorEngine, layoutEngine: LayoutEngine) ->
        TextInputViewModel(
            textEditorEngine = textEditorEngine,
            layoutEngine = layoutEngine
        )
    }

    /**
     * FormattingViewModel Factory
     *
     * 서식 관리 ViewModel입니다.
     *
     * @param textEditorEngine TextEditorEngine 인스턴스
     * @param selectionManager SelectionManager 인스턴스
     */
    factory { (textEditorEngine: TextEditorEngine, selectionManager: SelectionManager) ->
        FormattingViewModel(
            textEditorEngine = textEditorEngine,
            selectionManager = selectionManager
        )
    }

    /**
     * ParagraphViewModel Factory
     *
     * 단락 관리 ViewModel입니다.
     *
     * @param textEditorEngine TextEditorEngine 인스턴스
     * @param layoutEngine LayoutEngine 인스턴스
     * @param selectionManager SelectionManager 인스턴스
     */
    factory { (textEditorEngine: TextEditorEngine, layoutEngine: LayoutEngine, selectionManager: SelectionManager) ->
        ParagraphViewModel(
            textEditorEngine = textEditorEngine,
            layoutEngine = layoutEngine,
            selectionManager = selectionManager
        )
    }

    /**
     * DocumentManager Factory
     *
     * 문서 I/O 관리자입니다.
     *
     * @param textEditorEngine TextEditorEngine 인스턴스
     * @param layoutEngine LayoutEngine 인스턴스
     * @param onDocumentChanged 문서 변경 콜백
     */
    factory { (textEditorEngine: TextEditorEngine, layoutEngine: LayoutEngine, onDocumentChanged: (Document) -> Unit) ->
        DocumentManager(
            textEditorEngine = textEditorEngine,
            documentRepository = get(),  // DocumentRepository from DataModule
            layoutEngine = layoutEngine,
            onDocumentChanged = onDocumentChanged
        )
    }

    // ========================================
    // EditorDependencies Factory (DOCUNOTE-74 Stage 7)
    // ========================================

    /**
     * EditorDependencies Factory
     *
     * 모든 Editor ViewModel이 공유하는 의존성을 한 번에 생성합니다.
     * Document를 parametersOf로 전달받아 의존성 그래프를 구축합니다.
     *
     * 사용 예시:
     * ```kotlin
     * val editorDeps = get<EditorDependencies> { parametersOf(document) }
     * ```
     *
     * @param document Document 인스턴스
     */
    factory { (document: Document) ->
        val context = androidContext()
        val screenDensity = context.resources.displayMetrics.density
        val dpi = screenDensity * 160f
        val densityDpi = context.resources.displayMetrics.densityDpi.toFloat()

        // 의존성 생성 (명확한 순서)
        val paintPool: PaintPool = get { parametersOf(dpi) }
        val textMeasurement: AndroidTextMeasurement = get { parametersOf(paintPool) }
        val textRenderer: TextRenderer = get { parametersOf(dpi, paintPool) }
        val positionCalculator: PositionCalculator = get { parametersOf(document, screenDensity, textMeasurement) }
        val layoutEngine: LayoutEngine = get { parametersOf(textRenderer, densityDpi) }
        val textEditorEngine: TextEditorEngine = get { parametersOf(document, positionCalculator, layoutEngine) }
        val strokeEngine: StrokeEngine = get { parametersOf(document) }
        val selectionManager: SelectionManager = get { parametersOf(textEditorEngine, layoutEngine) }
        val cursorManager: CursorManager = get()
        val handwritingRenderer: HandwritingRenderer = get { parametersOf(dpi) }
        val renderingPipeline: RenderingPipeline = get { parametersOf(positionCalculator, textRenderer, handwritingRenderer) }

        // 초기 레이아웃 계산
        layoutEngine.calculateLayout(document)

        EditorDependencies(
            document = document,
            paintPool = paintPool,
            textMeasurement = textMeasurement,
            textRenderer = textRenderer,
            positionCalculator = positionCalculator,
            layoutEngine = layoutEngine,
            textEditorEngine = textEditorEngine,
            strokeEngine = strokeEngine,
            selectionManager = selectionManager,
            cursorManager = cursorManager,
            handwritingRenderer = handwritingRenderer,
            renderingPipeline = renderingPipeline
        )
    }

    // ========================================
    // Independent ViewModel Definitions (DOCUNOTE-74 Stage 7)
    // ========================================

    /**
     * CursorViewModel (viewModel scope, EditorDependencies 기반)
     *
     * EditorDependencies를 parametersOf로 받아 생성합니다.
     */
    viewModel { (deps: EditorDependencies) ->
        CursorViewModel(
            textEditorEngine = deps.textEditorEngine,
            cursorManager = deps.cursorManager,
            positionCalculator = deps.positionCalculator
        )
    }

    /**
     * TextInputViewModel (viewModel scope, EditorDependencies 기반)
     */
    viewModel { (deps: EditorDependencies) ->
        TextInputViewModel(
            textEditorEngine = deps.textEditorEngine,
            layoutEngine = deps.layoutEngine
        )
    }

    /**
     * FormattingViewModel (viewModel scope, EditorDependencies 기반)
     */
    viewModel { (deps: EditorDependencies) ->
        FormattingViewModel(
            textEditorEngine = deps.textEditorEngine,
            selectionManager = deps.selectionManager
        )
    }

    /**
     * ParagraphViewModel (viewModel scope, EditorDependencies 기반)
     */
    viewModel { (deps: EditorDependencies) ->
        ParagraphViewModel(
            textEditorEngine = deps.textEditorEngine,
            layoutEngine = deps.layoutEngine,
            selectionManager = deps.selectionManager
        )
    }

    /**
     * RenderingViewModel (viewModel scope, EditorDependencies 기반)
     */
    viewModel { (deps: EditorDependencies) ->
        RenderingViewModel(
            renderingPipeline = deps.renderingPipeline,
            strokeEngine = deps.strokeEngine
        )
    }

    /**
     * DocumentManager Factory (EditorDependencies 기반)
     *
     * DocumentManager는 콜백이 필요하므로 factory로 유지합니다.
     *
     * @param deps EditorDependencies 인스턴스
     * @param onDocumentChanged 문서 변경 콜백
     */
    factory { (deps: EditorDependencies, onDocumentChanged: (Document) -> Unit) ->
        DocumentManager(
            textEditorEngine = deps.textEditorEngine,
            documentRepository = get(),  // DocumentRepository from DataModule
            layoutEngine = deps.layoutEngine,
            onDocumentChanged = onDocumentChanged
        )
    }

    // ========================================
    // Legacy Main ViewModels (Stage 8에서 제거 예정)
    // ========================================

    /**
     * EditorViewModel (viewModel scope)
     *
     * 메인 Editor ViewModel입니다.
     * Document와 View를 parametersOf로 전달받습니다.
     *
     * 사용 예시:
     * ```kotlin
     * val editorViewModel: EditorViewModel by viewModel {
     *     parametersOf(document, placeholderView)
     * }
     * ```
     *
     * @param document Document 인스턴스
     * @param editorView Editor View (Context Menu anchor용)
     */
    viewModel { (document: Document, editorView: View) ->
        val context = androidContext()
        val screenDensity = context.resources.displayMetrics.density
        val dpi = screenDensity * 160f
        val densityDpi = context.resources.displayMetrics.densityDpi.toFloat()

        // 의존성 생성 (명확한 순서)
        val paintPool: PaintPool = get { org.koin.core.parameter.parametersOf(dpi) }
        val textMeasurement: AndroidTextMeasurement = get { org.koin.core.parameter.parametersOf(paintPool) }
        val textRenderer: TextRenderer = get { org.koin.core.parameter.parametersOf(dpi, paintPool) }
        val positionCalculator: PositionCalculator = get { org.koin.core.parameter.parametersOf(document, screenDensity, textMeasurement) }
        val layoutEngine: LayoutEngine = get { org.koin.core.parameter.parametersOf(textRenderer, densityDpi) }
        val textEditorEngine: TextEditorEngine = get { org.koin.core.parameter.parametersOf(document, positionCalculator, layoutEngine) }
        val strokeEngine: StrokeEngine = get { org.koin.core.parameter.parametersOf(document) }
        val selectionManager: SelectionManager = get { org.koin.core.parameter.parametersOf(textEditorEngine, layoutEngine) }

        // 렌더링 파이프라인 생성
        val handwritingRenderer: HandwritingRenderer = get { org.koin.core.parameter.parametersOf(dpi) }
        val renderingPipeline: RenderingPipeline = get { org.koin.core.parameter.parametersOf(positionCalculator, textRenderer, handwritingRenderer) }

        // 초기 레이아웃 계산
        layoutEngine.calculateLayout(document)

        // CursorManager
        val cursorManager: CursorManager = get()

        // DocumentManager 콜백 준비
        lateinit var viewModel: EditorViewModel
        var documentChangedCallback: (Document) -> Unit = { }

        // Specialized ViewModels 생성
        val documentManager: DocumentManager = get {
            org.koin.core.parameter.parametersOf(
                textEditorEngine,
                layoutEngine,
                { doc: Document -> documentChangedCallback(doc) }
            )
        }

        val cursorViewModel: CursorViewModel = get {
            org.koin.core.parameter.parametersOf(textEditorEngine, cursorManager, positionCalculator)
        }

        val textInputViewModel: TextInputViewModel = get {
            org.koin.core.parameter.parametersOf(textEditorEngine, layoutEngine)
        }

        val formattingViewModel: FormattingViewModel = get {
            org.koin.core.parameter.parametersOf(textEditorEngine, selectionManager)
        }

        val paragraphViewModel: ParagraphViewModel = get {
            org.koin.core.parameter.parametersOf(textEditorEngine, layoutEngine, selectionManager)
        }

        // EditorViewModel 생성
        viewModel = EditorViewModel(
            context = context,
            textEditorEngine = textEditorEngine,
            renderingPipeline = renderingPipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
            cursorManager = cursorManager,
            documentRepository = get(),  // DocumentRepository from DataModule
            strokeEngine = strokeEngine,
            inputHandlerManager = null,  // 나중에 setInputHandlerManager()로 설정
            selectionManager = selectionManager,
            _documentManager = documentManager,
            _cursorViewModel = cursorViewModel,
            _textInputViewModel = textInputViewModel,
            _formattingViewModel = formattingViewModel,
            _paragraphViewModel = paragraphViewModel
        )

        // DocumentManager 콜백 연결
        documentChangedCallback = { doc ->
            viewModel.updateDocument(doc)
        }

        viewModel
    }

    /**
     * RenderingViewModel (viewModel scope)
     *
     * 렌더링 코디네이션 ViewModel입니다.
     *
     * @param renderingPipeline RenderingPipeline 인스턴스
     * @param strokeEngine StrokeEngine 인스턴스
     */
    viewModel { (renderingPipeline: RenderingPipeline, strokeEngine: StrokeEngine) ->
        RenderingViewModel(
            renderingPipeline = renderingPipeline,
            strokeEngine = strokeEngine
        )
    }
}
