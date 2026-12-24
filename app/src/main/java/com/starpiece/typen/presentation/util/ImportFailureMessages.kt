package com.starpiece.typen.presentation.util

import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.DocumentException
import com.starpiece.typen.core.document.exception.FileNotFoundException as DomainFileNotFoundException
import com.starpiece.typen.core.document.exception.IOException as DomainIOException
import com.starpiece.typen.core.document.exception.InputTooLargeException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.document.exception.InvalidDocumentException
import com.starpiece.typen.core.document.exception.SerializationException
import com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException

private const val FORMAT_REJECTED_MESSAGE =
    "Import 실패: 이 형식은 가져올 수 없습니다 (.typen 파일이 아님)"
private const val NON_FORMAT_FAILURE_MESSAGE =
    "Import 실패: 파일을 열 수 없습니다. 기기에 내려받은 후 다시 시도해 주세요"
private const val CORRUPTED_OR_INCOMPATIBLE_MESSAGE =
    "Import 실패: 손상되었거나 호환되지 않는 .typen 파일입니다"
private const val TOO_LARGE_MESSAGE =
    "Import 실패: 파일이 너무 커서 가져올 수 없습니다"
private const val INSUFFICIENT_STORAGE_MESSAGE =
    "Import 실패: 저장 공간이 부족합니다. 공간을 확보한 뒤 다시 시도해 주세요"

/**
 * SAF Import 실패 원인([Throwable])을 사용자 안내 Toast 문면으로 변환한다.
 *
 * # 분류 5종
 *
 * - **형식 거부** ([InvalidTypenFormatException]) — 스테이징 앞부분 판정 · magic bytes 검증 실패 (Reason 4종을
 *   단일 문면으로 축약).
 * - **비형식 실패** ([DomainFileNotFoundException] / [DomainIOException], 그리고 [DocumentException]
 *   계열 밖의 모든 예외(아래 메모리 부족 제외) — 진입점의
 *   `java.io.IOException`, `SecurityException` 등) — 파일 형식엔 문제가 없으나 스트림을 열거나
 *   읽을 수 없는 실패. "손상됐다"는 오도 안내를 피하기 위해 별도 문면을 갖는다.
 * - **손상/비호환** ([CorruptedContainerException] / [DeserializationException] /
 *   [InvalidDocumentException] / [UnsupportedFormatVersionException] /
 *   [SerializationException]) — 컨테이너 무결성·역직렬화·버전 호환성 실패.
 * - **너무 큼** ([InputTooLargeException] · [OutOfMemoryError]) — Import 게이트가 앱이 메모리에 올릴 수 없는 크기로 거부한
 *   입력, 그리고 게이트의 상한 아래에서도 이 기기의 메모리에 올리지 못한 입력. 진입점이 이미 [Throwable] 을 잡으므로 메모리
 *   부족도 여기로 온다.
 * - **저장 공간 부족** ([InsufficientStorageException]) — 스테이징 복사 · 본문 읽기 · 라이브러리 쓰기의 공간 부족. 같은 파일로
 *   다시 시도하게 하는 대신 공간 확보를 안내한다.
 *
 * [DocumentException] 하위 타입에 대한 판정은 `when` 을 [DocumentException] 자체에 대해
 * exhaustive 하게 작성하여, 향후 하위 타입이 추가되면 컴파일 에러로 분류 누락을 드러낸다.
 *
 * # FQN 규율
 *
 * `core.document.exception` 패키지는 [DomainFileNotFoundException]·[DomainIOException] 이라는 이름을
 * `java.io` 의 동명 타입과 동일하게 사용한다. 이 함수는 도메인 타입만 `import ... as` 별칭
 * ([DomainFileNotFoundException]·[DomainIOException])으로 참조하고, `java.io` 의 동명 타입은
 * [DocumentException] 계열 밖이므로 `else` 분기가 흡수한다 — 두 계열을 혼동할 여지가 없다.
 *
 * @param cause Import 시도 중 발생한 예외
 * @return Toast 로 표시할 전체 문자열 ("Import 실패: " 접두 포함)
 */
internal fun importFailureMessage(cause: Throwable): String {
    return when (cause) {
        is InvalidTypenFormatException -> FORMAT_REJECTED_MESSAGE
        is DocumentException -> documentExceptionMessage(cause)
        is OutOfMemoryError -> TOO_LARGE_MESSAGE
        else -> NON_FORMAT_FAILURE_MESSAGE
    }
}

/**
 * [DocumentException] 하위 9종([InvalidTypenFormatException] 제외 — 호출측이 선분기)을
 * 비형식 실패 / 손상·비호환 실패 / 너무 큼 / 저장 공간 부족 4종으로 사상한다.
 *
 * [InvalidTypenFormatException] 분기는 도달하지 않지만 sealed 하위 전건을 열거해야 하는
 * exhaustive `when` 요건상 남긴다 (컴파일 시점 누락 방지가 본 함수의 존재 이유).
 */
private fun documentExceptionMessage(cause: DocumentException): String = when (cause) {
    is DomainFileNotFoundException,
    is DomainIOException,
    -> NON_FORMAT_FAILURE_MESSAGE

    is InsufficientStorageException -> INSUFFICIENT_STORAGE_MESSAGE

    is CorruptedContainerException,
    is DeserializationException,
    is InvalidDocumentException,
    is UnsupportedFormatVersionException,
    is SerializationException,
    -> CORRUPTED_OR_INCOMPATIBLE_MESSAGE

    is InputTooLargeException -> TOO_LARGE_MESSAGE

    is InvalidTypenFormatException -> FORMAT_REJECTED_MESSAGE
}
