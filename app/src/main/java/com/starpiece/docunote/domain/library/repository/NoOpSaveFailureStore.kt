package com.starpiece.docunote.domain.library.repository

/**
 * [SaveFailureStore] 의 no-operation 구현.
 *
 * 기록을 남기지 않고 조회는 항상 `null` 을 반환한다. 두 용도로 쓰인다:
 *
 * 1. 실 구현(마커 파일 기반)이 아직 배선되지 않은 기간의 Koin DI 임시 등록 — 이 기간에도
 *    자동 저장 자체(본문 영속화)는 정상 동작하며, 잃는 것은 실패 사실의 세션 밖 영속 기록뿐이다.
 * 2. 저장이 구조적으로 트리거되지 않는 no-op 조합(테스트에서 자동 저장 재료를 주입하지 않는
 *    구성)의 협력자.
 *
 * [com.starpiece.docunote.domain.common.logging.NoOpLogger] 와 동일한 규약의 도메인 계층
 * no-op 구현이다 — 플랫폼 의존 0.
 */
object NoOpSaveFailureStore : SaveFailureStore {
    override suspend fun record(itemId: String, record: SaveFailureRecord) {}
    override suspend fun clear(itemId: String) {}
    override suspend fun get(itemId: String): SaveFailureRecord? = null
}
