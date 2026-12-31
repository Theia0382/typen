package com.starpiece.typen.application.autosave

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.MarkerFileSaveFailureStore
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.saveDocument
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles

/**
 * [AutoSaveController] × 실 [MarkerFileSaveFailureStore] 통합 가드.
 *
 * `AutoSaveControllerTest` T5(iii)/(v) 는 in-memory fake [com.starpiece.typen.domain.library.repository.SaveFailureStore]
 * 로 "record 호출 여부" / "폭주 없음" 을 검증했다 — 본 클래스는 같은 성질을 **실제 마커
 * 파일 I/O** 경로(디스크 write/read)로 재확인한다. `fileManager` 를 [spyk] 로 감싸
 * `writeAtomic` 호출 횟수를 실측하여 "동일 실패 상태 재write 금지"를
 * fake 의 in-memory 카운터가 아니라 실 파일 I/O 호출 횟수로 증명한다.
 *
 * # 가상시간 결정론 경계
 *
 * 마커 I/O 는 실 `Dispatchers.IO` 를 경유한다(운영 코드와 동일). `controller.start(this)`
 * 로 백그라운드 루프를 띄우고 `advanceUntilIdle()` 만으로 디스크 반영 완료를 관측하려 하면
 * 경합이 생긴다 — 가상시간 스케줄러는 실 디스패처로 넘어간 코루틴의 완료를 추적하지 않기
 * 때문이다(coVerify 의 호출 기록은 진입 시점에 동기 기록되므로 이 경합에서 자유롭다). 따라서
 * 실 파일 상태([File.exists], [MarkerFileSaveFailureStore.get])를 단언하는 테스트는
 * [AutoSaveController.flushNow] 를 테스트 코루틴에서 **직접** 호출한다 — 직접 호출은 바깥
 * `runTest` 의 실 `runBlocking` 이 완료까지 그대로 대기하므로 결정론적이다. 루프 자체의
 * 재진입 억제(lastFailedVersion, T5-v)를 보려면 `start(this)` 가 불가피하므로, 그 테스트는
 * `coVerify` 호출-횟수 단언으로 한정하고 실 파일 상태는 검사하지 않는다.
 *
 * # 실 구현이 여는 경로
 *
 * 실 구현은 fake 와 달리 (i) `record` 가 I/O 실패로 **던질 수 있고** (ii) 원인(분류 · 진단 코드)을
 * 디스크에 싣는다. 두 성질이 각각 "기록 실패 흡수"(저장 실패 비전파 계약)와 "원인 기록 — 예외 메시지
 * 미기록" 가드의 대상이다 — fake 로는 관측되지 않는 축이라 본 클래스가 담당한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class AutoSaveControllerMarkerFileFailureStoreTest : BaseTest() {

    private val itemId = "item-marker-integration"
    private lateinit var fileManager: LocalFileManager
    private lateinit var saveFailureStore: MarkerFileSaveFailureStore
    private lateinit var libraryRepository: LibraryRepository
    private lateinit var documentVersion: MutableStateFlow<Long>
    /** 컨트롤러의 잠금 디스패처와 `runTest` 가 공유하는 디스패처 — 잠금 구간까지 가상 시간에 둔다. */
    private lateinit var testDispatcher: TestDispatcher
    private lateinit var controller: AutoSaveController

    private fun markerFile(): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(File(context.filesDir, "library"), "$itemId.typen.savefail")
    }

    @Before
    fun setUp() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = spyk(testFileManager(context))
        val json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        saveFailureStore = MarkerFileSaveFailureStore(
            fileManager = fileManager,
            json = json,
            baseDirProvider = { File(testLibraryFiles().getDefaultDirectory()) },
        )
        libraryRepository = mockk(relaxed = true)
        documentVersion = MutableStateFlow(0L)
        testDispatcher = StandardTestDispatcher()
        controller = AutoSaveController(
            itemId = itemId,
            documentVersion = documentVersion,
            currentDocument = { Document.createEmpty() },
            libraryRepository = libraryRepository,
            saveFailureStore = saveFailureStore,
            // 본 클래스의 관측 대상은 실 마커 파일 I/O 뿐이다 — 복구 스냅샷 기록 경로는
            // SidecarRecoverySnapshotStoreTest / AutoSaveControllerTest(T-AC1) 가 담당한다.
            recoverySnapshotStore = NoOpRecoverySnapshotStore,
            logger = NoOpLogger,
            lockDispatcher = testDispatcher,
            bodyStore = { TestBodies.store },
        )
    }

    @After
    fun cleanup() {
        try {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            File(context.filesDir, "library").deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    // ========================================
    // T5(iii) 확장 — 실 마커 파일 write
    // ========================================

    @Test
    fun `T5-iii - real store writes marker file to disk on save failure`() = runTest(testDispatcher) {
        // flushNow() 를 백그라운드 루프(start) 경유가 아니라 테스트 코루틴에서 직접 호출한다 —
        // 실 Dispatchers.IO 전환(writeAtomic 내부)이 advanceUntilIdle 로는 관측되지 않는
        // 별도 실행 스레드에서 일어나므로(가상시간 스케줄러가 추적하지 않는 경합), 직접
        // await 하는 호출만이 디스크 반영 완료를 결정론적으로 보장한다.
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        documentVersion.value = 1L

        controller.flushNow()

        coVerify(exactly = 1) { fileManager.writeAtomic(match { it.endsWith("$itemId.typen.savefail") }, any()) }
        assertThat(markerFile().exists()).isTrue()
        val recorded = saveFailureStore.get(itemId)
        assertThat(recorded).isNotNull()
        assertThat(recorded!!.reason).isEqualTo(SaveFailureReason(SaveFailureKind.INTERNAL, "RuntimeException"))
    }

    // ========================================
    // T5(v) 확장 — 실 마커 파일 재write 폭주 없음
    // ========================================

    @Test
    fun `T5-v - real store does not rewrite marker during persistent failure across 60s virtual time`() = runTest(testDispatcher) {
        // 본 시나리오는 루프의 lastFailedVersion 재진입 경계(가상시간 경과에 걸친 재진입
        // 억제)가 대상이라 background start(this) 가 필요하다. 그래서 여기서는 "call 발생
        // 여부"만 coVerify 로 확인한다 — mockk 의 coVerify 는 스파이 호출을 진입 시점에
        // 동기 기록하므로(완료 대기가 아님) advanceUntilIdle 이후 안전하게 관측 가능하다.
        // 반대로 실 디스크 반영 완료 여부(File.exists 등)는 Dispatchers.IO 전환이 가상시간
        // 스케줄러 밖에서 일어나 advanceUntilIdle 로 경합 없이 보장되지 않으므로 여기서는
        // 검사하지 않는다(T5-iii/clear 테스트가 flushNow() 직접 호출로 그 경로를 커버).
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        val loopJob = controller.start(this)

        documentVersion.value = 1L
        advanceUntilIdle()
        coVerify(exactly = 1) { fileManager.writeAtomic(match { it.endsWith("$itemId.typen.savefail") }, any()) }

        // version 무증가 상태에서 60초 가상시간 경과 — lastFailedVersion 재진입 경계가
        // 재write 자체를 막으므로 writeAtomic(마커 경로) 추가 호출이 없어야 한다.
        advanceTimeBy(60_000L)
        advanceUntilIdle()

        coVerify(exactly = 1) { fileManager.writeAtomic(match { it.endsWith("$itemId.typen.savefail") }, any()) }

        loopJob.cancelAndJoin()
    }

    // ========================================
    // 기록/해소 결선 — 실 마커 파일 clear
    // ========================================

    @Test
    fun `real store clears marker file from disk after subsequent save succeeds`() = runTest(testDispatcher) {
        // T5-iii 와 동일한 이유로 flushNow() 를 직접(백그라운드 루프 미경유) 호출해 실 디스크
        // 반영을 결정론적으로 관측한다.
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        documentVersion.value = 1L
        controller.flushNow()
        assertThat(markerFile().exists()).isTrue()

        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.SAVED
        documentVersion.value = 2L
        controller.flushNow()

        assertThat(markerFile().exists()).isFalse()
        assertThat(saveFailureStore.get(itemId)).isNull()
    }

    // ========================================
    // 기록 자체의 실패 — 비전파 계약
    // ========================================

    @Test
    fun `marker write failure is absorbed - flushNow returns normally and Error state persists`() = runTest(testDispatcher) {
        // 실 구현의 record 는 writeAtomic 을 위임하므로 디스크 풀 등에서 던질 수 있다.
        // 그 예외가 saveLocked 의 catch 를 탈출하면 flush 경로(ON_PAUSE / onDispose)로 전파되어
        // 앱을 종료시킨다 — 저장 실패 비전파 계약(editor Spec §12.3)이 깨지는 지점이다.
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws RuntimeException("disk full")
        coEvery {
            fileManager.writeAtomic(match { it.endsWith("$itemId.typen.savefail") }, any())
        } throws java.io.IOException("marker write failed")
        documentVersion.value = 1L

        // (i) 예외가 호출자로 전파되지 않는다 — 이 줄에서 throw 되면 테스트가 실패한다.
        controller.flushNow()

        // (ii) 기록은 잃었지만 세션 내 표면화는 성립한다. 복구 스냅샷은 NoOp 이라 기록이
        // 트리비얼하게 성공해 snapshotPreserved=true 로 확정된다.
        assertThat(markerFile().exists()).isFalse()
        assertThat(controller.savingState.value).isEqualTo(
            SavingState.Error(
                SaveFailureReason(SaveFailureKind.INTERNAL, "RuntimeException"),
                snapshotPreserved = true,
                settled = true,
                failedVersion = 1L,
            ),
        )

        // (iii) 후속 mutation 이 정상 진행된다 (컨트롤러가 죽지 않았다).
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } returns SaveDocumentOutcome.SAVED
        documentVersion.value = 2L
        controller.flushNow()

        assertThat(controller.savingState.value).isEqualTo(SavingState.Idle)
    }

    // ========================================
    // 원인 기록 — 마커는 분류 · 진단 코드만 담고 예외 메시지는 담지 않는다 (ADR-0189)
    // ========================================

    @Test
    fun `failure marker records classification and diagnostic code without the exception message`() = runTest(testDispatcher) {
        val longTail = "x".repeat(5_000)
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws
            RuntimeException("first line of failure\nsecond line $longTail")
        documentVersion.value = 1L

        controller.flushNow()

        val recorded = saveFailureStore.get(itemId)
        assertThat(recorded).isNotNull()
        assertThat(recorded!!.reason).isEqualTo(SaveFailureReason(SaveFailureKind.INTERNAL, "RuntimeException"))
        // 마커 파일에는 예외 메시지가 들어가지 않는다 — 수 KB 메시지라도 "소용량 단일 write" 예산 안이다.
        assertThat(markerFile().readText()).doesNotContain("first line of failure")
        assertThat(markerFile().length()).isLessThan(1_000L)
    }
}
