package com.starpiece.typen.platform.logging.api

/**
 * Android 에 묶이지 않는 로깅 포트.
 *
 * domain · data · application 의 로그 발신자는 이 포트를 생성자로 받아 로그를 남기고,
 * `android.util.Log` 를 직접 부르지 않는다. presentation 은 포트의 Android 구현 객체
 * (`platform/logging/android` 의 `AndroidLogger`)를 직접 부른다 — 앱 코드가 남기는 로그는 모두 그 객체 하나를 지난다.
 * 빌드별로 어느 수준을 내보낼지는 그 구현의 출력 판정 한 곳이 정한다. 그래서 발신자는 수준만 고르고
 * 빌드를 묻지 않는다.
 *
 * 수준 이름은 축약하지 않는다(verbose, debug, info, warning, error). 메시지는 완성된 문자열이라
 * 내보내지 않는 빌드에서도 호출 자리에서 만들어진다 — 문자열 조립 비용이 걸리는 입력 · 프레임
 * 경로의 debug 로그는 호출 자리의 디버그 빌드 가드로 비용을 피한다.
 */
interface Logger {
    /**
     * Log verbose message (lowest priority).
     *
     * Used for detailed debugging information.
     *
     * @param tag Logging tag for categorization and filtering
     * @param message Log message content
     */
    fun verbose(tag: String, message: String)

    /**
     * Log debug message.
     *
     * Used for debugging and development information.
     *
     * @param tag Logging tag for categorization and filtering
     * @param message Log message content
     * @param throwable Optional exception object with stack trace
     */
    fun debug(tag: String, message: String, throwable: Throwable? = null)

    /**
     * Log informational message.
     *
     * Used for general information that confirms normal operation.
     *
     * @param tag Logging tag for categorization and filtering
     * @param message Log message content
     */
    fun info(tag: String, message: String)

    /**
     * Log warning message.
     *
     * Used for events that may indicate problems but aren't errors.
     *
     * @param tag Logging tag for categorization and filtering
     * @param message Log message content
     * @param throwable Optional exception object with stack trace
     */
    fun warning(tag: String, message: String, throwable: Throwable? = null)

    /**
     * Log error message with optional throwable.
     *
     * Used for errors and exceptions.
     *
     * @param tag Logging tag for categorization and filtering
     * @param message Log message content
     * @param throwable Optional exception object with stack trace
     */
    fun error(tag: String, message: String, throwable: Throwable? = null)
}
