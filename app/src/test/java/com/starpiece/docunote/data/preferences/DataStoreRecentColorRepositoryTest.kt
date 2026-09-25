package com.starpiece.docunote.data.preferences

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.testing.LibraryTestEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

private const val COLOR_A = 0x1A5E9C
private const val COLOR_B = 0x2A9D8F

/** 사용자 설정 파일의 `filesDir` 기준 경로 — 제품 상수를 쓰지 않는 독립 리터럴 오라클. */
private const val PREFERENCES_FILE_PATH = "datastore/user_preferences.json"

/**
 * [DataStoreRecentColorRepository] 의 갱신·영속·재시작·손상·동시성 계약을 검사한다. 오라클은
 * 독립 리터럴(RGB 값·파일 경로)이며 [RecentColorPolicy] 산식을 재유도하지 않는다.
 *
 * # 순수 JVM
 *
 * `datastore-core` 는 Android 프레임워크 클래스에 의존하지 않는다(`FileStorage` 는
 * `java.io.File` 기반) — Robolectric 없이 순수 JVM 에서 돈다.
 */
class DataStoreRecentColorRepositoryTest {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun newScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun newRepository(filesDir: File, scope: CoroutineScope): DataStoreRecentColorRepository =
        DataStoreRecentColorRepository(createUserPreferencesDataStore(filesDir, json, scope))

    @Test
    fun recordingTwiceKeepsMostRecentFirst() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope = newScope()
            val repository = newRepository(env.filesDir, scope)

            repository.record(COLOR_A)
            repository.record(COLOR_B)

            assertThat(repository.recentColors.first()).isEqualTo(listOf(COLOR_B, COLOR_A))
            scope.cancel()
        }
    }

    @Test
    fun repositoryPersistsAcrossRestartInSameDirectory() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope1 = newScope()
            val repository1 = newRepository(env.filesDir, scope1)
            repository1.record(COLOR_A)
            repository1.record(COLOR_B)
            scope1.cancel()

            val scope2 = newScope()
            val repository2 = newRepository(env.filesDir, scope2)

            assertThat(repository2.recentColors.first()).isEqualTo(listOf(COLOR_B, COLOR_A))
            scope2.cancel()
        }
    }

    @Test
    fun corruptedFileFallsBackToEmptyListThenAcceptsNewRecord() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val prefsFile = File(env.filesDir, PREFERENCES_FILE_PATH)
            prefsFile.parentFile?.mkdirs()
            prefsFile.writeText("not json")

            val scope = newScope()
            val repository = newRepository(env.filesDir, scope)

            assertThat(repository.recentColors.first()).isEqualTo(emptyList<Int>())

            repository.record(COLOR_A)
            assertThat(repository.recentColors.first()).isEqualTo(listOf(COLOR_A))
            scope.cancel()
        }
    }

    @Test
    fun concurrentRecordsBothLandWithoutLoss() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope = newScope()
            val repository = newRepository(env.filesDir, scope)

            val first = async { repository.record(COLOR_A) }
            val second = async { repository.record(COLOR_B) }
            first.await()
            second.await()

            val result = repository.recentColors.first()
            assertThat(result.toSet()).isEqualTo(setOf(COLOR_A, COLOR_B))
            assertThat(result).hasSize(2)
            scope.cancel()
        }
    }

    @Test
    fun recordingCreatesUserPreferencesFileWithoutTouchingLibraryDirectory() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val scope = newScope()
            val repository = newRepository(env.filesDir, scope)

            repository.record(COLOR_A)

            assertThat(File(env.filesDir, PREFERENCES_FILE_PATH).exists()).isTrue()
            assertThat(env.libraryDir.listFiles().orEmpty()).isEmpty()
            scope.cancel()
        }
    }

    /**
     * DataStore 라이브러리 자체의 계약을 실측한다 — [createUserPreferencesDataStore] 를
     * 거치지 않고 [DataStoreFactory] 를 직접 호출해, "스코프가 취소돼야 같은 파일을 다시
     * 열 수 있다" 는 전제를 우리 구현과 독립적으로 확인한다.
     */
    @Test
    fun libraryReleasesFileWhenScopeIsCancelledBeforeReopening() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val file = File(env.filesDir, USER_PREFERENCES_RELATIVE_PATH)
            val scope1 = newScope()
            val store1 = DataStoreFactory.create(
                serializer = UserPreferencesSerializer(json),
                corruptionHandler = ReplaceFileCorruptionHandler { UserPreferencesRecord() },
                scope = scope1,
            ) { file }
            store1.data.first()
            scope1.cancel()

            val scope2 = newScope()
            val store2 = DataStoreFactory.create(
                serializer = UserPreferencesSerializer(json),
                corruptionHandler = ReplaceFileCorruptionHandler { UserPreferencesRecord() },
                scope = scope2,
            ) { file }
            // 예외 없이 끝나야 한다.
            store2.data.first()
            scope2.cancel()
        }
    }

    /**
     * 위 leg 의 대조군 — 스코프를 취소하지 **않으면** 같은 파일에 두 번째 인스턴스를 여는
     * 순간 라이브러리가 실제로 예외를 던진다. 이 leg 이 GREEN 이어야
     * [libraryReleasesFileWhenScopeIsCancelledBeforeReopening] 이 공허하지 않다.
     */
    @Test
    fun libraryThrowsWhenSecondInstanceOpensSameFileWithoutCancellingFirst() = runBlocking {
        LibraryTestEnvironment().use { env ->
            val file = File(env.filesDir, USER_PREFERENCES_RELATIVE_PATH)
            val scope1 = newScope()
            val store1 = DataStoreFactory.create(
                serializer = UserPreferencesSerializer(json),
                corruptionHandler = ReplaceFileCorruptionHandler { UserPreferencesRecord() },
                scope = scope1,
            ) { file }
            store1.data.first()

            val scope2 = newScope()
            val store2 = DataStoreFactory.create(
                serializer = UserPreferencesSerializer(json),
                corruptionHandler = ReplaceFileCorruptionHandler { UserPreferencesRecord() },
                scope = scope2,
            ) { file }

            val thrown = assertThrows(IllegalStateException::class.java) {
                runBlocking { store2.data.first() }
            }
            assertThat(thrown).hasMessageThat().contains("multiple DataStores active")

            scope2.cancel()
            scope1.cancel()
        }
    }
}
