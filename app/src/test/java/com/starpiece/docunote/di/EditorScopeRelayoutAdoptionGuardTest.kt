package com.starpiece.docunote.di

import com.starpiece.docunote.domain.document.body.BodyStore
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.fixtures.assertDisplayConservation
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import com.starpiece.docunote.presentation.layout.CanonicalLayoutDpi
import com.starpiece.docunote.presentation.layout.PaintPoolRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.parameter.parametersOf
import org.koin.core.scope.Scope
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.InputStream
import java.io.OutputStream
import com.starpiece.docunote.saveDocument
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.MemoryBodyStore

/**
 * Editor 진입점의 **행위** 재-layout 채택 가드 (ADR-0038 규정 1) — `ViewModelModule` 의 scoped
 * `EditorDependencies` factory 와 `viewModel` factory 를 Koin 실그래프 위에서 그대로 실행해,
 * scope 엔진 격자로 재-layout 된 문서가 [EditorViewModel] 의 초기 문서로 실제 채택됐는지를
 * 값·형상으로 관측한다.
 *
 * # 감시 대상 결선 (`ViewModelModule.kt`)
 *
 * - W1 `val laidOutDocument = layoutEngine.layoutDocument(document)` — scope 엔진 격자
 *   재-layout 수행.
 * - W2 `EditorDependencies(document = laidOutDocument, ...)` — 재-layout 산출 채택.
 * - W3 `initialDocument = deps.document` — VM 초기 문서 = 채택 산출.
 *
 * W1·W2 는 [EditorLoadWiringSourceGateTest] 가 소스 텍스트 정규식으로도 pin 하지만, **W3 은
 * 어떤 게이트도 pin 하지 않는다** — 이 클래스의 고유 커버리지다.
 *
 * # 실행 경로 — 프로덕션 결선 그 자체 (replica 금지)
 *
 * `EditorContent` 의 `getOrCreateScope` → scoped `EditorDependencies` 해상 → `koinViewModel(parameters = …)`
 * 결선 형태를 그대로 재현한다: 실 4모듈(`dataModule` /
 * `domainModule` / `presentationModule` / `viewModelModule`) 을 기동하고, `koin.getOrCreateScope`
 * 로 editor scope 를 얻어 scoped `EditorDependencies` 람다를 해상한 뒤, `koin.get` 으로
 * `viewModel { (deps, itemId) -> ... }` factory 정의를 해상한다. koin-android 의 `viewModel` DSL
 * 은 순수 factory 로 등록되므로 Compose 호스팅 없이 이 두 결선을 그대로 태울 수 있다.
 * `installDocument`/`dispatch` 는 호출하지 않는다 — [EditorViewModel] 의 초기 `_document` 는
 * 생성자 인자 그 자체이므로, 생성 직후 `vm.document.value` 가 곧 "VM 초기 Document" 다.
 * `EditorScreenHost` 의 install 결선을 손으로 재현하는 것은 프로덕션 조립의 replica 이므로
 * 금지한다 — 그 구간의 증거는 소스 게이트와 실기기 N5 소관이다.
 *
 * # 오라클 (5축, 순서 고정)
 *
 * ⑸ 를 가장 먼저 재는데, 이 전제가 깨진 채 ⑵⑶⑷ 를 재면 [EditorViewModel] 이 아닌 다른 객체의
 * 불변식을 재게 되기 때문이다.
 *
 * 1. ⑸ `deps.document === vm.document.value` — W2→W3 결선의 값 관측(동일 인스턴스).
 * 2. ⑴ `vm.document.value !== document`(입력) — 재-layout 산출은 새 인스턴스.
 * 3. ⑵ 산출 chain 의 owner `PermanentPage.ephemeralPageIds` 가 비공집합 — 입력 chain 공집합에서
 *    실제로 자식 chain 이 생성됐다.
 * 4. ⑶ `vm.document.value.pages.size >= 2` — 자기 격자 재-layout 이 실제 overflow 를 냈다.
 * 5. ⑷ 선행 단언 두 종 — 문단당 `getLineLayout(...).lines.size >= 2`(픽스처가 실제로 다중
 *    line 을 만들었는지) 와 첫 자식 `EphemeralPage.flowRange.startCharInPara > 0`(그 페이지의
 *    시작점이 문단 경계가 아니라 문단 **중간**인지) — 를 확인한 뒤,
 *    [assertDisplayConservation] 으로 표시 경계 보존(I-LE3)을 검사한다: 부모·전 자식의
 *    `computePageTextSlice` 가 문단별로 서로소·완비이고, 부모↔첫 자식 이음매가 연속임을
 *    같은 엔진의 두 질의(`computePageTextSlice`/`getLineLayout`) 간 자기정합으로 확인한다 —
 *    [ThumbnailRenderingStackFactoryRelayoutGuardTest] 의 XP-2 ⑷ 동형(`stack.document`/
 *    `stack.layoutEngine` 을 `vm.document.value`/`deps.layoutEngine` 로 치환).
 *
 * ⑴~⑶ 의 기대값은 구조 불변식·리터럴이다. 선행 단언 두 종은 픽스처가 mid-paragraph 페이지
 * 걸침을 실제로 만들었는지의 조건 단언이다. ⑷ 의 기대값은 리터럴이 아니라 같은 엔진의 자기정합
 * 불변식이다 — `layoutDocument` 를 재호출해 기대값을 만드는 forward-formula replica 는 아니다.
 *
 * # mutation 유효성
 *
 * 이 가드는 현행 코드가 이미 GREEN 인 성격이라 pre-fix RED 가 성립하지 않는다. 대신 국소 mutation
 * 으로 유효성을 실측했다 — W3(`initialDocument = deps.document` → `Document.createEmpty()`)를
 * 대입하면 ⑸(`deps.document isSameInstanceAs vm.document.value`)가 즉시 RED 다(단언 순서상
 * 최선두라 ⑴~⑷ 는 도달하지 않는다). 이 축은 어떤 소스 게이트도 pin 하지 않으므로 이 가드의 고유
 * 가치다. W1(`val laidOutDocument = layoutEngine.layoutDocument(document)` → `document`)를
 * 대입하면 ⑴(`vm.document.value isNotSameInstanceAs document`)가 즉시 RED 다(Truth 는 첫 실패
 * 단언에서 throw 하므로 ⑵~⑷ 는 도달하지 못했으나, `laidOutDocument` 가 입력과 동일 인스턴스가
 * 되면 정의상 ⑵⑶ 도 성립할 수 없다) — 같은 mutation 에서 소스 게이트
 * (`EditorLoadWiringSourceGateTest.editorDependenciesScopedFactoryReturnsTheRelaidDocument`)도
 * 동시에 RED 다. 두 mutation 모두 국소 변경 직후 실행해 RED 를 관측하고 즉시 원복했다(원복 후
 * `git diff -- app/src/main` 공집합 확인) — 재현 절차는 선례 [EditorInsetSingleCountGuardTest] 의
 * "pre-fix RED 실측" 절과 동형이다.
 *
 * # 미커버 구간
 *
 * - 이 클래스는 `koin.get` 으로 root factory 를 직접 해상한다. 프로덕션은 `EditorContent` 의
 *   `koinViewModel(parameters = …)` + `ViewModelStore` 경로다 — 정의 실행은 동일하나
 *   **해상 경로는 미커버**다.
 * - `installDocument` 결선(`EditorScreenHost.kt` 의 `DisposableEffect(editorViewModel, document)`
 *   블록 — `installDocument` 호출 및 no-op 분기의 `adoptRelayout` 호출 포함)은 설계상 **의도적
 *   미커버**다(위 실행 경로 절 — replica 금지). 그 구간의 증거는 [EditorLoadWiringSourceGateTest]
 *   3건 + 실기기 N5 가 소유한다.
 * - `adoptRelayout(document, layoutEngine)` 의 2번째 인자가 트리거하는
 *   `editorEngine.rebindLayoutEngine(...)` 호출도 위와 같은 미커버 구간(`EditorScreenHost` 의
 *   no-op 분기)에 있다 — 이 가드는 `installDocument` 를 호출하지 않으므로 그 분기 자체에
 *   도달하지 않는다. 그 증거는 [EditorLoadWiringSourceGateTest] 의 T-12e ⑴(호출부 결선) +
 *   `EditorEngineRebindWiringSourceGateTest` 의 T-12e ⑵(본문 안 순서) + 실기기 N5 가 소유한다.
 *
 * # 조립 경계
 *
 * 실 4모듈을 그대로 싣고, [LibraryRepository] 만 fake 로 대체한다. `FileManager`/
 * `DocumentSerializer` 는 이 가드가 로드 흐름을 태우지 않아(문서를 인자로 직접 넘김) 불필요하고,
 * `applicationScope`(`DataModule` 의 `named("applicationScope")` `CoroutineScope` 정의,
 * `SupervisorJob() + Dispatchers.IO`)는 유일 실소비자인 [LibraryRepository] 구현
 * (`LocalLibraryRepository` 의 `applicationScope` 인자 —
 * `applicationScope = get(named("applicationScope"))`)을 fake 가 대체하므로 이 그래프에서
 * 아무도 해상하지 않아 override 를 생략한다 — [EditorInsetSingleCountGuardTest] 의 4-item
 * edge 세트보다 좁다. `SaveFailureStore` 는 override 없이 실물(`MarkerFileSaveFailureStore`,
 * `DataModule` 의 `named("saveFailureJson")` `Json` 정의와 그 소비 2곳 경유)로 해상되며,
 * VM 정의(`ViewModelModule` 의 `saveFailureStore = get<SaveFailureStore>()` 결선)가 이를
 * 소비한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorScopeRelayoutAdoptionGuardTest : BaseTest() {

    private lateinit var scope: Scope

    private val fakeItem = LibraryItem(
        id = ITEM_ID,
        displayName = "relayout-guard",
        sourceUri = "/dev/null/relayout-guard.dnote",
        createdAt = 0L,
        modifiedAt = 0L,
    )

    private class FakeLibraryRepository(private val item: LibraryItem) : LibraryRepository {
        override fun observeAll(): Flow<List<LibraryItem>> = flowOf(listOf(item))
        override suspend fun awaitLoaded() = Unit
        override suspend fun get(itemId: String): LibraryItem? = item
        override suspend fun createDocument(displayName: String?): LibraryItem = item
        override suspend fun delete(itemId: String): Boolean = true
        override suspend fun rename(itemId: String, newName: String): Boolean = true
        override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore) = SaveDocumentOutcome.SAVED
        override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = item
        override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = true
        override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = true
        override suspend fun ensureThumbnail(itemId: String): String? = null
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            stopKoin()
        } catch (e: Exception) {
            // 아직 시작되지 않은 경우 무시
        }
        val edgeModule = module {
            single<LibraryRepository> { FakeLibraryRepository(fakeItem) }
        }
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext<Context>())
            modules(dataModule, domainModule, presentationModule, viewModelModule, edgeModule)
        }
    }

    @After
    fun tearDown() {
        if (::scope.isInitialized) {
            scope.close()
        }
        Dispatchers.resetMain()
    }

    /** 저장 chain = EphemeralPage 0건인 과소 chain 문서 — 문단마다 `i % 3` 으로 길이를
     * 가변화(반복 2~4회)해 문단당 2~4 line 을 만들고, 페이지 경계가 문단 경계와 주기적으로
     * 맞아떨어지지 않게 해 mid-paragraph 페이지 걸침을 결정론적으로 유도한다.
     * [ThumbnailRenderingStackFactoryRelayoutGuardTest] 의 fixture 동형 — 코드는 비공유
     * 자체 사본이다. */
    private fun underProvisionedDocument(paragraphCount: Int = PARAGRAPH_COUNT): Document {
        val paragraphs = (0 until paragraphCount).map { i ->
            val unit = "문단 $i 오버플로우 검증용 고정 길이 텍스트 내용입니다"
            val repeatCount = (i % 3) + 2
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(
                    Run(
                        id = RunId.generate(),
                        text = unit.repeat(repeatCount),
                        format = TextFormat()
                    )
                )
            )
        }
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs)
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    @Test
    fun editorScopeAdoptsRelaidDocumentAsViewModelInitialDocument() {
        val document = underProvisionedDocument()
        val inputParent = document.pages.first() as PermanentPage
        assertWithMessage("fixture precondition: 입력은 0건 저장 chain 이어야 한다")
            .that(inputParent.ephemeralPageIds).isEmpty()

        val density = ApplicationProvider.getApplicationContext<Context>()
            .resources.displayMetrics.density.toDouble()
        assertWithMessage(
            "전제 — 밀도가 1.0 이어야 한다(qualifiers=mdpi) — scoped factory 의 dpi 파생과 기대값이" +
                " 이 전제 위에서만 성립한다"
        ).that(density).isWithin(0.0001).of(1.0)

        val koin = GlobalContext.get()
        scope = koin.getOrCreateScope("editor-guard-scope", EDITOR_SCOPE_QUALIFIER)
        val deps: EditorDependencies = scope.get { parametersOf(document) }
        val vm: EditorViewModel = koin.get { parametersOf(deps, "guard-item", MemoryBodyStore()) }

        // ⑸ W2→W3 결선의 값 관측 — 조립 산출 = VM 초기 문서 동일 인스턴스.
        assertThat(deps.document).isSameInstanceAs(vm.document.value)

        // ⑴ 재-layout 산출은 입력과 다른 인스턴스다.
        assertThat(vm.document.value).isNotSameInstanceAs(document)

        // ⑵ 입력 chain 공집합 → 산출 chain 비공집합.
        val outputParent = vm.document.value.pages.first { it.id == inputParent.id } as PermanentPage
        assertThat(outputParent.ephemeralPageIds).isNotEmpty()

        // ⑶ 자기 격자 재-layout 이 실제 overflow 를 냈다.
        assertThat(vm.document.value.pages.size).isAtLeast(2)

        // 선행 단언 — 문단당 line.size >= 2 (가변 길이 픽스처가 실제로 다중 line 을 만들었는지).
        val contentArea = deps.layoutEngine.computeContentArea(outputParent.pageSettings)
        val contentWidthEmu = contentArea.right - contentArea.left
        outputParent.flow.paragraphs.forEachIndexed { paraIndex, paragraph ->
            val lineLayout = deps.layoutEngine.getLineLayout(
                document = vm.document.value,
                paragraphId = paragraph.id,
                contentWidthEmu = contentWidthEmu
            )
            assertWithMessage("paraIndex=$paraIndex 의 line layout 이 null 을 반환했다")
                .that(lineLayout).isNotNull()
            assertWithMessage(
                "paraIndex=$paraIndex 가 최소 2 line 이어야 mid-paragraph 페이지 걸침을 " +
                    "결정론적으로 유도한다(실제 ${lineLayout!!.lines.size})"
            ).that(lineLayout.lines.size).isAtLeast(2)
        }

        // 선행 단언 — 첫 자식 EphemeralPage 의 시작점이 문단 경계가 아니라 문단 중간이다.
        val firstChildId = outputParent.ephemeralPageIds.first()
        val firstChild = vm.document.value.pages.first { it.id == firstChildId } as EphemeralPage
        assertWithMessage(
            "첫 자식 EphemeralPage($firstChildId) 의 시작점이 문단 경계에 정렬돼 mid-paragraph " +
                "걸침을 검증하지 못한다(startCharInPara=${firstChild.flowRange.startCharInPara})"
        ).that(firstChild.flowRange.startCharInPara).isGreaterThan(0)

        // ⑷ 표시 경계 보존(I-LE3) — 서로소 + 합집합 + 부모↔첫 자식 이음매 연속.
        assertDisplayConservation(deps.layoutEngine, vm.document.value, outputParent)
    }

    /**
     * G1' — [EditorDependencies.measurementPaintPool]/[EditorDependencies.rasterPaintPool] 의
     * 존재 이유(두 필드 KDoc "가드 관측 전용")를 오라클로 고정한다. 이 scoped factory 결선이
     * 실수로 두 풀의 역할·DPI 를 뒤바꿔 조립해도(예: 측정 풀에 매체 DPI 를 먹이거나 래스터
     * 풀을 정준 DPI 로 고정) 어떤 소스 게이트도 잡지 못하므로 이 값 관측이 유일 커버리지다.
     *
     * measurementPaintPool: role == [PaintPoolRole.MEASUREMENT] ∧ dpi == [CanonicalLayoutDpi.DPI]
     * (72f, 매체 무관 정준 격자). rasterPaintPool: role == [PaintPoolRole.RASTER] ∧
     * dpi == 160f(mdpi qualifier — 위 밀도 전제와 동일 근거, [com.starpiece.docunote.domain.layout.DpiConstants.densityToDpi]).
     */
    @Test
    fun editorDependenciesExposesMeasurementAndRasterPoolsWithCanonicalRoleAndDpi() {
        val document = underProvisionedDocument()
        val koin = GlobalContext.get()
        scope = koin.getOrCreateScope("editor-guard-scope-g1prime", EDITOR_SCOPE_QUALIFIER)
        val deps: EditorDependencies = scope.get { parametersOf(document) }

        assertWithMessage("measurementPaintPool 은 역할이 MEASUREMENT 여야 한다")
            .that(deps.measurementPaintPool.role).isEqualTo(PaintPoolRole.MEASUREMENT)
        assertWithMessage("measurementPaintPool 의 dpi 는 정준 측정 dpi 로 고정돼야 한다")
            .that(deps.measurementPaintPool.dpi).isEqualTo(CanonicalLayoutDpi.DPI)

        assertWithMessage("rasterPaintPool 은 역할이 RASTER 여야 한다")
            .that(deps.rasterPaintPool.role).isEqualTo(PaintPoolRole.RASTER)
        assertWithMessage("rasterPaintPool 의 dpi 는 매체 dpi(mdpi qualifier)여야 한다")
            .that(deps.rasterPaintPool.dpi).isEqualTo(160f)
    }

    private companion object {
        private const val ITEM_ID = "00000000-0000-4000-8000-000000000251"

        /**
         * 문단당 2~4 line(`unit.repeat((i % 3) + 2)`) × 150 문단 ≈ 450 line — 46 line/page
         * 개연 추정치로 10페이지 안팎이라 어떤 실 측정에서도 2페이지를 넘는다(정준 측정
         * dpi=72f · 래스터 mdpi=160f 경로 재실측 pages=11 로 재확인 — 측정 DPI 전환 전과
         * 동일한 쪽수).
         */
        private const val PARAGRAPH_COUNT = 150
    }
}
