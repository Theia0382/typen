package com.starpiece.typen.data.library

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.starpiece.typen.application.autosave.AutoSaveController
import com.starpiece.typen.application.autosave.SavingState
import com.starpiece.typen.document.model.domain.testing.openDocumentForTest
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentRepository
import com.starpiece.typen.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import io.mockk.coEvery
import io.mockk.mockk
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.generate
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.saveDocument
import com.starpiece.typen.document.BodyLookup
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultTypenImportInspector

/**
 * 화면 이탈 flush 와 Library 저장소 잠금 보유자의 교착 가드 — 실제 Android Main looper 위에서 잰다.
 *
 * # 재는 성질
 *
 * 편집 저장은 `LocalLibraryRepository.saveDocument` 에서 저장소 잠금을 지나 항목을 조회한다. Library
 * 화면은 생성 · 이름 변경 · 삭제를 Main 코루틴에서 부르고, 그 연산들은 저장소 잠금을 쥔 채 IO 로
 * 나간다. 잠금 구간이 호출자 디스패처에서 열리면 그 연산은 IO 에서 돌아와 잠금을 놓으려 할 때 Main 을
 * 필요로 한다. 그 사이 Editor 화면이 사라져 onDispose 가 Main 을 `runBlocking` 으로 막고 저장하면, 저장은
 * 이 잠금을 영원히 기다린다. 이 클래스는 실 저장소로 그 상황을 만들고, 저장이 예산 안에 끝나는지와
 * 이름 변경 · 저장이 모두 반영되는지를 단언한다.
 *
 * # 다리
 *
 * - `f` — Main 코루틴의 이름 변경이 저장소 잠금을 쥔 채 문서 로드(IO)에 있을 때 Main 에서 저장소
 *   `saveDocument`. 수정 전 RED
 * - `f2` — 같은 상황에서 Main 의 저장을 실 `AutoSaveController.flushNow()` 로(자동 저장 잠금을 Main 밖에
 *   둔 뒤에도 저장소 사슬이 남는지를 잰다). 수정 전 RED
 * - `g` — 인접 안전 대조: 이름 변경이 IO 코루틴에서 돌면 같은 저장이 반환한다
 *
 * # 순서 고정
 *
 * 이름 변경이 잠금을 쥐었는지는 문서 저장소 대역이 로드 진입 때 내리는 래치로 확인한 뒤 Main 을 막는다.
 * 로드는 hold 래치가 풀릴 때까지 IO 에 붙잡히고, 래치는 Main 이 아닌 스레드가 [HOLDER_RELEASE_DELAY_MS]
 * 뒤에 푼다(Main 은 저장으로 막혀 있다).
 *
 * # 전제
 *
 * Robolectric 기본 PAUSED looper 에서 테스트 스레드가 Main looper 스레드다. 저장소에는 잠금 디스패처를
 * 넘기지 않는다(프로덕션 기본값을 잰다). 표시명은 항목 색인으로 단언한다 — 판정 대상은 잠금 교착 여부이고,
 * 파일의 manifest 표시명은 이 테스트가 관측하는 성질이 아니다.
 */
@RunWith(RobolectricTestRunner::class)
class LibraryRepositoryLockMainHolderDeadlockGuardTest : BaseTest() {

    private companion object {
        /** 무한 대기를 끊는 관측 상한. 기대값이 아니다. */
        const val OBSERVE_CAP_MS = 5_000L

        /** 저장 반환 예산 — 대조군 실측(프로브 g 586 ms)의 3배 이상 여유. */
        const val FLUSH_RETURN_BUDGET_MS = 2_000L

        /** 붙잡아 둔 이름 변경의 로드를 다른 스레드가 놓기까지의 지연. */
        const val HOLDER_RELEASE_DELAY_MS = 200L

        /** 진입 래치 대기 상한 — 넘으면 다리 구성 실패. 기대값이 아니다. */
        const val ENTRY_AWAIT_MS = 2_000L

        const val ORIGINAL_NAME = "원래 이름"
        const val NEW_NAME = "새 이름"
    }

    private data class SavedBody(val document: Document, val displayName: String?)

    private lateinit var baseDir: File
    private lateinit var applicationScope: CoroutineScope
    private lateinit var repository: LocalLibraryRepository
    private val savedBodies = CopyOnWriteArrayList<SavedBody>()

    @Volatile
    private var holdNextLoad = false
    private val loadEntered = CountDownLatch(1)
    private val holdLatch = CountDownLatch(1)

