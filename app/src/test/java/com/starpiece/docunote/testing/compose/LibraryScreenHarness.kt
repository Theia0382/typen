package com.starpiece.docunote.testing.compose

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.starpiece.docunote.application.library.LibraryViewModel
import com.starpiece.docunote.application.notice.UserNotice
import com.starpiece.docunote.application.operation.CompletingOperations
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import com.starpiece.docunote.presentation.compose.navigation.AppNavHost
import com.starpiece.docunote.presentation.compose.navigation.ExternalOpenRequests
import com.starpiece.docunote.presentation.compose.screens.library.LibraryScreen
import com.starpiece.docunote.presentation.compose.screens.library.ThumbnailBitmapCache
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.saf.SafDocumentResolver
import com.starpiece.docunote.presentation.saf.SafDocumentTransfers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.compose.KoinContext
import org.koin.core.Koin
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * 실제 [LibraryScreen] 을 실 상태 보유자([LibraryViewModel]) · 실 SAF 결선 컴포넌트([SafDocumentTransfers]) 위에 합성하는
 * Robolectric Compose 하네스.
 *
 * 화면 · 상태 보유자 · 결선 컴포넌트 · 앱 수명 실행기는 production 클래스 그대로이고, 바꿔 끼우는 것은 경계 바깥 —
 * Library 저장소([repository]) · 제공자 호출 경계([saf]) · 선택기 등록부([pickers]) · 알림 포트([notices]) · 로그 — 뿐이다.
 * 그래서 대화상자 확인 → 상태 보유자, 새 문서 버튼 → 상태 보유자, 가져오기 선택기 결과 → 결선 컴포넌트로 가는 화면의
 * 결선이 실제로 실행된다.
 *
 * - **앱 수명 실행기 · 제공자 호출**: 즉시 실행 디스패처라 클릭 처리기(메인)에서 시작한 연산이 가짜 저장소에서 멈추지 않고
 *   그 자리에서 끝난다 — `waitForIdle` 뒤에 결과가 반영돼 있다
 * - **Koin**: 화면이 `koinInject` 로 얻는 셋(결선 컴포넌트 · 썸네일 캐시 · 저장소)과, [setAppNavHost] 가 합성하는 내비게이션
 *   호스트가 얻는 둘(외부 열기 대기열 · `koinViewModel()` 의 상태 보유자 정의 — 같은 가짜 저장소 · 실행기 위)을 올린다. 합성은
 *   `KoinContext` 로 감싼다 —
 *   koin-compose 의 기본 범위는 JVM 정적 캐시라, 감싸지 않으면 같은 클래스의 둘째 테스트가 앞 테스트에서 닫힌 Koin 을
 *   물려받는다
 * - **선택기**: [RecordingActivityResultRegistry] 를 `LocalActivityResultRegistryOwner` 로 넣는다. 화면이 띄운 선택기 입력이
 *   기록되고, 테스트가 [RecordingActivityResultRegistry.complete] 로 결과를 돌려준다
 * - **호스트**: Compose 테스트 Activity 는 RESUMED 라 이동 가드를 지나는 입력(새 문서)이 실행된다. 진입점은 둘이다 —
 *   [setContent] 는 NavHost 없이 화면만 합성해 이동을 [openedCreated] · [openedEditor] · [openedLicenses] 기록으로 보고,
 *   [setAppNavHost] 는 실제 앱 내비게이션 호스트를 합성해 이동을 [navController] 의 백 스택으로 본다
 *
 * 쓰는 쪽은 `@After` 에서 [close] 를 부른다(상태 보유자 정리 · 앱 수명 스코프 취소). Koin 은 [setContent] · [setAppNavHost] 가 다시 올리고
 * `BaseTest` 가 테스트마다 내린다.
 *
 * @param initial 가짜 저장소의 첫 목록 — 넣은 순서 그대로 둔다(표시 순서는 상태 보유자가 정한다)
 */
class LibraryScreenHarness(initial: List<LibraryItem> = emptyList()) {

    /** 가짜 Library 저장소. */
    val repository = InMemoryLibraryRepository(initial)

    /** 제공자 호출 경계 대역. */
    val saf = FakeSafDocumentResolver()

    /** 선택기 등록부. */
    val pickers = RecordingActivityResultRegistry()

