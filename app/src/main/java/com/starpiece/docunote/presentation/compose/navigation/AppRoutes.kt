package com.starpiece.docunote.presentation.compose.navigation

/**
 * 앱 전역 NavHost 라우트 상수.
 *
 * 라우트 명명은 HLD [UI Module v1.1 §4.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.1)와
 * [Library Module v1.0 §6.2](/Docs/HLD/Modules/Library/library-module-hld-v1.0)에 일치한다.
 *
 * - [LIBRARY]: 시작 destination, Library 목록
 * - [EDITOR_PATTERN]: `editor/{itemId}` 패턴, itemId는 항상 유효한 [LibraryItem.id] (UUID)
 *
 * # itemId 발급 정책
 *
 * [EDITOR_PATTERN] 의 itemId 는 항상 유효한 UUID 이며 sentinel 값을 사용하지 않는다.
 * Library 진입 시 [com.starpiece.docunote.domain.library.repository.LibraryRepository.createDocument]
 * 를 선행하여 유효한 itemId 를 발급받은 후 [editor] 라우트로 navigate 한다.
 *
 * 현재 미지원 라우트:
 * - 실제 LibraryScreen UI
 * - Library CRUD UI 트리거 (FAB / 메뉴)
 * - .dnote VIEW deep link 처리
 */
object AppRoutes {
    /** 시작 destination — Library 목록 화면 */
    const val LIBRARY = "library"

    /** Editor destination 패턴 — itemId 인자 포함 */
    const val EDITOR_PATTERN = "editor/{itemId}"

    /** Editor destination의 NavType.StringType 인자 키 */
    const val EDITOR_ARG_ITEM_ID = "itemId"

    /**
     * Editor destination 라우트 빌더.
     *
     * @param itemId LibraryItem.id (UUID, 항상 유효)
     * @return 완성된 라우트 문자열 (예: `editor/abc-123`)
     */
    fun editor(itemId: String): String = "editor/$itemId"
}