    private val mainLooper get() = shadowOf(Looper.getMainLooper())

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fileManager = testFileManager(context)
        baseDir = File(testLibraryFiles().getDefaultDirectory()).apply { mkdirs() }

        val documentRepository: DocumentRepository = mockk(relaxed = true)
        coEvery { documentRepository.createDocument() } returns Document.createEmpty()
        // 이름 변경은 단발 연산으로 연다
        coEvery { documentRepository.openForOperation(any()) } coAnswers {
            if (holdNextLoad) {
                holdNextLoad = false
                loadEntered.countDown()
                withContext(Dispatchers.IO) { holdLatch.await() }
            }
            OpenedDocument(Document.createEmpty(), MemoryBodyStore())
        }
        coEvery { documentRepository.saveDocument(any(), any(), any()) } coAnswers {
            val document = firstArg<Document>()
            savedBodies.add(SavedBody(document, document.metadata?.displayName))
        }

        val json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        val indexStore = LibraryIndexStore(
            fileManager = fileManager,
            json = json,
            manifestJson = json,
            baseDirProvider = { baseDir },
        )
        applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val thumbnailGenerator = object : ThumbnailGenerator {
            override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean {
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46))
                return true
            }
        }
        repository = LocalLibraryRepository(
            fileManager = fileManager,
            libraryFiles = testLibraryFiles(),
            failureClassifier = AndroidStorageFailureClassifier(),
            documentRepository = documentRepository,
            indexStore = indexStore,
            applicationScope = applicationScope,
            thumbnailGenerator = thumbnailGenerator,
            cacheDir = context.cacheDir,
            defaultFileNameGenerator = DefaultFileNameGeneratorImpl(),
            pdfExporter = mockk(relaxed = true),
            saveFailureStore = NoOpSaveFailureStore,
            recoverySnapshotStore = NoOpRecoverySnapshotStore,
            viewportAnchorStore = InMemoryViewportAnchorStore(),
            pageFlowAxisStore = InMemoryPageFlowAxisStore(),
            formatDetector = DefaultFormatDetector(),
            importInspector = DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs())
        )
    }

    @After
    fun tearDown() {
        holdLatch.countDown()
        runBlocking { withTimeoutOrNull(OBSERVE_CAP_MS) { repository.awaitThumbnailIdle() } }
        applicationScope.cancel()
        baseDir.deleteRecursively()
    }

    /** 항목 하나를 만들고 저장 기록을 비운다 — 이후 기록은 다리의 저장만 담는다. */
    private fun createItemId(): String {
        val item = runBlocking { repository.createDocument(ORIGINAL_NAME) }
        drainMain(200L)
        savedBodies.clear()
        return item.id
    }

    /** 이름 변경을 [dispatcher] 의 코루틴에서 시작하고, 그 로드가 IO 에 붙잡힐 때까지 기다린다. */
    private fun startRenameHeld(itemId: String, dispatcher: CoroutineDispatcher): Pair<CoroutineScope, Deferred<Boolean>> {
        holdNextLoad = true
        val scope = CoroutineScope(SupervisorJob() + dispatcher + CoroutineName("library"))
        val rename = scope.async { repository.rename(itemId, NEW_NAME) }
        assertTrue(
            "다리 구성 실패 — 이름 변경이 ${ENTRY_AWAIT_MS}ms 안에 로드에 진입하지 않음",
            loadEntered.await(ENTRY_AWAIT_MS, TimeUnit.MILLISECONDS),
        )
        Thread {
            Thread.sleep(HOLDER_RELEASE_DELAY_MS)
            holdLatch.countDown()
        }.start()
        return scope to rename
    }

    /** onDispose 와 같은 자리 — Main(테스트 스레드)을 막고 [block] 을 기다린다. 결과와 대기 시간. */
    private fun <T> onMainBlocking(block: suspend () -> T): Pair<T?, Long> {
        val startedAt = System.nanoTime()
        val result = runBlocking(NonCancellable + CoroutineName("dispose")) {
            withTimeoutOrNull(OBSERVE_CAP_MS) { block() }
        }
        return result to (System.nanoTime() - startedAt) / 1_000_000
    }

    private fun drainMain(durationMs: Long = 1_500L) {
        val until = System.currentTimeMillis() + durationMs
        while (System.currentTimeMillis() < until) {
            mainLooper.idle()
            Thread.sleep(10)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun assertRenameAndSaveLanded(leg: String, rename: Deferred<Boolean>, saved: Document, itemId: String) {
        assertTrue("[$leg] 이름 변경이 끝나지 않음", rename.isCompleted)
        assertEquals("[$leg] 이름 변경 결과", true, rename.getCompleted())
        assertEquals("[$leg] 항목 표시명", NEW_NAME, runBlocking { repository.get(itemId) }?.displayName)
        assertEquals("[$leg] 본문 쓰기 횟수 — 이름 변경 1 + 저장 1", 2, savedBodies.size)
        assertEquals("[$leg] 첫 본문 쓰기는 이름 변경", NEW_NAME, savedBodies[0].displayName)
        // 편집 저장은 쓰는 문서의 표시명을 항목 표시명으로 맞춘다 — 본문(페이지)은 저장한 문서 그대로다.
        assertSame("[$leg] 둘째 본문 쓰기는 저장한 문서의 본문", saved.pages, savedBodies[1].document.pages)
        assertEquals("[$leg] 둘째 본문 쓰기의 표시명은 항목 표시명", NEW_NAME, savedBodies[1].displayName)
    }

    @Test
    fun `f Main 코루틴의 이름 변경이 저장소 잠금을 쥔 채 IO 중 — Main 의 저장이 반환한다`() {
        val itemId = createItemId()
        val (scope, rename) = startRenameHeld(itemId, Dispatchers.Main.immediate)
        try {
            val toSave = Document.createEmpty()
            val (outcome, waitedMs) = onMainBlocking { repository.saveDocument(itemId, toSave) }
            drainMain()

            assertTrue(
                "[f] Main 의 저장이 예산 ${FLUSH_RETURN_BUDGET_MS}ms 안에 반환하지 않음 — " +
                    "outcome=$outcome waitedMs=$waitedMs bodies=${savedBodies.size}",
                outcome == SaveDocumentOutcome.SAVED && waitedMs <= FLUSH_RETURN_BUDGET_MS,
            )
            assertRenameAndSaveLanded("f", rename, toSave, itemId)
        } finally {
            holdLatch.countDown()
            drainMain(300L)
            scope.cancel()
        }
    }

    @Test
    fun `f2 같은 상황에서 자동 저장 컨트롤러의 flush 가 반환한다`() {
        val itemId = createItemId()
        val toSave = Document.createEmpty()
        val controller = AutoSaveController(
            itemId = itemId,
            documentVersion = MutableStateFlow(1L), // dirty (savedVersion 초기값 0)
            currentDocument = { toSave },
            libraryRepository = repository,
            saveFailureStore = NoOpSaveFailureStore,
            recoverySnapshotStore = NoOpRecoverySnapshotStore,
            logger = NoOpLogger,
            bodyStore = { TestBodies.store },
        )
        val (scope, rename) = startRenameHeld(itemId, Dispatchers.Main.immediate)
        try {
            val (returned, waitedMs) = onMainBlocking {
                controller.flushNow()
                true
            }
            drainMain()

            assertTrue(
                "[f2] onDispose flush 가 예산 ${FLUSH_RETURN_BUDGET_MS}ms 안에 반환하지 않음 — " +
                    "returned=$returned waitedMs=$waitedMs bodies=${savedBodies.size}",
                returned == true && waitedMs <= FLUSH_RETURN_BUDGET_MS,
            )
            assertEquals("[f2] 저장 상태", SavingState.Idle, controller.savingState.value)
            assertRenameAndSaveLanded("f2", rename, toSave, itemId)
        } finally {
            holdLatch.countDown()
            drainMain(300L)
            scope.cancel()
        }
    }

    @Test
    fun `g 대조 — 이름 변경이 IO 코루틴에서 돌면 Main 의 저장이 반환한다`() {
        val itemId = createItemId()
        val (scope, rename) = startRenameHeld(itemId, Dispatchers.IO)
        try {
            val toSave = Document.createEmpty()
            val (outcome, waitedMs) = onMainBlocking { repository.saveDocument(itemId, toSave) }
            drainMain()

            assertTrue(
                "[g] Main 의 저장이 예산 ${FLUSH_RETURN_BUDGET_MS}ms 안에 반환하지 않음 — " +
                    "outcome=$outcome waitedMs=$waitedMs bodies=${savedBodies.size}",
                outcome == SaveDocumentOutcome.SAVED && waitedMs <= FLUSH_RETURN_BUDGET_MS,
            )
            assertRenameAndSaveLanded("g", rename, toSave, itemId)
        } finally {
            holdLatch.countDown()
            drainMain(300L)
            scope.cancel()
        }
    }
}
