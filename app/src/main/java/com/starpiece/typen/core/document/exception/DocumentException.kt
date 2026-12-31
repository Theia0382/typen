package com.starpiece.typen.core.document.exception

import com.starpiece.typen.files.FileOperationException
import java.util.Collections
import java.util.IdentityHashMap

/**
 * 문서 관리 모듈 예외 기본 클래스
 *
 * 문서 관리와 관련된 모든 예외의 최상위 클래스입니다.
 * sealed class를 사용하여 타입 안전성을 보장합니다.
 *
 * 이 파일이 정의하는 예외 타입 6종:
 * - FileNotFoundException: 파일을 찾을 수 없음
 * - IOException: 파일 I/O 오류
 * - InsufficientStorageException: 저장 공간 부족
 * - InvalidDocumentException: 잘못된 문서 형식
 * - SerializationException: 직렬화 오류
 * - DeserializationException: 역직렬화 오류
 *
 * 이 클래스는 `sealed` 이지만 같은 패키지의 다른 파일에서도 직접 상속할 수 있다 — 같은
 * `core.document.exception` 패키지의 `TypenException.kt` 가 `.typen` 컨테이너 입력을 다루는
 * `InvalidTypenFormatException` / `CorruptedContainerException` /
 * `UnsupportedFormatVersionException` / `InputTooLargeException` 4종을 이 클래스의 하위 타입으로 더 정의한다 — 전체
 * 하위 타입은 10종이다.
 *
 * @param message 예외 메시지
 * @param cause 원인 예외 (nullable)
 */
sealed class DocumentException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {

    companion object {
        /**
         * 파일 연산의 실패를 문서 예외로 바꾼다 — 이 사상의 한 곳(문서 저장소 · Library 가져오기가 함께 쓴다).
         *
         * 파일 없음 → [FileNotFoundException], 공간 부족 → [InsufficientStorageException], 그 밖 → [IOException]. 메시지는
         * 그대로 옮기고, 원인은 파일 연산 예외가 아니라 그 아래의 원래 원인(공간 부족을 판별한 표준 입출력 예외 등)을 둔다 —
         * 문서 예외의 원인 사슬과 그 사슬로 만드는 진단 코드([failureDiagnosticCode], ADR-0189)가 파일 연산을 어느 모듈이 하든
         * 같다. 원인 사슬에 파일 연산 예외가 겹쳐 있으면(코루틴의 스택 복원이 디스패처를 넘으며 만드는 사본 등) 모두 건너뛴다.
         */
        fun fromFileFailure(failure: FileOperationException): DocumentException {
            val original = originalCause(failure)
            return when (failure) {
                is FileOperationException.NotFound -> FileNotFoundException(failure.message ?: "File not found")
                is FileOperationException.NoSpace -> InsufficientStorageException(failure.message ?: "Not enough storage space", original)
                is FileOperationException.Failed -> IOException(failure.message ?: "File operation failed", original)
            }
        }

        /** [failure] 아래에서 파일 연산 예외가 아닌 첫 원인 — 없으면 `null`. */
        private fun originalCause(failure: FileOperationException): Throwable? {
            var cause = failure.cause
            while (cause is FileOperationException) cause = cause.cause
            return cause
        }

        /** 진단 코드에 싣는 원인 사슬의 최대 원소 수. */
        private const val MAX_DIAGNOSTIC_ELEMENTS = 4

        /** 진단 코드 길이 상한 — 상세 표면 한 줄에 들어가는 길이. */
        private const val MAX_DIAGNOSTIC_LENGTH = 120

        private const val DIAGNOSTIC_SEPARATOR = " ← "

        /**
         * 실패 원인의 진단 코드 — 상세 표면(저장 실패 상세 · 로드 실패 다이얼로그 · 복구 제안)에 분류 문면과 함께
         * 싣는 짧은 단서다(ADR-0189).
         *
         * 원인 사슬의 앞에서부터 최대 [MAX_DIAGNOSTIC_ELEMENTS] 원소를, 같은 인스턴스를 두 번 지나지 않게 따라가며
         * 각 원소를 [DomainInvariantViolation] 이면 그 불변식 ID, 아니면 클래스 단순 이름으로 바꿔 ` ← ` 로 잇는다
         * (예: `IOException ← ErrnoException`, `DeserializationException ← I-PP3`). 이름이 없는 익명 클래스는
         * 건너뛴다.
         *
         * **예외 메시지는 읽지 않는다** — 메시지에는 절대 경로 · 문서 ID 가 섞일 수 있으므로, 구조로 막아 사용자
         * 표면에 내부 식별자가 새지 않게 한다. 결과는 [MAX_DIAGNOSTIC_LENGTH] 자로 자른다.
         *
         * @return 진단 코드, 실을 원소가 하나도 없으면 `null`
         */
        fun failureDiagnosticCode(cause: Throwable): String? {
            val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
            val parts = mutableListOf<String>()
            var current: Throwable? = cause
            while (current != null && visited.size < MAX_DIAGNOSTIC_ELEMENTS && visited.add(current)) {
                val part = if (current is DomainInvariantViolation) current.invariantId else current::class.simpleName
                if (!part.isNullOrBlank()) parts += part
                current = current.cause
            }
            if (parts.isEmpty()) return null
            return parts.joinToString(DIAGNOSTIC_SEPARATOR).take(MAX_DIAGNOSTIC_LENGTH)
        }
    }
}

