package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.application.autosave.AutoSaveController
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.testing.saveDocument
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.saveDocument
import com.starpiece.typen.core.document.body.BodyLookup

/**
 * [ScriptedGateRepository] 호출 계수 스냅샷 — 델타 계산용.
 *
 * [SaveFailureSnackbarEffectExecutionTest] 실행 하네스와
 * [SaveFailureSnackbarResidentDisplayGuardTest] 창 가드가 공유한다(DRY).
 */
internal data class RepoCounts(val entry: Int, val completion: Int)

/**
 * 진입/완주 계수를 분리해 세는 [LibraryRepository] 대역 — `saveDocument` 호출마다 **진입**
 * (behavior 시작 전)과 **완주**(behavior 가 [CancellationException] 없이 반환 또는 실패로
 * 끝난 뒤)를 별도로 센다. 호출마다 순서대로 등록된 behavior 를 소비하고, 소진되면 마지막
 * behavior 를 반복한다 — [CancellationException] 으로 중단된 호출은 진입만 되고 완주되지
 * 않는다.
 */
internal class ScriptedGateRepository : LibraryRepository {
    val entryCount = AtomicInteger(0)
    val completionCount = AtomicInteger(0)
    private val behaviors = Collections.synchronizedList(mutableListOf<suspend () -> SaveDocumentOutcome>())

    fun enqueue(behavior: suspend () -> SaveDocumentOutcome) {
        behaviors += behavior
    }

    fun snapshot(): RepoCounts = RepoCounts(entryCount.get(), completionCount.get())

    fun deltaFrom(baseline: RepoCounts): RepoCounts =
        RepoCounts(entryCount.get() - baseline.entry, completionCount.get() - baseline.completion)

    override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome {
        val callIndex = entryCount.getAndIncrement()
        val behavior = synchronized(behaviors) { behaviors.getOrNull(callIndex) ?: behaviors.last() }
        try {
            val outcome = behavior()
            completionCount.incrementAndGet()
            return outcome
        } catch (e: CancellationException) {
            throw e // 취소로 중단 — 완주로 세지 않는다(진입만 남는다)
        } catch (e: Throwable) {
            completionCount.incrementAndGet() // 취소가 아닌 실패는 "완주"다(정상 반환 대신 던짐)
            throw e
        }
    }

    private fun unused(): Nothing = error("SaveFailureSnackbarEffect 테스트 영역 밖 호출")
    override fun observeAll(): Flow<List<LibraryItem>> = unused()
    override suspend fun awaitLoaded() = Unit
    override suspend fun get(itemId: String): LibraryItem? = unused()
    override suspend fun createDocument(displayName: String?): LibraryItem = unused()
    override suspend fun delete(itemId: String): Boolean = unused()
    override suspend fun rename(itemId: String, newName: String): Boolean = unused()
    override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = unused()
    override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = unused()
    override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = unused()
    override suspend fun ensureThumbnail(itemId: String): String? = unused()
}

/**
 * [SaveFailureSnackbarEffect] 실행 하네스·창 가드가 공유하는 [AutoSaveController] 조립 —
 * [ScriptedGateRepository] 대역 + no-op 사이드카 포트 결선.
 */
internal fun buildScriptedAutoSaveController(
    repo: ScriptedGateRepository,
    documentVersion: MutableStateFlow<Long>,
    itemId: String = "item-execution-harness",
): AutoSaveController = AutoSaveController(
    itemId = itemId,
    documentVersion = documentVersion,
    currentDocument = { Document.createEmpty() },
    libraryRepository = repo,
    saveFailureStore = NoOpSaveFailureStore,
    recoverySnapshotStore = NoOpRecoverySnapshotStore,
    logger = NoOpLogger,
    bodyStore = { TestBodies.store },
)
