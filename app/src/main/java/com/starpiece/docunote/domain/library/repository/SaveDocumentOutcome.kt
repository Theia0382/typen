package com.starpiece.docunote.domain.library.repository

/**
 * [LibraryRepository.saveDocument] 호출 결과.
 *
 * 정상 복귀(예외 미throw)가 곧 "저장 성공"을 뜻하지 않는다 — 대상 항목이 저장 도중 삭제된
 * 경우도 예외 없이 정상 복귀하기 때문이다(delete race 관용 계약). 이 값이 그 두 경우를
 * 호출자에게 구분해 알려준다.
 */
enum class SaveDocumentOutcome {

    /** 본문 write 가 실제로 수행되어 디스크에 영속화되고, 항목 수정 시각 · 크기 반영까지 끝남. */
    SAVED,

    /**
     * 대상 [com.starpiece.docunote.domain.library.model.LibraryItem] 이 인덱스에 없어
     * 본문 write 를 건너뜀 (저장 도중 삭제된 항목에 대한 race 관용 — no-op).
     */
    TARGET_ABSENT,
}
