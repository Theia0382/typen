package com.starpiece.docunote.domain.common.logging

/**
 * Platform-independent logging interface for domain layer.
 *
 * Uses full words (verbose, debug, warning, error) instead of abbreviations.
 *
 * This interface allows the domain layer to emit log messages without
 * depending on Android's android.util.Log, achieving Clean Architecture
 * DIP (Dependency Inversion Principle) compliance.
 *
 * The presentation layer provides concrete implementations (AndroidLogger, etc.)
 *
 * @author Design patterns: Dependency Inversion Principle (SOLID)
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
     */
    fun debug(tag: String, message: String)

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
     */
    fun warning(tag: String, message: String)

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
