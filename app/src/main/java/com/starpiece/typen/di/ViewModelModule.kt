package com.starpiece.typen.di

import com.starpiece.typen.application.formula.FormulaOpenFill
import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.starpiece.typen.core.document.formula.FormulaTypesetter
import com.starpiece.typen.application.library.LibraryViewModel
import com.starpiece.typen.application.library.PageFlowAxisController
import com.starpiece.typen.application.library.ViewportAnchorController
import com.starpiece.typen.application.operation.CompletingOperations
import com.starpiece.typen.application.preferences.DefaultPageFlowAxisController
import com.starpiece.typen.application.preferences.RecentColorController
import com.starpiece.typen.application.preferences.RotationSnapController
import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.core.document.fragment.FlowFragment
import com.starpiece.typen.core.document.fragment.FlowFragmentLayoutFill
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.layout.LayoutEngine
import com.starpiece.typen.core.rendering.assembly.RenderStackAssembler
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.typography.FontResolver
import com.starpiece.typen.domain.image.ImageEngine
import com.starpiece.typen.domain.image.ImageEngineImpl
import com.starpiece.typen.domain.shape.ShapeEngine
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.presentation.compose.screens.editor.EDITOR_SCOPE_QUALIFIER
import com.starpiece.typen.presentation.compose.screens.editor.EditorDependencies
import com.starpiece.typen.application.autosave.AutoSaveDeps
import com.starpiece.typen.application.residency.ResidencyBudget
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementClipboard
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import com.starpiece.typen.domain.editor.CursorPolicy
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorEngine
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.UndoStack
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named
import org.koin.dsl.module
import com.starpiece.typen.core.document.FormulaLayoutFill

