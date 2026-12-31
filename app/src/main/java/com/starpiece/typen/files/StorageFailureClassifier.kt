package com.starpiece.typen.files

/**
 * 저장 실패의 판별 — 공간 부족인지와 원인 사슬. 원자 쓰기의 쓰기 실패 분류(ADR-0190)와 Library 가져오기의 본문 실패 판정이
 * 같은 규칙을 쓴다.
 *
 * 구현은 플랫폼의 errno 를 읽는다(`adapter/local` 의 `AndroidStorageFailureClassifier`).
 */
interface StorageFailureClassifier {

    /**
     * [failure](또는 그 원인 사슬의 한 원소)가 저장 공간 부족을 뜻하는지.
     *
     * 원인 사슬([causeChain])의 각 원소가 플랫폼 errno 예외면 `ENOSPC` · `EDQUOT` 로만, 그 밖의 원소는 메시지의 같은 토큰으로
     * 본다. 어느 원소도 해당하지 않으면 `false` — 호출자는 입출력 실패로 분류한다.
     */
    fun isNoSpaceLeft(failure: Throwable): Boolean

    /**
     * [failure] 부터 원인 사슬을 정해진 깊이까지, 같은 인스턴스를 두 번 지나지 않게 모은다 — 저장 실패의 원인 사슬 순회의 정본.
     */
    fun causeChain(failure: Throwable): List<Throwable>

    /**
     * 원자 쓰기의 쓰기 · 동기화 단계에서 난 표준 입출력 실패를 이 모듈의 예외로 분류한다 — 공간 부족([isNoSpaceLeft])이면
     * [FileOperationException.NoSpace], 그 밖이면 [FileOperationException.Failed] 이며 둘 다 [failure] 를 원인으로 보존한다.
     * 여유 공간을 따로 조회하지 않는다 — 실제 쓰기 실패가 공간 부족의 유일한 판별 근거다(ADR-0190).
     *
     * @param path 쓰려던 목적지 경로 (개발자 진단용 메시지 — 사용자 문면은 예외 갈래로 만든다)
     * @param failure 쓰기 · 동기화 단계에서 잡힌 표준 입출력 예외
     */
    fun classifyWrite(path: String, failure: java.io.IOException): FileOperationException
}
