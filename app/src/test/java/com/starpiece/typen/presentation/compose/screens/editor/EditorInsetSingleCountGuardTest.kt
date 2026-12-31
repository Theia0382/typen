package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.core.document.formula.UnavailableFormulaTypesetter
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.core.storage.serializer.DocumentSerializer
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.testing.serialize
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.document.body.BodyOrigins
import java.io.File
import com.starpiece.typen.core.document.body.BodyStore
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.di.dataModule
import com.starpiece.typen.di.domainModule
import com.starpiece.typen.di.presentationModule
import com.starpiece.typen.di.viewModelModule
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.formula.FormulaTypesetter
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.compose.KoinContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import com.starpiece.typen.saveDocument
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.body.MemoryBodyStore

/**
 * systemBars 인셋 이중 계상 회귀 가드 — 실 `EditorScreenHost` 조립 위에서 콘텐츠 원점 4변을
 * 실측한다.
 *
 * # 무엇을 재는가
 *
 * `EditorScreenHost` 의 외부 `Scaffold`(`contentWindowInsets = systemBars ∪ ime`, `topBar` 보유) 가
 * 내어준 `padding` 만큼 편집 화면(본문과 Snackbar 를 담은 루트 Box)이 줄어든다.
 * 그 아래의 노드가 창 인셋을 여백으로 **다시** 계상하면 콘텐츠 원점이 인셋 1회분만큼 밀린다. 호스트
 * 경계가 `consumeWindowInsets(padding)` 로 소비를 신고하므로 하류의 인셋 여백은 소비분을 빼고 0 이
 * 된다. 이 가드는 그 결과의 **행동**(실제 기하)을 재며, 소스 텍스트가 아니라 실노드 bounds 를 읽는다.
 * 아래 systemBars 4변 오라클은 ime 가 미주입(`buildInjectedInsets` 기본 인자 `imeBottomPx = 0`)
 * 상태에서 성립한다 — ime leg 는 별도 `@Test` 로 분리돼 있다.
 *
 * # 오라클 — 독립 리터럴 4변
 *
 * 4변 비대칭 인셋을 주입한다 (statusBars top=40px, navigationBars left=10 / right=20 /
 * bottom=30px → systemBars = L10 / T40 / R20 / B30). 비대칭이라 변 뒤바뀜 오류도 검출한다.
 * 기대값은 forward 산식 재유도가 아닌 독립 리터럴이다 (replica false-green 차단):
 *
 * | 변 | 단일 계상 기대 | 이중 계상 시 |
 * |----|----------------|--------------|
 * | top | 40 + 64 = 104dp | 2×40 + 64 = 144dp |
 * | left | 10dp | 20dp |
 * | right | 1280 − 20 = 1260dp | 1240dp |
 * | bottom | 1280 − 30 = 1250dp | 1220dp |
 *
 * 64 는 M3 `TopAppBar` 표준 높이의 독립 리터럴이고, 1280 은 qualifiers 가 정한 root 크기다 —
 * 두 전제(root 1280dp × 1280dp, 밀도 1.0)를 단언으로 봉인해야 기대값 리터럴이 조용히 따라
 * 움직이지 않는다. 두 전제 모두 이 클래스가 자급하고(root 크기·밀도 1.0 단언), 밀도 1.0 은
 * [WindowInsetsInjectionProbeTest] 도 별도로 봉인한다 — 본가드만 config 가 갈려도 하네스
 * 고장(프로브 RED)과 무관하게 이 클래스 안에서 즉시 드러난다. TabRow 폭이 패널 폭과 같다는
 * 우변 측정 전제도 같은 방식으로 단언 봉인한다. 4변을 개별 단언으로 끊지 않고 편차를 모아 한
 * 번에 보고하므로, 실패 시 어느 변이 얼마나 어긋났는지가 한 번에 드러난다.
 *
 * # RED 실측 (재현 절차)
 *
 * 편집 화면 아래에는 창 인셋을 여백으로 더하는 노드가 없어, `EditorScreenHost` 의
 * `.consumeWindowInsets(padding)` 1행만 되돌리면 이 클래스는 GREEN 이다. 재계상 회귀의 재현은 그 1행을
 * 되돌린 채 `EditorScreen` 루트 Box 의 modifier 에 `.windowInsetsPadding(WindowInsets.systemBars)` 를
 * 더하는 변이다 — systemBars leg 가 top 144dp / left 20dp / right 1240dp / bottom 1220dp 로 4변 전건
 * FAIL 하고, ime leg 도 bottom 950dp 로 FAIL 한다. 소비 신고 1행을 둔 채 같은 여백만 더하면 두 테스트가
 * 모두 GREEN 이다 — 소비 신고가 하류 재계상을 막는 경계라는 증거다. `git diff -- app/src/main` 이 그
 * 변이만 보여야 유효한 채록이다.
 *
 * ime leg(아래 별도 `@Test`)는 외부 `Scaffold` 의 `contentWindowInsets` 에서
 * `.union(WindowInsets.ime)` 1행만 되돌리고(`ScaffoldDefaults.contentWindowInsets` 단독으로) 재실행하면
 * bottom 이 980dp 대신 1250dp 로 FAIL 한다 — ime 가 애초에 계상되지 않는 상태다.
 *
 * # 조립 경계
 *
 * 실 `dataModule`/`domainModule`/`presentationModule`/`viewModelModule` 을 그대로 싣고, 호스트가
 * Koin(`koinInject`)으로 resolve 하는 경계 심볼만 fake 로 대체한다 (`LibraryRepository` /
 * `FileManager` / `DocumentSerializer` / `applicationScope`). `EditorDependencies`·
 * `EditorViewModel` 등 editor 내부 그래프는 전부 실물이다 — 조립이 프로덕션 결선의 replica 로
 * 전락하지 않게 하는 경계가 이것이다.
 *
 * [FakeDocumentSerializer] 가 JSON decode 를 **0회** 수행하는 것은 의도된 조립 조건이다 — 역직렬화는
 * 이 가드의 검증 대상이 아니므로(직렬화 계약은 typen 계열 테스트 소관) 경계 심볼로 잘라낸다.
 *
 * 복구 사슬 2 store([SaveFailureStore]/[RecoverySnapshotStore])는 실물이다. 실 구현은 기록 · 사이드카
 * 존재를 파일 시스템으로 직접 판정하므로(가짜 [FileManager] 와 무관) 이 조립에서는 저장 실패 기록도
 * 제시할 복구 스냅샷도 없다 — 진입은 표준 편집 진입이고, 복구 사슬은 인셋 기하에 기여하지 않는다.
 *
 * # 진입 경로의 스레드 전제
 *
 * 호스트는 진입 동안 IO 에서 끝나는 작업(문서 로드 · 저장 실패 기록 조회)을 기다린다. 그 결과를
 * 메인 스레드에서 반영하지 않으면(ui-assembly Spec UI-INV7 위반), Compose 테스트 하니스의 기본 effect
 * 디스패처(`UnconfinedTestDispatcher`)가 재개를 IO 스레드에서 이어 가며 그 자리에서 snapshot apply
 * 통지를 보내, 재합성 · 레이아웃 변경이 IO 스레드에서 돌 수 있다. 그때 이 클래스는 인셋과 무관하게
 * `CalledFromWrongThreadException`(`ViewRootImpl.checkThread`)과 해체 시 `SlotTable` 인덱스 예외로
 * 간헐적으로 무너진다(테스트 스레드의 가상 시계 전진과의 경합이라 실행마다 달라진다). 그 규칙의
 * 결정론적 가드는 [CompositionMainResumeGuardTest] 다.
 *
 * @see WindowInsetsInjectionProbeTest 인셋 주입 하네스 자기진단 (밀도 1.0 전제 봉인)
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorInsetSingleCountGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val fakeItem = LibraryItem(
        id = ITEM_ID,
        displayName = "inset-guard",
        sourceUri = "/dev/null/inset-guard.typen",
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

    private class FakeFileManager : FileManager {
        override suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit) = Unit
        override suspend fun <T> readFile(path: String, reader: (File) -> T): T = reader(File(path))
        override suspend fun deleteFile(path: String) = Unit
        override suspend fun fileExists(path: String): Boolean = true

        override suspend fun moveReplacing(src: File, dst: File) = Unit
    }

    /** JSON decode 0회 — 클래스 KDoc "조립 경계" 참조. 최소 유효 Document 를 도메인 팩토리로 공급한다. */
    private class FakeDocumentSerializer : DocumentSerializer {
        override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
        override fun open(file: File, mode: OpenMode): OpenedDocument = OpenedDocument(Document.createEmpty(), MemoryBodyStore())
    }

    /**
     * 테스트 간 coroutine 위생(누수 방지). 취소의 **정본 시점은 [cancelApplicationScope] 의
     * `@After`** 이며, 여기 남은 취소는 `@After` 가 돌지 못한 경로(setUp 중 예외 등)를 위한
     * 멱등 이중 안전망이다 — [CoroutineScope.cancel] 은 이미 취소된 scope 에 무해하다.
     */
    private fun startTestKoin() {
        previousApplicationScope?.cancel()
        try {
            stopKoin()
        } catch (e: Exception) {
            // TypenApplication.onCreate 자동 startKoin 이 아직 없는 경우 — 무시
        }
        val edgeModule = module {
            single<LibraryRepository> { FakeLibraryRepository(fakeItem) }
            single<FormulaTypesetter> { UnavailableFormulaTypesetter() }
            single<FileManager> { FakeFileManager() }
            single<DocumentSerializer> { FakeDocumentSerializer() }
            single<CoroutineScope>(named("applicationScope")) {
                CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).also { previousApplicationScope = it }
            }
        }
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(dataModule, domainModule, presentationModule, viewModelModule, edgeModule)
        }
    }

    /**
     * composition 해체 **전에** `applicationScope` 를 비운다 — `@Rule`([composeTestRule]) 의
     * 해체는 `@After` 뒤에 돌므로 여기가 해체 시점 잔존 coroutine 을 0 으로 만드는 자리다(coroutine
     * 위생 조치). `stopKoin()` 은 여기서 부르지 않는다 — 아직 살아
     * 있는 composition 의 `KoinContext` 가 닫힌 root scope 를 참조하게 되기 때문이며, Koin 정리는
     * 다음 [startTestKoin] 의 `stopKoin()` 이 계속 담당한다.
     */
    @After
    fun cancelApplicationScope() {
        previousApplicationScope?.cancel()
        previousApplicationScope = null
    }

    /**
     * systemBars = statusBars ∪ navigationBars → L10 / T40 / R20 / B30 (비대칭).
     *
     * [imeBottomPx] 가 0 이면(기본값) ime 를 아예 심지 않는다 — 기존 systemBars 4변 leg 는 이
     * 기본값 경로로 무변경 호출을 유지한다. 0 이 아니면 ime bottom 인셋을 표출 상태로 심는다.
     */
    private fun buildInjectedInsets(imeBottomPx: Int = 0): WindowInsetsCompat =
        PageNavigationGuardHarness.imeInsets(bottomPx = imeBottomPx, systemBars = true)

    @Test
    fun `실 EditorScreenHost 조립에서 주입 systemBars 인셋이 4변 모두 단일 계상된다`() {
        startTestKoin()

        lateinit var capturedView: View
        // KoinContext — koin-compose 의 LocalKoinScope 기본값은 JVM-static 캐시라, 같은 worker 에서
        //   startKoin/stopKoin 을 반복하는 호스트 테스트가 둘 이상이면 닫힌 root scope 를 물려받는다
        //   (PageNavigationGuardHarness.hostEditor KDoc 참조). 오라클·조립 경계는 불변이다.
        val koin = GlobalContext.get()
        composeTestRule.setContent {
            KoinContext(context = koin) {
                CompositionLocalProvider(
                    LocalTextClipboardHost provides FailingTextClipboardHost,
                    LocalElementClipMarker provides InertElementClipMarker,
                ) {
                    capturedView = LocalView.current
                    EditorScreenHost(itemId = ITEM_ID, onNavigateUp = {})
                }
            }
        }
        composeTestRule.waitForIdle()

        // 3단 Row 의 첫 열(PageThumbnailPanel LazyColumn) 이 나타나면 실 EditorScreen 진입 완료다.
        val thumbnailPanelMatcher =
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodes(thumbnailPanelMatcher).fetchSemanticsNodes().isNotEmpty()
        }

        // 리스너 등록 완료 후 주입 — 순서가 뒤집히면 위음성(주입 미반영 GREEN)이 된다.
        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(capturedView, buildInjectedInsets())
        }
        composeTestRule.waitForIdle()

        val rootBounds = composeTestRule.onRoot().getUnclippedBoundsInRoot()
        assertWithMessage("전제 — root 폭이 qualifiers 가 정한 ${ROOT_SIZE_DP}dp 가 아니다")
            .that((rootBounds.right - rootBounds.left).value.toDouble())
            .isWithin(TOLERANCE_DP).of(ROOT_SIZE_DP)
        assertWithMessage("전제 — root 높이가 qualifiers 가 정한 ${ROOT_SIZE_DP}dp 가 아니다")
            .that((rootBounds.bottom - rootBounds.top).value.toDouble())
            .isWithin(TOLERANCE_DP).of(ROOT_SIZE_DP)
        // 밀도 전제는 WindowInsetsInjectionProbeTest 가 별도 클래스에서 봉인하지만, root 크기
        // 전제(위 두 단언)와 대칭으로 이 클래스 자신도 자급한다 — 본가드 config 만 따로 바뀌어도
        // (프로브는 GREEN 인 채) px 주입값과 dp 기대 리터럴을 잇는 전제가 이 클래스 안에서 감지된다.
        assertWithMessage("전제 — 밀도가 1.0 이 아니다(qualifiers=mdpi) — px 주입 리터럴과 dp 기대값을" +
            " 잇는 유일한 전제이며, 무너지면 4변 오라클 전체가 조용히 어긋난다")
            .that(composeTestRule.density.density.toDouble())
            .isWithin(0.0001).of(1.0)

        val panelBounds = composeTestRule.onAllNodes(thumbnailPanelMatcher)
            .fetchSemanticsNodes().first().boundsInRoot
        // 우변은 3단 Row 의 마지막 열(ToolbarPanel) — TabRow 폭 = 패널 폭이므로 마지막 탭 right = Row right.
        val tabNodes = composeTestRule
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .fetchSemanticsNodes()
        assertWithMessage("전제 — ToolbarPanel 탭 노드를 찾지 못했다 (우변 측정 불가)")
            .that(tabNodes).isNotEmpty()
        // 우변 프록시 측정의 전제 — 탭 노드 union 폭이 ToolbarPanel 폭(`EditorScreen.kt` 의
        // ToolbarPanel 열 `.width(240.dp)`)과 같아야 마지막 탭 right 가 패널 우변을 대표한다.
        // 독립 리터럴과 직접 대조해 그 전제를 단언으로 봉인한다.
        with(composeTestRule.density) {
            val tabRowWidthDp = (
                tabNodes.maxOf { it.boundsInRoot.right } - tabNodes.minOf { it.boundsInRoot.left }
                ).toDp().value.toDouble()
            assertWithMessage(
                "전제 — TabRow 폭(${tabRowWidthDp}dp) 이 ToolbarPanel 폭(${TOOLBAR_PANEL_WIDTH_DP}dp)" +
                    " 과 다르다 — 우변 프록시 측정(탭 노드 최대 right)이 패널 우변을 대표하지 못한다"
            ).that(tabRowWidthDp).isWithin(TOLERANCE_DP).of(TOOLBAR_PANEL_WIDTH_DP)
        }

        val deviations = mutableListOf<String>()
        with(composeTestRule.density) {
            fun check(edge: String, actualDp: Double, expectedDp: Double, doubleCountedDp: Double) {
                if (kotlin.math.abs(actualDp - expectedDp) > TOLERANCE_DP) {
                    deviations += "$edge: 실측 ${actualDp}dp / 단일 계상 기대 ${expectedDp}dp" +
                        " (이중 계상 시 ${doubleCountedDp}dp)"
                }
            }
            check("top", panelBounds.top.toDp().value.toDouble(), 104.0, 144.0)
            check("left", panelBounds.left.toDp().value.toDouble(), 10.0, 20.0)
            check("bottom", panelBounds.bottom.toDp().value.toDouble(), 1250.0, 1220.0)
            check(
                "right",
                tabNodes.maxOf { it.boundsInRoot.right }.toDp().value.toDouble(),
                1260.0,
                1240.0,
            )
        }

        assertWithMessage(
            "systemBars 인셋 이중 계상 회귀 (DOCUNOTE-221) — 호스트 경계의" +
                " consumeWindowInsets(padding) 소비 신고가 없는 채로 편집 화면 아래의 노드가 창 인셋을" +
                " 여백으로 다시 더할 때 나타나는 증상이다." +
                " 어긋난 변:\n" + deviations.joinToString("\n")
        ).that(deviations).isEmpty()
    }

    /**
     * 호스트 외부 `Scaffold` 의 `contentWindowInsets` 가 `WindowInsets.ime` 를 `union` 하는지
     * (D10=A) 실 조립 위에서 재는 회귀 가드. bottom 오라클 4번째 인자는 **이중 계상** 전용
     * 슬롯이다 — `add` 오구현이면 950dp(navBar·ime 단순 합)가 나오지만 그 값은 이중 계상 슬롯의
     * 의미가 아니므로 실패 메시지에만 병기한다.
     *
     * 측정 대상은 `thumbnailPanelMatcher` 노드의 bottom 이며, 이는 `EditorScreen` 의 3단 Row
     * (`PageThumbnailPanel` / 캔버스 / `ToolbarPanel`)에서 캔버스와 형제로 `.fillMaxHeight()`
     * 하므로 캔버스 viewport bottom 을 대표한다는 프록시 전제 위에 성립한다. root 1280dp ×
     * 1280dp·밀도 1.0 전제는 위 systemBars leg 가 단언으로 봉인한다 — 이 leg 는 그 봉인을
     * 재사용하며 별도로 다시 단언하지 않는다.
     */
    @Test
    fun `실 EditorScreenHost 조립에서 ime 인셋이 bottom 에 union 으로 반영된다`() {
        startTestKoin()

        lateinit var capturedView: View
        val koin = GlobalContext.get()
        composeTestRule.setContent {
            KoinContext(context = koin) {
                // 위 systemBars leg 와 동형으로 `LocalTextClipboardHost` 를 provide 한다 —
                //   `EditorScreenHost` 를 호스팅하는 모든 사이트의 provide 의무(TextClipboardHost.kt
                //   의 fail-fast 기본값)는 이 leg 에도 그대로 적용된다.
                CompositionLocalProvider(
                    LocalTextClipboardHost provides FailingTextClipboardHost,
                    LocalElementClipMarker provides InertElementClipMarker,
                ) {
                    capturedView = LocalView.current
                    EditorScreenHost(itemId = ITEM_ID, onNavigateUp = {})
                }
            }
        }
        composeTestRule.waitForIdle()

        val thumbnailPanelMatcher =
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodes(thumbnailPanelMatcher).fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(capturedView, buildInjectedInsets(imeBottomPx = IME_BOTTOM_PX))
        }
        composeTestRule.waitForIdle()

        val panelBounds = composeTestRule.onAllNodes(thumbnailPanelMatcher)
            .fetchSemanticsNodes().first().boundsInRoot

        val deviations = mutableListOf<String>()
        with(composeTestRule.density) {
            fun check(edge: String, actualDp: Double, expectedDp: Double, doubleCountedDp: Double) {
                if (kotlin.math.abs(actualDp - expectedDp) > TOLERANCE_DP) {
                    deviations += "$edge: 실측 ${actualDp}dp / union 기대 ${expectedDp}dp" +
                        " (ime 이중 계상 시 ${doubleCountedDp}dp — add 오구현 시엔 950dp)"
                }
            }
            check("bottom", panelBounds.bottom.toDp().value.toDouble(), 980.0, 680.0)
        }

        assertWithMessage(
            "ime bottom(300px) 이 호스트 contentWindowInsets 에 union 반영되지 않았다 (D10=A)." +
                " 어긋난 변:\n" + deviations.joinToString("\n")
        ).that(deviations).isEmpty()
    }

    private companion object {
        private const val ITEM_ID = "00000000-0000-4000-8000-000000000221"

        /** qualifiers `w1280dp-h1280dp` 가 정한 root 크기 — 기대값 리터럴의 기준면 고정용 전제. */
        private const val ROOT_SIZE_DP = 1280.0

        /** ToolbarPanel 폭 — 독립 리터럴(`EditorScreen.kt` 의 ToolbarPanel 열 `.width(240.dp)`). */
        private const val TOOLBAR_PANEL_WIDTH_DP = 240.0

        /** ime leg 주입 bottom(px) — 표출 상태(visible=true)로 심는다. */
        private const val IME_BOTTOM_PX = 300

        /**
         * companion(=Robolectric 샌드박스 classloader 수명) 에 둬야 두 `@Test` 인스턴스에 걸쳐
         * 살아남는다 — 인스턴스 필드였다면 JUnit 이 매 `@Test` 마다 새 클래스 인스턴스를 만들어
         * 이전 scope 참조를 잃는다.
         */
        private var previousApplicationScope: CoroutineScope? = null

        /** 레이아웃 정수화 여유 (밀도 1.0 에서 ±1px). 기대값 재유도에 쓰지 않는다. */
        private const val TOLERANCE_DP = 1.0
    }
}
