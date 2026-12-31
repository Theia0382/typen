package com.starpiece.typen.files

/**
 * 파일 연산([FileManager])의 실패 — 문서 형식과 무관한 세 갈래다.
 *
 * 쓰는 쪽은 이 갈래를 자기 계약의 예외로 바꾼다(문서 저장소 · Library 의 가져오기는 문서 예외로 — 그 사상은 문서 예외 쪽에 한
 * 곳). 원인 사슬은 보존한다 — 공간 부족을 판별한 표준 입출력 예외가 [cause] 에 남는다.
 *
 * @param message 개발자 진단용 메시지 — 사용자 문면은 예외 갈래로 만든다
 * @param cause 원인 — 표준 입출력 예외 등
 */
sealed class FileOperationException(message: String, cause: Throwable?) : Exception(message, cause) {

    /** 대상 파일이 없다 — 읽기 · 삭제의 대상이 존재하지 않거나 읽는 중 사라졌다. */
    class NotFound(message: String, cause: Throwable? = null) : FileOperationException(message, cause)

    /** 저장 공간이 부족해 쓰기 · 동기화가 실패했다 — 판별 규칙은 [StorageFailureClassifier.isNoSpaceLeft]. */
    class NoSpace(message: String, cause: Throwable) : FileOperationException(message, cause)

    /** 그 밖의 입출력 실패 — 디렉터리 생성 · 쓰기 · 동기화 · 이동 · 읽기 · 삭제. */
    class Failed(message: String, cause: Throwable? = null) : FileOperationException(message, cause)
}
