package com.starpiece.typen.di

import com.starpiece.typen.platform.logging.android.LogLevel
import com.starpiece.typen.platform.logging.android.minimumLogLevel
import org.koin.core.logger.Level

/**
 * Koin 컨테이너 로거 수준 — 빌드별 출력 하한([minimumLogLevel])을 Koin 수준으로 옮긴다.
 *
 * Koin 에는 VERBOSE 가 없어 VERBOSE · DEBUG 하한은 [Level.DEBUG] 가 된다. 디버그 빌드는 DEBUG, 그 밖의
 * 빌드는 INFO 다.
 *
 * @param debugBuild 디버그 빌드 여부
 */
internal fun containerLogLevel(debugBuild: Boolean): Level = when (minimumLogLevel(debugBuild)) {
    LogLevel.VERBOSE, LogLevel.DEBUG -> Level.DEBUG
    LogLevel.INFO -> Level.INFO
    LogLevel.WARNING -> Level.WARNING
    LogLevel.ERROR -> Level.ERROR
}
