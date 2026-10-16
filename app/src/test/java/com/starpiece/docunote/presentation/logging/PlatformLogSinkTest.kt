package com.starpiece.docunote.presentation.logging

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.logger.Level
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/**
 * 빌드별 로그 출력 판정 — 디버그 빌드는 다섯 수준을 모두, 그 밖의 빌드(release · 측정 빌드)는 info · warning ·
 * error 만 플랫폼 로그로 내보내고, Koin 컨테이너 로거 수준이 같은 하한을 따르는가.
 *
 * 단위 테스트는 디버그 변형이라 `BuildConfig.DEBUG` 가 늘 참이다. 그래서 비디버그 빌드의 판정은 빌드 여부를 인자로
 * 받는 [PlatformLogSink] 로 재고, [AndroidLogger] 는 디버그 빌드의 실 위임만 잰다. [AndroidLogger] 가
 * `BuildConfig.DEBUG` 를 넘기는지는 소스 문면 게이트(`LoggerWiringSourceGateTest`)가 본다.
 *
 * 오라클은 수기 리터럴이다 — 기대 우선순위는 `android.util.Log` 의 상수 값(VERBOSE 2 · DEBUG 3 · INFO 4 · WARN 5 ·
 * ERROR 6)을 숫자로 적고, 판정식에서 계산하지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
class PlatformLogSinkTest : BaseTest() {

    @Before
    fun clearLogs() {
        ShadowLog.reset()
    }

    @Test
    fun `비디버그 빌드는 info · warning · error 만 내보내고 경고 · 오류는 넘긴 예외를 싣는다`() {
        emitAllLevels(PlatformLogSink(debugBuild = false))

        val logs = ShadowLog.getLogsForTag(TAG)
        assertThat(logs.map { it.type to it.msg })
            .containsExactly(4 to "i-msg", 5 to "w-msg", 6 to "e-msg")
            .inOrder()
        assertThat(logs.single { it.msg == "w-msg" }.throwable?.message).isEqualTo("w-cause")
        assertThat(logs.single { it.msg == "e-msg" }.throwable?.message).isEqualTo("e-cause")
    }

    @Test
    fun `디버그 빌드는 다섯 수준을 모두 내보낸다`() {
        emitAllLevels(PlatformLogSink(debugBuild = true))

        assertThat(ShadowLog.getLogsForTag(TAG).map { it.type to it.msg })
            .containsExactly(2 to "v-msg", 3 to "d-msg", 4 to "i-msg", 5 to "w-msg", 6 to "e-msg")
            .inOrder()
    }

    @Test
    fun `예외 없이 부른 경고 · 오류는 예외를 싣지 않는다`() {
        val sink = PlatformLogSink(debugBuild = false)
        sink.warning(TAG, "w-plain")
        sink.error(TAG, "e-plain")

        val logs = ShadowLog.getLogsForTag(TAG)
        assertThat(logs.map { it.type to it.msg }).containsExactly(5 to "w-plain", 6 to "e-plain").inOrder()
        assertThat(logs.map { it.throwable }).containsExactly(null, null)
    }

    @Test
    fun `debug 수준에 넘긴 예외는 디버그 빌드에서 싣고 그 밖의 빌드에서는 로그째 버린다`() {
        PlatformLogSink(debugBuild = true).debug(TAG, "d-with-cause", IllegalStateException("d-cause"))
        PlatformLogSink(debugBuild = false).debug(TAG, "d-dropped", IllegalStateException("d-dropped-cause"))

        val logs = ShadowLog.getLogsForTag(TAG)
        assertThat(logs.map { it.type to it.msg }).containsExactly(3 to "d-with-cause")
        assertThat(logs.single().throwable?.message).isEqualTo("d-cause")
    }

    @Test
    fun `Android 구현 객체는 디버그 변형 단위 테스트에서 debug 수준을 내보낸다`() {
        AndroidLogger.debug(TAG, "object-d-msg")

        assertThat(ShadowLog.getLogsForTag(TAG).map { it.type to it.msg }).containsExactly(3 to "object-d-msg")
    }

    @Test
    fun `컨테이너 로거 수준은 디버그 빌드 DEBUG · 그 밖의 빌드 INFO 다`() {
        assertThat(containerLogLevel(debugBuild = true)).isEqualTo(Level.DEBUG)
        assertThat(containerLogLevel(debugBuild = false)).isEqualTo(Level.INFO)
    }

    private fun emitAllLevels(sink: PlatformLogSink) {
        sink.verbose(TAG, "v-msg")
        sink.debug(TAG, "d-msg")
        sink.info(TAG, "i-msg")
        sink.warning(TAG, "w-msg", IllegalStateException("w-cause"))
        sink.error(TAG, "e-msg", IllegalStateException("e-cause"))
    }

    private companion object {
        const val TAG = "SinkTest"
    }
}
