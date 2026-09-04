package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.di.dataModule
import com.starpiece.docunote.di.domainModule
import com.starpiece.docunote.di.presentationModule
import com.starpiece.docunote.di.viewModelModule
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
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

/**
 * 중첩 Scaffold systemBars 인셋 이중 계상 회귀 가드 — 실 `EditorScreenHost` 조립 위에서
 * 콘텐츠 원점 4변을 실측한다.
 *
 * # 무엇을 재는가
 *
 * `EditorScreenHost` 의 외부 `Scaffold`(`contentWindowInsets = systemBars ∪ ime`, `topBar` 보유) 가
 * 내어준 `padding` 을 `EditorScreen` 의 내부 `Scaffold`(`topBar`/`bottomBar`/FAB 부재) 가
 * **다시** systemBars 원값으로 계상하면 콘텐츠 원점이 인셋 1회분만큼 밀린다. 호스트 경계가
 * `consumeWindowInsets(padding)` 로 소비를 신고하면 내부 `Scaffold` 의 자기보정
 * (`onConsumedWindowInsetsChanged` → `contentWindowInsets.exclude`) 이 재계상을 0 으로 만든다.
 * 이 가드는 그 결선의 **행동**(실제 기하)을 재며, 소스 텍스트가 아니라 실노드 bounds 를 읽는다.
 * 아래 systemBars 4변 오라클은 ime 가 미주입(`buildInjectedInsets` 기본 인자 `imeBottomPx = 0`)
 * 상태에서 성립한다 — ime leg 는 별도 `@Test` 로 분리돼 있다.
 *
 * # 오라클 — 독립 리터럴 4변
 *
 * 4변 비대칭 인셋을 주입한다 (statusBars top=40px, navigationBars left=10 / right=20 /
 * bottom=30px → systemBars = L10 / T40 / R20 / B30). 비대칭이라 변 뒤바뀜 오류도 검출한다.
 * 기대값은 forward 산식 재유도가 아니라 독립 리터럴이며 `DesignPreviewGeometryReference` 를
 * 인용하지 않는다 (replica false-green 차단):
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
 * # pre-fix RED 실측 (재현 절차)
 *
 * `EditorScreenHost` 의 `.consumeWindowInsets(padding)` **1행만** 되돌리고 이 클래스를 재실행하면
 * top 144dp / left 20dp / right 1240dp / bottom 1220dp 로 4변 전건 FAIL 한다 — 이 가드가 결함을
 * 실제로 본다는 증거이며, `git diff -- app/src/main` 이 그 1행 삭제만 보여야 유효한 채록이다.
 *
 * ime leg(아래 별도 `@Test`)는 외부 `Scaffold` 의 `contentWindowInsets` 에서
 * `.union(WindowInsets.ime)` 1행만 되돌리고(`ScaffoldDefaults.contentWindowInsets` 단독으로) 재실행하면
 * bottom 이 980dp 대신 1250dp 로 FAIL 한다 — ime 가 애초에 계상되지 않는 상태다.
 *
 * # 조립 경계
 *
 * 실 `dataModule`/`domainModule`/`presentationModule`/`viewModelModule` 을 그대로 싣고, 호스트가
 * `GlobalContext` 에서 직접 resolve 하는 경계 심볼만 fake 로 대체한다 (`LibraryRepository` /
 * `FileManager` / `DocumentSerializer` / `applicationScope`). `EditorDependencies`·
 * `EditorViewModel` 등 editor 내부 그래프는 전부 실물이다 — 조립이 프로덕션 결선의 replica 로
 * 전락하지 않게 하는 경계가 이것이다.
 *
 * [FakeDocumentSerializer] 가 JSON decode 를 **0회** 수행하는 것은 의도된 조립 조건이다:
 * manifest+document 순차 `decodeFromStream` 과 `DocumentValidator.validate` 를 한 흐름에서
 * 실행하면 `createComposeRule` 하네스가 `CalledFromWrongThreadException` → `SlotTable` 손상으로
 * 무너지는, 이 가드의 대상과 무관한 환경 상호작용이 있다. 역직렬화 자체는 이 가드의 검증
 * 대상이 아니므로(직렬화 계약은 dnote 계열 테스트 소관) 경계 심볼로 잘라낸다.
 *
 * @see WindowInsetsInjectionProbeTest 인셋 주입 하네스 자기진단 (밀도 1.0 전제 봉인)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorInsetSingleCountGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val fakeItem = LibraryItem(
        id = ITEM_ID,
        displayName = "inset-guard",
        sourceUri = "/dev/null/inset-guard.dnote",
        createdAt = 0L,
        modifiedAt = 0L,
    )

    private class FakeLibraryRepository(private val item: LibraryItem) : LibraryRepository {
        override fun observeAll(): Flow<List<LibraryItem>> = flowOf(listOf(item))
        override suspend fun get(itemId: String): LibraryItem? = item
        override suspend fun createDocument(displayName: String?): LibraryItem = item
        override suspend fun delete(itemId: String): Boolean = true
        override suspend fun rename(itemId: String, newName: String): Boolean = true
        override suspend fun saveDocument(itemId: String, document: Document) = SaveDocumentOutcome.SAVED
        override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = item
        override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = true
        override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = true
        override suspend fun ensureThumbnail(itemId: String): String? = null
    }

    private class FakeFileManager : FileManager {
        override suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit) = Unit
        override suspend fun <T> readStream(path: String, reader: (InputStream) -> T): T =
            reader(ByteArrayInputStream(ByteArray(0)))
        override suspend fun deleteFile(path: String) = Unit
        override suspend fun fileExists(path: String): Boolean = true
    }

    /** JSON decode 0회 — 클래스 KDoc "조립 경계" 참조. 최소 유효 Document 를 도메인 팩토리로 공급한다. */
    private class FakeDocumentSerializer : DocumentSerializer {
        override fun serialize(document: Document, output: OutputStream) = Unit
        override fun deserialize(input: InputStream): Document = Document.createEmpty()
    }

    /**
     * 이 클래스가 두 번째 `@Test`(ime leg)를 갖게 되면서 [previousApplicationScope] 취소가
     * 필요해졌다 — 테스트 간 coroutine 위생(누수 방지) 목적이다. 두 번째 `@Test` 추가 후
     * `CalledFromWrongThreadException` → `SlotTable` 손상 크래시가 실제로 관측됐으나, 해체
     * 경합의 근본 원인이 이 취소의 부재였는지는 확정되지 않았다 —
     * [PageNavigationGuardHarness.startTestKoin] 의 동일 취소 패턴 KDoc 이 교차 검증 결과로
     * 명시하듯, `applicationScope` 취소만으로 이 유형의 해체 경합이 해소된다고 단정할 수 없다.
     * 이 취소는 그 확정 여부와 무관하게 정당한 coroutine 위생 개선으로 유지한다.
     */
    private fun startTestKoin() {
        previousApplicationScope?.cancel()
        try {
            stopKoin()
        } catch (e: Exception) {
            // DocunoteApplication.onCreate 자동 startKoin 이 아직 없는 경우 — 무시
        }
        val edgeModule = module {
            single<LibraryRepository> { FakeLibraryRepository(fakeItem) }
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
     * systemBars = statusBars ∪ navigationBars → L10 / T40 / R20 / B30 (비대칭).
     *
     * [imeBottomPx] 가 0 이면(기본값) ime 를 아예 심지 않는다 — 기존 systemBars 4변 leg 는 이
     * 기본값 경로로 무변경 호출을 유지한다. 0 이 아니면 ime bottom 인셋을 표출 상태로 심는다.
     */
    private fun buildInjectedInsets(imeBottomPx: Int = 0): WindowInsetsCompat {
        val builder = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 40, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(10, 0, 20, 30))
        if (imeBottomPx != 0) {
            builder
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeBottomPx))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
        }
        return builder.build()
    }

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
                capturedView = LocalView.current
                EditorScreenHost(itemId = ITEM_ID, onNavigateUp = {})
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
            "중첩 Scaffold systemBars 인셋 이중 계상 회귀 (DOCUNOTE-221) — 호스트 경계의" +
                " consumeWindowInsets(padding) 소비 신고가 없거나, EditorScreen 이 호스트 modifier 를" +
                " 내부 Scaffold 조상 체인에서 하류로 옮겨 소비 신호가 밀렸을 때 나타나는 증상이다." +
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
                capturedView = LocalView.current
                EditorScreenHost(itemId = ITEM_ID, onNavigateUp = {})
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
