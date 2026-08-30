package com.starpiece.docunote.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.image.MediaBytesStore
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.model.RectEMU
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
 * [SidecarRecoverySnapshotStore] 단위 테스트 — 기록 실측 / 세대 대조 / 읽기 처분 / 세대 교체.
 *
 * # 시나리오 (Planning §4.1)
 *
 * - **T-AC1-4**: `record` 가 payload+meta 2 파일을 실제로 남기고, payload 가 표준
 *   `deserialize` 로 라운드트립한다 — 이미지 media 포함 동등성까지 포함
 * - **T-AC2-2**: `findProposable` 4 케이스(mtime 동률/후속 갱신/역행/본 파일 부재) +
 *   불완전 쌍(meta 없는 payload)/손상 meta 축약
 * - **T-AC2-3**: `readDocument` 정상 읽기(byte sink 등록 포함) / 손상 payload 소거
 * - **T-AC3-1**: 동일 항목 2 회 `record` → 최신 세대만 남고 그 내용으로 대체
 *
 * mtime 비교는 실 write 타이밍에 의존하지 않도록 `File.setLastModified` 로 명시 제어한다
 * (ms 해상도 flaky 차단).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SidecarRecoverySnapshotStoreTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var json: Json
    private lateinit var mediaStore: MediaBytesStore
    private lateinit var serializer: DnoteDocumentSerializer
    private lateinit var store: SidecarRecoverySnapshotStore

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = LocalFileManager(context)
        json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        mediaStore = MediaBytesStore()
        serializer = DnoteDocumentSerializer(
            imageByteSourceResolver = mediaStore,
            imageByteSink = mediaStore,
        )
        store = SidecarRecoverySnapshotStore(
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

    /** 본 파일을 임의 내용으로 만들고 [mtime] 을 명시 주입한다. */
    private fun touchMainFile(itemId: String, mtime: Long) {
        val main = mainFile(itemId)
        main.parentFile?.mkdirs()
        main.writeText("main-file-content")
        main.setLastModified(mtime)
    }

    /** 이미지 1 개를 포함한 최소 유효 [Document] — referenceKey 는 [mediaStore] 에 등록된다. */
    private fun documentWithImage(referenceKey: String, bytes: ByteArray): Document {
        mediaStore.storeBytes(referenceKey, bytes)
        val image = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = 0, top = 0, right = 5000, bottom = 4000),
            zOrder = 1,
            referenceKey = referenceKey,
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

            store.record(itemId, document, failedAt = 1_700_000_000_000L, reason = "disk full")

            assertThat(payloadFile(itemId).exists()).isTrue()
            assertThat(metaFile(itemId).exists()).isTrue()

            // 표준 deserialize (검증 게이트 포함) 로도 정상 라운드트립해야 한다 — 유효 문서 케이스.
            val restored = payloadFile(itemId).inputStream().use { serializer.deserialize(it) }

            assertThat(restored.id).isEqualTo(document.id)
            val restoredImage = (restored.pages.first() as PermanentPage).overlays.first() as ImageElement
            assertThat(restoredImage.referenceKey).isEqualTo(referenceKey)
            assertThat(restoredImage.mimeType).isEqualTo("image/png")
            // media 포함 동등성 — 등록된 byte 가 그대로 sink 에 재등록된다.
            assertThat(mediaStore.resolveBytes(referenceKey)).isEqualTo(bytes)
        }

    // ========================================
    // T-AC2-2 — findProposable 4 케이스 + 불완전 쌍/손상 meta
    // ========================================

    @Test
    fun `findProposable - 현재 mtime 이 기록 시점 기준선과 같으면 제시한다`() = runTest {
        val itemId = "item-c-eq-m"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 555L, reason = "disk full")

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isEqualTo(RecoverySnapshotMeta(failedAt = 555L, reason = "disk full"))
        assertThat(payloadFile(itemId).exists()).isTrue()
        assertThat(metaFile(itemId).exists()).isTrue()
    }

    @Test
    fun `findProposable - 본 파일이 후속 갱신되어 mtime 이 전진하면 제시하지 않고 소거한다`() = runTest {
        val itemId = "item-c-gt-m"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = "boom")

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
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = "boom")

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
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = "target absent at record time")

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
    fun `findProposable - 손상된 meta 는 null 로 축약하고 파일을 남긴다`() = runTest {
        val itemId = "item-corrupt-meta"
        touchMainFile(itemId, mtime = 1_000_000L)
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = "boom")
        metaFile(itemId).writeText("이건 JSON 이 아니다  ", Charsets.UTF_8)

        val proposed = store.findProposable(itemId)

        assertThat(proposed).isNull()
        // 손상 meta 는 readDocument 의 손상 payload 처분과 달리 소거하지 않는다 —
        // 마커의 손상 페이로드 축약(clear 없이 null)과 동형.
        assertThat(payloadFile(itemId).exists()).isTrue()
        assertThat(metaFile(itemId).exists()).isTrue()
    }

    // ========================================
    // T-AC2-3 — readDocument
    // ========================================

    @Test
    fun `readDocument - 정상 payload 는 Document 를 반환하고 이미지 byte 를 sink 에 재등록한다`() = runTest {
        val itemId = "item-read-ok"
        val referenceKey = "media/img-read-ok.png"
        val bytes = ByteArray(32) { (it * 3).toByte() }
        val document = documentWithImage(referenceKey, bytes)
        store.record(itemId, document, failedAt = 1L, reason = "boom")

        // 새 세션을 시뮬레이션 — sink 에 미리 등록된 byte 를 지운다.
        mediaStore.removeBytes(referenceKey)
        assertThat(mediaStore.resolveBytes(referenceKey)).isNull()

        val restored = store.readDocument(itemId)

        assertThat(restored).isNotNull()
        assertThat(restored?.id).isEqualTo(document.id)
        // deserializeForRecovery 의 media 복원이 byte sink 등록까지 수행한다.
        assertThat(mediaStore.resolveBytes(referenceKey)).isEqualTo(bytes)
    }

    @Test
    fun `readDocument - 손상 payload 는 저장소가 양 파일을 소거한 뒤 null 을 반환한다`() = runTest {
        val itemId = "item-read-corrupt"
        store.record(itemId, Document.createEmpty(), failedAt = 1L, reason = "boom")
        assertThat(payloadFile(itemId).exists()).isTrue()
        assertThat(metaFile(itemId).exists()).isTrue()

        // ZIP 컨테이너로서 읽을 수 없는 payload 로 손상시킨다.
        payloadFile(itemId).writeText("이건 .dnote ZIP 이 아니다", Charsets.UTF_8)

        val restored = store.readDocument(itemId)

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
        store.record(itemId, first, failedAt = 1L, reason = "first failure")

        val second = Document.createEmpty()
        store.record(itemId, second, failedAt = 2L, reason = "second failure")

        // 항목당 payload 1 + meta 1 만 존재 — 세대 누적이 없다.
        val recoveryFiles = File(libraryDir(), "recovery").listFiles()
            ?.filter { it.name.startsWith(itemId) }
            .orEmpty()
        assertThat(recoveryFiles).hasSize(2)

        // 최신(2 번째) 기록 내용만 조회·읽기된다.
        val proposed = store.findProposable(itemId)
        assertThat(proposed).isEqualTo(RecoverySnapshotMeta(failedAt = 2L, reason = "second failure"))

        val restored = store.readDocument(itemId)
        assertThat(restored?.id).isEqualTo(second.id)
        assertThat(restored?.id).isNotEqualTo(first.id)
    }
}
