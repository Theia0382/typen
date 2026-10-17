package com.starpiece.docunote.di

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.preferences.RotationSnapController
import com.starpiece.docunote.data.preferences.DataStoreRotationSnapRepository
import com.starpiece.docunote.domain.preferences.RotationSnapRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner

/**
 * 실 [dataModule] · [domainModule] · [viewModelModule] 이 회전 스냅 설정의 저장소 포트와 앱 수명 보유자를 결선하는지 —
 * 편집 호스트가 `koinInject` 로 얻는 [RotationSnapController] 가 실 그래프에서 해상되고, 같은 사용자 설정 DataStore 위에서
 * 기록 · 관찰이 이어지는지를 검사한다. `applicationScope` 는 가장자리 모듈로 [Dispatchers.Unconfined] 스코프로 덮어쓴다
 * ([RecentColorDataModuleWiringTest] 와 같은 형태).
 */
@RunWith(RobolectricTestRunner::class)
class RotationSnapModuleWiringTest : BaseTest() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun tearDown() {
        scope.cancel()
        stopKoin()
    }

    private fun boot() {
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
            modules(dataModule, domainModule, viewModelModule, edgeModule)
        }
    }

    @Test
    fun realGraphResolvesRepositoryAndControllerOverTheSameStore(): Unit = runBlocking {
        boot()
        val repository = GlobalContext.get().get<RotationSnapRepository>()
        val controller = GlobalContext.get().get<RotationSnapController>()
        assertThat(repository).isInstanceOf(DataStoreRotationSnapRepository::class.java)
        assertThat(controller).isSameInstanceAs(GlobalContext.get().get<RotationSnapController>())

        assertThat(controller.enabled.value).isTrue()

        controller.set(false)

        // 기록은 앱 수명 스코프에서 비동기로 끝난다 — 끔이 관찰될 때까지 기다린다(끝내 오지 않으면 시간 초과로 실패).
        withTimeout(5_000) {
            repository.enabled.first { !it }
            controller.enabled.first { !it }
        }
    }
}