/**
 * ViewModel Layer 의존성 모듈
 *
 * Presentation Layer의 ViewModel들을 Koin DI로 정의합니다.
 *
 * Clean Architecture 준수:
 * - Domain Layer 인터페이스를 의존성으로 주입
 * - Document 의존 컴포넌트(EditorDependencies)는 편집 스코프의 scoped 로 제공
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
 * 최근 사용 색 목록의 앱 수명 보유자. 문서 단위 편집 스코프([EDITOR_SCOPE_QUALIFIER]) 가 아니라 이 앱 전역
 * 모듈에 등록해, Editor 화면을 여러 번 드나들어도 관찰 흐름이 끊기지 않고 화면이 사라진 뒤에도
 * 진행 중인 기록이 `applicationScope` 에서 끝까지 실행된다.
 *
 * @see com.starpiece.typen.application.preferences.RecentColorController
 */
 single {
 RecentColorController(get(), get(named("applicationScope")), get())
 }

 /**
 * ElementClipboard (Singleton)
 *
 * 복사한 element 묶음(마지막 하나)의 앱 수명 보유자 — 편집 화면을 드나들어도 남아 다른 문서에 붙일 수 있다. 문서 단위
 * [EDITOR_SCOPE_QUALIFIER] 가 아니라 앱 전역 모듈에 둔다.
 *
 * @see com.starpiece.typen.application.viewmodel.element.ElementClipboard
 */
 single {
 ElementClipboard()
 }

 /**
 * ViewportAnchorController (Singleton)
 *
 * 항목별 마지막 뷰포트 앵커의 앱 수명 보유자. 문서 단위 [EDITOR_SCOPE_QUALIFIER] 가 아니라
 * 이 앱 전역 모듈에 등록해, 편집 화면을 나온 뒤에도 진행 중인 영속 시도가
 * `applicationScope` 에서 끝까지 실행되고, 다음 재진입의 로드 경로가 그 최신값을 곧바로
 * 읽는다.
 *
 * @see com.starpiece.typen.application.library.ViewportAnchorController
 */
 single {
 ViewportAnchorController(get(), get(named("applicationScope")), get())
 }

 /**
 * DefaultPageFlowAxisController (Singleton)
 *
 * 앱 기본 페이지 배열 축의 앱 수명 보유자 — [RecentColorController] 와 같은 이유로 앱 전역 모듈에 둔다.
 *
 * @see com.starpiece.typen.application.preferences.DefaultPageFlowAxisController
 */
 single {
 DefaultPageFlowAxisController(get(), get(named("applicationScope")), get())
 }

 /**
 * RotationSnapController (Singleton)
 *
 * 회전 스냅 켬 · 끔 설정의 앱 수명 보유자 — [RecentColorController] 와 같은 이유로 앱 전역 모듈에 둔다.
 *
 * @see com.starpiece.typen.application.preferences.RotationSnapController
 */
 single {
 RotationSnapController(get(), get(named("applicationScope")), get())
 }

 /**
 * PageFlowAxisController (Singleton)
 *
 * 항목별 페이지 배열 축의 앱 수명 보유자 — [ViewportAnchorController] 와 같은 이유(편집 화면을 나온 뒤에도
 * 영속 시도가 끝까지 실행되고 다음 재진입이 최신값을 읽는다)로 앱 전역 모듈에 둔다.
 *
 * @see com.starpiece.typen.application.library.PageFlowAxisController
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
 * @see com.starpiece.typen.application.operation.CompletingOperations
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
 * @see com.starpiece.typen.application.library.LibraryViewModel
 */
 viewModel {
 LibraryViewModel(get(), get(), get(), get(), get())
 }

 // ========================================
 // Factory · Singleton Definitions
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
 * @see com.starpiece.typen.core.typography.FontResolver
 */
 single<FontResolver> {
 FontResolver(androidContext().assets)
 }

 /**
 * ShapeEngine Factory
 *
 * 도형 CRUD 엔진입니다. ShapeViewModel 이 받습니다.
 */
 // ShapeEngine builder-only (Document 인자 불필요).
 factory<ShapeEngine> {
 ShapeEngineImpl()
 }

 /**
 * ImageEngine Factory
 *
 * 이미지 CRUD 엔진입니다. ImageViewModel 이 받습니다.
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
 * FormulaOpenFill (Singleton)
 *
 * 편집 화면 열기 · 복구 읽기의 수식 결과 채움과 엔진 선적재. 조판 포트와, 렌더 스택의 텍스트 측정이 유효 판정에 쓰는
 * 것과 같은 수식 폰트 정체를 받는다(PresentationModule single).
 */
 single {
 FormulaOpenFill(typesetter = get(), fonts = get())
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
 * - [LayoutEngine] — reflow / 격상 / EphemeralPage 자동 생성·소멸 책임 위임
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
 logger = get(),
 formulaTypesetter = get(),
 validator = get(),
 pageTranslation = get(),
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
 * # scoped 정책
 *
 * - **scoped**: EditorDependencies — scope close에 묶이는 SSoT
 * - 렌더 스택(측정 사슬 · 레이아웃 엔진 · sub-renderer · 파이프라인)은 [RenderStackAssembler] 가 scope 안에서 한 번
 * 조립하고 EditorDependencies 가 필요한 부분만 담으므로 결과적으로 EditorDependencies 와 운명을 같이함
 * (ImageBitmapCache 는 앱 수명 single 이라 스코프와 무관하게 공유)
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
 * Document를 parametersOf로 전달받아 [RenderStackAssembler.assemble] 로 렌더 스택을 조립합니다 — PDF 내보내기 ·
 * 썸네일 생성과 같은 조립이며, 편집 화면만 앱 수명 이미지 비트맵 캐시(화면 원본 비트맵과 같은 인스턴스)를 넘깁니다.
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
 // 렌더 스택 조립 — 측정 풀은 정준 72f, 래스터 풀(화면 dpi)은 텍스트 렌더러가 렌더 시점의 매체 문맥 dpi 로
 // 만든다. 이 scope 는 화면 dpi 를 산출하지 않는다 — 렌더 경로의 dpi 출처는 콘텐츠 캔버스의 매체 문맥 하나다.
 // 조립 안에서 재-layout 을 채택한다 — 이 scope 의 문서 SSoT 는 laid-out 산출(stack.document)이다.
 val imageBitmapCache: ImageBitmapCache = get() // 앱 수명 single — 화면 원본 비트맵과 같은 인스턴스
 val stack = get<RenderStackAssembler>().assemble(document, imageBitmapCache)

 // ViewportManagerImpl (ViewportCalculator + InputCoordinateResolver ISP 분리)
 // 페이지 배열 축마다 불변 인스턴스 하나가 두 interface 를 함께 구현. EditorCanvas 는
 // ViewportCalculator 에만, 입력 계층은 InputCoordinateResolver 에만 의존 (ISP).
 val viewportManagers = com.starpiece.typen.core.layout.PageFlowAxis.entries.associateWith { axis ->
 com.starpiece.typen.core.rendering.ViewportManagerImpl(axis)
 }

 EditorDependencies(
 document = stack.document,
 layoutEngine = stack.layoutEngine,
 strokeRenderer = stack.strokeRenderer,
 shapeRenderer = stack.shapeRenderer,
 imageRenderer = stack.imageRenderer,
 screenOriginalBitmaps = imageBitmapCache,
 renderingPipeline = stack.pipeline,
 viewportCalculators = viewportManagers,
 inputCoordinateResolvers = viewportManagers,
 elementPagePlacement = get()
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
 * - fragmentLayoutFill — 붙여넣기 준비의 조각 결과 채움([FlowFragmentLayoutFill.fillInvalid]) — root Koin 의 조판 포트 ·
 *   폰트 정체(편집 화면 열기의 결과 채움과 같은 인스턴스)로 묶는다. 생성자 기본값(항등)이 있어 여기서 빠뜨리면 붙여넣기
 *   채움만 조용히 사라진다 — `FormulaWiringSourceGateTest` 가 이 결선을 고정한다.
 *
 * 만든 ViewModel 을 편집 비트맵 캐시([ImageBitmapCache])의 지금 세션으로 알리고(`begin` — 표지는 ViewModel 의 원본 조회
 * `bodies`), 해제될 때(백 스택에서 빠질 때) 그 세션을 끝내도록(`release`) 생성 때 한 번 등록한다 — Activity 재생성은
 * ViewModel 이 살아 같은 원본 키를 쓰므로 다시 시작하지도 끝내지도 않는다. 화면 쪽에서 진입마다 같은 키로
 * 등록하면 `addCloseable(key, …)` 가 앞 등록을 닫으며 바꿔 재생성마다 비우게 되므로 여기서 한 번만 한다.
 *
 * @param deps [EditorDependencies] 인스턴스 (Editor scope 의 SSoT 의존성 묶음).
 * @param itemId 저장 대상 [com.starpiece.typen.domain.library.model.LibraryItem.id]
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
 fragmentLayoutFill = run {
 val fragmentFill = FlowFragmentLayoutFill(FormulaLayoutFill.create(get<FormulaTypesetter>()))
 val fonts = get<FormulaFontIdentity>()
 val fill: (FlowFragment) -> FlowFragment = { fragment -> fragmentFill.fillInvalid(fragment, fonts) }
 fill
 },
 ).also { editorViewModel ->
 // 편집 세션 표지 = 이 ViewModel 의 원본 조회(화면 매체 문맥의 bodies 와 같은 인스턴스) — 생성 때 시작, 해제 때 끝낸다
 val imageBitmapCache = get<ImageBitmapCache>()
 imageBitmapCache.begin(editorViewModel.bodies)
 editorViewModel.addCloseable(BITMAP_CACHE_RELEASE_KEY, AutoCloseable { imageBitmapCache.release(editorViewModel.bodies) })
 }
 }

 //
 // FormulaPanelViewModel — (EditorViewModel, FormulaTypesetter, FormulaOpenFill 선적재, Logger) 의존. 수식 편집 패널의 상태
 // 보유자 — 편집 화면이 parametersOf(editorViewModel) 로 얻는다(ADR-0289).
 viewModel { (editorViewModel: EditorViewModel) ->
 val openFill: FormulaOpenFill = get()
 com.starpiece.typen.application.formula.FormulaPanelViewModel(
 editor = editorViewModel,
 typesetter = get(),
 warmUpEngine = openFill::warmUpEngine,
 logger = get(),
 )
 }

 //
 // ShapeViewModel — (ShapeEngine, EditorViewModel, ElementPagePlacement, ImageCropGeometry, ElementPageTranslation, Logger) 의존.
 viewModel { (editorViewModel: EditorViewModel) ->
 com.starpiece.typen.application.viewmodel.ShapeViewModel(
 shapeEngine = get(),
 editorViewModel = editorViewModel,
 placement = get(),
 cropGeometry = get(),
 pageTranslation = get(),
 logger = get(),
 )
 }

 /**
 * HandwritingViewModel factory 등록
 *
 * # 책임 (EditorInputLayer(stroke 경로) 본문 결선)
 *
 * [com.starpiece.typen.application.viewmodel.HandwritingViewModel]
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
 * - [Logger] — DI 의 로깅 포트(`logger = get()`). 획 · 지우개 진행과 실패를 남긴다.
 *
 * @param editorViewModel [EditorViewModel] 인스턴스 (호출 site 가 parametersOf 로 전달).
 */
 viewModel { (editorViewModel: EditorViewModel) ->
 com.starpiece.typen.application.viewmodel.HandwritingViewModel(
 editorViewModel = editorViewModel,
 logger = get(),
 )
 }

 // ImageViewModel — (ImageEngine, EditorViewModel, ContentResolver, ImageIntake, ImageLodEncoder, ElementPagePlacement, ImageCropGeometry, Logger) 의존.
 // SAF Content URI 에서 읽은 원본 바이트는 현재 문서의 본문 저장소에 고정되고, 문서에는 원본 키와 LOD 가 실린다.
 viewModel { (editorViewModel: EditorViewModel) ->
 val context = androidContext()
 com.starpiece.typen.application.viewmodel.ImageViewModel(
 imageEngine = get(),
 editorViewModel = editorViewModel,
 contentResolver = context.contentResolver,
 imageIntake = get(),
 imageLodEncoder = get(),
 placement = get(),
 cropGeometry = get(),
 logger = get(),
 )
 }

}

/** 편집 ViewModel 해제에 붙이는 편집 비트맵 캐시 세션 해제의 키 — ViewModel 하나에 한 번 등록한다. */
private const val BITMAP_CACHE_RELEASE_KEY = "com.starpiece.typen.di.EditorBitmapCacheRelease"
