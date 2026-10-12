package com.starpiece.docunote.presentation.saf

import android.net.Uri
import android.os.Looper
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.notice.ExportKind
import com.starpiece.docunote.application.notice.UserNotice
import com.starpiece.docunote.application.operation.CompletingOperations
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.presentation.compose.navigation.ExternalOpenRequests
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Duration
import java.util.Collections

/**
 * [SafDocumentTransfers] — 실패한 내보내기의 대상 처분(ADR-0244 의 적용 범위), 제공자 호출의 스레드, 가져오기 알림, 취소의
 * 처분, 예상 밖 예외의 알림, 외부 열기 대기열, Editor PDF 의 본문 저장소 보유 닫기.
 *
 * 제공자는 [FakeSaf] 가, 저장소 · PDF 포트는 mock 이 대신한다. G5b 를 뺀 시나리오는 앱 수명 스코프와 IO 디스패처를 시험
 * 스케줄러로 몬다. G5b 는 실 IO 디스패처로 제공자 호출이 메인 밖에서 일어나는지 잰다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SafDocumentTransfersTest : BaseTest() {

    private val target: Uri = Uri.parse("content://t/1")
    private val source: Uri = Uri.parse("content://s/1")

    /** 제공자 대역 — 호출을 기록하고 결과를 정해 둔다. */
    private class FakeSaf : SafDocumentResolver {
        var displayName: String? = "보고서.dnote"
        var size: Long? = 0L
        var deleteResult = true
        var openOutput: () -> OutputStream? = { ByteArrayOutputStream() }
        var input: () -> InputStream? = { ByteArrayInputStream(byteArrayOf(1, 2, 3)) }
        val deleted: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val onMainThread: MutableList<Boolean> = Collections.synchronizedList(mutableListOf())

        private fun record() {
            onMainThread += Looper.myLooper() == Looper.getMainLooper()
        }

        override fun openInput(uri: Uri): InputStream? {
            record()
            return input()
        }

        override fun openExportOutput(uri: Uri): OutputStream? {
            record()
            return openOutput()
        }

        override fun queryDisplayName(uri: Uri): String? {
            record()
            return displayName
        }

        override fun querySize(uri: Uri): Long? {
            record()
            return size
        }

        override fun deleteDocument(uri: Uri): Boolean {
            record()
            deleted += uri.toString()
            return deleteResult
        }
    }

    /** 닫힘 횟수를 세는 본문 저장소 보유 대역. */
    private class CountingBodies(private val delegate: BodyStore) : BodyStore by delegate {
        var closes = 0
        override fun close() {
            closes++
        }
    }

    private val saf = FakeSaf()
    private val repository: LibraryRepository = mockk()
    private val pdfExporter: PdfExporter = mockk()
    private val notices: MutableList<UserNotice> = Collections.synchronizedList(mutableListOf())

    private fun item(id: String) = LibraryItem(id = id, displayName = "보고서", sourceUri = "/x/$id.dnote", createdAt = 0L, modifiedAt = 0L)

    private fun TestScope.transfers(): SafDocumentTransfers {
        val appScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        return SafDocumentTransfers(
            saf = saf,
            libraryRepository = repository,
            pdfExporter = pdfExporter,
            operations = CompletingOperations(appScope),
            notifier = { notices += it },
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
    }

    // ── G5a · 출력을 연 뒤의 실패 ────────────────────────────────────────────

    @Test
    fun `G5a - 출력을 연 뒤 내보내기가 실패하면 대상을 지운다`() = runTest {
        coEvery { repository.exportToStream("id-1", any()) } returns false
        transfers().exportLibraryItem(ExportKind.DNOTE, "id-1", target, "보고서.dnote")
        advanceUntilIdle()

        assertThat(saf.deleted).containsExactly("content://t/1")
        assertThat(notices).containsExactly(UserNotice.ExportFailed(ExportKind.DNOTE, targetMayRemain = false))
    }

    @Test
    fun `G5a 대조 - 지우지 못하면 대상이 남았을 수 있다고 알린다`() = runTest {
        coEvery { repository.exportToStream("id-1", any()) } returns false
        saf.deleteResult = false
        transfers().exportLibraryItem(ExportKind.DNOTE, "id-1", target, "보고서.dnote")
        advanceUntilIdle()

        assertThat(saf.deleted).containsExactly("content://t/1")
        assertThat(notices).containsExactly(UserNotice.ExportFailed(ExportKind.DNOTE, targetMayRemain = true))
    }

    @Test
    fun `G5a 대조 - 성공하면 지우지 않고 실제 이름과 함께 완료를 알린다`() = runTest {
        coEvery { repository.exportToPdfStream("id-1", any()) } returns true
        saf.displayName = "보고서 (1).pdf"
        transfers().exportLibraryItem(ExportKind.PDF, "id-1", target, "보고서.pdf")
        advanceUntilIdle()

        assertThat(saf.deleted).isEmpty()
        assertThat(notices).containsExactly(UserNotice.ExportCompleted(ExportKind.PDF, "보고서.pdf", "보고서 (1).pdf"))
    }

    // ── G5a′ · 출력을 열지 않은 대상 ──────────────────────────────────────────

    private fun TestScope.exportWithUnopenedTarget(size: Long?) {
        saf.size = size
        saf.openOutput = { throw IOException("provider rejected mode") }
        transfers().exportLibraryItem(ExportKind.DNOTE, "id-1", target, "보고서.dnote")
        advanceUntilIdle()
    }

    @Test
    fun `G5a′ - 열지 못한 대상은 크기가 0 이면 지운다`() = runTest {
        exportWithUnopenedTarget(0L)

        assertThat(saf.deleted).containsExactly("content://t/1")
        assertThat(notices).containsExactly(UserNotice.ExportFailed(ExportKind.DNOTE, targetMayRemain = false))
    }

    @Test
    fun `G5a′ - 열지 못한 대상이 비어 있지 않으면 원본이라 지우지 않는다`() = runTest {
        exportWithUnopenedTarget(2048L)

        assertThat(saf.deleted).isEmpty()
        assertThat(notices).containsExactly(UserNotice.ExportFailed(ExportKind.DNOTE, targetMayRemain = false))
    }

    @Test
    fun `G5a′ - 열지 못한 대상의 크기를 모르면 지우지 않고 남았을 수 있다고 알린다`() = runTest {
        exportWithUnopenedTarget(null)

        assertThat(saf.deleted).isEmpty()
        assertThat(notices).containsExactly(UserNotice.ExportFailed(ExportKind.DNOTE, targetMayRemain = true))
    }

    @Test
    fun `G5a′ 대조 - 대기 칸 없는 결과도 같은 규칙으로 처분한다`() = runTest {
        val transfers = transfers()
        for (size in listOf(0L, 2048L, null)) {
            saf.size = size
            transfers.discardTarget(ExportKind.PDF, target)
            advanceUntilIdle()
        }

        assertThat(saf.deleted).containsExactly("content://t/1")
        assertThat(notices).containsExactly(
            UserNotice.ExportFailed(ExportKind.PDF, targetMayRemain = false),
            UserNotice.ExportFailed(ExportKind.PDF, targetMayRemain = false),
            UserNotice.ExportFailed(ExportKind.PDF, targetMayRemain = true),
        ).inOrder()
    }

    // ── 가져오기 알림 · 취소 ────────────────────────────────────────────────

    @Test
    fun `가져오기는 끝의 dnote 를 뗀 표시명으로 등재하고 완료를 알린다`() = runTest {
        coEvery { repository.importFromStream(any(), "보고서") } returns item("id-1")
        transfers().importDocument(source)
        advanceUntilIdle()

        assertThat(notices).containsExactly(UserNotice.ImportCompleted("보고서"))
    }

    @Test
    fun `가져오기 입력을 열지 못하면 실패를 알린다`() = runTest {
        saf.input = { null }
        transfers().importDocument(source)
        advanceUntilIdle()

        val notice = notices.single()
        assertThat(notice).isInstanceOf(UserNotice.ImportFailed::class.java)
        assertThat((notice as UserNotice.ImportFailed).cause).isInstanceOf(IOException::class.java)
    }

    @Test
    fun `내보내기가 취소로 끝나면 실패를 알리지 않고 대상을 지우지 않는다`() = runTest {
        coEvery { repository.exportToStream("id-1", any()) } throws CancellationException("process ending")
        transfers().exportLibraryItem(ExportKind.DNOTE, "id-1", target, "보고서.dnote")
        advanceUntilIdle()

        assertThat(notices).isEmpty()
        assertThat(saf.deleted).isEmpty()
    }

    // ── G5c · 예상 밖 예외 ──────────────────────────────────────────────────

    @Test
    fun `G5c - 포트의 예상 밖 예외도 실패 알림이 되고 앱 수명 스코프는 살아 있다`() = runTest {
        val appScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val transfers = SafDocumentTransfers(
            saf, repository, pdfExporter, CompletingOperations(appScope), { notices += it },
            StandardTestDispatcher(testScheduler),
        )
        coEvery { repository.exportToPdfStream("id-1", any()) } throws IllegalStateException("unexpected")
        transfers.exportLibraryItem(ExportKind.PDF, "id-1", target, "보고서.pdf")
        advanceUntilIdle()

        assertThat(notices).containsExactly(UserNotice.ExportFailed(ExportKind.PDF, targetMayRemain = false))
        assertThat(appScope.coroutineContext[Job]!!.isActive).isTrue()
    }

    // ── G5d · 외부 열기 대기열 ──────────────────────────────────────────────

    @Test
    fun `G5d - 겹쳐 온 외부 열기는 모두 등재되고 끝난 순서로 대기열에 들어간다`() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        var calls = 0
        coEvery { repository.importFromStream(any(), any()) } coAnswers {
            calls++
            if (calls == 1) {
                firstGate.await()
                item("id-1")
            } else {
                item("id-2")
            }
        }
        val appScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val operations = CompletingOperations(appScope)
        val transfers = SafDocumentTransfers(saf, repository, pdfExporter, operations, { notices += it }, StandardTestDispatcher(testScheduler))
        val requests = ExternalOpenRequests()
        fun submit(uri: Uri) = operations.launch { transfers.importForOpen(uri)?.let { requests.offer(it.id) } }

        submit(source)
        advanceUntilIdle()
        submit(Uri.parse("content://s/2"))
        advanceUntilIdle()
        assertThat(requests.pending.value).containsExactly("id-2")

        firstGate.complete(Unit)
        advanceUntilIdle()
        assertThat(requests.pending.value).containsExactly("id-2", "id-1").inOrder()
        assertThat(calls).isEqualTo(2)

        requests.consumed("id-2")
        assertThat(requests.pending.value).containsExactly("id-1")
        assertThat(notices).isEmpty()
    }

    @Test
    fun `G5d 대조 - 외부 열기 한 건은 그 항목 하나가 대기열에 들어간다`() = runTest {
        coEvery { repository.importFromStream(any(), any()) } returns item("id-1")
        val appScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val operations = CompletingOperations(appScope)
        val transfers = SafDocumentTransfers(saf, repository, pdfExporter, operations, { notices += it }, StandardTestDispatcher(testScheduler))
        val requests = ExternalOpenRequests()

        operations.launch { transfers.importForOpen(source)?.let { requests.offer(it.id) } }
        advanceUntilIdle()

        assertThat(requests.pending.value).containsExactly("id-1")
    }

    // ── G5e · Editor PDF 의 본문 저장소 보유 ───────────────────────────────────

    private val document: Document = mockk()

    private fun bodies(): CountingBodies = CountingBodies(mockk(relaxed = true))

    @Test
    fun `G5e - Editor PDF 는 성공하면 보유를 한 번 닫고 포트가 도는 동안은 열어 둔다`() = runTest {
        val held = bodies()
        var closesDuringExport = -1
        coEvery { pdfExporter.export(document, held, any()) } coAnswers {
            closesDuringExport = held.closes
            Result.success(Unit)
        }
        transfers().exportDocumentPdf(document, held, target, "보고서.pdf")
        advanceUntilIdle()

        assertThat(closesDuringExport).isEqualTo(0)
        assertThat(held.closes).isEqualTo(1)
    }

    @Test
    fun `G5e - Editor PDF 포트가 실패해도 보유를 한 번 닫는다`() = runTest {
        val held = bodies()
        coEvery { pdfExporter.export(document, held, any()) } returns Result.failure(IOException("render"))
        transfers().exportDocumentPdf(document, held, target, "보고서.pdf")
        advanceUntilIdle()

        assertThat(held.closes).isEqualTo(1)
        assertThat(notices).containsExactly(UserNotice.ExportFailed(ExportKind.PDF, targetMayRemain = false))
    }

    @Test
    fun `G5e - Editor PDF 출력을 열지 못해도 보유를 한 번 닫는다`() = runTest {
        val held = bodies()
        saf.openOutput = { null }
        transfers().exportDocumentPdf(document, held, target, "보고서.pdf")
        advanceUntilIdle()

        assertThat(held.closes).isEqualTo(1)
    }

    @Test
    fun `G5e 대조 - 보유가 없으면 내보내지 않고 실패를 알린다`() = runTest {
        var exports = 0
        coEvery { pdfExporter.export(any(), any(), any()) } coAnswers { exports++; Result.success(Unit) }
        saf.size = 0L
        transfers().exportDocumentPdf(document, null, target, "보고서.pdf")
        advanceUntilIdle()

        assertThat(exports).isEqualTo(0)
        assertThat(notices).containsExactly(UserNotice.ExportFailed(ExportKind.PDF, targetMayRemain = false))
    }

    // ── G5b · 제공자 호출 스레드 ────────────────────────────────────────────

    @Test
    fun `G5b - 메인에서 시작해도 제공자 호출은 모두 메인 밖에서 한다`() {
        coEvery { repository.importFromStream(any(), any()) } returns item("id-1")
        coEvery { repository.exportToStream(any(), any()) } returns true
        coEvery { repository.exportToPdfStream(any(), any()) } returns false
        coEvery { pdfExporter.export(any(), any(), any()) } returns Result.success(Unit)
        // 앱 수명 스코프 대역이 메인에서 시작한다 — IO 시작에 기대지 않고 결선 컴포넌트의 IO 전환만 잰다
        val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val transfers = SafDocumentTransfers(saf, repository, pdfExporter, CompletingOperations(mainScope), { notices += it })

        val jobs = listOf(
            transfers.importDocument(source),
            transfers.exportLibraryItem(ExportKind.DNOTE, "id-1", target, "보고서.dnote"),
            transfers.exportLibraryItem(ExportKind.PDF, "id-1", target, "보고서.pdf"),
            transfers.exportDocumentPdf(document, bodies(), target, "보고서.pdf"),
            transfers.discardTarget(ExportKind.DNOTE, target),
        )
        val deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos()
        while (jobs.any { !it.isCompleted } && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(5)
        }

        assertThat(jobs.all { it.isCompleted }).isTrue()
        assertThat(saf.onMainThread.size).isAtLeast(5)
        assertThat(saf.onMainThread).doesNotContain(true)
    }
}