/**
 * 파일을 찾을 수 없음
 *
 * 지정된 경로에 파일이 존재하지 않을 때 발생합니다.
 *
 * 처리 방법:
 * - UI에 "파일을 찾을 수 없습니다" 메시지 표시
 * - 파일 경로 확인 유도
 * - 파일 브라우저로 재선택 옵션 제공
 *
 * @param message 예외 메시지 (파일 경로 포함 권장)
 */
class FileNotFoundException(message: String) : DocumentException(message)

/**
 * 파일 I/O 오류
 *
 * 파일 읽기/쓰기 중 발생한 일반적인 I/O 오류입니다.
 *
 * 발생 원인:
 * - 디스크 오류
 * - 권한 문제
 * - 파일 잠금 (다른 프로세스 사용 중)
 * - 네트워크 드라이브 연결 끊김
 *
 * 처리 방법:
 * - UI에 "파일 저장/로드 실패" 메시지 표시
 * - 재시도 옵션 제공
 * - 로그 기록하여 원인 분석
 *
 * @param message 예외 메시지
 * @param cause 원인 예외
 */
class IOException(
    message: String,
    cause: Throwable? = null
) : DocumentException(message, cause)

/**
 * 저장 공간 부족
 *
 * 파일을 쓰는 도중 디스크 공간이 모자라 쓰기 · 동기화가 실패했을 때 발생합니다.
 * 여유 공간을 미리 조회해 내는 예외가 아니라, 실제 쓰기 실패를 공간 부족으로 판별한
 * 결과입니다(ADR-0190) — 그래서 공간이 충분한 쓰기는 이 예외로 실패하지 않습니다.
 *
 * 처리 방법:
 * - UI에 "저장 공간이 부족합니다" 메시지 표시
 * - 불필요한 파일 삭제 유도
 *
 * @param message 예외 메시지 (개발자 진단용)
 * @param cause 공간 부족으로 판별된 원래 입출력 예외
 */
class InsufficientStorageException(
    message: String,
    cause: Throwable? = null
) : DocumentException(message, cause)

/**
 * 잘못된 문서 형식
 *
 * 문서 파일이 손상되었거나 형식이 올바르지 않을 때 발생합니다.
 *
 * 발생 원인:
 * - 파일 손상 (디스크 오류, 전송 오류 등)
 * - 잘못된 JSON 형식
 * - 필수 필드 누락
 * - 버전 불일치
 *
 * 처리 방법:
 * - UI에 "문서가 손상되었습니다" 메시지 표시
 * - 복구 불가능 안내
 * - 백업 파일 확인 유도
 * - 로그 기록하여 원인 분석
 *
 * @param message 예외 메시지 (손상 원인 포함 권장)
 * @param cause 원인 예외
 */
class InvalidDocumentException(
    message: String,
    cause: Throwable? = null
) : DocumentException(message, cause)

/**
 * 직렬화 오류
 *
 * Document 객체를 파일 형식으로 변환하는 중 오류가 발생했습니다.
 * 일반적으로 버그를 나타냅니다.
 *
 * 발생 원인:
 * - 직렬화 로직 버그
 * - 지원하지 않는 데이터 타입
 * - 메모리 부족
 *
 * 처리 방법:
 * - UI에 "문서 저장 실패" 메시지 표시
 * - 로그 기록 (스택 트레이스 포함)
 * - 버그 리포트 수집
 * - 임시 저장 시도 (가능한 경우)
 *
 * @param message 예외 메시지
 * @param cause 원인 예외
 */
class SerializationException(
    message: String,
    cause: Throwable? = null
) : DocumentException(message, cause)

/**
 * 역직렬화 오류
 *
 * 파일 형식을 Document 객체로 변환하는 중 오류가 발생했습니다.
 * 파일 손상 또는 버그를 나타냅니다.
 *
 * 발생 원인:
 * - 잘못된 JSON 형식
 * - 버전 불일치
 * - 역직렬화 로직 버그
 * - 필수 필드 누락
 *
 * 처리 방법:
 * - UI에 "문서 로드 실패" 메시지 표시
 * - 로그 기록 (파일 내용 일부 포함)
 * - 버그 리포트 수집
 * - 백업 파일 확인 유도
 *
 * @param message 예외 메시지
 * @param cause 원인 예외
 */
class DeserializationException(
    message: String,
    cause: Throwable? = null
) : DocumentException(message, cause)
