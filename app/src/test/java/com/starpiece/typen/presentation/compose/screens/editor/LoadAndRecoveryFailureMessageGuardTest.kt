package com.starpiece.typen.presentation.compose.screens.editor

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.autosave.AutoSaveController
import com.starpiece.typen.document.model.domain.testing.openDocumentForTest
import com.starpiece.typen.document.model.domain.testing.saveDocument
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.document.storage.adapter.typen.repository.LocalDocumentRepository
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.MarkerFileSaveFailureStore
import com.starpiece.typen.data.library.SidecarRecoverySnapshotStore
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DeserializationException
import com.starpiece.typen.document.IOException as DomainIOException
import com.starpiece.typen.domain.library.repository.LibraryRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles

/**
 * 로드 실패 다이얼로그 · 복구 제안 modal 문면 가드 — 실 저장 스택이 만든 실패를 문면 함수에 넣는다.
 *
 * - 로드 실패: 실 문서 저장소로 손상 파일을 읽어 생긴 예외 → [formatLoadFailureReason]
 * - 복구 제안: 실 [AutoSaveController] 가 실 실패 마커 · 복구 사이드카에 영속한 사유 →
 *   [resolveRecoveryFailureInfo] → [composeRecoveryProposalMessage] (마커 정본 · 사이드카 폴백 두 갈래)
 *
 * 두 표면 모두 상세 표면이라 분류 문면 + 진단 코드를 싣되, 내부 ID · 절대 경로는 없어야 한다(ADR-0189).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LoadAndRecoveryFailureMessageGuardTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var baseDir: File
    private lateinit var documentRepository: LocalDocumentRepository
    private lateinit var saveFailureStore: MarkerFileSaveFailureStore
    private lateinit var recoverySnapshotStore: SidecarRecoverySnapshotStore

    @Before
    fun setUp() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 이 시작되지 않은 경우 무시
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = testFileManager(context)
        baseDir = File(testLibraryFiles().getDefaultDirectory()).apply { mkdirs() }
        val serializer = testTypenSerializer()
        documentRepository = LocalDocumentRepository(fileManager, serializer)
        val json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        saveFailureStore = MarkerFileSaveFailureStore(
            fileManager = fileManager,
            json = json,
            baseDirProvider = { baseDir },
        )
        recoverySnapshotStore = SidecarRecoverySnapshotStore(
            fileManager = fileManager,
            serializer = serializer,
            json = json,
            baseDirProvider = { baseDir },
            mainFileNameProvider = testLibraryFiles()::generateLibraryFileName,
        )
    }

    @After
    fun tearDown() {
        File(baseDir.path).deleteRecursively()
    }

    /** G-M2: 손상 파일 로드 실패 → 다이얼로그 문면은 분류 문면 + 진단, 경로 · 확장자 없음 */
    @Test
    fun loadFailureReason_corruptedFile_showsClassifiedTextWithoutPath() = runBlocking {
        val file = File(baseDir, "corrupted-${System.nanoTime()}.typen")
        documentRepository.saveDocument(Document.createEmpty(), file.absolutePath)
        RandomAccessFile(file, "rw").use { it.setLength(file.length() / 2) }

        val failure = runCatching { documentRepository.openDocumentForTest(file.absolutePath) }.exceptionOrNull()
        assertWithMessage("손상 파일 로드가 실패하지 않았다").that(failure).isNotNull()

        val reason = formatLoadFailureReason(failure!!)

        assertThat(reason).doesNotContain(file.absolutePath)
        assertThat(reason).doesNotContain(".typen")
        assertThat(reason).startsWith("문서 열기 실패: 문서 파일이 손상되었습니다 (진단: ")
    }

    /** G-M2 대조 leg: 불변식 위반 원인 → 문면에 invariantId 가 남는다 (현행도 같음) */
    @Test
    fun loadFailureReason_invariantViolation_keepsInvariantId() {
        val violation = DomainInvariantViolation(message = "Invariant I-PP3 violation", invariantId = "I-PP3")
        val wrapped = DeserializationException("Failed to deserialize document: /path/doc.typen", violation)

        assertThat(formatLoadFailureReason(wrapped)).contains("I-PP3")
    }

    /** G-M3: 마커 정본 · 사이드카 폴백 두 갈래 모두 복구 제안 사유 줄은 분류 문면 + 진단, 경로 · ID 없음 */
    @Test
    fun recoveryProposalMessage_persistedIoFailure_showsClassifiedReasonInBothSources() = runBlocking {
        val itemId = "item-${System.nanoTime()}"
        recordSaveFailure(itemId)

        val marker = saveFailureStore.get(itemId)
        val meta = recoverySnapshotStore.findProposable(itemId)
        assertWithMessage("실패 마커가 기록되지 않았다").that(marker).isNotNull()
        assertWithMessage("복구 사이드카가 제시 가능하지 않다").that(meta).isNotNull()

        val fromMarker = resolveRecoveryFailureInfo(marker, meta!!)
        assertRecoveryMessage(composeRecoveryProposalMessage(fromMarker.failedAt, fromMarker.reason, null))

        saveFailureStore.clear(itemId)
        val fromSidecar = resolveRecoveryFailureInfo(saveFailureStore.get(itemId), meta)
        assertRecoveryMessage(composeRecoveryProposalMessage(fromSidecar.failedAt, fromSidecar.reason, null))
    }

    private fun assertRecoveryMessage(message: String) {
        assertThat(message).doesNotContain("/data/")
        assertThat(message).doesNotContain(".typen")
        assertThat(message).doesNotContain("DocumentId(")
        assertThat(message.lines()).contains("사유: 파일을 쓰지 못했습니다 (진단: IOException)")
        // 대조 — modal 의 앞뒤 고정 문장은 그대로다(현행도 같음)
        assertThat(message).startsWith("마지막 저장이 실패했습니다 (")
        assertThat(message).endsWith("이전 편집 내용을 복구하시겠습니까?")
    }

    /** 본 파일을 만들어 두고, 실 컨트롤러가 경로가 든 입출력 실패를 실 마커 · 사이드카에 기록하게 한다. */
    private suspend fun recordSaveFailure(itemId: String) {
        documentRepository.saveDocument(
            Document.createEmpty(),
            File(baseDir, testLibraryFiles().generateLibraryFileName(itemId)).absolutePath,
        )
        val libraryRepository = mockk<LibraryRepository>()
        coEvery { libraryRepository.saveDocument(any(), any(), any()) } throws DomainIOException(
            "Failed to move temporary file to target: /data/user/0/com.starpiece.typen/files/library/$itemId.typen.",
        )
        AutoSaveController(
            itemId = itemId,
            documentVersion = MutableStateFlow(1L),
            currentDocument = { Document.createEmpty() },
            libraryRepository = libraryRepository,
            saveFailureStore = saveFailureStore,
            recoverySnapshotStore = recoverySnapshotStore,
            logger = NoOpLogger,
            bodyStore = { TestBodies.store },
        ).flushNow()
    }
}
