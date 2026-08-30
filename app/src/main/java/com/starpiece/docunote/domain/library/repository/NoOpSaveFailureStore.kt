package com.starpiece.docunote.domain.library.repository

/**
 * [SaveFailureStore] 의 no-operation 구현.
 *
 * 기록을 남기지 않고 조회는 항상 `null` 을 반환한다. 두 용도로 쓰인다:
 *
 * 1. 저장이 구조적으로 트리거되지 않는 no-op 조합의 협력자
 *    ([com.starpiece.docunote.application.autosave.AutoSaveController.noOp]).
 * 2. [SaveFailureStore] 를 주입하지 않는 호출자를 위한 생성자 기본값 — 실패 사실의 세션 밖
 *    영속 기록만 잃고 저장 자체(본문 영속화)는 정상 동작한다.
 *
 * [com.starpiece.docunote.domain.common.logging.NoOpLogger] 와 동일한 규약의 도메인 계층
 * no-op 구현이다 — 플랫폼 의존 0.
 */
object NoOpSaveFailureStore : SaveFailureStore {
    override suspend fun record(itemId: String, record: SaveFailureRecord) {}
    override suspend fun clear(itemId: String) {}
    override suspend fun get(itemId: String): SaveFailureRecord? = null
}
