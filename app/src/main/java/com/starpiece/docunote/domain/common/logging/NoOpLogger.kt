package com.starpiece.docunote.domain.common.logging

/**
 * No-operation logger for testing.
 *
 * Ignores all log messages without side effects.
 * Used in unit tests to isolate domain logic from logging infrastructure.
 *
 * @author Singleton pattern for test environment
 */
object NoOpLogger : Logger {
    /**
     * Verbose log - no operation.
     */
    override fun verbose(tag: String, message: String) {}

    /**
     * Debug log - no operation.
     */
    override fun debug(tag: String, message: String) {}

    /**
     * Info log - no operation.
     */
    override fun info(tag: String, message: String) {}

    /**
     * Warning log - no operation.
     */
    override fun warning(tag: String, message: String) {}

    /**
     * Error log - no operation.
     */
    override fun error(tag: String, message: String, throwable: Throwable?) {}
}
