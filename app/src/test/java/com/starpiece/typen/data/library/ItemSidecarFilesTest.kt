package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.test.runTest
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
 * [ItemSidecarFiles] — 경로 · 읽기 골격(부재 · 해독 예외 · 경로 실패 · 해독 null) · 쓰기 왕복 · 지움 멱등 · 고아 회수.
 *
 * 사이드카 경로는 `{itemId}.typen.sample` 리터럴, payload 는 테스트가 고른 문자열 리터럴이다(구성요소의 접미사
 * 인자를 다시 읽지 않는 독립 오라클).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ItemSidecarFilesTest : BaseTest() {

    private lateinit var files: ItemSidecarFiles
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
        files = ItemSidecarFiles(
            fileManager = fileManager,
            baseDirProvider = { baseDir },
            suffix = ".typen.sample",
            logTag = "ItemSidecarFilesTest",
            label = "sample",
            logger = NoOpLogger,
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

    private fun sidecar(itemId: String) = File(baseDir, "$itemId.typen.sample")

    @Test
    fun file_isBaseDirSlashItemIdPlusSuffix() {
        assertThat(files.file("item-1")).isEqualTo(sidecar("item-1"))
    }

    @Test
    fun writeThenRead_roundTripsPayloadAsUtf8Text() = runTest {
        files.write("item-1", "값 하나")
        assertThat(sidecar("item-1").readText(Charsets.UTF_8)).isEqualTo("값 하나")
        assertThat(files.read("item-1") { it }).isEqualTo("값 하나")

        files.write("item-1", "값 둘")
        assertThat(sidecar("item-1").readText(Charsets.UTF_8)).isEqualTo("값 둘")
        assertThat(files.read("item-1") { it }).isEqualTo("값 둘")
    }

    @Test
    fun read_absentFileIsNullWithoutCallingDecode() = runTest {
        var decodeCalls = 0
        val value = files.read("absent") { text -> decodeCalls++; text }
        assertThat(value).isNull()
        assertThat(decodeCalls).isEqualTo(0)
    }

    @Test
    fun read_decodeThrowingIsAbsorbedAsNull() = runTest {
        sidecar("corrupt").writeText("손상")
        val value: String? = files.read("corrupt") { throw IllegalArgumentException("해독 불가") }
        assertThat(value).isNull()

        // 대조 — 같은 파일을 던지지 않는 해독으로 읽으면 내용이 나온다.
        assertThat(files.read("corrupt") { it }).isEqualTo("손상")
    }

    /** 라이브러리 디렉터리 제공자가 던져 경로를 얻지 못해도 → `null`, 해독은 부르지 않는다(협조적 취소 말고는 던지지 않는다). */
    @Test
    fun read_unresolvablePathIsAbsorbedAsNull() = runTest {
        val unresolvable = ItemSidecarFiles(
            fileManager = testFileManager(ApplicationProvider.getApplicationContext()),
            baseDirProvider = { throw IllegalStateException("라이브러리 디렉터리를 얻지 못함") },
            suffix = ".typen.sample",
            logTag = "ItemSidecarFilesTest",
            label = "sample",
            logger = NoOpLogger,
        )
        var decodeCalls = 0
        val value: String? = unresolvable.read("item") { decodeCalls++; it }
        assertThat(value).isNull()
        assertThat(decodeCalls).isEqualTo(0)
    }

    @Test
    fun read_decodeReturningNullIsNull() = runTest {
        sidecar("unusable").writeText("쓸 수 없는 값")
        assertThat(files.read<String>("unusable") { null }).isNull()
    }

    @Test
    fun clear_removesSidecarAndIsIdempotent() = runTest {
        files.write("item-2", "값")
        files.clear("item-2")
        assertThat(sidecar("item-2").exists()).isFalse()
        files.clear("item-2")
        files.clear("never-written")
        assertThat(files.read("item-2") { it }).isNull()
    }

    @Test
    fun purgeOrphans_removesOnlyDeadSidecarsAndLeavesOtherFiles() = runTest {
        files.write("live", "값")
        files.write("ghost", "값")
        val document = File(baseDir, "ghost.typen").apply { writeText("문서") }
        val otherSidecar = File(baseDir, "ghost.typen.other").apply { writeText("{}") }

        files.purgeOrphans(setOf("live"))

        assertThat(sidecar("ghost").exists()).isFalse()
        assertThat(sidecar("live").exists()).isTrue()
        assertThat(document.exists()).isTrue()
        assertThat(otherSidecar.exists()).isTrue()
    }

    @Test
    fun purgeOrphans_missingBaseDirIsNoOp() = runTest {
        val absentDir = File(baseDir, "absent-dir")
        val detached = ItemSidecarFiles(
            fileManager = testFileManager(ApplicationProvider.getApplicationContext()),
            baseDirProvider = { absentDir },
            suffix = ".typen.sample",
            logTag = "ItemSidecarFilesTest",
            label = "sample",
            logger = NoOpLogger,
        )
        detached.purgeOrphans(emptySet())
        assertThat(absentDir.exists()).isFalse()
    }
}