    private val _notices = mutableListOf<UserNotice>()

    /** 알림 포트가 받은 알림(받은 순서). */
    val notices: List<UserNotice> get() = _notices

    private val _openedCreated = mutableListOf<String>()
    private val _openedEditor = mutableListOf<String>()

    /** 생성 완료 이동으로 받은 항목 id. */
    val openedCreated: List<String> get() = _openedCreated

    /** 카드 선택 이동으로 받은 항목 id. */
    val openedEditor: List<String> get() = _openedEditor

    /** 라이선스 화면 이동을 받은 횟수. */
    var openedLicenses = 0
        private set

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val operations = CompletingOperations(applicationScope)
    private val transfers = SafDocumentTransfers(
        saf = saf,
        libraryRepository = repository,
        pdfExporter = UnusedPdfExporter,
        operations = operations,
        notifier = { _notices += it },
        ioDispatcher = Dispatchers.Unconfined,
    )
    private val thumbnailCache = ThumbnailBitmapCache()
    private val store = ViewModelStore()

    /** 화면에 넘기는 상태 보유자 — 테스트 Activity 의 메인 스레드에서 만든다. */
    val viewModel: LibraryViewModel by lazy {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LibraryViewModel(repository, operations, { _notices += it }, NoOpLogger, SavedStateHandle()) as T
        }
        ViewModelProvider(store, factory)[LibraryViewModel::class.java]
    }

    /** [setAppNavHost] 가 합성한 내비게이션 호스트의 컨트롤러. */
    lateinit var navController: NavHostController
        private set

    /** Koin 을 올리고 [rule] 에 실제 [LibraryScreen] 을 합성한다. */
    fun setContent(rule: ComposeContentTestRule) {
        val koin = startTestKoin()
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = pickers
        }
        val holder = viewModel
        rule.setContent {
            KoinContext(context = koin) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                    DocunoteTheme {
                        LibraryTabletViewport {
                            LibraryScreen(
                                onOpenEditor = { _openedEditor += it },
                                onOpenCreated = { _openedCreated += it },
                                onOpenLicenses = { openedLicenses++ },
                                viewModel = holder,
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * Koin 을 올리고 [rule] 에 실제 [AppNavHost] 를 합성한다 — 시작 destination 은 Library 화면이고, 그 상태 보유자는
     * `koinViewModel()` 이 Library 백 스택 항목에 만든다(이 하네스의 [viewModel] 과 다른 인스턴스). 이동은 [navController] 로 본다.
     */
    fun setAppNavHost(rule: ComposeContentTestRule) {
        val koin = startTestKoin()
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = pickers
        }
        rule.setContent {
            KoinContext(context = koin) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                    DocunoteTheme {
                        LibraryTabletViewport {
                            val controller = rememberNavController()
                            navController = controller
                            AppNavHost(navController = controller)
                        }
                    }
                }
            }
        }
    }

    private fun startTestKoin(): Koin {
        runCatching { stopKoin() }
        startKoin {
            modules(
                module {
                    single { transfers }
                    single { thumbnailCache }
                    single<LibraryRepository> { repository }
                    single { ExternalOpenRequests() }
                    viewModel { LibraryViewModel(repository, operations, { _notices += it }, NoOpLogger, get()) }
                },
            )
        }
        return GlobalContext.get()
    }

    /** 상태 보유자를 정리하고 앱 수명 스코프를 닫는다. */
    fun close() {
        store.clear()
        applicationScope.cancel()
    }

    private object UnusedPdfExporter : PdfExporter {
        override suspend fun export(document: Document, bodies: BodyLookup, output: OutputStream): Result<Unit> =
            error("unused")
    }
}

/**
 * 가짜 Library 저장소 — 목록 흐름 · 첫 로드 · 생성 · 이름 변경 · 삭제 · 가져오기를 메모리에서 한다.
 *
 * 정렬하지 않는다 — 목록은 넣은 순서 그대로 내보내고 표시 순서는 상태 보유자가 정한다. 호출 기록을 남긴다.
 */
class InMemoryLibraryRepository(initial: List<LibraryItem>) : LibraryRepository {

    private val items = MutableStateFlow(initial)

    /** 지금 목록. */
    fun snapshot(): List<LibraryItem> = items.value

