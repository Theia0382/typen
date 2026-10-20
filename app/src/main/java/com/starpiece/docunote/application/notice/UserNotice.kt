package com.starpiece.docunote.application.notice

/**
 * 사용자가 확인한 연산의 결과 알림 종류 — 문면은 알림을 띄우는 쪽(presentation)이 정한다.
 *
 * 연산은 앱 수명에서 끝까지 돌고(ADR-0241), 알림은 그때 보이는 화면 위에 뜬다. 성공해도 화면 변화가 곧 결과인
 * 연산(생성 · 이름 변경 · 삭제)은 실패만 알린다.
 */
sealed interface UserNotice {

    /** 가져오기 완료 — [displayName] 은 등재된 항목의 표시명. */
    data class ImportCompleted(val displayName: String) : UserNotice

    /** 가져오기 실패 — [cause] 로 실패 분류 문면을 고른다. */
    data class ImportFailed(val cause: Throwable) : UserNotice

    /**
     * 내보내기 완료.
     *
     * @property suggestedName 선택기에 넘긴 제안 파일 이름. 없으면(선택기 결과만 남은 경우) 이름 충돌을 판별하지 않는다
     * @property actualName 저장된 문서의 실제 표시 이름. 조회하지 못했으면 `null`
     */
    data class ExportCompleted(val kind: ExportKind, val suggestedName: String?, val actualName: String?) : UserNotice

    /**
     * 내보내기 실패.
     *
     * @property targetMayRemain 쓰다 만 대상 파일이 사용자 폴더에 남았을 수 있다(지우지 못했거나 남았는지 알 수 없다)
     */
    data class ExportFailed(val kind: ExportKind, val targetMayRemain: Boolean) : UserNotice

    /** 새 문서 생성 실패. */
    data object CreateFailed : UserNotice

    /** 이름 변경 실패. */
    data object RenameFailed : UserNotice

    /** 삭제 실패. */
    data object DeleteFailed : UserNotice

    /** element 복사 실패 — 원본을 읽지 못해 클립보드를 바꾸지 않았다(잘라내기면 지우지도 않았다). */
    data object CopyFailed : UserNotice
}

/** 내보내기 형식. */
enum class ExportKind { DNOTE, PDF }
