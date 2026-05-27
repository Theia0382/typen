package com.starpiece.docunote.di

import android.content.Context
import android.view.View
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.StrokeEngineImpl
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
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
import com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.logging.AndroidLogger
// DOCUNOTE-158 Stage 4 (D2 = A): top-level [DocumentManager] import 폐기.
//   v1 [DocumentManager] 클래스 자체가 [TextEditorEngine] 의존 dead code 로 일괄 제거됨
//   (Stage 10 의 D8 = B 결정 — DI 등록 폐기 후 본 Stage 에서 클래스 자체 폐기).
//   v2 .dnote save / load / saveToLibrary 흐름은 후속 issue 영역에서 EditorViewModel +
//   AutoSaveEffect 결선 으로 재설계.
// DOCUNOTE-157 Stage 7 (UDQ-7 = A 회복): Stage 6 LegacyXxx 폐기에 따라 v2 정합 import.
//   - [RenderingPipeline] = 매체 무관 단일 진입점 (interface)
//   - [RenderingPipelineImpl] = 표준 구현체 (4 진입점 위임)
//   - [DefaultPageRenderer] = [PageRenderer] 표준 구현 (한 [Page] 의 합성 결정론)
//   - [TextRendererImpl] = paragraph 단위 sub-renderer 표준 구현
//   - [BackgroundRendererImpl] = Plain 흰색 fallback (UDQ-2 = A)
//   - sub-renderer 5 종 — DOCUNOTE-157 Stage 5 / Stage 7 wire 로 v2 interface 정합 완료
import com.starpiece.docunote.presentation.rendering.BackgroundRenderer
import com.starpiece.docunote.presentation.rendering.BackgroundRendererImpl
import com.starpiece.docunote.presentation.rendering.DefaultPageRenderer
import com.starpiece.docunote.presentation.rendering.PageRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.rendering.TextRenderer as V2TextRenderer
import com.starpiece.docunote.presentation.rendering.StrokeRenderer as V2StrokeRenderer
import com.starpiece.docunote.presentation.rendering.ShapeRenderer as V2ShapeRenderer
import com.starpiece.docunote.presentation.rendering.ImageRenderer as V2ImageRenderer
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.CursorPolicy
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.UndoStack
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
 *   ├── StrokeEngine ← () [DOCUNOTE-158 Stage 2 — builder-only, Document 의존 폐기]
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
     * TextRenderer Factory (DOCUNOTE-157 Stage 7 v2 격상)
     *
     * paragraph 단위 sub-renderer 의 표준 구현 [TextRendererImpl] 을 v2
     * [V2TextRenderer] interface bind 로 등록합니다.
     *
     * # v2 시그니처 (Renderer spec v0.1 §11.3)
     *
     * `renderParagraph(canvas, paragraph, lineLayout, paragraphTopPageLocal, mediaContext)` —
     * paragraph-level entry point. multi-line / segment 단위 알고리즘 응집 (Stage 5).
     * dpi 인자는 더 이상 ctor 에 직접 주입되지 않고 [RenderMediaContext.dpi] 로 매체별
     * 흡수됩니다 (Renderer spec v0.1 §3.2 / §11.4).
     *
     * @param paintPool PaintPool 인스턴스
     */
    factory<V2TextRenderer> { (paintPool: PaintPool) ->
        TextRendererImpl(paintPool)
    }

    /**
     * BackgroundRenderer Factory (DOCUNOTE-157 Stage 7 v2 격상)
     *
     * Page 배경 sub-renderer 의 표준 구현 [BackgroundRendererImpl] 을 v2
     * [BackgroundRenderer] interface bind 로 등록합니다.
     *
     * Plain 흰색 + 그림자 + 테두리 fallback — UDQ-2 = A 정합 (PageSettings 의 background
     * 필드 부재로 Grid / Lined / Dotted 분기는 도메인 모델 확장 후속 영역).
     */
    factory<BackgroundRenderer> {
        BackgroundRendererImpl()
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

    // DOCUNOTE-155 Stage 10 (D8 = B): v1 chain 폐기 — TextEditorEngine / SelectionManager
    // factory 등록 폐기. v2 [EditorEngine] factory 가 흡수합니다 (본 module §EditorEngine).
    // TextEditorEngineImpl / SelectionManagerImpl 클래스 자체가 폐기되었으므로 본 등록 또한 폐기됩니다.
    // 다른 Layer 의 v1 ViewModel 호출자는 후속 issue 영역 (DOCUNOTE-156 / 157 / 158).

    /**
     * StrokeEngine Factory — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 2).
     *
     * v2 [StrokeEngine] 은 builder-only 책임으로 폐기된 Document mutation 의존을
     * 제거했습니다. `Document` 인자가 더 이상 필요하지 않으며, 진행 중 stroke 의
     * point 누적 + immutable [com.starpiece.docunote.domain.document.model.StrokeElement]
     * 산출만 담당합니다 (Document mutation 은 EditorEngine.execute 의 4-step
     * atomic transaction 으로 통합).
     */
    factory<StrokeEngine> {
        StrokeEngineImpl()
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
    // DOCUNOTE-158 Stage 3 — v2 ShapeEngine builder-only 정합 (Document 인자 의존 폐기).
    factory<ShapeEngine> {
        ShapeEngineImpl()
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
        ShapeRendererImpl(dpi)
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
    // DOCUNOTE-158 Stage 3 — v2 ImageEngine builder-only 정합 (Document 인자 의존 폐기).
    factory<ImageEngine> {
        ImageEngineImpl()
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
     * ImageRenderer Factory (DOCUNOTE-22 Stage 4 + DOCUNOTE-158 Iteration 13 Stage 5)
     *
     * 이미지 렌더링을 담당합니다.
     * RenderingPipeline에서 완성된 이미지 렌더링에 사용됩니다.
     * 패턴 참조: ShapeRenderer Factory
     *
     * # Stage 5 (RC-IMAGE-7) wire
     *
     * [ImageByteSourceResolver] singleton (= [MediaBytesStore]) 을 주입하여 [ImageRenderer]
     * 안 [ImageBitmapCache.get] byteSource lambda 가 referenceKey → raw byte → Bitmap 디코딩
     * path 를 결선합니다.
     *
     * @param imageBitmapCache ImageBitmapCache 인스턴스
     * @param dpi DPI 값
     */
    factory { (imageBitmapCache: ImageBitmapCache, dpi: Float) ->
        ImageRendererImpl(imageBitmapCache, dpi, get<ImageByteSourceResolver>())
    }

    /**
     * PageRenderer Factory (DOCUNOTE-157 Stage 7 v2 신규)
     *
     * 한 [com.starpiece.docunote.domain.document.model.Page] 의 합성 (Background → TextFlow
     * → overlays) 결정론을 책임지는 [PageRenderer] interface 의 표준 구현
     * [DefaultPageRenderer] 를 등록합니다.
     *
     * # 의존성 그래프
     *
     * - [LayoutEngine] — `computeContentArea` / `getLineLayout` 사용
     * - [V2TextRenderer] — paragraph 단위 sub-renderer (= [TextRendererImpl])
     * - [V2StrokeRenderer] — 손글씨 sub-renderer (= [HandwritingRenderer])
     * - [V2ShapeRenderer] — 도형 sub-renderer (= [ShapeRendererImpl])
     * - [V2ImageRenderer] — 이미지 sub-renderer (= [ImageRendererImpl])
     * - [BackgroundRenderer] — 배경 sub-renderer (= [BackgroundRendererImpl])
     *
     * @param layoutEngine [LayoutEngine] 인스턴스
     * @param textRenderer v2 paragraph 단위 sub-renderer
     * @param strokeRenderer v2 손글씨 sub-renderer
     * @param shapeRenderer v2 도형 sub-renderer
     * @param imageRenderer v2 이미지 sub-renderer
     * @param backgroundRenderer v2 배경 sub-renderer
     */
    factory<PageRenderer> { params ->
        val layoutEngine: LayoutEngine = params[0]
        val textRenderer: V2TextRenderer = params[1]
        val strokeRenderer: V2StrokeRenderer = params[2]
        val shapeRenderer: V2ShapeRenderer = params[3]
        val imageRenderer: V2ImageRenderer = params[4]
        val backgroundRenderer: BackgroundRenderer = params[5]

        DefaultPageRenderer(
            layoutEngine = layoutEngine,
            textRenderer = textRenderer,
            strokeRenderer = strokeRenderer,
            shapeRenderer = shapeRenderer,
            imageRenderer = imageRenderer,
            backgroundRenderer = backgroundRenderer
        )
    }

    /**
     * RenderingPipeline Factory (DOCUNOTE-157 Stage 7 v2 격상)
     *
     * v2 [RenderingPipeline] interface 의 표준 구현 [RenderingPipelineImpl] 을 등록합니다.
     * Stage 6 폐기된 `LegacyRenderingPipeline` 을 v2 interface bind 로 격상.
     *
     * # 매체 무관 단일 진입점 (UDQ-1 정합)
     *
     * - `renderPage(canvas, document, page, mediaContext)` — 단일 페이지
     * - `renderDocument(document, mediaContext, onPageBegin, onPageEnd)` — 전체 페이지
     *   순회 (PDF Export 등)
     * - `renderViewport(canvas, document, viewportPages, mediaContext)` — 가시 페이지만
     *   (Screen / Thumbnail 등)
     * - `invalidateAllCaches()` — Stage 4 stub no-op (PaintPool 등 wire 는 후속)
     *
     * # 의존성
     *
     * - [PageRenderer] — 한 [com.starpiece.docunote.domain.document.model.Page] 의 합성
     *   결정론 ([DefaultPageRenderer]).
     *
     * @param pageRenderer [PageRenderer] 인스턴스
     */
    factory<RenderingPipeline> { (pageRenderer: PageRenderer) ->
        RenderingPipelineImpl(pageRenderer)
    }

    // ========================================
    // Specialized ViewModel Factories
    // ========================================

    /**
     * EditorEngine Factory (DOCUNOTE-155 Stage 9 — Editor v0.3 spec §13.1).
     *
     * Editor v0.3 의 [EditorCommand] dispatch 진입점 [EditorEngine] 표준 구현체
     * [EditorEngineImpl] 을 등록합니다.
     *
     * # 의존성
     *   - [LayoutEngine] — reflow / 격상 / Split / Merge / EphemeralPage 자동 생성·소멸 책임 위임
     *   - [UndoStack] — Undo / Redo snapshot LIFO 보관소 (default [DefaultUndoStack])
     *   - [CursorPolicy] — buffering window / cross-PermanentPage selection 허용 여부
     *
     * # factory 정책
     *
     * EditorEngine 은 LayoutEngine 인스턴스에 결합 — Editor 진입 시점에 1 회 인스턴스 생성.
     * UndoStack 인스턴스도 Editor 별로 격리 — 다른 문서로 전환 시 Undo history 가 누적되지
     * 않도록 새 인스턴스로 생성.
     *
     * @param layoutEngine [LayoutEngine] 인스턴스 (EditorDependencies 의 layoutEngine 과 공유).
     */
    factory<EditorEngine> { (layoutEngine: LayoutEngine) ->
        EditorEngineImpl(
            layoutEngine = layoutEngine,
            undoStack = DefaultUndoStack(),
            cursorPolicy = CursorPolicy.default()
        )
    }

    // DOCUNOTE-155 Stage 10 (D8 = B): FormattingViewModel / DocumentManager (top-level factory) 등록 폐기.
    // DOCUNOTE-158 Stage 4 (D2 = A) — 본 후속 정리:
    //   v1 FormattingViewModel / DocumentManager 클래스 자체가 [TextEditorEngine] /
    //   [SelectionManager] dead 의존을 가진 채 dead code 로 남아있어, 본 Stage 에서 클래스 자체
    //   일괄 폐기 (live 호출처 0건 실측 검증 완료). v2 .dnote save / load / saveToLibrary 흐름은
    //   후속 issue 영역에서 EditorViewModel + AutoSaveEffect + LibraryRepository 결선 으로 재설계.

    // ========================================
    // EditorDependencies (Editor Scope, DOCUNOTE-133)
    // ========================================

    /**
     * EditorDependencies Editor Scope (DOCUNOTE-133)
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
     * - **scoped**: EditorDependencies — scope close에 묶이는 SSoT (DOCUNOTE-158 Stage 4 D2 = A:
     *   scoped DocumentManager 클래스 자체 폐기 — dead code 정리)
     * - **factory (변경 없음)**: 12개 하위 의존성 (PaintPool, TextRenderer, ...) —
     *   scope 내부에서 한 번씩 호출되어 scoped EditorDependencies가 캡슐화하므로
     *   결과적으로 EditorDependencies와 운명을 같이함 (ImageBitmapCache는 single 유지)
     *
     * # ViewModel 정책 (DOCUNOTE-155 Stage 9 정합)
     *
     * v1 6 ViewModel 통합 → v2 단일 [EditorViewModel] (NavBackStackEntry ViewModelStoreOwner 가
     * 자동 onCleared() 처리, Compose Navigation 기본 동작).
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

            // 의존성 생성 (명확한 순서) — DOCUNOTE-157 Stage 7 v2 마이그레이션
            // (Stage 6 LegacyXxx 폐기 → v2 [RenderingPipeline] interface + 5 sub-renderer wire).
            val paintPool: PaintPool = get { parametersOf(dpi) }
            val textMeasurement: AndroidTextMeasurement = get { parametersOf(paintPool) }
            val textRenderer: V2TextRenderer = get { parametersOf(paintPool) }
            val lineBreaker: ILineBreaker = get { parametersOf(textMeasurement, paintPool) }
            // DOCUNOTE-149 Stage 2 (D6): textRenderer → textMeasurement (Domain Layer DIP 강화)
            val layoutEngine: LayoutEngine = get { parametersOf(textMeasurement, densityDpi, lineBreaker) }
            val positionCalculator: PositionCalculator = get { parametersOf(document, screenDensity, textMeasurement, layoutEngine) }
            // DOCUNOTE-158 Stage 2: v2 [StrokeEngine] 은 builder-only 책임으로 Document
            // 의존을 폐기 (Document mutation 은 EditorEngine.execute 4-step transaction 흡수).
            val strokeEngine: StrokeEngine = get()
            // DOCUNOTE-158 Stage 3: v2 [ShapeEngine] / [ImageEngine] 은 builder-only 책임으로
            // Document 의존을 폐기 (Document mutation 은 EditorEngine.execute 4-step transaction 흡수).
            val shapeEngine: ShapeEngine = get()
            val imageEngine: ImageEngine = get()

            // 5 sub-renderer (v2 interface 정합 — HandwritingRenderer / ShapeRenderer / ImageRenderer 가
            // 직접 v2 sub-renderer interface 를 implement, BackgroundRendererImpl 은 stateless).
            val handwritingRenderer: HandwritingRenderer = get { parametersOf(dpi) }
            val shapeRendererInstance: ShapeRendererImpl = get { parametersOf(dpi) }  // v2 [V2ShapeRenderer] 정합
            val imageBitmapCache: ImageBitmapCache = get()  // DOCUNOTE-22 Stage 4: Bitmap 캐시 (singleton)
            val imageRendererInstance: ImageRendererImpl = get { parametersOf(imageBitmapCache, dpi) }  // v2 [V2ImageRenderer] 정합
            val backgroundRenderer: BackgroundRenderer = get()  // DOCUNOTE-157 Stage 7 v2 등록

            // PageRenderer (한 Page 의 합성 결정론)
            val pageRenderer: PageRenderer = get {
                parametersOf(
                    layoutEngine,
                    textRenderer,
                    handwritingRenderer as V2StrokeRenderer,
                    shapeRendererInstance as V2ShapeRenderer,
                    imageRendererInstance as V2ImageRenderer,
                    backgroundRenderer
                )
            }

            // RenderingPipeline (매체 무관 단일 진입점 — 4 메서드)
            val renderingPipeline: RenderingPipeline = get { parametersOf(pageRenderer) }

            // ViewportManager (DOCUNOTE-158 Iteration 2 Stage 2 — UDQ-1 = B 결선).
            // Editor scope 의 SSoT — Compose Canvas (EditorCanvas) 가 매 frame
            // [ViewportManager.getPageViewports] 로 가시 page + page-local clip 을 산출하고,
            // 사용자 gesture 직후 [ViewportManager.constrainTransform] 로 transform 을 clamp 한다.
            // ViewportManager 는 stateless overload (Document / TransformState / IntSize 입력) 을
            // 새로 추가하여 Compose unidirectional data flow 와 정합한다 (V2-4 = A — sibling
            // path 보존, getVisibleParagraphs 폐기 0).
            val viewportManager = com.starpiece.docunote.presentation.rendering.ViewportManager()

            // 초기 레이아웃 계산
            layoutEngine.calculateLayout(document)

            // textRenderer 는 V2TextRenderer interface 로 받았으나 EditorDependencies 의
            // textRenderer 필드 타입은 표준 구현 [TextRendererImpl] (Stage 7 EditorDependencies
            // 의 명시적 타입). 표준 구현 인스턴스로 cast — 본 factory 가 항상 [TextRendererImpl]
            // 을 반환하므로 안전 cast.
            val textRendererImpl = textRenderer as TextRendererImpl

            EditorDependencies(
                document = document,
                paintPool = paintPool,
                textMeasurement = textMeasurement,
                textRenderer = textRendererImpl,
                positionCalculator = positionCalculator,
                layoutEngine = layoutEngine,
                strokeEngine = strokeEngine,
                shapeEngine = shapeEngine,
                imageEngine = imageEngine,
                handwritingRenderer = handwritingRenderer,
                shapeRenderer = shapeRendererInstance,
                imageRenderer = imageRendererInstance,
                renderingPipeline = renderingPipeline,
                viewportManager = viewportManager
            )
        }

        // DOCUNOTE-155 Stage 10 (D8 = B): scoped DocumentManager 등록 폐기.
        // DOCUNOTE-158 Stage 4 (D2 = A) — 본 후속 정리:
        //   v1 DocumentManager 클래스 자체가 [TextEditorEngine] dead 의존을 가진 채 dead code 로
        //   남아있어, 본 Stage 에서 클래스 자체 일괄 폐기 (live 호출처 0건 실측 검증 완료). v2
        //   .dnote save / load / saveToLibrary 흐름은 후속 issue 영역에서 EditorViewModel +
        //   AutoSaveEffect + LibraryRepository 결선 으로 재설계.
    }

    // ========================================
    // Independent ViewModel Definitions (DOCUNOTE-74 Stage 7)
    // ========================================

    /**
     * EditorViewModel (viewModel scope, EditorDependencies 기반, DOCUNOTE-155 Stage 9).
     *
     * Editor v0.3 spec §11.2 의 단일 ViewModel — [EditorCommand] dispatch 의 단일 진입점.
     *
     * # 5 v1 ViewModel 통합 (D8 = B 호환 wrapper 미도입)
     *
     * v1 의 5 ViewModel (`TextEditorViewModel` / `CursorViewModel` / `ParagraphViewModel` /
     * `TextInputViewModel` / `LayoutViewModel`) 은 모두 폐기되었으며, 본 [EditorViewModel] 이
     * 그 책임을 단일 [EditorCommand] dispatch 로 통합 흡수합니다.
     *
     * # 의존성
     *
     * - [EditorEngine] — `factory<EditorEngine>` 가 [EditorDependencies.layoutEngine] 으로 생성한
     *   인스턴스. UndoStack / CursorPolicy 는 [EditorEngineImpl] default 사용.
     * - initialDocument — [EditorDependencies.document] (Editor 진입 시 load 된 문서).
     *
     * @param deps [EditorDependencies] 인스턴스 (Editor scope 의 SSoT 의존성 묶음).
     */
    viewModel { (deps: EditorDependencies) ->
        EditorViewModel(
            editorEngine = get { parametersOf(deps.layoutEngine) },
            initialDocument = deps.document
        )
    }

    // DOCUNOTE-158 Stage 3 — v2 ShapeViewModel / ImageViewModel factory 등록 (Tier B-2).
    // EditorCommand.AddOverlay dispatch + Document immutable copy-on-write 패턴 정합.
    //
    // ShapeViewModel — (ShapeEngine, EditorViewModel) 의존.
    viewModel { (editorViewModel: EditorViewModel) ->
        com.starpiece.docunote.application.viewmodel.ShapeViewModel(
            shapeEngine = get(),
            editorViewModel = editorViewModel
        )
    }

    /**
     * HandwritingViewModel factory 등록 (DOCUNOTE-158 Iteration 4 Stage 3 — UDQ_ITER4-2 = A).
     *
     * # 책임 (Iteration 4 Stage 3 — InkInputLayer 본문 결선)
     *
     * v2 [com.starpiece.docunote.application.viewmodel.HandwritingViewModel] (DOCUNOTE-158
     * Stage 2 Tier B-1 의 v2 마이그레이션 산출 — `EditorViewModel.dispatch(EditorCommand.AddOverlay)`
     * 로 통합 흡수) 의 factory 등록. EditorScreen 의 `koinViewModel<HandwritingViewModel>(parameters
     * = { parametersOf(editorViewModel) })` 호출이 본 factory 를 통해 인스턴스를 산출한다.
     *
     * # 의존성
     *
     * - [EditorViewModel] — `parametersOf(editorViewModel)` 으로 호출 site (EditorScreen) 가
     *   명시 전달. EditorScope 의 koinViewModel 로 산출된 동일 인스턴스가 cascading 된다.
     *   HandwritingViewModel 은 EditorViewModel.dispatch / document StateFlow / cursor StateFlow
     *   를 단일 의존으로 사용한다 (별도 LayoutEngine / StrokeEngine 의존 0 — v2 builder-only
     *   StrokeEngine 은 본 ViewModel 에서 직접 호출 0).
     *
     * @param editorViewModel [EditorViewModel] 인스턴스 (호출 site 가 parametersOf 로 전달).
     */
    viewModel { (editorViewModel: EditorViewModel) ->
        com.starpiece.docunote.application.viewmodel.HandwritingViewModel(
            editorViewModel = editorViewModel
        )
    }

    // ImageViewModel — (ImageEngine, EditorViewModel, ContentResolver, dpi, ImageByteSink) 의존.
    // DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5) — ImageByteSink singleton 주입으로
    // SAF Content URI 의 raw byte 를 [com.starpiece.docunote.data.image.MediaBytesStore]
    // 에 등록하여 .dnote 저장 시 ZIP `media/` entry 영속화 path 결선.
    viewModel { (editorViewModel: EditorViewModel, dpi: Float) ->
        val context = androidContext()
        com.starpiece.docunote.application.viewmodel.ImageViewModel(
            imageEngine = get(),
            editorViewModel = editorViewModel,
            contentResolver = context.contentResolver,
            dpi = dpi,
            imageByteSink = get<com.starpiece.docunote.domain.image.ImageByteSink>()
        )
    }

    // DOCUNOTE-155 Stage 10 (D8 = B): v1 ViewModel 등록 폐기.
    // DOCUNOTE-158 Stage 4 (D2 = A) — 본 후속 정리:
    //   - FormattingViewModel: 클래스 자체 폐기 (v1 [TextEditorEngine] / [SelectionManager] dead
    //     의존, dead code 정리). v2 서식 변경 흐름은 후속 issue 영역에서
    //     [EditorCommand.ApplyTextFormatPatch] / [EditorCommand.ApplyParagraphFormatPatch]
    //     dispatch 로 EditorViewModel 단일 진입점에 통합 흡수 예정.
    //   - RenderingViewModel: v1 entity 의존 보존 (v2 마이그레이션 후속 issue 영역).
    // v2 마이그레이션 진행 현황:
    //   - DOCUNOTE-156: HandwritingViewModel v2 마이그레이션 (Tier B-1, 완료)
    //   - DOCUNOTE-158 Stage 3: ShapeViewModel / ImageViewModel v2 마이그레이션 (완료)
    //   - DOCUNOTE-158 Stage 4: TestCommandHandler / DocumentManager / FormattingViewModel 폐기 (완료)
    //   - 후속: RenderingViewModel v2 마이그레이션, .dnote save / load 흐름 EditorViewModel 결선

}
