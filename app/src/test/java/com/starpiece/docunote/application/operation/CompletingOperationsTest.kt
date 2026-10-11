package com.starpiece.docunote.application.operation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [CompletingOperations] — 호출자가 취소돼도 블록이 앱 수명 스코프에서 끝까지 가는지.
 *
 * 앱 수명 스코프는 시험 스케줄러를 공유하는 `SupervisorJob` 스코프로 대신한다 — 실 앱 스코프와 같은 형제 격리
 * 성질이고, 블록 진행을 가상 시간으로 몬다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CompletingOperationsTest {

    @Test
    fun `G3c - 기다리던 호출자가 취소돼도 complete 블록은 끝까지 간다`() = runTest {
        val appScope = TestScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val operations = CompletingOperations(appScope)
        val gate = CompletableDeferred<Unit>()
        var sideEffects = 0
        var callerOutcome: Throwable? = null

        val caller = launch {
            try {
                operations.complete {
                    gate.await()
                    sideEffects++
                    "done"
                }
            } catch (e: CancellationException) {
                callerOutcome = e
                throw e
            }
        }
        advanceUntilIdle()
        caller.cancel()
        advanceUntilIdle()
        gate.complete(Unit)
        appScope.advanceUntilIdle()

        assertThat(sideEffects).isEqualTo(1)
        assertThat(callerOutcome).isInstanceOf(CancellationException::class.java)
    }

    @Test
    fun `G3c 대조 - 호출자가 기다리면 블록 결과를 돌려받는다`() = runTest {
        val appScope = TestScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val operations = CompletingOperations(appScope)

        val result = operations.complete { "done" }

        assertThat(result).isEqualTo("done")
    }

    @Test
    fun `launch 블록은 시작한 쪽과 무관하게 끝까지 간다`() = runTest {
        val appScope = TestScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        val operations = CompletingOperations(appScope)
        val gate = CompletableDeferred<Unit>()
        var sideEffects = 0

        val starter = launch {
            operations.launch {
                gate.await()
                sideEffects++
            }
        }
        advanceUntilIdle()
        starter.cancel()
        gate.complete(Unit)
        appScope.advanceUntilIdle()

        assertThat(sideEffects).isEqualTo(1)
    }
}
