package com.starpiece.docunote.di

import android.content.Context
import android.view.View
import com.starpiece.docunote.application.library.LibraryViewModel
import com.starpiece.docunote.application.library.PageFlowAxisController
import com.starpiece.docunote.application.library.ViewportAnchorController
import com.starpiece.docunote.application.operation.CompletingOperations
import com.starpiece.docunote.application.preferences.DefaultPageFlowAxisController
import com.starpiece.docunote.application.preferences.RecentColorController
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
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
// - [RenderingPipeline] = 매체 무관 단일 진입점 (interface)
// - [RenderingPipelineImpl] = 표준 구현체 (2 진입점 위임)
// - [DefaultPageRenderer] = [PageRenderer] 표준 구현 (한 [Page] 의 합성 결정론)
// - [TextRendererImpl] = paragraph 단위 sub-renderer 표준 구현
// - [BackgroundRendererImpl] = Plain 흰색 fallback
// - sub-renderer 5 종
import com.starpiece.docunote.presentation.rendering.BackgroundRenderer
import com.starpiece.docunote.presentation.rendering.BackgroundRendererImpl
import com.starpiece.docunote.presentation.rendering.DefaultPageRenderer
import com.starpiece.docunote.presentation.rendering.PageRenderer
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.TextRendererImpl
import com.starpiece.docunote.presentation.rendering.TextRenderer as V2TextRenderer
import com.starpiece.docunote.presentation.rendering.StrokeRenderer as V2StrokeRenderer
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.application.autosave.AutoSaveDeps
import com.starpiece.docunote.application.residency.ResidencyBudget
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import com.starpiece.docunote.domain.editor.CursorPolicy
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.UndoStack
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.Qualifier
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * 측정 전용 [PaintPool] ([PaintPoolRole.MEASUREMENT]) 의 Koin qualifier — 정준 DPI 고정.
 */
private val MEASUREMENT_PAINT_POOL: Qualifier = named("measurementPaintPool")

/**
 * 래스터 전용 [PaintPool] ([PaintPoolRole.RASTER]) 의 Koin qualifier — 매체 DPI 를 받는다.
 */
private val RASTER_PAINT_POOL: Qualifier = named("rasterPaintPool")

/**
 * ViewModel Layer 의존성 모듈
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
 * EditorViewModel ← (EditorEngine, initialDocument)
 * EditorEngine ← (LayoutEngine, UndoStack)
 * EditorDependencies (scoped) ← Document → 하위 의존성 묶음
 * ```
 */
