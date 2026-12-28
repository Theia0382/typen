package com.starpiece.typen.platform.logging.api

/**
 * 모든 로그를 부수효과 없이 버리는 [Logger] 구현.
 *
 * 로거를 생성자로 받는 발신자의 기본값으로 쓴다. 앱을 조립할 때는 DI 결선이 실제 구현을 넘기므로, 기본값은 관측이 필요 없는
 * 테스트 조립과 아무 일도 하지 않는 인스턴스가 쓴다. 이 구현을 받은 발신자의 로그는 기록되지 않는다.
 */
object NoOpLogger : Logger {
    /**
     * Verbose log - no operation.
     */
    override fun verbose(tag: String, message: String) {}

    /**
     * Debug log - no operation.
     */
    override fun debug(tag: String, message: String, throwable: Throwable?) {}

    /**
     * Info log - no operation.
     */
    override fun info(tag: String, message: String) {}

    /**
     * Warning log - no operation.
     */
    override fun warning(tag: String, message: String, throwable: Throwable?) {}

    /**
     * Error log - no operation.
     */
    override fun error(tag: String, message: String, throwable: Throwable?) {}
}
