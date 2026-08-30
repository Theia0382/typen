package com.starpiece.docunote.application.autosave

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveFailureStore

/**
 * [AutoSaveController] 조립에 필요한 외부 의존성 묶음.
 *
 * `EditorViewModel` 생성자의 `autoSaveDeps` 인자다 — 프로덕션 배선(Koin factory)은 항상 실 값을
 * 채워 전달하고, 자동 저장과 무관한 단위 테스트는 이 인자를 생략(`null`)해
 * [AutoSaveController.noOp] 로 대체시킨다. (생성자 전체 시그니처의 정본은 코드다.)
 *
 * @property itemId 저장 대상 [com.starpiece.docunote.domain.library.model.LibraryItem.id]
 * @property libraryRepository 본문 영속화 대상
 * @property saveFailureStore 저장 실패 사실의 영속 기록 포트
 * @property recoverySnapshotStore 저장 실패 시점 편집 스냅샷의 격리 보존 포트
 * @property logger 비취소 저장 실패의 진단 로그 대상
 */
data class AutoSaveDeps(
    val itemId: String,
    val libraryRepository: LibraryRepository,
    val saveFailureStore: SaveFailureStore,
    val recoverySnapshotStore: RecoverySnapshotStore,
    val logger: Logger,
)
