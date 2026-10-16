package com.starpiece.docunote.application.preferences

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisRepository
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
 * [DefaultPageFlowAxisController] — 첫 값 읽기 · 관찰 · 기록과 예외 흡수.
 *
 * 스코프는 `SupervisorJob + Dispatchers.Unconfined + CoroutineExceptionHandler` — 핸들러가 포착한 예외가 없어야
 * 보유자가 예외 흡수의 단일 소유자라는 계약이 성립한다.
 */
class DefaultPageFlowAxisControllerTest {

    private class FakeRepository(override val defaultAxis: Flow<PageFlowAxis>) : DefaultPageFlowAxisRepository {
        val setCalls = mutableListOf<PageFlowAxis>()
        var throwOnNextSet: Throwable? = null

        override suspend fun set(axis: PageFlowAxis) {
            throwOnNextSet?.let { throwOnNextSet = null; throw it }
            setCalls += axis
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

    @Test
    fun current_returnsStoredFirstValue() = runBlocking {
        val controller = DefaultPageFlowAxisController(FakeRepository(flowOf(PageFlowAxis.HORIZONTAL)), scope, CountingLogger())
        assertThat(controller.current()).isEqualTo(PageFlowAxis.HORIZONTAL)
    }

    @Test
    fun current_readFailureFallsBackToVerticalWithLog() = runBlocking {
        val logger = CountingLogger()
        val failing = FakeRepository(flow { throw IOException("읽기 실패") })
        val controller = DefaultPageFlowAxisController(failing, scope, logger)
        // 생성 때 관찰 구독(Eagerly · Unconfined)이 같은 실패를 먼저 한 번 남긴다 — current() 의 로그는 그 뒤 1건이다.
        val beforeCurrent = logger.errorCount

        assertThat(controller.current()).isEqualTo(PageFlowAxis.VERTICAL)
        assertThat(logger.errorCount).isEqualTo(beforeCurrent + 1)
        assertThat(escaped).isEmpty()
    }

    /** 관찰값은 첫 방출 전 상하, 방출 뒤 그 값. */
    @Test
    fun defaultAxis_startsVerticalThenFollowsRepository() = runBlocking {
        val source = MutableSharedFlow<PageFlowAxis>()
        val controller = DefaultPageFlowAxisController(FakeRepository(source), scope, CountingLogger())
        assertThat(controller.defaultAxis.value).isEqualTo(PageFlowAxis.VERTICAL)

        source.emit(PageFlowAxis.HORIZONTAL)
        assertThat(controller.defaultAxis.value).isEqualTo(PageFlowAxis.HORIZONTAL)
    }

    @Test
    fun set_writesAndAbsorbsFailure() = runBlocking {
        val repository = FakeRepository(flowOf(PageFlowAxis.VERTICAL))
        val logger = CountingLogger()
        val controller = DefaultPageFlowAxisController(repository, scope, logger)

        controller.set(PageFlowAxis.HORIZONTAL)
        assertThat(repository.setCalls).containsExactly(PageFlowAxis.HORIZONTAL)

        repository.throwOnNextSet = IOException("쓰기 실패")
        controller.set(PageFlowAxis.VERTICAL)
        assertThat(logger.errorCount).isEqualTo(1)
        assertThat(escaped).isEmpty()
    }
}
