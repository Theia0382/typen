package com.starpiece.typen.data.library

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.core.storage.testing.deserializeDocument
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.RecoverySnapshotMeta
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import com.starpiece.typen.core.document.testing.testMedia
import com.starpiece.typen.core.document.testing.testImage
import com.starpiece.typen.readDocumentForTest
import com.starpiece.typen.record
import com.starpiece.typen.core.document.testing.mediaBytes
import com.starpiece.typen.testing.testLibraryFiles

/**
 * [SidecarRecoverySnapshotStore] 단위 테스트 — 기록 실측 / 세대 대조 / 읽기 처분 / 세대 교체.
 *
 * # 시나리오
 *
 * - **T-AC1-4**: `record` 가 payload+meta 2 파일을 실제로 남기고, payload 가 표준
 *   `deserialize` 로 라운드트립한다 — 이미지 media 포함 동등성까지 포함
 * - **T-AC2-2**: `findProposable` 4 케이스(mtime 동률/후속 갱신/역행/본 파일 부재) +
 *   불완전 쌍(meta 없는 payload / payload 없는 meta)/손상 meta 소거
 * - **T-AC2-3**: `readDocument` 정상 읽기(이미지 원본 바이트 복원 포함) / 손상 payload 소거
 * - **T-AC3-1**: 동일 항목 2 회 `record` → 최신 세대만 남고 그 내용으로 대체
 * - **4 단 커밋 프로토콜**: 2 세대째 기록이 payload write 단계에서 실패하면 2 단(구
 *   meta 선삭제)이 이미 반영돼 meta 가 부재로 남는다 (선삭제 순서 자체의 실측)
 * - **clear 멱등성**: 연속 2 회 호출해도 예외 없이 부재 상태가 유지된다
 * - **경로 실패 흡수**: 라이브러리 디렉터리를 얻지 못해도 `findProposable` · `readDocument` 는 던지지 않고 `null`,
 *   `rewriteMainPreservingLineage` 는 호출자의 쓰기를 돌리고 그 결과를 돌려준다
 *
 * mtime 비교는 실 write 타이밍에 의존하지 않도록 `File.setLastModified` 로 명시 제어한다
 * (ms 해상도 flaky 차단). 조립·경로 헬퍼는 [RecoverySidecarTestFixture] 를 공유한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SidecarRecoverySnapshotStoreTest : BaseTest() {

    private lateinit var fixture: RecoverySidecarTestFixture
    private lateinit var fileManager: LocalFileManager
    private lateinit var json: Json
    private lateinit var serializer: TypenDocumentSerializer
    private lateinit var store: SidecarRecoverySnapshotStore

    @Before
    fun setup() {
        fixture = RecoverySidecarTestFixture()
        fileManager = fixture.fileManager
        json = fixture.json
        serializer = fixture.serializer
        store = fixture.store
    }

    @After
    fun cleanup() {
        fixture.cleanup()
    }

    // ========================================
    // 헬퍼
    // ========================================

    private fun libraryDir(): File = fixture.libraryDir()

    private fun mainFile(itemId: String): File = fixture.mainFile(itemId)

    private fun payloadFile(itemId: String): File = fixture.payloadFile(itemId)

    private fun metaFile(itemId: String): File = fixture.metaFile(itemId)

    /** 본 파일을 임의 내용으로 만들고 [mtime] 을 명시 주입한다. */
    private fun touchMainFile(itemId: String, mtime: Long) {
        val main = mainFile(itemId)
        main.parentFile?.mkdirs()
        main.writeText("main-file-content")
        main.setLastModified(mtime)
    }

    /** 이미지 1 개를 포함한 최소 유효 [Document] — 이미지 element 가 [bytes] 를 가진다. */
    private fun documentWithImage(referenceKey: String, bytes: ByteArray): Document {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(left = 0, top = 0, right = 5000, bottom = 4000),
            zOrder = 1,
            media = testMedia(referenceKey, bytes),
            mimeType = "image/png",
        )
        return wrapInDocument(listOf(image))
    }

    private fun wrapInDocument(overlays: List<PageElement>): Document {
        val initialRun = Run(id = RunId.generate(), text = "", format = TextFormat())
        val initialParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(initialRun),
        )
        val initialFlow = TextFlow(paragraphs = listOf(initialParagraph))
        val firstPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = initialFlow,
        )
        return Document(id = DocumentId.generate(), pages = listOf(firstPage), metadata = null)
    }

    // ========================================
    // T-AC1-4 — record 실측 (media 포함 동등성)
    // ========================================

    @Test
    fun `T-AC1-4 - record leaves payload and meta files, payload round-trips via standard deserialize including media`() =
        runTest {
            val itemId = "item-ac1-4"
            val referenceKey = "media/img-recovery-test.png"
            val bytes = ByteArray(64) { it.toByte() }
            val document = documentWithImage(referenceKey, bytes)

            store.record(itemId, document, failedAt = 1_700_000_000_000L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "disk full"))

            assertThat(payloadFile(itemId).exists()).isTrue()
            assertThat(metaFile(itemId).exists()).isTrue()

            // 표준 deserialize (검증 게이트 포함) 로도 정상 라운드트립해야 한다 — 유효 문서 케이스.
            val restored = payloadFile(itemId).inputStream().use { serializer.deserializeDocument(it) }

            assertThat(restored.id).isEqualTo(document.id)
            val restoredImage = (restored.pages.first() as PermanentPage).overlays.first() as ImageElement
            assertThat(restoredImage.body.raw).isEqualTo(referenceKey)
            assertThat(restoredImage.mimeType).isEqualTo("image/png")
            // media 포함 동등성 — 기록한 바이트가 복원된 문서의 본문 저장소에 그 이미지의 원본으로 고정된다.
            assertThat(restoredImage.mediaBytes.contentEquals(MediaBytes(ByteArray(64) { it.toByte() }))).isTrue()
        }

    // ========================================
    // T-AC2-2 — findProposable 4 케이스 + 불완전 쌍/손상 meta
    // ========================================

    /**
     * 분류 도입 전에 기록된 meta(`kind` · `diagnostic` 없이 `reason` 에 개발자용 메시지) — 손상으로 보지 않고
     * 제시하되, 원인은 UNKNOWN 으로 읽고 그 메시지는 버린다. 새 기록은 구 판독기용 `reason` 키에 분류 이름을 쓴다.
     */
    @Test
    fun `findProposable - 분류 도입 전 meta 는 UNKNOWN 원인으로 제시하고 메시지를 버린다`() = runTest {
        val itemId = "item-legacy-meta"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 9L, reason = SaveFailureReason(SaveFailureKind.WRITE_FAILED, "IOException"))
        val written = json.parseToJsonElement(metaFile(itemId).readText(Charsets.UTF_8)).jsonObject
        assertThat(written["reason"]?.jsonPrimitive?.content).isEqualTo("WRITE_FAILED")
        val baseline = written["baselineMainMtime"]?.jsonPrimitive?.content
        metaFile(itemId).writeText(
            """{"failedAt":9,"reason":"Failed to move temporary file to target: /data/user/0/x/a.typen.","baselineMainMtime":$baseline}""",
            Charsets.UTF_8,
        )

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isEqualTo(RecoverySnapshotMeta(failedAt = 9L, reason = SaveFailureReason(SaveFailureKind.UNKNOWN, null)))
        assertThat(payloadFile(itemId).exists()).isTrue()
    }

    @Test
    fun `findProposable - 현재 mtime 이 기록 시점 기준선과 같으면 제시한다`() = runTest {
        val itemId = "item-c-eq-m"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 555L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "disk full"))

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isEqualTo(RecoverySnapshotMeta(failedAt = 555L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "disk full")))
        assertThat(payloadFile(itemId).exists()).isTrue()
        assertThat(metaFile(itemId).exists()).isTrue()
    }

    @Test
    fun `findProposable - 본 파일이 후속 갱신되어 mtime 이 전진하면 제시하지 않고 소거한다`() = runTest {
        val itemId = "item-c-gt-m"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "boom"))

        // 그 사이 다른 저장이 본 파일을 갱신한 상황을 시뮬레이션.
        mainFile(itemId).setLastModified(2_000_000L)

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isNull()
        assertThat(payloadFile(itemId).exists()).isFalse()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    @Test
    fun `findProposable - 시계 역행으로 mtime 이 과거로 이동하면 제시하지 않고 소거한다`() = runTest {
        val itemId = "item-c-lt-m"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "boom"))

        // 시계 역행 / 백업 복원 시뮬레이션.
        mainFile(itemId).setLastModified(500_000L)

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isNull()
        assertThat(payloadFile(itemId).exists()).isFalse()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    @Test
    fun `findProposable - 본 파일 부재는 0L 동률이어도 제시하지 않고 소거한다`() = runTest {
        val itemId = "item-main-absent"
        // touchMainFile 호출 없음 — 본 파일이 애초에 존재하지 않는 상태에서 record.
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "target absent at record time"))

        // 본 파일이 여전히 부재한 상태에서 조회 — 기준선 0L 과 현재 0L 이 우연히 동률이더라도
        // orphan 판정이 mtime 비교보다 앞서야 한다.
        assertThat(mainFile(itemId).exists()).isFalse()

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isNull()
        assertThat(payloadFile(itemId).exists()).isFalse()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    @Test
    fun `findProposable - meta 없는 payload 는 불완전 쌍으로 소거한다`() = runTest {
        val itemId = "item-orphan-payload"
        touchMainFile(itemId, mtime = 1_000_000L)
        payloadFile(itemId).apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(4))
        }
        assertThat(metaFile(itemId).exists()).isFalse()

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isNull()
        assertThat(payloadFile(itemId).exists()).isFalse()
    }

    @Test
    fun `findProposable - payload 없는 meta 는 불완전 쌍으로 소거한다`() = runTest {
        val itemId = "item-orphan-meta"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "boom"))
        // payload 만 삭제해 '메타는 있는데 payload 없는' 비대칭 쌍을 시뮬레이션한다 —
        // deleteQuietly 의 payload 삭제 성공 + meta 삭제 실패 조합에서 실제로 도달
        // 가능한 상태다. 이 대칭 케이스를 놓치면 필수 선택 modal 뒤 readDocument 가
        // 반드시 실패하는 죽은 제안이 나간다.
        assertThat(payloadFile(itemId).delete()).isTrue()
        assertThat(metaFile(itemId).exists()).isTrue()

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isNull()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    @Test
    fun `findProposable - 손상된 meta 는 null 로 축약하고 양 파일을 소거한다`() = runTest {
        val itemId = "item-corrupt-meta"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "boom"))
        metaFile(itemId).writeText("이건 JSON 이 아니다  ", Charsets.UTF_8)

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isNull()
        // 손상 meta 는 readDocument 의 손상 payload 처분과 동형으로 양 파일을 소거한다 —
        // "제시 불가 = 소거" 로 통일한다 (MB 급 payload 사본의 영구 잔존 방지).
        assertThat(payloadFile(itemId).exists()).isFalse()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    // ========================================
    // T-AC2-3 — readDocument
    // ========================================

    @Test
    fun `readDocument - 정상 payload 는 이미지 바이트를 가진 Document 를 반환한다`() = runTest {
        val itemId = "item-read-ok"
        val referenceKey = "media/img-read-ok.png"
        val bytes = ByteArray(32) { (it * 3).toByte() }
        val document = documentWithImage(referenceKey, bytes)
        store.record(itemId, document, failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "boom"))

        val restored = store.readDocumentForTest(itemId)

        assertThat(restored).isNotNull()
        assertThat(restored?.id).isEqualTo(document.id)
        // 복구 읽기(openForRecovery)가 연 payload 세션에서 media 항목 바이트를 원본으로 읽는다(어댑터가 전부 적재).
        val restoredImage = (restored!!.pages.first() as PermanentPage).overlays.first() as ImageElement
        assertThat(restoredImage.mediaBytes.contentEquals(MediaBytes(ByteArray(32) { (it * 3).toByte() }))).isTrue()
    }

    @Test
    fun `readDocument - 손상 payload 는 저장소가 양 파일을 소거한 뒤 null 을 반환한다`() = runTest {
        val itemId = "item-read-corrupt"
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "boom"))
        assertThat(payloadFile(itemId).exists()).isTrue()
        assertThat(metaFile(itemId).exists()).isTrue()

        // ZIP 컨테이너로서 읽을 수 없는 payload 로 손상시킨다.
        payloadFile(itemId).writeText("이건 .typen ZIP 이 아니다", Charsets.UTF_8)

        val restored = store.readDocumentForTest(itemId)

        assertThat(restored).isNull()
        assertThat(payloadFile(itemId).exists()).isFalse()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    // ========================================
    // T-AC3-1 — 1 세대 교체
    // ========================================

    @Test
    fun `record 를 2 회 호출하면 최신 세대의 내용만 남는다`() = runTest {
        val itemId = "item-regenerate"
        touchMainFile(itemId, mtime = 10_000L)

        val first = Document.createEmpty()
        store.record(itemId, first, failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "first failure"))

        val second = Document.createEmpty()
        store.record(itemId, second, failedAt = 2L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "second failure"))

        // 항목당 payload 1 + meta 1 만 존재 — 세대 누적이 없다.
        val recoveryFiles = File(libraryDir(), "recovery").listFiles()
            ?.filter { it.name.startsWith(itemId) }
            .orEmpty()
        assertThat(recoveryFiles).hasSize(2)

        // 최신(2 번째) 기록 내용만 조회·읽기된다.
        val proposed = store.findProposable(itemId)
        assertThat(proposed).isEqualTo(RecoverySnapshotMeta(failedAt = 2L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "second failure")))

        val restored = store.readDocumentForTest(itemId)
        assertThat(restored?.id).isEqualTo(second.id)
        assertThat(restored?.id).isNotEqualTo(first.id)
    }

    // ========================================
    // 4 단 커밋 프로토콜 — 구 meta 선삭제 실측
    // ========================================

    /**
     * 4 단 커밋 프로토콜의 2 단(구 meta 선삭제)을 실측으로 고정한다. 이미 1 세대가 있는
     * 상태에서 재기록이 3 단(payload write)에서 실패하면, 2 단에서 이미 지워진 구 meta 가
     * 그대로 부재로 남아 다음 조회가 "meta 부재 = 불완전 쌍" 으로 축약할 수 있는 상태가
     * 된다 — 선삭제를 빼먹은 (먼저 payload 를 새로 쓴 뒤 meta 를 교체하는) 3 단 구현
     * 이었다면 이 실패 시점에도 구 meta 가 그대로 남아 있었을 것이다.
     */
    @Test
    fun `record 2 회째가 payload write 에서 실패하면 구 meta 가 이미 삭제돼 있다`() = runTest {
        val itemId = "item-partial-write-failure"
        touchMainFile(itemId, mtime = 1_000_000L)

        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "first failure"))
        assertThat(metaFile(itemId).exists()).isTrue()

        val failingFileManager = PayloadWriteFailingFileManager(fileManager, payloadFile(itemId).absolutePath)
        val storeWithFailingWriter = SidecarRecoverySnapshotStore(
            fileManager = failingFileManager,
            serializer = serializer,
            json = json,
            baseDirProvider = { File(testLibraryFiles().getDefaultDirectory()) },
            mainFileNameProvider = testLibraryFiles()::generateLibraryFileName,
        )

        val thrown = runCatching {
            storeWithFailingWriter.record(itemId, Document.createEmpty(), failedAt = 2L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "second failure"))
        }.exceptionOrNull()

        assertThat(thrown).isNotNull()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    /**
     * [SidecarRecoverySnapshotStore] 의 위임 대상 중 payload 경로 write 에서만 던지는
     * fake — 4 단 커밋 프로토콜의 2·3 단 경계를 실측하기 위한 최소 데코레이터.
     */
    private class PayloadWriteFailingFileManager(
        private val delegate: FileManager,
        private val failingPath: String,
    ) : FileManager {
        override suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit) {
            if (path == failingPath) {
                throw com.starpiece.typen.core.document.exception.IOException("의도된 테스트 실패: $path")
            }
            delegate.writeAtomic(path, writer)
        }

        override suspend fun <T> readFile(path: String, reader: (File) -> T): T =
            delegate.readFile(path, reader)

        override suspend fun deleteFile(path: String) = delegate.deleteFile(path)

        override suspend fun fileExists(path: String): Boolean = delegate.fileExists(path)

        override suspend fun moveReplacing(src: File, dst: File) = delegate.moveReplacing(src, dst)
    }

    // ========================================
    // clear — 멱등성
    // ========================================

    @Test
    fun `clear 는 멱등이다 — 연속 2 회 호출해도 예외 없이 부재 상태가 유지된다`() = runTest {
        val itemId = "item-clear-idempotent"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, "boom"))
        assertThat(payloadFile(itemId).exists()).isTrue()
        assertThat(metaFile(itemId).exists()).isTrue()

        store.clear(itemId)
        assertThat(payloadFile(itemId).exists()).isFalse()
        assertThat(metaFile(itemId).exists()).isFalse()

        // 파일이 이미 부재인 상태에서 재호출해도 예외 없이 통과하고 부재가 유지된다.
        store.clear(itemId)
        assertThat(payloadFile(itemId).exists()).isFalse()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    // -----------------------------------------------------------------
    // 비승계 재기록과 계보 이월 (rewriteMainPreservingLineage)
    // -----------------------------------------------------------------

    private val lineageReason = SaveFailureReason(SaveFailureKind.INTERNAL, "lineage")

    /** 본 파일을 다른 내용으로 다시 쓰고 [mtime] 을 준다 — 이름 변경의 재기록 자리. */
    private fun rewriteMain(itemId: String, mtime: Long) {
        val main = mainFile(itemId)
        main.writeText("rewritten-main-content")
        main.setLastModified(mtime)
    }

    @Test
    fun `rewriteMainPreservingLineage - 기준선이 같은 사이드카는 재기록 뒤에도 제시된다`() = runTest {
        val itemId = "item-lineage-carry"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 555L, reason = lineageReason)
        var writes = 0

        val result = store.rewriteMainPreservingLineage(itemId) {
            writes++
            rewriteMain(itemId, mtime = 2_000_000L)
            "written"
        }

        assertThat(result).isEqualTo("written")
        assertThat(writes).isEqualTo(1)
        assertThat(store.findProposable(itemId)).isEqualTo(RecoverySnapshotMeta(failedAt = 555L, reason = lineageReason))
    }

    @Test
    fun `rewriteMainPreservingLineage - 이미 계보가 끊긴 사이드카는 옮기지 않아 다음 판정이 소거한다`() = runTest {
        val itemId = "item-lineage-broken"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 555L, reason = lineageReason)
        mainFile(itemId).setLastModified(1_500_000L)

        store.rewriteMainPreservingLineage(itemId) { rewriteMain(itemId, mtime = 2_000_000L) }

        assertThat(store.findProposable(itemId)).isNull()
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    @Test
    fun `rewriteMainPreservingLineage - 쓰기가 실패하면 예외를 전파하고 기준선을 옮기지 않는다`() = runTest {
        val itemId = "item-lineage-write-fails"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 555L, reason = lineageReason)

        val thrown = try {
            store.rewriteMainPreservingLineage(itemId) {
                rewriteMain(itemId, mtime = 2_000_000L)
                throw java.io.IOException("simulated rewrite failure")
            }
            null
        } catch (e: java.io.IOException) {
            e
        }

        assertThat(thrown).isNotNull()
        assertThat(store.findProposable(itemId)).isNull()
    }

    @Test
    fun `rewriteMainPreservingLineage - 사이드카가 없으면 쓰기만 한다`() = runTest {
        val itemId = "item-lineage-none"
        touchMainFile(itemId, mtime = 1_000_000L)

        val result = store.rewriteMainPreservingLineage(itemId) {
            rewriteMain(itemId, mtime = 2_000_000L)
            7
        }

        assertThat(result).isEqualTo(7)
        assertThat(mainFile(itemId).lastModified()).isEqualTo(2_000_000L)
        assertThat(metaFile(itemId).exists()).isFalse()
    }

    /**
     * 이월이 본 파일을 다시 쓰는 사이에 시작한 저장 실패 기록은 이월이 끝난 뒤에 기록된다 — 이월이 쓰기 전에 읽은
     * 옛 meta 로 새 기록을 덮지 않는다. 기록이 짧은 관측 창 안에 끝나는지(직렬화가 없으면 끝난다)를 함께 남기고,
     * 게이트를 푼 뒤 최종 제시 메타를 단언한다.
     */
    @Test
    fun `rewriteMainPreservingLineage - 재기록 도중 시작한 기록은 이월 뒤에 기록된다`() = runBlocking {
        val itemId = "item-lineage-serialized"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1_000L, reason = lineageReason)
        val writeStarted = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()

        val rewrite = async(Dispatchers.Default) {
            store.rewriteMainPreservingLineage(itemId) {
                writeStarted.complete(Unit)
                gate.await()
                rewriteMain(itemId, mtime = 3_000_000L)
            }
        }
        withTimeout(10_000L) { writeStarted.await() }
        val second = async(Dispatchers.Default) {
            store.record(itemId, Document.createEmpty(), failedAt = 2_000L, reason = lineageReason)
        }
        val recordedDuringRewrite = withTimeoutOrNull(1_000L) { second.await() } != null

        gate.complete(Unit)
        withTimeout(10_000L) {
            rewrite.await()
            second.await()
        }

        assertThat(store.findProposable(itemId)?.failedAt).isEqualTo(2_000L)
        assertThat(recordedDuringRewrite).isFalse()
    }

    /** 대조: 겹치지 않는 두 기록 뒤의 이월은 최신 기록을 그대로 옮긴다. */
    @Test
    fun `rewriteMainPreservingLineage - 겹치지 않으면 최신 기록이 옮겨진다`() = runTest {
        val itemId = "item-lineage-sequential"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1_000L, reason = lineageReason)
        store.record(itemId, Document.createEmpty(), failedAt = 2_000L, reason = lineageReason)

        store.rewriteMainPreservingLineage(itemId) { rewriteMain(itemId, mtime = 3_000_000L) }

        assertThat(store.findProposable(itemId)?.failedAt).isEqualTo(2_000L)
    }

    /** 경로 실패 흡수: 라이브러리 디렉터리 제공자가 던져도 `findProposable` 은 `null`(협조적 취소 말고는 던지지 않는다). */
    @Test
    fun `findProposable - 경로를 얻지 못하면 던지지 않고 null`() = runTest {
        assertThat(unresolvableStore().findProposable("item-unresolvable")).isNull()
    }

    /** 경로 실패 흡수: `readDocument` 도 `null` — 실패 갈래의 로그 · 소거가 경로를 다시 얻다 던지지 않는다. */
    @Test
    fun `readDocument - 경로를 얻지 못하면 던지지 않고 null`() = runTest {
        assertThat(unresolvableStore().readDocument("item-unresolvable")).isNull()
    }

    /** 경로 실패 흡수: 계보 이월이 경로를 얻지 못해도 호출자의 쓰기는 돌고 그 결과가 돌아온다(계보 실패는 재기록을 막지 않는다). */
    @Test
    fun `rewriteMainPreservingLineage - 경로를 얻지 못해도 쓰기는 돌고 결과를 돌려준다`() = runTest {
        var writes = 0
        val result = unresolvableStore().rewriteMainPreservingLineage("item-unresolvable") { writes++; "written" }

        assertThat(writes).isEqualTo(1)
        assertThat(result).isEqualTo("written")
    }

    private fun unresolvableStore() = SidecarRecoverySnapshotStore(
        fileManager = fileManager,
        serializer = serializer,
        json = json,
        baseDirProvider = { throw IllegalStateException("라이브러리 디렉터리를 얻지 못함") },
        mainFileNameProvider = testLibraryFiles()::generateLibraryFileName,
    )
}
