package com.starpiece.docunote.application.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.notice.ExportKind
import com.starpiece.docunote.application.notice.UserNotice
import com.starpiece.docunote.application.operation.CompletingOperations
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * [LibraryViewModel] — 생성 연타 차단, 연산의 앱 수명 완주와 취소 처분, 첫 로드 구분, 목록 구독 한 번, 내보내기 대기 칸 보존.
 *
 * ViewModel 범위(메인)는 시험 디스패처로, 앱 수명 스코프는 같은 스케줄러를 공유하는 `SupervisorJob` 스코프로 대신한다.
 * ViewModel 정리는 [ViewModelStore.clear] 로 한다. 상태 · 사건 수집기는 즉시 실행 디스패처로 띄워 값이 바뀌는 순간을 놓치지
 * 않는다(배경 작업은 `advanceUntilIdle` 이 끝까지 비우지 않는다).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    /** Library 포트 대역 — 생성 · 이름 변경 · 삭제 · 첫 로드를 문으로 멈출 수 있다. */
    private class FakeLibraryRepository : LibraryRepository {
        val items = MutableStateFlow<List<LibraryItem>>(emptyList())
        var observeAllCalls = 0
        var loadGate: CompletableDeferred<Unit>? = null
        var createGate: CompletableDeferred<Unit>? = null
        var createCalls = 0
        var createFailure: Throwable? = null
        var renameGate: CompletableDeferred<Unit>? = null
        var renameResult = true
        var renameCompleted = 0
        var deleteFailure: Throwable? = null

        override fun observeAll(): Flow<List<LibraryItem>> {
            observeAllCalls++
            return items
        }

        override suspend fun awaitLoaded() {
            loadGate?.await()
        }

        override suspend fun createDocument(displayName: String?): LibraryItem {
            createCalls++
            createGate?.await()
            createFailure?.let { throw it }
            return item("new-$createCalls", modifiedAt = 0L)
        }

        override suspend fun rename(itemId: String, newName: String): Boolean {
            renameGate?.await()
            renameCompleted++
            return renameResult
        }

        override suspend fun delete(itemId: String): Boolean {
            deleteFailure?.let { throw it }
            return true
        }

        override suspend fun get(itemId: String): LibraryItem? = error("unused")
        override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome = error("unused")
        override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = error("unused")
        override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = error("unused")
        override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = error("unused")
        override suspend fun ensureThumbnail(itemId: String): String? = error("unused")
    }

    private object SilentLogger : Logger {
        override fun verbose(tag: String, message: String) = Unit
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String) = Unit
        override fun warning(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private val repository = FakeLibraryRepository()
    private val notices = mutableListOf<UserNotice>()
    private val store = ViewModelStore()

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(savedState: SavedStateHandle = SavedStateHandle()): LibraryViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val appScope = TestScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val operations = CompletingOperations(appScope)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LibraryViewModel(repository, operations, { notices += it }, SilentLogger, savedState) as T
        }
        return ViewModelProvider(store, factory)[LibraryViewModel::class.java]
    }

    // ── G2a · G2b · 생성 연타 ────────────────────────────────────────────

    @Test
    fun `G2a - 생성 중 두 번째 생성 요청은 무시되고 완료 항목 하나가 이동 사건이 된다`() = runTest {
        val gate = CompletableDeferred<Unit>().also { repository.createGate = it }
        val vm = viewModel()
        val opened = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.openCreated.collect { opened += it } }

        vm.createDocument()
        advanceUntilIdle()
        vm.createDocument()
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()

        assertThat(repository.createCalls).isEqualTo(1)
        assertThat(opened).containsExactly("new-1")
    }

    @Test
    fun `G2a 대조 - 생성이 끝난 뒤의 생성 요청은 두 번째 문서를 만든다`() = runTest {
        val vm = viewModel()
        vm.createDocument()
        advanceUntilIdle()
        vm.createDocument()
        advanceUntilIdle()

        assertThat(repository.createCalls).isEqualTo(2)
    }

    @Test
    fun `G2b - 생성 진행 중 상태는 거짓 참 거짓으로 돌아온다`() = runTest {
        val vm = viewModel()
        val states = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.creating.collect { states += it } }
        advanceUntilIdle()

        vm.createDocument()
        advanceUntilIdle()

        assertThat(states).containsExactly(false, true, false).inOrder()
    }

    @Test
    fun `G2b 대조 - 생성이 실패해도 상태가 돌아오고 실패를 알린다`() = runTest {
        repository.createFailure = IOException("disk")
        val vm = viewModel()
        val states = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.creating.collect { states += it } }
        advanceUntilIdle()

        vm.createDocument()
        advanceUntilIdle()

        assertThat(states).containsExactly(false, true, false).inOrder()
        assertThat(notices).containsExactly(UserNotice.CreateFailed)
    }

    // ── G3a · G3b · 연산 수명과 취소 처분 ──────────────────────────────────

    @Test
    fun `G3a - 이름 변경 중 ViewModel 이 정리돼도 이름 변경은 끝까지 간다`() = runTest {
        val gate = CompletableDeferred<Unit>().also { repository.renameGate = it }
        val vm = viewModel()

        vm.rename("id-1", "새 이름")
        advanceUntilIdle()
        store.clear()
        gate.complete(Unit)
        advanceUntilIdle()

        assertThat(repository.renameCompleted).isEqualTo(1)
        assertThat(notices).isEmpty()
    }

    @Test
    fun `G3a 대조 - 이름 변경이 실패하면 알린다`() = runTest {
        repository.renameResult = false
        val vm = viewModel()

        vm.rename("id-1", "새 이름")
        advanceUntilIdle()

        assertThat(notices).containsExactly(UserNotice.RenameFailed)
    }

    @Test
    fun `G3b - 삭제가 취소로 끝나면 실패로 알리지 않는다`() = runTest {
        repository.deleteFailure = CancellationException("process ending")
        val vm = viewModel()

        vm.delete("id-1")
        advanceUntilIdle()

        assertThat(notices).isEmpty()
    }

    @Test
    fun `G3b 대조 - 삭제가 예외로 실패하면 알린다`() = runTest {
        repository.deleteFailure = IOException("disk")
        val vm = viewModel()

        vm.delete("id-1")
        advanceUntilIdle()

        assertThat(notices).containsExactly(UserNotice.DeleteFailed)
    }

    // ── G6a · G6d · 첫 로드와 목록 구독 ────────────────────────────────────

    @Test
    fun `G6a - 첫 로드가 끝나기 전에는 로드 중이고 끝나면 수정 시각 내림차순 목록이다`() = runTest {
        val gate = CompletableDeferred<Unit>().also { repository.loadGate = it }
        repository.items.value = listOf(item("old", modifiedAt = 100L), item("new", modifiedAt = 200L))
        val vm = viewModel()
        advanceUntilIdle()

        assertThat(vm.uiState.value).isEqualTo(LibraryUiState.Loading)

        gate.complete(Unit)
        advanceUntilIdle()

        val ready = vm.uiState.value as LibraryUiState.Ready
        assertThat(ready.items.map { it.id }).containsExactly("new", "old").inOrder()
    }

    @Test
    fun `G6a 대조 - 이미 로드된 저장소면 첫 상태부터 목록이다`() = runTest {
        repository.items.value = emptyList()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val appScope = TestScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val vm = LibraryViewModel(repository, CompletingOperations(appScope), { notices += it }, SilentLogger, SavedStateHandle())

        assertThat(vm.uiState.value).isEqualTo(LibraryUiState.Ready(emptyList()))
    }

    @Test
    fun `G6d - 화면이 상태를 여러 번 다시 수집해도 저장소 목록은 한 번 구독한다`() = runTest {
        val vm = viewModel()
        advanceUntilIdle()

        // 수집마다 대기 작업을 비운다 — 상태를 접근마다 새로 만드는 회귀라면 그 상류가 여기서 돌아 구독 수가 늘어난다
        repeat(3) {
            vm.uiState.onEach { }.first()
            advanceUntilIdle()
        }

        assertThat(repository.observeAllCalls).isEqualTo(1)
    }

    // ── G6e · 내보내기 대기 칸 ─────────────────────────────────────────────

    @Test
    fun `G6e - 내보내기 대기 칸은 저장 상태로 옮겨진 새 ViewModel 에서 꺼내진다`() = runTest {
        val original = SavedStateHandle()
        viewModel(original).beginExport(ExportKind.DNOTE, "id-1", "보고서.dnote")
        val restoredState = SavedStateHandle(original.keys().associateWith { original.get<Any?>(it) })
        store.clear()

        val restored = viewModel(restoredState)

        assertThat(original.keys().map { original.get<Any?>(it) }).isNotEmpty()
        assertThat(original.keys().map { original.get<Any?>(it) }.all { it is String }).isTrue()
        assertThat(restored.takePendingExport(ExportKind.DNOTE)).isEqualTo(PendingExport("id-1", "보고서.dnote"))
        assertThat(restored.takePendingExport(ExportKind.DNOTE)).isNull()
    }

    @Test
    fun `G6e 대조 - 다른 형식의 대기 칸은 비어 있다`() = runTest {
        val vm = viewModel()
        vm.beginExport(ExportKind.DNOTE, "id-1", "보고서.dnote")

        assertThat(vm.takePendingExport(ExportKind.PDF)).isNull()
    }

    private companion object {
        fun item(id: String, modifiedAt: Long) =
            LibraryItem(id = id, displayName = id, sourceUri = "/x/$id.dnote", createdAt = 0L, modifiedAt = modifiedAt)
    }
}
