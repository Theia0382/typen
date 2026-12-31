package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.layout.PageFlowAxis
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
 * [SidecarPageFlowAxisStore] — 사이드카 왕복 · 부재 · 손상 · 모르는 값 · 지움 · orphan sweep.
 *
 * 사이드카 경로는 `{itemId}.typen.pageflow` 리터럴, payload 는 `{"axis":"vertical"|"horizontal"}` 리터럴이다(저장
 * 문자열 상수를 쓰지 않는 독립 오라클).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SidecarPageFlowAxisStoreTest : BaseTest() {

    private lateinit var store: SidecarPageFlowAxisStore
    private lateinit var baseDir: File

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val fileManager = testFileManager(context)
        baseDir = File(testLibraryFiles().getDefaultDirectory()).apply { mkdirs() }
        store = SidecarPageFlowAxisStore(
            fileManager = fileManager,
            json = Json { prettyPrint = false; ignoreUnknownKeys = true; encodeDefaults = true },
            baseDirProvider = { baseDir },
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

    private fun sidecar(itemId: String) = File(baseDir, "$itemId.typen.pageflow")

    @Test
    fun writeThenRead_roundTripsBothAxesWithLiteralPayload() = runTest {
        store.write("item-1", PageFlowAxis.HORIZONTAL)
        assertThat(sidecar("item-1").readText()).isEqualTo("""{"axis":"horizontal"}""")
        assertThat(store.read("item-1")).isEqualTo(PageFlowAxis.HORIZONTAL)

        store.write("item-1", PageFlowAxis.VERTICAL)
        assertThat(sidecar("item-1").readText()).isEqualTo("""{"axis":"vertical"}""")
        assertThat(store.read("item-1")).isEqualTo(PageFlowAxis.VERTICAL)
    }

    @Test
    fun read_absentCorruptOrUnknownValue_isNull() = runTest {
        assertThat(store.read("absent")).isNull()

        sidecar("corrupt").writeText("축이 아니다")
        assertThat(store.read("corrupt")).isNull()

        sidecar("unknown").writeText("""{"axis":"diagonal"}""")
        assertThat(store.read("unknown")).isNull()

        // 대조 — 같은 모양의 아는 값은 읽힌다.
        sidecar("known").writeText("""{"axis":"horizontal"}""")
        assertThat(store.read("known")).isEqualTo(PageFlowAxis.HORIZONTAL)
    }

    @Test
    fun clear_removesSidecarAndIsIdempotent() = runTest {
        store.write("item-2", PageFlowAxis.HORIZONTAL)
        store.clear("item-2")
        assertThat(sidecar("item-2").exists()).isFalse()
        store.clear("item-2")
        store.clear("never-written")
        assertThat(store.read("item-2")).isNull()
    }

    @Test
    fun purgeOrphans_removesOnlyDeadSidecarsAndLeavesOtherFiles() = runTest {
        store.write("live", PageFlowAxis.HORIZONTAL)
        store.write("ghost", PageFlowAxis.HORIZONTAL)
        val document = File(baseDir, "ghost.typen").apply { writeText("문서") }
        val anchor = File(baseDir, "ghost.typen.viewport").apply { writeText("{}") }

        store.purgeOrphans(setOf("live"))

        assertThat(sidecar("ghost").exists()).isFalse()
        assertThat(sidecar("live").exists()).isTrue()
        assertThat(document.exists()).isTrue()
        assertThat(anchor.exists()).isTrue()
    }
}
