package com.starpiece.docunote.presentation.compose.navigation

/**
 * 앱 전역 NavHost 라우트 상수.
 *
 * - [LIBRARY]: 시작 destination, Library 목록
 * - [EDITOR_PATTERN]: `editor/{itemId}` 패턴, itemId는 항상 유효한 [LibraryItem.id] (UUID)
 * - [LICENSES]: 오픈소스 라이선스 화면, 인자 없음
 *
 * # itemId 발급 정책
 *
 * [EDITOR_PATTERN] 의 itemId 는 항상 유효한 UUID 이며 sentinel 값을 사용하지 않는다.
 * Library 진입 시 [com.starpiece.docunote.domain.library.repository.LibraryRepository.createDocument]
 * 를 선행하여 유효한 itemId 를 발급받은 후 [editor] 라우트로 navigate 한다.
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

    /** 오픈소스 라이선스 destination — 인자 없음 */
    const val LICENSES = "licenses"
}
