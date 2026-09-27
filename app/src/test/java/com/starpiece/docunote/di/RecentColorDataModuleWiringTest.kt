package com.starpiece.docunote.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.preferences.DataStoreRecentColorRepository
import com.starpiece.docunote.data.preferences.UserPreferencesRecord
import com.starpiece.docunote.domain.preferences.RecentColorRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 실 [dataModule] 이 사용자 설정 [DataStore] · [RecentColorRepository] 를 올바르게 결선하는지,
 * Koin 재기동(하네스가 실행 사이 재현하는 형상)을 넘어 파일 연결이 풀리는지, 그리고 실 결선의
 * `Json` 이 모르는 필드가 있는 파일을 손상으로 교체하지 않는지를 검사한다.
 *
 * `applicationScope` 는 가장자리 모듈로 [Dispatchers.Unconfined] 스코프로 덮어써
 * (`PageNavigationGuardHarness.kt` 동형) DataStore 를 그 스코프에 결속시킨다. 같은
 * Robolectric `Application` 인스턴스(`filesDir` 동일)를 유지한 채 한 테스트 메서드 안에서
 * [stopKoin] · [startKoin] 을 두 번 실행해 "세대" 를 재현한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecentColorDataModuleWiringTest : BaseTest() {

    private fun bootWithApplicationScope(scope: CoroutineScope) {
        try {
            stopKoin()
        } catch (e: Exception) {
            // 아직 시작되지 않은 경우 무시
        }
        val edgeModule = module {
            single<CoroutineScope>(named("applicationScope")) { scope }
        }
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(dataModule, edgeModule)
        }
    }

    /** (a) 파일 해제 leg — 세대 1 의 연결이 풀려야 세대 2 의 첫 읽기가 예외 없이 끝난다. */
    @Test
    fun secondGenerationReadsDataStoreAfterFirstGenerationScopeCancellation() = runBlocking {
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        bootWithApplicationScope(scope1)
        GlobalContext.get().get<DataStore<UserPreferencesRecord>>().data.first()
        scope1.cancel()

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        bootWithApplicationScope(scope2)
        // 예외 없이 끝나야 한다 — 세대 1 의 연결이 풀리지 않으면 IllegalStateException.
        GlobalContext.get().get<DataStore<UserPreferencesRecord>>().data.first()
        scope2.cancel()
    }

    /** (b) 왕복 leg — 세대 1 에서 기록한 값이 재기동한 세대 2 에서 그대로 읽힌다. */
    @Test
    fun repositoryRoundTripsRgbAcrossKoinRestart() = runBlocking {
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        bootWithApplicationScope(scope1)
        val repository1 = GlobalContext.get().get<RecentColorRepository>()
        assertThat(repository1).isInstanceOf(DataStoreRecentColorRepository::class.java)
        repository1.record(0x1A5E9C)
        scope1.cancel()

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        bootWithApplicationScope(scope2)
        val repository2 = GlobalContext.get().get<RecentColorRepository>()

        assertThat(repository2.recentColors.first()).isEqualTo(listOf(0x1A5E9C))
        scope2.cancel()
    }

    /**
     * (c) 전방 호환 leg — 실 결선이 주입하는 `Json` 이 모르는 필드를 무시해, 더 새 앱 버전이
     * 필드를 더해 쓴 사용자 설정 파일을 손상으로 교체(빈 목록)하지 않고 그대로 읽는다.
     */
    @Test
    fun realWiringReadsFileWithUnknownFieldWithoutReplacingIt() = runBlocking {
        val filesDir = ApplicationProvider.getApplicationContext<Context>().filesDir
        val prefsFile = File(filesDir, "datastore/user_preferences.json")
        prefsFile.parentFile?.mkdirs()
        prefsFile.writeText("{\"recentColors\":[1728156],\"futureKey\":1}")

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        bootWithApplicationScope(scope)
        val repository = GlobalContext.get().get<RecentColorRepository>()

        assertThat(repository.recentColors.first()).isEqualTo(listOf(0x1A5E9C))
        scope.cancel()
    }
}
