package com.starpiece.typen.presentation.logging

import android.util.Log
import com.starpiece.typen.domain.common.logging.Logger
import com.starpiece.typen.platform.logging.android.BuildConfig

/**
 * 앱의 로그 출력 지점 — [Logger] 포트의 Android 구현 객체.
 *
 * presentation 은 이 객체를 직접 부르고(`AndroidLogger.debug(TAG, …)`), domain · data · application 은
 * DI 가 이 객체를 [Logger] 포트로 넘긴다. `android.util.Log` 를 부르는 곳은 이 파일뿐이라, 빌드별로
 * 어느 수준을 내보낼지는 [PlatformLogSink] 의 판정 한 곳이 정한다.
 *
 * 디버그 빌드(`BuildConfig.DEBUG`)는 다섯 수준을 모두 내보내고, 그 밖의 빌드(release · 측정 빌드)는
 * info · warning · error 만 내보낸다.
 */
object AndroidLogger : Logger by PlatformLogSink(debugBuild = BuildConfig.DEBUG)

/** 로그 수준 — 뒤로 갈수록 무겁다. 플랫폼 로그의 우선순위와 같은 순서다. */
enum class LogLevel { VERBOSE, DEBUG, INFO, WARNING, ERROR }

/** 디버그 빌드가 아닌 빌드(release · 측정 빌드)의 출력 하한 — 이보다 가벼운 수준은 버린다. */
private val NON_DEBUG_MINIMUM_LEVEL = LogLevel.INFO

/**
 * 빌드별 출력 하한 — 디버그 빌드는 모든 수준, 아니면 [NON_DEBUG_MINIMUM_LEVEL] 이상.
 *
 * 수준별 출력 판정([PlatformLogSink])과, 앱이 정하는 DI 컨테이너의 로그 수준이 함께 읽는 단일 정의다.
 *
 * @param debugBuild 디버그 빌드 여부
 */
fun minimumLogLevel(debugBuild: Boolean): LogLevel = if (debugBuild) LogLevel.VERBOSE else NON_DEBUG_MINIMUM_LEVEL

/**
 * 수준별 출력 판정 — [minimumLogLevel] 이상인 수준만 플랫폼 로그로 내보낸다.
 *
 * [AndroidLogger] 가 `BuildConfig.DEBUG` 를 넘겨 위임하는 구현이다. 단위 테스트에서는 `BuildConfig.DEBUG` 가
 * 늘 참이라 비디버그 빌드의 판정을 시험하려고 빌드 여부를 인자로 받는다.
 *
 * @param debugBuild 디버그 빌드 여부
 */
internal class PlatformLogSink(debugBuild: Boolean) : Logger {
    private val minimum = minimumLogLevel(debugBuild)

    override fun verbose(tag: String, message: String) {
        if (LogLevel.VERBOSE >= minimum) Log.v(tag, message)
    }

    override fun debug(tag: String, message: String, throwable: Throwable?) {
        if (LogLevel.DEBUG < minimum) return
        if (throwable != null) Log.d(tag, message, throwable) else Log.d(tag, message)
    }

    override fun info(tag: String, message: String) {
        if (LogLevel.INFO >= minimum) Log.i(tag, message)
    }

    override fun warning(tag: String, message: String, throwable: Throwable?) {
        if (LogLevel.WARNING < minimum) return
        if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
    }

    override fun error(tag: String, message: String, throwable: Throwable?) {
        if (LogLevel.ERROR < minimum) return
        if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
    }
}
