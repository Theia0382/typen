package com.starpiece.docunote.application.preferences

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.preferences.RotationSnapRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.IOException

/**
 * [RotationSnapController] — 관찰 · 기록과 예외 흡수.
 *
 * 스코프는 `SupervisorJob + Dispatchers.Unconfined + CoroutineExceptionHandler` — 핸들러가 포착한 예외가 없어야
 * 보유자가 예외 흡수의 단일 소유자라는 계약이 성립한다.
 */
class RotationSnapControllerTest {

    private class FakeRepository(override val enabled: Flow<Boolean>) : RotationSnapRepository {
        val setCalls = mutableListOf<Boolean>()
        var throwOnNextSet: Throwable? = null

        override suspend fun set(enabled: Boolean) {
            throwOnNextSet?.let { throwOnNextSet = null; throw it }
            setCalls += enabled
        }
    }

    private class CountingLogger : Logger {
        var errorCount = 0
            private set

        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String, throwable: Throwable?) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String, throwable: Throwable?) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {
            errorCount++
        }
    }

    private val escaped = mutableListOf<Throwable>()
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Unconfined + CoroutineExceptionHandler { _, t -> escaped += t }
    )

    /** 관찰값은 첫 방출 전 켬, 방출 뒤 그 값. */
    @Test
    fun enabled_startsTrueThenFollowsRepository() = runBlocking {
        val source = MutableSharedFlow<Boolean>()
        val controller = RotationSnapController(FakeRepository(source), scope, CountingLogger())
        assertThat(controller.enabled.value).isTrue()

        source.emit(false)
        assertThat(controller.enabled.value).isFalse()
    }

    /** 끔을 흘린 뒤 관찰이 I/O 실패로 끝나면 켬으로 되돌리고 로그 1건, 예외는 새지 않는다. */
    @Test
    fun enabled_observeFailureFallsBackToTrueWithLog() = runBlocking {
        val logger = CountingLogger()
        val failing = FakeRepository(flow {
            emit(false)
            throw IOException("읽기 실패")
        })
        val controller = RotationSnapController(failing, scope, logger)

        assertThat(controller.enabled.value).isTrue()
        assertThat(logger.errorCount).isEqualTo(1)
        assertThat(escaped).isEmpty()
    }

    @Test
    fun set_writesAndAbsorbsFailure() = runBlocking {
        val repository = FakeRepository(flowOf(true))
        val logger = CountingLogger()
        val controller = RotationSnapController(repository, scope, logger)

        controller.set(false)
        assertThat(repository.setCalls).containsExactly(false)

        repository.throwOnNextSet = IOException("쓰기 실패")
        controller.set(true)
        assertThat(logger.errorCount).isEqualTo(1)
        assertThat(escaped).isEmpty()
    }
}
