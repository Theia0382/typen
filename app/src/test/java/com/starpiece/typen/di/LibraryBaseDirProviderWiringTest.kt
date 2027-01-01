package com.starpiece.typen.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.index.LibraryIndexFile
import com.starpiece.typen.data.library.index.LibraryIndexStore
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.PageFlowAxisStore
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.domain.library.repository.SaveFailureRecord
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import com.starpiece.typen.domain.library.repository.ViewportAnchorStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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
import java.io.File

/**
 * 실 [dataModule] 이(저장소가 기대는 로거 · 이미지 인코더는 [domainModule] · [presentationModule]) 라이브러리 디렉터리에 파일을 두는 저장소 다섯(인덱스 · 저장 실패 기록 · 복구 스냅샷 · 뷰포트 앵커 · 페이지
 * 넘김 방향)에 주는 디렉터리 제공자가 Koin 컨테이너를 붙잡지 않는지 — 저장소를 얻은 뒤 Koin 을 멈춰도 경로를 얻어 읽는다.
 *
 * 각 저장소에 기록을 하나 써 둔 뒤(복구 스냅샷은 기록 없이) [stopKoin] 하고, 각 저장소의 읽기가 써 둔 값을 돌려주는지 본다.
 * 제공자가 부를 때마다 Koin 을 조회하면 닫힌 컨테이너에서 경로를 얻지 못한다.
 */
@RunWith(RobolectricTestRunner::class)
class LibraryBaseDirProviderWiringTest : BaseTest() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun cleanup() {
        scope.cancel()
        File(ApplicationProvider.getApplicationContext<Context>().filesDir, "library").deleteRecursively()
    }

    @Test
    fun storesKeepResolvingTheLibraryDirectoryAfterKoinStops() = runBlocking {
        boot()
        val koin = GlobalContext.get()
        val index = koin.get<LibraryIndexStore>()
        val saveFailures = koin.get<SaveFailureStore>()
        val recovery = koin.get<RecoverySnapshotStore>()
        val anchors = koin.get<ViewportAnchorStore>()
        val axes = koin.get<PageFlowAxisStore>()

        val record = SaveFailureRecord(failedAt = 4_321L, reason = SaveFailureReason(SaveFailureKind.WRITE_FAILED, null))
        val anchor = ViewportAnchor(PageId("page-a"), pageIndex = 2, point = PointEMU(Emu(1_000L), Emu(2_000L)))
        index.save(LibraryIndexFile(items = emptyList()))
        saveFailures.record(ITEM_ID, record)
        anchors.write(ITEM_ID, anchor)
        axes.write(ITEM_ID, PageFlowAxis.HORIZONTAL)

        stopKoin()

        assertThat(index.load()?.items).isEmpty()
        assertThat(saveFailures.get(ITEM_ID)).isEqualTo(record)
        assertThat(recovery.findProposable(ITEM_ID)).isNull()
        assertThat(anchors.read(ITEM_ID)).isEqualTo(anchor)
        assertThat(axes.read(ITEM_ID)).isEqualTo(PageFlowAxis.HORIZONTAL)
    }

    private fun boot() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // 아직 시작되지 않은 경우 무시
        }
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(dataModule, domainModule, presentationModule, module { single<CoroutineScope>(named("applicationScope")) { scope } })
        }
    }

    private companion object {
        const val ITEM_ID = "00000000-0000-4000-8000-000000000074"
    }
}
