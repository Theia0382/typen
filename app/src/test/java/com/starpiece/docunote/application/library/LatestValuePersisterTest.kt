package com.starpiece.docunote.application.library

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.common.logging.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private const val KEY = "item-1"

/**
 * [LatestValuePersister] 의 영속 대기 맵 선반영 · mutex 직렬화 · 반영한 값 기준 제거 · 예외 흡수 · 조회 흡수
 * 계약을 검사한다.
 *
 * `runTest` 가 여는 [kotlinx.coroutines.test.TestScope] 를 그대로 `applicationScope` 로 넘긴다 — 기본 디스패처가
 * [kotlinx.coroutines.test.StandardTestDispatcher] 라 `submit` 이 여는 `launch` 는 [runCurrent] /
 * [advanceUntilIdle] 을 부르기 전까지 진행하지 않는다. 이 성질로 "제출 직후, 디스패처가 아직 반영하지 않은 시점"
 * 을 결정론적으로 재현한다.
 */
class LatestValuePersisterTest {

    /**
     * 영속 대상 저장소의 테스트 대역 — [state] 는 실제로 완료된 반영만 담는다. 실패 주입([throwOnNextPersist])과
     * 반영 진입 지연([persistGate])을 지원한다.
     */
    private class FakeStore {
        val state = ConcurrentHashMap<String, String>()
        val persistCalls = mutableListOf<String>()
        var throwOnNextPersist: Throwable? = null

        /** 다음 반영 호출이 이 값을 쥐면, 이 [CompletableDeferred] 가 완료될 때까지 대기한다. */
        var persistGate: CompletableDeferred<Unit>? = null

        suspend fun persist(key: String, value: String) {
            persistGate?.let { gate ->
                persistGate = null
                gate.await()
            }
            persistCalls += value
            throwOnNextPersist?.let {
                throwOnNextPersist = null
                throw it
            }
            state[key] = value
        }
    }

