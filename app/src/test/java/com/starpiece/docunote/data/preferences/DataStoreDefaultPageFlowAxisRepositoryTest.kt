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
 * [DataStoreDefaultPageFlowAxisRepository] — 앱 기본 축의 기본값 · 기록 · 재시작 영속, 그리고 같은 설정 파일을 쓰는
 * 최근 사용 색과의 공존.
 *
 * 핵심 판별 leg: 설정 파일에 모르는 축 값(`"diagonal"` — 더 새 앱이 쓴 값)이 있어도 상하로 읽고, **같은 파일의 최근
 * 사용 색이 보존된다**. 축 필드를 enum 직렬화로 두면 모르는 값이 역직렬화 예외 → 손상 처리(파일 교체)로 넘어가 최근
 * 사용 색까지 사라진다. 순수 JVM(`datastore-core` 는 `java.io.File` 기반).
 */
class DataStoreDefaultPageFlowAxisRepositoryTest {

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
    fun noFile_readsVertical() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope = newScope()
            val repository = DataStoreDefaultPageFlowAxisRepository(createUserPreferencesDataStore(env.filesDir, json, scope))
            assertThat(repository.defaultAxis.first()).isEqualTo(PageFlowAxis.VERTICAL)
            scope.cancel()
        }
    }

    @Test
    fun setHorizontal_persistsAcrossRestart() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope1 = newScope()
            DataStoreDefaultPageFlowAxisRepository(createUserPreferencesDataStore(env.filesDir, json, scope1))
                .set(PageFlowAxis.HORIZONTAL)
            scope1.cancel()

            val scope2 = newScope()
            val repository2 = DataStoreDefaultPageFlowAxisRepository(createUserPreferencesDataStore(env.filesDir, json, scope2))
            assertThat(repository2.defaultAxis.first()).isEqualTo(PageFlowAxis.HORIZONTAL)
            scope2.cancel()
        }
    }

    /** 옛 앱이 쓴 파일(축 필드 없음) — 상하로 읽고 최근 사용 색은 그대로. */
    @Test
    fun missingField_readsVerticalAndKeepsRecentColors() = runBlocking {
        LibraryTestEnvironment().use { env ->
            writePreferences(env.filesDir, """{"recentColors":[1728156,2792847]}""")
            val scope = newScope()
            val store = createUserPreferencesDataStore(env.filesDir, json, scope)
            assertThat(DataStoreDefaultPageFlowAxisRepository(store).defaultAxis.first()).isEqualTo(PageFlowAxis.VERTICAL)
            assertThat(DataStoreRecentColorRepository(store).recentColors.first()).isEqualTo(listOf(1728156, 2792847))
            scope.cancel()
        }
    }

    /** 더 새 앱이 쓴 모르는 축 값 — 상하로 읽고, 같은 파일의 최근 사용 색은 손상 처리로 잃지 않는다. */
    @Test
    fun unknownAxisValue_readsVerticalAndKeepsRecentColors() = runBlocking {
        LibraryTestEnvironment().use { env ->
            writePreferences(env.filesDir, """{"recentColors":[1728156],"defaultPageFlowAxis":"diagonal"}""")
            val scope = newScope()
            val store = createUserPreferencesDataStore(env.filesDir, json, scope)
            assertThat(DataStoreDefaultPageFlowAxisRepository(store).defaultAxis.first()).isEqualTo(PageFlowAxis.VERTICAL)
            assertThat(DataStoreRecentColorRepository(store).recentColors.first()).isEqualTo(listOf(1728156))
            scope.cancel()
        }
    }

    /** 축 기록이 같은 파일의 최근 사용 색을 덮지 않는다(레코드 copy). */
    @Test
    fun setAxis_keepsRecentColors() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope = newScope()
            val store = createUserPreferencesDataStore(env.filesDir, json, scope)
            DataStoreRecentColorRepository(store).record(0x1A5E9C)
            DataStoreDefaultPageFlowAxisRepository(store).set(PageFlowAxis.HORIZONTAL)
            assertThat(DataStoreRecentColorRepository(store).recentColors.first()).isEqualTo(listOf(0x1A5E9C))
            assertThat(File(env.filesDir, PREFERENCES_FILE_PATH).readText()).contains(""""defaultPageFlowAxis":"horizontal"""")
            scope.cancel()
        }
    }
}
