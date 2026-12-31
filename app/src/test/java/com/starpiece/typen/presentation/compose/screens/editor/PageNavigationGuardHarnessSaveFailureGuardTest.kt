package com.starpiece.typen.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.SaveFailureRecord
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * [PageNavigationGuardHarness.startTestKoin] 의 그래프가 저장 실패 기록을 IO 없이 답하는지 — 편집 화면 진입의 기록 읽기가
 * Compose 테스트 디스패처 안에서 끝나 [PageNavigationGuardHarness.hostEditor] 가 기다릴 수 있는 조건이다.
 *
 * 읽기를 [startCoroutine] 으로 시작하고, 시작 호출이 돌아온 그 자리에서 완료가 이미 불렸는지 본다. 다른 디스패처로 넘어가는
 * 저장소(실 저장소는 `Dispatchers.IO`)면 그 시점에 아직 완료되지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
class PageNavigationGuardHarnessSaveFailureGuardTest : BaseTest() {

    @Test
    fun defaultGraph_saveFailureRead_completesWithinTheStartingCall() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val store = GlobalContext.get().get<SaveFailureStore>()

        val outcome = readCompletingInPlace(store)

        assertThat(outcome).isNotNull()
        assertThat(outcome!!.getOrThrow()).isNull()
    }

    /** 대조 — 기록이 필요한 테스트는 하네스 기본을 `loadKoinModules` 로 덮는다. 덮은 저장소의 기록이 그대로 돌아온다. */
    @Test
    fun overriddenStore_returnsItsRecord() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val record = SaveFailureRecord(failedAt = 1_234L, reason = SaveFailureReason(SaveFailureKind.WRITE_FAILED, null))
        loadKoinModules(module { single<SaveFailureStore> { ImmediateRecordStore(record) } })
        val store = GlobalContext.get().get<SaveFailureStore>()

        val outcome = readCompletingInPlace(store)

        assertThat(outcome).isNotNull()
        assertThat(outcome!!.getOrThrow()).isEqualTo(record)
    }

    /** [store] 의 `get` 을 시작해, 시작 호출이 돌아왔을 때까지 완료됐으면 그 결과를, 아니면 `null` 을 돌려준다. */
    private fun readCompletingInPlace(store: SaveFailureStore): Result<SaveFailureRecord?>? {
        var outcome: Result<SaveFailureRecord?>? = null
        val read: suspend () -> SaveFailureRecord? = { store.get(PageNavigationGuardHarness.ITEM_ID) }
        read.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it })
        return outcome
    }

    private class ImmediateRecordStore(private val record: SaveFailureRecord) : SaveFailureStore {
        override suspend fun record(itemId: String, record: SaveFailureRecord) = Unit
        override suspend fun clear(itemId: String) = Unit
        override suspend fun get(itemId: String): SaveFailureRecord? = record
    }
}
