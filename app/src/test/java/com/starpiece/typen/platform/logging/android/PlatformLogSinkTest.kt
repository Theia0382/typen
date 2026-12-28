package com.starpiece.typen.platform.logging.android

import android.util.Log
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * 빌드별 로그 출력 판정 — 디버그 빌드는 다섯 수준을 모두, 그 밖의 빌드(release · 측정 빌드)는 info · warning ·
 * error 만 플랫폼 로그로 내보내는가.
 *
 * 단위 테스트는 디버그 변형이라 `BuildConfig.DEBUG` 가 늘 참이다. 그래서 비디버그 빌드의 판정은 빌드 여부를 인자로
 * 받는 [PlatformLogSink] 로 재고, [AndroidLogger] 는 디버그 빌드의 실 위임만 잰다. [AndroidLogger] 가
 * `BuildConfig.DEBUG` 를 넘기는지는 소스 문면 게이트(`LoggerWiringSourceGateTest`)가 본다.
 *
 * `android.util.Log` 에서 로그를 내는 정적 함수를 모두 가로채 불린 순서대로 적는다(`wtf` · `println` 포함). 그래서 버려야 할
 * 수준이 나가거나 다른 함수로 새면 기록이 늘어 실패한다.
 */
class PlatformLogSinkTest {

    /** 플랫폼 로그 호출 하나 — [function] 은 `android.util.Log` 의 함수 이름. */
    private data class Emitted(val function: String, val tag: String, val message: String, val cause: String? = null)

    private val emitted = mutableListOf<Emitted>()

    @Before
    fun interceptPlatformLog() {
        mockkStatic(Log::class)
        every { Log.v(any(), any<String>()) } answers { record("v") }
        every { Log.v(any(), any(), any()) } answers { record("v") }
        every { Log.d(any(), any<String>()) } answers { record("d") }
        every { Log.d(any(), any(), any()) } answers { record("d") }
        every { Log.i(any(), any<String>()) } answers { record("i") }
        every { Log.i(any(), any(), any()) } answers { record("i") }
        every { Log.w(any(), any<String>()) } answers { record("w") }
        every { Log.w(any(), any(), any()) } answers { record("w") }
        every { Log.w(any(), any<Throwable>()) } answers { recordOther("w(Throwable)") }
        every { Log.wtf(any(), any<String>()) } answers { recordOther("wtf") }
        every { Log.wtf(any(), any<Throwable>()) } answers { recordOther("wtf") }
        every { Log.wtf(any(), any(), any()) } answers { recordOther("wtf") }
        every { Log.println(any(), any(), any()) } answers { recordOther("println") }
        every { Log.e(any(), any<String>()) } answers { record("e") }
        every { Log.e(any(), any(), any()) } answers { record("e") }
    }

    @After
    fun releasePlatformLog() = unmockkStatic(Log::class)

    private fun io.mockk.MockKAnswerScope<Int, Int>.record(function: String): Int {
        emitted += Emitted(function, firstArg(), secondArg(), (args.getOrNull(2) as Throwable?)?.message)
        return 0
    }

    /** 출력 판정이 쓰지 않아야 하는 함수의 호출 — 인자 모양이 저마다 달라 이름만 적는다. */
    private fun recordOther(function: String): Int {
        emitted += Emitted(function, tag = "", message = "")
        return 0
    }

    @Test
    fun `비디버그 빌드는 info · warning · error 만 내보내고 경고 · 오류는 넘긴 예외를 싣는다`() {
        emitAllLevels(PlatformLogSink(debugBuild = false))

        assertThat(emitted).containsExactly(
            Emitted("i", TAG, "i-msg"),
            Emitted("w", TAG, "w-msg", "w-cause"),
            Emitted("e", TAG, "e-msg", "e-cause"),
        ).inOrder()
    }

    @Test
    fun `디버그 빌드는 다섯 수준을 모두 내보낸다`() {
        emitAllLevels(PlatformLogSink(debugBuild = true))

        assertThat(emitted).containsExactly(
            Emitted("v", TAG, "v-msg"),
            Emitted("d", TAG, "d-msg"),
            Emitted("i", TAG, "i-msg"),
            Emitted("w", TAG, "w-msg", "w-cause"),
            Emitted("e", TAG, "e-msg", "e-cause"),
        ).inOrder()
    }

    @Test
    fun `예외 없이 부른 경고 · 오류는 예외를 싣지 않는다`() {
        val sink = PlatformLogSink(debugBuild = false)
        sink.warning(TAG, "w-plain")
        sink.error(TAG, "e-plain")

        assertThat(emitted).containsExactly(Emitted("w", TAG, "w-plain"), Emitted("e", TAG, "e-plain")).inOrder()
    }

    @Test
    fun `debug 수준에 넘긴 예외는 디버그 빌드에서 싣고 그 밖의 빌드에서는 로그째 버린다`() {
        PlatformLogSink(debugBuild = true).debug(TAG, "d-with-cause", IllegalStateException("d-cause"))
        PlatformLogSink(debugBuild = false).debug(TAG, "d-dropped", IllegalStateException("d-dropped-cause"))

        assertThat(emitted).containsExactly(Emitted("d", TAG, "d-with-cause", "d-cause"))
    }

    @Test
    fun `Android 구현 객체는 디버그 변형 단위 테스트에서 debug 수준을 내보낸다`() {
        AndroidLogger.debug(TAG, "object-d-msg")

        assertThat(emitted).containsExactly(Emitted("d", TAG, "object-d-msg"))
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