    private class RecordingLogger : Logger {
        val errorMessages = mutableListOf<String>()

        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String, throwable: Throwable?) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String, throwable: Throwable?) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {
            errorMessages += message
        }
    }

    private fun TestScope.persister(store: FakeStore, logger: Logger) =
        LatestValuePersister<String>(
            applicationScope = this,
            logger = logger,
            logTag = "LatestValuePersisterTest",
            label = "시험 값",
            persist = store::persist,
        )

    // 제출 직후(디스패처 미진행) read 가 맵 값을 load 없이 돌려주고, 저장소는 아직 비어 있다.
    @Test
    fun readRightAfterSubmitReturnsPendingValueWithoutLoad() = runTest {
        val store = FakeStore()
        val persister = persister(store, RecordingLogger())

        persister.submit(KEY, "A")

        var loadCalls = 0
        assertThat(persister.read(KEY) { loadCalls++; "저장소 값" }).isEqualTo("A")
        assertThat(loadCalls).isEqualTo(0)
        assertThat(store.state).isEmpty()
    }

    // submit(A) 뒤 submit(B) → 진행 후 저장소 = B (순서 무관 최신값).
    @Test
    fun laterSubmitWinsAfterDispatcherAdvances() = runTest {
        val store = FakeStore()
        val persister = persister(store, RecordingLogger())

        persister.submit(KEY, "A")
        persister.submit(KEY, "B")
        advanceUntilIdle()

        assertThat(store.state[KEY]).isEqualTo("B")
        assertThat(store.persistCalls).containsExactly("B")
    }

    // 첫 반영이 게이트에서 멈춘 동안 submit(B) → 게이트 해제 후 직렬화로 저장소 최종값 = B.
    @Test
    fun mutexSerializesAttemptsSoLatestValueSurvives() = runTest {
        val store = FakeStore()
        val gate = CompletableDeferred<Unit>()
        store.persistGate = gate
        val persister = persister(store, RecordingLogger())

        persister.submit(KEY, "A")
        runCurrent() // 첫 시도가 mutex 진입 → persist(A) 진입 → gate 대기

        persister.submit(KEY, "B")
        runCurrent() // 둘째 시도는 mutex 대기

        gate.complete(Unit)
        advanceUntilIdle()

        assertThat(store.persistCalls).containsExactly("A", "B").inOrder()
        assertThat(store.state[KEY]).isEqualTo("B")
    }

    // 첫 시도가 B 를 반영하는 동안 앞서 제출했던 A 와 같은 값이 다시 제출되면, 그 A 는 첫 시도가 읽어 반영한
    // 값(B)이 아니므로 첫 시도의 종료가 맵에서 빼지 않는다 — 뒤 시도가 A 를 반영한다. 제출한 값 기준으로 지우면
    // 재제출 A 가 반영되지 못한 채 맵에서 사라져 저장소에 B 가 남는다.
    @Test
    fun reSubmittingEqualValueDuringInFlightPersistOfAnotherValueStillReachesStore() = runTest {
        val store = FakeStore()
        val gate = CompletableDeferred<Unit>()
        store.persistGate = gate
        val persister = persister(store, RecordingLogger())

        persister.submit(KEY, "A")
        persister.submit(KEY, "B")
        runCurrent() // 첫 시도가 맵 최신값 B 를 읽어 persist(B) 진입 → gate 대기, 둘째 시도는 mutex 대기

        persister.submit(KEY, "A")
        runCurrent() // 셋째 시도도 mutex 대기

        gate.complete(Unit)
        advanceUntilIdle()

        assertThat(store.persistCalls).containsExactly("B", "A").inOrder()
        assertThat(store.state[KEY]).isEqualTo("A")
        assertThat(persister.read(KEY) { store.state[KEY] }).isEqualTo("A")
    }

    // 반영 실패는 흡수 + 로그 1회(문구 리터럴), 다음 제출은 정상 반영된다.
    @Test
    fun persistFailureIsAbsorbedAndLoggedOnce() = runTest {
        val store = FakeStore()
        store.throwOnNextPersist = IOException("반영 실패 시뮬레이션")
        val logger = RecordingLogger()
        val persister = persister(store, logger)

        persister.submit(KEY, "A")
        advanceUntilIdle()

        assertThat(logger.errorMessages).containsExactly("항목 item-1 시험 값 영속 실패")
        assertThat(store.state.containsKey(KEY)).isFalse()

        persister.submit(KEY, "B")
        advanceUntilIdle()

        assertThat(store.state[KEY]).isEqualTo("B")
        assertThat(logger.errorMessages).hasSize(1)
    }

    // 반영 중 협조적 취소는 흡수 대상이 아니다(로그 0).
    @Test
    fun cancellationDuringPersistIsNotLogged() = runTest {
        val store = FakeStore()
        store.throwOnNextPersist = CancellationException("취소 시뮬레이션")
        val logger = RecordingLogger()
        val persister = persister(store, logger)

        persister.submit(KEY, "A")
        advanceUntilIdle()

        assertThat(logger.errorMessages).isEmpty()
    }

    // 시도가 끝난 키는 맵에서 빠진다 — 성공 뒤에도, 흡수된 실패 뒤에도 read 는 load 로 내려간다.
    @Test
    fun afterAttemptFinishesReadFallsThroughToLoadEvenAfterFailure() = runTest {
        val store = FakeStore()
        val persister = persister(store, RecordingLogger())

        persister.submit(KEY, "A")
        advanceUntilIdle()
        assertThat(persister.read(KEY) { "저장소 값" }).isEqualTo("저장소 값")

        store.throwOnNextPersist = IOException("반영 실패 시뮬레이션")
        persister.submit(KEY, "B")
        advanceUntilIdle()
        assertThat(persister.read(KEY) { "저장소 값" }).isEqualTo("저장소 값")
    }

    // load 실패는 흡수 + 로그 1회(문구 리터럴) + null. 대조 — 던지지 않는 load 는 그 값.
    @Test
    fun loadFailureIsAbsorbedAsNullAndLoggedOnce() = runTest {
        val logger = RecordingLogger()
        val persister = persister(FakeStore(), logger)

        assertThat(persister.read(KEY) { "저장소 값" }).isEqualTo("저장소 값")
        assertThat(persister.read(KEY) { null }).isNull()
        assertThat(logger.errorMessages).isEmpty()

        assertThat(persister.read(KEY) { throw IOException("조회 실패 시뮬레이션") }).isNull()
        assertThat(logger.errorMessages).containsExactly("항목 item-1 시험 값 조회 실패")
    }

    // load 중 협조적 취소는 재던진다(로그 0).
    @Test
    fun cancellationDuringLoadIsRethrownWithoutLog() = runTest {
        val logger = RecordingLogger()
        val persister = persister(FakeStore(), logger)

        val thrown = runCatching { persister.read(KEY) { throw CancellationException("취소 시뮬레이션") } }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(logger.errorMessages).isEmpty()
    }
}
