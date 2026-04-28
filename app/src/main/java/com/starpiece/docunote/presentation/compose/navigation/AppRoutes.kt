package com.starpiece.docunote.presentation.compose.navigation

/**
 * 앱 전역 NavHost 라우트 상수.
 *
 * 라우트 명명은 HLD [UI Module v1.1 §4.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.1)와
 * [Library Module v1.0 §6.2](/Docs/HLD/Modules/Library/library-module-hld-v1.0)에 일치한다.
 *
 * - [LIBRARY]: 시작 destination, Library 목록 (DOCUNOTE-136에서 실제 LibraryScreen 교체)
 * - [EDITOR_PATTERN]: `editor/{itemId}` 패턴, itemId는 LibraryItem.id 또는 [EDITOR_NEW_ID]
 *
 * 본 이슈(DOCUNOTE-132)에서는 인프라 skeleton만 도입하며, itemId는 미사용
 * (DOCUNOTE-134에서 itemId → Document load 전환).
 *
 * 후속 이슈:
 * - DOCUNOTE-133: LibraryRepository
 * - DOCUNOTE-134: DocumentManager NavGraph scoping + itemId 기반 Document load
 * - DOCUNOTE-135: 6 Specialized ViewModel `koinNavViewModel` 전환
 * - DOCUNOTE-136: 실제 LibraryScreen UI
 * - DOCUNOTE-139: .dnote VIEW deep link 처리
 */
object AppRoutes {
    /** 시작 destination — Library 목록 화면 */
    const val LIBRARY = "library"

    /** Editor destination 패턴 — itemId 인자 포함 */
    const val EDITOR_PATTERN = "editor/{itemId}"

    /** Editor destination의 NavType.StringType 인자 키 */
    const val EDITOR_ARG_ITEM_ID = "itemId"

    /**
     * 신규 문서 sentinel.
     *
     * Library v1.0 §5.2: LibraryItem 선생성 패턴이 정식이지만,
     * 본 이슈 placeholder 단계에서는 sentinel 값으로 신규 문서 진입을 표현한다.
     */
    const val EDITOR_NEW_ID = "new"

    /**
     * Editor destination 라우트 빌더.
     *
     * @param itemId LibraryItem.id 또는 [EDITOR_NEW_ID]
     * @return 완성된 라우트 문자열 (예: `editor/abc-123`, `editor/new`)
     */
    fun editor(itemId: String): String = "editor/$itemId"
}