    /** 목록을 통째로 바꾼다 — 다른 경로로 목록이 바뀐 상황(빈 상태 전환 · 대량 등재)을 만든다. */
    fun replaceAll(newItems: List<LibraryItem>) {
        items.value = newItems
    }

    /** `createDocument` 호출 수. */
    var createCalls = 0
        private set

    /** `rename` 호출 기록 (id, 새 이름). */
    val renamed = mutableListOf<Pair<String, String>>()

    /** `delete` 호출 기록 (id). */
    val deleted = mutableListOf<String>()

    /** `importFromStream` 이 받은 표시명. */
    val imported = mutableListOf<String?>()

    /** 설정하면 `importFromStream` 이 이 예외를 던진다. */
    var importFailure: Throwable? = null

    override fun observeAll(): Flow<List<LibraryItem>> = items

    override suspend fun awaitLoaded() = Unit

    override suspend fun createDocument(displayName: String?): LibraryItem {
        createCalls++
        val created = LibraryItem(
            id = "created-$createCalls",
            displayName = displayName ?: "새 문서",
            sourceUri = "/tmp/test/created-$createCalls.dnote",
            createdAt = 0L,
            modifiedAt = Long.MAX_VALUE - createCalls,
        )
        items.update { it + created }
        return created
    }

    override suspend fun rename(itemId: String, newName: String): Boolean {
        renamed += itemId to newName
        var found = false
        items.update { list ->
            list.map { if (it.id == itemId) it.copy(displayName = newName).also { found = true } else it }
        }
        return found
    }

    override suspend fun delete(itemId: String): Boolean {
        deleted += itemId
        val before = items.value.size
        items.update { list -> list.filterNot { it.id == itemId } }
        return items.value.size < before
    }

    override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem {
        imported += displayName
        importFailure?.let { throw it }
        val id = "imported-${imported.size}"
        val item = LibraryItem(
            id = id,
            displayName = displayName ?: "새 문서",
            sourceUri = "/tmp/test/$id.dnote",
            createdAt = 0L,
            modifiedAt = 0L,
        )
        items.update { it + item }
        return item
    }

    override suspend fun ensureThumbnail(itemId: String): String? = null

    override suspend fun get(itemId: String): LibraryItem? = error("unused")
    override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome =
        error("unused")
    override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = error("unused")
    override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = error("unused")
}

/**
 * 제공자 호출 경계 대역 — 가져오기 입력은 어떤 Uri 든 표시 이름 [DISPLAY_NAME] 의 빈 스트림이다. 내보내기 쪽 호출은 이
 * 하네스의 시나리오가 쓰지 않는다.
 */
class FakeSafDocumentResolver : SafDocumentResolver {

    override fun openInput(uri: Uri): InputStream? = ByteArrayInputStream(ByteArray(0))

    override fun queryDisplayName(uri: Uri): String? = DISPLAY_NAME

    override fun openExportOutput(uri: Uri): OutputStream? = error("unused")
    override fun querySize(uri: Uri): Long? = error("unused")
    override fun deleteDocument(uri: Uri): Boolean = error("unused")

    companion object {
        /** `queryDisplayName` 이 돌려주는 표시 이름(확장자 포함). */
        const val DISPLAY_NAME = "가져온 문서.dnote"
    }
}

/**
 * 띄운 선택기의 입력을 기록하고 테스트가 결과를 돌려주는 선택기 등록부.
 *
 * 실제 시스템 선택기를 띄우지 않는다. [complete] 는 그 선택기의 결과 콜백(화면이 `rememberLauncherForActivityResult` 에 준
 * 람다)을 바로 부른다.
 */
class RecordingActivityResultRegistry : ActivityResultRegistry() {

    /** 띄운 선택기 하나 — 등록부의 요청 번호와 화면이 넘긴 입력. */
    data class Launch(val requestCode: Int, val input: Any?)

    private val _launches = mutableListOf<Launch>()

    /** 띄운 선택기(띄운 순서). */
    val launches: List<Launch> get() = _launches

    override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
    ) {
        _launches += Launch(requestCode, input)
    }

    /** [launch] 로 띄운 선택기의 결과로 [result] 를 돌려준다 — 메인 스레드에서 부른다. */
    fun complete(launch: Launch, result: Any?) {
        dispatchResult(launch.requestCode, result)
    }
}