val viewModelModule = module {

 /**
 * RecentColorController (Singleton)
 *
 * 최근 사용 색 목록의 앱 수명 보유자. 문서 단위 [EditorScope] 가 아니라 이 앱 전역
 * 모듈에 등록해, Editor 화면을 여러 번 드나들어도 관찰 흐름이 끊기지 않고 화면이 사라진 뒤에도
 * 진행 중인 기록이 `applicationScope` 에서 끝까지 실행된다.
 *
 * @see com.starpiece.docunote.application.preferences.RecentColorController
 */
 single {
 RecentColorController(get(), get(named("applicationScope")), get())
 }

 /**
 * ViewportAnchorController (Singleton)
 *
 * 항목별 마지막 뷰포트 앵커의 앱 수명 보유자. 문서 단위 [EDITOR_SCOPE_QUALIFIER] 가 아니라
 * 이 앱 전역 모듈에 등록해, 편집 화면을 나온 뒤에도 진행 중인 영속 시도가
 * `applicationScope` 에서 끝까지 실행되고, 다음 재진입의 로드 경로가 그 최신값을 곧바로
 * 읽는다.
 *
 * @see com.starpiece.docunote.application.library.ViewportAnchorController
 */
 single {
 ViewportAnchorController(get(), get(named("applicationScope")), get())
 }

 /**
 * DefaultPageFlowAxisController (Singleton)
 *
 * 앱 기본 페이지 배열 축의 앱 수명 보유자 — [RecentColorController] 와 같은 이유로 앱 전역 모듈에 둔다.
 *
 * @see com.starpiece.docunote.application.preferences.DefaultPageFlowAxisController
 */
 single {
 DefaultPageFlowAxisController(get(), get(named("applicationScope")), get())
 }

 /**
 * PageFlowAxisController (Singleton)
 *
 * 항목별 페이지 배열 축의 앱 수명 보유자 — [ViewportAnchorController] 와 같은 이유(편집 화면을 나온 뒤에도
 * 영속 시도가 끝까지 실행되고 다음 재진입이 최신값을 읽는다)로 앱 전역 모듈에 둔다.
 *
 * @see com.starpiece.docunote.application.library.PageFlowAxisController
 */
 single {
 PageFlowAxisController(get(), get(named("applicationScope")), get())
 }

 /**
 * CompletingOperations (Singleton)
 *
 * 사용자가 확인한 Library · SAF 연산(생성 · 이름 변경 · 삭제 · 가져오기 · 내보내기, 외부 열기 가져오기, Editor
 * PDF 내보내기)을 `applicationScope` 에서 끝까지 실행하는 실행기 — 연산을 시작한 화면이 사라져도 결과가 같다.
 *
 * @see com.starpiece.docunote.application.operation.CompletingOperations
 */
 single {
 CompletingOperations(get(named("applicationScope")))
 }

 /**
 * LibraryViewModel (Library 라우트 백 스택 항목 수명)
 *
 * Library 화면의 상태 보유자 — 목록 · 첫 로드 · 생성 진행 중 · 내보내기 대기 칸. 대기 칸은 `koinViewModel()` 이 넘기는
 * `SavedStateHandle` 에 둔다.
 *
 * @see com.starpiece.docunote.application.library.LibraryViewModel
 */
 viewModel {
 LibraryViewModel(get(), get(), get(), get(), get())
 }

 // ========================================
 // Factory Definitions (Document-dependent)
 // ========================================

 /**
 * FontResolver (Singleton)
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
 * 측정 전용 PaintPool Factory ([MEASUREMENT_PAINT_POOL])
 *
 * DPI 는 항상 정준값([CanonicalLayoutDpi.DPI]) — 매체 DPI 를 받지 않는다.
 * Document와 독립적이지만, 매번 새로 생성해야 합니다.
 *
 * FontResolver 의존성 주입:
 * - 모든 Typeface 로딩이 FontResolver 를 통해 일원화
 * - 앱 내장 폰트 + fallback chain 적용된 Typeface 획득
 */
 factory(MEASUREMENT_PAINT_POOL) {
 PaintPool.measurement(get<FontResolver>())
 }

 /**
 * 래스터 전용 PaintPool Factory ([RASTER_PAINT_POOL])
 *
 * 매체 DPI 를 기반으로 Paint 객체들을 관리합니다.
 * Document와 독립적이지만, 매번 새로 생성해야 합니다.
 *
 * @param dpi 매체 DPI 값 (DpiConstants.densityToDpi(screenDensity) / PDF·썸네일 targetDPI)
 */
 factory(RASTER_PAINT_POOL) { (dpi: Float) ->
 PaintPool.raster(dpi, get<FontResolver>())
 }

 /**
 * TextRenderer Factory
 *
 * paragraph 단위 sub-renderer 의 표준 구현 [TextRendererImpl] 을
 * [V2TextRenderer] interface bind 로 등록합니다.
 *
 * # 시그니처
 *
 * `renderParagraph(canvas, paragraph, lineLayout, visibleLines, paragraphTopPageLocal, mediaContext)`
 * — paragraph-level entry point. multi-line / segment 단위 알고리즘 응집 .
 * dpi 는 ctor 인자가 아니라 [RenderMediaContext.dpi] 로 매체별로 받습니다.
 *
 * @param paintPool 래스터 풀 인스턴스 ([RASTER_PAINT_POOL])
 */
 factory<V2TextRenderer> { (paintPool: PaintPool) ->
 TextRendererImpl(paintPool)
 }

 /**
 * BackgroundRenderer Factory
 *
 * Page 배경 sub-renderer 의 표준 구현 [BackgroundRendererImpl] 을
 * [BackgroundRenderer] interface bind 로 등록합니다.
 *
 * Plain 흰색 용지 fallback (PageSettings 의 background
 * 필드 부재로 Grid / Lined / Dotted 분기는 도메인 모델 확장 영역).
 */
 factory<BackgroundRenderer> {
 BackgroundRendererImpl()
 }

 /**
 * AndroidTextMeasurement Factory
 *
 * 텍스트 측정을 담당합니다.
 * DPI 는 [paintPool] 의 정준 DPI 에서만 읽으므로 별도 DPI 주입이 필요 없습니다.
 *
 * @param paintPool 측정 전용 PaintPool 인스턴스 ([MEASUREMENT_PAINT_POOL])
 */
 factory { (paintPool: PaintPool) ->
 AndroidTextMeasurement(paintPool)
 }

 /**
 * PositionCalculator Factory
 *
 * 좌표 변환을 담당합니다.
 *
 * @param screenDensity 화면 밀도
 */
 factory<PositionCalculator> { (screenDensity: Float) ->
 PositionCalculatorImpl(
 screenDensity = screenDensity
 )
 }

 /**
 * AndroidLineBreaker Factory
 *
 * ITextMeasurement 기반 줄 바꿈 계산을 담당합니다.
 * ILineBreaker 인터페이스의 구현체입니다.
 * ITextMeasurement 가 EMU 반환하므로 PaintPool 의존 불필요.
 *
 * @param textMeasurement ITextMeasurement 인스턴스
 */
 factory<ILineBreaker> { (textMeasurement: ITextMeasurement) ->
 AndroidLineBreaker(textMeasurement)
 }

 /**
 * LayoutEngine Factory
 *
 * 레이아웃 계산을 담당합니다.
 * DPI 비의존 — ITextMeasurement 가 EMU 를 반환하므로 LayoutEngineImpl 은 DPI 를 받지 않습니다.
 *
 * @param textMeasurement ITextMeasurement 인스턴스 (Domain interface)
 * @param lineBreaker ILineBreaker 인스턴스
 */
 factory<LayoutEngine> { (textMeasurement: ITextMeasurement, lineBreaker: ILineBreaker) ->
 // LayoutEngineImpl 시그니처 = (textMeasurement, lineBreaker, cacheConfig, logger).
 // cacheConfig 는 layout-engine Spec §13.2 default (Tier 1: 2,000 / Tier 2: 200 정보적 / Tier 3: 500).
 LayoutEngineImpl(
 textMeasurement = textMeasurement,
 lineBreaker = lineBreaker,
 logger = get<Logger>()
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
 * ShapeEngine Factory
 *
 * 도형 CRUD 엔진입니다.
 * Document를 순회하여 ShapeElement를 관리합니다.
 *
 * @param document Document 인스턴스
 */
 // ShapeEngine builder-only (Document 인자 불필요).
 factory<ShapeEngine> {
 ShapeEngineImpl()
 }

 /**
 * ShapeRenderer Factory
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
 * ImageEngine Factory
 *
 * 이미지 CRUD 엔진입니다.
 * Document를 순회하여 ImageElement를 관리합니다.
 * 패턴 참조: ShapeEngine Factory
 *
 * @param document Document 인스턴스
 */
 // ImageEngine builder-only (Document 인자 불필요).
 factory<ImageEngine> {
 ImageEngineImpl()
 }

 /**
 * ImageBitmapCache Singleton
 *
 * 이미지 원본 · LOD 의 인코딩 바이트(PNG / JPEG / WebP) -> Bitmap 디코딩 + 캐시입니다.
 * 편집 스택의 이미지 렌더러와 편집 화면(EditorDependencies.screenOriginalBitmaps)이 이 앱 수명 인스턴스 하나를
 * 공유합니다. 화면 원본 비트맵은 기본 작업자(한 번에 하나)가 그리기 밖에서 디코드합니다. 편집 화면이 넘기는 보존
 * 범위의 원본 비트맵은 상한 밖에 쥐고, 그 밖의 항목은 50MB 상한 LRU 로 밀려나거나 같은 항목 이름을 다른 원본 키로
 * 다시 디코딩할 때 교체됩니다. 편집 세션(EditorViewModel)이 시작될 때 지금 세션을 알리고(begin), 해제될 때 끝냅니다
 * (release — EditorViewModel 정의의 등록) — 지금 세션의 해제면 모두 비우고, 다음 세션이 이미 시작한 뒤 온 앞 세션의
 * 해제면 그 세션이 낸 디코드 요청과 LRU 만 놓습니다. 해제한 세션이 낸 디코드 요청의 결과는 넣지 않습니다. PDF · 썸네일 격리
 * 스택은 호출마다 새 캐시를 만들어 이 인스턴스를 쓰지 않습니다.
 * 캐시된 Bitmap 은 같은 원본 키 인스턴스를 다시 그릴 때만 재사용됩니다 — 다른 문서를 열면 새 원본 키라
 * 다시 디코딩합니다.
 */
 single {
 ImageBitmapCache()
 }

 /**
 * ImageRenderer Factory
 *
 * 이미지 렌더링을 담당합니다.
 * RenderingPipeline에서 완성된 이미지 렌더링에 사용됩니다.
 * 패턴 참조: ShapeRenderer Factory
 *
 * 이미지 원본은 렌더 매체 문맥의 본문 조회에서 읽는다([com.starpiece.docunote.presentation.rendering.RenderMediaContext.bodies])
 * — 원본 출처를 주입하지 않는다.
 *
 * @param imageBitmapCache ImageBitmapCache 인스턴스
 * @param dpi DPI 값
 */
 factory { (imageBitmapCache: ImageBitmapCache, dpi: Float) ->
 ImageRendererImpl(imageBitmapCache, dpi)
 }

 /**
 * PageRenderer Factory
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
 * - [ShapeRenderer] — 도형 sub-renderer (= [ShapeRendererImpl])
 * - [ImageRenderer] — 이미지 sub-renderer (= [ImageRendererImpl])
 * - [BackgroundRenderer] — 배경 sub-renderer (= [BackgroundRendererImpl])
 *
 * @param layoutEngine [LayoutEngine] 인스턴스
 * @param textRenderer paragraph 단위 sub-renderer
 * @param strokeRenderer 손글씨 sub-renderer
 * @param shapeRenderer 도형 sub-renderer
 * @param imageRenderer 이미지 sub-renderer
 * @param backgroundRenderer 배경 sub-renderer
 */
 factory<PageRenderer> { params ->
 val layoutEngine: LayoutEngine = params[0]
 val textRenderer: V2TextRenderer = params[1]
 val strokeRenderer: V2StrokeRenderer = params[2]
 val shapeRenderer: ShapeRenderer = params[3]
 val imageRenderer: ImageRenderer = params[4]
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
 * RenderingPipeline Factory
 *
 * [RenderingPipeline] interface 의 표준 구현 [RenderingPipelineImpl] 을 등록합니다.
 *
 * # 매체 무관 단일 진입점
 *
 * - `renderPage(canvas, document, page, mediaContext)` — 단일 페이지 (PDF Export 는 페이지 루프에서 페이지마다)
 * - `renderViewport(canvas, document, viewportPages, mediaContext)` — 가시 페이지만
 * (Screen / Thumbnail 등)
 *
 * # 의존성
 *
 * - [PageRenderer] — 한 [com.starpiece.docunote.domain.document.model.Page] 의 합성
 * 결정론 ([DefaultPageRenderer]).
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
 * EditorEngine Factory
 *
 * Editor Spec 의 [EditorCommand] dispatch 진입점 [EditorEngine] 표준 구현체
 * [EditorEngineImpl] 을 등록합니다.
 *
 * # 의존성
 * - [LayoutEngine] — reflow / 격상 / Split / Merge / EphemeralPage 자동 생성·소멸 책임 위임
 * - [UndoStack] — Undo / Redo snapshot LIFO 보관소 (default [DefaultUndoStack], buffering
 *   window 는 [CursorPolicy.insertBufferWindowMs] 로 구성)
 * - [Logger] — stale 명령 인자 pageId 가 폴백 경로로 흡수될 때의 관측 채널 (root Koin 의
 *   [Logger] 바인딩 재사용)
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
 val policy = CursorPolicy.default()
 EditorEngineImpl(
 layoutEngine = layoutEngine,
 undoStack = DefaultUndoStack(bufferWindowMs = policy.insertBufferWindowMs),
 logger = get()
 )
 }


 // ========================================
 // EditorDependencies (Editor Scope)
 // ========================================

 /**
 * EditorDependencies Editor Scope
 *
 * 편집 콘텐츠 composition 수명의 Koin custom scope 에 묶이는 scoped 인스턴스를 정의합니다.
 * EditorScreenHost 가 편집 콘텐츠를 합성할 때 `editor-{itemId}` 스코프를 얻고(없으면 생성),
 * composition 을 떠날 때 — popBackStack 과 Activity 재생성 모두 — `DisposableEffect.onDispose`
 * 에서 close 합니다 (foundation Spec §3 FND-INV3).
 *
 * # scoped vs factory 정책
 *
 * - **scoped**: EditorDependencies — scope close에 묶이는 SSoT
 * - **factory**: 하위 의존성 (PaintPool, TextRenderer, ...) —
 * scope 내부에서 한 번씩 호출되어 scoped EditorDependencies가 캡슐화하므로
 * 결과적으로 EditorDependencies와 운명을 같이함 (ImageBitmapCache 는 앱 수명 single 이라
 * 스코프와 무관하게 공유)
 *
 * # ViewModel 정책
 *
 * 단일 [EditorViewModel] (NavBackStackEntry ViewModelStoreOwner 가
 * 자동 onCleared() 처리, Compose Navigation 기본 동작).
 */
 scope(EDITOR_SCOPE_QUALIFIER) {

 /**
 * EditorDependencies (scoped)
 *
 * Document를 parametersOf로 전달받아 의존성 그래프를 구축합니다.
 * scope close 는 EditorDependencies 의 참조만 끊습니다. layoutEngine 은 EditorViewModel 이
 * 보유한 EditorEngine 이 참조로 붙드는 협력자입니다 — Activity 재생성으로 신규 scope 가
 * 조립되면 EditorScreenHost 의 install 결선이 EditorViewModel.adoptRelayout 을 호출해 그
 * 참조를 이 신규 scope 의 layoutEngine 으로 재바인딩합니다(EditorEngine.rebindLayoutEngine).
 * 구세대 layoutEngine 은 재바인딩 이후 어느 보유자도 없어 회수 대상입니다 — 편집·질의·렌더는
 * 한 세대를 공유합니다.
 *
 * @param document Document 인스턴스
 */
 scoped { (document: Document) ->
 val context = androidContext()
 val screenDensity = context.resources.displayMetrics.density
 // DpiConstants.densityToDpi SSoT 위임 — 래스터(화면) DPI. 측정은 정준 DPI 로 독립.
 val dpi = DpiConstants.densityToDpi(screenDensity)
 // 의존성 생성 (명확한 순서) — 측정 풀(정준 72f)과 래스터 풀(화면 dpi)을 분리한다.
 val measurementPaintPool: PaintPool = get(MEASUREMENT_PAINT_POOL)
 val rasterPaintPool: PaintPool = get(RASTER_PAINT_POOL) { parametersOf(dpi) }
 val textMeasurement: AndroidTextMeasurement = get { parametersOf(measurementPaintPool) }
 val textRenderer: V2TextRenderer = get { parametersOf(rasterPaintPool) }
 val lineBreaker: ILineBreaker = get { parametersOf(textMeasurement) }
 val layoutEngine: LayoutEngine = get { parametersOf(textMeasurement, lineBreaker) }
 // 재-layout 채택 — 이 scope 의 문서 SSoT 는 laid-out 산출이다.
 val laidOutDocument = layoutEngine.layoutDocument(document)
 val positionCalculator: PositionCalculator = get { parametersOf(screenDensity) }
 // [ShapeEngine] / [ImageEngine] — builder-only 책임
 // (Document mutation 은 EditorEngine.execute 4-step transaction 흡수).
 val shapeEngine: ShapeEngine = get()
 val imageEngine: ImageEngine = get()

 // 5 sub-renderer
 val handwritingRenderer: HandwritingRenderer = get { parametersOf(dpi) }
 val shapeRendererInstance: ShapeRendererImpl = get { parametersOf(dpi) }
 val imageBitmapCache: ImageBitmapCache = get() // Bitmap 캐시 (singleton)
 val imageRendererInstance: ImageRendererImpl = get { parametersOf(imageBitmapCache, dpi) }
 val backgroundRenderer: BackgroundRenderer = get()

 // PageRenderer (한 Page 의 합성 결정론)
 val pageRenderer: PageRenderer = get {
 parametersOf(
 layoutEngine,
 textRenderer,
 handwritingRenderer as V2StrokeRenderer,
 shapeRendererInstance as ShapeRenderer,
 imageRendererInstance as ImageRenderer,
 backgroundRenderer
 )
 }

 // RenderingPipeline (매체 무관 단일 진입점 — 2 메서드)
 val renderingPipeline: RenderingPipeline = get { parametersOf(pageRenderer) }

 // ViewportManagerImpl (ViewportCalculator + InputCoordinateResolver ISP 분리)
 // 페이지 배열 축마다 불변 인스턴스 하나가 두 interface 를 함께 구현. EditorCanvas 는
 // ViewportCalculator 에만, 입력 계층은 InputCoordinateResolver 에만 의존 (ISP).
 val viewportManagers = com.starpiece.docunote.domain.layout.PageFlowAxis.entries.associateWith { axis ->
 com.starpiece.docunote.presentation.rendering.ViewportManagerImpl(axis)
 }

 // textRenderer 는 V2TextRenderer interface 로 받았으나 EditorDependencies 의
 // textRenderer 필드 타입은 표준 구현 [TextRendererImpl] (EditorDependencies
 // 의 명시적 타입). 표준 구현 인스턴스로 cast — 본 factory 가 항상 [TextRendererImpl]
 // 을 반환하므로 안전 cast.
 val textRendererImpl = textRenderer as TextRendererImpl

 EditorDependencies(
 document = laidOutDocument,
 measurementPaintPool = measurementPaintPool,
 rasterPaintPool = rasterPaintPool,
 textMeasurement = textMeasurement,
 textRenderer = textRendererImpl,
 positionCalculator = positionCalculator,
 layoutEngine = layoutEngine,
 shapeEngine = shapeEngine,
 imageEngine = imageEngine,
 handwritingRenderer = handwritingRenderer,
 shapeRenderer = shapeRendererInstance,
 imageRenderer = imageRendererInstance,
 screenOriginalBitmaps = imageBitmapCache,
 renderingPipeline = renderingPipeline,
 viewportCalculators = viewportManagers,
 inputCoordinateResolvers = viewportManagers
 )
 }

 }

 // ========================================
 // Independent ViewModel Definitions
 // ========================================

 /**
 * EditorViewModel (viewModel scope, EditorDependencies 기반).
 *
 * 편집 명령([EditorCommand]) dispatch 의 단일 진입점.
 *
 * 텍스트 편집 / 커서 / 단락 / 텍스트 입력 / 레이아웃 책임을 단일 [EditorCommand] dispatch 로 통합한다.
 *
 * # 의존성
 *
 * - [EditorEngine] — `factory<EditorEngine>` 가 [EditorDependencies.layoutEngine] 으로 생성한
 * 인스턴스. UndoStack 은 buffering window([CursorPolicy.insertBufferWindowMs])를 적용해
 * `factory<EditorEngine>` 이 구성한다.
 * - initialDocument — [EditorDependencies.document] (Editor 진입 시 로드본을 scope 엔진
 * 격자로 재-layout 한 산출).
 * - initialBodies — 그 로드본을 연 열기의 원본 본문 저장소(호출 site 가 `parametersOf` 로 전달). 처음 문서와
 * 한 쌍이다 — 다른 저장소를 넘기면 처음 문서의 획 · 이미지 원본을 찾지 못한다.
 * - [AutoSaveDeps] — `libraryRepository`/`saveFailureStore`/`recoverySnapshotStore`/`logger` 는
 * root Koin 의 app singleton, `itemId` 는 호출 site([EditorScreenHost])가 `parametersOf` 로
 * 명시 전달.
 * - residencyBudgetBytes — 앱 힙 상한에 비례한 원본 상주 예산([ResidencyBudget]).
 *
 * 만든 ViewModel 을 편집 비트맵 캐시([ImageBitmapCache])의 지금 세션으로 알리고(`begin` — 표지는 ViewModel 의 원본 조회
 * `bodies`), 해제될 때(백 스택에서 빠질 때) 그 세션을 끝내도록(`release`) 생성 때 한 번 등록한다 — Activity 재생성은
 * ViewModel 이 살아 같은 원본 키를 쓰므로 다시 시작하지도 끝내지도 않는다. 화면 쪽에서 진입마다 같은 키로
 * 등록하면 `addCloseable(key, …)` 가 앞 등록을 닫으며 바꿔 재생성마다 비우게 되므로 여기서 한 번만 한다.
 *
 * @param deps [EditorDependencies] 인스턴스 (Editor scope 의 SSoT 의존성 묶음).
 * @param itemId 저장 대상 [com.starpiece.docunote.domain.library.model.LibraryItem.id]
 * (호출 site 가 `parametersOf` 로 전달).
 * @param bodies 처음 문서의 원본 본문 저장소 (호출 site 가 `parametersOf` 로 전달).
 */
 viewModel { (deps: EditorDependencies, itemId: String, bodies: BodyStore) ->
 EditorViewModel(
 editorEngine = get { parametersOf(deps.layoutEngine) },
 initialDocument = deps.document,
 initialBodies = bodies,
 autoSaveDeps = AutoSaveDeps(
 itemId = itemId,
 libraryRepository = get<LibraryRepository>(),
 saveFailureStore = get<SaveFailureStore>(),
 recoverySnapshotStore = get<RecoverySnapshotStore>(),
 logger = get<Logger>(),
 ),
 logger = get<Logger>(),
 residencyBudgetBytes = ResidencyBudget.bytesFor(Runtime.getRuntime().maxMemory()),
 ).also { editorViewModel ->
 // 편집 세션 표지 = 이 ViewModel 의 원본 조회(화면 매체 문맥의 bodies 와 같은 인스턴스) — 생성 때 시작, 해제 때 끝낸다
 val imageBitmapCache = get<ImageBitmapCache>()
 imageBitmapCache.begin(editorViewModel.bodies)
 editorViewModel.addCloseable(BITMAP_CACHE_RELEASE_KEY, AutoCloseable { imageBitmapCache.release(editorViewModel.bodies) })
 }
 }

 //
 // ShapeViewModel — (ShapeEngine, EditorViewModel) 의존.
 viewModel { (editorViewModel: EditorViewModel) ->
 com.starpiece.docunote.application.viewmodel.ShapeViewModel(
 shapeEngine = get(),
 editorViewModel = editorViewModel
 )
 }

 /**
 * HandwritingViewModel factory 등록
 *
 * # 책임 (EditorInputLayer(stroke 경로) 본문 결선)
 *
 * [com.starpiece.docunote.application.viewmodel.HandwritingViewModel]
 * (`EditorViewModel.dispatch(EditorCommand.AddOverlay)` 로 통합) 의 factory 등록.
 * EditorScreen 의 `koinViewModel<HandwritingViewModel>(parameters
 * = { parametersOf(editorViewModel) })` 호출이 본 factory 를 통해 인스턴스를 산출한다.
 *
 * # 의존성
 *
 * - [EditorViewModel] — `parametersOf(editorViewModel)` 으로 호출 site (EditorScreen) 가
 * 명시 전달. [EditorViewModel] 은 NavBackStackEntry 의 ViewModelStore 로 산출된 동일
 * 인스턴스가 cascading 된다 — 편집 스코프는 편집 콘텐츠 composition 수명이다
 * (foundation Spec §3 FND-INV3).
 * HandwritingViewModel 은 EditorViewModel.dispatch / document StateFlow / cursor StateFlow
 * 를 단일 의존으로 사용한다 (별도 LayoutEngine 의존 없음).
 *
 * @param editorViewModel [EditorViewModel] 인스턴스 (호출 site 가 parametersOf 로 전달).
 */
 viewModel { (editorViewModel: EditorViewModel) ->
 com.starpiece.docunote.application.viewmodel.HandwritingViewModel(
 editorViewModel = editorViewModel
 )
 }

 // ImageViewModel — (ImageEngine, EditorViewModel, ContentResolver, dpi, ImageLodEncoder) 의존.
 // SAF Content URI 에서 읽은 원본 바이트는 현재 문서의 본문 저장소에 고정되고, 문서에는 원본 키와 LOD 가 실린다.
 viewModel { (editorViewModel: EditorViewModel, dpi: Float) ->
 val context = androidContext()
 com.starpiece.docunote.application.viewmodel.ImageViewModel(
 imageEngine = get(),
 editorViewModel = editorViewModel,
 contentResolver = context.contentResolver,
 dpi = dpi,
 imageLodEncoder = get()
 )
 }

}

/** 편집 ViewModel 해제에 붙이는 편집 비트맵 캐시 세션 해제의 키 — ViewModel 하나에 한 번 등록한다. */
private const val BITMAP_CACHE_RELEASE_KEY = "com.starpiece.docunote.di.EditorBitmapCacheRelease"
