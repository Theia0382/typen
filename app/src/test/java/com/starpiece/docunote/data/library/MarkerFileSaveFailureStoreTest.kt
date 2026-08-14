package com.starpiece.docunote.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [MarkerFileSaveFailureStore] 단위 테스트 — 마커 파일 왕복 + 페이로드 경계(문서 본문 0 바이트).
 *
 * # 시나리오
 *
 * - **T-RT1**: record → get 왕복 (failedAt/reason 보존)
 * - **T-RT2**: get (마커 없음) → null
 * - **T-RT3**: clear → 마커 파일 소거, 이후 get → null
 * - **T-RT4**: clear (마커 없음) → 멱등, 예외 없음
 * - **T-D5A**: record 가 쓴 마커 페이로드는 `failedAt`/`reason` 2 필드만 보유 — 문서 본문 없음
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class MarkerFileSaveFailureStoreTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var json: Json
    private lateinit var store: MarkerFileSaveFailureStore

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
        store = MarkerFileSaveFailureStore(
            fileManager = fileManager,
            json = json,
            baseDirProvider = { File(fileManager.getDefaultDirectory()) },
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

    private fun markerFile(itemId: String): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(File(context.filesDir, "library"), "$itemId.dnote.savefail")
    }

    @Test
    fun `T-RT1 - record then get round-trips failedAt and reason`() = runTest {
        val itemId = "item-rt1"
        val record = SaveFailureRecord(failedAt = 1_700_000_000_000L, reason = "disk full")

        store.record(itemId, record)
        val loaded = store.get(itemId)

        assertThat(loaded).isEqualTo(record)
    }

    @Test
    fun `T-RT2 - get returns null when no marker exists`() = runTest {
        val loaded = store.get("no-such-item")

        assertThat(loaded).isNull()
    }

    @Test
    fun `T-RT3 - clear removes marker file, subsequent get returns null`() = runTest {
        val itemId = "item-rt3"
        store.record(itemId, SaveFailureRecord(failedAt = 1L, reason = "boom"))
        assertThat(markerFile(itemId).exists()).isTrue()

        store.clear(itemId)

        assertThat(markerFile(itemId).exists()).isFalse()
        assertThat(store.get(itemId)).isNull()
    }

    @Test
    fun `T-RT4 - clear is idempotent when marker absent`() = runTest {
        // 예외 없이 반환되면 통과 — 마커가 애초에 없는 상태에서 호출.
        store.clear("never-recorded")

        assertThat(markerFile("never-recorded").exists()).isFalse()
    }

    @Test
    fun `T-D5A - marker payload holds only failedAt and reason, no document body`() = runTest {
        val itemId = "item-d5a"
        store.record(itemId, SaveFailureRecord(failedAt = 42L, reason = "network unreachable"))

        val raw = markerFile(itemId).readText(Charsets.UTF_8)
        val parsed: JsonObject = json.parseToJsonElement(raw).jsonObject

        assertThat(parsed.keys).containsExactly("failedAt", "reason")
        // 소용량 단일 레코드 — 문서 본문 어떤 형태로도 포함되지 않음을 크기로도 방증.
        assertThat(raw.toByteArray(Charsets.UTF_8).size).isLessThan(200)
    }
}
