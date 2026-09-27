package com.starpiece.docunote.domain.exception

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
 * `domain.exception` 패키지의 `DnoteException.kt` 가 `.dnote` 컨테이너 형식 위반을 다루는
 * `InvalidDnoteFormatException` / `CorruptedContainerException` /
 * `UnsupportedFormatVersionException` 3종을 이 클래스의 하위 타입으로 더 정의한다 — 전체
 * 하위 타입은 9종이다.
 *
 * @param message 예외 메시지
 * @param cause 원인 예외 (nullable)
 */
sealed class DocumentException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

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
 * 파일을 저장할 디스크 공간이 부족할 때 발생합니다.
 *
 * 처리 방법:
 * - UI에 "저장 공간이 부족합니다" 경고 표시
 * - 필요한 공간과 사용 가능한 공간 정보 제공
 * - 저장 위치 변경 옵션 제공
 * - 불필요한 파일 삭제 유도
 *
 * @param message 예외 메시지 (필요/사용 가능 공간 정보 포함 권장)
 */
class InsufficientStorageException(message: String) : DocumentException(message)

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
