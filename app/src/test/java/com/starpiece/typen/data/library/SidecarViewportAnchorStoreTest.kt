package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.testing.BaseTest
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
import com.starpiece.typen.testing.testFileManager
import com.starpiece.typen.testing.testLibraryFiles

/**
 * [SidecarViewportAnchorStore] 단위 테스트 — 사이드카 왕복 + 손상 폴백 + orphan sweep 경계.
 *
 * # 시나리오
 *
 * - write → read 왕복 (pageId/pageIndex/point 보존)
 * - read (사이드카 없음) → null
 * - 비 JSON payload → null
 * - 필드 `pageId`·`pageIndex`·`x`·`y` 의 raw payload 는 그대로 앵커로 읽히고, 같은 모양에서
 *   pageIndex 만 음수(스키마상 유효하나 [ViewportAnchor] invariant 위반)면 null
 * - clear 는 있던 사이드카를 지우고, 반복·부재 호출도 예외 없이 끝난다(멱등)
 * - purgeOrphans 는 `.typen` 본 파일과 `.typen.savefail` 마커를 건드리지 않는다
 * - 사이드카 파일 경로는 `{itemId}.typen.viewport` 리터럴이다
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SidecarViewportAnchorStoreTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var json: Json
    private lateinit var store: SidecarViewportAnchorStore

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = testFileManager(context)
        json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        store = SidecarViewportAnchorStore(
            fileManager = fileManager,
            json = json,
            baseDirProvider = { File(testLibraryFiles().getDefaultDirectory()) },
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

    private fun anchorFile(itemId: String): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(File(context.filesDir, "library"), "$itemId.typen.viewport")
    }

    @Test
    fun `write then read round-trips pageId pageIndex and point`() = runTest {
        val itemId = "item-sa"
        val anchor = ViewportAnchor(
            pageId = PageId("page-2"),
            pageIndex = 2,
            point = PointEMU(Emu(3_780_000L), Emu(2_000_000L)),
        )

        store.write(itemId, anchor)
        val loaded = store.read(itemId)

        assertThat(loaded).isEqualTo(anchor)
    }

    @Test
    fun `read returns null when no sidecar exists`() = runTest {
        assertThat(store.read("no-such-item")).isNull()
    }

    @Test
    fun `non-JSON sidecar payload is treated as absent`() = runTest {
        val itemId = "item-sc"
        anchorFile(itemId).apply {
            parentFile?.mkdirs()
            writeText("이건 JSON 이 아니다 \u0000\u0001", Charsets.UTF_8)
        }

        assertThat(store.read(itemId)).isNull()
    }

    @Test
    fun `negative pageIndex sidecar violates anchor invariant and is treated as absent`() = runTest {
        val itemId = "item-sd"
        anchorFile(itemId).parentFile?.mkdirs()

        // 대조 — 같은 필드 모양에 순번만 유효하면 앵커로 읽힌다. 아래 null 이 해석 실패가 아니라
        // invariant 위반 때문임을 가른다.
        anchorFile(itemId).writeText("""{"pageId":"page-x","pageIndex":1,"x":7,"y":9}""", Charsets.UTF_8)
        assertThat(store.read(itemId)).isEqualTo(ViewportAnchor(PageId("page-x"), 1, PointEMU(Emu(7L), Emu(9L))))

        anchorFile(itemId).writeText("""{"pageId":"page-x","pageIndex":-1,"x":7,"y":9}""", Charsets.UTF_8)
        assertThat(store.read(itemId)).isNull()
    }

    @Test
    fun `clear removes an existing sidecar and repeated or absent clears complete without error`() = runTest {
        val itemId = "item-se"
        store.write(itemId, ViewportAnchor(PageId("page-0"), 0, PointEMU(Emu(1L), Emu(2L))))
        assertThat(anchorFile(itemId).exists()).isTrue()

        store.clear(itemId)
        assertThat(anchorFile(itemId).exists()).isFalse()
        assertThat(store.read(itemId)).isNull()

        store.clear(itemId)
        store.clear("never-recorded")
        assertThat(anchorFile(itemId).exists()).isFalse()
        assertThat(anchorFile("never-recorded").exists()).isFalse()
    }

    @Test
    fun `purgeOrphans does not touch typen main file or savefail marker`() = runTest {
        val orphanId = "item-orphan"
        store.write(orphanId, ViewportAnchor(PageId("page-0"), 0, PointEMU(Emu(0L), Emu(0L))))

        val baseDir = File(testLibraryFiles().getDefaultDirectory())
        val mainFile = File(baseDir, "$orphanId.typen").apply {
            parentFile?.mkdirs()
            writeText("not a real container", Charsets.UTF_8)
        }
        val markerFile = File(baseDir, "$orphanId.typen.savefail").apply {
            writeText("""{"failedAt":1,"reason":"x"}""", Charsets.UTF_8)
        }

        store.purgeOrphans(liveItemIds = emptySet())

        assertThat(anchorFile(orphanId).exists()).isFalse()
        assertThat(mainFile.exists()).isTrue()
        assertThat(markerFile.exists()).isTrue()
    }

    @Test
    fun `sidecar payload keeps the point as integer EMU under the x and y keys`() = runTest {
        val itemId = "item-sh"
        store.write(itemId, ViewportAnchor(PageId("page-1"), 1, PointEMU(Emu(-12_700L), Emu(2_000_000L))))

        assertThat(anchorFile(itemId).readText(Charsets.UTF_8))
            .isEqualTo("""{"pageId":"page-1","pageIndex":1,"x":-12700,"y":2000000}""")
    }

    @Test
    fun `sidecar file path is the itemId dot typen dot viewport literal`() = runTest {
        val itemId = "item-sg"
        store.write(itemId, ViewportAnchor(PageId("page-0"), 0, PointEMU(Emu(1L), Emu(2L))))

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val expected = File(File(context.filesDir, "library"), "item-sg.typen.viewport")
        assertThat(expected.exists()).isTrue()
    }
}
