package com.starpiece.typen.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.SaveFailureRecord
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
 * [MarkerFileSaveFailureStore] 단위 테스트 — 마커 파일 왕복 + 페이로드 경계(문서 본문 0 바이트).
 *
 * # 시나리오
 *
 * - **T-RT1**: record → get 왕복 (failedAt · 원인 분류 · 진단 코드 보존)
 * - **T-RT2**: get (마커 없음) → null
 * - **T-RT3**: clear → 마커 파일 소거, 이후 get → null
 * - **T-RT4**: clear (마커 없음) → 멱등, 예외 없음
 * - **T-D5A**: record 가 쓴 마커 페이로드는 `failedAt` · `kind` · `diagnostic` 과 구 판독기 호환 `reason`(= 분류
 *   이름)만 보유 — 문서 본문 없음
 * - **T-LG**: 분류 도입 전 마커(`reason` 에 개발자용 메시지) · 모르는 분류 이름은 [SaveFailureKind.UNKNOWN] 으로
 *   읽고 그 메시지는 버린다
 * - **T-F2a~c**: 손상·불가독 마커는 예외가 아니라 `null` 로 축약
 *   ([com.starpiece.typen.domain.library.repository.SaveFailureStore.get] 예외 계약)
 * - **T-F2d**: 마커 경로를 얻지 못해도(디렉터리 제공자가 던짐) 예외가 아니라 `null` 로 축약 — 같은 계약
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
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
        fileManager = testFileManager(context)
        json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        store = MarkerFileSaveFailureStore(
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

    private fun markerFile(itemId: String): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(File(context.filesDir, "library"), "$itemId.typen.savefail")
    }

    @Test
    fun `T-RT1 - record then get round-trips failedAt and reason`() = runTest {
        val itemId = "item-rt1"
        val record = SaveFailureRecord(
            failedAt = 1_700_000_000_000L,
            reason = SaveFailureReason(SaveFailureKind.WRITE_FAILED, "IOException ← ErrnoException"),
        )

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
        store.record(itemId, SaveFailureRecord(failedAt = 1L, reason = SaveFailureReason(SaveFailureKind.INTERNAL, null)))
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
    fun `T-D5A - marker payload holds only failedAt and failure reason, no document body`() = runTest {
        val itemId = "item-d5a"
        store.record(
            itemId,
            SaveFailureRecord(failedAt = 42L, reason = SaveFailureReason(SaveFailureKind.WRITE_FAILED, "IOException")),
        )

        val raw = markerFile(itemId).readText(Charsets.UTF_8)
        val parsed: JsonObject = json.parseToJsonElement(raw).jsonObject

        assertThat(parsed.keys).containsExactly("failedAt", "reason", "kind", "diagnostic")
        // 구 판독기 호환 키는 분류 이름만 담는다 — 경로 · 문서 ID 가 들어갈 자리가 없다.
        assertThat(parsed["reason"]?.jsonPrimitive?.content).isEqualTo("WRITE_FAILED")
        // 소용량 단일 레코드 — 문서 본문 어떤 형태로도 포함되지 않음을 크기로도 방증.
        assertThat(raw.toByteArray(Charsets.UTF_8).size).isLessThan(200)
    }

    /** T-LG1: 분류 도입 전 마커 — 개발자용 메시지(절대 경로)만 든 `reason` 은 버리고 UNKNOWN 으로 읽는다. */
    @Test
    fun `T-LG1 - legacy marker without kind is read as UNKNOWN and its message is dropped`() = runTest {
        val itemId = "item-lg1"
        markerFile(itemId).apply { parentFile?.mkdirs() }.writeText(
            """{"failedAt":7,"reason":"Failed to move temporary file to target: /data/user/0/x/files/library/a.typen."}""",
            Charsets.UTF_8,
        )

        assertThat(store.get(itemId)).isEqualTo(
            SaveFailureRecord(failedAt = 7L, reason = SaveFailureReason(SaveFailureKind.UNKNOWN, null)),
        )
    }

    /** T-LG2: 모르는 분류 이름(이후 빌드가 더한 분류 등) → UNKNOWN, 진단 코드는 보존. */
    @Test
    fun `T-LG2 - unknown kind name is read as UNKNOWN keeping the diagnostic code`() = runTest {
        val itemId = "item-lg2"
        markerFile(itemId).apply { parentFile?.mkdirs() }.writeText(
            """{"failedAt":8,"reason":"FUTURE_KIND","kind":"FUTURE_KIND","diagnostic":"FooException"}""",
            Charsets.UTF_8,
        )

        assertThat(store.get(itemId)).isEqualTo(
            SaveFailureRecord(failedAt = 8L, reason = SaveFailureReason(SaveFailureKind.UNKNOWN, "FooException")),
        )
    }

    // ========================================
    // T-F2 — 손상 마커 폴백 (Editor 진입 크래시 방지선)
    // ========================================

    /**
     * T-F2a: 비 JSON payload → `null`.
     *
     * 소비처(`EditorScreenHost` 재진입 표출)가 예외 처리 없이 호출하므로, 여기서 던지면 손상된
     * 마커 하나가 문서 진입 자체를 막는 크래시가 된다.
     */
    @Test
    fun `T-F2a - non-JSON marker payload is treated as absent`() = runTest {
        val itemId = "item-f2a"
        markerFile(itemId).apply {
            parentFile?.mkdirs()
            writeText("이건 JSON 이 아니다 \u0000\u0001", Charsets.UTF_8)
        }

        assertThat(store.get(itemId)).isNull()
    }

    /** T-F2b: JSON 이지만 스키마 불일치(필수 필드 결손) → `null`. */
    @Test
    fun `T-F2b - schema-mismatched marker payload is treated as absent`() = runTest {
        val itemId = "item-f2b"
        markerFile(itemId).apply {
            parentFile?.mkdirs()
            writeText("""{"unexpected":"shape"}""", Charsets.UTF_8)
        }

        assertThat(store.get(itemId)).isNull()
    }

    /** T-F2c: 마커 경로가 읽을 수 없는 형태(디렉토리)여도 → `null` (I/O 실패 축약). */
    @Test
    fun `T-F2c - unreadable marker path is treated as absent`() = runTest {
        val itemId = "item-f2c"
        markerFile(itemId).mkdirs() // 파일이 아니라 디렉토리 — exists() 는 true

        assertThat(store.get(itemId)).isNull()
    }

    /** T-F2d: 라이브러리 디렉터리 제공자가 던져 마커 경로를 얻지 못해도 → `null` (경로 실패 축약). */
    @Test
    fun `T-F2d - failure to resolve the marker path is treated as absent`() = runTest {
        val unresolvable = MarkerFileSaveFailureStore(
            fileManager = fileManager,
            json = json,
            baseDirProvider = { throw IllegalStateException("라이브러리 디렉터리를 얻지 못함") },
        )

        assertThat(unresolvable.get("item-f2d")).isNull()
    }
}
