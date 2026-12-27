package com.starpiece.typen.domain.library.model

import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.DocumentException
import com.starpiece.typen.core.document.exception.FileNotFoundException
import com.starpiece.typen.core.document.exception.IOException
import com.starpiece.typen.core.document.exception.InputTooLargeException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.document.exception.InvalidDocumentException
import com.starpiece.typen.core.document.exception.SerializationException
import com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException
import com.starpiece.typen.core.document.exception.failureDiagnosticCode

/**
 * 저장 실패의 분류 — 사용자 문면을 고르는 축이다(ADR-0189).
 *
 * 문면 자체는 표시 계층이 이 값으로 만든다. 분류는 실패 마커 · 복구 사이드카에 이름으로 영속되므로
 * 기존 값의 이름을 바꾸지 않는다(바꾸면 기록된 레코드가 [UNKNOWN] 으로 읽힌다).
 */
enum class SaveFailureKind {
    /** 쓰기 · 동기화가 저장 공간 부족으로 실패했다. */
    INSUFFICIENT_STORAGE,

    /** 그 밖의 파일 쓰기 · 이동 실패. */
    WRITE_FAILED,

    /** 저장 전 문서 구조 검증에 실패했다. */
    INVALID_DOCUMENT,

    /** 직렬화 실패 등 앱 내부 오류. */
    INTERNAL,

    /** 저장 대상 항목이 그 사이 삭제됐다. */
    TARGET_ABSENT,

    /** 분류를 알 수 없다 — 분류가 없거나 모르는 이름으로 기록된 레코드(분류 도입 전 레코드 포함). */
    UNKNOWN;

    companion object {
        /** 영속된 분류 이름을 되읽는다 — 없거나 모르는 이름이면 [UNKNOWN]. */
        fun fromName(name: String?): SaveFailureKind = entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

/**
 * 저장 실패 원인 — 분류와 진단 코드의 쌍. 실패 마커 · 복구 사이드카 · 세션 내 저장 상태가 이 값을
 * 운반하고, 표시 계층이 분류로 사용자 문면을 만든다(ADR-0189).
 *
 * @property kind 사용자 문면을 고르는 분류
 * @property diagnostic 진단 코드([failureDiagnosticCode] — 예외 클래스 이름 · 불변식 ID 만, 예외
 *   메시지는 담지 않는다). 예외가 없는 실패(대상 부재) · 분류 도입 전 레코드는 `null`
 */
data class SaveFailureReason(val kind: SaveFailureKind, val diagnostic: String?) {

    companion object {
        /** 저장 대상 항목이 삭제된 실패 — 예외가 없어 진단 코드가 없다. */
        val TARGET_ABSENT: SaveFailureReason = SaveFailureReason(SaveFailureKind.TARGET_ABSENT, null)

        /**
         * 저장 시도가 던진 예외를 분류하고 진단 코드를 붙인다.
         *
         * [DocumentException] 하위 타입은 exhaustive `when` 으로 분류한다 — 하위 타입이 추가되면
         * 컴파일 오류로 분류 누락이 드러난다. [DocumentException] 밖의 예외는 [SaveFailureKind.INTERNAL].
         */
        fun from(cause: Throwable): SaveFailureReason =
            SaveFailureReason(classify(cause), failureDiagnosticCode(cause))

        private fun classify(cause: Throwable): SaveFailureKind = when (cause) {
            is DocumentException -> when (cause) {
                is InsufficientStorageException -> SaveFailureKind.INSUFFICIENT_STORAGE
                is IOException,
                is FileNotFoundException,
                -> SaveFailureKind.WRITE_FAILED
                is InvalidDocumentException -> SaveFailureKind.INVALID_DOCUMENT
                is SerializationException,
                is DeserializationException,
                is CorruptedContainerException,
                is InvalidTypenFormatException,
                is UnsupportedFormatVersionException,
                is InputTooLargeException,
                -> SaveFailureKind.INTERNAL
            }
            else -> SaveFailureKind.INTERNAL
        }
    }
}
