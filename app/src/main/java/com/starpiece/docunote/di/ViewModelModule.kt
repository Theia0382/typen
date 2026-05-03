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
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.image.ImageEngineImpl
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.ShapeEngineImpl
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.image.rendering.ImageRenderer
import com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.presentation.rendering.BackgroundRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.TextRenderer
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.FormattingViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.application.viewmodel.RenderingViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.TextInputViewModel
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
 *   ├── LayoutEngine ← (ITextMeasurement, DPI, ILineBreaker)  // DOCUNOTE-149 Stage 2 D6
 *   ├── PositionCalculator ← (Document, screenDensity, ITextMeasurement, Logger)
 *   ├── CursorManager
 *   ├── DocumentRepository (from DataModule)
 *   ├── StrokeEngine ← (Document)
 *   ├── ShapeEngine ← (Document) [DOCUNOTE-21 Stage 8]
 *   ├── SelectionManager ← (TextEditorEngine, LayoutEngine, Logger)
 *   ├── DocumentManager ← (TextEditorEngine, DocumentRepository, LayoutEngine)
 *   ├── CursorViewModel ← (TextEditorEngine, CursorManager, PositionCalculator)
 *   ├── TextInputViewModel ← (TextEditorEngine, LayoutEngine)
 *   ├── FormattingViewModel ← (TextEditorEngine, SelectionManager, LayoutEngine) [DOCUNOTE-115 bugfix]
 *   └── ParagraphViewModel ← (TextEditorEngine, LayoutEngine, SelectionManager)
 *
 * RenderingViewModel
 *   ├── RenderingPipeline
 *   └── StrokeEngine
 *
 * ShapeViewModel [DOCUNOTE-21 Stage 8]
 *   ├── ShapeEngine
 *   └── TextEditorEngine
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
     * FontResolver (Singleton, DOCUNOTE-142 Stage 3)
     *
     * 앱 내장 폰트 (NotoSansKR / NotoSerifKR / NotoSansMono) 를 로드하여
     * Domain `FontFamily` × bold → Android `Typeface` 로 매핑합니다.
     *
     * Singleton 채택 근거:
     * - stateless (lazy fields read-only)
     * - 내부 `AndroidFontFamily` 인스턴스는 lazy 1회 빌드 (mmap 영역 공유)
     * - 모든 PaintPool 가 동일 FontResolver 를 공유하면 Typeface fallback chain 일관성 보장
     *
     * @see com.starpiece.docunote.presentation.layout.FontResolver
     */
    single<FontResolver> {
        FontResolver(androidContext().assets)
    }

    /**
     * PaintPool Factory
     *
     * DPI를 기반으로 Paint 객체들을 관리합니다.
     * Document와 독립적이지만, 매번 새로 생성해야 합니다.
     *
     * DOCUNOTE-142 Stage 3: FontResolver 의존성 주입
     * - 모든 Typeface 로딩이 FontResolver 를 통해 일원화
     * - 앱 내장 폰트 + fallback chain 적용된 Typeface 획득
     *
     * @param dpi DPI 값 (screenDensity * 160)
     */
    factory { (dpi: Float) ->
        PaintPool(dpi, get<FontResolver>())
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
     * DOCUNOTE-115 Stage 1: layoutEngine 파라미터 추가 (SSoT)
     *
     * @param document Document 인스턴스
     * @param screenDensity 화면 밀도
     * @param textMeasurement 텍스트 측정기
     * @param layoutEngine LayoutEngine 인스턴스
     */
    factory<PositionCalculator> { (document: Document, screenDensity: Float, textMeasurement: AndroidTextMeasurement, layoutEngine: LayoutEngine) ->
        PositionCalculatorImpl(
            document = document,
            screenDensity = screenDensity,
            textMeasurement = textMeasurement,
            logger = get(),  // Logger from DomainModule
            layoutEngine = layoutEngine
        )
    }

    /**
     * AndroidLineBreaker Factory
     *
     * Paint.breakText() 기반 줄 바꿈 계산을 담당합니다.
     * ILineBreaker 인터페이스의 구현체입니다.
     *
     * DOCUNOTE-115 Stage 8: DI 등록 추가
     *
     * @param textMeasurement ITextMeasurement 인스턴스
     * @param paintPool PaintPool 인스턴스
     */
    factory<ILineBreaker> { (textMeasurement: AndroidTextMeasurement, paintPool: PaintPool) ->
        AndroidLineBreaker(textMeasurement, paintPool)
    }

    /**
     * LayoutEngine Factory
     *
     * 레이아웃 계산을 담당합니다.
     *
     * DOCUNOTE-115 Stage 8: lineBreaker 파라미터 추가
     * DOCUNOTE-149 Stage 2 (D6): TextRenderer → ITextMeasurement (Domain Layer DIP 강화)
     *
     * @param textMeasurement ITextMeasurement 인스턴스 (Domain interface)
     * @param densityDpi DPI 값
     * @param lineBreaker ILineBreaker 인스턴스
     */
    factory<LayoutEngine> { (textMeasurement: ITextMeasurement, densityDpi: Float, lineBreaker: ILineBreaker) ->
        // DOCUNOTE-152 Iter 2 Stage 6 (DI factory 정합):
        // LayoutEngineImpl v2 의 정확 시그니처 = (textMeasurement, lineBreaker, defaultDpi, cacheConfig).
        // Iter 1/v1 의 (textMeasurement, densityDpi, lineBreaker) 순서가 v2 에서 변경됨.
        // cacheConfig 는 spec v0.3 §13.2 default (Tier 1: 2,000 / Tier 2: 200 정보적 / Tier 3: 500).
        LayoutEngineImpl(
            textMeasurement = textMeasurement,
            lineBreaker = lineBreaker,
            defaultDpi = densityDpi
        )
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
    factory<TextEditorEngine> { (document: Document, positionCalculator: PositionCalculator, layoutEngine: LayoutEngine) ->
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
    factory<StrokeEngine> { (document: Document) ->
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
    factory<SelectionManager> { (textEditorEngine: TextEditorEngine, layoutEngine: LayoutEngine) ->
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
     * ShapeEngine Factory (DOCUNOTE-21 Stage 8)
     *
     * 도형 CRUD 엔진입니다.
     * Document를 순회하여 ShapeElement를 관리합니다.
     * 패턴 참조: StrokeEngine Factory
     *
     * @param document Document 인스턴스
     */
    factory<ShapeEngine> { (document: Document) ->
        ShapeEngineImpl(document)
    }

    /**
     * ShapeRenderer Factory (DOCUNOTE-21 Stage 8)
     *
     * 도형 렌더링을 담당합니다.
     * RenderingPipeline에서 완성된 도형 렌더링,
     * Compose ShapeLayer에서 실시간 프리뷰 렌더링에 사용됩니다.
     * 패턴 참조: HandwritingRenderer Factory
     *
     * @param dpi DPI 값
     */
    factory { (dpi: Float) ->
        ShapeRenderer(dpi)
    }

    /**
     * ImageEngine Factory (DOCUNOTE-22 Stage 4)
     *
     * 이미지 CRUD 엔진입니다.
     * Document를 순회하여 ImageElement를 관리합니다.
     * 패턴 참조: ShapeEngine Factory
     *
     * @param document Document 인스턴스
     */
    factory<ImageEngine> { (document: Document) ->
        ImageEngineImpl(document)
    }

    /**
     * ImageBitmapCache Singleton (DOCUNOTE-22 Stage 4)
     *
     * Base64 -> Bitmap 디코딩 + LRU 캐시입니다.
     * 모든 ImageRenderer가 동일한 캐시 인스턴스를 공유합니다.
     * Document 변경 시에도 캐시된 Bitmap을 재활용할 수 있습니다.
     */
    single {
        ImageBitmapCache()
    }

    /**
     * ImageRenderer Factory (DOCUNOTE-22 Stage 4)
     *
     * 이미지 렌더링을 담당합니다.
     * RenderingPipeline에서 완성된 이미지 렌더링에 사용됩니다.
     * 패턴 참조: ShapeRenderer Factory
     *
     * @param imageBitmapCache ImageBitmapCache 인스턴스
     * @param dpi DPI 값
     */
    factory { (imageBitmapCache: ImageBitmapCache, dpi: Float) ->
        ImageRenderer(imageBitmapCache, dpi)
    }

    /**
     * RenderingPipeline Factory
     *
     * 렌더링 파이프라인입니다.
     * DOCUNOTE-21 Stage 8: shapeRenderer 파라미터 추가
     * DOCUNOTE-22 Stage 4: imageRenderer 파라미터 추가
     * DOCUNOTE-115 Stage 8: lineBreaker 파라미터 추가 (DI 완성)
     *
     * @param positionCalculator PositionCalculator 인스턴스
     * @param textRenderer TextRenderer 인스턴스
     * @param handwritingRenderer HandwritingRenderer 인스턴스
     * @param paintPool PaintPool 인스턴스 (DOCUNOTE-41 Stage 6)
     * @param shapeRenderer ShapeRenderer 인스턴스 (DOCUNOTE-21 Stage 8)
     * @param imageRenderer ImageRenderer 인스턴스 (DOCUNOTE-22 Stage 4)
     * @param layoutEngine LayoutEngine 인스턴스 (DOCUNOTE-115 Stage 5)
     * @param lineBreaker ILineBreaker 인스턴스 (DOCUNOTE-115 Stage 8)
     */
    factory { params ->
        // Koin ParametersHolder는 destructuring을 component1~component5까지만 지원합니다.
        // 8개 파라미터를 넘기기 위해 인덱스 접근 방식을 사용합니다.
        val positionCalculator: PositionCalculator = params[0]
        val textRenderer: TextRenderer = params[1]
        val handwritingRenderer: HandwritingRenderer = params[2]
        val paintPool: PaintPool = params[3]
        val shapeRenderer: ShapeRenderer = params[4]
        val imageRenderer: ImageRenderer = params[5]
        val layoutEngine: LayoutEngine = params[6]
        val lineBreaker: ILineBreaker = params[7]

        val backgroundRenderer = BackgroundRenderer(positionCalculator)

        RenderingPipeline(
            positionCalculator = positionCalculator,
            textRenderer = textRenderer,
            handwritingRenderer = handwritingRenderer,
            paintPool = paintPool,  // DOCUNOTE-41: SelectionRenderer용 PaintPool 주입
            shapeRenderer = shapeRenderer,  // DOCUNOTE-21: 도형 렌더러 주입
            imageRenderer = imageRenderer,  // DOCUNOTE-22: 이미지 렌더러 주입
            backgroundRenderer = backgroundRenderer,  // DOCUNOTE-115: 다중 페이지 배경 렌더링
            layoutEngine = layoutEngine,  // DOCUNOTE-115: 다중 줄 렌더링용
            lineBreaker = lineBreaker  // DOCUNOTE-115 Stage 8: composingText 재계산용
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
     * TextInputViewModel Factory (DOCUNOTE-92 Stage 4)
     *
     * 텍스트 입력 ViewModel입니다.
     *
     * CursorViewModel 의존성이 추가되었습니다.
     * TextInputViewModel에서 텍스트 변경 후 커서 상태를 동기화합니다.
     *
     * @param textEditorEngine TextEditorEngine 인스턴스
     * @param layoutEngine LayoutEngine 인스턴스
     * @param cursorViewModel CursorViewModel 인스턴스
     */
    factory { (textEditorEngine: TextEditorEngine, layoutEngine: LayoutEngine, cursorViewModel: CursorViewModel) ->
        TextInputViewModel(
            textEditorEngine = textEditorEngine,
            layoutEngine = layoutEngine,
            cursorViewModel = cursorViewModel
        )
    }

    /**
     * FormattingViewModel Factory
     *
     * 서식 관리 ViewModel입니다.
     *
     * DOCUNOTE-115 bugfix: layoutEngine 의존성 추가
     * 서식 변경 후 레이아웃 재계산을 위해 LayoutEngine이 필요합니다.
     *
     * @param textEditorEngine TextEditorEngine 인스턴스
     * @param selectionManager SelectionManager 인스턴스
     * @param layoutEngine LayoutEngine 인스턴스
     */
    factory { (textEditorEngine: TextEditorEngine, selectionManager: SelectionManager, layoutEngine: LayoutEngine) ->
        FormattingViewModel(
            textEditorEngine = textEditorEngine,
            selectionManager = selectionManager,
            layoutEngine = layoutEngine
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
            onDocumentChanged = onDocumentChanged,
            fileManager = get(),  // DOCUNOTE-125: FileManager from DataModule (path Atomic Write)
            // DOCUNOTE-149 Stage 10 (D4 + UDQ-3): serializer / safFileBridge 인자 제거
            // — SAF Save/Load Deprecated 메서드 제거에 따른 dead 의존 정리
            dnoteSerializer = get<DnoteDocumentSerializer>()  // DOCUNOTE-138: displayName overload 호출용
        )
    }

    // ========================================
    // EditorDependencies + DocumentManager (Editor Scope, DOCUNOTE-133)
    // ========================================

    /**
     * EditorDependencies / DocumentManager Editor Scope (DOCUNOTE-133)
     *
     * Editor destination 라이프사이클에 묶이는 scoped 인스턴스를 정의합니다.
     *
     * # 도입 배경 (DOCUNOTE-133)
     *
     * 다중 문서 패러다임 도입에 따라, EditorDependencies가 단일 Document에 묶여 있던
     * 기존 factory 정의를 Koin custom scope로 이전합니다. NavGraph의 `editor/{itemId}`
     * destination 진입 시 새 scope가 생성되며, popBackStack 시 EditorScreenHost의
     * `DisposableEffect.onDispose`에서 명시적으로 close됩니다.
     *
     * # scoped vs factory 정책 (Planning §4.1)
     *
     * - **scoped**: EditorDependencies, DocumentManager — scope close에 묶이는 SSoT
     * - **factory (변경 없음)**: 12개 하위 의존성 (PaintPool, TextRenderer, ...) —
     *   scope 내부에서 한 번씩 호출되어 scoped EditorDependencies가 캡슐화하므로
     *   결과적으로 EditorDependencies와 운명을 같이함 (ImageBitmapCache는 single 유지)
     *
     * # 6 ViewModel 정책
     *
     * 6 ViewModel은 NavBackStackEntry의 ViewModelStoreOwner가 자동 onCleared() 처리
     * (Compose Navigation 기본 동작). 본 이슈에서는 변경 없이 모듈 최상위에 그대로 유지.
     */
    scope(EDITOR_SCOPE_QUALIFIER) {

        /**
         * EditorDependencies (scoped, DOCUNOTE-133)
         *
         * Document를 parametersOf로 전달받아 12개 의존성 그래프를 구축합니다.
         * scope close 시 EditorDependencies 참조가 끊어지면 12개 객체도 GC 대상이 됩니다.
         *
         * @param document Document 인스턴스
         */
        scoped { (document: Document) ->
            val context = androidContext()
            val screenDensity = context.resources.displayMetrics.density
            // DOCUNOTE-146 Stage 7: DpiConstants.densityToDpi SSoT 위임
            val dpi = DpiConstants.densityToDpi(screenDensity)
            val densityDpi = context.resources.displayMetrics.densityDpi.toFloat()

            // 의존성 생성 (명확한 순서)
            // DOCUNOTE-115 Stage 1: layoutEngine을 positionCalculator보다 먼저 생성
            // PositionCalculatorImpl이 LayoutEngine을 SSoT로 사용하기 위해 주입 순서 변경
            // DOCUNOTE-115 Stage 8: AndroidLineBreaker DI 완성
            val paintPool: PaintPool = get { parametersOf(dpi) }
            val textMeasurement: AndroidTextMeasurement = get { parametersOf(paintPool) }
            val textRenderer: TextRenderer = get { parametersOf(dpi, paintPool) }
            val lineBreaker: ILineBreaker = get { parametersOf(textMeasurement, paintPool) }
            // DOCUNOTE-149 Stage 2 (D6): textRenderer → textMeasurement (Domain Layer DIP 강화)
            val layoutEngine: LayoutEngine = get { parametersOf(textMeasurement, densityDpi, lineBreaker) }
            val positionCalculator: PositionCalculator = get { parametersOf(document, screenDensity, textMeasurement, layoutEngine) }
            val textEditorEngine: TextEditorEngine = get { parametersOf(document, positionCalculator, layoutEngine) }
            val strokeEngine: StrokeEngine = get { parametersOf(document) }
            val shapeEngine: ShapeEngine = get { parametersOf(document) }  // DOCUNOTE-21 Stage 8: 도형 엔진
            val imageEngine: ImageEngine = get { parametersOf(document) }  // DOCUNOTE-22 Stage 4: 이미지 엔진
            val selectionManager: SelectionManager = get { parametersOf(textEditorEngine, layoutEngine) }
            val cursorManager: CursorManager = get()
            val handwritingRenderer: HandwritingRenderer = get { parametersOf(dpi) }
            val shapeRenderer: ShapeRenderer = get { parametersOf(dpi) }  // DOCUNOTE-21 Stage 8: 도형 렌더러
            val imageBitmapCache: ImageBitmapCache = get()  // DOCUNOTE-22 Stage 4: Bitmap 캐시 (singleton)
            val imageRenderer: ImageRenderer = get { parametersOf(imageBitmapCache, dpi) }  // DOCUNOTE-22 Stage 4: 이미지 렌더러
            val renderingPipeline: RenderingPipeline = get { parametersOf(positionCalculator, textRenderer, handwritingRenderer, paintPool, shapeRenderer, imageRenderer, layoutEngine, lineBreaker) }  // DOCUNOTE-115 Stage 8: lineBreaker 추가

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
                shapeEngine = shapeEngine,
                imageEngine = imageEngine,
                selectionManager = selectionManager,
                cursorManager = cursorManager,
                handwritingRenderer = handwritingRenderer,
                shapeRenderer = shapeRenderer,
                imageRenderer = imageRenderer,
                renderingPipeline = renderingPipeline
            )
        }

        /**
         * DocumentManager (scoped, DOCUNOTE-133)
         *
         * EditorDependencies와 동일 라이프사이클을 공유합니다.
         * 콜백을 받아야 하므로 parametersOf로 deps + onDocumentChanged 함께 전달.
         *
         * @param deps EditorDependencies 인스턴스
         * @param onDocumentChanged 문서 변경 콜백
         */
        scoped { (deps: EditorDependencies, onDocumentChanged: (Document) -> Unit) ->
            DocumentManager(
                textEditorEngine = deps.textEditorEngine,
                documentRepository = get(),  // DocumentRepository from DataModule (singleton)
                layoutEngine = deps.layoutEngine,
                onDocumentChanged = onDocumentChanged,
                fileManager = get(),  // DOCUNOTE-125: FileManager from DataModule (path Atomic Write)
                // DOCUNOTE-149 Stage 10 (D4 + UDQ-3): serializer / safFileBridge 인자 제거
                // — SAF Save/Load Deprecated 메서드 제거에 따른 dead 의존 정리
                dnoteSerializer = get<DnoteDocumentSerializer>()  // DOCUNOTE-138: displayName overload 호출용
            )
        }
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
     * TextInputViewModel (viewModel scope, EditorDependencies 기반, DOCUNOTE-92 Stage 4)
     *
     * CursorViewModel 의존성이 추가되었습니다.
     * TextInputViewModel에서 텍스트 변경 후 커서 상태를 동기화합니다.
     */
    viewModel { (deps: EditorDependencies, cursorViewModel: CursorViewModel) ->
        TextInputViewModel(
            textEditorEngine = deps.textEditorEngine,
            layoutEngine = deps.layoutEngine,
            cursorViewModel = cursorViewModel
        )
    }

    /**
     * FormattingViewModel (viewModel scope, EditorDependencies 기반)
     *
     * DOCUNOTE-115 bugfix: layoutEngine 의존성 추가
     */
    viewModel { (deps: EditorDependencies) ->
        FormattingViewModel(
            textEditorEngine = deps.textEditorEngine,
            selectionManager = deps.selectionManager,
            layoutEngine = deps.layoutEngine
        )
    }

    /**
     * ParagraphViewModel (viewModel scope, EditorDependencies 기반, DOCUNOTE-92 Stage 7)
     *
     * DOCUNOTE-92 Stage 7: CursorViewModel 의존성 추가
     * pasteAtSelection()에서 붙여넣기 후 커서 동기화를 수행합니다.
     */
    viewModel { (deps: EditorDependencies, cursorViewModel: CursorViewModel) ->
        ParagraphViewModel(
            textEditorEngine = deps.textEditorEngine,
            layoutEngine = deps.layoutEngine,
            selectionManager = deps.selectionManager,
            cursorViewModel = cursorViewModel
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
     * ShapeViewModel (viewModel scope, EditorDependencies 기반) (DOCUNOTE-21 Stage 8)
     *
     * 도형 모드 상태 머신, 실시간 프리뷰, 도형 CRUD를 관리합니다.
     * ShapeEngine 인터페이스에 의존하며, TextEditorEngine에서 현재 Paragraph를 접근합니다.
     */
    viewModel { (deps: EditorDependencies) ->
        ShapeViewModel(
            shapeEngine = deps.shapeEngine,
            textEditorEngine = deps.textEditorEngine
        )
    }

    /**
     * ImageViewModel (viewModel scope, EditorDependencies 기반) (DOCUNOTE-22 Stage 5)
     *
     * 이미지 모드 상태 머신, SAF 이미지 삽입, 이미지 CRUD를 관리합니다.
     * ImageEngine 인터페이스에 의존하며, TextEditorEngine에서 현재 Paragraph를 접근합니다.
     * ContentResolver와 DPI는 Android Context에서 조회합니다.
     */
    viewModel { (deps: EditorDependencies) ->
        val context = androidContext()
        ImageViewModel(
            imageEngine = deps.imageEngine,
            textEditorEngine = deps.textEditorEngine,
            contentResolver = context.contentResolver,
            // DOCUNOTE-146 Stage 7: DpiConstants.densityToDpi SSoT 위임
            dpi = DpiConstants.densityToDpi(context.resources.displayMetrics.density)
        )
    }

    // DocumentManager (EditorDependencies 기반) factory는 DOCUNOTE-133에서
    // scope(EDITOR_SCOPE_QUALIFIER) 블록 내부의 scoped 정의로 이전되었습니다.
    // (Editor destination 라이프사이클 일치를 위해)

}
