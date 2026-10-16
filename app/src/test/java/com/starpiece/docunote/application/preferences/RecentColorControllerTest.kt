package com.starpiece.docunote.application.preferences

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.preferences.RecentColorRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.IOException

private const val COLOR_A = 0x1A5E9C
private const val COLOR_B = 0x2A9D8F

/**
 * [RecentColorController] 의 관찰·기록·예외 흡수 계약을 검사한다.
 *
 * 스코프는 `SupervisorJob + Dispatchers.Unconfined + CoroutineExceptionHandler` 로 구성한다
 * — 핸들러가 포착하는 [EscapeRecordingScope.escaped] 가 비어 있어야 컨트롤러가 예외 흡수의
 * 단일 소유자라는 계약이 성립한다(관찰·기록 예외가 이 스코프 밖으로 새면 앱이 죽는다).
 *
 * 관찰 오라클은 가짜 저장소가 노출하는 [Flow] 를 테스트가 직접 쥐고 방출 전후 값을 대조한다
 * — [RecentColorController.recentColors] 는 `Dispatchers.Unconfined` + `Eagerly` 로 즉시
 * 구독하므로, 방출 전 초기값과 방출 후 갱신값이 같은 프로세스 안에서 관측 가능하다.
 */
class RecentColorControllerTest {

    private class FakeRecentColorRepository(
        override val recentColors: Flow<List<Int>>,
    ) : RecentColorRepository {
        val recordedCalls = mutableListOf<Int>()
        var throwOnNextRecord: Throwable? = null

        override suspend fun record(rgb: Int) {
            throwOnNextRecord?.let {
                throwOnNextRecord = null
                throw it
            }
            recordedCalls += rgb
        }
    }

    private class FakeLogger : Logger {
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

    /** 컨트롤러 스코프와, 그 스코프의 [CoroutineExceptionHandler] 가 포착한 탈출 예외 목록. */
    private class EscapeRecordingScope {
        val escaped = mutableListOf<Throwable>()
        val scope: CoroutineScope = CoroutineScope(
            SupervisorJob() + Dispatchers.Unconfined +
                CoroutineExceptionHandler { _, throwable -> escaped += throwable },
        )
    }

    @Test
    fun recentColorsReflectsFlowEmissionBeforeAndAfter() = runBlocking {
        val recording = EscapeRecordingScope()
        val source = MutableSharedFlow<List<Int>>()
        val repository = FakeRecentColorRepository(source)
        val controller = RecentColorController(repository, recording.scope, FakeLogger())

        assertThat(controller.recentColors.value).isEqualTo(emptyList<Int>())

        source.emit(listOf(COLOR_A, COLOR_B))

        assertThat(controller.recentColors.value).isEqualTo(listOf(COLOR_A, COLOR_B))
        assertThat(recording.escaped).isEmpty()
    }

    @Test
    fun recordDelegatesRgbToRepository() = runBlocking {
        val recording = EscapeRecordingScope()
        val repository = FakeRecentColorRepository(MutableSharedFlow())
        val controller = RecentColorController(repository, recording.scope, FakeLogger())

        controller.record(COLOR_A)

        assertThat(repository.recordedCalls).isEqualTo(listOf(COLOR_A))
        assertThat(recording.escaped).isEmpty()
    }

    @Test
    fun recordFailureIsAbsorbedAndLoggedThenSubsequentRecordReaches() = runBlocking {
        val recording = EscapeRecordingScope()
        val repository = FakeRecentColorRepository(MutableSharedFlow())
        repository.throwOnNextRecord = IOException("최근 사용 색 기록 실패 시뮬레이션")
        val logger = FakeLogger()
        val controller = RecentColorController(repository, recording.scope, logger)

        controller.record(COLOR_A)
        controller.record(COLOR_B)

        assertThat(recording.escaped).isEmpty()
        assertThat(logger.errorCount).isEqualTo(1)
        assertThat(repository.recordedCalls).isEqualTo(listOf(COLOR_B))
    }

    @Test
    fun observationFailureFallsBackToEmptyListWithoutEscapingAndScopeStaysActive() = runBlocking {
        val recording = EscapeRecordingScope()
        val repository = FakeRecentColorRepository(flow { throw IOException("최근 사용 색 관찰 실패 시뮬레이션") })
        val logger = FakeLogger()
        val controller = RecentColorController(repository, recording.scope, logger)

        assertThat(controller.recentColors.value).isEqualTo(emptyList<Int>())
        assertThat(recording.escaped).isEmpty()
        assertThat(logger.errorCount).isEqualTo(1)
        assertThat(recording.scope.isActive).isTrue()
    }
}
