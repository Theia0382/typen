package com.starpiece.docunote.data.library.recovery

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.image.MediaBytesStore
import com.starpiece.docunote.data.library.SidecarRecoverySnapshotStore
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.exception.InvalidDocumentException
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta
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

/**
 * DOCUNOTE-249 T-AC4-3/T-AC4-4 — AC4(격리) 통합 시나리오.
 *
 * 단위 오라클(`SidecarRecoverySnapshotStoreTest`)은 [SidecarRecoverySnapshotStore] 를 그
 * 경계 안에서 검증하지만, "복구 사슬이 본 `.dnote` 저장 게이트와 실제로 어떻게 상호작용하는가"
 * (I-2 — 어떤 고리도 본 파일을 직접 쓰지 않는다, R2 — 역전 유실 차단)는 실
 * [LocalDocumentRepository] 를 함께 태워야만 관측된다. 두 시나리오를 그 경계로 검증한다:
 *
 * - **T-AC4-3 (격리)**: 관계 invariant 를 위반한 문서가 사이드카를 거쳐 복원돼도, 표준 저장
 *   게이트([com.starpiece.docunote.domain.document.validation.DocumentValidator.validate])가
 *   이를 거부하면 본 파일은 바이트 단위로 무변화하며, 그 실패는 다시 사이드카에 재기록된다
 *   (유실 아님 — D3 확정 문면의 실측).
 * - **T-AC4-4 (역전 유실 차단)**: 실패 기록 이후 본 파일이 실제 저장 경로로 후속 성공 갱신되면
 *   `findProposable` 이 그 사이드카를 더 이상 제시하지 않고 소거한다.
 *
 * mtime 비교는 실 write 타이밍(ms 해상도)에 의존하지 않도록 [File.setLastModified] 로 명시
 * 제어한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class RecoverySnapshotIsolationIntegrationTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var mediaStore: MediaBytesStore
    private lateinit var serializer: DnoteDocumentSerializer
    private lateinit var documentRepository: LocalDocumentRepository
    private lateinit var recoveryStore: SidecarRecoverySnapshotStore

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = LocalFileManager(context)
        mediaStore = MediaBytesStore()
        serializer = DnoteDocumentSerializer(
            imageByteSourceResolver = mediaStore,
            imageByteSink = mediaStore,
        )
        documentRepository = LocalDocumentRepository(fileManager = fileManager, serializer = serializer)
        val json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        recoveryStore = SidecarRecoverySnapshotStore(
            fileManager = fileManager,
            serializer = serializer,
            json = json,
            baseDirProvider = { File(fileManager.getDefaultDirectory()) },
            mainFileNameProvider = fileManager::generateLibraryFileName,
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
    // 헬퍼
    // ========================================

    private fun libraryDir(): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(context.filesDir, "library")
    }

    private fun mainFile(itemId: String): File = File(libraryDir(), fileManager.generateLibraryFileName(itemId))

    private fun payloadFile(itemId: String): File = File(File(libraryDir(), "recovery"), "$itemId.dnote.recovery")

    private fun metaFile(itemId: String): File = File(File(libraryDir(), "recovery"), "$itemId.dnote.recovery-meta")

    /**
     * I-D2 위반 문서(첫 page 가 [EphemeralPage]) — [DeserializeForRecoveryTest] 의 fixture
     * 패턴 승계. 관계 invariant 위반이라 표준 저장 게이트([DocumentValidator.validate])는
     * 이를 거부하지만, 무검증 표면(serialize/deserializeForRecovery)은 그대로 통과시킨다.
     */
    private fun invalidDocument(): Document {
        val ephemeral = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 0, 0),
        )
        return Document(id = DocumentId.generate(), pages = listOf(ephemeral), metadata = null)
    }

    // ========================================
    // T-AC4-3 — 격리 통합
    // ========================================

    @Test
    fun `무효 복구본의 표준 저장 시도가 거부돼도 본 파일은 바이트 단위로 무변화하고 새 실패가 사이드카에 재기록된다`() =
        runTest {
            val itemId = "item-ac4-3"
            val mainPath = mainFile(itemId).absolutePath

            // Given: 본 파일이 유효한 문서로 존재한다.
            documentRepository.saveDocument(Document.createEmpty(), mainPath)
            val originalBytes = mainFile(itemId).readBytes()
            assertThat(originalBytes).isNotEmpty()

            // Given: 관계 invariant 위반 문서가 (무검증 표면을 통해) 사이드카에 기록·복원된다 —
            // 실패 트리거 기록(D1/D2) → 복구 선택 후 readDocument(D3) 를 시뮬레이션.
            val invalid = invalidDocument()
            recoveryStore.record(itemId, invalid, failedAt = 1L, reason = "disk full")
            val recovered = recoveryStore.readDocument(itemId)
            assertThat(recovered).isNotNull()
            assertThat(recovered?.id).isEqualTo(invalid.id)

            // When: 복원된(여전히 무효한) 문서를 표준 저장 게이트로 재저장 시도한다.
            val thrown = runCatching {
                documentRepository.saveDocument(requireNotNull(recovered), mainPath)
            }.exceptionOrNull()

            // Then: validate 게이트가 거부한다 — 무검증 표면의 위반이 표준 경로로 새지 않는다.
            assertThat(thrown).isInstanceOf(InvalidDocumentException::class.java)

            // Then: 본 파일은 바이트 단위로 무변화 — 거부된 저장 시도가 디스크에 어떤 흔적도
            // 남기지 않는다 (AC4 격리).
            assertThat(mainFile(itemId).readBytes()).isEqualTo(originalBytes)

            // Then: 그 실패가 유실되지 않고 사이드카에 재기록된다 (D3 확정 문면 — 재-layout 으로
            // 치유되지 않는 위반은 재저장이 다시 실패하고, 그 실패가 다시 사이드카에 잡힌다).
            // 본 파일이 이 사이의 어떤 저장에도 갱신되지 않았으므로 baseline mtime 이 그대로
            // 성립해 재기록된 스냅샷이 다시 제시 가능하다.
            recoveryStore.record(itemId, requireNotNull(recovered), failedAt = 2L, reason = "revalidation failed")
            val reproposed = recoveryStore.findProposable(itemId)
            assertThat(reproposed).isEqualTo(RecoverySnapshotMeta(failedAt = 2L, reason = "revalidation failed"))
        }

    // ========================================
    // T-AC4-4 — 역전 유실 차단 통합
    // ========================================

    @Test
    fun `실패 기록 후 본 파일이 실제 저장 경로로 후속 성공 갱신되면 사이드카가 제시되지 않고 소거된다`() = runTest {
        val itemId = "item-ac4-4"
        val mainPath = mainFile(itemId).absolutePath

        // Given: 본 파일이 실제 저장 경로로 최초 기록되고, mtime 을 결정론적 리터럴로 고정한다
        // (동일 ms 안에서 두 write 가 겹치는 flaky 를 차단 — Planning §4.1 T-AC4-4).
        documentRepository.saveDocument(Document.createEmpty(), mainPath)
        mainFile(itemId).setLastModified(1_000_000L)

        // Given: 그 시점(mtime=1_000_000L)을 기준선으로 실패가 기록된다.
        recoveryStore.record(itemId, Document.createEmpty(), failedAt = 1L, reason = "disk full")
        assertThat(payloadFile(itemId).exists()).isTrue()
        assertThat(metaFile(itemId).exists()).isTrue()
        assertThat(recoveryStore.findProposable(itemId)).isNotNull()

        // When: 실제 저장 경로(LocalDocumentRepository.saveDocument → fileManager.writeAtomic)
        // 로 본 파일이 후속 성공 갱신된다 — mtime 을 다시 결정론적 리터럴로 전진시킨다.
        documentRepository.saveDocument(Document.createEmpty(), mainPath)
        mainFile(itemId).setLastModified(2_000_000L)

        // Then: 세대가 끊겨 더 이상 제시되지 않고, 사이드카가 소거된다 (R2 역전 유실 차단).
        val proposed = recoveryStore.findProposable(itemId)

        assertThat(proposed).isNull()
        assertThat(payloadFile(itemId).exists()).isFalse()
        assertThat(metaFile(itemId).exists()).isFalse()
    }
}
