package com.starpiece.docunote.domain.library.repository

import com.starpiece.docunote.domain.document.body.BodyOrigins
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.library.model.SaveFailureReason

/**
 * [RecoverySnapshotStore] 의 no-operation 구현.
 *
 * 스냅샷을 기록하지 않고 조회·읽기는 항상 `null` 을 반환한다. 비승계 재기록은 옮길 계보가 없으므로
 * 호출자의 쓰기만 한 번 실행한다. 두 용도로 쓰인다:
 *
 * 1. 저장이 구조적으로 트리거되지 않는 no-op 조합의 협력자
 *    ([com.starpiece.docunote.application.autosave.AutoSaveController.noOp]).
 * 2. [RecoverySnapshotStore] 를 주입하지 않는 호출자를 위한 테스트 기본값 — 저장 실패
 *    스냅샷 보존만 잃고 저장 자체(본문 영속화)는 정상 동작한다.
 *
 * [NoOpSaveFailureStore] 와 동일한 규약의 도메인 계층 no-op 구현이다 — 플랫폼 의존 0.
 */
object NoOpRecoverySnapshotStore : RecoverySnapshotStore {
    override suspend fun record(itemId: String, document: Document, origins: BodyOrigins, failedAt: Long, reason: SaveFailureReason) {}
    override suspend fun findProposable(itemId: String): RecoverySnapshotMeta? = null
    override suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T = write()
    override suspend fun readDocument(itemId: String): OpenedDocument? = null
    override suspend fun clear(itemId: String) {}
    override suspend fun purgeOrphans(liveItemIds: Set<String>) {}
}
