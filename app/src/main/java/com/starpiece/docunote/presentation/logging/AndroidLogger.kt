package com.starpiece.docunote.presentation.logging

import android.util.Log as AndroidLog
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.logging.Logger

/**
 * Android implementation of Logger interface.
 *
 * Delegates to android.util.Log with DEBUG build configuration check.
 * Non-error logs (verbose, debug, info, warning) are only output in DEBUG builds.
 * Error logs are always output.
 *
 * This implementation keeps Android logging infrastructure in the presentation layer
 * while domain layer remains platform-independent.
 *
 * @author Android platform integration
 */
class AndroidLogger : Logger {
    /**
     * Log verbose message - output only in DEBUG builds.
     */
    override fun verbose(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            AndroidLog.v(tag, message)
        }
    }

    /**
     * Log debug message - output only in DEBUG builds.
     */
    override fun debug(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            AndroidLog.d(tag, message)
        }
    }

    /**
     * Log informational message - output only in DEBUG builds.
     */
    override fun info(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            AndroidLog.i(tag, message)
        }
    }

    /**
     * Log warning message - output only in DEBUG builds.
     */
    override fun warning(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            AndroidLog.w(tag, message)
        }
    }

    /**
     * Log error message - always output regardless of build configuration.
     *
     * @param throwable Optional exception for stack trace logging
     */
    override fun error(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) {
            AndroidLog.e(tag, message, throwable)
        } else {
            AndroidLog.e(tag, message)
        }
    }
}
