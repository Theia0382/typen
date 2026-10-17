package com.starpiece.docunote.data.preferences

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.testing.LibraryTestEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File

/** 사용자 설정 파일의 `filesDir` 기준 경로 — 제품 상수를 쓰지 않는 독립 리터럴 오라클. */
private const val PREFERENCES_FILE_PATH = "datastore/user_preferences.json"

/**
 * [DataStoreRotationSnapRepository] — 회전 스냅 설정의 기본값(켬) · 기록 · 재시작 영속, 그리고 같은 설정 파일을 쓰는
 * 최근 사용 색 · 기본 페이지 배열 축과의 공존. 순수 JVM(`datastore-core` 는 `java.io.File` 기반).
 */
class DataStoreRotationSnapRepositoryTest {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun newScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun writePreferences(filesDir: File, text: String) {
        File(filesDir, PREFERENCES_FILE_PATH).apply { parentFile?.mkdirs(); writeText(text) }
    }

    @Test
    fun noFile_readsEnabled() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope = newScope()
            val repository = DataStoreRotationSnapRepository(createUserPreferencesDataStore(env.filesDir, json, scope))
            assertThat(repository.enabled.first()).isTrue()
            scope.cancel()
        }
    }

    @Test
    fun setDisabled_persistsAcrossRestart() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope1 = newScope()
            DataStoreRotationSnapRepository(createUserPreferencesDataStore(env.filesDir, json, scope1)).set(false)
            scope1.cancel()

            val scope2 = newScope()
            val repository2 = DataStoreRotationSnapRepository(createUserPreferencesDataStore(env.filesDir, json, scope2))
            assertThat(repository2.enabled.first()).isFalse()
            scope2.cancel()
        }
    }

    /** 옛 앱이 쓴 파일(회전 스냅 필드 없음) — 켬으로 읽고 다른 필드는 그대로. */
    @Test
    fun missingField_readsEnabledAndKeepsOtherFields() = runBlocking {
        LibraryTestEnvironment().use { env ->
            writePreferences(env.filesDir, """{"recentColors":[1728156],"defaultPageFlowAxis":"horizontal"}""")
            val scope = newScope()
            val store = createUserPreferencesDataStore(env.filesDir, json, scope)
            assertThat(DataStoreRotationSnapRepository(store).enabled.first()).isTrue()
            assertThat(DataStoreRecentColorRepository(store).recentColors.first()).isEqualTo(listOf(1728156))
            assertThat(DataStoreDefaultPageFlowAxisRepository(store).defaultAxis.first()).isEqualTo(PageFlowAxis.HORIZONTAL)
            scope.cancel()
        }
    }

    /** 회전 스냅 기록이 같은 파일의 다른 필드를 덮지 않는다(레코드 copy). */
    @Test
    fun setDisabled_keepsOtherFields() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope = newScope()
            val store = createUserPreferencesDataStore(env.filesDir, json, scope)
            DataStoreRecentColorRepository(store).record(0x1A5E9C)
            DataStoreDefaultPageFlowAxisRepository(store).set(PageFlowAxis.HORIZONTAL)
            DataStoreRotationSnapRepository(store).set(false)
            assertThat(DataStoreRecentColorRepository(store).recentColors.first()).isEqualTo(listOf(0x1A5E9C))
            assertThat(DataStoreDefaultPageFlowAxisRepository(store).defaultAxis.first()).isEqualTo(PageFlowAxis.HORIZONTAL)
            assertThat(File(env.filesDir, PREFERENCES_FILE_PATH).readText()).contains(""""rotationSnapEnabled":false""")
            scope.cancel()
        }
    }
}
