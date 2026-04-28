package com.starpiece.docunote.presentation.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost
import com.starpiece.docunote.presentation.compose.screens.library.LibraryScreen

/**
 * 앱 전역 NavHost.
 *
 * Master HLD v1.2 §1.2 / UI Module HLD v1.1 §4.0의 단일 Activity + Compose Navigation
 * 인프라 진입점. MainActivity의 setContent에서 호출된다.
 *
 * Destinations:
 * - [AppRoutes.LIBRARY] (start): [LibraryScreen] — 그리드 + 카드 + FAB (DOCUNOTE-136)
 * - [AppRoutes.EDITOR_PATTERN]: [EditorScreenHost] 어댑터
 *   → DOCUNOTE-138에서 itemId 기반 파일 로드 + 자동 저장 도입
 *
 * # DOCUNOTE-136 변경
 *
 * - `LibraryPlaceholderScreen` 제거 → [LibraryScreen] 으로 교체 (실제 그리드 + 카드 + FAB).
 *
 * # DOCUNOTE-138 변경
 *
 * - `EDITOR_NEW_ID` sentinel 분기 제거. itemId 는 항상 유효 UUID 가정 (Planning P5).
 *   LibraryScreen 의 FAB 흐름이 `LibraryRepository.createDocument()` 를
 *   선행한 후 발급된 id 로 navigate 한다.
 * - itemId 누락 시 즉시 `error()` — 잘못된 호출 경로를 fail-fast 로 감지.
 *
 * SRP: NavHost = 라우팅 책임만. ViewModel 초기화는 EditorScreenHost가, Activity-level 책임
 * (Clipboard, KeyboardShortcut)은 MainActivity가 담당한다.
 *
 * @param navController NavController 인스턴스 (기본값: rememberNavController). 테스트/Preview 용이성.
 * @param modifier Compose Modifier
 */
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = AppRoutes.LIBRARY,
        modifier = modifier,
    ) {
        composable(AppRoutes.LIBRARY) {
            LibraryScreen(
                onOpenEditor = { itemId ->
                    navController.navigate(AppRoutes.editor(itemId))
                },
            )
        }
        composable(
            route = AppRoutes.EDITOR_PATTERN,
            arguments = listOf(
                navArgument(AppRoutes.EDITOR_ARG_ITEM_ID) { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val itemId = backStackEntry.arguments
                ?.getString(AppRoutes.EDITOR_ARG_ITEM_ID)
                ?: error("itemId is required for editor destination (DOCUNOTE-138)")
            EditorScreenHost(
                itemId = itemId,
                onNavigateUp = { navController.popBackStack() }
            )
        }
    }
}
