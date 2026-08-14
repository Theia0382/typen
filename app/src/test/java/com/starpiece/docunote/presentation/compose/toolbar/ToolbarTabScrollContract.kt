package com.starpiece.docunote.presentation.compose.toolbar

/** 툴바 탭 소스 우주 — 앱 main 의 *Tab.kt 파일명 손 리터럴 (폐쇄 pin 의 정본).
 *  5번째 탭 신설 시 sweep 게이트의 발견 집합 대조가 RED 로 의식적 재봉인을 강제한다.
 *  발견 집합의 우주는 main 전역이다 — 같은 package 가 두 디렉터리(screens/ · toolbar/)에
 *  분산 실재하므로 한 디렉터리만 walk 하면 폐쇄가 새어 나간다. */
internal val TOOLBAR_TAB_SOURCE_FILES: Set<String> =
    setOf("DrawTab.kt", "HomeTab.kt", "InsertTab.kt", "LayoutTab.kt")

/** 앱 main Kotlin 소스 루트 (모듈 루트 상대) — 경로 접두의 유일 보유처다. 탭 소스 경로,
 *  sweep 의 walk 루트, 호스트 파일 경로가 전부 이 접두에서 파생하므로 디렉터리 개편 시
 *  갱신 지점이 하나다. */
internal const val TOOLBAR_TAB_SOURCE_ROOT: String = "src/main/java/com/starpiece/docunote/"

/** 4탭 소스와 그 호스트(`ToolbarPanel.kt`)가 놓인 디렉터리 (모듈 루트 상대).
 *  현행 4탭이 전부 screens/ 아래이므로 단일 접두로 파생한다 — 다른 디렉터리의 탭이
 *  들어오면 우주 폐쇄 pin 이 먼저 RED 가 되고, 그 재봉인이 이 사상의 갱신을 함께 강제한다
 *  (파생 접두를 조용히 유지한 채 통과하는 경로는 없다). */
internal const val TOOLBAR_TAB_SOURCE_DIR: String =
    TOOLBAR_TAB_SOURCE_ROOT + "presentation/compose/screens/"

/** 파일명 → 모듈 루트 상대 경로. force-text 대조가 경로 접두를 각자 손전사하지 않도록
 *  경로의 유일 보유처를 둔다 (sweep · CT-3 근거 가드가 공유 소비). */
internal val TOOLBAR_TAB_SOURCE_PATHS: Map<String, String> =
    TOOLBAR_TAB_SOURCE_FILES.associateWith { TOOLBAR_TAB_SOURCE_DIR + it }

/** 스크롤 보유 탭 소스 집합 — 탭 콘텐츠 루트 Column 에 verticalScroll 조상을 보유하는 파일.
 *  규약상 우주 전체와 같다 (editor Spec §19 — 신설 탭 기본값도 보유).
 *  이 등식이 깨지는 설계 변경은 이 정의처의 재구조를 강제한다 (의식적 재봉인 지점). */
internal val SCROLLING_TAB_SOURCE_FILES: Set<String> = TOOLBAR_TAB_SOURCE_FILES

/** 무스크롤 탭 소스 집합 — 우주 − 스크롤 보유 = 공집합. badge 세로 예산 부기 장치의 대상 선정 근거
 *  (장치는 존치하되 대상이 비어 구조적 도달 불가 — 소비처 KDoc 이 공시한다). */
internal val NON_SCROLLING_TAB_SOURCE_FILES: Set<String> =
    TOOLBAR_TAB_SOURCE_FILES - SCROLLING_TAB_SOURCE_FILES

/** 파일명 → 탭 컴포저블 이름 (`HomeTab.kt` → `HomeTab`). sweep 의 호스트 분기 대조·프리뷰
 *  축이 소비한다 — 파일명에서 기계 파생되므로 별도 손 리터럴을 두지 않는다. */
internal fun toolbarTabComposableName(fileName: String): String = fileName.removeSuffix(".kt")
