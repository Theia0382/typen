package com.starpiece.typen.presentation.util

import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.FileNotFoundException as DomainFileNotFoundException
import com.starpiece.typen.core.document.exception.IOException as DomainIOException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.document.exception.InvalidDocumentException
import com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.core.document.exception.DomainInvariantViolation

/**
 * 저장 실패 분류를 사용자 문면의 사유 문구로 바꾼다 — 저장 실패 사유 문면의 SSoT (ADR-0189).
 *
 * 문구는 "저장 실패: {사유}." 형태로 조립되는 사유 자리다. 분류는 [SaveFailureKind] 에 대한
 * exhaustive `when` 이라 분류가 추가되면 컴파일 오류로 누락이 드러난다.
 */
internal fun saveFailureReasonText(kind: SaveFailureKind): String = when (kind) {
    SaveFailureKind.INSUFFICIENT_STORAGE -> "저장 공간이 부족합니다"
    SaveFailureKind.WRITE_FAILED -> "파일을 쓰지 못했습니다"
    SaveFailureKind.INVALID_DOCUMENT -> "문서 구조 검증에 실패했습니다"
    SaveFailureKind.INTERNAL -> "앱 내부 오류가 발생했습니다"
    SaveFailureKind.TARGET_ABSENT -> "문서가 삭제되어 저장할 수 없습니다"
    SaveFailureKind.UNKNOWN -> "원인을 알 수 없습니다"
}

/**
 * 문서 로드 실패 원인을 사용자 문면의 사유 문구로 바꾼다 — 로드 실패 사유 문면의 SSoT (ADR-0189).
 *
 * 문서 저장소는 역직렬화 단계의 실패를 `DeserializationException` 으로 감싸 내보내므로, 원인 사슬에서
 * 가장 구체적인 원인을 고른다. 우선순위: 문서 구조(불변식) 위반 → 새 버전 형식 → 손상 → 파일 없음 →
 * 읽기 실패 → 그 밖. 예외 메시지는 읽지 않는다(경로 · 문서 ID 가 섞일 수 있다).
 */
internal fun loadFailureReasonText(cause: Throwable): String {
    val chain = generateSequence(cause) { it.cause?.takeIf { next -> next !== it } }.take(MAX_CAUSE_DEPTH).toList()
    return when {
        DomainInvariantViolation.invariantIdOrNull(cause) != null || chain.any { it is InvalidDocumentException } ->
            "문서 구조 검증에 실패했습니다"
        chain.any { it is UnsupportedFormatVersionException } -> "더 새로운 버전의 앱에서 만든 문서입니다"
        chain.any {
            it is CorruptedContainerException || it is InvalidTypenFormatException || it is DeserializationException
        } -> "문서 파일이 손상되었습니다"
        cause is DomainFileNotFoundException -> "문서 파일을 찾을 수 없습니다"
        cause is DomainIOException -> "문서 파일을 읽지 못했습니다"
        else -> "원인을 알 수 없습니다"
    }
}

/**
 * 상세 표면용으로 사유 문구 뒤에 진단 코드를 붙인다 — `"{문구} (진단: {코드})"`, 코드가 없으면 문구 그대로.
 * Snackbar 같은 한 줄 알림에는 쓰지 않는다(ADR-0189).
 */
internal fun withDiagnostic(text: String, diagnostic: String?): String =
    if (diagnostic.isNullOrBlank()) text else "$text (진단: $diagnostic)"

private const val MAX_CAUSE_DEPTH = 8
